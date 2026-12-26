package com.example.ui.components

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.data.CustomFontRecord
import com.example.engine.data.GoogleFontResult
import com.example.engine.model.TextFontOption
import com.example.engine.shader.TextRenderer
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet
import kotlinx.coroutines.delay

/**
 * Large modal font picker box showing real visual font thumbnails (the preview text matches
 * the font's own name rendered in its real Typeface), live local + Google Fonts search,
 * one-tap Google Fonts download/auto-install, and SAF .ttf/.otf device font installation.
 */
@Composable
fun FontPickerDialog(
    selectedBuiltIn: TextFontOption,
    selectedCustomFontId: String?,
    customFonts: List<CustomFontRecord>,
    googleResults: List<GoogleFontResult> = emptyList(),
    googleSearching: Boolean = false,
    googleInstallingFamily: String? = null,
    googleError: String? = null,
    onSearchGoogle: (String) -> Unit = {},
    onInstallGoogleFont: (String) -> Unit = {},
    onSelectBuiltIn: (TextFontOption) -> Unit,
    onSelectCustom: (CustomFontRecord) -> Unit,
    onDeleteCustom: (CustomFontRecord) -> Unit,
    onInstallFromDevice: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val trimmed = query.trim()

    LaunchedEffect(trimmed) {
        if (trimmed.length >= 2) {
            delay(320L)
            onSearchGoogle(trimmed)
        } else {
            onSearchGoogle("")
        }
    }

    val filteredCustom = remember(customFonts, trimmed) {
        if (trimmed.isEmpty()) customFonts
        else customFonts.filter { it.name.contains(trimmed, ignoreCase = true) }
    }
    val filteredBuiltIn = remember(trimmed) {
        if (trimmed.isEmpty()) TextFontOption.entries
        else TextFontOption.entries.filter { it.label.contains(trimmed, ignoreCase = true) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.84f)
                .clip(RoundedCornerShape(18.dp))
                .background(StudioSheet)
                .border(1.dp, StudioDivider, RoundedCornerShape(18.dp))
                .testTag("font_picker_dialog")
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(start = 18.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pilih Fon",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = InkPrimary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("font_picker_close")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup", tint = InkSecondary, modifier = Modifier.size(22.dp))
                }
            }

            HorizontalDivider(color = StudioDivider, thickness = 1.dp)

            // Search bar (filters local + built-in + Google Fonts live)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioBackdrop)
                    .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Cari fon atau Google Fonts...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkMuted
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = InkPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(AccentCoral),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("font_search_input")
                    )
                }
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Hapus pencarian", tint = InkMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Prominent button to install .ttf / .otf font from device
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 8.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AccentIvory)
                    .clickable(onClick = onInstallFromDevice)
                    .padding(horizontal = 14.dp)
                    .testTag("install_device_font_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = StudioBackdrop, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Pasang Fon dari Perangkat (.ttf / .otf)",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                    color = StudioBackdrop
                )
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Google Fonts online search results section
                if (trimmed.length >= 2) {
                    item(key = "google_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Google Fonts · \"$trimmed\"",
                                style = MaterialTheme.typography.labelSmall,
                                color = AccentCoral
                            )
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        val qEnc = Uri.encode("$trimmed font google fonts ttf")
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$qEnc"))
                                            )
                                        }
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(14.dp))
                                Text("Cari di Google", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = InkSecondary)
                            }
                        }
                    }

                    if (googleSearching) {
                        item(key = "google_loading") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(StudioCard)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(color = AccentIvory, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text("Mencari di Google Fonts...", style = MaterialTheme.typography.bodySmall, color = InkSecondary)
                            }
                        }
                    } else if (googleError != null) {
                        item(key = "google_error") {
                            Text(
                                text = googleError,
                                style = MaterialTheme.typography.bodySmall,
                                color = AccentCoral,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                            )
                        }
                    } else if (googleResults.isEmpty()) {
                        item(key = "google_empty") {
                            Text(
                                text = "Tidak ditemukan di katalog. Coba ketik nama fon lain atau buka \"Cari di Google\".",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                            )
                        }
                    } else {
                        items(googleResults, key = { "gf_${it.family}" }) { gf ->
                            val alreadyInstalled = customFonts.firstOrNull { it.name.equals(gf.family, ignoreCase = true) }
                            val isInstalling = googleInstallingFamily.equals(gf.family, ignoreCase = true)
                            GoogleFontResultRow(
                                result = gf,
                                installed = alreadyInstalled,
                                installing = isInstalling,
                                onAction = {
                                    if (alreadyInstalled != null) onSelectCustom(alreadyInstalled)
                                    else onInstallGoogleFont(gf.family)
                                }
                            )
                        }
                    }
                }

                // Installed device & Google fonts
                if (filteredCustom.isNotEmpty()) {
                    item(key = "custom_header") {
                        Text(
                            text = "Fon Terpasang (${filteredCustom.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSecondary,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                        )
                    }
                    items(filteredCustom, key = { it.id }) { font ->
                        val tf = remember(font.id, font.filePath) {
                            TextRenderer.customTypefaceFor(font.id)
                                ?: runCatching { Typeface.createFromFile(font.filePath) }.getOrNull()
                        }
                        FontThumbnailCard(
                            fontName = font.name,
                            badge = font.source,
                            typeface = tf,
                            selected = selectedCustomFontId == font.id,
                            onSelect = { onSelectCustom(font) },
                            onDelete = { onDeleteCustom(font) }
                        )
                    }
                }

                // Built-in fonts
                if (filteredBuiltIn.isNotEmpty()) {
                    item(key = "builtin_header") {
                        Text(
                            text = "Fon Bawaan",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSecondary,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                        )
                    }
                    items(filteredBuiltIn, key = { it.name }) { opt ->
                        val tf = remember(opt) { TextRenderer.typefaceFor(opt) }
                        FontThumbnailCard(
                            fontName = opt.label,
                            badge = "Bawaan",
                            typeface = tf,
                            selected = selectedCustomFontId == null && selectedBuiltIn == opt,
                            onSelect = { onSelectBuiltIn(opt) },
                            onDelete = null
                        )
                    }
                }

                if (trimmed.isEmpty()) {
                    item(key = "google_hint") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 14.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(StudioBackdrop)
                                .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "Tip: Ketik nama fon (mis. \"Poppins\", \"Bangers\", \"Anton\", \"Comic Neue\", \"Noto Sans\") untuk mencari dan memasang langsung dari Google Fonts.",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = InkMuted
                            )
                        }
                    }
                } else {
                    item(key = "bottom_spacer") {
                        Spacer(Modifier.height(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun GoogleFontResultRow(
    result: GoogleFontResult,
    installed: CustomFontRecord?,
    installing: Boolean,
    onAction: () -> Unit
) {
    val tf = remember(installed?.id) {
        installed?.let { TextRenderer.customTypefaceFor(it.id) }
    }
    val fontFamily = remember(tf) { if (tf != null) FontFamily(tf) else FontFamily.Default }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioCard)
            .border(1.dp, if (installed != null) AccentIvory.copy(alpha = 0.45f) else StudioDivider, RoundedCornerShape(10.dp))
            .clickable(enabled = !installing, onClick = onAction)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("google_font_${result.family.lowercase().replace(' ', '_')}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = result.family,
                fontFamily = fontFamily,
                fontSize = 17.sp,
                color = InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = result.category,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = InkMuted
            )
        }
        Spacer(Modifier.width(8.dp))
        when {
            installing -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CircularProgressIndicator(color = AccentCoral, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text("Pasang...", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
                }
            }
            installed != null -> {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(StudioCardElevated)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = AccentIvory, modifier = Modifier.size(14.dp))
                    Text("Pakai", style = MaterialTheme.typography.labelSmall, color = AccentIvory)
                }
            }
            else -> {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(AccentCoral)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, tint = Color(0xFF111214), modifier = Modifier.size(14.dp))
                    Text("Pasang", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = Color(0xFF111214))
                }
            }
        }
    }
}

@Composable
private fun FontThumbnailCard(
    fontName: String,
    badge: String,
    typeface: Typeface?,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val fontFamily = remember(typeface) {
        if (typeface != null) FontFamily(typeface) else FontFamily.Default
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) StudioCardElevated else StudioCard)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) AccentCoral else StudioDivider,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onSelect)
            .padding(start = 16.dp, end = if (onDelete != null) 4.dp else 14.dp, top = 12.dp, bottom = 12.dp)
            .testTag("font_card_${fontName.lowercase().replace(' ', '_')}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = fontName,
                fontFamily = fontFamily,
                fontSize = 24.sp,
                lineHeight = 28.sp,
                color = Color(0xFFF6F6F4),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = if (selected) AccentCoral else InkMuted
            )
        }

        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Dipilih",
                tint = AccentCoral,
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(20.dp)
            )
        }

        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Hapus fon",
                    tint = InkMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
