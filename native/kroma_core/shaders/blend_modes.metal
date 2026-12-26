// KromaReverse Core — Metal Shading Language (MSL) Photoshop Blend Modes
// Implements all 28 standard Photoshop blend modes, ClipColor/SetLum/Sat/SetSat,
// Photoshop's EXACT Soft Light formula (not W3C SVG), Dissolve dither,
// explicit Linear <-> sRGB / Display P3 transfer, fillOpacity vs layerOpacity,
// and straight vs premultiplied alpha compositing with Knockout handling.

#include <metal_stdlib>
using namespace metal;

struct BlendUniforms {
    float layerOpacity;
    float fillOpacity;
    uint  blendMode;
    uint  knockoutMode;
    uint  srcIsPremultiplied;
    uint  workingColorSpace;
    uint  blendInGamma;
    uint  flags;
    float dissolveSeed;
    float pad0;
    float pad1;
    float pad2;
};

struct VertexOut {
    float4 position [[position]];
    float2 uv;
};

// --- Transfer Functions ---
inline float3 linear_to_srgb(float3 c) {
    c = clamp(c, 0.0f, 1.0f);
    return select(1.055f * pow(c, float3(1.0f / 2.4f)) - 0.055f, c * 12.92f, c <= 0.0031308f);
}

inline float3 srgb_to_linear(float3 c) {
    c = clamp(c, 0.0f, 1.0f);
    return select(pow((c + 0.055f) / 1.055f, float3(2.4f)), c / 12.92f, c <= 0.04045f);
}

// --- Non-Separable Component Helpers (ISO 32000 / Adobe PDF 1.7) ---
inline float lum(float3 c) { return dot(c, float3(0.30f, 0.59f, 0.11f)); }
inline float sat(float3 c) { return max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b)); }

inline float3 clip_color(float3 c) {
    float l = lum(c);
    float n = min(c.r, min(c.g, c.b));
    float x = max(c.r, max(c.g, c.b));
    if (n < 0.0f && (l - n) > 1e-5f) {
        c = l + (((c - l) * l) / (l - n));
    }
    if (x > 1.0f && (x - l) > 1e-5f) {
        c = l + (((c - l) * (1.0f - l)) / (x - l));
    }
    return clamp(c, 0.0f, 1.0f);
}

inline float3 set_lum(float3 c, float l) {
    float d = l - lum(c);
    return clip_color(c + d);
}

inline float3 set_sat(float3 c, float s) {
    float3 res = c;
    float cmin = min(res.r, min(res.g, res.b));
    float cmax = max(res.r, max(res.g, res.b));
    float span = cmax - cmin;
    if (span <= 1e-5f) return float3(0.0f);
    // Remap preserving channel rank order
    float3 shifted = ((res - cmin) * s) / span;
    return clamp(shifted, 0.0f, s);
}

// --- Separable Math Helpers ---
inline float color_burn_ch(float b, float s) {
    if (b >= 1.0f) return 1.0f;
    if (s <= 0.0001f) return 0.0f;
    return 1.0f - min(1.0f, (1.0f - b) / s);
}

inline float color_dodge_ch(float b, float s) {
    if (b <= 0.0f) return 0.0f;
    if (s >= 0.9999f) return 1.0f;
    return min(1.0f, b / (1.0f - s));
}

inline float hard_light_ch(float b, float s) {
    return (s <= 0.5f) ? (2.0f * b * s) : (1.0f - 2.0f * (1.0f - b) * (1.0f - s));
}

// CRITICAL: Adobe Photoshop's EXACT Soft Light formula (differs from W3C SVG piecewise branch!).
//   Cs <= 0.5: 2 * Cb * Cs + Cb^2 * (1 - 2 * Cs)
//   Cs >  0.5: 2 * Cb * (1 - Cs) + sqrt(Cb) * (2 * Cs - 1)
inline float soft_light_ps_ch(float b, float s) {
    if (s <= 0.5f) {
        return 2.0f * b * s + b * b * (1.0f - 2.0f * s);
    }
    return 2.0f * b * (1.0f - s) + sqrt(max(b, 0.0f)) * (2.0f * s - 1.0f);
}

inline float vivid_light_ch(float b, float s) {
    return (s <= 0.5f) ? color_burn_ch(b, 2.0f * s) : color_dodge_ch(b, 2.0f * (s - 0.5f));
}

inline float pin_light_ch(float b, float s) {
    return (s <= 0.5f) ? min(b, 2.0f * s) : max(b, 2.0f * (s - 0.5f));
}

// Interleaved gradient noise for Dissolve dithering (stable across frames)
inline float ign_noise(float2 p, float seed) {
    return fract(52.9829189f * fract(dot(p + seed, float2(0.06711056f, 0.00583715f))));
}

