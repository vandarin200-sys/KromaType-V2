package com.example.engine.retouch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Tier-1 pure offline Retouch engine for Hapus Objek and Clone Stamp (tanpa AI / cloud).
 *
 * 3-Layer Offline Structural Imagination Pipeline:
 * 1. PanelBoundaryInpainter (Stage 0): Detects straight panel borders / solid gutters
 *    (white comic gutters, dark frame margins, solid backgrounds) crossed by the mask
 *    and reconstructs the gutter side (and matching border stroke) razor-sharply first.
 * 2. ContourImagineEngine (Stage 1): Detects broken ink outlines and color silhouettes
 *    entering the hole, bridges opposing endpoints with smooth quadratic Bézier curves,
 *    projects strong unpaired edges toward the panel border, fills enclosed compartments
 *    via barrier-aware coherence propagation, and transfers coherent same-tone high-frequency
 *    textures where artwork actually has fine grain.
 */
object PatchRemoveEngine {

    data class StrokeUndoTile(
        val layerId: String,
        val previousBitmap: Bitmap
    )

    data class NeighborAnalysis(
        val tangentX: Float,
        val tangentY: Float,
        val coherence: Float,
        val meanR: Float,
        val meanG: Float,
        val meanB: Float,
        val sampleCount: Int,
        val summaryOverride: String? = null
    ) {
        val isDirectional: Boolean get() = coherence >= 0.28f && sampleCount >= 16
        val summaryLabel: String
            get() = summaryOverride ?: when {
                isDirectional -> "selaras tepi & bidang"
                sampleCount > 0 -> "selaras warna sekitar"
                else -> "bersih"
            }
    }

    data class RemoveOutput(
        val bitmap: Bitmap,
        val analysis: NeighborAnalysis
    )

    /** Extra pixels around the mask. The generative model benefits from a wider view. */
    private fun contextPadFor(span: Int): Int {
        val base = max(44, min(116, span / 2 + 28))
        return if (LamaInpainter.isAvailable) max(base, min(256, span)) else base
    }

    fun removeMaskedRegion(
        source: Bitmap,
        maskPointsNorm: List<Pair<Float, Float>>,
        brushRadiusNorm: Float = 0.045f,
        featherPx: Int = 2,
        contextReference: Bitmap? = null
    ): Bitmap = removeMaskedRegionWithReport(
        source = source,
        maskPointsNorm = maskPointsNorm,
        brushRadiusNorm = brushRadiusNorm,
        featherPx = featherPx,
        contextReference = contextReference
    ).bitmap

