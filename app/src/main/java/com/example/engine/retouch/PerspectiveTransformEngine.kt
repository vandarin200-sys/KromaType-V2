package com.example.engine.retouch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.abs

enum class QuadTransformMode(val label: String) {
    DISTORT("Bebas"),
    PERSPECTIVE("Perspektif"),
    SKEW("Miring")
}

/**
 * Normalized corner coordinates [0..1] for the 4 corners of a layer quad:
 * index 0 = TL, 1 = TR, 2 = BR, 3 = BL
 */
data class QuadCornersNorm(
    val tl: Pair<Float, Float> = 0f to 0f,
    val tr: Pair<Float, Float> = 1f to 0f,
    val br: Pair<Float, Float> = 1f to 1f,
    val bl: Pair<Float, Float> = 0f to 1f
) {
    fun cornerAt(index: Int): Pair<Float, Float> = when (index) {
        0 -> tl
        1 -> tr
        2 -> br
        else -> bl
    }

    fun isIdentity(eps: Float = 0.002f): Boolean =
        abs(tl.first) < eps && abs(tl.second) < eps &&
            abs(tr.first - 1f) < eps && abs(tr.second) < eps &&
            abs(br.first - 1f) < eps && abs(br.second - 1f) < eps &&
            abs(bl.first) < eps && abs(bl.second - 1f) < eps

    fun toPointList(): List<Pair<Float, Float>> = listOf(tl, tr, br, bl)

    companion object {
        fun full(): QuadCornersNorm = QuadCornersNorm()
    }
}

data class QuadTransformState(
    val active: Boolean = false,
    val targetLayerId: String? = null,
    val targetLayerName: String = "",
    val mode: QuadTransformMode = QuadTransformMode.DISTORT,
    val corners: QuadCornersNorm = QuadCornersNorm.full()
)

/**
 * Pure-Kotlin geometry engine + Android Matrix.setPolyToPoly bitmap warper for
 * Free Distort, Symmetric Perspective, and Parallel-Edge Skew transforms.
 */
object PerspectiveTransformEngine {

    /**
     * Moves corner [handleIndex] (0=TL, 1=TR, 2=BR, 3=BL) by delta (dx, dy) in normalized
     * document coordinates according to [mode]. Rejects drags that would invert or fold the quad.
     */
    fun applyCornerDrag(
        current: QuadCornersNorm,
        handleIndex: Int,
        dx: Float,
        dy: Float,
        mode: QuadTransformMode
    ): QuadCornersNorm {
        val clamp = { v: Float -> v.coerceIn(-0.45f, 1.45f) }
        val next = when (mode) {
            QuadTransformMode.DISTORT -> when (handleIndex) {
                0 -> current.copy(tl = clamp(current.tl.first + dx) to clamp(current.tl.second + dy))
                1 -> current.copy(tr = clamp(current.tr.first + dx) to clamp(current.tr.second + dy))
                2 -> current.copy(br = clamp(current.br.first + dx) to clamp(current.br.second + dy))
                else -> current.copy(bl = clamp(current.bl.first + dx) to clamp(current.bl.second + dy))
            }

            QuadTransformMode.PERSPECTIVE -> {
                val dominantlyHorizontal = abs(dx) >= abs(dy)
                when (handleIndex) {
                    0 -> if (dominantlyHorizontal) {
                        current.copy(
                            tl = clamp(current.tl.first + dx) to current.tl.second,
                            tr = clamp(current.tr.first - dx) to current.tr.second
                        )
                    } else {
                        current.copy(
                            tl = current.tl.first to clamp(current.tl.second + dy),
                            bl = current.bl.first to clamp(current.bl.second - dy)
                        )
                    }
                    1 -> if (dominantlyHorizontal) {
                        current.copy(
                            tr = clamp(current.tr.first + dx) to current.tr.second,
                            tl = clamp(current.tl.first - dx) to current.tl.second
                        )
                    } else {
                        current.copy(
                            tr = current.tr.first to clamp(current.tr.second + dy),
                            br = current.br.first to clamp(current.br.second - dy)
                        )
                    }
                    2 -> if (dominantlyHorizontal) {
                        current.copy(
                            br = clamp(current.br.first + dx) to current.br.second,
                            bl = clamp(current.bl.first - dx) to current.bl.second
                        )
                    } else {
                        current.copy(
                            br = current.br.first to clamp(current.br.second + dy),
                            tr = current.tr.first to clamp(current.tr.second - dy)
                        )
                    }
                    else -> if (dominantlyHorizontal) {
                        current.copy(
                            bl = clamp(current.bl.first + dx) to current.bl.second,
                            br = clamp(current.br.first - dx) to current.br.second
                        )
                    } else {
                        current.copy(
                            bl = current.bl.first to clamp(current.bl.second + dy),
                            tl = current.tl.first to clamp(current.tl.second - dy)
                        )
                    }
                }
            }

            QuadTransformMode.SKEW -> {
                // Keep opposite edges parallel by moving the paired adjacent corner together
                val dominantlyHorizontal = abs(dx) >= abs(dy)
                when (handleIndex) {
                    0, 1 -> if (dominantlyHorizontal) {
                        current.copy(
                            tl = clamp(current.tl.first + dx) to current.tl.second,
                            tr = clamp(current.tr.first + dx) to current.tr.second
                        )
                    } else {
                        if (handleIndex == 0) {
                            current.copy(
                                tl = current.tl.first to clamp(current.tl.second + dy),
                                bl = current.bl.first to clamp(current.bl.second + dy)
                            )
                        } else {
                            current.copy(
                                tr = current.tr.first to clamp(current.tr.second + dy),
                                br = current.br.first to clamp(current.br.second + dy)
                            )
                        }
                    }
                    else -> if (dominantlyHorizontal) {
                        current.copy(
                            bl = clamp(current.bl.first + dx) to current.bl.second,
                            br = clamp(current.br.first + dx) to current.br.second
                        )
                    } else {
                        if (handleIndex == 3) {
                            current.copy(
                                tl = current.tl.first to clamp(current.tl.second + dy),
                                bl = current.bl.first to clamp(current.bl.second + dy)
                            )
                        } else {
                            current.copy(
                                tr = current.tr.first to clamp(current.tr.second + dy),
                                br = current.br.first to clamp(current.br.second + dy)
                            )
                        }
                    }
                }
            }
        }
        return if (isConvexQuad(next)) next else current
    }

