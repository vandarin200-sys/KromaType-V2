package com.example.engine.retouch

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure offline structural extrapolation ("imajinasi" tanpa AI) for comic/illustration
 * and photo retouching.
 *
 * Works in 3 clean, deterministic stages strictly inside the remaining artwork hole:
 * 1. Contour Detection & Completion: Detects dark ink outlines and sharp flat-color
 *    silhouettes entering the hole, estimates their inward tangent direction from the
 *    untouched exterior, pairs compatible opposing endpoints with smooth quadratic
 *    Bézier curves, and extends unpaired directional edges straight to the opposite
 *    boundary (e.g., straight panel gutter line).
 * 2. Edge-Barrier Coherence Transport: Fills each enclosed compartment cleanly using
 *    barrier-aware Fast-Marching propagation + intra-region bilateral smoothing so
 *    adjacent flat tones (shadow vs brown arm vs blue-grey sky) stay crisp and never
 *    wash into muddy gradients.
 * 3. Region-Locked High-Frequency Detail Transfer: Where surrounding untouched artwork
 *    contains real fine texture (wood grain, brush strokes, halftone, paper), transfers
 *    coherent high-frequency detail residuals strictly from same-tone clean neighbors —
 *    zero dark blobs, zero repeating checkerboard stippling.
 */
internal object ContourImagineEngine {

    data class ImagineReport(
        val bridgedCurves: Int = 0,
        val extendedRays: Int = 0,
        val textureTransferred: Boolean = false
    ) {
        val summaryTag: String
            get() = when {
                bridgedCurves > 0 && textureTransferred -> "rekonstruksi garis & tekstur"
                bridgedCurves > 0 -> "sambung garis & bidang"
                extendedRays > 0 -> "teruskan kontur & bidang"
                textureTransferred -> "selaras tekstur sekitar"
                else -> "selaras bidang & warna"
            }
    }

    private data class EdgeAnchor(
        val x: Float,
        val y: Float,
        val tx: Float,        // unit tangent pointing INTO the hole
        val ty: Float,
        val isInk: Boolean,
        val strokeWidth: Float,
        val strokeR: Int,
        val strokeG: Int,
        val strokeB: Int,
        val leftR: Int,
        val leftG: Int,
        val leftB: Int,
        val rightR: Int,
        val rightG: Int,
        val rightB: Int,
        val strength: Float
    )

