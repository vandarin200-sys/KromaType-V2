package com.example.engine.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.example.R
import com.example.engine.model.ActionOp
import com.example.engine.model.ActionSet
import com.example.engine.model.ActionStep
import com.example.engine.model.AdjustmentParams
import com.example.engine.model.BlendMode
import com.example.engine.model.BrushStyleKind
import com.example.engine.model.BrushTipPreset
import com.example.engine.model.CompatibilityTier
import com.example.engine.model.CurvePoint
import com.example.engine.model.FallbackNotice
import com.example.engine.model.GradientPreset
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerMask
import com.example.engine.model.LayerNode
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.Lut3D
import com.example.engine.model.PatternPreset
import kotlin.math.pow

/**
 * Generates authentic darkroom sample plates (using bundled photography),
 * procedural 3D LUTs (Portra Warm, Bleach Bypass, Tungsten Teal),
 * reverse-engineered .atn action sets, and studio asset vault defaults.
 */
object StudioPresets {

    fun loadSampleDocument(context: Context, plate: SamplePlate): KromaDocument {
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val baseRes = when (plate) {
            SamplePlate.PORTRAIT -> R.drawable.img_plate_portrait
            SamplePlate.ARCHITECTURE -> R.drawable.img_plate_arch
        }
        val baseBmp = decodeBounded(context, baseRes, 960, opts)
        val leakBmp = decodeBounded(context, R.drawable.img_plate_texture, 960, opts)

        // Generate a soft circular vignette mask on the top adjustment layer to demonstrate real masks
        val maskBmp = createSoftRadialMask(baseBmp.width, baseBmp.height)

        return when (plate) {
            SamplePlate.PORTRAIT -> KromaDocument(
                name = "Atelier Portrait.psd",
                width = baseBmp.width,
                height = baseBmp.height,
                colorDepthBits = 8,
                colorModeLabel = "RGB",
                sourceFormat = "PSD",
                referenceComposite = baseBmp.copy(Bitmap.Config.ARGB_8888, false),
                layers = listOf(
                    LayerNode(
                        id = "layer_base",
                        name = "Portrait Photo",
                        kind = LayerKind.RASTER,
                        bitmap = baseBmp,
                        blendMode = BlendMode.NORMAL,
                        opacity = 1f
                    ),
                    LayerNode(
                        id = "layer_leak",
                        name = "Warm Light Leak",
                        kind = LayerKind.RASTER,
                        bitmap = leakBmp,
                        blendMode = BlendMode.SCREEN,
                        opacity = 0.48f
                    ),
                    LayerNode(
                        id = "layer_grade",
                        name = "Color & Tone",
                        kind = LayerKind.ADJUSTMENT,
                        blendMode = BlendMode.NORMAL,
                        opacity = 0.9f,
                        adjustment = AdjustmentParams(
                            exposure = 0.08f,
                            contrast = 0.14f,
                            highlights = -0.10f,
                            shadows = 0.12f,
                            temperature = 0.08f,
                            grain = 0.16f,
                            vignette = 0.28f,
                            rgbCurve = listOf(
                                CurvePoint(0f, 0.02f),
                                CurvePoint(0.25f, 0.22f),
                                CurvePoint(0.5f, 0.51f),
                                CurvePoint(0.75f, 0.78f),
                                CurvePoint(1f, 0.98f)
                            )
                        ),
                        mask = LayerMask(enabled = true, bitmap = maskBmp)
                    )
                ),
                fallbackNotices = emptyList(),
                rawMetadataHex = ""
            )

            SamplePlate.ARCHITECTURE -> KromaDocument(
                name = "Twilight Architecture.psd",
                width = baseBmp.width,
                height = baseBmp.height,
                colorDepthBits = 8,
                colorModeLabel = "RGB",
                sourceFormat = "PSD",
                referenceComposite = baseBmp.copy(Bitmap.Config.ARGB_8888, false),
                layers = listOf(
                    LayerNode(
                        id = "layer_arch_base",
                        name = "Architecture Photo",
                        kind = LayerKind.RASTER,
                        bitmap = baseBmp,
                        blendMode = BlendMode.NORMAL,
                        opacity = 1f
                    ),
                    LayerNode(
                        id = "layer_arch_tint",
                        name = "Cool Twilight Tint",
                        kind = LayerKind.SOLID_COLOR,
                        solidColor = Color.rgb(42, 58, 76),
                        blendMode = BlendMode.SOFT_LIGHT,
                        opacity = 0.30f
                    ),
                    LayerNode(
                        id = "layer_arch_grade",
                        name = "Contrast & Mood",
                        kind = LayerKind.ADJUSTMENT,
                        blendMode = BlendMode.NORMAL,
                        opacity = 1f,
                        adjustment = AdjustmentParams(
                            exposure = -0.05f,
                            contrast = 0.22f,
                            shadows = 0.16f,
                            highlights = -0.14f,
                            lutId = "lut_bleach_bypass",
                            lutIntensity = 0.42f,
                            vignette = 0.22f
                        )
                    )
                ),
                fallbackNotices = emptyList(),
                rawMetadataHex = ""
            )
        }
    }

