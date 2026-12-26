package com.example.engine.retouch

import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Detects and cleanly reconstructs straight panel borders / solid gutters
 * (e.g., comic/manga white gutters, dark frame margins, solid backgrounds)
 * crossed by a Remove mask stroke, so artwork fills never leak across the edge
 * and the gutter stays razor-sharp and uniform.
 */
internal object PanelBoundaryInpainter {

    data class BoundaryResult(
        val applied: Boolean,
        val gutterR: Int = 255,
        val gutterG: Int = 255,
        val gutterB: Int = 255,
        val hasStroke: Boolean = false,
        val reconstructedPixels: Int = 0
    )

    private data class SideSample(
        val pos: Float,          // x (for horizontal cut) or y (for vertical cut)
        val edge: Float,         // exact transition coordinate separating gutter from artwork
        val gR: Int,
        val gG: Int,
        val gB: Int,
        val strokeThickness: Int,
        val strokeR: Int,
        val strokeG: Int,
        val strokeB: Int
    )

    /**
     * Inspects untouched pixels flanking [origHole] inside the ROI.
     * If a consistent solid gutter/background crosses the hole along a straight
     * horizontal or vertical line (optionally with a thin crisp border stroke),
     * fills the gutter side (and matching border stroke) cleanly with subpixel
     * anti-aliasing and marks those pixels in [filled] / [barrierMask].
     */
    fun tryReconstruct(
        rw: Int,
        rh: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
        origHole: BooleanArray,
        originalUntouched: BooleanArray,
        filled: BooleanArray,
        barrierMask: BooleanArray,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray,
        colA: IntArray,
        ownDonorCount: Int,
        fallbackA: Int
    ): BoundaryResult {
        // Test horizontal cuts (gutter on bottom or top) first, then vertical cuts (right or left)
        val hBottom = tryHorizontal(
            rw, rh, minX, minY, maxX, maxY, gutterAtEnd = true,
            origHole, originalUntouched, filled, barrierMask, colR, colG, colB, colA, ownDonorCount, fallbackA
        )
        if (hBottom.applied) return hBottom

        val hTop = tryHorizontal(
            rw, rh, minX, minY, maxX, maxY, gutterAtEnd = false,
            origHole, originalUntouched, filled, barrierMask, colR, colG, colB, colA, ownDonorCount, fallbackA
        )
        if (hTop.applied) return hTop

        val vRight = tryVertical(
            rw, rh, minX, minY, maxX, maxY, gutterAtEnd = true,
            origHole, originalUntouched, filled, barrierMask, colR, colG, colB, colA, ownDonorCount, fallbackA
        )
        if (vRight.applied) return vRight

        val vLeft = tryVertical(
            rw, rh, minX, minY, maxX, maxY, gutterAtEnd = false,
            origHole, originalUntouched, filled, barrierMask, colR, colG, colB, colA, ownDonorCount, fallbackA
        )
        if (vLeft.applied) return vLeft

        return BoundaryResult(applied = false)
    }

