package com.example.engine.brush

import kotlin.math.hypot
import kotlin.math.min

/**
 * Persisted configuration for Brush Stabilizer (smoothing + lazy string) and Force Fade tapering.
 */
data class BrushStabilizerConfig(
    val strength: Float = 0f,           // 0f..1f exponential smoothing strength
    val lazyStringNorm: Float = 0f,     // 0f..1f virtual string radius (mapped to doc-normalized dist)
    val forceFadeEnabled: Boolean = false,
    val forceFadeLength: Float = 0.35f  // 0.05f..1f length of start/end taper
) {
    val isSmoothingActive: Boolean get() = strength > 0.01f || lazyStringNorm > 0.01f
}

/**
 * Pure-Kotlin brush stabilizer supporting:
 * 1. Exponential moving-average smoothing (anti-jitter)
 * 2. Virtual "lazy string" lag radius (pen stays anchored until pointer pulls past string length)
 * 3. Force Fade width/opacity taper factor along normalized stroke distance
 */
class BrushStabilizer {

    private var anchorX = 0f
    private var anchorY = 0f
    private var hasAnchor = false
    private var traveledDist = 0f

    fun reset(startX: Float, startY: Float) {
        anchorX = startX
        anchorY = startY
        hasAnchor = true
        traveledDist = 0f
    }

    fun clear() {
        hasAnchor = false
        traveledDist = 0f
    }

    val currentTraveledNorm: Float get() = traveledDist

    /**
     * Advances the stabilizer toward [rawX], [rawY] in normalized [0..1] document coordinates.
     * Returns the stabilized point, or `null` if the pointer is still inside the lazy-string deadzone.
     */
    fun advance(
        rawX: Float,
        rawY: Float,
        config: BrushStabilizerConfig
    ): Pair<Float, Float>? {
        if (!hasAnchor) {
            reset(rawX, rawY)
            return rawX to rawY
        }

        if (com.example.engine.core.NativeRustCore.isLoaded) {
            val res = com.example.engine.core.NativeRustCore.advanceStabilizer(
                anchorX, anchorY, traveledDist, rawX, rawY, config.strength, config.lazyStringNorm
            ) ?: return null
            if (res.size >= 3) {
                anchorX = res[0]
                anchorY = res[1]
                traveledDist = res[2]
                return anchorX to anchorY
            }
        }

        val dx = rawX - anchorX
        val dy = rawY - anchorY
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()

        // Lazy string deadzone: wait until pointer pulls beyond virtual string radius
        val maxStringRadius = config.lazyStringNorm.coerceIn(0f, 1f) * 0.09f
        var targetX = rawX
        var targetY = rawY

        if (maxStringRadius > 0.0005f) {
            if (dist <= maxStringRadius) {
                return null
            }
            val pull = (dist - maxStringRadius) / dist
            targetX = anchorX + dx * pull
            targetY = anchorY + dy * pull
        }

        // Exponential smoothing (strength=0 -> immediate follow, strength=1 -> heavy silky lag)
        val s = config.strength.coerceIn(0f, 0.96f)
        val alpha = (1f - s * 0.88f).coerceIn(0.10f, 1f)
        val nextX = anchorX + (targetX - anchorX) * alpha
        val nextY = anchorY + (targetY - anchorY) * alpha

        val step = hypot((nextX - anchorX).toDouble(), (nextY - anchorY).toDouble()).toFloat()
        if (step < 0.00025f) return null

        traveledDist += step
        anchorX = nextX
        anchorY = nextY
        return nextX to nextY
    }

    companion object {
        /**
         * Returns a width/opacity multiplier in [0.18..1.0] for Force Fade start taper.
         */
        fun startFadeFactor(traveledNorm: Float, config: BrushStabilizerConfig): Float {
            com.example.engine.core.NativeRustCore.startFadeFactor(
                traveledNorm, config.forceFadeEnabled, config.forceFadeLength
            )?.let { return it }
            if (!config.forceFadeEnabled) return 1f
            val ramp = (config.forceFadeLength.coerceIn(0.05f, 1f) * 0.14f).coerceAtLeast(0.008f)
            val t = (traveledNorm / ramp).coerceIn(0f, 1f)
            // Smoothstep curve for graceful calligraphic lead-in
            val smooth = t * t * (3f - 2f * t)
            return 0.18f + 0.82f * smooth
        }

        /**
         * Returns a width/opacity multiplier in [0.18..1.0] for symmetric Force Fade along [0..1] progress.
         */
        fun symmetricFadeFactor(progress01: Float, fadeLength: Float): Float {
            com.example.engine.core.NativeRustCore.symmetricFadeFactor(progress01, fadeLength)
                ?.let { return it }
            val edge = (fadeLength.coerceIn(0.05f, 0.5f) * 0.5f).coerceAtLeast(0.01f)
            val p = progress01.coerceIn(0f, 1f)
            val d = min(p, 1f - p)
            val t = (d / edge).coerceIn(0f, 1f)
            val smooth = t * t * (3f - 2f * t)
            return 0.18f + 0.82f * smooth
        }
    }
}
