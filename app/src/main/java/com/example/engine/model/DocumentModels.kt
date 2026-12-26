package com.example.engine.model

import android.graphics.Bitmap
import android.graphics.Color
import java.util.UUID

enum class LayerKind(val shortLabel: String, val tier: CompatibilityTier) {
    RASTER("PX", CompatibilityTier.NATIVE_GPU),
    ADJUSTMENT("ADJ", CompatibilityTier.NATIVE_GPU),
    SOLID_COLOR("COL", CompatibilityTier.NATIVE_GPU),
    GRADIENT_FILL("GRD", CompatibilityTier.EMULATED),
    SMART_OBJECT("SO", CompatibilityTier.FALLBACK),
    TYPE_LAYER("TXT", CompatibilityTier.FALLBACK),
    GROUP("GRP", CompatibilityTier.EMULATED)
}

data class CurvePoint(val x: Float, val y: Float)

enum class CurveChannel(val label: String) {
    RGB("RGB"),
    RED("R"),
    GREEN("G"),
    BLUE("B")
}

data class AdjustmentParams(
    val exposure: Float = 0f,       // -2.0 .. +2.0 EV
    val contrast: Float = 0f,       // -1.0 .. +1.0
    val highlights: Float = 0f,     // -1.0 .. +1.0
    val shadows: Float = 0f,        // -1.0 .. +1.0
    val temperature: Float = 0f,    // -1.0 .. +1.0
    val tint: Float = 0f,           // -1.0 .. +1.0
    val saturation: Float = 0f,     // -1.0 .. +1.0
    val vibrance: Float = 0f,       // -1.0 .. +1.0
    val grain: Float = 0f,          // 0.0 .. +1.0
    val vignette: Float = 0f,       // 0.0 .. +1.0
    val blackAndWhite: Boolean = false,
    val invert: Boolean = false,
    val lutId: String? = null,
    val lutIntensity: Float = 0.75f,
    val rgbCurve: List<CurvePoint> = defaultCurve(),
    val redCurve: List<CurvePoint> = defaultCurve(),
    val greenCurve: List<CurvePoint> = defaultCurve(),
    val blueCurve: List<CurvePoint> = defaultCurve()
) {
    fun curveFor(channel: CurveChannel): List<CurvePoint> = when (channel) {
        CurveChannel.RGB -> rgbCurve
        CurveChannel.RED -> redCurve
        CurveChannel.GREEN -> greenCurve
        CurveChannel.BLUE -> blueCurve
    }

    fun withCurve(channel: CurveChannel, points: List<CurvePoint>): AdjustmentParams = when (channel) {
        CurveChannel.RGB -> copy(rgbCurve = points)
        CurveChannel.RED -> copy(redCurve = points)
        CurveChannel.GREEN -> copy(greenCurve = points)
        CurveChannel.BLUE -> copy(blueCurve = points)
    }

    fun isIdentity(): Boolean =
        exposure == 0f && contrast == 0f && highlights == 0f && shadows == 0f &&
            temperature == 0f && tint == 0f && saturation == 0f && vibrance == 0f &&
            grain == 0f && vignette == 0f && !blackAndWhite && !invert && lutId == null &&
            isLinear(rgbCurve) && isLinear(redCurve) && isLinear(greenCurve) && isLinear(blueCurve)

    companion object {
        fun defaultCurve(): List<CurvePoint> = listOf(
            CurvePoint(0f, 0f),
            CurvePoint(0.25f, 0.25f),
            CurvePoint(0.5f, 0.5f),
            CurvePoint(0.75f, 0.75f),
            CurvePoint(1f, 1f)
        )

        fun isLinear(pts: List<CurvePoint>): Boolean =
            pts.all { kotlin.math.abs(it.x - it.y) < 0.004f }
    }
}

enum class StrokePosition(val id: String, val label: String) {
    OUTSIDE("OutF", "Outside"),
    INSIDE("InsF", "Inside"),
    CENTER("CtrF", "Center");

    companion object {
        fun fromAdobeId(raw: String): StrokePosition = when (raw) {
            "InsF" -> INSIDE
            "CtrF" -> CENTER
            else -> OUTSIDE
        }
    }
}

