package com.example.engine.retouch

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.model.CanvasSelection
import com.example.engine.model.SelectionShape
import java.util.ArrayDeque
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure flood-fill and magic-wand selection helper backed by iterative BFS.
 * Safe for real-time use on Android Bitmaps without stack overflows.
 */
object FloodFillEngine {

    /**
     * Flood-fills [target] starting at normalized coordinates ([normX], [normY]) with
     * [fillColor] blended at [opacity] (0..1), stopping where per-channel color distance
     * from the seed pixel exceeds [tolerance] (0..255). If [selection] is provided, only
     * pixels inside the active selection are modified.
     *
     * When [referenceForBoundary] is supplied (e.g. composite preview while filling onto a
     * new blank layer), color-matching reads from the reference instead of [target].
     */
    fun floodFill(
        target: Bitmap,
        normX: Float,
        normY: Float,
        fillColor: Int,
        opacity: Float = 1f,
        tolerance: Int = 32,
        selection: CanvasSelection? = null,
        referenceForBoundary: Bitmap? = null
    ): Bitmap {
        val w = target.width.coerceAtLeast(1)
        val h = target.height.coerceAtLeast(1)
        val out = target.copy(Bitmap.Config.ARGB_8888, true)
        val outPixels = IntArray(w * h)
        out.getPixels(outPixels, 0, w, 0, 0, w, h)

        val refPixels: IntArray
        val refW: Int
        val refH: Int
        if (referenceForBoundary != null && !referenceForBoundary.isRecycled && referenceForBoundary.width > 0 && referenceForBoundary.height > 0) {
            refW = referenceForBoundary.width
            refH = referenceForBoundary.height
            refPixels = IntArray(refW * refH)
            referenceForBoundary.getPixels(refPixels, 0, refW, 0, 0, refW, refH)
        } else {
            refW = w
            refH = h
            refPixels = outPixels
        }

        val seedX = (normX.coerceIn(0f, 1f) * (w - 1)).toInt()
        val seedY = (normY.coerceIn(0f, 1f) * (h - 1)).toInt()
        val refSeedX = (normX.coerceIn(0f, 1f) * (refW - 1)).toInt()
        val refSeedY = (normY.coerceIn(0f, 1f) * (refH - 1)).toInt()
        val seedColor = refPixels[refSeedY * refW + refSeedX]

        val tol = tolerance.coerceIn(0, 255)
        val alphaFactor = opacity.coerceIn(0f, 1f)
        val fillR = Color.red(fillColor)
        val fillG = Color.green(fillColor)
        val fillB = Color.blue(fillColor)
        val fillA = (Color.alpha(fillColor) * alphaFactor).toInt().coerceIn(0, 255)

        val visited = BooleanArray(w * h)
        val queue = ArrayDeque<Int>(min(w * h, 4096))
        val seedIdx = seedY * w + seedX
        visited[seedIdx] = true
        queue.add(seedIdx)

        val invW = 1f / w.toFloat()
        val invH = 1f / h.toFloat()

        while (queue.isNotEmpty()) {
            val idx = queue.removeFirst()
            val x = idx % w
            val y = idx / w

            if (selection != null && !SelectionEngine.contains(selection, x * invW, y * invH, w, h)) {
                continue
            }

            val rx = if (refW == w) x else (x * refW / w).coerceIn(0, refW - 1)
            val ry = if (refH == h) y else (y * refH / h).coerceIn(0, refH - 1)
            val sample = refPixels[ry * refW + rx]
            if (!colorsWithinTolerance(sample, seedColor, tol)) continue

            outPixels[idx] = blendSrcOver(outPixels[idx], fillA, fillR, fillG, fillB)

            if (x > 0 && !visited[idx - 1]) {
                visited[idx - 1] = true
                queue.add(idx - 1)
            }
            if (x + 1 < w && !visited[idx + 1]) {
                visited[idx + 1] = true
                queue.add(idx + 1)
            }
            if (y > 0 && !visited[idx - w]) {
                visited[idx - w] = true
                queue.add(idx - w)
            }
            if (y + 1 < h && !visited[idx + w]) {
                visited[idx + w] = true
                queue.add(idx + w)
            }
        }

        out.setPixels(outPixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Runs a magic-wand BFS flood-select on [source] from normalized point ([normX], [normY])
     * and returns a [CanvasSelection] using the connected region's outer polygon boundary
     * (falling back to a tight rect if contour tracing yields fewer than 3 vertices).
     */
    fun magicWandSelect(
        source: Bitmap,
        normX: Float,
        normY: Float,
        tolerance: Int = 32
    ): CanvasSelection? {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
        // Downsample to <= 160px longest side for instant selection response on any device
        val maxDim = 160
        val scale = min(1f, maxDim.toFloat() / max(source.width, source.height).toFloat())
        val w = (source.width * scale).toInt().coerceAtLeast(1)
        val h = (source.height * scale).toInt().coerceAtLeast(1)
        val small = if (w == source.width && h == source.height) source else Bitmap.createScaledBitmap(source, w, h, true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== source) small.recycle()

        val sx = (normX.coerceIn(0f, 1f) * (w - 1)).toInt()
        val sy = (normY.coerceIn(0f, 1f) * (h - 1)).toInt()
        val seedColor = pixels[sy * w + sx]
        val tol = tolerance.coerceIn(0, 255)

        val mask = BooleanArray(w * h)
        val visited = BooleanArray(w * h)
        val queue = ArrayDeque<Int>(min(w * h, 2048))
        val seedIdx = sy * w + sx
        visited[seedIdx] = true
        queue.add(seedIdx)

        var minX = sx; var maxX = sx
        var minY = sy; var maxY = sy
        var count = 0

        while (queue.isNotEmpty()) {
            val idx = queue.removeFirst()
            val x = idx % w
            val y = idx / w
            if (!colorsWithinTolerance(pixels[idx], seedColor, tol)) continue
            mask[idx] = true
            count++
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y

            if (x > 0 && !visited[idx - 1]) { visited[idx - 1] = true; queue.add(idx - 1) }
            if (x + 1 < w && !visited[idx + 1]) { visited[idx + 1] = true; queue.add(idx + 1) }
            if (y > 0 && !visited[idx - w]) { visited[idx - w] = true; queue.add(idx - w) }
            if (y + 1 < h && !visited[idx + w]) { visited[idx + w] = true; queue.add(idx + w) }
        }

        if (count == 0) return null

        val l = minX.toFloat() / w.toFloat()
        val t = minY.toFloat() / h.toFloat()
        val r = (maxX + 1).toFloat() / w.toFloat()
        val b = (maxY + 1).toFloat() / h.toFloat()

        val contour = traceOuterContour(mask, w, h, minX, minY, maxX, maxY)
        return if (contour.size >= 3) {
            CanvasSelection(
                shape = SelectionShape.LASSO,
                leftNorm = l,
                topNorm = t,
                rightNorm = r,
                bottomNorm = b,
                polygonNorm = contour
            )
        } else {
            CanvasSelection(shape = SelectionShape.RECT, leftNorm = l, topNorm = t, rightNorm = r, bottomNorm = b)
        }
    }

    /** Traces the outer boundary of a binary region using Moore-neighbor tracing, simplified to <= 120 points. */
    private fun traceOuterContour(
        mask: BooleanArray,
        w: Int,
        h: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int
    ): List<Pair<Float, Float>> {
        var startX = -1
        var startY = -1
        outer@ for (y in minY..maxY) {
            val row = y * w
            for (x in minX..maxX) {
                if (mask[row + x]) {
                    startX = x
                    startY = y
                    break@outer
                }
            }
        }
        if (startX < 0) return emptyList()

        // 8-neighborhood clockwise starting from West
        val dx = intArrayOf(-1, -1, 0, 1, 1, 1, 0, -1)
        val dy = intArrayOf(0, -1, -1, -1, 0, 1, 1, 1)

        val points = ArrayList<Pair<Int, Int>>(256)
        var cx = startX
        var cy = startY
        var backDir = 0
        val maxSteps = (w + h) * 8

        for (step in 0 until maxSteps) {
            points.add(cx to cy)
            var found = false
            for (i in 0 until 8) {
                val dir = (backDir + 1 + i) % 8
                val nx = cx + dx[dir]
                val ny = cy + dy[dir]
                if (nx in 0 until w && ny in 0 until h && mask[ny * w + nx]) {
                    cx = nx
                    cy = ny
                    backDir = (dir + 4) % 8
                    found = true
                    break
                }
            }
            if (!found) break
            if (step > 2 && cx == startX && cy == startY) break
        }

        if (points.size < 3) return emptyList()
        val stride = max(1, points.size / 120)
        val result = ArrayList<Pair<Float, Float>>(min(points.size, 128))
        for (i in points.indices step stride) {
            val (px, py) = points[i]
            result.add(((px + 0.5f) / w.toFloat()) to ((py + 0.5f) / h.toFloat()))
        }
        return result
    }

    internal fun colorsWithinTolerance(a: Int, b: Int, tolerance: Int): Boolean {
        val aa = Color.alpha(a)
        val ba = Color.alpha(b)
        if (abs(aa - ba) > tolerance) return false
        // Two mostly-transparent pixels always match regardless of hidden RGB values
        if (aa <= tolerance && ba <= tolerance) return true
        return abs(Color.red(a) - Color.red(b)) <= tolerance &&
            abs(Color.green(a) - Color.green(b)) <= tolerance &&
            abs(Color.blue(a) - Color.blue(b)) <= tolerance
    }

    private fun blendSrcOver(dst: Int, srcA: Int, srcR: Int, srcG: Int, srcB: Int): Int {
        if (srcA >= 255) return Color.argb(255, srcR, srcG, srcB)
        if (srcA <= 0) return dst
        val dstA = Color.alpha(dst)
        val sa = srcA / 255f
        val da = dstA / 255f
        val outA = sa + da * (1f - sa)
        if (outA <= 1e-4f) return Color.TRANSPARENT
        val r = ((srcR * sa + Color.red(dst) * da * (1f - sa)) / outA).toInt().coerceIn(0, 255)
        val g = ((srcG * sa + Color.green(dst) * da * (1f - sa)) / outA).toInt().coerceIn(0, 255)
        val b = ((srcB * sa + Color.blue(dst) * da * (1f - sa)) / outA).toInt().coerceIn(0, 255)
        return Color.argb((outA * 255f).toInt().coerceIn(0, 255), r, g, b)
    }
}
