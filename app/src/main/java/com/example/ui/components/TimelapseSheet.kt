package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GifBox
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Interactive offline Timelapse replay & animated GIF export modal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelapseSheet(
    frames: List<Bitmap>,
    docName: String,
    onExportGif: (delayCs: Int) -> Unit,
    onClearFrames: () -> Unit,
    onDismiss: () -> Unit
) {
    val validFrames = remember(frames) { frames.filter { !it.isRecycled } }
    var playing by remember { mutableStateOf(validFrames.size > 1) }
    var currentIndex by remember(validFrames.size) { mutableIntStateOf(0) }
    var speedMultiplier by remember { mutableIntStateOf(2) } // 1, 2, or 4

    val frameDelayMs = when (speedMultiplier) {
        1 -> 450L
        4 -> 110L
        else -> 220L
    }
    val exportDelayCs = (frameDelayMs / 10L).toInt().coerceIn(5, 100)

    LaunchedEffect(playing, validFrames.size, frameDelayMs) {
        if (playing && validFrames.size > 1) {
            while (true) {
                delay(frameDelayMs)
                currentIndex = (currentIndex + 1) % validFrames.size
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = StudioSheet,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .width(34.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(InkMuted.copy(alpha = 0.5f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .testTag("timelapse_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Movie, contentDescription = null, tint = AccentCoral, modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Timelapse · $docName",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = InkPrimary
                    )
                    Text(
                        text = "${validFrames.size} frame tersimpan di sesi ini",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                }
                if (validFrames.isNotEmpty()) {
                    Text(
                        text = "${currentIndex + 1}/${validFrames.size}",
                        style = NumericReadoutStyle.copy(fontSize = 12.sp),
                        color = AccentIvory
                    )
                }
            }

            if (validFrames.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioCard)
                        .border(1.dp, StudioDivider, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Belum ada rekaman. Mulai menggambar atau edit kanvas untuk merekam frame.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            } else {
                val safeIdx = currentIndex.coerceIn(0, validFrames.lastIndex)
                val frame = validFrames[safeIdx]
                val aspect = (frame.width.toFloat() / frame.height.coerceAtLeast(1)).coerceIn(0.6f, 1.8f)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioBackdrop)
                        .border(1.dp, StudioDivider, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = frame.asImageBitmap(),
                        contentDescription = "Frame timelapse ${safeIdx + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .aspectRatio(aspect)
                            .fillMaxSize()
                    )
                }

                if (validFrames.size > 1) {
                    Slider(
                        value = safeIdx.toFloat(),
                        onValueChange = {
                            playing = false
                            currentIndex = it.roundToInt().coerceIn(0, validFrames.lastIndex)
                        },
                        valueRange = 0f..validFrames.lastIndex.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = AccentCoral,
                            activeTrackColor = AccentCoral,
                            inactiveTrackColor = StudioDivider
                        ),
                        modifier = Modifier.testTag("timelapse_scrubber")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioPillButton(
                        text = if (playing) "Jeda" else "Putar",
                        selected = playing,
                        onClick = { playing = !playing },
                        tag = "timelapse_play_toggle",
                        modifier = Modifier.weight(1f)
                    )
                    listOf(1, 2, 4).forEach { spd ->
                        StudioPillButton(
                            text = "${spd}×",
                            selected = speedMultiplier == spd,
                            onClick = { speedMultiplier = spd },
                            tag = "timelapse_speed_${spd}x"
                        )
                    }
                }

                HorizontalDivider(color = StudioDivider)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioPillButton(
                        text = "Hapus Rekaman",
                        selected = false,
                        onClick = {
                            playing = false
                            onClearFrames()
                        },
                        tag = "timelapse_clear_btn",
                        destructive = true,
                        modifier = Modifier.weight(1f)
                    )
                    StudioPillButton(
                        text = "Ekspor GIF",
                        selected = true,
                        onClick = {
                            playing = false
                            onExportGif(exportDelayCs)
                        },
                        tag = "timelapse_export_gif_btn",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}