    fun reconstruct(
        rw: Int,
        rh: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
        artHole: BooleanArray,
        origHole: BooleanArray,
        originalUntouched: BooleanArray,
        excludedDonor: BooleanArray,
        barrierMask: BooleanArray,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray,
        colA: IntArray,
        fallbackA: Int,
        enableTexture: Boolean = true
    ): ImagineReport {
        val roiSize = rw * rh
        // Contour barrier separates color compartments so flat fills NEVER bleed across lines/edges
        val contourBarrier = BooleanArray(roiSize)
        // Ink line mask marks drawn ink strokes so smoothing/texture won't erase them
        val inkLineMask = BooleanArray(roiSize)

        // 1. Collect salient ink lines and color-boundary crossings along the clean exterior ring
        val anchors = detectPerimeterAnchors(
            rw, rh, minX, minY, maxX, maxY,
            artHole, originalUntouched, excludedDonor, barrierMask,
            colR, colG, colB
        )

        // 2. Pair compatible opposing anchors with smooth quadratic Bézier curves
        val used = BooleanArray(anchors.size)
        var bridgedCurves = 0
        val maxPairDist = max(24f, hypot((maxX - minX + 1).toFloat(), (maxY - minY + 1).toFloat()) * 1.15f)

        data class CandidatePair(val i: Int, val j: Int, val score: Float, val reverseColors: Boolean)
        val pairs = ArrayList<CandidatePair>()
        for (i in anchors.indices) {
            val a = anchors[i]
            for (j in i + 1 until anchors.size) {
                val b = anchors[j]
                if (a.isInk != b.isInk) continue
                val dx = b.x - a.x
                val dy = b.y - a.y
                val dist = hypot(dx, dy)
                if (dist < 10f || dist > maxPairDist) continue
                val ux = dx / dist
                val uy = dy / dist
                // Both inward tangents must point generally toward each other
                val alignA = a.tx * ux + a.ty * uy
                val alignB = b.tx * (-ux) + b.ty * (-uy)
                if (alignA < 0.22f || alignB < 0.22f) continue

                val directColorDist = 0.5f * (
                    rgbDist(a.leftR, a.leftG, a.leftB, b.leftR, b.leftG, b.leftB) +
                        rgbDist(a.rightR, a.rightG, a.rightB, b.rightR, b.rightG, b.rightB)
                    )
                val swappedColorDist = 0.5f * (
                    rgbDist(a.leftR, a.leftG, a.leftB, b.rightR, b.rightG, b.rightB) +
                        rgbDist(a.rightR, a.rightG, a.rightB, b.leftR, b.leftG, b.leftB)
                    )
                val reverseColors = swappedColorDist < directColorDist
                val colorDist = min(directColorDist, swappedColorDist)

                val inkColorOk = if (a.isInk) {
                    rgbDist(a.strokeR, a.strokeG, a.strokeB, b.strokeR, b.strokeG, b.strokeB) <= 58f
                } else true
                if (!inkColorOk) continue
                // Require matching flanking region tones (prevents absurd cross-wiring of unrelated edges)
                val maxColorDist = if (a.isInk) 78f else 54f
                if (colorDist > maxColorDist) continue

                val geomScore = (alignA + alignB) * 0.5f
                val holeW = (maxX - minX + 1).toFloat()
                val holeH = (maxY - minY + 1).toFloat()
                // Slightly favor clean bridges crossing the shorter axis of wide horizontal/vertical banners
                val crossBonus = when {
                    holeW > holeH * 1.4f && abs(uy) > abs(ux) * 1.2f -> 18f
                    holeH > holeW * 1.4f && abs(ux) > abs(uy) * 1.2f -> 18f
                    else -> 0f
                }
                val score = geomScore * 120f + crossBonus + (a.strength + b.strength) * 0.35f - colorDist * 1.15f - dist * 0.25f
                if (score > 15f) {
                    pairs.add(CandidatePair(i, j, score, reverseColors))
                }
            }
        }
        pairs.sortByDescending { it.score }

        val drawnSegments = ArrayList<Pair<Pair<Float, Float>, Pair<Float, Float>>>()
        for (p in pairs) {
            if (used[p.i] || used[p.j]) continue
            val a = anchors[p.i]
            val b = anchors[p.j]
            // Avoid overlapping crossings on simple comic contours
            if (segmentsCrossAny(a.x, a.y, b.x, b.y, drawnSegments)) continue

            drawQuadraticContour(
                a = a, b = b,
                rw = rw, rh = rh,
                artHole = artHole,
                contourBarrier = contourBarrier,
                inkLineMask = inkLineMask,
                colR = colR, colG = colG, colB = colB, colA = colA,
                fallbackA = fallbackA
            )
            used[p.i] = true
            used[p.j] = true
            drawnSegments.add((a.x to a.y) to (b.x to b.y))
            bridgedCurves++
        }

        // 3. Extend strong UNPAIRED directional anchors straight inward until hitting barrier/contour/edge
        //    (e.g., an angled arm/shadow contour descending straight into a straight white panel border!)
        var extendedRays = 0
        for (i in anchors.indices) {
            if (used[i]) continue
            val a = anchors[i]
            // Only project genuinely strong, confident directional edges
            val minStrength = if (a.isInk) 38f else 46f
            if (a.strength < minStrength) continue
            val drew = extendUnpairedRay(
                a = a,
                rw = rw, rh = rh,
                maxLen = max(18f, max(maxX - minX, maxY - minY).toFloat() * 0.9f),
                artHole = artHole,
                barrierMask = barrierMask,
                contourBarrier = contourBarrier,
                inkLineMask = inkLineMask,
                colR = colR, colG = colG, colB = colB, colA = colA,
                fallbackA = fallbackA
            )
            if (drew) extendedRays++
        }

        // 4. Barrier-Aware Coherence Transport Fill (strictly respects contourBarrier + Stage 0 barrierMask!)
        val filledR = FloatArray(roiSize) { colR[it].toFloat() }
        val filledG = FloatArray(roiSize) { colG[it].toFloat() }
        val filledB = FloatArray(roiSize) { colB[it].toFloat() }
        val filledA = FloatArray(roiSize) { colA[it].toFloat() }

        fillByBarrierCoherence(
            rw = rw, rh = rh,
            minX = minX, minY = minY, maxX = maxX, maxY = maxY,
            artHole = artHole,
            inkLineMask = inkLineMask,
            contourBarrier = contourBarrier,
            barrierMask = barrierMask,
            originalUntouched = originalUntouched,
            excludedDonor = excludedDonor,
            colR = colR, colG = colG, colB = colB, colA = colA,
            outR = filledR, outG = filledG, outB = filledB, outA = filledA,
            fallbackA = fallbackA.toFloat()
        )

        // 5. Intra-compartment edge-preserving smoothing (silky-smooth cel shading, ZERO cross-edge smear!)
        smoothInsideCompartments(
            rw = rw, rh = rh,
            minX = minX, minY = minY, maxX = maxX, maxY = maxY,
            artHole = artHole,
            inkLineMask = inkLineMask,
            contourBarrier = contourBarrier,
            barrierMask = barrierMask,
            originalUntouched = originalUntouched,
            excludedDonor = excludedDonor,
            valR = filledR, valG = filledG, valB = filledB
        )

        // Commit crisp compartment-filled colors back into working buffers
        for (y in minY..maxY) {
            val rowOff = y * rw
            for (x in minX..maxX) {
                val i = rowOff + x
                if (!artHole[i] || inkLineMask[i]) continue
                colR[i] = filledR[i].roundToInt().coerceIn(0, 255)
                colG[i] = filledG[i].roundToInt().coerceIn(0, 255)
                colB[i] = filledB[i].roundToInt().coerceIn(0, 255)
                colA[i] = filledA[i].roundToInt().coerceIn(0, 255)
            }
        }

        // 6. Optional Region-Locked High-Frequency Texture Residual Transfer
        //    Adds subtle real wood/paper/brush detail ONLY where clean matching donors are textured!
        val texApplied = if (enableTexture) {
            transferSameRegionTexture(
                rw = rw, rh = rh,
                minX = minX, minY = minY, maxX = maxX, maxY = maxY,
                artHole = artHole,
                origHole = origHole,
                inkLineMask = inkLineMask,
                contourBarrier = contourBarrier,
                originalUntouched = originalUntouched,
                excludedDonor = excludedDonor,
                colR = colR, colG = colG, colB = colB
            )
        } else false

        return ImagineReport(
            bridgedCurves = bridgedCurves,
            extendedRays = extendedRays,
            textureTransferred = texApplied
        )
    }