    private fun tryHorizontal(
        rw: Int,
        rh: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
        gutterAtEnd: Boolean, // true = gutter below panel, false = gutter above panel
        origHole: BooleanArray,
        originalUntouched: BooleanArray,
        filled: BooleanArray,
        barrierMask: BooleanArray,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray,
        colA: IntArray,
        ownDonorCount: Int,
        fallbackA: Int
    ): BoundaryResult {
        val holeW = maxX - minX + 1
        val scanPadY = max(14, min(28, holeW / 6))
        val scanMinY = max(0, minY - scanPadY)
        val scanMaxY = min(rh - 1, maxY + scanPadY)
        if (scanMaxY - scanMinY < 10) return BoundaryResult(false)

        val sideReach = max(24, min(64, holeW / 3))
        val leftSamples = collectColumnSamples(
            xStart = max(0, minX - sideReach),
            xEnd = max(0, minX - 1),
            reverseOrder = true,
            scanMin = scanMinY, scanMax = scanMaxY,
            gutterAtEnd = gutterAtEnd,
            rw = rw, origHole = origHole, originalUntouched = originalUntouched,
            colR = colR, colG = colG, colB = colB
        )
        val rightSamples = collectColumnSamples(
            xStart = min(rw - 1, maxX + 1),
            xEnd = min(rw - 1, maxX + sideReach),
            reverseOrder = false,
            scanMin = scanMinY, scanMax = scanMaxY,
            gutterAtEnd = gutterAtEnd,
            rw = rw, origHole = origHole, originalUntouched = originalUntouched,
            colR = colR, colG = colG, colB = colB
        )

        // Require either both sides present OR one clean side when hole touches the bitmap edge
        val leftTouchesEdge = minX <= 3
        val rightTouchesEdge = maxX >= rw - 4

        val anchorA: SideSample
        val anchorB: SideSample
        when {
            leftSamples.size >= 2 && rightSamples.size >= 2 -> {
                anchorA = medianSideSample(leftSamples)
                anchorB = medianSideSample(rightSamples)
            }
            leftSamples.size >= 4 && rightTouchesEdge -> {
                // Estimate straight horizontal line from clean left side (conservative horizontal slope)
                val med = medianSideSample(leftSamples)
                anchorA = med
                anchorB = med.copy(pos = maxX.toFloat())
            }
            rightSamples.size >= 4 && leftTouchesEdge -> {
                // Estimate straight horizontal line from clean right side (e.g. watermark touching x=0)
                val med = medianSideSample(rightSamples)
                anchorA = med.copy(pos = minX.toFloat())
                anchorB = med
            }
            else -> return BoundaryResult(false)
        }

        // Verify solid gutter colors agree between both sides
        if (rgbDist(anchorA.gR, anchorA.gG, anchorA.gB, anchorB.gR, anchorB.gG, anchorB.gB) > 28f) {
            return BoundaryResult(false)
        }
        // Reject steep vertical jumps (avoid misfiring on curved photo subjects)
        val dx = anchorB.pos - anchorA.pos
        if (abs(dx) < 1f) return BoundaryResult(false)
        if (abs(anchorB.edge - anchorA.edge) > max(14f, holeW * 0.42f)) {
            return BoundaryResult(false)
        }

        val slope = (anchorB.edge - anchorA.edge) / dx
        // Verify hole genuinely crosses this boundary (pixels exist on BOTH artwork and gutter sides)
        var gutterHoleCount = 0
        var artHoleCount = 0
        for (y in minY..maxY) {
            val rowOff = y * rw
            for (x in minX..maxX) {
                val i = rowOff + x
                if (!origHole[i]) continue
                val yLine = anchorA.edge + slope * (x - anchorA.pos)
                val inGutter = if (gutterAtEnd) y >= yLine else y <= yLine
                if (inGutter) gutterHoleCount++ else artHoleCount++
            }
        }
        if (gutterHoleCount < 6 || artHoleCount < 6) return BoundaryResult(false)

        val gR = (anchorA.gR + anchorB.gR) / 2
        val gG = (anchorA.gG + anchorB.gG) / 2
        val gB = (anchorA.gB + anchorB.gB) / 2
        val fillA = if (ownDonorCount > 0) 255 else fallbackA

        // Reconstruct dark/contrasting border stroke ONLY if both sides clearly share one
        val drawStroke = anchorA.strokeThickness in 1..6 && anchorB.strokeThickness in 1..6 &&
            rgbDist(anchorA.strokeR, anchorA.strokeG, anchorA.strokeB, anchorB.strokeR, anchorB.strokeG, anchorB.strokeB) < 42f
        val strokeThick = if (drawStroke) ((anchorA.strokeThickness + anchorB.strokeThickness) * 0.5f) else 0f
        val sR = if (drawStroke) (anchorA.strokeR + anchorB.strokeR) / 2 else 0
        val sG = if (drawStroke) (anchorA.strokeG + anchorB.strokeG) / 2 else 0
        val sB = if (drawStroke) (anchorA.strokeB + anchorB.strokeB) / 2 else 0

        var reconstructed = 0
        for (y in minY..maxY) {
            val rowOff = y * rw
            for (x in minX..maxX) {
                val i = rowOff + x
                if (!origHole[i]) continue
                val yLine = anchorA.edge + slope * (x - anchorA.pos)
                // Signed distance into gutter (> 0 means gutter side, < 0 means artwork side)
                val distGutter = if (gutterAtEnd) y - yLine else yLine - y

                if (distGutter >= 0.5f) {
                    colR[i] = gR
                    colG[i] = gG
                    colB[i] = gB
                    colA[i] = fillA
                    filled[i] = true
                    barrierMask[i] = true
                    reconstructed++
                } else if (drawStroke && distGutter > -(strokeThick + 0.5f)) {
                    // Anti-aliased crisp transition between stroke and gutter
                    val tGutter = (distGutter + 0.5f).coerceIn(0f, 1f)
                    colR[i] = (sR * (1f - tGutter) + gR * tGutter).toInt().coerceIn(0, 255)
                    colG[i] = (sG * (1f - tGutter) + gG * tGutter).toInt().coerceIn(0, 255)
                    colB[i] = (sB * (1f - tGutter) + gB * tGutter).toInt().coerceIn(0, 255)
                    colA[i] = fillA
                    filled[i] = true
                    barrierMask[i] = true
                    reconstructed++
                } else if (drawStroke && distGutter <= -(strokeThick + 0.5f)) {
                    // Leave strictly artwork side for Stage 1
                } else if (distGutter > -0.5f) {
                    // 1px anti-aliased edge on gutter boundary: mark as gutter if >= 0
                    if (distGutter >= 0f) {
                        colR[i] = gR
                        colG[i] = gG
                        colB[i] = gB
                        colA[i] = fillA
                        filled[i] = true
                        barrierMask[i] = true
                        reconstructed++
                    }
                }
            }
        }

        // Clean up any tiny leftover artwork/watermark overhang 1..2px directly on the anti-aliased gutter side
        // ONLY when the pixel right next to the hole is a uniform gutter row
        return BoundaryResult(
            applied = reconstructed > 0,
            gutterR = gR,
            gutterG = gG,
            gutterB = gB,
            hasStroke = drawStroke,
            reconstructedPixels = reconstructed
        )
    }

