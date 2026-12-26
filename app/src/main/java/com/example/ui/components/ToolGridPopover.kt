package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Adjust
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixNormal
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.BackHand
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ControlCamera
import androidx.compose.material.icons.rounded.ControlPointDuplicate
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.CropRotate
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.FormatPaint
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.InvertColors
import androidx.compose.material.icons.rounded.Polyline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.ZoomIn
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.ActiveInspector
import com.example.engine.model.CanvasTool
import com.example.engine.model.StudioQuickAction
import com.example.engine.model.ToolVisibilityConfig
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentCoralSoft
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet

private data class PopoverToolEntry(
    val primaryTool: CanvasTool,
    val label: String,
    val icon: ImageVector,
    val groupTools: List<CanvasTool> = listOf(primaryTool)
)

/**
 * Symmetrical 3×3 studio tool grid (9 tools; Pipet removed from menu and triggered via
 * long-pressing the Brush tool directly on the canvas).
 */
private val PopoverToolGridRows: List<List<PopoverToolEntry>> = listOf(
    listOf(
        PopoverToolEntry(
            primaryTool = CanvasTool.BRUSH,
            label = "Kuas",
            icon = Icons.Rounded.Draw,
            groupTools = listOf(CanvasTool.BRUSH, CanvasTool.ERASER, CanvasTool.SMUDGE)
        ),
        PopoverToolEntry(
            primaryTool = CanvasTool.REMOVE,
            label = "Retouch",
            icon = Icons.Rounded.AutoFixNormal,
            groupTools = listOf(
                CanvasTool.REMOVE,
                CanvasTool.CLONE,
                CanvasTool.DODGE,
                CanvasTool.BURN,
                CanvasTool.SPONGE
            )
        ),
        PopoverToolEntry(
            primaryTool = CanvasTool.RECT_SELECT,
            label = "Seleksi",
            icon = Icons.Rounded.CropFree,
            groupTools = listOf(
                CanvasTool.RECT_SELECT,
                CanvasTool.ELLIPSE_SELECT,
                CanvasTool.LASSO,
                CanvasTool.MAGIC_SELECT
            )
        )
    ),
    listOf(
        PopoverToolEntry(
            primaryTool = CanvasTool.SHAPE,
            label = "Bentuk",
            icon = Icons.Rounded.Category,
            groupTools = listOf(CanvasTool.SHAPE, CanvasTool.FILL, CanvasTool.LASSO_FILL, CanvasTool.VECTOR)
        ),
        PopoverToolEntry(
            primaryTool = CanvasTool.TEXT,
            label = "Teks",
            icon = Icons.Rounded.Title
        ),
        PopoverToolEntry(
            primaryTool = CanvasTool.CROP,
            label = "Potong",
            icon = Icons.Rounded.CropRotate
        )
    ),
    listOf(
        PopoverToolEntry(
            primaryTool = CanvasTool.PAN,
            label = "Kanvas",
            icon = Icons.Rounded.ControlCamera,
            groupTools = listOf(CanvasTool.PAN, CanvasTool.HAND, CanvasTool.ZOOM)
        ),
        PopoverToolEntry(
            primaryTool = CanvasTool.FX_FILTER,
            label = "Filter FX",
            icon = Icons.Rounded.Tune
        ),
        PopoverToolEntry(
            primaryTool = CanvasTool.ACTIONS,
            label = "Actions",
            icon = Icons.Rounded.Bolt
        )
    )
)

/** Shared tool group sets so UI visibility checks stay consistent across all surfaces. */
val PaintGroupTools: List<CanvasTool> = listOf(CanvasTool.BRUSH, CanvasTool.ERASER, CanvasTool.SMUDGE)
val RetouchGroupTools: List<CanvasTool> = listOf(
    CanvasTool.REMOVE, CanvasTool.CLONE, CanvasTool.DODGE, CanvasTool.BURN, CanvasTool.SPONGE
)
val SelectionGroupTools: List<CanvasTool> = listOf(
    CanvasTool.RECT_SELECT, CanvasTool.ELLIPSE_SELECT, CanvasTool.LASSO, CanvasTool.MAGIC_SELECT
)
val ShapeOrFillGroupTools: List<CanvasTool> = listOf(
    CanvasTool.SHAPE, CanvasTool.FILL, CanvasTool.LASSO_FILL, CanvasTool.VECTOR
)
val TransformGroupTools: List<CanvasTool> = listOf(CanvasTool.PAN, CanvasTool.HAND, CanvasTool.ZOOM)

