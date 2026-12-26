package com.example.engine.retouch

import android.graphics.Bitmap
import android.graphics.Color
import java.util.ArrayDeque
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Optional quick-import presets offered when importing an image into KromaType V2,
 * inspired by streamlined manga/illustration workflows (keeping PSD/PSB untouched).
 */
enum class ImageImportPreset(val label: String, val subtitle: String) {
    ORIGINAL("Gambar Asli", "Pertahankan warna & resolusi penuh"),
    EXTRACT_LINE_ART("Ekstrak Garis", "Ubah latar terang jadi transparan, jaga garis tinta"),
    REMOVE_BACKGROUND("Hapus Latar", "Deteksi & hapus latar belakang dari tepi gambar")
}

object ImageImportProcessor {

    /**
     * Memory-safe image bounding that preserves crisp horizontal resolution on tall
     * vertical strips (manga/manhwa/webtoon) instead of crushing width to a tiny thumbnail.
     */
    fun boundBitmapPreservingAspect(
        source: Bitmap,
        standardMaxDim: Int = 2560,
        tallStripMaxPixels: Long = 9_000_000L,
        maxAbsoluteSide: Int = 8192
    ): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val longest = max(w, h).toFloat()
        val shortest = min(w, h).toFloat()
        val aspect = longest / shortest

        val scale = if (aspect >= 2.2f) {
            val pixelBudgetScale = sqrt(tallStripMaxPixels.toDouble() / (w.toDouble() * h.toDouble())).toFloat()
            val hardSideScale = maxAbsoluteSide.toFloat() / longest
            minOf(1f, pixelBudgetScale, hardSideScale)
        } else {
            if (longest > standardMaxDim) standardMaxDim.toFloat() / longest else 1f
        }

        if (scale >= 0.995f) {
            return if (source.config == Bitmap.Config.ARGB_8888) source
            else source.copy(Bitmap.Config.ARGB_8888, false)
        }

        val nw = (w * scale).toInt().coerceAtLeast(1)
        val nh = (h * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, nw, nh, true)
    }

    /**
     * Applies the chosen quick-import preset to a decoded ARGB bitmap.
     * Always returns an ARGB_8888 bitmap suitable for layer compositing.
     */
    fun applyPreset(source: Bitmap, preset: ImageImportPreset): Bitmap {
        val argb = if (source.config == Bitmap.Config.ARGB_8888) source
        else source.copy(Bitmap.Config.ARGB_8888, false)

        return when (preset) {
            ImageImportPreset.ORIGINAL -> argb
            ImageImportPreset.EXTRACT_LINE_ART -> extractLineArt(argb)
            ImageImportPreset.REMOVE_BACKGROUND -> removeBackgroundFloodFill(argb)
        }
    }

    /**
     * Converts bright paper background into alpha transparency while keeping dark ink lines
     * crisp and anti-aliased using a smooth luminance contrast ramp.
     */
    fun extractLineArt(
        source: Bitmap,
        whitePoint: Float = 0.86f,
        blackPoint: Float = 0.28f
    ): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val range = (whitePoint - blackPoint).coerceAtLeast(0.05f)

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) {
                pixels[i] = 0
                continue
            }
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            val inkStrength = ((whitePoint - luma) / range).coerceIn(0f, 1f)
            // Mild smooth curve to clean up faint JPEG paper noise
            val smoothAlpha = (inkStrength * inkStrength * (3f - 2f * inkStrength) * (a / 255f))
            val outA = (smoothAlpha * 255f).toInt().coerceIn(0, 255)
            // Preserve subtle dark tone (near black charcoal) for clean compositing over any backdrop
            val gray = ((1f - inkStrength) * 28f).toInt().coerceIn(0, 32)
            pixels[i] = if (outA <= 2) 0 else Color.argb(outA, gray, gray, gray)
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            it.setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Flood-fills outward from image borders matching corner-sampled background color so
     * enclosed interior highlights (eyes, teeth, speech bubbles) are preserved.
     */
    fun removeBackgroundFloodFill(
        source: Bitmap,
        tolerance: Int = 34,
        feather: Int = 18
    ): Bitmap {
        val w = source.width
        val h = source.height
        val total = w * h
        val pixels = IntArray(total)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        // Compute average color from the 4 corners as the reference background tone
        val corners = intArrayOf(
            pixels[0],
            pixels[w - 1],
            pixels[(h - 1) * w],
            pixels[total - 1]
        )
        var sr = 0
        var sg = 0
        var sb = 0
        for (c in corners) {
            sr += (c ushr 16) and 0xFF
            sg += (c ushr 8) and 0xFF
            sb += c and 0xFF
        }
        val refR = sr / 4
        val refG = sg / 4
        val refB = sb / 4

        val maxDist = tolerance + feather
        val visited = BooleanArray(total)
        val queue = ArrayDeque<Int>(min(total, 16_384))

        fun colorDist(c: Int): Int {
            val dr = abs(((c ushr 16) and 0xFF) - refR)
            val dg = abs(((c ushr 8) and 0xFF) - refG)
            val db = abs((c and 0xFF) - refB)
            return max(dr, max(dg, db))
        }

        fun tryEnqueue(x: Int, y: Int) {
            if (x < 0 || x >= w || y < 0 || y >= h) return
            val idx = y * w + x
            if (visited[idx]) return
            val dist = colorDist(pixels[idx])
            if (dist <= maxDist) {
                visited[idx] = true
                queue.addLast(idx)
            }
        }

        // Seed border edges
        for (x in 0 until w) {
            tryEnqueue(x, 0)
            tryEnqueue(x, h - 1)
        }
        for (y in 1 until h - 1) {
            tryEnqueue(0, y)
            tryEnqueue(w - 1, y)
        }

        while (queue.isNotEmpty()) {
            val idx = queue.removeFirst()
            val c = pixels[idx]
            val a = (c ushr 24) and 0xFF
            val dist = colorDist(c)
            if (dist <= tolerance) {
                pixels[idx] = 0
                // Only propagate fully past core-matching background pixels
                val x = idx % w
                val y = idx / w
                tryEnqueue(x - 1, y)
                tryEnqueue(x + 1, y)
                tryEnqueue(x, y - 1)
                tryEnqueue(x, y + 1)
            } else {
                // Soft feather fringe without leaking deep into foreground
                val frac = ((dist - tolerance).toFloat() / feather.coerceAtLeast(1)).coerceIn(0f, 1f)
                val outA = (a * frac).toInt().coerceIn(0, 255)
                pixels[idx] = (outA shl 24) or (c and 0x00FFFFFF)
            }
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            it.setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }
}
