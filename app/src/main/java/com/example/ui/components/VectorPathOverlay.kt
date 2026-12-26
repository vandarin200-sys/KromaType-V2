package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.comic.ComicAndVectorEngine
import com.example.engine.comic.VectorAnchorNode
import com.example.engine.comic.VectorPathState
import com.example.engine.model.CanvasViewportTransform
import com.example.engine.retouch.SelectionEngine
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.StudioBackdrop
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Interactive Pen Tool / Cubic Bezier Path overlay synced to CanvasViewportTransform.
 * - Tap empty canvas to place a new anchor point.
 * - Drag any anchor point to reposition it.
 * - Drag either Bezier tangent handle on the selected node to sculpt smooth curves.
 */
@Composable
fun VectorPathOverlay(
    state: VectorPathState,
    strokeColor: Int,
    strokeWidthPx: Float,
    opacity: Float,
    viewportTransform: CanvasViewportTransform,
    onUpdatePath: (VectorPathState) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!viewportTransform.isValid) return

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val latestState by rememberUpdatedState(state)
    val latestTransform by rememberUpdatedState(viewportTransform)
    val latestOnUpdate by rememberUpdatedState(onUpdatePath)

    val hitRadiusPx = with(density) { 26.dp.toPx() }
    val moveSlopPx = with(density) { 4.dp.toPx() }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("vector_path_overlay")
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val vt = latestTransform
                    if (!vt.isValid || vt.docWidthPx <= 1f || vt.docHeightPx <= 1f) return@awaitEachGesture
                    val cx = vt.docLeft + vt.docWidthPx * 0.5f
                    val cy = vt.docTop + vt.docHeightPx * 0.5f

                    fun toLocalScreen(p: Offset): Offset {
                        if (abs(vt.rotationDeg) <= 0.02f) return p
                        val (rx, ry) = SelectionEngine.rotatePoint(p.x, p.y, cx, cy, -vt.rotationDeg)
                        return Offset(rx, ry)
                    }

                    fun toNorm(p: Offset): Pair<Float, Float> =
                        ((p.x - vt.docLeft) / vt.docWidthPx).coerceIn(0f, 1f) to
                            ((p.y - vt.docTop) / vt.docHeightPx).coerceIn(0f, 1f)

                    val downLocal = toLocalScreen(down.position)
                    val curState = latestState

                    // Hit test order: 1) tangent handles of selected node, 2) anchor nodes, 3) add new anchor
                    var dragKind = 0 // 0=new, 1=anchor, 2=outHandle, 3=inHandle
                    var hitIdx = -1
                    val selIdx = curState.selectedNodeIndex

                    if (selIdx in curState.nodes.indices) {
                        val n = curState.nodes[selIdx]
                        if (abs(n.handleDx) > 0.002f || abs(n.handleDy) > 0.002f) {
                            val outSx = vt.docLeft + n.outX * vt.docWidthPx
                            val outSy = vt.docTop + n.outY * vt.docHeightPx
                            val inSx = vt.docLeft + n.inX * vt.docWidthPx
                            val inSy = vt.docTop + n.inY * vt.docHeightPx
                            if (hypot(downLocal.x - outSx, downLocal.y - outSy) < hitRadiusPx) {
                                dragKind = 2
                                hitIdx = selIdx
                            } else if (hypot(downLocal.x - inSx, downLocal.y - inSy) < hitRadiusPx) {
                                dragKind = 3
                                hitIdx = selIdx
                            }
                        }
                    }

                    if (hitIdx < 0) {
                        var best = hitRadiusPx
                        curState.nodes.forEachIndexed { idx, n ->
                            val sx = vt.docLeft + n.x * vt.docWidthPx
                            val sy = vt.docTop + n.y * vt.docHeightPx
                            val d = hypot(downLocal.x - sx, downLocal.y - sy)
                            if (d < best) {
                                best = d
                                hitIdx = idx
                                dragKind = 1
                            }
                        }
                    }

                    down.consume()

                    if (dragKind == 0) {
                        val (nx, ny) = toNorm(downLocal)
                        val newNode = VectorAnchorNode(nx, ny, 0f, 0f, smooth = false)
                        val addedIdx = curState.nodes.size
                        latestOnUpdate(curState.copy(nodes = curState.nodes + newNode, selectedNodeIndex = addedIdx))
                        hitIdx = addedIdx
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    } else if (dragKind == 1) {
                        latestOnUpdate(curState.copy(selectedNodeIndex = hitIdx))
                    }

                    var moved = false
                    do {
                        val event = awaitPointerEvent()
                        val ch = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (ch.pressed) {
                            val curLocal = toLocalScreen(ch.position)
                            val dist = hypot(curLocal.x - downLocal.x, curLocal.y - downLocal.y)
                            if (dist > moveSlopPx) moved = true
                            if (moved && hitIdx in latestState.nodes.indices) {
                                val (nx, ny) = toNorm(curLocal)
                                val nodes = latestState.nodes.toMutableList()
                                val target = nodes[hitIdx]
                                nodes[hitIdx] = when (dragKind) {
                                    0 -> target.copy(
                                        handleDx = (nx - target.x).coerceIn(-0.4f, 0.4f),
                                        handleDy = (ny - target.y).coerceIn(-0.4f, 0.4f),
                                        smooth = true
                                    )
                                    1 -> target.copy(x = nx, y = ny)
                                    2 -> target.copy(
                                        handleDx = (nx - target.x).coerceIn(-0.4f, 0.4f),
                                        handleDy = (ny - target.y).coerceIn(-0.4f, 0.4f),
                                        smooth = true
                                    )
                                    else -> target.copy(
                                        handleDx = (target.x - nx).coerceIn(-0.4f, 0.4f),
                                        handleDy = (target.y - ny).coerceIn(-0.4f, 0.4f),
                                        smooth = true
                                    )
                                }
                                latestOnUpdate(latestState.copy(nodes = nodes, selectedNodeIndex = hitIdx))
                            }
                            ch.consume()
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    ) {
        val vt = viewportTransform
        val docCenter = Offset(vt.docLeft + vt.docWidthPx * 0.5f, vt.docTop + vt.docHeightPx * 0.5f)
        val nodes = state.nodes

        rotate(degrees = vt.rotationDeg, pivot = docCenter) {
            if (nodes.size >= 2) {
                val path = ComicAndVectorEngine.buildVectorPath(
                    nodes = nodes,
                    closed = state.closed,
                    width = vt.docWidthPx,
                    height = vt.docHeightPx
                ).asComposePath().apply {
                    translate(Offset(vt.docLeft, vt.docTop))
                }
                val previewColor = Color(strokeColor).copy(alpha = opacity.coerceIn(0.25f, 1f))
                if (state.fillEnabled && state.closed && nodes.size >= 3) {
                    drawPath(path, previewColor)
                } else {
                    val drawW = (strokeWidthPx * (vt.docWidthPx / 320f)).coerceIn(2f, 60f)
                    drawPath(path, previewColor, style = Stroke(width = drawW, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                // Crisp guide outline so path stays visible even on matching color background
                drawPath(path, AccentCoral.copy(alpha = 0.85f), style = Stroke(width = 1.2.dp.toPx()))
            }

            // Tangent handles for selected node
            val dash = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
            if (state.selectedNodeIndex in nodes.indices) {
                val n = nodes[state.selectedNodeIndex]
                if (abs(n.handleDx) > 0.002f || abs(n.handleDy) > 0.002f) {
                    val outP = Offset(vt.docLeft + n.outX * vt.docWidthPx, vt.docTop + n.outY * vt.docHeightPx)
                    val inP = Offset(vt.docLeft + n.inX * vt.docWidthPx, vt.docTop + n.inY * vt.docHeightPx)
                    drawLine(AccentIvory.copy(alpha = 0.7f), inP, outP, strokeWidth = 1.2.dp.toPx(), pathEffect = dash)
                    listOf(inP, outP).forEach { hp ->
                        drawCircle(StudioBackdrop, 6.dp.toPx(), hp)
                        drawCircle(AccentIvory, 4.5.dp.toPx(), hp)
                    }
                }
            }

            // Anchor nodes
            nodes.forEachIndexed { idx, n ->
                val pt = Offset(vt.docLeft + n.x * vt.docWidthPx, vt.docTop + n.y * vt.docHeightPx)
                val selected = idx == state.selectedNodeIndex
                if (selected) {
                    drawCircle(AccentCoral.copy(alpha = 0.30f), 11.dp.toPx(), pt)
                }
                drawCircle(StudioBackdrop, 7.dp.toPx(), pt)
                drawCircle(if (selected) AccentCoral else AccentIvory, 5.dp.toPx(), pt)
                if (!n.smooth) {
                    drawCircle(StudioBackdrop, 2.dp.toPx(), pt)
                }
            }
        }
    }
}