/** Returns the default group anchor tool for any grouped [CanvasTool], or null for standalone tools. */
fun groupAnchorFor(tool: CanvasTool): CanvasTool? = when (tool) {
    in PaintGroupTools -> CanvasTool.BRUSH
    in RetouchGroupTools -> CanvasTool.REMOVE
    in SelectionGroupTools -> CanvasTool.RECT_SELECT
    in ShapeOrFillGroupTools -> CanvasTool.SHAPE
    in TransformGroupTools -> CanvasTool.PAN
    else -> null
}

/** Helper predicates shared between ToolGridPopover, StudioMicroHeader and BottomToolBar. */
fun isPaintGroupTool(tool: CanvasTool): Boolean = tool in PaintGroupTools

fun isRetouchGroupTool(tool: CanvasTool): Boolean = tool in RetouchGroupTools

fun isSelectionGroupTool(tool: CanvasTool): Boolean = tool in SelectionGroupTools

fun isShapeOrFillGroupTool(tool: CanvasTool): Boolean = tool in ShapeOrFillGroupTools

fun isTransformGroupTool(tool: CanvasTool): Boolean = tool in TransformGroupTools

/**
 * Unified modern icon helper shared between ToolGridPopover and BottomToolBar quick-badge.
 */
fun iconForCanvasTool(tool: CanvasTool): ImageVector = when (tool) {
    CanvasTool.PAN -> Icons.Rounded.ControlCamera
    CanvasTool.HAND -> Icons.Rounded.BackHand
    CanvasTool.ZOOM -> Icons.Rounded.ZoomIn
    CanvasTool.RECT_SELECT -> Icons.Rounded.CropFree
    CanvasTool.ELLIPSE_SELECT -> Icons.Rounded.Adjust
    CanvasTool.MAGIC_SELECT -> Icons.Rounded.AutoAwesome
    CanvasTool.LASSO -> Icons.Rounded.Gesture
    CanvasTool.FX_FILTER -> Icons.Rounded.Tune
    CanvasTool.BRUSH -> Icons.Rounded.Draw
    CanvasTool.ERASER -> Icons.Rounded.AutoFixOff
    CanvasTool.REMOVE -> Icons.Rounded.AutoFixNormal
    CanvasTool.CLONE -> Icons.Rounded.ControlPointDuplicate
    CanvasTool.DODGE -> Icons.Rounded.WbSunny
    CanvasTool.BURN -> Icons.Rounded.DarkMode
    CanvasTool.SPONGE -> Icons.Rounded.InvertColors
    CanvasTool.SMUDGE -> Icons.Rounded.WaterDrop
    CanvasTool.FILL -> Icons.Rounded.FormatColorFill
    CanvasTool.LASSO_FILL -> Icons.Rounded.FormatPaint
    CanvasTool.SHAPE -> Icons.Rounded.Category
    CanvasTool.VECTOR -> Icons.Rounded.Polyline
    CanvasTool.TEXT -> Icons.Rounded.Title
    CanvasTool.LOUPE -> Icons.Rounded.Colorize
    CanvasTool.CROP -> Icons.Rounded.CropRotate
    CanvasTool.ACTIONS -> Icons.Rounded.Bolt
}

/**
 * Redesigned symmetrical 3×3 studio Tools popover anchored above BottomToolBar.
 * - Grouped tool tiles include a tactile **expand-right button** at the bottom that opens
 *   a right-side flyout panel listing all sub-tools inside that group.
 * - Choosing any sub-tool selects it AND replaces the group's main displayed tool icon & label.
 * - Pipet removed from the menu and accessible anywhere by long-pressing the Brush on canvas.
 */
