package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.rounded.BackHand
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.export.ExportFormat
import com.example.engine.model.CanvasTool
import com.example.engine.model.ToolVisibilityConfig
import com.example.engine.model.ToolbarEntry
import com.example.engine.model.ToolbarSlot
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
import kotlin.math.roundToInt

/**
 * Live state snapshot passed to both Top and Bottom customizable toolbars so every
 * [ToolbarEntry] renders identically regardless of which bar it is moved to.
 */
data class ToolbarRenderState(
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val compareActive: Boolean = false,
    val selectionActive: Boolean = false,
    val handActive: Boolean = false,
    val shapeActive: Boolean = false,
    val rulerActive: Boolean = false,
    val openDocCount: Int = 1,
    val activeGroupId: String? = null,
    val groupProjectCount: Int = 0,
    val groupGalleryOpen: Boolean = false,
    val activeTool: CanvasTool = CanvasTool.PAN,
    val toolPopoverOpen: Boolean = false,
    val brushPickerOpen: Boolean = false,
    val colorPickerOpen: Boolean = false,
    val showSizeStrip: Boolean = false,
    val sizeRingInteractive: Boolean = false,
    val usesBrushSize: Boolean = false,
    val usesOpacityOnly: Boolean = false,
    val brushSizePx: Float = 6f,
    val brushOpacity: Float = 1f,
    val brushColor: Int = android.graphics.Color.BLACK,
    val layersActive: Boolean = false,
    val toolVisibility: ToolVisibilityConfig = ToolVisibilityConfig.DEFAULT
)

/**
 * Unified callback bundle for every built-in [ToolbarSlot] and pinned [CanvasTool].
 */
data class ToolbarCallbacks(
    val onUndo: () -> Unit = {},
    val onRedo: () -> Unit = {},
    val onToggleCompare: () -> Unit = {},
    val onToggleSelection: () -> Unit = {},
    val onToggleHand: () -> Unit = {},
    val onToggleShape: () -> Unit = {},
    val onOpenRuler: () -> Unit = {},
    val onOpenGroupGallery: () -> Unit = {},
    val onOpenOverflow: () -> Unit = {},
    val onToggleToolPopover: () -> Unit = {},
    val onTapActiveTool: () -> Unit = {},
    val onToggleSizeStrip: () -> Unit = {},
    val onToggleColorPicker: () -> Unit = {},
    val onOpenLayers: () -> Unit = {},
    val onExport: (ExportFormat) -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onBackToHome: () -> Unit = {},
    val onSelectTool: (CanvasTool) -> Unit = {}
)

fun iconForToolbarEntry(entry: ToolbarEntry): ImageVector = when (entry) {
    is ToolbarEntry.Tool -> iconForCanvasTool(entry.tool)
    is ToolbarEntry.Slot -> when (entry.slot) {
        ToolbarSlot.COMPARE -> Icons.Rounded.Compare
        ToolbarSlot.SELECTION -> Icons.Rounded.CropFree
        ToolbarSlot.HAND -> Icons.Rounded.BackHand
        ToolbarSlot.SHAPE -> Icons.Rounded.Category
        ToolbarSlot.RULER -> Icons.Rounded.Straighten
        ToolbarSlot.GROUP_GALLERY -> Icons.Rounded.PhotoLibrary
        ToolbarSlot.DOCUMENTS -> Icons.Rounded.MoreHoriz
        ToolbarSlot.TOOL_GRID -> Icons.Rounded.GridView
        ToolbarSlot.ACTIVE_TOOL -> Icons.Rounded.Category
        ToolbarSlot.SIZE_RING -> Icons.Rounded.Straighten
        ToolbarSlot.COLOR -> Icons.Rounded.Image
        ToolbarSlot.LAYERS -> Icons.Rounded.Layers
        ToolbarSlot.MENU -> Icons.AutoMirrored.Rounded.ArrowBack
    }
}

/**
 * Returns only the entries that should currently be rendered based on visibility rules.
 * `ToolbarSlot.GROUP_GALLERY` only shows on the live canvas toolbar when [hasActiveGroup] is true.
 */
fun visibleToolbarEntries(
    entries: List<ToolbarEntry>,
    visibility: ToolVisibilityConfig,
    hasActiveGroup: Boolean = true
): List<ToolbarEntry> = entries.filter { entry ->
    when (entry) {
        is ToolbarEntry.Slot -> when (entry.slot) {
            ToolbarSlot.SELECTION -> visibility.isAnyVisible(SelectionGroupTools)
            ToolbarSlot.HAND -> visibility.isAnyVisible(TransformGroupTools)
            ToolbarSlot.SHAPE -> visibility.isAnyVisible(ShapeOrFillGroupTools)
            ToolbarSlot.GROUP_GALLERY -> hasActiveGroup
            else -> true
        }
        is ToolbarEntry.Tool -> visibility.isVisible(entry.tool)
    }
}

