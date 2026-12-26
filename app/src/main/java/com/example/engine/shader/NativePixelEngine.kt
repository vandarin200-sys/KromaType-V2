package com.example.engine.shader

import com.example.engine.model.AdjustmentParams
import com.example.engine.model.BlendMode
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.Lut3D
import kotlin.math.pow

/**
 * JNI bridge to the unified Rust native core (`native/kroma_core_rs/`, `libkroma_core_rs.so`),
 * replacing legacy C++20 `app/src/main/cpp/kroma_native.cpp`.
 *
 * When compiled with `cargo-ndk` (e.g. via GitHub Actions `android-build.yml`),
 * [isNativeLoaded] is `true` and [CompositorEngine] routes its hottest pixel loops (all 28 blend modes,
 * Blend-If compositing, adjustment/Curve/3D-LUT grading, and luminance histograms) through native Rust code.
 *
 * On JVM unit tests or environments without the compiled `.so`, [isNativeLoaded] gracefully reports `false`
 * and [CompositorEngine] executes the identical pure-Kotlin fallback math with zero crashes.
 */
object NativePixelEngine {
    val isNativeLoaded: Boolean = try {
        System.loadLibrary("kroma_core_rs")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: SecurityException) {
        false
    }

    val engineVersion: String
        get() = if (isNativeLoaded) {
            try {
                nativeVersion()
            } catch (_: UnsatisfiedLinkError) {
                "Kotlin Fallback"
            }
        } else {
            "Kotlin Fallback"
        }

    fun blendConstant(
        accum: IntArray,
        count: Int,
        sr: Float,
        sg: Float,
        sb: Float,
        opacity: Float,
        mode: BlendMode,
        mask: FloatArray?
    ): Boolean {
        if (!isNativeLoaded) return false
        nativeBlendConstant(accum, count, sr, sg, sb, opacity, mode.ordinal, mask)
        return true
    }

    fun blendBitmap(
        accum: IntArray,
        w: Int,
        h: Int,
        src: IntArray,
        srcW: Int,
        srcH: Int,
        ox: Int,
        oy: Int,
        opacity: Float,
        mode: BlendMode,
        mask: FloatArray?,
        clippedToBelow: Boolean,
        blendIfStyle: LayerStyleSpec?
    ): Boolean {
        if (!isNativeLoaded) return false
        nativeBlendBitmap(
            accumArr = accum,
            w = w,
            h = h,
            srcArr = src,
            srcW = srcW,
            srcH = srcH,
            ox = ox,
            oy = oy,
            opacity = opacity,
            blendModeOrdinal = mode.ordinal,
            maskArr = mask,
            clippedToBelow = clippedToBelow,
            hasBlendIf = blendIfStyle != null,
            thisBlack = blendIfStyle?.blendIfThisBlack ?: 0f,
            thisWhite = blendIfStyle?.blendIfThisWhite ?: 1f,
            underBlack = blendIfStyle?.blendIfUnderBlack ?: 0f,
            underWhite = blendIfStyle?.blendIfUnderWhite ?: 1f,
            feather = blendIfStyle?.blendIfFeather ?: 0.08f
        )
        return true
    }

    fun applyAdjustment(
        accum: IntArray,
        w: Int,
        h: Int,
        rgbLut: FloatArray,
        rLut: FloatArray,
        gLut: FloatArray,
        bLut: FloatArray,
        adj: AdjustmentParams,
        layerOpacity: Float,
        lut3d: Lut3D?,
        mask: FloatArray?
    ): Boolean {
        if (!isNativeLoaded) return false
        val expGain = 2f.pow(adj.exposure)
        val contrastFactor = 1f + adj.contrast * 0.9f
        nativeApplyAdjustment(
            accumArr = accum,
            w = w,
            h = h,
            rgbLutArr = rgbLut,
            rLutArr = rLut,
            gLutArr = gLut,
            bLutArr = bLut,
            layerOpacity = layerOpacity,
            expGain = expGain,
            contrast = adj.contrast,
            contrastFactor = contrastFactor,
            shadows = adj.shadows,
            highlights = adj.highlights,
            temperature = adj.temperature,
            tint = adj.tint,
            vibrance = adj.vibrance,
            saturation = adj.saturation,
            blackAndWhite = adj.blackAndWhite,
            invert = adj.invert,
            grain = adj.grain,
            vignette = adj.vignette,
            maskArr = mask,
            lut3dDataArr = lut3d?.data,
            lut3dSize = lut3d?.size ?: 0,
            lutMinR = lut3d?.domainMin?.getOrNull(0) ?: 0f,
            lutMinG = lut3d?.domainMin?.getOrNull(1) ?: 0f,
            lutMinB = lut3d?.domainMin?.getOrNull(2) ?: 0f,
            lutMaxR = lut3d?.domainMax?.getOrNull(0) ?: 1f,
            lutMaxG = lut3d?.domainMax?.getOrNull(1) ?: 1f,
            lutMaxB = lut3d?.domainMax?.getOrNull(2) ?: 1f,
            lutIntensity = adj.lutIntensity
        )
        return true
    }

    fun computeHistogram(pixels: IntArray, count: Int, step: Int, outBins: FloatArray, bins: Int): Boolean {
        if (!isNativeLoaded) return false
        nativeComputeHistogram(pixels, count, step, outBins, bins)
        return true
    }

    private external fun nativeVersion(): String

    private external fun nativeBlendConstant(
        accumArr: IntArray,
        count: Int,
        sr: Float,
        sg: Float,
        sb: Float,
        opacity: Float,
        blendModeOrdinal: Int,
        maskArr: FloatArray?
    )

    private external fun nativeBlendBitmap(
        accumArr: IntArray,
        w: Int,
        h: Int,
        srcArr: IntArray,
        srcW: Int,
        srcH: Int,
        ox: Int,
        oy: Int,
        opacity: Float,
        blendModeOrdinal: Int,
        maskArr: FloatArray?,
        clippedToBelow: Boolean,
        hasBlendIf: Boolean,
        thisBlack: Float,
        thisWhite: Float,
        underBlack: Float,
        underWhite: Float,
        feather: Float
    )

    private external fun nativeApplyAdjustment(
        accumArr: IntArray,
        w: Int,
        h: Int,
        rgbLutArr: FloatArray,
        rLutArr: FloatArray,
        gLutArr: FloatArray,
        bLutArr: FloatArray,
        layerOpacity: Float,
        expGain: Float,
        contrast: Float,
        contrastFactor: Float,
        shadows: Float,
        highlights: Float,
        temperature: Float,
        tint: Float,
        vibrance: Float,
        saturation: Float,
        blackAndWhite: Boolean,
        invert: Boolean,
        grain: Float,
        vignette: Float,
        maskArr: FloatArray?,
        lut3dDataArr: FloatArray?,
        lut3dSize: Int,
        lutMinR: Float,
        lutMinG: Float,
        lutMinB: Float,
        lutMaxR: Float,
        lutMaxG: Float,
        lutMaxB: Float,
        lutIntensity: Float
    )

    private external fun nativeComputeHistogram(
        pixelsArr: IntArray,
        count: Int,
        step: Int,
        outBinsArr: FloatArray,
        bins: Int
    )
}
