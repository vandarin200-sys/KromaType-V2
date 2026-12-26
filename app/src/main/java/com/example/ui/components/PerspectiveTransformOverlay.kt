package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.model.CanvasViewportTransform
import com.example.engine.retouch.PerspectiveTransformEngine
import com.example.engine.retouch.QuadCornersNorm
import com.example.engine.retouch.QuadTransformState
import com.example.engine.retouch.SelectionEngine
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.StudioBackdrop
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Interactive 4-corner Free Distort / Perspective / Skew overlay synced to
 * CanvasViewport's exact CanvasViewportTransform.
 * Shows live hardware-projected preview + perspective grid + 4 draggable corner handles.
 */
@Composable
fun PerspectiveTransformOverlay(
    state: QuadTransformState,
    previewBitmap: Bitmap?,
    viewportTransform: CanvasViewportTransform,
    onUpdateCorners: (QuadCornersNorm) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!state.active || !viewportTransform.isValid) return

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val latestState by rememberUpdatedState(state)
    val latestTransform by rememberUpdatedState(viewportTransform)
    val latestOnUpdate by rememberUpdatedState(onUpdateCorners)
    var activeCornerIdx by remember { mutableIntStateOf(-1) }

    val handleHitRadiusPx = with(density) { 28.dp.toPx() }
    val handleDrawRadiusPx = with(density) { 9.dp.toPx() }
    val handleRingRadiusPx = with(density) { 14.dp.toPx() }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("perspective_transform_overlay")
            .pointerInput(state.targetLayerId) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val vt = latestTransform
                    if (!vt.isValid || vt.docWidthPx <= 1f || vt.docHeightPx <= 1f) return@awaitEachGesture
                    val cx = vt.docLeft + vt.docWidthPx * 0.5f
                    val cy = vt.docTop + vt.docHeightPx * 0.5f

                    fun toUnrotated(p: Offset): Offset {
                        if (abs(vt.rotationDeg) <= 0.02f) return p
                        val (rx, ry) = SelectionEngine.rotatePoint(p.x, p.y, cx, cy, -vt.rotationDeg)
                        return Offset(rx, ry)
                    }

                    val downLocal = toUnrotated(down.position)
                    val corners = latestState.corners.toPointList()
                    var hitIdx = -1
                    var bestDist = handleHitRadiusPx
                    corners.forEachIndexed { idx, (nx, ny) ->
                        val sx = vt.docLeft + nx * vt.docWidthPx
                        val sy = vt.docTop + ny * vt.docHeightPx
                        val d = hypot(downLocal.x - sx, downLocal.y - sy)
                        if (d < bestDist) {
                            bestDist = d
                            hitIdx = idx
                        }
                    }

                    if (hitIdx < 0) return@awaitEachGesture
                    down.consume()
                    activeCornerIdx = hitIdx
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                    var prevLocal = downLocal
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.pressed) {
                            val curLocal = toUnrotated(change.position)
                            val dxNorm = (curLocal.x - prevLocal.x) / vt.docWidthPx
                            val dyNorm = (curLocal.y - prevLocal.y) / vt.docHeightPx
                            prevLocal = curLocal
                            if (abs(dxNorm) > 1e-5f || abs(dyNorm) > 1e-5f) {
                                val next = PerspectiveTransformEngine.applyCornerDrag(
                                    current = latestState.corners,
                                    handleIndex = hitIdx,
                                    dx = dxNorm,
                                    dy = dyNorm,
                                    mode = latestState.mode
                                )
                                latestOnUpdate(next)
                            }
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })

                    activeCornerIdx = -1
                }
            }
    ) {
        val vt = viewportTransform
        val docCenter = Offset(vt.docLeft + vt.docWidthPx * 0.5f, vt.docTop + vt.docHeightPx * 0.5f)
        val q = state.corners

        fun toScreen(pt: Pair<Float, Float>): Offset = Offset(
            vt.docLeft + pt.first * vt.docWidthPx,
            vt.docTop + pt.second * vt.docHeightPx
        )

        rotate(degrees = vt.rotationDeg, pivot = docCenter) {
            // Live hardware-projected bitmap preview inside the warped quad
            if (previewBitmap != null && !previewBitmap.isRecycled) {
                val tl = toScreen(q.tl)
                val tr = toScreen(q.tr)
                val br = toScreen(q.br)
                val bl = toScreen(q.bl)
                drawIntoCanvas { canvas ->
                    val src = floatArrayOf(
                        0f, 0f,
                        previewBitmap.width.toFloat(), 0f,
                        previewBitmap.width.toFloat(), previewBitmap.height.toFloat(),
                        0f, previewBitmap.height.toFloat()
                    )
                    val dst = floatArrayOf(
                        tl.x, tl.y,
                        tr.x, tr.y,
                        br.x, br.y,
                        bl.x, bl.y
                    )
                    val mat = Matrix()
                    if (mat.setPolyToPoly(src, 0, dst, 0, 4)) {
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                        canvas.nativeCanvas.drawBitmap(previewBitmap, mat, paint)
                    }
                }
            }

            // Internal rule-of-thirds perspective guide grid
            val gridDash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            listOf(1f / 3f, 2f / 3f).forEach { t ->
                val v0 = toScreen(PerspectiveTransformEngine.interpolateQuad(q, t, 0f))
                val v1 = toScreen(PerspectiveTransformEngine.interpolateQuad(q, t, 1f))
                val h0 = toScreen(PerspectiveTransformEngine.interpolateQuad(q, 0f, t))
                val h1 = toScreen(PerspectiveTransformEngine.interpolateQuad(q, 1f, t))
                drawLine(Color.Black.copy(alpha = 0.45f), v0, v1, strokeWidth = 2f)
                drawLine(AccentIvory.copy(alpha = 0.65f), v0, v1, strokeWidth = 1f, pathEffect = gridDash)
                drawLine(Color.Black.copy(alpha = 0.45f), h0, h1, strokeWidth = 2f)
                drawLine(AccentIvory.copy(alpha = 0.65f), h0, h1, strokeWidth = 1f, pathEffect = gridDash)
            }

            // Outer warped quad outline
            val tl = toScreen(q.tl)
            val tr = toScreen(q.tr)
            val br = toScreen(q.br)
            val bl = toScreen(q.bl)
            val outline = Path().apply {
                moveTo(tl.x, tl.y)
                lineTo(tr.x, tr.y)
                lineTo(br.x, br.y)
                lineTo(bl.x, bl.y)
                close()
            }
            drawPath(outline, Color.Black.copy(alpha = 0.6f), style = Stroke(width = 3.2.dp.toPx()))
            drawPath(outline, AccentCoral, style = Stroke(width = 1.6.dp.toPx()))

            // 4 draggable corner handles
            listOf(tl, tr, br, bl).forEachIndexed { idx, pt ->
                val isActive = idx == activeCornerIdx
                if (isActive) {
                    drawCircle(AccentCoral.copy(alpha = 0.28f), radius = handleRingRadiusPx * 1.4f, center = pt)
                }
                drawCircle(StudioBackdrop, radius = handleDrawRadiusPx + 2.dp.toPx(), center = pt)
                drawCircle(if (isActive) AccentCoral else AccentIvory, radius = handleDrawRadiusPx, center = pt)
                drawCircle(StudioBackdrop, radius = 3.dp.toPx(), center = pt)
            }
        }
    }
}
