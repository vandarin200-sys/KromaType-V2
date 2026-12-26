package com.example.ui.components

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FormatPaint
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WaterDrop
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.brush.BrushEngine
import com.example.engine.brush.BrushStabilizerConfig
import com.example.engine.model.BrushTipPreset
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
import java.util.Locale
import kotlin.math.roundToInt

private val PaperPreviewBg = Color(0xFFF6F6F3)
private val PaperPreviewInk = 0xFF14161A.toInt()
private val PaperPreviewMuted = Color(0xFF5E636E)

private const val DEFAULT_BRUSH_CACHE_BYTES = 4 * 1024 * 1024

private val BrushPreviewCache = object : LruCache<String, Bitmap>(DEFAULT_BRUSH_CACHE_BYTES) {
    override fun sizeOf(key: String, value: Bitmap): Int =
        if (value.isRecycled) 1 else value.byteCount.coerceAtLeast(1)
}

fun configureBrushPreviewCacheBytes(maxBytes: Int) {
    BrushPreviewCache.resize(maxBytes.coerceAtLeast(512 * 1024))
}

fun trimBrushPreviewCache(clearAll: Boolean) {
    if (clearAll) {
        BrushPreviewCache.evictAll()
    } else {
        BrushPreviewCache.trimToSize(BrushPreviewCache.maxSize() / 2)
    }
}

private fun cachedPreviewBitmap(
    preset: BrushTipPreset,
    widthPx: Int,
    heightPx: Int,
    inkArgb: Int = PaperPreviewInk
): Bitmap {
    val key = "${preset.id}|${preset.styleKind.name}|${preset.diameterPx.roundToInt()}|${(preset.hardness * 100).roundToInt()}|${(preset.opacity * 100).roundToInt()}|${(preset.scatter * 100).roundToInt()}|$inkArgb|$widthPx|$heightPx"
    BrushPreviewCache.get(key)?.let { if (!it.isRecycled) return it }
    val bmp = BrushEngine.renderPreviewBitmap(preset, widthPx, heightPx, inkArgb)
    BrushPreviewCache.put(key, bmp)
    return bmp
}

private data class BrushCategorySpec(val id: String, val label: String, val icon: ImageVector)

private val BrushCategories = listOf(
    BrushCategorySpec("Semua", "Semua", Icons.AutoMirrored.Rounded.FormatListBulleted),
    BrushCategorySpec("Biasa", "Biasa", Icons.Rounded.Brush),
    BrushCategorySpec("Tinta", "Tinta", Icons.Rounded.Edit),
    BrushCategorySpec("Sketsa", "Sketsa", Icons.Rounded.BorderColor),
    BrushCategorySpec("Komik", "Komik", Icons.Rounded.GridView),
    BrushCategorySpec("Airbrush", "Airbrush", Icons.Rounded.BlurOn),
    BrushCategorySpec("Cat Air", "Cat Air", Icons.Rounded.WaterDrop),
    BrushCategorySpec("Spidol", "Spidol", Icons.Rounded.FormatPaint),
    BrushCategorySpec("Efek", "Efek", Icons.Rounded.AutoAwesome)
)

/**
 * ibisPaint-inspired Brush Studio panel:
 * - Header: `Kuas (N)` + Import / Export / Create / Close
 * - Large crisp paper banner showing the selected brush's real smooth S-curve stroke
 * - `Dasar` / `Kustom` tabs + toggleable live Search
 * - Left vertical category rail + right scrollable brush list with real smooth S-curve previews
 * - Each row shows name, size, `+` duplicate-to-custom, and `>` detail tuning drawer
 * - Fixed bottom `Ketebalan` and `Opasitas` sliders with `−` / `+` fine steppers
 */
