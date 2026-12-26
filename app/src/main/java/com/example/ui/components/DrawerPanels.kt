package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.CenterFocusWeak
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.data.SamplePlate
import com.example.engine.model.ActionStepStatus
import com.example.engine.model.AdjustmentParams
import com.example.engine.model.BlendMode
import com.example.engine.model.CurveChannel
import com.example.engine.model.GradientPreset
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.model.ImportedLayerStyle
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.StrokePosition
import com.example.ui.KromaUiState
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentCoralSoft
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.AccentSage
import com.example.ui.theme.AccentSageSoft
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import kotlin.math.roundToInt

@Composable
fun LayersPanel(
    state: KromaUiState,
    onSelectLayer: (String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onOpacityChange: (String, Float, Boolean) -> Unit,
    onBlendModeChange: (String, BlendMode) -> Unit,
    onToggleMask: (String) -> Unit,
    onToggleClip: (String) -> Unit,
    onMoveOrder: (String, Int) -> Unit,
    onAddAdjustment: () -> Unit,
    onAddBlank: () -> Unit,
    onAddColorFill: () -> Unit,
    onAddPhoto: () -> Unit,
    onDuplicateSelected: () -> Unit,
    onDeleteSelected: () -> Unit
) {
    val doc = state.document
    if (doc == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(color = AccentIvory, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                Text("Loading layers...", style = MaterialTheme.typography.bodySmall, color = InkSecondary)
            }
        }
        return
    }

    val layersTopDown = doc.layers.asReversed()
    val selected = doc.layers.firstOrNull { it.id == state.selectedLayerId } ?: doc.layers.lastOrNull()
    var blendMenuOpen by remember { mutableStateOf(false) }
    var addMenuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        // Header row: Layers count + Add Layer menu + quick layer tools
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "Layers (${doc.layers.size})",
                style = MaterialTheme.typography.titleSmall,
                color = InkPrimary,
                modifier = Modifier.padding(end = 8.dp)
            )

            Box {
                StudioPillButton(
                    text = "+ Add",
                    selected = true,
                    onClick = { addMenuOpen = true },
                    tag = "add_layer_menu"
                )
                DropdownMenu(
                    expanded = addMenuOpen,
                    onDismissRequest = { addMenuOpen = false },
                    modifier = Modifier.background(StudioCardElevated)
                ) {
                    DropdownMenuItem(
                        text = { Text("Blank layer", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { addMenuOpen = false; onAddBlank() }
                    )
                    DropdownMenuItem(
                        text = { Text("Photo layer", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { addMenuOpen = false; onAddPhoto() }
                    )
                    DropdownMenuItem(
                        text = { Text("Adjustment layer", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { addMenuOpen = false; onAddAdjustment() }
                    )
                    DropdownMenuItem(
                        text = { Text("Color fill layer", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { addMenuOpen = false; onAddColorFill() }
                    )
                    if (selected != null) {
                        DropdownMenuItem(
                            text = { Text("Duplicate selected", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                            onClick = { addMenuOpen = false; onDuplicateSelected() }
                        )
                    }
                }
            }

            if (selected != null) {
                IconButton(onClick = { onMoveOrder(selected.id, 1) }) {
                    Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.cd_move_layer_up), tint = InkSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onMoveOrder(selected.id, -1) }) {
                    Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.cd_move_layer_down), tint = InkSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onToggleMask(selected.id) }) {
                    Icon(
                        Icons.Rounded.CenterFocusWeak,
                        stringResource(R.string.cd_layer_mask),
                        tint = if (selected.mask?.enabled == true) AccentIvory else InkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = { onToggleClip(selected.id) }) {
                    Icon(
                        Icons.Rounded.SubdirectoryArrowRight,
                        stringResource(R.string.cd_layer_clip),
                        tint = if (selected.clippedToBelow) AccentIvory else InkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onDeleteSelected) {
                    Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.cd_delete_layer), tint = AccentCoral, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Layer stack list (prominently visible right below header!)
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            items(layersTopDown, key = { it.id }) { layer ->
                LayerRow(
                    layer = layer,
                    selected = layer.id == selected?.id,
                    onClick = { onSelectLayer(layer.id) },
                    onToggleVisibility = { onToggleVisibility(layer.id) }
                )
            }
        }

        // Selected layer Blend Mode + Opacity controls anchored neatly at bottom of panel
        if (selected != null) {
            HorizontalDivider(color = StudioDivider, thickness = 0.75.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioCard)
                            .clickable { blendMenuOpen = true }
                            .padding(horizontal = 10.dp)
                            .testTag("blend_mode_picker"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = selected.blendMode.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = InkPrimary
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = "Choose blend mode",
                            tint = InkSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = blendMenuOpen,
                        onDismissRequest = { blendMenuOpen = false },
                        modifier = Modifier
                            .background(StudioCardElevated)
                            .height(280.dp)
                    ) {
                        BlendMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = mode.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (mode == selected.blendMode) AccentCoral else InkPrimary
                                    )
                                },
                                onClick = {
                                    onBlendModeChange(selected.id, mode)
                                    blendMenuOpen = false
                                }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    StudioSlider(
                        label = "Opacity",
                        value = selected.opacity,
                        valueRange = 0f..1f,
                        defaultValue = 1f,
                        valueFormat = { "${(it * 100).roundToInt()}%" },
                        onValueChange = { onOpacityChange(selected.id, it, false) },
                        onValueChangeFinished = { onOpacityChange(selected.id, selected.opacity, true) },
                        testTag = "layer_opacity_slider"
                    )
                }
            }
        }
    }
}

@Composable
private fun LayerRow(
    layer: LayerNode,
    selected: Boolean,
    onClick: () -> Unit,
    onToggleVisibility: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) StudioCardElevated else StudioCard)
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) AccentIvory.copy(alpha = 0.28f) else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(start = 2.dp, end = 12.dp, top = 2.dp, bottom = 2.dp)
            .testTag("layer_row_${layer.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onToggleVisibility) {
            Icon(
                imageVector = if (layer.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                contentDescription = stringResource(R.string.cd_layer_visibility),
                tint = if (layer.visible) InkPrimary else InkMuted.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp)
            )
        }

        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(StudioBackdrop)
                .border(
                    width = if (selected) 1.25.dp else 0.dp,
                    color = if (selected) AccentIvory else Color.Transparent,
                    shape = RoundedCornerShape(8.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            when {
                layer.bitmap != null && !layer.bitmap.isRecycled -> Image(
                    bitmap = layer.bitmap.asImageBitmap(),
                    contentDescription = layer.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(36.dp)
                )
                layer.kind == LayerKind.SOLID_COLOR -> Box(
                    modifier = Modifier.size(36.dp).background(Color(layer.solidColor))
                )
                else -> Text(
                    text = layer.kind.shortLabel,
                    style = NumericReadoutStyle.copy(fontSize = 10.sp),
                    color = InkSecondary
                )
            }
        }

        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (layer.clippedToBelow) {
                    Text("↳ ", style = NumericReadoutStyle, color = InkSecondary)
                }
                Text(
                    text = layer.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (layer.visible) InkPrimary else InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = buildString {
                    append(layer.blendMode.displayName)
                    append("  ·  ")
                    append("${(layer.opacity * 100).roundToInt()}%")
                    if (layer.mask?.enabled == true) append("  ·  Masked")
                },
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = InkMuted
            )
        }
    }
}

