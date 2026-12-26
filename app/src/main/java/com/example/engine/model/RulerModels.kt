package com.example.engine.model

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class DrawingRulerType(val label: String) {
    OFF("OFF"),
    STRAIGHT("Lurus"),
    CIRCLE("Lingkaran"),
    ELLIPSE("Elips"),
    RADIAL("Radial"),
    PERSP_1("1 Titik"),
    PERSP_2("2 Titik"),
    PERSP_3("3 Titik")
}

enum class SymmetryRulerType(val label: String) {
    OFF("OFF"),
    MIRROR_H("Cermin H"),
    MIRROR_V("Cermin V"),
    QUAD("4 Arah"),
    RADIAL_6("Rotasi 6×")
}

data class RulerGuidePreset(
    val id: String,
    val name: String,
    val centerNormX: Float,
    val centerNormY: Float,
    val angleDeg: Float
)

data class DrawingRulerState(
    val type: DrawingRulerType = DrawingRulerType.OFF,
    val symmetryType: SymmetryRulerType = SymmetryRulerType.OFF,
    val centerNormX: Float = 0.5f,
    val centerNormY: Float = 0.5f,
    val angleDeg: Float = 0f,
    val spacingPx: Float = 96f,
    val circleRadiusNorm: Float = 0.24f,
    val ellipseRxNorm: Float = 0.30f,
    val ellipseRyNorm: Float = 0.18f,
    val symCenterNormX: Float = 0.5f,
    val symCenterNormY: Float = 0.5f,
    val rulerColor: Int = 0xFFE53935.toInt(),
    val symmetryColor: Int = 0xFF1E88E5.toInt(),
    val savedStraightRulers: List<RulerGuidePreset> = emptyList(),
    val selectedPresetId: String? = null,
    // Phase 6: 1/2/3-point perspective vanishing points (normalized [0..1] doc coords)
    val vp1NormX: Float = 0.50f,
    val vp1NormY: Float = 0.42f,
    val vp2NormX: Float = 0.90f,
    val vp2NormY: Float = 0.42f,
    val vp3NormX: Float = 0.50f,
    val vp3NormY: Float = 0.94f,
    val showHorizonLine: Boolean = true
) {
    val isAnyActive: Boolean
        get() = type != DrawingRulerType.OFF || symmetryType != SymmetryRulerType.OFF

    val isPerspective: Boolean
        get() = type == DrawingRulerType.PERSP_1 ||
            type == DrawingRulerType.PERSP_2 ||
            type == DrawingRulerType.PERSP_3
}

/**
 * Pure-Kotlin geometry helpers for ibisPaint-style drawing rulers:
 * snapping stroke coordinates and expanding symmetry segments.
 */
object RulerGeometry {

    fun normalizeAngleDeg(deg: Float): Float {
        var a = deg % 360f
        if (a > 180f) a -= 360f
        if (a <= -180f) a += 360f
        return a
    }

    /** Gently snaps angle to cardinal/45° angles just like ibisPaint. */
    fun snapAngleDeg(rawDeg: Float, thresholdDeg: Float = 2.6f): Pair<Float, Boolean> {
        val norm = normalizeAngleDeg(rawDeg)
        val targets = floatArrayOf(0f, 45f, -45f, 90f, -90f, 135f, -135f, 180f, -180f)
        for (t in targets) {
            if (abs(norm - t) <= thresholdDeg) {
                return (if (t == -180f) 180f else t) to true
            }
        }
        return norm to false
    }

