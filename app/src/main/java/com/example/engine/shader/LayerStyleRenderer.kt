package com.example.engine.shader

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import com.example.engine.model.BevelDirection
import com.example.engine.model.BlendMode
import com.example.engine.model.GradientColorStop
import com.example.engine.model.GradientOverlayStyle
import com.example.engine.model.InnerGlowSource
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.PatternStyleKind
import com.example.engine.model.StrokeFillType
import com.example.engine.model.StrokePosition
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Alpha-silhouette-aware non-destructive Photoshop Layer Styles rendering engine.
 * Renders all 10 effects (Drop Shadow, Inner Shadow, Outer Glow, Inner Glow, Bevel & Emboss,
 * Satin, Color Overlay, Gradient Overlay, Pattern Overlay, Stroke) + Blend If without ever
 * mutating the source bitmap. Includes procedural Pattern tile generation & live preview thumbnails.
 */
object LayerStyleRenderer {

    private val patternCache = LinkedHashMap<String, Bitmap>(12, 0.75f, true)
    private val embeddedPatternCache = LinkedHashMap<String, Bitmap>(16, 0.75f, true)

    @Synchronized
    fun registerEmbeddedPattern(id: String, bitmap: Bitmap) {
        if (id.isBlank() || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
        embeddedPatternCache[id] = bitmap
        while (embeddedPatternCache.size > 64) {
            val oldest = embeddedPatternCache.keys.firstOrNull() ?: break
            embeddedPatternCache.remove(oldest)
        }
    }

    @Synchronized
    fun getEmbeddedPattern(id: String?): Bitmap? {
        if (id.isNullOrBlank()) return null
        return embeddedPatternCache[id]?.takeIf { !it.isRecycled }
    }

    /** Renders the under-layer effects (Drop Shadow + Outer Glow + Outer Stroke) into a transparent canvas sized w×h. */
    fun renderUnderEffects(
        alphaSource: Bitmap,
        style: LayerStyleSpec,
        scale: Float
    ): Bitmap? {
        val hasOuterStroke = (style.strokeEnabled && style.strokePosition != StrokePosition.INSIDE) ||
            style.extraStrokes.any { it.position != StrokePosition.INSIDE }
        if (!style.dropShadowEnabled && style.extraDropShadows.isEmpty() && !style.outerGlowEnabled && !hasOuterStroke) return null

        val w = alphaSource.width
        val h = alphaSource.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // 1. Drop Shadow
        if (style.dropShadowEnabled && style.dropShadowOpacity > 0.005f) {
            val rad = style.effectiveDropShadowAngle() * PI / 180.0
            val dist = style.dropShadowDistancePx * scale
            val dx = (cos(rad) * dist).toFloat()
            val dy = (sin(rad) * dist).toFloat()
            val blur = (style.dropShadowBlurPx * scale).coerceAtLeast(0.5f)
            val spreadPx = (style.dropShadowSpread * blur * 0.9f)
            val shadowAlpha = (style.dropShadowOpacity * 255f).toInt().coerceIn(0, 255)
            val shadowColor = Color.argb(shadowAlpha, Color.red(style.dropShadowColor), Color.green(style.dropShadowColor), Color.blue(style.dropShadowColor))

            val alphaMask = extractExpandedAlpha(alphaSource, blur, spreadPx, style.dropShadowNoise)
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = PorterDuffColorFilter(shadowColor, PorterDuff.Mode.SRC_IN)
            }
            canvas.drawBitmap(alphaMask, dx, dy, p)
            alphaMask.recycle()
        }

        // 1b. Extra Drop Shadows (dropShadowMulti)
        for (ex in style.extraDropShadows) {
            if (ex.opacity <= 0.005f) continue
            val rad = ex.angleDeg * PI / 180.0
            val dist = ex.distancePx * scale
            val dx = (cos(rad) * dist).toFloat()
            val dy = (sin(rad) * dist).toFloat()
            val blur = (ex.blurPx * scale).coerceAtLeast(0.5f)
            val spreadPx = (ex.spread * blur * 0.9f)
            val shadowAlpha = (ex.opacity * 255f).toInt().coerceIn(0, 255)
            val shadowColor = Color.argb(shadowAlpha, Color.red(ex.color), Color.green(ex.color), Color.blue(ex.color))
            val alphaMask = extractExpandedAlpha(alphaSource, blur, spreadPx, 0f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = PorterDuffColorFilter(shadowColor, PorterDuff.Mode.SRC_IN)
            }
            canvas.drawBitmap(alphaMask, dx, dy, p)
            alphaMask.recycle()
        }

        // 2. Outer Glow
        if (style.outerGlowEnabled && style.outerGlowOpacity > 0.005f) {
            val blur = (style.outerGlowBlurPx * scale).coerceAtLeast(1f)
            val spreadPx = style.outerGlowSpread * blur * 0.85f
            val alphaMask = extractExpandedAlpha(alphaSource, blur, spreadPx, style.outerGlowNoise)
            val glowBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val gc = Canvas(glowBmp)
            val glowAlpha = (style.outerGlowOpacity * 255f).toInt().coerceIn(0, 255)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            if (style.outerGlowUseGradient && style.outerGlowGradientColors.size >= 2) {
                paint.shader = RadialGradient(
                    w * 0.5f, h * 0.5f, max(w, h) * 0.5f,
                    style.outerGlowGradientColors, null, Shader.TileMode.CLAMP
                )
                gc.drawBitmap(alphaMask, 0f, 0f, null)
                paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                gc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                val fadePaint = Paint().apply { alpha = glowAlpha }
                canvas.drawBitmap(glowBmp, 0f, 0f, fadePaint)
            } else {
                val c = Color.argb(glowAlpha, Color.red(style.outerGlowColor), Color.green(style.outerGlowColor), Color.blue(style.outerGlowColor))
                paint.colorFilter = PorterDuffColorFilter(c, PorterDuff.Mode.SRC_IN)
                canvas.drawBitmap(alphaMask, 0f, 0f, paint)
            }
            alphaMask.recycle()
            glowBmp.recycle()
        }

        // 3. Outside / Center Stroke (primary + frameFXMulti extras)
        if (style.strokeEnabled && style.strokePosition != StrokePosition.INSIDE && style.strokeOpacity > 0.005f) {
            val sw = (style.strokeWidthPx * scale).coerceAtLeast(1f)
            val strokeMask = drawSilhouetteStroke(alphaSource, sw, style.strokePosition == StrokePosition.OUTSIDE)
            applyStrokeFillToMask(
                canvas = canvas,
                mask = strokeMask,
                w = w,
                h = h,
                scale = scale,
                fillType = style.strokeFillType,
                color = style.strokeColor,
                opacity = style.strokeOpacity,
                gradientColors = style.strokeGradientColors,
                gradientStops = style.strokeGradientStops,
                gradientAngleDeg = style.strokeGradientAngleDeg,
                gradientReverse = style.strokeGradientReverse,
                patternKind = style.strokePatternKind,
                patternId = null
            )
            strokeMask.recycle()
        }
        for (ex in style.extraStrokes) {
            if (ex.position == StrokePosition.INSIDE || ex.opacity <= 0.005f) continue
            val sw = (ex.widthPx * scale).coerceAtLeast(1f)
            val strokeMask = drawSilhouetteStroke(alphaSource, sw, ex.position == StrokePosition.OUTSIDE)
            applyStrokeFillToMask(
                canvas = canvas,
                mask = strokeMask,
                w = w,
                h = h,
                scale = scale,
                fillType = ex.fillType,
                color = ex.color,
                opacity = ex.opacity,
                gradientColors = ex.gradientColors,
                gradientStops = ex.gradientStops,
                gradientAngleDeg = ex.gradientAngleDeg,
                gradientReverse = ex.gradientReverse,
                patternKind = style.strokePatternKind,
                patternId = null
            )
            strokeMask.recycle()
        }

        return out
    }