    private fun tryVertical(
        rw: Int,
        rh: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
        gutterAtEnd: Boolean,
        origHole: BooleanArray,
        originalUntouched: BooleanArray,
        filled: BooleanArray,
        barrierMask: BooleanArray,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray,
        colA: IntArray,
        ownDonorCount: Int,
        fallbackA: Int
    ): BoundaryResult {
        val holeH = maxY - minY + 1
        val scanPadX = max(14, min(28, holeH / 6))
        val scanMinX = max(0, minX - scanPadX)
        val scanMaxX = min(rw - 1, maxX + scanPadX)
        if (scanMaxX - scanMinX < 10) return BoundaryResult(false)

        val sideReach = max(24, min(64, holeH / 3))
        val topSamples = collectRowSamples(
            yStart = max(0, minY - sideReach),
            yEnd = max(0, minY - 1),
            reverseOrder = true,
            scanMin = scanMinX, scanMax = scanMaxX,
            gutterAtEnd = gutterAtEnd,
            rw = rw, origHole = origHole, originalUntouched = originalUntouched,
            colR = colR, colG = colG, colB = colB
        )
        val botSamples = collectRowSamples(
            yStart = min(rh - 1, maxY + 1),
            yEnd = min(rh - 1, maxY + sideReach),
            reverseOrder = false,
            scanMin = scanMinX, scanMax = scanMaxX,
            gutterAtEnd = gutterAtEnd,
            rw = rw, origHole = origHole, originalUntouched = originalUntouched,
            colR = colR, colG = colG, colB = colB
        )

        val topTouchesEdge = minY <= 3
        val botTouchesEdge = maxY >= rh - 4

        val anchorA: SideSample
        val anchorB: SideSample
        when {
            topSamples.size >= 2 && botSamples.size >= 2 -> {
                anchorA = medianSideSample(topSamples)
                anchorB = medianSideSample(botSamples)
            }
            topSamples.size >= 4 && botTouchesEdge -> {
                val med = medianSideSample(topSamples)
                anchorA = med
                anchorB = med.copy(pos = maxY.toFloat())
            }
            botSamples.size >= 4 && topTouchesEdge -> {
                val med = medianSideSample(botSamples)
                anchorA = med.copy(pos = minY.toFloat())
                anchorB = med
            }
            else -> return BoundaryResult(false)
        }

        if (rgbDist(anchorA.gR, anchorA.gG, anchorA.gB, anchorB.gR, anchorB.gG, anchorB.gB) > 28f) {
            return BoundaryResult(false)
        }
        val dy = anchorB.pos - anchorA.pos
        if (abs(dy) < 1f) return BoundaryResult(false)
        if (abs(anchorB.edge - anchorA.edge) > max(14f, holeH * 0.42f)) {
            return BoundaryResult(false)
        }

        val slope = (anchorB.edge - anchorA.edge) / dy
        var gutterHoleCount = 0
        var artHoleCount = 0
        for (y in minY..maxY) {
            val rowOff = y * rw
            val xLine = anchorA.edge + slope * (y - anchorA.pos)
            for (x in minX..maxX) {
                val i = rowOff + x
                if (!origHole[i]) continue
                val inGutter = if (gutterAtEnd) x >= xLine else x <= xLine
                if (inGutter) gutterHoleCount++ else artHoleCount++
            }
        }
        if (gutterHoleCount < 6 || artHoleCount < 6) return BoundaryResult(false)

        val gR = (anchorA.gR + anchorB.gR) / 2
        val gG = (anchorA.gG + anchorB.gG) / 2
        val gB = (anchorA.gB + anchorB.gB) / 2
        val fillA = if (ownDonorCount > 0) 255 else fallbackA

        val drawStroke = anchorA.strokeThickness in 1..6 && anchorB.strokeThickness in 1..6 &&
            rgbDist(anchorA.strokeR, anchorA.strokeG, anchorA.strokeB, anchorB.strokeR, anchorB.strokeG, anchorB.strokeB) < 42f
        val strokeThick = if (drawStroke) ((anchorA.strokeThickness + anchorB.strokeThickness) * 0.5f) else 0f
        val sR = if (drawStroke) (anchorA.strokeR + anchorB.strokeR) / 2 else 0
        val sG = if (drawStroke) (anchorA.strokeG + anchorB.strokeG) / 2 else 0
        val sB = if (drawStroke) (anchorA.strokeB + anchorB.strokeB) / 2 else 0

        var reconstructed = 0
        for (y in minY..maxY) {
            val rowOff = y * rw
            val xLine = anchorA.edge + slope * (y - anchorA.pos)
            for (x in minX..maxX) {
                val i = rowOff + x
                if (!origHole[i]) continue
                val distGutter = if (gutterAtEnd) x - xLine else xLine - x
                if (distGutter >= 0.5f) {
                    colR[i] = gR
                    colG[i] = gG
                    colB[i] = gB
                    colA[i] = fillA
                    filled[i] = true
                    barrierMask[i] = true
                    reconstructed++
                } else if (drawStroke && distGutter > -(strokeThick + 0.5f)) {
                    val tGutter = (distGutter + 0.5f).coerceIn(0f, 1f)
                    colR[i] = (sR * (1f - tGutter) + gR * tGutter).toInt().coerceIn(0, 255)
                    colG[i] = (sG * (1f - tGutter) + gG * tGutter).toInt().coerceIn(0, 255)
                    colB[i] = (sB * (1f - tGutter) + gB * tGutter).toInt().coerceIn(0, 255)
                    colA[i] = fillA
                    filled[i] = true
                    barrierMask[i] = true
                    reconstructed++
                } else if (!drawStroke && distGutter >= 0f) {
                    colR[i] = gR
                    colG[i] = gG
                    colB[i] = gB
                    colA[i] = fillA
                    filled[i] = true
                    barrierMask[i] = true
                    reconstructed++
                }
            }
        }
        return BoundaryResult(
            applied = reconstructed > 0,
            gutterR = gR,
            gutterG = gG,
            gutterB = gB,
            hasStroke = drawStroke,
            reconstructedPixels = reconstructed
        )
    }

