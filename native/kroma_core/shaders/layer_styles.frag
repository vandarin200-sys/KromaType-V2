#version 450
// KromaReverse Core — Vulkan GLSL 450 Layer Styles Shader
// Mirrors shaders/layer_styles.metal and kroma::LayerStyleUniforms (96 bytes std140).

layout(location = 0) in vec2 vUV;
layout(location = 0) out vec4 outColor;

layout(set = 0, binding = 0) uniform sampler2D uBaseTex;
layout(set = 0, binding = 1) uniform sampler2D uBlurAlphaTex;

layout(std140, set = 0, binding = 2) uniform LayerStyleUniforms {
    vec4  color;
    vec4  secondColor;
    vec2  offsetPx;
    float radiusPx;
    float spreadOrChoke;
    float opacity;
    float altitudeRad;
    float azimuthRad;
    uint  effectType;
    uint  blendMode;
    uint  strokePos;
    uint  flags;
    uint  padAlign;    // keeps texelSize at offset 80
    vec2  texelSize;
    float depthStrength;
    float pad0;
} u;

float alphaSdfCoverage(sampler2D tex, vec2 uv, vec2 texelSize, float radiusPx, bool searchSolid) {
    float maxDist = max(radiusPx, 1.0);
    float minD = maxDist;
    const int angles = 12;
    for (int r = 1; r <= 4; ++r) {
        float dist = maxDist * (float(r) / 4.0);
        for (int a = 0; a < angles; ++a) {
            float theta = (6.2831853 * float(a)) / float(angles);
            vec2 offs = vec2(cos(theta), sin(theta)) * dist * texelSize;
            float s = texture(tex, uv + offs).a;
            bool hit = searchSolid ? (s > 0.5) : (s < 0.5);
            if (hit) minD = min(minD, dist);
        }
    }
    return clamp(1.0 - minD / maxDist, 0.0, 1.0);
}

void main() {
    vec4 base = texture(uBaseTex, vUV);

    // 0: Drop Shadow
    if (u.effectType == 0u) {
        float shA = texture(uBlurAlphaTex, vUV + u.offsetPx * u.texelSize).a;
        shA = smoothstep(0.0, max(1.0 - u.spreadOrChoke, 0.05), shA);
        if ((u.flags & 1u) != 0u) shA *= (1.0 - base.a);
        float a = clamp(shA * u.opacity, 0.0, 1.0);
        outColor = vec4(u.color.rgb * a, a);
        return;
    }

    // 1: Inner Shadow
    if (u.effectType == 1u) {
        float shA = 1.0 - texture(uBlurAlphaTex, vUV - u.offsetPx * u.texelSize).a;
        shA = smoothstep(0.0, max(1.0 - u.spreadOrChoke, 0.05), shA) * base.a;
        float a = clamp(shA * u.opacity, 0.0, 1.0);
        outColor = vec4(u.color.rgb * a, a);
        return;
    }

    // 2: Outer Glow
    if (u.effectType == 2u) {
        float cov = alphaSdfCoverage(uBaseTex, vUV, u.texelSize, u.radiusPx, true) * (1.0 - base.a);
        float a = clamp(pow(cov, mix(2.2, 0.7, u.spreadOrChoke)) * u.opacity, 0.0, 1.0);
        outColor = vec4(u.color.rgb * a, a);
        return;
    }

    // 3: Inner Glow
    if (u.effectType == 3u) {
        float cov = alphaSdfCoverage(uBaseTex, vUV, u.texelSize, u.radiusPx, false) * base.a;
        float a = clamp(cov * u.opacity, 0.0, 1.0);
        outColor = vec4(u.color.rgb * a, a);
        return;
    }

    // 4: Color Overlay
    if (u.effectType == 4u) {
        outColor = vec4(mix(base.rgb, u.color.rgb * base.a, u.opacity), base.a);
        return;
    }

    // 5: Gradient Overlay
    if (u.effectType == 5u) {
        vec2 dir = vec2(cos(u.azimuthRad), sin(u.azimuthRad));
        float t = clamp(dot(vUV - 0.5, dir) + 0.5, 0.0, 1.0);
        vec3 grad = mix(u.color.rgb, u.secondColor.rgb, t);
        outColor = vec4(mix(base.rgb, grad * base.a, u.opacity), base.a);
        return;
    }

    // 6: Stroke (Inside / Center / Outside)
    if (u.effectType == 6u) {
        float r = max(u.radiusPx, 1.0);
        float edge = 0.0;
        if (u.strokePos == 0u) {
            edge = alphaSdfCoverage(uBaseTex, vUV, u.texelSize, r, false) * base.a;
        } else if (u.strokePos == 2u) {
            edge = alphaSdfCoverage(uBaseTex, vUV, u.texelSize, r, true) * (1.0 - base.a);
        } else {
            float halfR = r * 0.5;
            edge = clamp(
                alphaSdfCoverage(uBaseTex, vUV, u.texelSize, halfR, false) * base.a +
                alphaSdfCoverage(uBaseTex, vUV, u.texelSize, halfR, true) * (1.0 - base.a),
                0.0, 1.0
            );
        }
        float a = clamp(edge * u.opacity, 0.0, 1.0);
        outColor = vec4(u.color.rgb * a, a);
        return;
    }

    // 7: Bevel & Emboss (Sobel normal-map Blinn-Phong approximation)
    vec2 ts = u.texelSize * max(u.radiusPx * 0.35, 1.0);
    float tl = texture(uBaseTex, vUV + vec2(-ts.x, -ts.y)).a;
    float tc = texture(uBaseTex, vUV + vec2(  0.0, -ts.y)).a;
    float tr = texture(uBaseTex, vUV + vec2( ts.x, -ts.y)).a;
    float ml = texture(uBaseTex, vUV + vec2(-ts.x,   0.0)).a;
    float mr = texture(uBaseTex, vUV + vec2( ts.x,   0.0)).a;
    float bl = texture(uBaseTex, vUV + vec2(-ts.x,  ts.y)).a;
    float bc = texture(uBaseTex, vUV + vec2(  0.0,  ts.y)).a;
    float br = texture(uBaseTex, vUV + vec2( ts.x,  ts.y)).a;

    float gx = (tr + 2.0 * mr + br) - (tl + 2.0 * ml + bl);
    float gy = (bl + 2.0 * bc + br) - (tl + 2.0 * tc + tr);
    vec3 N = normalize(vec3(-gx * u.depthStrength * 2.5, -gy * u.depthStrength * 2.5, 1.0));
    vec3 L = normalize(vec3(
        cos(u.altitudeRad) * cos(u.azimuthRad),
        cos(u.altitudeRad) * sin(u.azimuthRad),
        sin(u.altitudeRad)
    ));
    vec3 H = normalize(L + vec3(0.0, 0.0, 1.0));
    float ndl = dot(N, L);
    float spec = pow(max(dot(N, H), 0.0), 16.0);

    float hiAmt = clamp(max(ndl, 0.0) * 0.65 + spec * 0.6, 0.0, 1.0) * u.color.a * base.a;
    float shAmt = clamp(max(-ndl, 0.0), 0.0, 1.0) * u.secondColor.a * base.a;
    vec3 lit = base.rgb + u.color.rgb * hiAmt - u.secondColor.rgb * shAmt;
    outColor = vec4(clamp(lit, 0.0, 1.0), base.a);
}