inline float3 evaluate_blend(float3 cb, float3 cs, uint mode) {
    switch (mode) {
        case 0:  // PassThrough
        case 1:  // Normal
        case 2:  // Dissolve (alpha handled in caller)
            return cs;
        case 3:  return min(cb, cs);                                       // Darken
        case 4:  return cb * cs;                                           // Multiply
        case 5:  return float3(color_burn_ch(cb.r, cs.r), color_burn_ch(cb.g, cs.g), color_burn_ch(cb.b, cs.b));
        case 6:  return clamp(cb + cs - 1.0f, 0.0f, 1.0f);                 // Linear Burn
        case 7:  return (lum(cs) < lum(cb)) ? cs : cb;                     // Darker Color
        case 8:  return max(cb, cs);                                       // Lighten
        case 9:  return cb + cs - cb * cs;                                 // Screen
        case 10: return float3(color_dodge_ch(cb.r, cs.r), color_dodge_ch(cb.g, cs.g), color_dodge_ch(cb.b, cs.b));
        case 11: return clamp(cb + cs, 0.0f, 1.0f);                        // Linear Dodge (Add)
        case 12: return (lum(cs) > lum(cb)) ? cs : cb;                     // Lighter Color
        case 13: return float3(hard_light_ch(cs.r, cb.r), hard_light_ch(cs.g, cb.g), hard_light_ch(cs.b, cb.b)); // Overlay
        case 14: return float3(soft_light_ps_ch(cb.r, cs.r), soft_light_ps_ch(cb.g, cs.g), soft_light_ps_ch(cb.b, cs.b)); // PS Soft Light
        case 15: return float3(hard_light_ch(cb.r, cs.r), hard_light_ch(cb.g, cs.g), hard_light_ch(cb.b, cs.b)); // Hard Light
        case 16: return float3(vivid_light_ch(cb.r, cs.r), vivid_light_ch(cb.g, cs.g), vivid_light_ch(cb.b, cs.b));
        case 17: return clamp(cb + 2.0f * cs - 1.0f, 0.0f, 1.0f);          // Linear Light
        case 18: return float3(pin_light_ch(cb.r, cs.r), pin_light_ch(cb.g, cs.g), pin_light_ch(cb.b, cs.b));
        case 19: return step(float3(1.0f), cb + cs);                       // Hard Mix
        case 20: return abs(cb - cs);                                      // Difference
        case 21: return cb + cs - 2.0f * cb * cs;                          // Exclusion
        case 22: return clamp(cb - cs, 0.0f, 1.0f);                        // Subtract
        case 23: return clamp(cb / max(cs, float3(0.0001f)), 0.0f, 1.0f);  // Divide
        case 24: return set_lum(set_sat(cs, sat(cb)), lum(cb));            // Hue
        case 25: return set_lum(set_sat(cb, sat(cs)), lum(cb));            // Saturation
        case 26: return set_lum(cs, lum(cb));                              // Color
        case 27: return set_lum(cb, lum(cs));                              // Luminosity
        default: return cs;
    }
}

fragment float4 blend_modes_fragment(
    VertexOut in [[stage_in]],
    texture2d<float> backdropTex [[texture(0)]],
    texture2d<float> sourceTex [[texture(1)]],
    texture2d<float> knockoutTex [[texture(2)]],
    constant BlendUniforms& u [[buffer(0)]]
) {
    constexpr sampler s(filter::linear, address::clamp_to_edge);
    float4 bgRaw = backdropTex.sample(s, in.uv);
    float4 fgRaw = sourceTex.sample(s, in.uv);

    // Un-premultiply strictly for blending math
    float ba = bgRaw.a;
    float3 cb = (ba > 1e-5f) ? (bgRaw.rgb / ba) : float3(0.0f);

    float sa = fgRaw.a;
    float3 cs = (u.srcIsPremultiplied != 0 && sa > 1e-5f) ? (fgRaw.rgb / sa) : fgRaw.rgb;

    // Optional Photoshop legacy gamma-encoded blend space
    if (u.blendInGamma != 0) {
        cb = linear_to_srgb(cb);
        cs = linear_to_srgb(cs);
    }

    // Dissolve stochastic alpha gate
    float effAlpha = sa * u.fillOpacity * u.layerOpacity;
    if (u.blendMode == 2) {
        float n = ign_noise(in.position.xy, u.dissolveSeed);
        effAlpha = (n < effAlpha) ? 1.0f : 0.0f;
    }

    // Knockout Shallow/Deep: substitute target lower backdrop in straight-alpha space
    if (u.knockoutMode != 0) {
        float4 koBg = knockoutTex.sample(s, in.uv);
        float ka = koBg.a;
        float3 kRgb = (ka > 1e-5f) ? (koBg.rgb / ka) : float3(0.0f);
        if (u.blendInGamma != 0) kRgb = linear_to_srgb(kRgb);
        cb = mix(cb, kRgb, clamp(effAlpha, 0.0f, 1.0f));
        ba = mix(ba, ka, clamp(effAlpha, 0.0f, 1.0f));
    }

    float3 blended = evaluate_blend(clamp(cb, 0.0f, 1.0f), clamp(cs, 0.0f, 1.0f), u.blendMode);

    // Standard Porter-Duff SrcOver with non-separable blend factor:
    //   Co*ao = (1 - as)*ab*Cb + (1 - ab)*as*Cs + ab*as*B(Cb, Cs)
    float as = clamp(effAlpha, 0.0f, 1.0f);
    float ab = clamp(ba, 0.0f, 1.0f);
    float ao = as + ab * (1.0f - as);
    float3 premulOut = (1.0f - as) * ab * cb + (1.0f - ab) * as * cs + ab * as * blended;

    if (u.blendInGamma != 0 && ao > 1e-5f) {
        float3 straightLin = srgb_to_linear(premulOut / ao);
        return float4(straightLin * ao, ao);
    }
    return float4(premulOut, ao);
}