    private fun collectColumnSamples(
        xStart: Int,
        xEnd: Int,
        reverseOrder: Boolean,
        scanMin: Int,
        scanMax: Int,
        gutterAtEnd: Boolean,
        rw: Int,
        origHole: BooleanArray,
        originalUntouched: BooleanArray,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray
    ): List<SideSample> {
        if (xStart > xEnd) return emptyList()
        val out = ArrayList<SideSample>()
        val range = if (reverseOrder) (xEnd downTo xStart) else (xStart..xEnd)
        for (x in range) {
            if (out.size >= 10) break
            // Confirm this column is completely untouched across the scan range
            var clean = true
            for (y in scanMin..scanMax) {
                val i = y * rw + x
                if (origHole[i] || !originalUntouched[i]) {
                    clean = false
                    break
                }
            }
            if (!clean) continue
            val sample = analyzeLine1D(
                pos = x.toFloat(),
                len = scanMax - scanMin + 1,
                gutterAtEnd = gutterAtEnd,
                getIdx = { k -> (scanMin + k) * rw + x },
                colR = colR, colG = colG, colB = colB
            )
            if (sample != null) {
                out.add(sample.copy(edge = scanMin + sample.edge))
            }
        }
        return out
    }

    private fun collectRowSamples(
        yStart: Int,
        yEnd: Int,
        reverseOrder: Boolean,
        scanMin: Int,
        scanMax: Int,
        gutterAtEnd: Boolean,
        rw: Int,
        origHole: BooleanArray,
        originalUntouched: BooleanArray,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray
    ): List<SideSample> {
        if (yStart > yEnd) return emptyList()
        val out = ArrayList<SideSample>()
        val range = if (reverseOrder) (yEnd downTo yStart) else (yStart..yEnd)
        for (y in range) {
            if (out.size >= 10) break
            val rowOff = y * rw
            var clean = true
            for (x in scanMin..scanMax) {
                val i = rowOff + x
                if (origHole[i] || !originalUntouched[i]) {
                    clean = false
                    break
                }
            }
            if (!clean) continue
            val sample = analyzeLine1D(
                pos = y.toFloat(),
                len = scanMax - scanMin + 1,
                gutterAtEnd = gutterAtEnd,
                getIdx = { k -> rowOff + (scanMin + k) },
                colR = colR, colG = colG, colB = colB
            )
            if (sample != null) {
                out.add(sample.copy(edge = scanMin + sample.edge))
            }
        }
        return out
    }

