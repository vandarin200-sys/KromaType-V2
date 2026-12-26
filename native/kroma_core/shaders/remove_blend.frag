#version 450
// KromaReverse Core — Vulkan GLSL 450 Seam-Free Remove/Heal Composite & Marching Ants Overlay
// Mirrors shaders/remove_blend.metal and kroma::RemoveBlendUniforms (64 bytes std140).

layout(location = 0) in vec2 vUV;
layout(location = 0) out vec4 outColor;

layout(set = 0, binding = 0) uniform sampler2D uOrigTex;
layout(set = 0, binding = 1) uniform sampler2D uPatchTex;
layout(set = 0, binding = 2) uniform sampler2D uMaskTex;

layout(std140, set = 0, binding = 3) uniform RemoveBlendUniforms {
    vec2  texelSize;
    vec2  srcReticleUV;
    float timeSec;
    float featherPx;
    float lumMatchStrength;
    float chromaMatchStrength;
    float maskOverlayAlpha;
    float antDashPx;
    uint  flags;
    uint  pad0;
    vec4  overlayTint;
} u;

vec3 rgbToYcbcr(vec3 c) {
    float y  = dot(c, vec3(0.2126, 0.7152, 0.0722));
    float cb = (c.b - y) * 0.5389;
    float cr = (c.r - y) * 0.6350;
    return vec3(y, cb, cr);
}

vec3 ycbcrToRgb(vec3 ycc) {
    float r = ycc.x + 1.5748 * ycc.z;
    float b = ycc.x + 1.8556 * ycc.y;
    float g = ycc.x - 0.1873 * ycc.y - 0.4681 * ycc.z;
    return clamp(vec3(r, g, b), 0.0, 1.0);
}

void main() {
    vec4 orig = texture(uOrigTex, vUV);
    vec4 patchCol = texture(uPatchTex, vUV);
    float maskA = texture(uMaskTex, vUV).r;

    float ringPx = max(u.featherPx * 1.5, 4.0);
    vec3 origRing = vec3(0.0);
    vec3 patchRing = vec3(0.0);
    float ringW = 0.0;

    for (int i = 0; i < 8; ++i) {
        float ang = (6.2831853 * float(i)) / 8.0;
        vec2 uvS = vUV + vec2(cos(ang), sin(ang)) * ringPx * u.texelSize;
        float w = 1.0 - texture(uMaskTex, uvS).r;
        origRing += rgbToYcbcr(texture(uOrigTex, uvS).rgb) * w;
        patchRing += rgbToYcbcr(texture(uPatchTex, uvS).rgb) * w;
        ringW += w;
    }

    vec3 patchYcc = rgbToYcbcr(patchCol.rgb);
    if (ringW > 0.25) {
        vec3 delta = (origRing - patchRing) / ringW;
        patchYcc.x += delta.x * u.lumMatchStrength;
        patchYcc.yz += delta.yz * u.chromaMatchStrength;
    }
    vec3 harmonized = ycbcrToRgb(patchYcc);

    float blendA = smoothstep(0.0, 1.0, maskA);
    vec3 outRgb = mix(orig.rgb, harmonized, blendA);

    if ((u.flags & 1u) != 0u && maskA > 0.02) {
        outRgb = mix(outRgb, u.overlayTint.rgb, maskA * u.maskOverlayAlpha);
    }

    if ((u.flags & 2u) != 0u) {
        float mL = texture(uMaskTex, vUV + vec2(-u.texelSize.x, 0.0)).r;
        float mR = texture(uMaskTex, vUV + vec2( u.texelSize.x, 0.0)).r;
        float mT = texture(uMaskTex, vUV + vec2(0.0, -u.texelSize.y)).r;
        float mB = texture(uMaskTex, vUV + vec2(0.0,  u.texelSize.y)).r;
        if (abs(mR - mL) + abs(mB - mT) > 0.14) {
            float period = max(u.antDashPx, 6.0);
            float phase = fract((gl_FragCoord.x + gl_FragCoord.y) / period - u.timeSec * 1.4);
            float stripe = step(0.5, phase);
            outRgb = mix(vec3(0.05), vec3(0.95, 0.94, 0.90), stripe);
        }
    }

    if ((u.flags & 4u) != 0u) {
        vec2 dPx = (vUV - u.srcReticleUV) / max(u.texelSize, vec2(1e-6));
        float dist = length(dPx);
        float crossHit = step(abs(dPx.x), 0.75) * step(dist, 9.0) + step(abs(dPx.y), 0.75) * step(dist, 9.0);
        float ringHit = smoothstep(1.2, 0.0, abs(dist - 8.5));
        float reticle = clamp(crossHit + ringHit, 0.0, 1.0);
        if (reticle > 0.01) {
            outRgb = mix(outRgb, vec3(0.85, 0.61, 0.15), reticle * 0.9);
        }
    }

    outColor = vec4(outRgb, orig.a);
}