@Composable
fun AdjustCurvesPanel(
    state: KromaUiState,
    onSelectChannel: (CurveChannel) -> Unit,
    onCurveChange: (List<com.example.engine.model.CurvePoint>, Boolean) -> Unit,
    onResetCurve: () -> Unit,
    onAdjustChange: (Boolean, (AdjustmentParams) -> AdjustmentParams) -> Unit
) {
    val doc = state.document ?: return
    val adj = doc.layers.firstOrNull { it.id == state.selectedLayerId && it.kind == LayerKind.ADJUSTMENT }?.adjustment
        ?: doc.layers.lastOrNull { it.kind == LayerKind.ADJUSTMENT }?.adjustment
        ?: AdjustmentParams()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        // Channel selector + reset
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CurveChannel.entries.forEach { ch ->
                    val active = ch == state.activeCurveChannel
                    StudioPillButton(
                        text = ch.label,
                        selected = active,
                        onClick = { onSelectChannel(ch) },
                        tag = "curve_ch_${ch.name.lowercase()}"
                    )
                }
            }
            IconButton(onClick = onResetCurve) {
                Icon(Icons.Rounded.Refresh, stringResource(R.string.cd_reset_curves), tint = InkSecondary, modifier = Modifier.size(18.dp))
            }
        }

        Spacer(Modifier.height(6.dp))
        InteractiveCurvesEditor(
            channel = state.activeCurveChannel,
            points = adj.curveFor(state.activeCurveChannel),
            histogram = state.histogram,
            onPointsChanged = onCurveChange
        )

        Spacer(Modifier.height(14.dp))
        Text("Color Looks", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioPillButton(
                text = "Original",
                selected = adj.lutId == null,
                onClick = { onAdjustChange(true) { it.copy(lutId = null) } },
                tag = "lut_none"
            )
            state.luts.forEach { lut ->
                StudioPillButton(
                    text = lut.name,
                    selected = adj.lutId == lut.id,
                    onClick = { onAdjustChange(true) { it.copy(lutId = lut.id) } },
                    tag = "lut_${lut.id}"
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        StudioSlider("Exposure", adj.exposure, -2f..2f, { String.format("%+.2f", it) }, { v -> onAdjustChange(false) { it.copy(exposure = v) } })
        StudioSlider("Contrast", adj.contrast, -1f..1f, { String.format("%+d", (it * 100).roundToInt()) }, { v -> onAdjustChange(false) { it.copy(contrast = v) } })
        StudioSlider("Highlights", adj.highlights, -1f..1f, { String.format("%+d", (it * 100).roundToInt()) }, { v -> onAdjustChange(false) { it.copy(highlights = v) } })
        StudioSlider("Shadows", adj.shadows, -1f..1f, { String.format("%+d", (it * 100).roundToInt()) }, { v -> onAdjustChange(false) { it.copy(shadows = v) } })
        StudioSlider("Warmth", adj.temperature, -1f..1f, { String.format("%+d", (it * 100).roundToInt()) }, { v -> onAdjustChange(false) { it.copy(temperature = v) } })
        StudioSlider("Saturation", adj.saturation, -1f..1f, { String.format("%+d", (it * 100).roundToInt()) }, { v -> onAdjustChange(false) { it.copy(saturation = v) } })
        StudioSlider("Film Grain", adj.grain, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onAdjustChange(false) { it.copy(grain = v) } })
        StudioSlider("Vignette", adj.vignette, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onAdjustChange(false) { it.copy(vignette = v) } })
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun StylesPanel(
    state: KromaUiState,
    onStyleChange: (Boolean, (LayerStyleSpec) -> LayerStyleSpec) -> Unit,
    onApplyImportedStyle: (ImportedLayerStyle) -> Unit = {},
    onImportAsl: () -> Unit
) {
    val doc = state.document ?: return
    val target = doc.layers.firstOrNull { it.id == state.selectedLayerId && it.kind == LayerKind.RASTER }
        ?: doc.layers.firstOrNull { it.kind == LayerKind.RASTER } ?: return
    val st = target.style

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(target.name, style = MaterialTheme.typography.titleSmall, color = InkPrimary)
                val fxCount = st.activeCount()
                Text(
                    text = if (fxCount == 0) "Tanpa FX aktif" else "$fxCount FX aktif · ${st.activeTier().name.replace('_', ' ')}",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = InkMuted
                )
            }
            StudioPillButton("+ Import .asl", false, onImportAsl, "import_asl_chip")
        }

        // Imported multi-style ASL pack browser
        if (state.importedStyles.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                state.importedStyles.forEach { preset ->
                    StudioPillButton(
                        text = "${preset.name} (${preset.spec.activeCount()})",
                        selected = false,
                        onClick = { onApplyImportedStyle(preset) },
                        tag = "asl_preset_${preset.id.take(6)}"
                    )
                }
            }
        }

        EffectCard("Drop Shadow", st.dropShadowEnabled, { en -> onStyleChange(true) { it.copy(dropShadowEnabled = en) } }) {
            StudioSlider("Opacity", st.dropShadowOpacity, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onStyleChange(false) { it.copy(dropShadowOpacity = v) } }, defaultValue = 0.55f)
            StudioSlider("Distance", st.dropShadowDistancePx, 0f..80f, { "${it.roundToInt()} px" }, { v -> onStyleChange(false) { it.copy(dropShadowDistancePx = v) } }, defaultValue = 12f)
            StudioSlider("Spread", st.dropShadowSpread, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onStyleChange(false) { it.copy(dropShadowSpread = v) } }, defaultValue = 0f)
            StudioSlider("Size / Blur", st.dropShadowBlurPx, 0f..80f, { "${it.roundToInt()} px" }, { v -> onStyleChange(false) { it.copy(dropShadowBlurPx = v) } }, defaultValue = 18f)
            StudioSlider("Angle", st.dropShadowAngleDeg, -180f..180f, { "${it.roundToInt()}°" }, { v -> onStyleChange(false) { it.copy(dropShadowAngleDeg = v) } }, defaultValue = 135f)
        }

        EffectCard("Inner Shadow", st.innerShadowEnabled, { en -> onStyleChange(true) { it.copy(innerShadowEnabled = en) } }) {
            StudioSlider("Opacity", st.innerShadowOpacity, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onStyleChange(false) { it.copy(innerShadowOpacity = v) } }, defaultValue = 0.35f)
            StudioSlider("Distance", st.innerShadowDistancePx, 0f..40f, { "${it.roundToInt()} px" }, { v -> onStyleChange(false) { it.copy(innerShadowDistancePx = v) } }, defaultValue = 6f)
            StudioSlider("Blur", st.innerShadowBlurPx, 1f..60f, { "${it.roundToInt()} px" }, { v -> onStyleChange(false) { it.copy(innerShadowBlurPx = v) } }, defaultValue = 10f)
        }

        EffectCard("Outer Glow", st.outerGlowEnabled, { en -> onStyleChange(true) { it.copy(outerGlowEnabled = en) } }) {
            StudioSlider("Opacity", st.outerGlowOpacity, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onStyleChange(false) { it.copy(outerGlowOpacity = v) } }, defaultValue = 0.45f)
            StudioSlider("Spread", st.outerGlowSpread, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onStyleChange(false) { it.copy(outerGlowSpread = v) } }, defaultValue = 0f)
            StudioSlider("Size", st.outerGlowBlurPx, 2f..80f, { "${it.roundToInt()} px" }, { v -> onStyleChange(false) { it.copy(outerGlowBlurPx = v) } }, defaultValue = 20f)
        }

        EffectCard("Inner Glow", st.innerGlowEnabled, { en -> onStyleChange(true) { it.copy(innerGlowEnabled = en) } }) {
            StudioSlider("Opacity", st.innerGlowOpacity, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onStyleChange(false) { it.copy(innerGlowOpacity = v) } }, defaultValue = 0.35f)
            StudioSlider("Size", st.innerGlowBlurPx, 2f..60f, { "${it.roundToInt()} px" }, { v -> onStyleChange(false) { it.copy(innerGlowBlurPx = v) } }, defaultValue = 12f)
        }

        EffectCard("Color Overlay", st.colorOverlayEnabled, { en -> onStyleChange(true) { it.copy(colorOverlayEnabled = en) } }) {
            StudioSlider("Opacity", st.colorOverlayOpacity, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onStyleChange(false) { it.copy(colorOverlayOpacity = v) } }, defaultValue = 0.22f)
        }

        EffectCard("Gradient Overlay", st.gradientOverlayEnabled, { en -> onStyleChange(true) { it.copy(gradientOverlayEnabled = en) } }) {
            StudioSlider("Opacity", st.gradientOverlayOpacity, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onStyleChange(false) { it.copy(gradientOverlayOpacity = v) } }, defaultValue = 0.45f)
            StudioSlider("Angle", st.gradientOverlayAngleDeg, -180f..180f, { "${it.roundToInt()}°" }, { v -> onStyleChange(false) { it.copy(gradientOverlayAngleDeg = v) } }, defaultValue = 90f)
        }

        EffectCard("Satin", st.satinEnabled, { en -> onStyleChange(true) { it.copy(satinEnabled = en) } }) {
            StudioSlider("Opacity", st.satinOpacity, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onStyleChange(false) { it.copy(satinOpacity = v) } }, defaultValue = 0.35f)
            StudioSlider("Distance", st.satinDistancePx, 0f..60f, { "${it.roundToInt()} px" }, { v -> onStyleChange(false) { it.copy(satinDistancePx = v) } }, defaultValue = 11f)
        }

        EffectCard("Stroke", st.strokeEnabled, { en -> onStyleChange(true) { it.copy(strokeEnabled = en) } }) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StrokePosition.entries.forEach { pos ->
                    StudioPillButton(
                        text = pos.label,
                        selected = st.strokePosition == pos,
                        onClick = { onStyleChange(true) { it.copy(strokePosition = pos) } },
                        tag = "stroke_pos_${pos.id.lowercase()}"
                    )
                }
            }
            StudioSlider("Thickness", st.strokeWidthPx, 1f..32f, { "${it.roundToInt()} px" }, { v -> onStyleChange(false) { it.copy(strokeWidthPx = v) } }, defaultValue = 3f)
            StudioSlider("Opacity", st.strokeOpacity, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onStyleChange(false) { it.copy(strokeOpacity = v) } }, defaultValue = 0.85f)
        }

        EffectCard("Bevel & Emboss", st.bevelEmbossDeclared, { en -> onStyleChange(true) { it.copy(bevelEmbossDeclared = en) } }) {
            StudioSlider("Depth", st.bevelDepth, 0.1f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onStyleChange(false) { it.copy(bevelDepth = v) } }, defaultValue = 0.5f)
            StudioSlider("Size", st.bevelSizePx, 1f..30f, { "${it.roundToInt()} px" }, { v -> onStyleChange(false) { it.copy(bevelSizePx = v) } }, defaultValue = 6f)
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun EffectCard(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(StudioCard)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = if (checked) InkPrimary else InkSecondary)
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = StudioBackdrop,
                    checkedTrackColor = AccentIvory,
                    uncheckedThumbColor = InkSecondary,
                    uncheckedTrackColor = StudioCardElevated
                )
            )
        }
        if (checked) {
            HorizontalDivider(color = StudioDivider, thickness = 0.75.dp)
            Spacer(Modifier.height(4.dp))
            content()
        }
    }
}

