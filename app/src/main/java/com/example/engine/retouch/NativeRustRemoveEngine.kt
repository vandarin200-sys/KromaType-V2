package com.example.engine.retouch

/**
 * JNI bridge to the native Rust intelligent Remove / Inpainting engine (`native/kroma_remove_rs/`).
 *
 * When `libkroma_remove_rs.so` is bundled into the APK (cross-compiled via `cargo-ndk` in GitHub Actions),
 * [PatchRemoveEngine] delegates hole reconstruction directly to the Rust multi-scale PatchMatch +
 * gradient-guided SSD + Poisson seamless blending engine (with a clean `NeuralInpaintBackend` hook
 * for quantized on-device neural weights). On JVM tests or builds without the `.so`, [isLoaded] is
 * `false` and [PatchRemoveEngine] seamlessly falls back to pure-Kotlin [ContourImagineEngine].
 */
object NativeRustRemoveEngine {
    val isLoaded: Boolean = try {
        System.loadLibrary("kroma_remove_rs")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: SecurityException) {
        false
    }

    val engineName: String
        get() = if (isLoaded) {
            try {
                nativeEngineName()
            } catch (_: UnsatisfiedLinkError) {
                "Kotlin Fallback"
            }
        } else {
            "Kotlin Fallback"
        }

    val lastEngineTag: String
        get() = if (isLoaded) {
            try {
                nativeLastEngineTag()
            } catch (_: UnsatisfiedLinkError) {
                "AI Rust · Neural+PatchMatch"
            }
        } else {
            "Kotlin Fallback"
        }

    val hasCustomModel: Boolean
        get() = if (isLoaded) {
            try {
                nativeHasModelPack()
            } catch (_: UnsatisfiedLinkError) {
                false
            }
        } else {
            false
        }

    fun loadModelPack(filePath: String): Boolean {
        if (!isLoaded || filePath.isBlank()) return false
        return try {
            nativeLoadModelPack(filePath)
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    fun clearModelPack() {
        if (!isLoaded) return
        try {
            nativeClearModelPack()
        } catch (_: UnsatisfiedLinkError) {
            // ignore
        }
    }

    /**
     * Inpaints pixels marked `true` in [holeMask] in-place inside [colR]/[colG]/[colB]/[colA] (`rw x rh`).
     * Pixels marked `true` in [excludedDonor] (e.g. reconstructed comic gutters) are never sampled.
     * Returns `true` when the Rust local AI engine executed successfully.
     */
    fun inpaintRoi(
        rw: Int,
        rh: Int,
        holeMask: BooleanArray,
        excludedDonor: BooleanArray,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray,
        colA: IntArray,
        featherPx: Int = 4
    ): Boolean {
        if (!isLoaded) return false
        val n = rw * rh
        if (n <= 0 || holeMask.size < n || excludedDonor.size < n) return false

        val argb = IntArray(n)
        val holeBytes = ByteArray(n)
        val excludedBytes = ByteArray(n)
        for (i in 0 until n) {
            argb[i] = ((colA[i].coerceIn(0, 255)) shl 24) or
                ((colR[i].coerceIn(0, 255)) shl 16) or
                ((colG[i].coerceIn(0, 255)) shl 8) or
                (colB[i].coerceIn(0, 255))
            holeBytes[i] = if (holeMask[i]) 1 else 0
            excludedBytes[i] = if (excludedDonor[i]) 1 else 0
        }

        val ok = try {
            nativeInpaintRoi(argb, rw, rh, holeBytes, excludedBytes, featherPx)
        } catch (_: UnsatisfiedLinkError) {
            false
        }
        if (!ok) return false

        for (i in 0 until n) {
            if (!holeMask[i]) continue
            val c = argb[i]
            colA[i] = (c ushr 24) and 0xFF
            colR[i] = (c ushr 16) and 0xFF
            colG[i] = (c ushr 8) and 0xFF
            colB[i] = c and 0xFF
        }
        return true
    }

    private external fun nativeEngineName(): String

    private external fun nativeLastEngineTag(): String

    private external fun nativeLoadModelPack(path: String): Boolean

    private external fun nativeClearModelPack()

    private external fun nativeHasModelPack(): Boolean

    private external fun nativeInpaintRoi(
        pixelsArr: IntArray,
        width: Int,
        height: Int,
        holeArr: ByteArray,
        excludedArr: ByteArray,
        featherPx: Int
    ): Boolean
}
