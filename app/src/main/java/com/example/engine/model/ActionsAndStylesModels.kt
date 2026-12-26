package com.example.engine.model

import java.util.UUID

// --- Layer Style Enums & Rich Sub-Structures ---

enum class ContourCurve(val label: String) {
    LINEAR("Linear"),
    CONE("Cone"),
    GAUSSIAN("Gaussian"),
    RING("Ring"),
    SAW_TOOTH("Sawtooth"),
    ROUNDED_STEPS("Steps");

    /** Evaluates contour response in 0..1 for input t in 0..1. */
    fun evaluate(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return when (this) {
            LINEAR -> x
            CONE -> if (x <= 0.5f) x * 2f else (1f - x) * 2f
            GAUSSIAN -> {
                val d = (x - 0.5f) * 2.4f
                kotlin.math.exp((-d * d).toDouble()).toFloat().coerceIn(0f, 1f)
            }
            RING -> kotlin.math.abs(kotlin.math.sin(x * Math.PI * 2.0)).toFloat().coerceIn(0f, 1f)
            SAW_TOOTH -> ((x * 3f) % 1f)
            ROUNDED_STEPS -> (kotlin.math.floor(x * 4f) / 3f).coerceIn(0f, 1f)
        }
    }
}

enum class GlowTechnique(val label: String) {
    SOFTER("Softer"),
    PRECISE("Precise")
}

enum class InnerGlowSource(val label: String) {
    EDGE("Edge"),
    CENTER("Center")
}

enum class BevelStyle(val label: String) {
    INNER_BEVEL("Inner Bevel"),
    OUTER_BEVEL("Outer Bevel"),
    EMBOSS("Emboss"),
    PILLOW_EMBOSS("Pillow Emboss"),
    STROKE_EMBOSS("Stroke Emboss")
}

enum class BevelDirection(val label: String) {
    UP("Up"),
    DOWN("Down")
}

enum class GradientOverlayStyle(val label: String) {
    LINEAR("Linear"),
    RADIAL("Radial"),
    ANGLE("Angle"),
    REFLECTED("Reflected"),
    DIAMOND("Diamond")
}

enum class StrokeFillType(val label: String) {
    COLOR("Color"),
    GRADIENT("Gradient"),
    PATTERN("Pattern")
}

enum class PatternStyleKind(val label: String) {
    HALFTONE("Halftone"),
    CANVAS("Canvas"),
    DIAGONAL("Diagonal"),
    CHECKER("Checker"),
    DOT_GRID("Dot Grid"),
    FILM_GRAIN("Grain")
}

data class GradientColorStop(
    val position: Float, // 0..1
    val color: Int
)

data class GradientOpacityStop(
    val position: Float, // 0..1
    val opacity: Float   // 0..1
)

// --- Library Categories & Sorting ---

enum class LibrarySourceCategory(val label: String) {
    BUILT_IN("Built-in"),
    USER("User"),
    IMPORTED("Imported")
}

enum class LibraryFilterTab(val label: String) {
    ALL("Semua"),
    BUILT_IN("Bawaan"),
    USER("Milik Saya"),
    IMPORTED("Impor"),
    FAVORITES("Favorit"),
    RECENT("Terbaru")
}

enum class LibrarySortMode(val label: String) {
    NAME("Nama"),
    NEWEST("Terbaru"),
    EFFECT_COUNT("Jumlah Efek")
}

// --- Action Folder / Set Hierarchy & Playback Reporting ---

data class ActionFolder(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val expanded: Boolean = true,
    val source: LibrarySourceCategory = LibrarySourceCategory.USER,
    val actions: List<ActionSet> = emptyList()
)

data class ActionPlaybackReport(
    val actionName: String,
    val totalSteps: Int,
    val executedSteps: List<String>,
    val skippedSteps: List<String>,
    val pendingSteps: List<String>,
    val failedStepName: String? = null,
    val failureReason: String? = null,
    val totalDurationMs: Long = 0L,
    val stoppedEarly: Boolean = false,
    val pausedAtStepId: String? = null
) {
    val hasFailure: Boolean get() = failedStepName != null
}

data class BinaryExportReport(
    val bytes: ByteArray,
    val exportedCount: Int,
    val skippedItems: List<String>,
    val formatLabel: String
)

data class StyleImportReport(
    val styles: List<ImportedLayerStyle>,
    val supportedEffects: List<String>,
    val unsupportedWarnings: List<String>
)

data class ActionImportReport(
    val actions: List<ActionSet>,
    val supportedCount: Int,
    val unsupportedSteps: List<String>
)

/** Custom user-imported or built-in pattern entry for Pattern Overlay / Stroke Pattern. */
data class StylePatternItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val kind: PatternStyleKind = PatternStyleKind.HALFTONE,
    val primaryColor: Int = 0xFF1F2229.toInt(),
    val secondaryColor: Int = 0xFFE8E6DF.toInt(),
    val customImagePath: String? = null
)
