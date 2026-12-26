package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.CanvasTool
import com.example.engine.model.ToolVisibilityConfig
import com.example.engine.model.ToolbarBar
import com.example.engine.model.ToolbarEntry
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

private enum class LayoutEditorTab { TOP, BOTTOM, LEFT, RIGHT, PIN_TOOLS }

/**
 * Interactive Settings section allowing users to reorder EVERY tool and place it on:
 * - **Toolbar Atas** (`TOP`)
 * - **Toolbar Bawah** (`BOTTOM`)
 * - **Samping Kiri** (`LEFT`, default empty — flush directly against screen edge, no side toolbar)
 * - **Samping Kanan** (`RIGHT`, default empty — flush directly against screen edge, no side toolbar)
 * Plus pinning any individual [CanvasTool] directly to any of the 4 sides.
 */
@Composable
fun ToolbarLayoutEditorSection(
    config: ToolVisibilityConfig,
    onMoveEntry: (ToolbarEntry, Int) -> Unit,
    onMoveEntryToBar: (ToolbarEntry, ToolbarBar) -> Unit,
    onUnpinTool: (CanvasTool) -> Unit,
    onResetBarOrder: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var activeTab by remember { mutableStateOf(LayoutEditorTab.TOP) }
    var feedback by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(StudioCard)
            .border(1.dp, StudioDivider, RoundedCornerShape(14.dp))
            .padding(14.dp)
            .testTag("settings_toolbar_layout_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.SwapVert,
                contentDescription = null,
                tint = AccentCoral,
                modifier = Modifier.size(19.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Pindah & Urutkan Tools",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    ),
                    color = InkPrimary
                )
                Text(
                    text = "Atas, bawah, atau mepet tepi kiri & kanan (default kosong).",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
            }
            if (!config.isBarOrderDefault) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(AccentCoralSoft)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "Kustom",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = AccentCoral
                    )
                }
            }
        }

        // Live mini-preview for all 4 placements
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StudioBackdrop.copy(alpha = 0.72f))
                .border(1.dp, StudioDivider.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            MiniBarPreviewRow("Atas", config.topBarOrder)
            HorizontalDivider(color = StudioDivider.copy(alpha = 0.45f))
            MiniBarPreviewRow("Bawah", config.bottomBarOrder)
            HorizontalDivider(color = StudioDivider.copy(alpha = 0.45f))
            MiniBarPreviewRow("Kiri", config.leftBarOrder)
            HorizontalDivider(color = StudioDivider.copy(alpha = 0.45f))
            MiniBarPreviewRow("Kanan", config.rightBarOrder)
        }

        // Horizontally scrollable location tabs: Atas | Bawah | Kiri | Kanan | + Alat
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StudioPillButton(
                text = "Atas (${config.topBarOrder.size})",
                selected = activeTab == LayoutEditorTab.TOP,
                onClick = { activeTab = LayoutEditorTab.TOP },
                tag = "layout_tab_top"
            )
            StudioPillButton(
                text = "Bawah (${config.bottomBarOrder.size})",
                selected = activeTab == LayoutEditorTab.BOTTOM,
                onClick = { activeTab = LayoutEditorTab.BOTTOM },
                tag = "layout_tab_bottom"
            )
            StudioPillButton(
                text = "Kiri (${config.leftBarOrder.size})",
                selected = activeTab == LayoutEditorTab.LEFT,
                onClick = { activeTab = LayoutEditorTab.LEFT },
                tag = "layout_tab_left"
            )
            StudioPillButton(
                text = "Kanan (${config.rightBarOrder.size})",
                selected = activeTab == LayoutEditorTab.RIGHT,
                onClick = { activeTab = LayoutEditorTab.RIGHT },
                tag = "layout_tab_right"
            )
            StudioPillButton(
                text = "+ Alat",
                selected = activeTab == LayoutEditorTab.PIN_TOOLS,
                onClick = { activeTab = LayoutEditorTab.PIN_TOOLS },
                tag = "layout_tab_pin"
            )
        }

        AnimatedVisibility(
            visible = feedback != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioBackdrop.copy(alpha = 0.85f))
                    .border(1.dp, AccentCoral.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("settings_layout_feedback")
            ) {
                Text(
                    text = feedback.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = InkPrimary
                )
            }
        }

        when (activeTab) {
            LayoutEditorTab.TOP,
            LayoutEditorTab.BOTTOM,
            LayoutEditorTab.LEFT,
            LayoutEditorTab.RIGHT -> {
                val bar = when (activeTab) {
                    LayoutEditorTab.TOP -> ToolbarBar.TOP
                    LayoutEditorTab.BOTTOM -> ToolbarBar.BOTTOM
                    LayoutEditorTab.LEFT -> ToolbarBar.LEFT
                    LayoutEditorTab.RIGHT -> ToolbarBar.RIGHT
                    else -> ToolbarBar.TOP
                }
                val entries = config.entriesFor(bar)

                if (entries.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioBackdrop.copy(alpha = 0.55f))
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val hint = if (bar == ToolbarBar.LEFT || bar == ToolbarBar.RIGHT) {
                            "${bar.label} kosong. Pindahkan alat ke sini untuk menempel langsung di tepi layar tanpa toolbar."
                        } else {
                            "${bar.label} kosong. Pindahkan alat dari tab lain atau + Alat."
                        }
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted
                        )
                    }
                } else {
                    if (bar == ToolbarBar.LEFT || bar == ToolbarBar.RIGHT) {
                        Text(
                            text = "Alat tampil langsung mepet ke tepi ${bar.shortLabel.lowercase()} layar tanpa batang toolbar.",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = InkMuted
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioBackdrop.copy(alpha = 0.55f))
                            .border(1.dp, StudioDivider.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        entries.forEachIndexed { idx, entry ->
                            ReorderEntryRow(
                                index = idx,
                                total = entries.size,
                                entry = entry,
                                currentBar = bar,
                                isHidden = when (entry) {
                                    is ToolbarEntry.Tool -> !config.isVisible(entry.tool)
                                    is ToolbarEntry.Slot -> false
                                },
                                onMoveUp = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onMoveEntry(entry, -1)
                                    feedback = "${entry.label} digeser lebih awal"
                                },
                                onMoveDown = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onMoveEntry(entry, 1)
                                    feedback = "${entry.label} digeser lebih akhir"
                                },
                                onMoveToBar = { dest ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onMoveEntryToBar(entry, dest)
                                    feedback = "${entry.label} dipindah ke ${dest.label}"
                                },
                                onUnpin = if (entry is ToolbarEntry.Tool) {
                                    {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUnpinTool(entry.tool)
                                        feedback = "${entry.label} dilepas"
                                    }
                                } else null
                            )
                            if (idx < entries.lastIndex) {
                                HorizontalDivider(color = StudioDivider.copy(alpha = 0.35f))
                            }
                        }
                    }
                }
            }

            LayoutEditorTab.PIN_TOOLS -> {
                Text(
                    text = "Pasang alat apa pun ke Atas, Bawah, Kiri, atau Kanan (tepi layar tanpa toolbar):",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioBackdrop.copy(alpha = 0.55f))
                        .border(1.dp, StudioDivider.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    CanvasTool.entries.forEachIndexed { idx, tool ->
                        val currentBar = config.barContainingTool(tool)
                        PinToolRow(
                            tool = tool,
                            currentBar = currentBar,
                            onSelectBar = { bar ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (currentBar == bar) {
                                    onUnpinTool(tool)
                                    feedback = "${tool.label} dilepas dari ${bar.label}"
                                } else {
                                    onMoveEntryToBar(ToolbarEntry.Tool(tool), bar)
                                    feedback = "${tool.label} dipasang di ${bar.label}"
                                }
                            }
                        )
                        if (idx < CanvasTool.entries.lastIndex) {
                            HorizontalDivider(color = StudioDivider.copy(alpha = 0.35f))
                        }
                    }
                }
            }
        }

        StudioPillButton(
            text = "Reset Posisi Toolbar",
            selected = false,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onResetBarOrder()
                feedback = "Posisi dikembalikan (kiri & kanan kosong)"
            },
            tag = "settings_reset_bar_order",
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun MiniBarPreviewRow(
    label: String,
    entries: List<ToolbarEntry>
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = AccentIvory,
            modifier = Modifier.width(38.dp)
        )
        if (entries.isEmpty()) {
            Text(
                text = "(kosong)",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = InkMuted
            )
        } else {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                entries.forEach { entry ->
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(StudioCardElevated)
                            .border(1.dp, StudioDivider.copy(alpha = 0.8f), RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = iconForToolbarEntry(entry),
                            contentDescription = entry.label,
                            tint = if (entry is ToolbarEntry.Tool) AccentCoral else AccentIvory,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReorderEntryRow(
    index: Int,
    total: Int,
    entry: ToolbarEntry,
    currentBar: ToolbarBar,
    isHidden: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onMoveToBar: (ToolbarBar) -> Unit,
    onUnpin: (() -> Unit)?
) {
    val canUp = index > 0
    val canDown = index < total - 1
    var moveMenuOpen by remember { mutableStateOf(false) }

    val subtitle = when (entry) {
        is ToolbarEntry.Slot -> entry.slot.subtitle
        is ToolbarEntry.Tool -> if (isHidden) "Tool pin (tersembunyi)" else "Tool pin langsung"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .padding(vertical = 2.dp)
            .testTag("layout_entry_${entry.key.replace(':', '_')}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(StudioCardElevated),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "${index + 1}",
                style = NumericReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                color = InkSecondary
            )
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(if (entry is ToolbarEntry.Tool) AccentCoralSoft else StudioCardElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = iconForToolbarEntry(entry),
                contentDescription = entry.label,
                tint = if (entry is ToolbarEntry.Tool) AccentCoral else AccentIvory,
                modifier = Modifier.size(15.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.label,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                color = if (isHidden) InkMuted else InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(30.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(StudioCardElevated)
                .alpha(if (canUp) 1f else 0.3f)
                .clickable(enabled = canUp, onClick = onMoveUp)
                .testTag("layout_up_${entry.key.replace(':', '_')}"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowUp,
                contentDescription = "Geser naik ${entry.label}",
                tint = InkPrimary,
                modifier = Modifier.size(18.dp)
            )
        }

        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(30.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(StudioCardElevated)
                .alpha(if (canDown) 1f else 0.3f)
                .clickable(enabled = canDown, onClick = onMoveDown)
                .testTag("layout_down_${entry.key.replace(':', '_')}"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Geser turun ${entry.label}",
                tint = InkPrimary,
                modifier = Modifier.size(18.dp)
            )
        }

        // Move destination dropdown menu: Atas | Bawah | Kiri | Kanan
        Box {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .background(AccentCoralSoft)
                    .border(1.dp, AccentCoral.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .clickable { moveMenuOpen = true }
                    .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                    .testTag("layout_move_menu_${entry.key.replace(':', '_')}"),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Pindah",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = AccentCoral
                    )
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = "Pilih posisi untuk ${entry.label}",
                        tint = AccentCoral,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            DropdownMenu(
                expanded = moveMenuOpen,
                onDismissRequest = { moveMenuOpen = false },
                modifier = Modifier.background(StudioCardElevated)
            ) {
                ToolbarBar.entries.filter { it != currentBar }.forEach { dest ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = dest.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkPrimary
                            )
                        },
                        onClick = {
                            moveMenuOpen = false
                            onMoveToBar(dest)
                        },
                        modifier = Modifier.testTag("layout_dest_${entry.key.replace(':', '_')}_${dest.name.lowercase()}")
                    )
                }
            }
        }

        if (onUnpin != null) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(28.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(StudioSheet)
                    .clickable(onClick = onUnpin)
                    .testTag("layout_unpin_${entry.key.replace(':', '_')}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Lepas ${entry.label}",
                    tint = InkMuted,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun PinToolRow(
    tool: CanvasTool,
    currentBar: ToolbarBar?,
    onSelectBar: (ToolbarBar) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("pin_tool_row_${tool.name.lowercase()}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (currentBar != null) AccentCoralSoft else StudioCardElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = iconForCanvasTool(tool),
                    contentDescription = tool.label,
                    tint = if (currentBar != null) AccentCoral else AccentIvory,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = tool.label,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (currentBar != null) {
                Text(
                    text = currentBar.shortLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    color = AccentCoral
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            ToolbarBar.entries.forEach { bar ->
                MiniPinButton(
                    text = bar.shortLabel,
                    selected = currentBar == bar,
                    tag = "pin_${bar.name.lowercase()}_${tool.name.lowercase()}",
                    onClick = { onSelectBar(bar) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun MiniPinButton(
    text: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) AccentCoral else StudioCardElevated)
            .border(1.dp, if (selected) AccentCoral else StudioDivider, RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 5.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (selected) "✓ $text" else text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = if (selected) StudioBackdrop else InkSecondary,
            maxLines = 1
        )
    }
}