    /**
     * Checks strict clockwise convexity so Matrix.setPolyToPoly never folds or degenerates.
     */
    fun isConvexQuad(q: QuadCornersNorm): Boolean {
        if (com.example.engine.core.NativeRustCore.isLoaded) {
            val arr = floatArrayOf(
                q.tl.first, q.tl.second,
                q.tr.first, q.tr.second,
                q.br.first, q.br.second,
                q.bl.first, q.bl.second
            )
            com.example.engine.core.NativeRustCore.isConvexQuad(arr)?.let { return it }
        }
        val pts = q.toPointList()
        var positiveCount = 0
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val cross = (b.first - a.first) * (c.second - b.second) -
                (b.second - a.second) * (c.first - b.first)
            if (cross <= 0.002f) return false
            positiveCount++
        }
        return positiveCount == 4
    }

    /**
     * Bilinear point interpolation inside [q] for drawing crisp perspective preview grid lines.
     */
    fun interpolateQuad(q: QuadCornersNorm, u: Float, v: Float): Pair<Float, Float> {
        if (com.example.engine.core.NativeRustCore.isLoaded) {
            val arr = floatArrayOf(
                q.tl.first, q.tl.second,
                q.tr.first, q.tr.second,
                q.br.first, q.br.second,
                q.bl.first, q.bl.second
            )
            com.example.engine.core.NativeRustCore.interpolateQuad(arr, u, v)?.let { return it }
        }
        val topX = q.tl.first + (q.tr.first - q.tl.first) * u
        val topY = q.tl.second + (q.tr.second - q.tl.second) * u
        val botX = q.bl.first + (q.br.first - q.bl.first) * u
        val botY = q.bl.second + (q.br.second - q.bl.second) * u
        return (topX + (botX - topX) * v) to (topY + (botY - topY) * v)
    }

    /**
     * Warps [source] bitmap into the destination normalized quad using projective homography.
     */
    fun warpBitmap(
        source: Bitmap,
        dstCorners: QuadCornersNorm,
        outputWidth: Int = source.width,
        outputHeight: Int = source.height
    ): Bitmap {
        val w = outputWidth.coerceAtLeast(1)
        val h = outputHeight.coerceAtLeast(1)
        if (dstCorners.isIdentity()) return source.copy(Bitmap.Config.ARGB_8888, true)

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val sw = source.width.toFloat()
        val sh = source.height.toFloat()
        val src = floatArrayOf(
            0f, 0f,
            sw, 0f,
            sw, sh,
            0f, sh
        )
        val dst = floatArrayOf(
            dstCorners.tl.first * w, dstCorners.tl.second * h,
            dstCorners.tr.first * w, dstCorners.tr.second * h,
            dstCorners.br.first * w, dstCorners.br.second * h,
            dstCorners.bl.first * w, dstCorners.bl.second * h
        )
        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(src, 0, dst, 0, 4)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (ok) {
            canvas.drawBitmap(source, matrix, paint)
        } else {
            canvas.drawBitmap(source, 0f, 0f, paint)
        }
        return out
    }
}
