#version 450
// KromaReverse Core — Vulkan GLSL 450 Fragment Shader: All 28 Photoshop Blend Modes
// Strict std140 UBO layout mirrors kroma::BlendUniforms (48 bytes) identically.

layout(location = 0) in vec2 vUV;
layout(location = 0) out vec4 outColor;

layout(set = 0, binding = 0) uniform sampler2D uBackdropTex;
layout(set = 0, binding = 1) uniform sampler2D uSourceTex;
layout(set = 0, binding = 2) uniform sampler2D uKnockoutTex;

layout(std140, set = 0, binding = 3) uniform BlendUniforms {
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
} u;

vec3 linearToSrgb(vec3 c) {
    c = clamp(c, 0.0, 1.0);
    return mix(1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, c * 12.92, lessThanEqual(c, vec3(0.0031308)));
}

vec3 srgbToLinear(vec3 c) {
    c = clamp(c, 0.0, 1.0);
    return mix(pow((c + 0.055) / 1.055, vec3(2.4)), c / 12.92, lessThanEqual(c, vec3(0.04045)));
}

float lum(vec3 c) { return dot(c, vec3(0.30, 0.59, 0.11)); }
float sat(vec3 c) { return max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b)); }

vec3 clipColor(vec3 c) {
    float l = lum(c);
    float n = min(c.r, min(c.g, c.b));
    float x = max(c.r, max(c.g, c.b));
    if (n < 0.0 && (l - n) > 1e-5) c = l + (((c - l) * l) / (l - n));
    if (x > 1.0 && (x - l) > 1e-5) c = l + (((c - l) * (1.0 - l)) / (x - l));
    return clamp(c, 0.0, 1.0);
}

vec3 setLum(vec3 c, float l) { return clipColor(c + (l - lum(c))); }

vec3 setSat(vec3 c, float s) {
    float cmin = min(c.r, min(c.g, c.b));
    float cmax = max(c.r, max(c.g, c.b));
    float span = cmax - cmin;
    if (span <= 1e-5) return vec3(0.0);
    return clamp(((c - cmin) * s) / span, 0.0, s);
}

float colorBurnCh(float b, float s) { return (b >= 1.0) ? 1.0 : ((s <= 1e-4) ? 0.0 : 1.0 - min(1.0, (1.0 - b) / s)); }
float colorDodgeCh(float b, float s) { return (b <= 0.0) ? 0.0 : ((s >= 0.9999) ? 1.0 : min(1.0, b / (1.0 - s))); }
float hardLightCh(float b, float s) { return (s <= 0.5) ? (2.0 * b * s) : (1.0 - 2.0 * (1.0 - b) * (1.0 - s)); }

// EXACT Adobe Photoshop Soft Light formula
float softLightPsCh(float b, float s) {
    if (s <= 0.5) return 2.0 * b * s + b * b * (1.0 - 2.0 * s);
    return 2.0 * b * (1.0 - s) + sqrt(max(b, 0.0)) * (2.0 * s - 1.0);
}

float vividLightCh(float b, float s) { return (s <= 0.5) ? colorBurnCh(b, 2.0 * s) : colorDodgeCh(b, 2.0 * (s - 0.5)); }
float pinLightCh(float b, float s) { return (s <= 0.5) ? min(b, 2.0 * s) : max(b, 2.0 * (s - 0.5)); }

float ignNoise(vec2 p, float seed) {
    return fract(52.9829189 * fract(dot(p + seed, vec2(0.06711056, 0.00583715))));
}