    /**
     * Walks the clean untouched perimeter 1..2px outside [artHole] to find salient
     * dark ink lines and sharp flat-color transitions entering the hole.
     */
    private fun detectPerimeterAnchors(
        rw: Int,
        rh: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
        artHole: BooleanArray,
        originalUntouched: BooleanArray,
        excludedDonor: BooleanArray,
        barrierMask: BooleanArray,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray
    ): List<EdgeAnchor> {
        val raw = ArrayList<EdgeAnchor>()
        val y0 = max(2, minY - 2)
        val y1 = min(rh - 3, maxY + 2)
        val x0 = max(2, minX - 2)
        val x1 = min(rw - 3, maxX + 2)

        for (y in y0..y1) {
            val rowOff = y * rw
            for (x in x0..x1) {
                val i = rowOff + x
                if (artHole[i] || barrierMask[i] || !originalUntouched[i] || excludedDonor[i]) continue

                // Ensure pixel touches the hole boundary (within 1px) and compute inward direction
                var inX = 0f
                var inY = 0f
                if (artHole[i - 1]) inX -= 1f
                if (artHole[i + 1]) inX += 1f
                if (artHole[i - rw]) inY -= 1f
                if (artHole[i + rw]) inY += 1f
                if (inX == 0f && inY == 0f) continue
                val inLen = hypot(inX, inY)
                inX /= inLen
                inY /= inLen

                // Tangent along the ring (perpendicular to inward hole direction)
                val rx = (-inY).roundToInt()
                val ry = inX.roundToInt()
                val pxL = (x - rx * 2).coerceIn(1, rw - 2)
                val pyL = (y - ry * 2).coerceIn(1, rh - 2)
                val pxR = (x + rx * 2).coerceIn(1, rw - 2)
                val pyR = (y + ry * 2).coerceIn(1, rh - 2)
                val iL = pyL * rw + pxL
                val iR = pyR * rw + pxR
                if (!originalUntouched[iL] || !originalUntouched[iR] || excludedDonor[iL] || excludedDonor[iR]) continue

                val lumC = lum(colR[i], colG[i], colB[i])
                val lumL = lum(colR[iL], colG[iL], colB[iL])
                val lumR = lum(colR[iR], colG[iR], colB[iR])

                // Case A: Dark ink outline valley entering the hole
                val valleyDepth = min(lumL, lumR) - lumC
                val isInkValley = lumC < 96f && valleyDepth >= 28f

                // Case B: Sharp flat-color boundary step (e.g. shadow vs brown arm, blue-grey vs shadow)
                val sideDiff = rgbDist(colR[iL], colG[iL], colB[iL], colR[iR], colG[iR], colB[iR])
                val isColorStep = !isInkValley && sideDiff >= 34f &&
                    rgbDist(colR[i], colG[i], colB[i], colR[iL], colG[iL], colB[iL]) >= 12f &&
                    rgbDist(colR[i], colG[i], colB[i], colR[iR], colG[iR], colB[iR]) >= 12f

                if (!isInkValley && !isColorStep) continue

                // Estimate true edge tangent from untouched exterior structure tensor (5x5 window stepping away from hole)
                val (tx, ty) = estimateInwardTangent(
                    cx = x, cy = y, inX = inX, inY = inY,
                    rw = rw, rh = rh,
                    originalUntouched = originalUntouched, excludedDonor = excludedDonor,
                    colR = colR, colG = colG, colB = colB
                )
                // Require the tangent to actually enter the hole rather than run parallel outside it
                val enterDot = tx * inX + ty * inY
                if (enterDot < 0.30f) continue

                val strength = if (isInkValley) valleyDepth * 1.4f else sideDiff
                raw.add(
                    EdgeAnchor(
                        x = x.toFloat(),
                        y = y.toFloat(),
                        tx = tx,
                        ty = ty,
                        isInk = isInkValley,
                        strokeWidth = if (isInkValley) estimateInkWidth(x, y, rx, ry, rw, rh, colR, colG, colB) else 1f,
                        strokeR = colR[i], strokeG = colG[i], strokeB = colB[i],
                        leftR = colR[iL], leftG = colG[iL], leftB = colB[iL],
                        rightR = colR[iR], rightG = colG[iR], rightB = colB[iR],
                        strength = strength
                    )
                )
            }
        }

        // Non-maximum suppression along perimeter with adaptive spacing & higher cap for wide holes
        raw.sortByDescending { it.strength }
        val span = max(maxX - minX + 1, maxY - minY + 1)
        val minSpacing = max(5.5f, min(10f, span / 34f))
        val maxAnchors = if (span >= 140) 42 else 28
        val kept = ArrayList<EdgeAnchor>()
        for (a in raw) {
            if (kept.size >= maxAnchors) break
            var tooClose = false
            for (k in kept) {
                if (hypot(a.x - k.x, a.y - k.y) < minSpacing) {
                    tooClose = true
                    break
                }
            }
            if (!tooClose) kept.add(a)
        }
        return kept
    }

