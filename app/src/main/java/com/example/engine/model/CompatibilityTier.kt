package com.example.engine.model

/**
 * Honest three-tier execution parity model for KromaType V2.
 * Every blend mode, adjustment, layer style, action step, and file block declares its real tier.
 */
enum class CompatibilityTier(val badge: String, val label: String, val technicalNote: String) {
    NATIVE_GPU(
        badge = "GPU",
        label = "Native GPU",
        technicalNote = "Exact W3C/Adobe PDF formula compiled to AGSL RuntimeShader / deterministic float32 pass."
    ),
    EMULATED(
        badge = "EMU",
        label = "Emulated",
        technicalNote = "Mapped to an equivalent node/shader approximation; subtle delta possible vs desktop PS."
    ),
    FALLBACK(
        badge = "FBK",
        label = "Fallback",
        technicalNote = "Proprietary Adobe block preserved in metadata with honest visual wireframe marker."
    )
}

data class FallbackNotice(
    val id: String,
    val sourceFormat: String,
    val featureTag: String,
    val title: String,
    val detail: String,
    val tier: CompatibilityTier
)