vec3 evaluateBlend(vec3 cb, vec3 cs, uint mode) {
    switch (mode) {
        case 0u:
        case 1u:
        case 2u:  return cs;
        case 3u:  return min(cb, cs);
        case 4u:  return cb * cs;
        case 5u:  return vec3(colorBurnCh(cb.r, cs.r), colorBurnCh(cb.g, cs.g), colorBurnCh(cb.b, cs.b));
        case 6u:  return clamp(cb + cs - 1.0, 0.0, 1.0);
        case 7u:  return (lum(cs) < lum(cb)) ? cs : cb;
        case 8u:  return max(cb, cs);
        case 9u:  return cb + cs - cb * cs;
        case 10u: return vec3(colorDodgeCh(cb.r, cs.r), colorDodgeCh(cb.g, cs.g), colorDodgeCh(cb.b, cs.b));
        case 11u: return clamp(cb + cs, 0.0, 1.0);
        case 12u: return (lum(cs) > lum(cb)) ? cs : cb;
        case 13u: return vec3(hardLightCh(cs.r, cb.r), hardLightCh(cs.g, cb.g), hardLightCh(cs.b, cb.b));
        case 14u: return vec3(softLightPsCh(cb.r, cs.r), softLightPsCh(cb.g, cs.g), softLightPsCh(cb.b, cs.b));
        case 15u: return vec3(hardLightCh(cb.r, cs.r), hardLightCh(cb.g, cs.g), hardLightCh(cb.b, cs.b));
        case 16u: return vec3(vividLightCh(cb.r, cs.r), vividLightCh(cb.g, cs.g), vividLightCh(cb.b, cs.b));
        case 17u: return clamp(cb + 2.0 * cs - 1.0, 0.0, 1.0);
        case 18u: return vec3(pinLightCh(cb.r, cs.r), pinLightCh(cb.g, cs.g), pinLightCh(cb.b, cs.b));
        case 19u: return step(vec3(1.0), cb + cs);
        case 20u: return abs(cb - cs);
        case 21u: return cb + cs - 2.0 * cb * cs;
        case 22u: return clamp(cb - cs, 0.0, 1.0);
        case 23u: return clamp(cb / max(cs, vec3(0.0001)), 0.0, 1.0);
        case 24u: return setLum(setSat(cs, sat(cb)), lum(cb));
        case 25u: return setLum(setSat(cb, sat(cs)), lum(cb));
        case 26u: return setLum(cs, lum(cb));
        case 27u: return setLum(cb, lum(cs));
        default:  return cs;
    }
}

void main() {
    vec4 bgRaw = texture(uBackdropTex, vUV);
    vec4 fgRaw = texture(uSourceTex, vUV);

    float ba = bgRaw.a;
    vec3 cb = (ba > 1e-5) ? (bgRaw.rgb / ba) : vec3(0.0);

    float sa = fgRaw.a;
    vec3 cs = (u.srcIsPremultiplied != 0u && sa > 1e-5) ? (fgRaw.rgb / sa) : fgRaw.rgb;

    if (u.blendInGamma != 0u) {
        cb = linearToSrgb(cb);
        cs = linearToSrgb(cs);
    }

    float effAlpha = sa * u.fillOpacity * u.layerOpacity;
    if (u.blendMode == 2u) {
        effAlpha = (ignNoise(gl_FragCoord.xy, u.dissolveSeed) < effAlpha) ? 1.0 : 0.0;
    }

    if (u.knockoutMode != 0u) {
        vec4 koBg = texture(uKnockoutTex, vUV);
        float ka = koBg.a;
        vec3 kRgb = (ka > 1e-5) ? (koBg.rgb / ka) : vec3(0.0);
        if (u.blendInGamma != 0u) kRgb = linearToSrgb(kRgb);
        cb = mix(cb, kRgb, clamp(effAlpha, 0.0, 1.0));
        ba = mix(ba, ka, clamp(effAlpha, 0.0, 1.0));
    }

    vec3 blended = evaluateBlend(clamp(cb, 0.0, 1.0), clamp(cs, 0.0, 1.0), u.blendMode);

    float as = clamp(effAlpha, 0.0, 1.0);
    float ab = clamp(ba, 0.0, 1.0);
    float ao = as + ab * (1.0 - as);
    vec3 premulOut = (1.0 - as) * ab * cb + (1.0 - ab) * as * cs + ab * as * blended;

    if (u.blendInGamma != 0u && ao > 1e-5) {
        outColor = vec4(srgbToLinear(premulOut / ao) * ao, ao);
    } else {
        outColor = vec4(premulOut, ao);
    }
}
