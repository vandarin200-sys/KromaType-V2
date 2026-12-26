package com.example.engine.text

import com.example.engine.model.TextAlignMode
import com.example.engine.model.TextFontOption
import com.example.engine.model.TextOrientation
import java.util.UUID

/**
 * TypeR-inspired Text Management data models.
 * Workflow concepts (prefix-to-style matching, hierarchical style folders, page detection,
 * queue progression, and smart bubble fitting) inspired by ScanR/TypeR (MIT License).
 */
data class TextScriptPrefix(
    val id: String = UUID.randomUUID().toString(),
    val prefix: String,
    val styleId: String? = null,
    val colorArgb: Int = 0xFFD99B26.toInt(),
    val enabled: Boolean = true,
    val ignored: Boolean = false,
    val description: String = ""
)

data class TextStyleFolder(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val parentId: String? = null,
    val sortOrder: Int = 0
)

data class TextStylePreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val folderId: String? = null,
    val sortOrder: Int = 0,
    val assignedPrefix: String = "",
    val fontOption: TextFontOption = TextFontOption.COMIC,
    val customFontId: String? = null,
    val customFontName: String? = null,
    val fontWeight: Int = 700,
    val fontSizePx: Float = 56f,
    val lineHeightMul: Float = 1.12f,
    val kerning: Float = 0f,           // em adjustment (-0.1..0.4)
    val tracking: Float = 0f,          // letterSpacing (-0.05..0.6)
    val horizontalScale: Float = 1f,   // textScaleX (0.5..2.0)
    val verticalScale: Float = 1f,     // vertical scale multiplier (0.5..2.0)
    val align: TextAlignMode = TextAlignMode.CENTER,
    val baselineShiftPx: Float = 0f,   // vertical baseline offset (-60..60)
    val textColor: Int = 0xFF111214.toInt(),
    val strokeWidthPx: Float = 0f,
    val strokeColor: Int = 0xFFFFFFFF.toInt(),
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val allCaps: Boolean = false,
    val antiAlias: Boolean = true,
    val orientation: TextOrientation = TextOrientation.HORIZONTAL,
    val ligatures: Boolean = true,
    val shadowEnabled: Boolean = false,
    val shadowColor: Int = 0x99000000.toInt(),
    val shadowBlurPx: Float = 8f,
    val shadowOffsetX: Float = 3f,
    val shadowOffsetY: Float = 4f,
    val bgEnabled: Boolean = false,
    val bgColor: Int = 0xFFFFFFFF.toInt(),
    val bgAlpha: Float = 0.96f,
    val bgCornerRadiusPx: Float = 24f,
    val bgPaddingPx: Float = 20f,
    val bgBorderWidthPx: Float = 0f,
    val bgBorderColor: Int = 0xFF111214.toInt()
)

data class TextConditionalSpan(
    val start: Int,
    val end: Int,
    val styleTag: String? = null,
    val stylePresetId: String? = null,
    val bold: Boolean? = null,
    val italic: Boolean? = null,
    val textColor: Int? = null,
    val fontSizeScale: Float = 1f
)

data class TextScriptLine(
    val index: Int,
    val rawText: String,
    val cleanText: String,
    val pageNumber: Int,
    val pageLabel: String,
    val isPageHeader: Boolean = false,
    val isBlank: Boolean = false,
    val isIgnored: Boolean = false,
    val processed: Boolean = false,
    val matchedPrefixId: String? = null,
    val matchedPrefixText: String? = null,
    val matchedStyleId: String? = null,
    val spans: List<TextConditionalSpan> = emptyList()
)

data class TextScriptPage(
    val pageNumber: Int,
    val label: String,
    val lineCount: Int,
    val processedCount: Int
)

data class TextShortcutBindings(
    val nextLine: String = "Ctrl+Down",
    val prevLine: String = "Ctrl+Up",
    val insertActiveLine: String = "Ctrl+Enter",
    val toggleQueueTab: String = "Ctrl+Q",
    val openFullTextTab: String = "Ctrl+E"
)

data class TextScriptSettings(
    val prefixMatchingEnabled: Boolean = true,
    val ignorePrefixEnabled: Boolean = true,
    val autoStyleSelection: Boolean = true,
    val autoTextInsertion: Boolean = true,
    val autoAdvance: Boolean = true,
    val autoResize: Boolean = true,
    val minFontScale: Float = 0.55f,
    val defaultAlign: TextAlignMode = TextAlignMode.CENTER,
    val defaultStyleId: String? = null,
    val autoSaveProgress: Boolean = true,
    val skipBlankLines: Boolean = true,
    val ignoreTranslatorNotes: Boolean = true,
    val shortcuts: TextShortcutBindings = TextShortcutBindings()
)

enum class ScriptQueueFilter(val label: String) {
    ALL("Semua"),
    PENDING("Antre"),
    DONE("Selesai"),
    IGNORED("Diabaikan")
}

data class TextManagementState(
    val fullScriptText: String = "",
    val lines: List<TextScriptLine> = emptyList(),
    val pages: List<TextScriptPage> = emptyList(),
    val activePageNumber: Int = 1,
    val activeLineIndex: Int = -1,
    val prefixes: List<TextScriptPrefix> = emptyList(),
    val styleFolders: List<TextStyleFolder> = emptyList(),
    val stylePresets: List<TextStylePreset> = emptyList(),
    val selectedFolderId: String? = null,
    val settings: TextScriptSettings = TextScriptSettings(),
    val searchQuery: String = "",
    val replaceQuery: String = "",
    val queueFilter: ScriptQueueFilter = ScriptQueueFilter.ALL,
    val panelExpanded: Boolean = false
) {
    val activeLine: TextScriptLine?
        get() = lines.firstOrNull { it.index == activeLineIndex }

    val activePageLines: List<TextScriptLine>
        get() = lines.filter { it.pageNumber == activePageNumber && !it.isPageHeader }

    val queueableLines: List<TextScriptLine>
        get() = lines.filter { !it.isPageHeader && !it.isBlank && !it.isIgnored }

    val totalQueueCount: Int
        get() = queueableLines.size

    val processedQueueCount: Int
        get() = queueableLines.count { it.processed }

    val progressFraction: Float
        get() = if (totalQueueCount <= 0) 0f else (processedQueueCount.toFloat() / totalQueueCount).coerceIn(0f, 1f)
}