@Composable
fun BrushPickerPanel(
    brushes: List<BrushTipPreset>,
    activeBrushId: String,
    activeBrushSizePx: Float,
    activeBrushOpacity: Float,
    brushHardness: Float,
    brushSpacing: Float,
    brushScatter: Float,
    brushColor: Int,
    searchQuery: String,
    brushStabilizer: BrushStabilizerConfig = BrushStabilizerConfig(),
    onUpdateStabilizer: ((BrushStabilizerConfig) -> BrushStabilizerConfig) -> Unit = {},
    onSearchChange: (String) -> Unit,
    onSelectBrush: (String) -> Unit,
    onSizeChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onHardnessChange: (Float) -> Unit,
    onSpacingChange: (Float) -> Unit,
    onScatterChange: (Float) -> Unit,
    onCreateBrush: (String) -> Unit,
    onDuplicateBrush: (String) -> Unit,
    onRenameBrush: (String, String) -> Unit,
    onDeleteBrush: (String) -> Unit,
    onImportBrushes: () -> Unit,
    onExportAbr: (String?) -> Unit,
    onExportJson: (String?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableStateOf("Dasar") }
    var selectedCategory by remember { mutableStateOf("Semua") }
    var searchExpanded by remember { mutableStateOf(searchQuery.isNotBlank()) }
    var stabilizerExpanded by remember { mutableStateOf(false) }
    var detailBrushId by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<BrushTipPreset?>(null) }
    var exportMenuOpen by remember { mutableStateOf(false) }

    val activeBrush = remember(brushes, activeBrushId) {
        brushes.firstOrNull { it.id == activeBrushId } ?: brushes.firstOrNull()
    }

    val liveBannerPreset = remember(activeBrush, activeBrushSizePx, activeBrushOpacity, brushHardness, brushSpacing, brushScatter) {
        activeBrush?.copy(
            diameterPx = activeBrushSizePx,
            opacity = activeBrushOpacity,
            hardness = brushHardness,
            spacing = brushSpacing,
            scatter = brushScatter
        )
    }

    val filteredBrushes = remember(brushes, selectedTab, selectedCategory, searchQuery) {
        val q = searchQuery.trim()
        brushes.filter { preset ->
            val tabMatch = if (selectedTab == "Kustom") !preset.isBuiltIn else preset.isBuiltIn
            val catMatch = selectedTab == "Kustom" || selectedCategory == "Semua" ||
                preset.category.equals(selectedCategory, ignoreCase = true)
            val qMatch = q.isEmpty() || preset.name.contains(q, ignoreCase = true) ||
                preset.category.contains(q, ignoreCase = true)
            tabMatch && catMatch && qMatch
        }
    }

    val customCount = remember(brushes) { brushes.count { !it.isBuiltIn } }
    val detailBrush = remember(detailBrushId, brushes) {
        detailBrushId?.let { id -> brushes.firstOrNull { it.id == id } }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)),
        color = StudioSheet,
        border = BorderStroke(1.dp, StudioDivider),
        tonalElevation = 8.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            // 1. Header: Kuas (N) + actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Kuas (${brushes.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp),
                    color = InkPrimary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onImportBrushes,
                    modifier = Modifier.testTag("brush_import_btn")
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = "Impor kuas", tint = InkSecondary, modifier = Modifier.size(19.dp))
                }
                Box {
                    IconButton(
                        onClick = { exportMenuOpen = true },
                        modifier = Modifier.testTag("brush_export_btn")
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = "Ekspor kuas", tint = InkSecondary, modifier = Modifier.size(19.dp))
                    }
                    DropdownMenu(
                        expanded = exportMenuOpen,
                        onDismissRequest = { exportMenuOpen = false },
                        modifier = Modifier.background(StudioCardElevated)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Ekspor semua (.abr)", color = InkPrimary, style = MaterialTheme.typography.bodySmall) },
                            onClick = { exportMenuOpen = false; onExportAbr(null) }
                        )
                        DropdownMenuItem(
                            text = { Text("Ekspor semua (.json)", color = InkPrimary, style = MaterialTheme.typography.bodySmall) },
                            onClick = { exportMenuOpen = false; onExportJson(null) }
                        )
                        HorizontalDivider(color = StudioDivider)
                        DropdownMenuItem(
                            text = { Text("Ekspor kuas aktif (.json)", color = InkSecondary, style = MaterialTheme.typography.bodySmall) },
                            onClick = { exportMenuOpen = false; onExportJson(activeBrushId) }
                        )
                    }
                }
                IconButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("brush_create_btn")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Simpan kuas baru", tint = AccentCoral, modifier = Modifier.size(22.dp))
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("brush_picker_close")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup panel kuas", tint = InkSecondary, modifier = Modifier.size(20.dp))
                }
            }

            // 2. Full-width ibisPaint-style live S-curve paper preview banner
            if (liveBannerPreset != null) {
                val bannerBmp = remember(
                    liveBannerPreset.id,
                    liveBannerPreset.styleKind,
                    liveBannerPreset.diameterPx.roundToInt(),
                    (liveBannerPreset.opacity * 100).roundToInt(),
                    (liveBannerPreset.hardness * 100).roundToInt(),
                    (liveBannerPreset.scatter * 100).roundToInt(),
                    brushColor
                ) {
                    val useInk = brushColor.takeIf {
                        val lum = (Color(it).red * 0.299f + Color(it).green * 0.587f + Color(it).blue * 0.114f)
                        lum < 0.85f
                    } ?: PaperPreviewInk
                    BrushEngine.renderPreviewBitmap(liveBannerPreset, 680, 118, useInk)
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .height(64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(PaperPreviewBg)
                        .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
                        .testTag("brush_active_preview_banner")
                ) {
                    Image(
                        bitmap = bannerBmp.asImageBitmap(),
                        contentDescription = "Pratinjau ${liveBannerPreset.name}",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 12.dp, start = 4.dp, end = 4.dp)
                    )
                    Text(
                        text = liveBannerPreset.name,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = PaperPreviewMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }

            // 3. Dasar / Kustom tabs + Search toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioBackdrop)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BrushSourceTab(
                        label = "Dasar",
                        selected = selectedTab == "Dasar",
                        testTag = "brush_tab_dasar",
                        onClick = { selectedTab = "Dasar" },
                        modifier = Modifier.weight(1f)
                    )
                    BrushSourceTab(
                        label = if (customCount > 0) "Kustom ($customCount)" else "Kustom",
                        selected = selectedTab == "Kustom",
                        testTag = "brush_tab_kustom",
                        onClick = { selectedTab = "Kustom" },
                        modifier = Modifier.weight(1f)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (searchExpanded) AccentIvory else StudioCard)
                        .clickable {
                            searchExpanded = !searchExpanded
                            if (!searchExpanded) onSearchChange("")
                        }
                        .testTag("brush_search_toggle"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = "Cari kuas",
                        tint = if (searchExpanded) StudioBackdrop else AccentIvory,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = searchExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Cari nama kuas...", style = MaterialTheme.typography.bodySmall, color = InkMuted) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = InkMuted, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = InkPrimary),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = StudioBackdrop,
                        unfocusedContainerColor = StudioBackdrop,
                        focusedBorderColor = AccentIvory.copy(alpha = 0.6f),
                        unfocusedBorderColor = StudioDivider
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .testTag("brush_search_input")
                )
            }

            // 4. Two-Pane Body (Left vertical category rail + Right brush list with smooth S-curve previews)
            HorizontalDivider(color = StudioDivider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(268.dp)
            ) {
                if (selectedTab == "Dasar") {
                    Column(
                        modifier = Modifier
                            .width(66.dp)
                            .fillMaxHeight()
                            .background(StudioBackdrop)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        BrushCategories.forEach { cat ->
                            val selected = selectedCategory == cat.id
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedCategory = cat.id
                                        detailBrushId = null
                                    }
                                    .background(if (selected) StudioSheet else Color.Transparent)
                                    .padding(vertical = 9.dp)
                                    .testTag("brush_cat_${cat.id.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterStart)
                                            .width(3.dp)
                                            .height(26.dp)
                                            .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                                            .background(AccentCoral)
                                    )
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = cat.icon,
                                        contentDescription = cat.label,
                                        tint = if (selected) AccentCoral else InkSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = cat.label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) InkPrimary else InkMuted,
                                        maxLines = 1,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                    VerticalDivider(color = StudioDivider)
                }

                // Right column: Brush list OR Detail tuning sub-panel
                if (detailBrush != null) {
                    BrushDetailPane(
                        preset = detailBrush,
                        hardness = brushHardness,
                        spacing = brushSpacing,
                        scatter = brushScatter,
                        onBack = { detailBrushId = null },
                        onHardnessChange = onHardnessChange,
                        onSpacingChange = onSpacingChange,
                        onScatterChange = onScatterChange,
                        onRename = { renameTarget = detailBrush },
                        onDuplicate = {
                            onDuplicateBrush(detailBrush.id)
                            detailBrushId = null
                        },
                        onDelete = {
                            onDeleteBrush(detailBrush.id)
                            detailBrushId = null
                        },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                } else if (filteredBrushes.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Rounded.Brush, contentDescription = null, tint = InkMuted, modifier = Modifier.size(30.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (selectedTab == "Kustom") "Belum ada kuas kustom" else "Kuas tidak ditemukan",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkPrimary
                        )
                        if (selectedTab == "Kustom") {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Tekan tombol + di samping kuas mana saja untuk menyalin ke Kustom.",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(StudioSheet),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        items(filteredBrushes, key = { it.id }) { preset ->
                            val selected = preset.id == activeBrushId
                            BrushRowCard(
                                preset = preset,
                                selected = selected,
                                onSelect = { onSelectBrush(preset.id) },
                                onDuplicate = { onDuplicateBrush(preset.id) },
                                onOpenDetail = {
                                    onSelectBrush(preset.id)
                                    detailBrushId = preset.id
                                }
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = StudioDivider)

            // 5. Fixed Bottom Sliders: Stabilizer (collapsible) + Ketebalan & Opasitas
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val stabSummary = if (brushStabilizer.isSmoothingActive) {
                        "Stabilizer ${(brushStabilizer.strength * 100).roundToInt()}% ▾"
                    } else {
                        "Stabilizer & Fade ▾"
                    }
                    StudioPillButton(
                        text = stabSummary,
                        selected = stabilizerExpanded || brushStabilizer.isSmoothingActive,
                        onClick = { stabilizerExpanded = !stabilizerExpanded },
                        tag = "brush_stabilizer_toggle"
                    )
                    StudioPillButton(
                        text = if (brushStabilizer.forceFadeEnabled) "Fade ON" else "Fade OFF",
                        selected = brushStabilizer.forceFadeEnabled,
                        onClick = {
                            onUpdateStabilizer { it.copy(forceFadeEnabled = !it.forceFadeEnabled) }
                        },
                        tag = "brush_force_fade_toggle"
                    )
                }
                AnimatedVisibility(
                    visible = stabilizerExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioCard)
                            .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        BrushStepperSlider(
                            label = "Stabil",
                            value = brushStabilizer.strength,
                            range = 0f..0.95f,
                            step = 0.05f,
                            readout = "${(brushStabilizer.strength * 100).roundToInt()}%",
                            testTag = "brush_stabilizer_slider",
                            onValueChange = { v -> onUpdateStabilizer { it.copy(strength = v) } }
                        )
                        BrushStepperSlider(
                            label = "Tali",
                            value = brushStabilizer.lazyStringNorm,
                            range = 0f..1f,
                            step = 0.05f,
                            readout = "${(brushStabilizer.lazyStringNorm * 100).roundToInt()}%",
                            testTag = "brush_lazy_string_slider",
                            onValueChange = { v -> onUpdateStabilizer { it.copy(lazyStringNorm = v) } }
                        )
                        if (brushStabilizer.forceFadeEnabled) {
                            BrushStepperSlider(
                                label = "Fade",
                                value = brushStabilizer.forceFadeLength,
                                range = 0.05f..1f,
                                step = 0.05f,
                                readout = "${(brushStabilizer.forceFadeLength * 100).roundToInt()}%",
                                testTag = "brush_fade_length_slider",
                                onValueChange = { v -> onUpdateStabilizer { it.copy(forceFadeLength = v) } }
                            )
                        }
                    }
                }
                BrushStepperSlider(
                    label = "Ketebalan",
                    value = activeBrushSizePx,
                    range = 1f..100f,
                    step = 1f,
                    readout = String.format(Locale.US, "%.1fpx", activeBrushSizePx),
                    testTag = "brush_size_slider",
                    onValueChange = onSizeChange
                )
                BrushStepperSlider(
                    label = "Opasitas",
                    value = activeBrushOpacity,
                    range = 0.05f..1f,
                    step = 0.05f,
                    readout = "${(activeBrushOpacity * 100).roundToInt()}%",
                    testTag = "brush_opacity_slider",
                    onValueChange = onOpacityChange
                )
            }
        }
    }

    if (showCreateDialog) {
        var newName by remember { mutableStateOf("Kuas Kustom") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = StudioCardElevated,
            title = { Text("Simpan Kuas Baru", color = InkPrimary, style = MaterialTheme.typography.titleSmall) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Nama kuas") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("brush_create_name_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCreateBrush(newName)
                        selectedTab = "Kustom"
                        showCreateDialog = false
                    },
                    modifier = Modifier.testTag("brush_create_confirm")
                ) { Text("Simpan", color = AccentCoral) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Batal", color = InkSecondary) }
            }
        )
    }

    renameTarget?.let { target ->
        var editedName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = StudioCardElevated,
            title = { Text("Ganti Nama Kuas", color = InkPrimary, style = MaterialTheme.typography.titleSmall) },
            text = {
                OutlinedTextField(
                    value = editedName,
                    onValueChange = { editedName = it },
                    label = { Text("Nama baru") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameBrush(target.id, editedName)
                    renameTarget = null
                }) { Text("Simpan", color = AccentCoral) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Batal", color = InkSecondary) }
            }
        )
    }
}

