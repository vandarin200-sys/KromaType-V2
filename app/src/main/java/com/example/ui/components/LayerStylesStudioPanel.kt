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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.BevelDirection
import com.example.engine.model.BevelStyle
import com.example.engine.model.BlendMode
import com.example.engine.model.ContourCurve
import com.example.engine.model.GlowTechnique
import com.example.engine.model.GradientColorStop
import com.example.engine.model.GradientOverlayStyle
import com.example.engine.model.ImportedLayerStyle
import com.example.engine.model.InnerGlowSource
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.LibraryFilterTab
import com.example.engine.model.LibrarySortMode
import com.example.engine.model.LibrarySourceCategory
import com.example.engine.model.PatternStyleKind
import com.example.engine.model.StrokeFillType
import com.example.engine.model.StrokePosition
import com.example.engine.shader.LayerStyleRenderer
import com.example.ui.KromaUiState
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

private val StyleSwatches = listOf(
    0xFF000000.toInt(),
    0xFFFFFFFF.toInt(),
    0xFFD99B26.toInt(),
    0xFFD45C48.toInt(),
    0xFF5888AC.toInt(),
    0xFF5C9276.toInt(),
    0xFF7B68EE.toInt(),
    0xFF282C34.toInt()
)

private val QuickBlendModes = listOf(
    BlendMode.NORMAL,
    BlendMode.MULTIPLY,
    BlendMode.SCREEN,
    BlendMode.OVERLAY,
    BlendMode.SOFT_LIGHT,
    BlendMode.HARD_LIGHT,
    BlendMode.COLOR_DODGE,
    BlendMode.COLOR_BURN,
    BlendMode.LINEAR_DODGE,
    BlendMode.DARKEN,
    BlendMode.LIGHTEN,
    BlendMode.COLOR
)

/**
 * Photoshop-style Layer Styles Studio Panel:
 * - Collapsible Style Library with Search, Filter, Sort, real live "fx" thumbnails, Import/Export .asl
 * - Blending Options (General Blend, Advanced Opacity, Blend If This/Underlying sliders)
 * - ALL 10 Effects (Drop Shadow, Inner Shadow, Outer Glow, Inner Glow, Bevel & Emboss + Contour/Texture,
 *   Satin, Color Overlay, Gradient Overlay w/ multi-stop editor, Pattern Overlay w/ import, Stroke w/ Color/Gradient/Pattern)
 * - Reset All, Rasterize Layer Style, Save Preset
 */
