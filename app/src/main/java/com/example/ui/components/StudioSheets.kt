package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.engine.model.LayerKind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.engine.model.CanvasAppearanceSettings
import com.example.engine.model.HistoryEntry
import com.example.engine.model.LayerNode
import com.example.engine.model.ZoomAction
import com.example.ui.theme.AccentCoral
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

private val WorkspaceColors = listOf(
    0xFF14161A.toInt() to "Gelap",
    0xFF20232A.toInt() to "Abu",
    0xFF3A3E46.toInt() to "Studio",
    0xFF0B0C0E.toInt() to "Pekat",
    0xFFD8DAD6.toInt() to "Terang"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CanvasSettingsSheet(
    zoomPercent: Int,
    appearance: CanvasAppearanceSettings,
    onZoomCommand: (ZoomAction, Float) -> Unit,
    onUpdateAppearance: ((CanvasAppearanceSettings) -> CanvasAppearanceSettings) -> Unit,
    onAddHGuide: () -> Unit,
    onAddVGuide: () -> Unit,
    onClearGuides: () -> Unit,
    onDismiss: () -> Unit
) {
    var customZoomText by remember(zoomPercent) { mutableStateOf(zoomPercent.toString()) }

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
                    .background(InkMuted.copy(alpha = 0.5f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Kanvas & Zoom", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
                Text("$zoomPercent%", style = NumericReadoutStyle.copy(fontSize = 13.sp), color = AccentIvory)
            }

            // Zoom presets (including Fit Width for manga/webtoon!)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioPillButton("Fit", false, { onZoomCommand(ZoomAction.FIT_SCREEN, 100f) }, "zoom_fit", modifier = Modifier.weight(1f))
                StudioPillButton("Lebar", false, { onZoomCommand(ZoomAction.FIT_WIDTH, 100f) }, "zoom_fit_w", modifier = Modifier.weight(1f))
                StudioPillButton("Tinggi", false, { onZoomCommand(ZoomAction.FIT_HEIGHT, 100f) }, "zoom_fit_h", modifier = Modifier.weight(1f))
                StudioPillButton("100%", false, { onZoomCommand(ZoomAction.ACTUAL_100, 100f) }, "zoom_100", modifier = Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioPillButton("−", false, { onZoomCommand(ZoomAction.ZOOM_OUT, 100f) }, "zoom_out", modifier = Modifier.weight(1f))
                StudioPillButton("+", false, { onZoomCommand(ZoomAction.ZOOM_IN, 100f) }, "zoom_in", modifier = Modifier.weight(1f))
                StudioPillButton("Tengah", false, { onZoomCommand(ZoomAction.CENTER, 100f) }, "zoom_center", modifier = Modifier.weight(1f))
                StudioPillButton("Reset", false, { onZoomCommand(ZoomAction.RESET, 100f) }, "zoom_reset", modifier = Modifier.weight(1f))
            }

            // Custom zoom percentage input
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = customZoomText,
                    onValueChange = { customZoomText = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text("Zoom kustom (%)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                StudioPillButton("Terapkan", true, {
                    val v = customZoomText.toFloatOrNull()?.coerceIn(15f, 3200f) ?: 100f
                    onZoomCommand(ZoomAction.CUSTOM, v)
                }, "zoom_custom_apply")
            }

            HorizontalDivider(color = StudioDivider)

            // Workspace background swatches
            Text("Latar Ruang Kerja", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkspaceColors.forEach { (argb, label) ->
                    val sel = appearance.workspaceColor == argb
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onUpdateAppearance { it.copy(workspaceColor = argb) } }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(if (sel) 2.dp else 1.dp, if (sel) AccentCoral else StudioDivider, CircleShape)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = if (sel) InkPrimary else InkMuted)
                    }
                }
            }

            HorizontalDivider(color = StudioDivider)

            // Toggles
            SettingToggleRow("Border Kanvas", appearance.showBorder) { v -> onUpdateAppearance { it.copy(showBorder = v) } }
            SettingToggleRow("Penggaris (Ruler)", appearance.showRuler) { v -> onUpdateAppearance { it.copy(showRuler = v) } }
            SettingToggleRow("Grid", appearance.showGrid) { v -> onUpdateAppearance { it.copy(showGrid = v) } }
            if (appearance.showGrid) {
                StudioSlider(
                    label = "Ukuran Grid",
                    value = appearance.gridSizePx.toFloat(),
                    valueRange = 16f..256f,
                    valueFormat = { "${it.roundToInt()} px" },
                    onValueChange = { v -> onUpdateAppearance { it.copy(gridSizePx = v.roundToInt()) } },
                    defaultValue = 64f
                )
            }
            SettingToggleRow("Snap ke Grid", appearance.snapToGrid) { v -> onUpdateAppearance { it.copy(snapToGrid = v) } }
            SettingToggleRow("Guide Tengah", appearance.showCenterGuide) { v -> onUpdateAppearance { it.copy(showCenterGuide = v) } }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioPillButton("+ Guide H", false, onAddHGuide, "add_h_guide", modifier = Modifier.weight(1f))
                StudioPillButton("+ Guide V", false, onAddVGuide, "add_v_guide", modifier = Modifier.weight(1f))
                StudioPillButton("Hapus Guide", false, onClearGuides, "clear_guides", modifier = Modifier.weight(1f))
            }

            Spacer(Modifier.height(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistorySheet(
    entries: List<HistoryEntry>,
    activeIndex: Int,
    onJumpToIndex: (Int) -> Unit,
    onDismiss: () -> Unit
) {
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
                    .background(InkMuted.copy(alpha = 0.5f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 10.dp)
            ) {
                Icon(Icons.Rounded.History, contentDescription = null, tint = AccentIvory, modifier = Modifier.size(18.dp))
                Text("Riwayat Perubahan (${entries.size})", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
            }
            HorizontalDivider(color = StudioDivider)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(entries, key = { _, e -> e.id }) { idx, entry ->
                    val isCurrent = idx == activeIndex
                    val isFuture = idx > activeIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isCurrent) StudioCardElevated else StudioCard)
                            .border(if (isCurrent) 1.dp else 0.dp, if (isCurrent) AccentCoral else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable {
                                onJumpToIndex(idx)
                                onDismiss()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("history_item_$idx"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${idx + 1}.",
                            style = NumericReadoutStyle.copy(fontSize = 11.sp),
                            color = if (isFuture) InkMuted else InkSecondary,
                            modifier = Modifier.width(26.dp)
                        )
                        Text(
                            text = entry.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isCurrent) AccentIvory else if (isFuture) InkMuted else InkPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (isCurrent) {
                            Icon(Icons.Rounded.Check, contentDescription = "Aktif", tint = AccentCoral, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun TransformLayerDialog(
    layer: LayerNode,
    onFlipH: () -> Unit,
    onFlipV: () -> Unit,
    onOpenPerspectiveTransform: (() -> Unit)? = null,
    onApply: (offsetX: Int, offsetY: Int, scaleX: Float, scaleY: Float, rotationDeg: Float) -> Unit,
    onDismiss: () -> Unit
) {
    var posX by remember(layer.id) { mutableStateOf(layer.offsetX.toString()) }
    var posY by remember(layer.id) { mutableStateOf(layer.offsetY.toString()) }
    var scaleX by remember(layer.id) { mutableFloatStateOf(layer.scaleX) }
    var scaleY by remember(layer.id) { mutableFloatStateOf(layer.scaleY) }
    var lockAspect by remember { mutableStateOf(true) }
    var rotation by remember(layer.id) { mutableFloatStateOf(layer.rotationDeg) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(StudioSheet)
                .border(1.dp, StudioDivider, RoundedCornerShape(16.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Transformasi · ${layer.name}", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = posX,
                    onValueChange = { posX = it.filter { ch -> ch.isDigit() || ch == '-' } },
                    label = { Text("Posisi X") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = posY,
                    onValueChange = { posY = it.filter { ch -> ch.isDigit() || ch == '-' } },
                    label = { Text("Posisi Y") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            SettingToggleRow("Kunci Rasio Aspek", lockAspect) { lockAspect = it }
            Text("Skala X: ${(scaleX * 100).roundToInt()}%", style = NumericReadoutStyle.copy(fontSize = 11.sp), color = InkSecondary)
            Slider(
                value = scaleX,
                onValueChange = { v ->
                    scaleX = v
                    if (lockAspect) scaleY = v
                },
                valueRange = 0.1f..4f,
                colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider)
            )
            if (!lockAspect) {
                Text("Skala Y: ${(scaleY * 100).roundToInt()}%", style = NumericReadoutStyle.copy(fontSize = 11.sp), color = InkSecondary)
                Slider(
                    value = scaleY,
                    onValueChange = { scaleY = it },
                    valueRange = 0.1f..4f,
                    colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider)
                )
            }
            Text("Rotasi: ${rotation.roundToInt()}°", style = NumericReadoutStyle.copy(fontSize = 11.sp), color = InkSecondary)
            Slider(
                value = rotation,
                onValueChange = { rotation = it },
                valueRange = -180f..180f,
                colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StudioPillButton("Flip H", false, onFlipH, "tr_flip_h", modifier = Modifier.weight(1f))
                StudioPillButton("Flip V", false, onFlipV, "tr_flip_v", modifier = Modifier.weight(1f))
                StudioPillButton("Reset", false, {
                    posX = "0"; posY = "0"; scaleX = 1f; scaleY = 1f; rotation = 0f
                }, "tr_reset", modifier = Modifier.weight(1f))
            }
            if (onOpenPerspectiveTransform != null && layer.kind == LayerKind.RASTER) {
                StudioPillButton(
                    text = "Transform 4-Sudut (Perspektif / Miring)",
                    selected = false,
                    onClick = {
                        onDismiss()
                        onOpenPerspectiveTransform()
                    },
                    tag = "tr_open_quad_transform",
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StudioPillButton("Batal", false, onDismiss, "tr_cancel", modifier = Modifier.weight(1f))
                StudioPillButton("Terapkan", true, {
                    onApply(posX.toIntOrNull() ?: 0, posY.toIntOrNull() ?: 0, scaleX, scaleY, rotation)
                    onDismiss()
                }, "tr_apply", modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SettingToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = StudioBackdrop, checkedTrackColor = AccentIvory)
        )
    }
}