    private fun decodeBounded(context: Context, resId: Int, maxDim: Int, opts: BitmapFactory.Options): Bitmap {
        val raw = BitmapFactory.decodeResource(context.resources, resId, opts)
        val scale = maxDim.toFloat() / maxOf(raw.width, raw.height).toFloat()
        if (scale >= 0.99f) return raw
        val w = (raw.width * scale).toInt().coerceAtLeast(1)
        val h = (raw.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(raw, w, h, true).also {
            if (it !== raw) raw.recycle()
        }
    }

    private fun createSoftRadialMask(w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val px = IntArray(w * h)
        val cx = w * 0.5f
        val cy = h * 0.48f
        val maxR = kotlin.math.sqrt(cx * cx + cy * cy)
        for (y in 0 until h) {
            val dy = y - cy
            for (x in 0 until w) {
                val dx = x - cx
                val d = (kotlin.math.sqrt(dx * dx + dy * dy) / maxR).coerceIn(0f, 1f)
                val v = (255 * (1f - d * 0.25f)).toInt().coerceIn(0, 255)
                px[y * w + x] = Color.argb(255, v, v, v)
            }
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h)
        return bmp
    }

    fun builtInLuts(): List<Lut3D> = listOf(
        generateProceduralLut("lut_kodak_brass", "Warm Brass 400", 9) { r, g, b ->
            Triple(
                (r.pow(0.94f) * 1.04f + 0.015f).coerceIn(0f, 1f),
                (g.pow(0.98f) * 0.99f + 0.008f).coerceIn(0f, 1f),
                (b.pow(1.06f) * 0.92f + 0.02f).coerceIn(0f, 1f)
            )
        },
        generateProceduralLut("lut_bleach_bypass", "Bleach Bypass", 9) { r, g, b ->
            val lum = 0.299f * r + 0.587f * g + 0.114f * b
            val c = (lum * lum * (3f - 2f * lum)).coerceIn(0f, 1f)
            Triple(
                (r * 0.45f + c * 0.55f).coerceIn(0f, 1f),
                (g * 0.45f + c * 0.55f).coerceIn(0f, 1f),
                (b * 0.42f + c * 0.58f).coerceIn(0f, 1f)
            )
        },
        generateProceduralLut("lut_tungsten_slate", "Tungsten Slate", 9) { r, g, b ->
            val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val hi = lum.coerceIn(0f, 1f)
            Triple(
                (r * 0.92f + hi * 0.10f).coerceIn(0f, 1f),
                (g * 0.96f + hi * 0.02f).coerceIn(0f, 1f),
                (b * 0.94f + (1f - hi) * 0.09f).coerceIn(0f, 1f)
            )
        }
    )

    private fun generateProceduralLut(
        id: String,
        name: String,
        size: Int,
        map: (Float, Float, Float) -> Triple<Float, Float, Float>
    ): Lut3D {
        val data = FloatArray(size * size * size * 3)
        var ptr = 0
        val denom = (size - 1).toFloat()
        for (bi in 0 until size) {
            val b = bi / denom
            for (gi in 0 until size) {
                val g = gi / denom
                for (ri in 0 until size) {
                    val r = ri / denom
                    val (or, og, ob) = map(r, g, b)
                    data[ptr++] = or
                    data[ptr++] = og
                    data[ptr++] = ob
                }
            }
        }
        return Lut3D(id = id, name = name, size = size, data = data, source = "Built-in 3D")
    }

    fun builtInActionSets(): List<ActionSet> = listOf(
        ActionSet(
            id = "set_darkroom_print",
            name = "Warm Film Finish",
            source = "Built-in",
            steps = listOf(
                ActionStep(
                    name = "Soft S-Curve",
                    eventId = "Crvs",
                    tier = CompatibilityTier.NATIVE_GPU,
                    op = ActionOp.ApplySCurve(0.18f),
                    paramsSummary = "Balanced contrast curve"
                ),
                ActionStep(
                    name = "Warm Film Look",
                    eventId = "ClrL",
                    tier = CompatibilityTier.NATIVE_GPU,
                    op = ActionOp.ApplyLut("lut_kodak_brass", 0.55f),
                    paramsSummary = "Intensity 55%"
                ),
                ActionStep(
                    name = "Subtle Film Grain",
                    eventId = "AdNs",
                    tier = CompatibilityTier.EMULATED,
                    op = ActionOp.AddGrain(0.24f),
                    paramsSummary = "Grain +24%"
                ),
                ActionStep(
                    name = "Soft Vignette",
                    eventId = "LnsC",
                    tier = CompatibilityTier.NATIVE_GPU,
                    op = ActionOp.AddVignette(0.26f),
                    paramsSummary = "Edge darkening +26%"
                ),
                ActionStep(
                    name = "Cloud Skin Smooth",
                    eventId = "NrFl",
                    tier = CompatibilityTier.FALLBACK,
                    op = ActionOp.UnsupportedAdobeStep(
                        eventId = "NrFl",
                        reason = "Not supported offline."
                    ),
                    paramsSummary = "Desktop only"
                )
            )
        ),
        ActionSet(
            id = "set_silver_gelatin",
            name = "Classic B&W",
            source = "Built-in",
            steps = listOf(
                ActionStep(
                    name = "Black & White",
                    eventId = "Dsat",
                    tier = CompatibilityTier.NATIVE_GPU,
                    op = ActionOp.ApplyBlackAndWhite(true),
                    paramsSummary = "Natural luminance"
                ),
                ActionStep(
                    name = "Rich Contrast",
                    eventId = "Lvls",
                    tier = CompatibilityTier.NATIVE_GPU,
                    op = ActionOp.AddContrast(0.28f),
                    paramsSummary = "Contrast +28%"
                ),
                ActionStep(
                    name = "Classic Grain",
                    eventId = "AdNs",
                    tier = CompatibilityTier.EMULATED,
                    op = ActionOp.AddGrain(0.38f),
                    paramsSummary = "Grain +38%"
                ),
                ActionStep(
                    name = "Thin Photo Border",
                    eventId = "setd",
                    tier = CompatibilityTier.NATIVE_GPU,
                    op = ActionOp.ApplyLayerStyle(
                        "Keyline",
                        LayerStyleSpec(strokeEnabled = true, strokeWidthPx = 4f, strokeOpacity = 0.85f)
                    ),
                    paramsSummary = "4px soft white frame"
                )
            )
        )
    )

    fun builtInBrushes(): List<BrushTipPreset> = listOf(
        // Biasa (9)
        BrushTipPreset("b_dip_soft", "Dip Pen (Halus)", 3f, 0.96f, 0.03f, 1.0f, category = "Biasa", styleKind = BrushStyleKind.TAPER_PEN, taperAmount = 0.85f),
        BrushTipPreset("b_dip_pen", "Dip Pen (Kasar)", 4f, 0.92f, 0.03f, 1.0f, category = "Biasa", styleKind = BrushStyleKind.TAPER_PEN, taperAmount = 0.72f, grainStrength = 0.2f),
        BrushTipPreset("b_dip_bleed", "Dip Pen (Berdarah)", 5f, 0.88f, 0.03f, 0.96f, category = "Biasa", styleKind = BrushStyleKind.BLEED_PEN, taperAmount = 0.75f, bleedAmount = 0.82f),
        BrushTipPreset("b_felt_soft", "Felt Tip Pen (Halus)", 8f, 0.86f, 0.04f, 0.95f, category = "Biasa", styleKind = BrushStyleKind.SMOOTH_PEN, taperAmount = 0.35f),
        BrushTipPreset("b_felt_marker", "Felt Tip Pen (Kasar)", 8f, 0.94f, 0.04f, 0.98f, category = "Biasa", styleKind = BrushStyleKind.TAPER_PEN, taperAmount = 0.55f),
        BrushTipPreset("b_pen_fade", "Pen (Fade)", 20f, 0.78f, 0.03f, 0.85f, category = "Biasa", styleKind = BrushStyleKind.TAPER_PEN, taperAmount = 0.95f),
        BrushTipPreset("b_digital_pen", "Digital Pen", 6f, 1.0f, 0.02f, 1.0f, category = "Biasa", styleKind = BrushStyleKind.SMOOTH_PEN),
        BrushTipPreset("b_hard", "Hard Precision", 16f, 0.98f, 0.03f, 1.0f, category = "Biasa", styleKind = BrushStyleKind.SMOOTH_PEN),
        BrushTipPreset("b_impasto_flat", "Kuas Impasto - Rata", 48f, 0.80f, 0.04f, 0.92f, category = "Biasa", styleKind = BrushStyleKind.FLAT_BRUSH, aspectRatio = 0.34f, nibAngleDeg = 22f),

        // Tinta (11)
        BrushTipPreset("b_gpen_hard", "G-Pen (Keras)", 6f, 0.98f, 0.02f, 1.0f, category = "Tinta", styleKind = BrushStyleKind.TAPER_PEN, taperAmount = 0.92f),
        BrushTipPreset("b_gpen_soft", "G-Pen (Halus)", 8f, 0.88f, 0.03f, 0.96f, category = "Tinta", styleKind = BrushStyleKind.TAPER_PEN, taperAmount = 0.82f),
        BrushTipPreset("b_maru_pen", "Maru Pen (Mapping)", 3f, 0.98f, 0.02f, 1.0f, category = "Tinta", styleKind = BrushStyleKind.MAPPING_PEN, taperAmount = 0.90f),
        BrushTipPreset("b_map_soft", "Pena Pemetaan (Luber)", 3f, 0.82f, 0.03f, 0.94f, category = "Tinta", styleKind = BrushStyleKind.BLEED_PEN, taperAmount = 0.82f, bleedAmount = 0.45f),
        BrushTipPreset("b_map_hard", "Pena Pemetaan (Halus)", 3f, 0.96f, 0.02f, 0.98f, category = "Tinta", styleKind = BrushStyleKind.MAPPING_PEN, taperAmount = 0.85f),
        BrushTipPreset("b_school_pen", "Pena Sekolah (Luber)", 3f, 0.90f, 0.03f, 0.96f, category = "Tinta", styleKind = BrushStyleKind.BLEED_PEN, taperAmount = 0.65f, bleedAmount = 0.38f),
        BrushTipPreset("b_dip_celup", "Pena Celup (Halus)", 3f, 0.94f, 0.02f, 0.98f, category = "Tinta", styleKind = BrushStyleKind.TAPER_PEN, taperAmount = 0.88f),
        BrushTipPreset("b_jp_pen", "Pena Jepang (Halus)", 3f, 0.95f, 0.02f, 1.0f, category = "Tinta", styleKind = BrushStyleKind.TAPER_PEN, taperAmount = 0.94f),
        BrushTipPreset("b_love_pen", "Pena Cinta", 4f, 0.92f, 0.03f, 0.98f, category = "Tinta", styleKind = BrushStyleKind.TAPER_PEN, taperAmount = 0.78f),
        BrushTipPreset("b_ink_pen", "Pena Tinta", 4f, 0.96f, 0.02f, 1.0f, category = "Tinta", styleKind = BrushStyleKind.SMOOTH_PEN, taperAmount = 0.62f),
        BrushTipPreset("b_fountain_bleed", "Pulpen Tinta Meleber", 5f, 0.82f, 0.03f, 0.94f, category = "Tinta", styleKind = BrushStyleKind.BLEED_PEN, bleedAmount = 0.92f),

        // Komik (4)
        BrushTipPreset("b_magnet_line", "Garis Magnet", 20f, 0.96f, 0.03f, 1.0f, category = "Komik", styleKind = BrushStyleKind.PARALLEL_PEN),
        BrushTipPreset("b_sliced_line", "Garis Teriris", 14f, 0.94f, 0.03f, 0.96f, category = "Komik", styleKind = BrushStyleKind.CALLIGRAPHY, aspectRatio = 0.22f, nibAngleDeg = 0f),
        BrushTipPreset("b_line_pen", "Pen Garis", 3f, 1.0f, 0.02f, 1.0f, category = "Komik", styleKind = BrushStyleKind.MAPPING_PEN, taperAmount = 0.3f),
        BrushTipPreset("b_glass_pen", "Pena Kaca", 3f, 0.95f, 0.02f, 0.90f, category = "Komik", styleKind = BrushStyleKind.BLEED_PEN, bleedAmount = 0.28f, taperAmount = 0.78f),

        // Sketsa & Pensil (7)
        BrushTipPreset("b_graphite_2b", "Pensil Grafit 2B", 6f, 0.64f, 0.04f, 0.82f, category = "Sketsa", styleKind = BrushStyleKind.PENCIL_GRAIN, grainStrength = 0.78f, taperAmount = 0.5f),
        BrushTipPreset("b_mech_pencil", "Pensil Mekanik 0.5", 3f, 0.82f, 0.03f, 0.88f, category = "Sketsa", styleKind = BrushStyleKind.PENCIL_GRAIN, grainStrength = 0.55f, taperAmount = 0.45f),
        BrushTipPreset("b_pencil_rough", "Pensil (Kasar)", 10f, 0.54f, 0.04f, 0.76f, category = "Sketsa", styleKind = BrushStyleKind.PENCIL_GRAIN, grainStrength = 0.95f, taperAmount = 0.6f),
        BrushTipPreset("b_sketch_soft", "Pensil Sketsa Lunak", 12f, 0.44f, 0.05f, 0.66f, category = "Sketsa", styleKind = BrushStyleKind.PENCIL_GRAIN, grainStrength = 0.70f, taperAmount = 0.65f),
        BrushTipPreset("b_color_pencil", "Pensil Warna", 11f, 0.58f, 0.04f, 0.78f, category = "Sketsa", styleKind = BrushStyleKind.PENCIL_GRAIN, grainStrength = 0.84f),
        BrushTipPreset("b_charcoal", "Arang / Charcoal", 34f, 0.36f, 0.05f, 0.78f, source = ".abr v6 IR", category = "Sketsa", styleKind = BrushStyleKind.CHARCOAL, grainStrength = 0.92f),
        BrushTipPreset("b_pastel", "Pastel Lembut", 28f, 0.30f, 0.05f, 0.72f, category = "Sketsa", styleKind = BrushStyleKind.CHARCOAL, grainStrength = 0.68f),

        // Airbrush (7)
        BrushTipPreset("b_air_norm", "Airbrush (Normal)", 64f, 0.16f, 0.04f, 0.72f, category = "Airbrush", styleKind = BrushStyleKind.AIRBRUSH),
        BrushTipPreset("b_soft", "Soft Air Mask", 48f, 0.18f, 0.04f, 0.76f, category = "Airbrush", styleKind = BrushStyleKind.AIRBRUSH),
        BrushTipPreset("b_air_trap20", "Airbrush (Trapesium 20%)", 70f, 0.24f, 0.04f, 0.56f, category = "Airbrush", styleKind = BrushStyleKind.AIRBRUSH),
        BrushTipPreset("b_air_trap", "Airbrush (Trapesium 40%)", 76f, 0.40f, 0.04f, 0.60f, category = "Airbrush", styleKind = BrushStyleKind.AIRBRUSH),
        BrushTipPreset("b_air_trap60", "Airbrush (Trapesium 60%)", 80f, 0.60f, 0.04f, 0.64f, category = "Airbrush", styleKind = BrushStyleKind.AIRBRUSH),
        BrushTipPreset("b_air_particle", "Airbrush (Partikel)", 54f, 0.28f, 0.08f, 0.76f, scatter = 0.38f, category = "Airbrush", styleKind = BrushStyleKind.AIRBRUSH_PARTICLE),
        BrushTipPreset("b_dodge", "Dodge Feather", 80f, 0.08f, 0.04f, 0.44f, category = "Airbrush", styleKind = BrushStyleKind.AIRBRUSH),

        // Cat Air & Lukis (6)
        BrushTipPreset("b_watercolor", "Cat Air (Asli)", 36f, 0.26f, 0.04f, 0.58f, category = "Cat Air", styleKind = BrushStyleKind.WATERCOLOR_WET, bleedAmount = 0.8f),
        BrushTipPreset("b_wc_opaque", "Cat Air (Opak)", 42f, 0.42f, 0.04f, 0.84f, category = "Cat Air", styleKind = BrushStyleKind.WATERCOLOR_WET, bleedAmount = 0.55f),
        BrushTipPreset("b_wc_bleed", "Cat Air (Pudar)", 46f, 0.18f, 0.04f, 0.48f, category = "Cat Air", styleKind = BrushStyleKind.WATERCOLOR_WET, bleedAmount = 0.96f),
        BrushTipPreset("b_oil_paint", "Cat Minyak (Oil)", 30f, 0.72f, 0.03f, 0.92f, category = "Cat Air", styleKind = BrushStyleKind.IMPASTO_BRISTLE),
        BrushTipPreset("b_gouache", "Gouache Tebal", 26f, 0.84f, 0.03f, 0.96f, category = "Cat Air", styleKind = BrushStyleKind.IMPASTO_BRISTLE),
        BrushTipPreset("b_flat_brush", "Kuas Datar (Flat)", 32f, 0.82f, 0.03f, 0.90f, category = "Cat Air", styleKind = BrushStyleKind.FLAT_BRUSH, aspectRatio = 0.30f, nibAngleDeg = 18f),

        // Spidol & Kaligrafi (4)
        BrushTipPreset("b_alcohol_marker", "Spidol Alkohol (Bulat)", 24f, 0.82f, 0.03f, 0.70f, category = "Spidol", styleKind = BrushStyleKind.MARKER),
        BrushTipPreset("b_marker_flat", "Spidol Alkohol (Pipih)", 28f, 0.86f, 0.03f, 0.74f, category = "Spidol", styleKind = BrushStyleKind.FLAT_BRUSH, aspectRatio = 0.28f, nibAngleDeg = 32f),
        BrushTipPreset("b_calligraphy", "Kaligrafi", 18f, 0.96f, 0.02f, 1.0f, category = "Spidol", styleKind = BrushStyleKind.CALLIGRAPHY, aspectRatio = 0.24f, nibAngleDeg = -36f),
        BrushTipPreset("b_highlighter", "Penanda (Stabilo)", 32f, 0.90f, 0.03f, 0.46f, category = "Spidol", styleKind = BrushStyleKind.MARKER),

        // Efek & Tekstur (4)
        BrushTipPreset("b_chalk", "Kapur (Chalk)", 24f, 0.46f, 0.05f, 0.82f, category = "Efek", styleKind = BrushStyleKind.CHARCOAL, grainStrength = 0.88f),
        BrushTipPreset("b_splatter", "Percikan (Splatter)", 26f, 0.88f, 0.14f, 0.92f, scatter = 0.55f, category = "Efek", styleKind = BrushStyleKind.SPLATTER),
        BrushTipPreset("b_dust", "Debu / Dust Cloud", 58f, 0.18f, 0.09f, 0.54f, scatter = 0.62f, category = "Efek", styleKind = BrushStyleKind.AIRBRUSH_PARTICLE),
        BrushTipPreset("b_glitter", "Kilau (Soft Glow)", 28f, 0.20f, 0.06f, 0.88f, category = "Efek", styleKind = BrushStyleKind.SOFT_GLOW)
    )

    fun builtInGradients(): List<GradientPreset> = listOf(
        GradientPreset(
            id = "g_obsidian_brass",
            name = "Obsidian → Brass",
            colors = intArrayOf(Color.rgb(16, 18, 22), Color.rgb(122, 92, 42), Color.rgb(217, 155, 38)),
            stops = floatArrayOf(0f, 0.55f, 1f)
        ),
        GradientPreset(
            id = "g_silver_slate",
            name = "Silver Halide Fade",
            colors = intArrayOf(Color.rgb(20, 24, 30), Color.rgb(92, 108, 122), Color.rgb(228, 228, 224)),
            stops = floatArrayOf(0f, 0.52f, 1f)
        ),
        GradientPreset(
            id = "g_amber_leak",
            name = "Safelight Amber",
            colors = intArrayOf(Color.rgb(18, 10, 10), Color.rgb(184, 84, 74), Color.rgb(232, 178, 92)),
            stops = floatArrayOf(0f, 0.48f, 1f)
        )
    )

    fun builtInPatterns(): List<PatternPreset> = listOf(
        PatternPreset("p_paper", "Cotton Rag 310g", 512, 512, Color.rgb(28, 28, 30), Color.rgb(66, 65, 62), "Fiber"),
        PatternPreset("p_halide", "35mm Silver Grain", 256, 256, Color.rgb(22, 22, 24), Color.rgb(104, 106, 110), "Noise"),
        PatternPreset("p_grid", "Technical Loupe Grid", 64, 64, Color.rgb(18, 20, 24), Color.rgb(68, 76, 86), "Vector")
    )
}

enum class SamplePlate(val label: String) {
    PORTRAIT("Portrait"),
    ARCHITECTURE("Arch")
}
