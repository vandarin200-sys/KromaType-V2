package com.example

import com.example.engine.retouch.SpongeMode
import com.example.engine.retouch.ToneRange
import com.example.engine.retouch.ToneRetouchEngine
import com.example.engine.retouch.ToneRetouchMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToneRetouchEngineTest {

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun rOf(c: Int) = (c ushr 16) and 0xFF
    private fun gOf(c: Int) = (c ushr 8) and 0xFF
    private fun bOf(c: Int) = c and 0xFF
    private fun aOf(c: Int) = (c ushr 24) and 0xFF

    @Test
    fun dodgeBrightensMidtonesAndPreservesAlpha() {
        val w = 20
        val h = 20
        val orig = argb(180, 120, 120, 120)
        val pixels = IntArray(w * h) { orig }
        ToneRetouchEngine.applyToneDabPixels(
            pixels = pixels, width = w, height = h,
            cxPx = 10f, cyPx = 10f, radiusPx = 6f,
            mode = ToneRetouchMode.DODGE, range = ToneRange.MIDTONES,
            hardness = 0.5f, strength = 0.8f
        )
        val center = pixels[10 * w + 10]
        assertTrue("Expected Dodge center brighter than 120, got ${rOf(center)}", rOf(center) > 135)
        assertEquals("Alpha must stay unchanged", 180, aOf(center))
        // Corner outside brush radius must be untouched
        assertEquals(orig, pixels[0])
    }

    @Test
    fun burnDarkensPixelsWithoutTouchingTransparent() {
        val w = 20
        val h = 20
        val pixels = IntArray(w * h) { i ->
            if (i == 10 * w + 10) argb(255, 160, 160, 160) else 0
        }
        ToneRetouchEngine.applyToneDabPixels(
            pixels = pixels, width = w, height = h,
            cxPx = 10f, cyPx = 10f, radiusPx = 6f,
            mode = ToneRetouchMode.BURN, range = ToneRange.MIDTONES,
            hardness = 0.5f, strength = 0.9f
        )
        val center = pixels[10 * w + 10]
        assertTrue("Expected Burn center darker than 160, got ${rOf(center)}", rOf(center) < 140)
        assertEquals(0, pixels[10 * w + 11])
    }

    @Test
    fun spongeSaturateAndDesaturateMoveChromaCorrectly() {
        val base = argb(255, 180, 100, 100)
        val satPixels = IntArray(9) { base }
        val desatPixels = IntArray(9) { base }

        ToneRetouchEngine.applyToneDabPixels(
            pixels = satPixels, width = 3, height = 3,
            cxPx = 1f, cyPx = 1f, radiusPx = 2f,
            mode = ToneRetouchMode.SPONGE, spongeMode = SpongeMode.SATURATE,
            strength = 0.85f
        )
        ToneRetouchEngine.applyToneDabPixels(
            pixels = desatPixels, width = 3, height = 3,
            cxPx = 1f, cyPx = 1f, radiusPx = 2f,
            mode = ToneRetouchMode.SPONGE, spongeMode = SpongeMode.DESATURATE,
            strength = 0.85f
        )

        val origSpread = rOf(base) - gOf(base)
        val satSpread = rOf(satPixels[4]) - gOf(satPixels[4])
        val desatSpread = rOf(desatPixels[4]) - gOf(desatPixels[4])

        assertTrue("Saturate should widen R-G spread ($satSpread vs $origSpread)", satSpread > origSpread)
        assertTrue("Desaturate should narrow R-G spread ($desatSpread vs $origSpread)", desatSpread < origSpread)
        assertEquals(gOf(desatPixels[4]), bOf(desatPixels[4]))
    }

    @Test
    fun selectionMaskProtectsUnselectedPixels() {
        val w = 16
        val h = 16
        val orig = argb(255, 128, 128, 128)
        val pixels = IntArray(w * h) { orig }
        val mask = BooleanArray(w * h) { i -> (i % w) >= 8 }

        ToneRetouchEngine.applyToneDabPixels(
            pixels = pixels, width = w, height = h,
            cxPx = 8f, cyPx = 8f, radiusPx = 6f,
            mode = ToneRetouchMode.DODGE, range = ToneRange.MIDTONES,
            strength = 1f, selectionMask = mask
        )

        assertEquals("Left of selection must stay untouched", orig, pixels[8 * w + 6])
        assertTrue("Inside selection should brighten", rOf(pixels[8 * w + 10]) > 140)
    }

    @Test
    fun shadowsRangeAffectsDarkerPixelsMoreThanBright() {
        val darkPx = intArrayOf(argb(255, 40, 40, 40))
        val brightPx = intArrayOf(argb(255, 215, 215, 215))

        val darkW = ToneRetouchEngine.rangeWeight(40f / 255f, ToneRange.SHADOWS)
        val brightW = ToneRetouchEngine.rangeWeight(215f / 255f, ToneRange.SHADOWS)
        assertTrue("Shadows weight must favor dark ($darkW) over bright ($brightW)", darkW > brightW * 3f)

        ToneRetouchEngine.applyToneDabPixels(darkPx, 1, 1, 0f, 0f, 2f, ToneRetouchMode.BURN, ToneRange.SHADOWS, strength = 0.8f)
        ToneRetouchEngine.applyToneDabPixels(brightPx, 1, 1, 0f, 0f, 2f, ToneRetouchMode.BURN, ToneRange.SHADOWS, strength = 0.8f)
        val darkDrop = 40 - rOf(darkPx[0])
        val brightDrop = 215 - rOf(brightPx[0])
        assertTrue("Dark drop ($darkDrop) should exceed bright drop ($brightDrop)", darkDrop >= brightDrop)
    }
}