/**
 * Shared dynamic toolbar row renderer used by both the Top Toolbar and Bottom Toolbar.
 * Automatically switches from equal-weight layout (<= 7 items) to smooth horizontal scrolling
 * (> 7 items) so every button always preserves a >= 48.dp touch target on phones.
 */
@Composable
fun DynamicToolbarRow(
    entries: List<ToolbarEntry>,
    state: ToolbarRenderState,
    callbacks: ToolbarCallbacks,
    isTopBar: Boolean,
    modifier: Modifier = Modifier
) {
    val hasActiveGroup = state.activeGroupId != null && state.groupProjectCount > 0
    val visibleEntries = visibleToolbarEntries(entries, state.toolVisibility, hasActiveGroup = hasActiveGroup)
    if (visibleEntries.isEmpty()) return

    val useScroll = !isTopBar && visibleEntries.size > 7
    val rowModifier = if (useScroll) {
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp)
    } else {
        modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
    }

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (useScroll) Arrangement.spacedBy(2.dp) else Arrangement.SpaceBetween
    ) {
        visibleEntries.forEach { entry ->
            val slotModifier = if (useScroll) {
                Modifier.width(48.dp)
            } else {
                Modifier.weight(1f)
            }
            ToolbarEntryCell(
                entry = entry,
                state = state,
                callbacks = callbacks,
                isTopBar = isTopBar,
                modifier = slotModifier
            )
        }
    }
}

/**
 * Edge-hugging floating tools placed directly flush against the Left or Right screen edge.
 * Renders **no toolbar bar, no panel, no border container, and no background strip** —
 * only individual tool icons sitting directly against the edge. Empty by default.
 */
@Composable
fun EdgeFloatingToolsColumn(
    entries: List<ToolbarEntry>,
    state: ToolbarRenderState,
    callbacks: ToolbarCallbacks,
    isLeftEdge: Boolean,
    modifier: Modifier = Modifier
) {
    val hasActiveGroup = state.activeGroupId != null && state.groupProjectCount > 0
    val visibleEntries = visibleToolbarEntries(entries, state.toolVisibility, hasActiveGroup = hasActiveGroup)
    if (visibleEntries.isEmpty()) return

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .testTag(if (isLeftEdge) "edge_tools_left" else "edge_tools_right"),
        horizontalAlignment = if (isLeftEdge) Alignment.Start else Alignment.End,
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        visibleEntries.forEach { entry ->
            ToolbarEntryCell(
                entry = entry,
                state = state,
                callbacks = callbacks,
                isTopBar = false,
                isEdgeFloating = true,
                isLeftEdge = isLeftEdge,
                modifier = Modifier.width(48.dp)
            )
        }
    }
}

