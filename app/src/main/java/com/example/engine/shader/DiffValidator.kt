package com.example.engine.shader

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.model.PixelDiffMetrics
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pixel-diff validator comparing KromaType V2's live composite against a reference
 * bitmap (embedded PSD merged preview or ungraded base plate) to measure real parity:
 * PSNR (dB), RMSE, perceptual ΔE-approx, max channel error, and heatmap overlay.
 */
object DiffValidator {

    fun compare(
        rendered: Bitmap,
        reference: Bitmap,
        referenceLabel: String
    ): PixelDiffMetrics {
        val w = rendered.width
        val h = rendered.height
        val scaledRef = if (reference.width != w || reference.height != h) {
            Bitmap.createScaledBitmap(reference, w, h, true)
        } else reference

        val n = w * h
        val a = IntArray(n)
        val b = IntArray(n)
        rendered.getPixels(a, 0, w, 0, 0, w, h)
        scaledRef.getPixels(b, 0, w, 0, 0, w, h)
        if (scaledRef !== reference) scaledRef.recycle()

        val heat = IntArray(n)
        val rustMetrics = com.example.engine.core.NativeRustCore.compareImages(a, b, heat)
        if (rustMetrics != null && rustMetrics.size >= 5) {
            val heatmap = Bitmap.createBitmap(heat, w, h, Bitmap.Config.ARGB_8888)
            return PixelDiffMetrics(
                psnrDb = rustMetrics[0],
                rmse = rustMetrics[1],
                meanDeltaE = rustMetrics[2],
                maxChannelDelta = rustMetrics[3].toInt(),
                matchPercent = rustMetrics[4],
                diffBitmap = heatmap,
                referenceLabel = referenceLabel
            )
        }

        var sumSq = 0.0
        var sumDe = 0.0
        var maxDelta = 0
        var closePixels = 0

        for (i in 0 until n) {
            val dr = abs(Color.red(a[i]) - Color.red(b[i]))
            val dg = abs(Color.green(a[i]) - Color.green(b[i]))
            val db = abs(Color.blue(a[i]) - Color.blue(b[i]))
            val pxMax = max(dr, max(dg, db))
            if (pxMax > maxDelta) maxDelta = pxMax
            if (pxMax <= 4) closePixels++

            sumSq += (dr * dr + dg * dg + db * db).toDouble() / 3.0
            // Perceptually weighted sRGB distance scaled to approximate CIE ΔE76 range
            val rm = (Color.red(a[i]) + Color.red(b[i])) * 0.5
            val de = sqrt((2.0 + rm / 256.0) * dr * dr + 4.0 * dg * dg + (2.0 + (255.0 - rm) / 256.0) * db * db) / 7.65
            sumDe += de

            // Darkroom-coherent thermal diff ramp: near-black (0 error) -> brass amber -> safelight crimson
            val mag = (pxMax * 3).coerceIn(0, 255)
            heat[i] = when {
                pxMax <= 2 -> Color.argb(180, 14, 18, 22)
                mag < 120 -> Color.argb(220, (mag * 1.4).toInt().coerceIn(0, 255), (mag * 0.9).toInt().coerceIn(0, 255), 34)
                else -> Color.argb(235, 210, (255 - mag).coerceIn(45, 160), 62)
            }
        }

        val mse = sumSq / n.coerceAtLeast(1)
        val rmse = sqrt(mse)
        val psnr = if (mse < 1e-6) 99.9 else (20.0 * log10(255.0 / rmse)).coerceIn(0.0, 99.9)
        val meanDe = sumDe / n.coerceAtLeast(1)
        val matchPct = (closePixels * 100.0) / n.coerceAtLeast(1)
        val heatmap = Bitmap.createBitmap(heat, w, h, Bitmap.Config.ARGB_8888)

        return PixelDiffMetrics(
            psnrDb = psnr,
            rmse = rmse,
            meanDeltaE = meanDe,
            maxChannelDelta = maxDelta,
            matchPercent = matchPct,
            diffBitmap = heatmap,
            referenceLabel = referenceLabel
        )
    }
}
