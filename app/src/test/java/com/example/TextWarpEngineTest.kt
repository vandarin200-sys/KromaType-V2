package com.example

import com.example.engine.model.TextWarpStyle
import com.example.engine.shader.TextWarpEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TextWarpEngineTest {

    @Test
    fun noneStyleIsInactiveAndIdentity() {
        assertFalse(TextWarpEngine.isActive(TextWarpStyle.NONE, 0.8f, 0.2f, 0.2f))
        assertFalse(TextWarpEngine.isActive(TextWarpStyle.ARC, 0f, 0f, 0f))
        val (wx, wy) = TextWarpEngine.warpPoint(
            u = 0.5f, v = -0.5f,
            widthPx = 400f, heightPx = 120f,
            style = TextWarpStyle.NONE,
            bendRaw = 0.8f, hDistRaw = 0f, vDistRaw = 0f
        )
        assertEquals(100f, wx, 0.01f)
        assertEquals(-30f, wy, 0.01f)
    }

    @Test
    fun allStylesProduceFiniteVerticesOfExpectedCount() {
        val meshW = TextWarpEngine.DEFAULT_MESH_W
        val meshH = TextWarpEngine.DEFAULT_MESH_H
        val expectedLen = (meshW + 1) * (meshH + 1) * 2

        TextWarpStyle.entries.forEach { style ->
            val verts = TextWarpEngine.buildMeshVertices(
                widthPx = 500f, heightPx = 140f,
                style = style,
                bend = 0.65f,
                horizontalDistort = 0.2f,
                verticalDistort = -0.2f
            )
            assertEquals("Vertex array size mismatch for $style", expectedLen, verts.size)
            verts.forEach { v ->
                assertTrue("Non-finite vertex in $style: $v", v.isFinite())
            }
        }
    }

    @Test
    fun positiveArchLiftsCenterAboveEdges() {
        val (_, centerY) = TextWarpEngine.warpPoint(
            u = 0f, v = 0f,
            widthPx = 400f, heightPx = 100f,
            style = TextWarpStyle.ARCH,
            bendRaw = 0.6f, hDistRaw = 0f, vDistRaw = 0f
        )
        val (_, edgeY) = TextWarpEngine.warpPoint(
            u = 1f, v = 0f,
            widthPx = 400f, heightPx = 100f,
            style = TextWarpStyle.ARCH,
            bendRaw = 0.6f, hDistRaw = 0f, vDistRaw = 0f
        )
        assertTrue("Center ($centerY) should lift above edge ($edgeY)", centerY < edgeY - 15f)
    }

    @Test
    fun waveIsAntisymmetricLeftToRight() {
        val (_, leftY) = TextWarpEngine.warpPoint(
            u = -0.5f, v = 0f,
            widthPx = 400f, heightPx = 100f,
            style = TextWarpStyle.WAVE,
            bendRaw = 0.7f, hDistRaw = 0f, vDistRaw = 0f
        )
        val (_, rightY) = TextWarpEngine.warpPoint(
            u = 0.5f, v = 0f,
            widthPx = 400f, heightPx = 100f,
            style = TextWarpStyle.WAVE,
            bendRaw = 0.7f, hDistRaw = 0f, vDistRaw = 0f
        )
        assertEquals(leftY, -rightY, 0.05f)
    }

    @Test
    fun horizontalDistortTapersRightSideWhenNegative() {
        val (_, rightTopY) = TextWarpEngine.warpPoint(
            u = 1f, v = -1f,
            widthPx = 400f, heightPx = 100f,
            style = TextWarpStyle.ARC,
            bendRaw = 0f, hDistRaw = -0.6f, vDistRaw = 0f
        )
        val (_, leftTopY) = TextWarpEngine.warpPoint(
            u = -1f, v = -1f,
            widthPx = 400f, heightPx = 100f,
            style = TextWarpStyle.ARC,
            bendRaw = 0f, hDistRaw = -0.6f, vDistRaw = 0f
        )
        assertTrue("Negative H distort should make right side shorter than left", abs(rightTopY) < abs(leftTopY))
    }
}
