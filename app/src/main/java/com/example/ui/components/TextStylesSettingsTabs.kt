package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.engine.model.TextAlignMode
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextFontOption
import com.example.engine.model.TextOrientation
import com.example.engine.text.TextManagementState
import com.example.engine.text.TextStylePreset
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
import kotlin.math.roundToInt

private val StyleColorSwatches = listOf(
    0xFF111214.toInt(),
    0xFFFFFFFF.toInt(),
    0xFFD45C48.toInt(),
    0xFFD99B26.toInt(),
    0xFF5888AC.toInt(),
    0xFF5C9276.toInt(),
    0xFF9C7EC9.toInt()
)

/** Tab 5: Text Styles Manager — folders/subfolders, drag-and-drop reorder, CRUD, full typography editor, JSON I/O. */
@Composable
fun TextStylesManagerTab(
    tm: TextManagementState,
    activeText: TextBoxState,
    callbacks: TextManagementCallbacks
) {
    var showNewFolder by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var showCopyFromCanvas by remember { mutableStateOf(false) }
    var showUrlImportDialog by remember { mutableStateOf(false) }
    var copyStyleName by remember { mutableStateOf("") }
    var editingStyleId by remember { mutableStateOf<String?>(null) }
    var renamingStyleId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }

    var draggingStyleId by remember { mutableStateOf<String?>(null) }
    var dragAccumY by remember { mutableFloatStateOf(0f) }

    val sortedStyles = remember(tm.stylePresets, tm.selectedFolderId) {
        val all = tm.stylePresets.sortedBy { it.sortOrder }
        val sel = tm.selectedFolderId ?: return@remember all
        val childIds = tm.styleFolders.filter { it.parentId == sel }.map { it.id }.toSet()
        all.filter { it.folderId == sel || it.folderId in childIds }
    }

    val editingStyle = editingStyleId?.let { id -> tm.stylePresets.firstOrNull { it.id == id } }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Action toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TmActionChip(label = "Baru", icon = Icons.Rounded.Add, testTag = "styles_new_btn") {
                val created = TextStylePreset(
                    name = "Style ${tm.stylePresets.size + 1}",
                    folderId = tm.selectedFolderId,
                    sortOrder = tm.stylePresets.size,
                    textColor = activeText.textColor,
                    fontOption = activeText.fontOption
                )
                callbacks.onUpsertStyle(created)
                editingStyleId = created.id
            }
            TmActionChip(
                label = "Salin Layer",
                icon = Icons.Rounded.Colorize,
                selected = showCopyFromCanvas,
                testTag = "styles_copy_canvas_btn"
            ) { showCopyFromCanvas = !showCopyFromCanvas }
            TmActionChip(
                label = "Folder",
                icon = Icons.Rounded.CreateNewFolder,
                selected = showNewFolder,
                testTag = "styles_new_folder_btn"
            ) { showNewFolder = !showNewFolder }
            TmActionChip(label = "Impor JSON", icon = Icons.Rounded.FileOpen, testTag = "styles_import_json", onClick = callbacks.onImportStylesJson)
            TmActionChip(label = "Link / JSON", icon = Icons.Rounded.ContentCopy, testTag = "styles_import_url") {
                showUrlImportDialog = true
            }
            TmActionChip(label = "Ekspor JSON", icon = Icons.Rounded.Download, testTag = "styles_export_json", onClick = callbacks.onExportStylesJson)
        }

        if (showNewFolder) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                TmInputBox(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    placeholder = if (tm.selectedFolderId != null) "Nama subfolder..." else "Nama folder...",
                    modifier = Modifier.weight(1f),
                    testTag = "styles_folder_input"
                )
                TmActionChip(label = "Buat", selected = true, testTag = "styles_folder_create_btn") {
                    if (newFolderName.isNotBlank()) {
                        callbacks.onAddFolder(newFolderName.trim(), tm.selectedFolderId)
                        newFolderName = ""
                        showNewFolder = false
                    }
                }
            }
        }

        if (showCopyFromCanvas) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                TmInputBox(
                    value = copyStyleName,
                    onValueChange = { copyStyleName = it },
                    placeholder = "Nama preset dari layer aktif...",
                    modifier = Modifier.weight(1f),
                    testTag = "styles_copy_name_input"
                )
                TmActionChip(label = "Simpan", selected = true, testTag = "styles_copy_save_btn") {
                    callbacks.onCopyStyleFromCanvas(copyStyleName.ifBlank { "Preset Canvas" }, tm.selectedFolderId)
                    copyStyleName = ""
                    showCopyFromCanvas = false
                }
            }
        }

        // Hierarchical folder chips (supports parent + subfolder indent)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TmActionChip(
                label = "Semua",
                selected = tm.selectedFolderId == null,
                testTag = "styles_folder_all"
            ) { callbacks.onSelectFolder(null) }
            tm.styleFolders.sortedBy { it.sortOrder }.forEach { fld ->
                val isChild = fld.parentId != null
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TmActionChip(
                        label = if (isChild) "↳ ${fld.name}" else fld.name,
                        icon = Icons.Rounded.Folder,
                        selected = tm.selectedFolderId == fld.id,
                        testTag = "styles_folder_${fld.id}"
                    ) { callbacks.onSelectFolder(fld.id) }
                    if (tm.selectedFolderId == fld.id) {
                        IconButton(
                            onClick = { callbacks.onDeleteFolder(fld.id) },
                            modifier = Modifier.testTag("styles_delete_folder_${fld.id}")
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Hapus folder ${fld.name}", tint = AccentCoral, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Inline style inspector editor
        if (editingStyle != null) {
            StylePresetEditorCard(
                preset = editingStyle,
                onSave = { callbacks.onUpsertStyle(it) },
                onApply = { callbacks.onApplyStyle(editingStyle.id) },
                onClose = { editingStyleId = null }
            )
        }

        // Style list with drag-and-drop long-press reorder + quick actions
        sortedStyles.forEachIndexed { idx, st ->
            val isDragging = draggingStyleId == st.id
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, if (isDragging) dragAccumY.roundToInt() else 0) }
                    .zIndex(if (isDragging) 4f else 0f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isDragging) StudioCardElevated else StudioCard)
                    .border(1.dp, if (isDragging || editingStyleId == st.id) AccentCoral else StudioDivider, RoundedCornerShape(8.dp))
                    .padding(start = 4.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
                    .testTag("style_preset_row_${st.id}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.DragHandle,
                        contentDescription = "Tahan dan seret untuk mengurutkan ${st.name}",
                        tint = if (isDragging) AccentCoral else InkMuted,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .padding(horizontal = 6.dp)
                            .pointerInput(st.id, sortedStyles) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggingStyleId = st.id
                                        dragAccumY = 0f
                                    },
                                    onDragEnd = {
                                        draggingStyleId = null
                                        dragAccumY = 0f
                                    },
                                    onDragCancel = {
                                        draggingStyleId = null
                                        dragAccumY = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragAccumY += dragAmount.y
                                        val rowStepPx = 120f
                                        if (dragAccumY > rowStepPx && idx < sortedStyles.lastIndex) {
                                            callbacks.onReorderStyle(st.id, sortedStyles[idx + 1].id)
                                            dragAccumY = 0f
                                        } else if (dragAccumY < -rowStepPx && idx > 0) {
                                            callbacks.onReorderStyle(st.id, sortedStyles[idx - 1].id)
                                            dragAccumY = 0f
                                        }
                                    }
                                )
                            }
                    )
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(st.textColor))
                            .border(1.dp, StudioDivider, CircleShape)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { callbacks.onApplyStyle(st.id) }
                    ) {
                        Text(
                            text = st.name,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val linkedPrefixes = tm.prefixes
                            .filter { it.styleId == st.id }
                            .map { if (it.enabled) it.prefix else "${it.prefix} (off)" }
                        val fontLabel = st.customFontName ?: st.fontOption.label
                        val fontMissing = st.customFontId == null && !st.customFontName.isNullOrBlank()
                        val info = buildString {
                            append(fontLabel)
                            if (fontMissing) append(" *")
                            append(" · ${st.fontSizePx.roundToInt()}px")
                            if (st.allCaps) append(" · TT")
                            if (linkedPrefixes.isNotEmpty()) {
                                append(" · ${linkedPrefixes.take(3).joinToString(" ")}")
                                if (linkedPrefixes.size > 3) append(" +${linkedPrefixes.size - 3}")
                            } else if (st.assignedPrefix.isNotBlank()) {
                                append(" · ${st.assignedPrefix}")
                            }
                        }
                        Text(
                            text = info,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = if (fontMissing) AccentCoral.copy(alpha = 0.85f) else InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { editingStyleId = if (editingStyleId == st.id) null else st.id }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit style ${st.name}", tint = if (editingStyleId == st.id) AccentCoral else InkSecondary, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = { callbacks.onDuplicateStyle(st.id) }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplikasi style ${st.name}", tint = InkSecondary, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = { callbacks.onDeleteStyle(st.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Hapus style ${st.name}", tint = AccentCoral, modifier = Modifier.size(16.dp))
                    }
                }

                // Quick rename & manual up/down buttons for touch accessibility
                if (renamingStyleId == st.id) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TmInputBox(value = renameText, onValueChange = { renameText = it }, placeholder = "Nama baru", modifier = Modifier.weight(1f))
                        TmActionChip(label = "OK", selected = true, testTag = "style_rename_ok_${st.id}") {
                            callbacks.onRenameStyle(st.id, renameText)
                            renamingStyleId = null
                        }
                    }
                } else if (editingStyleId == st.id) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TmActionChip(label = "Ganti Nama", testTag = "style_rename_btn_${st.id}") {
                            renameText = st.name
                            renamingStyleId = st.id
                        }
                        if (idx > 0) {
                            TmActionChip(label = "Naik", icon = Icons.Rounded.ArrowUpward, testTag = "style_up_${st.id}") {
                                callbacks.onReorderStyle(st.id, sortedStyles[idx - 1].id)
                            }
                        }
                        if (idx < sortedStyles.lastIndex) {
                            TmActionChip(label = "Turun", icon = Icons.Rounded.ArrowDownward, testTag = "style_down_${st.id}") {
                                callbacks.onReorderStyle(st.id, sortedStyles[idx + 1].id)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showUrlImportDialog) {
        ImportStyleUrlDialog(
            onImport = callbacks.onImportStylesFromUrl,
            onDismiss = { showUrlImportDialog = false }
        )
    }
}

@Composable
private fun StylePresetEditorCard(
    preset: TextStylePreset,
    onSave: (TextStylePreset) -> Unit,
    onApply: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioCardElevated)
            .border(1.dp, AccentCoral.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Edit: ${preset.name}", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = AccentIvory, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TmActionChip(label = "Pakai", selected = true, accent = AccentCoral, testTag = "style_editor_apply", onClick = onApply)
                TmActionChip(label = "Tutup", testTag = "style_editor_close", onClick = onClose)
            }
        }

        TmInputBox(
            value = preset.assignedPrefix,
            onValueChange = { onSave(preset.copy(assignedPrefix = it)) },
            placeholder = "Prefix terhubung (mis. SHOUT:)",
            testTag = "style_editor_prefix"
        )

        // Font Family
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextFontOption.entries.forEach { opt ->
                TmActionChip(label = opt.label, selected = preset.fontOption == opt, testTag = "style_font_${opt.name}") {
                    onSave(preset.copy(fontOption = opt, customFontId = null, customFontName = null))
                }
            }
        }

        if (!preset.customFontName.isNullOrBlank()) {
            val missing = preset.customFontId == null
            Text(
                text = if (missing) {
                    "Fon asli: ${preset.customFontName} (belum terpasang, memakai ${preset.fontOption.label})"
                } else {
                    "Fon terpasang: ${preset.customFontName}"
                },
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = if (missing) AccentCoral else InkSecondary,
                maxLines = 2
            )
        }

        // B / I / U / S / TT (All Caps) / AA / Ligatures / Direction
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TmActionChip(label = "B", selected = preset.bold, testTag = "style_bold") { onSave(preset.copy(bold = !preset.bold, fontWeight = if (!preset.bold) 700 else 400)) }
            TmActionChip(label = "I", selected = preset.italic, testTag = "style_italic") { onSave(preset.copy(italic = !preset.italic)) }
            TmActionChip(label = "U", selected = preset.underline, testTag = "style_underline") { onSave(preset.copy(underline = !preset.underline)) }
            TmActionChip(label = "S", selected = preset.strikethrough, testTag = "style_strike") { onSave(preset.copy(strikethrough = !preset.strikethrough)) }
            TmActionChip(label = "TT", selected = preset.allCaps, testTag = "style_all_caps", tooltip = "Huruf Besar (All Caps)") { onSave(preset.copy(allCaps = !preset.allCaps)) }
            TmActionChip(label = "AA", selected = preset.antiAlias, testTag = "style_aa") { onSave(preset.copy(antiAlias = !preset.antiAlias)) }
            TmActionChip(label = "Lig", selected = preset.ligatures, testTag = "style_lig") { onSave(preset.copy(ligatures = !preset.ligatures)) }
            TmActionChip(label = "Bayangan", selected = preset.shadowEnabled, testTag = "style_shadow") { onSave(preset.copy(shadowEnabled = !preset.shadowEnabled)) }
            TmActionChip(label = "Latar", selected = preset.bgEnabled, testTag = "style_bg") { onSave(preset.copy(bgEnabled = !preset.bgEnabled)) }
            TmActionChip(label = preset.orientation.label, testTag = "style_dir") { onSave(preset.copy(orientation = preset.orientation.toggle())) }
            TmActionChip(label = preset.align.label, testTag = "style_align") { onSave(preset.copy(align = preset.align.next())) }
        }

        // Text Color swatches
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TmSectionLabel("Warna")
            StyleColorSwatches.forEach { argb ->
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(if (preset.textColor == argb) 2.dp else 1.dp, if (preset.textColor == argb) AccentCoral else StudioDivider, CircleShape)
                        .clickable { onSave(preset.copy(textColor = argb)) }
                )
            }
        }

        // Numeric Typography sliders
        StyleSlider("Ukuran", preset.fontSizePx, 18f..180f, "${preset.fontSizePx.roundToInt()}px") { onSave(preset.copy(fontSizePx = it)) }
        StyleSlider("Bobot", preset.fontWeight.toFloat(), 100f..900f, "${preset.fontWeight}") { onSave(preset.copy(fontWeight = (it / 100f).roundToInt().coerceIn(1, 9) * 100)) }
        StyleSlider("Leading", preset.lineHeightMul, 0.8f..2.2f, String.format("%.2f", preset.lineHeightMul)) { onSave(preset.copy(lineHeightMul = it)) }
        StyleSlider("Kerning", preset.kerning, -0.1f..0.4f, String.format("%.2f", preset.kerning)) { onSave(preset.copy(kerning = it)) }
        StyleSlider("Tracking", preset.tracking, -0.05f..0.6f, String.format("%.2f", preset.tracking)) { onSave(preset.copy(tracking = it)) }
        StyleSlider("Skala H", preset.horizontalScale, 0.5f..2.0f, String.format("%.2f", preset.horizontalScale)) { onSave(preset.copy(horizontalScale = it)) }
        StyleSlider("Skala V", preset.verticalScale, 0.5f..2.0f, String.format("%.2f", preset.verticalScale)) { onSave(preset.copy(verticalScale = it)) }
        StyleSlider("Baseline", preset.baselineShiftPx, -40f..40f, "${preset.baselineShiftPx.roundToInt()}px") { onSave(preset.copy(baselineShiftPx = it)) }
        StyleSlider("Stroke", preset.strokeWidthPx, 0f..16f, "${preset.strokeWidthPx.roundToInt()}px") { onSave(preset.copy(strokeWidthPx = it)) }
        if (preset.strokeWidthPx > 0.2f) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TmSectionLabel("Outline")
                StyleColorSwatches.forEach { argb ->
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(if (preset.strokeColor == argb) 2.dp else 1.dp, if (preset.strokeColor == argb) AccentCoral else StudioDivider, CircleShape)
                            .clickable { onSave(preset.copy(strokeColor = argb)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StyleSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    readout: String,
    onChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = InkSecondary, modifier = Modifier.width(56.dp), maxLines = 1)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider),
            modifier = Modifier.weight(1f).height(26.dp)
        )
        Text(readout, style = NumericReadoutStyle.copy(fontSize = 10.sp), color = InkPrimary, modifier = Modifier.width(44.dp), maxLines = 1)
    }
}

