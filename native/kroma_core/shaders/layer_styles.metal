// KromaReverse Core — Metal (MSL) Layer Style Kernels
// Includes: Separable Gaussian Blur, Dual-Kawase downsample, Alpha-SDF approximation
// for Inner/Outer Glow & Inside/Center/Outside Stroke, Drop/Inner Shadow with
// layerKnocksOutDropShadow, and Sobel Normal-Map Blinn-Phong Bevel & Emboss.

#include <metal_stdlib>
using namespace metal;

struct LayerStyleUniforms {
    float4 color;
    float4 secondColor;
    float2 offsetPx;
    float  radiusPx;
    float  spreadOrChoke;
    float  opacity;
    float  altitudeRad;
    float  azimuthRad;
    uint   effectType; // 0=DropShadow,1=InnerShadow,2=OuterGlow,3=InnerGlow,4=ColorOverlay,5=GradientOverlay,6=Stroke,7=BevelEmboss
    uint   blendMode;
    uint   strokePos;  // 0=Inside,1=Center,2=Outside
    uint   flags;      // bit0=layerKnocksOutDropShadow, bit1=invert
    uint   padAlign;   // keeps texelSize at offset 80
    float2 texelSize;
    float  depthStrength;
    float  pad0;
};

struct VertexOut {
    float4 position [[position]];
    float2 uv;
};

// 1D Separable Gaussian Blur (Horizontal / Vertical controlled via direction uniform)
fragment float4 style_gaussian_blur_fragment(
    VertexOut in [[stage_in]],
    texture2d<float> alphaTex [[texture(0)]],
    constant LayerStyleUniforms& u [[buffer(0)]],
    constant float2& direction [[buffer(1)]]
) {
    constexpr sampler s(filter::linear, address::clamp_to_edge);
    float sigma = max(u.radiusPx * 0.5f, 0.5f);
    int taps = clamp(int(ceil(sigma * 2.5f)), 1, 16);

    float accum = 0.0f;
    float weightSum = 0.0f;
    float2 stepUv = direction * u.texelSize;

    for (int i = -taps; i <= taps; ++i) {
        float x = float(i);
        float w = exp(-(x * x) / (2.0f * sigma * sigma));
        accum += alphaTex.sample(s, in.uv + stepUv * x).a * w;
        weightSum += w;
    }
    float blurred = accum / max(weightSum, 1e-5f);
    return float4(u.color.rgb * blurred, blurred);
}

// Fast Dual-Kawase Downsample pass for wide mobile glows (> 24px radius)
fragment float4 style_kawase_downsample_fragment(
    VertexOut in [[stage_in]],
    texture2d<float> srcTex [[texture(0)]],
    constant float2& texelSize [[buffer(0)]]
) {
    constexpr sampler s(filter::linear, address::clamp_to_edge);
    float2 hp = texelSize * 0.5f;
    float4 sum = srcTex.sample(s, in.uv) * 4.0f;
    sum += srcTex.sample(s, in.uv - hp);
    sum += srcTex.sample(s, in.uv + hp);
    sum += srcTex.sample(s, in.uv + float2(hp.x, -hp.y));
    sum += srcTex.sample(s, in.uv - float2(hp.x, -hp.y));
    return sum * 0.125f;
}

// Multi-ring Alpha SDF approximation for Stroke & Inner/Outer Glow
inline float alpha_sdf_coverage(texture2d<float> tex, sampler s, float2 uv, float2 texelSize, float radiusPx, bool searchSolid) {
    float maxDist = max(radiusPx, 1.0f);
    float minD = maxDist;
    const int angles = 12;
    for (int r = 1; r <= 4; ++r) {
        float frac = float(r) / 4.0f;
        float dist = maxDist * frac;
        for (int a = 0; a < angles; ++a) {
            float theta = (6.2831853f * float(a)) / float(angles);
            float2 offs = float2(cos(theta), sin(theta)) * dist * texelSize;
            float aSample = tex.sample(s, uv + offs).a;
            bool hit = searchSolid ? (aSample > 0.5f) : (aSample < 0.5f);
            if (hit) minD = min(minD, dist);
        }
    }
    return clamp(1.0f - minD / maxDist, 0.0f, 1.0f);
}

