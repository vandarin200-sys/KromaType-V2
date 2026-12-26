// KromaReverse Core — Metal (MSL) Seam-Free Remove/Heal Composite & Marching Ants Overlay
// Matches kroma::RemoveBlendUniforms (64 bytes) and shaders/remove_blend.frag identically.

#include <metal_stdlib>
using namespace metal;

struct RemoveBlendUniforms {
    float2 texelSize;
    float2 srcReticleUV;
    float  timeSec;
    float  featherPx;
    float  lumMatchStrength;
    float  chromaMatchStrength;
    float  maskOverlayAlpha;
    float  antDashPx;
    uint   flags;       // bit0: showMask, bit1: showAnts, bit2: showSourceReticle, bit3: linearSpace
    uint   pad0;
    float4 overlayTint; // Darkroom translucent safelight red
};

struct VertexOut {
    float4 position [[position]];
    float2 uv;
};

// Rec.709 RGB <-> YCbCr for independent luminance & chrominance harmonization
inline float3 rgb_to_ycbcr(float3 c) {
    float y  = dot(c, float3(0.2126f, 0.7152f, 0.0722f));
    float cb = (c.b - y) * 0.5389f;
    float cr = (c.r - y) * 0.6350f;
    return float3(y, cb, cr);
}

inline float3 ycbcr_to_rgb(float3 ycc) {
    float r = ycc.x + 1.5748f * ycc.z;
    float b = ycc.x + 1.8556f * ycc.y;
    float g = ycc.x - 0.1873f * ycc.y - 0.4681f * ycc.z;
    return clamp(float3(r, g, b), 0.0f, 1.0f);
}

fragment float4 remove_blend_fragment(
    VertexOut in [[stage_in]],
    texture2d<float> origTex [[texture(0)]],
    texture2d<float> patchTex [[texture(1)]],
    texture2d<float> maskTex [[texture(2)]],
    constant RemoveBlendUniforms& u [[buffer(0)]]
) {
    constexpr sampler s(filter::linear, address::clamp_to_edge);

    float4 orig = origTex.sample(s, in.uv);
    float4 patch = patchTex.sample(s, in.uv);
    float maskA = maskTex.sample(s, in.uv).r;

    // 1. Local boundary YCbCr luminance & chrominance harmonization (eliminates rectangular seam)
    float ringPx = max(u.featherPx * 1.5f, 4.0f);
    float3 origRing = float3(0.0f);
    float3 patchRing = float3(0.0f);
    float ringW = 0.0f;

    const int dirs = 8;
    for (int i = 0; i < dirs; ++i) {
        float ang = (6.2831853f * float(i)) / float(dirs);
        float2 uvS = in.uv + float2(cos(ang), sin(ang)) * ringPx * u.texelSize;
        float w = 1.0f - maskTex.sample(s, uvS).r;
        origRing += rgb_to_ycbcr(origTex.sample(s, uvS).rgb) * w;
        patchRing += rgb_to_ycbcr(patchTex.sample(s, uvS).rgb) * w;
        ringW += w;
    }

    float3 patchYcc = rgb_to_ycbcr(patch.rgb);
    if (ringW > 0.25f) {
        float3 delta = (origRing - patchRing) / ringW;
        patchYcc.x += delta.x * u.lumMatchStrength;
        patchYcc.yz += delta.yz * u.chromaMatchStrength;
    }
    float3 harmonized = ycbcr_to_rgb(patchYcc);

    // 2. Smooth feathered composite
    float blendA = smoothstep(0.0f, 1.0f, maskA);
    float3 outRgb = mix(orig.rgb, harmonized, blendA);

    // 3. Anti-"AI slop" thin translucent safelight-red overlay while editing remove mask
    if ((u.flags & 1u) != 0u && maskA > 0.02f) {
        float tintA = maskA * u.maskOverlayAlpha;
        outRgb = mix(outRgb, u.overlayTint.rgb, tintA);
    }

    // 4. Crisp anti-aliased marching ants along mask contour (0.5 isovalue)
    if ((u.flags & 2u) != 0u) {
        float mL = maskTex.sample(s, in.uv + float2(-u.texelSize.x, 0.0f)).r;
        float mR = maskTex.sample(s, in.uv + float2( u.texelSize.x, 0.0f)).r;
        float mT = maskTex.sample(s, in.uv + float2(0.0f, -u.texelSize.y)).r;
        float mB = maskTex.sample(s, in.uv + float2(0.0f,  u.texelSize.y)).r;
        float edge = abs(mR - mL) + abs(mB - mT);
        if (edge > 0.14f) {
            float period = max(u.antDashPx, 6.0f);
            float phase = fract((in.position.x + in.position.y) / period - u.timeSec * 1.4f);
            float stripe = step(0.5f, phase);
            outRgb = mix(float3(0.05f), float3(0.95f, 0.94f, 0.90f), stripe);
        }
    }

    // 5. Locked Source Reticle crosshair for Clone Stamp / Healing Brush
    if ((u.flags & 4u) != 0u) {
        float2 dPx = (in.uv - u.srcReticleUV) / max(u.texelSize, float2(1e-6f));
        float dist = length(dPx);
        float cross = step(abs(dPx.x), 0.75f) * step(dist, 9.0f) + step(abs(dPx.y), 0.75f) * step(dist, 9.0f);
        float ring = smoothstep(1.2f, 0.0f, abs(dist - 8.5f));
        float reticle = clamp(cross + ring, 0.0f, 1.0f);
        if (reticle > 0.01f) {
            outRgb = mix(outRgb, float3(0.85f, 0.61f, 0.15f), reticle * 0.9f);
        }
    }

    return float4(outRgb, orig.a);
}