    fun removeMaskedRegionWithReport(
        source: Bitmap,
        maskPointsNorm: List<Pair<Float, Float>>,
        brushRadiusNorm: Float = 0.045f,
        featherPx: Int = 2,
        contextReference: Bitmap? = null
    ): RemoveOutput {
        val emptyAnalysis = NeighborAnalysis(1f, 0f, 0f, 0f, 0f, 0f, 0)
        if (maskPointsNorm.isEmpty() || source.isRecycled) return RemoveOutput(source, emptyAnalysis)
        val w = source.width
        val h = source.height
        val points = maskPointsNorm.filter { it.first.isFinite() && it.second.isFinite() }
        if (points.isEmpty()) return RemoveOutput(source, emptyAnalysis)
        val radPx = (brushRadiusNorm * min(w, h)).coerceIn(8f, 110f)
        val radSq = radPx * radPx
        val radius = radPx.toInt()
        val maxLinkDistNorm = max(0.06f, brushRadiusNorm * 2.4f)
        val centers = points.map { point ->
            (point.first.coerceIn(0f, 1f) * (w - 1)).toInt() to
                (point.second.coerceIn(0f, 1f) * (h - 1)).toInt()
        }
        val centerMinX = centers.minOf { it.first }
        val centerMaxX = centers.maxOf { it.first }
        val centerMinY = centers.minOf { it.second }
        val centerMaxY = centers.maxOf { it.second }
        val maskMinX = max(0, centerMinX - radius)
        val maskMaxX = min(w - 1, centerMaxX + radius)
        val maskMinY = max(0, centerMinY - radius)
        val maskMaxY = min(h - 1, centerMaxY + radius)
        val maskSpan = max(maskMaxX - maskMinX + 1, maskMaxY - maskMinY + 1)
        val contextPad = contextPadFor(maskSpan)
        val left = max(0, maskMinX - contextPad)
        val top = max(0, maskMinY - contextPad)
        val right = min(w, maskMaxX + contextPad + 1)
        val bottom = min(h, maskMaxY + contextPad + 1)
        val roiW = right - left
        val roiH = bottom - top
        if (roiW <= 0 || roiH <= 0) return RemoveOutput(source, emptyAnalysis)

        val mask = BooleanArray(roiW * roiH)
        fun stampDisc(cx: Int, cy: Int) {
            val y0 = max(top, cy - radius)
            val y1 = min(bottom - 1, cy + radius)
            val x0 = max(left, cx - radius)
            val x1 = min(right - 1, cx + radius)
            for (y in y0..y1) {
                val dy = (y - cy).toFloat()
                val rowOff = (y - top) * roiW
                for (x in x0..x1) {
                    val dx = (x - cx).toFloat()
                    if (dx * dx + dy * dy <= radSq) {
                        mask[rowOff + x - left] = true
                    }
                }
            }
        }

        val roiSource = Bitmap.createBitmap(roiW, roiH, Bitmap.Config.ARGB_8888)
        var roiContext: Bitmap? = null
        var resultBitmap: Bitmap? = null
        try {
            Canvas(roiSource).drawBitmap(source, -left.toFloat(), -top.toFloat(), null)
            val context = contextReference?.takeIf { !it.isRecycled }
            if (context != null) {
                val contextBitmap = Bitmap.createBitmap(roiW, roiH, Bitmap.Config.ARGB_8888)
                roiContext = contextBitmap
                val sourceRect = Rect(
                    (left.toLong() * context.width / w).toInt().coerceIn(0, context.width - 1),
                    (top.toLong() * context.height / h).toInt().coerceIn(0, context.height - 1),
                    ((right.toLong() * context.width + w - 1) / w).toInt().coerceIn(1, context.width),
                    ((bottom.toLong() * context.height + h - 1) / h).toInt().coerceIn(1, context.height)
                )
                Canvas(contextBitmap).drawBitmap(
                    context,
                    sourceRect,
                    RectF(0f, 0f, roiW.toFloat(), roiH.toFloat()),
                    Paint(Paint.FILTER_BITMAP_FLAG)
                )
            }

            var prevPt: Pair<Float, Float>? = null
            for ((index, pt) in points.withIndex()) {
                val (cx, cy) = centers[index]
                val prev = prevPt
                if (prev != null) {
                    val distNorm = hypot(pt.first - prev.first, pt.second - prev.second)
                    if (distNorm > 0.002f && distNorm <= maxLinkDistNorm) {
                        val px0 = prev.first.coerceIn(0f, 1f) * (w - 1)
                        val py0 = prev.second.coerceIn(0f, 1f) * (h - 1)
                        val pxDist = hypot(cx - px0, cy - py0)
                        val steps = max(1, (pxDist / max(3f, radPx * 0.35f)).toInt())
                        for (s in 1 until steps) {
                            val t = s.toFloat() / steps.toFloat()
                            stampDisc(
                                (px0 + (cx - px0) * t).toInt(),
                                (py0 + (cy - py0) * t).toInt()
                            )
                        }
                    }
                }
                stampDisc(cx, cy)
                prevPt = pt
            }

            val roiResult = removeMaskArrayInRoi(
                source = roiSource,
                mask = mask,
                featherPx = featherPx,
                contextReference = roiContext
            )
            resultBitmap = roiResult.bitmap
            val output = source.copy(Bitmap.Config.ARGB_8888, true)
                ?: error("Unable to allocate the Remove output bitmap.")
            Canvas(output).drawBitmap(resultBitmap, left.toFloat(), top.toFloat(), null)
            return RemoveOutput(output, roiResult.analysis)
        } finally {
            resultBitmap?.takeIf { it !== roiSource }?.recycle()
            roiContext?.recycle()
            roiSource.recycle()
        }
    }

