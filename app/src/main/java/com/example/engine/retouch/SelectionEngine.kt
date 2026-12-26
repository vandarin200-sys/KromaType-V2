package com.example.engine.retouch

import com.example.engine.model.CanvasSelection
import com.example.engine.model.SelectionShape
import kotlin.math.abs

/**
 * Pure-Kotlin selection geometry evaluator supporting Rect, Ellipse, Lasso polygon,
 * Select All, Invert, Expand, and Contract. Safe to call on JVM unit tests and Android runtime.
 */
object SelectionEngine {

    /**
     * Returns true if normalized document coordinate (nx, ny) is inside the active selection.
     * If [selection] is null, every pixel is editable.
     */
    fun contains(
        selection: CanvasSelection?,
        nx: Float,
        ny: Float,
        docWidth: Int,
        docHeight: Int
    ): Boolean {
        if (selection == null) return true
        val exNormX = selection.expandPx / docWidth.coerceAtLeast(1).toFloat()
        val exNormY = selection.expandPx / docHeight.coerceAtLeast(1).toFloat()

        val rawInside = when (selection.shape) {
            SelectionShape.ALL -> true
            SelectionShape.RECT -> {
                val l = (minOf(selection.leftNorm, selection.rightNorm) - exNormX)
                val r = (maxOf(selection.leftNorm, selection.rightNorm) + exNormX)
                val t = (minOf(selection.topNorm, selection.bottomNorm) - exNormY)
                val b = (maxOf(selection.topNorm, selection.bottomNorm) + exNormY)
                nx in l..r && ny in t..b
            }
            SelectionShape.ELLIPSE -> {
                val l = minOf(selection.leftNorm, selection.rightNorm) - exNormX
                val r = maxOf(selection.leftNorm, selection.rightNorm) + exNormX
                val t = minOf(selection.topNorm, selection.bottomNorm) - exNormY
                val b = maxOf(selection.topNorm, selection.bottomNorm) + exNormY
                val cx = (l + r) * 0.5f
                val cy = (t + b) * 0.5f
                val rx = ((r - l) * 0.5f).coerceAtLeast(1e-4f)
                val ry = ((b - t) * 0.5f).coerceAtLeast(1e-4f)
                val dx = (nx - cx) / rx
                val dy = (ny - cy) / ry
                (dx * dx + dy * dy) <= 1f
            }
            SelectionShape.LASSO -> {
                val pts = selection.polygonNorm
                if (pts.size < 3) return !selection.inverted
                val insidePoly = pointInPolygon(nx, ny, pts)
                if (insidePoly) true
                else if (selection.expandPx > 0.5f) {
                    val thresh = maxOf(abs(exNormX), abs(exNormY))
                    pts.any { (px, py) ->
                        val dx = nx - px
                        val dy = ny - py
                        dx * dx + dy * dy <= thresh * thresh
                    }
                } else false
            }
        }
        return if (selection.inverted) !rawInside else rawInside
    }