data class LayerStyleSpec(
    // --- Blending Options & Blend If ---
    val generalBlendMode: BlendMode = BlendMode.NORMAL,
    val advancedBlendOpacity: Float = 1f,
    val blendIfThisBlack: Float = 0f,
    val blendIfThisWhite: Float = 1f,
    val blendIfUnderBlack: Float = 0f,
    val blendIfUnderWhite: Float = 1f,
    val blendIfFeather: Float = 0.08f,

    // --- Drop Shadow ---
    val dropShadowEnabled: Boolean = false,
    val dropShadowColor: Int = 0xFF000000.toInt(),
    val dropShadowOpacity: Float = 0.55f,
    val dropShadowBlend: BlendMode = BlendMode.MULTIPLY,
    val dropShadowAngleDeg: Float = 135f,
    val dropShadowUseGlobalLight: Boolean = true,
    val dropShadowDistancePx: Float = 12f,
    val dropShadowSpread: Float = 0f,
    val dropShadowBlurPx: Float = 18f,
    val dropShadowContour: ContourCurve = ContourCurve.LINEAR,
    val dropShadowNoise: Float = 0f,
    val dropShadowKnockOut: Boolean = true,

    // --- Inner Shadow ---
    val innerShadowEnabled: Boolean = false,
    val innerShadowColor: Int = 0xFF000000.toInt(),
    val innerShadowOpacity: Float = 0.35f,
    val innerShadowBlend: BlendMode = BlendMode.MULTIPLY,
    val innerShadowAngleDeg: Float = 135f,
    val innerShadowUseGlobalLight: Boolean = true,
    val innerShadowDistancePx: Float = 6f,
    val innerShadowChoke: Float = 0f,
    val innerShadowBlurPx: Float = 10f,
    val innerShadowContour: ContourCurve = ContourCurve.LINEAR,
    val innerShadowNoise: Float = 0f,

    // --- Outer Glow ---
    val outerGlowEnabled: Boolean = false,
    val outerGlowColor: Int = 0xFFD99B26.toInt(),
    val outerGlowUseGradient: Boolean = false,
    val outerGlowGradientColors: IntArray = intArrayOf(0xFFD99B26.toInt(), 0xFFFFF3C4.toInt()),
    val outerGlowOpacity: Float = 0.45f,
    val outerGlowBlend: BlendMode = BlendMode.SCREEN,
    val outerGlowTechnique: GlowTechnique = GlowTechnique.SOFTER,
    val outerGlowSpread: Float = 0f,
    val outerGlowBlurPx: Float = 20f,
    val outerGlowContour: ContourCurve = ContourCurve.LINEAR,
    val outerGlowRange: Float = 0.5f,
    val outerGlowNoise: Float = 0f,
    val outerGlowJitter: Float = 0f,

    // --- Inner Glow ---
    val innerGlowEnabled: Boolean = false,
    val innerGlowColor: Int = 0xFFFFFFFF.toInt(),
    val innerGlowUseGradient: Boolean = false,
    val innerGlowGradientColors: IntArray = intArrayOf(0xFFFFFFFF.toInt(), 0xFFD99B26.toInt()),
    val innerGlowOpacity: Float = 0.35f,
    val innerGlowBlend: BlendMode = BlendMode.SCREEN,
    val innerGlowTechnique: GlowTechnique = GlowTechnique.SOFTER,
    val innerGlowSource: InnerGlowSource = InnerGlowSource.EDGE,
    val innerGlowChoke: Float = 0f,
    val innerGlowBlurPx: Float = 12f,
    val innerGlowContour: ContourCurve = ContourCurve.LINEAR,
    val innerGlowRange: Float = 0.5f,
    val innerGlowNoise: Float = 0f,
    val innerGlowJitter: Float = 0f,

    // --- Color Overlay ---
    val colorOverlayEnabled: Boolean = false,
    val colorOverlayColor: Int = 0xFFD99B26.toInt(),
    val colorOverlayOpacity: Float = 1.0f,
    val colorOverlayBlend: BlendMode = BlendMode.NORMAL,

    // --- Gradient Overlay ---
    val gradientOverlayEnabled: Boolean = false,
    val gradientOverlayColors: IntArray = intArrayOf(0xFF000000.toInt(), 0xFFD99B26.toInt()),
    val gradientOverlayColorStops: List<GradientColorStop> = listOf(
        GradientColorStop(0f, 0xFF000000.toInt()),
        GradientColorStop(1f, 0xFFD99B26.toInt())
    ),
    val gradientOverlayOpacityStops: List<GradientOpacityStop> = listOf(
        GradientOpacityStop(0f, 1f),
        GradientOpacityStop(1f, 1f)
    ),
    val gradientOverlayStyle: GradientOverlayStyle = GradientOverlayStyle.LINEAR,
    val gradientOverlayOpacity: Float = 0.45f,
    val gradientOverlayAngleDeg: Float = 90f,
    val gradientOverlayScale: Float = 1f,
    val gradientOverlayAlignWithLayer: Boolean = true,
    val gradientOverlayReverse: Boolean = false,
    val gradientOverlayDither: Boolean = true,
    val gradientOverlayBlend: BlendMode = BlendMode.OVERLAY,

    // --- Pattern Overlay ---
    val patternOverlayEnabled: Boolean = false,
    val patternOverlayId: String = "pat_halftone",
    val patternOverlayKind: PatternStyleKind = PatternStyleKind.HALFTONE,
    val patternOverlayBlend: BlendMode = BlendMode.NORMAL,
    val patternOverlayOpacity: Float = 0.45f,
    val patternOverlayScale: Float = 1f,
    val patternOverlayLinkWithLayer: Boolean = true,

    // --- Satin ---
    val satinEnabled: Boolean = false,
    val satinColor: Int = 0xFF000000.toInt(),
    val satinBlend: BlendMode = BlendMode.MULTIPLY,
    val satinOpacity: Float = 0.35f,
    val satinAngleDeg: Float = 19f,
    val satinDistancePx: Float = 11f,
    val satinBlurPx: Float = 14f,
    val satinContour: ContourCurve = ContourCurve.LINEAR,
    val satinAntiAliased: Boolean = true,
    val satinInvert: Boolean = true,

    // --- Stroke ---
    val strokeEnabled: Boolean = false,
    val strokeColor: Int = 0xFFE8E8E6.toInt(),
    val strokeWidthPx: Float = 3f,
    val strokeOpacity: Float = 0.85f,
    val strokePosition: StrokePosition = StrokePosition.OUTSIDE,
    val strokeBlend: BlendMode = BlendMode.NORMAL,
    val strokeFillType: StrokeFillType = StrokeFillType.COLOR,
    val strokeGradientColors: IntArray = intArrayOf(0xFFFFFFFF.toInt(), 0xFFD99B26.toInt()),
    val strokeGradientStops: List<GradientColorStop> = emptyList(),
    val strokeGradientAngleDeg: Float = 90f,
    val strokeGradientReverse: Boolean = false,
    val strokePatternKind: PatternStyleKind = PatternStyleKind.HALFTONE,

    // --- Bevel & Emboss ---
    val bevelEmbossDeclared: Boolean = false,
    val bevelStyle: BevelStyle = BevelStyle.INNER_BEVEL,
    val bevelTechnique: GlowTechnique = GlowTechnique.SOFTER,
    val bevelDirection: BevelDirection = BevelDirection.UP,
    val bevelDepth: Float = 0.5f,
    val bevelSizePx: Float = 6f,
    val bevelSoftenPx: Float = 1f,
    val bevelAngleDeg: Float = 120f,
    val bevelAltitudeDeg: Float = 30f,
    val bevelUseGlobalLight: Boolean = true,
    val bevelGlossContour: ContourCurve = ContourCurve.LINEAR,
    val bevelAntiAliased: Boolean = true,
    val bevelHighlightMode: BlendMode = BlendMode.SCREEN,
    val bevelHighlightColor: Int = 0xFFFFFFFF.toInt(),
    val bevelHighlightOpacity: Float = 0.65f,
    val bevelShadowMode: BlendMode = BlendMode.MULTIPLY,
    val bevelShadowColor: Int = 0xFF000000.toInt(),
    val bevelShadowOpacity: Float = 0.55f,
    val bevelContourEnabled: Boolean = false,
    val bevelTextureEnabled: Boolean = false,
    val bevelTextureKind: PatternStyleKind = PatternStyleKind.FILM_GRAIN,
    val bevelTextureDepth: Float = 0.35f,
    val bevelTexturePatternId: String = "",

    // --- Multi-FX stacks (Photoshop CC frameFXMulti / dropShadowMulti / gradientFillMulti) ---
    val patternOverlayName: String = "",
    val extraDropShadows: List<ExtraDropShadow> = emptyList(),
    val extraStrokes: List<ExtraStroke> = emptyList(),
    val extraGradientOverlays: List<ExtraGradientOverlay> = emptyList(),

    val globalLightAngleDeg: Float = 120f
) {
    fun hasBlendIfActive(): Boolean =
        blendIfThisBlack > 0.005f || blendIfThisWhite < 0.995f ||
            blendIfUnderBlack > 0.005f || blendIfUnderWhite < 0.995f

    fun hasAnyActive(): Boolean =
        dropShadowEnabled || innerShadowEnabled || outerGlowEnabled || innerGlowEnabled ||
            colorOverlayEnabled || gradientOverlayEnabled || patternOverlayEnabled ||
            satinEnabled || strokeEnabled || bevelEmbossDeclared || hasBlendIfActive() ||
            extraDropShadows.isNotEmpty() || extraStrokes.isNotEmpty() || extraGradientOverlays.isNotEmpty()

    fun activeCount(): Int = listOf(
        dropShadowEnabled, innerShadowEnabled, outerGlowEnabled, innerGlowEnabled,
        colorOverlayEnabled, gradientOverlayEnabled, patternOverlayEnabled,
        satinEnabled, strokeEnabled, bevelEmbossDeclared, hasBlendIfActive()
    ).count { it } + extraDropShadows.size + extraStrokes.size + extraGradientOverlays.size

    fun activeTier(): CompatibilityTier = when {
        bevelEmbossDeclared || satinEnabled || patternOverlayEnabled -> CompatibilityTier.EMULATED
        innerShadowEnabled || innerGlowEnabled || outerGlowEnabled || gradientOverlayEnabled ||
            extraGradientOverlays.isNotEmpty() || hasBlendIfActive() -> CompatibilityTier.EMULATED
        else -> CompatibilityTier.NATIVE_GPU
    }

    fun summaryLabels(): List<String> = buildList {
        if (hasBlendIfActive()) add("Blend If")
        if (dropShadowEnabled) add(if (extraDropShadows.isNotEmpty()) "Drop Shadow ×${1 + extraDropShadows.size}" else "Drop Shadow")
        if (innerShadowEnabled) add("Inner Shadow")
        if (outerGlowEnabled) add("Outer Glow")
        if (innerGlowEnabled) add("Inner Glow")
        if (bevelEmbossDeclared) add("Bevel")
        if (satinEnabled) add("Satin")
        if (colorOverlayEnabled) add("Color Overlay")
        if (gradientOverlayEnabled) add(if (extraGradientOverlays.isNotEmpty()) "Gradient ×${1 + extraGradientOverlays.size}" else "Gradient")
        if (patternOverlayEnabled) add(if (patternOverlayName.isNotBlank()) "Pattern: $patternOverlayName" else "Pattern")
        if (strokeEnabled) add(if (extraStrokes.isNotEmpty()) "Stroke ×${1 + extraStrokes.size}" else "Stroke ${strokeWidthPx.toInt()}px")
    }

    fun activeEffectItems(): List<LayerEffectChild> = buildList {
        if (colorOverlayEnabled) add(LayerEffectChild("sofi", "Color Overlay", "${(colorOverlayOpacity * 100).toInt()}%", colorOverlayColor))
        if (gradientOverlayEnabled) add(LayerEffectChild("grfl", "Gradient Overlay", "${(gradientOverlayOpacity * 100).toInt()}%", gradientOverlayColorStops.firstOrNull()?.color ?: gradientOverlayColors.firstOrNull()))
        if (patternOverlayEnabled) add(LayerEffectChild("pat", "Pattern Overlay", patternOverlayKind.label, null))
        if (strokeEnabled) add(LayerEffectChild("frfx", "Stroke", "${strokeWidthPx.toInt()}px · ${strokePosition.label}", strokeColor))
        if (dropShadowEnabled) add(LayerEffectChild("drsh", "Drop Shadow", "${dropShadowDistancePx.toInt()}px · ${(dropShadowOpacity * 100).toInt()}%", dropShadowColor))
        if (innerShadowEnabled) add(LayerEffectChild("irsh", "Inner Shadow", "${innerShadowDistancePx.toInt()}px · ${(innerShadowOpacity * 100).toInt()}%", innerShadowColor))
        if (outerGlowEnabled) add(LayerEffectChild("orgl", "Outer Glow", "${outerGlowBlurPx.toInt()}px · ${(outerGlowOpacity * 100).toInt()}%", outerGlowColor))
        if (innerGlowEnabled) add(LayerEffectChild("irgl", "Inner Glow", "${innerGlowBlurPx.toInt()}px · ${(innerGlowOpacity * 100).toInt()}%", innerGlowColor))
        if (bevelEmbossDeclared) add(LayerEffectChild("ebbl", "Bevel & Emboss", "${bevelStyle.label} · ${(bevelDepth * 100).toInt()}%", bevelHighlightColor))
        if (satinEnabled) add(LayerEffectChild("satin", "Satin", "${(satinOpacity * 100).toInt()}%", satinColor))
        if (hasBlendIfActive()) add(LayerEffectChild("blend", "Blend If", "Aktif", null))
    }

    fun effectiveDropShadowAngle(): Float = if (dropShadowUseGlobalLight) globalLightAngleDeg else dropShadowAngleDeg
    fun effectiveInnerShadowAngle(): Float = if (innerShadowUseGlobalLight) globalLightAngleDeg else innerShadowAngleDeg
    fun effectiveBevelAngle(): Float = if (bevelUseGlobalLight) globalLightAngleDeg else bevelAngleDeg
}

