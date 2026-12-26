package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurCircular
import androidx.compose.material.icons.rounded.BlurLinear
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FilterTiltShift
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Texture
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.filter.FilterSliderSpec
import com.example.engine.filter.StudioFilterCategory
import com.example.engine.filter.StudioFilterKind
import com.example.engine.filter.StudioFilterParams
import com.example.engine.filter.StudioFilterUiState
import com.example.engine.model.LayerKind
import com.example.ui.KromaUiState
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

private fun iconForFilter(kind: StudioFilterKind): ImageVector = when (kind) {
    StudioFilterKind.GAUSSIAN_BLUR -> Icons.Rounded.BlurOn
    StudioFilterKind.MOTION_BLUR -> Icons.Rounded.BlurLinear
    StudioFilterKind.ZOOM_BLUR -> Icons.Rounded.BlurCircular
    StudioFilterKind.UNSHARP_MASK -> Icons.Rounded.AutoAwesome
    StudioFilterKind.EMBOSS -> Icons.Rounded.Texture
    StudioFilterKind.MOSAIC -> Icons.Rounded.GridOn
    StudioFilterKind.CHROMATIC_ABERRATION -> Icons.Rounded.FilterTiltShift
    StudioFilterKind.GLOW_BLOOM -> Icons.Rounded.Flare
    StudioFilterKind.EXTRACT_LINEART -> Icons.Rounded.Draw
    StudioFilterKind.HALFTONE -> Icons.Rounded.Grain
}

@Composable
fun FiltersStudioPanel(
    state: KromaUiState,
    filterState: StudioFilterUiState,
    onSelectCategory: (StudioFilterCategory) -> Unit,
    onSelectFilter: (StudioFilterKind) -> Unit,
    onParamsChange: (StudioFilterParams, Boolean) -> Unit,
    onResetParams: () -> Unit,
    onToggleCompareOriginal: () -> Unit,
    onCancelFilter: () -> Unit,
    onApplyFilter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val doc = state.document ?: return
    val selectedLayer = doc.layers.firstOrNull { it.id == state.selectedLayerId }
    val hasRasterTarget = selectedLayer != null && selectedLayer.kind == LayerKind.RASTER && selectedLayer.bitmap != null
    val hasSelection = state.selectionState != null

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("filters_studio_panel"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header: target layer badge + optional selection badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Layers,
                    contentDescription = "Layer target",
                    tint = if (hasRasterTarget) AccentIvory else InkMuted,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = selectedLayer?.name ?: "Belum ada layer",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    ),
                    color = if (hasRasterTarget) InkPrimary else InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (hasSelection && hasRasterTarget) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(AccentCoralSoft)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "Area Seleksi",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = AccentCoral
                    )
                }
            } else if (filterState.isProcessing) {
                CircularProgressIndicator(
                    color = AccentCoral,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        if (!hasRasterTarget) {
            // Friendly empty state when a text/group/adjustment layer is selected
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioCard)
                    .border(1.dp, StudioDivider, RoundedCornerShape(14.dp))
                    .padding(18.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BlurOn,
                        contentDescription = null,
                        tint = InkMuted,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = "Pilih layer raster untuk menerapkan filter",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = InkPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Layer teks, grup, atau adjustment tidak dapat difilter langsung.",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted,
                        textAlign = TextAlign.Center
                    )
                }
            }
            return@Column
        }

        // Category pills row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioFilterCategory.entries.forEach { cat ->
                val active = filterState.selectedCategory == cat
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (active) AccentIvory else StudioCard)
                        .border(
                            width = 1.dp,
                            color = if (active) AccentIvory else StudioDivider,
                            shape = RoundedCornerShape(50)
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectCategory(cat)
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                        .testTag("filter_cat_${cat.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = cat.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (active) StudioBackdrop else InkSecondary,
                        maxLines = 1
                    )
                }
            }
        }

        // Filter cards for active category
        val visibleFilters = StudioFilterKind.entries.filter { it.category == filterState.selectedCategory }
        AnimatedContent(
            targetState = filterState.selectedCategory,
            transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(100)) },
            label = "filter_category_anim"
        ) { _ ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                visibleFilters.forEach { kind ->
                    val selected = filterState.selectedFilter == kind
                    Column(
                        modifier = Modifier
                            .width(118.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) AccentCoralSoft else StudioCardElevated)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) AccentCoral else StudioDivider,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectFilter(kind)
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .testTag("filter_card_${kind.name.lowercase()}"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = iconForFilter(kind),
                            contentDescription = kind.label,
                            tint = if (selected) AccentCoral else AccentIvory,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = kind.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = kind.subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Active filter controls + preview action bar
        val activeFilter = filterState.selectedFilter
        if (activeFilter != null) {
            HorizontalDivider(color = StudioDivider, thickness = 1.dp)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioCard)
                    .border(1.dp, StudioDivider, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = activeFilter.label,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = InkPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        // Before / After toggle
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (filterState.comparingOriginal) AccentIvory else StudioCardElevated)
                                .clickable { onToggleCompareOriginal() }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("filter_compare_original"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                                    contentDescription = "Bandingkan asli",
                                    tint = if (filterState.comparingOriginal) StudioBackdrop else InkSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (filterState.comparingOriginal) "Asli" else "Preview",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = if (filterState.comparingOriginal) StudioBackdrop else InkSecondary
                                )
                            }
                        }
                        // Reset slider button
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(StudioCardElevated)
                                .clickable { onResetParams() }
                                .padding(8.dp)
                                .testTag("filter_reset_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reset parameter filter",
                                tint = InkSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                FilterSliderRow(
                    spec = activeFilter.primary,
                    value = filterState.params.amount,
                    testTag = "filter_slider_primary",
                    onChange = { v -> onParamsChange(filterState.params.copy(amount = v), false) },
                    onFinish = { onParamsChange(filterState.params, true) }
                )

                activeFilter.secondary?.let { sec ->
                    FilterSliderRow(
                        spec = sec,
                        value = filterState.params.secondary,
                        testTag = "filter_slider_secondary",
                        onChange = { v -> onParamsChange(filterState.params.copy(secondary = v), false) },
                        onFinish = { onParamsChange(filterState.params, true) }
                    )
                }

                activeFilter.tertiary?.let { ter ->
                    FilterSliderRow(
                        spec = ter,
                        value = filterState.params.tertiary,
                        testTag = "filter_slider_tertiary",
                        onChange = { v -> onParamsChange(filterState.params.copy(tertiary = v), false) },
                        onFinish = { onParamsChange(filterState.params, true) }
                    )
                }
            }

            // Bottom action row: Batal & Terapkan
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(StudioCardElevated)
                        .border(1.dp, StudioDivider, RoundedCornerShape(12.dp))
                        .clickable { onCancelFilter() }
                        .testTag("filter_cancel_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = InkSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Batal",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = InkPrimary
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1.4f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentCoral)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onApplyFilter()
                        }
                        .testTag("filter_apply_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = StudioBackdrop,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = "Terapkan Filter",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = StudioBackdrop
                        )
                    }
                }
            }
        } else {
            Text(
                text = "Ketuk salah satu filter di atas untuk melihat pratinjau langsung di kanvas.",
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun FilterSliderRow(
    spec: FilterSliderSpec,
    value: Float,
    testTag: String,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = spec.label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = InkSecondary
            )
            Text(
                text = spec.format(value),
                style = NumericReadoutStyle.copy(fontSize = 11.5.sp),
                color = InkPrimary
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onFinish,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = AccentIvory,
                activeTrackColor = AccentCoral,
                inactiveTrackColor = StudioDivider
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .testTag(testTag)
        )
    }
}
