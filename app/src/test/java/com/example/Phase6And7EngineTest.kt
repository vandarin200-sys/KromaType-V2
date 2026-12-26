package com.example

import com.example.engine.brush.BrushStabilizer
import com.example.engine.brush.BrushStabilizerConfig
import com.example.engine.export.ExportFormat
import com.example.engine.export.GifEncoder
import com.example.engine.model.DrawingRulerState
import com.example.engine.model.DrawingRulerType
import com.example.engine.model.RulerGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.abs

class Phase6And7EngineTest {

    @Test
    fun perspective1_snapsTowardHorizontalVerticalOrVp1() {
        val ruler = DrawingRulerState(
            type = DrawingRulerType.PERSP_1,
            vp1NormX = 0.5f,
            vp1NormY = 0.4f
        )
        assertTrue(ruler.isPerspective)

        // Almost horizontal stroke -> snapped strictly horizontal (y == startY)
        val (hx, hy) = RulerGeometry.snapToPerspectiveAxes(
            ruler = ruler, sx = 200f, sy = 800f, px = 420f, py = 808f, w = 1000f, h = 1000f
        )
        assertEquals(0.8f, hy, 0.002f)
        assertTrue(hx > 0.35f)

        // Almost vertical stroke -> snapped strictly vertical (x == startX)
        val (vx, vy) = RulerGeometry.snapToPerspectiveAxes(
            ruler = ruler, sx = 200f, sy = 800f, px = 207f, py = 560f, w = 1000f, h = 1000f
        )
        assertEquals(0.2f, vx, 0.002f)
        assertTrue(vy < 0.65f)

        // Stroke aimed near VP1 (500, 400) from (100, 800) -> collinear with ray toward VP1
        val (px, py) = RulerGeometry.snapToPerspectiveAxes(
            ruler = ruler, sx = 100f, sy = 800f, px = 260f, py = 655f, w = 1000f, h = 1000f
        )
        val docX = px * 1000f
        val docY = py * 1000f
        // On line from (100,800) to (500,400), dx + dy == 900
        assertEquals(900f, docX + docY, 2.5f)
    }

    @Test
    fun perspective2_snapsTowardVp1OrVp2OrVertical() {
        val ruler = DrawingRulerState(
            type = DrawingRulerType.PERSP_2,
            vp1NormX = -0.2f,
            vp1NormY = 0.5f,
            vp2NormX = 1.2f,
            vp2NormY = 0.5f
        )
        val (vx, vy) = RulerGeometry.snapToPerspectiveAxes(
            ruler = ruler, sx = 500f, sy = 700f, px = 504f, py = 450f, w = 1000f, h = 1000f
        )
        assertEquals(0.5f, vx, 0.002f)
        assertTrue(vy < 0.5f)

        // Toward VP2 (1200, 500) from (500, 700)
        val (p2x, p2y) = RulerGeometry.snapToPerspectiveAxes(
            ruler = ruler, sx = 500f, sy = 700f, px = 780f, py = 625f, w = 1000f, h = 1000f
        )
        val t = (p2x * 1000f - 500f) / (1200f - 500f)
        val expectedY = 700f + t * (500f - 700f)
        assertEquals(expectedY, p2y * 1000f, 3f)
    }

    @Test
    fun perspective3_snapsTowardVp3() {
        val ruler = DrawingRulerState(
            type = DrawingRulerType.PERSP_3,
            vp1NormX = -0.25f,
            vp1NormY = 0.45f,
            vp2NormX = 1.25f,
            vp2NormY = 0.45f,
            vp3NormX = 0.5f,
            vp3NormY = 1.35f
        )
        val (x3, y3) = RulerGeometry.snapToPerspectiveAxes(
            ruler = ruler, sx = 500f, sy = 300f, px = 508f, py = 600f, w = 1000f, h = 1000f
        )
        assertEquals(0.5f, x3, 0.005f)
        assertTrue(y3 > 0.5f)
    }

