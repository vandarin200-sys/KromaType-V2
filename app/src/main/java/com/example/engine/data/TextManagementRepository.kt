package com.example.engine.data

import android.content.Context
import android.graphics.Color
import com.example.engine.model.TextAlignMode
import com.example.engine.model.TextFontOption
import com.example.engine.model.TextOrientation
import com.example.engine.text.TextManagementState
import com.example.engine.text.TextScriptEngine
import com.example.engine.text.TextScriptPrefix
import com.example.engine.text.TextScriptSettings
import com.example.engine.text.TextShortcutBindings
import com.example.engine.text.TextStyleFolder
import com.example.engine.text.TextStylePreset
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Local offline persistence & JSON/TXT import-export repository for the Text Management System.
 * Stores script text, processed queue flags, prefixes, hierarchical style folders, text style
 * presets, and user shortcuts via SharedPreferences.
 */
object TextManagementRepository {

    private const val PREFS_NAME = "kroma_text_mgmt_v1"
    private const val KEY_STATE_JSON = "state_json"

    fun builtInFolders(): List<TextStyleFolder> = listOf(
        TextStyleFolder(id = "fld_dialog", name = "Dialog", parentId = null, sortOrder = 0),
        TextStyleFolder(id = "fld_dialog_std", name = "Utama", parentId = "fld_dialog", sortOrder = 1),
        TextStyleFolder(id = "fld_fx", name = "Ekspresi & SFX", parentId = null, sortOrder = 2),
        TextStyleFolder(id = "fld_narration", name = "Narasi & Catatan", parentId = null, sortOrder = 3)
    )

    fun builtInStyles(): List<TextStylePreset> = listOf(
        TextStylePreset(
            id = "sty_reg",
            name = "Regular Dialog",
            folderId = "fld_dialog_std",
            sortOrder = 0,
            assignedPrefix = "REG:",
            fontOption = TextFontOption.COMIC,
            fontWeight = 600,
            fontSizePx = 52f,
            lineHeightMul = 1.14f,
            align = TextAlignMode.CENTER,
            textColor = 0xFF111214.toInt()
        ),
        TextStylePreset(
            id = "sty_thought",
            name = "Thought",
            folderId = "fld_dialog_std",
            sortOrder = 1,
            assignedPrefix = "THOUGHT:",
            fontOption = TextFontOption.COMIC,
            fontWeight = 500,
            fontSizePx = 48f,
            italic = true,
            lineHeightMul = 1.16f,
            align = TextAlignMode.CENTER,
            textColor = 0xFF22262E.toInt()
        ),
        TextStylePreset(
            id = "sty_quote",
            name = "Dialog Khusus",
            folderId = "fld_dialog",
            sortOrder = 2,
            assignedPrefix = "\"\":",
            fontOption = TextFontOption.SERIF,
            fontWeight = 600,
            fontSizePx = 50f,
            italic = true,
            align = TextAlignMode.CENTER,
            textColor = 0xFF1A1D24.toInt()
        ),
        TextStylePreset(
            id = "sty_shout",
            name = "Shout",
            folderId = "fld_fx",
            sortOrder = 3,
            assignedPrefix = "SHOUT:",
            fontOption = TextFontOption.SANS_BOLD,
            fontWeight = 900,
            fontSizePx = 68f,
            bold = true,
            lineHeightMul = 1.04f,
            align = TextAlignMode.CENTER,
            textColor = 0xFF111214.toInt(),
            strokeWidthPx = 4f,
            strokeColor = 0xFFFFFFFF.toInt()
        ),
        TextStylePreset(
            id = "sty_sfx",
            name = "SFX",
            folderId = "fld_fx",
            sortOrder = 4,
            assignedPrefix = "SFX:",
            fontOption = TextFontOption.SANS_BOLD,
            fontWeight = 900,
            fontSizePx = 82f,
            bold = true,
            italic = true,
            tracking = 0.04f,
            align = TextAlignMode.CENTER,
            textColor = 0xFFD45C48.toInt(),
            strokeWidthPx = 6f,
            strokeColor = 0xFFFFFFFF.toInt(),
            shadowEnabled = true,
            shadowColor = 0x99000000.toInt(),
            shadowBlurPx = 8f
        ),
        TextStylePreset(
            id = "sty_expr",
            name = "Ekspresi ()",
            folderId = "fld_fx",
            sortOrder = 5,
            assignedPrefix = "():",
            fontOption = TextFontOption.SANS,
            fontWeight = 500,
            fontSizePx = 42f,
            italic = true,
            align = TextAlignMode.CENTER,
            textColor = 0xFF4A4E58.toInt()
        ),
        TextStylePreset(
            id = "sty_narration",
            name = "Narration",
            folderId = "fld_narration",
            sortOrder = 6,
            assignedPrefix = "NARRATION:",
            fontOption = TextFontOption.SERIF,
            fontWeight = 600,
            fontSizePx = 48f,
            lineHeightMul = 1.2f,
            align = TextAlignMode.LEFT,
            textColor = 0xFF111214.toInt(),
            bgEnabled = true,
            bgColor = 0xFFF7F4EC.toInt(),
            bgAlpha = 0.96f,
            bgCornerRadiusPx = 6f,
            bgPaddingPx = 22f,
            bgBorderWidthPx = 3f,
            bgBorderColor = 0xFF111214.toInt()
        ),
        TextStylePreset(
            id = "sty_status",
            name = "Keterangan Situasi",
            folderId = "fld_narration",
            sortOrder = 7,
            assignedPrefix = "ST:",
            fontOption = TextFontOption.MONO,
            fontWeight = 600,
            fontSizePx = 44f,
            align = TextAlignMode.CENTER,
            textColor = 0xFFFFFFFF.toInt(),
            strokeWidthPx = 4f,
            strokeColor = 0xFF111214.toInt()
        )
    )