    /** Renders the interior / overlay effects masked strictly to the layer silhouette alpha. */
    fun renderOverlayEffects(
        layerBitmap: Bitmap,
        style: LayerStyleSpec,
        scale: Float
    ): Bitmap? {
        val hasInnerStroke = (style.strokeEnabled && style.strokePosition == StrokePosition.INSIDE) ||
            style.extraStrokes.any { it.position == StrokePosition.INSIDE }
        val needs = style.colorOverlayEnabled || style.gradientOverlayEnabled ||
            style.extraGradientOverlays.isNotEmpty() ||
            style.patternOverlayEnabled || style.satinEnabled ||
            style.innerShadowEnabled || style.innerGlowEnabled ||
            style.bevelEmbossDeclared || hasInnerStroke
        if (!needs) return null

        val w = layerBitmap.width
        val h = layerBitmap.height
        val result = layerBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)

        // Color Overlay
        if (style.colorOverlayEnabled && style.colorOverlayOpacity > 0.005f) {
            val overlay = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val oc = Canvas(overlay)
            oc.drawColor(style.colorOverlayColor)
            maskAndBlend(result, overlay, layerBitmap, style.colorOverlayOpacity, style.colorOverlayBlend)
            overlay.recycle()
        }

        // Gradient Overlay (Linear, Radial, Angle, Reflected, Diamond + Reverse + Scale + Color/Opacity stops)
        if (style.gradientOverlayEnabled && style.gradientOverlayOpacity > 0.005f) {
            val gradBmp = renderStyledGradientBitmap(w, h, style)
            maskAndBlend(result, gradBmp, layerBitmap, style.gradientOverlayOpacity, style.gradientOverlayBlend)
            gradBmp.recycle()
        }
        // Extra Gradient Overlays (gradientFillMulti)
        for (ex in style.extraGradientOverlays) {
            if (ex.opacity <= 0.005f) continue
            val gradBmp = renderGradientOverlayBitmap(
                w = w,
                h = h,
                rawColors = ex.colors,
                rawStops = ex.colorStops,
                gradStyle = ex.style,
                angleDeg = ex.angleDeg,
                scaleFactor = ex.scale,
                reverse = ex.reverse,
                dither = true
            )
            maskAndBlend(result, gradBmp, layerBitmap, ex.opacity, ex.blend)
            gradBmp.recycle()
        }