    private fun estimateInwardTangent(
        cx: Int, cy: Int, inX: Float, inY: Float,
        rw: Int, rh: Int,
        originalUntouched: BooleanArray, excludedDonor: BooleanArray,
        colR: IntArray, colG: IntArray, colB: IntArray
    ): Pair<Float, Float> {
        var jxx = 0.0
        var jyy = 0.0
        var jxy = 0.0
        var count = 0
        // Sample primarily on the untouched exterior side behind (cx, cy)
        val backX = -inX
        val backY = -inY
        for (dy in -5..5) {
            for (dx in -5..5) {
                // Bias toward exterior pixels behind the anchor
                if (dx * backX + dy * backY < -0.5f) continue
                val x = cx + dx
                val y = cy + dy
                if (x !in 1 until rw - 1 || y !in 1 until rh - 1) continue
                val i = y * rw + x
                if (!originalUntouched[i] || excludedDonor[i]) continue
                val gx = (lum(colR[i + 1], colG[i + 1], colB[i + 1]) - lum(colR[i - 1], colG[i - 1], colB[i - 1])) * 0.5
                val gy = (lum(colR[i + rw], colG[i + rw], colB[i + rw]) - lum(colR[i - rw], colG[i - rw], colB[i - rw])) * 0.5
                if (gx * gx + gy * gy < 20.0) continue
                jxx += gx * gx; jyy += gy * gy; jxy += gx * gy
                count++
            }
        }
        if (count < 3) return inX to inY
        val diff = jxx - jyy
        val trace = jxx + jyy
        val root = sqrt(diff * diff + 4.0 * jxy * jxy)
        val l1 = 0.5 * (trace + root)
        val l2 = 0.5 * (trace - root)
        val coh = if (l1 + l2 > 1e-4) (l1 - l2) / (l1 + l2) else 0.0
        if (coh < 0.22) return inX to inY

        val angle = 0.5 * kotlin.math.atan2(2.0 * jxy, diff)
        var tx = (-kotlin.math.sin(angle)).toFloat()
        var ty = kotlin.math.cos(angle).toFloat()
        if (tx * inX + ty * inY < 0f) {
            tx = -tx; ty = -ty
        }
        return tx to ty
    }

    private fun estimateInkWidth(
        x: Int, y: Int, rx: Int, ry: Int, rw: Int, rh: Int,
        colR: IntArray, colG: IntArray, colB: IntArray
    ): Float {
        var w = 1f
        for (dir in listOf(-1, 1)) {
            for (step in 1..2) {
                val nx = (x + rx * step * dir).coerceIn(0, rw - 1)
                val ny = (y + ry * step * dir).coerceIn(0, rh - 1)
                val idx = ny * rw + nx
                if (lum(colR[idx], colG[idx], colB[idx]) < 85f) w += 0.55f else break
            }
        }
        return w.coerceIn(1f, 3.2f)
    }

