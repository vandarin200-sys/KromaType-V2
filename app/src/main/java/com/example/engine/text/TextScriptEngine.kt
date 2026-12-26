package com.example.engine.text

import com.example.engine.model.TextBoxState
import com.example.engine.shader.TextRenderer
import kotlin.math.max
import kotlin.math.min

/**
 * Pure offline script parsing, page detection, prefix matching, conditional formatting
 * (`{{SHOUT: text}}`), Markdown inline (`**bold**` / `*italic*`), and smart bubble auto-fit engine.
 */
object TextScriptEngine {

    private val pageHeaderPatterns = listOf(
        // Markdown header: ## Page 1, # Page 2 - Title
        Regex("^#{1,6}\\s*(?:page|hal(?:aman)?|pg)\\.?\\s*(\\d+)(?:\\s*[:\\-–—]\\s*(.*))?\\s*$", RegexOption.IGNORE_CASE),
        // Bracketed: [Page 1], [Page 1 - Title]
        Regex("^\\[\\s*(?:page|hal(?:aman)?|pg)\\.?\\s*(\\d+)(?:\\s*[:\\-–—]\\s*(.*))?\\s*\\]\\s*$", RegexOption.IGNORE_CASE),
        // Standard: Page 1, Page 1:, Page 1 - Chapter Title
        Regex("^(?:page|hal(?:aman)?|pg)\\.?\\s*(\\d+)(?:\\s*[:\\-–—]\\s*(.*))?\\s*$", RegexOption.IGNORE_CASE)
    )

    private val translatorNoteRegex = Regex(
        "^(?://|#\\s*note\\b|tl\\s*:|tn\\s*:|t/n\\s*:|note\\s*:|catatan\\s*:|pr\\s*:|ed\\s*:)",
        RegexOption.IGNORE_CASE
    )

    private val conditionalMarkerRegex = Regex("\\{\\{\\s*([^:{}]+?)\\s*:\\s*([^{}]*?)\\s*\\}\\}")

    data class PageHeaderMatch(
        val pageNumber: Int,
        val label: String
    )

    data class PrefixMatchResult(
        val prefix: TextScriptPrefix,
        val strippedText: String,
        val rawMatched: String
    )

    data class FormattedTextResult(
        val cleanText: String,
        val spans: List<TextConditionalSpan>
    )