    fun builtInPrefixes(): List<TextScriptPrefix> = listOf(
        TextScriptPrefix(id = "pfx_reg", prefix = "REG:", styleId = "sty_reg", colorArgb = 0xFF5C9276.toInt(), description = "Dialog biasa"),
        TextScriptPrefix(id = "pfx_thought", prefix = "THOUGHT:", styleId = "sty_thought", colorArgb = 0xFF5888AC.toInt(), description = "Pikiran dalam hati"),
        TextScriptPrefix(id = "pfx_sfx", prefix = "SFX:", styleId = "sty_sfx", colorArgb = 0xFFD45C48.toInt(), description = "Efek suara"),
        TextScriptPrefix(id = "pfx_shout", prefix = "SHOUT:", styleId = "sty_shout", colorArgb = 0xFFD99B26.toInt(), description = "Teriakan"),
        TextScriptPrefix(id = "pfx_narration", prefix = "NARRATION:", styleId = "sty_narration", colorArgb = 0xFF9C7EC9.toInt(), description = "Narasi kotak"),
        TextScriptPrefix(id = "pfx_expr", prefix = "():", styleId = "sty_expr", colorArgb = 0xFF7A808A.toInt(), description = "Ekspresi karakter"),
        TextScriptPrefix(id = "pfx_st", prefix = "ST:", styleId = "sty_status", colorArgb = 0xFF3E9E9E.toInt(), description = "Keterangan situasi"),
        TextScriptPrefix(id = "pfx_quote", prefix = "\"\":", styleId = "sty_quote", colorArgb = 0xFFC27A48.toInt(), description = "Dialog khusus"),
        TextScriptPrefix(id = "pfx_comment", prefix = "//", styleId = null, colorArgb = 0xFF6B707A.toInt(), ignored = true, description = "Catatan (diabaikan)")
    )

    fun defaultState(): TextManagementState {
        val prefixes = builtInPrefixes()
        val folders = builtInFolders()
        val styles = builtInStyles()
        val settings = TextScriptSettings(defaultStyleId = "sty_reg")
        return TextManagementState(
            fullScriptText = "",
            prefixes = prefixes,
            styleFolders = folders,
            stylePresets = styles,
            settings = settings
        )
    }