data class LayerEffectChild(
    val key: String,
    val label: String,
    val detail: String,
    val colorArgb: Int? = null
)

data class ExtraDropShadow(
    val color: Int = 0xFF000000.toInt(),
    val opacity: Float = 0.5f,
    val blend: BlendMode = BlendMode.MULTIPLY,
    val angleDeg: Float = 135f,
    val distancePx: Float = 8f,
    val spread: Float = 0f,
    val blurPx: Float = 12f
)

data class ExtraStroke(
    val color: Int = 0xFFFFFFFF.toInt(),
    val widthPx: Float = 2f,
    val opacity: Float = 1f,
    val position: StrokePosition = StrokePosition.OUTSIDE,
    val blend: BlendMode = BlendMode.NORMAL,
    val fillType: StrokeFillType = StrokeFillType.COLOR,
    val gradientColors: IntArray = intArrayOf(0xFFFFFFFF.toInt(), 0xFFD99B26.toInt()),
    val gradientStops: List<GradientColorStop> = emptyList(),
    val gradientAngleDeg: Float = 90f,
    val gradientReverse: Boolean = false
)

data class ExtraGradientOverlay(
    val colors: IntArray = intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt()),
    val colorStops: List<GradientColorStop> = emptyList(),
    val style: GradientOverlayStyle = GradientOverlayStyle.LINEAR,
    val opacity: Float = 1f,
    val angleDeg: Float = 90f,
    val scale: Float = 1f,
    val reverse: Boolean = false,
    val blend: BlendMode = BlendMode.NORMAL
)