@Composable
fun LayerStylesStudioPanel(
    state: KromaUiState,
    onStyleChange: (Boolean, (LayerStyleSpec) -> LayerStyleSpec) -> Unit,
    onApplyImportedStyle: (ImportedLayerStyle) -> Unit,
    onSavePreset: (String) -> Unit,
    onDuplicatePreset: (String) -> Unit,
    onRenamePreset: (String, String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onResetAll: () -> Unit,
    onRasterize: () -> Unit,
    onSearchChange: (String) -> Unit,
    onFilterChange: (LibraryFilterTab) -> Unit,
    onSortChange: (LibrarySortMode) -> Unit,
    onImportAsl: () -> Unit,
    onExportAsl: (String?) -> Unit,
    onImportPattern: () -> Unit,
    modifier: Modifier = Modifier
) {
    val doc = state.document
    val layer = doc?.layers?.firstOrNull { it.id == state.selectedLayerId } ?: doc?.layers?.lastOrNull()
    val spec = layer?.style ?: LayerStyleSpec()

    var libraryExpanded by remember { mutableStateOf(true) }
    var expandedSection by remember { mutableStateOf<String?>("drsh") }
    var saveDialogOpen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ImportedLayerStyle?>(null) }

    val filteredStyles = remember(state.importedStyles, state.styleSearchQuery, state.styleFilterTab, state.styleSortMode) {
        val q = state.styleSearchQuery.trim().lowercase()
        val matched = state.importedStyles.filter { st ->
            val okFilter = when (state.styleFilterTab) {
                LibraryFilterTab.ALL -> true
                LibraryFilterTab.BUILT_IN -> st.category == LibrarySourceCategory.BUILT_IN
                LibraryFilterTab.USER -> st.category == LibrarySourceCategory.USER
                LibraryFilterTab.IMPORTED -> st.category == LibrarySourceCategory.IMPORTED
                LibraryFilterTab.FAVORITES -> st.favorite
                LibraryFilterTab.RECENT -> st.lastUsedAtMs > 0L
            }
            val okQuery = q.isEmpty() || st.name.lowercase().contains(q)
            okFilter && okQuery
        }
        when (state.styleSortMode) {
            LibrarySortMode.NAME -> matched.sortedBy { it.name.lowercase() }
            LibrarySortMode.NEWEST -> matched.sortedByDescending { maxOf(it.lastUsedAtMs, it.createdAtMs) }
            LibrarySortMode.EFFECT_COUNT -> matched.sortedByDescending { it.spec.activeCount() }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header bar: Layer name, active FX count, Reset / Rasterize / Save
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(modifier = Modifier.padding(end = 6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = layer?.name ?: "Layer",
                        style = MaterialTheme.typography.titleSmall,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (layer?.kind == LayerKind.TYPE_LAYER) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(AccentIvory.copy(alpha = 0.2f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text("TEKS", style = NumericReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold), color = AccentIvory)
                        }
                    }
                }
                Text(
                    text = buildString {
                        append("${spec.activeCount()} efek aktif")
                        layer?.appliedStyleName?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                    },
                    style = NumericReadoutStyle.copy(fontSize = 10.sp),
                    color = InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            StudioPillButton(text = "Simpan", selected = true, onClick = { saveDialogOpen = true }, tag = "style_save_btn")
            StudioPillButton(text = "Reset", selected = false, onClick = onResetAll, tag = "style_reset_all_btn")
            StudioPillButton(text = "Rasterize", selected = false, onClick = onRasterize, tag = "style_rasterize_btn")
        }

        // Collapsible Style Library (ASL)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StudioCard)
                .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { libraryExpanded = !libraryExpanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (libraryExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                    contentDescription = "Buka/tutup library",
                    tint = InkSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Text("Pustaka Style (${state.importedStyles.size})", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = InkPrimary, modifier = Modifier.weight(1f))
                StudioPillButton(text = "Impor .asl", selected = false, onClick = onImportAsl, tag = "style_import_asl_btn")
                Spacer(Modifier.width(4.dp))
                StudioPillButton(text = "Ekspor", selected = false, onClick = { onExportAsl(null) }, tag = "style_export_asl_btn")
            }

            if (libraryExpanded) {
                OutlinedTextField(
                    value = state.styleSearchQuery,
                    onValueChange = onSearchChange,
                    singleLine = true,
                    placeholder = { Text("Cari preset style...", fontSize = 12.sp, color = InkMuted) },
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = InkPrimary),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentIvory,
                        unfocusedBorderColor = StudioDivider,
                        focusedContainerColor = StudioBackdrop,
                        unfocusedContainerColor = StudioBackdrop
                    ),
                    modifier = Modifier.fillMaxWidth().height(46.dp).testTag("style_search_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LibraryFilterTab.entries.forEach { tab ->
                        StudioPillButton(
                            text = tab.label,
                            selected = state.styleFilterTab == tab,
                            onClick = { onFilterChange(tab) },
                            tag = "style_filter_${tab.name.lowercase()}"
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Urut:", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                    LibrarySortMode.entries.forEach { sm ->
                        StudioPillButton(
                            text = sm.label,
                            selected = state.styleSortMode == sm,
                            onClick = { onSortChange(sm) },
                            tag = "style_sort_${sm.name.lowercase()}"
                        )
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().testTag("style_preset_vertical_list"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filteredStyles.forEach { preset ->
                        StylePresetCard(
                            preset = preset,
                            isActive = preset.id == layer?.appliedStyleId,
                            onApply = { onApplyImportedStyle(preset) },
                            onToggleFavorite = { onToggleFavorite(preset.id) },
                            onRename = { renameTarget = preset },
                            onDuplicate = { onDuplicatePreset(preset.id) },
                            onDelete = { onDeletePreset(preset.id) },
                            onExportSingle = { onExportAsl(preset.id) }
                        )
                    }
                    if (filteredStyles.isEmpty()) {
                        Text(
                            "Tidak ada style yang cocok.",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        // Blending Options + Blend If
        EffectSectionCard(
            title = "Blending Options & Blend If",
            enabled = spec.hasBlendIfActive() || spec.generalBlendMode != BlendMode.NORMAL || spec.advancedBlendOpacity < 0.99f,
            expanded = expandedSection == "blend",
            onToggleExpand = { expandedSection = if (expandedSection == "blend") null else "blend" },
            onToggleEnable = { on -> if (!on) onStyleChange(true) { it.copy(blendIfThisBlack = 0f, blendIfThisWhite = 1f, blendIfUnderBlack = 0f, blendIfUnderWhite = 1f, advancedBlendOpacity = 1f, generalBlendMode = BlendMode.NORMAL) } },
            onReset = { onStyleChange(true) { it.copy(blendIfThisBlack = 0f, blendIfThisWhite = 1f, blendIfUnderBlack = 0f, blendIfUnderWhite = 1f, advancedBlendOpacity = 1f, generalBlendMode = BlendMode.NORMAL) } }
        ) {
            BlendModePickerRow("General Blend", spec.generalBlendMode) { m -> onStyleChange(true) { it.copy(generalBlendMode = m) } }
            StyleSlider("Adv Opacity", spec.advancedBlendOpacity, 0f..1f, "${(spec.advancedBlendOpacity * 100).roundToInt()}%") { v ->
                onStyleChange(false) { it.copy(advancedBlendOpacity = v) }
            }
            Text("Blend If — This Layer", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
            StyleSlider("Shadow", spec.blendIfThisBlack, 0f..1f, "${(spec.blendIfThisBlack * 255).roundToInt()}") { v -> onStyleChange(false) { it.copy(blendIfThisBlack = v) } }
            StyleSlider("Highlight", spec.blendIfThisWhite, 0f..1f, "${(spec.blendIfThisWhite * 255).roundToInt()}") { v -> onStyleChange(false) { it.copy(blendIfThisWhite = v) } }
            Text("Blend If — Underlying", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
            StyleSlider("Shadow", spec.blendIfUnderBlack, 0f..1f, "${(spec.blendIfUnderBlack * 255).roundToInt()}") { v -> onStyleChange(false) { it.copy(blendIfUnderBlack = v) } }
            StyleSlider("Highlight", spec.blendIfUnderWhite, 0f..1f, "${(spec.blendIfUnderWhite * 255).roundToInt()}") { v -> onStyleChange(false) { it.copy(blendIfUnderWhite = v) } }
            StyleSlider("Feather", spec.blendIfFeather, 0f..0.3f, "${(spec.blendIfFeather * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(blendIfFeather = v) } }
        }

        // 1. Drop Shadow
        EffectSectionCard(
            title = "Drop Shadow",
            enabled = spec.dropShadowEnabled,
            expanded = expandedSection == "drsh",
            onToggleExpand = { expandedSection = if (expandedSection == "drsh") null else "drsh" },
            onToggleEnable = { on -> onStyleChange(true) { it.copy(dropShadowEnabled = on) } },
            onReset = { onStyleChange(true) { it.copy(dropShadowColor = 0xFF000000.toInt(), dropShadowOpacity = 0.55f, dropShadowBlend = BlendMode.MULTIPLY, dropShadowAngleDeg = 135f, dropShadowDistancePx = 12f, dropShadowSpread = 0f, dropShadowBlurPx = 18f, dropShadowContour = ContourCurve.LINEAR, dropShadowNoise = 0f) } }
        ) {
            BlendModePickerRow("Blend", spec.dropShadowBlend) { m -> onStyleChange(true) { it.copy(dropShadowBlend = m) } }
            StyleColorStrip(spec.dropShadowColor) { c -> onStyleChange(true) { it.copy(dropShadowColor = c) } }
            StyleSlider("Opacity", spec.dropShadowOpacity, 0f..1f, "${(spec.dropShadowOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(dropShadowOpacity = v) } }
            StyleSlider("Angle", spec.dropShadowAngleDeg, -180f..180f, "${spec.dropShadowAngleDeg.roundToInt()}°") { v -> onStyleChange(false) { it.copy(dropShadowAngleDeg = v) } }
            StyleSwitchRow("Use Global Light", spec.dropShadowUseGlobalLight) { on -> onStyleChange(true) { it.copy(dropShadowUseGlobalLight = on) } }
            StyleSlider("Distance", spec.dropShadowDistancePx, 0f..80f, "${spec.dropShadowDistancePx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(dropShadowDistancePx = v) } }
            StyleSlider("Spread", spec.dropShadowSpread, 0f..1f, "${(spec.dropShadowSpread * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(dropShadowSpread = v) } }
            StyleSlider("Size", spec.dropShadowBlurPx, 0f..80f, "${spec.dropShadowBlurPx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(dropShadowBlurPx = v) } }
            ContourPickerRow(spec.dropShadowContour) { c -> onStyleChange(true) { it.copy(dropShadowContour = c) } }
            StyleSlider("Noise", spec.dropShadowNoise, 0f..1f, "${(spec.dropShadowNoise * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(dropShadowNoise = v) } }
            StyleSwitchRow("Layer Knocks Out", spec.dropShadowKnockOut) { on -> onStyleChange(true) { it.copy(dropShadowKnockOut = on) } }
        }

        // 2. Inner Shadow
        EffectSectionCard(
            title = "Inner Shadow",
            enabled = spec.innerShadowEnabled,
            expanded = expandedSection == "irsh",
            onToggleExpand = { expandedSection = if (expandedSection == "irsh") null else "irsh" },
            onToggleEnable = { on -> onStyleChange(true) { it.copy(innerShadowEnabled = on) } },
            onReset = { onStyleChange(true) { it.copy(innerShadowColor = 0xFF000000.toInt(), innerShadowOpacity = 0.35f, innerShadowAngleDeg = 135f, innerShadowDistancePx = 6f, innerShadowChoke = 0f, innerShadowBlurPx = 10f, innerShadowNoise = 0f) } }
        ) {
            BlendModePickerRow("Blend", spec.innerShadowBlend) { m -> onStyleChange(true) { it.copy(innerShadowBlend = m) } }
            StyleColorStrip(spec.innerShadowColor) { c -> onStyleChange(true) { it.copy(innerShadowColor = c) } }
            StyleSlider("Opacity", spec.innerShadowOpacity, 0f..1f, "${(spec.innerShadowOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(innerShadowOpacity = v) } }
            StyleSlider("Angle", spec.innerShadowAngleDeg, -180f..180f, "${spec.innerShadowAngleDeg.roundToInt()}°") { v -> onStyleChange(false) { it.copy(innerShadowAngleDeg = v) } }
            StyleSwitchRow("Use Global Light", spec.innerShadowUseGlobalLight) { on -> onStyleChange(true) { it.copy(innerShadowUseGlobalLight = on) } }
            StyleSlider("Distance", spec.innerShadowDistancePx, 0f..60f, "${spec.innerShadowDistancePx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(innerShadowDistancePx = v) } }
            StyleSlider("Choke", spec.innerShadowChoke, 0f..1f, "${(spec.innerShadowChoke * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(innerShadowChoke = v) } }
            StyleSlider("Size", spec.innerShadowBlurPx, 0f..60f, "${spec.innerShadowBlurPx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(innerShadowBlurPx = v) } }
            ContourPickerRow(spec.innerShadowContour) { c -> onStyleChange(true) { it.copy(innerShadowContour = c) } }
            StyleSlider("Noise", spec.innerShadowNoise, 0f..1f, "${(spec.innerShadowNoise * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(innerShadowNoise = v) } }
        }

        // 3. Outer Glow
        EffectSectionCard(
            title = "Outer Glow",
            enabled = spec.outerGlowEnabled,
            expanded = expandedSection == "orgl",
            onToggleExpand = { expandedSection = if (expandedSection == "orgl") null else "orgl" },
            onToggleEnable = { on -> onStyleChange(true) { it.copy(outerGlowEnabled = on) } },
            onReset = { onStyleChange(true) { it.copy(outerGlowColor = 0xFFD99B26.toInt(), outerGlowOpacity = 0.45f, outerGlowSpread = 0f, outerGlowBlurPx = 20f, outerGlowRange = 0.5f, outerGlowNoise = 0f, outerGlowJitter = 0f) } }
        ) {
            BlendModePickerRow("Blend", spec.outerGlowBlend) { m -> onStyleChange(true) { it.copy(outerGlowBlend = m) } }
            StyleSwitchRow("Gunakan Gradien", spec.outerGlowUseGradient) { on -> onStyleChange(true) { it.copy(outerGlowUseGradient = on) } }
            StyleColorStrip(spec.outerGlowColor) { c -> onStyleChange(true) { it.copy(outerGlowColor = c) } }
            EnumPillRow("Teknik", GlowTechnique.entries, spec.outerGlowTechnique, { it.label }) { t -> onStyleChange(true) { it.copy(outerGlowTechnique = t) } }
            StyleSlider("Opacity", spec.outerGlowOpacity, 0f..1f, "${(spec.outerGlowOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(outerGlowOpacity = v) } }
            StyleSlider("Spread", spec.outerGlowSpread, 0f..1f, "${(spec.outerGlowSpread * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(outerGlowSpread = v) } }
            StyleSlider("Size", spec.outerGlowBlurPx, 0f..80f, "${spec.outerGlowBlurPx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(outerGlowBlurPx = v) } }
            StyleSlider("Range", spec.outerGlowRange, 0.05f..1f, "${(spec.outerGlowRange * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(outerGlowRange = v) } }
            ContourPickerRow(spec.outerGlowContour) { c -> onStyleChange(true) { it.copy(outerGlowContour = c) } }
            StyleSlider("Noise", spec.outerGlowNoise, 0f..1f, "${(spec.outerGlowNoise * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(outerGlowNoise = v) } }
            StyleSlider("Jitter", spec.outerGlowJitter, 0f..1f, "${(spec.outerGlowJitter * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(outerGlowJitter = v) } }
        }

        // 4. Inner Glow
        EffectSectionCard(
            title = "Inner Glow",
            enabled = spec.innerGlowEnabled,
            expanded = expandedSection == "irgl",
            onToggleExpand = { expandedSection = if (expandedSection == "irgl") null else "irgl" },
            onToggleEnable = { on -> onStyleChange(true) { it.copy(innerGlowEnabled = on) } },
            onReset = { onStyleChange(true) { it.copy(innerGlowColor = 0xFFFFFFFF.toInt(), innerGlowOpacity = 0.35f, innerGlowChoke = 0f, innerGlowBlurPx = 12f, innerGlowRange = 0.5f) } }
        ) {
            BlendModePickerRow("Blend", spec.innerGlowBlend) { m -> onStyleChange(true) { it.copy(innerGlowBlend = m) } }
            StyleSwitchRow("Gunakan Gradien", spec.innerGlowUseGradient) { on -> onStyleChange(true) { it.copy(innerGlowUseGradient = on) } }
            StyleColorStrip(spec.innerGlowColor) { c -> onStyleChange(true) { it.copy(innerGlowColor = c) } }
            EnumPillRow("Source", InnerGlowSource.entries, spec.innerGlowSource, { it.label }) { src -> onStyleChange(true) { it.copy(innerGlowSource = src) } }
            EnumPillRow("Teknik", GlowTechnique.entries, spec.innerGlowTechnique, { it.label }) { t -> onStyleChange(true) { it.copy(innerGlowTechnique = t) } }
            StyleSlider("Opacity", spec.innerGlowOpacity, 0f..1f, "${(spec.innerGlowOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(innerGlowOpacity = v) } }
            StyleSlider("Choke", spec.innerGlowChoke, 0f..1f, "${(spec.innerGlowChoke * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(innerGlowChoke = v) } }
            StyleSlider("Size", spec.innerGlowBlurPx, 0f..60f, "${spec.innerGlowBlurPx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(innerGlowBlurPx = v) } }
            StyleSlider("Range", spec.innerGlowRange, 0.05f..1f, "${(spec.innerGlowRange * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(innerGlowRange = v) } }
            ContourPickerRow(spec.innerGlowContour) { c -> onStyleChange(true) { it.copy(innerGlowContour = c) } }
            StyleSlider("Noise", spec.innerGlowNoise, 0f..1f, "${(spec.innerGlowNoise * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(innerGlowNoise = v) } }
        }

        // 5. Bevel & Emboss + Contour / Texture
        EffectSectionCard(
            title = "Bevel & Emboss",
            enabled = spec.bevelEmbossDeclared,
            expanded = expandedSection == "ebbl",
            onToggleExpand = { expandedSection = if (expandedSection == "ebbl") null else "ebbl" },
            onToggleEnable = { on -> onStyleChange(true) { it.copy(bevelEmbossDeclared = on) } },
            onReset = { onStyleChange(true) { it.copy(bevelStyle = BevelStyle.INNER_BEVEL, bevelDepth = 0.5f, bevelSizePx = 6f, bevelSoftenPx = 1f, bevelAngleDeg = 120f, bevelAltitudeDeg = 30f, bevelContourEnabled = false, bevelTextureEnabled = false) } }
        ) {
            EnumPillRow("Style", BevelStyle.entries, spec.bevelStyle, { it.label }) { st -> onStyleChange(true) { it.copy(bevelStyle = st) } }
            EnumPillRow("Teknik", GlowTechnique.entries, spec.bevelTechnique, { it.label }) { t -> onStyleChange(true) { it.copy(bevelTechnique = t) } }
            EnumPillRow("Arah", BevelDirection.entries, spec.bevelDirection, { it.label }) { d -> onStyleChange(true) { it.copy(bevelDirection = d) } }
            StyleSlider("Depth", spec.bevelDepth, 0f..2f, "${(spec.bevelDepth * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(bevelDepth = v) } }
            StyleSlider("Size", spec.bevelSizePx, 0f..40f, "${spec.bevelSizePx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(bevelSizePx = v) } }
            StyleSlider("Soften", spec.bevelSoftenPx, 0f..16f, "${spec.bevelSoftenPx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(bevelSoftenPx = v) } }
            StyleSlider("Angle", spec.bevelAngleDeg, -180f..180f, "${spec.bevelAngleDeg.roundToInt()}°") { v -> onStyleChange(false) { it.copy(bevelAngleDeg = v) } }
            StyleSlider("Altitude", spec.bevelAltitudeDeg, 0f..90f, "${spec.bevelAltitudeDeg.roundToInt()}°") { v -> onStyleChange(false) { it.copy(bevelAltitudeDeg = v) } }
            StyleSwitchRow("Use Global Light", spec.bevelUseGlobalLight) { on -> onStyleChange(true) { it.copy(bevelUseGlobalLight = on) } }
            ContourPickerRow(spec.bevelGlossContour) { c -> onStyleChange(true) { it.copy(bevelGlossContour = c) } }
            StyleSlider("Highlight Op", spec.bevelHighlightOpacity, 0f..1f, "${(spec.bevelHighlightOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(bevelHighlightOpacity = v) } }
            StyleColorStrip(spec.bevelHighlightColor) { c -> onStyleChange(true) { it.copy(bevelHighlightColor = c) } }
            StyleSlider("Shadow Op", spec.bevelShadowOpacity, 0f..1f, "${(spec.bevelShadowOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(bevelShadowOpacity = v) } }
            StyleColorStrip(spec.bevelShadowColor) { c -> onStyleChange(true) { it.copy(bevelShadowColor = c) } }
            StyleSwitchRow("Contour", spec.bevelContourEnabled) { on -> onStyleChange(true) { it.copy(bevelContourEnabled = on) } }
            StyleSwitchRow("Texture", spec.bevelTextureEnabled) { on -> onStyleChange(true) { it.copy(bevelTextureEnabled = on) } }
            if (spec.bevelTextureEnabled) {
                EnumPillRow("Pola", PatternStyleKind.entries, spec.bevelTextureKind, { it.label }) { k -> onStyleChange(true) { it.copy(bevelTextureKind = k) } }
                StyleSlider("Tex Depth", spec.bevelTextureDepth, 0f..1f, "${(spec.bevelTextureDepth * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(bevelTextureDepth = v) } }
            }
        }

        // 6. Satin
        EffectSectionCard(
            title = "Satin",
            enabled = spec.satinEnabled,
            expanded = expandedSection == "satin",
            onToggleExpand = { expandedSection = if (expandedSection == "satin") null else "satin" },
            onToggleEnable = { on -> onStyleChange(true) { it.copy(satinEnabled = on) } },
            onReset = { onStyleChange(true) { it.copy(satinColor = 0xFF000000.toInt(), satinOpacity = 0.35f, satinAngleDeg = 19f, satinDistancePx = 11f, satinBlurPx = 14f, satinInvert = true) } }
        ) {
            BlendModePickerRow("Blend", spec.satinBlend) { m -> onStyleChange(true) { it.copy(satinBlend = m) } }
            StyleColorStrip(spec.satinColor) { c -> onStyleChange(true) { it.copy(satinColor = c) } }
            StyleSlider("Opacity", spec.satinOpacity, 0f..1f, "${(spec.satinOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(satinOpacity = v) } }
            StyleSlider("Angle", spec.satinAngleDeg, -180f..180f, "${spec.satinAngleDeg.roundToInt()}°") { v -> onStyleChange(false) { it.copy(satinAngleDeg = v) } }
            StyleSlider("Distance", spec.satinDistancePx, 0f..60f, "${spec.satinDistancePx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(satinDistancePx = v) } }
            StyleSlider("Size", spec.satinBlurPx, 0f..60f, "${spec.satinBlurPx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(satinBlurPx = v) } }
            ContourPickerRow(spec.satinContour) { c -> onStyleChange(true) { it.copy(satinContour = c) } }
            StyleSwitchRow("Invert", spec.satinInvert) { on -> onStyleChange(true) { it.copy(satinInvert = on) } }
        }

        // 7. Color Overlay
        EffectSectionCard(
            title = "Color Overlay",
            enabled = spec.colorOverlayEnabled,
            expanded = expandedSection == "sofi",
            onToggleExpand = { expandedSection = if (expandedSection == "sofi") null else "sofi" },
            onToggleEnable = { on -> onStyleChange(true) { it.copy(colorOverlayEnabled = on) } },
            onReset = { onStyleChange(true) { it.copy(colorOverlayColor = 0xFFD99B26.toInt(), colorOverlayOpacity = 1.0f, colorOverlayBlend = BlendMode.NORMAL) } }
        ) {
            BlendModePickerRow("Blend", spec.colorOverlayBlend) { m -> onStyleChange(true) { it.copy(colorOverlayBlend = m) } }
            StyleColorStrip(spec.colorOverlayColor) { c -> onStyleChange(true) { it.copy(colorOverlayColor = c) } }
            StyleSlider("Opacity", spec.colorOverlayOpacity, 0f..1f, "${(spec.colorOverlayOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(colorOverlayOpacity = v) } }
        }

        // 8. Gradient Overlay (Multi-stop editor + Reverse + Style + Scale)
        EffectSectionCard(
            title = "Gradient Overlay",
            enabled = spec.gradientOverlayEnabled,
            expanded = expandedSection == "grfl",
            onToggleExpand = { expandedSection = if (expandedSection == "grfl") null else "grfl" },
            onToggleEnable = { on -> onStyleChange(true) { it.copy(gradientOverlayEnabled = on) } },
            onReset = { onStyleChange(true) { it.copy(gradientOverlayOpacity = 0.45f, gradientOverlayAngleDeg = 90f, gradientOverlayScale = 1f, gradientOverlayReverse = false, gradientOverlayStyle = GradientOverlayStyle.LINEAR) } }
        ) {
            BlendModePickerRow("Blend", spec.gradientOverlayBlend) { m -> onStyleChange(true) { it.copy(gradientOverlayBlend = m) } }
            StyleSlider("Opacity", spec.gradientOverlayOpacity, 0f..1f, "${(spec.gradientOverlayOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(gradientOverlayOpacity = v) } }
            EnumPillRow("Style", GradientOverlayStyle.entries, spec.gradientOverlayStyle, { it.label }) { gs -> onStyleChange(true) { it.copy(gradientOverlayStyle = gs) } }
            StyleSlider("Angle", spec.gradientOverlayAngleDeg, -180f..180f, "${spec.gradientOverlayAngleDeg.roundToInt()}°") { v -> onStyleChange(false) { it.copy(gradientOverlayAngleDeg = v) } }
            StyleSlider("Scale", spec.gradientOverlayScale, 0.2f..2.5f, "${(spec.gradientOverlayScale * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(gradientOverlayScale = v) } }
            StyleSwitchRow("Reverse", spec.gradientOverlayReverse) { on -> onStyleChange(true) { it.copy(gradientOverlayReverse = on) } }
            StyleSwitchRow("Dither", spec.gradientOverlayDither) { on -> onStyleChange(true) { it.copy(gradientOverlayDither = on) } }
            GradientStopsEditor(spec.gradientOverlayColorStops) { nextStops ->
                onStyleChange(true) {
                    it.copy(
                        gradientOverlayColorStops = nextStops,
                        gradientOverlayColors = nextStops.map { st -> st.color }.toIntArray()
                    )
                }
            }
        }

        // 9. Pattern Overlay
        EffectSectionCard(
            title = "Pattern Overlay",
            enabled = spec.patternOverlayEnabled,
            expanded = expandedSection == "pat",
            onToggleExpand = { expandedSection = if (expandedSection == "pat") null else "pat" },
            onToggleEnable = { on -> onStyleChange(true) { it.copy(patternOverlayEnabled = on) } },
            onReset = { onStyleChange(true) { it.copy(patternOverlayOpacity = 0.45f, patternOverlayScale = 1f, patternOverlayBlend = BlendMode.NORMAL, patternOverlayKind = PatternStyleKind.HALFTONE) } }
        ) {
            BlendModePickerRow("Blend", spec.patternOverlayBlend) { m -> onStyleChange(true) { it.copy(patternOverlayBlend = m) } }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                state.stylePatterns.forEach { pat ->
                    StudioPillButton(
                        text = pat.name,
                        selected = spec.patternOverlayId == pat.id,
                        onClick = { onStyleChange(true) { it.copy(patternOverlayId = pat.id, patternOverlayKind = pat.kind) } },
                        tag = "pat_pick_${pat.id}"
                    )
                }
                StudioPillButton(text = "+ Impor Pola", selected = false, onClick = onImportPattern, tag = "style_import_pattern_btn")
            }
            StyleSlider("Opacity", spec.patternOverlayOpacity, 0f..1f, "${(spec.patternOverlayOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(patternOverlayOpacity = v) } }
            StyleSlider("Scale", spec.patternOverlayScale, 0.2f..3f, "${(spec.patternOverlayScale * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(patternOverlayScale = v) } }
            StyleSwitchRow("Link with Layer", spec.patternOverlayLinkWithLayer) { on -> onStyleChange(true) { it.copy(patternOverlayLinkWithLayer = on) } }
        }

        // 10. Stroke
        EffectSectionCard(
            title = "Stroke",
            enabled = spec.strokeEnabled,
            expanded = expandedSection == "frfx",
            onToggleExpand = { expandedSection = if (expandedSection == "frfx") null else "frfx" },
            onToggleEnable = { on -> onStyleChange(true) { it.copy(strokeEnabled = on) } },
            onReset = { onStyleChange(true) { it.copy(strokeWidthPx = 3f, strokeOpacity = 0.85f, strokePosition = StrokePosition.OUTSIDE, strokeFillType = StrokeFillType.COLOR, strokeColor = 0xFFE8E8E6.toInt()) } }
        ) {
            StyleSlider("Size", spec.strokeWidthPx, 1f..40f, "${spec.strokeWidthPx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(strokeWidthPx = v) } }
            EnumPillRow("Position", StrokePosition.entries, spec.strokePosition, { it.label }) { p -> onStyleChange(true) { it.copy(strokePosition = p) } }
            BlendModePickerRow("Blend", spec.strokeBlend) { m -> onStyleChange(true) { it.copy(strokeBlend = m) } }
            StyleSlider("Opacity", spec.strokeOpacity, 0f..1f, "${(spec.strokeOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(strokeOpacity = v) } }
            EnumPillRow("Fill Type", StrokeFillType.entries, spec.strokeFillType, { it.label }) { ft -> onStyleChange(true) { it.copy(strokeFillType = ft) } }
            when (spec.strokeFillType) {
                StrokeFillType.COLOR -> StyleColorStrip(spec.strokeColor) { c -> onStyleChange(true) { it.copy(strokeColor = c) } }
                StrokeFillType.GRADIENT -> {
                    StyleColorStrip(spec.strokeGradientColors.firstOrNull() ?: 0xFFFFFFFF.toInt()) { c ->
                        val end = spec.strokeGradientColors.lastOrNull() ?: 0xFFD99B26.toInt()
                        onStyleChange(true) { it.copy(strokeGradientColors = intArrayOf(c, end)) }
                    }
                    StyleColorStrip(spec.strokeGradientColors.lastOrNull() ?: 0xFFD99B26.toInt()) { c ->
                        val start = spec.strokeGradientColors.firstOrNull() ?: 0xFFFFFFFF.toInt()
                        onStyleChange(true) { it.copy(strokeGradientColors = intArrayOf(start, c)) }
                    }
                }
                StrokeFillType.PATTERN -> EnumPillRow("Pola", PatternStyleKind.entries, spec.strokePatternKind, { it.label }) { pk ->
                    onStyleChange(true) { it.copy(strokePatternKind = pk) }
                }
            }
        }

        Spacer(Modifier.height(18.dp))
    }

    if (saveDialogOpen) {
        var name by remember { mutableStateOf("Style Baru") }
        AlertDialog(
            onDismissRequest = { saveDialogOpen = false },
            containerColor = StudioSheet,
            title = { Text("Simpan Preset Style", color = InkPrimary) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama Style", color = InkSecondary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentIvory, unfocusedBorderColor = StudioDivider)
                )
            },
            confirmButton = {
                TextButton(onClick = { onSavePreset(name); saveDialogOpen = false }) { Text("Simpan", color = AccentIvory) }
            },
            dismissButton = {
                TextButton(onClick = { saveDialogOpen = false }) { Text("Batal", color = InkSecondary) }
            }
        )
    }

    renameTarget?.let { target ->
        var nextName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = StudioSheet,
            title = { Text("Ganti Nama Style", color = InkPrimary) },
            text = {
                OutlinedTextField(
                    value = nextName,
                    onValueChange = { nextName = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentIvory, unfocusedBorderColor = StudioDivider)
                )
            },
            confirmButton = {
                TextButton(onClick = { onRenamePreset(target.id, nextName); renameTarget = null }) { Text("Simpan", color = AccentIvory) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Batal", color = InkSecondary) }
            }
        )
    }
}

@Composable
private fun StylePresetCard(
    preset: ImportedLayerStyle,
    isActive: Boolean,
    onApply: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onExportSingle: () -> Unit
) {
    val thumb = remember(preset.id, preset.spec) {
        runCatching { LayerStyleRenderer.renderStylePreviewBitmap(preset.spec, 76).asImageBitmap() }.getOrNull()
    }
    var menuOpen by remember { mutableStateOf(false) }
    val summary = remember(preset.spec) { preset.spec.summaryLabels().joinToString(" · ").ifBlank { "Tanpa efek" } }
    val dots = remember(preset.spec) {
        preset.spec.activeEffectItems().mapNotNull { it.colorArgb }.distinct().take(4)
    }
    val categoryLabel = when (preset.category) {
        LibrarySourceCategory.IMPORTED -> "Impor"
        LibrarySourceCategory.USER -> "User"
        LibrarySourceCategory.BUILT_IN -> "Bawaan"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isActive) StudioCardElevated else StudioBackdrop)
            .border(
                width = if (isActive) 1.5.dp else 1.dp,
                color = if (isActive) AccentIvory else StudioDivider,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onApply)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("style_preset_row_${preset.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1F2229))
                .border(0.75.dp, if (isActive) AccentIvory.copy(alpha = 0.7f) else StudioDivider, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (thumb != null) {
                Image(bitmap = thumb, contentDescription = preset.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text("fx", style = MaterialTheme.typography.titleMedium, color = InkPrimary)
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = preset.name,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(StudioCard)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = categoryLabel,
                        style = NumericReadoutStyle.copy(fontSize = 8.5.sp),
                        color = if (preset.category == LibrarySourceCategory.IMPORTED) AccentIvory else InkMuted
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                dots.forEach { argb ->
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(0.5.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                    )
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isActive) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Aktif",
                tint = AccentIvory,
                modifier = Modifier.size(16.dp)
            )
        }

        Box(
            modifier = Modifier.minimumInteractiveComponentSize().size(32.dp).clickable(onClick = onToggleFavorite),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (preset.favorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                contentDescription = "Favorit",
                tint = if (preset.favorite) AccentIvory else InkMuted,
                modifier = Modifier.size(16.dp)
            )
        }
        Box {
            Box(
                modifier = Modifier.minimumInteractiveComponentSize().size(32.dp).clickable { menuOpen = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "Menu preset", tint = InkMuted, modifier = Modifier.size(16.dp))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.background(StudioCardElevated)) {
                DropdownMenuItem(text = { Text("Ganti nama", color = InkPrimary) }, onClick = { menuOpen = false; onRename() })
                DropdownMenuItem(text = { Text("Duplikat", color = InkPrimary) }, onClick = { menuOpen = false; onDuplicate() })
                DropdownMenuItem(text = { Text("Ekspor .asl", color = InkPrimary) }, onClick = { menuOpen = false; onExportSingle() })
                DropdownMenuItem(text = { Text("Hapus", color = AccentCoral) }, onClick = { menuOpen = false; onDelete() })
            }
        }
    }
}

@Composable
private fun EffectSectionCard(
    title: String,
    enabled: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleEnable: (Boolean) -> Unit,
    onReset: () -> Unit,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) StudioCardElevated else StudioCard)
            .border(1.dp, if (enabled) AccentIvory.copy(alpha = 0.4f) else StudioDivider, RoundedCornerShape(10.dp))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onToggleExpand).padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                contentDescription = "Expand $title",
                tint = InkSecondary,
                modifier = Modifier.size(18.dp)
            )
            Text(title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = if (enabled) InkPrimary else InkSecondary, modifier = Modifier.weight(1f))
            IconButton(onClick = onReset) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Reset $title", tint = InkMuted, modifier = Modifier.size(16.dp))
            }
            Switch(
                checked = enabled,
                onCheckedChange = onToggleEnable,
                colors = SwitchDefaults.colors(checkedThumbColor = StudioBackdrop, checkedTrackColor = AccentIvory)
            )
        }
        if (expanded) {
            HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun StyleSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, readout: String, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.width(68.dp), maxLines = 1)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider),
            modifier = Modifier.weight(1f).height(26.dp)
        )
        Text(readout, style = NumericReadoutStyle.copy(fontSize = 10.sp), color = InkPrimary, modifier = Modifier.width(46.dp), maxLines = 1)
    }
}

@Composable
private fun StyleSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = StudioBackdrop, checkedTrackColor = AccentIvory)
        )
    }
}

@Composable
private fun StyleColorStrip(selected: Int, onSelect: (Int) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        StyleSwatches.forEach { argb ->
            val hit = (argb and 0x00FFFFFF) == (selected and 0x00FFFFFF)
            Box(
                modifier = Modifier.minimumInteractiveComponentSize().size(34.dp).clip(CircleShape).clickable { onSelect(argb) },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(if (hit) 2.dp else 1.dp, if (hit) AccentCoral else StudioDivider, CircleShape)
                )
            }
        }
    }
}

@Composable
private fun BlendModePickerRow(label: String, current: BlendMode, onSelect: (BlendMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.width(84.dp))
        Box {
            StudioPillButton(text = current.displayName, selected = false, onClick = { open = true }, tag = "blend_picker_${label.replace(' ', '_')}")
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(StudioCardElevated)) {
                QuickBlendModes.forEach { m ->
                    DropdownMenuItem(text = { Text(m.displayName, color = InkPrimary) }, onClick = { open = false; onSelect(m) })
                }
            }
        }
    }
}

@Composable
private fun ContourPickerRow(current: ContourCurve, onSelect: (ContourCurve) -> Unit) {
    EnumPillRow("Contour", ContourCurve.entries, current, { it.label }, onSelect)
}

@Composable
private fun <T> EnumPillRow(label: String, entries: List<T>, selected: T, nameOf: (T) -> String, onSelect: (T) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.padding(end = 2.dp))
        entries.forEach { item ->
            StudioPillButton(text = nameOf(item), selected = item == selected, onClick = { onSelect(item) }, tag = "enum_${label}_${nameOf(item)}")
        }
    }
}

@Composable
private fun GradientStopsEditor(
    stops: List<GradientColorStop>,
    onStopsChange: (List<GradientColorStop>) -> Unit
) {
    val safeStops = if (stops.size >= 2) stops.sortedBy { it.position } else listOf(GradientColorStop(0f, 0xFF000000.toInt()), GradientColorStop(1f, 0xFFD99B26.toInt()))
    var activeIdx by remember { mutableStateOf(0) }
    val clampedIdx = activeIdx.coerceIn(0, safeStops.lastIndex)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Brush.horizontalGradient(safeStops.map { Color(it.color) }))
                .border(1.dp, StudioDivider, RoundedCornerShape(6.dp))
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            safeStops.forEachIndexed { i, st ->
                StudioPillButton(text = "Stop ${i + 1} (${(st.position * 100).roundToInt()}%)", selected = i == clampedIdx, onClick = { activeIdx = i }, tag = "grad_stop_$i")
            }
            IconButton(onClick = {
                val added = safeStops + GradientColorStop(0.5f, 0xFFFFFFFF.toInt())
                onStopsChange(added.sortedBy { it.position })
            }) { Icon(Icons.Rounded.Add, contentDescription = "Tambah stop", tint = AccentIvory, modifier = Modifier.size(18.dp)) }
            if (safeStops.size > 2) {
                IconButton(onClick = {
                    val next = safeStops.filterIndexed { i, _ -> i != clampedIdx }
                    activeIdx = 0
                    onStopsChange(next)
                }) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Hapus stop", tint = AccentCoral, modifier = Modifier.size(18.dp)) }
            }
        }
        val activeStop = safeStops[clampedIdx]
        StyleSlider("Posisi", activeStop.position, 0f..1f, "${(activeStop.position * 100).roundToInt()}%") { p ->
            val next = safeStops.mapIndexed { i, s -> if (i == clampedIdx) s.copy(position = p) else s }.sortedBy { it.position }
            onStopsChange(next)
        }
        StyleColorStrip(activeStop.color) { c ->
            val next = safeStops.mapIndexed { i, s -> if (i == clampedIdx) s.copy(color = c) else s }
            onStopsChange(next)
        }
    }
}