@Composable
private fun BrushSourceTab(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) AccentIvory else Color.Transparent)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 12.sp
            ),
            color = if (selected) StudioBackdrop else InkSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun BrushRowCard(
    preset: BrushTipPreset,
    selected: Boolean,
    onSelect: () -> Unit,
    onDuplicate: () -> Unit,
    onOpenDetail: () -> Unit
) {
    val bmp = remember(preset.id, preset.styleKind, preset.diameterPx, preset.hardness, preset.opacity, preset.scatter) {
        cachedPreviewBitmap(preset, 360, 74, PaperPreviewInk)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(PaperPreviewBg)
            .border(
                width = if (selected) 2.2.dp else 0.8.dp,
                color = if (selected) AccentCoral else Color(0x33000000),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onSelect)
            .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            .testTag("brush_item_${preset.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = preset.name,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = Color(0xFF1A1C21),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = String.format(Locale.US, "%.1f", preset.diameterPx),
                    style = NumericReadoutStyle.copy(fontSize = 10.sp),
                    color = PaperPreviewMuted
                )
            }
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Goresan ${preset.name}",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(28.dp)
                    .clip(CircleShape)
                    .border(1.dp, Color(0x33000000), CircleShape)
                    .clickable(onClick = onDuplicate),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Salin ke Kustom", tint = Color(0xFF282C35), modifier = Modifier.size(16.dp))
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(28.dp)
                    .clip(CircleShape)
                    .border(1.dp, Color(0x33000000), CircleShape)
                    .clickable(onClick = onOpenDetail),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.ChevronRight, contentDescription = "Atur ${preset.name}", tint = Color(0xFF282C35), modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun BrushDetailPane(
    preset: BrushTipPreset,
    hardness: Float,
    spacing: Float,
    scatter: Float,
    onBack: () -> Unit,
    onHardnessChange: (Float) -> Unit,
    onSpacingChange: (Float) -> Unit,
    onScatterChange: (Float) -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(StudioSheet)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = preset.name,
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
                color = InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onBack) {
                Text("Kembali", color = AccentCoral, fontSize = 12.sp)
            }
        }

        BrushStepperSlider("Keras", hardness, 0.05f..1f, 0.05f, "${(hardness * 100).roundToInt()}%", "brush_detail_hardness", onHardnessChange)
        BrushStepperSlider("Spasi", spacing, 0.02f..0.8f, 0.04f, "${(spacing * 100).roundToInt()}%", "brush_detail_spacing", onSpacingChange)
        BrushStepperSlider("Sebar", scatter, 0f..1f, 0.05f, "${(scatter * 100).roundToInt()}%", "brush_detail_scatter", onScatterChange)

        HorizontalDivider(color = StudioDivider)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StudioPillButton("Duplikat", false, onDuplicate, "brush_detail_dup", modifier = Modifier.weight(1f))
            StudioPillButton("Ubah Nama", false, onRename, "brush_detail_rename", modifier = Modifier.weight(1f))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(StudioCard)
                .clickable(onClick = onDelete)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = AccentCoral, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Hapus Kuas", style = MaterialTheme.typography.labelSmall, color = AccentCoral)
        }
    }
}