    /**
     * Projects a moving stroke point ([curNormX], [curNormY]) onto the active drawing ruler
     * constraint anchored by the stroke's initial point ([startNormX], [startNormY]).
     */
    fun snapStrokePoint(
        ruler: DrawingRulerState,
        startNormX: Float,
        startNormY: Float,
        curNormX: Float,
        curNormY: Float,
        docW: Int,
        docH: Int
    ): Pair<Float, Float> {
        if (ruler.type == DrawingRulerType.OFF) return curNormX to curNormY
        val w = docW.coerceAtLeast(1).toFloat()
        val h = docH.coerceAtLeast(1).toFloat()
        val cx = ruler.centerNormX * w
        val cy = ruler.centerNormY * h
        val sx = startNormX * w
        val sy = startNormY * h
        val px = curNormX * w
        val py = curNormY * h

        return when (ruler.type) {
            DrawingRulerType.OFF -> curNormX to curNormY

            DrawingRulerType.STRAIGHT -> {
                val rad = Math.toRadians(ruler.angleDeg.toDouble())
                val ux = cos(rad).toFloat()
                val uy = sin(rad).toFloat()
                val proj = (px - sx) * ux + (py - sy) * uy
                val nx = ((sx + ux * proj) / w).coerceIn(0f, 1f)
                val ny = ((sy + uy * proj) / h).coerceIn(0f, 1f)
                nx to ny
            }

            DrawingRulerType.CIRCLE -> {
                val radius = hypot((sx - cx).toDouble(), (sy - cy).toDouble()).toFloat().coerceAtLeast(4f)
                val dx = px - cx
                val dy = py - cy
                val d = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1e-4f)
                val nx = ((cx + dx / d * radius) / w).coerceIn(0f, 1f)
                val ny = ((cy + dy / d * radius) / h).coerceIn(0f, 1f)
                nx to ny
            }

            DrawingRulerType.ELLIPSE -> {
                val rad = Math.toRadians(ruler.angleDeg.toDouble())
                val ca = cos(rad).toFloat()
                val sa = sin(rad).toFloat()
                val baseRx = (ruler.ellipseRxNorm * w).coerceAtLeast(8f)
                val baseRy = (ruler.ellipseRyNorm * h).coerceAtLeast(8f)
                val aspect = baseRx / baseRy
                // Rotate start & current into ruler-local axes
                val sdx = sx - cx; val sdy = sy - cy
                val lsx = sdx * ca + sdy * sa
                val lsy = -sdx * sa + sdy * ca
                val scaleRadius = hypot((lsx / aspect).toDouble(), lsy.toDouble()).toFloat().coerceAtLeast(4f)
                val rx = scaleRadius * aspect
                val ry = scaleRadius

                val cdx = px - cx; val cdy = py - cy
                val lcx = cdx * ca + cdy * sa
                val lcy = -cdx * sa + cdy * ca
                val normAng = kotlin.math.atan2((lcy / ry).toDouble(), (lcx / rx).toDouble())
                val ex = (rx * cos(normAng)).toFloat()
                val ey = (ry * sin(normAng)).toFloat()
                // Rotate back to doc space
                val wx = cx + ex * ca - ey * sa
                val wy = cy + ex * sa + ey * ca
                (wx / w).coerceIn(0f, 1f) to (wy / h).coerceIn(0f, 1f)
            }

            DrawingRulerType.RADIAL -> {
                val rdx = sx - cx
                val rdy = sy - cy
                val rd = hypot(rdx.toDouble(), rdy.toDouble()).toFloat()
                if (rd < 1e-3f) return curNormX to curNormY
                val ux = rdx / rd
                val uy = rdy / rd
                val proj = (px - cx) * ux + (py - cy) * uy
                val nx = ((cx + ux * proj) / w).coerceIn(0f, 1f)
                val ny = ((cy + uy * proj) / h).coerceIn(0f, 1f)
                nx to ny
            }

            DrawingRulerType.PERSP_1,
            DrawingRulerType.PERSP_2,
            DrawingRulerType.PERSP_3 -> {
                snapToPerspectiveAxes(ruler, sx, sy, px, py, w, h)
            }
        }
    }

    /**
     * Picks the axis (vanishing point ray or orthogonal horizontal/vertical axis)
     * that best aligns with the user's stroke direction `(sx, sy) -> (px, py)`.
     */
    fun snapToPerspectiveAxes(
        ruler: DrawingRulerState,
        sx: Float,
        sy: Float,
        px: Float,
        py: Float,
        w: Float,
        h: Float
    ): Pair<Float, Float> {
        val mdx = px - sx
        val mdy = py - sy
        val mLen = hypot(mdx.toDouble(), mdy.toDouble()).toFloat()
        if (mLen < 1.5f) return (px / w).coerceIn(0f, 1f) to (py / h).coerceIn(0f, 1f)
        val mx = mdx / mLen
        val my = mdy / mLen

        val candidateDirs = mutableListOf<Pair<Float, Float>>()

        fun addVpDir(vxNorm: Float, vyNorm: Float) {
            val dx = vxNorm * w - sx
            val dy = vyNorm * h - sy
            val d = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (d > 1e-3f) candidateDirs.add((dx / d) to (dy / d))
        }

        when (ruler.type) {
            DrawingRulerType.PERSP_1 -> {
                addVpDir(ruler.vp1NormX, ruler.vp1NormY)
                candidateDirs.add(1f to 0f) // Horizontal
                candidateDirs.add(0f to 1f) // Vertical
            }
            DrawingRulerType.PERSP_2 -> {
                addVpDir(ruler.vp1NormX, ruler.vp1NormY)
                addVpDir(ruler.vp2NormX, ruler.vp2NormY)
                candidateDirs.add(0f to 1f) // Vertical
            }
            DrawingRulerType.PERSP_3 -> {
                addVpDir(ruler.vp1NormX, ruler.vp1NormY)
                addVpDir(ruler.vp2NormX, ruler.vp2NormY)
                addVpDir(ruler.vp3NormX, ruler.vp3NormY)
            }
            else -> return (px / w).coerceIn(0f, 1f) to (py / h).coerceIn(0f, 1f)
        }

        var bestUx = mx
        var bestUy = my
        var bestAlign = -1f
        for ((ux, uy) in candidateDirs) {
            val align = abs(mx * ux + my * uy)
            if (align > bestAlign) {
                bestAlign = align
                bestUx = ux
                bestUy = uy
            }
        }
        val proj = mdx * bestUx + mdy * bestUy
        return ((sx + bestUx * proj) / w).coerceIn(0f, 1f) to
            ((sy + bestUy * proj) / h).coerceIn(0f, 1f)
    }

    /**
     * Expands a single bitmap-pixel line segment into all mirrored/rotated symmetry copies.
     * Each returned FloatArray has size 4: [x0, y0, x1, y1].
     */
    fun expandSymmetrySegments(
        ruler: DrawingRulerState,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        bmpW: Float,
        bmpH: Float
    ): List<FloatArray> {
        val sx = ruler.symCenterNormX * bmpW
        val sy = ruler.symCenterNormY * bmpH
        return when (ruler.symmetryType) {
            SymmetryRulerType.OFF -> listOf(floatArrayOf(x0, y0, x1, y1))
            SymmetryRulerType.MIRROR_H -> listOf(
                floatArrayOf(x0, y0, x1, y1),
                floatArrayOf(2f * sx - x0, y0, 2f * sx - x1, y1)
            )
            SymmetryRulerType.MIRROR_V -> listOf(
                floatArrayOf(x0, y0, x1, y1),
                floatArrayOf(x0, 2f * sy - y0, x1, 2f * sy - y1)
            )
            SymmetryRulerType.QUAD -> listOf(
                floatArrayOf(x0, y0, x1, y1),
                floatArrayOf(2f * sx - x0, y0, 2f * sx - x1, y1),
                floatArrayOf(x0, 2f * sy - y0, x1, 2f * sy - y1),
                floatArrayOf(2f * sx - x0, 2f * sy - y0, 2f * sx - x1, 2f * sy - y1)
            )
            SymmetryRulerType.RADIAL_6 -> {
                val list = ArrayList<FloatArray>(6)
                for (i in 0 until 6) {
                    val rad = Math.toRadians((i * 60).toDouble())
                    val ca = cos(rad).toFloat()
                    val sa = sin(rad).toFloat()
                    val dx0 = x0 - sx; val dy0 = y0 - sy
                    val dx1 = x1 - sx; val dy1 = y1 - sy
                    list.add(
                        floatArrayOf(
                            sx + dx0 * ca - dy0 * sa,
                            sy + dx0 * sa + dy0 * ca,
                            sx + dx1 * ca - dy1 * sa,
                            sy + dx1 * sa + dy1 * ca
                        )
                    )
                }
                list
            }
        }
    }
}