    /**
     * Scans a 1D untouched cross-section starting from the gutter side.
     * Requires at least 5 uniform solid gutter pixels and a crisp step into
     * contrasting artwork on the opposite side. Also measures any thin dark
     * frame border stroke (1..6px) directly bordering the gutter.
     */
    private fun analyzeLine1D(
        pos: Float,
        len: Int,
        gutterAtEnd: Boolean,
        getIdx: (Int) -> Int,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray
    ): SideSample? {
        if (len < 10) return null
        fun rAt(t: Int) = colR[getIdx(if (gutterAtEnd) len - 1 - t else t)]
        fun gAt(t: Int) = colG[getIdx(if (gutterAtEnd) len - 1 - t else t)]
        fun bAt(t: Int) = colB[getIdx(if (gutterAtEnd) len - 1 - t else t)]

        // Anchor gutter color using first 4 pixels from the outer gutter end
        var sumR = 0
        var sumG = 0
        var sumB = 0
        for (t in 0 until 4) {
            sumR += rAt(t); sumG += gAt(t); sumB += bAt(t)
        }
        val gR = sumR / 4
        val gG = sumG / 4
        val gB = sumB / 4

        // Ensure those outer pixels are genuinely uniform solid gutter
        for (t in 0 until 4) {
            if (rgbDist(rAt(t), gAt(t), bAt(t), gR, gG, gB) > 18f) return null
        }

        // Walk inward until hitting a crisp transition into non-gutter pixels
        var runLen = 4
        var edgeT = -1
        for (t in 4 until len - 2) {
            val d = rgbDist(rAt(t), gAt(t), bAt(t), gR, gG, gB)
            if (d <= 22f) {
                runLen++
            } else {
                // Confirm it's not a single stray JPEG speckle
                val dNext = rgbDist(rAt(t + 1), gAt(t + 1), bAt(t + 1), gR, gG, gB)
                if (d >= 36f || dNext >= 36f) {
                    edgeT = t
                    break
                }
            }
        }
        if (runLen < 5 || edgeT < 5 || len - edgeT < 3) return null

        // Check for a thin dark border stroke (1..6px) sitting right against the gutter
        val firstR = rAt(edgeT)
        val firstG = gAt(edgeT)
        val firstB = bAt(edgeT)
        val firstLum = 0.299f * firstR + 0.587f * firstG + 0.114f * firstB
        var strokeThick = 0
        var stR = firstR
        var stG = firstG
        var stB = firstB
        if (firstLum < 72f) {
            var count = 1
            var sr = firstR
            var sg = firstG
            var sb = firstB
            var t = edgeT + 1
            while (t < len && count <= 7) {
                val lum = 0.299f * rAt(t) + 0.587f * gAt(t) + 0.114f * bAt(t)
                if (lum < 72f) {
                    sr += rAt(t); sg += gAt(t); sb += bAt(t)
                    count++
                    t++
                } else break
            }
            // Only classify as a frame border stroke if lighter artwork sits right behind it
            if (count in 1..6 && t < len) {
                val behindLum = 0.299f * rAt(t) + 0.587f * gAt(t) + 0.114f * bAt(t)
                if (behindLum - (0.299f * (sr / count) + 0.587f * (sg / count) + 0.114f * (sb / count)) >= 14f) {
                    strokeThick = count
                    stR = sr / count
                    stG = sg / count
                    stB = sb / count
                }
            }
        }

        val edgeCoord = if (gutterAtEnd) (len - 1 - edgeT).toFloat() else edgeT.toFloat()
        return SideSample(
            pos = pos,
            edge = edgeCoord,
            gR = gR,
            gG = gG,
            gB = gB,
            strokeThickness = strokeThick,
            strokeR = stR,
            strokeG = stG,
            strokeB = stB
        )
    }