    /**
     * Runs the exact same offline 3-layer structural inpainting pipeline on an arbitrary
     * pixel selection mask (used by Photoshop Action `Content-Aware Fill` / `cafWorkspace`).
     */
    fun removeMaskArrayWithReport(
        source: Bitmap,
        mask: BooleanArray,
        featherPx: Int = 2,
        contextReference: Bitmap? = null
    ): RemoveOutput {
        val emptyAnalysis = NeighborAnalysis(1f, 0f, 0f, 0f, 0f, 0f, 0)
        if (source.isRecycled || mask.size != source.width * source.height) {
            return RemoveOutput(source, emptyAnalysis)
        }
        val w = source.width
        val h = source.height
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (i in mask.indices) {
            if (!mask[i]) continue
            val x = i % w
            val y = i / w
            minX = min(minX, x)
            minY = min(minY, y)
            maxX = max(maxX, x)
            maxY = max(maxY, y)
        }
        if (maxX < minX || maxY < minY) return RemoveOutput(source, emptyAnalysis)

        val holeW = maxX - minX + 1
        val holeH = maxY - minY + 1
        val pad = contextPadFor(max(holeW, holeH))
        val left = max(0, minX - pad)
        val top = max(0, minY - pad)
        val right = min(w, maxX + pad + 1)
        val bottom = min(h, maxY + pad + 1)
        val roiW = right - left
        val roiH = bottom - top
        val roiMask = BooleanArray(roiW * roiH)
        for (y in top until bottom) {
            System.arraycopy(mask, y * w + left, roiMask, (y - top) * roiW, roiW)
        }

        val roiSource = Bitmap.createBitmap(roiW, roiH, Bitmap.Config.ARGB_8888)
        var roiContext: Bitmap? = null
        var resultBitmap: Bitmap? = null
        try {
            Canvas(roiSource).drawBitmap(source, -left.toFloat(), -top.toFloat(), null)
            val context = contextReference?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
            if (context != null) {
                val contextBitmap = Bitmap.createBitmap(roiW, roiH, Bitmap.Config.ARGB_8888)
                roiContext = contextBitmap
                val sourceRect = Rect(
                    (left.toLong() * context.width / w).toInt().coerceIn(0, context.width - 1),
                    (top.toLong() * context.height / h).toInt().coerceIn(0, context.height - 1),
                    ((right.toLong() * context.width + w - 1) / w).toInt().coerceIn(1, context.width),
                    ((bottom.toLong() * context.height + h - 1) / h).toInt().coerceIn(1, context.height)
                )
                Canvas(contextBitmap).drawBitmap(
                    context,
                    sourceRect,
                    RectF(0f, 0f, roiW.toFloat(), roiH.toFloat()),
                    Paint(Paint.FILTER_BITMAP_FLAG)
                )
            }

            val roiResult = removeMaskArrayInRoi(
                source = roiSource,
                mask = roiMask,
                featherPx = featherPx,
                contextReference = roiContext
            )
            resultBitmap = roiResult.bitmap
            val output = source.copy(Bitmap.Config.ARGB_8888, true)
                ?: error("Unable to allocate the Remove output bitmap.")
            Canvas(output).drawBitmap(resultBitmap, left.toFloat(), top.toFloat(), null)
            return RemoveOutput(output, roiResult.analysis)
        } finally {
            resultBitmap?.takeIf { it !== roiSource }?.recycle()
            roiContext?.recycle()
            roiSource.recycle()
        }
    }

