package com.example

import com.example.engine.model.ActionOp
import com.example.engine.model.ActionSet
import com.example.engine.model.ActionStep
import com.example.engine.model.ActionStepStatus
import com.example.engine.model.BlendMode
import com.example.engine.model.CompatibilityTier
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.parser.BinaryReader
import com.example.engine.parser.CubeLutParser
import com.example.engine.shader.ActionRunner
import com.example.engine.shader.CompositorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KromaEngineTest {

    @Test
    fun blendModes_matchW3CFormulas() {
        val (mr, mg, mb) = CompositorEngine.applyBlend(0.5f, 0.4f, 0.2f, 0.5f, 0.5f, 0.5f, BlendMode.MULTIPLY)
        assertEquals(0.25f, mr, 1e-4f)
        assertEquals(0.20f, mg, 1e-4f)
        assertEquals(0.10f, mb, 1e-4f)

        val (sr, _, _) = CompositorEngine.applyBlend(0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, BlendMode.SCREEN)
        assertEquals(0.75f, sr, 1e-4f)

        val (dr, _, _) = CompositorEngine.applyBlend(0.8f, 0.8f, 0.8f, 0.3f, 0.3f, 0.3f, BlendMode.DIFFERENCE)
        assertEquals(0.5f, dr, 1e-4f)
    }

    @Test
    fun packBits_decodesLiteralAndRepeatRuns() {
        // 0xFE (-2) + 0xAA => 3x 0xAA; 0x01 + 0x11 0x22 => 0x11, 0x22
        val encoded = byteArrayOf((-2).toByte(), 0xAA.toByte(), 0x01, 0x11, 0x22)
        val decoded = BinaryReader(encoded).decodePackBits(encoded, 5)
        assertEquals(0xAA.toByte(), decoded[0])
        assertEquals(0xAA.toByte(), decoded[1])
        assertEquals(0xAA.toByte(), decoded[2])
        assertEquals(0x11.toByte(), decoded[3])
        assertEquals(0x22.toByte(), decoded[4])
    }

    @Test
    fun cubeLutParser_samplesIdentityAndCorners() {
        val cube = """
            TITLE "Identity2"
            LUT_3D_SIZE 2
            0 0 0
            1 0 0
            0 1 0
            1 1 0
            0 0 1
            1 0 1
            0 1 1
            1 1 1
        """.trimIndent().toByteArray()
        val lut = CubeLutParser.parse("id.cube", cube).getOrThrow()
        assertEquals(2, lut.size)
        val (r, g, b) = lut.sample(0.25f, 0.5f, 0.75f)
        assertEquals(0.25f, r, 1e-4f)
        assertEquals(0.50f, g, 1e-4f)
        assertEquals(0.75f, b, 1e-4f)
    }

    @Test
    fun actionRunner_marksUnsupportedStepHonestlyAsSkippedFallback() {
        val doc = KromaDocument(
            name = "test.psd",
            width = 16,
            height = 16,
            layers = listOf(LayerNode(name = "Base", kind = LayerKind.RASTER))
        )
        val set = ActionSet(
            name = "Mixed",
            steps = listOf(
                ActionStep(
                    name = "Contrast",
                    eventId = "Lvls",
                    tier = CompatibilityTier.NATIVE_GPU,
                    op = ActionOp.AddContrast(0.2f)
                ),
                ActionStep(
                    name = "Neural",
                    eventId = "NrFl",
                    tier = CompatibilityTier.FALLBACK,
                    op = ActionOp.UnsupportedAdobeStep("NrFl", "Cloud only")
                )
            )
        )
        val res = ActionRunner.executeSet(doc, set)
        assertEquals(ActionStepStatus.EXECUTED, res.updatedSet.steps[0].status)
        assertEquals(ActionStepStatus.SKIPPED_FALLBACK, res.updatedSet.steps[1].status)
        assertTrue(res.document.fallbackNotices.isNotEmpty())
    }

    @Test
    fun aslParser_parsesMultiStyle8BslLibraryAndAllEffects() {
        fun writeUnicode(out: java.io.DataOutputStream, s: String) {
            out.writeInt(s.length)
            for (ch in s) out.writeChar(ch.code)
        }
        fun writeId(out: java.io.DataOutputStream, fourCC: String) {
            out.writeInt(0)
            out.writeBytes(fourCC.padEnd(4, ' ').take(4))
        }
        fun buildStyleEntry(name: String, strokePos: String, strokeSize: Double): ByteArray {
            val eb = java.io.ByteArrayOutputStream()
            val d = java.io.DataOutputStream(eb)
            d.writeInt(16) // descriptor version
            writeUnicode(d, name)
            writeId(d, "null")
            d.writeInt(2) // Nm   + Lefx
            writeId(d, "Nm  "); d.writeBytes("TEXT"); writeUnicode(d, name)
            writeId(d, "Lefx"); d.writeBytes("Objc")
            writeUnicode(d, "LayerFX"); writeId(d, "Lefx")
            d.writeInt(4) // DrSh, IrSh, FrFX, ebbl
            // DrSh
            writeId(d, "DrSh"); d.writeBytes("Objc"); writeUnicode(d, ""); writeId(d, "DrSh")
            d.writeInt(4)
            writeId(d, "enab"); d.writeBytes("bool"); d.writeByte(1)
            writeId(d, "Opct"); d.writeBytes("UntF"); d.writeBytes("#Prc"); d.writeDouble(72.0)
            writeId(d, "Dstn"); d.writeBytes("UntF"); d.writeBytes("#Pxl"); d.writeDouble(18.0)
            writeId(d, "blur"); d.writeBytes("UntF"); d.writeBytes("#Pxl"); d.writeDouble(24.0)
            // IrSh
            writeId(d, "IrSh"); d.writeBytes("Objc"); writeUnicode(d, ""); writeId(d, "IrSh")
            d.writeInt(2)
            writeId(d, "enab"); d.writeBytes("bool"); d.writeByte(1)
            writeId(d, "Opct"); d.writeBytes("UntF"); d.writeBytes("#Prc"); d.writeDouble(40.0)
            // FrFX
            writeId(d, "FrFX"); d.writeBytes("Objc"); writeUnicode(d, ""); writeId(d, "FrFX")
            d.writeInt(3)
            writeId(d, "enab"); d.writeBytes("bool"); d.writeByte(1)
            writeId(d, "Sz  "); d.writeBytes("UntF"); d.writeBytes("#Pxl"); d.writeDouble(strokeSize)
            writeId(d, "Styl"); d.writeBytes("enum"); writeId(d, "FStl"); writeId(d, strokePos)
            // ebbl
            writeId(d, "ebbl"); d.writeBytes("Objc"); writeUnicode(d, ""); writeId(d, "ebbl")
            d.writeInt(2)
            writeId(d, "enab"); d.writeBytes("bool"); d.writeByte(1)
            writeId(d, "dpth"); d.writeBytes("UntF"); d.writeBytes("#Prc"); d.writeDouble(160.0)
            return eb.toByteArray()
        }

        val bos = java.io.ByteArrayOutputStream()
        val out = java.io.DataOutputStream(bos)
        out.writeShort(2) // ASL version
        out.writeBytes("8BSL")
        out.writeShort(3) // subVersion
        out.writeInt(0) // patternLen
        out.writeInt(2) // 2 styles inside one library
        val s1 = buildStyleEntry("Darkroom Shadow", "InsF", 5.0)
        val s2 = buildStyleEntry("Silver Border", "OutF", 9.0)
        out.writeInt(s1.size); out.write(s1)
        out.writeInt(s2.size); out.write(s2)

        val styles = com.example.engine.parser.AslParser.parseLibrary("atelier.asl", bos.toByteArray()).getOrThrow()
        assertEquals(2, styles.size)
        assertEquals("Darkroom Shadow", styles[0].name)
        assertTrue(styles[0].spec.dropShadowEnabled)
        assertEquals(0.72f, styles[0].spec.dropShadowOpacity, 1e-3f)
        assertEquals(18f, styles[0].spec.dropShadowDistancePx, 1e-3f)
        assertTrue(styles[0].spec.innerShadowEnabled)
        assertEquals(com.example.engine.model.StrokePosition.INSIDE, styles[0].spec.strokePosition)
        assertTrue(styles[0].spec.bevelEmbossDeclared)
        assertEquals("Silver Border", styles[1].name)
        assertEquals(9f, styles[1].spec.strokeWidthPx, 1e-3f)
        assertEquals(com.example.engine.model.StrokePosition.OUTSIDE, styles[1].spec.strokePosition)
    }

    @Test
    fun atnParser_parsesMultiActionPackAndExtractsDescriptorParams() {
        fun writeUnicode(out: java.io.DataOutputStream, s: String) {
            out.writeInt(s.length)
            for (ch in s) out.writeChar(ch.code)
        }
        fun writePascal(out: java.io.DataOutputStream, s: String) {
            out.writeInt(s.length)
            out.writeBytes(s)
        }
        fun writeId(out: java.io.DataOutputStream, fourCC: String) {
            out.writeInt(0)
            out.writeBytes(fourCC.padEnd(4, ' ').take(4))
        }

        val bos = java.io.ByteArrayOutputStream()
        val out = java.io.DataOutputStream(bos)
        out.writeInt(16) // ATN v16
        writeUnicode(out, "Film Pack")
        out.writeByte(1) // expanded
        out.writeInt(2) // 2 actions inside pack

        // Action 1: Exposure +0.45 EV + Flip Horizontal
        out.writeShort(0); out.writeByte(0); out.writeByte(0); out.writeShort(0)
        writeUnicode(out, "Brighten")
        out.writeByte(1)
        out.writeInt(2)
        // Step 1: ExpA with descriptor
        out.writeByte(0); out.writeByte(1); out.writeByte(0); out.writeByte(0)
        out.writeBytes("long"); out.writeBytes("ExpA")
        writePascal(out, "Exposure")
        out.writeInt(1) // has descriptor
        writeUnicode(out, ""); writeId(out, "ExpA"); out.writeInt(1)
        writeId(out, "Exps"); out.writeBytes("doub"); out.writeDouble(0.45)
        // Step 2: FlpH
        out.writeByte(0); out.writeByte(1); out.writeByte(0); out.writeByte(0)
        out.writeBytes("long"); out.writeBytes("FlpH")
        writePascal(out, "Flip H")
        out.writeInt(0)

        // Action 2: Invert
        out.writeShort(0); out.writeByte(0); out.writeByte(0); out.writeShort(0)
        writeUnicode(out, "Negative")
        out.writeByte(1)
        out.writeInt(1)
        out.writeByte(0); out.writeByte(1); out.writeByte(0); out.writeByte(0)
        out.writeBytes("long"); out.writeBytes("Invr")
        writePascal(out, "Invert")
        out.writeInt(0)

        val sets = com.example.engine.parser.AtnParser.parseAll("film.atn", bos.toByteArray()).getOrThrow()
        assertEquals(2, sets.size)
        assertEquals(2, sets[0].steps.size)
        val expOp = sets[0].steps[0].op as ActionOp.AddExposure
        assertEquals(0.45f, expOp.ev, 1e-3f)
        assertTrue(sets[0].steps[1].op is ActionOp.FlipLayer)
        assertTrue(sets[1].steps[0].op is ActionOp.SetInvert)
    }

    @Test
    fun fontRepository_extractsStaticTtfUrlFromCss() {
        val css = """
            @font-face {
              font-family: 'Bangers';
              font-style: normal;
              font-weight: 400;
              src: url(https://fonts.gstatic.com/s/bangers/v24/FeVQS0BTqb0h60ACH55Q2A.ttf) format('truetype');
            }
        """.trimIndent()
        val url = com.example.engine.data.FontRepository.extractFontUrlFromCss(css)
        assertEquals("https://fonts.gstatic.com/s/bangers/v24/FeVQS0BTqb0h60ACH55Q2A.ttf", url)
    }

    @Test
    fun selectionEngine_handlesRectEllipseLassoInvertAndExpand() {
        val rect = com.example.engine.model.CanvasSelection(
            shape = com.example.engine.model.SelectionShape.RECT,
            leftNorm = 0.2f, topNorm = 0.2f, rightNorm = 0.6f, bottomNorm = 0.6f
        )
        assertTrue(com.example.engine.retouch.SelectionEngine.contains(rect, 0.4f, 0.4f, 1000, 1000))
        assertTrue(!com.example.engine.retouch.SelectionEngine.contains(rect, 0.1f, 0.1f, 1000, 1000))

        val expanded = rect.copy(expandPx = 120f)
        assertTrue(com.example.engine.retouch.SelectionEngine.contains(expanded, 0.1f, 0.4f, 1000, 1000))

        val inverted = rect.copy(inverted = true)
        assertTrue(!com.example.engine.retouch.SelectionEngine.contains(inverted, 0.4f, 0.4f, 1000, 1000))
        assertTrue(com.example.engine.retouch.SelectionEngine.contains(inverted, 0.05f, 0.05f, 1000, 1000))

        val ellipse = com.example.engine.model.CanvasSelection(
            shape = com.example.engine.model.SelectionShape.ELLIPSE,
            leftNorm = 0.2f, topNorm = 0.2f, rightNorm = 0.8f, bottomNorm = 0.8f
        )
        assertTrue(com.example.engine.retouch.SelectionEngine.contains(ellipse, 0.5f, 0.5f, 1000, 1000))
        assertTrue(!com.example.engine.retouch.SelectionEngine.contains(ellipse, 0.22f, 0.22f, 1000, 1000))

        val triangle = com.example.engine.model.CanvasSelection(
            shape = com.example.engine.model.SelectionShape.LASSO,
            polygonNorm = listOf(0.5f to 0.1f, 0.9f to 0.9f, 0.1f to 0.9f)
        )
        assertTrue(com.example.engine.retouch.SelectionEngine.contains(triangle, 0.5f, 0.6f, 1000, 1000))
        assertTrue(!com.example.engine.retouch.SelectionEngine.contains(triangle, 0.1f, 0.1f, 1000, 1000))
    }

    @Test
    fun selectionEngine_anchoredZoomAndLongImageScalePreserveReadability() {
        // When zooming 2x around point (100, 50) from origin pan (0, 0), pan shifts by (-100, -50) so anchor stays fixed
        val (px, py) = com.example.engine.retouch.SelectionEngine.computeAnchoredZoomPan(
            currentPanX = 0f, currentPanY = 0f,
            currentZoom = 1f, nextZoom = 2f,
            centroidOffsetFromCenterX = 100f, centroidOffsetFromCenterY = 50f,
            panDeltaX = 0f, panDeltaY = 0f
        )
        assertEquals(-100f, px, 1e-3f)
        assertEquals(-50f, py, 1e-3f)

        // Tall 800x8000 webtoon strip should keep width much sharper than naive 960/8000 = 0.12
        val scale = com.example.engine.retouch.SelectionEngine.computeSmartPreviewScale(800, 8000)
        assertTrue("Expected smart webtoon scale > 0.5, got $scale", scale > 0.5f)
        assertTrue("Expected smart webtoon scale <= 1.0, got $scale", scale <= 1.0f)

        // Rotation snapping & normalization
        assertEquals(0f, com.example.engine.retouch.SelectionEngine.snapCanvasRotation(2.1f).first, 1e-3f)
        assertTrue(com.example.engine.retouch.SelectionEngine.snapCanvasRotation(2.1f).second)
        assertEquals(90f, com.example.engine.retouch.SelectionEngine.snapCanvasRotation(88.2f).first, 1e-3f)
        assertEquals(-90f, com.example.engine.retouch.SelectionEngine.snapCanvasRotation(270f).first, 1e-3f)
        assertEquals(180f, com.example.engine.retouch.SelectionEngine.snapCanvasRotation(-179f).first, 1e-3f)

        // Forward + inverse rotation round-trip preserves exact drawing coordinates at any angle
        val (rx, ry) = com.example.engine.retouch.SelectionEngine.rotatePoint(180f, 90f, 100f, 100f, 47f)
        val (ux, uy) = com.example.engine.retouch.SelectionEngine.rotatePoint(rx, ry, 100f, 100f, -47f)
        assertEquals(180f, ux, 1e-2f)
        assertEquals(90f, uy, 1e-2f)

        // Anchored 90° rotation around center keeps zero pan fixed and rotates off-center pan accurately
        val (rotPanX, rotPanY) = com.example.engine.retouch.SelectionEngine.computeAnchoredTransformPan(
            currentPanX = 100f, currentPanY = 0f,
            currentZoom = 1f, nextZoom = 1f,
            rotationDeltaDeg = 90f,
            centroidOffsetFromCenterX = 0f, centroidOffsetFromCenterY = 0f,
            panDeltaX = 0f, panDeltaY = 0f
        )
        assertEquals(0f, rotPanX, 1e-2f)
        assertEquals(100f, rotPanY, 1e-2f)

        // Expanded built-in brush catalog contains >= 25 distinct brushes across multiple categories
        val builtIns = com.example.engine.data.StudioPresets.builtInBrushes()
        assertTrue("Expected >= 25 built-in brushes, got ${builtIns.size}", builtIns.size >= 25)
        assertEquals(builtIns.size, builtIns.map { it.id }.distinct().size)
        assertTrue(builtIns.map { it.category }.distinct().size >= 5)
    }

    @Test
    fun textTransformMatrix_forwardInverseAndRotatedHandlesStaySynced() {
        val angles = listOf(0f, 45f, 90f, -135f)
        val halfW = 120f
        val halfH = 40f
        for (deg in angles) {
            val m = com.example.engine.model.TextTransformMatrix(
                centerX = 320f,
                centerY = 480f,
                rotationDeg = deg,
                scaleX = 1.5f,
                scaleY = 0.8f
            )
            // Forward -> Inverse round-trip for every corner
            val corners = m.cornerPoints(halfW, halfH)
            assertEquals(4, corners.size)
            for ((sx, sy) in corners) {
                val (lx, ly) = m.screenToLocal(sx, sy)
                assertEquals(halfW, kotlin.math.abs(lx), 0.15f)
                assertEquals(halfH, kotlin.math.abs(ly), 0.15f)
            }
            // Rotate handle sits directly above center along rotated -Y axis
            val rotPt = m.rotateHandlePoint(halfH, stemLenPx = 38f)
            val (rotRx, rotRy) = m.screenToRotatedLocal(rotPt.first, rotPt.second)
            assertEquals(0f, rotRx, 0.15f)
            assertEquals(-(halfH * 0.8f + 38f), rotRy, 0.15f)

            // Hit-testing finds exact handles at every rotation
            assertEquals(
                com.example.engine.model.TextTransformHandle.ROTATE,
                m.hitTestHandle(rotPt.first, rotPt.second, halfW, halfH, 38f, 24f, 26f, 12f)
            )
            assertEquals(
                com.example.engine.model.TextTransformHandle.CORNER_BR,
                m.hitTestHandle(corners[2].first, corners[2].second, halfW, halfH, 38f, 24f, 26f, 12f)
            )
            assertEquals(
                com.example.engine.model.TextTransformHandle.MOVE,
                m.hitTestHandle(320f, 480f, halfW, halfH, 38f, 24f, 26f, 12f)
            )
            assertEquals(
                com.example.engine.model.TextTransformHandle.NONE,
                m.hitTestHandle(50f, 50f, halfW, halfH, 38f, 24f, 26f, 12f)
            )
        }
    }

    @Test
    fun textTransformMatrix_cornerResizeHonorsAspectLockAndFreeTransformAtZooms() {
        // Test at zoom 50% (halfW=60) and zoom 200% (halfW=240)
        for (zoom in listOf(0.5f, 1.0f, 2.0f)) {
            val hw = 120f * zoom
            val hh = 40f * zoom
            val m = com.example.engine.model.TextTransformMatrix(400f, 500f, rotationDeg = 45f, scaleX = 1f, scaleY = 1f)
            val brStart = m.cornerPoints(hw, hh)[2]
            val brDouble = m.rotatedLocalToScreen(hw * 2f, hh * 2f)

            val (lockedSX, lockedSY) = com.example.engine.model.TextTransformMatrix.computeCornerResize(
                pivotX = 400f, pivotY = 500f, rotationDeg = 45f,
                startScaleX = 1f, startScaleY = 1f,
                unscaledHalfW = hw, unscaledHalfH = hh,
                startTouchX = brStart.first, startTouchY = brStart.second,
                curTouchX = brDouble.first, curTouchY = brDouble.second,
                lockAspect = true
            )
            assertEquals(2.0f, lockedSX, 0.02f)
            assertEquals(2.0f, lockedSY, 0.02f)

            // Free transform stretches X without changing Y
            val brWide = m.rotatedLocalToScreen(hw * 1.8f, hh)
            val (freeSX, freeSY) = com.example.engine.model.TextTransformMatrix.computeCornerResize(
                pivotX = 400f, pivotY = 500f, rotationDeg = 45f,
                startScaleX = 1f, startScaleY = 1f,
                unscaledHalfW = hw, unscaledHalfH = hh,
                startTouchX = brStart.first, startTouchY = brStart.second,
                curTouchX = brWide.first, curTouchY = brWide.second,
                lockAspect = false
            )
            assertEquals(1.8f, freeSX, 0.05f)
            assertEquals(1.0f, freeSY, 0.05f)
        }
    }

    @Test
    fun canvasViewportTransform_syncsCoordinatesAcrossPanAndZoom() {
        val vt50 = com.example.engine.model.CanvasViewportTransform(
            docLeft = 180f, docTop = 240f, docWidthPx = 400f, docHeightPx = 600f,
            fitScale = 1f, zoom = 0.5f, panX = 20f, panY = -10f,
            viewportWidthPx = 800f, viewportHeightPx = 1200f, docPixelWidth = 800, docPixelHeight = 1200
        )
        val (sx, sy) = vt50.normToScreen(0.35f, 0.72f)
        val (nx, ny) = vt50.screenToNorm(sx, sy)
        assertEquals(0.35f, nx, 1e-4f)
        assertEquals(0.72f, ny, 1e-4f)

        val vt200 = vt50.copy(docLeft = -200f, docTop = -300f, docWidthPx = 1600f, docHeightPx = 2400f, zoom = 2.0f)
        val (sx2, sy2) = vt200.normToScreen(0.62f, 0.18f)
        val (nx2, ny2) = vt200.screenToNorm(sx2, sy2)
        assertEquals(0.62f, nx2, 1e-4f)
        assertEquals(0.18f, ny2, 1e-4f)
    }

    @Test
    fun canvasViewportFitScale_accountsForRotatedDocumentBounds() {
        val fitAtZero = com.example.engine.model.CanvasViewportTransform.fitScale(
            viewportWidth = 400f,
            viewportHeight = 800f,
            documentWidth = 800f,
            documentHeight = 1200f,
            rotationDeg = 0f,
            paddingPx = 20f
        )
        val fitAtNinety = com.example.engine.model.CanvasViewportTransform.fitScale(
            viewportWidth = 400f,
            viewportHeight = 800f,
            documentWidth = 800f,
            documentHeight = 1200f,
            rotationDeg = 90f,
            paddingPx = 20f
        )

        assertTrue(fitAtNinety < fitAtZero)
        listOf(0f, 45f, 90f, 135f).forEach { rotation ->
            val fit = com.example.engine.model.CanvasViewportTransform.fitScale(
                viewportWidth = 400f,
                viewportHeight = 800f,
                documentWidth = 800f,
                documentHeight = 1200f,
                rotationDeg = rotation,
                paddingPx = 20f
            )
            val (rotatedWidth, rotatedHeight) =
                com.example.engine.model.CanvasViewportTransform.rotatedBounds(
                    width = 800f * fit,
                    height = 1200f * fit,
                    rotationDeg = rotation
                )

            assertTrue("$rotation° width exceeds viewport: $rotatedWidth", rotatedWidth <= 360.1f)
            assertTrue("$rotation° height exceeds viewport: $rotatedHeight", rotatedHeight <= 760.1f)
        }
    }

    @Test
    fun canvasViewportPan_clampsToRotatedCanvasBounds() {
        val viewportWidth = 400f
        val viewportHeight = 800f
        val documentWidth = 800f
        val documentHeight = 1200f
        val rotation = 45f
        val fit = com.example.engine.model.CanvasViewportTransform.fitScale(
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            documentWidth = documentWidth,
            documentHeight = documentHeight,
            rotationDeg = rotation,
            paddingPx = 20f
        )

        val fitPan = com.example.engine.model.CanvasViewportTransform.clampPan(
            panX = 90f,
            panY = -120f,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            documentWidth = documentWidth,
            documentHeight = documentHeight,
            fitScale = fit,
            zoom = 1f,
            rotationDeg = rotation
        )
        assertEquals(0f, fitPan.first, 0.01f)
        assertEquals(0f, fitPan.second, 0.01f)

        val zoomedPan = com.example.engine.model.CanvasViewportTransform.clampPan(
            panX = 1000f,
            panY = -1000f,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            documentWidth = documentWidth,
            documentHeight = documentHeight,
            fitScale = fit,
            zoom = 2f,
            rotationDeg = rotation
        )
        assertEquals(160f, zoomedPan.first, 0.1f)
        assertEquals(0f, zoomedPan.second, 0.01f)
    }

    @Test
    fun textBoxState_layerDisplayNameMatchesTextContent() {
        val ts = com.example.engine.model.TextBoxState(text = "  Halo Dunia\nBaris kedua  ")
        assertEquals("Halo Dunia", ts.layerDisplayName())
        val empty = com.example.engine.model.TextBoxState(text = "   ")
        assertEquals("Teks", empty.layerDisplayName())
    }

    @Test
    fun atnWriter_exportsGenuineBinaryV16RoundTripAndReportsSkippedOps() {
        val set = ActionSet(
            name = "Portrait Pack",
            folderName = "Studio",
            steps = listOf(
                ActionStep(name = "Exposure", eventId = "ExpA", tier = CompatibilityTier.NATIVE_GPU, op = ActionOp.AddExposure(0.35f)),
                ActionStep(name = "Contrast", eventId = "BrgC", tier = CompatibilityTier.NATIVE_GPU, op = ActionOp.AddContrast(0.2f)),
                ActionStep(name = "Flip H", eventId = "FlpH", tier = CompatibilityTier.NATIVE_GPU, op = ActionOp.FlipLayer(true)),
                ActionStep(name = "Unsupported", eventId = "NrFl", tier = CompatibilityTier.FALLBACK, op = ActionOp.UnsupportedAdobeStep("NrFl", "Cloud only"))
            )
        )
        val report = com.example.engine.parser.AtnAslWriter.exportAtn("Studio", listOf(set))
        assertTrue("ATN bytes should be non-empty binary", report.bytes.size > 20)
        assertEquals(3, report.exportedCount)
        assertTrue("Expected unsupported step reported in skippedItems", report.skippedItems.isNotEmpty())

        val reparsed = com.example.engine.parser.AtnParser.parseAll("roundtrip.atn", report.bytes).getOrThrow()
        assertEquals(1, reparsed.size)
        assertEquals(3, reparsed[0].steps.size)
        assertEquals(0.35f, (reparsed[0].steps[0].op as ActionOp.AddExposure).ev, 1e-2f)
        assertTrue(reparsed[0].steps[2].op is ActionOp.FlipLayer)
    }

    @Test
    fun aslWriter_exportsGenuine8BslRoundTripAcrossEffects() {
        val spec = com.example.engine.model.LayerStyleSpec(
            dropShadowEnabled = true,
            dropShadowOpacity = 0.65f,
            dropShadowDistancePx = 14f,
            dropShadowBlurPx = 22f,
            innerShadowEnabled = true,
            outerGlowEnabled = true,
            innerGlowEnabled = true,
            colorOverlayEnabled = true,
            gradientOverlayEnabled = true,
            satinEnabled = true,
            strokeEnabled = true,
            strokeWidthPx = 6f,
            strokePosition = com.example.engine.model.StrokePosition.INSIDE,
            bevelEmbossDeclared = true
        )
        val preset = com.example.engine.model.ImportedLayerStyle(
            id = "st_rt",
            name = "Atelier Gold",
            sourceFile = "Test",
            spec = spec
        )
        val report = com.example.engine.parser.AtnAslWriter.exportAsl(listOf(preset))
        assertEquals(1, report.exportedCount)
        val parsed = com.example.engine.parser.AslParser.parseLibrary("gold.asl", report.bytes).getOrThrow()
        assertEquals(1, parsed.size)
        val ps = parsed[0].spec
        assertEquals("Atelier Gold", parsed[0].name)
        assertTrue(ps.dropShadowEnabled && ps.innerShadowEnabled && ps.outerGlowEnabled && ps.innerGlowEnabled)
        assertTrue(ps.colorOverlayEnabled && ps.gradientOverlayEnabled && ps.satinEnabled && ps.strokeEnabled && ps.bevelEmbossDeclared)
        assertEquals(6f, ps.strokeWidthPx, 1e-2f)
        assertEquals(com.example.engine.model.StrokePosition.INSIDE, ps.strokePosition)
    }

    @Test
    fun contourCurve_evaluatesEndpointsAndCurves() {
        assertEquals(0f, com.example.engine.model.ContourCurve.LINEAR.evaluate(0f), 1e-4f)
        assertEquals(1f, com.example.engine.model.ContourCurve.LINEAR.evaluate(1f), 1e-4f)
        assertEquals(1f, com.example.engine.model.ContourCurve.CONE.evaluate(0.5f), 1e-4f)
        assertEquals(0f, com.example.engine.model.ContourCurve.CONE.evaluate(1f), 1e-4f)
        assertTrue(com.example.engine.model.ContourCurve.GAUSSIAN.evaluate(0.5f) > 0.9f)
    }

    @Test
    fun actionRunner_supportsFromStepRenameDeleteAndApplyStyleWithHonestReport() {
        val style = com.example.engine.model.LayerStyleSpec(dropShadowEnabled = true, strokeEnabled = true, strokeWidthPx = 4f)
        val doc = KromaDocument(
            name = "doc.psd",
            width = 32,
            height = 32,
            layers = listOf(LayerNode(id = "l1", name = "Base", kind = LayerKind.RASTER))
        )
        val set = ActionSet(
            name = "Workflow",
            steps = listOf(
                ActionStep(id = "s1", name = "Add Layer", eventId = "Mk  ", tier = CompatibilityTier.NATIVE_GPU, op = ActionOp.AddBlankLayer("Top")),
                ActionStep(id = "s2", name = "Rename", eventId = "setd", tier = CompatibilityTier.NATIVE_GPU, op = ActionOp.RenameLayer("FX Target")),
                ActionStep(id = "s3", name = "Apply Style", eventId = "setd", tier = CompatibilityTier.NATIVE_GPU, op = ActionOp.ApplyLayerStyle("Gold", style))
            )
        )
        val res = ActionRunner.executeSet(doc, set, fromStepId = "s1")
        assertEquals(3, res.report.executedSteps.size)
        assertEquals(2, res.document.layers.size)
        assertEquals("FX Target", res.document.layers.last().name)
        assertTrue(res.document.layers.last().style.dropShadowEnabled)
        assertTrue(res.document.layers.last().style.strokeEnabled)

        // Running from s2 on a fresh 1-layer doc skips s1
        val resFrom2 = ActionRunner.executeSet(doc, set, fromStepId = "s2")
        assertEquals(2, resFrom2.report.executedSteps.size)
        assertEquals(1, resFrom2.document.layers.size)
        assertEquals("FX Target", resFrom2.document.layers[0].name)
    }

    @Test
    fun abrWriter_exportsGenuineBinaryV2RoundTripAndReportsScatter() {
        val brushes = listOf(
            com.example.engine.model.BrushTipPreset(
                id = "b1",
                name = "Ink Liner",
                diameterPx = 18f,
                hardness = 0.9f,
                spacing = 0.08f,
                opacity = 1.0f,
                scatter = 0f
            ),
            com.example.engine.model.BrushTipPreset(
                id = "b2",
                name = "Charcoal Spray",
                diameterPx = 64f,
                hardness = 0.3f,
                spacing = 0.22f,
                opacity = 0.7f,
                scatter = 0.35f
            )
        )
        val report = com.example.engine.parser.AbrWriter.exportAbr(brushes)
        assertEquals(2, report.exportedCount)
        assertTrue("Expected scatter warning in skippedItems", report.skippedItems.any { it.contains("Charcoal Spray") })

        val parsed = com.example.engine.parser.AbrParser.parse("pack.abr", report.bytes).getOrThrow()
        assertEquals(2, parsed.size)
        assertEquals("Ink Liner", parsed[0].name)
        assertEquals(18f, parsed[0].diameterPx, 1e-2f)
        assertEquals(0.9f, parsed[0].hardness, 1e-2f)
        assertEquals(0.08f, parsed[0].spacing, 1e-2f)
        assertEquals("Charcoal Spray", parsed[1].name)
        assertEquals(64f, parsed[1].diameterPx, 1e-2f)
        assertEquals(0.3f, parsed[1].hardness, 1e-2f)
        assertEquals(0.22f, parsed[1].spacing, 1e-2f)
    }
}
