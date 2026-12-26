package com.example

import com.example.engine.comic.ComicAndVectorEngine
import com.example.engine.comic.ComicPanelPreset
import com.example.engine.comic.VectorAnchorNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ComicAndVectorEngineTest {

    @Test
    fun allComicPanelPresets_generateExpectedFrameCountsAndBounds() {
        val expectedCounts = mapOf(
            ComicPanelPreset.GRID_2H to 2,
            ComicPanelPreset.GRID_2V to 2,
            ComicPanelPreset.GRID_2X2 to 4,
            ComicPanelPreset.MANGA_3_DIAG to 3,
            ComicPanelPreset.STRIP_4 to 4,
            ComicPanelPreset.ACTION_5 to 5
        )
        val margin = 0.05f
        val gutter = 0.025f

        expectedCounts.forEach { (preset, count) ->
            val polys = ComicAndVectorEngine.panelPolygons(preset, marginNorm = margin, gutterNorm = gutter)
            assertEquals("Unexpected panel count for $preset", count, polys.size)
            polys.forEach { poly ->
                assertEquals("Each panel frame should be a quad for $preset", 4, poly.size)
                poly.forEach { (x, y) ->
                    assertTrue("x=$x out of margin bounds for $preset", x in (margin - 0.001f)..(1f - margin + 0.001f))
                    assertTrue("y=$y out of margin bounds for $preset", y in (margin - 0.001f)..(1f - margin + 0.001f))
                }
            }
        }
    }

    @Test
    fun strip4_respectsMarginAndGutterSpacing() {
        val margin = 0.04f
        val gutter = 0.02f
        val polys = ComicAndVectorEngine.panelPolygons(ComicPanelPreset.STRIP_4, marginNorm = margin, gutterNorm = gutter)

        assertEquals(margin, polys.first()[0].second, 1e-4f)
        assertEquals(1f - margin, polys.last()[2].second, 1e-4f)

        for (i in 0 until polys.lastIndex) {
            val prevBottom = polys[i][2].second
            val nextTop = polys[i + 1][0].second
            assertEquals("Gutter gap mismatch between panel $i and ${i + 1}", gutter, nextTop - prevBottom, 1e-4f)
        }
    }

    @Test
    fun grid2x2_leavesSymmetricGutterAroundCenter() {
        val margin = 0.06f
        val gutter = 0.04f
        val polys = ComicAndVectorEngine.panelPolygons(ComicPanelPreset.GRID_2X2, marginNorm = margin, gutterNorm = gutter)

        val topLeftRight = polys[0][1].first
        val topRightLeft = polys[1][0].first
        val topLeftBottom = polys[0][2].second
        val bottomLeftTop = polys[2][0].second

        assertEquals(gutter, topRightLeft - topLeftRight, 1e-4f)
        assertEquals(gutter, bottomLeftTop - topLeftBottom, 1e-4f)
        assertEquals(0.5f, (topLeftRight + topRightLeft) * 0.5f, 1e-4f)
        assertEquals(0.5f, (topLeftBottom + bottomLeftTop) * 0.5f, 1e-4f)
    }

    @Test
    fun cubicBezierPoint_matchesEndpointsAndMidpoint() {
        val p0 = 0f to 0f
        val p1 = 0f to 1f
        val p2 = 1f to 1f
        val p3 = 1f to 0f

        val start = ComicAndVectorEngine.cubicBezierPoint(p0, p1, p2, p3, 0f)
        val mid = ComicAndVectorEngine.cubicBezierPoint(p0, p1, p2, p3, 0.5f)
        val end = ComicAndVectorEngine.cubicBezierPoint(p0, p1, p2, p3, 1f)

        assertEquals(0f, start.first, 1e-5f)
        assertEquals(0f, start.second, 1e-5f)
        assertEquals(0.5f, mid.first, 1e-5f)
        assertEquals(0.75f, mid.second, 1e-5f)
        assertEquals(1f, end.first, 1e-5f)
        assertEquals(0f, end.second, 1e-5f)
    }

    @Test
    fun vectorAnchorNode_handlesAreSymmetricAroundAnchor() {
        val node = VectorAnchorNode(x = 0.4f, y = 0.6f, handleDx = 0.12f, handleDy = -0.08f, smooth = true)

        assertEquals(0.52f, node.outX, 1e-5f)
        assertEquals(0.52f, node.outY, 1e-5f)
        assertEquals(0.28f, node.inX, 1e-5f)
        assertEquals(0.68f, node.inY, 1e-5f)
        assertEquals(node.x, (node.inX + node.outX) * 0.5f, 1e-5f)
        assertEquals(node.y, (node.inY + node.outY) * 0.5f, 1e-5f)
    }
}
