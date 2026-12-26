package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.CanvasViewportTransform
import com.example.engine.retouch.SelectionEngine
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCardElevated
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Which single edge of the crop/resize frame is being dragged.
 * Every edge strictly adjusts ONLY its own side without affecting the other three edges.
 */
enum class CropEdge(val label: String) {
    TOP("Atas"),
    BOTTOM("Bawah"),
    LEFT("Kiri"),
    RIGHT("Kanan")
}

/**
 * Normalized crop/resize bounds relative to the original document [0..1].
 * - Values inside [0..1] shrink (crop) that edge inward.
 * - Values < 0 (top/left) or > 1 (bottom/right) expand the canvas outward.
 */
data class CropFrameState(
    val leftNorm: Float = 0f,
    val topNorm: Float = 0f,
    val rightNorm: Float = 1f,
    val bottomNorm: Float = 1f
) {
    fun isModified(): Boolean =
        abs(leftNorm) > 0.001f ||
            abs(topNorm) > 0.001f ||
            abs(rightNorm - 1f) > 0.001f ||
            abs(bottomNorm - 1f) > 0.001f

    fun resultWidthPx(docW: Int): Int =
        ((rightNorm - leftNorm) * docW).roundToInt().coerceIn(32, 8192)

    fun resultHeightPx(docH: Int): Int =
        ((bottomNorm - topNorm) * docH).roundToInt().coerceIn(32, 8192)

    fun edgeDeltaPx(edge: CropEdge, docW: Int, docH: Int): Int = when (edge) {
        // Positive delta means canvas expanded outward; negative means cropped inward
        CropEdge.TOP -> (-topNorm * docH).roundToInt()
        CropEdge.BOTTOM -> ((bottomNorm - 1f) * docH).roundToInt()
        CropEdge.LEFT -> (-leftNorm * docW).roundToInt()
        CropEdge.RIGHT -> ((rightNorm - 1f) * docW).roundToInt()
    }
}

/**
 * Interactive 4-edge Crop / Canvas Resize overlay.
 * Provides strictly independent TOP, BOTTOM, LEFT, and RIGHT edge handles so each side
 * can be expanded or shrunk on its own without combining or moving any other edge.
 */