    private fun medianSideSample(samples: List<SideSample>): SideSample {
        val mid = samples.size / 2
        val rawEdges = samples.map { it.edge }.sorted()
        val medEdge = rawEdges[mid]
        // Trim outlier samples > 3px from the median edge so curved corners / stray smudges
        // never tilt the straight border across wide holes
        val inliers = samples.filter { abs(it.edge - medEdge) <= 3.5f }.ifEmpty { samples }
        val avgEdge = inliers.map { it.edge }.average().toFloat()
        val avgPos = inliers.map { it.pos }.average().toFloat()
        val iMid = inliers.size / 2
        val sortedGR = inliers.map { it.gR }.sorted()
        val sortedGG = inliers.map { it.gG }.sorted()
        val sortedGB = inliers.map { it.gB }.sorted()
        val strokes = inliers.filter { it.strokeThickness > 0 }
        val hasStroke = strokes.size * 2 >= inliers.size
        return SideSample(
            pos = avgPos,
            edge = avgEdge,
            gR = sortedGR[iMid],
            gG = sortedGG[iMid],
            gB = sortedGB[iMid],
            strokeThickness = if (hasStroke) strokes.map { it.strokeThickness }.sorted()[strokes.size / 2] else 0,
            strokeR = if (hasStroke) strokes.map { it.strokeR }.sorted()[strokes.size / 2] else 0,
            strokeG = if (hasStroke) strokes.map { it.strokeG }.sorted()[strokes.size / 2] else 0,
            strokeB = if (hasStroke) strokes.map { it.strokeB }.sorted()[strokes.size / 2] else 0
        )
    }

    fun rgbDist(r1: Int, g1: Int, b1: Int, r2: Int, g2: Int, b2: Int): Float {
        val dr = (r1 - r2).toFloat()
        val dg = (g1 - g2).toFloat()
        val db = (b1 - b2).toFloat()
        return sqrt(dr * dr + dg * dg + db * db)
    }
}