    /** Detects page headers such as `Page 1`, `Page 1:`, `Page 1 - Title`, `[Page 1]`, `## Page 1`. */
    fun detectPageHeader(line: String): PageHeaderMatch? {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return null
        if (com.example.engine.core.NativeRustCore.isLoaded) {
            return com.example.engine.core.NativeRustCore.detectPageHeader(trimmed)
                ?.let { (num, label) -> PageHeaderMatch(num, label) }
        }
        for (regex in pageHeaderPatterns) {
            val m = regex.matchEntire(trimmed) ?: continue
            val num = m.groupValues.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1) ?: continue
            val subtitle = m.groupValues.getOrNull(2)?.trim().orEmpty()
            val label = if (subtitle.isNotBlank()) "Page $num - $subtitle" else "Page $num"
            return PageHeaderMatch(num, label)
        }
        return null
    }

    private fun isValidPrefixBoundary(token: String, after: String): Boolean {
        val lastChar = token.trimEnd().lastOrNull() ?: return true
        // Symbol-ending prefixes (`:`, `()`, `""`, `“”`, `::`, `#`, `[]`, `<>`, `^^`, `//`) match even without space
        if (!lastChar.isLetterOrDigit()) return true
        // Alphanumeric-ending prefixes (`ST`, `Sfx`) require end-of-line, whitespace, or punctuation after the prefix
        val next = after.firstOrNull() ?: return true
        return next.isWhitespace() || next in ":;-–—.,!?([{\"“'’"
    }

    /** Matches the longest enabled prefix at the start of [line] (multi-word, `//`, `():`, `"":`, `“”:`, `ST`, `<>`, `^^` supported). */
    fun matchPrefix(
        line: String,
        prefixes: List<TextScriptPrefix>,
        enabled: Boolean = true
    ): PrefixMatchResult? {
        if (!enabled || line.isBlank()) return null
        val trimmedStart = line.trimStart()
        val candidates = prefixes
            .filter { it.enabled && it.prefix.isNotBlank() }
            .sortedByDescending { it.prefix.length }

        for (p in candidates) {
            val token = p.prefix
            if (trimmedStart.startsWith(token, ignoreCase = true)) {
                val rawRest = trimmedStart.substring(token.length)
                if (isValidPrefixBoundary(token, rawRest)) {
                    return PrefixMatchResult(
                        prefix = p,
                        strippedText = rawRest.trimStart(),
                        rawMatched = trimmedStart.substring(0, token.length)
                    )
                }
            }
            // Also support exact match without trailing space e.g. `"() :"` vs `"():"`
            val cleanToken = token.trimEnd()
            if (cleanToken.isNotEmpty() && cleanToken.length != token.length && trimmedStart.startsWith(cleanToken, ignoreCase = true)) {
                val rawRest = trimmedStart.substring(cleanToken.length)
                if (isValidPrefixBoundary(cleanToken, rawRest)) {
                    return PrefixMatchResult(
                        prefix = p,
                        strippedText = rawRest.trimStart(),
                        rawMatched = trimmedStart.substring(0, cleanToken.length)
                    )
                }
            }
        }
        return null
    }

    /**
     * Parses conditional inline markers `{{SHOUT: TEKS BESAR}}` AND Markdown `***bi***`, `**bold**`, `*italic*`.
     * Strips all markers from [FormattedTextResult.cleanText] and returns exact non-overlapping/nested spans.
     */
    fun parseInlineFormatting(
        input: String,
        prefixes: List<TextScriptPrefix>,
        styles: List<TextStylePreset>
    ): FormattedTextResult {
        if (input.isEmpty()) return FormattedTextResult("", emptyList())

        val sb = StringBuilder(input.length)
        val spans = mutableListOf<TextConditionalSpan>()
        var cursor = 0

        fun appendMarkdownSegment(seg: String, outerStyleTag: String? = null, outerPresetId: String? = null) {
            val segStart = sb.length
            var i = 0
            while (i < seg.length) {
                when {
                    seg.startsWith("***", i) -> {
                        val end = seg.indexOf("***", i + 3)
                        if (end > i + 3) {
                            val start = sb.length
                            val inner = seg.substring(i + 3, end)
                            sb.append(inner)
                            spans.add(TextConditionalSpan(start, sb.length, bold = true, italic = true))
                            i = end + 3
                            continue
                        }
                    }
                    seg.startsWith("**", i) -> {
                        val end = seg.indexOf("**", i + 2)
                        if (end > i + 2) {
                            val start = sb.length
                            val inner = seg.substring(i + 2, end)
                            sb.append(inner)
                            spans.add(TextConditionalSpan(start, sb.length, bold = true))
                            i = end + 2
                            continue
                        }
                    }
                    seg[i] == '*' -> {
                        val end = seg.indexOf('*', i + 1)
                        if (end > i + 1 && seg[i + 1] != ' ') {
                            val start = sb.length
                            val inner = seg.substring(i + 1, end)
                            sb.append(inner)
                            spans.add(TextConditionalSpan(start, sb.length, italic = true))
                            i = end + 1
                            continue
                        }
                    }
                }
                sb.append(seg[i])
                i++
            }
            if (outerStyleTag != null && sb.length > segStart) {
                val preset = resolveStyleForTag(outerStyleTag, prefixes, styles)
                spans.add(
                    TextConditionalSpan(
                        start = segStart,
                        end = sb.length,
                        styleTag = outerStyleTag,
                        stylePresetId = outerPresetId ?: preset?.id,
                        bold = preset?.let { it.bold || it.fontWeight >= 700 },
                        italic = preset?.italic,
                        textColor = preset?.textColor,
                        fontSizeScale = if (preset != null) (preset.fontSizePx / 56f).coerceIn(0.65f, 2.2f) else 1f
                    )
                )
            }
        }

        for (m in conditionalMarkerRegex.findAll(input)) {
            if (m.range.first > cursor) {
                appendMarkdownSegment(input.substring(cursor, m.range.first))
            }
            val rawTag = m.groupValues[1].trim()
            val innerText = m.groupValues[2]
            val preset = resolveStyleForTag(rawTag, prefixes, styles)
            appendMarkdownSegment(innerText, outerStyleTag = rawTag, outerPresetId = preset?.id)
            cursor = m.range.last + 1
        }
        if (cursor < input.length) {
            appendMarkdownSegment(input.substring(cursor))
        }
        return FormattedTextResult(sb.toString(), spans)
    }

    fun resolveStyleForTag(
        tag: String,
        prefixes: List<TextScriptPrefix>,
        styles: List<TextStylePreset>
    ): TextStylePreset? {
        val norm = tag.trim().trimEnd(':').lowercase()
        val matchedPrefix = prefixes.firstOrNull {
            it.enabled && it.prefix.trim().trimEnd(':').equals(norm, ignoreCase = true)
        }
        if (matchedPrefix?.styleId != null) {
            styles.firstOrNull { it.id == matchedPrefix.styleId }?.let { return it }
        }
        return styles.firstOrNull {
            it.name.equals(norm, ignoreCase = true) ||
                it.assignedPrefix.trim().trimEnd(':').equals(norm, ignoreCase = true)
        }
    }

    /** Parses the entire raw script into structured pages, lines, prefix matches, and inline spans. */
    fun parseScript(
        rawScript: String,
        prefixes: List<TextScriptPrefix>,
        styles: List<TextStylePreset>,
        settings: TextScriptSettings,
        previousProcessedRawByIdx: Map<Int, Pair<String, Boolean>> = emptyMap(),
        preservePageNumber: Int? = null,
        preserveLineIndex: Int? = null
    ): Triple<List<TextScriptLine>, List<TextScriptPage>, Pair<Int, Int>> {
        if (rawScript.isEmpty()) {
            return Triple(emptyList(), emptyList(), 1 to -1)
        }
        val normalized = rawScript.replace("\r\n", "\n").replace('\r', '\n')
        val rawLines = normalized.split('\n')

        var currentPage = 1
        var currentPageLabel = "Page 1"
        val parsedLines = ArrayList<TextScriptLine>(rawLines.size)

        rawLines.forEachIndexed { idx, raw ->
            val trimmed = raw.trim()
            val header = detectPageHeader(trimmed)
            if (header != null) {
                currentPage = header.pageNumber
                currentPageLabel = header.label
                parsedLines.add(
                    TextScriptLine(
                        index = idx,
                        rawText = raw,
                        cleanText = header.label,
                        pageNumber = currentPage,
                        pageLabel = currentPageLabel,
                        isPageHeader = true,
                        isBlank = false,
                        isIgnored = true,
                        processed = false
                    )
                )
                return@forEachIndexed
            }

            if (trimmed.isEmpty()) {
                parsedLines.add(
                    TextScriptLine(
                        index = idx,
                        rawText = raw,
                        cleanText = "",
                        pageNumber = currentPage,
                        pageLabel = currentPageLabel,
                        isBlank = true,
                        isIgnored = settings.skipBlankLines,
                        processed = false
                    )
                )
                return@forEachIndexed
            }

            val prefixMatch = matchPrefix(raw, prefixes, enabled = settings.prefixMatchingEnabled)
            val isNote = settings.ignoreTranslatorNotes && translatorNoteRegex.containsMatchIn(trimmed)
            val ignoredByPrefix = settings.ignorePrefixEnabled && prefixMatch?.prefix?.ignored == true
            val bodyAfterPrefix = prefixMatch?.strippedText ?: trimmed
            val formatted = parseInlineFormatting(bodyAfterPrefix, prefixes, styles)

            val prevEntry = previousProcessedRawByIdx[idx]
            val wasProcessed = prevEntry != null && prevEntry.first == raw && prevEntry.second

            val resolvedStyleId = if (settings.autoStyleSelection) {
                prefixMatch?.prefix?.styleId
                    ?: prefixMatch?.let { pm ->
                        styles.firstOrNull {
                            it.assignedPrefix.isNotBlank() &&
                                it.assignedPrefix.trim().trimEnd(':').equals(pm.prefix.prefix.trim().trimEnd(':'), ignoreCase = true)
                        }?.id
                    }
                    ?: settings.defaultStyleId
            } else settings.defaultStyleId

            parsedLines.add(
                TextScriptLine(
                    index = idx,
                    rawText = raw,
                    cleanText = formatted.cleanText,
                    pageNumber = currentPage,
                    pageLabel = currentPageLabel,
                    isBlank = false,
                    isIgnored = isNote || ignoredByPrefix || formatted.cleanText.isBlank(),
                    processed = wasProcessed,
                    matchedPrefixId = prefixMatch?.prefix?.id,
                    matchedPrefixText = prefixMatch?.rawMatched,
                    matchedStyleId = resolvedStyleId,
                    spans = formatted.spans
                )
            )
        }

        val pageMap = linkedMapOf<Int, Pair<String, MutableList<TextScriptLine>>>()
        for (l in parsedLines) {
            val entry = pageMap.getOrPut(l.pageNumber) { l.pageLabel to mutableListOf() }
            if (!l.isPageHeader) entry.second.add(l)
        }
        val pages = pageMap.entries.sortedBy { it.key }.map { (num, pair) ->
            val q = pair.second.filter { !it.isBlank && !it.isIgnored }
            TextScriptPage(
                pageNumber = num,
                label = pair.first,
                lineCount = q.size,
                processedCount = q.count { it.processed }
            )
        }

        val targetPage = when {
            preservePageNumber != null && pages.any { it.pageNumber == preservePageNumber } -> preservePageNumber
            pages.isNotEmpty() -> pages.first().pageNumber
            else -> 1
        }
        val targetLine = when {
            preserveLineIndex != null && parsedLines.any { it.index == preserveLineIndex && !it.isPageHeader && !it.isBlank && !it.isIgnored } -> preserveLineIndex
            else -> findNextQueueLineIndex(parsedLines, targetPage, fromIndexExclusive = -1, preferUnprocessed = true)
                ?: parsedLines.firstOrNull { !it.isPageHeader && !it.isBlank && !it.isIgnored }?.index
                ?: -1
        }

        return Triple(parsedLines, pages, targetPage to targetLine)
    }

    fun findNextQueueLineIndex(
        lines: List<TextScriptLine>,
        pageNumber: Int,
        fromIndexExclusive: Int,
        preferUnprocessed: Boolean
    ): Int? {
        val pageQueue = lines.filter { it.pageNumber == pageNumber && !it.isPageHeader && !it.isBlank && !it.isIgnored }
        if (pageQueue.isEmpty()) return null
        val after = pageQueue.firstOrNull { it.index > fromIndexExclusive && (!preferUnprocessed || !it.processed) }
        if (after != null) return after.index
        if (preferUnprocessed) {
            return pageQueue.firstOrNull { !it.processed }?.index
        }
        return pageQueue.firstOrNull { it.index > fromIndexExclusive }?.index
    }

    fun findPrevQueueLineIndex(
        lines: List<TextScriptLine>,
        pageNumber: Int,
        fromIndexExclusive: Int
    ): Int? {
        val pageQueue = lines.filter { it.pageNumber == pageNumber && !it.isPageHeader && !it.isBlank && !it.isIgnored }
        return pageQueue.lastOrNull { it.index < fromIndexExclusive }?.index
    }

    /** Applies a [TextStylePreset] onto an existing [TextBoxState] (single unified text engine). */
    fun applyPresetToTextState(
        base: TextBoxState,
        preset: TextStylePreset,
        textOverride: String? = null,
        spansOverride: List<TextConditionalSpan>? = null
    ): TextBoxState = base.copy(
        text = textOverride ?: base.text,
        fontOption = preset.fontOption,
        customFontId = preset.customFontId,
        customFontName = preset.customFontName,
        fontWeight = preset.fontWeight,
        fontSizePx = preset.fontSizePx,
        lineHeightMul = preset.lineHeightMul,
        kerning = preset.kerning,
        letterSpacing = preset.tracking,
        scaleX = preset.horizontalScale,
        scaleY = preset.verticalScale,
        align = preset.align,
        baselineShiftPx = preset.baselineShiftPx,
        textColor = preset.textColor,
        strokeWidthPx = preset.strokeWidthPx,
        strokeColor = preset.strokeColor,
        bold = preset.bold,
        italic = preset.italic,
        underline = preset.underline,
        strikethrough = preset.strikethrough,
        allCaps = preset.allCaps,
        antiAlias = preset.antiAlias,
        orientation = preset.orientation,
        ligatures = preset.ligatures,
        shadowEnabled = preset.shadowEnabled,
        shadowColor = preset.shadowColor,
        shadowBlurPx = preset.shadowBlurPx,
        shadowOffsetX = preset.shadowOffsetX,
        shadowOffsetY = preset.shadowOffsetY,
        bgEnabled = preset.bgEnabled,
        bgColor = preset.bgColor,
        bgAlpha = preset.bgAlpha,
        bgCornerRadiusPx = preset.bgCornerRadiusPx,
        bgPaddingPx = preset.bgPaddingPx,
        bgBorderWidthPx = preset.bgBorderWidthPx,
        bgBorderColor = preset.bgBorderColor,
        styledSpans = spansOverride ?: base.styledSpans
    )

    /** Copies all visual typography attributes from a canvas [TextBoxState] into a reusable [TextStylePreset]. */
    fun buildPresetFromTextState(
        state: TextBoxState,
        name: String,
        folderId: String? = null,
        assignedPrefix: String = "",
        existingId: String? = null
    ): TextStylePreset = TextStylePreset(
        id = existingId ?: java.util.UUID.randomUUID().toString(),
        name = name.ifBlank { "Style Baru" },
        folderId = folderId,
        assignedPrefix = assignedPrefix,
        fontOption = state.fontOption,
        customFontId = state.customFontId,
        customFontName = state.customFontName,
        fontWeight = state.fontWeight,
        fontSizePx = state.fontSizePx,
        lineHeightMul = state.lineHeightMul,
        kerning = state.kerning,
        tracking = state.letterSpacing,
        horizontalScale = state.scaleX,
        verticalScale = state.scaleY,
        align = state.align,
        baselineShiftPx = state.baselineShiftPx,
        textColor = state.textColor,
        strokeWidthPx = state.strokeWidthPx,
        strokeColor = state.strokeColor,
        bold = state.bold,
        italic = state.italic,
        underline = state.underline,
        strikethrough = state.strikethrough,
        allCaps = state.allCaps,
        antiAlias = state.antiAlias,
        orientation = state.orientation,
        ligatures = state.ligatures,
        shadowEnabled = state.shadowEnabled,
        shadowColor = state.shadowColor,
        shadowBlurPx = state.shadowBlurPx,
        shadowOffsetX = state.shadowOffsetX,
        shadowOffsetY = state.shadowOffsetY,
        bgEnabled = state.bgEnabled,
        bgColor = state.bgColor,
        bgAlpha = state.bgAlpha,
        bgCornerRadiusPx = state.bgCornerRadiusPx,
        bgPaddingPx = state.bgPaddingPx,
        bgBorderWidthPx = state.bgBorderWidthPx,
        bgBorderColor = state.bgBorderColor
    )

    /**
     * Computes optimal font size so text fits inside `[targetWidthPx] x [targetHeightPx]`.
     * Keeps original fontSizePx whenever it already fits; shrinks stepwise down to `minFontScale`.
     */
    fun computeAutoFitFontSize(
        state: TextBoxState,
        refWidthPx: Float,
        targetWidthNorm: Float,
        targetHeightNorm: Float,
        minFontScale: Float
    ): Float {
        val baseSize = state.fontSizePx.coerceIn(14f, 220f)
        if (state.text.isBlank()) return baseSize
        val minSize = (baseSize * minFontScale.coerceIn(0.25f, 1f)).coerceAtLeast(14f)
        val maxW = (targetWidthNorm * refWidthPx).coerceAtLeast(60f)
        val maxH = (targetHeightNorm * refWidthPx).coerceAtLeast(48f)

        var candidate = baseSize
        var guard = 0
        val nonWsLen = state.text.count { !it.isWhitespace() }
        while (candidate > minSize && guard < 24) {
            val testState = state.copy(fontSizePx = candidate, boxWidthNorm = targetWidthNorm)
            val measured = runCatching { TextRenderer.measure(testState, refWidthPx, fallbackPlaceholder = "") }.getOrNull()
                ?: break
            val scale = (refWidthPx / 960f).coerceAtLeast(0.05f)
            val scaledFontPx = (candidate * scale).coerceAtLeast(8f)
            val paddingPx = if (state.bgEnabled) (state.bgPaddingPx * scale).coerceAtLeast(4f) else (8f * scale)
            val usableW = (maxW - paddingPx * 2f).coerceAtLeast(scaledFontPx)
            // On real Android devices StaticLayout provides exact glyph widths; if a headless JVM stub
            // collapses all text onto ~1 line, fall back to a conservative wrapped-height estimate.
            val estTotalAdvance = nonWsLen * scaledFontPx * 0.56f * state.scaleX
            val estLines = kotlin.math.ceil((estTotalAdvance / usableW).toDouble()).toInt().coerceAtLeast(1)
            val estHeight = estLines * scaledFontPx * state.lineHeightMul + paddingPx * 2f
            val metricsCollapsed = nonWsLen >= 12 && estLines > 1 && measured.heightPx < scaledFontPx * 1.4f
            val effectiveH = if (metricsCollapsed) max(measured.heightPx, estHeight) else measured.heightPx
            if (measured.widthPx <= maxW * 1.03f && effectiveH <= maxH * 1.03f) {
                return candidate
            }
            candidate = max(minSize, candidate * 0.90f)
            guard++
        }
        return candidate
    }

    /** Finds and replaces occurrences inside full script text. Returns Pair(newText, replaceCount). */
    fun findAndReplace(
        fullScript: String,
        query: String,
        replacement: String,
        caseSensitive: Boolean = false
    ): Pair<String, Int> {
        if (query.isEmpty()) return fullScript to 0
        com.example.engine.core.NativeRustCore.findAndReplace(fullScript, query, replacement, caseSensitive)
            ?.let { return it }
        val regex = Regex(
            Regex.escape(query),
            if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
        )
        var count = 0
        val replaced = regex.replace(fullScript) {
            count++
            Regex.escapeReplacement(replacement)
        }
        return replaced to count
    }

    /** Counts lines and characters cleanly for the Full Text editor status readout. */
    fun scriptStats(text: String): Pair<Int, Int> {
        if (text.isEmpty()) return 0 to 0
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').count { it == '\n' } + 1
        return lines to text.length
    }

    /** Clamps a normalized position inside [0.06, 0.94] so centered bubbles never clip edges. */
    fun safeNormCenter(value: Float): Float = min(0.94f, max(0.06f, value))
}