@Composable
fun CropEdgesOverlay(
    frame: CropFrameState,
    docWidth: Int,
    docHeight: Int,
    viewportTransform: CanvasViewportTransform?,
    onDragEdgeDelta: (edge: CropEdge, deltaNorm: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val vt = viewportTransform ?: return
    if (vt.docWidthPx <= 1f || vt.docHeightPx <= 1f) return

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    var activeEdge by remember { mutableStateOf<CropEdge?>(null) }

    val latestDocW by rememberUpdatedState(vt.docWidthPx)
    val latestDocH by rememberUpdatedState(vt.docHeightPx)
    val latestRot by rememberUpdatedState(vt.rotationDeg)
    val latestOnDrag by rememberUpdatedState(onDragEdgeDelta)

    val docRect = Rect(vt.docLeft, vt.docTop, vt.docLeft + vt.docWidthPx, vt.docTop + vt.docHeightPx)
    val frameLeft = docRect.left + frame.leftNorm * docRect.width
    val frameTop = docRect.top + frame.topNorm * docRect.height
    val frameRight = docRect.left + frame.rightNorm * docRect.width
    val frameBottom = docRect.top + frame.bottomNorm * docRect.height
    val frameW = (frameRight - frameLeft).coerceAtLeast(8f)
    val frameH = (frameBottom - frameTop).coerceAtLeast(8f)
    val center = docRect.center

    // Rotate a point in unrotated doc space into screen space for positioning touch handles accurately
    fun toScreen(x: Float, y: Float): Offset {
        val (sx, sy) = SelectionEngine.rotatePoint(x, y, center.x, center.y, vt.rotationDeg)
        return Offset(sx, sy)
    }

    val handleHitPx = with(density) { 48.dp.toPx() }
    val halfHit = handleHitPx * 0.5f

    Box(modifier = modifier.fillMaxSize()) {
        // Frame visuals drawn in the canvas's rotated coordinate space
        Canvas(modifier = Modifier.fillMaxSize()) {
            withTransform({
                if (abs(vt.rotationDeg) > 0.02f) {
                    rotate(degrees = vt.rotationDeg, pivot = center)
                }
            }) {
                // Dark scrim over portions of the original document that will be cropped away
                val cropMask = Path().apply {
                    addRect(docRect)
                }
                val outerLeft = minOf(docRect.left, frameLeft)
                val outerTop = minOf(docRect.top, frameTop)
                val outerRight = maxOf(docRect.right, frameRight)
                val outerBottom = maxOf(docRect.bottom, frameBottom)

                // Shaded expansion tint wherever new frame goes outside original document
                val dashExpand = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                if (frameTop < docRect.top) {
                    drawRect(AccentCoral.copy(alpha = 0.14f), Offset(frameLeft, frameTop), Size(frameW, docRect.top - frameTop))
                }
                if (frameBottom > docRect.bottom) {
                    drawRect(AccentCoral.copy(alpha = 0.14f), Offset(frameLeft, docRect.bottom), Size(frameW, frameBottom - docRect.bottom))
                }
                if (frameLeft < docRect.left) {
                    val midTop = maxOf(frameTop, docRect.top)
                    val midBot = minOf(frameBottom, docRect.bottom)
                    if (midBot > midTop) {
                        drawRect(AccentCoral.copy(alpha = 0.14f), Offset(frameLeft, midTop), Size(docRect.left - frameLeft, midBot - midTop))
                    }
                }
                if (frameRight > docRect.right) {
                    val midTop = maxOf(frameTop, docRect.top)
                    val midBot = minOf(frameBottom, docRect.bottom)
                    if (midBot > midTop) {
                        drawRect(AccentCoral.copy(alpha = 0.14f), Offset(docRect.right, midTop), Size(frameRight - docRect.right, midBot - midTop))
                    }
                }

                // Dark scrim over portions being cropped off (inside docRect, outside frame)
                val scrimColor = Color.Black.copy(alpha = 0.56f)
                if (frameTop > docRect.top) {
                    drawRect(scrimColor, Offset(docRect.left, docRect.top), Size(docRect.width, frameTop - docRect.top))
                }
                if (frameBottom < docRect.bottom) {
                    drawRect(scrimColor, Offset(docRect.left, frameBottom), Size(docRect.width, docRect.bottom - frameBottom))
                }
                val innerTop = maxOf(docRect.top, frameTop)
                val innerBottom = minOf(docRect.bottom, frameBottom)
                if (innerBottom > innerTop) {
                    if (frameLeft > docRect.left) {
                        drawRect(scrimColor, Offset(docRect.left, innerTop), Size(frameLeft - docRect.left, innerBottom - innerTop))
                    }
                    if (frameRight < docRect.right) {
                        drawRect(scrimColor, Offset(frameRight, innerTop), Size(docRect.right - frameRight, innerBottom - innerTop))
                    }
                }

                // Original document reference hairline when resized
                if (frame.isModified()) {
                    drawRect(
                        color = AccentIvory.copy(alpha = 0.45f),
                        topLeft = docRect.topLeft,
                        size = docRect.size,
                        style = Stroke(width = 1.dp.toPx(), pathEffect = dashExpand)
                    )
                }

                // Rule-of-thirds subtle guides inside the active frame
                val thirdW = frameW / 3f
                val thirdH = frameH / 3f
                val guideColor = Color.White.copy(alpha = 0.28f)
                drawLine(guideColor, Offset(frameLeft + thirdW, frameTop), Offset(frameLeft + thirdW, frameBottom), 1f)
                drawLine(guideColor, Offset(frameLeft + thirdW * 2f, frameTop), Offset(frameLeft + thirdW * 2f, frameBottom), 1f)
                drawLine(guideColor, Offset(frameLeft, frameTop + thirdH), Offset(frameRight, frameTop + thirdH), 1f)
                drawLine(guideColor, Offset(frameLeft, frameTop + thirdH * 2f), Offset(frameRight, frameTop + thirdH * 2f), 1f)

                // Individual active edge highlighting (so it's unmistakably clear which side is moving)
                val borderWidth = 2.dp.toPx()
                val baseBorder = AccentIvory
                drawLine(
                    color = if (activeEdge == CropEdge.TOP) AccentCoral else baseBorder,
                    start = Offset(frameLeft, frameTop),
                    end = Offset(frameRight, frameTop),
                    strokeWidth = if (activeEdge == CropEdge.TOP) 3.5.dp.toPx() else borderWidth
                )
                drawLine(
                    color = if (activeEdge == CropEdge.BOTTOM) AccentCoral else baseBorder,
                    start = Offset(frameLeft, frameBottom),
                    end = Offset(frameRight, frameBottom),
                    strokeWidth = if (activeEdge == CropEdge.BOTTOM) 3.5.dp.toPx() else borderWidth
                )
                drawLine(
                    color = if (activeEdge == CropEdge.LEFT) AccentCoral else baseBorder,
                    start = Offset(frameLeft, frameTop),
                    end = Offset(frameLeft, frameBottom),
                    strokeWidth = if (activeEdge == CropEdge.LEFT) 3.5.dp.toPx() else borderWidth
                )
                drawLine(
                    color = if (activeEdge == CropEdge.RIGHT) AccentCoral else baseBorder,
                    start = Offset(frameRight, frameTop),
                    end = Offset(frameRight, frameBottom),
                    strokeWidth = if (activeEdge == CropEdge.RIGHT) 3.5.dp.toPx() else borderWidth
                )

                // Touch-guard unused cropMask warning suppression (referenced for clarity)
                if (outerRight < outerLeft || outerBottom < outerTop) {
                    drawPath(cropMask, Color.Transparent)
                }
            }
        }

        // Helper composable for ONE single independent edge grip handle
        val topPos = toScreen((frameLeft + frameRight) * 0.5f, frameTop)
        val bottomPos = toScreen((frameLeft + frameRight) * 0.5f, frameBottom)
        val leftPos = toScreen(frameLeft, (frameTop + frameBottom) * 0.5f)
        val rightPos = toScreen(frameRight, (frameTop + frameBottom) * 0.5f)

        EdgeGripHandle(
            edge = CropEdge.TOP,
            screenCenter = topPos,
            halfHitPx = halfHit,
            horizontal = true,
            active = activeEdge == CropEdge.TOP,
            onDragStart = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                activeEdge = CropEdge.TOP
            },
            onDragDeltaScreen = { dx, dy ->
                val (_, localDy) = SelectionEngine.rotatePoint(dx, dy, 0f, 0f, -latestRot)
                latestOnDrag(CropEdge.TOP, localDy / latestDocH.coerceAtLeast(1f))
            },
            onDragEnd = { activeEdge = null }
        )

        EdgeGripHandle(
            edge = CropEdge.BOTTOM,
            screenCenter = bottomPos,
            halfHitPx = halfHit,
            horizontal = true,
            active = activeEdge == CropEdge.BOTTOM,
            onDragStart = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                activeEdge = CropEdge.BOTTOM
            },
            onDragDeltaScreen = { dx, dy ->
                val (_, localDy) = SelectionEngine.rotatePoint(dx, dy, 0f, 0f, -latestRot)
                latestOnDrag(CropEdge.BOTTOM, localDy / latestDocH.coerceAtLeast(1f))
            },
            onDragEnd = { activeEdge = null }
        )

        EdgeGripHandle(
            edge = CropEdge.LEFT,
            screenCenter = leftPos,
            halfHitPx = halfHit,
            horizontal = false,
            active = activeEdge == CropEdge.LEFT,
            onDragStart = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                activeEdge = CropEdge.LEFT
            },
            onDragDeltaScreen = { dx, dy ->
                val (localDx, _) = SelectionEngine.rotatePoint(dx, dy, 0f, 0f, -latestRot)
                latestOnDrag(CropEdge.LEFT, localDx / latestDocW.coerceAtLeast(1f))
            },
            onDragEnd = { activeEdge = null }
        )

        EdgeGripHandle(
            edge = CropEdge.RIGHT,
            screenCenter = rightPos,
            halfHitPx = halfHit,
            horizontal = false,
            active = activeEdge == CropEdge.RIGHT,
            onDragStart = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                activeEdge = CropEdge.RIGHT
            },
            onDragDeltaScreen = { dx, dy ->
                val (localDx, _) = SelectionEngine.rotatePoint(dx, dy, 0f, 0f, -latestRot)
                latestOnDrag(CropEdge.RIGHT, localDx / latestDocW.coerceAtLeast(1f))
            },
            onDragEnd = { activeEdge = null }
        )

        // Live dimension & edge-delta readout pill floating at top-center below header
        val active = activeEdge
        val badgeText = if (active != null) {
            val deltaPx = frame.edgeDeltaPx(active, docWidth, docHeight)
            val sign = if (deltaPx > 0) "+$deltaPx" else "$deltaPx"
            "${active.label} $sign px  ·  ${frame.resultWidthPx(docWidth)} × ${frame.resultHeightPx(docHeight)}"
        } else {
            "${frame.resultWidthPx(docWidth)} × ${frame.resultHeightPx(docHeight)} px"
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 64.dp)
                .clip(RoundedCornerShape(50))
                .background(StudioBackdrop.copy(alpha = 0.90f))
                .border(1.dp, if (active != null) AccentCoral else AccentIvory.copy(alpha = 0.35f), RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 5.dp)
                .testTag("crop_size_readout")
        ) {
            Text(
                text = badgeText,
                style = NumericReadoutStyle.copy(fontSize = 11.5.sp),
                color = InkPrimary
            )
        }
    }
}

