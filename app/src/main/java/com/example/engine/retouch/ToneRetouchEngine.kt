package com.example.engine.retouch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import com.example.engine.model.CanvasSelection
import com.example.engine.model.SelectionShape
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

enum class ToneRetouchMode(val label: String) {
    DODGE("Dodge"),
    BURN("Burn"),
    SPONGE("Sponge")
}

enum class ToneRange(val label: String) {
    SHADOWS("Bayangan"),
    MIDTONES("Tengah"),
    HIGHLIGHTS("Terang")
}

enum class SpongeMode(val label: String) {
    SATURATE("Jenuh"),
    DESATURATE("Pudar")
}

/**
 * Pure offline retouching engine for Phase 3 tools:
 * - Dodge (selective lightening by Shadows / Midtones / Highlights)
 * - Burn (selective darkening by Shadows / Midtones / Highlights)
 * - Sponge (selective Saturate / Desaturate)
 * - Lasso Fill (anti-aliased freehand polygon fill respecting selection & Alpha Lock)
 */
object ToneRetouchEngine {

    fun rangeWeight(lumNorm: Float, range: ToneRange): Float {
        val l = lumNorm.coerceIn(0f, 1f)
        return when (range) {
            ToneRange.SHADOWS -> (1f - l).pow(1.45f).coerceIn(0.08f, 1f)
            ToneRange.MIDTONES -> (4f * l * (1f - l)).coerceIn(0.15f, 1f)
            ToneRange.HIGHLIGHTS -> l.pow(1.25f).coerceIn(0.08f, 1f)
        }
    }

