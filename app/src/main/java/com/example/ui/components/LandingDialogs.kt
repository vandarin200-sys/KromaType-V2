package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.data.ProjectGroup
import com.example.engine.data.ProjectRecord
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

val GroupAccentSwatches = listOf(
    0xFFE86E50.toInt(), // Coral
    0xFFE3A84B.toInt(), // Amber
    0xFF5CB88A.toInt(), // Sage
    0xFF4BA3E3.toInt(), // Sky
    0xFF7B93B2.toInt(), // Slate
    0xFF9E7BFF.toInt(), // Iris
    0xFFE06C9F.toInt(), // Rose
    0xFFF4F4F1.toInt()  // Ivory
)

internal data class CanvasPreset(val title: String, val subtitle: String, val width: Int, val height: Int)

internal val NewCanvasPresets = listOf(
    CanvasPreset("Potret 3:4", "960 × 1280", 960, 1280),
    CanvasPreset("Persegi 1:1", "1080 × 1080", 1080, 1080),
    CanvasPreset("Cerita 9:16", "720 × 1280", 720, 1280),
    CanvasPreset("Lanskap 4:3", "1280 × 960", 1280, 960),
    CanvasPreset("Komik Webtoon", "800 × 2400", 800, 2400)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GroupEditorDialog(
    editingGroup: ProjectGroup?,
    onDismiss: () -> Unit,
    onSave: (name: String, colorArgb: Int) -> Unit,
    onDelete: ((ProjectGroup) -> Unit)? = null
) {
    var nameText by remember(editingGroup?.id) { mutableStateOf(editingGroup?.name ?: "") }
    var selectedColor by remember(editingGroup?.id) {
        mutableIntStateOf(editingGroup?.colorArgb ?: GroupAccentSwatches.first())
    }
    val trimmed = nameText.trim()
    val valid = trimmed.isNotEmpty()
    val previewColor = Color(selectedColor)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioCardElevated,
        title = {
            Text(
                text = if (editingGroup == null) "Buat Grup Baru" else "Edit Grup",
                style = MaterialTheme.typography.titleMedium,
                color = InkPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Live preview chip
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(previewColor.copy(alpha = 0.16f))
                        .border(1.dp, previewColor.copy(alpha = 0.5f), RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(previewColor)
                    )
                    Text(
                        text = trimmed.ifEmpty { "Nama grup kamu" },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedTextField(
                    value = nameText,
                    onValueChange = { if (it.length <= 32) nameText = it },
                    label = { Text("Nama Grup") },
                    placeholder = { Text("Mis. Komik Bab 1, Klien, Sketsa", color = InkMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentIvory,
                        unfocusedBorderColor = StudioDivider,
                        focusedTextColor = InkPrimary,
                        unfocusedTextColor = InkPrimary,
                        focusedLabelColor = AccentIvory,
                        unfocusedLabelColor = InkSecondary,
                        cursorColor = AccentCoral
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("group_name_input")
                )

                Text("Warna label", style = MaterialTheme.typography.labelSmall, color = InkSecondary)

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GroupAccentSwatches.forEachIndexed { idx, argb ->
                        val color = Color(argb)
                        val active = selectedColor == argb
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(
                                    width = if (active) 2.5.dp else 1.dp,
                                    color = if (active) Color.White else StudioDivider,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = argb }
                                .testTag("group_color_swatch_$idx"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (active) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Warna dipilih",
                                    tint = if (argb == 0xFFF4F4F1.toInt()) StudioBackdrop else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                if (editingGroup != null && onDelete != null) {
                    HorizontalDivider(color = StudioDivider)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(AccentCoralSoft)
                            .clickable { onDelete(editingGroup) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("delete_group_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = AccentCoral, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Hapus grup ini", style = MaterialTheme.typography.labelMedium, color = AccentCoral)
                            Text("Project di dalamnya tetap aman di Tanpa Grup", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = InkSecondary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                onClick = { onSave(trimmed, selectedColor) },
                colors = ButtonDefaults.buttonColors(containerColor = AccentIvory, contentColor = StudioBackdrop),
                modifier = Modifier.testTag("save_group_button")
            ) {
                Text(if (editingGroup == null) "Buat" else "Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = InkSecondary)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProjectOptionsSheet(
    project: ProjectRecord,
    groups: List<ProjectGroup>,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onAssignGroup: (String?) -> Unit,
    onCreateGroupAndAssign: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var renameExpanded by remember(project.id) { mutableStateOf(false) }
    var draftName by remember(project.id, project.name) { mutableStateOf(project.name) }
    val thumb = remember(project.thumbnailPath, project.updatedAtMs) {
        project.thumbnailPath?.let { p -> runCatching { BitmapFactory.decodeFile(p) }.getOrNull() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSheet,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(StudioDivider)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Preview header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioCard),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumb != null && !thumb.isRecycled) {
                        Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = project.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                    } else {
                        Icon(Icons.Rounded.Image, contentDescription = null, tint = InkMuted, modifier = Modifier.size(22.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${project.width} × ${project.height} · ${project.layerCount} layer · ${formatRelativeTime(project.updatedAtMs)}",
                        style = NumericReadoutStyle.copy(fontSize = 11.sp),
                        color = InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Rename toggle & inline editor
            if (!renameExpanded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(StudioCard)
                        .clickable { renameExpanded = true }
                        .padding(horizontal = 14.dp)
                        .testTag("project_opt_rename"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(20.dp))
                    Text("Ganti nama project", style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { if (it.length <= 48) draftName = it },
                        label = { Text("Nama baru") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentIvory,
                            unfocusedBorderColor = StudioDivider,
                            focusedTextColor = InkPrimary,
                            unfocusedTextColor = InkPrimary,
                            focusedLabelColor = AccentIvory,
                            unfocusedLabelColor = InkSecondary,
                            cursorColor = AccentCoral
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("project_rename_input")
                    )
                    Button(
                        enabled = draftName.trim().isNotEmpty(),
                        onClick = {
                            onRename(draftName.trim())
                            renameExpanded = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentIvory, contentColor = StudioBackdrop),
                        modifier = Modifier.height(50.dp)
                    ) {
                        Text("OK")
                    }
                }
            }

            // Group assignment section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Masukkan ke grup", style = MaterialTheme.typography.labelMedium, color = InkSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Ungrouped option
                    val ungroupedSelected = project.groupId == null
                    SheetGroupChip(
                        label = "Tanpa Grup",
                        dotColor = null,
                        selected = ungroupedSelected,
                        leadingIcon = Icons.Rounded.FolderOff,
                        testTag = "assign_group_none",
                        onClick = { onAssignGroup(null) }
                    )

                    groups.forEach { g ->
                        SheetGroupChip(
                            label = g.name,
                            dotColor = Color(g.colorArgb),
                            selected = project.groupId == g.id,
                            leadingIcon = null,
                            testTag = "assign_group_${g.id}",
                            onClick = { onAssignGroup(g.id) }
                        )
                    }

                    // Inline create new group
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .border(1.dp, StudioDivider, RoundedCornerShape(50))
                            .clickable(onClick = onCreateGroupAndAssign)
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                            .testTag("assign_group_create_new"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = AccentIvory, modifier = Modifier.size(16.dp))
                        Text("Grup Baru", style = MaterialTheme.typography.labelSmall, color = AccentIvory)
                    }
                }
            }

            HorizontalDivider(color = StudioDivider)

            // Delete option
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AccentCoralSoft)
                    .clickable(onClick = onRequestDelete)
                    .padding(horizontal = 14.dp)
                    .testTag("project_opt_delete"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = AccentCoral, modifier = Modifier.size(20.dp))
                Text("Hapus project", style = MaterialTheme.typography.bodyMedium, color = AccentCoral)
            }

            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun SheetGroupChip(
    label: String,
    dotColor: Color?,
    selected: Boolean,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector?,
    testTag: String,
    onClick: () -> Unit
) {
    val bg = when {
        selected && dotColor != null -> dotColor.copy(alpha = 0.2f)
        selected -> AccentIvory.copy(alpha = 0.16f)
        else -> StudioCard
    }
    val stroke = when {
        selected && dotColor != null -> dotColor.copy(alpha = 0.7f)
        selected -> AccentIvory.copy(alpha = 0.6f)
        else -> StudioDivider
    }
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, stroke, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        } else if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(14.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (selected) InkPrimary else InkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (selected) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = dotColor ?: AccentIvory, modifier = Modifier.size(14.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewCanvasDialog(
    groups: List<ProjectGroup>,
    defaultGroupId: String?,
    onDismiss: () -> Unit,
    onCreateBlank: (width: Int, height: Int, label: String, groupId: String?) -> Unit
) {
    var customWidthText by remember { mutableStateOf("1080") }
    var customHeightText by remember { mutableStateOf("1080") }
    var chosenGroupId by remember(defaultGroupId) { mutableStateOf(defaultGroupId) }

    val parsedW = customWidthText.toIntOrNull()
    val parsedH = customHeightText.toIntOrNull()
    val validSize = parsedW != null && parsedH != null && parsedW in 64..4096 && parsedH in 64..4096

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioCardElevated,
        title = {
            Text("Buat kanvas baru", style = MaterialTheme.typography.titleMedium, color = InkPrimary)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = customWidthText,
                        onValueChange = { next -> customWidthText = next.filter { it.isDigit() }.take(4) },
                        label = { Text("Lebar (px)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentIvory,
                            unfocusedBorderColor = StudioDivider,
                            focusedTextColor = InkPrimary,
                            unfocusedTextColor = InkPrimary,
                            focusedLabelColor = AccentIvory,
                            unfocusedLabelColor = InkSecondary,
                            cursorColor = AccentCoral
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_canvas_width_input")
                    )
                    IconButton(
                        onClick = {
                            val tmp = customWidthText
                            customWidthText = customHeightText
                            customHeightText = tmp
                        },
                        modifier = Modifier.testTag("swap_canvas_size_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = "Tukar lebar dan tinggi",
                            tint = InkSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    OutlinedTextField(
                        value = customHeightText,
                        onValueChange = { next -> customHeightText = next.filter { it.isDigit() }.take(4) },
                        label = { Text("Tinggi (px)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentIvory,
                            unfocusedBorderColor = StudioDivider,
                            focusedTextColor = InkPrimary,
                            unfocusedTextColor = InkPrimary,
                            focusedLabelColor = AccentIvory,
                            unfocusedLabelColor = InkSecondary,
                            cursorColor = AccentCoral
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_canvas_height_input")
                    )
                }

                if (!validSize) {
                    Text(
                        text = "Masukkan ukuran antara 64 – 4096 px",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentCoral
                    )
                }

                if (groups.isNotEmpty()) {
                    Text("Simpan ke grup", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SheetGroupChip(
                            label = "Tanpa Grup",
                            dotColor = null,
                            selected = chosenGroupId == null,
                            leadingIcon = Icons.Rounded.FolderOff,
                            testTag = "new_canvas_group_none",
                            onClick = { chosenGroupId = null }
                        )
                        groups.forEach { g ->
                            SheetGroupChip(
                                label = g.name,
                                dotColor = Color(g.colorArgb),
                                selected = chosenGroupId == g.id,
                                leadingIcon = Icons.Rounded.Folder,
                                testTag = "new_canvas_group_${g.id}",
                                onClick = { chosenGroupId = g.id }
                            )
                        }
                    }
                }

                HorizontalDivider(color = StudioDivider, thickness = 1.dp)

                Text("Preset cepat", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
                NewCanvasPresets.forEach { preset ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioCard)
                            .clickable {
                                customWidthText = preset.width.toString()
                                customHeightText = preset.height.toString()
                                onCreateBlank(preset.width, preset.height, "Kanvas ${preset.title}", chosenGroupId)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(preset.title, style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
                        Text(preset.subtitle, style = NumericReadoutStyle.copy(fontSize = 11.sp), color = InkMuted)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = validSize,
                onClick = {
                    val w = parsedW ?: return@Button
                    val h = parsedH ?: return@Button
                    onCreateBlank(w, h, "Kanvas ${w}×${h}", chosenGroupId)
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentIvory, contentColor = StudioBackdrop),
                modifier = Modifier.testTag("confirm_create_custom_canvas")
            ) {
                Text("Buat")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = InkSecondary)
            }
        }
    )
}

internal fun formatRelativeTime(timestampMs: Long): String {
    val diffSec = ((System.currentTimeMillis() - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "baru saja"
        diffSec < 3600L -> "${diffSec / 60L} mnt"
        diffSec < 86_400L -> "${diffSec / 3600L} jam"
        else -> "${diffSec / 86_400L} hr"
    }
}

internal fun formatAspectRatioBadge(width: Int, height: Int): String {
    if (width <= 0 || height <= 0) return ""
    fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
    val g = gcd(width, height)
    val rw = width / g
    val rh = height / g
    return if (rw <= 24 && rh <= 24) "$rw:$rh" else "${width}×${height}"
}