    fun load(context: Context): TextManagementState {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STATE_JSON, null)
            ?: return defaultState()
        return deserializeStateJson(raw).getOrElse { defaultState() }
    }

    fun save(context: Context, state: TextManagementState) {
        val encoded = serializeStateJson(state)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STATE_JSON, encoded)
            .apply()
    }

    fun serializeStateJson(state: TextManagementState): String = JSONObject().apply {
        put("version", 1)
        put("fullScriptText", state.fullScriptText)
        put("activePageNumber", state.activePageNumber)
        put("activeLineIndex", state.activeLineIndex)
        put("selectedFolderId", state.selectedFolderId ?: "")
        put("processedIndices", JSONArray().apply {
            state.lines.filter { it.processed }.forEach { line ->
                put(JSONObject().apply {
                    put("idx", line.index)
                    put("raw", line.rawText)
                })
            }
        })
        put("prefixes", serializePrefixes(state.prefixes))
        put("folders", serializeFolders(state.styleFolders))
        put("styles", serializeStyles(state.stylePresets))
        put("settings", serializeSettings(state.settings))
    }.toString()

    fun deserializeStateJson(raw: String): Result<TextManagementState> = runCatching {
        val root = JSONObject(raw)
        val fullScript = root.optString("fullScriptText", "")
        val prefixes = root.optJSONArray("prefixes")?.let { parsePrefixes(it) }?.takeIf { it.isNotEmpty() } ?: builtInPrefixes()
        val folders = root.optJSONArray("folders")?.let { parseFolders(it) } ?: builtInFolders()
        val styles = root.optJSONArray("styles")?.let { parseStyles(it) }?.takeIf { it.isNotEmpty() } ?: builtInStyles()
        val settings = root.optJSONObject("settings")?.let { parseSettings(it) } ?: TextScriptSettings(defaultStyleId = styles.firstOrNull()?.id)
        val prevProcessed = mutableMapOf<Int, Pair<String, Boolean>>()
        root.optJSONArray("processedIndices")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                prevProcessed[o.optInt("idx", -1)] = o.optString("raw", "") to true
            }
        }
        val preservePage = root.optInt("activePageNumber", 1)
        val preserveLine = root.optInt("activeLineIndex", -1)
        val (lines, pages, activePair) = TextScriptEngine.parseScript(
            rawScript = fullScript,
            prefixes = prefixes,
            styles = styles,
            settings = settings,
            previousProcessedRawByIdx = prevProcessed,
            preservePageNumber = preservePage,
            preserveLineIndex = preserveLine
        )
        TextManagementState(
            fullScriptText = fullScript,
            lines = lines,
            pages = pages,
            activePageNumber = activePair.first,
            activeLineIndex = activePair.second,
            prefixes = prefixes,
            styleFolders = folders,
            stylePresets = styles,
            selectedFolderId = root.optString("selectedFolderId", "").ifBlank { null },
            settings = settings
        )
    }

    data class ImportedStylePack(
        val packName: String,
        val folders: List<TextStyleFolder>,
        val styles: List<TextStylePreset>,
        val prefixes: List<TextScriptPrefix>,
        val unmatchedFontNames: List<String> = emptyList()
    )

    /** Normalizes font family/PostScript names for resilient matching (e.g. `CCVictorySpeech-Italic` == `CCVictorySpeech Italic`). */
    fun normalizeFontKey(name: String): String =
        name.lowercase().replace(Regex("[^a-z0-9]"), "")

    /** Converts Google Drive share links into direct download URLs; leaves direct HTTPS URLs intact. */
    fun convertGoogleDriveUrlToDownloadUrl(input: String): String {
        val trimmed = input.trim()
        val fileIdMatch = Regex("drive\\.google\\.com/file/d/([a-zA-Z0-9_-]+)").find(trimmed)
            ?: Regex("drive\\.google\\.com/(?:open|uc)\\?[^\\s]*id=([a-zA-Z0-9_-]+)").find(trimmed)
            ?: Regex("drive\\.usercontent\\.google\\.com/download\\?[^\\s]*id=([a-zA-Z0-9_-]+)").find(trimmed)
        val id = fileIdMatch?.groupValues?.getOrNull(1)
        return if (!id.isNullOrBlank()) {
            "https://drive.google.com/uc?export=download&id=$id"
        } else {
            trimmed
        }
    }

    /** Parses `#RGB`, `#RRGGBB`, or `#AARRGGBB` hex colors safely without throwing. */
    fun parseHexColor(raw: String?, fallback: Int): Int {
        if (raw.isNullOrBlank()) return fallback
        val clean = raw.trim().removePrefix("#")
        val expanded = when (clean.length) {
            3 -> clean.map { "$it$it" }.joinToString("")
            6, 8 -> clean
            else -> return fallback
        }
        val parsed = expanded.toLongOrNull(16) ?: return fallback
        return if (expanded.length == 6) {
            (0xFF000000L or parsed).toInt()
        } else {
            parsed.toInt()
        }
    }

    private fun parseRgbObject(obj: JSONObject?, fallback: Int): Int {
        if (obj == null) return fallback
        val r = (if (obj.has("red")) obj.optDouble("red", 0.0) else obj.optDouble("r", 0.0)).toInt().coerceIn(0, 255)
        val g = (if (obj.has("green")) obj.optDouble("green", 0.0) else obj.optDouble("g", 0.0)).toInt().coerceIn(0, 255)
        val b = (if (obj.has("blue")) obj.optDouble("blue", 0.0) else obj.optDouble("b", 0.0)).toInt().coerceIn(0, 255)
        return Color.argb(255, r, g, b)
    }

    private fun inferFallbackFontOption(fontName: String, fontStyle: String, bold: Boolean): TextFontOption {
        val hay = "$fontName $fontStyle".lowercase()
        return when {
            hay.contains("mono") || hay.contains("courier") || hay.contains("consolas") || hay.contains("code") -> TextFontOption.MONO
            hay.contains("serif") || hay.contains("times") || hay.contains("georgia") || hay.contains("garamond") -> TextFontOption.SERIF
            hay.contains("shout") || hay.contains("impact") || hay.contains("heavy") || hay.contains("black") -> TextFontOption.SANS_BOLD
            hay.contains("cc") || hay.contains("comic") || hay.contains("komika") || hay.contains("speech") ||
                hay.contains("tall") || hay.contains("hand") || hay.contains("heart") || hay.contains("friend") ||
                hay.contains("manga") || hay.contains("anime") || hay.contains("bb") -> TextFontOption.COMIC
            bold -> TextFontOption.SANS_BOLD
            else -> TextFontOption.SANS
        }
    }

    /** Exports folders, style presets, and linked prefixes as portable JSON. */
    fun exportStylesJson(
        folders: List<TextStyleFolder>,
        styles: List<TextStylePreset>,
        prefixes: List<TextScriptPrefix>
    ): String = JSONObject().apply {
        put("format", "kroma_text_styles_v1")
        put("folders", serializeFolders(folders))
        put("styles", serializeStyles(styles))
        put("prefixes", serializePrefixes(prefixes))
    }.toString(2)

    /** Imports folders, style presets, and optional prefixes from Kroma JSON (kept for backward compatibility). */
    fun importStylesJson(
        raw: String,
        installedFonts: List<CustomFontRecord> = emptyList()
    ): Result<Triple<List<TextStyleFolder>, List<TextStylePreset>, List<TextScriptPrefix>>> =
        importStylePackJson(raw, installedFonts).map { Triple(it.folders, it.styles, it.prefixes) }

    /**
     * Imports Kroma `kroma_text_styles_v1` JSON, TypeR `exportedStyles` JSON (e.g. `siikomik.json`),
     * bare arrays of TypeR styles, or prefix-only JSON arrays/objects.
     */
    fun importStylePackJson(
        raw: String,
        installedFonts: List<CustomFontRecord> = emptyList()
    ): Result<ImportedStylePack> = runCatching {
        val trimmed = raw.trim().removePrefix("\uFEFF")
        require(trimmed.isNotEmpty()) { "Isi file JSON kosong." }
        if (trimmed.startsWith("<!DOCTYPE", ignoreCase = true) || trimmed.startsWith("<html", ignoreCase = true)) {
            error("Respons berupa halaman HTML, bukan file JSON (pastikan link Google Drive publik).")
        }

        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            val isTypeRArray = (0 until arr.length()).any { i ->
                arr.optJSONObject(i)?.has("textProps") == true
            }
            if (isTypeRArray) {
                return@runCatching parseTypeRStyleArray("TypeR", arr, installedFonts)
            }
            val prefixes = parsePrefixes(arr)
            val styles = parseStyles(arr)
            require(prefixes.isNotEmpty() || styles.isNotEmpty()) { "Array JSON tidak berisi Prefix atau Text Styles." }
            return@runCatching ImportedStylePack(
                packName = "Impor JSON",
                folders = emptyList(),
                styles = styles,
                prefixes = prefixes
            )
        }

        val root = JSONObject(trimmed)
        val exportedStyles = root.optJSONArray("exportedStyles")
        if (exportedStyles != null) {
            val packName = root.optString("name", "").trim().ifBlank { "TypeR Import" }
            return@runCatching parseTypeRStyleArray(packName, exportedStyles, installedFonts)
        }
        if (root.has("textProps")) {
            val single = JSONArray().put(root)
            val packName = root.optString("name", "").trim().ifBlank { "TypeR Style" }
            return@runCatching parseTypeRStyleArray(packName, single, installedFonts)
        }

        val folders = root.optJSONArray("folders")?.let { parseFolders(it) }.orEmpty()
        val styles = root.optJSONArray("styles")?.let { parseStyles(it) }.orEmpty()
        val prefixes = root.optJSONArray("prefixes")?.let { parsePrefixes(it) }.orEmpty()
        require(styles.isNotEmpty() || folders.isNotEmpty() || prefixes.isNotEmpty()) {
            "File JSON tidak berisi data Prefix atau Text Styles yang valid."
        }
        val unmatched = styles.mapNotNull { st ->
            if (st.customFontId == null && !st.customFontName.isNullOrBlank()) st.customFontName else null
        }.distinct()
        ImportedStylePack(
            packName = root.optString("name", "").trim().ifBlank { "Kroma Styles" },
            folders = folders,
            styles = styles,
            prefixes = prefixes,
            unmatchedFontNames = unmatched
        )
    }

    private fun parseTypeRStyleArray(
        packName: String,
        arr: JSONArray,
        installedFonts: List<CustomFontRecord>
    ): ImportedStylePack {
        val folderId = "fld_typer_${normalizeFontKey(packName).ifBlank { UUID.randomUUID().toString().take(6) }}"
        val folder = TextStyleFolder(id = folderId, name = packName, parentId = null, sortOrder = 0)
        val styles = mutableListOf<TextStylePreset>()
        val prefixes = mutableListOf<TextScriptPrefix>()
        val claimedPrefixOwner = mutableMapOf<String, String>() // normalized prefix -> owning style name
        val unmatchedFonts = linkedSetOf<String>()

        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val styleName = item.optString("name", "").trim().ifBlank { "Style ${i + 1}" }
            val textProps = item.optJSONObject("textProps")
            val layerText = textProps?.optJSONObject("layerText")
            val textStyle = layerText?.optJSONArray("textStyleRange")?.optJSONObject(0)?.optJSONObject("textStyle")
            val paragraphStyle = layerText?.optJSONArray("paragraphStyleRange")?.optJSONObject(0)?.optJSONObject("paragraphStyle")

            val rawFontName = textStyle?.optString("fontName", "")?.trim().orEmpty()
            val rawPostScript = textStyle?.optString("fontPostScriptName", "")?.trim().orEmpty()
            val rawFontStyle = textStyle?.optString("fontStyleName", "")?.trim().orEmpty()
            val displayFontName = rawFontName.ifBlank { rawPostScript }.ifBlank { null }

            val matchedCustomFont = if (installedFonts.isNotEmpty()) {
                val psKey = normalizeFontKey(rawPostScript)
                val nameKey = normalizeFontKey(rawFontName)
                installedFonts.firstOrNull { f ->
                    val fk = normalizeFontKey(f.name)
                    (psKey.isNotEmpty() && fk == psKey) || (nameKey.isNotEmpty() && fk == nameKey)
                }
            } else null

            if (matchedCustomFont == null && !displayFontName.isNullOrBlank()) {
                val lower = displayFontName.lowercase()
                if (lower != "arial" && lower != "sans-serif" && lower != "serif" && lower != "monospace") {
                    unmatchedFonts.add(displayFontName)
                }
            }

            val styleHay = "$rawFontStyle $rawPostScript $rawFontName".lowercase()
            val isItalic = (textStyle?.optBoolean("syntheticItalic", false) == true) ||
                styleHay.contains("italic") || styleHay.contains("oblique")
            val isBold = (textStyle?.optBoolean("syntheticBold", false) == true) ||
                styleHay.contains("bold") || styleHay.contains("black") || styleHay.contains("heavy")
            val fontWeight = when {
                styleHay.contains("black") || styleHay.contains("heavy") -> 900
                isBold -> 700
                styleHay.contains("semibold") || styleHay.contains("demi") -> 600
                styleHay.contains("medium") -> 500
                else -> 400
            }

            val sizePx = (textStyle?.optDouble("size", 40.0)?.toFloat() ?: 40f).coerceIn(14f, 220f)
            val hScale = ((textStyle?.optDouble("horizontalScale", 100.0)?.toFloat() ?: 100f) / 100f).coerceIn(0.25f, 4f)
            val vScale = ((textStyle?.optDouble("verticalScale", 100.0)?.toFloat() ?: 100f) / 100f).coerceIn(0.25f, 4f)
            val tracking = ((textStyle?.optDouble("tracking", 0.0)?.toFloat() ?: 0f) / 1000f).coerceIn(-0.1f, 0.6f)
            val baselineShift = (textStyle?.optDouble("baselineShift", 0.0)?.toFloat() ?: 0f).coerceIn(-60f, 60f)
            val fontCaps = textStyle?.optString("fontCaps", "normal")?.lowercase().orEmpty()
            val allCaps = fontCaps == "allcaps" || fontCaps == "smallcaps"
            val ligatures = textStyle?.optBoolean("ligature", true) ?: true
            val textColor = parseRgbObject(textStyle?.optJSONObject("color"), 0xFF111214.toInt())

            val antiAlias = !layerText?.optString("antiAlias", "antiAliasSmooth").equals("antiAliasNone", ignoreCase = true)
            val orientation = if (layerText?.optString("orientation", "horizontal").equals("vertical", ignoreCase = true)) {
                TextOrientation.VERTICAL
            } else {
                TextOrientation.HORIZONTAL
            }

            val alignStr = paragraphStyle?.optString("alignment", "center")?.lowercase().orEmpty()
            val align = when {
                alignStr.startsWith("left") -> TextAlignMode.LEFT
                alignStr.startsWith("right") -> TextAlignMode.RIGHT
                else -> TextAlignMode.CENTER
            }
            val autoLeadingPct = paragraphStyle?.optDouble("autoLeadingPercentage", Double.NaN) ?: Double.NaN
            val explicitLeading = textStyle?.optDouble("leading", Double.NaN) ?: Double.NaN
            val lineHeightMul = when {
                !autoLeadingPct.isNaN() && autoLeadingPct in 0.7..2.6 -> autoLeadingPct.toFloat()
                !explicitLeading.isNaN() && explicitLeading > 4.0 && sizePx > 0f -> (explicitLeading / sizePx).toFloat().coerceIn(0.8f, 2.2f)
                else -> 1.12f
            }

            val strokeObj = item.optJSONObject("stroke")
            val strokeEnabled = strokeObj?.optBoolean("enabled", false) == true
            val strokeSize = if (strokeEnabled) (strokeObj?.optDouble("size", 0.0)?.toFloat() ?: 0f).coerceIn(0f, 24f) else 0f
            val strokeOpacity = ((strokeObj?.optDouble("opacity", 100.0)?.toFloat() ?: 100f) / 100f).coerceIn(0f, 1f)
            val rawStrokeColor = parseRgbObject(strokeObj?.optJSONObject("color"), 0xFFFFFFFF.toInt())
            val strokeColor = Color.argb(
                (strokeOpacity * 255f).toInt().coerceIn(0, 255),
                Color.red(rawStrokeColor),
                Color.green(rawStrokeColor),
                Color.blue(rawStrokeColor)
            )

            // Parse prefixes list, deduping case-insensitively within the style
            val rawPrefixArr = item.optJSONArray("prefixes")
            val uniqueStylePrefixes = linkedMapOf<String, String>() // lower -> original display casing
            if (rawPrefixArr != null) {
                for (pIdx in 0 until rawPrefixArr.length()) {
                    val token = rawPrefixArr.optString(pIdx, "").trim()
                    if (token.isNotEmpty()) {
                        uniqueStylePrefixes.putIfAbsent(token.lowercase(), token)
                    }
                }
            }
            val primaryPrefix = uniqueStylePrefixes.values.firstOrNull().orEmpty()
            val prefixColor = parseHexColor(item.optString("prefixColor", ""), 0xFFFFF3B0.toInt())

            val styleId = "sty_typer_${normalizeFontKey(packName)}_${normalizeFontKey(styleName).ifBlank { i.toString() }}_$i"
            styles.add(
                TextStylePreset(
                    id = styleId,
                    name = styleName,
                    folderId = folderId,
                    sortOrder = i,
                    assignedPrefix = primaryPrefix,
                    fontOption = inferFallbackFontOption(displayFontName.orEmpty(), rawFontStyle, isBold),
                    customFontId = matchedCustomFont?.id,
                    customFontName = matchedCustomFont?.name ?: displayFontName,
                    fontWeight = fontWeight,
                    fontSizePx = sizePx,
                    lineHeightMul = lineHeightMul,
                    kerning = 0f,
                    tracking = tracking,
                    horizontalScale = hScale,
                    verticalScale = vScale,
                    align = align,
                    baselineShiftPx = baselineShift,
                    textColor = textColor,
                    strokeWidthPx = strokeSize,
                    strokeColor = strokeColor,
                    bold = isBold,
                    italic = isItalic,
                    underline = false,
                    strikethrough = false,
                    allCaps = allCaps,
                    antiAlias = antiAlias,
                    orientation = orientation,
                    ligatures = ligatures
                )
            )

            uniqueStylePrefixes.forEach { (lowerKey, displayToken) ->
                val existingOwner = claimedPrefixOwner[lowerKey]
                val isConflict = existingOwner != null && existingOwner != styleName
                if (!isConflict) {
                    claimedPrefixOwner[lowerKey] = styleName
                }
                prefixes.add(
                    TextScriptPrefix(
                        id = "pfx_typer_${normalizeFontKey(packName)}_${styleId}_${lowerKey.hashCode()}",
                        prefix = displayToken,
                        styleId = styleId,
                        colorArgb = prefixColor,
                        enabled = !isConflict,
                        ignored = false,
                        description = if (isConflict) "$styleName (duplikat dgn $existingOwner)" else styleName
                    )
                )
            }
        }

        require(styles.isNotEmpty()) { "File TypeR JSON tidak berisi exportedStyles." }
        return ImportedStylePack(
            packName = packName,
            folders = listOf(folder),
            styles = styles,
            prefixes = prefixes,
            unmatchedFontNames = unmatchedFonts.toList()
        )
    }

    private fun serializePrefixes(list: List<TextScriptPrefix>): JSONArray = JSONArray().apply {
        list.forEach { p ->
            put(JSONObject().apply {
                put("id", p.id)
                put("prefix", p.prefix)
                put("styleId", p.styleId ?: "")
                put("color", p.colorArgb)
                put("enabled", p.enabled)
                put("ignored", p.ignored)
                put("desc", p.description)
            })
        }
    }

    private fun parsePrefixes(arr: JSONArray): List<TextScriptPrefix> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val prefix = o.optString("prefix", "")
            if (prefix.isBlank()) continue
            add(
                TextScriptPrefix(
                    id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                    prefix = prefix,
                    styleId = o.optString("styleId", "").ifBlank { null },
                    colorArgb = o.optInt("color", 0xFFD99B26.toInt()),
                    enabled = o.optBoolean("enabled", true),
                    ignored = o.optBoolean("ignored", false),
                    description = o.optString("desc", "")
                )
            )
        }
    }

    private fun serializeFolders(list: List<TextStyleFolder>): JSONArray = JSONArray().apply {
        list.forEach { f ->
            put(JSONObject().apply {
                put("id", f.id)
                put("name", f.name)
                put("parentId", f.parentId ?: "")
                put("order", f.sortOrder)
            })
        }
    }

    private fun parseFolders(arr: JSONArray): List<TextStyleFolder> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name", "").trim()
            if (name.isBlank()) continue
            add(
                TextStyleFolder(
                    id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                    name = name,
                    parentId = o.optString("parentId", "").ifBlank { null },
                    sortOrder = o.optInt("order", i)
                )
            )
        }
    }

    private fun serializeStyles(list: List<TextStylePreset>): JSONArray = JSONArray().apply {
        list.forEach { s ->
            put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("folderId", s.folderId ?: "")
                put("order", s.sortOrder)
                put("pfx", s.assignedPrefix)
                put("fontOpt", s.fontOption.name)
                put("cFontId", s.customFontId ?: "")
                put("cFontName", s.customFontName ?: "")
                put("weight", s.fontWeight)
                put("size", s.fontSizePx.toDouble())
                put("lh", s.lineHeightMul.toDouble())
                put("kern", s.kerning.toDouble())
                put("track", s.tracking.toDouble())
                put("sx", s.horizontalScale.toDouble())
                put("sy", s.verticalScale.toDouble())
                put("align", s.align.name)
                put("base", s.baselineShiftPx.toDouble())
                put("color", s.textColor)
                put("stW", s.strokeWidthPx.toDouble())
                put("stC", s.strokeColor)
                put("b", s.bold)
                put("i", s.italic)
                put("u", s.underline)
                put("s", s.strikethrough)
                put("caps", s.allCaps)
                put("aa", s.antiAlias)
                put("dir", s.orientation.name)
                put("lig", s.ligatures)
                put("shEn", s.shadowEnabled)
                put("shC", s.shadowColor)
                put("shB", s.shadowBlurPx.toDouble())
                put("shX", s.shadowOffsetX.toDouble())
                put("shY", s.shadowOffsetY.toDouble())
                put("bgEn", s.bgEnabled)
                put("bgC", s.bgColor)
                put("bgA", s.bgAlpha.toDouble())
                put("bgR", s.bgCornerRadiusPx.toDouble())
                put("bgP", s.bgPaddingPx.toDouble())
                put("bgBW", s.bgBorderWidthPx.toDouble())
                put("bgBC", s.bgBorderColor)
            })
        }
    }

    private fun parseStyles(arr: JSONArray): List<TextStylePreset> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name", "").trim()
            if (name.isBlank()) continue
            add(
                TextStylePreset(
                    id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                    name = name,
                    folderId = o.optString("folderId", "").ifBlank { null },
                    sortOrder = o.optInt("order", i),
                    assignedPrefix = o.optString("pfx", ""),
                    fontOption = runCatching { TextFontOption.valueOf(o.optString("fontOpt", "COMIC")) }.getOrDefault(TextFontOption.COMIC),
                    customFontId = o.optString("cFontId", "").ifBlank { null },
                    customFontName = o.optString("cFontName", "").ifBlank { null },
                    fontWeight = o.optInt("weight", 700),
                    fontSizePx = o.optDouble("size", 56.0).toFloat(),
                    lineHeightMul = o.optDouble("lh", 1.12).toFloat(),
                    kerning = o.optDouble("kern", 0.0).toFloat(),
                    tracking = o.optDouble("track", 0.0).toFloat(),
                    horizontalScale = o.optDouble("sx", 1.0).toFloat(),
                    verticalScale = o.optDouble("sy", 1.0).toFloat(),
                    align = runCatching { TextAlignMode.valueOf(o.optString("align", "CENTER")) }.getOrDefault(TextAlignMode.CENTER),
                    baselineShiftPx = o.optDouble("base", 0.0).toFloat(),
                    textColor = o.optInt("color", 0xFF111214.toInt()),
                    strokeWidthPx = o.optDouble("stW", 0.0).toFloat(),
                    strokeColor = o.optInt("stC", 0xFFFFFFFF.toInt()),
                    bold = o.optBoolean("b", false),
                    italic = o.optBoolean("i", false),
                    underline = o.optBoolean("u", false),
                    strikethrough = o.optBoolean("s", false),
                    allCaps = o.optBoolean("caps", false),
                    antiAlias = o.optBoolean("aa", true),
                    orientation = runCatching { TextOrientation.valueOf(o.optString("dir", "HORIZONTAL")) }.getOrDefault(TextOrientation.HORIZONTAL),
                    ligatures = o.optBoolean("lig", true),
                    shadowEnabled = o.optBoolean("shEn", false),
                    shadowColor = o.optInt("shC", 0x99000000.toInt()),
                    shadowBlurPx = o.optDouble("shB", 8.0).toFloat(),
                    shadowOffsetX = o.optDouble("shX", 3.0).toFloat(),
                    shadowOffsetY = o.optDouble("shY", 4.0).toFloat(),
                    bgEnabled = o.optBoolean("bgEn", false),
                    bgColor = o.optInt("bgC", 0xFFFFFFFF.toInt()),
                    bgAlpha = o.optDouble("bgA", 0.96).toFloat(),
                    bgCornerRadiusPx = o.optDouble("bgR", 24.0).toFloat(),
                    bgPaddingPx = o.optDouble("bgP", 20.0).toFloat(),
                    bgBorderWidthPx = o.optDouble("bgBW", 0.0).toFloat(),
                    bgBorderColor = o.optInt("bgBC", 0xFF111214.toInt())
                )
            )
        }
    }

    private fun serializeSettings(s: TextScriptSettings): JSONObject = JSONObject().apply {
        put("prefixMatching", s.prefixMatchingEnabled)
        put("ignorePrefix", s.ignorePrefixEnabled)
        put("autoStyle", s.autoStyleSelection)
        put("autoInsert", s.autoTextInsertion)
        put("autoAdvance", s.autoAdvance)
        put("autoResize", s.autoResize)
        put("minFontScale", s.minFontScale.toDouble())
        put("defaultAlign", s.defaultAlign.name)
        put("defaultStyleId", s.defaultStyleId ?: "")
        put("autoSave", s.autoSaveProgress)
        put("skipBlank", s.skipBlankLines)
        put("ignoreNotes", s.ignoreTranslatorNotes)
        put("shortcuts", JSONObject().apply {
            put("next", s.shortcuts.nextLine)
            put("prev", s.shortcuts.prevLine)
            put("insert", s.shortcuts.insertActiveLine)
            put("queue", s.shortcuts.toggleQueueTab)
            put("full", s.shortcuts.openFullTextTab)
        })
    }

    private fun parseSettings(o: JSONObject): TextScriptSettings {
        val sc = o.optJSONObject("shortcuts")
        return TextScriptSettings(
            prefixMatchingEnabled = o.optBoolean("prefixMatching", true),
            ignorePrefixEnabled = o.optBoolean("ignorePrefix", true),
            autoStyleSelection = o.optBoolean("autoStyle", true),
            autoTextInsertion = o.optBoolean("autoInsert", true),
            autoAdvance = o.optBoolean("autoAdvance", true),
            autoResize = o.optBoolean("autoResize", true),
            minFontScale = o.optDouble("minFontScale", 0.55).toFloat().coerceIn(0.25f, 1f),
            defaultAlign = runCatching { TextAlignMode.valueOf(o.optString("defaultAlign", "CENTER")) }.getOrDefault(TextAlignMode.CENTER),
            defaultStyleId = o.optString("defaultStyleId", "").ifBlank { null },
            autoSaveProgress = o.optBoolean("autoSave", true),
            skipBlankLines = o.optBoolean("skipBlank", true),
            ignoreTranslatorNotes = o.optBoolean("ignoreNotes", true),
            shortcuts = TextShortcutBindings(
                nextLine = sc?.optString("next", "Ctrl+Down") ?: "Ctrl+Down",
                prevLine = sc?.optString("prev", "Ctrl+Up") ?: "Ctrl+Up",
                insertActiveLine = sc?.optString("insert", "Ctrl+Enter") ?: "Ctrl+Enter",
                toggleQueueTab = sc?.optString("queue", "Ctrl+Q") ?: "Ctrl+Q",
                openFullTextTab = sc?.optString("full", "Ctrl+E") ?: "Ctrl+E"
            )
        )
    }
}
