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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.CanvasAppearanceSettings
import com.example.engine.model.DrawingRulerState
import com.example.engine.model.DrawingRulerType
import com.example.engine.model.RulerGuidePreset
import com.example.engine.model.SymmetryRulerType
import com.example.engine.model.ZoomAction
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val RulerColorPalette = listOf(
    0xFFE53935.toInt(), // Merah (ibisPaint default)
    0xFF1E88E5.toInt(), // Biru (ibisPaint symmetry default)
    0xFF43A047.toInt(), // Hijau
    0xFFFB8C00.toInt(), // Oranye
    0xFF8E24AA.toInt(), // Ungu
    0xFF00ACC1.toInt(), // Cyan
    0xFFFFFFFF.toInt(), // Putih
    0xFF212121.toInt()  // Hitam
)

/**
 * Floating ibisPaint-style Ruler Popover anchored right below the header Ruler icon.
 * Includes:
 * - Penggaris (OFF, Lurus, Lingkaran, Elips, Radial) + Tambah/Pilih/Hapus Penggaris Lurus + Jarak Garis
 * - Penggaris Simetri (OFF, Cermin H, Cermin V, 4 Arah, Rotasi 6×)
 * - Warna Penggaris (customizable red & blue swatches matching ibisPaint!)
 * - Secondary "Kanvas & Zoom" tab preserving Fit/100%/Grid/Snap/Pixel Ruler/Guides
 */
