package com.example.engine.comic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class ComicSheetTab(val label: String) {
    PANELS("Panel Komik"),
    BUBBLES("Balon Kata")
}

enum class ComicPanelPreset(val label: String) {
    GRID_2H("2 Mendatar"),
    GRID_2V("2 Tegak"),
    GRID_2X2("4 Grid"),
    MANGA_3_DIAG("3 Diagonal"),
    STRIP_4("4 Strip"),
    ACTION_5("5 Aksi")
}

enum class SpeechBubbleStyle(val label: String) {
    ROUNDED("Bulat"),
    OVAL("Oval"),
    CAPTION("Narasi"),
    SHOUT("Teriak"),
    THOUGHT("Pikiran")
}

enum class BubbleTailDir(val label: String) {
    LEFT("Kiri"),
    CENTER("Tengah"),
    RIGHT("Kanan"),
    NONE("Tanpa")
}

data class VectorAnchorNode(
    val x: Float,
    val y: Float,
    val handleDx: Float = 0f,
    val handleDy: Float = 0f,
    val smooth: Boolean = false
) {
    val outX: Float get() = x + handleDx
    val outY: Float get() = y + handleDy
    val inX: Float get() = x - handleDx
    val inY: Float get() = y - handleDy
}

data class VectorPathState(
    val nodes: List<VectorAnchorNode> = emptyList(),
    val selectedNodeIndex: Int = -1,
    val closed: Boolean = false,
    val fillEnabled: Boolean = false
)

/**
 * Pure-Kotlin geometry + Android Canvas renderer for Phase 5:
 * - Comic Panel Divider layouts (with punched transparent frame openings or stroked outlines)
 * - Ready-made Comic Speech Bubbles (rounded, oval, caption, shout, thought + tail direction)
 * - Interactive Cubic Bezier Pen Tool paths (anchors, smooth/corner handles, stroke/fill commit)
 */
object ComicAndVectorEngine {

    /**
     * Generates normalized [0..1] polygon frames for each comic panel preset.
     */
    fun panelPolygons(
        preset: ComicPanelPreset,
        marginNorm: Float = 0.045f,
        gutterNorm: Float = 0.022f
    ): List<List<Pair<Float, Float>>> {
        val m = marginNorm.coerceIn(0.01f, 0.14f)
        val g = gutterNorm.coerceIn(0.004f, 0.07f)
        val l = m
        val t = m
        val r = 1f - m
        val b = 1f - m
        val midX = (l + r) * 0.5f
        val midY = (t + b) * 0.5f

        fun rect(x0: Float, y0: Float, x1: Float, y1: Float): List<Pair<Float, Float>> {
            val safeX1 = maxOf(x0 + 0.02f, x1)
            val safeY1 = maxOf(y0 + 0.02f, y1)
            return listOf(x0 to y0, safeX1 to y0, safeX1 to safeY1, x0 to safeY1)
        }

        return when (preset) {
            ComicPanelPreset.GRID_2H -> listOf(
                rect(l, t, r, midY - g * 0.5f),
                rect(l, midY + g * 0.5f, r, b)
            )
            ComicPanelPreset.GRID_2V -> listOf(
                rect(l, t, midX - g * 0.5f, b),
                rect(midX + g * 0.5f, t, r, b)
            )
            ComicPanelPreset.GRID_2X2 -> listOf(
                rect(l, t, midX - g * 0.5f, midY - g * 0.5f),
                rect(midX + g * 0.5f, t, r, midY - g * 0.5f),
                rect(l, midY + g * 0.5f, midX - g * 0.5f, b),
                rect(midX + g * 0.5f, midY + g * 0.5f, r, b)
            )
            ComicPanelPreset.MANGA_3_DIAG -> {
                val topCut = t + (b - t) * 0.42f
                val slant = (b - t) * 0.055f
                listOf(
                    listOf(
                        l to t,
                        r to t,
                        r to (topCut - slant - g * 0.5f),
                        l to (topCut + slant - g * 0.5f)
                    ),
                    listOf(
                        l to (topCut + slant + g * 0.5f),
                        (midX - g * 0.5f) to (topCut - g * 0.5f + g),
                        (midX - g * 0.5f) to b,
                        l to b
                    ),
                    listOf(
                        (midX + g * 0.5f) to (topCut + g * 0.5f),
                        r to (topCut - slant + g * 0.5f),
                        r to b,
                        (midX + g * 0.5f) to b
                    )
                )
            }
            ComicPanelPreset.STRIP_4 -> {
                val innerH = (b - t - g * 3f).coerceAtLeast(0.2f)
                val rowH = innerH / 4f
                (0..3).map { i ->
                    val y0 = t + i * (rowH + g)
                    rect(l, y0, r, y0 + rowH)
                }
            }
            ComicPanelPreset.ACTION_5 -> {
                val h = b - t
                val row1B = t + h * 0.28f - g * 0.5f
                val row2T = t + h * 0.28f + g * 0.5f
                val row2B = t + h * 0.66f - g * 0.5f
                val row3T = t + h * 0.66f + g * 0.5f
                val split1 = l + (r - l) * 0.62f
                val split2 = l + (r - l) * 0.38f
                listOf(
                    rect(l, t, r, row1B),
                    rect(l, row2T, split1 - g * 0.5f, row2B),
                    rect(split1 + g * 0.5f, row2T, r, row2B),
                    rect(l, row3T, split2 - g * 0.5f, b),
                    rect(split2 + g * 0.5f, row3T, r, b)
                )
            }
        }
    }

