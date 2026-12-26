package com.example.engine.filter

import kotlin.math.roundToInt

enum class StudioFilterCategory(val label: String) {
    BLUR("Blur"),
    SHARPEN("Tajam"),
    STYLIZE("Efek"),
    COMIC("Komik")
}

data class FilterSliderSpec(
    val label: String,
    val format: (Float) -> String,
    val defaultValue: Float
)

enum class StudioFilterKind(
    val label: String,
    val subtitle: String,
    val category: StudioFilterCategory,
    val primary: FilterSliderSpec,
    val secondary: FilterSliderSpec? = null,
    val tertiary: FilterSliderSpec? = null
) {
    GAUSSIAN_BLUR(
        label = "Gaussian Blur",
        subtitle = "Haluskan merata",
        category = StudioFilterCategory.BLUR,
        primary = FilterSliderSpec(
            label = "Radius",
            format = { "${(1f + it * 39f).roundToInt()} px" },
            defaultValue = 0.25f
        )
    ),
    MOTION_BLUR(
        label = "Motion Blur",
        subtitle = "Efek gerak searah",
        category = StudioFilterCategory.BLUR,
        primary = FilterSliderSpec(
            label = "Jarak",
            format = { "${(2f + it * 58f).roundToInt()} px" },
            defaultValue = 0.30f
        ),
        secondary = FilterSliderSpec(
            label = "Sudut",
            format = { "${(it * 180f).roundToInt()}°" },
            defaultValue = 0f
        )
    ),
    ZOOM_BLUR(
        label = "Zoom Blur",
        subtitle = "Fokus radial ke tengah",
        category = StudioFilterCategory.BLUR,
        primary = FilterSliderSpec(
            label = "Kekuatan",
            format = { "${(5f + it * 95f).roundToInt()}%" },
            defaultValue = 0.35f
        )
    ),
    UNSHARP_MASK(
        label = "Unsharp Mask",
        subtitle = "Pertegas detail garis",
        category = StudioFilterCategory.SHARPEN,
        primary = FilterSliderSpec(
            label = "Kekuatan",
            format = { "${(10f + it * 240f).roundToInt()}%" },
            defaultValue = 0.45f
        ),
        secondary = FilterSliderSpec(
            label = "Radius",
            format = { "${(1f + it * 7f).roundToInt()} px" },
            defaultValue = 0.25f
        )
    ),
    EMBOSS(
        label = "Relief / Emboss",
        subtitle = "Tekstur timbul 3D",
        category = StudioFilterCategory.SHARPEN,
        primary = FilterSliderSpec(
            label = "Kedalaman",
            format = { "${(15f + it * 85f).roundToInt()}%" },
            defaultValue = 0.65f
        ),
        secondary = FilterSliderSpec(
            label = "Arah Cahaya",
            format = { "${(it * 360f).roundToInt()}°" },
            defaultValue = 0.125f
        )
    ),
    MOSAIC(
        label = "Pixelate / Mosaic",
        subtitle = "Sensor kotak piksel",
        category = StudioFilterCategory.STYLIZE,
        primary = FilterSliderSpec(
            label = "Ukuran Blok",
            format = { "${(2f + it * 46f).roundToInt()} px" },
            defaultValue = 0.22f
        )
    ),
    CHROMATIC_ABERRATION(
        label = "Chromatic Aberration",
        subtitle = "Pecah warna RGB",
        category = StudioFilterCategory.STYLIZE,
        primary = FilterSliderSpec(
            label = "Geser RGB",
            format = { "${(1f + it * 23f).roundToInt()} px" },
            defaultValue = 0.30f
        ),
        secondary = FilterSliderSpec(
            label = "Sudut",
            format = { "${(it * 180f).roundToInt()}°" },
            defaultValue = 0f
        )
    ),
    GLOW_BLOOM(
        label = "Glow / Bloom",
        subtitle = "Pendaran cahaya lembut",
        category = StudioFilterCategory.STYLIZE,
        primary = FilterSliderSpec(
            label = "Intensitas",
            format = { "${(10f + it * 90f).roundToInt()}%" },
            defaultValue = 0.55f
        ),
        secondary = FilterSliderSpec(
            label = "Radius",
            format = { "${(2f + it * 30f).roundToInt()} px" },
            defaultValue = 0.35f
        ),
        tertiary = FilterSliderSpec(
            label = "Ambang Terang",
            format = { "${(it * 100f).roundToInt()}%" },
            defaultValue = 0.55f
        )
    ),
    EXTRACT_LINEART(
        label = "Ekstrak Lineart",
        subtitle = "Ubah jadi garis tinta",
        category = StudioFilterCategory.COMIC,
        primary = FilterSliderSpec(
            label = "Ambang Garis",
            format = { "${(it * 100f).roundToInt()}%" },
            defaultValue = 0.52f
        ),
        secondary = FilterSliderSpec(
            label = "Ketebalan",
            format = { "${(it * 100f).roundToInt()}%" },
            defaultValue = 0.48f
        ),
        tertiary = FilterSliderSpec(
            label = "Kontras",
            format = { "${(it * 100f).roundToInt()}%" },
            defaultValue = 0.60f
        )
    ),
    HALFTONE(
        label = "Screentone Titik",
        subtitle = "Pola halftone komik",
        category = StudioFilterCategory.COMIC,
        primary = FilterSliderSpec(
            label = "Ukuran Titik",
            format = { "${(3f + it * 17f).roundToInt()} px" },
            defaultValue = 0.30f
        ),
        secondary = FilterSliderSpec(
            label = "Sudut",
            format = { "${(it * 90f).roundToInt()}°" },
            defaultValue = 0.50f
        ),
        tertiary = FilterSliderSpec(
            label = "Kontras",
            format = { "${(it * 100f).roundToInt()}%" },
            defaultValue = 0.55f
        )
    );

    fun defaultParams(): StudioFilterParams = StudioFilterParams(
        amount = primary.defaultValue,
        secondary = secondary?.defaultValue ?: 0.5f,
        tertiary = tertiary?.defaultValue ?: 0.5f
    )
}

data class StudioFilterParams(
    val amount: Float = 0.5f,
    val secondary: Float = 0.5f,
    val tertiary: Float = 0.5f
)

data class StudioFilterUiState(
    val selectedCategory: StudioFilterCategory = StudioFilterCategory.BLUR,
    val selectedFilter: StudioFilterKind? = null,
    val params: StudioFilterParams = StudioFilterParams(),
    val comparingOriginal: Boolean = false,
    val isProcessing: Boolean = false,
    val targetLayerName: String = "",
    val respectsSelection: Boolean = false
)