@Composable
private fun BrushStepperSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    readout: String,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = InkSecondary,
            modifier = Modifier.width(56.dp),
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(28.dp)
                .clip(CircleShape)
                .background(StudioCard)
                .clickable { onValueChange((value - step).coerceIn(range.start, range.endInclusive)) },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Remove, contentDescription = "Kurangi $label", tint = InkPrimary, modifier = Modifier.size(14.dp))
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = AccentIvory,
                activeTrackColor = AccentIvory,
                inactiveTrackColor = StudioDivider
            ),
            modifier = Modifier.weight(1f).testTag(testTag)
        )
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(28.dp)
                .clip(CircleShape)
                .background(StudioCard)
                .clickable { onValueChange((value + step).coerceIn(range.start, range.endInclusive)) },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Tambah $label", tint = InkPrimary, modifier = Modifier.size(14.dp))
        }
        Text(
            text = readout,
            style = NumericReadoutStyle.copy(fontSize = 10.5.sp),
            color = InkPrimary,
            textAlign = TextAlign.End,
            modifier = Modifier.width(42.dp),
            maxLines = 1
        )
    }
}

@Composable
fun BrushStrokePreviewCanvas(
    preset: BrushTipPreset,
    strokeColor: Color,
    modifier: Modifier = Modifier
) {
    val bmp = remember(preset.id, preset.styleKind, preset.diameterPx, preset.hardness, preset.opacity, preset.scatter) {
        cachedPreviewBitmap(preset, 240, 64, PaperPreviewInk)
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(PaperPreviewBg),
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = preset.name,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize()
        )
    }
}