@Composable
fun ActionsPanel(
    state: KromaUiState,
    onSelectSet: (String) -> Unit,
    onToggleStep: (String, String) -> Unit,
    onRunSet: (String) -> Unit,
    onRunStep: (String, String) -> Unit,
    onImportAtn: () -> Unit
) {
    val activeSet = state.actionSets.firstOrNull { it.id == state.activeActionSetId } ?: state.actionSets.first()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            state.actionSets.forEach { set ->
                StudioPillButton(
                    text = set.name,
                    selected = set.id == activeSet.id,
                    onClick = { onSelectSet(set.id) },
                    tag = "atn_set_${set.id}"
                )
            }
            StudioPillButton("+ Import", false, onImportAtn, "import_atn_chip")
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val doneCount = activeSet.steps.count { it.status == ActionStepStatus.EXECUTED || it.status == ActionStepStatus.EMULATED }
            val skipCount = activeSet.steps.count { it.status == ActionStepStatus.SKIPPED_FALLBACK }
            Text(
                text = buildString {
                    append("${activeSet.steps.size} langkah")
                    if (doneCount > 0) append(" · $doneCount done")
                    if (skipCount > 0) append(" · $skipCount skipped")
                },
                style = NumericReadoutStyle.copy(fontSize = 11.sp),
                color = InkMuted
            )
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .height(34.dp)
                    .clip(RoundedCornerShape(50))
                    .background(AccentIvory)
                    .clickable { onRunSet(activeSet.id) }
                    .padding(horizontal = 16.dp)
                    .testTag("run_action_set_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.PlayArrow, stringResource(R.string.cd_run_actions), tint = StudioBackdrop, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Run all", style = MaterialTheme.typography.labelMedium, color = StudioBackdrop)
            }
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(activeSet.steps, key = { it.id }) { step ->
                val statusColors = when (step.status) {
                    ActionStepStatus.EXECUTED, ActionStepStatus.EMULATED -> AccentSage to AccentSageSoft
                    ActionStepStatus.SKIPPED_FALLBACK, ActionStepStatus.ERROR -> AccentCoral to AccentCoralSoft
                    ActionStepStatus.IDLE -> InkMuted to StudioCardElevated
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(StudioCard)
                        .clickable { onToggleStep(activeSet.id, step.id) }
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = step.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (step.enabled) InkPrimary else InkMuted
                        )
                        Text(
                            text = buildString {
                                append(step.paramsSummary.ifBlank { step.eventId })
                                if (step.lastDurationMs > 0L) append(" · ${step.lastDurationMs} ms")
                            },
                            style = NumericReadoutStyle.copy(fontSize = 10.sp),
                            color = InkMuted
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (step.enabled) statusColors.second else StudioCardElevated)
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = if (step.enabled) step.status.badge else "Off",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (step.enabled) statusColors.first else InkMuted
                        )
                    }
                    IconButton(onClick = { onRunStep(activeSet.id, step.id) }) {
                        Icon(Icons.Rounded.PlayArrow, "Run step", tint = InkSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
fun AssetsVaultPanel(
    state: KromaUiState,
    onSelectBrush: (String) -> Unit,
    onOpenBrushPicker: () -> Unit = {},
    onImportBrushes: () -> Unit = {},
    onExportBrushesAbr: () -> Unit = {},
    onExportBrushesJson: () -> Unit = {},
    onToggleMaskPaintMode: () -> Unit,
    onApplyGradient: (GradientPreset) -> Unit,
    onImportAsset: () -> Unit,
    onSwitchPlate: (SamplePlate) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Sample Photos", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
            StudioPillButton("+ Import", false, onImportAsset, "import_vault_chip")
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SamplePlate.entries.forEach { plate ->
                StudioPillButton(
                    text = plate.label,
                    selected = state.selectedSamplePlate == plate,
                    onClick = { onSwitchPlate(plate) },
                    tag = "plate_${plate.name.lowercase()}"
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Kuas (.abr / .json)", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioPillButton("Kelola", false, onOpenBrushPicker, "vault_open_brush_studio")
                StudioPillButton(
                    text = if (state.maskPaintReveal) "Reveal" else "Hide",
                    selected = state.maskPaintReveal,
                    onClick = onToggleMaskPaintMode,
                    tag = "mask_mode_toggle"
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StudioPillButton("Impor .abr/.json", false, onImportBrushes, "vault_import_brushes")
            StudioPillButton("Ekspor .abr", false, onExportBrushesAbr, "vault_export_brushes_abr")
            StudioPillButton("Ekspor .json", false, onExportBrushesJson, "vault_export_brushes_json")
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val previewTint = if (state.activeBrushColor == android.graphics.Color.BLACK) AccentIvory else Color(state.activeBrushColor)
            state.brushes.forEach { b ->
                val active = b.id == state.activeBrushId
                Column(
                    modifier = Modifier
                        .width(136.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) StudioCardElevated else StudioCard)
                        .border(
                            width = if (active) 1.5.dp else 0.dp,
                            color = if (active) AccentIvory else Color.Transparent,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectBrush(b.id) }
                        .padding(10.dp)
                ) {
                    BrushStrokePreviewCanvas(
                        preset = b,
                        strokeColor = previewTint,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(StudioBackdrop)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(b.name, style = MaterialTheme.typography.labelMedium, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(2.dp))
                    Text("${b.diameterPx.roundToInt()}px · Soft ${((1f - b.hardness) * 100).roundToInt()}%", style = NumericReadoutStyle.copy(fontSize = 10.sp), color = InkMuted)
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Text("Gradients", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.gradients.forEach { g ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(StudioCard)
                        .clickable { onApplyGradient(g) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(68.dp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(Brush.horizontalGradient(g.colors.map { Color(it) }))
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(g.name, style = MaterialTheme.typography.bodyMedium, color = InkPrimary, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.Add, "Add gradient", tint = InkSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Text("Textures", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.patterns.forEach { pat ->
                Column(
                    modifier = Modifier
                        .width(120.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(StudioCard)
                        .padding(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(Brush.linearGradient(listOf(Color(pat.previewColorA), Color(pat.previewColorB))))
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(pat.name, style = MaterialTheme.typography.labelMedium, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${pat.width}×${pat.height}", style = NumericReadoutStyle.copy(fontSize = 10.sp), color = InkMuted)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun InspectValidatorPanel(
    state: KromaUiState,
    onRunPixelDiff: () -> Unit,
    onToggleDiffHeatmap: () -> Unit,
    onExportPng: () -> Unit,
    onExportPsd: () -> Unit
) {
    val doc = state.document ?: return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Document", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InfoTile("Size", "${doc.width}×${doc.height}", Modifier.weight(1f))
            InfoTile("Color", "${doc.colorDepthBits}-bit ${doc.colorModeLabel}", Modifier.weight(1f))
            InfoTile("Layers", "${doc.layers.size}", Modifier.weight(1f))
        }

        Text("Export", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AccentIvory)
                    .clickable(onClick = onExportPng)
                    .testTag("export_png_btn"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Download, null, tint = StudioBackdrop, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save PNG", style = MaterialTheme.typography.labelMedium, color = StudioBackdrop)
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioCardElevated)
                    .clickable(onClick = onExportPsd)
                    .testTag("export_psd_btn"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Download, null, tint = InkPrimary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export PSD", style = MaterialTheme.typography.labelMedium, color = InkPrimary)
            }
        }

        Text("Comparison", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioPillButton(
                text = "Compare original",
                selected = false,
                onClick = onRunPixelDiff,
                tag = "run_diff_btn"
            )
            StudioPillButton(
                text = if (state.diffHeatmapEnabled) "Hide heatmap" else "Show heatmap",
                selected = state.diffHeatmapEnabled,
                onClick = onToggleDiffHeatmap,
                tag = "toggle_heatmap_btn"
            )
        }

        state.diffMetrics?.let { dm ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioCard)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Similarity", style = MaterialTheme.typography.bodySmall, color = InkSecondary)
                Text(String.format("%.1f%% match", dm.matchPercent), style = NumericReadoutStyle, color = InkPrimary)
            }
        }

        if (doc.fallbackNotices.isNotEmpty()) {
            Text("Notes", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
            doc.fallbackNotices.forEach { n ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(StudioCard)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(n.title, style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
                    Text(n.detail, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun InfoTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(StudioCard)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = InkMuted)
        Spacer(Modifier.height(4.dp))
        Text(value, style = NumericReadoutStyle.copy(fontSize = 12.sp), color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun StudioPillButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
    destructive: Boolean = false,
    modifier: Modifier = Modifier
) {
    val bg = when {
        destructive -> AccentCoralSoft
        selected -> AccentIvory
        else -> StudioCard
    }
    val fg = when {
        destructive -> AccentCoral
        selected -> StudioBackdrop
        else -> InkPrimary
    }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(34.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1
        )
    }
}