data class ImportedLayerStyle(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val sourceFile: String,
    val spec: LayerStyleSpec,
    val category: LibrarySourceCategory = LibrarySourceCategory.IMPORTED,
    val favorite: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastUsedAtMs: Long = 0L,
    val warnings: List<String> = emptyList()
)

data class LayerMask(
    val enabled: Boolean = true,
    val inverted: Boolean = false,
    val featherPx: Float = 0f,
    val bitmap: Bitmap? = null
)

enum class TextAlignMode(val label: String) {
    LEFT("Rata Kiri"),
    CENTER("Rata Tengah"),
    RIGHT("Rata Kanan");

    fun next(): TextAlignMode = when (this) {
        LEFT -> CENTER
        CENTER -> RIGHT
        RIGHT -> LEFT
    }
}

enum class TextOrientation(val label: String) {
    HORIZONTAL("Horisontal"),
    VERTICAL("Vertikal");

    fun toggle(): TextOrientation = when (this) {
        HORIZONTAL -> VERTICAL
        VERTICAL -> HORIZONTAL
    }
}

enum class TextFontOption(val label: String) {
    SANS("Sans"),
    SANS_BOLD("Tebal"),
    SERIF("Serif"),
    MONO("Mono"),
    COMIC("Komik")
}

enum class TextWarpStyle(val label: String) {
    NONE("Tanpa"),
    ARC("Busur"),
    ARC_LOWER("Busur Bawah"),
    ARC_UPPER("Busur Atas"),
    ARCH("Melengkung"),
    WAVE("Gelombang"),
    FLAG("Bendera"),
    BULGE("Membesar"),
    FISH_EYE("Mata Ikan"),
    RISE("Naik"),
    SHELL_UPPER("Kerucut")
}

