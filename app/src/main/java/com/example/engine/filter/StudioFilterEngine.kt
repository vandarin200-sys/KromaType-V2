package com.example.engine.filter

import android.graphics.Bitmap
import com.example.engine.model.CanvasSelection
import com.example.engine.retouch.SelectionEngine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure offline Studio Filter Engine supporting:
 * - Blur: Gaussian Blur, Motion Blur, Zoom Blur
 * - Sharpen: Unsharp Mask, Relief / Emboss
 * - Stylize: Pixelate / Mosaic, Chromatic Aberration, Glow / Bloom
 * - Comic: Ekstrak Lineart, Screentone Titik (Halftone)
 *
 * Operates directly on ARGB int arrays so core math stays fast, alpha-safe,
 * selection-aware, and deterministic across Android runtime and JVM unit tests.
 */
object StudioFilterEngine {

    fun applyFilter(
        source: Bitmap,
        kind: StudioFilterKind,
        params: StudioFilterParams,
        selection: CanvasSelection? = null,
        docWidth: Int = source.width,
        docHeight: Int = source.height
    ): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)

        val mask = if (selection != null) {
            BooleanArray(w * h).also { arr ->
                val invW = 1f / w.toFloat()
                val invH = 1f / h.toFloat()
                for (y in 0 until h) {
                    val ny = (y + 0.5f) * invH
                    val row = y * w
                    for (x in 0 until w) {
                        val nx = (x + 0.5f) * invW
                        arr[row + x] = SelectionEngine.contains(selection, nx, ny, docWidth, docHeight)
                    }
                }
            }
        } else {
            null
        }

        val outPixels = applyFilterPixels(src, w, h, kind, params, mask)
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(outPixels, 0, w, 0, 0, w, h)
        return result
    }

    fun applyFilterPixels(
        src: IntArray,
        width: Int,
        height: Int,
        kind: StudioFilterKind,
        params: StudioFilterParams,
        selectionMask: BooleanArray? = null
    ): IntArray {
        val total = width * height
        if (total <= 0 || src.size < total) return src.copyOf()

        val p1 = params.amount.coerceIn(0f, 1f)
        val p2 = params.secondary.coerceIn(0f, 1f)
        val p3 = params.tertiary.coerceIn(0f, 1f)

        com.example.engine.core.NativeRustCore.applyFilter(
            src = src,
            width = width,
            height = height,
            kindOrdinal = kind.ordinal,
            p1 = p1,
            p2 = p2,
            p3 = p3,
            selectionMask = selectionMask
        )?.let { return it }

        val filtered = when (kind) {
            StudioFilterKind.GAUSSIAN_BLUR -> {
                val radius = (1f + p1 * 39f).roundToInt().coerceIn(1, 40)
                gaussianBlur(src, width, height, radius)
            }
            StudioFilterKind.MOTION_BLUR -> {
                val distance = (2f + p1 * 58f).roundToInt().coerceIn(2, 60)
                val angleDeg = p2 * 180f
                motionBlur(src, width, height, distance, angleDeg)
            }
            StudioFilterKind.ZOOM_BLUR -> {
                val strength = 0.05f + p1 * 0.45f
                zoomBlur(src, width, height, strength)
            }
            StudioFilterKind.UNSHARP_MASK -> {
                val amount = 0.1f + p1 * 2.4f
                val radius = (1f + p2 * 7f).roundToInt().coerceIn(1, 8)
                unsharpMask(src, width, height, amount, radius)
            }
            StudioFilterKind.EMBOSS -> {
                val depth = 0.3f + p1 * 2.4f
                val angleDeg = p2 * 360f
                emboss(src, width, height, depth, angleDeg)
            }
            StudioFilterKind.MOSAIC -> {
                val blockSize = (2f + p1 * 46f).roundToInt().coerceIn(2, 48)
                mosaic(src, width, height, blockSize)
            }
            StudioFilterKind.CHROMATIC_ABERRATION -> {
                val shiftPx = (1f + p1 * 23f).roundToInt().coerceIn(1, 24)
                val angleDeg = p2 * 180f
                chromaticAberration(src, width, height, shiftPx, angleDeg)
            }
            StudioFilterKind.GLOW_BLOOM -> {
                val intensity = 0.1f + p1 * 1.4f
                val radius = (2f + p2 * 30f).roundToInt().coerceIn(2, 32)
                val threshold = p3
                glowBloom(src, width, height, intensity, radius, threshold)
            }
            StudioFilterKind.EXTRACT_LINEART -> {
                extractLineArt(src, width, height, threshold = p1, thickness = p2, contrast = p3)
            }
            StudioFilterKind.HALFTONE -> {
                val cellSize = (3f + p1 * 17f).coerceIn(3f, 20f)
                val angleDeg = p2 * 90f
                val contrast = 0.5f + p3 * 1.5f
                halftoneDots(src, width, height, cellSize, angleDeg, contrast)
            }
        }

        if (selectionMask == null) return filtered
        val merged = IntArray(total)
        for (i in 0 until total) {
            merged[i] = if (i < selectionMask.size && selectionMask[i]) filtered[i] else src[i]
        }
        return merged
    }

    /**
     * 3-pass separable box blur approximating a true Gaussian kernel.
     * Operates in premultiplied RGB so transparent edges never pick up black fringes.
     */
    private fun gaussianBlur(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
        val total = w * h
        val a = FloatArray(total)
        val r = FloatArray(total)
        val g = FloatArray(total)
        val b = FloatArray(total)

        for (i in 0 until total) {
            val c = src[i]
            val ai = ((c ushr 24) and 0xFF) / 255f
            a[i] = ai
            r[i] = ((c ushr 16) and 0xFF) * ai
            g[i] = ((c ushr 8) and 0xFF) * ai
            b[i] = (c and 0xFF) * ai
        }

        val tmpA = FloatArray(total)
        val tmpR = FloatArray(total)
        val tmpG = FloatArray(total)
        val tmpB = FloatArray(total)

        // Distribute total radius cleanly across 3 box passes
        val passRadii = boxesForGauss(radius.toFloat(), 3)
        for (pr in passRadii) {
            if (pr <= 0) continue
            boxBlurH(a, tmpA, w, h, pr)
            boxBlurH(r, tmpR, w, h, pr)
            boxBlurH(g, tmpG, w, h, pr)
            boxBlurH(b, tmpB, w, h, pr)

            boxBlurV(tmpA, a, w, h, pr)
            boxBlurV(tmpR, r, w, h, pr)
            boxBlurV(tmpG, g, w, h, pr)
            boxBlurV(tmpB, b, w, h, pr)
        }

        val out = IntArray(total)
        for (i in 0 until total) {
            val ai = a[i].coerceIn(0f, 1f)
            val oa = (ai * 255f).roundToInt().coerceIn(0, 255)
            if (oa == 0) {
                out[i] = 0
            } else {
                val invA = 1f / ai.coerceAtLeast(1e-4f)
                val or = (r[i] * invA).roundToInt().coerceIn(0, 255)
                val og = (g[i] * invA).roundToInt().coerceIn(0, 255)
                val ob = (b[i] * invA).roundToInt().coerceIn(0, 255)
                out[i] = (oa shl 24) or (or shl 16) or (og shl 8) or ob
            }
        }
        return out
    }

    private fun boxesForGauss(sigma: Float, n: Int): IntArray {
        val ideal = sqrt((12.0 * sigma * sigma / n) + 1.0)
        var wl = ideal.toInt()
        if (wl % 2 == 0) wl--
        wl = wl.coerceAtLeast(1)
        val wu = wl + 2
        val mIdeal = (12.0 * sigma * sigma - n * wl * wl - 4 * n * wl - 3 * n) / (-4 * wl - 4)
        val m = mIdeal.roundToInt()
        return IntArray(n) { i ->
            val boxW = if (i < m) wl else wu
            ((boxW - 1) / 2).coerceAtLeast(1)
        }
    }

    private fun boxBlurH(src: FloatArray, dst: FloatArray, w: Int, h: Int, r: Int) {
        val iarr = 1f / (r + r + 1)
        for (y in 0 until h) {
            val row = y * w
            val fv = src[row]
            val lv = src[row + w - 1]
            var acc = (r + 1) * fv
            for (j in 0 until r) acc += src[row + j.coerceAtMost(w - 1)]
            for (x in 0 until w) {
                val addIdx = (x + r).coerceAtMost(w - 1)
                val remIdx = (x - r - 1).coerceAtLeast(0)
                acc += (if (x + r < w) src[row + addIdx] else lv) -
                    (if (x - r - 1 >= 0) src[row + remIdx] else fv)
                dst[row + x] = acc * iarr
            }
        }
    }

    private fun boxBlurV(src: FloatArray, dst: FloatArray, w: Int, h: Int, r: Int) {
        val iarr = 1f / (r + r + 1)
        val lastRow = (h - 1) * w
        for (x in 0 until w) {
            val fv = src[x]
            val lv = src[lastRow + x]
            var acc = (r + 1) * fv
            for (j in 0 until r) acc += src[j.coerceAtMost(h - 1) * w + x]
            for (y in 0 until h) {
                val addY = y + r
                val remY = y - r - 1
                acc += (if (addY < h) src[addY * w + x] else lv) -
                    (if (remY >= 0) src[remY * w + x] else fv)
                dst[y * w + x] = acc * iarr
            }
        }
    }

    private fun motionBlur(src: IntArray, w: Int, h: Int, distance: Int, angleDeg: Float): IntArray {
        val rad = angleDeg * (PI / 180.0)
        val dx = cos(rad).toFloat()
        val dy = sin(rad).toFloat()
        val steps = (distance.coerceAtMost(40))
        val half = steps / 2f
        val out = IntArray(w * h)

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var accA = 0f
                var accR = 0f
                var accG = 0f
                var accB = 0f
                for (s in 0..steps) {
                    val t = (s - half) * (distance.toFloat() / steps.coerceAtLeast(1))
                    val sx = (x + dx * t).roundToInt().coerceIn(0, w - 1)
                    val sy = (y + dy * t).roundToInt().coerceIn(0, h - 1)
                    val c = src[sy * w + sx]
                    val ai = ((c ushr 24) and 0xFF) / 255f
                    accA += ai
                    accR += ((c ushr 16) and 0xFF) * ai
                    accG += ((c ushr 8) and 0xFF) * ai
                    accB += (c and 0xFF) * ai
                }
                val invN = 1f / (steps + 1)
                val ai = (accA * invN).coerceIn(0f, 1f)
                val oa = (ai * 255f).roundToInt().coerceIn(0, 255)
                if (oa == 0) {
                    out[row + x] = 0
                } else {
                    val invA = 1f / (accA.coerceAtLeast(1e-4f))
                    val or = (accR * invA).roundToInt().coerceIn(0, 255)
                    val og = (accG * invA).roundToInt().coerceIn(0, 255)
                    val ob = (accB * invA).roundToInt().coerceIn(0, 255)
                    out[row + x] = (oa shl 24) or (or shl 16) or (og shl 8) or ob
                }
            }
        }
        return out
    }

    private fun zoomBlur(src: IntArray, w: Int, h: Int, strength: Float): IntArray {
        val cx = w * 0.5f
        val cy = h * 0.5f
        val samples = 14
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            val vy = y - cy
            for (x in 0 until w) {
                val vx = x - cx
                var accA = 0f
                var accR = 0f
                var accG = 0f
                var accB = 0f
                for (s in 0 until samples) {
                    val scale = 1f - strength * (s.toFloat() / samples.toFloat())
                    val sx = (cx + vx * scale).roundToInt().coerceIn(0, w - 1)
                    val sy = (cy + vy * scale).roundToInt().coerceIn(0, h - 1)
                    val c = src[sy * w + sx]
                    val ai = ((c ushr 24) and 0xFF) / 255f
                    accA += ai
                    accR += ((c ushr 16) and 0xFF) * ai
                    accG += ((c ushr 8) and 0xFF) * ai
                    accB += (c and 0xFF) * ai
                }
                val invN = 1f / samples
                val ai = (accA * invN).coerceIn(0f, 1f)
                val oa = (ai * 255f).roundToInt().coerceIn(0, 255)
                if (oa == 0) {
                    out[row + x] = 0
                } else {
                    val invA = 1f / accA.coerceAtLeast(1e-4f)
                    val or = (accR * invA).roundToInt().coerceIn(0, 255)
                    val og = (accG * invA).roundToInt().coerceIn(0, 255)
                    val ob = (accB * invA).roundToInt().coerceIn(0, 255)
                    out[row + x] = (oa shl 24) or (or shl 16) or (og shl 8) or ob
                }
            }
        }
        return out
    }

    private fun unsharpMask(src: IntArray, w: Int, h: Int, amount: Float, radius: Int): IntArray {
        val blurred = gaussianBlur(src, w, h, radius)
        val total = w * h
        val out = IntArray(total)
        for (i in 0 until total) {
            val c = src[i]
            val bc = blurred[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) {
                out[i] = 0
                continue
            }
            val sr = (c ushr 16) and 0xFF
            val sg = (c ushr 8) and 0xFF
            val sb = c and 0xFF
            val br = (bc ushr 16) and 0xFF
            val bg = (bc ushr 8) and 0xFF
            val bb = bc and 0xFF
            val or = (sr + (sr - br) * amount).roundToInt().coerceIn(0, 255)
            val og = (sg + (sg - bg) * amount).roundToInt().coerceIn(0, 255)
            val ob = (sb + (sb - bb) * amount).roundToInt().coerceIn(0, 255)
            out[i] = (a shl 24) or (or shl 16) or (og shl 8) or ob
        }
        return out
    }

    private fun emboss(src: IntArray, w: Int, h: Int, depth: Float, angleDeg: Float): IntArray {
        val rad = angleDeg * (PI / 180.0)
        val lx = cos(rad).toFloat()
        val ly = sin(rad).toFloat()
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            val y0 = (y - 1).coerceAtLeast(0)
            val y1 = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val c = src[row + x]
                val a = (c ushr 24) and 0xFF
                if (a == 0) {
                    out[row + x] = 0
                    continue
                }
                val x0 = (x - 1).coerceAtLeast(0)
                val x1 = (x + 1).coerceAtMost(w - 1)
                val gx = lum(src[row + x1]) - lum(src[row + x0])
                val gy = lum(src[y1 * w + x]) - lum(src[y0 * w + x])
                val shade = 128f + (gx * lx + gy * ly) * depth
                val v = shade.roundToInt().coerceIn(0, 255)
                out[row + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return out
    }

    private fun mosaic(src: IntArray, w: Int, h: Int, blockSize: Int): IntArray {
        val out = IntArray(w * h)
        var by = 0
        while (by < h) {
            val yEnd = (by + blockSize).coerceAtMost(h)
            var bx = 0
            while (bx < w) {
                val xEnd = (bx + blockSize).coerceAtMost(w)
                var sumA = 0L
                var sumR = 0L
                var sumG = 0L
                var sumB = 0L
                var count = 0
                for (y in by until yEnd) {
                    val row = y * w
                    for (x in bx until xEnd) {
                        val c = src[row + x]
                        val a = (c ushr 24) and 0xFF
                        sumA += a
                        sumR += ((c ushr 16) and 0xFF) * a
                        sumG += ((c ushr 8) and 0xFF) * a
                        sumB += (c and 0xFF) * a
                        count++
                    }
                }
                val avgColor = if (sumA == 0L || count == 0) {
                    0
                } else {
                    val oa = (sumA / count).toInt().coerceIn(0, 255)
                    val or = (sumR / sumA).toInt().coerceIn(0, 255)
                    val og = (sumG / sumA).toInt().coerceIn(0, 255)
                    val ob = (sumB / sumA).toInt().coerceIn(0, 255)
                    (oa shl 24) or (or shl 16) or (og shl 8) or ob
                }
                for (y in by until yEnd) {
                    val row = y * w
                    for (x in bx until xEnd) {
                        out[row + x] = avgColor
                    }
                }
                bx += blockSize
            }
            by += blockSize
        }
        return out
    }

    private fun chromaticAberration(src: IntArray, w: Int, h: Int, shiftPx: Int, angleDeg: Float): IntArray {
        val rad = angleDeg * (PI / 180.0)
        val dx = (cos(rad) * shiftPx).roundToInt()
        val dy = (sin(rad) * shiftPx).roundToInt()
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            val ry = (y - dy).coerceIn(0, h - 1)
            val by = (y + dy).coerceIn(0, h - 1)
            for (x in 0 until w) {
                val rx = (x - dx).coerceIn(0, w - 1)
                val bx = (x + dx).coerceIn(0, w - 1)
                val cr = src[ry * w + rx]
                val cg = src[row + x]
                val cb = src[by * w + bx]
                val oa = maxOf((cr ushr 24) and 0xFF, (cg ushr 24) and 0xFF, (cb ushr 24) and 0xFF)
                val or = (cr ushr 16) and 0xFF
                val og = (cg ushr 8) and 0xFF
                val ob = cb and 0xFF
                out[row + x] = (oa shl 24) or (or shl 16) or (og shl 8) or ob
            }
        }
        return out
    }

    private fun glowBloom(
        src: IntArray,
        w: Int,
        h: Int,
        intensity: Float,
        radius: Int,
        threshold: Float
    ): IntArray {
        val total = w * h
        val bright = IntArray(total)
        val threshVal = threshold * 255f
        val range = (255f - threshVal).coerceAtLeast(1f)
        for (i in 0 until total) {
            val c = src[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) continue
            val l = lum(c)
            if (l > threshVal) {
                val k = ((l - threshVal) / range).coerceIn(0f, 1f)
                val r = (((c ushr 16) and 0xFF) * k).roundToInt().coerceIn(0, 255)
                val g = (((c ushr 8) and 0xFF) * k).roundToInt().coerceIn(0, 255)
                val b = ((c and 0xFF) * k).roundToInt().coerceIn(0, 255)
                bright[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val bloom = gaussianBlur(bright, w, h, radius)
        val out = IntArray(total)
        for (i in 0 until total) {
            val c = src[i]
            val bc = bloom[i]
            val sa = (c ushr 24) and 0xFF
            val ba = (bc ushr 24) and 0xFF
            val oa = maxOf(sa, (ba * intensity.coerceAtMost(1f)).roundToInt()).coerceIn(0, 255)
            if (oa == 0) {
                out[i] = 0
                continue
            }
            val sr = ((c ushr 16) and 0xFF) / 255f
            val sg = ((c ushr 8) and 0xFF) / 255f
            val sb = (c and 0xFF) / 255f
            val br = (((bc ushr 16) and 0xFF) / 255f) * intensity
            val bg = (((bc ushr 8) and 0xFF) / 255f) * intensity
            val bb = ((bc and 0xFF) / 255f) * intensity
            // Screen-inspired soft bloom blend avoids harsh clipping
            val or = ((1f - (1f - sr) * (1f - br.coerceIn(0f, 1f))) * 255f).roundToInt().coerceIn(0, 255)
            val og = ((1f - (1f - sg) * (1f - bg.coerceIn(0f, 1f))) * 255f).roundToInt().coerceIn(0, 255)
            val ob = ((1f - (1f - sb) * (1f - bb.coerceIn(0f, 1f))) * 255f).roundToInt().coerceIn(0, 255)
            out[i] = (oa shl 24) or (or shl 16) or (og shl 8) or ob
        }
        return out
    }

    /**
     * ibisPaint-style lineart extraction using Sobel edge magnitude + adaptive luminance contrast.
     */
    private fun extractLineArt(
        src: IntArray,
        w: Int,
        h: Int,
        threshold: Float,
        thickness: Float,
        contrast: Float
    ): IntArray {
        val total = w * h
        val gray = FloatArray(total) { lum(src[it]) }
        val out = IntArray(total)
        val edgeCutoff = 18f + (1f - threshold) * 140f
        val gain = 0.7f + contrast * 2.6f
        val inkBias = thickness * 0.65f

        for (y in 0 until h) {
            val row = y * w
            val y0 = (y - 1).coerceAtLeast(0) * w
            val y1 = (y + 1).coerceAtMost(h - 1) * w
            for (x in 0 until w) {
                val a = (src[row + x] ushr 24) and 0xFF
                if (a == 0) {
                    out[row + x] = 0
                    continue
                }
                val x0 = (x - 1).coerceAtLeast(0)
                val x1 = (x + 1).coerceAtMost(w - 1)

                val p00 = gray[y0 + x0]
                val p01 = gray[y0 + x]
                val p02 = gray[y0 + x1]
                val p10 = gray[row + x0]
                val p12 = gray[row + x1]
                val p20 = gray[y1 + x0]
                val p21 = gray[y1 + x]
                val p22 = gray[y1 + x1]

                val gx = -p00 + p02 - 2f * p10 + 2f * p12 - p20 + p22
                val gy = -p00 - 2f * p01 - p02 + p20 + 2f * p21 + p22
                val mag = hypot(gx, gy)

                val edgeInk = ((mag - edgeCutoff * (1f - inkBias)) / edgeCutoff.coerceAtLeast(12f)).coerceIn(0f, 1f)
                val darkInk = ((220f - gray[row + x]) / 220f).coerceIn(0f, 1f) * (0.25f + inkBias)
                val combined = (maxOf(edgeInk, darkInk * 0.75f) * gain).coerceIn(0f, 1f)
                val v = ((1f - combined) * 255f).roundToInt().coerceIn(0, 255)
                out[row + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return out
    }

    /**
     * Classic manga/comic angled halftone dot pattern.
     */
    private fun halftoneDots(
        src: IntArray,
        w: Int,
        h: Int,
        cellSize: Float,
        angleDeg: Float,
        contrast: Float
    ): IntArray {
        val rad = angleDeg * (PI / 180.0)
        val ca = cos(rad).toFloat()
        val sa = sin(rad).toFloat()
        val half = cellSize * 0.5f
        val maxDotR = cellSize * 0.62f
        val out = IntArray(w * h)

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val c = src[row + x]
                val a = (c ushr 24) and 0xFF
                if (a == 0) {
                    out[row + x] = 0
                    continue
                }
                val rx = x * ca + y * sa
                val ry = -x * sa + y * ca
                val gx = kotlin.math.floor(rx / cellSize) * cellSize + half
                val gy = kotlin.math.floor(ry / cellSize) * cellSize + half
                val sx = (gx * ca - gy * sa).roundToInt().coerceIn(0, w - 1)
                val sy = (gx * sa + gy * ca).roundToInt().coerceIn(0, h - 1)

                val lNorm = (lum(src[sy * w + sx]) / 255f).coerceIn(0f, 1f)
                val darkness = ((1f - lNorm - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                val dotR = sqrt(darkness) * maxDotR
                val dist = hypot(rx - gx, ry - gy)

                // Soft 0.75px anti-aliased edge on each screentone dot
                val edge = (dotR - dist + 0.75f).coerceIn(0f, 1.5f) / 1.5f
                val v = ((1f - edge) * 255f).roundToInt().coerceIn(0, 255)
                out[row + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return out
    }

    private fun lum(argb: Int): Float {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return 0.299f * r + 0.587f * g + 0.114f * b
    }
}
