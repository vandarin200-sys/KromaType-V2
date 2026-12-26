package com.example

import com.example.engine.filter.StudioFilterEngine
import com.example.engine.filter.StudioFilterKind
import com.example.engine.filter.StudioFilterParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class StudioFilterEngineTest {

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun red(c: Int) = (c ushr 16) and 0xFF
    private fun green(c: Int) = (c ushr 8) and 0xFF
    private fun blue(c: Int) = c and 0xFF
    private fun alpha(c: Int) = (c ushr 24) and 0xFF

    @Test
    fun allFiltersPreserveSizeAndHandleTransparentPixels() {
        val w = 32
        val h = 32
        val src = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            if (x in 8..23 && y in 8..23) argb(255, x * 10, y * 10, 180) else 0
        }

        StudioFilterKind.entries.forEach { kind ->
            val out = StudioFilterEngine.applyFilterPixels(src, w, h, kind, kind.defaultParams())
            assertEquals("Output length mismatch for $kind", w * h, out.size)
            // Corner far from opaque rect should stay transparent for non-blurring filters
            if (kind == StudioFilterKind.UNSHARP_MASK || kind == StudioFilterKind.EMBOSS ||
                kind == StudioFilterKind.EXTRACT_LINEART || kind == StudioFilterKind.HALFTONE
            ) {
                assertEquals("Corner alpha must stay 0 for $kind", 0, alpha(out[0]))
            }
        }
    }

    @Test
    fun gaussianBlurSoftensSharpStepEdge() {
        val w = 40
        val h = 16
        val src = IntArray(w * h) { i ->
            val x = i % w
            if (x < 20) argb(255, 0, 0, 0) else argb(255, 255, 255, 255)
        }
        val out = StudioFilterEngine.applyFilterPixels(
            src, w, h,
            StudioFilterKind.GAUSSIAN_BLUR,
            StudioFilterParams(amount = 0.2f)
        )
        val midRow = 8 * w
        val leftNearEdge = red(out[midRow + 18])
        val rightNearEdge = red(out[midRow + 21])
        assertTrue("Expected edge smoothing on dark side, got $leftNearEdge", leftNearEdge > 20)
        assertTrue("Expected edge smoothing on bright side, got $rightNearEdge", rightNearEdge < 235)
    }

    @Test
    fun mosaicProducesUniformBlocks() {
        val w = 16
        val h = 16
        val src = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            argb(255, x * 16, y * 16, 100)
        }
        // amount=0.13f -> blockSize ~= 8px
        val out = StudioFilterEngine.applyFilterPixels(
            src, w, h,
            StudioFilterKind.MOSAIC,
            StudioFilterParams(amount = 0.13f)
        )
        val c00 = out[0]
        val c11 = out[1 * w + 1]
        val c33 = out[3 * w + 3]
        assertEquals(c00, c11)
        assertEquals(c00, c33)
        assertTrue("Different blocks should differ", out[0] != out[10 * w + 10])
    }

    @Test
    fun chromaticAberrationSplitsRedAndBlueHorizontally() {
        val w = 40
        val h = 20
        val src = IntArray(w * h) { argb(255, 0, 0, 0) }
        // Draw vertical white bar at x = 20
        for (y in 0 until h) src[y * w + 20] = argb(255, 255, 255, 255)

        val out = StudioFilterEngine.applyFilterPixels(
            src, w, h,
            StudioFilterKind.CHROMATIC_ABERRATION,
            StudioFilterParams(amount = 0.13f, secondary = 0f) // ~4px horizontal
        )
        val midRow = 10 * w
        // Green stays centered at x = 20
        assertEquals(255, green(out[midRow + 20]))
        // Red shifts right (reads from x - dx)
        assertEquals(255, red(out[midRow + 24]))
        // Blue shifts left (reads from x + dx)
        assertEquals(255, blue(out[midRow + 16]))
    }

    @Test
    fun extractLineArtDetectsDarkOutlineOnWhiteCanvas() {
        val w = 32
        val h = 32
        val src = IntArray(w * h) { argb(255, 255, 255, 255) }
        for (x in 6..25) {
            src[16 * w + x] = argb(255, 20, 20, 20)
            src[17 * w + x] = argb(255, 20, 20, 20)
        }
        val out = StudioFilterEngine.applyFilterPixels(
            src, w, h,
            StudioFilterKind.EXTRACT_LINEART,
            StudioFilterKind.EXTRACT_LINEART.defaultParams()
        )
        val background = red(out[4 * w + 4])
        val inkLine = red(out[16 * w + 15])
        assertTrue("Background should remain bright ($background)", background > 220)
        assertTrue("Ink line should stay dark ($inkLine)", inkLine < 90)
    }

    @Test
    fun selectionMaskProtectsUnselectedPixels() {
        val w = 20
        val h = 20
        val src = IntArray(w * h) { i ->
            val x = i % w
            argb(255, if (x < 10) 10 else 245, 50, 50)
        }
        val mask = BooleanArray(w * h) { i ->
            val x = i % w
            x in 8..12
        }
        val out = StudioFilterEngine.applyFilterPixels(
            src, w, h,
            StudioFilterKind.GAUSSIAN_BLUR,
            StudioFilterParams(amount = 0.5f),
            selectionMask = mask
        )
        // Outside selection must be identical
        assertEquals(src[10 * w + 2], out[10 * w + 2])
        assertEquals(src[10 * w + 18], out[10 * w + 18])
        // Inside selection near edge should be blurred
        assertTrue(abs(red(out[10 * w + 9]) - red(src[10 * w + 9])) > 10)
    }
}
