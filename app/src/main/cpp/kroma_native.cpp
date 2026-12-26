#include <jni.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>

namespace {

// Matches com.example.engine.model.BlendMode enum ordinals exactly (0..27).
enum BlendModeId : int32_t {
    BM_PASS_THROUGH = 0,
    BM_NORMAL       = 1,
    BM_DISSOLVE     = 2,
    BM_DARKEN       = 3,
    BM_MULTIPLY     = 4,
    BM_COLOR_BURN   = 5,
    BM_LINEAR_BURN  = 6,
    BM_DARKER_COLOR = 7,
    BM_LIGHTEN      = 8,
    BM_SCREEN       = 9,
    BM_COLOR_DODGE  = 10,
    BM_LINEAR_DODGE = 11,
    BM_LIGHTER_COLOR = 12,
    BM_OVERLAY      = 13,
    BM_SOFT_LIGHT   = 14,
    BM_HARD_LIGHT   = 15,
    BM_VIVID_LIGHT  = 16,
    BM_LINEAR_LIGHT = 17,
    BM_PIN_LIGHT    = 18,
    BM_HARD_MIX     = 19,
    BM_DIFFERENCE   = 20,
    BM_EXCLUSION    = 21,
    BM_SUBTRACT     = 22,
    BM_DIVIDE       = 23,
    BM_HUE          = 24,
    BM_SATURATION   = 25,
    BM_COLOR        = 26,
    BM_LUMINOSITY   = 27
};

inline float clamp01(float v) {
    return v < 0.0f ? 0.0f : (v > 1.0f ? 1.0f : v);
}

inline int clampInt(int v, int lo, int hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

inline int32_t packArgb(float a, float r, float g, float b) {
    const uint32_t ia = static_cast<uint32_t>(clamp01(a) * 255.0f);
    const uint32_t ir = static_cast<uint32_t>(clamp01(r) * 255.0f);
    const uint32_t ig = static_cast<uint32_t>(clamp01(g) * 255.0f);
    const uint32_t ib = static_cast<uint32_t>(clamp01(b) * 255.0f);
    return static_cast<int32_t>((ia << 24) | (ir << 16) | (ig << 8) | ib);
}

inline float hashNoise(int32_t x, int32_t y) {
    uint32_t h = static_cast<uint32_t>(x) * 374761393u + static_cast<uint32_t>(y) * 668265263u;
    h = (h ^ (h >> 13u)) * 1274126177u;
    h = h ^ (h >> 16u);
    return (static_cast<float>(h & 0xFFFFu) / 32767.5f) - 1.0f;
}

inline float lum(float r, float g, float b) {
    return 0.3f * r + 0.59f * g + 0.11f * b;
}

inline float sat(float r, float g, float b) {
    const float mx = std::max(r, std::max(g, b));
    const float mn = std::min(r, std::min(g, b));
    return mx - mn;
}

inline float burn(float b, float s) {
    if (b >= 1.0f) return 1.0f;
    if (s <= 0.001f) return 0.0f;
    return 1.0f - std::min(1.0f, (1.0f - b) / s);
}

inline float dodge(float b, float s) {
    if (b <= 0.0f) return 0.0f;
    if (s >= 0.999f) return 1.0f;
    return std::min(1.0f, b / (1.0f - s));
}

inline float hardLight(float b, float s) {
    if (s <= 0.5f) return clamp01(2.0f * b * s);
    return clamp01(1.0f - 2.0f * (1.0f - b) * (1.0f - s));
}

inline float softLight(float b, float s) {
    if (s <= 0.5f) {
        return clamp01(b - (1.0f - 2.0f * s) * b * (1.0f - b));
    }
    const float d = (b <= 0.25f) ? (((16.0f * b - 12.0f) * b + 4.0f) * b) : std::sqrt(b);
    return clamp01(b + (2.0f * s - 1.0f) * (d - b));
}

inline float vividLight(float b, float s) {
    return (s <= 0.5f) ? burn(b, 2.0f * s) : dodge(b, 2.0f * (s - 0.5f));
}

inline float pinLight(float b, float s) {
    return (s <= 0.5f) ? std::min(b, 2.0f * s) : std::max(b, 2.0f * (s - 0.5f));
}

inline void setLum(float r, float g, float b, float l, float& or_, float& og, float& ob) {
    const float d = l - lum(r, g, b);
    float rr = r + d;
    float gg = g + d;
    float bb = b + d;
    const float newL = lum(rr, gg, bb);
    const float minC = std::min(rr, std::min(gg, bb));
    const float maxC = std::max(rr, std::max(gg, bb));
    if (minC < 0.0f && (newL - minC) > 1e-4f) {
        const float scale = newL / (newL - minC);
        rr = newL + (rr - newL) * scale;
        gg = newL + (gg - newL) * scale;
        bb = newL + (bb - newL) * scale;
    }
    if (maxC > 1.0f && (maxC - newL) > 1e-4f) {
        const float scale = (1.0f - newL) / (maxC - newL);
        rr = newL + (rr - newL) * scale;
        gg = newL + (gg - newL) * scale;
        bb = newL + (bb - newL) * scale;
    }
    or_ = clamp01(rr);
    og = clamp01(gg);
    ob = clamp01(bb);
}

// Zero-allocation channel sort for W3C setSat.
inline void setSat(float r, float g, float b, float s, float& or_, float& og, float& ob) {
    float c[3] = {r, g, b};
    int i0 = 0, i1 = 1, i2 = 2;
    if (c[i0] > c[i1]) std::swap(i0, i1);
    if (c[i1] > c[i2]) std::swap(i1, i2);
    if (c[i0] > c[i1]) std::swap(i0, i1);

    if (c[i2] > c[i0]) {
        c[i1] = ((c[i1] - c[i0]) * s) / (c[i2] - c[i0]);
        c[i2] = s;
    } else {
        c[i1] = 0.0f;
        c[i2] = 0.0f;
    }
    c[i0] = 0.0f;
    or_ = c[0];
    og = c[1];
    ob = c[2];
}

inline void applyBlend(
    float br, float bg, float bb,
    float sr, float sg, float sb,
    int32_t mode,
    int32_t pixelSeed,
    float& or_, float& og, float& ob
) {
    switch (mode) {
        case BM_NORMAL:
        case BM_PASS_THROUGH:
            or_ = sr; og = sg; ob = sb;
            return;
        case BM_DISSOLVE:
            if (hashNoise(pixelSeed, 17) > 0.0f) { or_ = sr; og = sg; ob = sb; }
            else { or_ = br; og = bg; ob = bb; }
            return;
        case BM_DARKEN:
            or_ = std::min(br, sr); og = std::min(bg, sg); ob = std::min(bb, sb);
            return;
        case BM_MULTIPLY:
            or_ = br * sr; og = bg * sg; ob = bb * sb;
            return;
        case BM_COLOR_BURN:
            or_ = burn(br, sr); og = burn(bg, sg); ob = burn(bb, sb);
            return;
        case BM_LINEAR_BURN:
            or_ = clamp01(br + sr - 1.0f); og = clamp01(bg + sg - 1.0f); ob = clamp01(bb + sb - 1.0f);
            return;
        case BM_DARKER_COLOR:
            if (lum(sr, sg, sb) < lum(br, bg, bb)) { or_ = sr; og = sg; ob = sb; }
            else { or_ = br; og = bg; ob = bb; }
            return;
        case BM_LIGHTEN:
            or_ = std::max(br, sr); og = std::max(bg, sg); ob = std::max(bb, sb);
            return;
        case BM_SCREEN:
            or_ = br + sr - br * sr; og = bg + sg - bg * sg; ob = bb + sb - bb * sb;
            return;
        case BM_COLOR_DODGE:
            or_ = dodge(br, sr); og = dodge(bg, sg); ob = dodge(bb, sb);
            return;
        case BM_LINEAR_DODGE:
            or_ = clamp01(br + sr); og = clamp01(bg + sg); ob = clamp01(bb + sb);
            return;
        case BM_LIGHTER_COLOR:
            if (lum(sr, sg, sb) > lum(br, bg, bb)) { or_ = sr; og = sg; ob = sb; }
            else { or_ = br; og = bg; ob = bb; }
            return;
        case BM_OVERLAY:
            or_ = hardLight(sr, br); og = hardLight(sg, bg); ob = hardLight(sb, bb);
            return;
        case BM_SOFT_LIGHT:
            or_ = softLight(br, sr); og = softLight(bg, sg); ob = softLight(bb, sb);
            return;
        case BM_HARD_LIGHT:
            or_ = hardLight(br, sr); og = hardLight(sg, bg); ob = hardLight(sb, bb);
            return;
        case BM_VIVID_LIGHT:
            or_ = vividLight(br, sr); og = vividLight(bg, sg); ob = vividLight(bb, sb);
            return;
        case BM_LINEAR_LIGHT:
            or_ = clamp01(br + 2.0f * sr - 1.0f);
            og = clamp01(bg + 2.0f * sg - 1.0f);
            ob = clamp01(bb + 2.0f * sb - 1.0f);
            return;
        case BM_PIN_LIGHT:
            or_ = pinLight(br, sr); og = pinLight(bg, sg); ob = pinLight(bb, sb);
            return;
        case BM_HARD_MIX:
            or_ = (br + sr >= 1.0f) ? 1.0f : 0.0f;
            og = (bg + sg >= 1.0f) ? 1.0f : 0.0f;
            ob = (bb + sb >= 1.0f) ? 1.0f : 0.0f;
            return;
        case BM_DIFFERENCE:
            or_ = std::fabs(br - sr); og = std::fabs(bg - sg); ob = std::fabs(bb - sb);
            return;
        case BM_EXCLUSION:
            or_ = br + sr - 2.0f * br * sr;
            og = bg + sg - 2.0f * bg * sg;
            ob = bb + sb - 2.0f * bb * sb;
            return;
        case BM_SUBTRACT:
            or_ = clamp01(br - sr); og = clamp01(bg - sg); ob = clamp01(bb - sb);
            return;
        case BM_DIVIDE:
            or_ = (sr <= 0.001f) ? 1.0f : clamp01(br / sr);
            og = (sg <= 0.001f) ? 1.0f : clamp01(bg / sg);
            ob = (sb <= 0.001f) ? 1.0f : clamp01(bb / sb);
            return;
        case BM_HUE: {
            float tr, tg, tb;
            setSat(sr, sg, sb, sat(br, bg, bb), tr, tg, tb);
            setLum(tr, tg, tb, lum(br, bg, bb), or_, og, ob);
            return;
        }
        case BM_SATURATION: {
            float tr, tg, tb;
            setSat(br, bg, bb, sat(sr, sg, sb), tr, tg, tb);
            setLum(tr, tg, tb, lum(br, bg, bb), or_, og, ob);
            return;
        }
        case BM_COLOR:
            setLum(sr, sg, sb, lum(br, bg, bb), or_, og, ob);
            return;
        case BM_LUMINOSITY:
            setLum(br, bg, bb, lum(sr, sg, sb), or_, og, ob);
            return;
        default:
            or_ = sr; og = sg; ob = sb;
            return;
    }
}

inline float computeBlendIfAlpha(
    float srcLuma,
    float dstLuma,
    float thisBlack,
    float thisWhite,
    float underBlack,
    float underWhite,
    float feather
) {
    const float f = feather < 0.01f ? 0.01f : feather;
    float a = 1.0f;
    if (thisBlack > 0.005f) {
        a *= clamp01((srcLuma - thisBlack) / f);
    }
    if (thisWhite < 0.995f) {
        a *= clamp01((thisWhite - srcLuma) / f);
    }
    if (underBlack > 0.005f) {
        a *= clamp01((dstLuma - underBlack) / f);
    }
    if (underWhite < 0.995f) {
        a *= clamp01((underWhite - dstLuma) / f);
    }
    return clamp01(a);
}

inline float applyTonality(float v, float shadows, float highlights, float contrast, float contrastFactor) {
    float c = v;
    if (highlights != 0.0f || shadows != 0.0f) {
        const float oneMinus = 1.0f - c;
        const float s = oneMinus * oneMinus;
        const float hi = c * c;
        c = clamp01(c + shadows * s * 0.35f + highlights * hi * 0.35f);
    }
    if (contrast != 0.0f) {
        c = clamp01((c - 0.5f) * contrastFactor + 0.5f);
    }
    return c;
}

inline float fetchLut3D(const float* data, int32_t dataLen, int32_t size, int32_t ri, int32_t gi, int32_t bi, int32_t ch) {
    const int32_t idx = ((bi * size + gi) * size + ri) * 3 + ch;
    return (idx >= 0 && idx < dataLen) ? data[idx] : 0.0f;
}

inline void sampleLut3D(
    const float* data,
    int32_t dataLen,
    int32_t size,
    float minR, float minG, float minB,
    float maxR, float maxG, float maxB,
    float r, float g, float b,
    float& outR, float& outG, float& outB
) {
    const int32_t maxIdx = std::max(1, size - 1);
    const float spanR = std::max(1e-5f, maxR - minR);
    const float spanG = std::max(1e-5f, maxG - minG);
    const float spanB = std::max(1e-5f, maxB - minB);

    const float nr = clamp01((r - minR) / spanR) * static_cast<float>(maxIdx);
    const float ng = clamp01((g - minG) / spanG) * static_cast<float>(maxIdx);
    const float nb = clamp01((b - minB) / spanB) * static_cast<float>(maxIdx);

    const int32_t r0 = clampInt(static_cast<int32_t>(nr), 0, maxIdx);
    const int32_t g0 = clampInt(static_cast<int32_t>(ng), 0, maxIdx);
    const int32_t b0 = clampInt(static_cast<int32_t>(nb), 0, maxIdx);
    const int32_t r1 = std::min(r0 + 1, maxIdx);
    const int32_t g1 = std::min(g0 + 1, maxIdx);
    const int32_t b1 = std::min(b0 + 1, maxIdx);

    const float fr = nr - static_cast<float>(r0);
    const float fg = ng - static_cast<float>(g0);
    const float fb = nb - static_cast<float>(b0);

    float out[3];
    for (int32_t ch = 0; ch < 3; ++ch) {
        const float c000 = fetchLut3D(data, dataLen, size, r0, g0, b0, ch);
        const float c100 = fetchLut3D(data, dataLen, size, r1, g0, b0, ch);
        const float c010 = fetchLut3D(data, dataLen, size, r0, g1, b0, ch);
        const float c110 = fetchLut3D(data, dataLen, size, r1, g1, b0, ch);
        const float c001 = fetchLut3D(data, dataLen, size, r0, g0, b1, ch);
        const float c101 = fetchLut3D(data, dataLen, size, r1, g0, b1, ch);
        const float c011 = fetchLut3D(data, dataLen, size, r0, g1, b1, ch);
        const float c111 = fetchLut3D(data, dataLen, size, r1, g1, b1, ch);

        const float c00 = c000 + (c100 - c000) * fr;
        const float c10 = c010 + (c110 - c010) * fr;
        const float c01 = c001 + (c101 - c001) * fr;
        const float c11 = c011 + (c111 - c011) * fr;
        const float c0 = c00 + (c01 - c00) * fb;
        const float c1 = c10 + (c11 - c10) * fb;
        out[ch] = clamp01(c0 + (c1 - c0) * fg);
    }
    outR = out[0];
    outG = out[1];
    outB = out[2];
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_example_engine_shader_NativePixelEngine_nativeVersion(JNIEnv* env, jobject /* thiz */) {
    return env->NewStringUTF("KromaNative C++20 v1.0");
}

JNIEXPORT void JNICALL
Java_com_example_engine_shader_NativePixelEngine_nativeBlendConstant(
    JNIEnv* env,
    jobject /* thiz */,
    jintArray accumArr,
    jint count,
    jfloat sr,
    jfloat sg,
    jfloat sb,
    jfloat opacity,
    jint blendModeOrdinal,
    jfloatArray maskArr
) {
    if (accumArr == nullptr || count <= 0) return;
    const jsize accumLen = env->GetArrayLength(accumArr);
    const int32_t n = std::min(static_cast<int32_t>(accumLen), count);
    const bool useMask = (maskArr != nullptr && env->GetArrayLength(maskArr) >= n);

    jint* accum = static_cast<jint*>(env->GetPrimitiveArrayCritical(accumArr, nullptr));
    if (accum == nullptr) return;

    jfloat* mask = useMask ? static_cast<jfloat*>(env->GetPrimitiveArrayCritical(maskArr, nullptr)) : nullptr;

    constexpr float inv255 = 1.0f / 255.0f;
    for (int32_t i = 0; i < n; ++i) {
        const float m = (mask != nullptr) ? mask[i] : 1.0f;
        const float a = opacity * m;
        if (a <= 0.001f) continue;

        const uint32_t bg = static_cast<uint32_t>(accum[i]);
        const float ba = ((bg >> 24u) & 0xFFu) * inv255;
        const float br = ((bg >> 16u) & 0xFFu) * inv255;
        const float bgr = ((bg >> 8u) & 0xFFu) * inv255;
        const float bb = (bg & 0xFFu) * inv255;

        float or_, og, ob;
        if (ba <= 0.001f) {
            or_ = sr; og = sg; ob = sb;
        } else {
            applyBlend(br, bgr, bb, sr, sg, sb, blendModeOrdinal, i, or_, og, ob);
        }
        const float rr = br + (or_ - br) * a;
        const float rg = bgr + (og - bgr) * a;
        const float rb = bb + (ob - bb) * a;
        const float ra = std::max(ba, a);
        accum[i] = packArgb(ra, rr, rg, rb);
    }

    if (mask != nullptr) env->ReleasePrimitiveArrayCritical(maskArr, mask, JNI_ABORT);
    env->ReleasePrimitiveArrayCritical(accumArr, accum, 0);
}

JNIEXPORT void JNICALL
Java_com_example_engine_shader_NativePixelEngine_nativeBlendBitmap(
    JNIEnv* env,
    jobject /* thiz */,
    jintArray accumArr,
    jint w,
    jint h,
    jintArray srcArr,
    jint srcW,
    jint srcH,
    jint ox,
    jint oy,
    jfloat opacity,
    jint blendModeOrdinal,
    jfloatArray maskArr,
    jboolean clippedToBelow,
    jboolean hasBlendIf,
    jfloat thisBlack,
    jfloat thisWhite,
    jfloat underBlack,
    jfloat underWhite,
    jfloat feather
) {
    if (accumArr == nullptr || srcArr == nullptr || w <= 0 || h <= 0 || srcW <= 0 || srcH <= 0) return;
    const int64_t totalDst = static_cast<int64_t>(w) * h;
    const int64_t totalSrc = static_cast<int64_t>(srcW) * srcH;
    if (env->GetArrayLength(accumArr) < totalDst || env->GetArrayLength(srcArr) < totalSrc) return;
    const bool useMask = (maskArr != nullptr && env->GetArrayLength(maskArr) >= totalDst);

    jint* accum = static_cast<jint*>(env->GetPrimitiveArrayCritical(accumArr, nullptr));
    if (accum == nullptr) return;
    jint* src = static_cast<jint*>(env->GetPrimitiveArrayCritical(srcArr, nullptr));
    if (src == nullptr) {
        env->ReleasePrimitiveArrayCritical(accumArr, accum, JNI_ABORT);
        return;
    }

    jfloat* mask = useMask ? static_cast<jfloat*>(env->GetPrimitiveArrayCritical(maskArr, nullptr)) : nullptr;

    constexpr float inv255 = 1.0f / 255.0f;
    const bool clip = (clippedToBelow == JNI_TRUE);
    const bool blendIf = (hasBlendIf == JNI_TRUE);

    const int32_t yStart = std::max(0, oy);
    const int32_t yEnd = std::min(h, oy + srcH);
    const int32_t xStart = std::max(0, ox);
    const int32_t xEnd = std::min(w, ox + srcW);

    for (int32_t y = yStart; y < yEnd; ++y) {
        const int32_t sy = y - oy;
        const int32_t rowOff = y * w;
        const int32_t srcRow = sy * srcW;
        for (int32_t x = xStart; x < xEnd; ++x) {
            const int32_t sx = x - ox;
            const int32_t i = rowOff + x;
            const uint32_t fg = static_cast<uint32_t>(src[srcRow + sx]);
            const float fgA = ((fg >> 24u) & 0xFFu) * inv255;
            if (fgA <= 0.001f) continue;

            const uint32_t bg = static_cast<uint32_t>(accum[i]);
            const float ba = ((bg >> 24u) & 0xFFu) * inv255;
            if (clip && ba <= 0.001f) continue;

            const float m = (mask != nullptr) ? mask[i] : 1.0f;
            const float sr = ((fg >> 16u) & 0xFFu) * inv255;
            const float sg = ((fg >> 8u) & 0xFFu) * inv255;
            const float sb = (fg & 0xFFu) * inv255;
            const float br = ((bg >> 16u) & 0xFFu) * inv255;
            const float bgr = ((bg >> 8u) & 0xFFu) * inv255;
            const float bb = (bg & 0xFFu) * inv255;

            float blendIfA = 1.0f;
            if (blendIf) {
                const float srcLum = 0.2126f * sr + 0.7152f * sg + 0.0722f * sb;
                const float dstLum = 0.2126f * br + 0.7152f * bgr + 0.0722f * bb;
                blendIfA = computeBlendIfAlpha(srcLum, dstLum, thisBlack, thisWhite, underBlack, underWhite, feather);
            }

            const float a = clamp01(fgA * opacity * m * blendIfA);
            if (a <= 0.001f) continue;

            if (ba <= 0.001f) {
                accum[i] = packArgb(a, sr, sg, sb);
                continue;
            }
            float or_, og, ob;
            applyBlend(br, bgr, bb, sr, sg, sb, blendModeOrdinal, i, or_, og, ob);
            const float outR = br + (or_ - br) * a;
            const float outG = bgr + (og - bgr) * a;
            const float outB = bb + (ob - bb) * a;
            const float outA = ba + a * (1.0f - ba);
            accum[i] = packArgb(outA, outR, outG, outB);
        }
    }

    if (mask != nullptr) env->ReleasePrimitiveArrayCritical(maskArr, mask, JNI_ABORT);
    env->ReleasePrimitiveArrayCritical(srcArr, src, JNI_ABORT);
    env->ReleasePrimitiveArrayCritical(accumArr, accum, 0);
}

JNIEXPORT void JNICALL
Java_com_example_engine_shader_NativePixelEngine_nativeApplyAdjustment(
    JNIEnv* env,
    jobject /* thiz */,
    jintArray accumArr,
    jint w,
    jint h,
    jfloatArray rgbLutArr,
    jfloatArray rLutArr,
    jfloatArray gLutArr,
    jfloatArray bLutArr,
    jfloat layerOpacity,
    jfloat expGain,
    jfloat contrast,
    jfloat contrastFactor,
    jfloat shadows,
    jfloat highlights,
    jfloat temperature,
    jfloat tint,
    jfloat vibrance,
    jfloat saturation,
    jboolean blackAndWhite,
    jboolean invert,
    jfloat grain,
    jfloat vignette,
    jfloatArray maskArr,
    jfloatArray lut3dDataArr,
    jint lut3dSize,
    jfloat lutMinR, jfloat lutMinG, jfloat lutMinB,
    jfloat lutMaxR, jfloat lutMaxG, jfloat lutMaxB,
    jfloat lutIntensity
) {
    if (accumArr == nullptr || rgbLutArr == nullptr || rLutArr == nullptr || gLutArr == nullptr || bLutArr == nullptr) return;
    if (w <= 0 || h <= 0) return;
    const int64_t total = static_cast<int64_t>(w) * h;
    if (env->GetArrayLength(accumArr) < total) return;
    if (env->GetArrayLength(rgbLutArr) < 256 || env->GetArrayLength(rLutArr) < 256 ||
        env->GetArrayLength(gLutArr) < 256 || env->GetArrayLength(bLutArr) < 256) return;

    const bool useMask = (maskArr != nullptr && env->GetArrayLength(maskArr) >= total);
    const bool useLut3d = (lut3dDataArr != nullptr && lut3dSize >= 2 && lutIntensity > 0.001f);
    const int32_t lut3dLen = useLut3d ? static_cast<int32_t>(env->GetArrayLength(lut3dDataArr)) : 0;

    jfloat rgbLut[256], rLut[256], gLut[256], bLut[256];
    env->GetFloatArrayRegion(rgbLutArr, 0, 256, rgbLut);
    env->GetFloatArrayRegion(rLutArr, 0, 256, rLut);
    env->GetFloatArrayRegion(gLutArr, 0, 256, gLut);
    env->GetFloatArrayRegion(bLutArr, 0, 256, bLut);

    jint* accum = static_cast<jint*>(env->GetPrimitiveArrayCritical(accumArr, nullptr));
    if (accum == nullptr) return;

    jfloat* mask = useMask ? static_cast<jfloat*>(env->GetPrimitiveArrayCritical(maskArr, nullptr)) : nullptr;
    jfloat* lut3d = useLut3d ? static_cast<jfloat*>(env->GetPrimitiveArrayCritical(lut3dDataArr, nullptr)) : nullptr;

    constexpr float inv255 = 1.0f / 255.0f;
    const float halfW = w * 0.5f;
    const float halfH = h * 0.5f;
    const float invMaxDist = 1.0f / std::max(1.0f, std::sqrt(halfW * halfW + halfH * halfH));
    const float lutK = clamp01(lutIntensity);
    const bool bw = (blackAndWhite == JNI_TRUE);
    const bool inv = (invert == JNI_TRUE);
    const float tempR = temperature * 0.11f + tint * 0.04f;
    const float tintG = -tint * 0.08f;
    const float tempB = -temperature * 0.11f + tint * 0.04f;

    for (int32_t y = 0; y < h; ++y) {
        const float dy = static_cast<float>(y) - halfH;
        const int32_t rowOff = y * w;
        for (int32_t x = 0; x < w; ++x) {
            const int32_t i = rowOff + x;
            const uint32_t px = static_cast<uint32_t>(accum[i]);
            const float a = ((px >> 24u) & 0xFFu) * inv255;
            if (a <= 0.001f) continue;

            const float m = (mask != nullptr) ? mask[i] : 1.0f;
            const float eff = clamp01(layerOpacity * m);
            if (eff <= 0.001f) continue;

            const float origR = ((px >> 16u) & 0xFFu) * inv255;
            const float origG = ((px >> 8u) & 0xFFu) * inv255;
            const float origB = (px & 0xFFu) * inv255;

            const float tr = applyTonality(clamp01(origR * expGain), shadows, highlights, contrast, contrastFactor);
            const float tg = applyTonality(clamp01(origG * expGain), shadows, highlights, contrast, contrastFactor);
            const float tb = applyTonality(clamp01(origB * expGain), shadows, highlights, contrast, contrastFactor);

            const float rCh = rLut[clampInt(static_cast<int>(tr * 255.0f), 0, 255)];
            const float gCh = gLut[clampInt(static_cast<int>(tg * 255.0f), 0, 255)];
            const float bCh = bLut[clampInt(static_cast<int>(tb * 255.0f), 0, 255)];

            float r = rgbLut[clampInt(static_cast<int>(clamp01(rCh + tempR) * 255.0f), 0, 255)];
            float g = rgbLut[clampInt(static_cast<int>(clamp01(gCh + tintG) * 255.0f), 0, 255)];
            float b = rgbLut[clampInt(static_cast<int>(clamp01(bCh + tempB) * 255.0f), 0, 255)];

            if (lut3d != nullptr) {
                float lr, lg, lb;
                sampleLut3D(lut3d, lut3dLen, lut3dSize, lutMinR, lutMinG, lutMinB, lutMaxR, lutMaxG, lutMaxB, r, g, b, lr, lg, lb);
                r += (lr - r) * lutK;
                g += (lg - g) * lutK;
                b += (lb - b) * lutK;
            }

            const float luma = 0.2126f * r + 0.7152f * g + 0.0722f * b;
            if (bw) {
                r = luma; g = luma; b = luma;
            } else {
                if (vibrance != 0.0f) {
                    const float maxC = std::max(r, std::max(g, b));
                    const float minC = std::min(r, std::min(g, b));
                    const float vibFactor = 1.0f + vibrance * (1.0f - (maxC - minC)) * 0.85f;
                    r = clamp01(luma + (r - luma) * vibFactor);
                    g = clamp01(luma + (g - luma) * vibFactor);
                    b = clamp01(luma + (b - luma) * vibFactor);
                }
                if (saturation != 0.0f) {
                    const float satFactor = std::max(0.0f, 1.0f + saturation);
                    r = clamp01(luma + (r - luma) * satFactor);
                    g = clamp01(luma + (g - luma) * satFactor);
                    b = clamp01(luma + (b - luma) * satFactor);
                }
            }

            if (inv) {
                r = 1.0f - r; g = 1.0f - g; b = 1.0f - b;
            }

            if (grain > 0.001f) {
                const float n = hashNoise(x, y) * grain * 0.14f;
                r = clamp01(r + n);
                g = clamp01(g + n);
                b = clamp01(b + n);
            }

            if (vignette > 0.001f) {
                const float dx = static_cast<float>(x) - halfW;
                const float distNorm = std::sqrt(dx * dx + dy * dy) * invMaxDist;
                const float vig = std::clamp(1.0f - (distNorm * distNorm * vignette * 0.72f), 0.18f, 1.0f);
                r *= vig; g *= vig; b *= vig;
            }

            const float outR = origR + (r - origR) * eff;
            const float outG = origG + (g - origG) * eff;
            const float outB = origB + (b - origB) * eff;
            accum[i] = packArgb(a, outR, outG, outB);
        }
    }

    if (lut3d != nullptr) env->ReleasePrimitiveArrayCritical(lut3dDataArr, lut3d, JNI_ABORT);
    if (mask != nullptr) env->ReleasePrimitiveArrayCritical(maskArr, mask, JNI_ABORT);
    env->ReleasePrimitiveArrayCritical(accumArr, accum, 0);
}

JNIEXPORT void JNICALL
Java_com_example_engine_shader_NativePixelEngine_nativeComputeHistogram(
    JNIEnv* env,
    jobject /* thiz */,
    jintArray pixelsArr,
    jint count,
    jint step,
    jfloatArray outBinsArr,
    jint bins
) {
    if (pixelsArr == nullptr || outBinsArr == nullptr || count <= 0 || bins <= 0) return;
    const int32_t safeStep = std::max(1, step);
    const int32_t n = std::min(count, static_cast<int32_t>(env->GetArrayLength(pixelsArr)));
    const int32_t bCount = std::min(bins, static_cast<int32_t>(env->GetArrayLength(outBinsArr)));

    jint* pixels = static_cast<jint*>(env->GetPrimitiveArrayCritical(pixelsArr, nullptr));
    if (pixels == nullptr) return;
    jfloat* outBins = static_cast<jfloat*>(env->GetPrimitiveArrayCritical(outBinsArr, nullptr));
    if (outBins == nullptr) {
        env->ReleasePrimitiveArrayCritical(pixelsArr, pixels, JNI_ABORT);
        return;
    }

    std::memset(outBins, 0, static_cast<size_t>(bCount) * sizeof(float));
    float maxVal = 1.0f;
    constexpr float inv255 = 1.0f / 255.0f;
    const float binScale = static_cast<float>(bCount - 1);

    for (int32_t i = 0; i < n; i += safeStep) {
        const uint32_t px = static_cast<uint32_t>(pixels[i]);
        const float r = static_cast<float>((px >> 16u) & 0xFFu);
        const float g = static_cast<float>((px >> 8u) & 0xFFu);
        const float b = static_cast<float>(px & 0xFFu);
        const float luma = (0.299f * r + 0.587f * g + 0.114f * b) * inv255;
        const int32_t idx = clampInt(static_cast<int32_t>(luma * binScale), 0, bCount - 1);
        outBins[idx] += 1.0f;
        if (outBins[idx] > maxVal) maxVal = outBins[idx];
    }

    const float invMax = 1.0f / maxVal;
    for (int32_t k = 0; k < bCount; ++k) {
        outBins[k] = clamp01(outBins[k] * invMax);
    }

    env->ReleasePrimitiveArrayCritical(outBinsArr, outBins, 0);
    env->ReleasePrimitiveArrayCritical(pixelsArr, pixels, JNI_ABORT);
}

} // extern "C"