    private fun removeMaskArrayInRoi(
        source: Bitmap,
        mask: BooleanArray,
        featherPx: Int,
        contextReference: Bitmap?
    ): RemoveOutput {
        val emptyAnalysis = NeighborAnalysis(1f, 0f, 0f, 0f, 0f, 0f, 0)
        if (source.isRecycled || mask.size != source.width * source.height) {
            return RemoveOutput(source, emptyAnalysis)
        }
        val w = source.width
        val h = source.height
        val mutable = source.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(w * h)
        mutable.getPixels(pixels, 0, w, 0, 0, w, h)

        var minX = w
        var minY = h
        var maxX = 0
        var maxY = 0
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if (mask[row + x]) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (minX > maxX || minY > maxY) return RemoveOutput(mutable, emptyAnalysis)

        val holeW = maxX - minX + 1
        val holeH = maxY - minY + 1
        val pad = contextPadFor(max(holeW, holeH))
        val rx0 = max(0, minX - pad)
        val ry0 = max(0, minY - pad)
        val rx1 = min(w - 1, maxX + pad)
        val ry1 = min(h - 1, maxY + pad)
        val rw = rx1 - rx0 + 1
        val rh = ry1 - ry0 + 1
        val roiSize = rw * rh

        val lMinX = minX - rx0
        val lMinY = minY - ry0
        val lMaxX = maxX - rx0
        val lMaxY = maxY - ry0

        // Optional scaled composite of other visible layers for neighborhood context on sparse layers
        val ctxScaled: Bitmap? = contextReference
            ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
            ?.let { if (it.width == w && it.height == h) it else Bitmap.createScaledBitmap(it, w, h, true) }
        val ctxPixels = if (ctxScaled != null) {
            IntArray(roiSize).also { ctxScaled.getPixels(it, 0, rw, rx0, ry0, rw, rh) }
        } else null
        if (ctxScaled != null && ctxScaled !== contextReference) {
            ctxScaled.recycle()
        }

        val origHole = BooleanArray(roiSize)
        val filled = BooleanArray(roiSize)
        val originalUntouched = BooleanArray(roiSize)
        val barrierMask = BooleanArray(roiSize) // Stage 0 gutter/border barrier isolated from Stage 1
        val colR = IntArray(roiSize)
        val colG = IntArray(roiSize)
        val colB = IntArray(roiSize)
        val colA = IntArray(roiSize)
        val ownAlpha = IntArray(roiSize)

        var fallbackR = 0L
        var fallbackG = 0L
        var fallbackB = 0L
        var fallbackA = 0L
        var fallbackCount = 0
        var ownDonorCount = 0

        for (y in 0 until rh) {
            val srcRow = (ry0 + y) * w + rx0
            val dstRow = y * rw
            for (x in 0 until rw) {
                val i = dstRow + x
                val c = pixels[srcRow + x]
                val oa = Color.alpha(c)
                val or = Color.red(c)
                val og = Color.green(c)
                val ob = Color.blue(c)
                val inHole = mask[srcRow + x]

                origHole[i] = inHole
                ownAlpha[i] = oa
                colR[i] = or
                colG[i] = og
                colB[i] = ob
                colA[i] = oa

                if (!inHole && oa > 16) {
                    filled[i] = true
                    originalUntouched[i] = true
                    fallbackR += or; fallbackG += og; fallbackB += ob; fallbackA += oa
                    fallbackCount++; ownDonorCount++
                } else if (!inHole && ctxPixels != null && Color.alpha(ctxPixels[i]) > 16) {
                    val cc = ctxPixels[i]
                    colR[i] = Color.red(cc)
                    colG[i] = Color.green(cc)
                    colB[i] = Color.blue(cc)
                    colA[i] = Color.alpha(cc)
                    filled[i] = true
                    originalUntouched[i] = true
                    fallbackR += colR[i]; fallbackG += colG[i]; fallbackB += colB[i]; fallbackA += colA[i]
                    fallbackCount++
                }
            }
        }

        if (fallbackCount == 0) {
            for (y in 0 until rh) {
                val rowOff = (ry0 + y) * w + rx0
                val dstOff = y * rw
                for (x in 0 until rw) {
                    if (origHole[dstOff + x]) pixels[rowOff + x] = Color.TRANSPARENT
                }
            }
            mutable.setPixels(pixels, 0, w, 0, 0, w, h)
            return RemoveOutput(mutable, emptyAnalysis)
        }

        if (ownDonorCount == 0 && ctxPixels != null) {
            val maskFloat = FloatArray(roiSize) { if (origHole[it]) 1f else 0f }
            val softErase = featherMaskBox(maskFloat, rw, rh, featherPx.coerceIn(1, 3))
            for (y in 0 until rh) {
                val rowOff = (ry0 + y) * w + rx0
                val dstOff = y * rw
                for (x in 0 until rw) {
                    val i = dstOff + x
                    val t = softErase[i]
                    if (t <= 0.01f) continue
                    val orig = pixels[rowOff + x]
                    val na = (Color.alpha(orig) * (1f - t)).toInt().coerceIn(0, 255)
                    pixels[rowOff + x] = if (na <= 1) Color.TRANSPARENT else Color.argb(na, Color.red(orig), Color.green(orig), Color.blue(orig))
                }
            }
            mutable.setPixels(pixels, 0, w, 0, 0, w, h)
            return RemoveOutput(mutable, NeighborAnalysis(1f, 0f, 0f, 0f, 0f, 0f, 0))
        }

        val meanR = (fallbackR.toFloat() / fallbackCount) / 255f
        val meanG = (fallbackG.toFloat() / fallbackCount) / 255f
        val meanB = (fallbackB.toFloat() / fallbackCount) / 255f
        val fallbackAInt = (fallbackA.toFloat() / fallbackCount).toInt().coerceIn(0, 255)

        val analysis = analyzeNeighborRing(
            colR, colG, colB, originalUntouched, origHole, rw, rh,
            meanR, meanG, meanB, fallbackCount
        )

        // Stage 0: Reconstruct crisp straight panel borders / solid gutters first
        val boundary = PanelBoundaryInpainter.tryReconstruct(
            rw = rw, rh = rh,
            minX = lMinX, minY = lMinY, maxX = lMaxX, maxY = lMaxY,
            origHole = origHole, originalUntouched = originalUntouched,
            filled = filled, barrierMask = barrierMask,
            colR = colR, colG = colG, colB = colB, colA = colA,
            ownDonorCount = ownDonorCount, fallbackA = fallbackAInt
        )

        // Stage 1: Identify remaining artwork-side hole pixels
        val artHole = BooleanArray(roiSize)
        var remaining = 0
        for (i in 0 until roiSize) {
            if (origHole[i] && !filled[i]) {
                artHole[i] = true
                remaining++
            }
        }

        var summaryOverride: String? = null
        if (remaining > 0) {
            // Mark untouched solid-gutter pixels so Stage 1 NEVER leaks gutter color into artwork
            val excludedDonor = BooleanArray(roiSize)
            if (boundary.applied) {
                for (i in 0 until roiSize) {
                    if (barrierMask[i]) {
                        excludedDonor[i] = true
                    } else if (originalUntouched[i] &&
                        PanelBoundaryInpainter.rgbDist(
                            colR[i], colG[i], colB[i],
                            boundary.gutterR, boundary.gutterG, boundary.gutterB
                        ) <= 22f
                    ) {
                        excludedDonor[i] = true
                    }
                }
            }

            // Stage 1: LaMa generative fill for anything larger than a speck, otherwise the
            // native Rust engine, otherwise pure-Kotlin ContourImagineEngine.
            val lamaApplied = remaining >= 256 &&
                LamaInpainter.fill(rw, rh, artHole, colR, colG, colB)
            if (lamaApplied) {
                for (i in 0 until roiSize) if (artHole[i]) colA[i] = fallbackAInt
            }
            val rustApplied = !lamaApplied && NativeRustRemoveEngine.inpaintRoi(
                rw = rw,
                rh = rh,
                holeMask = artHole,
                excludedDonor = excludedDonor,
                colR = colR,
                colG = colG,
                colB = colB,
                colA = colA,
                featherPx = featherPx.coerceIn(1, 8)
            )
            summaryOverride = if (lamaApplied) {
                "AI LaMa"
            } else if (rustApplied) {
                NativeRustRemoveEngine.lastEngineTag
            } else {
                val imagine = ContourImagineEngine.reconstruct(
                    rw = rw, rh = rh,
                    minX = lMinX, minY = lMinY, maxX = lMaxX, maxY = lMaxY,
                    artHole = artHole,
                    origHole = origHole,
                    originalUntouched = originalUntouched,
                    excludedDonor = excludedDonor,
                    barrierMask = barrierMask,
                    colR = colR, colG = colG, colB = colB, colA = colA,
                    fallbackA = fallbackAInt,
                    enableTexture = true
                )
                imagine.summaryTag
            }
            if (!lamaApplied && remaining >= 256) {
                LamaInpainter.lastSkipReason?.let { summaryOverride = "$summaryOverride · $it" }
            }
        } else if (boundary.applied) {
            summaryOverride = if (boundary.hasStroke) "garis panel & tepi lurus" else "tepi panel bersih"
        }

        val finalAnalysis = if (summaryOverride != null) {
            analysis.copy(summaryOverride = summaryOverride)
        } else analysis

        // Write reconstructed pixels back cleanly (zero dark-rim bleed on Stage 0 gutter/border!)
        for (y in 0 until rh) {
            val rowOff = (ry0 + y) * w + rx0
            val dstOff = y * rw
            for (x in 0 until rw) {
                val i = dstOff + x
                if (!origHole[i]) continue
                pixels[rowOff + x] = Color.argb(
                    colA[i].coerceIn(0, 255),
                    colR[i].coerceIn(0, 255),
                    colG[i].coerceIn(0, 255),
                    colB[i].coerceIn(0, 255)
                )
            }
        }
        mutable.setPixels(pixels, 0, w, 0, 0, w, h)
        return RemoveOutput(mutable, finalAnalysis)
    }