@Composable
fun RulerPopover(
    ruler: DrawingRulerState,
    appearance: CanvasAppearanceSettings,
    zoomPercent: Int,
    onUpdateRuler: ((DrawingRulerState) -> DrawingRulerState) -> Unit,
    onAddStraightPreset: () -> Unit,
    onSelectStraightPreset: (RulerGuidePreset) -> Unit,
    onDeleteStraightPreset: () -> Unit,
    onZoomCommand: (ZoomAction, Float) -> Unit,
    onUpdateAppearance: ((CanvasAppearanceSettings) -> CanvasAppearanceSettings) -> Unit,
    onAddHGuide: () -> Unit,
    onAddVGuide: () -> Unit,
    onClearGuides: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Penggaris, 1 = Kanvas & Zoom
    var pickingColorFor by remember { mutableStateOf<String?>(null) } // "ruler" or "sym"

    Column(
        modifier = modifier
            .width(326.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(StudioBackdrop.copy(alpha = 0.94f))
            .border(1.dp, StudioDivider.copy(alpha = 0.9f), RoundedCornerShape(16.dp))
            .padding(12.dp)
            .testTag("ruler_popover"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Compact tab switch keeping Pixel Ruler & Zoom easily reachable
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StudioSheet)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            PopoverTabButton("Penggaris", activeTab == 0, { activeTab = 0 }, "ruler_tab_main", Modifier.weight(1f))
            PopoverTabButton("Kanvas & Zoom", activeTab == 1, { activeTab = 1 }, "ruler_tab_canvas", Modifier.weight(1f))
        }

        if (activeTab == 0) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Section 1: Penggaris (OFF | Lurus | Lingkaran | Elips | Radial)
                Text("Penggaris", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = InkPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RulerModeChip(
                        selected = ruler.type == DrawingRulerType.OFF,
                        onClick = { onUpdateRuler { it.copy(type = DrawingRulerType.OFF) } },
                        testTag = "ruler_type_off",
                        modifier = Modifier.weight(1.1f)
                    ) {
                        Text("OFF", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = if (ruler.type == DrawingRulerType.OFF) InkPrimary else InkMuted)
                    }
                    RulerModeChip(
                        selected = ruler.type == DrawingRulerType.STRAIGHT,
                        onClick = { onUpdateRuler { it.copy(type = DrawingRulerType.STRAIGHT) } },
                        testTag = "ruler_type_straight",
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Straighten, "Penggaris Lurus", tint = if (ruler.type == DrawingRulerType.STRAIGHT) AccentCoral else AccentIvory, modifier = Modifier.size(18.dp))
                    }
                    RulerModeChip(
                        selected = ruler.type == DrawingRulerType.CIRCLE,
                        onClick = { onUpdateRuler { it.copy(type = DrawingRulerType.CIRCLE) } },
                        testTag = "ruler_type_circle",
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.RadioButtonUnchecked, "Penggaris Lingkaran", tint = if (ruler.type == DrawingRulerType.CIRCLE) AccentCoral else AccentIvory, modifier = Modifier.size(18.dp))
                    }
                    RulerModeChip(
                        selected = ruler.type == DrawingRulerType.ELLIPSE,
                        onClick = { onUpdateRuler { it.copy(type = DrawingRulerType.ELLIPSE) } },
                        testTag = "ruler_type_ellipse",
                        modifier = Modifier.weight(1f)
                    ) {
                        val tint = if (ruler.type == DrawingRulerType.ELLIPSE) AccentCoral else AccentIvory
                        Canvas(Modifier.size(18.dp)) {
                            drawOval(tint, Offset(1f, 4f), Size(size.width - 2f, size.height - 8f), style = Stroke(2.dp.toPx()))
                        }
                    }
                    RulerModeChip(
                        selected = ruler.type == DrawingRulerType.RADIAL,
                        onClick = { onUpdateRuler { it.copy(type = DrawingRulerType.RADIAL) } },
                        testTag = "ruler_type_radial",
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.WbSunny, "Penggaris Radial", tint = if (ruler.type == DrawingRulerType.RADIAL) AccentCoral else AccentIvory, modifier = Modifier.size(18.dp))
                    }
                }

                // Straight Ruler actions matching ibisPaint menu (Tambah / Pilih / Hapus + Jarak Garis)
                if (ruler.type == DrawingRulerType.STRAIGHT) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioSheet)
                            .border(1.dp, StudioDivider.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                            .padding(vertical = 4.dp)
                    ) {
                        RulerActionRow(Icons.Rounded.Add, "Tambah Penggaris Lurus", InkPrimary, onAddStraightPreset, "ruler_add_straight")
                        if (ruler.savedStraightRulers.isNotEmpty()) {
                            HorizontalDivider(color = StudioDivider.copy(alpha = 0.6f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ruler.savedStraightRulers.forEach { preset ->
                                    StudioPillButton(
                                        text = "${preset.name} (${preset.angleDeg.roundToInt()}°)",
                                        selected = ruler.selectedPresetId == preset.id,
                                        onClick = { onSelectStraightPreset(preset) },
                                        tag = "ruler_preset_${preset.id}"
                                    )
                                }
                            }
                            RulerActionRow(Icons.Rounded.DeleteOutline, "Hapus Penggaris Lurus", AccentCoral, onDeleteStraightPreset, "ruler_delete_straight")
                        }
                        HorizontalDivider(color = StudioDivider.copy(alpha = 0.6f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Jarak", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
                            Slider(
                                value = ruler.spacingPx,
                                onValueChange = { v -> onUpdateRuler { it.copy(spacingPx = v) } },
                                valueRange = 36f..220f,
                                colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider),
                                modifier = Modifier.weight(1f)
                            )
                            Text("${ruler.spacingPx.roundToInt()}", style = NumericReadoutStyle.copy(fontSize = 11.sp), color = InkPrimary)
                        }
                    }
                }

                // Section 1b: Penggaris Perspektif (1 / 2 / 3 Titik)
                Text("Perspektif", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = InkPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioPillButton(
                        text = "1 Titik",
                        selected = ruler.type == DrawingRulerType.PERSP_1,
                        onClick = {
                            onUpdateRuler {
                                it.copy(type = DrawingRulerType.PERSP_1, vp1NormX = 0.50f, vp1NormY = 0.42f)
                            }
                        },
                        tag = "ruler_type_persp1",
                        modifier = Modifier.weight(1f)
                    )
                    StudioPillButton(
                        text = "2 Titik",
                        selected = ruler.type == DrawingRulerType.PERSP_2,
                        onClick = {
                            onUpdateRuler {
                                it.copy(
                                    type = DrawingRulerType.PERSP_2,
                                    vp1NormX = 0.10f, vp1NormY = 0.42f,
                                    vp2NormX = 0.90f, vp2NormY = 0.42f
                                )
                            }
                        },
                        tag = "ruler_type_persp2",
                        modifier = Modifier.weight(1f)
                    )
                    StudioPillButton(
                        text = "3 Titik",
                        selected = ruler.type == DrawingRulerType.PERSP_3,
                        onClick = {
                            onUpdateRuler {
                                it.copy(
                                    type = DrawingRulerType.PERSP_3,
                                    vp1NormX = 0.10f, vp1NormY = 0.34f,
                                    vp2NormX = 0.90f, vp2NormY = 0.34f,
                                    vp3NormX = 0.50f, vp3NormY = 0.94f
                                )
                            }
                        },
                        tag = "ruler_type_persp3",
                        modifier = Modifier.weight(1f)
                    )
                }
                if (ruler.isPerspective) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StudioPillButton(
                            text = if (ruler.showHorizonLine) "Horizon ON" else "Horizon OFF",
                            selected = ruler.showHorizonLine,
                            onClick = { onUpdateRuler { it.copy(showHorizonLine = !it.showHorizonLine) } },
                            tag = "ruler_horizon_toggle",
                            modifier = Modifier.weight(1f)
                        )
                        StudioPillButton(
                            text = "Reset Titik",
                            selected = false,
                            onClick = {
                                onUpdateRuler {
                                    when (it.type) {
                                        DrawingRulerType.PERSP_1 -> it.copy(vp1NormX = 0.50f, vp1NormY = 0.42f)
                                        DrawingRulerType.PERSP_2 -> it.copy(vp1NormX = 0.10f, vp1NormY = 0.42f, vp2NormX = 0.90f, vp2NormY = 0.42f)
                                        else -> it.copy(vp1NormX = 0.10f, vp1NormY = 0.34f, vp2NormX = 0.90f, vp2NormY = 0.34f, vp3NormX = 0.50f, vp3NormY = 0.94f)
                                    }
                                }
                            },
                            tag = "ruler_persp_reset",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Section 2: Penggaris Simetri
                Text("Penggaris Simetri", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = InkPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RulerModeChip(
                        selected = ruler.symmetryType == SymmetryRulerType.OFF,
                        onClick = { onUpdateRuler { it.copy(symmetryType = SymmetryRulerType.OFF) } },
                        testTag = "sym_type_off",
                        modifier = Modifier.weight(1.1f)
                    ) {
                        Text("OFF", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = if (ruler.symmetryType == SymmetryRulerType.OFF) InkPrimary else InkMuted)
                    }
                    RulerModeChip(
                        selected = ruler.symmetryType == SymmetryRulerType.MIRROR_H,
                        onClick = { onUpdateRuler { it.copy(symmetryType = SymmetryRulerType.MIRROR_H) } },
                        testTag = "sym_type_mirror_h",
                        modifier = Modifier.weight(1f)
                    ) {
                        val tint = if (ruler.symmetryType == SymmetryRulerType.MIRROR_H) Color(ruler.symmetryColor) else AccentIvory
                        SymmetryGlyph(kind = SymmetryRulerType.MIRROR_H, color = tint)
                    }
                    RulerModeChip(
                        selected = ruler.symmetryType == SymmetryRulerType.MIRROR_V,
                        onClick = { onUpdateRuler { it.copy(symmetryType = SymmetryRulerType.MIRROR_V) } },
                        testTag = "sym_type_mirror_v",
                        modifier = Modifier.weight(1f)
                    ) {
                        val tint = if (ruler.symmetryType == SymmetryRulerType.MIRROR_V) Color(ruler.symmetryColor) else AccentIvory
                        SymmetryGlyph(kind = SymmetryRulerType.MIRROR_V, color = tint)
                    }
                    RulerModeChip(
                        selected = ruler.symmetryType == SymmetryRulerType.QUAD,
                        onClick = { onUpdateRuler { it.copy(symmetryType = SymmetryRulerType.QUAD) } },
                        testTag = "sym_type_quad",
                        modifier = Modifier.weight(1f)
                    ) {
                        val tint = if (ruler.symmetryType == SymmetryRulerType.QUAD) Color(ruler.symmetryColor) else AccentIvory
                        SymmetryGlyph(kind = SymmetryRulerType.QUAD, color = tint)
                    }
                    RulerModeChip(
                        selected = ruler.symmetryType == SymmetryRulerType.RADIAL_6,
                        onClick = { onUpdateRuler { it.copy(symmetryType = SymmetryRulerType.RADIAL_6) } },
                        testTag = "sym_type_radial6",
                        modifier = Modifier.weight(1f)
                    ) {
                        val tint = if (ruler.symmetryType == SymmetryRulerType.RADIAL_6) Color(ruler.symmetryColor) else AccentIvory
                        SymmetryGlyph(kind = SymmetryRulerType.RADIAL_6, color = tint)
                    }
                }

                // Section 3: Warna Penggaris (matches ibisPaint video!)
                HorizontalDivider(color = StudioDivider.copy(alpha = 0.7f))
                Text("Warna Penggaris", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = InkPrimary)

                RulerColorRow(
                    label = "Penggaris",
                    colorArgb = ruler.rulerColor,
                    expanded = pickingColorFor == "ruler",
                    testTag = "ruler_color_main",
                    onToggle = { pickingColorFor = if (pickingColorFor == "ruler") null else "ruler" },
                    onSelectColor = { c ->
                        onUpdateRuler { it.copy(rulerColor = c) }
                        pickingColorFor = null
                    }
                )
                RulerColorRow(
                    label = "Penggaris Simetri",
                    colorArgb = ruler.symmetryColor,
                    expanded = pickingColorFor == "sym",
                    testTag = "ruler_color_sym",
                    onToggle = { pickingColorFor = if (pickingColorFor == "sym") null else "sym" },
                    onSelectColor = { c ->
                        onUpdateRuler { it.copy(symmetryColor = c) }
                        pickingColorFor = null
                    }
                )
            }
        } else {
            // Secondary tab preserving Zoom, Pixel Ruler, Grid, Snap, Guides
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Zoom", style = MaterialTheme.typography.labelMedium, color = InkPrimary)
                    Text("$zoomPercent%", style = NumericReadoutStyle.copy(fontSize = 12.sp), color = AccentIvory)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    StudioPillButton("Fit", false, { onZoomCommand(ZoomAction.FIT_SCREEN, 100f) }, "pop_zoom_fit", modifier = Modifier.weight(1f))
                    StudioPillButton("Lebar", false, { onZoomCommand(ZoomAction.FIT_WIDTH, 100f) }, "pop_zoom_w", modifier = Modifier.weight(1f))
                    StudioPillButton("100%", false, { onZoomCommand(ZoomAction.ACTUAL_100, 100f) }, "pop_zoom_100", modifier = Modifier.weight(1f))
                    StudioPillButton("−", false, { onZoomCommand(ZoomAction.ZOOM_OUT, 100f) }, "pop_zoom_out")
                    StudioPillButton("+", false, { onZoomCommand(ZoomAction.ZOOM_IN, 100f) }, "pop_zoom_in")
                }

                HorizontalDivider(color = StudioDivider.copy(alpha = 0.7f))

                PopoverToggleRow("Penggaris Piksel", appearance.showRuler) { v -> onUpdateAppearance { it.copy(showRuler = v) } }
                PopoverToggleRow("Grid Kanvas", appearance.showGrid) { v -> onUpdateAppearance { it.copy(showGrid = v) } }
                if (appearance.showGrid) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.GridOn, null, tint = InkMuted, modifier = Modifier.size(16.dp))
                        Slider(
                            value = appearance.gridSizePx.toFloat(),
                            onValueChange = { v -> onUpdateAppearance { it.copy(gridSizePx = v.roundToInt()) } },
                            valueRange = 16f..256f,
                            colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider),
                            modifier = Modifier.weight(1f)
                        )
                        Text("${appearance.gridSizePx}px", style = NumericReadoutStyle.copy(fontSize = 11.sp), color = InkPrimary)
                    }
                }
                PopoverToggleRow("Snap ke Grid", appearance.snapToGrid) { v -> onUpdateAppearance { it.copy(snapToGrid = v) } }
                PopoverToggleRow("Guide Tengah", appearance.showCenterGuide) { v -> onUpdateAppearance { it.copy(showCenterGuide = v) } }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioPillButton("+ Guide H", false, onAddHGuide, "pop_add_h", modifier = Modifier.weight(1f))
                    StudioPillButton("+ Guide V", false, onAddVGuide, "pop_add_v", modifier = Modifier.weight(1f))
                    StudioPillButton("Bersih", false, onClearGuides, "pop_clear_g", modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PopoverTabButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) StudioCardElevated else Color.Transparent)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (selected) InkPrimary else InkMuted
        )
    }
}