@Composable
fun ToolGridPopover(
    activeTool: CanvasTool,
    activeInspector: ActiveInspector,
    onSelectTool: (CanvasTool) -> Unit,
    toolVisibility: ToolVisibilityConfig = ToolVisibilityConfig.DEFAULT,
    groupPrimaryTools: Map<CanvasTool, CanvasTool> = emptyMap(),
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var expandedGroupAnchor by remember { mutableStateOf<CanvasTool?>(null) }

    val baseEntries = PopoverToolGridRows.flatten()
    val registeredTools = baseEntries.flatMap { it.groupTools }.toSet() + CanvasTool.LOUPE
    // Auto-include any future CanvasTool added outside PopoverToolGridRows
    val dynamicExtraEntries = CanvasTool.entries
        .filter { it !in registeredTools }
        .map { extra ->
            PopoverToolEntry(
                primaryTool = extra,
                label = extra.label,
                icon = iconForCanvasTool(extra),
                groupTools = listOf(extra)
            )
        }
    val allEntries = baseEntries + dynamicExtraEntries
    val visibleEntries = allEntries.filter { entry ->
        val hasVisibleTool = toolVisibility.isAnyVisible(entry.groupTools)
        val hasVisibleComicAction = entry.primaryTool == CanvasTool.SHAPE && (
            toolVisibility.isActionVisible(StudioQuickAction.COMIC_PANELS) ||
                toolVisibility.isActionVisible(StudioQuickAction.SPEECH_BUBBLES)
            )
        hasVisibleTool || hasVisibleComicAction
    }
    val visibleRows = visibleEntries.chunked(3)
    val activeEntry = allEntries.firstOrNull { isEntrySelected(it, activeTool, activeInspector) }
    val expandedEntry = expandedGroupAnchor?.let { anchor ->
        visibleEntries.firstOrNull { entry ->
            entry.primaryTool == anchor && entry.groupTools.count { toolVisibility.isVisible(it) } > 1
        }
    }

    Row(
        modifier = modifier.testTag("tool_grid_popover"),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Main 3x3 Tools Grid Card
        Column(
            modifier = Modifier.width(if (expandedEntry != null) 256.dp else 292.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(StudioSheet.copy(alpha = 0.98f))
                    .border(1.dp, StudioDivider, RoundedCornerShape(20.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (visibleRows.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(StudioCard)
                            .border(1.dp, StudioDivider, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 18.dp)
                            .testTag("popover_empty_state"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Semua alat disembunyikan",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = InkPrimary,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Aktifkan kembali alat melalui Pengaturan.",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted,
                            textAlign = TextAlign.Center
                        )
                        StudioPillButton(
                            text = "Atur Visibilitas",
                            selected = true,
                            onClick = onOpenSettings,
                            tag = "popover_empty_open_settings"
                        )
                    }
                } else {
                    // Dynamic symmetrical 3-column grid (reflows seamlessly when tools are hidden)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        visibleRows.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                row.forEach { entry ->
                                    val visibleSubTools = entry.groupTools.filter { toolVisibility.isVisible(it) }
                                    val hasSubMenu = visibleSubTools.size > 1
                                    val remembered = groupPrimaryTools[entry.primaryTool]
                                    val effectiveTool = when {
                                        remembered != null && remembered in visibleSubTools -> remembered
                                        activeTool in visibleSubTools -> activeTool
                                        else -> visibleSubTools.firstOrNull() ?: entry.primaryTool
                                    }
                                    val useSubFace = hasSubMenu && remembered != null
                                    val displayIcon = if (useSubFace) iconForCanvasTool(effectiveTool) else entry.icon
                                    val displayLabel = if (useSubFace) effectiveTool.label else entry.label
                                    val isExpanded = expandedEntry?.primaryTool == entry.primaryTool

                                    StudioToolTile(
                                        entry = entry,
                                        displayIcon = displayIcon,
                                        displayLabel = displayLabel,
                                        selected = isEntrySelected(entry, activeTool, activeInspector),
                                        hasSubMenu = hasSubMenu,
                                        expanded = isExpanded,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            expandedGroupAnchor = null
                                            onSelectTool(effectiveTool)
                                        },
                                        onToggleExpand = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            expandedGroupAnchor = if (isExpanded) null else entry.primaryTool
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(3 - row.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

            }

            // Crisp downward pointer triangle aimed directly at the Tool Switcher button
            Canvas(
                modifier = Modifier
                    .padding(start = 24.dp)
                    .size(width = 16.dp, height = 8.dp)
            ) {
                val triangle = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width * 0.5f, size.height)
                    close()
                }
                drawPath(path = triangle, color = StudioSheet.copy(alpha = 0.98f))
                val outline = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width * 0.5f, size.height)
                    lineTo(size.width, 0f)
                }
                drawPath(path = outline, color = StudioDivider, style = Stroke(width = 1.dp.toPx()))
            }
        }

        // Right-expanding sub-tools flyout panel when a grouped tool's ▸ button is tapped
        AnimatedVisibility(
            visible = expandedEntry != null,
            enter = fadeIn() + expandHorizontally(expandFrom = Alignment.Start),
            exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.Start)
        ) {
            val targetEntry = expandedEntry
            if (targetEntry != null) {
                val subTools = targetEntry.groupTools.filter { toolVisibility.isVisible(it) }
                val currentPrimary = groupPrimaryTools[targetEntry.primaryTool]
                    ?.takeIf { it in subTools }
                    ?: subTools.firstOrNull()
                    ?: targetEntry.primaryTool
                Column(
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .width(86.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(StudioSheet.copy(alpha = 0.98f))
                        .border(1.dp, AccentCoral.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                        .padding(horizontal = 6.dp, vertical = 10.dp)
                        .testTag("tool_group_flyout_${targetEntry.primaryTool.name.lowercase()}"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = targetEntry.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = AccentCoral,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp)
                    )
                    HorizontalDivider(color = StudioDivider.copy(alpha = 0.7f))
                    subTools.forEach { subTool ->
                        val isSubActive = (subTool == activeTool && activeInspector == ActiveInspector.NONE) ||
                            subTool == currentPrimary
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(11.dp))
                                .background(
                                    if (isSubActive) AccentCoralSoft else StudioCard.copy(alpha = 0.75f)
                                )
                                .border(
                                    width = if (isSubActive) 1.dp else 0.75.dp,
                                    color = if (isSubActive) AccentCoral.copy(alpha = 0.7f) else StudioDivider.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(11.dp)
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    expandedGroupAnchor = null
                                    onSelectTool(subTool)
                                }
                                .padding(horizontal = 4.dp, vertical = 7.dp)
                                .testTag("flyout_tool_${subTool.name.lowercase()}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = iconForCanvasTool(subTool),
                                contentDescription = subTool.label,
                                tint = if (isSubActive) AccentCoral else AccentIvory,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = subTool.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = if (isSubActive) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (isSubActive) InkPrimary else InkSecondary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun isEntrySelected(
    entry: PopoverToolEntry,
    activeTool: CanvasTool,
    activeInspector: ActiveInspector
): Boolean = when (entry.primaryTool) {
    CanvasTool.FX_FILTER -> activeInspector == ActiveInspector.ADJUST ||
        activeInspector == ActiveInspector.FILTER ||
        activeInspector == ActiveInspector.STYLE
    CanvasTool.ACTIONS -> activeInspector == ActiveInspector.ACTION
    else -> activeInspector == ActiveInspector.NONE && activeTool in entry.groupTools
}

@Composable
private fun StudioToolTile(
    entry: PopoverToolEntry,
    displayIcon: ImageVector,
    displayLabel: String,
    selected: Boolean,
    hasSubMenu: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(78.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                when {
                    expanded -> StudioCardElevated
                    selected -> StudioCardElevated
                    else -> StudioCard.copy(alpha = 0.78f)
                }
            )
            .border(
                width = if (selected || expanded) 1.5.dp else 1.dp,
                color = when {
                    expanded -> AccentCoral
                    selected -> AccentCoral
                    else -> StudioDivider.copy(alpha = 0.6f)
                },
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .testTag("popover_tool_${entry.primaryTool.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) AccentCoralSoft else StudioBackdrop.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = displayIcon,
                    contentDescription = displayLabel,
                    tint = if (selected) AccentCoral else AccentIvory,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = displayLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) InkPrimary else InkSecondary,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (hasSubMenu) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(30.dp)
                    .clickable(onClick = onToggleExpand)
                    .testTag("popover_expand_${entry.primaryTool.name.lowercase()}"),
                contentAlignment = Alignment.BottomEnd
            ) {
                Canvas(
                    modifier = Modifier
                        .padding(end = 5.dp, bottom = 5.dp)
                        .size(8.dp)
                ) {
                    val cornerTriangle = Path().apply {
                        moveTo(size.width, 0f)
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    }
                    drawPath(
                        path = cornerTriangle,
                        color = if (expanded) AccentCoral else InkSecondary.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}
