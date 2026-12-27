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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.CanvasAppearanceSettings
import com.example.engine.model.CanvasBackdropMode
import com.example.engine.model.CanvasTool
import com.example.engine.model.StudioQuickAction
import com.example.engine.model.ToolVisibilityConfig
import com.example.engine.model.ToolVisibilityItem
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
import kotlin.math.roundToInt

private val AppWorkspaceColors = listOf(
    0xFF14161A.toInt() to "Gelap",
    0xFF20232A.toInt() to "Abu",
    0xFF3A3E46.toInt() to "Studio",
    0xFF0B0C0E.toInt() to "Pekat",
    0xFFD8DAD6.toInt() to "Terang"
)

/**
 * Shared persisted App Settings modal accessible from the Landing Page,
 * the Editor's Back (←) dropdown menu, Document overflow menu, and ToolGridPopover.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettingsSheet(
    appearance: CanvasAppearanceSettings,
    backdropMode: CanvasBackdropMode,
    toolVisibility: ToolVisibilityConfig = ToolVisibilityConfig.DEFAULT,
    onUpdateAppearance: ((CanvasAppearanceSettings) -> CanvasAppearanceSettings) -> Unit,
    onChangeBackdropMode: (CanvasBackdropMode) -> Unit,
    onSetToolVisible: (CanvasTool, Boolean) -> Unit = { _, _ -> },
    onSetQuickActionVisible: (StudioQuickAction, Boolean) -> Unit = { _, _ -> },
    onMoveToolbarEntry: (ToolbarEntry, Int) -> Unit = { _, _ -> },
    onMoveToolbarEntryToBar: (ToolbarEntry, ToolbarBar) -> Unit = { _, _ -> },
    onUnpinToolbarTool: (CanvasTool) -> Unit = {},
    onResetToolbarOrder: () -> Unit = {},
    onShowAllTools: () -> Unit = {},
    onHideAllTools: () -> Unit = {},
    onResetToolVisibility: () -> Unit = {},
    onResetLayout: () -> Unit = {},
    onResetCoachMarks: () -> Unit,
    onDismiss: () -> Unit
) {
    val groupedToolEntries = remember { ToolVisibilityConfig.groupedEntries() }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }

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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .testTag("app_settings_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Pengaturan",
                    tint = AccentCoral,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Pengaturan",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = InkPrimary
                )
            }

            LamaModelSection()

            // Section 1: Move & Reorder Tools between Top Toolbar and Bottom Toolbar
            ToolbarLayoutEditorSection(
                config = toolVisibility,
                onMoveEntry = onMoveToolbarEntry,
                onMoveEntryToBar = onMoveToolbarEntryToBar,
                onUnpinTool = onUnpinToolbarTool,
                onResetBarOrder = onResetToolbarOrder
            )

            // Section 2: Customizable Tools Visibility (single source of truth)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioCard)
                    .border(1.dp, StudioDivider, RoundedCornerShape(14.dp))
                    .padding(14.dp)
                    .testTag("settings_tools_visibility_section"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DashboardCustomize,
                        contentDescription = null,
                        tint = AccentCoral,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Visibilitas Tools",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            ),
                            color = InkPrimary
                        )
                        Text(
                            text = "Tampilkan atau sembunyikan alat langsung tanpa restart.",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(AccentCoralSoft)
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                            .testTag("settings_tools_count_badge"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(AccentCoral)
                        )
                        Text(
                            text = "${toolVisibility.visibleCount}/${toolVisibility.totalCount}",
                            style = NumericReadoutStyle.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = AccentCoral
                        )
                    }
                }

                // Inline live feedback banner when user changes any visibility option
                AnimatedVisibility(
                    visible = feedbackMessage != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioBackdrop.copy(alpha = 0.85f))
                            .border(1.dp, AccentCoral.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                            .testTag("settings_tools_feedback"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = if (toolVisibility.isAllHidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = AccentCoral,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = feedbackMessage.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = InkPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Bulk action controls: Show All / Hide All
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioPillButton(
                        text = "Show All",
                        selected = toolVisibility.isAllVisible,
                        onClick = {
                            onShowAllTools()
                            feedbackMessage = "Semua alat (${toolVisibility.totalCount}) ditampilkan"
                        },
                        tag = "settings_tools_show_all",
                        modifier = Modifier.weight(1f)
                    )
                    StudioPillButton(
                        text = "Hide All",
                        selected = toolVisibility.isAllHidden,
                        onClick = {
                            onHideAllTools()
                            feedbackMessage = "Semua alat disembunyikan dari toolbar"
                        },
                        tag = "settings_tools_hide_all",
                        destructive = toolVisibility.isAllHidden,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Reset controls: Reset to Default / Reset Layout
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioPillButton(
                        text = "Reset to Default",
                        selected = false,
                        onClick = {
                            onResetToolVisibility()
                            feedbackMessage = "Visibilitas alat dikembalikan ke default"
                        },
                        tag = "settings_tools_reset_default",
                        modifier = Modifier.weight(1f)
                    )
                    StudioPillButton(
                        text = "Reset Layout",
                        selected = false,
                        onClick = {
                            onResetLayout()
                            feedbackMessage = "Tata letak awal & alat dipulihkan"
                        },
                        tag = "settings_reset_layout",
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider(color = StudioDivider.copy(alpha = 0.7f))

                // Categorized ON/OFF toggles auto-generated from ToolVisibilityConfig.groupedEntries()
                groupedToolEntries.forEach { (group, items) ->
                    val groupVisibleCount = items.count { toolVisibility.isItemVisible(it) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioBackdrop.copy(alpha = 0.55f))
                            .border(1.dp, StudioDivider.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = group.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp
                                ),
                                color = AccentIvory
                            )
                            Text(
                                text = "$groupVisibleCount/${items.size} aktif",
                                style = NumericReadoutStyle.copy(fontSize = 10.sp),
                                color = if (groupVisibleCount == 0) AccentCoral else InkMuted
                            )
                        }

                        items.forEachIndexed { index, item ->
                            val isVisible = toolVisibility.isItemVisible(item)
                            val icon = iconForVisibilityItem(item)
                            ToolVisibilityToggleRow(
                                label = item.label,
                                icon = icon,
                                checked = isVisible,
                                testTag = "settings_visibility_${item.testKey}",
                                onChange = { checked ->
                                    when (item) {
                                        is ToolVisibilityItem.CanvasToolItem -> onSetToolVisible(item.tool, checked)
                                        is ToolVisibilityItem.QuickActionItem -> onSetQuickActionVisible(item.action, checked)
                                    }
                                    feedbackMessage = if (checked) {
                                        "${item.label} ditampilkan"
                                    } else {
                                        "${item.label} disembunyikan (shortcut tetap aktif)"
                                    }
                                }
                            )
                            if (index < items.lastIndex) {
                                HorizontalDivider(color = StudioDivider.copy(alpha = 0.35f))
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        tint = InkMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Menyembunyikan alat tidak menonaktifkan shortcut keyboard maupun fungsinya.",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = InkMuted
                    )
                }
            }

            HorizontalDivider(color = StudioDivider)

            // Section 2: Workspace & Backdrop
            Text("Ruang Kerja & Kanvas Default", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppWorkspaceColors.forEach { (argb, label) ->
                    val sel = appearance.workspaceColor == argb
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onUpdateAppearance { it.copy(workspaceColor = argb) } }
                            .padding(vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(if (sel) 2.dp else 1.dp, if (sel) AccentCoral else StudioDivider, CircleShape)
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = if (sel) InkPrimary else InkMuted
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CanvasBackdropMode.entries.forEach { mode ->
                    StudioPillButton(
                        text = mode.label,
                        selected = backdropMode == mode,
                        onClick = { onChangeBackdropMode(mode) },
                        tag = "settings_backdrop_${mode.name.lowercase()}"
                    )
                }
            }

            HorizontalDivider(color = StudioDivider)

            // Section 3: Default Ruler, Grid & Visual Aids
            Text("Penggaris & Panduan Default", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
            AppSettingToggle("Penggaris (Ruler)", appearance.showRuler, "settings_toggle_ruler") { v ->
                onUpdateAppearance { it.copy(showRuler = v) }
            }
            AppSettingToggle("Tampilkan Grid", appearance.showGrid, "settings_toggle_grid") { v ->
                onUpdateAppearance { it.copy(showGrid = v) }
            }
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
            AppSettingToggle("Snap ke Grid", appearance.snapToGrid, "settings_toggle_snap") { v ->
                onUpdateAppearance { it.copy(snapToGrid = v) }
            }
            AppSettingToggle("Guide Tengah", appearance.showCenterGuide, "settings_toggle_center_guide") { v ->
                onUpdateAppearance { it.copy(showCenterGuide = v) }
            }
            AppSettingToggle("Border Kanvas", appearance.showBorder, "settings_toggle_border") { v ->
                onUpdateAppearance { it.copy(showBorder = v) }
            }

            HorizontalDivider(color = StudioDivider)

            // Section 4: Guidance Reset
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioCardElevated)
                    .border(1.dp, StudioDivider, RoundedCornerShape(12.dp))
                    .clickable { onResetCoachMarks() }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("settings_reset_tips"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lightbulb,
                    contentDescription = null,
                    tint = AccentCoral,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("Tampilkan Ulang Tips Panduan", style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
                    Text("Reset petunjuk awal saat membuka editor", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                }
            }

            Text(
                text = "KromaType V2 Studio · Semua pengaturan tersimpan otomatis",
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted,
                modifier = Modifier.padding(top = 4.dp, bottom = 20.dp)
            )
        }
    }
}

private fun iconForVisibilityItem(item: ToolVisibilityItem): ImageVector = when (item) {
    is ToolVisibilityItem.CanvasToolItem -> iconForCanvasTool(item.tool)
    is ToolVisibilityItem.QuickActionItem -> when (item.action) {
        StudioQuickAction.COMIC_PANELS -> Icons.Rounded.AutoAwesomeMosaic
        StudioQuickAction.SPEECH_BUBBLES -> Icons.Rounded.ChatBubbleOutline
    }
}

@Composable
private fun ToolVisibilityToggleRow(
    label: String,
    icon: ImageVector,
    checked: Boolean,
    testTag: String,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onChange(!checked) }
            .padding(vertical = 2.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (checked) StudioCardElevated else StudioSheet),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (checked) AccentIvory else InkMuted.copy(alpha = 0.55f),
                modifier = Modifier.size(16.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = if (checked) InkPrimary else InkMuted
            )
            Text(
                text = if (checked) "Tampil" else "Tersembunyi",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = if (checked) AccentCoral.copy(alpha = 0.9f) else InkMuted.copy(alpha = 0.7f)
            )
        }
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
private fun AppSettingToggle(
    label: String,
    checked: Boolean,
    testTag: String,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onChange(!checked) }
            .padding(vertical = 2.dp)
            .testTag(testTag),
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