        // Pattern Overlay (embedded VMA pattern when available, falling back to procedural tile)
        if (style.patternOverlayEnabled && style.patternOverlayOpacity > 0.005f) {
            val embedded = getEmbeddedPattern(style.patternOverlayId)
            val tile = embedded ?: getOrCreatePatternTile(style.patternOverlayKind, style.patternOverlayScale)
            val patBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val pc = Canvas(patBmp)
            val shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            if (embedded != null) {
                val s = style.patternOverlayScale.coerceIn(0.15f, 4f)
                val m = Matrix().apply { setScale(s, s) }
                shader.setLocalMatrix(m)
            }
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
            pc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            maskAndBlend(result, patBmp, layerBitmap, style.patternOverlayOpacity, style.patternOverlayBlend)
            patBmp.recycle()
        }

        // Satin (offset-band contour shading with optional invert)
        if (style.satinEnabled && style.satinOpacity > 0.005f) {
            val rad = style.satinAngleDeg * PI / 180.0
            val off = style.satinDistancePx * scale
            val dx = (cos(rad) * off).toFloat()
            val dy = (sin(rad) * off).toFloat()
            val satBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val sc = Canvas(satBmp)
            val colors = if (style.satinInvert) {
                intArrayOf(style.satinColor, Color.TRANSPARENT, style.satinColor)
            } else {
                intArrayOf(Color.TRANSPARENT, style.satinColor, Color.TRANSPARENT)
            }
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(-dx, -dy, w + dx, h + dy, colors, floatArrayOf(0.1f, 0.5f, 0.9f), Shader.TileMode.CLAMP)
                if (style.satinBlurPx > 1f) maskFilter = BlurMaskFilter((style.satinBlurPx * scale * 0.5f).coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
            }
            sc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            maskAndBlend(result, satBmp, layerBitmap, style.satinOpacity, style.satinBlend)
            satBmp.recycle()
        }