    fun renderComicPanelLayer(
        width: Int,
        height: Int,
        preset: ComicPanelPreset,
        marginNorm: Float,
        gutterNorm: Float,
        strokeWidthPx: Float,
        strokeColor: Int,
        fillWhiteGutters: Boolean
    ): Bitmap {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val polys = panelPolygons(preset, marginNorm, gutterNorm)

        if (fillWhiteGutters) {
            canvas.drawColor(Color.WHITE)
            val punchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            }
            polys.forEach { poly ->
                val p = polyToPath(poly, w.toFloat(), h.toFloat())
                canvas.drawPath(p, punchPaint)
            }
        }

        val scale = (minOf(w, h) / 720f).coerceAtLeast(0.5f)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (strokeWidthPx * scale).coerceAtLeast(1.5f)
            color = strokeColor
            strokeJoin = Paint.Join.MITER
        }
        polys.forEach { poly ->
            val p = polyToPath(poly, w.toFloat(), h.toFloat())
            canvas.drawPath(p, strokePaint)
        }
        return out
    }

    private fun polyToPath(poly: List<Pair<Float, Float>>, w: Float, h: Float): Path = Path().apply {
        val p0 = poly.first()
        moveTo(p0.first * w, p0.second * h)
        for (i in 1 until poly.size) {
            lineTo(poly[i].first * w, poly[i].second * h)
        }
        close()
    }

    fun buildSpeechBubblePath(
        cx: Float,
        cy: Float,
        halfW: Float,
        halfH: Float,
        style: SpeechBubbleStyle,
        tailDir: BubbleTailDir
    ): Path {
        val path = Path()
        val rect = RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)

        when (style) {
            SpeechBubbleStyle.OVAL -> path.addOval(rect, Path.Direction.CW)
            SpeechBubbleStyle.ROUNDED -> {
                val r = minOf(halfW, halfH) * 0.58f
                path.addRoundRect(rect, r, r, Path.Direction.CW)
            }
            SpeechBubbleStyle.CAPTION -> {
                val r = minOf(halfW, halfH) * 0.08f
                path.addRoundRect(rect, r, r, Path.Direction.CW)
            }
            SpeechBubbleStyle.SHOUT -> {
                val spikes = 16
                for (i in 0 until spikes * 2) {
                    val ang = (i.toDouble() / (spikes * 2)) * 2.0 * PI
                    val k = if (i % 2 == 0) 1.06f else 0.78f
                    val px = cx + cos(ang).toFloat() * halfW * k
                    val py = cy + sin(ang).toFloat() * halfH * k
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            SpeechBubbleStyle.THOUGHT -> {
                val puffs = 12
                for (i in 0 until puffs) {
                    val ang = (i.toDouble() / puffs) * 2.0 * PI
                    val px = cx + cos(ang).toFloat() * halfW * 0.80f
                    val py = cy + sin(ang).toFloat() * halfH * 0.76f
                    val pr = minOf(halfW, halfH) * 0.34f
                    path.addCircle(px, py, pr, Path.Direction.CW)
                }
                path.addOval(RectF(cx - halfW * 0.78f, cy - halfH * 0.72f, cx + halfW * 0.78f, cy + halfH * 0.72f), Path.Direction.CW)
            }
        }

        if (tailDir != BubbleTailDir.NONE && style != SpeechBubbleStyle.CAPTION) {
            val tx = when (tailDir) {
                BubbleTailDir.LEFT -> cx - halfW * 0.45f
                BubbleTailDir.CENTER -> cx
                BubbleTailDir.RIGHT -> cx + halfW * 0.45f
                BubbleTailDir.NONE -> cx
            }
            val tipX = when (tailDir) {
                BubbleTailDir.LEFT -> cx - halfW * 0.68f
                BubbleTailDir.CENTER -> cx - halfW * 0.08f
                BubbleTailDir.RIGHT -> cx + halfW * 0.68f
                BubbleTailDir.NONE -> cx
            }
            val baseY = cy + halfH * 0.82f
            val tipY = cy + halfH * 1.44f
            if (style == SpeechBubbleStyle.THOUGHT) {
                path.addCircle((tx + tipX) * 0.5f, baseY + halfH * 0.28f, minOf(halfW, halfH) * 0.14f, Path.Direction.CW)
                path.addCircle(tipX, tipY - halfH * 0.06f, minOf(halfW, halfH) * 0.08f, Path.Direction.CW)
            } else {
                val tail = Path().apply {
                    moveTo(tx - halfW * 0.13f, baseY)
                    lineTo(tipX, tipY)
                    lineTo(tx + halfW * 0.13f, baseY)
                    close()
                }
                path.op(tail, Path.Op.UNION)
            }
        }
        return path
    }

    fun renderSpeechBubbleLayer(
        width: Int,
        height: Int,
        style: SpeechBubbleStyle,
        tailDir: BubbleTailDir,
        strokeWidthPx: Float,
        strokeColor: Int,
        fillColor: Int
    ): Bitmap {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val halfW = w * 0.30f
        val halfH = h * 0.13f
        val cx = w * 0.5f
        val cy = h * 0.44f
        val path = buildSpeechBubblePath(cx, cy, halfW, halfH, style, tailDir)

        val scale = (minOf(w, h) / 720f).coerceAtLeast(0.5f)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            color = fillColor
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (strokeWidthPx * scale).coerceAtLeast(1.5f)
            color = strokeColor
            strokeJoin = Paint.Join.ROUND
        }

        // Fill first, then crisp outer stroke so tail merges seamlessly with the body
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)
        return out
    }

    /** Pure-Kotlin cubic Bezier evaluator for unit tests and curve sampling. */
    fun cubicBezierPoint(
        p0: Pair<Float, Float>,
        p1: Pair<Float, Float>,
        p2: Pair<Float, Float>,
        p3: Pair<Float, Float>,
        t: Float
    ): Pair<Float, Float> {
        val u = 1f - t
        val uu = u * u
        val uuu = uu * u
        val tt = t * t
        val ttt = tt * t
        val x = uuu * p0.first + 3f * uu * t * p1.first + 3f * u * tt * p2.first + ttt * p3.first
        val y = uuu * p0.second + 3f * uu * t * p1.second + 3f * u * tt * p2.second + ttt * p3.second
        return x to y
    }

    fun buildVectorPath(
        nodes: List<VectorAnchorNode>,
        closed: Boolean,
        width: Float,
        height: Float
    ): Path {
        val path = Path()
        if (nodes.isEmpty()) return path
        val n0 = nodes.first()
        path.moveTo(n0.x * width, n0.y * height)
        for (i in 1 until nodes.size) {
            val prev = nodes[i - 1]
            val cur = nodes[i]
            path.cubicTo(
                prev.outX * width, prev.outY * height,
                cur.inX * width, cur.inY * height,
                cur.x * width, cur.y * height
            )
        }
        if (closed && nodes.size >= 3) {
            val last = nodes.last()
            path.cubicTo(
                last.outX * width, last.outY * height,
                n0.inX * width, n0.inY * height,
                n0.x * width, n0.y * height
            )
            path.close()
        }
        return path
    }

    fun renderVectorPathOntoBitmap(
        source: Bitmap,
        nodes: List<VectorAnchorNode>,
        closed: Boolean,
        strokeWidthPx: Float,
        strokeColor: Int,
        fillEnabled: Boolean,
        opacity: Float,
        alphaLock: Boolean
    ): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        if (nodes.size < 2) return out
        val canvas = Canvas(out)
        val path = buildVectorPath(nodes, closed, out.width.toFloat(), out.height.toFloat())
        val alpha = (opacity.coerceIn(0.05f, 1f) * 255f).toInt().coerceIn(0, 255)
        val paintColor = Color.argb(alpha, Color.red(strokeColor), Color.green(strokeColor), Color.blue(strokeColor))

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = paintColor
            if (fillEnabled && closed && nodes.size >= 3) {
                style = Paint.Style.FILL
            } else {
                style = Paint.Style.STROKE
                strokeWidth = strokeWidthPx.coerceAtLeast(1.5f)
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            if (alphaLock) {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
        }
        canvas.drawPath(path, paint)
        return out
    }
}