fragment float4 style_evaluate_fragment(
    VertexOut in [[stage_in]],
    texture2d<float> baseTex [[texture(0)]],
    texture2d<float> blurAlphaTex [[texture(1)]],
    constant LayerStyleUniforms& u [[buffer(0)]]
) {
    constexpr sampler s(filter::linear, address::clamp_to_edge);
    float4 base = baseTex.sample(s, in.uv);

    // 0: Drop Shadow (with layerKnocksOutDropShadow support)
    if (u.effectType == 0) {
        float shA = blurAlphaTex.sample(s, in.uv + u.offsetPx * u.texelSize).a;
        shA = smoothstep(0.0f, max(1.0f - u.spreadOrChoke, 0.05f), shA);
        if ((u.flags & 1u) != 0u) shA *= (1.0f - base.a);
        float a = clamp(shA * u.opacity, 0.0f, 1.0f);
        return float4(u.color.rgb * a, a);
    }

    // 1: Inner Shadow
    if (u.effectType == 1) {
        float shA = 1.0f - blurAlphaTex.sample(s, in.uv - u.offsetPx * u.texelSize).a;
        shA = smoothstep(0.0f, max(1.0f - u.spreadOrChoke, 0.05f), shA) * base.a;
        float a = clamp(shA * u.opacity, 0.0f, 1.0f);
        return float4(u.color.rgb * a, a);
    }

    // 2: Outer Glow
    if (u.effectType == 2) {
        float cov = alpha_sdf_coverage(baseTex, s, in.uv, u.texelSize, u.radiusPx, true) * (1.0f - base.a);
        float a = clamp(pow(cov, mix(2.2f, 0.7f, u.spreadOrChoke)) * u.opacity, 0.0f, 1.0f);
        return float4(u.color.rgb * a, a);
    }

    // 3: Inner Glow
    if (u.effectType == 3) {
        float cov = alpha_sdf_coverage(baseTex, s, in.uv, u.texelSize, u.radiusPx, false) * base.a;
        float a = clamp(cov * u.opacity, 0.0f, 1.0f);
        return float4(u.color.rgb * a, a);
    }

    // 4: Color Overlay
    if (u.effectType == 4) {
        float a = base.a * u.opacity;
        return float4(mix(base.rgb, u.color.rgb * base.a, u.opacity), base.a);
    }

    // 5: Gradient Overlay
    if (u.effectType == 5) {
        float2 dir = float2(cos(u.azimuthRad), sin(u.azimuthRad));
        float t = clamp(dot(in.uv - 0.5f, dir) + 0.5f, 0.0f, 1.0f);
        float3 grad = mix(u.color.rgb, u.secondColor.rgb, t);
        return float4(mix(base.rgb, grad * base.a, u.opacity), base.a);
    }

    // 6: Stroke (Inside / Center / Outside)
    if (u.effectType == 6) {
        float r = max(u.radiusPx, 1.0f);
        float edge = 0.0f;
        if (u.strokePos == 0) {         // Inside
            edge = alpha_sdf_coverage(baseTex, s, in.uv, u.texelSize, r, false) * base.a;
        } else if (u.strokePos == 2) {  // Outside
            edge = alpha_sdf_coverage(baseTex, s, in.uv, u.texelSize, r, true) * (1.0f - base.a);
        } else {                        // Center
            float halfR = r * 0.5f;
            float inside = alpha_sdf_coverage(baseTex, s, in.uv, u.texelSize, halfR, false) * base.a;
            float outside = alpha_sdf_coverage(baseTex, s, in.uv, u.texelSize, halfR, true) * (1.0f - base.a);
            edge = clamp(inside + outside, 0.0f, 1.0f);
        }
        float a = clamp(edge * u.opacity, 0.0f, 1.0f);
        return float4(u.color.rgb * a, a);
    }

    // 7: Bevel & Emboss — Sobel Alpha Normal-Map Blinn-Phong Lighting
    float2 ts = u.texelSize * max(u.radiusPx * 0.35f, 1.0f);
    float tl = baseTex.sample(s, in.uv + float2(-ts.x, -ts.y)).a;
    float tc = baseTex.sample(s, in.uv + float2( 0.0f, -ts.y)).a;
    float tr = baseTex.sample(s, in.uv + float2( ts.x, -ts.y)).a;
    float ml = baseTex.sample(s, in.uv + float2(-ts.x,  0.0f)).a;
    float mr = baseTex.sample(s, in.uv + float2( ts.x,  0.0f)).a;
    float bl = baseTex.sample(s, in.uv + float2(-ts.x,  ts.y)).a;
    float bc = baseTex.sample(s, in.uv + float2( 0.0f,  ts.y)).a;
    float br = baseTex.sample(s, in.uv + float2( ts.x,  ts.y)).a;

    float gx = (tr + 2.0f * mr + br) - (tl + 2.0f * ml + bl);
    float gy = (bl + 2.0f * bc + br) - (tl + 2.0f * tc + tr);
    float3 N = normalize(float3(-gx * u.depthStrength * 2.5f, -gy * u.depthStrength * 2.5f, 1.0f));
    float3 L = normalize(float3(
        cos(u.altitudeRad) * cos(u.azimuthRad),
        cos(u.altitudeRad) * sin(u.azimuthRad),
        sin(u.altitudeRad)
    ));
    float3 H = normalize(L + float3(0.0f, 0.0f, 1.0f));
    float ndl = dot(N, L);
    float spec = pow(max(dot(N, H), 0.0f), 16.0f);

    float hiAmt = clamp(max(ndl, 0.0f) * 0.65f + spec * 0.6f, 0.0f, 1.0f) * u.color.a * base.a;
    float shAmt = clamp(max(-ndl, 0.0f), 0.0f, 1.0f) * u.secondColor.a * base.a;
    float3 lit = base.rgb + u.color.rgb * hiAmt - u.secondColor.rgb * shAmt;
    return float4(clamp(lit, 0.0f, 1.0f), base.a);
}