    /** Ray-casting even-odd polygon containment check. */
    fun pointInPolygon(x: Float, y: Float, poly: List<Pair<Float, Float>>): Boolean {
        if (com.example.engine.core.NativeRustCore.isLoaded && poly.isNotEmpty()) {
            val flat = FloatArray(poly.size * 2)
            for (i in poly.indices) {
                flat[i * 2] = poly[i].first
                flat[i * 2 + 1] = poly[i].second
            }
            com.example.engine.core.NativeRustCore.pointInPolygon(x, y, flat)?.let { return it }
        }
        var inside = false
        var j = poly.lastIndex
        for (i in poly.indices) {
            val xi = poly[i].first
            val yi = poly[i].second
            val xj = poly[j].first
            val yj = poly[j].second
            val intersects = ((yi > y) != (yj > y)) &&
                (x < (xj - xi) * (y - yi) / ((yj - yi).takeIf { abs(it) > 1e-6f } ?: 1e-6f) + xi)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    /** Pure-Kotlin pinch-zoom anchor math ensuring the centroid under fingers never drifts. */
    fun computeAnchoredZoomPan(
        currentPanX: Float,
        currentPanY: Float,
        currentZoom: Float,
        nextZoom: Float,
        centroidOffsetFromCenterX: Float,
        centroidOffsetFromCenterY: Float,
        panDeltaX: Float,
        panDeltaY: Float
    ): Pair<Float, Float> {
        val ratio = nextZoom / currentZoom.coerceAtLeast(1e-4f)
        val nx = (currentPanX - centroidOffsetFromCenterX) * ratio + centroidOffsetFromCenterX + panDeltaX
        val ny = (currentPanY - centroidOffsetFromCenterY) * ratio + centroidOffsetFromCenterY + panDeltaY
        return nx to ny
    }

    /** Normalizes any angle in degrees into (-180, 180]. */
    fun normalizeAngleDeg(deg: Float): Float {
        com.example.engine.core.NativeRustCore.normalizeAngleDeg(deg)?.let { return it }
        var a = deg % 360f
        if (a > 180f) a -= 360f
        if (a <= -180f) a += 360f
        return a
    }

    /** Snaps canvas rotation gently to cardinal angles (0, ±90, ±180) within thresholdDeg. */
    fun snapCanvasRotation(rawDeg: Float, thresholdDeg: Float = 3.0f): Pair<Float, Boolean> {
        com.example.engine.core.NativeRustCore.snapCanvasRotation(rawDeg, thresholdDeg)?.let { return it }
        val norm = normalizeAngleDeg(rawDeg)
        val targets = floatArrayOf(0f, 90f, -90f, 180f, -180f)
        for (t in targets) {
            if (kotlin.math.abs(norm - t) <= thresholdDeg) {
                return (if (t == -180f) 180f else t) to true
            }
        }
        return norm to false
    }

    /** Rotates a 2D point around pivot by deg (clockwise in screen space). */
    fun rotatePoint(px: Float, py: Float, pivotX: Float, pivotY: Float, deg: Float): Pair<Float, Float> {
        com.example.engine.core.NativeRustCore.rotatePoint(px, py, pivotX, pivotY, deg)?.let { return it }
        if (kotlin.math.abs(deg) < 1e-4f) return px to py
        val rad = Math.toRadians(deg.toDouble())
        val c = kotlin.math.cos(rad).toFloat()
        val s = kotlin.math.sin(rad).toFloat()
        val dx = px - pivotX
        val dy = py - pivotY
        return (pivotX + dx * c - dy * s) to (pivotY + dx * s + dy * c)
    }

    /** Computes new pan offset when zooming and rotating simultaneously around the finger centroid. */
    fun computeAnchoredTransformPan(
        currentPanX: Float,
        currentPanY: Float,
        currentZoom: Float,
        nextZoom: Float,
        rotationDeltaDeg: Float,
        centroidOffsetFromCenterX: Float,
        centroidOffsetFromCenterY: Float,
        panDeltaX: Float,
        panDeltaY: Float
    ): Pair<Float, Float> {
        val ratio = nextZoom / currentZoom.coerceAtLeast(1e-4f)
        val scaledX = (currentPanX - centroidOffsetFromCenterX) * ratio
        val scaledY = (currentPanY - centroidOffsetFromCenterY) * ratio
        val (rotX, rotY) = rotatePoint(scaledX, scaledY, 0f, 0f, rotationDeltaDeg)
        return (rotX + centroidOffsetFromCenterX + panDeltaX) to (rotY + centroidOffsetFromCenterY + panDeltaY)
    }

    /** Computes memory-safe render scale so very tall webtoon/manhwa strips remain readable. */
    fun computeSmartPreviewScale(docWidth: Int, docHeight: Int, maxDim: Int = 960, maxPixels: Long = 6_000_000L): Float {
        com.example.engine.core.NativeRustCore.computeSmartPreviewScale(docWidth, docHeight, maxDim, maxPixels)
            ?.let { return it }
        val safeW = docWidth.coerceAtLeast(1).toFloat()
        val safeH = docHeight.coerceAtLeast(1).toFloat()
        val aspect = maxOf(safeW, safeH) / minOf(safeW, safeH)
        return if (aspect >= 2.2f) {
            // Long vertical/horizontal image (webtoon/manhwa): budget by pixel count so width stays sharp!
            val pixelScale = kotlin.math.sqrt(maxPixels.toDouble() / (safeW * safeH)).toFloat()
            minOf(1f, pixelScale)
        } else {
            val longest = maxOf(safeW, safeH)
            if (longest > maxDim) maxDim.toFloat() / longest else 1f
        }
    }
}