@Composable
private fun RulerModeChip(
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) StudioCardElevated else StudioSheet)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) AccentCoral else StudioDivider,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun RulerActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = tint)
    }
}

@Composable
private fun RulerColorRow(
    label: String,
    colorArgb: Int,
    expanded: Boolean,
    testTag: String,
    onToggle: () -> Unit,
    onSelectColor: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(vertical = 2.dp)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
            // Wide rounded color swatch matching ibisPaint's popover
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(colorArgb))
                    .border(
                        width = if (expanded) 2.dp else 1.5.dp,
                        color = AccentIvory.copy(alpha = if (expanded) 1f else 0.7f),
                        shape = RoundedCornerShape(6.dp)
                    )
            )
        }
        if (expanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RulerColorPalette.forEach { swatch ->
                    val sel = swatch == colorArgb
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(swatch))
                            .border(
                                width = if (sel) 2.dp else 1.dp,
                                color = if (sel) AccentCoral else InkMuted,
                                shape = CircleShape
                            )
                            .clickable { onSelectColor(swatch) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (sel) {
                            val checkTint = if (swatch == 0xFFFFFFFF.toInt()) Color.Black else Color.White
                            Icon(Icons.Rounded.Check, null, tint = checkTint, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PopoverToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = StudioSheet,
                checkedTrackColor = AccentIvory,
                uncheckedThumbColor = InkMuted,
                uncheckedTrackColor = StudioCardElevated
            )
        )
    }
}