enum class TextPanelTab(val label: String) {
    TEXT("Teks"),
    FULL_TEXT("Teks Lengkap"),
    QUEUE("Text Queue"),
    SCRIPT("Script"),
    PREFIX("Prefix"),
    TEXT_STYLES("Text Styles"),
    SIZE("Ukuran"),
    STYLE("Gaya"),
    WARP("Warp"),
    BACKGROUND("Latar Belakang"),
    SPACING("Jarak Spasi"),
    ORDER("Urut"),
    SETTINGS("Pengaturan")
}

data class TextBoxState(
    val id: String = UUID.randomUUID().toString(),
    val editingLayerId: String? = null,
    val text: String = "",
    val centerNormX: Float = 0.5f,
    val centerNormY: Float = 0.42f,
    val boxWidthNorm: Float = 0.46f,
    val boxHeightNorm: Float = 0f, // 0 = auto fit wrapped text height
    val rotationDeg: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val lockAspectRatio: Boolean = true,
    val opacity: Float = 1f,
    val visible: Boolean = true,
    val fontOption: TextFontOption = TextFontOption.SANS_BOLD,
    val customFontId: String? = null,
    val customFontName: String? = null,
    val fontWeight: Int = 700, // 400 normal, 500 medium, 600 semibold, 700 bold, 900 black
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val allCaps: Boolean = false,
    val align: TextAlignMode = TextAlignMode.CENTER,
    val orientation: TextOrientation = TextOrientation.HORIZONTAL,
    val fontSizePx: Float = 64f,
    val textColor: Int = 0xFF111214.toInt(),
    val strokeWidthPx: Float = 0f,
    val strokeColor: Int = 0xFFFFFFFF.toInt(),
    val shadowEnabled: Boolean = false,
    val shadowColor: Int = 0x99000000.toInt(),
    val shadowBlurPx: Float = 8f,
    val shadowOffsetX: Float = 4f,
    val shadowOffsetY: Float = 5f,
    val bgEnabled: Boolean = false,
    val bgColor: Int = 0xFFFFFFFF.toInt(),
    val bgAlpha: Float = 0.96f,
    val bgCornerRadiusPx: Float = 26f,
    val bgPaddingPx: Float = 24f,
    val bgBorderWidthPx: Float = 0f,
    val bgBorderColor: Int = 0xFF111214.toInt(),
    val letterSpacing: Float = 0f,
    val lineHeightMul: Float = 1.15f,
    val paragraphSpacingPx: Float = 0f,
    val warpStyle: TextWarpStyle = TextWarpStyle.NONE,
    val warpBend: Float = 0.45f,              // -1f..1f
    val warpHorizontalDistort: Float = 0f,    // -1f..1f
    val warpVerticalDistort: Float = 0f,      // -1f..1f
    val activeTab: TextPanelTab = TextPanelTab.TEXT,
    // Advanced TypeR-compatible typography & inline conditional formatting
    val kerning: Float = 0f,
    val baselineShiftPx: Float = 0f,
    val antiAlias: Boolean = true,
    val ligatures: Boolean = true,
    val styledSpans: List<com.example.engine.text.TextConditionalSpan> = emptyList(),
    val sourceQueueLineIndex: Int? = null,
    val detectedPrefixLabel: String? = null
) {
    fun buildTransformMatrix(docRectLeft: Float, docRectTop: Float, docRectW: Float, docRectH: Float): TextTransformMatrix =
        TextTransformMatrix(
            centerX = docRectLeft + centerNormX * docRectW,
            centerY = docRectTop + centerNormY * docRectH,
            rotationDeg = rotationDeg,
            scaleX = scaleX,
            scaleY = scaleY
        )

    fun layerDisplayName(fallback: String = "Teks"): String {
        val line = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        return if (line.isBlank()) fallback else line.take(24)
    }
}