    private fun analyzeNeighborRing(
        colR: IntArray,
        colG: IntArray,
        colB: IntArray,
        originalUntouched: BooleanArray,
        origHole: BooleanArray,
        rw: Int,
        rh: Int,
        meanR: Float,
        meanG: Float,
        meanB: Float,
        sampleCount: Int
    ): NeighborAnalysis {
        var jxx = 0.0
        var jyy = 0.0
        var jxy = 0.0
        var samples = 0

        for (y in 2 until rh - 2) {
            val rowOff = y * rw
            for (x in 2 until rw - 2) {
                val i = rowOff + x
                if (!originalUntouched[i] || origHole[i]) continue
                if (origHole[i - 1] || origHole[i + 1] || origHole[i - rw] || origHole[i + rw]) continue
                val lL = (0.299f * colR[i - 1] + 0.587f * colG[i - 1] + 0.114f * colB[i - 1]) / 255f
                val lR = (0.299f * colR[i + 1] + 0.587f * colG[i + 1] + 0.114f * colB[i + 1]) / 255f
                val lT = (0.299f * colR[i - rw] + 0.587f * colG[i - rw] + 0.114f * colB[i - rw]) / 255f
                val lB = (0.299f * colR[i + rw] + 0.587f * colG[i + rw] + 0.114f * colB[i + rw]) / 255f
                val gx = (lR - lL).toDouble()
                val gy = (lB - lT).toDouble()
                val magSq = gx * gx + gy * gy
                if (magSq < 0.0008) continue
                jxx += gx * gx; jyy += gy * gy; jxy += gx * gy; samples++
            }
        }
        if (samples < 12) return NeighborAnalysis(1f, 0f, 0f, meanR, meanG, meanB, sampleCount)
        val trace = jxx + jyy
        val diff = jxx - jyy
        val root = sqrt(diff * diff + 4.0 * jxy * jxy)
        val lambda1 = 0.5 * (trace + root)
        val lambda2 = 0.5 * (trace - root)
        val coherence = if (lambda1 + lambda2 > 1e-6) {
            ((lambda1 - lambda2) / (lambda1 + lambda2)).toFloat().coerceIn(0f, 1f)
        } else 0f
        val gradAngle = 0.5 * atan2(2.0 * jxy, diff)
        return NeighborAnalysis(
            tangentX = (-sin(gradAngle)).toFloat(),
            tangentY = cos(gradAngle).toFloat(),
            coherence = coherence,
            meanR = meanR,
            meanG = meanG,
            meanB = meanB,
            sampleCount = sampleCount
        )
    }

