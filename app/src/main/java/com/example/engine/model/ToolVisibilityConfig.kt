package com.example.engine.model

/**
 * Target placement surface for customizable tool positioning and reordering.
 * [LEFT] and [RIGHT] default to empty and render edge-hugging tools with no side toolbar bar.
 */
enum class ToolbarBar(val label: String, val shortLabel: String) {
    TOP("Toolbar Atas", "Atas"),
    BOTTOM("Toolbar Bawah", "Bawah"),
    LEFT("Samping Kiri", "Kiri"),
    RIGHT("Samping Kanan", "Kanan")
}

/**
 * Built-in functional controls across Top, Bottom, Left Edge, and Right Edge.
 * Every single slot can be reordered within its location OR moved between any of the 4 sides.
 */
enum class ToolbarSlot(
    val label: String,
    val defaultBar: ToolbarBar,
    val subtitle: String
) {
    // Default Top Toolbar items (Undo/Redo handled by 2-finger / 3-finger tap gestures)
    COMPARE("Bandingkan", ToolbarBar.TOP, "Sebelum / sesudah"),
    SELECTION("Seleksi", ToolbarBar.TOP, "Grup alat seleksi"),
    HAND("Tangan", ToolbarBar.TOP, "Geser / zoom kanvas"),
    SHAPE("Bentuk", ToolbarBar.TOP, "Bentuk, isi & vektor"),
    RULER("Penggaris", ToolbarBar.TOP, "Penggaris & grid"),
    GROUP_GALLERY("Galeri Grup", ToolbarBar.TOP, "Daftar gambar dalam grup aktif"),
    DOCUMENTS("Dokumen", ToolbarBar.TOP, "Menu dokumen & ekspor"),

    // Default Bottom Toolbar items
    TOOL_GRID("Daftar Alat", ToolbarBar.BOTTOM, "Grid semua alat"),
    ACTIVE_TOOL("Tool Aktif", ToolbarBar.BOTTOM, "Ikon alat & kuas"),
    SIZE_RING("Ukuran / Opasitas", ToolbarBar.BOTTOM, "Cincin px / %"),
    COLOR("Warna", ToolbarBar.BOTTOM, "Kotak palet warna"),
    LAYERS("Lapisan", ToolbarBar.BOTTOM, "Panel layer"),
    MENU("Menu / Kembali", ToolbarBar.BOTTOM, "Simpan, pengaturan & keluar")
}

/**
 * Unified entry placed inside Top, Bottom, Left Edge, or Right Edge:
 * - [Slot]: one of the built-in toolbar controls (always present exactly once across all 4 sides)
 * - [Tool]: any individual [CanvasTool] pinned directly as a quick button
 */
sealed class ToolbarEntry {
    abstract val key: String
    abstract val label: String

    data class Slot(val slot: ToolbarSlot) : ToolbarEntry() {
        override val key: String get() = "slot:${slot.name}"
        override val label: String get() = slot.label
    }

    data class Tool(val tool: CanvasTool) : ToolbarEntry() {
        override val key: String get() = "tool:${tool.name}"
        override val label: String get() = tool.label
    }

    companion object {
        fun decode(raw: String): ToolbarEntry? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            return when {
                trimmed.startsWith("slot:") -> {
                    val name = trimmed.removePrefix("slot:")
                    runCatching { ToolbarSlot.valueOf(name) }.getOrNull()?.let { Slot(it) }
                }
                trimmed.startsWith("tool:") -> {
                    val name = trimmed.removePrefix("tool:")
                    runCatching { CanvasTool.valueOf(name) }.getOrNull()?.let { Tool(it) }
                }
                else -> null
            }
        }
    }
}

/**
 * Logical categories used to organize tool visibility toggles in Settings / Preferences.
 * Any future [CanvasTool] not explicitly mapped falls into [OTHER] automatically.
 */
enum class ToolVisibilityGroup(val label: String) {
    PAINT("Kuas & Gambar"),
    RETOUCH("Retouch & Koreksi"),
    SELECTION("Seleksi"),
    SHAPE_VECTOR("Bentuk, Isi & Vektor"),
    COMIC("Komik"),
    TEXT_CROP("Teks & Potong"),
    NAVIGATION("Navigasi Kanvas"),
    STUDIO_PANELS("Panel Studio & Aksi"),
    OTHER("Lainnya")
}