    private fun drawQuadraticContour(
        a: EdgeAnchor,
        b: EdgeAnchor,
        rw: Int,
        rh: Int,
        artHole: BooleanArray,
        contourBarrier: BooleanArray,
        inkLineMask: BooleanArray,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray,
        colA: IntArray,
        fallbackA: Int
    ) {
        val midX = (a.x + b.x) * 0.5f
        val midY = (a.y + b.y) * 0.5f
        val dist = hypot(b.x - a.x, b.y - a.y)

        // Compute smooth ray-intersection control point, clamped to prevent loops
        val det = a.tx * (-b.ty) - a.ty * (-b.tx)
        var ctrlX = midX
        var ctrlY = midY
        if (abs(det) > 0.15f) {
            val dx = b.x - a.x
            val dy = b.y - a.y
            val t = (dx * (-b.ty) - dy * (-b.tx)) / det
            if (t > 0f && t < dist * 0.95f) {
                val ix = a.x + a.tx * t
                val iy = a.y + a.ty * t
                val off = hypot(ix - midX, iy - midY)
                val maxOff = dist * 0.35f
                if (off <= maxOff) {
                    ctrlX = ix; ctrlY = iy
                } else {
                    ctrlX = midX + (ix - midX) * (maxOff / off)
                    ctrlY = midY + (iy - midY) * (maxOff / off)
                }
            }
        }

        val steps = max(12, (dist * 2.2f).toInt())
        val strokeHalf = ((a.strokeWidth + b.strokeWidth) * 0.25f).coerceIn(0.6f, 1.8f)
        val sR = (a.strokeR + b.strokeR) / 2
        val sG = (a.strokeG + b.strokeG) / 2
        val sB = (a.strokeB + b.strokeB) / 2

        for (s in 0..steps) {
            val t = s.toFloat() / steps
            val omt = 1f - t
            val px = omt * omt * a.x + 2f * omt * t * ctrlX + t * t * b.x
            val py = omt * omt * a.y + 2f * omt * t * ctrlY + t * t * b.y
            val ix = px.roundToInt()
            val iy = py.roundToInt()
            if (ix !in 0 until rw || iy !in 0 until rh) continue
            val idx = iy * rw + ix
            if (!artHole[idx]) continue

            contourBarrier[idx] = true
            if (a.isInk) {
                // Anti-aliased crisp ink line bridging the broken comic outline
                val rCeil = strokeHalf.toInt() + 1
                for (dy in -rCeil..rCeil) {
                    for (dx in -rCeil..rCeil) {
                        val tx = ix + dx
                        val ty = iy + dy
                        if (tx !in 0 until rw || ty !in 0 until rh) continue
                        val ti = ty * rw + tx
                        if (!artHole[ti]) continue
                        val d = hypot(tx - px, ty - py)
                        if (d <= strokeHalf) {
                            colR[ti] = sR; colG[ti] = sG; colB[ti] = sB; colA[ti] = fallbackA
                            inkLineMask[ti] = true
                            contourBarrier[ti] = true
                        }
                    }
                }
            }
        }
    }

    private fun extendUnpairedRay(
        a: EdgeAnchor,
        rw: Int,
        rh: Int,
        maxLen: Float,
        artHole: BooleanArray,
        barrierMask: BooleanArray,
        contourBarrier: BooleanArray,
        inkLineMask: BooleanArray,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray,
        colA: IntArray,
        fallbackA: Int
    ): Boolean {
        val steps = maxLen.toInt()
        var entered = false
        var drawn = 0
        for (s in 1..steps) {
            val px = a.x + a.tx * s
            val py = a.y + a.ty * s
            val ix = px.roundToInt()
            val iy = py.roundToInt()
            if (ix !in 0 until rw || iy !in 0 until rh) break
            val idx = iy * rw + ix
            if (barrierMask[idx]) break
            if (entered && contourBarrier[idx]) break
            if (entered && !artHole[idx]) break
            if (!artHole[idx]) continue
            entered = true
            contourBarrier[idx] = true
            if (a.isInk) {
                // Taper stroke smoothly so unpaired rays look natural rather than abrupt stubs
                if (s <= maxLen * 0.72f) {
                    colR[idx] = a.strokeR; colG[idx] = a.strokeG; colB[idx] = a.strokeB
                    colA[idx] = fallbackA
                    inkLineMask[idx] = true
                    drawn++
                }
            } else {
                drawn++
            }
        }
        return drawn >= 3
    }

