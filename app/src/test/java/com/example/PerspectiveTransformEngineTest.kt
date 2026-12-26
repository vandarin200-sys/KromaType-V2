package com.example

import com.example.engine.retouch.PerspectiveTransformEngine
import com.example.engine.retouch.QuadCornersNorm
import com.example.engine.retouch.QuadTransformMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerspectiveTransformEngineTest {

    @Test
    fun defaultFullQuadIsIdentityAndConvex() {
        val q = QuadCornersNorm.full()
        assertTrue(q.isIdentity())
        assertTrue(PerspectiveTransformEngine.isConvexQuad(q))
    }

    @Test
    fun distortMovesOnlyDraggedCorner() {
        val q = QuadCornersNorm.full()
        val next = PerspectiveTransformEngine.applyCornerDrag(q, handleIndex = 0, dx = 0.15f, dy = 0.1f, mode = QuadTransformMode.DISTORT)
        assertEquals(0.15f, next.tl.first, 0.001f)
        assertEquals(0.10f, next.tl.second, 0.001f)
        assertEquals(q.tr, next.tr)
        assertEquals(q.br, next.br)
        assertEquals(q.bl, next.bl)
        assertFalse(next.isIdentity())
    }

    @Test
    fun perspectiveHorizontalMirrorsOppositeTopCorner() {
        val q = QuadCornersNorm.full()
        val next = PerspectiveTransformEngine.applyCornerDrag(q, handleIndex = 0, dx = 0.18f, dy = 0.01f, mode = QuadTransformMode.PERSPECTIVE)
        assertEquals(0.18f, next.tl.first, 0.001f)
        assertEquals(0.82f, next.tr.first, 0.001f)
        assertEquals(0f, next.tl.second, 0.001f)
        assertEquals(0f, next.tr.second, 0.001f)
    }

    @Test
    fun skewKeepsTopEdgeParallelWhenDraggingHorizontally() {
        val q = QuadCornersNorm.full()
        val next = PerspectiveTransformEngine.applyCornerDrag(q, handleIndex = 0, dx = 0.2f, dy = 0.02f, mode = QuadTransformMode.SKEW)
        assertEquals(0.2f, next.tl.first, 0.001f)
        assertEquals(1.2f, next.tr.first, 0.001f)
        assertEquals(0f, next.bl.first, 0.001f)
        assertEquals(1f, next.br.first, 0.001f)
    }

    @Test
    fun degenerateInvertingDragIsRejected() {
        val q = QuadCornersNorm.full()
        // Try pulling top-left way past bottom-right
        val rejected = PerspectiveTransformEngine.applyCornerDrag(q, handleIndex = 0, dx = 1.4f, dy = 1.4f, mode = QuadTransformMode.DISTORT)
        assertEquals(q, rejected)
        assertTrue(PerspectiveTransformEngine.isConvexQuad(rejected))
    }

    @Test
    fun bilinearInterpolationHitsExactCenter() {
        val q = QuadCornersNorm.full()
        val (cx, cy) = PerspectiveTransformEngine.interpolateQuad(q, 0.5f, 0.5f)
        assertEquals(0.5f, cx, 0.001f)
        assertEquals(0.5f, cy, 0.001f)
    }
}