        // Inner Shadow
        if (style.innerShadowEnabled && style.innerShadowOpacity > 0.005f) {
            val rad = style.effectiveInnerShadowAngle() * PI / 180.0
            val dist = style.innerShadowDistancePx * scale
            val dx = (cos(rad) * dist).toFloat()
            val dy = (sin(rad) * dist).toFloat()
            val blur = (style.innerShadowBlurPx * scale).coerceAtLeast(1f)
            val innerBmp = buildInnerEdgeBitmap(layerBitmap, style.innerShadowColor, dx, dy, blur, style.innerShadowChoke)
            maskAndBlend(result, innerBmp, layerBitmap, style.innerShadowOpacity, style.innerShadowBlend)
            innerBmp.recycle()
        }

        // Inner Glow (Edge or Center source)
        if (style.innerGlowEnabled && style.innerGlowOpacity > 0.005f) {
            val blur = (style.innerGlowBlurPx * scale).coerceAtLeast(1f)
            val glowColor = style.innerGlowColor
            val innerBmp = if (style.innerGlowSource == InnerGlowSource.CENTER) {
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                    val gc = Canvas(bmp)
                    val gp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = RadialGradient(
                            w * 0.5f, h * 0.5f,
                            (max(w, h) * (0.2f + style.innerGlowRange * 0.5f)).coerceAtLeast(4f),
                            glowColor, Color.TRANSPARENT, Shader.TileMode.CLAMP
                        )
                    }
                    gc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), gp)
                }
            } else {
                buildInnerEdgeBitmap(layerBitmap, glowColor, 0f, 0f, blur, style.innerGlowChoke)
            }
            maskAndBlend(result, innerBmp, layerBitmap, style.innerGlowOpacity, style.innerGlowBlend)
            innerBmp.recycle()
        }

        // Bevel & Emboss (Highlight + Shadow directional edges + optional Texture)
        if (style.bevelEmbossDeclared && style.bevelDepth > 0.01f) {
            val rad = style.effectiveBevelAngle() * PI / 180.0
            val sign = if (style.bevelDirection == BevelDirection.UP) 1f else -1f
            val dist = (style.bevelSizePx * scale * 0.6f).coerceAtLeast(1.5f) * sign
            val dx = (cos(rad) * dist).toFloat()
            val dy = (sin(rad) * dist).toFloat()
            val blur = (style.bevelSoftenPx * scale + dist.let { kotlin.math.abs(it) * 0.5f }).coerceAtLeast(1f)
            val hiBmp = buildInnerEdgeBitmap(layerBitmap, style.bevelHighlightColor, dx, dy, blur, 0.25f)
            val shBmp = buildInnerEdgeBitmap(layerBitmap, style.bevelShadowColor, -dx, -dy, blur, 0.25f)
            maskAndBlend(result, hiBmp, layerBitmap, style.bevelHighlightOpacity * style.bevelDepth, style.bevelHighlightMode)
            maskAndBlend(result, shBmp, layerBitmap, style.bevelShadowOpacity * style.bevelDepth, style.bevelShadowMode)
            hiBmp.recycle()
            shBmp.recycle()
            if (style.bevelTextureEnabled && style.bevelTextureDepth > 0.02f) {
                val embeddedTex = getEmbeddedPattern(style.bevelTexturePatternId)
                val texTile = embeddedTex ?: getOrCreatePatternTile(style.bevelTextureKind, 0.8f)
                val texBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val tc = Canvas(texBmp)
                val tp = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    shader = BitmapShader(texTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                }
                tc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), tp)
                maskAndBlend(result, texBmp, layerBitmap, style.bevelTextureDepth * 0.5f, BlendMode.OVERLAY)
                texBmp.recycle()
            }
        }

        // Inside Stroke (primary + frameFXMulti extras)
        if (style.strokeEnabled && style.strokePosition == StrokePosition.INSIDE && style.strokeOpacity > 0.005f) {
            val sw = (style.strokeWidthPx * scale).coerceAtLeast(1f)
            val strokeBmp = buildInnerEdgeBitmap(layerBitmap, Color.WHITE, 0f, 0f, sw * 0.7f, 0.9f)
            applyStrokeFillToMask(
                canvas = canvas,
                mask = strokeBmp,
                w = w,
                h = h,
                scale = scale,
                fillType = style.strokeFillType,
                color = style.strokeColor,
                opacity = style.strokeOpacity,
                gradientColors = style.strokeGradientColors,
                gradientStops = style.strokeGradientStops,
                gradientAngleDeg = style.strokeGradientAngleDeg,
                gradientReverse = style.strokeGradientReverse,
                patternKind = style.strokePatternKind,
                patternId = null
            )
            strokeBmp.recycle()
        }
        for (ex in style.extraStrokes) {
            if (ex.position != StrokePosition.INSIDE || ex.opacity <= 0.005f) continue
            val sw = (ex.widthPx * scale).coerceAtLeast(1f)
            val strokeBmp = buildInnerEdgeBitmap(layerBitmap, Color.WHITE, 0f, 0f, sw * 0.7f, 0.9f)
            applyStrokeFillToMask(
                canvas = canvas,
                mask = strokeBmp,
                w = w,
                h = h,
                scale = scale,
                fillType = ex.fillType,
                color = ex.color,
                opacity = ex.opacity,
                gradientColors = ex.gradientColors,
                gradientStops = ex.gradientStops,
                gradientAngleDeg = ex.gradientAngleDeg,
                gradientReverse = ex.gradientReverse,
                patternKind = style.strokePatternKind,
                patternId = null
            )
            strokeBmp.recycle()
        }

        return result
    }

    /** Evaluates Photoshop Blend If alpha multiplier (0..1) given this layer's pixel and underlying pixel luminance. */
    fun computeBlendIfAlpha(srcLuma: Float, dstLuma: Float, style: LayerStyleSpec): Float {
        if (!style.hasBlendIfActive()) return 1f
        val f = style.blendIfFeather.coerceAtLeast(0.01f)
        var a = 1f
        if (style.blendIfThisBlack > 0.005f) {
            a *= ((srcLuma - style.blendIfThisBlack) / f).coerceIn(0f, 1f)
        }
        if (style.blendIfThisWhite < 0.995f) {
            a *= ((style.blendIfThisWhite - srcLuma) / f).coerceIn(0f, 1f)
        }
        if (style.blendIfUnderBlack > 0.005f) {
            a *= ((dstLuma - style.blendIfUnderBlack) / f).coerceIn(0f, 1f)
        }
        if (style.blendIfUnderWhite < 0.995f) {
            a *= ((style.blendIfUnderWhite - dstLuma) / f).coerceIn(0f, 1f)
        }
        return a.coerceIn(0f, 1f)
    }

    /** Generates a crisp "Fx" sample thumbnail bitmap for Style Library presets. */
    fun renderStylePreviewBitmap(style: LayerStyleSpec, sizePx: Int = 96): Bitmap {
        val base = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(base)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(176, 178, 184)
            this.style = Paint.Style.FILL
        }
        val pad = sizePx * 0.22f
        c.drawRoundRect(pad, pad, sizePx - pad, sizePx - pad, sizePx * 0.16f, sizePx * 0.16f, fillPaint)
        val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(36, 38, 44)
            textSize = sizePx * 0.3f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        c.drawText("fx", sizePx * 0.5f, sizePx * 0.6f, txtPaint)

        val scale = sizePx / 260f
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        renderUnderEffects(base, style, scale)?.let { under ->
            oc.drawBitmap(under, 0f, 0f, null)
            under.recycle()
        }
        val over = renderOverlayEffects(base, style, scale)
        oc.drawBitmap(over ?: base, 0f, 0f, null)
        over?.recycle()
        base.recycle()
        return out
    }

    fun renderStyledGradientBitmap(w: Int, h: Int, style: LayerStyleSpec): Bitmap =
        renderGradientOverlayBitmap(
            w = w,
            h = h,
            rawColors = style.gradientOverlayColors,
            rawStops = style.gradientOverlayColorStops,
            gradStyle = style.gradientOverlayStyle,
            angleDeg = style.gradientOverlayAngleDeg,
            scaleFactor = style.gradientOverlayScale,
            reverse = style.gradientOverlayReverse,
            dither = style.gradientOverlayDither
        )

    private fun renderGradientOverlayBitmap(
        w: Int,
        h: Int,
        rawColors: IntArray,
        rawStops: List<GradientColorStop>,
        gradStyle: GradientOverlayStyle,
        angleDeg: Float,
        scaleFactor: Float,
        reverse: Boolean,
        dither: Boolean
    ): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val (colors, positions) = resolveGradientStops(rawColors, rawStops, reverse)

        val cx = w * 0.5f
        val cy = h * 0.5f
        val rad = angleDeg * PI / 180.0
        val len = sqrt((w * w + h * h).toDouble()).toFloat() * 0.5f * scaleFactor.coerceIn(0.1f, 3f)
        val dx = (cos(rad) * len).toFloat()
        val dy = (sin(rad) * len).toFloat()

        val shader: Shader = when (gradStyle) {
            GradientOverlayStyle.LINEAR -> LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, colors, positions, Shader.TileMode.CLAMP)
            GradientOverlayStyle.RADIAL -> RadialGradient(cx, cy, len.coerceAtLeast(1f), colors, positions, Shader.TileMode.CLAMP)
            GradientOverlayStyle.ANGLE -> SweepGradient(cx, cy, colors, positions)
            GradientOverlayStyle.REFLECTED -> LinearGradient(cx, cy, cx + dx, cy + dy, colors, positions, Shader.TileMode.MIRROR)
            GradientOverlayStyle.DIAMOND -> RadialGradient(cx, cy, len.coerceAtLeast(1f), colors, positions, Shader.TileMode.CLAMP).apply {
                val m = Matrix()
                m.setRotate(45f, cx, cy)
                setLocalMatrix(m)
            }
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or if (dither) Paint.DITHER_FLAG else 0).apply {
            this.shader = shader
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        return bmp
    }

    private fun resolveGradientStops(
        rawColors: IntArray,
        rawStops: List<GradientColorStop>,
        reverse: Boolean
    ): Pair<IntArray, FloatArray?> {
        return if (rawStops.size >= 2) {
            val sorted = rawStops.sortedBy { it.position }
            val cols = sorted.map { it.color }.toIntArray()
            val pos = sorted.map { it.position.coerceIn(0f, 1f) }.toFloatArray()
            if (reverse) cols.reverse()
            cols to pos
        } else {
            val baseCols = if (rawColors.size >= 2) rawColors.copyOf() else intArrayOf(Color.BLACK, Color.WHITE)
            if (reverse) baseCols.reverse()
            baseCols to null
        }
    }

    fun getOrCreatePatternTile(kind: PatternStyleKind, scale: Float): Bitmap {
        val tileSize = (32f * scale.coerceIn(0.35f, 3.0f)).toInt().coerceIn(12, 128)
        val key = "${kind.name}_$tileSize"
        patternCache[key]?.takeIf { !it.isRecycled }?.let { return it }

        val bmp = Bitmap.createBitmap(tileSize, tileSize, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val fg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 32, 38) }
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(228, 226, 220) }
        c.drawRect(0f, 0f, tileSize.toFloat(), tileSize.toFloat(), bg)

        when (kind) {
            PatternStyleKind.HALFTONE -> {
                val r = tileSize * 0.24f
                c.drawCircle(tileSize * 0.25f, tileSize * 0.25f, r, fg)
                c.drawCircle(tileSize * 0.75f, tileSize * 0.75f, r, fg)
            }
            PatternStyleKind.CHECKER -> {
                val half = tileSize * 0.5f
                c.drawRect(0f, 0f, half, half, fg)
                c.drawRect(half, half, tileSize.toFloat(), tileSize.toFloat(), fg)
            }
            PatternStyleKind.DIAGONAL -> {
                fg.strokeWidth = max(2f, tileSize * 0.14f)
                c.drawLine(0f, tileSize.toFloat(), tileSize.toFloat(), 0f, fg)
                c.drawLine(-tileSize * 0.5f, tileSize * 0.5f, tileSize * 0.5f, -tileSize * 0.5f, fg)
                c.drawLine(tileSize * 0.5f, tileSize * 1.5f, tileSize * 1.5f, tileSize * 0.5f, fg)
            }
            PatternStyleKind.CANVAS -> {
                fg.alpha = 85
                fg.strokeWidth = max(1f, tileSize * 0.08f)
                for (i in 0 until tileSize step max(4, tileSize / 4)) {
                    c.drawLine(i.toFloat(), 0f, i.toFloat(), tileSize.toFloat(), fg)
                    c.drawLine(0f, i.toFloat(), tileSize.toFloat(), i.toFloat(), fg)
                }
            }
            PatternStyleKind.DOT_GRID -> {
                val r = max(1.5f, tileSize * 0.1f)
                c.drawCircle(tileSize * 0.5f, tileSize * 0.5f, r, fg)
            }
            PatternStyleKind.FILM_GRAIN -> {
                val px = IntArray(tileSize * tileSize)
                for (i in px.indices) {
                    var h = i * 374761393 + tileSize * 668265263
                    h = (h xor (h ushr 13)) * 1274126177
                    val g = ((h ushr 16) and 0xFF)
                    px[i] = Color.rgb(g, g, g)
                }
                bmp.setPixels(px, 0, tileSize, 0, 0, tileSize, tileSize)
            }
        }
        if (patternCache.size > 16) {
            val oldest = patternCache.keys.firstOrNull()
            oldest?.let { patternCache.remove(it)?.recycle() }
        }
        patternCache[key] = bmp
        return bmp
    }

    private fun extractExpandedAlpha(src: Bitmap, blur: Float, spreadPx: Float, noise: Float): Bitmap {
        val alphaOnly = src.extractAlpha()
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.WHITE
            if (blur > 0.5f) {
                maskFilter = BlurMaskFilter((blur + spreadPx * 0.35f).coerceAtLeast(0.8f), BlurMaskFilter.Blur.NORMAL)
            }
        }
        if (spreadPx > 0.5f) {
            val r = spreadPx.coerceAtMost(24f)
            c.drawBitmap(alphaOnly, -r * 0.5f, 0f, p)
            c.drawBitmap(alphaOnly, r * 0.5f, 0f, p)
            c.drawBitmap(alphaOnly, 0f, -r * 0.5f, p)
            c.drawBitmap(alphaOnly, 0f, r * 0.5f, p)
        }
        c.drawBitmap(alphaOnly, 0f, 0f, p)
        alphaOnly.recycle()
        if (noise > 0.02f) {
            applyNoiseToAlpha(out, noise)
        }
        return out
    }

    private fun drawSilhouetteStroke(src: Bitmap, strokeWidthPx: Float, outsideOnly: Boolean): Bitmap {
        val alphaOnly = src.extractAlpha()
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val samples = 8
        for (i in 0 until samples) {
            val ang = (i.toDouble() / samples) * PI * 2.0
            c.drawBitmap(alphaOnly, (cos(ang) * strokeWidthPx).toFloat(), (sin(ang) * strokeWidthPx).toFloat(), p)
        }
        if (outsideOnly) {
            val clearP = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
            c.drawBitmap(alphaOnly, 0f, 0f, clearP)
        }
        alphaOnly.recycle()
        return out
    }

    private fun applyStrokeFillToMask(
        canvas: Canvas,
        mask: Bitmap,
        w: Int,
        h: Int,
        scale: Float,
        fillType: StrokeFillType,
        color: Int,
        opacity: Float,
        gradientColors: IntArray,
        gradientStops: List<GradientColorStop>,
        gradientAngleDeg: Float,
        gradientReverse: Boolean,
        patternKind: PatternStyleKind,
        patternId: String?
    ) {
        val fillBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val fc = Canvas(fillBmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when (fillType) {
            StrokeFillType.COLOR -> fc.drawColor(color)
            StrokeFillType.GRADIENT -> {
                val (cols, pos) = resolveGradientStops(gradientColors, gradientStops, gradientReverse)
                val cx = w * 0.5f
                val cy = h * 0.5f
                val rad = gradientAngleDeg * PI / 180.0
                val len = sqrt((w * w + h * h).toDouble()).toFloat() * 0.5f
                val dx = (cos(rad) * len).toFloat()
                val dy = (sin(rad) * len).toFloat()
                p.shader = LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, cols, pos, Shader.TileMode.CLAMP)
                fc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            }
            StrokeFillType.PATTERN -> {
                val tile = getEmbeddedPattern(patternId) ?: getOrCreatePatternTile(patternKind, scale.coerceAtLeast(0.5f))
                p.shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                fc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            }
        }
        val maskP = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        fc.drawBitmap(mask, 0f, 0f, maskP)
        val outP = Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = (opacity * 255f).toInt().coerceIn(0, 255) }
        canvas.drawBitmap(fillBmp, 0f, 0f, outP)
        fillBmp.recycle()
    }

    private fun buildInnerEdgeBitmap(src: Bitmap, color: Int, dx: Float, dy: Float, blur: Float, choke: Float): Bitmap {
        val w = src.width
        val h = src.height
        val alphaMask = src.extractAlpha()
        val inv = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val ic = Canvas(inv)
        ic.drawColor(color)
        val cutP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            if (blur > 0.5f) maskFilter = BlurMaskFilter((blur * (1f - choke * 0.55f)).coerceAtLeast(0.8f), BlurMaskFilter.Blur.NORMAL)
        }
        ic.drawBitmap(alphaMask, dx, dy, cutP)
        alphaMask.recycle()
        return inv
    }

    private fun maskAndBlend(target: Bitmap, effect: Bitmap, alphaMaskSrc: Bitmap, opacity: Float, mode: BlendMode) {
        val w = target.width
        val h = target.height
        val tPx = IntArray(w * h)
        val ePx = IntArray(w * h)
        val mPx = IntArray(w * h)
        target.getPixels(tPx, 0, w, 0, 0, w, h)
        effect.getPixels(ePx, 0, w, 0, 0, w, h)
        alphaMaskSrc.getPixels(mPx, 0, w, 0, 0, w, h)

        for (i in tPx.indices) {
            val maskA = ((mPx[i] ushr 24) and 0xFF) / 255f
            if (maskA <= 0.004f) continue
            val ef = ePx[i]
            val efA = ((ef ushr 24) and 0xFF) / 255f
            val a = (efA * opacity * maskA).coerceIn(0f, 1f)
            if (a <= 0.004f) continue

            val bg = tPx[i]
            val ba = ((bg ushr 24) and 0xFF) / 255f
            val br = ((bg ushr 16) and 0xFF) / 255f
            val bgr = ((bg ushr 8) and 0xFF) / 255f
            val bb = (bg and 0xFF) / 255f

            val sr = ((ef ushr 16) and 0xFF) / 255f
            val sg = ((ef ushr 8) and 0xFF) / 255f
            val sb = (ef and 0xFF) / 255f

            val (or, og, ob) = CompositorEngine.applyBlend(br, bgr, bb, sr, sg, sb, mode, i)
            val rr = br + (or - br) * a
            val rg = bgr + (og - bgr) * a
            val rb = bb + (ob - bb) * a
            tPx[i] = (((ba * 255f).toInt().coerceIn(0, 255)) shl 24) or
                (((rr * 255f).toInt().coerceIn(0, 255)) shl 16) or
                (((rg * 255f).toInt().coerceIn(0, 255)) shl 8) or
                ((rb * 255f).toInt().coerceIn(0, 255))
        }
        target.setPixels(tPx, 0, w, 0, 0, w, h)
    }

    private fun applyNoiseToAlpha(bmp: Bitmap, noise: Float) {
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        for (i in px.indices) {
            val a = (px[i] ushr 24) and 0xFF
            if (a == 0) continue
            var h = i * 374761393
            h = (h xor (h ushr 13)) * 1274126177
            val n = (((h ushr 16) and 0xFF) / 255f - 0.5f) * 2f * noise
            val na = (a * (1f + n)).toInt().coerceIn(0, 255)
            px[i] = (na shl 24) or (px[i] and 0x00FFFFFF)
        }
        bmp.setPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
    }
}
