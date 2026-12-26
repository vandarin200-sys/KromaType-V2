package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.ZoomAction
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet
import kotlin.math.roundToInt

/**
 * Floating Navigator Mini-Map showing full canvas thumbnail, live zoom indicator box,
 * and quick Fit / Zoom In / Zoom Out controls.
 */
@Composable
fun NavigatorMiniMap(
    previewBitmap: Bitmap?,
    zoom: Float,
    panOffset: Offset,
    onZoomAction: (ZoomAction) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(148.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(StudioSheet.copy(alpha = 0.94f))
            .border(1.dp, StudioDivider, RoundedCornerShape(12.dp))
            .padding(6.dp)
            .testTag("navigator_minimap"),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Navigator",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
                color = InkPrimary
            )
            Text(
                text = "${(zoom * 100f).roundToInt()}%",
                style = NumericReadoutStyle.copy(fontSize = 10.sp),
                color = AccentCoral
            )
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(20.dp)
                    .clickable(onClick = onClose)
                    .testTag("navigator_close_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Tutup Navigator", tint = InkMuted, modifier = Modifier.size(13.dp))
            }
        }

        val bmp = previewBitmap?.takeIf { !it.isRecycled }
        val aspect = if (bmp != null && bmp.height > 0) (bmp.width.toFloat() / bmp.height).coerceIn(0.65f, 1.8f) else 1.2f
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspect)
                .clip(RoundedCornerShape(6.dp))
                .background(StudioBackdrop)
                .border(1.dp, StudioDivider.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                .clickable { onZoomAction(ZoomAction.FIT_SCREEN) },
            contentAlignment = Alignment.Center
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Mini-map kanvas",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            // Live viewport rectangle estimate synced to zoom & pan
            Canvas(modifier = Modifier.fillMaxSize()) {
                val z = zoom.coerceAtLeast(1f)
                val boxW = (size.width / z).coerceIn(size.width * 0.14f, size.width)
                val boxH = (size.height / z).coerceIn(size.height * 0.14f, size.height)
                val maxShiftX = (size.width - boxW) * 0.5f
                val maxShiftY = (size.height - boxH) * 0.5f
                val normPanX = (-panOffset.x / (size.width * z * 1.4f)).coerceIn(-1f, 1f)
                val normPanY = (-panOffset.y / (size.height * z * 1.4f)).coerceIn(-1f, 1f)
                val left = (size.width - boxW) * 0.5f + normPanX * maxShiftX
                val top = (size.height - boxH) * 0.5f + normPanY * maxShiftY
                drawRect(
                    color = AccentCoral,
                    topLeft = Offset(left, top),
                    size = Size(boxW, boxH),
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MiniNavBtn("−", { onZoomAction(ZoomAction.ZOOM_OUT) }, Modifier.weight(1f), "nav_map_out")
            MiniNavBtn("Fit", { onZoomAction(ZoomAction.FIT_SCREEN) }, Modifier.weight(1.2f), "nav_map_fit")
            MiniNavBtn("+", { onZoomAction(ZoomAction.ZOOM_IN) }, Modifier.weight(1f), "nav_map_in")
        }
    }
}

@Composable
private fun MiniNavBtn(label: String, onClick: () -> Unit, modifier: Modifier, tag: String) {
    Box(
        modifier = modifier
            .height(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(StudioCard)
            .border(1.dp, StudioDivider, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = NumericReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = AccentIvory
        )
    }
}

/**
 * Draggable floating Reference Window allowing artists to pin a reference photo
 * (or snapshot of the current canvas) with grayscale value-check and horizontal flip.
 */
@Composable
fun ReferenceWindowOverlay(
    referenceBitmap: Bitmap?,
    onPickPhoto: () -> Unit,
    onSnapshotCanvas: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var grayscale by remember { mutableStateOf(false) }
    var flipH by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }

    val widthDp = if (expanded) 204.dp else 148.dp
    val grayFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    }

    Column(
        modifier = modifier
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .width(widthDp)
            .clip(RoundedCornerShape(12.dp))
            .background(StudioSheet.copy(alpha = 0.96f))
            .border(1.dp, StudioDivider, RoundedCornerShape(12.dp))
            .padding(6.dp)
            .testTag("reference_window"),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Drag header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX += dragAmount.x
                        offsetY += dragAmount.y
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Referensi",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
                color = InkPrimary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                RefSmallIcon(Icons.Rounded.OpenInFull, "Ubah ukuran", expanded) { expanded = !expanded }
                RefSmallIcon(Icons.Rounded.Close, "Tutup referensi", false, onClose)
            }
        }

        val bmp = referenceBitmap?.takeIf { !it.isRecycled }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (expanded) 168.dp else 112.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(StudioBackdrop)
                .border(1.dp, StudioDivider.copy(alpha = 0.7f), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Gambar referensi",
                    contentScale = ContentScale.Fit,
                    colorFilter = if (grayscale) grayFilter else null,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { scaleX = if (flipH) -1f else 1f }
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(8.dp)
                ) {
                    Text(
                        text = "Pilih foto atau cuplik kanvas",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = InkMuted
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RefSmallIcon(Icons.Rounded.AddPhotoAlternate, "Pilih foto referensi", false, onPickPhoto)
            RefSmallIcon(Icons.Rounded.PhotoCamera, "Cuplik kanvas saat ini", false, onSnapshotCanvas)
            RefSmallIcon(Icons.Rounded.Contrast, "Cek nilai abu-abu", grayscale) { grayscale = !grayscale }
            RefSmallIcon(Icons.Rounded.Flip, "Balik horizontal", flipH) { flipH = !flipH }
        }
    }
}

@Composable
private fun RefSmallIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    cd: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) AccentCoral.copy(alpha = 0.22f) else StudioCard)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = cd,
            tint = if (active) AccentCoral else InkSecondary,
            modifier = Modifier.size(14.dp)
        )
    }
}