@Composable
private fun EdgeGripHandle(
    edge: CropEdge,
    screenCenter: Offset,
    halfHitPx: Float,
    horizontal: Boolean,
    active: Boolean,
    onDragStart: () -> Unit,
    onDragDeltaScreen: (dx: Float, dy: Float) -> Unit,
    onDragEnd: () -> Unit
) {
    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    (screenCenter.x - halfHitPx).roundToInt(),
                    (screenCenter.y - halfHitPx).roundToInt()
                )
            }
            .size(48.dp)
            .pointerInput(edge) {
                detectDragGestures(
                    onDragStart = { onDragStart() },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        onDragDeltaScreen(dragAmount.x, dragAmount.y)
                    }
                )
            }
            .testTag("crop_handle_${edge.name.lowercase()}"),
        contentAlignment = Alignment.Center
    ) {
        val pillW = if (horizontal) 36.dp else 10.dp
        val pillH = if (horizontal) 10.dp else 36.dp
        Box(
            modifier = Modifier
                .size(width = pillW, height = pillH)
                .clip(RoundedCornerShape(50))
                .background(if (active) AccentCoral else AccentIvory)
                .border(
                    width = 1.5.dp,
                    color = if (active) StudioCardElevated else StudioBackdrop,
                    shape = RoundedCornerShape(50)
                )
        )
    }
}
