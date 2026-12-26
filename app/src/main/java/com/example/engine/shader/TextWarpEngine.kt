package com.example.engine.shader

import com.example.engine.model.TextWarpStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Pure-Kotlin vertex deformation engine for Photoshop-style Warp Text.
 * Computes a smooth (meshWidth + 1) × (meshHeight + 1) interleaved [x, y] mesh array
 * suitable directly for Android Canvas.drawBitmapMesh(...).
 */
object TextWarpEngine {

    const val DEFAULT_MESH_W = 28
    const val DEFAULT_MESH_H = 10

    fun isActive(
        style: TextWarpStyle,
        bend: Float,
        horizontalDistort: Float,
        verticalDistort: Float
    ): Boolean {
        if (style == TextWarpStyle.NONE) return false
        return abs(bend) > 0.005f || abs(horizontalDistort) > 0.005f || abs(verticalDistort) > 0.005f
    }

    /**
     * Maps normalized local coordinates (u, v) in [-1..1] to deformed local coordinates
     * centered at (0, 0) for a box of size (widthPx, heightPx).
     */
    fun warpPoint(
        u: Float,
        v: Float,
        widthPx: Float,
        heightPx: Float,
        style: TextWarpStyle,
        bendRaw: Float,
        hDistRaw: Float,
        vDistRaw: Float
    ): Pair<Float, Float> {
        val halfW = widthPx * 0.5f
        val halfH = heightPx * 0.5f
        val bend = bendRaw.coerceIn(-1f, 1f)
        val hDist = hDistRaw.coerceIn(-1f, 1f)
        val vDist = vDistRaw.coerceIn(-1f, 1f)

        // Base perspective taper controlled by horizontal/vertical distort sliders
        val yScale = (1f + hDist * 0.45f * u).coerceIn(0.25f, 1.85f)
        val xScale = (1f + vDist * 0.45f * v).coerceIn(0.25f, 1.85f)
        var x = u * halfW * xScale
        var y = v * halfH * yScale

        val ampY = maxOf(halfH * 0.95f, widthPx * 0.24f)

        when (style) {
            TextWarpStyle.NONE -> Unit

            TextWarpStyle.ARC -> {
                if (abs(bend) > 0.005f) {
                    val arch = (1f - u * u)
                    y -= bend * arch * ampY * 0.95f
                    // Gentle tangent fan keeps letters aligned radially along the arc
                    val fanShift = u * v * bend * (heightPx * 0.28f)
                    x -= fanShift
                }
            }

            TextWarpStyle.ARC_LOWER -> {
                val lowerWeight = ((v + 1f) * 0.5f).coerceIn(0f, 1f)
                y += bend * (1f - u * u) * ampY * lowerWeight * 1.15f
            }

            TextWarpStyle.ARC_UPPER -> {
                val upperWeight = ((1f - v) * 0.5f).coerceIn(0f, 1f)
                y -= bend * (1f - u * u) * ampY * upperWeight * 1.15f
            }

            TextWarpStyle.ARCH -> {
                // Parallel-vertical bridge arch
                y -= bend * (1f - u * u) * ampY
            }

            TextWarpStyle.WAVE -> {
                y += sin(u * PI).toFloat() * bend * ampY * 0.72f
            }

            TextWarpStyle.FLAG -> {
                y += sin((u + 1f) * PI).toFloat() * bend * ampY * 0.70f
            }

            TextWarpStyle.BULGE -> {
                val env = (1f - u * u)
                y += v * bend * env * (halfH * 0.85f + ampY * 0.35f)
                x += u * bend * (1f - v * v) * (halfW * 0.08f)
            }

            TextWarpStyle.FISH_EYE -> {
                val r = hypot(u, v).coerceAtMost(1.42f)
                val falloff = (1f - (r / 1.42f)).coerceIn(0f, 1f)
                val radialScale = (1f + bend * 0.55f * falloff).coerceIn(0.35f, 1.8f)
                x = (u * radialScale) * halfW * xScale
                y = (v * radialScale) * halfH * yScale
            }

            TextWarpStyle.RISE -> {
                y -= bend * u * ampY * 0.78f
            }

            TextWarpStyle.SHELL_UPPER -> {
                val topWeight = ((1f - v) * 0.5f).coerceIn(0f, 1f)
                val arch = (1f - u * u)
                y -= bend * arch * ampY * 0.92f * topWeight
                x += u * bend * (halfW * 0.24f) * topWeight
            }
        }

        return x to y
    }

    /**
     * Generates interleaved [x0, y0, x1, y1, ...] vertex coordinates for Canvas.drawBitmapMesh.
     */
    fun buildMeshVertices(
        widthPx: Float,
        heightPx: Float,
        style: TextWarpStyle,
        bend: Float,
        horizontalDistort: Float,
        verticalDistort: Float,
        meshW: Int = DEFAULT_MESH_W,
        meshH: Int = DEFAULT_MESH_H
    ): FloatArray {
        val verts = FloatArray((meshW + 1) * (meshH + 1) * 2)
        var idx = 0
        for (row in 0..meshH) {
            val v = (row.toFloat() / meshH.toFloat()) * 2f - 1f
            for (col in 0..meshW) {
                val u = (col.toFloat() / meshW.toFloat()) * 2f - 1f
                val (wx, wy) = warpPoint(
                    u = u,
                    v = v,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    style = style,
                    bendRaw = bend,
                    hDistRaw = horizontalDistort,
                    vDistRaw = verticalDistort
                )
                verts[idx++] = wx
                verts[idx++] = wy
            }
        }
        return verts
    }

    /**
     * Computes safe un-warped local bounding box expansion to keep shadows/strokes crisp.
     */
    fun safeLocalPadPx(strokeWidthPx: Float, shadowEnabled: Boolean, shadowBlurPx: Float, shadowOffX: Float, shadowOffY: Float): Float {
        val strokePad = strokeWidthPx * 2.4f
        val shadowPad = if (shadowEnabled) shadowBlurPx * 2.2f + maxOf(abs(shadowOffX), abs(shadowOffY)) else 0f
        return maxOf(8f, strokePad + shadowPad + 8f)
    }

    /**
     * Computes the axis-aligned warped envelope half-extents (unused helper kept for tests/hitboxes).
     */
    fun measureWarpedBounds(
        widthPx: Float,
        heightPx: Float,
        style: TextWarpStyle,
        bend: Float,
        horizontalDistort: Float,
        verticalDistort: Float
    ): Pair<Float, Float> {
        val verts = buildMeshVertices(widthPx, heightPx, style, bend, horizontalDistort, verticalDistort, 12, 6)
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var i = 0
        while (i < verts.size) {
            val x = verts[i]
            val y = verts[i + 1]
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
            i += 2
        }
        return (maxX - minX) to (maxY - minY)
    }
}