    /**
     * Pure pixel-array dab operator so math is blazing fast and directly testable on JVM.
     */
    fun applyToneDabPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        cxPx: Float,
        cyPx: Float,
        radiusPx: Float,
        mode: ToneRetouchMode,
        range: ToneRange = ToneRange.MIDTONES,
        spongeMode: SpongeMode = SpongeMode.SATURATE,
        hardness: Float = 0.45f,
        strength: Float = 0.35f,
        selectionMask: BooleanArray? = null
    ) {
        if (width <= 0 || height <= 0 || radiusPx <= 0.5f) return
        val x0 = (cxPx - radiusPx).toInt().coerceIn(0, width - 1)
        val x1 = (cxPx + radiusPx).toInt().coerceIn(0, width - 1)
        val y0 = (cyPx - radiusPx).toInt().coerceIn(0, height - 1)
        val y1 = (cyPx + radiusPx).toInt().coerceIn(0, height - 1)
        val safeHard = hardness.coerceIn(0.05f, 0.95f)
        val gain = strength.coerceIn(0.02f, 1f)

        for (y in y0..y1) {
            val row = y * width
            val dy = y - cyPx
            for (x in x0..x1) {
                val idx = row + x
                if (selectionMask != null && (idx >= selectionMask.size || !selectionMask[idx])) continue
                val c = pixels[idx]
                val a = (c ushr 24) and 0xFF
                if (a == 0) continue

                val distNorm = hypot(x - cxPx, dy) / radiusPx
                if (distNorm >= 1f) continue
                val falloff = if (distNorm <= safeHard) {
                    1f
                } else {
                    val t = ((1f - distNorm) / (1f - safeHard)).coerceIn(0f, 1f)
                    t * t * (3f - 2f * t) // smoothstep feather
                }

                val r = ((c ushr 16) and 0xFF) / 255f
                val g = ((c ushr 8) and 0xFF) / 255f
                val b = (c and 0xFF) / 255f
                val lum = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f)

                val nr: Float
                val ng: Float
                val nb: Float

                when (mode) {
                    ToneRetouchMode.DODGE -> {
                        val k = gain * falloff * rangeWeight(lum, range) * 0.42f
                        nr = r + (1f - r) * k
                        ng = g + (1f - g) * k
                        nb = b + (1f - b) * k
                    }
                    ToneRetouchMode.BURN -> {
                        val k = gain * falloff * rangeWeight(lum, range) * 0.42f
                        val mul = (1f - k).coerceIn(0f, 1f)
                        nr = r * mul
                        ng = g * mul
                        nb = b * mul
                    }
                    ToneRetouchMode.SPONGE -> {
                        val k = gain * falloff * 0.55f
                        val satScale = if (spongeMode == SpongeMode.SATURATE) 1f + k else (1f - k).coerceAtLeast(0f)
                        nr = lum + (r - lum) * satScale
                        ng = lum + (g - lum) * satScale
                        nb = lum + (b - lum) * satScale
                    }
                }

                val or = (nr * 255f).roundToInt().coerceIn(0, 255)
                val og = (ng * 255f).roundToInt().coerceIn(0, 255)
                val ob = (nb * 255f).roundToInt().coerceIn(0, 255)
                pixels[idx] = (a shl 24) or (or shl 16) or (og shl 8) or ob
            }
        }
    }

    /**
     * Applies a Dodge, Burn, or Sponge brush dab onto [target] (mutating or copying safely),
     * bounded strictly to the dab's bounding box for smooth interactive performance.
     */
    fun applyToneDab(
        target: Bitmap,
        normX: Float,
        normY: Float,
        radiusNorm: Float,
        mode: ToneRetouchMode,
        range: ToneRange,
        spongeMode: SpongeMode,
        hardness: Float,
        strength: Float,
        selection: CanvasSelection? = null,
        docWidth: Int = target.width,
        docHeight: Int = target.height
    ): Bitmap {
        val out = if (target.isMutable) target else target.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width
        val h = out.height
        val radiusPx = (radiusNorm * minOf(w, h)).coerceIn(2f, 220f)
        val cx = normX.coerceIn(0f, 1f) * w
        val cy = normY.coerceIn(0f, 1f) * h

        val x0 = (cx - radiusPx).toInt().coerceIn(0, w - 1)
        val x1 = (cx + radiusPx).toInt().coerceIn(0, w - 1)
        val y0 = (cy - radiusPx).toInt().coerceIn(0, h - 1)
        val y1 = (cy + radiusPx).toInt().coerceIn(0, h - 1)
        val patchW = (x1 - x0 + 1).coerceAtLeast(1)
        val patchH = (y1 - y0 + 1).coerceAtLeast(1)

        val patch = IntArray(patchW * patchH)
        out.getPixels(patch, 0, patchW, x0, y0, patchW, patchH)

        val mask = if (selection != null) {
            BooleanArray(patchW * patchH).also { arr ->
                val invW = 1f / w.toFloat()
                val invH = 1f / h.toFloat()
                for (py in 0 until patchH) {
                    val ny = (y0 + py + 0.5f) * invH
                    val row = py * patchW
                    for (px in 0 until patchW) {
                        val nx = (x0 + px + 0.5f) * invW
                        arr[row + px] = SelectionEngine.contains(selection, nx, ny, docWidth, docHeight)
                    }
                }
            }
        } else null

        applyToneDabPixels(
            pixels = patch,
            width = patchW,
            height = patchH,
            cxPx = cx - x0,
            cyPx = cy - y0,
            radiusPx = radiusPx,
            mode = mode,
            range = range,
            spongeMode = spongeMode,
            hardness = hardness,
            strength = strength,
            selectionMask = mask
        )

        out.setPixels(patch, 0, patchW, x0, y0, patchW, patchH)
        return out
    }

    /**
     * Fills a closed freehand lasso polygon on a copy of [source], respecting [alphaLock]
     * and any active [selection].
     */
    fun fillLassoPolygon(
        source: Bitmap,
        polygonNorm: List<Pair<Float, Float>>,
        color: Int,
        opacity: Float,
        alphaLock: Boolean,
        selection: CanvasSelection? = null
    ): Bitmap {
        if (polygonNorm.size < 3) return source.copy(Bitmap.Config.ARGB_8888, true)
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        val canvas = Canvas(out)

        val fillPath = Path().apply {
            val p0 = polygonNorm.first()
            moveTo(p0.first * w, p0.second * h)
            for (i in 1 until polygonNorm.size) {
                val p = polygonNorm[i]
                lineTo(p.first * w, p.second * h)
            }
            close()
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = Color.argb(
                (opacity.coerceIn(0.05f, 1f) * 255f).roundToInt(),
                Color.red(color),
                Color.green(color),
                Color.blue(color)
            )
            if (alphaLock) {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
        }

        canvas.save()
        if (selection != null && selection.shape != SelectionShape.ALL) {
            val selPath = buildSelectionPath(selection, w, h)
            if (selPath != null) {
                if (selection.inverted) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        canvas.clipOutPath(selPath)
                    } else {
                        @Suppress("DEPRECATION")
                        canvas.clipPath(selPath, android.graphics.Region.Op.DIFFERENCE)
                    }
                } else {
                    canvas.clipPath(selPath)
                }
            }
        }
        canvas.drawPath(fillPath, paint)
        canvas.restore()
        return out
    }

    private fun buildSelectionPath(sel: CanvasSelection, w: Float, h: Float): Path? {
        return when (sel.shape) {
            SelectionShape.ALL -> null
            SelectionShape.RECT -> Path().apply {
                val r = sel.normalizedRect()
                addRect(RectF(r.left * w, r.top * h, r.right * w, r.bottom * h), Path.Direction.CW)
            }
            SelectionShape.ELLIPSE -> Path().apply {
                val r = sel.normalizedRect()
                addOval(RectF(r.left * w, r.top * h, r.right * w, r.bottom * h), Path.Direction.CW)
            }
            SelectionShape.LASSO -> if (sel.polygonNorm.size >= 3) {
                Path().apply {
                    val p0 = sel.polygonNorm.first()
                    moveTo(p0.first * w, p0.second * h)
                    for (i in 1 until sel.polygonNorm.size) {
                        val p = sel.polygonNorm[i]
                        lineTo(p.first * w, p.second * h)
                    }
                    close()
                }
            } else null
        }
    }
}