/**
 * Non-enum studio quick-action buttons exposed alongside [CanvasTool] items so
 * every tool button inside toolbars can be toggled from the same configuration source.
 */
enum class StudioQuickAction(val label: String, val group: ToolVisibilityGroup) {
    COMIC_PANELS("Panel Komik", ToolVisibilityGroup.COMIC),
    SPEECH_BUBBLES("Balon Kata", ToolVisibilityGroup.COMIC)
}

/**
 * Unified item wrapper rendered by Settings / Preferences from [ToolVisibilityConfig.groupedEntries].
 */
sealed class ToolVisibilityItem {
    abstract val label: String
    abstract val testKey: String

    data class CanvasToolItem(val tool: CanvasTool) : ToolVisibilityItem() {
        override val label: String get() = tool.label
        override val testKey: String get() = "tool_${tool.name.lowercase()}"
    }

    data class QuickActionItem(val action: StudioQuickAction) : ToolVisibilityItem() {
        override val label: String get() = action.label
        override val testKey: String get() = "action_${action.name.lowercase()}"
    }
}

/**
 * Single source of truth for **both** Customizable Tools Visibility **and**
 * Tool Placement / Ordering across Top Toolbar, Bottom Toolbar, Left Edge, and Right Edge.
 *
 * - [leftBarOrder] and [rightBarOrder] default to **empty** (no side toolbar chrome).
 * - Every built-in [ToolbarSlot] always exists exactly once across the 4 sides.
 * - Any individual [CanvasTool] can be pinned to any of the 4 sides, reordered freely,
 *   or unpinned without losing its shortcut or popover entry.
 */