@Composable
private fun ToolbarEntryCell(
    entry: ToolbarEntry,
    state: ToolbarRenderState,
    callbacks: ToolbarCallbacks,
    isTopBar: Boolean,
    isEdgeFloating: Boolean = false,
    isLeftEdge: Boolean = true,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }

    when (entry) {
        is ToolbarEntry.Tool -> {
            val selected = state.activeTool == entry.tool
            ToolbarIconButton(
                enabled = true,
                active = selected,
                isTopBar = isTopBar,
                isEdgeFloating = isEdgeFloating,
                isLeftEdge = isLeftEdge,
                contentDescription = entry.tool.label,
                testTag = "pinned_tool_${if (isEdgeFloating) (if (isLeftEdge) "left" else "right") else if (isTopBar) "top" else "bottom"}_${entry.tool.name.lowercase()}",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    callbacks.onSelectTool(entry.tool)
                },
                modifier = modifier
            ) { tint ->
                Icon(
                    imageVector = iconForCanvasTool(entry.tool),
                    contentDescription = null,
                    tint = if (selected) AccentCoral else tint,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        is ToolbarEntry.Slot -> when (entry.slot) {
            ToolbarSlot.COMPARE -> ToolbarIconButton(
                enabled = true,
                active = state.compareActive,
                isTopBar = isTopBar,
                isEdgeFloating = isEdgeFloating,
                isLeftEdge = isLeftEdge,
                contentDescription = stringResource(R.string.cd_compare_split),
                testTag = "compare_split_button",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    callbacks.onToggleCompare()
                },
                modifier = modifier
            ) { tint ->
                Icon(
                    imageVector = Icons.Rounded.Compare,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
            }

            ToolbarSlot.SELECTION -> ToolbarIconButton(
                enabled = true,
                active = state.selectionActive,
                isTopBar = isTopBar,
                isEdgeFloating = isEdgeFloating,
                isLeftEdge = isLeftEdge,
                contentDescription = "Alat seleksi",
                testTag = "header_selection_button",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    callbacks.onToggleSelection()
                },
                modifier = modifier
            ) { tint ->
                Icon(
                    imageVector = Icons.Rounded.CropFree,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
            }

            ToolbarSlot.HAND -> ToolbarIconButton(
                enabled = true,
                active = state.handActive,
                isTopBar = isTopBar,
                isEdgeFloating = isEdgeFloating,
                isLeftEdge = isLeftEdge,
                contentDescription = "Alat tangan (geser kanvas)",
                testTag = "header_hand_button",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    callbacks.onToggleHand()
                },
                modifier = modifier
            ) { tint ->
                Icon(
                    imageVector = Icons.Rounded.BackHand,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(17.dp)
                )
            }

            ToolbarSlot.SHAPE -> ToolbarIconButton(
                enabled = true,
                active = state.shapeActive,
                isTopBar = isTopBar,
                isEdgeFloating = isEdgeFloating,
                isLeftEdge = isLeftEdge,
                contentDescription = "Alat bentuk",
                testTag = "header_shape_button",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    callbacks.onToggleShape()
                },
                modifier = modifier
            ) { tint ->
                Icon(
                    imageVector = Icons.Rounded.Category,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
            }

            ToolbarSlot.RULER -> ToolbarIconButton(
                enabled = true,
                active = state.rulerActive,
                isTopBar = isTopBar,
                isEdgeFloating = isEdgeFloating,
                isLeftEdge = isLeftEdge,
                contentDescription = "Penggaris, grid & zoom",
                testTag = "header_ruler_button",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    callbacks.onOpenRuler()
                },
                modifier = modifier
            ) { tint ->
                Icon(
                    imageVector = Icons.Rounded.Straighten,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(19.dp)
                )
            }

            ToolbarSlot.GROUP_GALLERY -> ToolbarIconButton(
                enabled = true,
                active = state.groupGalleryOpen,
                isTopBar = isTopBar,
                isEdgeFloating = isEdgeFloating,
                isLeftEdge = isLeftEdge,
                badgeCount = if (state.groupProjectCount > 1) state.groupProjectCount else 0,
                contentDescription = "Galeri gambar grup",
                testTag = "header_group_gallery_button",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    callbacks.onOpenGroupGallery()
                },
                modifier = modifier
            ) { tint ->
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
            }

            ToolbarSlot.DOCUMENTS -> ToolbarIconButton(
                enabled = true,
                active = false,
                isTopBar = isTopBar,
                isEdgeFloating = isEdgeFloating,
                isLeftEdge = isLeftEdge,
                contentDescription = "Menu dokumen & ekspor",
                testTag = "header_overflow_button",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    callbacks.onOpenOverflow()
                },
                modifier = modifier
            ) { tint ->
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }

            ToolbarSlot.TOOL_GRID -> ToolbarIconButton(
                enabled = true,
                active = state.toolPopoverOpen,
                isTopBar = isTopBar,
                isEdgeFloating = isEdgeFloating,
                isLeftEdge = isLeftEdge,
                contentDescription = "Pilih alat",
                testTag = "bottom_tool_switcher",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    callbacks.onToggleToolPopover()
                },
                modifier = modifier
            ) { _ ->
                Icon(
                    imageVector = Icons.Rounded.GridView,
                    contentDescription = null,
                    tint = if (state.toolPopoverOpen) AccentCoral else AccentIvory,
                    modifier = Modifier.size(21.dp)
                )
            }

            ToolbarSlot.ACTIVE_TOOL -> ToolbarIconButton(
                enabled = true,
                active = state.brushPickerOpen,
                isTopBar = isTopBar,
                isEdgeFloating = isEdgeFloating,
                isLeftEdge = isLeftEdge,
                contentDescription = state.activeTool.label,
                testTag = "bottom_active_tool",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    callbacks.onTapActiveTool()
                },
                modifier = modifier
            ) { _ ->
                Icon(
                    imageVector = iconForCanvasTool(state.activeTool),
                    contentDescription = null,
                    tint = if (state.brushPickerOpen) AccentCoral else InkPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }

            ToolbarSlot.SIZE_RING -> Box(
                modifier = modifier
                    .height(48.dp)
                    .alpha(if (state.sizeRingInteractive) 1f else 0.32f)
                    .clickable(enabled = state.sizeRingInteractive) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        callbacks.onToggleSizeStrip()
                    }
                    .testTag("bottom_size_ring"),
                contentAlignment = if (isEdgeFloating) {
                    if (isLeftEdge) Alignment.CenterStart else Alignment.CenterEnd
                } else Alignment.Center
            ) {
                val ringShape = when {
                    isEdgeFloating && isLeftEdge -> RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp)
                    isEdgeFloating && !isLeftEdge -> RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp)
                    else -> CircleShape
                }
                Box(
                    modifier = Modifier
                        .size(width = if (isEdgeFloating) 32.dp else 36.dp, height = 36.dp)
                        .clip(ringShape)
                        .background(
                            when {
                                state.showSizeStrip && state.sizeRingInteractive -> StudioCardElevated
                                isEdgeFloating -> Color.Black.copy(alpha = 0.28f)
                                else -> StudioSheet
                            }
                        )
                        .border(
                            width = if (isEdgeFloating) 0.dp else 1.dp,
                            color = if (isEdgeFloating) Color.Transparent else if (state.showSizeStrip && state.sizeRingInteractive) AccentCoral else InkSecondary,
                            shape = ringShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = when {
                                state.usesBrushSize -> "${state.brushSizePx.roundToInt()}"
                                state.usesOpacityOnly -> "${(state.brushOpacity * 100f).roundToInt()}"
                                else -> "—"
                            },
                            style = NumericReadoutStyle.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 10.sp
                            ),
                            color = InkPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = when {
                                state.usesBrushSize -> "px"
                                state.usesOpacityOnly -> "%"
                                else -> "px"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 7.sp,
                                lineHeight = 7.sp
                            ),
                            color = InkMuted,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            ToolbarSlot.COLOR -> Box(
                modifier = modifier
                    .height(48.dp)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        callbacks.onToggleColorPicker()
                    }
                    .testTag("bottom_color_swatch"),
                contentAlignment = if (isEdgeFloating) {
                    if (isLeftEdge) Alignment.CenterStart else Alignment.CenterEnd
                } else Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(width = if (isEdgeFloating) 28.dp else 25.dp, height = if (isEdgeFloating) 32.dp else 25.dp)
                        .clip(
                            when {
                                isEdgeFloating && isLeftEdge -> RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp)
                                isEdgeFloating && !isLeftEdge -> RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp)
                                else -> RoundedCornerShape(5.dp)
                            }
                        )
                        .background(Color(state.brushColor))
                        .border(
                            width = if (state.colorPickerOpen) 1.5.dp else 1.dp,
                            color = if (state.colorPickerOpen) AccentCoral else AccentIvory,
                            shape = when {
                                isEdgeFloating && isLeftEdge -> RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp)
                                isEdgeFloating && !isLeftEdge -> RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp)
                                else -> RoundedCornerShape(5.dp)
                            }
                        )
                )
            }

            ToolbarSlot.LAYERS -> ToolbarIconButton(
                enabled = true,
                active = state.layersActive,
                isTopBar = isTopBar,
                isEdgeFloating = isEdgeFloating,
                isLeftEdge = isLeftEdge,
                contentDescription = "Lapisan",
                testTag = "tab_layers",
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    callbacks.onOpenLayers()
                },
                modifier = modifier
            ) { _ ->
                Icon(
                    imageVector = if (state.layersActive) Icons.Rounded.Layers else Icons.Outlined.Layers,
                    contentDescription = null,
                    tint = if (state.layersActive) AccentCoral else AccentIvory,
                    modifier = Modifier.size(22.dp)
                )
            }

            ToolbarSlot.MENU -> Box(
                modifier = modifier.height(48.dp),
                contentAlignment = Alignment.Center
            ) {
                ToolbarIconButton(
                    enabled = true,
                    active = menuOpen,
                    isTopBar = isTopBar,
                    isEdgeFloating = isEdgeFloating,
                    isLeftEdge = isLeftEdge,
                    contentDescription = "Simpan atau kembali",
                    testTag = "tab_back_menu",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        menuOpen = true
                    },
                    modifier = Modifier.fillMaxSize()
                ) { _ ->
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        tint = if (menuOpen) AccentIvory else InkSecondary,
                        modifier = Modifier.size(21.dp)
                    )
                }

                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    modifier = Modifier.background(StudioCardElevated)
                ) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp)) },
                        text = { Text("Save PNG", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { menuOpen = false; callbacks.onExport(ExportFormat.PNG) },
                        modifier = Modifier.testTag("menu_save_png")
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Photo, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp)) },
                        text = { Text("Save JPG", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { menuOpen = false; callbacks.onExport(ExportFormat.JPG) },
                        modifier = Modifier.testTag("menu_save_jpg")
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Layers, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp)) },
                        text = { Text("Save PSD", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { menuOpen = false; callbacks.onExport(ExportFormat.PSD) },
                        modifier = Modifier.testTag("menu_save_psd")
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp)) },
                        text = { Text("Save WebP", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { menuOpen = false; callbacks.onExport(ExportFormat.WEBP) },
                        modifier = Modifier.testTag("menu_save_webp")
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Photo, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp)) },
                        text = { Text("Save PDF", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { menuOpen = false; callbacks.onExport(ExportFormat.PDF) },
                        modifier = Modifier.testTag("menu_save_pdf")
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp)) },
                        text = { Text("Save GIF", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { menuOpen = false; callbacks.onExport(ExportFormat.GIF) },
                        modifier = Modifier.testTag("menu_save_gif")
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null, tint = AccentIvory, modifier = Modifier.size(18.dp)) },
                        text = { Text("Pengaturan", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { menuOpen = false; callbacks.onOpenSettings() },
                        modifier = Modifier.testTag("menu_settings")
                    )
                    HorizontalDivider(color = StudioDivider, thickness = 1.dp)
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Home, contentDescription = null, tint = AccentCoral, modifier = Modifier.size(18.dp)) },
                        text = { Text("Kembali ke Beranda", style = MaterialTheme.typography.bodyMedium, color = AccentCoral) },
                        onClick = { menuOpen = false; callbacks.onBackToHome() },
                        modifier = Modifier.testTag("menu_back_home")
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolbarIconButton(
    enabled: Boolean,
    active: Boolean,
    isTopBar: Boolean,
    isEdgeFloating: Boolean = false,
    isLeftEdge: Boolean = true,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeCount: Int = 0,
    content: @Composable (tint: Color) -> Unit
) {
    val tint = when {
        !enabled -> InkMuted.copy(alpha = 0.35f)
        active -> AccentCoral
        else -> AccentIvory
    }
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(if (isEdgeFloating) RoundedCornerShape(0.dp) else RoundedCornerShape(8.dp))
            .background(if (active && !isTopBar && !isEdgeFloating) StudioCardElevated else Color.Transparent)
            .semantics { this.contentDescription = contentDescription }
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
        contentAlignment = if (isEdgeFloating) {
            if (isLeftEdge) Alignment.CenterStart else Alignment.CenterEnd
        } else {
            Alignment.Center
        }
    ) {
        val innerShape = when {
            isEdgeFloating && isLeftEdge -> RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp)
            isEdgeFloating && !isLeftEdge -> RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp)
            isTopBar -> CircleShape
            else -> RoundedCornerShape(8.dp)
        }
        val innerBg = when {
            isEdgeFloating && active -> StudioCardElevated.copy(alpha = 0.88f)
            isEdgeFloating -> Color.Black.copy(alpha = 0.28f)
            isTopBar && active -> AccentCoral.copy(alpha = 0.28f)
            isTopBar -> Color.Black.copy(alpha = 0.30f)
            else -> Color.Transparent
        }
        val innerBorderColor = when {
            active && isTopBar -> AccentCoral.copy(alpha = 0.72f)
            else -> Color.Transparent
        }
        Box(
            modifier = Modifier
                .size(
                    width = if (isEdgeFloating) 32.dp else if (isTopBar) 36.dp else 36.dp,
                    height = if (isEdgeFloating) 36.dp else if (isTopBar) 36.dp else 36.dp
                )
                .clip(innerShape)
                .background(innerBg)
                .border(
                    width = if (active && isTopBar) 1.dp else 0.dp,
                    color = innerBorderColor,
                    shape = innerShape
                ),
            contentAlignment = Alignment.Center
        ) {
            content(tint)
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 4.dp, y = (-3).dp)
                        .size(15.dp)
                        .clip(CircleShape)
                        .background(AccentCoral)
                        .border(1.dp, StudioBackdrop, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (badgeCount > 9) "9+" else badgeCount.toString(),
                        style = NumericReadoutStyle.copy(
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = StudioBackdrop,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
