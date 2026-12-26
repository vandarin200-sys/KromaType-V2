package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddBox
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.export.ExportFormat
import com.example.engine.model.BlendMode
import com.example.engine.model.CanvasBackdropMode
import com.example.engine.model.CanvasTool
import com.example.engine.model.LayerEffectChild
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.model.LayerStyleSpec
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

/**
 * 3-column ibisPaint-inspired "Lapisan" panel adapted to KromaType V2's darkroom/atelier aesthetic.
 * Zero ad banners, zero neon glow, PSD/ASL/ATN compatible.
 *
 * Column proportions:
 * - Left Quick Rail   : 86.dp  (mini vertical canvas preview + quick add/flip/camera block)
 * - Center Layer Stack: weight(1f) ("Lapisan Seleksi" row + numbered layers + 4 backdrop swatches)
 * - Right Action Strip: 44.dp  (mask, color fill, move, flip H/V, export, trash, FX, more)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayersAtelierPanel(
    state: KromaUiState,
    onSelectLayer: (String) -> Unit,
    onSelectSelectionLayer: (Boolean) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onOpacityChange: (String, Float, Boolean) -> Unit,
    onFillChange: (String, Float, Boolean) -> Unit,
    onBlendModeChange: (String, BlendMode) -> Unit,
    onToggleMask: (String) -> Unit,
    onToggleClip: (String) -> Unit,
    onToggleAlphaLock: (String) -> Unit,
    onMoveOrder: (String, Int) -> Unit,
    onFlipHorizontal: () -> Unit,
    onFlipVertical: () -> Unit,
    onMergeDown: () -> Unit,
    onAddBlank: () -> Unit,
    onAddDuplicate: () -> Unit,
    onAddAdjustment: () -> Unit,
    onAddColorFill: () -> Unit,
    onAddPhoto: () -> Unit,
    onDeleteSelected: () -> Unit,
    onSelectTool: (CanvasTool) -> Unit,
    onSelectBackdrop: (CanvasBackdropMode) -> Unit,
    onStyleChange: (Boolean, (LayerStyleSpec) -> LayerStyleSpec) -> Unit,
    onImportAsl: () -> Unit,
    onExport: (ExportFormat) -> Unit,
    onRenameLayer: (String, String) -> Unit = { _, _ -> },
    onToggleLock: (String) -> Unit = {},
    onGroupSelected: () -> Unit = {},
    onUngroup: (String) -> Unit = {},
    onToggleGroupExpanded: (String) -> Unit = {},
    onToggleMultiSelect: (String) -> Unit = {},
    onMergeVisible: () -> Unit = {},
    onFlattenImage: () -> Unit = {},
    onCopyLayer: (String) -> Unit = {},
    onPasteLayer: () -> Unit = {},
    onClearLayer: (String) -> Unit = {},
    onEditTextLayer: (String) -> Unit = {},
    onSearchChange: (String) -> Unit = {},
    onOpenTransform: () -> Unit = {},
    onSelectAll: () -> Unit = {},
    onDeselect: () -> Unit = {},
    onInvertSelection: () -> Unit = {},
    onToggleStylesExpanded: (String) -> Unit = {},
    onToggleEffectsVisible: (String) -> Unit = {},
    onToggleLayerEffect: (String, String) -> Unit = { _, _ -> },
    onClearLayerStyle: (String) -> Unit = {},
    onOpenStylesForLayer: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val doc = state.document
    if (doc == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(color = AccentIvory, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                Text("Memuat lapisan...", style = MaterialTheme.typography.bodySmall, color = InkSecondary)
            }
        }
        return
    }

    val layerMap = remember(doc.layers) { doc.layers.associateBy { it.id } }
    val searchQuery = state.layerSearchQuery.trim()
    val visibleStackTopDown = remember(doc.layers, searchQuery) {
        val reversed = doc.layers.asReversed()
        if (searchQuery.isNotEmpty()) {
            reversed.filter { it.name.contains(searchQuery, ignoreCase = true) || it.kind.shortLabel.contains(searchQuery, ignoreCase = true) }
        } else {
            reversed.filter { layer ->
                var parentId = layer.parentId
                var hiddenByCollapsedGroup = false
                var guard = 0
                while (parentId != null && guard++ < 8) {
                    val parent = layerMap[parentId] ?: break
                    if (!parent.expanded) {
                        hiddenByCollapsedGroup = true
                        break
                    }
                    parentId = parent.parentId
                }
                !hiddenByCollapsedGroup
            }
        }
    }
    val selected = doc.layers.firstOrNull { it.id == state.selectedLayerId } ?: doc.layers.lastOrNull()
    var blendMenuOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var fxSheetOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var multiSelectMode by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<LayerNode?>(null) }
    var renameText by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .background(StudioSheet)
    ) {
        // 1. Compact Header "Lapisan" with Search & Multi-Select toggles
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Lapisan",
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                color = InkPrimary,
                modifier = Modifier.padding(start = 4.dp)
            )
            if (state.selectedLayerIds.isNotEmpty()) {
                Text(
                    text = "· ${state.selectedLayerIds.size} dipilih",
                    style = NumericReadoutStyle.copy(fontSize = 10.sp),
                    color = AccentCoral
                )
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (multiSelectMode) StudioCardElevated else Color.Transparent)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        multiSelectMode = !multiSelectMode
                    }
                    .testTag("layer_multiselect_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (multiSelectMode) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = "Pilih banyak layer",
                    tint = if (multiSelectMode) AccentCoral else InkSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (searchOpen || searchQuery.isNotEmpty()) StudioCardElevated else Color.Transparent)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        searchOpen = !searchOpen
                        if (!searchOpen && state.layerSearchQuery.isNotEmpty()) onSearchChange("")
                    }
                    .testTag("layer_search_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = "Cari layer",
                    tint = if (searchOpen || searchQuery.isNotEmpty()) AccentIvory else InkSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = "${doc.layers.size}",
                style = NumericReadoutStyle.copy(fontSize = 11.sp),
                color = InkMuted,
                modifier = Modifier.padding(end = 4.dp)
            )
        }

        if (searchOpen || searchQuery.isNotEmpty()) {
            OutlinedTextField(
                value = state.layerSearchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Cari nama atau tipe layer…", style = MaterialTheme.typography.bodySmall, color = InkMuted) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = InkMuted, modifier = Modifier.size(16.dp)) },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clickable { onSearchChange("") },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Bersihkan pencarian", tint = InkSecondary, modifier = Modifier.size(14.dp))
                        }
                    }
                } else null,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = InkPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("layer_search_input")
            )
        }

        // 2. Main 3-Column Body
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // --- LEFT COLUMN (86dp): Quick Preview + Creation / Import Rail ---
            Column(
                modifier = Modifier
                    .width(86.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioBackdrop),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Vertical live canvas mini-preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(StudioCard),
                    contentAlignment = Alignment.Center
                ) {
                    val preview = state.renderedPreview
                    if (preview != null && !preview.isRecycled) {
                        Image(
                            bitmap = preview.asImageBitmap(),
                            contentDescription = "Preview dokumen",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize(0.75f)
                                .background(Color.White.copy(alpha = 0.08f))
                        )
                    }
                }

                HorizontalDivider(color = StudioDivider, thickness = 0.75.dp)

                // Compact 2×2 + Camera action block
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RailIconButton(
                        icon = Icons.Rounded.Add,
                        cd = "Tambah layer",
                        onClick = onAddBlank,
                        tag = "atelier_add_layer",
                        modifier = Modifier.weight(1f)
                    )
                    RailIconButton(
                        icon = Icons.Rounded.SwapHoriz,
                        cd = "Flip horizontal",
                        onClick = onFlipHorizontal,
                        tag = "atelier_flip_h",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RailIconButton(
                        icon = Icons.Rounded.LibraryAdd,
                        cd = "Duplikat layer",
                        onClick = onAddDuplicate,
                        tag = "atelier_dup_layer",
                        modifier = Modifier.weight(1f)
                    )
                    RailIconButton(
                        icon = Icons.Rounded.SwapVert,
                        cd = "Flip vertikal",
                        onClick = onFlipVertical,
                        tag = "atelier_flip_v",
                        modifier = Modifier.weight(1f)
                    )
                }
                RailIconButton(
                    icon = Icons.Rounded.CameraAlt,
                    cd = "Import foto",
                    onClick = onAddPhoto,
                    tag = "atelier_import_camera",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                )
            }

            // --- CENTER COLUMN (weight 1f): Lapisan Seleksi + Layer List + 4 Swatches ---
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioBackdrop)
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    // Special "Lapisan Seleksi" row pinned at top of stack
                    item(key = "selection_layer_row") {
                        SelectionLayerRow(
                            selected = state.selectionLayerSelected,
                            hasActiveSelection = state.removeMaskPoints.isNotEmpty() || state.selectionState != null,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectSelectionLayer(!state.selectionLayerSelected)
                            }
                        )
                    }

                    // Hierarchical Layer Stack (bottom layer = 1, top layer = N)
                    itemsIndexed(visibleStackTopDown, key = { _, layer -> layer.id }) { _, layer ->
                        val docIdx = doc.layers.indexOfFirst { it.id == layer.id }
                        val layerNumber = if (docIdx >= 0) docIdx + 1 else 0
                        val isSelected = !state.selectionLayerSelected && layer.id == selected?.id
                        val isMultiSelected = layer.id in state.selectedLayerIds
                        var depth = 0
                        var pId = layer.parentId
                        while (pId != null && depth < 3) {
                            depth++
                            pId = layerMap[pId]?.parentId
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            AtelierLayerRow(
                                number = layerNumber,
                                layer = layer,
                                depth = depth,
                                selected = isSelected,
                                multiSelectMode = multiSelectMode,
                                multiSelected = isMultiSelected,
                                onSelect = {
                                    onSelectSelectionLayer(false)
                                    if (multiSelectMode) onToggleMultiSelect(layer.id) else onSelectLayer(layer.id)
                                },
                                onToggleMultiSelect = { onToggleMultiSelect(layer.id) },
                                onToggleGroupExpanded = { onToggleGroupExpanded(layer.id) },
                                onToggleVisibility = { onToggleVisibility(layer.id) },
                                onToggleStylesExpanded = { onToggleStylesExpanded(layer.id) },
                                onDragStep = { delta -> onMoveOrder(layer.id, delta) }
                            )
                            if (layer.style.hasAnyActive() && layer.stylesExpanded) {
                                LayerStyleChildrenBlock(
                                    layer = layer,
                                    depth = depth,
                                    onOpenStyles = { onOpenStylesForLayer(layer.id) },
                                    onToggleAllEffects = { onToggleEffectsVisible(layer.id) },
                                    onToggleSingleEffect = { key -> onToggleLayerEffect(layer.id, key) },
                                    onClearStyle = { onClearLayerStyle(layer.id) }
                                )
                            }
                        }
                    }
                }

                // Sub-bar: 4 Quick Backdrop Swatches (Putih / Cek Terang / Cek Gelap / Transparan)
                HorizontalDivider(color = StudioDivider, thickness = 0.75.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)
                ) {
                    CanvasBackdropMode.entries.forEach { mode ->
                        BackdropSwatchButton(
                            mode = mode,
                            selected = state.canvasBackdropMode == mode,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectBackdrop(mode)
                            }
                        )
                    }
                }
            }

            // --- RIGHT COLUMN (44dp): Vertical Action Strip ---
            Column(
                modifier = Modifier
                    .width(44.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioBackdrop)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                StripActionIcon(
                    icon = Icons.Rounded.GridOn,
                    cd = "Masking",
                    tint = if (selected?.mask?.enabled == true) AccentIvory else InkSecondary,
                    onClick = { selected?.let { onToggleMask(it.id) } },
                    tag = "strip_mask"
                )
                StripActionIcon(
                    icon = Icons.Rounded.Contrast,
                    cd = "Color Fill",
                    tint = InkSecondary,
                    onClick = onAddColorFill,
                    tag = "strip_color_fill"
                )
                StripActionIcon(
                    icon = Icons.Rounded.OpenWith,
                    cd = "Transformasi numerik",
                    tint = if (state.showTransformDialog || state.activeTool == CanvasTool.PAN) AccentIvory else InkSecondary,
                    onClick = onOpenTransform,
                    tag = "strip_transform"
                )
                StripActionIcon(
                    icon = if (selected?.locked == true) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    cd = if (selected?.locked == true) "Buka kunci layer" else "Kunci layer",
                    tint = if (selected?.locked == true) AccentCoral else InkSecondary,
                    onClick = { selected?.let { onToggleLock(it.id) } },
                    tag = "strip_lock"
                )
                StripActionIcon(
                    icon = Icons.Rounded.CreateNewFolder,
                    cd = "Grup layer terpilih",
                    tint = if (state.selectedLayerIds.size >= 2) AccentIvory else InkSecondary,
                    onClick = onGroupSelected,
                    tag = "strip_group"
                )
                StripActionIcon(
                    icon = Icons.Rounded.Download,
                    cd = "Simpan layer",
                    tint = InkSecondary,
                    onClick = { onExport(ExportFormat.PNG) },
                    tag = "strip_export"
                )
                StripActionIcon(
                    icon = Icons.Rounded.DeleteOutline,
                    cd = "Hapus layer",
                    tint = AccentCoral,
                    onClick = onDeleteSelected,
                    tag = "strip_delete"
                )

                // FX Button (Layer Styles / ASL sheet)
                val hasFx = selected?.style?.hasAnyActive() == true
                Box(
                    modifier = Modifier
                        .size(width = 40.dp, height = 34.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (hasFx) StudioCardElevated else Color.Transparent)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            fxSheetOpen = true
                        }
                        .testTag("strip_fx_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "FX",
                        style = NumericReadoutStyle.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.4.sp
                        ),
                        color = if (hasFx) AccentCoral else InkPrimary
                    )
                }

                Box {
                    StripActionIcon(
                        icon = Icons.Rounded.MoreVert,
                        cd = "Menu lanjutan",
                        tint = InkSecondary,
                        onClick = { moreMenuOpen = true },
                        tag = "strip_more_menu"
                    )
                    DropdownMenu(
                        expanded = moreMenuOpen,
                        onDismissRequest = { moreMenuOpen = false },
                        modifier = Modifier
                            .background(StudioCardElevated)
                            .height(340.dp)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Ganti Nama", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                            onClick = {
                                moreMenuOpen = false
                                selected?.let {
                                    renameTarget = it
                                    renameText = it.name
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (selected?.locked == true) "Buka Kunci Layer" else "Kunci Layer",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = InkPrimary
                                )
                            },
                            onClick = { moreMenuOpen = false; selected?.let { onToggleLock(it.id) } }
                        )
                        DropdownMenuItem(
                            text = { Text("Transform Numerik", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                            onClick = { moreMenuOpen = false; onOpenTransform() }
                        )
                        if (selected?.kind == LayerKind.TYPE_LAYER && selected.textState != null) {
                            DropdownMenuItem(
                                text = { Text("Edit Teks", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                                onClick = { moreMenuOpen = false; onEditTextLayer(selected.id) }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Duplikat Layer", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                            onClick = { moreMenuOpen = false; onAddDuplicate() }
                        )
                        DropdownMenuItem(
                            text = { Text("Salin Layer (Copy)", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                            onClick = { moreMenuOpen = false; selected?.let { onCopyLayer(it.id) } }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Tempel Layer (Paste)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (state.layerClipboard != null) InkPrimary else InkMuted
                                )
                            },
                            enabled = state.layerClipboard != null,
                            onClick = { moreMenuOpen = false; onPasteLayer() }
                        )
                        DropdownMenuItem(
                            text = { Text("Bersihkan Layer (Clear)", style = MaterialTheme.typography.bodyMedium, color = AccentCoral) },
                            onClick = { moreMenuOpen = false; selected?.let { onClearLayer(it.id) } }
                        )
                        HorizontalDivider(color = StudioDivider)
                        DropdownMenuItem(
                            text = { Text("Grup Layer Terpilih", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                            onClick = { moreMenuOpen = false; onGroupSelected() }
                        )
                        if (selected?.kind == LayerKind.GROUP) {
                            DropdownMenuItem(
                                text = { Text("Buka Grup (Ungroup)", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                                onClick = { moreMenuOpen = false; onUngroup(selected.id) }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Gabung ke Bawah (Merge Down)", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                            onClick = { moreMenuOpen = false; onMergeDown() }
                        )
                        DropdownMenuItem(
                            text = { Text("Gabung Terlihat (Merge Visible)", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                            onClick = { moreMenuOpen = false; onMergeVisible() }
                        )
                        DropdownMenuItem(
                            text = { Text("Ratakan Gambar (Flatten)", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                            onClick = { moreMenuOpen = false; onFlattenImage() }
                        )
                        HorizontalDivider(color = StudioDivider)
                        DropdownMenuItem(
                            text = { Text("Tambah Adjustment Layer", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                            onClick = { moreMenuOpen = false; onAddAdjustment() }
                        )
                        DropdownMenuItem(
                            text = { Text("Seleksi Semua (Ctrl+A)", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                            onClick = { moreMenuOpen = false; onSelectAll() }
                        )
                        DropdownMenuItem(
                            text = { Text("Balik Seleksi (Invert)", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                            onClick = { moreMenuOpen = false; onInvertSelection() }
                        )
                        DropdownMenuItem(
                            text = { Text("Batal Seleksi (Ctrl+D)", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                            onClick = { moreMenuOpen = false; onDeselect() }
                        )
                        DropdownMenuItem(
                            text = { Text("Reset Fill ke 100%", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                            onClick = {
                                moreMenuOpen = false
                                selected?.let { onFillChange(it.id, 1f, true) }
                            }
                        )
                    }
                }
            }
        }

        // 3. Active Layer Control Row: Clipping Mask | Alpha Lock | Blend Mode Dropdown
        if (selected != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Clipping Mask button (downward bent elbow arrow)
                Box(
                    modifier = Modifier
                        .weight(0.7f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected.clippedToBelow) StudioCardElevated else StudioBackdrop)
                        .border(
                            width = if (selected.clippedToBelow) 1.dp else 0.dp,
                            color = if (selected.clippedToBelow) AccentIvory else Color.Transparent,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleClip(selected.id)
                        }
                        .testTag("layer_clip_toggle"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SubdirectoryArrowRight,
                        contentDescription = "Clipping Mask",
                        tint = if (selected.clippedToBelow) AccentIvory else InkSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Alpha Lock button (α + lock)
                Box(
                    modifier = Modifier
                        .weight(0.7f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected.alphaLock) StudioCardElevated else StudioBackdrop)
                        .border(
                            width = if (selected.alphaLock) 1.dp else 0.dp,
                            color = if (selected.alphaLock) AccentIvory else Color.Transparent,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleAlphaLock(selected.id)
                        }
                        .testTag("layer_alpha_lock_toggle"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = if (selected.alphaLock) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = "Alpha Lock",
                            tint = if (selected.alphaLock) AccentIvory else InkSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "α",
                            style = NumericReadoutStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                            color = if (selected.alphaLock) AccentIvory else InkSecondary
                        )
                    }
                }

                // Blend Mode dropdown ("Normal" + chevron)
                Box(modifier = Modifier.weight(1.4f)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(StudioCardElevated)
                            .clickable { blendMenuOpen = true }
                            .padding(horizontal = 10.dp)
                            .testTag("blend_mode_picker"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = selected.blendMode.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (blendMenuOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Pilih blend mode",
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
                                    blendMenuOpen = false
                                    onBlendModeChange(selected.id, mode)
                                }
                            )
                        }
                    }
                }
            }

            // 4. Opacity Slider Bar: 100% | (-) | checkerboard-gradient track | (+)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${(selected.opacity * 100).roundToInt()}%",
                    style = NumericReadoutStyle.copy(fontSize = 11.sp),
                    color = InkPrimary,
                    modifier = Modifier.width(36.dp)
                )

                StepCircleButton(
                    icon = Icons.Rounded.Remove,
                    cd = "Kurangi opacity",
                    onClick = { onOpacityChange(selected.id, (selected.opacity - 0.05f).coerceIn(0f, 1f), true) },
                    tag = "opacity_step_dec"
                )

                CheckerboardOpacitySlider(
                    value = selected.opacity,
                    onValueChange = { v -> onOpacityChange(selected.id, v, false) },
                    onValueChangeFinished = { onOpacityChange(selected.id, selected.opacity, true) },
                    modifier = Modifier.weight(1f)
                )

                StepCircleButton(
                    icon = Icons.Rounded.Add,
                    cd = "Tambah opacity",
                    onClick = { onOpacityChange(selected.id, (selected.opacity + 0.05f).coerceIn(0f, 1f), true) },
                    tag = "opacity_step_inc"
                )
            }
        }
    }

    // Inline FX / Layer Styles (ASL) Modal Sheet — separates Fill vs Opacity cleanly!
    if (fxSheetOpen && selected != null) {
        val st = selected.style
        ModalBottomSheet(
            onDismissRequest = { fxSheetOpen = false },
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("FX · Layer Styles", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
                        Text(selected.name, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                    }
                    StudioPillButton("Import .asl", false, { fxSheetOpen = false; onImportAsl() }, "fx_import_asl")
                }

                // Separate Fill slider (independent of Opacity so FX remain visible when Fill < 100%)
                StudioSlider(
                    label = "Fill (terpisah dari Opacity)",
                    value = selected.fill,
                    valueRange = 0f..1f,
                    valueFormat = { "${(it * 100).roundToInt()}%" },
                    onValueChange = { v -> onFillChange(selected.id, v, false) },
                    onValueChangeFinished = { onFillChange(selected.id, selected.fill, true) },
                    defaultValue = 1f,
                    testTag = "fx_fill_slider"
                )

                FxToggleBlock("Drop Shadow", st.dropShadowEnabled, { en -> onStyleChange(true) { it.copy(dropShadowEnabled = en) } }) {
                    StudioSlider("Opacity", st.dropShadowOpacity, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onStyleChange(false) { it.copy(dropShadowOpacity = v) } }, defaultValue = 0.55f)
                    StudioSlider("Blur", st.dropShadowBlurPx, 2f..60f, { "${it.roundToInt()} px" }, { v -> onStyleChange(false) { it.copy(dropShadowBlurPx = v) } }, defaultValue = 18f)
                }
                FxToggleBlock("Outer Glow", st.outerGlowEnabled, { en -> onStyleChange(true) { it.copy(outerGlowEnabled = en) } }) {
                    StudioSlider("Intensity", st.outerGlowOpacity, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onStyleChange(false) { it.copy(outerGlowOpacity = v) } }, defaultValue = 0.45f)
                }
                FxToggleBlock("Color Overlay", st.colorOverlayEnabled, { en -> onStyleChange(true) { it.copy(colorOverlayEnabled = en) } }) {
                    StudioSlider("Strength", st.colorOverlayOpacity, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v -> onStyleChange(false) { it.copy(colorOverlayOpacity = v) } }, defaultValue = 0.22f)
                }
                FxToggleBlock("Stroke", st.strokeEnabled, { en -> onStyleChange(true) { it.copy(strokeEnabled = en) } }) {
                    StudioSlider("Width", st.strokeWidthPx, 1f..24f, { "${it.roundToInt()} px" }, { v -> onStyleChange(false) { it.copy(strokeWidthPx = v) } }, defaultValue = 3f)
                }
                FxToggleBlock("Bevel & Emboss", st.bevelEmbossDeclared, { en -> onStyleChange(true) { it.copy(bevelEmbossDeclared = en) } }) {
                    Text(
                        text = "Preview emboss halus (ASL fallback).",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = StudioSheet,
            title = { Text("Ganti Nama Layer", color = InkPrimary, style = MaterialTheme.typography.titleSmall) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("Nama layer") },
                    modifier = Modifier.fillMaxWidth().testTag("rename_layer_input")
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = renameText.trim()
                    if (trimmed.isNotEmpty()) onRenameLayer(target.id, trimmed)
                    renameTarget = null
                }) { Text("Simpan", color = AccentIvory) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Batal", color = InkSecondary) }
            }
        )
    }
}

@Composable
private fun SelectionLayerRow(
    selected: Boolean,
    hasActiveSelection: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) StudioCardElevated else StudioCard)
            .border(
                width = if (selected) 1.5.dp else 0.dp,
                color = if (selected) AccentCoral else Color.Transparent,
                shape = RoundedCornerShape(7.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp)
            .testTag("selection_layer_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Red-tinted transparency checkerboard thumbnail
        Canvas(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(4.dp))
                .border(0.75.dp, StudioDivider, RoundedCornerShape(4.dp))
        ) {
            val cell = 5.dp.toPx()
            drawRect(Color(0xFF3A1E22))
            var y = 0f
            var r = 0
            while (y < size.height) {
                var x = 0f
                var c = r % 2
                while (x < size.width) {
                    if (c % 2 == 0) drawRect(Color(0xFF6B2D35), Offset(x, y), Size(cell, cell))
                    x += cell
                    c++
                }
                y += cell
                r++
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Lapisan Seleksi",
                style = MaterialTheme.typography.labelMedium,
                color = InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Canvas(modifier = Modifier.size(14.dp, 10.dp)) {
                    drawRect(
                        color = if (hasActiveSelection) AccentCoral else InkMuted,
                        style = Stroke(
                            width = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f))
                        )
                    )
                }
                Text(
                    text = if (hasActiveSelection) "Seleksi Aktif" else "Tanpa Seleksi",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (hasActiveSelection) AccentCoral else InkMuted
                )
            }
        }
    }
}

@Composable
private fun AtelierLayerRow(
    number: Int,
    layer: LayerNode,
    depth: Int,
    selected: Boolean,
    multiSelectMode: Boolean,
    multiSelected: Boolean,
    onSelect: () -> Unit,
    onToggleMultiSelect: () -> Unit,
    onToggleGroupExpanded: () -> Unit,
    onToggleVisibility: () -> Unit,
    onToggleStylesExpanded: () -> Unit = {},
    onDragStep: (Int) -> Unit
) {
    var dragAccum by remember(layer.id) { mutableFloatStateOf(0f) }
    val highlightColor = when {
        selected -> AccentIvory
        multiSelected -> AccentCoral
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .padding(start = (depth * 14).dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected || multiSelected) StudioCardElevated else StudioCard)
            .border(
                width = if (selected || multiSelected) 1.5.dp else 0.dp,
                color = highlightColor,
                shape = RoundedCornerShape(7.dp)
            )
            .clickable(onClick = onSelect)
            .padding(horizontal = 6.dp)
            .testTag("layer_row_$number"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (multiSelectMode) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clickable(onClick = onToggleMultiSelect),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (multiSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = "Pilih layer",
                    tint = if (multiSelected) AccentCoral else InkMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        } else if (layer.kind == LayerKind.GROUP) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clickable(onClick = onToggleGroupExpanded),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (layer.expanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowRight,
                    contentDescription = if (layer.expanded) "Tutup grup" else "Buka grup",
                    tint = InkSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Checkerboard square thumbnail supporting bitmap, solid, gradient, group, and text layers
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(4.dp))
                .border(0.75.dp, if (selected) AccentIvory else StudioDivider, RoundedCornerShape(4.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cell = 5.dp.toPx()
                drawRect(Color(0xFF1F2229))
                var y = 0f
                var r = 0
                while (y < size.height) {
                    var x = 0f
                    var c = r % 2
                    while (x < size.width) {
                        if (c % 2 == 0) drawRect(Color(0xFF2D313B), Offset(x, y), Size(cell, cell))
                        x += cell
                        c++
                    }
                    y += cell
                    r++
                }
            }
            val bmp = layer.bitmap
            when {
                layer.kind == LayerKind.GROUP -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (layer.expanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                            contentDescription = layer.name,
                            tint = AccentIvory,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                bmp != null && !bmp.isRecycled -> {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = layer.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                layer.kind == LayerKind.SOLID_COLOR -> {
                    Box(modifier = Modifier.fillMaxSize().background(Color(layer.solidColor)))
                }
                layer.kind == LayerKind.GRADIENT_FILL && layer.gradientColors.size >= 2 -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.linearGradient(layer.gradientColors.map { Color(it) }))
                    )
                }
                layer.kind == LayerKind.TYPE_LAYER -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF15171C).copy(alpha = 0.7f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Title, contentDescription = "Teks", tint = AccentIvory, modifier = Modifier.size(20.dp))
                    }
                }
                else -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(layer.kind.shortLabel, style = NumericReadoutStyle.copy(fontSize = 9.sp), color = InkSecondary)
                    }
                }
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = layer.name,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = if (layer.visible) InkPrimary else InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (layer.locked) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Terkunci",
                        tint = AccentCoral,
                        modifier = Modifier.size(11.dp)
                    )
                }
                if (layer.clippedToBelow) {
                    Icon(
                        imageVector = Icons.Rounded.SubdirectoryArrowRight,
                        contentDescription = "Clipped",
                        tint = AccentIvory,
                        modifier = Modifier.size(11.dp)
                    )
                }
                if (layer.alphaLock) {
                    Text("α", style = NumericReadoutStyle.copy(fontSize = 10.sp), color = AccentCoral)
                }
                if (layer.style.hasAnyActive()) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (layer.effectsVisible) AccentIvory.copy(alpha = 0.2f) else StudioBackdrop)
                            .border(0.75.dp, if (layer.effectsVisible) AccentIvory else StudioDivider, RoundedCornerShape(4.dp))
                            .clickable(onClick = onToggleStylesExpanded)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                            .testTag("layer_fx_badge_${layer.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "fx",
                            style = NumericReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = if (layer.effectsVisible) AccentIvory else InkMuted
                        )
                        Icon(
                            imageVector = if (layer.stylesExpanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowRight,
                            contentDescription = "Tampilkan/sembunyikan efek",
                            tint = if (layer.effectsVisible) AccentIvory else InkMuted,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = "${(layer.opacity * 100).roundToInt()}%",
                    style = NumericReadoutStyle.copy(fontSize = 10.sp),
                    color = InkSecondary
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clickable(onClick = onToggleVisibility),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Icon(
                        imageVector = if (layer.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        contentDescription = "Visibility",
                        tint = if (layer.visible) InkSecondary else InkMuted.copy(alpha = 0.4f),
                        modifier = Modifier.size(15.dp)
                    )
                }
                Text(
                    text = layer.blendMode.displayName,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 3-line drag handle (drag up/down moves layer order)
        Box(
            modifier = Modifier
                .size(width = 24.dp, height = 40.dp)
                .pointerInput(layer.id) {
                    detectVerticalDragGestures(
                        onDragStart = { dragAccum = 0f },
                        onDragEnd = { dragAccum = 0f },
                        onVerticalDrag = { change, amount ->
                            change.consume()
                            dragAccum += amount
                            if (dragAccum < -28f) {
                                dragAccum = 0f
                                onDragStep(1)
                            } else if (dragAccum > 28f) {
                                dragAccum = 0f
                                onDragStep(-1)
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.DragHandle,
                contentDescription = "Ubah urutan layer",
                tint = InkMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun LayerStyleChildrenBlock(
    layer: LayerNode,
    depth: Int,
    onOpenStyles: () -> Unit,
    onToggleAllEffects: () -> Unit,
    onToggleSingleEffect: (String) -> Unit,
    onClearStyle: () -> Unit
) {
    val effects = remember(layer.style) { layer.style.activeEffectItems() }
    val indent = (depth * 14 + 16).dp
    val styleTitle = layer.appliedStyleName?.takeIf { it.isNotBlank() } ?: "Efek Layer"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = indent, end = 4.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(StudioCard.copy(alpha = 0.72f))
            .border(0.75.dp, if (layer.effectsVisible) AccentIvory.copy(alpha = 0.35f) else StudioDivider, RoundedCornerShape(6.dp))
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        // Parent "fx <Style Name>" child row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenStyles)
                .padding(horizontal = 6.dp, vertical = 2.dp)
                .testTag("layer_fx_header_${layer.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(22.dp)
                    .clickable(onClick = onToggleAllEffects),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (layer.effectsVisible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                    contentDescription = "Tampilkan semua style",
                    tint = if (layer.effectsVisible) AccentIvory else InkMuted.copy(alpha = 0.45f),
                    modifier = Modifier.size(13.dp)
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (layer.effectsVisible) AccentIvory.copy(alpha = 0.22f) else StudioBackdrop)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "fx",
                    style = NumericReadoutStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                    color = if (layer.effectsVisible) AccentIvory else InkMuted
                )
            }
            Text(
                text = styleTitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                color = if (layer.effectsVisible) InkPrimary else InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(22.dp)
                    .clickable(onClick = onClearStyle),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Hapus style",
                    tint = InkMuted,
                    modifier = Modifier.size(12.dp)
                )
            }
        }

        // Individual active effect sub-rows
        effects.forEach { fx: LayerEffectChild ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenStyles)
                    .padding(start = 18.dp, end = 6.dp, top = 1.dp, bottom = 1.dp)
                    .testTag("layer_fx_item_${layer.id}_${fx.key}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(20.dp)
                        .clickable { onToggleSingleEffect(fx.key) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (layer.effectsVisible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        contentDescription = "Toggle ${fx.label}",
                        tint = if (layer.effectsVisible) InkSecondary else InkMuted.copy(alpha = 0.4f),
                        modifier = Modifier.size(11.dp)
                    )
                }
                if (fx.colorArgb != null) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(Color(fx.colorArgb))
                            .border(0.6.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                    )
                }
                Text(
                    text = fx.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = if (layer.effectsVisible) InkSecondary else InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = fx.detail,
                    style = NumericReadoutStyle.copy(fontSize = 8.5.sp),
                    color = InkMuted,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun BackdropSwatchButton(
    mode: CanvasBackdropMode,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(RoundedCornerShape(3.dp))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) AccentIvory else StudioDivider,
                shape = RoundedCornerShape(3.dp)
            )
            .clickable(onClick = onClick)
            .testTag("backdrop_${mode.name.lowercase()}")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            when (mode) {
                CanvasBackdropMode.WHITE -> drawRect(Color(0xFFF2F2F0))
                CanvasBackdropMode.LIGHT_CHECK -> {
                    drawRect(Color(0xFFD8DADE))
                    val c = 4.dp.toPx()
                    var y = 0f; var r = 0
                    while (y < size.height) {
                        var x = 0f; var col = r % 2
                        while (x < size.width) {
                            if (col % 2 == 0) drawRect(Color(0xFFAFAFB5), Offset(x, y), Size(c, c))
                            x += c; col++
                        }
                        y += c; r++
                    }
                }
                CanvasBackdropMode.DARK_CHECK -> {
                    drawRect(Color(0xFF1A1D23))
                    val c = 4.dp.toPx()
                    var y = 0f; var r = 0
                    while (y < size.height) {
                        var x = 0f; var col = r % 2
                        while (x < size.width) {
                            if (col % 2 == 0) drawRect(Color(0xFF2E333E), Offset(x, y), Size(c, c))
                            x += c; col++
                        }
                        y += c; r++
                    }
                }
                CanvasBackdropMode.TRANSPARENT -> {
                    drawRect(Color(0xFF14161A))
                    drawLine(InkSecondary, Offset(0f, size.height), Offset(size.width, 0f), 1.5.dp.toPx())
                }
            }
        }
    }
}

@Composable
private fun CheckerboardOpacitySlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clamped = value.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    onValueChange((pos.x / size.width.toFloat()).coerceIn(0f, 1f))
                    onValueChangeFinished()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = onValueChangeFinished,
                    onDragCancel = onValueChangeFinished,
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        onValueChange((change.position.x / size.width.toFloat()).coerceIn(0f, 1f))
                    }
                )
            }
            .testTag("layer_opacity_slider")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val trackH = 8.dp.toPx()
            val top = (size.height - trackH) * 0.5f
            val pad = 8.dp.toPx()
            val usableW = (size.width - pad * 2f).coerceAtLeast(1f)

            // Checkerboard base
            drawRect(Color(0xFF232730), Offset(pad, top), Size(usableW, trackH))
            val cell = 4.dp.toPx()
            var y = top
            var r = 0
            while (y < top + trackH) {
                var x = pad
                var col = r % 2
                while (x < pad + usableW) {
                    if (col % 2 == 0) drawRect(Color(0xFF3E4452), Offset(x, y), Size(minOf(cell, pad + usableW - x), minOf(cell, top + trackH - y)))
                    x += cell; col++
                }
                y += cell; r++
            }
            // Translucent-to-solid ivory gradient overlay
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, AccentIvory.copy(alpha = 0.92f)),
                    startX = pad,
                    endX = pad + usableW
                ),
                topLeft = Offset(pad, top),
                size = Size(usableW, trackH)
            )
            // Crisp circular thumb
            val tx = pad + usableW * clamped
            val cy = size.height * 0.5f
            drawCircle(StudioBackdrop, radius = 9.dp.toPx(), center = Offset(tx, cy))
            drawCircle(AccentIvory, radius = 7.dp.toPx(), center = Offset(tx, cy))
        }
    }
}

@Composable
private fun StepCircleButton(
    icon: ImageVector,
    cd: String,
    onClick: () -> Unit,
    tag: String
) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(StudioCardElevated)
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = cd, tint = InkPrimary, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun RailIconButton(
    icon: ImageVector,
    cd: String,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = cd, tint = InkPrimary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun StripActionIcon(
    icon: ImageVector,
    cd: String,
    tint: Color,
    onClick: () -> Unit,
    tag: String
) {
    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 34.dp)
            .clip(RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = cd, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun FxToggleBlock(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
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
                    uncheckedThumbColor = InkMuted,
                    uncheckedTrackColor = StudioCardElevated
                )
            )
        }
        if (checked) content()
    }
}
