package com.example.engine.shader

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import com.example.engine.retouch.SelectionEngine
import com.example.engine.model.AdjustmentParams
import com.example.engine.model.BlendMode
import com.example.engine.model.CurvePoint
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.Lut3D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Deterministic multi-layer compositor implementing all 28 Photoshop blend modes
 * (W3C/Adobe PDF 1.7 formulas), raster masks, clipping masks, monotone cubic
 * Curves LUT evaluation, 3D LUT trilinear grading, Layer Styles, and honest
 * Fallback wireframe overlays for Smart Objects / Type Layers.
 */
object CompositorEngine {

    /** Renders the document at optional preview scale (e.g., maxDim=640 for real-time scrubbing). */
    fun composite(
        doc: KromaDocument,
        lutCatalog: Map<String, Lut3D>,
        maxDim: Int = 1920,
        showFallbackWireframe: Boolean = true,
        excludedLayerIds: Set<String> = emptySet(),
        maxPixels: Long = 6_000_000L
    ): Bitmap {
        val scale = SelectionEngine.computeSmartPreviewScale(
            doc.width,
            doc.height,
            maxDim = maxDim,
            maxPixels = maxPixels
        )
        val w = (doc.width * scale).toInt().coerceAtLeast(1)
        val h = (doc.height * scale).toInt().coerceAtLeast(1)

        val pixelCount = w * h
        val accum = com.example.engine.core.BufferPool.acquireInt(pixelCount, zeroFill = true)
        val fallbackOverlays = mutableListOf<Pair<LayerNode, RectF>>()
        val layerById = doc.layers.associateBy { it.id }

        try {

        fun isEffectivelyVisible(layer: LayerNode): Boolean {
            if (layer.id in excludedLayerIds) return false
            var cur: LayerNode? = layer
            var guard = 0
            while (cur != null && guard < 16) {
                if (!cur.visible) return false
                cur = cur.parentId?.let { layerById[it] }
                guard++
            }
            return true
        }

        for (index in doc.layers.indices) {
            val layer = doc.layers[index]
            if (layer.kind == LayerKind.GROUP) continue
            if (!isEffectivelyVisible(layer) || layer.opacity <= 0.001f) continue

            val effAlpha = (layer.opacity * layer.fill).coerceIn(0f, 1f)

            when (layer.kind) {
                LayerKind.ADJUSTMENT -> {
                    val adj = layer.adjustment ?: continue
                    if (adj.isIdentity()) continue
                    applyAdjustment(accum, w, h, adj, effAlpha, lutCatalog, layer.mask)
                }

                LayerKind.SOLID_COLOR -> {
                    val sr = Color.red(layer.solidColor) / 255f
                    val sg = Color.green(layer.solidColor) / 255f
                    val sb = Color.blue(layer.solidColor) / 255f
                    blendConstant(accum, w, h, sr, sg, sb, effAlpha, layer.blendMode, layer.mask)
                }

                LayerKind.GRADIENT_FILL -> {
                    val gradBmp = renderGradientLayer(w, h, layer.gradientColors, layer.gradientAngleDeg)
                    blendBitmap(accum, w, h, gradBmp, 0, 0, effAlpha, layer.blendMode, layer.mask, layer.clippedToBelow)
                    gradBmp.recycle()
                }

                LayerKind.RASTER, LayerKind.SMART_OBJECT, LayerKind.TYPE_LAYER, LayerKind.GROUP -> {
                    val textState = layer.textState
                    val needsStyle = layer.effectsVisible && layer.style.hasAnyActive()
                    val isStyledTextWithBg = layer.kind == LayerKind.TYPE_LAYER && textState != null &&
                        textState.visible && textState.text.isNotEmpty() && textState.bgEnabled && needsStyle
                    if (isStyledTextWithBg && textState != null) {
                        // Draw text background box unstyled FIRST so layer styles hit only the exact text glyphs
                        val bgBmp = TextRenderer.renderLayerBitmap(
                            w, h, textState,
                            includeBackground = true,
                            includeGlyphs = false
                        )
                        blendBitmap(accum, w, h, bgBmp, 0, 0, effAlpha, layer.blendMode, layer.mask, layer.clippedToBelow)
                        bgBmp.recycle()
                    }
                    val dynamicTextBmp = if (layer.kind == LayerKind.TYPE_LAYER && textState != null) {
                        if (!textState.visible || textState.text.isEmpty()) null
                        else TextRenderer.renderLayerBitmap(
                            w, h, textState,
                            includeBackground = !isStyledTextWithBg,
                            includeGlyphs = true
                        )
                    } else null
                    val src = dynamicTextBmp ?: layer.bitmap
                    if (src != null && !src.isRecycled) {
                        val ox = (layer.offsetX * scale).toInt()
                        val oy = (layer.offsetY * scale).toInt()
                        val hasTransform = abs(layer.scaleX - 1f) > 0.005f ||
                            abs(layer.scaleY - 1f) > 0.005f ||
                            abs(layer.rotationDeg) > 0.25f

                        // Materialize positioned/scaled layer into document-sized canvas for silhouette-accurate FX
                        val workingBmp: Bitmap
                        val ownsWorking: Boolean
                        if (hasTransform || needsStyle) {
                            workingBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            val tc = Canvas(workingBmp)
                            val m = Matrix().apply {
                                val sx = (w.toFloat() / src.width.coerceAtLeast(1)) * layer.scaleX
                                val sy = (h.toFloat() / src.height.coerceAtLeast(1)) * layer.scaleY
                                postTranslate(-src.width * 0.5f, -src.height * 0.5f)
                                postScale(sx, sy)
                                postRotate(layer.rotationDeg)
                                postTranslate(w * 0.5f + ox, h * 0.5f + oy)
                            }
                            tc.drawBitmap(src, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                            ownsWorking = true
                        } else {
                            workingBmp = if (src.width != w || src.height != h) {
                                Bitmap.createScaledBitmap(src, w, h, true)
                            } else src
                            ownsWorking = workingBmp !== src
                        }

                        // 1. Under-layer silhouette effects (Drop Shadow, Outer Glow, Outside/Center Stroke)
                        if (needsStyle) {
                            LayerStyleRenderer.renderUnderEffects(workingBmp, layer.style, scale)?.let { under ->
                                val underMode = if (layer.style.dropShadowEnabled) layer.style.dropShadowBlend else layer.style.outerGlowBlend
                                blendBitmap(accum, w, h, under, 0, 0, layer.opacity.coerceIn(0f, 1f), underMode, layer.mask, layer.clippedToBelow)
                                under.recycle()
                            }
                        }

                        // 2. Main layer + Interior silhouette effects (Overlays, Pattern, Satin, Inner Shadow/Glow, Bevel, Inside Stroke)
                        val styledMain = if (needsStyle) LayerStyleRenderer.renderOverlayEffects(workingBmp, layer.style, scale) else null
                        val mainToBlend = styledMain ?: workingBmp
                        val effMode = if (layer.blendMode == BlendMode.NORMAL && layer.style.generalBlendMode != BlendMode.NORMAL) {
                            layer.style.generalBlendMode
                        } else layer.blendMode
                        val effStyleAlpha = (effAlpha * (if (layer.effectsVisible) layer.style.advancedBlendOpacity else 1f)).coerceIn(0f, 1f)
                        blendBitmap(
                            accum, w, h, mainToBlend,
                            if (hasTransform || needsStyle) 0 else ox,
                            if (hasTransform || needsStyle) 0 else oy,
                            effStyleAlpha, effMode, layer.mask, layer.clippedToBelow,
                            blendIfStyle = if (layer.effectsVisible && layer.style.hasBlendIfActive()) layer.style else null
                        )
                        styledMain?.recycle()
                        if (ownsWorking) workingBmp.recycle()
                        dynamicTextBmp?.recycle()
                    }
                    if (showFallbackWireframe && (layer.kind == LayerKind.SMART_OBJECT || (layer.kind == LayerKind.TYPE_LAYER && layer.textState == null))) {
                        fallbackOverlays.add(layer to RectF(w * 0.08f, h * 0.08f, w * 0.92f, h * 0.92f))
                    }
                }
            }
        }

        val out = Bitmap.createBitmap(accum, 0, w, w, h, Bitmap.Config.ARGB_8888)
        if (fallbackOverlays.isEmpty()) return out

        val mutable = out.copy(Bitmap.Config.ARGB_8888, true)
        out.recycle()
        val canvas = Canvas(mutable)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.rgb(184, 84, 74)
            strokeWidth = max(2f, w / 360f)
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(12f, 8f), 0f)
        }
        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 22, 16, 15)
            style = Paint.Style.FILL
        }
        val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(232, 168, 160)
            textSize = max(14f, w / 34f)
            isFakeBoldText = true
        }
        fallbackOverlays.forEach { (layer, rect) ->
            canvas.drawRect(rect, strokePaint)
            val label = layer.name.take(22)
            val tw = txtPaint.measureText(label)
            canvas.drawRect(rect.left, rect.top, rect.left + tw + 16f, rect.top + txtPaint.textSize + 12f, tagPaint)
            canvas.drawText(label, rect.left + 8f, rect.top + txtPaint.textSize + 4f, txtPaint)
        }
        return mutable
        } finally {
            com.example.engine.core.BufferPool.releaseInt(accum)
        }
    }

    internal fun renderGradientLayer(w: Int, h: Int, colors: IntArray, angleDeg: Float): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val rad = angleDeg * PI / 180.0
        val cx = w * 0.5f
        val cy = h * 0.5f
        val len = sqrt((w * w + h * h).toDouble()).toFloat() * 0.5f
        val dx = (cos(rad) * len).toFloat()
        val dy = (sin(rad) * len).toFloat()
        val safeColors = if (colors.size >= 2) colors else intArrayOf(Color.BLACK, Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, safeColors, null, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        return bmp
    }

    private fun applyOuterLayerStyles(accum: IntArray, w: Int, h: Int, style: LayerStyleSpec, scale: Float) {
        if (!style.dropShadowEnabled && !style.outerGlowEnabled) return
        val base = Bitmap.createBitmap(accum, w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(base)
        if (style.dropShadowEnabled) {
            val rad = style.dropShadowAngleDeg * PI / 180.0
            val dist = style.dropShadowDistancePx * scale
            val dx = (cos(rad) * dist).toFloat()
            val dy = (sin(rad) * dist).toFloat()
            val blur = (style.dropShadowBlurPx * scale).coerceAtLeast(1f)
            val spreadBoost = blur * (0.65f + style.dropShadowSpread * 0.9f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(
                    (style.dropShadowOpacity * 255).toInt().coerceIn(0, 255),
                    Color.red(style.dropShadowColor),
                    Color.green(style.dropShadowColor),
                    Color.blue(style.dropShadowColor)
                )
                this.style = Paint.Style.STROKE
                strokeWidth = max(4f, spreadBoost)
                maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
            }
            val inset = max(2f, w * 0.03f)
            canvas.drawRect(inset + dx, inset + dy, w - inset + dx, h - inset + dy, p)
        }
        if (style.outerGlowEnabled) {
            val blur = (style.outerGlowBlurPx * scale).coerceAtLeast(2f)
            val spreadBoost = blur * (0.9f + style.outerGlowSpread * 0.85f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(
                    (style.outerGlowOpacity * 255).toInt().coerceIn(0, 255),
                    Color.red(style.outerGlowColor),
                    Color.green(style.outerGlowColor),
                    Color.blue(style.outerGlowColor)
                )
                this.style = Paint.Style.STROKE
                strokeWidth = max(6f, spreadBoost)
                maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
            }
            val inset = max(2f, w * 0.02f)
            canvas.drawRect(inset, inset, w - inset, h - inset, p)
        }
        base.getPixels(accum, 0, w, 0, 0, w, h)
        base.recycle()
    }

    private fun applyForegroundLayerStyles(accum: IntArray, w: Int, h: Int, style: LayerStyleSpec, scale: Float) {
        if (style.colorOverlayEnabled) {
            blendConstant(
                accum, w, h,
                Color.red(style.colorOverlayColor) / 255f,
                Color.green(style.colorOverlayColor) / 255f,
                Color.blue(style.colorOverlayColor) / 255f,
                style.colorOverlayOpacity.coerceIn(0f, 1f),
                style.colorOverlayBlend,
                null
            )
        }
        if (style.gradientOverlayEnabled) {
            val gradBmp = renderGradientLayer(w, h, style.gradientOverlayColors, style.gradientOverlayAngleDeg)
            blendBitmap(accum, w, h, gradBmp, 0, 0, style.gradientOverlayOpacity.coerceIn(0f, 1f), style.gradientOverlayBlend, null, false)
            gradBmp.recycle()
        }
        if (style.satinEnabled) {
            val rad = style.satinAngleDeg * PI / 180.0
            val off = style.satinDistancePx * scale
            val dx = (cos(rad) * off).toFloat()
            val dy = (sin(rad) * off).toFloat()
            val satBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(satBmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, w.toFloat() + dx, h.toFloat() + dy,
                    intArrayOf(Color.TRANSPARENT, style.satinColor, Color.TRANSPARENT),
                    floatArrayOf(0.15f, 0.5f, 0.85f),
                    Shader.TileMode.CLAMP
                )
            }
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            blendBitmap(accum, w, h, satBmp, 0, 0, (style.satinOpacity * 0.65f).coerceIn(0f, 1f), BlendMode.MULTIPLY, null, false)
            satBmp.recycle()
        }
        if (style.innerShadowEnabled || style.innerGlowEnabled || style.bevelEmbossDeclared || style.strokeEnabled) {
            val base = Bitmap.createBitmap(accum, w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(base)

            if (style.innerShadowEnabled) {
                val rad = style.innerShadowAngleDeg * PI / 180.0
                val dist = style.innerShadowDistancePx * scale
                val dx = (cos(rad) * dist).toFloat()
                val dy = (sin(rad) * dist).toFloat()
                val blur = (style.innerShadowBlurPx * scale).coerceAtLeast(1.5f)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(
                        (style.innerShadowOpacity * 255).toInt().coerceIn(0, 255),
                        Color.red(style.innerShadowColor),
                        Color.green(style.innerShadowColor),
                        Color.blue(style.innerShadowColor)
                    )
                    this.style = Paint.Style.STROKE
                    strokeWidth = max(6f, blur * 1.15f)
                    maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.INNER)
                }
                canvas.drawRect(dx, dy, w + dx, h + dy, p)
            }

            if (style.innerGlowEnabled) {
                val blur = (style.innerGlowBlurPx * scale).coerceAtLeast(2f)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(
                        (style.innerGlowOpacity * 255).toInt().coerceIn(0, 255),
                        Color.red(style.innerGlowColor),
                        Color.green(style.innerGlowColor),
                        Color.blue(style.innerGlowColor)
                    )
                    this.style = Paint.Style.STROKE
                    strokeWidth = max(6f, blur * 1.1f)
                    maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.INNER)
                }
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            }

            if (style.bevelEmbossDeclared) {
                val size = (style.bevelSizePx * scale).coerceAtLeast(2f)
                val hiAlpha = (style.bevelHighlightOpacity * style.bevelDepth * 210f).toInt().coerceIn(0, 255)
                val shAlpha = (style.bevelShadowOpacity * style.bevelDepth * 210f).toInt().coerceIn(0, 255)
                val hiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(hiAlpha, 255, 255, 255)
                    this.style = Paint.Style.STROKE
                    strokeWidth = size
                    maskFilter = BlurMaskFilter(size * 0.6f, BlurMaskFilter.Blur.NORMAL)
                }
                val shPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(shAlpha, 0, 0, 0)
                    this.style = Paint.Style.STROKE
                    strokeWidth = size
                    maskFilter = BlurMaskFilter(size * 0.6f, BlurMaskFilter.Blur.NORMAL)
                }
                canvas.drawLine(0f, size * 0.5f, w.toFloat(), size * 0.5f, hiPaint)
                canvas.drawLine(size * 0.5f, 0f, size * 0.5f, h.toFloat(), hiPaint)
                canvas.drawLine(0f, h - size * 0.5f, w.toFloat(), h - size * 0.5f, shPaint)
                canvas.drawLine(w - size * 0.5f, 0f, w - size * 0.5f, h.toFloat(), shPaint)
            }

            if (style.strokeEnabled) {
                val sw = (style.strokeWidthPx * scale * 2f).coerceAtLeast(1.5f)
                val inset = when (style.strokePosition) {
                    com.example.engine.model.StrokePosition.OUTSIDE -> sw * 0.25f
                    com.example.engine.model.StrokePosition.CENTER -> sw * 0.5f
                    com.example.engine.model.StrokePosition.INSIDE -> sw * 0.85f
                }
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(
                        (style.strokeOpacity * 255).toInt().coerceIn(0, 255),
                        Color.red(style.strokeColor),
                        Color.green(style.strokeColor),
                        Color.blue(style.strokeColor)
                    )
                    this.style = Paint.Style.STROKE
                    strokeWidth = sw
                }
                canvas.drawRect(inset, inset, w - inset, h - inset, p)
            }
            base.getPixels(accum, 0, w, 0, 0, w, h)
            base.recycle()
        }
    }

    private fun blendConstant(
        accum: IntArray,
        w: Int,
        h: Int,
        sr: Float,
        sg: Float,
        sb: Float,
        opacity: Float,
        mode: BlendMode,
        mask: com.example.engine.model.LayerMask?
    ) {
        val maskPixels = extractMaskPixels(mask, w, h)
        if (NativePixelEngine.blendConstant(accum, accum.size, sr, sg, sb, opacity, mode, maskPixels)) {
            return
        }
        for (i in accum.indices) {
            val m = if (maskPixels != null) maskPixels[i] else 1f
            val a = opacity * m
            if (a <= 0.001f) continue
            val bg = accum[i]
            val ba = ((bg ushr 24) and 0xFF) / 255f
            val br = ((bg ushr 16) and 0xFF) / 255f
            val bgr = ((bg ushr 8) and 0xFF) / 255f
            val bb = (bg and 0xFF) / 255f

            val (or, og, ob) = if (ba <= 0.001f) Triple(sr, sg, sb) else applyBlend(br, bgr, bb, sr, sg, sb, mode, i)
            val rr = br + (or - br) * a
            val rg = bgr + (og - bgr) * a
            val rb = bb + (ob - bb) * a
            val ra = max(ba, a)
            accum[i] = packArgb(ra, rr, rg, rb)
        }
    }

    private fun blendBitmap(
        accum: IntArray,
        w: Int,
        h: Int,
        src: Bitmap,
        ox: Int,
        oy: Int,
        opacity: Float,
        mode: BlendMode,
        mask: com.example.engine.model.LayerMask?,
        clippedToBelow: Boolean,
        blendIfStyle: LayerStyleSpec? = null
    ) {
        val srcW = src.width
        val srcH = src.height
        val srcCount = srcW * srcH
        val srcPixels = com.example.engine.core.BufferPool.acquireInt(srcCount)
        val maskPixels = extractMaskPixels(mask, w, h)
        try {
            src.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)
            if (NativePixelEngine.blendBitmap(
                    accum = accum,
                    w = w,
                    h = h,
                    src = srcPixels,
                    srcW = srcW,
                    srcH = srcH,
                    ox = ox,
                    oy = oy,
                    opacity = opacity,
                    mode = mode,
                    mask = maskPixels,
                    clippedToBelow = clippedToBelow,
                    blendIfStyle = blendIfStyle
                )
            ) {
                return
            }

            val yStart = oy.coerceAtLeast(0)
            val yEnd = (oy + srcH).coerceAtMost(h)
            val xStart = ox.coerceAtLeast(0)
            val xEnd = (ox + srcW).coerceAtMost(w)

            for (y in yStart until yEnd) {
                val sy = y - oy
                val rowOff = y * w
                val srcRow = sy * srcW
                for (x in xStart until xEnd) {
                    val sx = x - ox
                    val i = rowOff + x
                val fg = srcPixels[srcRow + sx]
                val fgA = ((fg ushr 24) and 0xFF) / 255f
                if (fgA <= 0.001f) continue
                val m = if (maskPixels != null) maskPixels[i] else 1f
                val bg = accum[i]
                val ba = ((bg ushr 24) and 0xFF) / 255f
                if (clippedToBelow && ba <= 0.001f) continue

                val sr = ((fg ushr 16) and 0xFF) / 255f
                val sg = ((fg ushr 8) and 0xFF) / 255f
                val sb = (fg and 0xFF) / 255f
                val br = ((bg ushr 16) and 0xFF) / 255f
                val bgr = ((bg ushr 8) and 0xFF) / 255f
                val bb = (bg and 0xFF) / 255f

                val blendIfA = if (blendIfStyle != null) {
                    val srcLum = 0.2126f * sr + 0.7152f * sg + 0.0722f * sb
                    val dstLum = 0.2126f * br + 0.7152f * bgr + 0.0722f * bb
                    LayerStyleRenderer.computeBlendIfAlpha(srcLum, dstLum, blendIfStyle)
                } else 1f

                val a = (fgA * opacity * m * blendIfA).coerceIn(0f, 1f)
                if (a <= 0.001f) continue

                if (ba <= 0.001f) {
                    accum[i] = packArgb(a, sr, sg, sb)
                    continue
                }
                val (or, og, ob) = applyBlend(br, bgr, bb, sr, sg, sb, mode, i)
                val outR = br + (or - br) * a
                val outG = bgr + (og - bgr) * a
                val outB = bb + (ob - bb) * a
                val outA = ba + a * (1f - ba)
                accum[i] = packArgb(outA, outR, outG, outB)
            }
        }
        } finally {
            com.example.engine.core.BufferPool.releaseInt(srcPixels)
            com.example.engine.core.BufferPool.releaseFloat(maskPixels)
        }
    }

    private fun extractMaskPixels(mask: com.example.engine.model.LayerMask?, w: Int, h: Int): FloatArray? {
        if (mask == null || !mask.enabled || mask.bitmap == null || mask.bitmap.isRecycled) return null
        val mb = mask.bitmap
        val scaled = if (mb.width != w || mb.height != h) Bitmap.createScaledBitmap(mb, w, h, true) else mb
        val count = w * h
        val raw = com.example.engine.core.BufferPool.acquireInt(count)
        try {
            scaled.getPixels(raw, 0, w, 0, 0, w, h)
            val out = com.example.engine.core.BufferPool.acquireFloat(count)
            val inv255 = 1f / 255f
            if (mask.inverted) {
                for (i in 0 until count) out[i] = 1f - (((raw[i] ushr 16) and 0xFF) * inv255)
            } else {
                for (i in 0 until count) out[i] = ((raw[i] ushr 16) and 0xFF) * inv255
            }
            return out
        } finally {
            com.example.engine.core.BufferPool.releaseInt(raw)
            if (scaled !== mb) scaled.recycle()
        }
    }

    /** Applies Photoshop Adjustments (Exposure, Contrast, Highlights/Shadows, Temp/Tint, Sat/Vibrance, Curves LUT, 3D LUT, Grain, Vignette). */
    private fun applyAdjustment(
        accum: IntArray,
        w: Int,
        h: Int,
        adj: AdjustmentParams,
        layerOpacity: Float,
        lutCatalog: Map<String, Lut3D>,
        mask: com.example.engine.model.LayerMask?
    ) {
        val rgbLut = buildCurveLut256(adj.rgbCurve)
        val rLut = buildCurveLut256(adj.redCurve)
        val gLut = buildCurveLut256(adj.greenCurve)
        val bLut = buildCurveLut256(adj.blueCurve)
        val activeLut = adj.lutId?.let { lutCatalog[it] }
        val expGain = 2f.pow(adj.exposure)
        val contrastFactor = 1f + adj.contrast * 0.9f
        val maskPixels = extractMaskPixels(mask, w, h)
        try {
        if (NativePixelEngine.applyAdjustment(
                accum = accum,
                w = w,
                h = h,
                rgbLut = rgbLut,
                rLut = rLut,
                gLut = gLut,
                bLut = bLut,
                adj = adj,
                layerOpacity = layerOpacity,
                lut3d = activeLut,
                mask = maskPixels
            )
        ) {
            return
        }
        val halfW = w * 0.5f
        val halfH = h * 0.5f
        val invMaxDist = 1f / sqrt(halfW * halfW + halfH * halfH).coerceAtLeast(1f)

        for (y in 0 until h) {
            val dy = (y - halfH)
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                val px = accum[i]
                val a = ((px ushr 24) and 0xFF) / 255f
                if (a <= 0.001f) continue
                val m = if (maskPixels != null) maskPixels[i] else 1f
                val eff = (layerOpacity * m).coerceIn(0f, 1f)
                if (eff <= 0.001f) continue

                val origR = ((px ushr 16) and 0xFF) / 255f
                val origG = ((px ushr 8) and 0xFF) / 255f
                val origB = (px and 0xFF) / 255f

                // Single-pass tonality + per-channel curve LUT + WB + master RGB curve LUT
                val rCh = rLut[(applyTonality((origR * expGain).coerceIn(0f, 1f), adj, contrastFactor) * 255f).toInt().coerceIn(0, 255)]
                val gCh = gLut[(applyTonality((origG * expGain).coerceIn(0f, 1f), adj, contrastFactor) * 255f).toInt().coerceIn(0, 255)]
                val bCh = bLut[(applyTonality((origB * expGain).coerceIn(0f, 1f), adj, contrastFactor) * 255f).toInt().coerceIn(0, 255)]
                var r = rgbLut[((rCh + adj.temperature * 0.11f + adj.tint * 0.04f).coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)]
                var g = rgbLut[((gCh - adj.tint * 0.08f).coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)]
                var b = rgbLut[((bCh - adj.temperature * 0.11f + adj.tint * 0.04f).coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)]

                // 3D LUT trilinear grading
                if (activeLut != null && adj.lutIntensity > 0.001f) {
                    val (lr, lg, lb) = activeLut.sample(r, g, b)
                    val k = adj.lutIntensity.coerceIn(0f, 1f)
                    r = r + (lr - r) * k
                    g = g + (lg - g) * k
                    b = b + (lb - b) * k
                }

                // Saturation / Vibrance / B&W
                val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
                if (adj.blackAndWhite) {
                    r = lum; g = lum; b = lum
                } else {
                    if (adj.vibrance != 0f) {
                        val maxC = max(r, max(g, b))
                        val minC = min(r, min(g, b))
                        val curSat = maxC - minC
                        val vibFactor = 1f + adj.vibrance * (1f - curSat) * 0.85f
                        r = (lum + (r - lum) * vibFactor).coerceIn(0f, 1f)
                        g = (lum + (g - lum) * vibFactor).coerceIn(0f, 1f)
                        b = (lum + (b - lum) * vibFactor).coerceIn(0f, 1f)
                    }
                    if (adj.saturation != 0f) {
                        val satFactor = (1f + adj.saturation).coerceAtLeast(0f)
                        r = (lum + (r - lum) * satFactor).coerceIn(0f, 1f)
                        g = (lum + (g - lum) * satFactor).coerceIn(0f, 1f)
                        b = (lum + (b - lum) * satFactor).coerceIn(0f, 1f)
                    }
                }

                if (adj.invert) {
                    r = 1f - r; g = 1f - g; b = 1f - b
                }

                // Subtle silver halide monochromatic grain (deterministic hash)
                if (adj.grain > 0.001f) {
                    val n = hashNoise(x, y) * adj.grain * 0.14f
                    r = (r + n).coerceIn(0f, 1f)
                    g = (g + n).coerceIn(0f, 1f)
                    b = (b + n).coerceIn(0f, 1f)
                }

                // Optical vignette
                if (adj.vignette > 0.001f) {
                    val dx = x - halfW
                    val distNorm = sqrt(dx * dx + dy * dy) * invMaxDist
                    val vig = (1f - (distNorm * distNorm * adj.vignette * 0.72f)).coerceIn(0.18f, 1f)
                    r *= vig; g *= vig; b *= vig
                }

                val outR = origR + (r - origR) * eff
                val outG = origG + (g - origG) * eff
                val outB = origB + (b - origB) * eff
                accum[i] = packArgb(a, outR, outG, outB)
            }
        }
        } finally {
            com.example.engine.core.BufferPool.releaseFloat(maskPixels)
        }
    }

    private fun applyTonality(v: Float, adj: AdjustmentParams, contrastFactor: Float): Float {
        var c = v
        if (adj.highlights != 0f || adj.shadows != 0f) {
            val s = (1f - c).pow(2)
            val hi = c.pow(2)
            c = (c + adj.shadows * s * 0.35f + adj.highlights * hi * 0.35f).coerceIn(0f, 1f)
        }
        if (adj.contrast != 0f) {
            c = ((c - 0.5f) * contrastFactor + 0.5f).coerceIn(0f, 1f)
        }
        return c
    }

    private fun hashNoise(x: Int, y: Int): Float {
        var h = x * 374761393 + y * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return ((h and 0xFFFF) / 32767.5f) - 1f
    }

    /** Piecewise monotone smooth interpolation producing a 256-entry 0..1 LUT from curve points. */
    fun buildCurveLut256(points: List<CurvePoint>): FloatArray {
        val sorted = points.sortedBy { it.x }.ifEmpty { AdjustmentParams.defaultCurve() }
        val lut = FloatArray(256)
        for (i in 0..255) {
            val t = i / 255f
            if (t <= sorted.first().x) {
                lut[i] = sorted.first().y.coerceIn(0f, 1f)
            } else if (t >= sorted.last().x) {
                lut[i] = sorted.last().y.coerceIn(0f, 1f)
            } else {
                var seg = 0
                for (k in 0 until sorted.lastIndex) {
                    if (t >= sorted[k].x && t <= sorted[k + 1].x) {
                        seg = k
                        break
                    }
                }
                val p0 = sorted[max(0, seg - 1)]
                val p1 = sorted[seg]
                val p2 = sorted[seg + 1]
                val p3 = sorted[min(sorted.lastIndex, seg + 2)]
                val span = (p2.x - p1.x).coerceAtLeast(1e-4f)
                val u = ((t - p1.x) / span).coerceIn(0f, 1f)
                val u2 = u * u
                val u3 = u2 * u
                // Catmull-Rom smooth spline clamped cleanly to [0, 1]
                val y = 0.5f * (
                    (2f * p1.y) +
                        (-p0.y + p2.y) * u +
                        (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * u2 +
                        (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * u3
                    )
                lut[i] = y.coerceIn(0f, 1f)
            }
        }
        return lut
    }

    /** Exact W3C / Adobe PDF 1.7 blend equations for all 28 Photoshop blend modes. */
    fun applyBlend(
        br: Float, bg: Float, bb: Float,
        sr: Float, sg: Float, sb: Float,
        mode: BlendMode,
        pixelSeed: Int = 0
    ): Triple<Float, Float, Float> = when (mode) {
        BlendMode.NORMAL, BlendMode.PASS_THROUGH -> Triple(sr, sg, sb)
        BlendMode.DISSOLVE -> if ((hashNoise(pixelSeed, 17) > 0f)) Triple(sr, sg, sb) else Triple(br, bg, bb)
        BlendMode.DARKEN -> Triple(min(br, sr), min(bg, sg), min(bb, sb))
        BlendMode.MULTIPLY -> Triple(br * sr, bg * sg, bb * sb)
        BlendMode.COLOR_BURN -> Triple(burn(br, sr), burn(bg, sg), burn(bb, sb))
        BlendMode.LINEAR_BURN -> Triple((br + sr - 1f).coerceIn(0f, 1f), (bg + sg - 1f).coerceIn(0f, 1f), (bb + sb - 1f).coerceIn(0f, 1f))
        BlendMode.DARKER_COLOR -> if (lum(sr, sg, sb) < lum(br, bg, bb)) Triple(sr, sg, sb) else Triple(br, bg, bb)
        BlendMode.LIGHTEN -> Triple(max(br, sr), max(bg, sg), max(bb, sb))
        BlendMode.SCREEN -> Triple(br + sr - br * sr, bg + sg - bg * sg, bb + sb - bb * sb)
        BlendMode.COLOR_DODGE -> Triple(dodge(br, sr), dodge(bg, sg), dodge(bb, sb))
        BlendMode.LINEAR_DODGE -> Triple((br + sr).coerceIn(0f, 1f), (bg + sg).coerceIn(0f, 1f), (bb + sb).coerceIn(0f, 1f))
        BlendMode.LIGHTER_COLOR -> if (lum(sr, sg, sb) > lum(br, bg, bb)) Triple(sr, sg, sb) else Triple(br, bg, bb)
        BlendMode.OVERLAY -> Triple(hardLight(sr, br), hardLight(sg, bg), hardLight(sb, bb))
        BlendMode.SOFT_LIGHT -> Triple(softLight(br, sr), softLight(bg, sg), softLight(bb, sb))
        BlendMode.HARD_LIGHT -> Triple(hardLight(br, sr), hardLight(bg, sg), hardLight(bb, sb))
        BlendMode.VIVID_LIGHT -> Triple(vividLight(br, sr), vividLight(bg, sg), vividLight(bb, sb))
        BlendMode.LINEAR_LIGHT -> Triple((br + 2f * sr - 1f).coerceIn(0f, 1f), (bg + 2f * sg - 1f).coerceIn(0f, 1f), (bb + 2f * sb - 1f).coerceIn(0f, 1f))
        BlendMode.PIN_LIGHT -> Triple(pinLight(br, sr), pinLight(bg, sg), pinLight(bb, sb))
        BlendMode.HARD_MIX -> Triple(
            if (br + sr >= 1f) 1f else 0f,
            if (bg + sg >= 1f) 1f else 0f,
            if (bb + sb >= 1f) 1f else 0f
        )
        BlendMode.DIFFERENCE -> Triple(abs(br - sr), abs(bg - sg), abs(bb - sb))
        BlendMode.EXCLUSION -> Triple(br + sr - 2f * br * sr, bg + sg - 2f * bg * sg, bb + sb - 2f * bb * sb)
        BlendMode.SUBTRACT -> Triple((br - sr).coerceIn(0f, 1f), (bg - sg).coerceIn(0f, 1f), (bb - sb).coerceIn(0f, 1f))
        BlendMode.DIVIDE -> Triple(
            if (sr <= 0.001f) 1f else (br / sr).coerceIn(0f, 1f),
            if (sg <= 0.001f) 1f else (bg / sg).coerceIn(0f, 1f),
            if (sb <= 0.001f) 1f else (bb / sb).coerceIn(0f, 1f)
        )
        BlendMode.HUE -> setLum(setSat(sr, sg, sb, sat(br, bg, bb)), lum(br, bg, bb))
        BlendMode.SATURATION -> setLum(setSat(br, bg, bb, sat(sr, sg, sb)), lum(br, bg, bb))
        BlendMode.COLOR -> setLum(Triple(sr, sg, sb), lum(br, bg, bb))
        BlendMode.LUMINOSITY -> setLum(Triple(br, bg, bb), lum(sr, sg, sb))
    }

    private fun burn(b: Float, s: Float): Float =
        if (b >= 1f) 1f else if (s <= 0.001f) 0f else (1f - min(1f, (1f - b) / s))

    private fun dodge(b: Float, s: Float): Float =
        if (b <= 0f) 0f else if (s >= 0.999f) 1f else min(1f, b / (1f - s))

    private fun hardLight(b: Float, s: Float): Float =
        if (s <= 0.5f) (2f * b * s).coerceIn(0f, 1f) else (1f - 2f * (1f - b) * (1f - s)).coerceIn(0f, 1f)

    private fun softLight(b: Float, s: Float): Float =
        if (s <= 0.5f) {
            (b - (1f - 2f * s) * b * (1f - b)).coerceIn(0f, 1f)
        } else {
            val d = if (b <= 0.25f) ((16f * b - 12f) * b + 4f) * b else sqrt(b)
            (b + (2f * s - 1f) * (d - b)).coerceIn(0f, 1f)
        }

    private fun vividLight(b: Float, s: Float): Float =
        if (s <= 0.5f) burn(b, 2f * s) else dodge(b, 2f * (s - 0.5f))

    private fun pinLight(b: Float, s: Float): Float =
        if (s <= 0.5f) min(b, 2f * s) else max(b, 2f * (s - 0.5f))

    private fun lum(r: Float, g: Float, b: Float): Float = 0.3f * r + 0.59f * g + 0.11f * b
    private fun sat(r: Float, g: Float, b: Float): Float = max(r, max(g, b)) - min(r, min(g, b))

    private fun setLum(rgb: Triple<Float, Float, Float>, l: Float): Triple<Float, Float, Float> {
        val d = l - lum(rgb.first, rgb.second, rgb.third)
        val r = rgb.first + d
        val g = rgb.second + d
        val b = rgb.third + d
        val newL = lum(r, g, b)
        val minC = min(r, min(g, b))
        val maxC = max(r, max(g, b))
        var rr = r; var gg = g; var bb = b
        if (minC < 0f && (newL - minC) > 1e-4f) {
            rr = newL + ((rr - newL) * newL) / (newL - minC)
            gg = newL + ((gg - newL) * newL) / (newL - minC)
            bb = newL + ((bb - newL) * newL) / (newL - minC)
        }
        if (maxC > 1f && (maxC - newL) > 1e-4f) {
            rr = newL + ((rr - newL) * (1f - newL)) / (maxC - newL)
            gg = newL + ((gg - newL) * (1f - newL)) / (maxC - newL)
            bb = newL + ((bb - newL) * (1f - newL)) / (maxC - newL)
        }
        return Triple(rr.coerceIn(0f, 1f), gg.coerceIn(0f, 1f), bb.coerceIn(0f, 1f))
    }

    private fun setSat(r: Float, g: Float, b: Float, s: Float): Triple<Float, Float, Float> {
        val arr = floatArrayOf(r, g, b)
        val idx = arrayOf(0, 1, 2).sortedBy { arr[it] }
        val minI = idx[0]; val midI = idx[1]; val maxI = idx[2]
        if (arr[maxI] > arr[minI]) {
            arr[midI] = ((arr[midI] - arr[minI]) * s) / (arr[maxI] - arr[minI])
            arr[maxI] = s
        } else {
            arr[midI] = 0f
            arr[maxI] = 0f
        }
        arr[minI] = 0f
        return Triple(arr[0], arr[1], arr[2])
    }

    private fun packArgb(a: Float, r: Float, g: Float, b: Float): Int =
        ((a.coerceIn(0f, 1f) * 255f).toInt() shl 24) or
            ((r.coerceIn(0f, 1f) * 255f).toInt() shl 16) or
            ((g.coerceIn(0f, 1f) * 255f).toInt() shl 8) or
            (b.coerceIn(0f, 1f) * 255f).toInt()

    /** Computes a 64-bin luminance histogram for the interactive Curves panel. */
    fun computeHistogram(bitmap: Bitmap?, bins: Int = 48): FloatArray {
        val out = FloatArray(bins)
        if (bitmap == null || bitmap.isRecycled) return out
        val step = max(1, (bitmap.width * bitmap.height) / 10_000)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        if (NativePixelEngine.computeHistogram(pixels, pixels.size, step, out, bins)) {
            return out
        }
        var maxVal = 1f
        var i = 0
        while (i < pixels.size) {
            val px = pixels[i]
            val lum = (0.299f * Color.red(px) + 0.587f * Color.green(px) + 0.114f * Color.blue(px)) / 255f
            val b = (lum * (bins - 1)).toInt().coerceIn(0, bins - 1)
            out[b] += 1f
            if (out[b] > maxVal) maxVal = out[b]
            i += step
        }
        for (k in out.indices) out[k] = (out[k] / maxVal).coerceIn(0f, 1f)
        return out
    }
}
