package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.comic.BubbleTailDir
import com.example.engine.comic.ComicAndVectorEngine
import com.example.engine.comic.ComicPanelPreset
import com.example.engine.comic.ComicSheetTab
import com.example.engine.comic.SpeechBubbleStyle
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentCoralSoft
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet
import kotlin.math.roundToInt

private val ComicColorSwatches = listOf(
    0xFFFFFFFF.toInt(),
    0xFF111214.toInt(),
    0xFFF4EDE0.toInt(),
    0xFFFFE082.toInt(),
    0xFFD45C48.toInt(),
    0xFF5888AC.toInt()
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComicToolsSheet(
    initialTab: ComicSheetTab,
    onCreatePanelLayer: (
        preset: ComicPanelPreset,
        marginNorm: Float,
        gutterNorm: Float,
        strokeWidthPx: Float,
        strokeColor: Int,
        fillWhiteGutters: Boolean
    ) -> Unit,
    onCreateBubbleLayer: (
        style: SpeechBubbleStyle,
        tailDir: BubbleTailDir,
        strokeWidthPx: Float,
        strokeColor: Int,
        fillColor: Int
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tab by remember(initialTab) { mutableStateOf(initialTab) }

    // Panel state
    var panelPreset by remember { mutableStateOf(ComicPanelPreset.MANGA_3_DIAG) }
    var marginNorm by remember { mutableFloatStateOf(0.045f) }
    var gutterNorm by remember { mutableFloatStateOf(0.022f) }
    var panelStrokePx by remember { mutableFloatStateOf(5f) }
    var fillWhiteGutters by remember { mutableStateOf(true) }

    // Bubble state
    var bubbleStyle by remember { mutableStateOf(SpeechBubbleStyle.ROUNDED) }
    var tailDir by remember { mutableStateOf(BubbleTailDir.LEFT) }
    var bubbleStrokePx by remember { mutableFloatStateOf(5f) }
    var bubbleFillColor by remember { mutableIntStateOf(0xFFFFFFFF.toInt()) }
    var bubbleStrokeColor by remember { mutableIntStateOf(0xFF111214.toInt()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSheet,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .testTag("comic_tools_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Tab switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioBackdrop)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ComicSheetTab.entries.forEach { t ->
                    val selected = tab == t
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) StudioCardElevated else Color.Transparent)
                            .clickable { tab = t }
                            .testTag("comic_tab_${t.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = t.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) AccentIvory else InkSecondary
                        )
                    }
                }
            }

            HorizontalDivider(color = StudioDivider, thickness = 1.dp)

            if (tab == ComicSheetTab.PANELS) {
                // Visual layout presets
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ComicPanelPreset.entries.forEach { p ->
                        val selected = panelPreset == p
                        Column(
                            modifier = Modifier
                                .width(78.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) AccentCoralSoft else StudioCard)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) AccentCoral else StudioDivider,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { panelPreset = p }
                                .padding(8.dp)
                                .testTag("comic_panel_${p.name.lowercase()}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .width(46.dp)
                                    .height(58.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.White)
                            ) {
                                val polys = ComicAndVectorEngine.panelPolygons(p, marginNorm, gutterNorm)
                                polys.forEach { poly ->
                                    val path = Path().apply {
                                        val p0 = poly.first()
                                        moveTo(p0.first * size.width, p0.second * size.height)
                                        poly.drop(1).forEach { lineTo(it.first * size.width, it.second * size.height) }
                                        close()
                                    }
                                    drawPath(path, Color(0xFF22252B))
                                    drawPath(path, if (selected) AccentCoral else Color.Black, style = Stroke(1.3.dp.toPx()))
                                }
                            }
                            Text(
                                text = p.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (selected) InkPrimary else InkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                ComicSliderRow("Tebal Garis", panelStrokePx, 2f..14f, "${panelStrokePx.roundToInt()} px") { panelStrokePx = it }
                ComicSliderRow("Celah (Gutter)", gutterNorm, 0.008f..0.06f, "${(gutterNorm * 1000).roundToInt()}") { gutterNorm = it }
                ComicSliderRow("Margin Tepi", marginNorm, 0.015f..0.11f, "${(marginNorm * 100).roundToInt()}%") { marginNorm = it }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Gutter Putih (Panel Berlubang)", style = MaterialTheme.typography.labelMedium, color = InkPrimary)
                        Text("Gambar di layer bawah otomatis terlihat di dalam bingkai", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                    }
                    Switch(
                        checked = fillWhiteGutters,
                        onCheckedChange = { fillWhiteGutters = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = StudioBackdrop, checkedTrackColor = AccentIvory)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StudioPillButton("Batal", false, onDismiss, "comic_panel_cancel", modifier = Modifier.weight(1f))
                    StudioPillButton(
                        text = "Buat Layer Panel",
                        selected = true,
                        onClick = {
                            onCreatePanelLayer(panelPreset, marginNorm, gutterNorm, panelStrokePx, 0xFF111214.toInt(), fillWhiteGutters)
                            onDismiss()
                        },
                        tag = "comic_panel_apply",
                        modifier = Modifier.weight(1.5f)
                    )
                }
            } else {
                // Speech Bubble presets
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SpeechBubbleStyle.entries.forEach { st ->
                        val selected = bubbleStyle == st
                        Column(
                            modifier = Modifier
                                .width(76.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) AccentCoralSoft else StudioCard)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) AccentCoral else StudioDivider,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { bubbleStyle = st }
                                .padding(8.dp)
                                .testTag("comic_bubble_${st.name.lowercase()}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .width(48.dp)
                                    .height(38.dp)
                            ) {
                                val p = ComicAndVectorEngine.buildSpeechBubblePath(
                                    cx = size.width * 0.5f,
                                    cy = size.height * 0.42f,
                                    halfW = size.width * 0.40f,
                                    halfH = size.height * 0.28f,
                                    style = st,
                                    tailDir = tailDir
                                ).asComposePath()
                                drawPath(p, Color(bubbleFillColor))
                                drawPath(p, if (selected) AccentCoral else Color(bubbleStrokeColor), style = Stroke(1.6.dp.toPx()))
                            }
                            Text(
                                text = st.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (selected) InkPrimary else InkSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Tail direction
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Ekor", style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.padding(end = 4.dp))
                    BubbleTailDir.entries.forEach { dir ->
                        StudioPillButton(
                            text = dir.label,
                            selected = tailDir == dir,
                            onClick = { tailDir = dir },
                            tag = "bubble_tail_${dir.name.lowercase()}"
                        )
                    }
                }

                ComicSliderRow("Tebal Garis", bubbleStrokePx, 2f..14f, "${bubbleStrokePx.roundToInt()} px") { bubbleStrokePx = it }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Warna Isi", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ComicColorSwatches.forEach { argb ->
                            val sel = bubbleFillColor == argb
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(if (sel) 2.dp else 1.dp, if (sel) AccentCoral else StudioDivider, CircleShape)
                                    .clickable { bubbleFillColor = argb }
                            )
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StudioPillButton("Batal", false, onDismiss, "comic_bubble_cancel", modifier = Modifier.weight(1f))
                    StudioPillButton(
                        text = "Tambah Balon Kata",
                        selected = true,
                        onClick = {
                            onCreateBubbleLayer(bubbleStyle, tailDir, bubbleStrokePx, bubbleStrokeColor, bubbleFillColor)
                            onDismiss()
                        },
                        tag = "comic_bubble_apply",
                        modifier = Modifier.weight(1.5f)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun ComicSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    readout: String,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = InkSecondary)
            Text(readout, style = NumericReadoutStyle.copy(fontSize = 11.sp), color = InkPrimary)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = AccentIvory,
                activeTrackColor = AccentCoral,
                inactiveTrackColor = StudioDivider
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
        )
    }
}