data class LayerNode(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val kind: LayerKind,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val opacity: Float = 1f,
    val fill: Float = 1f,
    val blendMode: BlendMode = BlendMode.NORMAL,
    val clippedToBelow: Boolean = false,
    val alphaLock: Boolean = false,
    val offsetX: Int = 0,
    val offsetY: Int = 0,
    val solidColor: Int = 0xFF1C1E22.toInt(),
    val gradientColors: IntArray = intArrayOf(0xFF16191E.toInt(), 0xFFD99B26.toInt()),
    val gradientAngleDeg: Float = 135f,
    val bitmap: Bitmap? = null,
    val mask: LayerMask? = null,
    val adjustment: AdjustmentParams? = null,
    val style: LayerStyleSpec = LayerStyleSpec(),
    val textState: TextBoxState? = null,
    val fallbackNote: String? = null,
    val parentId: String? = null,
    val expanded: Boolean = true,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotationDeg: Float = 0f,
    val appliedStyleId: String? = null,
    val appliedStyleName: String? = null,
    val stylesExpanded: Boolean = true,
    val effectsVisible: Boolean = true
) {
    fun effectiveTier(): CompatibilityTier = when {
        kind == LayerKind.TYPE_LAYER && textState != null -> CompatibilityTier.NATIVE_GPU
        kind.tier == CompatibilityTier.FALLBACK || fallbackNote != null -> CompatibilityTier.FALLBACK
        blendMode.tier == CompatibilityTier.FALLBACK -> CompatibilityTier.FALLBACK
        style.activeTier() == CompatibilityTier.FALLBACK -> CompatibilityTier.FALLBACK
        kind.tier == CompatibilityTier.EMULATED || blendMode.tier == CompatibilityTier.EMULATED || style.activeTier() == CompatibilityTier.EMULATED -> CompatibilityTier.EMULATED
        else -> CompatibilityTier.NATIVE_GPU
    }
}

