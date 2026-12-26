package com.example.engine.core

/**
 * Unified JNI bridge to the native Rust core engine (`native/kroma_core_rs/`, `libkroma_core_rs.so`).
 *
 * Centralizes native compute entrypoints for:
 * - Studio Filters (10 kernels)
 * - Selection, rotation, smart preview scale, quad convexity/interpolation, and BFS flood fill
 * - Brush stabilizer & Force Fade curves
 * - PSD PackBits RLE codec & DiffValidator image parity metrics
 * - TypeR-inspired script page detection and find/replace
 *
 * On JVM unit tests or environments without the compiled `.so` (no NDK/Rust toolchain),
 * [isLoaded] gracefully evaluates to `false` and callers execute pure-Kotlin fallback math.
 */
object NativeRustCore {
    val isLoaded: Boolean = try {
        System.loadLibrary("kroma_core_rs")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: SecurityException) {
        false
    }

    val coreVersion: String
        get() = if (isLoaded) {
            try {
                nativeCoreVersion()
            } catch (_: UnsatisfiedLinkError) {
                "Kotlin Fallback"
            }
        } else {
            "Kotlin Fallback"
        }

    fun applyFilter(
        src: IntArray,
        width: Int,
        height: Int,
        kindOrdinal: Int,
        p1: Float,
        p2: Float,
        p3: Float,
        selectionMask: BooleanArray?
    ): IntArray? {
        if (!isLoaded || width <= 0 || height <= 0) return null
        val maskBytes = selectionMask?.let { m ->
            ByteArray(m.size) { i -> if (m[i]) 1 else 0 }
        }
        return try {
            nativeApplyFilter(src, width, height, kindOrdinal, p1, p2, p3, maskBytes)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun floodFill(
        pixels: IntArray,
        width: Int,
        height: Int,
        startX: Int,
        startY: Int,
        fillArgb: Int,
        tolerance: Int,
        contiguous: Boolean
    ): Int? {
        if (!isLoaded) return null
        return try {
            nativeFloodFill(pixels, width, height, startX, startY, fillArgb, tolerance, contiguous)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun pointInPolygon(x: Float, y: Float, polyXy: FloatArray): Boolean? {
        if (!isLoaded) return null
        return try {
            nativePointInPolygon(x, y, polyXy)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun normalizeAngleDeg(deg: Float): Float? {
        if (!isLoaded) return null
        return try {
            nativeNormalizeAngle(deg)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun snapCanvasRotation(deg: Float, thresholdDeg: Float): Pair<Float, Boolean>? {
        if (!isLoaded) return null
        val out = try {
            nativeSnapRotation(deg, thresholdDeg)
        } catch (_: UnsatisfiedLinkError) {
            null
        } ?: return null
        if (out.size < 2) return null
        return out[0] to (out[1] > 0.5f)
    }

    fun rotatePoint(px: Float, py: Float, pivotX: Float, pivotY: Float, deg: Float): Pair<Float, Float>? {
        if (!isLoaded) return null
        val out = try {
            nativeRotatePoint(px, py, pivotX, pivotY, deg)
        } catch (_: UnsatisfiedLinkError) {
            null
        } ?: return null
        if (out.size < 2) return null
        return out[0] to out[1]
    }

    fun computeSmartPreviewScale(docW: Int, docH: Int, maxDim: Int, maxPixels: Long): Float? {
        if (!isLoaded) return null
        return try {
            nativeSmartPreviewScale(docW, docH, maxDim, maxPixels)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun isConvexQuad(pts8: FloatArray): Boolean? {
        if (!isLoaded || pts8.size < 8) return null
        return try {
            nativeIsConvexQuad(pts8)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun interpolateQuad(pts8: FloatArray, u: Float, v: Float): Pair<Float, Float>? {
        if (!isLoaded || pts8.size < 8) return null
        val out = try {
            nativeInterpolateQuad(pts8, u, v)
        } catch (_: UnsatisfiedLinkError) {
            null
        } ?: return null
        if (out.size < 2) return null
        return out[0] to out[1]
    }

    /** Returns `[nextX, nextY, nextTraveled]`, or `null` inside lazy-string deadzone. */
    fun advanceStabilizer(
        anchorX: Float,
        anchorY: Float,
        traveled: Float,
        rawX: Float,
        rawY: Float,
        strength: Float,
        lazyStringNorm: Float
    ): FloatArray? {
        if (!isLoaded) return null
        return try {
            nativeAdvanceStabilizer(anchorX, anchorY, traveled, rawX, rawY, strength, lazyStringNorm)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun startFadeFactor(traveledNorm: Float, enabled: Boolean, fadeLength: Float): Float? {
        if (!isLoaded) return null
        return try {
            nativeStartFadeFactor(traveledNorm, enabled, fadeLength)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun symmetricFadeFactor(progress01: Float, fadeLength: Float): Float? {
        if (!isLoaded) return null
        return try {
            nativeSymmetricFadeFactor(progress01, fadeLength)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun decodePackBits(src: ByteArray, destLength: Int): ByteArray? {
        if (!isLoaded) return null
        return try {
            nativeDecodePackBits(src, destLength)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun encodePackBits(src: ByteArray): ByteArray? {
        if (!isLoaded) return null
        return try {
            nativeEncodePackBits(src)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    /** Returns `[psnrDb, rmse, meanDeltaE, maxChannelDelta, matchPercent]` and populates [outHeat]. */
    fun compareImages(rendered: IntArray, reference: IntArray, outHeat: IntArray): DoubleArray? {
        if (!isLoaded) return null
        return try {
            nativeCompareImages(rendered, reference, outHeat)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    /** Returns `Pair(pageNumber, label)` when a page header is detected, or `null` otherwise. */
    fun detectPageHeader(line: String): Pair<Int, String>? {
        if (!isLoaded) return null
        val raw = try {
            nativeDetectPageHeader(line)
        } catch (_: UnsatisfiedLinkError) {
            null
        } ?: return null
        val sep = raw.indexOf('\t')
        if (sep <= 0) return null
        val num = raw.substring(0, sep).toIntOrNull() ?: return null
        return num to raw.substring(sep + 1)
    }

    /** Returns `Pair(replacedText, count)` when handled by Rust, or `null` to fall back to Kotlin. */
    fun findAndReplace(
        script: String,
        query: String,
        replacement: String,
        caseSensitive: Boolean
    ): Pair<String, Int>? {
        if (!isLoaded) return null
        val raw = try {
            nativeFindAndReplace(script, query, replacement, caseSensitive)
        } catch (_: UnsatisfiedLinkError) {
            null
        } ?: return null
        val nl = raw.indexOf('\n')
        if (nl <= 0) return null
        val count = raw.substring(0, nl).toIntOrNull() ?: return null
        return raw.substring(nl + 1) to count
    }

    private external fun nativeCoreVersion(): String

    private external fun nativeApplyFilter(
        srcArr: IntArray,
        w: Int,
        h: Int,
        kindOrdinal: Int,
        p1: Float,
        p2: Float,
        p3: Float,
        maskBytes: ByteArray?
    ): IntArray?

    private external fun nativeFloodFill(
        pixelsArr: IntArray,
        w: Int,
        h: Int,
        sx: Int,
        sy: Int,
        fillArgb: Int,
        tolerance: Int,
        contiguous: Boolean
    ): Int

    private external fun nativePointInPolygon(x: Float, y: Float, polyXy: FloatArray): Boolean

    private external fun nativeNormalizeAngle(deg: Float): Float

    private external fun nativeSnapRotation(deg: Float, threshold: Float): FloatArray?

    private external fun nativeRotatePoint(
        px: Float,
        py: Float,
        pivotX: Float,
        pivotY: Float,
        deg: Float
    ): FloatArray?

    private external fun nativeSmartPreviewScale(
        docW: Int,
        docH: Int,
        maxDim: Int,
        maxPixels: Long
    ): Float

    private external fun nativeIsConvexQuad(pts8: FloatArray): Boolean

    private external fun nativeInterpolateQuad(pts8: FloatArray, u: Float, v: Float): FloatArray?

    private external fun nativeAdvanceStabilizer(
        ax: Float,
        ay: Float,
        traveled: Float,
        rawX: Float,
        rawY: Float,
        strength: Float,
        lazyString: Float
    ): FloatArray?

    private external fun nativeStartFadeFactor(
        traveled: Float,
        enabled: Boolean,
        fadeLen: Float
    ): Float

    private external fun nativeSymmetricFadeFactor(progress: Float, fadeLen: Float): Float

    private external fun nativeDecodePackBits(srcArr: ByteArray, destLen: Int): ByteArray?

    private external fun nativeEncodePackBits(srcArr: ByteArray): ByteArray?

    private external fun nativeCompareImages(
        renderedArr: IntArray,
        referenceArr: IntArray,
        outHeatArr: IntArray
    ): DoubleArray?

    private external fun nativeDetectPageHeader(line: String): String?

    private external fun nativeFindAndReplace(
        script: String,
        query: String,
        replacement: String,
        caseSensitive: Boolean
    ): String?
}