    /**
     * Barrier-aware BFS / Fast-Marching coherence fill.
     * Color strictly floods inside each contour compartment first, never crossing
     * extrapolated ink lines, color contours, or Stage 0's solid white gutter!
     */
    private fun fillByBarrierCoherence(
        rw: Int,
        rh: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
        artHole: BooleanArray,
        inkLineMask: BooleanArray,
        contourBarrier: BooleanArray,
        barrierMask: BooleanArray,
        originalUntouched: BooleanArray,
        excludedDonor: BooleanArray,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray,
        colA: IntArray,
        outR: FloatArray,
        outG: FloatArray,
        outB: FloatArray,
        outA: FloatArray,
        fallbackA: Float
    ) {
        val roiSize = rw * rh
        val settled = BooleanArray(roiSize)
        val curQueue = IntArray(roiSize)
        var curCount = 0

        // Seed directly from clean untouched artwork pixels (strictly excluding gutter & barriers)
        for (y in max(0, minY - 2)..min(rh - 1, maxY + 2)) {
            val rowOff = y * rw
            for (x in max(0, minX - 2)..min(rw - 1, maxX + 2)) {
                val i = rowOff + x
                if (artHole[i] || barrierMask[i] || !originalUntouched[i] || excludedDonor[i]) continue
                settled[i] = true
                outR[i] = colR[i].toFloat()
                outG[i] = colG[i].toFloat()
                outB[i] = colB[i].toFloat()
                outA[i] = colA[i].toFloat()
            }
        }

        val dx4 = intArrayOf(-1, 1, 0, 0, -1, 1, -1, 1)
        val dy4 = intArrayOf(0, 0, -1, 1, -1, -1, 1, 1)
        val wt8 = floatArrayOf(1f, 1f, 1f, 1f, 0.7f, 0.7f, 0.7f, 0.7f)

        // Two-pass onion-peel: Pass 0 strictly refuses to cross contourBarrier;
        // Pass 1 fills any tiny sealed pocket inside a contour from its own nearest settled neighbors.
        for (allowBarrierCross in 0..1) {
            var progressed = true
            var safety = 0
            while (progressed && safety < max(rw, rh) * 2) {
                progressed = false
                safety++
                curCount = 0

                for (y in minY..maxY) {
                    val rowOff = y * rw
                    for (x in minX..maxX) {
                        val i = rowOff + x
                        if (!artHole[i] || inkLineMask[i] || settled[i]) continue
                        if (allowBarrierCross == 0 && contourBarrier[i]) continue
                        var hasSettledNeighbor = false
                        for (d in 0 until 4) {
                            val nx = x + dx4[d]
                            val ny = y + dy4[d]
                            if (nx !in 0 until rw || ny !in 0 until rh) continue
                            val ni = ny * rw + nx
                            if (settled[ni] && !barrierMask[ni] && !inkLineMask[ni]) {
                                if (allowBarrierCross == 0 && contourBarrier[ni]) continue
                                hasSettledNeighbor = true
                                break
                            }
                        }
                        if (hasSettledNeighbor) {
                            curQueue[curCount++] = i
                        }
                    }
                }

                if (curCount == 0) break
                progressed = true

                // Average settled neighbors with color-similarity weighting (sharp cel-shaded edges!)
                for (q in 0 until curCount) {
                    val i = curQueue[q]
                    val x = i % rw
                    val y = i / rw
                    var rSum = 0f; var gSum = 0f; var bSum = 0f; var aSum = 0f; var wSum = 0f
                    var refR = 0f; var refG = 0f; var refB = 0f; var refCnt = 0
                    for (d in 0 until 8) {
                        val nx = x + dx4[d]
                        val ny = y + dy4[d]
                        if (nx !in 0 until rw || ny !in 0 until rh) continue
                        val ni = ny * rw + nx
                        if (!settled[ni] || barrierMask[ni] || inkLineMask[ni]) continue
                        if (allowBarrierCross == 0 && contourBarrier[ni]) continue
                        if (refCnt == 0) {
                            refR = outR[ni]; refG = outG[ni]; refB = outB[ni]
                        }
                        refCnt++
                        val cDist = rgbDist(
                            outR[ni].toInt(), outG[ni].toInt(), outB[ni].toInt(),
                            refR.toInt(), refG.toInt(), refB.toInt()
                        )
                        // Slight preference for dominant matching color prevents muddy edge blends
                        val w = wt8[d] * (if (cDist <= 38f) 1.6f else 0.35f)
                        rSum += outR[ni] * w
                        gSum += outG[ni] * w
                        bSum += outB[ni] * w
                        aSum += outA[ni] * w
                        wSum += w
                    }
                    if (wSum > 0f) {
                        outR[i] = rSum / wSum
                        outG[i] = gSum / wSum
                        outB[i] = bSum / wSum
                        outA[i] = (aSum / wSum).coerceIn(0f, fallbackA.coerceAtLeast(255f))
                        settled[i] = true
                    }
                }
            }
        }
    }