data class Lut3D(
    val id: String,
    val name: String,
    val size: Int,
    val domainMin: FloatArray = floatArrayOf(0f, 0f, 0f),
    val domainMax: FloatArray = floatArrayOf(1f, 1f, 1f),
    val data: FloatArray, // RGB triplets of size^3 * 3
    val source: String = "Built-in"
) {
    fun sample(r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
        val maxIdx = (size - 1).coerceAtLeast(1)
        val nr = ((r - domainMin[0]) / (domainMax[0] - domainMin[0]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f) * maxIdx
        val ng = ((g - domainMin[1]) / (domainMax[1] - domainMin[1]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f) * maxIdx
        val nb = ((b - domainMin[2]) / (domainMax[2] - domainMin[2]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f) * maxIdx

        val r0 = nr.toInt().coerceIn(0, maxIdx)
        val g0 = ng.toInt().coerceIn(0, maxIdx)
        val b0 = nb.toInt().coerceIn(0, maxIdx)
        val r1 = (r0 + 1).coerceAtMost(maxIdx)
        val g1 = (g0 + 1).coerceAtMost(maxIdx)
        val b1 = (b0 + 1).coerceAtMost(maxIdx)
        val fr = nr - r0
        val fg = ng - g0
        val fb = nb - b0

        fun fetch(ri: Int, gi: Int, bi: Int, ch: Int): Float {
            val idx = ((bi * size + gi) * size + ri) * 3 + ch
            return if (idx in data.indices) data[idx] else 0f
        }

        fun trilinear(ch: Int): Float {
            val c000 = fetch(r0, g0, b0, ch)
            val c100 = fetch(r1, g0, b0, ch)
            val c010 = fetch(r0, g1, b0, ch)
            val c110 = fetch(r1, g1, b0, ch)
            val c001 = fetch(r0, g0, b1, ch)
            val c101 = fetch(r1, g0, b1, ch)
            val c011 = fetch(r0, g1, b1, ch)
            val c111 = fetch(r1, g1, b1, ch)

            val c00 = c000 + (c100 - c000) * fr
            val c10 = c010 + (c110 - c010) * fr
            val c01 = c001 + (c101 - c001) * fr
            val c11 = c011 + (c111 - c011) * fr
            val c0 = c00 + (c01 - c00) * fb
            val c1 = c10 + (c11 - c10) * fb
            return (c0 + (c1 - c0) * fg).coerceIn(0f, 1f)
        }

        return Triple(trilinear(0), trilinear(1), trilinear(2))
    }
}

enum class BrushStyleKind {
    SMOOTH_PEN,
    TAPER_PEN,
    BLEED_PEN,
    MAPPING_PEN,
    CALLIGRAPHY,
    FLAT_BRUSH,
    IMPASTO_BRISTLE,
    AIRBRUSH,
    AIRBRUSH_PARTICLE,
    PENCIL_GRAIN,
    CHARCOAL,
    WATERCOLOR_WET,
    MARKER,
    PARALLEL_PEN,
    SPLATTER,
    SOFT_GLOW
}

data class BrushTipPreset(
    val id: String,
    val name: String,
    val diameterPx: Float,
    val hardness: Float,
    val spacing: Float,
    val opacity: Float,
    val scatter: Float = 0f,
    val tier: CompatibilityTier = CompatibilityTier.NATIVE_GPU,
    val source: String = "Studio",
    val category: String = "Kustom",
    val styleKind: BrushStyleKind = BrushStyleKind.SMOOTH_PEN,
    val aspectRatio: Float = 1f,
    val nibAngleDeg: Float = 38f,
    val taperAmount: Float = 0f,
    val grainStrength: Float = 0f,
    val bleedAmount: Float = 0f,
    val isBuiltIn: Boolean = true
)

data class GradientPreset(
    val id: String,
    val name: String,
    val colors: IntArray,
    val stops: FloatArray,
    val angleDeg: Float = 135f,
    val tier: CompatibilityTier = CompatibilityTier.NATIVE_GPU,
    val source: String = "Studio"
)

data class PatternPreset(
    val id: String,
    val name: String,
    val width: Int,
    val height: Int,
    val previewColorA: Int,
    val previewColorB: Int,
    val kind: String = "Grain",
    val tier: CompatibilityTier = CompatibilityTier.EMULATED,
    val source: String = "Studio"
)

enum class ActionStepStatus(val badge: String) {
    IDLE("Ready"),
    EXECUTED("Done"),
    EMULATED("Done"),
    SKIPPED_FALLBACK("Skipped"),
    ERROR("Error")
}

sealed interface ActionOp {
    data class AddExposure(val ev: Float) : ActionOp
    data class AddContrast(val delta: Float) : ActionOp
    data class AddHighlightsShadows(val highlights: Float, val shadows: Float) : ActionOp
    data class SetSaturation(val sat: Float) : ActionOp
    data class SetVibrance(val vibrance: Float) : ActionOp
    data class SetTemperature(val temp: Float, val tint: Float = 0f) : ActionOp
    data class ApplySCurve(val strength: Float) : ActionOp
    data class ApplyCurves(
        val rgb: List<CurvePoint>? = null,
        val red: List<CurvePoint>? = null,
        val green: List<CurvePoint>? = null,
        val blue: List<CurvePoint>? = null
    ) : ActionOp
    data class AddGrain(val amount: Float) : ActionOp
    data class AddVignette(val amount: Float) : ActionOp
    data class ApplyLut(val lutId: String, val intensity: Float) : ActionOp
    data class ApplyBlackAndWhite(val enabled: Boolean = true) : ActionOp
    data class SetInvert(val enabled: Boolean = true) : ActionOp
    data class ApplyLayerStyle(val styleName: String, val spec: LayerStyleSpec) : ActionOp
    data class SetTopBlendMode(val mode: BlendMode, val opacity: Float) : ActionOp
    data class SetLayerOpacity(val opacity: Float) : ActionOp
    data class AddSolidColorLayer(val color: Int, val opacity: Float = 0.35f, val mode: BlendMode = BlendMode.NORMAL) : ActionOp
    data class AddBlankLayer(val name: String = "ATN Layer") : ActionOp
    data class DuplicateLayer(val suffix: String = "Copy") : ActionOp
    data class FlipLayer(val horizontal: Boolean) : ActionOp
    data object MergeDown : ActionOp
    // Extended Photoshop-grade recorded & playable operations
    data class RenameLayer(val newName: String) : ActionOp
    data class DeleteLayer(val layerName: String? = null) : ActionOp
    data class MoveLayerOrder(val delta: Int) : ActionOp
    data class TransformLayer(
        val offsetX: Int = 0,
        val offsetY: Int = 0,
        val scaleX: Float = 1f,
        val scaleY: Float = 1f,
        val rotationDeg: Float = 0f
    ) : ActionOp
    data class ResizeDocument(val width: Int, val height: Int, val isCanvasResize: Boolean = false) : ActionOp
    data class CropNormalized(val left: Float, val top: Float, val right: Float, val bottom: Float) : ActionOp
    data class RotateDocument(val angleDeg: Float) : ActionOp
    data class GaussianBlur(val radiusPx: Float) : ActionOp
    data class Sharpen(val amount: Float) : ActionOp
    data class LevelsAdjust(val gamma: Float = 1f, val blackPoint: Float = 0f, val whitePoint: Float = 1f) : ActionOp
    data class ColorBalanceAdjust(val cyanRed: Float = 0f, val magentaGreen: Float = 0f, val yellowBlue: Float = 0f) : ActionOp
    data class HueSaturationAdjust(val hueDeg: Float = 0f, val saturation: Float = 0f, val lightness: Float = 0f) : ActionOp
    data class FillColor(val color: Int, val opacity: Float = 1f) : ActionOp
    data class SelectOp(val shape: SelectionShape = SelectionShape.ALL, val clear: Boolean = false) : ActionOp
    data class AddTextOp(val text: String, val fontSizePx: Float = 64f, val color: Int = 0xFF111214.toInt()) : ActionOp
    // Comic/webtoon cleaning & automation ops (full SiiKomik.atn compatibility)
    data class ColorRangeSelect(val tone: String = "Hghl", val limit: Int = 200, val fuzziness: Int = 20) : ActionOp
    data class ModifySelection(val deltaPx: Float) : ActionOp // + = expand, - = contract
    data object InvertSelection : ActionOp
    data class MagicWandSelect(val xPx: Float = 0f, val yPx: Float = 0f, val tolerance: Int = 16) : ActionOp
    data object DeleteSelectionOrLayer : ActionOp
    data class ContentAwareFill(val sampleAllLayers: Boolean = false) : ActionOp
    data class CanvasSizeAdjust(
        val deltaWidthPx: Int = 0,
        val deltaHeightPx: Int = 0,
        val relative: Boolean = true,
        val extensionColor: Int = 0x00000000
    ) : ActionOp
    data class SelectLayerByName(val layerName: String, val addToSelection: Boolean = false) : ActionOp
    data object LayerViaCopy : ActionOp
    data class AlignLayer(val alignment: String = "AdCH") : ActionOp // AdLf, AdRg, AdCH, AdTp, AdBt, AdCV
    data class UnsupportedAdobeStep(val eventId: String, val reason: String) : ActionOp
}

data class ActionStep(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val eventId: String,
    val tier: CompatibilityTier,
    val op: ActionOp,
    val enabled: Boolean = true,
    val status: ActionStepStatus = ActionStepStatus.IDLE,
    val lastDurationMs: Long = 0L,
    val paramsSummary: String = "",
    val withDialog: Boolean = false,
    val targetLayerName: String? = null,
    val lastError: String? = null
)

data class ActionSet(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val source: String = "Built-in .atn IR",
    val steps: List<ActionStep>,
    val category: LibrarySourceCategory = LibrarySourceCategory.BUILT_IN,
    val expanded: Boolean = true,
    val favorite: Boolean = false,
    val folderName: String = "Default Set",
    val createdAtMs: Long = System.currentTimeMillis()
)

data class KromaDocument(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val width: Int,
    val height: Int,
    val colorDepthBits: Int = 8,
    val colorModeLabel: String = "RGB",
    val sourceFormat: String = "PSD/v1",
    val layers: List<LayerNode>, // index 0 = bottom layer, last = top layer
    val referenceComposite: Bitmap? = null, // merged PSD preview or original before-state for pixel-diff
    val fallbackNotices: List<FallbackNotice> = emptyList(),
    val rawMetadataHex: String = ""
)

data class PixelDiffMetrics(
    val psnrDb: Double,
    val rmse: Double,
    val meanDeltaE: Double,
    val maxChannelDelta: Int,
    val matchPercent: Double,
    val diffBitmap: Bitmap,
    val referenceLabel: String
)

enum class CanvasTool(val label: String) {
    PAN("Transformasi"),
    HAND("Geser"),
    ZOOM("Zoom"),
    RECT_SELECT("Kotak"),
    ELLIPSE_SELECT("Elips"),
    MAGIC_SELECT("Tongkat"),
    LASSO("Laso"),
    FX_FILTER("Filter & FX"),
    BRUSH("Kuas"),
    ERASER("Hapus"),
    REMOVE("Hapus Objek"),
    CLONE("Clone"),
    DODGE("Dodge"),
    BURN("Burn"),
    SPONGE("Sponge"),
    SMUDGE("Noda"),
    FILL("Ember Cat"),
    LASSO_FILL("Lasso Isi"),
    SHAPE("Bentuk"),
    VECTOR("Vektor"),
    TEXT("Teks"),
    LOUPE("Pipet"),
    CROP("Potong"),
    ACTIONS("Actions")
}

enum class ShapeDrawMode(val label: String) {
    RECT("Kotak"),
    ELLIPSE("Elips"),
    LINE("Garis")
}

enum class ActiveInspector {
    NONE,
    ADJUST,
    FILTER,
    STYLE,
    ACTION
}

enum class DrawerTab(val label: String) {
    ASSETS("Library"),
    ADJUST("Adjust"),
    FILTERS("Filter"),
    STYLES("Effects"),
    ACTIONS("Actions"),
    LAYERS("Layers")
}

enum class CanvasBackdropMode(val label: String) {
    WHITE("Putih"),
    LIGHT_CHECK("Cek Terang"),
    DARK_CHECK("Cek Gelap"),
    TRANSPARENT("Transparan")
}

data class LoupeState(
    val active: Boolean = false,
    val screenX: Float = 0f,
    val screenY: Float = 0f,
    val docX: Int = 0,
    val docY: Int = 0,
    val sampledColor: Int = Color.BLACK,
    val hex: String = "#000000"
)

data class CanvasAppearanceSettings(
    val workspaceColor: Int = 0xFF14161A.toInt(),
    val showBorder: Boolean = true,
    val showShadow: Boolean = false,
    val showRuler: Boolean = false,
    val showGrid: Boolean = false,
    val gridSizePx: Int = 64,
    val snapToGrid: Boolean = false,
    val showCenterGuide: Boolean = true,
    val horizontalGuidesNorm: List<Float> = emptyList(),
    val verticalGuidesNorm: List<Float> = emptyList()
)

enum class ZoomAction {
    FIT_SCREEN,
    FIT_WIDTH,
    FIT_HEIGHT,
    ACTUAL_100,
    ZOOM_IN,
    ZOOM_OUT,
    RESET,
    CENTER,
    CUSTOM
}

data class ZoomCommandEvent(
    val id: Long = System.nanoTime(),
    val action: ZoomAction,
    val customPercent: Float = 100f
)

data class HistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class SelectionShape {
    RECT,
    ELLIPSE,
    LASSO,
    ALL
}

data class CanvasSelection(
    val shape: SelectionShape,
    val leftNorm: Float = 0f,
    val topNorm: Float = 0f,
    val rightNorm: Float = 1f,
    val bottomNorm: Float = 1f,
    val polygonNorm: List<Pair<Float, Float>> = emptyList(),
    val inverted: Boolean = false,
    val featherPx: Float = 0f,
    val expandPx: Float = 0f
) {
    fun normalizedRect(): android.graphics.RectF = android.graphics.RectF(
        minOf(leftNorm, rightNorm).coerceIn(0f, 1f),
        minOf(topNorm, bottomNorm).coerceIn(0f, 1f),
        maxOf(leftNorm, rightNorm).coerceIn(0f, 1f),
        maxOf(topNorm, bottomNorm).coerceIn(0f, 1f)
    )
}