/** Tab 6: Text Settings (Pengaturan) — matching rules, automation, auto-resize, default style, keyboard shortcuts, MIT note. */
@Composable
fun TextScriptSettingsTab(
    tm: TextManagementState,
    callbacks: TextManagementCallbacks
) {
    val s = tm.settings
    var defaultStyleMenuOpen by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TmSectionLabel("Deteksi & Pemasukan Cerdas")
        TmSwitchRow("Prefix Matching", "Deteksi prefix otomatis dari naskah", s.prefixMatchingEnabled, "set_prefix_matching") { v ->
            callbacks.onUpdateSettings { it.copy(prefixMatchingEnabled = v) }
        }
        TmSwitchRow("Ignore Prefix", "Lewati prefix yang ditandai abaikan (mis. //)", s.ignorePrefixEnabled, "set_ignore_prefix") { v ->
            callbacks.onUpdateSettings { it.copy(ignorePrefixEnabled = v) }
        }
        TmSwitchRow("Auto Style Selection", "Terapkan style yang terhubung dengan prefix", s.autoStyleSelection, "set_auto_style") { v ->
            callbacks.onUpdateSettings { it.copy(autoStyleSelection = v) }
        }
        TmSwitchRow("Auto Text Insertion", "Ketuk canvas otomatis mengisi baris aktif antrean", s.autoTextInsertion, "set_auto_insert") { v ->
            callbacks.onUpdateSettings { it.copy(autoTextInsertion = v) }
        }
        TmSwitchRow("Auto Advance", "Otomatis lanjut ke baris berikutnya setelah diterapkan", s.autoAdvance, "set_auto_advance") { v ->
            callbacks.onUpdateSettings { it.copy(autoAdvance = v) }
        }
        TmSwitchRow("Auto Resize", "Perkecil font bertahap bila teks tidak muat di bubble", s.autoResize, "set_auto_resize") { v ->
            callbacks.onUpdateSettings { it.copy(autoResize = v) }
        }
        StyleSlider(
            label = "Min Skala",
            value = s.minFontScale,
            range = 0.25f..1f,
            readout = "${(s.minFontScale * 100).roundToInt()}%"
        ) { v -> callbacks.onUpdateSettings { it.copy(minFontScale = v) } }

        HorizontalDivider(color = StudioDivider, modifier = Modifier.padding(vertical = 4.dp))
        TmSectionLabel("Antrean & Penyimpanan")
        TmSwitchRow("Lewati Baris Kosong", null, s.skipBlankLines, "set_skip_blank") { v ->
            callbacks.onUpdateSettings { it.copy(skipBlankLines = v) }
        }
        TmSwitchRow("Abaikan Catatan Penerjemah", "Lewati //, TL:, TN:, Note:, Catatan:", s.ignoreTranslatorNotes, "set_ignore_notes") { v ->
            callbacks.onUpdateSettings { it.copy(ignoreTranslatorNotes = v) }
        }
        TmSwitchRow("Auto Save Progress", "Simpan naskah, style, dan progres secara lokal", s.autoSaveProgress, "set_auto_save") { v ->
            callbacks.onUpdateSettings { it.copy(autoSaveProgress = v) }
        }

        // Default alignment + Default style picker
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TmActionChip(
                label = "Rata: ${s.defaultAlign.label}",
                testTag = "set_default_align"
            ) { callbacks.onUpdateSettings { it.copy(defaultAlign = it.defaultAlign.next()) } }
            Box {
                val styleName = tm.stylePresets.firstOrNull { it.id == s.defaultStyleId }?.name ?: "Default"
                TmActionChip(
                    label = "Style: $styleName",
                    testTag = "set_default_style_btn"
                ) { defaultStyleMenuOpen = true }
                DropdownMenu(
                    expanded = defaultStyleMenuOpen,
                    onDismissRequest = { defaultStyleMenuOpen = false },
                    modifier = Modifier.background(StudioCardElevated)
                ) {
                    tm.stylePresets.forEach { st ->
                        DropdownMenuItem(
                            text = { Text(st.name, color = InkPrimary, fontSize = 12.sp) },
                            onClick = {
                                callbacks.onUpdateSettings { it.copy(defaultStyleId = st.id) }
                                defaultStyleMenuOpen = false
                            }
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = StudioDivider, modifier = Modifier.padding(vertical = 4.dp))
        TmSectionLabel("Pintasan Keyboard (Kustomisasi)")
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ShortcutEditRow("Baris Berikutnya", s.shortcuts.nextLine, "sc_next") { v ->
                callbacks.onUpdateSettings { it.copy(shortcuts = it.shortcuts.copy(nextLine = v)) }
            }
            ShortcutEditRow("Baris Sebelumnya", s.shortcuts.prevLine, "sc_prev") { v ->
                callbacks.onUpdateSettings { it.copy(shortcuts = it.shortcuts.copy(prevLine = v)) }
            }
            ShortcutEditRow("Masukkan Baris Aktif", s.shortcuts.insertActiveLine, "sc_insert") { v ->
                callbacks.onUpdateSettings { it.copy(shortcuts = it.shortcuts.copy(insertActiveLine = v)) }
            }
            ShortcutEditRow("Buka Tab Antrean", s.shortcuts.toggleQueueTab, "sc_queue") { v ->
                callbacks.onUpdateSettings { it.copy(shortcuts = it.shortcuts.copy(toggleQueueTab = v)) }
            }
            ShortcutEditRow("Buka Teks Lengkap", s.shortcuts.openFullTextTab, "sc_full") { v ->
                callbacks.onUpdateSettings { it.copy(shortcuts = it.shortcuts.copy(openFullTextTab = v)) }
            }
        }

        Spacer(Modifier.height(4.dp))
        Text(
            text = "Konsep alur kerja terinspirasi dari ScanR/TypeR (Lisensi MIT).",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = InkMuted,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun ShortcutEditRow(
    label: String,
    binding: String,
    testTag: String,
    onChange: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = InkSecondary,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        TmInputBox(
            value = binding,
            onValueChange = onChange,
            placeholder = "Ctrl+Down",
            modifier = Modifier.width(116.dp),
            testTag = testTag
        )
    }
}
