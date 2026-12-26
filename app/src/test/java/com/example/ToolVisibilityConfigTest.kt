package com.example

import com.example.engine.model.CanvasTool
import com.example.engine.model.StudioQuickAction
import com.example.engine.model.ToolVisibilityConfig
import com.example.engine.model.ToolVisibilityItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolVisibilityConfigTest {

    @Test
    fun defaultConfig_registersEveryToolAndQuickActionAsVisible() {
        val cfg = ToolVisibilityConfig.DEFAULT
        assertTrue(cfg.isDefault)
        assertTrue(cfg.isAllVisible)
        assertFalse(cfg.isAllHidden)
        assertEquals(CanvasTool.entries.size + StudioQuickAction.entries.size, cfg.totalCount)
        assertEquals(cfg.totalCount, cfg.visibleCount)

        val groupedItems = ToolVisibilityConfig.groupedEntries().flatMap { it.second }
        assertEquals(cfg.totalCount, groupedItems.size)

        CanvasTool.entries.forEach { tool ->
            assertTrue("Expected $tool visible by default", cfg.isVisible(tool))
            assertTrue(
                "Expected $tool registered in groupedEntries()",
                groupedItems.any { it is ToolVisibilityItem.CanvasToolItem && it.tool == tool }
            )
        }
        StudioQuickAction.entries.forEach { action ->
            assertTrue("Expected $action visible by default", cfg.isActionVisible(action))
            assertTrue(
                "Expected $action registered in groupedEntries()",
                groupedItems.any { it is ToolVisibilityItem.QuickActionItem && it.action == action }
            )
        }
    }

    @Test
    fun individualToggle_changesOnlyTargetItem() {
        var cfg = ToolVisibilityConfig.DEFAULT
        cfg = cfg.setToolVisible(CanvasTool.ERASER, false)
        assertFalse(cfg.isVisible(CanvasTool.ERASER))
        assertTrue(cfg.isVisible(CanvasTool.BRUSH))
        assertEquals(cfg.totalCount - 1, cfg.visibleCount)

        cfg = cfg.toggleAction(StudioQuickAction.COMIC_PANELS)
        assertFalse(cfg.isActionVisible(StudioQuickAction.COMIC_PANELS))
        assertTrue(cfg.isActionVisible(StudioQuickAction.SPEECH_BUBBLES))
        assertEquals(cfg.totalCount - 2, cfg.visibleCount)

        cfg = cfg.toggleTool(CanvasTool.ERASER)
        assertTrue(cfg.isVisible(CanvasTool.ERASER))
    }

    @Test
    fun showAll_hideAll_and_resetToDefault_behaveCorrectly() {
        val hiddenAll = ToolVisibilityConfig.DEFAULT.hideAll()
        assertTrue(hiddenAll.isAllHidden)
        assertFalse(hiddenAll.isAllVisible)
        assertEquals(0, hiddenAll.visibleCount)
        CanvasTool.entries.forEach { assertFalse(hiddenAll.isVisible(it)) }
        StudioQuickAction.entries.forEach { assertFalse(hiddenAll.isActionVisible(it)) }

        val shownAll = hiddenAll.showAll()
        assertTrue(shownAll.isAllVisible)
        assertEquals(shownAll.totalCount, shownAll.visibleCount)

        val partial = ToolVisibilityConfig.DEFAULT
            .setToolVisible(CanvasTool.VECTOR, false)
            .setActionVisible(StudioQuickAction.SPEECH_BUBBLES, false)
        val reset = partial.resetToDefault()
        assertTrue(reset.isDefault)
        assertTrue(reset.isVisible(CanvasTool.VECTOR))
        assertTrue(reset.isActionVisible(StudioQuickAction.SPEECH_BUBBLES))
    }

    @Test
    fun prefsRoundTrip_preservesHiddenItemsAndIgnoresUnknownFutureNames() {
        val original = ToolVisibilityConfig.DEFAULT
            .setToolVisible(CanvasTool.DODGE, false)
            .setToolVisible(CanvasTool.BURN, false)
            .setActionVisible(StudioQuickAction.COMIC_PANELS, false)

        val encodedTools = original.encodeHiddenTools() + "REMOVED_LEGACY_TOOL"
        val encodedActions = original.encodeHiddenActions() + "OBSOLETE_ACTION"
        val decoded = ToolVisibilityConfig.decodeFromPrefs(encodedTools, encodedActions)

        assertFalse(decoded.isVisible(CanvasTool.DODGE))
        assertFalse(decoded.isVisible(CanvasTool.BURN))
        assertFalse(decoded.isActionVisible(StudioQuickAction.COMIC_PANELS))
        assertTrue(decoded.isVisible(CanvasTool.BRUSH))
        assertTrue(decoded.isActionVisible(StudioQuickAction.SPEECH_BUBBLES))
        assertEquals(original, decoded)
    }

    @Test
    fun groupHelpers_returnFirstVisibleOrNullWhenAllHidden() {
        val group = listOf(CanvasTool.RECT_SELECT, CanvasTool.ELLIPSE_SELECT, CanvasTool.LASSO)
        val cfg1 = ToolVisibilityConfig.DEFAULT.setToolVisible(CanvasTool.RECT_SELECT, false)
        assertTrue(cfg1.isAnyVisible(group))
        assertEquals(CanvasTool.ELLIPSE_SELECT, cfg1.firstVisibleIn(group))

        val cfg2 = cfg1
            .setToolVisible(CanvasTool.ELLIPSE_SELECT, false)
            .setToolVisible(CanvasTool.LASSO, false)
        assertFalse(cfg2.isAnyVisible(group))
        assertNull(cfg2.firstVisibleIn(group))
    }

    @Test
    fun toolbarReorder_and_moveBetweenTopAndBottom_persistsCleanly() {
        var cfg = ToolVisibilityConfig.DEFAULT
        val topCount0 = cfg.topBarOrder.size
        val bottomCount0 = cfg.bottomBarOrder.size

        // Move COMPARE right by 1 inside TOP
        val compareEntry = com.example.engine.model.ToolbarEntry.Slot(com.example.engine.model.ToolbarSlot.COMPARE)
        cfg = cfg.moveEntry(compareEntry, +1)
        assertEquals(compareEntry, cfg.topBarOrder[1])

        // Move COMPARE from TOP -> BOTTOM
        cfg = cfg.moveEntryToBar(compareEntry, com.example.engine.model.ToolbarBar.BOTTOM)
        assertEquals(topCount0 - 1, cfg.topBarOrder.size)
        assertEquals(bottomCount0 + 1, cfg.bottomBarOrder.size)
        assertEquals(com.example.engine.model.ToolbarBar.BOTTOM, cfg.barContaining(compareEntry))

        // Move LAYERS from BOTTOM -> TOP
        val layersEntry = com.example.engine.model.ToolbarEntry.Slot(com.example.engine.model.ToolbarSlot.LAYERS)
        cfg = cfg.moveEntryToBar(layersEntry, com.example.engine.model.ToolbarBar.TOP)
        assertEquals(com.example.engine.model.ToolbarBar.TOP, cfg.barContaining(layersEntry))

        // Pin individual CanvasTool (ERASER) to TOP, then move to BOTTOM
        val eraserEntry = com.example.engine.model.ToolbarEntry.Tool(CanvasTool.ERASER)
        cfg = cfg.moveEntryToBar(eraserEntry, com.example.engine.model.ToolbarBar.TOP)
        assertEquals(com.example.engine.model.ToolbarBar.TOP, cfg.barContainingTool(CanvasTool.ERASER))
        cfg = cfg.moveEntryToBar(eraserEntry, com.example.engine.model.ToolbarBar.BOTTOM)
        assertEquals(com.example.engine.model.ToolbarBar.BOTTOM, cfg.barContainingTool(CanvasTool.ERASER))

        // Round-trip prefs encoding/decoding preserves exact order and ignores unknown tokens
        val decoded = ToolVisibilityConfig.decodeFromPrefs(
            hiddenToolNames = cfg.encodeHiddenTools(),
            hiddenActionNames = cfg.encodeHiddenActions(),
            topOrderRaw = cfg.encodeTopBarOrder() + ",slot:FUTURE_REMOVED_SLOT",
            bottomOrderRaw = cfg.encodeBottomBarOrder() + ",tool:FUTURE_REMOVED_TOOL"
        )
        assertEquals(cfg, decoded)

        // Unpin removes pinned tool without affecting built-in slots
        val unpinned = decoded.unpinTool(CanvasTool.ERASER)
        assertNull(unpinned.barContainingTool(CanvasTool.ERASER))

        // Reset bar order restores default placement for all 14 built-in slots
        val resetOrder = unpinned.resetBarOrder()
        assertTrue(resetOrder.isBarOrderDefault)
        assertEquals(ToolVisibilityConfig.DEFAULT_TOP_BAR, resetOrder.topBarOrder)
        assertEquals(ToolVisibilityConfig.DEFAULT_BOTTOM_BAR, resetOrder.bottomBarOrder)
    }

    @Test
    fun sanitize_neverLosesOrDuplicatesBuiltInSlots() {
        val partial = ToolVisibilityConfig(
            topBarOrder = listOf(
                com.example.engine.model.ToolbarEntry.Slot(com.example.engine.model.ToolbarSlot.COMPARE),
                com.example.engine.model.ToolbarEntry.Slot(com.example.engine.model.ToolbarSlot.COMPARE)
            ),
            bottomBarOrder = emptyList()
        )
        val clean = ToolVisibilityConfig.sanitize(partial)
        val slotKeys = (clean.topBarOrder + clean.bottomBarOrder)
            .filterIsInstance<com.example.engine.model.ToolbarEntry.Slot>()
            .map { it.slot }
        assertEquals(com.example.engine.model.ToolbarSlot.entries.size, slotKeys.size)
        assertEquals(com.example.engine.model.ToolbarSlot.entries.toSet(), slotKeys.toSet())
    }

    @Test
    fun leftRightEdges_defaultEmpty_moveReorderPinAndPersist_cleanly() {
        var cfg = ToolVisibilityConfig.DEFAULT
        assertTrue(cfg.leftBarOrder.isEmpty())
        assertTrue(cfg.rightBarOrder.isEmpty())

        val compare = com.example.engine.model.ToolbarEntry.Slot(com.example.engine.model.ToolbarSlot.COMPARE)
        val color = com.example.engine.model.ToolbarEntry.Slot(com.example.engine.model.ToolbarSlot.COLOR)
        val brush = com.example.engine.model.ToolbarEntry.Tool(CanvasTool.BRUSH)
        val dodge = com.example.engine.model.ToolbarEntry.Tool(CanvasTool.DODGE)

        cfg = cfg.moveEntryToBar(compare, com.example.engine.model.ToolbarBar.LEFT)
            .moveEntryToBar(brush, com.example.engine.model.ToolbarBar.LEFT)
            .moveEntryToBar(color, com.example.engine.model.ToolbarBar.RIGHT)
            .moveEntryToBar(dodge, com.example.engine.model.ToolbarBar.RIGHT)

        assertEquals(2, cfg.leftBarOrder.size)
        assertEquals(2, cfg.rightBarOrder.size)
        assertEquals(com.example.engine.model.ToolbarBar.LEFT, cfg.barContaining(compare))
        assertEquals(com.example.engine.model.ToolbarBar.LEFT, cfg.barContainingTool(CanvasTool.BRUSH))
        assertEquals(com.example.engine.model.ToolbarBar.RIGHT, cfg.barContaining(color))
        assertEquals(com.example.engine.model.ToolbarBar.RIGHT, cfg.barContainingTool(CanvasTool.DODGE))

        // Reorder within LEFT edge
        cfg = cfg.moveEntry(brush, -1)
        assertEquals(brush, cfg.leftBarOrder[0])

        // Prefs round-trip preserves LEFT & RIGHT edge lists exactly
        val decoded = ToolVisibilityConfig.decodeFromPrefs(
            hiddenToolNames = cfg.encodeHiddenTools(),
            hiddenActionNames = cfg.encodeHiddenActions(),
            topOrderRaw = cfg.encodeTopBarOrder(),
            bottomOrderRaw = cfg.encodeBottomBarOrder(),
            leftOrderRaw = cfg.encodeLeftBarOrder(),
            rightOrderRaw = cfg.encodeRightBarOrder()
        )
        assertEquals(cfg, decoded)

        // Reset restores LEFT & RIGHT back to empty
        val reset = decoded.resetBarOrder()
        assertTrue(reset.leftBarOrder.isEmpty())
        assertTrue(reset.rightBarOrder.isEmpty())
        assertTrue(reset.isBarOrderDefault)
    }

    @Test
    fun groupGallerySlot_defaultsToTop_and_movesAcrossBarsCleanly() {
        val galleryEntry = com.example.engine.model.ToolbarEntry.Slot(com.example.engine.model.ToolbarSlot.GROUP_GALLERY)
        val initial = ToolVisibilityConfig.DEFAULT
        assertEquals(com.example.engine.model.ToolbarBar.TOP, initial.barContaining(galleryEntry))

        val moved = initial.moveEntryToBar(galleryEntry, com.example.engine.model.ToolbarBar.RIGHT)
        assertEquals(com.example.engine.model.ToolbarBar.RIGHT, moved.barContaining(galleryEntry))

        val decoded = ToolVisibilityConfig.decodeFromPrefs(
            hiddenToolNames = moved.encodeHiddenTools(),
            hiddenActionNames = moved.encodeHiddenActions(),
            topOrderRaw = moved.encodeTopBarOrder(),
            bottomOrderRaw = moved.encodeBottomBarOrder(),
            leftOrderRaw = moved.encodeLeftBarOrder(),
            rightOrderRaw = moved.encodeRightBarOrder()
        )
        assertEquals(com.example.engine.model.ToolbarBar.RIGHT, decoded.barContaining(galleryEntry))
    }
}