data class ToolVisibilityConfig(
    val hiddenTools: Set<CanvasTool> = emptySet(),
    val hiddenActions: Set<StudioQuickAction> = emptySet(),
    val topBarOrder: List<ToolbarEntry> = DEFAULT_TOP_BAR,
    val bottomBarOrder: List<ToolbarEntry> = DEFAULT_BOTTOM_BAR,
    val leftBarOrder: List<ToolbarEntry> = DEFAULT_LEFT_BAR,
    val rightBarOrder: List<ToolbarEntry> = DEFAULT_RIGHT_BAR
) {
    val totalCount: Int
        get() = CanvasTool.entries.size + StudioQuickAction.entries.size

    val hiddenCount: Int
        get() = hiddenTools.size + hiddenActions.size

    val visibleCount: Int
        get() = (totalCount - hiddenCount).coerceAtLeast(0)

    val isDefault: Boolean
        get() = hiddenTools.isEmpty() &&
            hiddenActions.isEmpty() &&
            isBarOrderDefault

    val isBarOrderDefault: Boolean
        get() = topBarOrder == DEFAULT_TOP_BAR &&
            bottomBarOrder == DEFAULT_BOTTOM_BAR &&
            leftBarOrder.isEmpty() &&
            rightBarOrder.isEmpty()

    val isAllVisible: Boolean
        get() = hiddenTools.isEmpty() && hiddenActions.isEmpty()

    val isAllHidden: Boolean
        get() = hiddenTools.size == CanvasTool.entries.size &&
            hiddenActions.size == StudioQuickAction.entries.size

    fun isVisible(tool: CanvasTool): Boolean = tool !in hiddenTools

    fun isActionVisible(action: StudioQuickAction): Boolean = action !in hiddenActions

    fun isItemVisible(item: ToolVisibilityItem): Boolean = when (item) {
        is ToolVisibilityItem.CanvasToolItem -> isVisible(item.tool)
        is ToolVisibilityItem.QuickActionItem -> isActionVisible(item.action)
    }

    fun isAnyVisible(tools: Collection<CanvasTool>): Boolean = tools.any { isVisible(it) }

    fun firstVisibleIn(tools: Collection<CanvasTool>): CanvasTool? = tools.firstOrNull { isVisible(it) }

    fun entriesFor(bar: ToolbarBar): List<ToolbarEntry> = when (bar) {
        ToolbarBar.TOP -> topBarOrder
        ToolbarBar.BOTTOM -> bottomBarOrder
        ToolbarBar.LEFT -> leftBarOrder
        ToolbarBar.RIGHT -> rightBarOrder
    }

    fun barContaining(entry: ToolbarEntry): ToolbarBar? = when {
        topBarOrder.any { it.key == entry.key } -> ToolbarBar.TOP
        bottomBarOrder.any { it.key == entry.key } -> ToolbarBar.BOTTOM
        leftBarOrder.any { it.key == entry.key } -> ToolbarBar.LEFT
        rightBarOrder.any { it.key == entry.key } -> ToolbarBar.RIGHT
        else -> null
    }

    fun barContainingTool(tool: CanvasTool): ToolbarBar? = barContaining(ToolbarEntry.Tool(tool))

    fun setToolVisible(tool: CanvasTool, visible: Boolean): ToolVisibilityConfig = copy(
        hiddenTools = if (visible) hiddenTools - tool else hiddenTools + tool
    )

    fun toggleTool(tool: CanvasTool): ToolVisibilityConfig = setToolVisible(tool, !isVisible(tool))

    fun setActionVisible(action: StudioQuickAction, visible: Boolean): ToolVisibilityConfig = copy(
        hiddenActions = if (visible) hiddenActions - action else hiddenActions + action
    )

    fun toggleAction(action: StudioQuickAction): ToolVisibilityConfig =
        setActionVisible(action, !isActionVisible(action))

    /** Moves [entry] one step earlier (`delta = -1`) or later (`delta = +1`) within its current bar/edge. */
    fun moveEntry(entry: ToolbarEntry, delta: Int): ToolVisibilityConfig {
        if (delta == 0) return this
        val targetBar = barContaining(entry) ?: return this
        val list = entriesFor(targetBar).toMutableList()
        val idx = list.indexOfFirst { it.key == entry.key }
        if (idx < 0) return this
        val nextIdx = (idx + delta).coerceIn(0, list.lastIndex)
        if (nextIdx == idx) return this
        val item = list.removeAt(idx)
        list.add(nextIdx, item)
        return when (targetBar) {
            ToolbarBar.TOP -> copy(topBarOrder = list)
            ToolbarBar.BOTTOM -> copy(bottomBarOrder = list)
            ToolbarBar.LEFT -> copy(leftBarOrder = list)
            ToolbarBar.RIGHT -> copy(rightBarOrder = list)
        }
    }

    /**
     * Moves any [ToolbarEntry.Slot] or [ToolbarEntry.Tool] directly into [targetBar]
     * (`TOP`, `BOTTOM`, `LEFT`, or `RIGHT`), pinning it if it is a [CanvasTool].
     */
    fun moveEntryToBar(
        entry: ToolbarEntry,
        targetBar: ToolbarBar,
        targetIndex: Int? = null
    ): ToolVisibilityConfig {
        val nextTop = topBarOrder.filterNot { it.key == entry.key }.toMutableList()
        val nextBottom = bottomBarOrder.filterNot { it.key == entry.key }.toMutableList()
        val nextLeft = leftBarOrder.filterNot { it.key == entry.key }.toMutableList()
        val nextRight = rightBarOrder.filterNot { it.key == entry.key }.toMutableList()
        val dest = when (targetBar) {
            ToolbarBar.TOP -> nextTop
            ToolbarBar.BOTTOM -> nextBottom
            ToolbarBar.LEFT -> nextLeft
            ToolbarBar.RIGHT -> nextRight
        }
        val insertIdx = (targetIndex ?: dest.size).coerceIn(0, dest.size)
        dest.add(insertIdx, entry)
        return sanitize(
            copy(
                topBarOrder = nextTop,
                bottomBarOrder = nextBottom,
                leftBarOrder = nextLeft,
                rightBarOrder = nextRight
            )
        )
    }

    /** Removes a pinned [CanvasTool] shortcut from whichever side currently contains it. */
    fun unpinTool(tool: CanvasTool): ToolVisibilityConfig {
        val key = ToolbarEntry.Tool(tool).key
        return copy(
            topBarOrder = topBarOrder.filterNot { it.key == key },
            bottomBarOrder = bottomBarOrder.filterNot { it.key == key },
            leftBarOrder = leftBarOrder.filterNot { it.key == key },
            rightBarOrder = rightBarOrder.filterNot { it.key == key }
        )
    }

    /** Restores default Top/Bottom placement and clears Left/Right edges while preserving visibility toggles. */
    fun resetBarOrder(): ToolVisibilityConfig = copy(
        topBarOrder = DEFAULT_TOP_BAR,
        bottomBarOrder = DEFAULT_BOTTOM_BAR,
        leftBarOrder = DEFAULT_LEFT_BAR,
        rightBarOrder = DEFAULT_RIGHT_BAR
    )

    fun showAll(): ToolVisibilityConfig = copy(
        hiddenTools = emptySet(),
        hiddenActions = emptySet()
    )

    fun hideAll(): ToolVisibilityConfig = copy(
        hiddenTools = CanvasTool.entries.toSet(),
        hiddenActions = StudioQuickAction.entries.toSet()
    )

    fun resetToDefault(): ToolVisibilityConfig = DEFAULT

    fun encodeHiddenTools(): Set<String> = hiddenTools.map { it.name }.toSet()

    fun encodeHiddenActions(): Set<String> = hiddenActions.map { it.name }.toSet()

    fun encodeTopBarOrder(): String = topBarOrder.joinToString(",") { it.key }

    fun encodeBottomBarOrder(): String = bottomBarOrder.joinToString(",") { it.key }

    fun encodeLeftBarOrder(): String = leftBarOrder.joinToString(",") { it.key }

    fun encodeRightBarOrder(): String = rightBarOrder.joinToString(",") { it.key }

    companion object {
        val DEFAULT_TOP_BAR: List<ToolbarEntry> = ToolbarSlot.entries
            .filter { it.defaultBar == ToolbarBar.TOP }
            .map { ToolbarEntry.Slot(it) }

        val DEFAULT_BOTTOM_BAR: List<ToolbarEntry> = ToolbarSlot.entries
            .filter { it.defaultBar == ToolbarBar.BOTTOM }
            .map { ToolbarEntry.Slot(it) }

        val DEFAULT_LEFT_BAR: List<ToolbarEntry> = emptyList()
        val DEFAULT_RIGHT_BAR: List<ToolbarEntry> = emptyList()

        val DEFAULT = ToolVisibilityConfig()

        /**
         * Ensures zero duplicates and guarantees every [ToolbarSlot] exists exactly once
         * across all 4 placement lists (appending any newly added future slot to its default bar).
         */
        fun sanitize(config: ToolVisibilityConfig): ToolVisibilityConfig {
            val seen = mutableSetOf<String>()
            val cleanTop = mutableListOf<ToolbarEntry>()
            val cleanBottom = mutableListOf<ToolbarEntry>()
            val cleanLeft = mutableListOf<ToolbarEntry>()
            val cleanRight = mutableListOf<ToolbarEntry>()

            config.topBarOrder.forEach { if (seen.add(it.key)) cleanTop.add(it) }
            config.bottomBarOrder.forEach { if (seen.add(it.key)) cleanBottom.add(it) }
            config.leftBarOrder.forEach { if (seen.add(it.key)) cleanLeft.add(it) }
            config.rightBarOrder.forEach { if (seen.add(it.key)) cleanRight.add(it) }

            ToolbarSlot.entries.forEach { slot ->
                val entry = ToolbarEntry.Slot(slot)
                if (seen.add(entry.key)) {
                    when (slot.defaultBar) {
                        ToolbarBar.TOP -> cleanTop.add(entry)
                        ToolbarBar.BOTTOM -> cleanBottom.add(entry)
                        ToolbarBar.LEFT -> cleanLeft.add(entry)
                        ToolbarBar.RIGHT -> cleanRight.add(entry)
                    }
                }
            }
            return config.copy(
                topBarOrder = cleanTop,
                bottomBarOrder = cleanBottom,
                leftBarOrder = cleanLeft,
                rightBarOrder = cleanRight
            )
        }

        fun groupFor(tool: CanvasTool): ToolVisibilityGroup = when (tool) {
            CanvasTool.BRUSH,
            CanvasTool.ERASER,
            CanvasTool.SMUDGE,
            CanvasTool.LOUPE -> ToolVisibilityGroup.PAINT

            CanvasTool.REMOVE,
            CanvasTool.CLONE,
            CanvasTool.DODGE,
            CanvasTool.BURN,
            CanvasTool.SPONGE -> ToolVisibilityGroup.RETOUCH

            CanvasTool.RECT_SELECT,
            CanvasTool.ELLIPSE_SELECT,
            CanvasTool.LASSO,
            CanvasTool.MAGIC_SELECT -> ToolVisibilityGroup.SELECTION

            CanvasTool.SHAPE,
            CanvasTool.FILL,
            CanvasTool.LASSO_FILL,
            CanvasTool.VECTOR -> ToolVisibilityGroup.SHAPE_VECTOR

            CanvasTool.TEXT,
            CanvasTool.CROP -> ToolVisibilityGroup.TEXT_CROP

            CanvasTool.PAN,
            CanvasTool.HAND,
            CanvasTool.ZOOM -> ToolVisibilityGroup.NAVIGATION

            CanvasTool.FX_FILTER,
            CanvasTool.ACTIONS -> ToolVisibilityGroup.STUDIO_PANELS
        }

        /**
         * Exhaustively groups all registered [CanvasTool] and [StudioQuickAction] entries.
         * Any future enum entry added to [CanvasTool] or [StudioQuickAction] is included automatically.
         */
        fun groupedEntries(): List<Pair<ToolVisibilityGroup, List<ToolVisibilityItem>>> {
            val buckets = linkedMapOf<ToolVisibilityGroup, MutableList<ToolVisibilityItem>>()
            CanvasTool.entries.forEach { tool ->
                val group = groupFor(tool)
                buckets.getOrPut(group) { mutableListOf() }.add(ToolVisibilityItem.CanvasToolItem(tool))
            }
            StudioQuickAction.entries.forEach { action ->
                buckets.getOrPut(action.group) { mutableListOf() }.add(ToolVisibilityItem.QuickActionItem(action))
            }
            return ToolVisibilityGroup.entries.mapNotNull { group ->
                buckets[group]?.takeIf { it.isNotEmpty() }?.let { group to it.toList() }
            }
        }

        fun decodeFromPrefs(
            hiddenToolNames: Set<String>?,
            hiddenActionNames: Set<String>?,
            topOrderRaw: String? = null,
            bottomOrderRaw: String? = null,
            leftOrderRaw: String? = null,
            rightOrderRaw: String? = null
        ): ToolVisibilityConfig {
            val validTools = hiddenToolNames.orEmpty().mapNotNull { name ->
                runCatching { CanvasTool.valueOf(name) }.getOrNull()
            }.toSet()
            val validActions = hiddenActionNames.orEmpty().mapNotNull { name ->
                runCatching { StudioQuickAction.valueOf(name) }.getOrNull()
            }.toSet()
            val decodedTop = topOrderRaw?.split(",")?.mapNotNull { ToolbarEntry.decode(it) }
                ?: DEFAULT_TOP_BAR
            val decodedBottom = bottomOrderRaw?.split(",")?.mapNotNull { ToolbarEntry.decode(it) }
                ?: DEFAULT_BOTTOM_BAR
            val decodedLeft = leftOrderRaw?.split(",")?.mapNotNull { ToolbarEntry.decode(it) }
                ?: DEFAULT_LEFT_BAR
            val decodedRight = rightOrderRaw?.split(",")?.mapNotNull { ToolbarEntry.decode(it) }
                ?: DEFAULT_RIGHT_BAR
            return sanitize(
                ToolVisibilityConfig(
                    hiddenTools = validTools,
                    hiddenActions = validActions,
                    topBarOrder = decodedTop,
                    bottomBarOrder = decodedBottom,
                    leftBarOrder = decodedLeft,
                    rightBarOrder = decodedRight
                )
            )
        }
    }
}