    /**
     * Fast ROI-only feathered Clone Stamp dab with SrcOver alpha compositing.
     * Pass [sourceSnapshot] from stroke start to avoid copying newly painted pixels onto themselves.
     */
    fun cloneStampDab(
        target: Bitmap,
        srcNormX: Float,
        srcNormY: Float,
        dstNormX: Float,
        dstNormY: Float,
        radiusNorm: Float = 0.045f,
        hardness: Float = 0.55f,
        opacity: Float = 1f,
        sourceSnapshot: Bitmap? = null
    ): Bitmap {
        if (target.isRecycled) return target
        val w = target.width
        val h = target.height
        val mutable = if (target.isMutable && target.config == Bitmap.Config.ARGB_8888) {
            target
        } else {
            target.copy(Bitmap.Config.ARGB_8888, true)
        }
        val sampleBmp = sourceSnapshot?.takeIf { !it.isRecycled && it.width == w && it.height == h } ?: mutable

        val radPx = (radiusNorm * min(w, h)).coerceIn(6f, 110f)
        val rInt = radPx.toInt() + 1
        val cx = (dstNormX.coerceIn(0f, 1f) * (w - 1)).toInt()
        val cy = (dstNormY.coerceIn(0f, 1f) * (h - 1)).toInt()
        val dxOff = ((srcNormX - dstNormX) * (w - 1)).toInt()
        val dyOff = ((srcNormY - dstNormY) * (h - 1)).toInt()

        val x0 = max(0, cx - rInt)
        val y0 = max(0, cy - rInt)
        val x1 = min(w - 1, cx + rInt)
        val y1 = min(h - 1, cy + rInt)
        val roiW = x1 - x0 + 1
        val roiH = y1 - y0 + 1
        if (roiW <= 0 || roiH <= 0) return mutable

        val dstBuf = IntArray(roiW * roiH)
        mutable.getPixels(dstBuf, 0, roiW, x0, y0, roiW, roiH)

        val sx0 = (x0 + dxOff).coerceIn(0, w - 1)
        val sy0 = (y0 + dyOff).coerceIn(0, h - 1)
        val sx1 = (x1 + dxOff).coerceIn(0, w - 1)
        val sy1 = (y1 + dyOff).coerceIn(0, h - 1)
        val srcRoiW = sx1 - sx0 + 1
        val srcRoiH = sy1 - sy0 + 1
        val srcBuf = IntArray(srcRoiW * srcRoiH)
        sampleBmp.getPixels(srcBuf, 0, srcRoiW, sx0, sy0, srcRoiW, srcRoiH)

        val inner = hardness.coerceIn(0.05f, 0.98f) * 0.9f
        val maxAlpha = opacity.coerceIn(0.05f, 1f)

        for (ry in 0 until roiH) {
            val y = y0 + ry
            val dy = (y - cy).toFloat()
            val dySq = dy * dy
            val sy = (y + dyOff).coerceIn(sy0, sy1) - sy0
            val srcRow = sy * srcRoiW
            val dstRow = ry * roiW
            for (rx in 0 until roiW) {
                val x = x0 + rx
                val dx = (x - cx).toFloat()
                val dist = sqrt(dx * dx + dySq) / radPx
                if (dist >= 1f) continue

                val falloff = if (dist <= inner) 1f else (1f - (dist - inner) / (1f - inner)).coerceIn(0f, 1f)
                val brushA = falloff * maxAlpha

                val sx = (x + dxOff).coerceIn(sx0, sx1) - sx0
                val srcC = srcBuf[srcRow + sx]
                val sa = (Color.alpha(srcC) / 255f) * brushA
                if (sa <= 0.004f) continue

                val dstC = dstBuf[dstRow + rx]
                val da = Color.alpha(dstC) / 255f
                val outA = sa + da * (1f - sa)
                if (outA <= 0.004f) continue

                val sr = Color.red(srcC) / 255f
                val sg = Color.green(srcC) / 255f
                val sb = Color.blue(srcC) / 255f
                val dr = Color.red(dstC) / 255f
                val dg = Color.green(dstC) / 255f
                val db = Color.blue(dstC) / 255f

                val outR = (sr * sa + dr * da * (1f - sa)) / outA
                val outG = (sg * sa + dg * da * (1f - sa)) / outA
                val outB = (sb * sa + db * da * (1f - sa)) / outA

                dstBuf[dstRow + rx] = Color.argb(
                    (outA * 255f).toInt().coerceIn(0, 255),
                    (outR * 255f).toInt().coerceIn(0, 255),
                    (outG * 255f).toInt().coerceIn(0, 255),
                    (outB * 255f).toInt().coerceIn(0, 255)
                )
            }
        }
        mutable.setPixels(dstBuf, 0, roiW, x0, y0, roiW, roiH)
        return mutable
    }

    private fun featherMaskBox(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        val hPass = FloatArray(w * h)
        val out = FloatArray(w * h)
        val inv = 1f / (2 * radius + 1)
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                var s = 0f
                for (k in -radius..radius) s += src[rowOff + (x + k).coerceIn(0, w - 1)]
                hPass[rowOff + x] = s * inv
            }
        }
        for (y in 0 until h) {
            val dstRow = y * w
            for (x in 0 until w) {
                var s = 0f
                for (k in -radius..radius) s += hPass[(y + k).coerceIn(0, h - 1) * w + x]
                out[dstRow + x] = s * inv
            }
        }
        return out
    }
}