    /**
     * Compartment-isolated Gauss-Seidel bilateral relaxation scaled to hole width.
     * Eliminates triangular X-fold pinch creases on wide removed regions while staying
     * strictly clamped inside ink lines, extrapolated contours, and Stage 0 panel borders.
     */
    private fun smoothInsideCompartments(
        rw: Int,
        rh: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
        artHole: BooleanArray,
        inkLineMask: BooleanArray,
        contourBarrier: BooleanArray,
        barrierMask: BooleanArray,
        originalUntouched: BooleanArray,
        excludedDonor: BooleanArray,
        valR: FloatArray,
        valG: FloatArray,
        valB: FloatArray
    ) {
        val span = max(maxX - minX + 1, maxY - minY + 1)
        val passes = (span / 9).coerceIn(6, 18)
        val invColor2 = 1f / (2f * 26f * 26f)
        val omega = 1.28f // mild SOR over-relaxation converges fast on wide areas

        repeat(passes) { pass ->
            val forward = (pass and 1) == 0
            val yRange = if (forward) (minY..maxY) else (maxY downTo minY)
            val xRange = if (forward) (minX..maxX) else (maxX downTo minX)
            for (y in yRange) {
                val rowOff = y * rw
                for (x in xRange) {
                    val i = rowOff + x
                    if (!artHole[i] || inkLineMask[i] || contourBarrier[i]) continue
                    val cr = valR[i]; val cg = valG[i]; val cb = valB[i]
                    var rSum = 0f; var gSum = 0f; var bSum = 0f; var wSum = 0f
                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            val nx = x + dx; val ny = y + dy
                            if (nx !in 0 until rw || ny !in 0 until rh) continue
                            val ni = ny * rw + nx
                            if (barrierMask[ni] || inkLineMask[ni] || contourBarrier[ni]) continue
                            val isUntouched = !artHole[ni]
                            if (isUntouched && (!originalUntouched[ni] || excludedDonor[ni])) continue
                            val dr = valR[ni] - cr
                            val dg = valG[ni] - cg
                            val db = valB[ni] - cb
                            val colorW = kotlin.math.exp(-(dr * dr + dg * dg + db * db) * invColor2)
                            if (colorW < 0.06f) continue
                            val baseW = if (isUntouched) 1.55f else if (dx == 0 || dy == 0) 1f else 0.65f
                            val w = baseW * colorW
                            rSum += valR[ni] * w
                            gSum += valG[ni] * w
                            bSum += valB[ni] * w
                            wSum += w
                        }
                    }
                    if (wSum > 0f) {
                        val tr = rSum / wSum
                        val tg = gSum / wSum
                        val tb = bSum / wSum
                        valR[i] = (cr + (tr - cr) * omega).coerceIn(0f, 255f)
                        valG[i] = (cg + (tg - cg) * omega).coerceIn(0f, 255f)
                        valB[i] = (cb + (tb - cb) * omega).coerceIn(0f, 255f)
                    }
                }
            }
        }
    }

    /**
     * Transfers subtle, coherent high-frequency detail residuals (donor - localSmooth)
     * strictly from clean untouched artwork donors matching the same compartment tone.
     * Flat cel-shaded regions naturally have ~0 residual so they stay spotless!
     */
    private fun transferSameRegionTexture(
        rw: Int,
        rh: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
        artHole: BooleanArray,
        origHole: BooleanArray,
        inkLineMask: BooleanArray,
        contourBarrier: BooleanArray,
        originalUntouched: BooleanArray,
        excludedDonor: BooleanArray,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray
    ): Boolean {
        val roiSize = rw * rh
        // Safe donor zone dilated 3px away from origHole so watermark noise never becomes texture
        val safeZone = BooleanArray(roiSize) { originalUntouched[it] && !excludedDonor[it] }
        for (y in 0 until rh) {
            val rr = y * rw
            for (x in 0 until rw) {
                if (!origHole[rr + x]) continue
                val yy0 = max(0, y - 3); val yy1 = min(rh - 1, y + 3)
                val xx0 = max(0, x - 3); val xx1 = min(rw - 1, x + 3)
                for (yy in yy0..yy1) {
                    val r2 = yy * rw
                    for (xx in xx0..xx1) safeZone[r2 + xx] = false
                }
            }
        }

        // Compute local high-frequency residual on clean donors
        val hpR = FloatArray(roiSize)
        val hpG = FloatArray(roiSize)
        val hpB = FloatArray(roiSize)
        var energySum = 0.0
        var donorCount = 0
        val donorX = ArrayList<Int>()
        val donorY = ArrayList<Int>()
        for (y in 1 until rh - 1) {
            val rowOff = y * rw
            for (x in 1 until rw - 1) {
                val i = rowOff + x
                if (!safeZone[i]) continue
                val smR = (colR[i - 1] + colR[i + 1] + colR[i - rw] + colR[i + rw] + colR[i] * 2) / 6f
                val smG = (colG[i - 1] + colG[i + 1] + colG[i - rw] + colG[i + rw] + colG[i] * 2) / 6f
                val smB = (colB[i - 1] + colB[i + 1] + colB[i - rw] + colB[i + rw] + colB[i] * 2) / 6f
                val hr = (colR[i] - smR).coerceIn(-18f, 18f)
                val hg = (colG[i] - smG).coerceIn(-18f, 18f)
                val hb = (colB[i] - smB).coerceIn(-18f, 18f)
                hpR[i] = hr; hpG[i] = hg; hpB[i] = hb
                val mag = sqrt((hr * hr + hg * hg + hb * hb).toDouble())
                energySum += mag
                donorCount++
                if ((x and 1) == 0 && (y and 1) == 0) {
                    donorX.add(x); donorY.add(y)
                }
            }
        }
        if (donorCount < 24 || donorX.isEmpty()) return false
        val meanTexMag = (energySum / donorCount).toFloat()
        // If artwork is flat cel-shading (tiny texture energy), skip detail transfer completely!
        if (meanTexMag < 2.2f) return false

        // Pick a coherent anchor donor offset per tone bucket using nearest clean matching donor
        val step = max(1, donorX.size / 180)
        var appliedAny = false
        for (y in minY..maxY) {
            val rowOff = y * rw
            for (x in minX..maxX) {
                val i = rowOff + x
                if (!artHole[i] || inkLineMask[i] || contourBarrier[i]) continue
                val baseR = colR[i]
                val baseG = colG[i]
                val baseB = colB[i]

                // Find nearest clean donor whose color matches THIS compartment tone tightly
                var bestIdx = -1
                var bestDist = Float.MAX_VALUE
                var k = 0
                while (k < donorX.size) {
                    val dx = donorX[k]
                    val dy = donorY[k]
                    val di = dy * rw + dx
                    val cDist = rgbDist(baseR, baseG, baseB, colR[di], colG[di], colB[di])
                    if (cDist <= 28f) {
                        val sp = hypot((dx - x).toFloat(), (dy - y).toFloat()) + cDist * 1.4f
                        if (sp < bestDist) {
                            bestDist = sp
                            bestIdx = di
                        }
                    }
                    k += step
                }
                if (bestIdx < 0) continue

                // Mirrored ping-pong 16px shift avoids visible 8x8 repeating grid on wide areas
                val ax = bestIdx % rw
                val ay = bestIdx / rw
                val px = (x - minX) % 30
                val py = (y - minY) % 30
                val ox = (if (px < 15) px else 30 - px) - 7
                val oy = (if (py < 15) py else 30 - py) - 7
                val sx = (ax + ox).coerceIn(1, rw - 2)
                val sy = (ay + oy).coerceIn(1, rh - 2)
                val si = sy * rw + sx
                if (!safeZone[si]) continue
                if (rgbDist(baseR, baseG, baseB, colR[si], colG[si], colB[si]) > 28f) continue

                colR[i] = (baseR + hpR[si] * 0.50f).roundToInt().coerceIn(0, 255)
                colG[i] = (baseG + hpG[si] * 0.50f).roundToInt().coerceIn(0, 255)
                colB[i] = (baseB + hpB[si] * 0.50f).roundToInt().coerceIn(0, 255)
                appliedAny = true
            }
        }
        return appliedAny
    }

    private fun segmentsCrossAny(
        x1: Float, y1: Float, x2: Float, y2: Float,
        existing: List<Pair<Pair<Float, Float>, Pair<Float, Float>>>
    ): Boolean {
        for ((p1, p2) in existing) {
            if (segmentsIntersect(x1, y1, x2, y2, p1.first, p1.second, p2.first, p2.second)) return true
        }
        return false
    }

    private fun segmentsIntersect(
        ax: Float, ay: Float, bx: Float, by: Float,
        cx: Float, cy: Float, dx: Float, dy: Float
    ): Boolean {
        fun cross(ox: Float, oy: Float, px: Float, py: Float, qx: Float, qy: Float) =
            (px - ox) * (qy - oy) - (py - oy) * (qx - ox)
        val d1 = cross(ax, ay, bx, by, cx, cy)
        val d2 = cross(ax, ay, bx, by, dx, dy)
        val d3 = cross(cx, cy, dx, dy, ax, ay)
        val d4 = cross(cx, cy, dx, dy, bx, by)
        return ((d1 > 0f && d2 < 0f) || (d1 < 0f && d2 > 0f)) &&
            ((d3 > 0f && d4 < 0f) || (d3 < 0f && d4 > 0f))
    }

    private fun lum(r: Int, g: Int, b: Int): Float = 0.299f * r + 0.587f * g + 0.114f * b

    private fun rgbDist(r1: Int, g1: Int, b1: Int, r2: Int, g2: Int, b2: Int): Float {
        val dr = (r1 - r2).toFloat()
        val dg = (g1 - g2).toFloat()
        val db = (b1 - b2).toFloat()
        return sqrt(dr * dr + dg * dg + db * db)
    }
}
