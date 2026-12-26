package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Interactive Touch Placement Mode overlay shown automatically after importing an image layer.
 * - 1-finger drag : move X / Y with center & edge snap guides + haptic tick
 * - 2-finger pinch: uniform aspect-locked scale
 * - 2-finger twist: rotation with 0° / 45° / 90° snap + haptic tick
 * - Bounding box  : thin crisp frame with 4 touch-friendly corner handles
 * - Bottom pill   : minimal "Batal" (×) and "Selesai" (✓) controls
 */
@Composable
fun ImagePlacementOverlay(
    image: Bitmap,
    docWidth: Int,
    docHeight: Int,
    txNorm: Float,
    tyNorm: Float,
    scale: Float,
    rotationDeg: Float,
    onTransformChange: (txNorm: Float, tyNorm: Float, scale: Float, rotationDeg: Float) -> Unit,
    onCancel: () -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var snapCenterX by remember { mutableStateOf(false) }
    var snapCenterY by remember { mutableStateOf(false) }
    var snapAngleHit by remember { mutableStateOf(false) }

    var curTx by remember(image) { mutableStateOf(txNorm) }
    var curTy by remember(image) { mutableStateOf(tyNorm) }
    var curScale by remember(image) { mutableStateOf(scale) }
    var curRot by remember(image) { mutableStateOf(rotationDeg) }

    fun snapAngle(deg: Float): Pair<Float, Boolean> {
        val targets = floatArrayOf(-180f, -135f, -90f, -45f, 0f, 45f, 90f, 135f, 180f)
        for (t in targets) {
            if (abs(deg - t) <= 4.5f) return t to true
        }
        return deg to false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.25f))
            .pointerInput(image) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val active = event.changes.count { it.pressed }
                        if (active >= 2) {
                            val z = event.calculateZoom()
                            val r = event.calculateRotation()
                            val p = event.calculatePan()
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)

                            val nextScale = (curScale * z).coerceIn(0.15f, 6.0f)
                            val rawRot = ((curRot + r + 180f) % 360f + 360f) % 360f - 180f
                            val (snappedRot, didSnapAngle) = snapAngle(rawRot)
                            if (didSnapAngle && !snapAngleHit) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            snapAngleHit = didSnapAngle

                            var nextTx = (curTx + p.x / w).coerceIn(-0.8f, 0.8f)
                            var nextTy = (curTy + p.y / h).coerceIn(-0.8f, 0.8f)
                            val sX = abs(nextTx) < 0.025f
                            val sY = abs(nextTy) < 0.025f
                            if (sX) nextTx = 0f
                            if (sY) nextTy = 0f
                            if ((sX && !snapCenterX) || (sY && !snapCenterY)) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            snapCenterX = sX
                            snapCenterY = sY

                            curTx = nextTx
                            curTy = nextTy
                            curScale = nextScale
                            curRot = snappedRot
                            onTransformChange(nextTx, nextTy, nextScale, snappedRot)
                            event.changes.forEach { it.consume() }
                        } else if (active == 1) {
                            val ch = event.changes.first()
                            val delta = ch.position - ch.previousPosition
                            if (delta.getDistance() > 0.4f) {
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                var nextTx = (curTx + delta.x / w).coerceIn(-0.8f, 0.8f)
                                var nextTy = (curTy + delta.y / h).coerceIn(-0.8f, 0.8f)
                                val sX = abs(nextTx) < 0.025f
                                val sY = abs(nextTy) < 0.025f
                                if (sX) nextTx = 0f
                                if (sY) nextTy = 0f
                                if ((sX && !snapCenterX) || (sY && !snapCenterY)) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                snapCenterX = sX
                                snapCenterY = sY
                                curTx = nextTx
                                curTy = nextTy
                                onTransformChange(nextTx, nextTy, curScale, curRot)
                                ch.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .testTag("image_placement_overlay")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (image.isRecycled) return@Canvas
            val pad = 16.dp.toPx()
            val fitScale = minOf(
                (size.width - pad * 2f) / docWidth.toFloat().coerceAtLeast(1f),
                (size.height - pad * 2f) / docHeight.toFloat().coerceAtLeast(1f)
            )
            val canvasW = docWidth * fitScale
            val canvasH = docHeight * fitScale
            val cx = size.width * 0.5f + curTx * size.width
            val cy = size.height * 0.5f + curTy * size.height

            val imgAspect = image.width.toFloat() / image.height.toFloat().coerceAtLeast(1f)
            val baseW = minOf(canvasW, canvasH * imgAspect)
            val baseH = baseW / imgAspect
            val drawW = baseW * curScale
            val drawH = baseH * curScale

            // Thin snap guides when aligned to canvas center X / Y
            if (snapCenterX) {
                drawLine(
                    color = AccentCoral.copy(alpha = 0.85f),
                    start = Offset(size.width * 0.5f, 0f),
                    end = Offset(size.width * 0.5f, size.height),
                    strokeWidth = 1.dp.toPx()
                )
            }
            if (snapCenterY) {
                drawLine(
                    color = AccentCoral.copy(alpha = 0.85f),
                    start = Offset(0f, size.height * 0.5f),
                    end = Offset(size.width, size.height * 0.5f),
                    strokeWidth = 1.dp.toPx()
                )
            }

            withTransform({
                translate(cx, cy)
                rotate(degrees = curRot, pivot = Offset.Zero)
            }) {
                // Live transformed image preview
                drawImage(
                    image = image.asImageBitmap(),
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(image.width, image.height),
                    dstOffset = IntOffset((-drawW / 2f).roundToInt(), (-drawH / 2f).roundToInt()),
                    dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1))
                )

                // Thin hairline bounding box
                val halfW = drawW * 0.5f
                val halfH = drawH * 0.5f
                val boxPath = Path().apply {
                    moveTo(-halfW, -halfH)
                    lineTo(halfW, -halfH)
                    lineTo(halfW, halfH)
                    lineTo(-halfW, halfH)
                    close()
                }
                drawPath(
                    path = boxPath,
                    color = if (snapAngleHit) AccentCoral else AccentIvory,
                    style = Stroke(width = 1.25.dp.toPx())
                )

                // 4 touch-friendly corner handles
                val corners = listOf(
                    Offset(-halfW, -halfH),
                    Offset(halfW, -halfH),
                    Offset(halfW, halfH),
                    Offset(-halfW, halfH)
                )
                corners.forEach { corner ->
                    drawCircle(color = StudioBackdrop, radius = 9.dp.toPx(), center = corner)
                    drawCircle(
                        color = if (snapAngleHit) AccentCoral else AccentIvory,
                        radius = 6.5.dp.toPx(),
                        center = corner
                    )
                }
            }
        }

        // Top subtle readout pill (scale % and rotation °)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp)
                .clip(RoundedCornerShape(50))
                .background(StudioCardElevated.copy(alpha = 0.9f))
                .border(1.dp, StudioDivider, RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(
                text = "${(curScale * 100).roundToInt()}%  ·  ${curRot.roundToInt()}°",
                style = NumericReadoutStyle.copy(fontSize = 11.sp),
                color = if (snapAngleHit || snapCenterX || snapCenterY) AccentCoral else InkPrimary
            )
        }

        // Minimal bottom floating pill with exactly 2 clear buttons: Batal (×) & Selesai (✓)
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
                .clip(RoundedCornerShape(50))
                .background(StudioCardElevated.copy(alpha = 0.96f))
                .border(1.dp, StudioDivider, RoundedCornerShape(50))
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCancel()
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .testTag("placement_cancel_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Batal", tint = InkSecondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Batal", style = MaterialTheme.typography.labelLarge, color = InkSecondary)
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(AccentIvory)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onCommit()
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("placement_commit_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Check, contentDescription = "Selesai", tint = StudioBackdrop, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Selesai", style = MaterialTheme.typography.labelLarge, color = StudioBackdrop)
            }
        }
    }
}
