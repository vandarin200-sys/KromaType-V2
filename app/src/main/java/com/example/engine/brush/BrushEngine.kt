package com.example.engine.brush

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.example.engine.model.BrushStyleKind
import com.example.engine.model.BrushTipPreset
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Shared real Android Canvas brush renderer used for BOTH live painting on document layers
 * AND rendering silky smooth ibisPaint-style S-curve preview strips inside the Brush Picker.
 *
 * Eliminates the old "polka-dot" rendering by using continuous sub-pixel interpolation,
 * tapered widths, angled calligraphy/flat nibs, multi-bristle impasto lanes, smooth radial
 * airbrush gradients, organic pencil/charcoal grain, wet watercolor edge pooling, and
 * twin-line parallel pens.
 */
object BrushEngine {

    /**
     * Paints one continuous segment from ([x0], [y0]) to ([x1], [y1]) onto [canvas].
     *
     * [widthFactor] smoothly scales the nib thickness (used for start/end tapering in previews
     * and dynamic fast/slow strokes).
     */
    fun drawSegment(
        canvas: Canvas,
        preset: BrushTipPreset,
        colorArgb: Int,
        opacity: Float,
        hardness: Float,
        spacing: Float,
        scatter: Float,
        strokeWidth: Float,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        widthFactor: Float = 1f,
        isEraser: Boolean = false,
        alphaLock: Boolean = false,
        seedOffset: Double = 0.0
    ) {
        val w = (strokeWidth * widthFactor).coerceAtLeast(1.0f)
        val alphaInt = (opacity.coerceIn(0.02f, 1f) * 255f).toInt().coerceIn(4, 255)
        val r = Color.red(colorArgb)
        val g = Color.green(colorArgb)
        val b = Color.blue(colorArgb)

        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isDither = true
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.strokeWidth = w
            if (isEraser) {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                color = Color.TRANSPARENT
            } else {
                color = Color.argb(alphaInt, r, g, b)
                if (alphaLock) {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
            }
        }

        if (isEraser) {
            if (hardness < 0.85f) {
                basePaint.maskFilter = BlurMaskFilter((w * 0.35f * (1f - hardness * 0.65f)).coerceAtLeast(1.2f), BlurMaskFilter.Blur.NORMAL)
            }
            if (x0 == x1 && y0 == y1) {
                basePaint.style = Paint.Style.FILL
                canvas.drawCircle(x1, y1, w * 0.5f, basePaint)
            } else {
                basePaint.style = Paint.Style.STROKE
                canvas.drawLine(x0, y0, x1, y1, basePaint)
            }
            return
        }

        val dx = x1 - x0
        val dy = y1 - y0
        val dist = hypot(dx, dy)

        when (preset.styleKind) {
            BrushStyleKind.SMOOTH_PEN,
            BrushStyleKind.MAPPING_PEN,
            BrushStyleKind.TAPER_PEN -> {
                basePaint.style = Paint.Style.STROKE
                if (hardness < 0.88f) {
                    basePaint.maskFilter = BlurMaskFilter((w * 0.24f * (1f - hardness)).coerceAtLeast(0.8f), BlurMaskFilter.Blur.NORMAL)
                }
                if (dist < 0.5f) {
                    basePaint.style = Paint.Style.FILL
                    canvas.drawCircle(x1, y1, w * 0.5f, basePaint)
                } else {
                    canvas.drawLine(x0, y0, x1, y1, basePaint)
                }
            }

            BrushStyleKind.BLEED_PEN -> {
                // Soft feathering ink halo behind crisp core line
                val bleed = preset.bleedAmount.coerceIn(0.25f, 1f)
                val haloPaint = Paint(basePaint).apply {
                    style = Paint.Style.STROKE
                    this.strokeWidth = w * (1f + 0.9f * bleed)
                    color = Color.argb((alphaInt * 0.28f * bleed).toInt().coerceIn(4, 120), r, g, b)
                    maskFilter = BlurMaskFilter((w * 0.55f * bleed).coerceAtLeast(1.5f), BlurMaskFilter.Blur.NORMAL)
                }
                if (dist < 0.5f) {
                    haloPaint.style = Paint.Style.FILL
                    canvas.drawCircle(x1, y1, w * (0.5f + 0.45f * bleed), haloPaint)
                } else {
                    canvas.drawLine(x0, y0, x1, y1, haloPaint)
                }

                // Organic tiny edge bleed specks strictly hugging the ink line
                val speckPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    if (alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                val steps = (dist / (w * 0.55f).coerceAtLeast(2.5f)).toInt().coerceIn(1, 20)
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val px = x0 + dx * t
                    val py = y0 + dy * t
                    val s = pseudoRand(px, py, i * 13.7 + seedOffset)
                    if (s > 0.42f) {
                        val ang = s * PI * 2.0
                        val off = w * (0.35f + (s - 0.42f) * 0.8f * bleed)
                        speckPaint.color = Color.argb((alphaInt * 0.35f).toInt().coerceIn(6, 130), r, g, b)
                        canvas.drawCircle(px + cos(ang).toFloat() * off, py + sin(ang).toFloat() * off, (w * 0.16f).coerceAtLeast(0.8f), speckPaint)
                    }
                }

                // Crisp ink core
                basePaint.style = Paint.Style.STROKE
                if (dist < 0.5f) {
                    basePaint.style = Paint.Style.FILL
                    canvas.drawCircle(x1, y1, w * 0.5f, basePaint)
                } else {
                    canvas.drawLine(x0, y0, x1, y1, basePaint)
                }
            }

            BrushStyleKind.CALLIGRAPHY -> {
                // Continuous angled ribbon stamps (zero dots!)
                val angle = preset.nibAngleDeg
                val aspect = preset.aspectRatio.coerceIn(0.16f, 0.65f)
                val step = (w * 0.12f).coerceIn(0.8f, 3.0f)
                val steps = (dist / step).toInt().coerceIn(1, 96)
                val nibPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = Color.argb(alphaInt, r, g, b)
                    if (alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                val halfLen = w * 0.55f
                val halfThick = (w * 0.55f * aspect).coerceAtLeast(0.9f)
                val oval = RectF(-halfLen, -halfThick, halfLen, halfThick)
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val px = x0 + dx * t
                    val py = y0 + dy * t
                    canvas.save()
                    canvas.translate(px, py)
                    canvas.rotate(angle)
                    canvas.drawOval(oval, nibPaint)
                    canvas.restore()
                }
            }

            BrushStyleKind.FLAT_BRUSH -> {
                // Wide crisp rectangular flat nib following stroke or fixed tilt
                val strokeAngle = if (dist > 0.6f) Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() else preset.nibAngleDeg
                val aspect = preset.aspectRatio.coerceIn(0.22f, 0.55f)
                val step = (w * 0.14f).coerceIn(0.9f, 3.2f)
                val steps = (dist / step).toInt().coerceIn(1, 90)
                val nibPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = Color.argb((alphaInt * 0.86f).toInt().coerceIn(8, 255), r, g, b)
                    if (alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                val halfL = (w * 0.52f * aspect).coerceAtLeast(1.2f)
                val halfW = w * 0.56f
                val rect = RectF(-halfL, -halfW, halfL, halfW)
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val px = x0 + dx * t
                    val py = y0 + dy * t
                    canvas.save()
                    canvas.translate(px, py)
                    canvas.rotate(strokeAngle + 18f)
                    canvas.drawRoundRect(rect, halfL * 0.4f, halfL * 0.4f, nibPaint)
                    canvas.restore()
                }
            }

            BrushStyleKind.IMPASTO_BRISTLE -> {
                // Parallel bristle lanes with rich oil/gouache thickness variation
                val len = dist.coerceAtLeast(0.01f)
                val nx = if (dist > 0.2f) -dy / len else 0f
                val ny = if (dist > 0.2f) dx / len else 1f
                val lanes = 7
                val bristlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    if (alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                for (l in 0 until lanes) {
                    val f = (l.toFloat() / (lanes - 1)) - 0.5f // -0.5..0.5
                    val off = f * w * 0.78f
                    val jitter = (pseudoRand(l * 11f, seedOffset.toFloat(), 3.1) - 0.5f) * 0.25f
                    val lw = (w / lanes * (1.28f + jitter)).coerceAtLeast(1.0f)
                    val la = (alphaInt * (0.52f + (1f - kotlin.math.abs(f) * 1.1f) * 0.42f)).toInt().coerceIn(8, 255)
                    bristlePaint.strokeWidth = lw
                    bristlePaint.color = Color.argb(la, r, g, b)
                    canvas.drawLine(
                        x0 + nx * off, y0 + ny * off,
                        x1 + nx * off, y1 + ny * off,
                        bristlePaint
                    )
                }
            }

            BrushStyleKind.AIRBRUSH -> {
                // Ultra-smooth overlapping soft radial airbrush gradient (zero banding/dots!)
                val radius = (w * (0.62f + (1f - hardness) * 0.55f)).coerceAtLeast(2f)
                val step = (radius * 0.14f).coerceIn(1.0f, 6.0f)
                val steps = (dist / step).toInt().coerceIn(1, 64)
                val coreAlpha = (alphaInt * (0.14f + hardness * 0.22f)).toInt().coerceIn(4, 140)
                val midAlpha = (coreAlpha * (0.45f + (1f - hardness) * 0.2f)).toInt().coerceIn(2, 110)
                val airPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    if (alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val cx = x0 + dx * t
                    val cy = y0 + dy * t
                    airPaint.shader = RadialGradient(
                        cx, cy, radius,
                        intArrayOf(
                            Color.argb(coreAlpha, r, g, b),
                            Color.argb(midAlpha, r, g, b),
                            Color.argb(0, r, g, b)
                        ),
                        floatArrayOf(0f, hardness.coerceIn(0.1f, 0.72f), 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(cx, cy, radius, airPaint)
                }
            }

            BrushStyleKind.AIRBRUSH_PARTICLE -> {
                // Smooth soft mist core + varied-size sprayed specks
                val radius = (w * 0.72f).coerceAtLeast(3f)
                val mistPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    if (alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                val steps = (dist / (radius * 0.28f).coerceAtLeast(2f)).toInt().coerceIn(1, 48)
                val spread = radius * (0.65f + scatter * 0.75f)
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val cx = x0 + dx * t
                    val cy = y0 + dy * t
                    mistPaint.shader = null
                    val dots = (3 + (w / 10f).toInt()).coerceIn(3, 12)
                    for (k in 0 until dots) {
                        val s1 = pseudoRand(cx + k * 7.3f, cy, seedOffset + i * 3.1 + k)
                        val s2 = pseudoRand(cy, cx + k * 5.9f, seedOffset + i * 1.7 + k * 2.3)
                        val ang = s1 * PI * 2.0
                        val rr = spread * kotlin.math.sqrt(s2.toDouble()).toFloat()
                        val dotR = (0.7f + (1f - s2) * (w * 0.085f).coerceAtLeast(1.1f))
                        val da = (alphaInt * (0.18f + (1f - s2) * 0.52f)).toInt().coerceIn(8, 220)
                        mistPaint.color = Color.argb(da, r, g, b)
                        canvas.drawCircle(cx + cos(ang).toFloat() * rr, cy + sin(ang).toFloat() * rr, dotR, mistPaint)
                    }
                }
            }

            BrushStyleKind.PENCIL_GRAIN -> {
                // Continuous graphite body + micro paper-tooth grain (looks like real pencil, NEVER dotted!)
                val grain = preset.grainStrength.coerceIn(0.25f, 1f)
                // Soft continuous graphite undertone
                val under = Paint(basePaint).apply {
                    style = Paint.Style.STROKE
                    this.strokeWidth = w
                    color = Color.argb((alphaInt * 0.42f).toInt().coerceIn(8, 175), r, g, b)
                    maskFilter = BlurMaskFilter((w * 0.14f).coerceAtLeast(0.6f), BlurMaskFilter.Blur.NORMAL)
                }
                if (dist < 0.4f) {
                    under.style = Paint.Style.FILL
                    canvas.drawCircle(x1, y1, w * 0.5f, under)
                } else {
                    canvas.drawLine(x0, y0, x1, y1, under)
                }

                // Multi-fiber tooth strokes tightly clustered inside width
                val toothPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    if (alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                val step = (w * 0.22f).coerceIn(0.9f, 2.5f)
                val steps = (dist / step).toInt().coerceIn(1, 80)
                val perStep = 5
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val cx = x0 + dx * t
                    val cy = y0 + dy * t
                    for (k in 0 until perStep) {
                        val s1 = pseudoRand(cx, cy + k * 4.1f, seedOffset + i + k * 17.0)
                        val s2 = pseudoRand(cy + k * 2.9f, cx, seedOffset + i * 5.0 + k)
                        val offR = (s1 - 0.5f) * w * 0.88f
                        val offT = (s2 - 0.5f) * w * 0.42f
                        val dr = (w * (0.14f + 0.14f * s1)).coerceAtLeast(0.75f)
                        val ta = (alphaInt * grain * (0.28f + 0.44f * s2)).toInt().coerceIn(8, 220)
                        toothPaint.color = Color.argb(ta, r, g, b)
                        canvas.drawCircle(cx + offR, cy + offT, dr, toothPaint)
                    }
                }
            }

            BrushStyleKind.CHARCOAL -> {
                // Broad fibrous dry-media chalk/charcoal strokes
                val grain = preset.grainStrength.coerceIn(0.35f, 1f)
                val len = dist.coerceAtLeast(0.01f)
                val nx = if (dist > 0.2f) -dy / len else 0f
                val ny = if (dist > 0.2f) dx / len else 1f
                val under = Paint(basePaint).apply {
                    style = Paint.Style.STROKE
                    this.strokeWidth = w * 0.9f
                    color = Color.argb((alphaInt * 0.24f).toInt().coerceIn(6, 130), r, g, b)
                    maskFilter = BlurMaskFilter((w * 0.22f).coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
                }
                if (dist >= 0.4f) canvas.drawLine(x0, y0, x1, y1, under)

                val fiberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    if (alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                val step = (w * 0.24f).coerceIn(1.1f, 3.6f)
                val steps = (dist / step).toInt().coerceIn(1, 64)
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val cx = x0 + dx * t
                    val cy = y0 + dy * t
                    for (k in 0 until 7) {
                        val s1 = pseudoRand(cx + k * 3.7f, cy, seedOffset + i * 2.1 + k * 9.3)
                        val s2 = pseudoRand(cy, cx + k * 8.1f, seedOffset + i * 4.3 + k)
                        val band = (s1 - 0.5f) * w * 1.04f
                        val da = (alphaInt * grain * (0.20f + 0.50f * s2)).toInt().coerceIn(6, 200)
                        val rr = (w * (0.11f + 0.16f * s2)).coerceAtLeast(0.8f)
                        fiberPaint.color = Color.argb(da, r, g, b)
                        canvas.drawCircle(cx + nx * band, cy + ny * band, rr, fiberPaint)
                    }
                }
            }

            BrushStyleKind.WATERCOLOR_WET -> {
                // Soft translucent watercolor wash + darker capillary pigment edge
                val radius = (w * 0.62f).coerceAtLeast(2.5f)
                val step = (radius * 0.18f).coerceIn(1.1f, 5.0f)
                val steps = (dist / step).toInt().coerceIn(1, 64)
                val edgeAlpha = (alphaInt * 0.22f).toInt().coerceIn(6, 110)
                val fillAlpha = (alphaInt * 0.13f).toInt().coerceIn(4, 85)
                val washPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    if (alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val cx = x0 + dx * t
                    val cy = y0 + dy * t
                    val wobble = 0.92f + pseudoRand(cx, cy, seedOffset + i) * 0.16f
                    val cr = radius * wobble
                    washPaint.shader = RadialGradient(
                        cx, cy, cr,
                        intArrayOf(
                            Color.argb(fillAlpha, r, g, b),
                            Color.argb(edgeAlpha, r, g, b),
                            Color.argb(0, r, g, b)
                        ),
                        floatArrayOf(0f, 0.72f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(cx, cy, cr, washPaint)
                }
            }

            BrushStyleKind.MARKER -> {
                // Semi-translucent crisp alcohol marker stroke (clean edges, smooth overlap!)
                val markerAlpha = (alphaInt * 0.62f).toInt().coerceIn(12, 210)
                val mPaint = Paint(basePaint).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.SQUARE
                    color = Color.argb(markerAlpha, r, g, b)
                    if (hardness < 0.75f) {
                        maskFilter = BlurMaskFilter((w * 0.08f).coerceAtLeast(0.6f), BlurMaskFilter.Blur.NORMAL)
                    }
                }
                if (dist < 0.4f) {
                    mPaint.style = Paint.Style.FILL
                    canvas.drawRect(x1 - w * 0.48f, y1 - w * 0.48f, x1 + w * 0.48f, y1 + w * 0.48f, mPaint)
                } else {
                    canvas.drawLine(x0, y0, x1, y1, mPaint)
                }
            }

            BrushStyleKind.PARALLEL_PEN -> {
                // Twin parallel crisp comic speed/magnet lines
                val len = dist.coerceAtLeast(0.01f)
                val nx = if (dist > 0.2f) -dy / len else 0f
                val ny = if (dist > 0.2f) dx / len else 1f
                val off = w * 0.34f
                val linePaint = Paint(basePaint).apply {
                    style = Paint.Style.STROKE
                    this.strokeWidth = (w * 0.26f).coerceAtLeast(1.1f)
                }
                canvas.drawLine(x0 + nx * off, y0 + ny * off, x1 + nx * off, y1 + ny * off, linePaint)
                canvas.drawLine(x0 - nx * off, y0 - ny * off, x1 - nx * off, y1 - ny * off, linePaint)
            }

            BrushStyleKind.SPLATTER -> {
                // Organic varied-radius ink droplets (tiny + medium + rare large)
                val steps = (dist / (w * 0.55f).coerceAtLeast(4f)).toInt().coerceIn(1, 32)
                val dropPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    if (alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val cx = x0 + dx * t
                    val cy = y0 + dy * t
                    val count = 4
                    for (k in 0 until count) {
                        val s1 = pseudoRand(cx + k * 9.1f, cy, seedOffset + i * 7.3 + k)
                        val s2 = pseudoRand(cy, cx + k * 6.7f, seedOffset + i * 3.1 + k * 5.2)
                        val s3 = pseudoRand(cx + k, cy + i, seedOffset + k * 11.7)
                        val ang = s1 * PI * 2.0
                        val off = s2 * w * (0.9f + scatter * 1.1f)
                        val dr = when {
                            s3 > 0.86f -> w * 0.28f
                            s3 > 0.48f -> w * 0.14f
                            else -> w * 0.065f
                        }.coerceAtLeast(0.8f)
                        dropPaint.color = Color.argb((alphaInt * (0.65f + s3 * 0.35f)).toInt().coerceIn(20, 255), r, g, b)
                        canvas.drawCircle(cx + cos(ang).toFloat() * off, cy + sin(ang).toFloat() * off, dr, dropPaint)
                    }
                }
            }

            BrushStyleKind.SOFT_GLOW -> {
                val radius = (w * 0.9f).coerceAtLeast(4f)
                val step = (radius * 0.18f).coerceIn(1.5f, 6f)
                val steps = (dist / step).toInt().coerceIn(1, 48)
                val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    if (alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val cx = x0 + dx * t
                    val cy = y0 + dy * t
                    glowPaint.shader = RadialGradient(
                        cx, cy, radius,
                        intArrayOf(
                            Color.argb((alphaInt * 0.55f).toInt().coerceIn(10, 200), 255, 255, 255),
                            Color.argb((alphaInt * 0.35f).toInt().coerceIn(8, 160), r, g, b),
                            Color.argb(0, r, g, b)
                        ),
                        floatArrayOf(0f, 0.38f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(cx, cy, radius, glowPaint)
                }
            }
        }
    }

    /**
     * Renders a crisp, smooth ibisPaint-style S-curve stroke preview bitmap using the EXACT
     * brush renderer so previews accurately show taper, nib angle, grain, bleed, airbrush glow,
     * watercolor pooling, particles, and parallel lines.
     */
    fun renderPreviewBitmap(
        preset: BrushTipPreset,
        widthPx: Int,
        heightPx: Int,
        inkColorArgb: Int = 0xFF14161A.toInt()
    ): Bitmap {
        val w = widthPx.coerceAtLeast(48)
        val h = heightPx.coerceAtLeast(24)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val padX = w * 0.06f
        val spanX = w - padX * 2f
        val midY = h * 0.52f
        val ampY = h * 0.25f

        // Visual base stroke width mapped cleanly to the strip height
        val rawScaled = when (preset.styleKind) {
            BrushStyleKind.AIRBRUSH,
            BrushStyleKind.AIRBRUSH_PARTICLE,
            BrushStyleKind.WATERCOLOR_WET,
            BrushStyleKind.SOFT_GLOW -> (h * 0.34f + (preset.diameterPx / 100f) * h * 0.22f).coerceIn(h * 0.26f, h * 0.60f)
            BrushStyleKind.CHARCOAL,
            BrushStyleKind.FLAT_BRUSH,
            BrushStyleKind.IMPASTO_BRISTLE -> (h * 0.24f + (preset.diameterPx / 80f) * h * 0.16f).coerceIn(h * 0.20f, h * 0.44f)
            BrushStyleKind.PARALLEL_PEN -> (h * 0.24f).coerceIn(6f, 16f)
            else -> (h * 0.075f + (preset.diameterPx / 60f) * h * 0.24f).coerceIn(2.6f, h * 0.38f)
        }

        val segments = 96
        val ptsX = FloatArray(segments + 1)
        val ptsY = FloatArray(segments + 1)
        for (i in 0..segments) {
            val t = i.toFloat() / segments.toFloat()
            ptsX[i] = padX + spanX * t
            ptsY[i] = midY - sin(t * PI.toFloat() * 2.0f) * ampY
        }

        // Smooth ibisPaint S-curve taper profile
        val taper = when (preset.styleKind) {
            BrushStyleKind.TAPER_PEN,
            BrushStyleKind.BLEED_PEN,
            BrushStyleKind.MAPPING_PEN -> maxOf(preset.taperAmount, 0.88f)
            BrushStyleKind.SMOOTH_PEN,
            BrushStyleKind.PENCIL_GRAIN -> maxOf(preset.taperAmount, 0.62f)
            else -> preset.taperAmount.coerceIn(0f, 0.85f)
        }

        for (i in 0 until segments) {
            val t = (i + 0.5f) / segments.toFloat()
            val envelope = sin(t * PI.toFloat()).coerceIn(0f, 1f)
            val widthFactor = (1f - taper) + taper * (0.12f + 0.88f * Math.pow(envelope.toDouble(), 0.72).toFloat())
            val opacity = if (preset.styleKind == BrushStyleKind.AIRBRUSH) {
                (preset.opacity * (0.35f + 0.65f * envelope)).coerceIn(0.12f, 1f)
            } else {
                preset.opacity.coerceIn(0.35f, 1f)
            }
            drawSegment(
                canvas = canvas,
                preset = preset,
                colorArgb = inkColorArgb,
                opacity = opacity,
                hardness = preset.hardness,
                spacing = preset.spacing,
                scatter = preset.scatter,
                strokeWidth = rawScaled,
                x0 = ptsX[i],
                y0 = ptsY[i],
                x1 = ptsX[i + 1],
                y1 = ptsY[i + 1],
                widthFactor = widthFactor,
                seedOffset = preset.id.hashCode().toDouble() * 0.001 + i * 0.37
            )
        }

        // Clean tapered dot hint on tiny Mapping/Maru pen starts
        if (preset.diameterPx <= 5f && preset.styleKind == BrushStyleKind.MAPPING_PEN) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = inkColorArgb }
            canvas.drawPath(Path().apply { addCircle(ptsX[0], ptsY[0], 0.9f, Path.Direction.CW) }, p)
        }

        return bmp
    }

    private fun pseudoRand(x: Float, y: Float, seed: Double): Float {
        val v = sin(x * 12.9898 + y * 78.233 + seed * 37.719) * 43758.5453
        return (v - kotlin.math.floor(v)).toFloat().coerceIn(0f, 1f)
    }
}