    @Test
    fun brushStabilizer_lazyStringAndSmoothingWork() {
        val stabilizer = BrushStabilizer()
        val cfg = BrushStabilizerConfig(strength = 0.7f, lazyStringNorm = 0.5f)
        assertTrue(cfg.isSmoothingActive)
        stabilizer.reset(0.5f, 0.5f)

        // Inside lazy-string deadzone (0.5 * 0.09 = 0.045) -> returns null
        assertNull(stabilizer.advance(0.515f, 0.51f, cfg))
        assertEquals(0f, stabilizer.currentTraveledNorm, 1e-6f)

        // Pull well beyond deadzone -> advances smoothly (less than raw delta)
        val pt = stabilizer.advance(0.68f, 0.5f, cfg)
        assertNotNull(pt)
        assertTrue(pt!!.first > 0.5f && pt.first < 0.68f)
        assertEquals(0.5f, pt.second, 0.001f)
        assertTrue(stabilizer.currentTraveledNorm > 0f)

        stabilizer.clear()
        assertEquals(0f, stabilizer.currentTraveledNorm, 1e-6f)
    }

    @Test
    fun brushStabilizer_forceFadeTapersCorrectly() {
        val disabled = BrushStabilizerConfig(forceFadeEnabled = false)
        assertEquals(1f, BrushStabilizer.startFadeFactor(0f, disabled), 1e-5f)

        val enabled = BrushStabilizerConfig(forceFadeEnabled = true, forceFadeLength = 0.4f)
        val atStart = BrushStabilizer.startFadeFactor(0f, enabled)
        val atMid = BrushStabilizer.startFadeFactor(0.03f, enabled)
        val atFull = BrushStabilizer.startFadeFactor(0.25f, enabled)
        assertTrue(atStart < atMid)
        assertTrue(atMid < atFull)
        assertEquals(1f, atFull, 1e-4f)

        val symEdge = BrushStabilizer.symmetricFadeFactor(0f, 0.3f)
        val symCenter = BrushStabilizer.symmetricFadeFactor(0.5f, 0.3f)
        assertTrue(symEdge < symCenter)
        assertEquals(1f, symCenter, 1e-4f)
    }

    @Test
    fun gifEncoder_producesValidGif89aWithLoopExtension() {
        val palette = GifEncoder.buildPalette()
        assertEquals(256 * 3, palette.size)

        val grayIdx = GifEncoder.quantizeArgb(0xFF808080.toInt())
        assertTrue(grayIdx in 216..255)
        val redIdx = GifEncoder.quantizeArgb(0xFFFF0000.toInt())
        assertTrue(redIdx in 0..215)

        val w = 4
        val h = 4
        val frame1 = ByteArray(w * h) { redIdx.toByte() }
        val frame2 = ByteArray(w * h) { grayIdx.toByte() }
        val out = ByteArrayOutputStream()
        val ok = GifEncoder.encodeIndexedFrames(
            width = w,
            height = h,
            frames = listOf(frame1, frame2),
            delayCs = 20,
            loop = true,
            out = out
        )
        assertTrue(ok)
        val bytes = out.toByteArray()
        assertTrue(bytes.size > 40)
        val header = String(bytes, 0, 6, Charsets.US_ASCII)
        assertEquals("GIF89a", header)
        val allAscii = String(bytes, Charsets.ISO_8859_1)
        assertTrue("Missing NETSCAPE2.0 loop block", allAscii.contains("NETSCAPE2.0"))
        assertEquals(0x3B, bytes.last().toInt() and 0xFF)
        assertFalse(abs(bytes.size) == 0)
    }

    @Test
    fun exportFormats_includeWebpPdfGif() {
        val exts = ExportFormat.entries.map { it.extension }.toSet()
        assertTrue(exts.contains("webp"))
        assertTrue(exts.contains("pdf"))
        assertTrue(exts.contains("gif"))
    }
}
