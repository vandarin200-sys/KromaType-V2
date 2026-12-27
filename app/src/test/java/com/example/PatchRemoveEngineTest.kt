package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.model.ActionOp
import com.example.engine.model.ActionSet
import com.example.engine.model.ActionStep
import com.example.engine.model.ActionStepStatus
import com.example.engine.model.CanvasSelection
import com.example.engine.model.CompatibilityTier
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.model.SelectionShape
import com.example.engine.retouch.PatchRemoveEngine
import com.example.engine.shader.ActionRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PatchRemoveEngineTest {

    @Test
    fun removeSmallStrokeKeepsFullDocumentAndUnmaskedPixelsUnchanged() {
        val source = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.rgb(42, 116, 174))
        for (y in 251..257) {
            for (x in 251..257) {
                source.setPixel(x, y, Color.rgb(232, 34, 24))
            }
        }

        val output = PatchRemoveEngine.removeMaskedRegionWithReport(
            source = source,
            maskPointsNorm = listOf(246f / 511f to 254f / 511f, 262f / 511f to 254f / 511f),
            brushRadiusNorm = 8f / 512f,
            featherPx = 2
        )
        val result = output.bitmap

        assertEquals(512, result.width)
        assertEquals(512, result.height)
        assertEquals(Color.rgb(232, 34, 24), source.getPixel(254, 254))
        assertEquals(Color.rgb(42, 116, 174), result.getPixel(20, 20))
        assertTrue(
            "The selected object should be replaced; got ${Color.red(result.getPixel(254, 254))}, " +
                "${Color.green(result.getPixel(254, 254))}, ${Color.blue(result.getPixel(254, 254))}; " +
                "analysis=${output.analysis.sampleCount}/${output.analysis.summaryLabel}",
            Color.red(result.getPixel(254, 254)) < 120
        )

        if (result !== source) result.recycle()
        source.recycle()
    }

    @Test
    fun removeWatermarkAcrossComicBorder_preservesSharpEdgeAndWhiteGutter() {
        val w = 160
        val h = 120
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        // Draw comic panel: textured brown wood on top, crisp black border, pure white gutter below
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = when {
                    y < 60 -> {
                        val grain = ((x / 4 + y / 3) % 3 - 1) * 6
                        Color.rgb(
                            (92 + grain).coerceIn(0, 255),
                            (62 + grain).coerceIn(0, 255),
                            (42 + grain).coerceIn(0, 255)
                        )
                    }
                    y in 60..62 -> Color.rgb(18, 18, 18) // sharp panel border
                    else -> Color.rgb(255, 255, 255) // pure white gutter
                }
                bmp.setPixel(x, y, c)
            }
        }

        // Paint black watermark banner with white inner letters spanning right across the panel edge
        for (y in 46..74) {
            for (x in 48..112) {
                val isText = (y in 56..63) && ((x / 4) % 2 == 0)
                bmp.setPixel(x, y, if (isText) Color.WHITE else Color.rgb(14, 14, 14))
            }
        }

        // User paints a horizontal mask stroke covering the watermark
        val stroke = (48..112 step 4).map { x -> x.toFloat() / (w - 1) to 60f / (h - 1) }

        val startMs = System.currentTimeMillis()
        val out = PatchRemoveEngine.removeMaskedRegionWithReport(
            source = bmp,
            maskPointsNorm = stroke,
            brushRadiusNorm = 16f / h.toFloat(),
            featherPx = 6
        )
        val elapsedMs = System.currentTimeMillis() - startMs
        val res = out.bitmap

        assertTrue("Inpainting took too long: ${elapsedMs}ms", elapsedMs < 8_000L)
        assertTrue(
            "Expected edge-aware summary label, got '${out.analysis.summaryLabel}'",
            out.analysis.summaryLabel.isNotBlank()
        )

        // Check bottom gutter stays crisp white (no brown fog smear)
        var whiteGutterPass = 0
        var whiteGutterTotal = 0
        for (y in 68..74) {
            for (x in 56..104) {
                whiteGutterTotal++
                val p = res.getPixel(x, y)
                if (Color.red(p) >= 240 && Color.green(p) >= 240 && Color.blue(p) >= 240) {
                    whiteGutterPass++
                }
            }
        }
        val whiteRatio = whiteGutterPass.toFloat() / whiteGutterTotal.toFloat()
        assertTrue(
            "Bottom white gutter smeared! Only ${(whiteRatio * 100).toInt()}% pure white",
            whiteRatio >= 0.85f
        )

        // Check top wood artwork stays warm brown (no white smear upward)
        var brownTopPass = 0
        var brownTopTotal = 0
        for (y in 46..54) {
            for (x in 56..104) {
                brownTopTotal++
                val p = res.getPixel(x, y)
                val r = Color.red(p)
                val g = Color.green(p)
                val b = Color.blue(p)
                if (r in 70..120 && g in 40..90 && b in 22..70 && r > b) {
                    brownTopPass++
                }
            }
        }
        val brownRatio = brownTopPass.toFloat() / brownTopTotal.toFloat()
        assertTrue(
            "Top brown panel smeared or darkened! Only ${(brownRatio * 100).toInt()}% matched wood tone",
            brownRatio >= 0.85f
        )

        // Check the sharp horizontal panel border line extends cleanly across the hole
        var darkBorderHits = 0
        for (x in 56..104) {
            var columnHasBorder = false
            for (y in 58..64) {
                val p = res.getPixel(x, y)
                if (Color.red(p) < 60 && Color.green(p) < 60 && Color.blue(p) < 60) {
                    columnHasBorder = true
                    break
                }
            }
            if (columnHasBorder) darkBorderHits++
        }
        val borderRatio = darkBorderHits.toFloat() / (104 - 56 + 1)
        assertTrue(
            "Sharp comic panel border was lost! Only ${(borderRatio * 100).toInt()}% restored",
            borderRatio >= 0.80f
        )

        bmp.recycle()
        res.recycle()
    }

    @Test
    fun removeWatermarkTouchingLeftImageEdge_preservesCrispGutterAndNoCrash() {
        val w = 140
        val h = 110
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) {
            for (x in 0 until w) {
                bmp.setPixel(
                    x, y, when {
                        y < 54 -> Color.rgb(88, 58, 38)
                        y in 54..56 -> Color.rgb(16, 16, 16)
                        else -> Color.rgb(255, 255, 255)
                    }
                )
            }
        }
        // Watermark right at left image edge (x = 0..46)
        for (y in 42..68) {
            for (x in 0..46) {
                bmp.setPixel(x, y, if (y in 50..59 && x % 5 == 0) Color.WHITE else Color.rgb(12, 12, 12))
            }
        }
        val stroke = (0..46 step 4).map { x -> x.toFloat() / (w - 1) to 55f / (h - 1) }
        val res = PatchRemoveEngine.removeMaskedRegionWithReport(
            source = bmp,
            maskPointsNorm = stroke,
            brushRadiusNorm = 15f / h.toFloat(),
            featherPx = 6
        ).bitmap

        var whitePass = 0
        var total = 0
        for (y in 62..68) {
            for (x in 0..40) {
                total++
                val p = res.getPixel(x, y)
                if (Color.red(p) >= 240 && Color.green(p) >= 240 && Color.blue(p) >= 240) whitePass++
            }
        }
        val whiteRatio = whitePass.toFloat() / total.toFloat()
        assertTrue(
            "Left-edge gutter smeared! Only ${(whiteRatio * 100).toInt()}% pure white",
            whiteRatio >= 0.85f
        )

        var brownPass = 0
        var brownTotal = 0
        for (y in 42..50) {
            for (x in 0..40) {
                brownTotal++
                val p = res.getPixel(x, y)
                if (Color.red(p) in 68..112 && Color.green(p) in 38..80 && Color.blue(p) in 20..58) {
                    brownPass++
                }
            }
        }
        val brownRatio = brownPass.toFloat() / brownTotal.toFloat()
        assertTrue(
            "Left-edge top panel smeared! Only ${(brownRatio * 100).toInt()}% brown",
            brownRatio >= 0.85f
        )

        bmp.recycle()
        res.recycle()
    }

    @Test
    fun removeWatermarkOverShadowAndFlatArm_staysSmoothWithoutStipplingOrJaggedBorder() {
        val w = 180
        val h = 130
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        // Mimic the user's exact comic scene:
        // - Top-left/mid: dark charcoal shadow under logs
        // - Right: smooth flat cel-shaded brown arm
        // - Bottom: razor-straight pure white comic gutter (#FFFFFF)
        // - Left edge: slight grey-blue background strip
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = when {
                    y > 82 -> Color.rgb(255, 255, 255) // pure white gutter
                    y in 80..82 -> Color.rgb(18, 18, 18) // sharp straight panel border
                    x < 22 -> Color.rgb(66, 74, 80) // blue-grey bg
                    x < 96 -> {
                        val woodGrain = if (y < 52) (((x / 3 + y / 2) % 3) - 1) * 14 else 0
                        Color.rgb(
                            (22 + maxOf(0, woodGrain)).coerceIn(0, 255),
                            (24 + maxOf(0, woodGrain / 2)).coerceIn(0, 255),
                            (26 + maxOf(0, woodGrain / 3)).coerceIn(0, 255)
                        )
                    }
                    else -> Color.rgb(98, 78, 68) // flat cel-shaded brown arm
                }
                bmp.setPixel(x, y, c)
            }
        }

        // Paint black watermark banner crossing blue-grey, dark shadow, flat brown arm, and white gutter
        for (y in 62..96) {
            for (x in 0..136) {
                val isText = y in 72..84 && ((x / 5) % 2 == 0)
                bmp.setPixel(x, y, if (isText) Color.WHITE else Color.rgb(12, 12, 12))
            }
        }

        val stroke = (0..136 step 4).map { x -> x.toFloat() / (w - 1) to 79f / (h - 1) }
        val startMs = System.currentTimeMillis()
        val res = PatchRemoveEngine.removeMaskedRegionWithReport(
            source = bmp,
            maskPointsNorm = stroke,
            brushRadiusNorm = 18f / h.toFloat(),
            featherPx = 6
        ).bitmap
        val elapsedMs = System.currentTimeMillis() - startMs

        assertTrue("Expected fast execution, took ${elapsedMs}ms", elapsedMs < 8_000L)

        // 1. White gutter below border must be 100% pure crisp white with zero black overhangs/staircases
        var pureWhite = 0
        var whiteTotal = 0
        for (y in 85..96) {
            for (x in 0..132) {
                whiteTotal++
                val p = res.getPixel(x, y)
                if (Color.red(p) >= 248 && Color.green(p) >= 248 && Color.blue(p) >= 248) pureWhite++
            }
        }
        val whiteRatio = pureWhite.toFloat() / whiteTotal
        assertTrue(
            "White gutter had jagged dark overhangs or smear! Only ${(whiteRatio * 100).toInt()}% pure white",
            whiteRatio >= 0.98f
        )

        // 2. Flat brown arm interior must stay smooth warm brown with ZERO dark stippled checkerboard noise
        var stippleJumps = 0
        var brownChecks = 0
        var brownMatch = 0
        for (y in 64..77) {
            for (x in 104..130) {
                val p = res.getPixel(x, y)
                val pr = Color.red(p); val pg = Color.green(p); val pb = Color.blue(p)
                brownChecks++
                if (pr in 72..120 && pg in 54..98 && pb in 44..88) brownMatch++
                val pR = res.getPixel(x + 1, y)
                val jump = kotlin.math.abs(pr - Color.red(pR)) +
                    kotlin.math.abs(pg - Color.green(pR)) +
                    kotlin.math.abs(pb - Color.blue(pR))
                if (jump > 45) stippleJumps++
            }
        }
        val brownRatio = brownMatch.toFloat() / brownChecks
        assertTrue(
            "Flat brown arm lost its tone! Only ${(brownRatio * 100).toInt()}% matched",
            brownRatio >= 0.85f
        )
        assertTrue(
            "Detected checkerboard stipple noise in flat brown arm ($stippleJumps sharp jumps)!",
            stippleJumps <= 6
        )

        // 3. Dark shadow area on left must remain dark (no white gutter leaking upward!)
        var shadowWhiteLeak = 0
        for (y in 64..77) {
            for (x in 28..86) {
                val p = res.getPixel(x, y)
                val lum = 0.299f * Color.red(p) + 0.587f * Color.green(p) + 0.114f * Color.blue(p)
                if (lum > 180f) shadowWhiteLeak++
            }
        }
        assertTrue(
            "White gutter leaked upward into dark shadow ($shadowWhiteLeak bright pixels)!",
            shadowWhiteLeak == 0
        )

        bmp.recycle()
        res.recycle()
    }

    @Test
    fun removeBlobOverBrokenComicLine_reconstructsContinuousInkLineWithoutAi() {
        val w = 140
        val h = 110
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        // Warm beige comic panel with a clean 2px dark diagonal ink line running top-left to bottom-right
        for (y in 0 until h) {
            for (x in 0 until w) {
                val distToLine = kotlin.math.abs((y - 20f) - (x - 20f) * 0.65f)
                val c = if (distToLine <= 1.25f) Color.rgb(18, 18, 22) else Color.rgb(225, 206, 182)
                bmp.setPixel(x, y, c)
            }
        }

        // Cover the middle of the ink line with a solid red/dark watermark sticker
        val cx = 70
        val cy = 53
        for (y in cy - 12..cy + 12) {
            for (x in cx - 14..cx + 14) {
                bmp.setPixel(x, y, Color.rgb(180, 42, 42))
            }
        }

        val maskStroke = listOf(
            (cx - 8).toFloat() / (w - 1) to (cy - 4).toFloat() / (h - 1),
            cx.toFloat() / (w - 1) to cy.toFloat() / (h - 1),
            (cx + 8).toFloat() / (w - 1) to (cy + 4).toFloat() / (h - 1)
        )
        val out = PatchRemoveEngine.removeMaskedRegionWithReport(
            source = bmp,
            maskPointsNorm = maskStroke,
            brushRadiusNorm = 21f / h.toFloat(),
            featherPx = 6
        )
        val res = out.bitmap

        // Verify the sticker red is completely gone
        var remainingRed = 0
        for (y in cy - 12..cy + 12) {
            for (x in cx - 14..cx + 14) {
                val p = res.getPixel(x, y)
                if (Color.red(p) > 150 && Color.green(p) < 80 && Color.blue(p) < 80) remainingRed++
            }
        }
        assertTrue("Sticker red remained after removal: $remainingRed px", remainingRed == 0)

        // Verify our offline contour imagination reconnected the dark ink line right through the center
        var lineHits = 0
        val sampleXs = (cx - 10)..(cx + 10)
        for (x in sampleXs) {
            val expectedY = (20f + (x - 20f) * 0.65f).toInt()
            var foundDark = false
            for (dy in -3..3) {
                val p = res.getPixel(x, (expectedY + dy).coerceIn(0, h - 1))
                val lum = 0.299f * Color.red(p) + 0.587f * Color.green(p) + 0.114f * Color.blue(p)
                if (lum < 85f) {
                    foundDark = true
                    break
                }
            }
            if (foundDark) lineHits++
        }
        val ratio = lineHits.toFloat() / sampleXs.count()
        assertTrue(
            "Expected offline contour engine to bridge broken ink line! Only ${(ratio * 100).toInt()}% connected (tag=${out.analysis.summaryLabel})",
            ratio >= 0.70f
        )

        bmp.recycle()
        res.recycle()
    }

    @Test
    fun removeWideWatermarkBanner_staysCleanAcrossMultipleRegionsAndBorder() {
        val w = 320
        val h = 160
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        // Wide comic scene spanning 3 distinct regions (blue-grey, dark brown wood, warm skin/arm) + straight white gutter
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = when {
                    y > 106 -> Color.rgb(255, 255, 255)
                    y in 103..106 -> Color.rgb(16, 16, 16)
                    x < 85 -> Color.rgb(70, 82, 92)
                    x in 85..87 || x in 205..207 -> Color.rgb(18, 18, 18) // vertical ink dividers!
                    x < 205 -> Color.rgb(88, 60, 44)
                    else -> Color.rgb(142, 112, 94)
                }
                bmp.setPixel(x, y, c)
            }
        }

        // Wide horizontal watermark spanning 220px across all 3 regions and the panel border
        for (y in 80..124) {
            for (x in 44..264) {
                val isText = y in 94..108 && ((x / 6) % 2 == 0)
                bmp.setPixel(x, y, if (isText) Color.WHITE else Color.rgb(14, 14, 14))
            }
        }

        val stroke = (50..258 step 6).map { x -> x.toFloat() / (w - 1) to 102f / (h - 1) }
        val startMs = System.currentTimeMillis()
        val out = PatchRemoveEngine.removeMaskedRegionWithReport(
            source = bmp,
            maskPointsNorm = stroke,
            brushRadiusNorm = 24f / h.toFloat(),
            featherPx = 6
        )
        val elapsedMs = System.currentTimeMillis() - startMs
        val res = out.bitmap

        assertTrue("Wide removal took too long: ${elapsedMs}ms", elapsedMs < 8_000L)

        // 1. White gutter across full 220px span stays pure crisp white
        var whiteOk = 0
        var whiteTot = 0
        for (y in 110..122) {
            for (x in 52..256) {
                whiteTot++
                val p = res.getPixel(x, y)
                if (Color.red(p) >= 248 && Color.green(p) >= 248 && Color.blue(p) >= 248) whiteOk++
            }
        }
        assertTrue(
            "Wide gutter smeared! Only ${(whiteOk * 100f / whiteTot).toInt()}% pure white",
            whiteOk.toFloat() / whiteTot >= 0.98f
        )

        // 2. Each of the 3 compartments keeps its own clean tone without bleeding together
        var leftOk = 0; var leftTot = 0
        var midOk = 0; var midTot = 0
        var rightOk = 0; var rightTot = 0
        for (y in 84..98) {
            for (x in 56..78) {
                leftTot++
                val p = res.getPixel(x, y)
                if (Color.blue(p) >= Color.red(p) && Color.red(p) in 45..100) leftOk++
            }
            for (x in 100..190) {
                midTot++
                val p = res.getPixel(x, y)
                if (Color.red(p) in 62..118 && Color.green(p) in 38..88 && Color.blue(p) in 22..72) midOk++
            }
            for (x in 218..252) {
                rightTot++
                val p = res.getPixel(x, y)
                if (Color.red(p) in 112..172 && Color.green(p) in 84..138 && Color.blue(p) in 66..120) rightOk++
            }
        }
        assertTrue("Left region bled! ${leftOk}/${leftTot}", leftOk.toFloat() / leftTot >= 0.80f)
        assertTrue("Middle region bled! ${midOk}/${midTot}", midOk.toFloat() / midTot >= 0.80f)
        assertTrue("Right region bled! ${rightOk}/${rightTot}", rightOk.toFloat() / rightTot >= 0.80f)

        bmp.recycle()
        res.recycle()
    }

    @Test
    fun actionRunner_contentAwareFillWithRectSelection_executesAndClearsSelection() {
        val w = 120
        val h = 80
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) {
            for (x in 0 until w) {
                // Dark background with a bright white watermark rectangle in the middle
                val inWatermark = x in 32..87 && y in 26..53
                bmp.setPixel(x, y, if (inWatermark) Color.WHITE else Color.rgb(36, 40, 48))
            }
        }

        val doc = KromaDocument(
            id = "doc_caf_test",
            name = "CAF Test",
            width = w,
            height = h,
            layers = listOf(
                LayerNode(
                    id = "layer_bg",
                    name = "Background",
                    kind = LayerKind.RASTER,
                    bitmap = bmp
                )
            )
        )
        val set = ActionSet(
            id = "set_siikomik_caf",
            name = "SiiKomik · CAF",
            steps = listOf(
                ActionStep(
                    id = "step_caf",
                    name = "Content-Aware Fill",
                    eventId = "fill",
                    tier = CompatibilityTier.EMULATED,
                    op = ActionOp.ContentAwareFill(sampleAllLayers = false)
                ),
                ActionStep(
                    id = "step_deselect",
                    name = "Deselect",
                    eventId = "setd",
                    tier = CompatibilityTier.NATIVE_GPU,
                    op = ActionOp.SelectOp(shape = SelectionShape.ALL, clear = true)
                )
            )
        )
        val rectSelection = CanvasSelection(
            shape = SelectionShape.RECT,
            leftNorm = 28f / w,
            topNorm = 22f / h,
            rightNorm = 92f / w,
            bottomNorm = 58f / h
        )

        val res = ActionRunner.executeSet(
            doc = doc,
            set = set,
            activeLayerId = "layer_bg",
            initialSelection = rectSelection
        )

        assertTrue("Expected no skipped steps, got ${res.report.skippedSteps}", res.report.skippedSteps.isEmpty())
        assertEquals(2, res.report.executedSteps.size)
        assertTrue(res.selectionChanged)
        assertNull(res.updatedSelection)

        val resultBmp = res.document.layers.first().bitmap!!
        var changedCount = 0
        var total = 0
        for (y in 28..51) {
            for (x in 34..85) {
                total++
                val px = resultBmp.getPixel(x, y)
                if (Color.red(px) < 200 || Color.green(px) < 200 || Color.blue(px) < 200) {
                    changedCount++
                }
            }
        }
        assertTrue(
            "Expected CAF to replace white watermark pixels, changed $changedCount / $total",
            changedCount.toFloat() / total >= 0.85f
        )

        bmp.recycle()
        if (resultBmp !== bmp) resultBmp.recycle()
    }

    @Test
    fun actionRunner_contentAwareFillWithoutSelection_skipsSafely() {
        val w = 64
        val h = 64
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(32, 32, 32))

        val doc = KromaDocument(
            id = "doc_caf_empty",
            name = "CAF Empty Test",
            width = w,
            height = h,
            layers = listOf(
                LayerNode(
                    id = "layer_bg",
                    name = "Background",
                    kind = LayerKind.RASTER,
                    bitmap = bmp
                )
            )
        )
        val set = ActionSet(
            id = "set_siikomik_caf_empty",
            name = "SiiKomik · CAF",
            steps = listOf(
                ActionStep(
                    id = "step_caf",
                    name = "Content-Aware Fill",
                    eventId = "fill",
                    tier = CompatibilityTier.EMULATED,
                    op = ActionOp.ContentAwareFill(sampleAllLayers = false)
                ),
                ActionStep(
                    id = "step_deselect",
                    name = "Deselect",
                    eventId = "setd",
                    tier = CompatibilityTier.NATIVE_GPU,
                    op = ActionOp.SelectOp(shape = SelectionShape.ALL, clear = true)
                )
            )
        )

        val res = ActionRunner.executeSet(
            doc = doc,
            set = set,
            activeLayerId = "layer_bg",
            initialSelection = null
        )

        assertEquals(1, res.report.skippedSteps.size)
        assertEquals(ActionStepStatus.SKIPPED_FALLBACK, res.updatedSet.steps.first().status)
        assertEquals(1, res.report.executedSteps.size)

        bmp.recycle()
    }
}
