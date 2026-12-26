package com.example.engine.model

/**
 * Complete catalog of Photoshop blend modes keyed by their 4-byte PSD OSType signature.
 */
enum class BlendMode(
    val psdKey: String,
    val displayName: String,
    val group: String,
    val tier: CompatibilityTier
) {
    PASS_THROUGH("pass", "Pass Through", "Normal", CompatibilityTier.EMULATED),
    NORMAL("norm", "Normal", "Normal", CompatibilityTier.NATIVE_GPU),
    DISSOLVE("diss", "Dissolve", "Normal", CompatibilityTier.EMULATED),

    DARKEN("dark", "Darken", "Darken", CompatibilityTier.NATIVE_GPU),
    MULTIPLY("mul ", "Multiply", "Darken", CompatibilityTier.NATIVE_GPU),
    COLOR_BURN("idiv", "Color Burn", "Darken", CompatibilityTier.NATIVE_GPU),
    LINEAR_BURN("lbrn", "Linear Burn", "Darken", CompatibilityTier.NATIVE_GPU),
    DARKER_COLOR("dkCl", "Darker Color", "Darken", CompatibilityTier.EMULATED),

    LIGHTEN("lite", "Lighten", "Lighten", CompatibilityTier.NATIVE_GPU),
    SCREEN("scrn", "Screen", "Lighten", CompatibilityTier.NATIVE_GPU),
    COLOR_DODGE("div ", "Color Dodge", "Lighten", CompatibilityTier.NATIVE_GPU),
    LINEAR_DODGE("lddg", "Linear Dodge (Add)", "Lighten", CompatibilityTier.NATIVE_GPU),
    LIGHTER_COLOR("lgCl", "Lighter Color", "Lighten", CompatibilityTier.EMULATED),

    OVERLAY("over", "Overlay", "Contrast", CompatibilityTier.NATIVE_GPU),
    SOFT_LIGHT("sLit", "Soft Light", "Contrast", CompatibilityTier.NATIVE_GPU),
    HARD_LIGHT("hLit", "Hard Light", "Contrast", CompatibilityTier.NATIVE_GPU),
    VIVID_LIGHT("vLit", "Vivid Light", "Contrast", CompatibilityTier.NATIVE_GPU),
    LINEAR_LIGHT("lLit", "Linear Light", "Contrast", CompatibilityTier.NATIVE_GPU),
    PIN_LIGHT("pLit", "Pin Light", "Contrast", CompatibilityTier.NATIVE_GPU),
    HARD_MIX("hMix", "Hard Mix", "Contrast", CompatibilityTier.EMULATED),

    DIFFERENCE("diff", "Difference", "Inversion", CompatibilityTier.NATIVE_GPU),
    EXCLUSION("smud", "Exclusion", "Inversion", CompatibilityTier.NATIVE_GPU),
    SUBTRACT("fsub", "Subtract", "Inversion", CompatibilityTier.NATIVE_GPU),
    DIVIDE("fdiv", "Divide", "Inversion", CompatibilityTier.NATIVE_GPU),

    HUE("hue ", "Hue", "Component", CompatibilityTier.NATIVE_GPU),
    SATURATION("sat ", "Saturation", "Component", CompatibilityTier.NATIVE_GPU),
    COLOR("colr", "Color", "Component", CompatibilityTier.NATIVE_GPU),
    LUMINOSITY("lum ", "Luminosity", "Component", CompatibilityTier.NATIVE_GPU);

    companion object {
        fun fromPsdKey(key: String): BlendMode =
            entries.firstOrNull { it.psdKey == key } ?: NORMAL
    }
}