@Composable
private fun SymmetryGlyph(kind: SymmetryRulerType, color: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        when (kind) {
            SymmetryRulerType.MIRROR_H -> {
                drawLine(color, Offset(cx, 1f), Offset(cx, size.height - 1f), 2.dp.toPx())
                drawCircle(color.copy(alpha = 0.7f), 2.5.dp.toPx(), Offset(cx - 5.dp.toPx(), cy))
                drawCircle(color.copy(alpha = 0.7f), 2.5.dp.toPx(), Offset(cx + 5.dp.toPx(), cy))
            }
            SymmetryRulerType.MIRROR_V -> {
                drawLine(color, Offset(1f, cy), Offset(size.width - 1f, cy), 2.dp.toPx())
                drawCircle(color.copy(alpha = 0.7f), 2.5.dp.toPx(), Offset(cx, cy - 5.dp.toPx()))
                drawCircle(color.copy(alpha = 0.7f), 2.5.dp.toPx(), Offset(cx, cy + 5.dp.toPx()))
            }
            SymmetryRulerType.QUAD -> {
                drawLine(color, Offset(cx, 1f), Offset(cx, size.height - 1f), 1.8.dp.toPx())
                drawLine(color, Offset(1f, cy), Offset(size.width - 1f, cy), 1.8.dp.toPx())
            }
            SymmetryRulerType.RADIAL_6 -> {
                for (i in 0 until 3) {
                    val a = Math.toRadians((i * 60).toDouble())
                    val dx = cos(a).toFloat() * cx
                    val dy = sin(a).toFloat() * cy
                    drawLine(color, Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), 1.6.dp.toPx())
                }
            }
            SymmetryRulerType.OFF -> Unit
        }
    }
}
