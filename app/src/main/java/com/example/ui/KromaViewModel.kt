package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.brush.BrushEngine
import com.example.engine.brush.BrushStabilizer
import com.example.engine.brush.BrushStabilizerConfig
import com.example.engine.core.AdaptiveResourceManager
import com.example.engine.core.BitmapByteLruCache
import com.example.engine.core.BufferPool
import com.example.engine.core.PerformanceMonitor
import com.example.engine.core.PerformanceSnapshot
import com.example.engine.core.TempStorageCleaner
import com.example.ui.components.configureBrushPreviewCacheBytes
import com.example.ui.components.trimBrushPreviewCache
import com.example.engine.data.ActionStyleLibraryRepository
import com.example.engine.data.CustomFontRecord
import com.example.engine.data.FontRepository
import com.example.engine.data.GoogleFontResult
import com.example.engine.data.ProjectGroup
import com.example.engine.data.ProjectRecord
import com.example.engine.data.ProjectRepository
import com.example.engine.data.SamplePlate
import com.example.engine.data.StudioPresets
import com.example.engine.data.TextManagementRepository
import com.example.engine.text.ScriptQueueFilter
import com.example.engine.text.TextManagementState
import com.example.engine.text.TextScriptEngine
import com.example.engine.text.TextScriptLine
import com.example.engine.text.TextScriptPage
import com.example.engine.text.TextScriptPrefix
import com.example.engine.text.TextScriptSettings
import com.example.engine.text.TextStyleFolder
import com.example.engine.text.TextStylePreset
import com.example.engine.export.ExportFormat
import com.example.engine.export.GifEncoder
import com.example.engine.export.PsdExporter
import com.example.engine.filter.StudioFilterCategory
import com.example.engine.filter.StudioFilterEngine
import com.example.engine.filter.StudioFilterKind
import com.example.engine.filter.StudioFilterParams
import com.example.engine.filter.StudioFilterUiState
import com.example.engine.comic.BubbleTailDir
import com.example.engine.comic.ComicAndVectorEngine
import com.example.engine.comic.ComicPanelPreset
import com.example.engine.comic.ComicSheetTab
import com.example.engine.comic.SpeechBubbleStyle
import com.example.engine.comic.VectorPathState
import com.example.engine.retouch.PerspectiveTransformEngine
import com.example.engine.retouch.QuadCornersNorm
import com.example.engine.retouch.QuadTransformMode
import com.example.engine.retouch.QuadTransformState
import com.example.engine.retouch.SpongeMode
import com.example.engine.retouch.ToneRange
import com.example.engine.retouch.ToneRetouchEngine
import com.example.engine.retouch.ToneRetouchMode
import com.example.engine.model.ActionOp
import com.example.engine.model.ActionPlaybackReport
import com.example.engine.model.ActionSet
import com.example.engine.model.ActionStep
import com.example.engine.model.ActiveInspector
import com.example.engine.model.AdjustmentParams
import com.example.engine.model.BlendMode
import com.example.engine.model.BrushTipPreset
import com.example.engine.model.CanvasAppearanceSettings
import com.example.engine.model.CanvasSelection
import com.example.engine.model.CanvasTool
import com.example.engine.model.CanvasViewportTransform
import com.example.engine.model.CompatibilityTier
import com.example.engine.model.CurveChannel
import com.example.engine.model.CurvePoint
import com.example.engine.model.DrawerTab
import com.example.engine.model.DrawingRulerState
import com.example.engine.model.DrawingRulerType
import com.example.engine.model.FallbackNotice
import com.example.engine.model.RulerGeometry
import com.example.engine.model.RulerGuidePreset
import com.example.engine.model.SymmetryRulerType
import com.example.engine.model.GradientPreset
import com.example.engine.model.HistoryEntry
import com.example.engine.model.ImportedLayerStyle
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerMask
import com.example.engine.model.LayerNode
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.LibraryFilterTab
import com.example.engine.model.LibrarySortMode
import com.example.engine.model.LibrarySourceCategory
import com.example.engine.model.LoupeState
import com.example.engine.model.Lut3D
import com.example.engine.model.PatternPreset
import com.example.engine.model.PatternStyleKind
import com.example.engine.model.PixelDiffMetrics
import com.example.engine.model.SelectionShape
import com.example.engine.model.ShapeDrawMode
import com.example.engine.model.StudioQuickAction
import com.example.engine.model.StylePatternItem
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextPanelTab
import com.example.engine.model.TextTransformMatrix
import com.example.engine.model.ToolVisibilityConfig
import com.example.engine.model.ToolbarBar
import com.example.engine.model.ToolbarEntry
import com.example.engine.model.ZoomAction
import com.example.engine.model.ZoomCommandEvent
import com.example.engine.retouch.FloodFillEngine
import com.example.engine.retouch.ImageImportPreset
import com.example.engine.retouch.ImageImportProcessor
import com.example.engine.retouch.SelectionEngine
import com.example.ui.components.CropEdge
import com.example.ui.components.CropFrameState
import com.example.engine.parser.AbrParser
import com.example.engine.parser.AbrWriter
import com.example.engine.parser.AslParser
import com.example.engine.parser.AtnAslWriter
import com.example.engine.parser.AtnParser
import com.example.engine.parser.CubeLutParser
import com.example.engine.parser.GrdParser
import com.example.engine.parser.PatParser
import com.example.engine.parser.PsdParser
import com.example.engine.shader.ActionRunner
import com.example.engine.shader.CompositorEngine
import com.example.engine.shader.DiffValidator
import com.example.engine.shader.LayerStyleRenderer
import com.example.engine.shader.TextRenderer
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppScreen {
    HOME,
    EDITOR
}

enum class DocResidencyTier {
    HOT,   // Strictly 1 active document: full-res working cache
    WARM,  // Up to 2 recent tabs: cached proxy bitmap for <16ms switch
    COLD   // Background tabs: thumbnail/manifest only; proxy trimmed on pressure
}

enum class DocCacheStatus {
    LOADING,
    CACHED,
    READY
}

/** Transient state for Free Transform Touch Placement Mode after importing an image layer. */
data class PlacementState(
    val layerId: String,
    val bitmap: Bitmap,
    val txNorm: Float = 0f,
    val tyNorm: Float = 0f,
    val scale: Float = 0.82f,
    val rotationDeg: Float = 0f
)

data class KromaUiState(
    val currentScreen: AppScreen = AppScreen.HOME,
    val recentProjects: List<ProjectRecord> = emptyList(),
    val projectGroups: List<ProjectGroup> = emptyList(),
    val activeGroupId: String? = null,
    val groupGalleryOpen: Boolean = false,
    val openDocuments: List<KromaDocument> = emptyList(),
    val activeDocId: String? = null,
    val dirtyFlags: Map<String, Boolean> = emptyMap(),
    val residencyTiers: Map<String, DocResidencyTier> = emptyMap(),
    val cacheStatuses: Map<String, DocCacheStatus> = emptyMap(),
    val document: KromaDocument? = null,
    val renderedPreview: Bitmap? = null,
    val beforePreview: Bitmap? = null,
    val histogram: FloatArray = FloatArray(48),
    val selectedLayerId: String? = null,
    val activeTool: CanvasTool = CanvasTool.PAN,
    val groupPrimaryTools: Map<CanvasTool, CanvasTool> = emptyMap(),
    val activeTab: DrawerTab = DrawerTab.LAYERS,
    val drawerExpanded: Boolean = true,
    val drawerTall: Boolean = false,
    val compareSplitEnabled: Boolean = false,
    val compareSplitFraction: Float = 0.5f,
    val diffHeatmapEnabled: Boolean = false,
    val showFallbackWireframe: Boolean = false,
    val diffMetrics: PixelDiffMetrics? = null,
    val activeCurveChannel: CurveChannel = CurveChannel.RGB,
    val selectedSamplePlate: SamplePlate = SamplePlate.PORTRAIT,
    val actionSets: List<ActionSet> = StudioPresets.builtInActionSets(),
    val activeActionSetId: String = "set_darkroom_print",
    val importedStyles: List<ImportedLayerStyle> = emptyList(),
    val luts: List<Lut3D> = StudioPresets.builtInLuts(),
    val brushes: List<BrushTipPreset> = StudioPresets.builtInBrushes(),
    val activeBrushId: String = "b_soft",
    val maskPaintReveal: Boolean = false, // false = erase/hide mask (black), true = reveal (white)
    val gradients: List<GradientPreset> = StudioPresets.builtInGradients(),
    val patterns: List<PatternPreset> = StudioPresets.builtInPatterns(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isRendering: Boolean = false,
    val isApplyingRemove: Boolean = false,
    val lastRenderMs: Long = 0L,
    val hudMessage: String? = null,
    val loupe: LoupeState = LoupeState(),
    val zoomReadout: Float = 1f,
    // Retouch & Remove contextual ergonomic state
    val removeMaskPoints: List<Pair<Float, Float>> = emptyList(),
    val removeBrushRadiusNorm: Float = 0.048f,
    val showRetouchMaskOverlay: Boolean = true,
    val cloneSourceNorm: Pair<Float, Float> = 0.35f to 0.35f,
    val cloneSourceLocked: Boolean = false,
    val cloneSettingSource: Boolean = false,
    val toneRange: ToneRange = ToneRange.MIDTONES,
    val spongeMode: SpongeMode = SpongeMode.SATURATE,
    val selectionTolerance: Int = 32,
    val shapeDrawMode: ShapeDrawMode = ShapeDrawMode.RECT,
    val shapeFilled: Boolean = true,
    // 3-column "Lapisan" panel state
    val canvasBackdropMode: com.example.engine.model.CanvasBackdropMode = com.example.engine.model.CanvasBackdropMode.DARK_CHECK,
    val selectionLayerSelected: Boolean = false,
    val activeBrushSizePx: Float = 6.0f,
    val activeBrushOpacity: Float = 1.0f,
    val activeBrushColor: Int = Color.BLACK,
    val previousBrushColor: Int = Color.BLACK,
    val recentBrushColors: List<Int> = listOf(Color.BLACK),
    val savedPaletteColors: List<Int> = emptyList(),
    val colorPickerOpen: Boolean = false,
    val brushPickerOpen: Boolean = false,
    val brushSearchQuery: String = "",
    val brushScatter: Float = 0f,
    val brushPaintMaskMode: Boolean = false,
    // Single-row BottomToolBar + 2-column ToolGridPopover & inspector state
    val toolPopoverOpen: Boolean = false,
    val activeInspector: ActiveInspector = ActiveInspector.NONE,
    // Interactive free-transform placement mode after camera/gallery layer import
    val placementState: PlacementState? = null,
    // Interactive live "Teks" tool overlay & bottom panel (ibisPaint single-tap flow)
    val activeTextEditor: TextBoxState? = null,
    // Post-commit interactive rotate/resize/move state for the currently selected TYPE_LAYER
    val activeTextTransform: TextBoxState? = null,
    val transformingTextLayerId: String? = null,
    // Remembered active font applied automatically when creating new text layers
    val lastUsedFontOption: com.example.engine.model.TextFontOption = com.example.engine.model.TextFontOption.SANS_BOLD,
    val lastUsedCustomFontId: String? = null,
    val lastUsedCustomFontName: String? = null,
    val lastUsedFontWeight: Int = 700,
    val lastUsedBold: Boolean = false,
    val lastUsedItalic: Boolean = false,
    val customFonts: List<CustomFontRecord> = emptyList(),
    // Live Google Fonts catalog search & download state
    val googleFontResults: List<GoogleFontResult> = emptyList(),
    val googleFontSearching: Boolean = false,
    val googleFontInstallingFamily: String? = null,
    val googleFontError: String? = null,
    // Advanced Canvas appearance, zoom commands & rulers/guides
    val canvasAppearance: CanvasAppearanceSettings = CanvasAppearanceSettings(),
    val zoomCommand: ZoomCommandEvent? = null,
    val showCanvasSettingsSheet: Boolean = false,
    val showAppSettingsSheet: Boolean = false,
    val rulerPopoverOpen: Boolean = false,
    val drawingRuler: DrawingRulerState = DrawingRulerState(),
    val coachResetToken: Int = 0,
    val cropFrame: CropFrameState = CropFrameState(),
    // Advanced Layer management, multi-select, clipboard & search
    val selectedLayerIds: Set<String> = emptySet(),
    val layerClipboard: LayerNode? = null,
    val layerSearchQuery: String = "",
    // Selection & editing dynamics
    val selectionState: CanvasSelection? = null,
    val secondaryColor: Int = Color.WHITE,
    val brushHardness: Float = 0.85f,
    val brushFlow: Float = 1.0f,
    val brushSpacing: Float = 0.15f,
    // History panel & numeric transform / crop dialogs
    val historyEntries: List<HistoryEntry> = listOf(HistoryEntry(label = "Dokumen dibuka")),
    val historyIndex: Int = 0,
    val showHistorySheet: Boolean = false,
    val showTransformDialog: Boolean = false,
    // Advanced Actions Studio & Recording Engine
    val isRecordingAction: Boolean = false,
    val recordingActionId: String? = null,
    val selectedActionStepId: String? = null,
    val actionPlaybackReport: ActionPlaybackReport? = null,
    val activePlaybackStepLabel: String? = null,
    val actionSearchQuery: String = "",
    val actionFilterTab: LibraryFilterTab = LibraryFilterTab.ALL,
    // Advanced Layer Styles Studio & Pattern Library
    val stylePatterns: List<StylePatternItem> = ActionStyleLibraryRepository.defaultPatterns(),
    val styleSearchQuery: String = "",
    val styleFilterTab: LibraryFilterTab = LibraryFilterTab.ALL,
    val styleSortMode: LibrarySortMode = LibrarySortMode.NEWEST,
    // Offline Studio Filters live preview state
    val studioFilter: StudioFilterUiState = StudioFilterUiState(),
    // Interactive 4-corner Free Distort / Perspective / Skew transform state
    val quadTransform: QuadTransformState = QuadTransformState(),
    val quadTransformPreviewBitmap: Bitmap? = null,
    // Phase 5: Comic panel divider, speech bubbles & interactive Bezier vector path
    val showComicSheet: Boolean = false,
    val comicSheetTab: ComicSheetTab = ComicSheetTab.PANELS,
    val vectorPath: VectorPathState = VectorPathState(),
    // Customizable Tools Visibility (persisted locally via SharedPreferences)
    val toolVisibility: ToolVisibilityConfig = ToolVisibilityConfig.DEFAULT,
    // Phase 6: Brush Stabilizer (smoothing, lazy string, force fade)
    val brushStabilizer: BrushStabilizerConfig = BrushStabilizerConfig(),
    // Phase 7: Workflow overlays (Navigator Mini-Map, Reference Window, Timelapse)
    val showNavigatorMiniMap: Boolean = false,
    val showReferenceWindow: Boolean = false,
    val referenceBitmap: Bitmap? = null,
    val showTimelapseSheet: Boolean = false,
    val timelapseFrames: List<Bitmap> = emptyList(),
    // TypeR-inspired Text Management System (Full Text, Prefix, Script, Queue, Styles, Settings)
    val textManagement: TextManagementState = TextManagementRepository.defaultState()
)

class KromaViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(KromaUiState())
    val uiState: StateFlow<KromaUiState> = _uiState.asStateFlow()

    private val adaptiveBudget = AdaptiveResourceManager.resolveBudget(application)
    private val undoStacks = mutableMapOf<String, ArrayDeque<KromaDocument>>()
    private val redoStacks = mutableMapOf<String, ArrayDeque<KromaDocument>>()
    private val textQueueUndoMeta = mutableMapOf<String, ArrayDeque<Int?>>()
    private val textQueueRedoMeta = mutableMapOf<String, ArrayDeque<Int?>>()
    private var pendingCommitQueueLineIndex: Int? = null
    private val sessionDocCache = mutableMapOf<String, KromaDocument>()
    private val warmProxyCache = BitmapByteLruCache(adaptiveBudget.maxProxyCacheBytes)
    private val docFocusTicks = mutableMapOf<String, Long>()
    private var focusTick = 1L
    private val maxWarmTabs = adaptiveBudget.maxWarmTabs
    private var renderJob: Job? = null
    private var liveRenderInFlight: Boolean = false
    private var pendingLiveDoc: KromaDocument? = null
    private var lastLiveRenderMs: Long = 0L
    private var timelapseJob: Job? = null
    private var hudJob: Job? = null
    private var lastStrokeNorm: Pair<Float, Float>? = null
    private var strokeAnchorNorm: Pair<Float, Float>? = null
    private var strokeUndoRecorded = false
    private var smudgeSampleColor: Int = Color.TRANSPARENT
    private val brushStabilizerEngine = BrushStabilizer()
    private val timelapseByDoc = mutableMapOf<String, MutableList<Bitmap>>()
    private val lastTimelapseCaptureMs = mutableMapOf<String, Long>()
    private var isCommittingText = false
    private var textEditInitialDoc: KromaDocument? = null
    private var isCommittingTextTransform = false
    private var textTransformInitialDoc: KromaDocument? = null
    private val removeStrokeHistory = mutableListOf<Int>()
    private var lastRemoveNorm: Pair<Float, Float>? = null
    private var cloneStrokeStarted = false
    private var cloneStrokeDstStart: Pair<Float, Float>? = null
    private var cloneStrokeSrcStart: Pair<Float, Float>? = null
    private var cloneSourceSnapshot: Bitmap? = null
    private var cloneWorkingBitmap: Bitmap? = null
    private var cloneTargetLayerIdx: Int = -1
    private var toneStrokeStarted = false
    private var toneWorkingBitmap: Bitmap? = null
    private var toneTargetLayerIdx: Int = -1
    private var filterPreviewJob: Job? = null
    private var filterPreviewOriginalBitmap: Bitmap? = null
    private var filterPreviewLayerId: String? = null
    private var filterPreviewDocId: String? = null
    private var filterPreviewRenderedBitmap: Bitmap? = null

    private fun undoStackFor(docId: String): ArrayDeque<KromaDocument> =
        undoStacks.getOrPut(docId) { ArrayDeque() }

    private fun redoStackFor(docId: String): ArrayDeque<KromaDocument> =
        redoStacks.getOrPut(docId) { ArrayDeque() }

    private fun undoQueueMetaFor(docId: String): ArrayDeque<Int?> =
        textQueueUndoMeta.getOrPut(docId) { ArrayDeque() }

    private fun redoQueueMetaFor(docId: String): ArrayDeque<Int?> =
        textQueueRedoMeta.getOrPut(docId) { ArrayDeque() }

    private fun computeResidencyMap(
        docs: List<KromaDocument>,
        activeId: String?,
        warmLimit: Int = maxWarmTabs
    ): Map<String, DocResidencyTier> {
        val result = mutableMapOf<String, DocResidencyTier>()
        val others = docs.filter { it.id != activeId }
            .sortedByDescending { docFocusTicks[it.id] ?: 0L }
        if (activeId != null) result[activeId] = DocResidencyTier.HOT
        others.forEachIndexed { idx, d ->
            val tier = if (idx < warmLimit) DocResidencyTier.WARM else DocResidencyTier.COLD
            result[d.id] = tier
            if (tier == DocResidencyTier.COLD) {
                warmProxyCache.remove(d.id)
            }
        }
        return result
    }

    /** Android ComponentCallbacks2 memory pressure hook mapped to tiered eviction. */
    fun onTrimMemory(level: Int) {
        val state = _uiState.value
        val activeId = state.activeDocId
        when {
            level >= 15 -> {
                // RUNNING_CRITICAL / UI_HIDDEN: drop all non-active warm proxies, trim pools & caches
                warmProxyCache.retainOnly(activeId)
                BufferPool.clear()
                trimBrushPreviewCache(clearAll = true)
                filterPreviewRenderedBitmap = null
                timelapseByDoc.clear()
                lastTimelapseCaptureMs.clear()
                state.openDocuments.filter { it.id != activeId }.forEach {
                    undoStacks[it.id]?.clear()
                    redoStacks[it.id]?.clear()
                    textQueueUndoMeta[it.id]?.clear()
                    textQueueRedoMeta[it.id]?.clear()
                }
                if (level >= 20) {
                    val cacheDir = getApplication<Application>().cacheDir
                    viewModelScope.launch(Dispatchers.IO) {
                        TempStorageCleaner.cleanStaleTempFiles(cacheDir)
                    }
                }
                _uiState.update { s ->
                    s.copy(
                        residencyTiers = computeResidencyMap(s.openDocuments, s.activeDocId, warmLimit = 0),
                        timelapseFrames = emptyList(),
                        cacheStatuses = s.openDocuments.associate { d ->
                            d.id to (if (d.id == activeId) s.cacheStatuses[d.id] ?: DocCacheStatus.READY else DocCacheStatus.CACHED)
                        }
                    )
                }
            }
            level >= 10 -> {
                // RUNNING_LOW: keep at most 1 WARM proxy and halve pool/brush caches
                BufferPool.trimTo(adaptiveBudget.maxBufferPoolBytes / 2L)
                trimBrushPreviewCache(clearAll = false)
                timelapseByDoc.keys.toList().filter { it != activeId }.forEach { timelapseByDoc.remove(it) }
                _uiState.update { s ->
                    s.copy(residencyTiers = computeResidencyMap(s.openDocuments, s.activeDocId, warmLimit = minOf(1, maxWarmTabs)))
                }
            }
            level >= 5 -> {
                // RUNNING_MODERATE: trim history stacks on COLD docs
                BufferPool.trimTo((adaptiveBudget.maxBufferPoolBytes * 3L) / 4L)
                state.openDocuments.filter { state.residencyTiers[it.id] == DocResidencyTier.COLD }.forEach { d ->
                    val u = undoStacks[d.id]
                    val q = textQueueUndoMeta[d.id]
                    while (u != null && u.size > 4) {
                        u.removeFirst()
                        if (q != null && q.isNotEmpty()) q.removeFirst()
                    }
                }
            }
        }
    }

    fun performanceSnapshot(): PerformanceSnapshot =
        PerformanceMonitor.snapshot(
            tier = adaptiveBudget.tier,
            proxyCache = warmProxyCache,
            lastRenderMs = _uiState.value.lastRenderMs
        )

    override fun onCleared() {
        renderJob?.cancel()
        timelapseJob?.cancel()
        hudJob?.cancel()
        filterPreviewJob?.cancel()
        warmProxyCache.clear()
        sessionDocCache.clear()
        undoStacks.clear()
        redoStacks.clear()
        textQueueUndoMeta.clear()
        textQueueRedoMeta.clear()
        timelapseByDoc.clear()
        lastTimelapseCaptureMs.clear()
        filterPreviewRenderedBitmap = null
        filterPreviewOriginalBitmap = null
        BufferPool.clear()
        trimBrushPreviewCache(clearAll = true)
        super.onCleared()
    }

    private fun activateDocument(
        doc: KromaDocument,
        markDirty: Boolean? = null,
        resetHistory: Boolean = false
    ) {
        sessionDocCache[doc.id] = doc
        docFocusTicks[doc.id] = focusTick++
        if (resetHistory) {
            undoStackFor(doc.id).clear()
            redoStackFor(doc.id).clear()
            undoQueueMetaFor(doc.id).clear()
            redoQueueMetaFor(doc.id).clear()
        }
        val uStack = undoStackFor(doc.id)
        val rStack = redoStackFor(doc.id)
        // <16ms tab-switch fast path: surface cached proxy immediately before full composite runs
        val fastProxy = warmProxyCache.get(doc.id)?.takeIf { !it.isRecycled } ?: doc.referenceComposite
        _uiState.update { state ->
            val existingIdx = state.openDocuments.indexOfFirst { it.id == doc.id }
            val nextTabs = if (existingIdx >= 0) {
                state.openDocuments.toMutableList().apply { set(existingIdx, doc) }
            } else {
                state.openDocuments + doc
            }
            val nextDirty = if (markDirty != null) {
                state.dirtyFlags + (doc.id to markDirty)
            } else {
                state.dirtyFlags.putIfAbsentCopy(doc.id, false)
            }
            val nextTiers = computeResidencyMap(nextTabs, doc.id)
            val nextStatuses = state.cacheStatuses.toMutableMap().apply {
                nextTabs.forEach { d ->
                    if (d.id == doc.id) put(d.id, DocCacheStatus.LOADING)
                    else putIfAbsent(d.id, DocCacheStatus.CACHED)
                }
            }
            state.copy(
                currentScreen = AppScreen.EDITOR,
                openDocuments = nextTabs,
                activeDocId = doc.id,
                dirtyFlags = nextDirty,
                residencyTiers = nextTiers,
                cacheStatuses = nextStatuses,
                document = doc,
                renderedPreview = fastProxy ?: state.renderedPreview,
                selectedLayerId = doc.layers.firstOrNull { l -> l.id == state.selectedLayerId }?.id
                    ?: doc.layers.lastOrNull()?.id,
                beforePreview = doc.referenceComposite,
                canUndo = uStack.isNotEmpty(),
                canRedo = rStack.isNotEmpty(),
                diffMetrics = null,
                removeMaskPoints = emptyList(),
                drawerExpanded = true,
                activeTab = DrawerTab.LAYERS,
                timelapseFrames = timelapseByDoc[doc.id]?.filter { !it.isRecycled }.orEmpty()
            )
        }
        scheduleRender(doc, immediate = true)
    }

    private fun Map<String, Boolean>.putIfAbsentCopy(key: String, default: Boolean): Map<String, Boolean> =
        if (containsKey(key)) this else this + (key to default)

    init {
        BufferPool.configureMaxBytes(adaptiveBudget.maxBufferPoolBytes)
        configureBrushPreviewCacheBytes(adaptiveBudget.maxBrushCacheBytes)
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val (projects, fonts, savedActions, savedStyles, savedPatterns, savedBrushes) = withContext(Dispatchers.IO) {
                Tuple6(
                    ProjectRepository.seedIfNeeded(ctx),
                    FontRepository.loadAndRegister(ctx),
                    ActionStyleLibraryRepository.loadActions(ctx),
                    ActionStyleLibraryRepository.loadStyles(ctx),
                    ActionStyleLibraryRepository.loadPatterns(ctx),
                    ActionStyleLibraryRepository.loadBrushes(ctx)
                )
            }
            val savedGroups = withContext(Dispatchers.IO) { ProjectRepository.loadGroups(ctx) }
            val savedTextManagement = withContext(Dispatchers.IO) { TextManagementRepository.load(ctx) }
            val prefs = ctx.getSharedPreferences(TEXT_PREFS_NAME, Context.MODE_PRIVATE)
            val savedOptionName = prefs.getString(PREF_FONT_OPTION, com.example.engine.model.TextFontOption.SANS_BOLD.name)
            val savedOption = runCatching {
                com.example.engine.model.TextFontOption.valueOf(savedOptionName ?: com.example.engine.model.TextFontOption.SANS_BOLD.name)
            }.getOrDefault(com.example.engine.model.TextFontOption.SANS_BOLD)
            val savedCustomIdRaw = prefs.getString(PREF_CUSTOM_FONT_ID, null)?.takeIf { it.isNotBlank() }
            val matchedCustom = savedCustomIdRaw?.let { id -> fonts.firstOrNull { it.id == id } }
            val savedWeight = prefs.getInt(PREF_FONT_WEIGHT, 700).coerceIn(100, 900)
            val savedBold = prefs.getBoolean(PREF_FONT_BOLD, false)
            val savedItalic = prefs.getBoolean(PREF_FONT_ITALIC, false)
            val appPrefs = ctx.getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
            val savedBackdropName = appPrefs.getString(PREF_BACKDROP_MODE, com.example.engine.model.CanvasBackdropMode.DARK_CHECK.name)
            val savedBackdrop = runCatching {
                com.example.engine.model.CanvasBackdropMode.valueOf(savedBackdropName ?: com.example.engine.model.CanvasBackdropMode.DARK_CHECK.name)
            }.getOrDefault(com.example.engine.model.CanvasBackdropMode.DARK_CHECK)
            val savedAppearance = CanvasAppearanceSettings(
                workspaceColor = appPrefs.getInt(PREF_WORKSPACE_COLOR, 0xFF14161A.toInt()),
                showBorder = appPrefs.getBoolean(PREF_SHOW_BORDER, true),
                showShadow = false,
                showRuler = appPrefs.getBoolean(PREF_SHOW_RULER, false),
                showGrid = appPrefs.getBoolean(PREF_SHOW_GRID, false),
                gridSizePx = appPrefs.getInt(PREF_GRID_SIZE_PX, 64).coerceIn(16, 256),
                snapToGrid = appPrefs.getBoolean(PREF_SNAP_TO_GRID, false),
                showCenterGuide = appPrefs.getBoolean(PREF_SHOW_CENTER_GUIDE, true)
            )
            val savedRuler = DrawingRulerState(
                rulerColor = appPrefs.getInt(PREF_RULER_COLOR, 0xFFE53935.toInt()),
                symmetryColor = appPrefs.getInt(PREF_SYMMETRY_COLOR, 0xFF1E88E5.toInt()),
                spacingPx = appPrefs.getFloat(PREF_RULER_SPACING_PX, 96f).coerceIn(36f, 220f)
            )
            val savedToolVisibility = ToolVisibilityConfig.decodeFromPrefs(
                hiddenToolNames = appPrefs.getStringSet(PREF_HIDDEN_TOOLS, null),
                hiddenActionNames = appPrefs.getStringSet(PREF_HIDDEN_ACTIONS, null),
                topOrderRaw = appPrefs.getString(PREF_TOP_BAR_ORDER, null),
                bottomOrderRaw = appPrefs.getString(PREF_BOTTOM_BAR_ORDER, null),
                leftOrderRaw = appPrefs.getString(PREF_LEFT_BAR_ORDER, null),
                rightOrderRaw = appPrefs.getString(PREF_RIGHT_BAR_ORDER, null)
            )
            val savedStabilizer = BrushStabilizerConfig(
                strength = appPrefs.getFloat(PREF_STAB_STRENGTH, 0f).coerceIn(0f, 1f),
                lazyStringNorm = appPrefs.getFloat(PREF_STAB_LAZY, 0f).coerceIn(0f, 1f),
                forceFadeEnabled = appPrefs.getBoolean(PREF_STAB_FADE_ENABLED, false),
                forceFadeLength = appPrefs.getFloat(PREF_STAB_FADE_LEN, 0.35f).coerceIn(0.05f, 1f)
            )
            val savedGroupPrimaryRaw = appPrefs.getString(PREF_GROUP_PRIMARY_TOOLS, null)
            val savedGroupPrimary = savedGroupPrimaryRaw.orEmpty()
                .split(",")
                .mapNotNull { pair ->
                    val parts = pair.split(":")
                    if (parts.size != 2) return@mapNotNull null
                    val anchor = runCatching { CanvasTool.valueOf(parts[0]) }.getOrNull()
                    val selected = runCatching { CanvasTool.valueOf(parts[1]) }.getOrNull()
                    if (anchor != null && selected != null) anchor to selected else null
                }
                .toMap()
            _uiState.update {
                it.copy(
                    recentProjects = projects,
                    projectGroups = savedGroups,
                    customFonts = fonts,
                    canvasBackdropMode = savedBackdrop,
                    canvasAppearance = savedAppearance,
                    drawingRuler = savedRuler,
                    toolVisibility = savedToolVisibility,
                    groupPrimaryTools = savedGroupPrimary,
                    brushStabilizer = savedStabilizer,
                    lastUsedFontOption = savedOption,
                    lastUsedCustomFontId = matchedCustom?.id,
                    lastUsedCustomFontName = matchedCustom?.name,
                    lastUsedFontWeight = savedWeight,
                    lastUsedBold = savedBold,
                    lastUsedItalic = savedItalic,
                    actionSets = if (!savedActions.isNullOrEmpty()) savedActions else it.actionSets,
                    activeActionSetId = savedActions?.firstOrNull()?.id ?: it.activeActionSetId,
                    importedStyles = savedStyles,
                    stylePatterns = savedPatterns,
                    brushes = if (!savedBrushes.isNullOrEmpty()) {
                        val defaultList = StudioPresets.builtInBrushes()
                        val defaultById = defaultList.associateBy { it.id }
                        val legacyRemovedIds = setOf("b_stipple", "b_sponge", "b_noise_fog")
                        val customBrushes = savedBrushes.filter { b ->
                            !defaultById.containsKey(b.id) && b.id !in legacyRemovedIds
                        }.map { it.copy(isBuiltIn = false) }
                        val mergedBuiltIns = defaultList.map { def ->
                            val saved = savedBrushes.firstOrNull { it.id == def.id }
                            if (saved != null) {
                                def.copy(diameterPx = saved.diameterPx, opacity = saved.opacity)
                            } else def
                        }
                        mergedBuiltIns + customBrushes
                    } else it.brushes,
                    textManagement = if (it.textManagement.fullScriptText.isNotEmpty()) it.textManagement else savedTextManagement
                )
            }
        }
    }

    private fun persistLastUsedFont(
        fontOption: com.example.engine.model.TextFontOption,
        customFontId: String?,
        customFontName: String?,
        fontWeight: Int,
        bold: Boolean,
        italic: Boolean
    ) {
        val prefs = getApplication<Application>().getSharedPreferences(TEXT_PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(PREF_FONT_OPTION, fontOption.name)
            .putString(PREF_CUSTOM_FONT_ID, customFontId.orEmpty())
            .putString(PREF_CUSTOM_FONT_NAME, customFontName.orEmpty())
            .putInt(PREF_FONT_WEIGHT, fontWeight)
            .putBoolean(PREF_FONT_BOLD, bold)
            .putBoolean(PREF_FONT_ITALIC, italic)
            .apply()
    }

    private data class Tuple6<A, B, C, D, E, F>(val a: A, val b: B, val c: C, val d: D, val e: E, val f: F)

    fun toggleGroupGallery(open: Boolean? = null) {
        _uiState.update { s ->
            val canOpen = s.activeGroupId != null && s.recentProjects.any { it.groupId == s.activeGroupId }
            val next = if (!canOpen) false else (open ?: !s.groupGalleryOpen)
            s.copy(groupGalleryOpen = next)
        }
    }

    fun openProject(record: ProjectRecord, enteredGroupId: String? = null) {
        viewModelScope.launch {
            val prevState = _uiState.value
            val prevDoc = prevState.document
            val prevDirty = prevDoc != null && prevState.dirtyFlags[prevDoc.id] == true
            val prevPreview = prevState.renderedPreview
            if (prevDoc != null && prevDoc.id != record.id && prevDirty) {
                sessionDocCache[prevDoc.id] = prevDoc
                val savedProjects = withContext(Dispatchers.IO) {
                    ProjectRepository.saveSnapshot(getApplication(), prevDoc, prevPreview)
                }
                _uiState.update {
                    it.copy(
                        recentProjects = savedProjects,
                        dirtyFlags = it.dirtyFlags + (prevDoc.id to false)
                    )
                }
            }
            val existing = _uiState.value.openDocuments.firstOrNull { it.id == record.id }
            val doc = existing ?: sessionDocCache[record.id] ?: withContext(Dispatchers.IO) {
                ProjectRepository.loadSavedDocument(getApplication(), record)
            } ?: return@launch
            _uiState.update {
                it.copy(
                    activeGroupId = enteredGroupId,
                    groupGalleryOpen = false
                )
            }
            activateDocument(doc, markDirty = if (existing != null) null else false, resetHistory = existing == null)
        }
    }

    fun switchToDocument(docId: String) {
        val state = _uiState.value
        if (state.activeDocId == docId) return
        val target = state.openDocuments.firstOrNull { it.id == docId } ?: return
        activateDocument(target, markDirty = null, resetHistory = false)
    }

    fun closeDocument(docId: String) {
        val state = _uiState.value
        val targetIdx = state.openDocuments.indexOfFirst { it.id == docId }
        if (targetIdx < 0) return
        val closingDoc = state.openDocuments[targetIdx]
        val isDirty = state.dirtyFlags[docId] == true
        val preview = if (state.activeDocId == docId) state.renderedPreview else closingDoc.referenceComposite

        if (state.openDocuments.size <= 1) {
            returnToHome()
            return
        }

        val remaining = state.openDocuments.filterNot { it.id == docId }
        val nextActive = if (state.activeDocId == docId) {
            remaining[targetIdx.coerceAtMost(remaining.lastIndex)]
        } else {
            state.document
        }

        undoStacks.remove(docId)
        redoStacks.remove(docId)
        warmProxyCache.remove(docId)
        docFocusTicks.remove(docId)
        sessionDocCache[closingDoc.id] = closingDoc

        _uiState.update { s ->
            s.copy(
                openDocuments = remaining,
                dirtyFlags = s.dirtyFlags - docId,
                residencyTiers = computeResidencyMap(remaining, nextActive?.id),
                cacheStatuses = s.cacheStatuses - docId,
                activeDocId = nextActive?.id,
                document = nextActive,
                renderedPreview = nextActive?.let { warmProxyCache.get(it.id) ?: it.referenceComposite } ?: s.renderedPreview,
                selectedLayerId = nextActive?.layers?.lastOrNull()?.id,
                beforePreview = nextActive?.referenceComposite,
                canUndo = nextActive?.let { undoStackFor(it.id).isNotEmpty() } ?: false,
                canRedo = nextActive?.let { redoStackFor(it.id).isNotEmpty() } ?: false,
                removeMaskPoints = if (state.activeDocId == docId) emptyList() else s.removeMaskPoints
            )
        }
        if (state.activeDocId == docId && nextActive != null) {
            scheduleRender(nextActive, immediate = true)
        }
        if (isDirty) {
            viewModelScope.launch {
                val updated = withContext(Dispatchers.IO) {
                    ProjectRepository.saveSnapshot(getApplication(), closingDoc, preview)
                }
                _uiState.update { it.copy(recentProjects = updated) }
            }
        }
        showHud("Dokumen ditutup")
    }

    fun duplicateDocument(docId: String) {
        val state = _uiState.value
        val source = state.openDocuments.firstOrNull { it.id == docId } ?: return
        val copiedLayers = source.layers.map { layer ->
            val bmpCopy = layer.bitmap?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true)
            val maskCopy = layer.mask?.let { m ->
                m.copy(bitmap = m.bitmap?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true))
            }
            layer.copy(
                id = java.util.UUID.randomUUID().toString(),
                bitmap = bmpCopy,
                mask = maskCopy
            )
        }
        val refCopy = source.referenceComposite?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, false)
        val duplicate = source.copy(
            id = java.util.UUID.randomUUID().toString(),
            name = "${source.name.substringBeforeLast('.')} Copy",
            layers = copiedLayers,
            referenceComposite = refCopy
        )
        activateDocument(duplicate, markDirty = true, resetHistory = true)
        showHud("Duplikat dibuat")
    }

    fun createBlankProject(width: Int, height: Int, label: String, groupId: String? = null) {
        val id = java.util.UUID.randomUUID().toString()
        val blankBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        val doc = KromaDocument(
            id = id,
            name = label,
            width = width,
            height = height,
            sourceFormat = "Canvas",
            layers = listOf(
                LayerNode(
                    name = "Background",
                    kind = LayerKind.RASTER,
                    bitmap = blankBmp,
                    blendMode = BlendMode.NORMAL,
                    opacity = 1f
                )
            ),
            referenceComposite = blankBmp.copy(Bitmap.Config.ARGB_8888, false)
        )
        _uiState.update {
            it.copy(
                activeGroupId = groupId?.takeIf { g -> g.isNotBlank() },
                groupGalleryOpen = false
            )
        }
        activateDocument(doc, markDirty = true, resetHistory = true)
        if (!groupId.isNullOrBlank()) {
            viewModelScope.launch {
                val updated = withContext(Dispatchers.IO) {
                    ProjectRepository.saveSnapshot(getApplication(), doc, doc.referenceComposite)
                    ProjectRepository.assignProjectToGroup(getApplication(), id, groupId)
                }
                _uiState.update { it.copy(recentProjects = updated) }
            }
        }
        showHud("Project baru siap")
    }

    fun returnToHome() {
        val state = _uiState.value
        val activeDoc = state.document
        val activePreview = state.renderedPreview
        val dirtyDocs = state.openDocuments.filter { state.dirtyFlags[it.id] == true || it.id == activeDoc?.id }
        dirtyDocs.forEach { sessionDocCache[it.id] = it }

        viewModelScope.launch {
            var latestProjects = state.recentProjects
            val cleared = mutableMapOf<String, Boolean>()
            for (d in dirtyDocs) {
                val preview = if (d.id == activeDoc?.id) activePreview else d.referenceComposite
                latestProjects = withContext(Dispatchers.IO) {
                    ProjectRepository.saveSnapshot(getApplication(), d, preview)
                }
                cleared[d.id] = false
            }
            _uiState.update {
                it.copy(
                    currentScreen = AppScreen.HOME,
                    activeGroupId = null,
                    groupGalleryOpen = false,
                    recentProjects = latestProjects,
                    dirtyFlags = it.dirtyFlags + cleared,
                    loupe = it.loupe.copy(active = false),
                    removeMaskPoints = emptyList()
                )
            }
        }
    }

    fun deleteProject(id: String) {
        sessionDocCache.remove(id)
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                ProjectRepository.deleteProject(getApplication(), id)
            }
            _uiState.update { it.copy(recentProjects = updated) }
        }
    }

    fun renameProject(id: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        sessionDocCache[id]?.let { cached ->
            sessionDocCache[id] = cached.copy(name = trimmed)
        }
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                ProjectRepository.renameProject(getApplication(), id, trimmed)
            }
            _uiState.update { s ->
                s.copy(
                    recentProjects = updated,
                    openDocuments = s.openDocuments.map { d -> if (d.id == id) d.copy(name = trimmed) else d },
                    document = s.document?.let { d -> if (d.id == id) d.copy(name = trimmed) else d }
                )
            }
            showHud("Nama project diperbarui")
        }
    }

    fun createProjectGroup(name: String, colorArgb: Int, onCreated: ((ProjectGroup) -> Unit)? = null) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val (groups, created) = withContext(Dispatchers.IO) {
                ProjectRepository.createGroup(getApplication(), trimmed, colorArgb)
            }
            _uiState.update { it.copy(projectGroups = groups) }
            onCreated?.invoke(created)
            showHud("Grup \"${created.name}\" dibuat")
        }
    }

    fun updateProjectGroup(groupId: String, newName: String, newColorArgb: Int) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val groups = withContext(Dispatchers.IO) {
                ProjectRepository.updateGroup(getApplication(), groupId, trimmed, newColorArgb)
            }
            _uiState.update { it.copy(projectGroups = groups) }
            showHud("Grup diperbarui")
        }
    }

    fun deleteProjectGroup(groupId: String) {
        viewModelScope.launch {
            val (groups, projects) = withContext(Dispatchers.IO) {
                ProjectRepository.deleteGroup(getApplication(), groupId)
            }
            _uiState.update {
                it.copy(
                    projectGroups = groups,
                    recentProjects = projects,
                    activeGroupId = if (it.activeGroupId == groupId) null else it.activeGroupId,
                    groupGalleryOpen = if (it.activeGroupId == groupId) false else it.groupGalleryOpen
                )
            }
            showHud("Grup dihapus")
        }
    }

    fun assignProjectToGroup(projectId: String, groupId: String?) {
        viewModelScope.launch {
            val projects = withContext(Dispatchers.IO) {
                ProjectRepository.assignProjectToGroup(getApplication(), projectId, groupId)
            }
            _uiState.update { it.copy(recentProjects = projects) }
            val label = _uiState.value.projectGroups.firstOrNull { it.id == groupId }?.name ?: "Tanpa Grup"
            showHud("Dipindahkan ke $label")
        }
    }

    fun loadSamplePlate(plate: SamplePlate) {
        viewModelScope.launch {
            val doc = withContext(Dispatchers.Default) {
                StudioPresets.loadSampleDocument(getApplication(), plate)
            }
            _uiState.update { it.copy(selectedSamplePlate = plate) }
            activateDocument(doc, markDirty = false, resetHistory = true)
            showHud("Loaded ${doc.name}")
        }
    }

    private val historyLabelStacks = mutableMapOf<String, MutableList<HistoryEntry>>()

    private fun historyLabelsFor(docId: String): MutableList<HistoryEntry> =
        historyLabelStacks.getOrPut(docId) { mutableListOf(HistoryEntry(label = "Dokumen dibuka")) }

    private fun pushHistory(previous: KromaDocument, label: String = "Perubahan") {
        val uStack = undoStackFor(previous.id)
        val rStack = redoStackFor(previous.id)
        val qUndo = undoQueueMetaFor(previous.id)
        val qRedo = redoQueueMetaFor(previous.id)
        val labels = historyLabelsFor(previous.id)
        if (uStack.size >= adaptiveBudget.maxUndoDepth) {
            uStack.removeFirst()
            if (qUndo.isNotEmpty()) qUndo.removeFirst()
            if (labels.size > 1) labels.removeAt(1)
        }
        uStack.addLast(previous)
        qUndo.addLast(pendingCommitQueueLineIndex)
        pendingCommitQueueLineIndex = null
        rStack.clear()
        qRedo.clear()
        // Trim any redo history labels beyond current index
        while (labels.size > uStack.size) labels.removeAt(labels.lastIndex)
        labels.add(HistoryEntry(label = label))
        _uiState.update {
            it.copy(
                canUndo = uStack.isNotEmpty(),
                canRedo = false,
                historyEntries = labels.toList(),
                historyIndex = labels.lastIndex
            )
        }
    }

    private fun syncDocInState(
        next: KromaDocument,
        markDirty: Boolean = true,
        extra: (KromaUiState) -> KromaUiState = { it }
    ) {
        sessionDocCache[next.id] = next
        _uiState.update { state ->
            val updatedTabs = state.openDocuments.map { if (it.id == next.id) next else it }
            val nextDirty = if (markDirty) state.dirtyFlags + (next.id to true) else state.dirtyFlags
            val uStack = undoStackFor(next.id)
            val rStack = redoStackFor(next.id)
            extra(
                state.copy(
                    openDocuments = updatedTabs,
                    dirtyFlags = nextDirty,
                    document = if (state.activeDocId == next.id) next else state.document,
                    canUndo = if (state.activeDocId == next.id) uStack.isNotEmpty() else state.canUndo,
                    canRedo = if (state.activeDocId == next.id) rStack.isNotEmpty() else state.canRedo
                )
            )
        }
    }

    fun undo(): Boolean {
        val current = _uiState.value.document ?: return false
        val uStack = undoStackFor(current.id)
        val rStack = redoStackFor(current.id)
        if (uStack.isEmpty()) {
            showHud("Undo stack empty")
            return false
        }
        val prev = uStack.removeLast()
        rStack.addLast(current)
        val qUndo = undoQueueMetaFor(current.id)
        val qRedo = redoQueueMetaFor(current.id)
        val restoredQueueLineIdx = if (qUndo.isNotEmpty()) qUndo.removeLast() else null
        qRedo.addLast(restoredQueueLineIdx)
        val labels = historyLabelsFor(current.id)
        syncDocInState(prev, markDirty = true) {
            it.copy(
                selectedLayerId = prev.layers.firstOrNull { l -> l.id == it.selectedLayerId }?.id
                    ?: prev.layers.lastOrNull()?.id,
                historyEntries = labels.toList(),
                historyIndex = uStack.size.coerceIn(0, (labels.size - 1).coerceAtLeast(0))
            )
        }
        if (restoredQueueLineIdx != null) {
            restoreQueueLineOnUndo(restoredQueueLineIdx)
        }
        scheduleRender(prev, immediate = true)
        showHud(
            if (restoredQueueLineIdx != null) "Undo · baris dikembalikan ke antrean"
            else "Undo · ${uStack.size} tersisa"
        )
        return true
    }

    fun redo(): Boolean {
        val current = _uiState.value.document ?: return false
        val uStack = undoStackFor(current.id)
        val rStack = redoStackFor(current.id)
        if (rStack.isEmpty()) {
            showHud("Redo stack empty")
            return false
        }
        val next = rStack.removeLast()
        uStack.addLast(current)
        val qUndo = undoQueueMetaFor(current.id)
        val qRedo = redoQueueMetaFor(current.id)
        val reapplyQueueLineIdx = if (qRedo.isNotEmpty()) qRedo.removeLast() else null
        qUndo.addLast(reapplyQueueLineIdx)
        val labels = historyLabelsFor(current.id)
        syncDocInState(next, markDirty = true) {
            it.copy(
                selectedLayerId = next.layers.firstOrNull { l -> l.id == it.selectedLayerId }?.id
                    ?: next.layers.lastOrNull()?.id,
                historyEntries = labels.toList(),
                historyIndex = uStack.size.coerceIn(0, (labels.size - 1).coerceAtLeast(0))
            )
        }
        if (reapplyQueueLineIdx != null) {
            markQueueLineProcessedAndAdvance(reapplyQueueLineIdx, advance = _uiState.value.textManagement.settings.autoAdvance)
        }
        scheduleRender(next, immediate = true)
        showHud("Redo · ${rStack.size} di depan")
        return true
    }

    fun jumpToHistory(targetIndex: Int) {
        val currentIdx = _uiState.value.historyIndex
        if (targetIndex == currentIdx) return
        if (targetIndex < currentIdx) {
            repeat(currentIdx - targetIndex) { if (!undo()) return }
        } else {
            repeat(targetIndex - currentIdx) { if (!redo()) return }
        }
    }

    private fun mutateDocument(
        recordUndo: Boolean = true,
        immediate: Boolean = false,
        transform: (KromaDocument) -> KromaDocument
    ) {
        val current = _uiState.value.document ?: return
        val next = transform(current)
        if (next === current) return
        if (recordUndo) pushHistory(current)
        syncDocInState(next, markDirty = true)
        scheduleRender(next, immediate = immediate)
    }

    private fun scheduleRenderLive(doc: KromaDocument) {
        if (liveRenderInFlight && renderJob?.isActive == true) {
            pendingLiveDoc = doc
            return
        }
        pendingLiveDoc = null
        lastLiveRenderMs = System.currentTimeMillis()
        scheduleRender(doc, immediate = true, isLivePreview = true)
    }

    private fun scheduleRender(
        doc: KromaDocument,
        immediate: Boolean = false,
        excludedOverride: Set<String>? = null,
        isLivePreview: Boolean = false
    ) {
        renderJob?.cancel()
        liveRenderInFlight = isLivePreview
        if (!isLivePreview) pendingLiveDoc = null
        renderJob = viewModelScope.launch {
            try {
                if (!immediate) delay(36L)
                if (!isLivePreview) {
                    _uiState.update { it.copy(isRendering = true) }
                }
                val lutMap = _uiState.value.luts.associateBy { it.id }
                val wireframe = _uiState.value.showFallbackWireframe
                val curState = _uiState.value
                val excludedIds = excludedOverride ?: setOfNotNull(
                    curState.activeTextEditor?.editingLayerId,
                    curState.transformingTextLayerId
                )
                val targetMaxDim = if (isLivePreview) adaptiveBudget.previewMaxDimLive else adaptiveBudget.previewMaxDimHq
                val targetMaxPixels = if (isLivePreview) adaptiveBudget.previewMaxPixelsLive else adaptiveBudget.previewMaxPixelsHq
                val result = withContext(Dispatchers.Default) {
                    val t0 = System.nanoTime()
                    val bmp = CompositorEngine.composite(
                        doc = doc,
                        lutCatalog = lutMap,
                        maxDim = targetMaxDim,
                        showFallbackWireframe = wireframe,
                        excludedLayerIds = excludedIds,
                        maxPixels = targetMaxPixels
                    )
                    val hist = if (isLivePreview) null else CompositorEngine.computeHistogram(bmp)
                    val dur = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                    val diff = if (!isLivePreview && _uiState.value.diffHeatmapEnabled && doc.referenceComposite != null) {
                        DiffValidator.compare(bmp, doc.referenceComposite, doc.sourceFormat)
                    } else null
                    Triple(bmp, hist, Pair(dur, diff))
                }
                if (excludedIds.isEmpty()) {
                    warmProxyCache.put(doc.id, result.first)
                    if (!isLivePreview) {
                        captureTimelapseFrameIfDue(doc.id, result.first)
                    }
                }
                _uiState.update {
                    it.copy(
                        renderedPreview = if (it.activeDocId == doc.id) result.first else it.renderedPreview,
                        histogram = if (it.activeDocId == doc.id) (result.second ?: it.histogram) else it.histogram,
                        lastRenderMs = result.third.first,
                        diffMetrics = result.third.second ?: it.diffMetrics,
                        cacheStatuses = it.cacheStatuses + (doc.id to DocCacheStatus.READY),
                        isRendering = false
                    )
                }
            } finally {
                if (isLivePreview) {
                    liveRenderInFlight = false
                    val queued = pendingLiveDoc
                    if (queued != null && queued.id == _uiState.value.activeDocId) {
                        pendingLiveDoc = null
                        scheduleRenderLive(queued)
                    }
                }
            }
        }
    }

    private fun inspectorForTab(tab: DrawerTab): ActiveInspector = when (tab) {
        DrawerTab.ADJUST -> ActiveInspector.ADJUST
        DrawerTab.FILTERS -> ActiveInspector.FILTER
        DrawerTab.STYLES -> ActiveInspector.STYLE
        DrawerTab.ACTIONS -> ActiveInspector.ACTION
        DrawerTab.LAYERS, DrawerTab.ASSETS -> ActiveInspector.NONE
    }

    fun selectTab(tab: DrawerTab) {
        val leavingFilter = (_uiState.value.activeTab == DrawerTab.FILTERS) &&
            (tab != DrawerTab.FILTERS || _uiState.value.drawerExpanded)
        if (leavingFilter) cancelStudioFilterIfActive(showFeedback = false)
        _uiState.update { state ->
            if (state.activeTab == tab && state.drawerExpanded) {
                state.copy(
                    toolPopoverOpen = false,
                    colorPickerOpen = false,
                    brushPickerOpen = false,
                    drawerExpanded = false,
                    drawerTall = false,
                    activeInspector = ActiveInspector.NONE
                )
            } else {
                state.copy(
                    toolPopoverOpen = false,
                    colorPickerOpen = false,
                    brushPickerOpen = false,
                    activeTab = tab,
                    drawerExpanded = true,
                    activeInspector = inspectorForTab(tab)
                )
            }
        }
    }

    fun toggleToolPopover() {
        _uiState.update { state ->
            val opening = !state.toolPopoverOpen
            state.copy(
                toolPopoverOpen = opening,
                colorPickerOpen = if (opening) false else state.colorPickerOpen,
                brushPickerOpen = if (opening) false else state.brushPickerOpen,
                // Prevent visual collision with any open inspector/layers drawer
                drawerExpanded = if (opening) false else state.drawerExpanded,
                activeInspector = if (opening) ActiveInspector.NONE else state.activeInspector
            )
        }
    }

    fun dismissToolPopover() {
        _uiState.update { if (it.toolPopoverOpen) it.copy(toolPopoverOpen = false) else it }
    }

    fun toggleColorPicker() {
        _uiState.update { state ->
            val opening = !state.colorPickerOpen
            state.copy(
                colorPickerOpen = opening,
                brushPickerOpen = if (opening) false else state.brushPickerOpen,
                previousBrushColor = if (opening) state.activeBrushColor else state.previousBrushColor,
                toolPopoverOpen = if (opening) false else state.toolPopoverOpen,
                drawerExpanded = if (opening) false else state.drawerExpanded,
                activeInspector = if (opening) ActiveInspector.NONE else state.activeInspector
            )
        }
    }

    fun toggleBrushPicker() {
        _uiState.update { state ->
            val opening = !state.brushPickerOpen
            state.copy(
                brushPickerOpen = opening,
                colorPickerOpen = if (opening) false else state.colorPickerOpen,
                toolPopoverOpen = if (opening) false else state.toolPopoverOpen,
                drawerExpanded = if (opening) false else state.drawerExpanded,
                activeInspector = if (opening) ActiveInspector.NONE else state.activeInspector
            )
        }
    }

    fun dismissBrushPicker() {
        _uiState.update { if (it.brushPickerOpen) it.copy(brushPickerOpen = false) else it }
    }

    fun dismissColorPicker() {
        _uiState.update { s ->
            if (!s.colorPickerOpen) s
            else s.copy(
                colorPickerOpen = false,
                recentBrushColors = (listOf(s.activeBrushColor) + s.recentBrushColors.filterNot { it == s.activeBrushColor }).take(8)
            )
        }
    }

    fun savePaletteColor(color: Int) {
        _uiState.update { s ->
            if (color in s.savedPaletteColors) s
            else s.copy(savedPaletteColors = (s.savedPaletteColors + color).takeLast(15))
        }
        showHud("Warna disimpan ke palet")
    }

    fun toggleDrawerExpanded() {
        if (_uiState.value.drawerExpanded) {
            cancelStudioFilterIfActive(showFeedback = false)
        }
        _uiState.update { state ->
            val next = !state.drawerExpanded
            state.copy(
                toolPopoverOpen = false,
                drawerExpanded = next,
                drawerTall = false,
                activeInspector = if (next) inspectorForTab(state.activeTab) else ActiveInspector.NONE
            )
        }
    }

    fun setDrawerTall(tall: Boolean) {
        _uiState.update { it.copy(toolPopoverOpen = false, drawerExpanded = true, drawerTall = tall) }
    }

    fun selectTool(tool: CanvasTool) {
        cancelStudioFilterIfActive(showFeedback = false)
        val resolvedTool = when (tool) {
            CanvasTool.HAND, CanvasTool.ZOOM -> CanvasTool.PAN
            else -> tool
        }
        val groupAnchor = com.example.ui.components.groupAnchorFor(tool)
        if (groupAnchor != null) {
            val nextMap = _uiState.value.groupPrimaryTools + (groupAnchor to tool)
            _uiState.update { it.copy(groupPrimaryTools = nextMap) }
            val encoded = nextMap.entries.joinToString(",") { "${it.key.name}:${it.value.name}" }
            getApplication<Application>()
                .getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(PREF_GROUP_PRIMARY_TOOLS, encoded)
                .apply()
        }
        when (resolvedTool) {
            CanvasTool.FX_FILTER -> {
                _uiState.update {
                    it.copy(
                        toolPopoverOpen = false,
                        activeTab = DrawerTab.ADJUST,
                        activeInspector = ActiveInspector.ADJUST,
                        drawerExpanded = true,
                        loupe = it.loupe.copy(active = false)
                    )
                }
            }
            CanvasTool.ACTIONS -> {
                _uiState.update {
                    it.copy(
                        toolPopoverOpen = false,
                        activeTab = DrawerTab.ACTIONS,
                        activeInspector = ActiveInspector.ACTION,
                        drawerExpanded = true,
                        loupe = it.loupe.copy(active = false)
                    )
                }
            }
            else -> {
                _uiState.update {
                    it.copy(
                        activeTool = resolvedTool,
                        toolPopoverOpen = false,
                        drawerExpanded = false,
                        activeInspector = ActiveInspector.NONE,
                        activeTextEditor = if (resolvedTool == CanvasTool.TEXT) it.activeTextEditor else null,
                        activeTextTransform = if (resolvedTool == CanvasTool.TEXT || resolvedTool == CanvasTool.PAN) it.activeTextTransform else null,
                        transformingTextLayerId = if (resolvedTool == CanvasTool.TEXT || resolvedTool == CanvasTool.PAN) it.transformingTextLayerId else null,
                        maskPaintReveal = if (resolvedTool == CanvasTool.ERASER) false else it.maskPaintReveal,
                        cloneSettingSource = if (resolvedTool == CanvasTool.CLONE) it.cloneSettingSource else false,
                        cropFrame = if (resolvedTool == CanvasTool.CROP) CropFrameState() else it.cropFrame,
                        loupe = it.loupe.copy(active = false)
                    )
                }
                when (resolvedTool) {
                    CanvasTool.TEXT -> showHud("Ketuk kanvas sekali untuk teks")
                    CanvasTool.BRUSH -> showHud(if (_uiState.value.brushPaintMaskMode) "Mode: Kuas Mask" else "Kuas siap · gambar di kanvas")
                    CanvasTool.FILL -> showHud("Ketuk area di kanvas untuk mengisi warna")
                    CanvasTool.MAGIC_SELECT -> showHud("Ketuk area warna yang ingin diseleksi")
                    CanvasTool.REMOVE -> showHud("Oles area yang ingin dihapus, lalu Terapkan")
                    CanvasTool.CLONE -> showHud("Ketuk Ambil Sumber untuk menentukan titik kloning")
                    CanvasTool.DODGE -> showHud("Dodge siap · oles untuk mencerahkan (${_uiState.value.toneRange.label})")
                    CanvasTool.BURN -> showHud("Burn siap · oles untuk menggelapkan (${_uiState.value.toneRange.label})")
                    CanvasTool.SPONGE -> showHud("Sponge siap · mode ${_uiState.value.spongeMode.label}")
                    CanvasTool.LASSO_FILL -> showHud("Tarik bebas untuk mengisi area warna")
                    CanvasTool.VECTOR -> showHud("Pen Bezier · ketuk kanvas untuk titik, tarik untuk kurva")
                    CanvasTool.CROP -> showHud("Tarik pegangan atas/bawah/kiri/kanan secara terpisah")
                    else -> Unit
                }
            }
        }
    }

    fun setShapeDrawMode(mode: ShapeDrawMode) {
        _uiState.update { it.copy(shapeDrawMode = mode, activeTool = CanvasTool.SHAPE) }
    }

    fun toggleShapeFilled() {
        _uiState.update { it.copy(shapeFilled = !it.shapeFilled) }
    }

    fun updateBrushSize(px: Float) {
        val clamped = px.coerceIn(1f, 80f)
        val normRadius = (clamped / 640f).coerceIn(0.015f, 0.14f)
        _uiState.update { it.copy(activeBrushSizePx = clamped, removeBrushRadiusNorm = normRadius) }
    }

    fun updateBrushOpacity(opacity: Float) {
        _uiState.update { it.copy(activeBrushOpacity = opacity.coerceIn(0.05f, 1f)) }
    }

    fun toggleBrushMaskMode() {
        _uiState.update { it.copy(brushPaintMaskMode = !it.brushPaintMaskMode) }
        showHud(if (_uiState.value.brushPaintMaskMode) "Mode: Kuas Mask" else "Mode: Kuas Warna")
    }

    fun updateBrushColor(color: Int) {
        _uiState.update { s ->
            s.copy(
                activeBrushColor = color,
                recentBrushColors = (listOf(color) + s.recentBrushColors.filterNot { it == color }).take(8)
            )
        }
    }

    fun undoRemoveStroke() {
        _uiState.update { s ->
            if (s.removeMaskPoints.isEmpty()) {
                removeStrokeHistory.clear()
                lastRemoveNorm = null
                s
            } else {
                val cutIdx = if (removeStrokeHistory.isNotEmpty()) {
                    removeStrokeHistory.removeAt(removeStrokeHistory.lastIndex).coerceIn(0, s.removeMaskPoints.size)
                } else {
                    (s.removeMaskPoints.size - 16).coerceAtLeast(0)
                }
                lastRemoveNorm = null
                s.copy(removeMaskPoints = s.removeMaskPoints.take(cutIdx))
            }
        }
    }

    fun selectLayer(id: String) {
        if (filterPreviewLayerId != null && filterPreviewLayerId != id) {
            cancelStudioFilterIfActive(showFeedback = false)
        }
        val state = _uiState.value
        val hadTransform = state.transformingTextLayerId != null && state.transformingTextLayerId != id
        if (hadTransform) textTransformInitialDoc = null
        val selectedTextState = state.document?.layers
            ?.firstOrNull { it.id == id && it.kind == LayerKind.TYPE_LAYER }
            ?.textState
        _uiState.update {
            it.copy(
                selectedLayerId = id,
                activeTextTransform = if (hadTransform) null else it.activeTextTransform,
                transformingTextLayerId = if (hadTransform) null else it.transformingTextLayerId,
                lastUsedFontOption = selectedTextState?.fontOption ?: it.lastUsedFontOption,
                lastUsedCustomFontId = if (selectedTextState != null) selectedTextState.customFontId else it.lastUsedCustomFontId,
                lastUsedCustomFontName = if (selectedTextState != null) selectedTextState.customFontName else it.lastUsedCustomFontName,
                lastUsedFontWeight = selectedTextState?.fontWeight ?: it.lastUsedFontWeight,
                lastUsedBold = selectedTextState?.bold ?: it.lastUsedBold,
                lastUsedItalic = selectedTextState?.italic ?: it.lastUsedItalic
            )
        }
        if (selectedTextState != null) {
            persistLastUsedFont(
                selectedTextState.fontOption,
                selectedTextState.customFontId,
                selectedTextState.customFontName,
                selectedTextState.fontWeight,
                selectedTextState.bold,
                selectedTextState.italic
            )
        }
    }

    fun toggleLayerVisibility(id: String) {
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) it.copy(visible = !it.visible) else it })
        }
    }

    fun updateLayerOpacity(id: String, opacity: Float, recordUndo: Boolean = false) {
        val clamped = opacity.coerceIn(0f, 1f)
        mutateDocument(recordUndo = recordUndo) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) it.copy(opacity = clamped) else it })
        }
        if (recordUndo) {
            recordActionIfActive("Layer Opacity", "Opct", ActionOp.SetLayerOpacity(clamped), "${(clamped * 100).toInt()}%")
        }
    }

    fun updateLayerBlendMode(id: String, mode: BlendMode) {
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) it.copy(blendMode = mode) else it })
        }
        val op = _uiState.value.document?.layers?.firstOrNull { it.id == id }?.opacity ?: 1f
        recordActionIfActive("Blend Mode", "Md  ", ActionOp.SetTopBlendMode(mode, op), mode.displayName)
        showHud("Blend · ${mode.displayName}")
    }

    fun toggleLayerClip(id: String) {
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) it.copy(clippedToBelow = !it.clippedToBelow) else it })
        }
    }

    fun toggleLayerAlphaLock(id: String) {
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) it.copy(alphaLock = !it.alphaLock) else it })
        }
        val locked = _uiState.value.document?.layers?.firstOrNull { it.id == id }?.alphaLock == true
        showHud(if (locked) "Alpha Lock aktif" else "Alpha Lock nonaktif")
    }

    fun updateLayerFill(id: String, fill: Float, recordUndo: Boolean = false) {
        mutateDocument(recordUndo = recordUndo) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) it.copy(fill = fill.coerceIn(0f, 1f)) else it })
        }
    }

    fun setCanvasBackdropMode(mode: com.example.engine.model.CanvasBackdropMode) {
        _uiState.update { it.copy(canvasBackdropMode = mode) }
        getApplication<Application>().getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(PREF_BACKDROP_MODE, mode.name)
            .apply()
    }

    fun selectSelectionLayer(selected: Boolean) {
        _uiState.update { it.copy(selectionLayerSelected = selected) }
    }

    fun flipSelectedLayerHorizontal() {
        flipSelectedLayer(horizontal = true)
    }

    fun flipSelectedLayerVertical() {
        flipSelectedLayer(horizontal = false)
    }

    private fun flipSelectedLayer(horizontal: Boolean) {
        val state = _uiState.value
        val doc = state.document ?: return
        val targetId = state.selectedLayerId ?: doc.layers.lastOrNull()?.id ?: return
        val target = doc.layers.firstOrNull { it.id == targetId } ?: return
        val src = target.bitmap?.takeIf { !it.isRecycled } ?: run {
            showHud("Pilih layer gambar untuk flip")
            return
        }
        val matrix = android.graphics.Matrix().apply {
            if (horizontal) preScale(-1f, 1f) else preScale(1f, -1f)
        }
        val flipped = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        mutateDocument(recordUndo = true, immediate = true) { d ->
            d.copy(layers = d.layers.map { if (it.id == targetId) it.copy(bitmap = flipped) else it })
        }
        recordActionIfActive(if (horizontal) "Flip Horizontal" else "Flip Vertical", if (horizontal) "FlpH" else "FlpV", ActionOp.FlipLayer(horizontal))
        showHud(if (horizontal) "Layer dibalik horizontal" else "Layer dibalik vertikal")
    }

    fun mergeSelectedLayerDown() {
        val state = _uiState.value
        val doc = state.document ?: return
        val idx = doc.layers.indexOfFirst { it.id == state.selectedLayerId }
        if (idx <= 0) {
            showHud("Tidak ada layer di bawah untuk digabung")
            return
        }
        val top = doc.layers[idx]
        val bottom = doc.layers[idx - 1]
        val topBmp = top.bitmap?.takeIf { !it.isRecycled }
        val bottomBmp = bottom.bitmap?.takeIf { !it.isRecycled }
        if (topBmp == null || bottomBmp == null) {
            showHud("Merge hanya untuk layer gambar")
            return
        }
        val merged = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(merged)
        c.drawBitmap(bottomBmp, null, android.graphics.Rect(0, 0, doc.width, doc.height), null)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = ((top.opacity * top.fill).coerceIn(0f, 1f) * 255f).toInt()
        }
        c.drawBitmap(topBmp, null, android.graphics.Rect(0, 0, doc.width, doc.height), p)

        val nextLayers = doc.layers.toMutableList()
        nextLayers[idx - 1] = bottom.copy(bitmap = merged)
        nextLayers.removeAt(idx)
        mutateDocument(recordUndo = true, immediate = true) { d ->
            d.copy(layers = nextLayers)
        }
        _uiState.update { it.copy(selectedLayerId = bottom.id) }
        recordActionIfActive("Merge Down", "Mrg2", ActionOp.MergeDown)
        showHud("Layer digabung ke bawah")
    }

    fun toggleLayerMask(id: String) {
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            doc.copy(layers = doc.layers.map { l ->
                if (l.id != id) l else {
                    val m = l.mask ?: LayerMask(
                        enabled = true,
                        bitmap = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888).apply {
                            eraseColor(Color.WHITE)
                        }
                    )
                    l.copy(mask = m.copy(enabled = !m.enabled))
                }
            })
        }
    }

    fun moveLayerOrder(id: String, delta: Int) {
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            val list = doc.layers.toMutableList()
            val idx = list.indexOfFirst { it.id == id }
            if (idx < 0) return@mutateDocument doc
            val target = (idx + delta).coerceIn(0, list.lastIndex)
            if (target == idx) return@mutateDocument doc
            val item = list.removeAt(idx)
            list.add(target, item)
            doc.copy(layers = list)
        }
    }

    fun deleteSelectedLayer() {
        val sel = _uiState.value.selectedLayerId ?: return
        val delName = _uiState.value.document?.layers?.firstOrNull { it.id == sel }?.name
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            if (doc.layers.size <= 1) {
                showHud("Keep at least 1 base layer")
                return@mutateDocument doc
            }
            val nextLayers = doc.layers.filterNot { it.id == sel }
            _uiState.update { it.copy(selectedLayerId = nextLayers.lastOrNull()?.id) }
            doc.copy(layers = nextLayers)
        }
        recordActionIfActive("Delete Layer", "Dlt ", ActionOp.DeleteLayer(delName), delName.orEmpty())
    }

    fun addAdjustmentLayer() {
        val newLayer = LayerNode(
            name = "Color & Tone",
            kind = LayerKind.ADJUSTMENT,
            adjustment = AdjustmentParams()
        )
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            doc.copy(layers = doc.layers + newLayer)
        }
        _uiState.update { it.copy(selectedLayerId = newLayer.id, activeTab = DrawerTab.ADJUST, drawerExpanded = true) }
        showHud("Added adjustment layer")
    }

    fun addBlankLayer() {
        val state = _uiState.value
        val doc = state.document ?: return
        val blankBmp = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
        val count = doc.layers.count { it.kind == LayerKind.RASTER } + 1
        val newLayer = LayerNode(
            name = "Layer $count",
            kind = LayerKind.RASTER,
            bitmap = blankBmp,
            blendMode = BlendMode.NORMAL,
            opacity = 1f
        )
        val selectedId = state.selectedLayerId
        mutateDocument(recordUndo = true, immediate = true) { d ->
            val idx = d.layers.indexOfFirst { it.id == selectedId }
            val next = d.layers.toMutableList()
            if (idx >= 0) next.add(idx + 1, newLayer) else next.add(newLayer)
            d.copy(layers = next)
        }
        _uiState.update { it.copy(selectedLayerId = newLayer.id, activeTab = DrawerTab.LAYERS, drawerExpanded = true) }
        recordActionIfActive("New Layer", "Mk  ", ActionOp.AddBlankLayer(newLayer.name), newLayer.name)
        showHud("Layer kosong ditambahkan di atas")
    }

    fun addSolidColorLayer() {
        val state = _uiState.value
        val newLayer = LayerNode(
            name = "Warna Solid",
            kind = LayerKind.SOLID_COLOR,
            solidColor = state.activeBrushColor,
            blendMode = BlendMode.NORMAL,
            opacity = state.activeBrushOpacity.coerceIn(0.05f, 1f)
        )
        mutateDocument(recordUndo = true, immediate = true) { d ->
            d.copy(layers = d.layers + newLayer)
        }
        _uiState.update { it.copy(selectedLayerId = newLayer.id, activeTab = DrawerTab.LAYERS, drawerExpanded = true) }
        showHud("Layer warna solid ditambahkan")
    }

    fun duplicateSelectedLayer() {
        val state = _uiState.value
        val doc = state.document ?: return
        val target = doc.layers.firstOrNull { it.id == state.selectedLayerId } ?: doc.layers.lastOrNull() ?: return
        val dupBmp = target.bitmap?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true)
        val dupMask = target.mask?.let { m ->
            m.copy(bitmap = m.bitmap?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true))
        }
        val copyLayer = target.copy(
            id = java.util.UUID.randomUUID().toString(),
            name = "${target.name} Copy",
            bitmap = dupBmp,
            mask = dupMask
        )
        mutateDocument(recordUndo = true, immediate = true) { d ->
            val idx = d.layers.indexOfFirst { it.id == target.id }
            val next = d.layers.toMutableList()
            if (idx >= 0) next.add(idx + 1, copyLayer) else next.add(copyLayer)
            d.copy(layers = next)
        }
        _uiState.update { it.copy(selectedLayerId = copyLayer.id) }
        recordActionIfActive("Duplicate Layer", "Dplc", ActionOp.DuplicateLayer("Copy"), copyLayer.name)
        showHud("Duplicated layer")
    }

    fun addGradientLayer(preset: GradientPreset) {
        val newLayer = LayerNode(
            name = "GRD · ${preset.name}",
            kind = LayerKind.GRADIENT_FILL,
            gradientColors = preset.colors,
            gradientAngleDeg = preset.angleDeg,
            blendMode = BlendMode.SOFT_LIGHT,
            opacity = 0.45f
        )
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            doc.copy(layers = doc.layers + newLayer)
        }
        _uiState.update { it.copy(selectedLayerId = newLayer.id) }
        showHud("Applied ${preset.name}")
    }

    fun addSimulatedFallbackLayer(kind: LayerKind) {
        val doc = _uiState.value.document ?: return
        val newLayer = LayerNode(
            name = if (kind == LayerKind.SMART_OBJECT) "SmartFilter_Stack.psb" else "Editorial_Type_Layer",
            kind = kind,
            opacity = 0.85f,
            fallbackNote = if (kind == LayerKind.SMART_OBJECT)
                "Proprietary Smart Object (SoLd) filter graph preserved read-only."
            else
                "Adobe Type Engine (TySh) glyph shaping flagged as honest fallback."
        )
        val notice = FallbackNotice(
            id = "fbk_${newLayer.id.take(6)}",
            sourceFormat = "PSD/${if (kind == LayerKind.SMART_OBJECT) "SoLd" else "TySh"}",
            featureTag = kind.shortLabel,
            title = newLayer.name,
            detail = newLayer.fallbackNote.orEmpty(),
            tier = CompatibilityTier.FALLBACK
        )
        mutateDocument(recordUndo = true, immediate = true) {
            it.copy(layers = it.layers + newLayer, fallbackNotices = it.fallbackNotices + notice)
        }
        _uiState.update { it.copy(selectedLayerId = newLayer.id, showFallbackWireframe = false) }
        showHud("Added placeholder layer")
    }

    fun selectCurveChannel(channel: CurveChannel) {
        _uiState.update { it.copy(activeCurveChannel = channel) }
    }

    fun updateActiveAdjustment(recordUndo: Boolean = false, transform: (AdjustmentParams) -> AdjustmentParams) {
        val state = _uiState.value
        val doc = state.document ?: return
        val targetId = doc.layers.firstOrNull { it.id == state.selectedLayerId && it.kind == LayerKind.ADJUSTMENT }?.id
            ?: doc.layers.indexOfLast { it.kind == LayerKind.ADJUSTMENT }.takeIf { it >= 0 }?.let { doc.layers[it].id }

        if (targetId != null) {
            mutateDocument(recordUndo = recordUndo) { d ->
                d.copy(layers = d.layers.map { l ->
                    if (l.id != targetId) l else l.copy(adjustment = transform(l.adjustment ?: AdjustmentParams()), visible = true)
                })
            }
        } else {
            val newLayer = LayerNode(
                name = "Grade & Curves",
                kind = LayerKind.ADJUSTMENT,
                adjustment = transform(AdjustmentParams())
            )
            mutateDocument(recordUndo = true, immediate = true) { d ->
                d.copy(layers = d.layers + newLayer)
            }
            _uiState.update { it.copy(selectedLayerId = newLayer.id) }
        }
    }

    fun updateCurvePoints(points: List<CurvePoint>, recordUndo: Boolean = false) {
        val channel = _uiState.value.activeCurveChannel
        updateActiveAdjustment(recordUndo = recordUndo) { it.withCurve(channel, points) }
    }

    fun resetActiveCurve() {
        val channel = _uiState.value.activeCurveChannel
        updateActiveAdjustment(recordUndo = true) { it.withCurve(channel, AdjustmentParams.defaultCurve()) }
        showHud("Reset ${channel.label} curve")
    }

    private fun resolveStyleTargetLayerId(doc: KromaDocument): String? {
        val sel = doc.layers.firstOrNull { it.id == _uiState.value.selectedLayerId }
        if (sel != null && sel.kind != LayerKind.GROUP && sel.kind != LayerKind.ADJUSTMENT) return sel.id
        return doc.layers.lastOrNull {
            it.kind == LayerKind.TYPE_LAYER || it.kind == LayerKind.RASTER || it.kind == LayerKind.SMART_OBJECT
        }?.id
    }

    fun updateSelectedStyle(recordUndo: Boolean = false, transform: (LayerStyleSpec) -> LayerStyleSpec) {
        val doc = _uiState.value.document ?: return
        val targetId = resolveStyleTargetLayerId(doc) ?: return
        mutateDocument(recordUndo = recordUndo) { d ->
            d.copy(layers = d.layers.map { l ->
                if (l.id != targetId) l else {
                    val nextStyle = transform(l.style)
                    val active = nextStyle.hasAnyActive()
                    l.copy(
                        style = nextStyle,
                        effectsVisible = if (active) true else l.effectsVisible,
                        appliedStyleId = if (active) l.appliedStyleId else null,
                        appliedStyleName = when {
                            !active -> null
                            l.appliedStyleName != null -> l.appliedStyleName
                            else -> "Kustom FX"
                        },
                        stylesExpanded = if (active) true else l.stylesExpanded
                    )
                }
            })
        }
    }

    fun applyImportedStyle(preset: ImportedLayerStyle) {
        val doc = _uiState.value.document
        if (doc != null) {
            val targetId = resolveStyleTargetLayerId(doc)
            if (targetId != null) {
                mutateDocument(recordUndo = true) { d ->
                    d.copy(layers = d.layers.map { l ->
                        if (l.id == targetId) {
                            l.copy(
                                style = preset.spec,
                                appliedStyleId = preset.id,
                                appliedStyleName = preset.name,
                                stylesExpanded = true,
                                effectsVisible = true
                            )
                        } else l
                    })
                }
            }
        }
        val now = System.currentTimeMillis()
        _uiState.update { s ->
            val updated = s.importedStyles.map { if (it.id == preset.id) it.copy(lastUsedAtMs = now) else it }
            persistStylesAsync(updated)
            s.copy(importedStyles = updated)
        }
        recordActionIfActive(
            name = "Apply Style: ${preset.name}",
            eventId = "setd",
            op = ActionOp.ApplyLayerStyle(preset.name, preset.spec),
            paramsSummary = preset.spec.summaryLabels().joinToString(" · ").ifBlank { preset.name }
        )
        showHud("Gaya diterapkan: ${preset.name}")
    }

    fun toggleLayerStylesExpanded(layerId: String) {
        val doc = _uiState.value.document ?: return
        val next = doc.copy(layers = doc.layers.map { l ->
            if (l.id == layerId) l.copy(stylesExpanded = !l.stylesExpanded) else l
        })
        syncDocInState(next, markDirty = false)
    }

    fun toggleLayerEffectsVisible(layerId: String) {
        mutateDocument(recordUndo = true) { d ->
            d.copy(layers = d.layers.map { l ->
                if (l.id == layerId) l.copy(effectsVisible = !l.effectsVisible) else l
            })
        }
    }

    fun toggleLayerEffect(layerId: String, effectKey: String) {
        mutateDocument(recordUndo = true) { d ->
            d.copy(layers = d.layers.map { l ->
                if (l.id != layerId) l else {
                    val s = l.style
                    val nextStyle = when (effectKey) {
                        "sofi" -> s.copy(colorOverlayEnabled = !s.colorOverlayEnabled)
                        "grfl" -> s.copy(gradientOverlayEnabled = !s.gradientOverlayEnabled)
                        "pat" -> s.copy(patternOverlayEnabled = !s.patternOverlayEnabled)
                        "frfx" -> s.copy(strokeEnabled = !s.strokeEnabled)
                        "drsh" -> s.copy(dropShadowEnabled = !s.dropShadowEnabled)
                        "irsh" -> s.copy(innerShadowEnabled = !s.innerShadowEnabled)
                        "orgl" -> s.copy(outerGlowEnabled = !s.outerGlowEnabled)
                        "irgl" -> s.copy(innerGlowEnabled = !s.innerGlowEnabled)
                        "ebbl" -> s.copy(bevelEmbossDeclared = !s.bevelEmbossDeclared)
                        "satin" -> s.copy(satinEnabled = !s.satinEnabled)
                        "blend" -> s.copy(blendIfThisBlack = 0f, blendIfThisWhite = 1f, blendIfUnderBlack = 0f, blendIfUnderWhite = 1f)
                        else -> s
                    }
                    val active = nextStyle.hasAnyActive()
                    l.copy(
                        style = nextStyle,
                        appliedStyleId = if (active) l.appliedStyleId else null,
                        appliedStyleName = if (active) l.appliedStyleName else null
                    )
                }
            })
        }
    }

    fun clearLayerStyle(layerId: String) {
        mutateDocument(recordUndo = true) { d ->
            d.copy(layers = d.layers.map { l ->
                if (l.id == layerId) {
                    l.copy(
                        style = LayerStyleSpec(),
                        appliedStyleId = null,
                        appliedStyleName = null,
                        effectsVisible = true
                    )
                } else l
            })
        }
        showHud("Style layer dihapus")
    }

    fun openStylesForLayer(layerId: String) {
        _uiState.update {
            it.copy(
                selectedLayerId = layerId,
                selectionLayerSelected = false,
                activeTab = DrawerTab.STYLES,
                activeInspector = ActiveInspector.STYLE,
                drawerExpanded = true
            )
        }
    }

    fun selectActionSet(id: String) {
        _uiState.update { it.copy(activeActionSetId = id, selectedActionStepId = null) }
    }

    fun toggleActionStepEnabled(setId: String, stepId: String) {
        _uiState.update { s ->
            val nextSets = s.actionSets.map { set ->
                if (set.id != setId) set else set.copy(steps = set.steps.map { st ->
                    if (st.id == stepId) st.copy(enabled = !st.enabled) else st
                })
            }
            persistActionsAsync(nextSets)
            s.copy(actionSets = nextSets)
        }
    }

    fun runActionSet(setId: String, fromStepId: String? = null) {
        val state = _uiState.value
        val doc = state.document ?: return
        val set = state.actionSets.firstOrNull { it.id == setId } ?: return
        pushHistory(doc, "Run Action: ${set.name}")
        val result = ActionRunner.executeSet(
            doc = doc,
            set = set,
            fromStepId = fromStepId,
            activeLayerId = state.selectedLayerId,
            initialSelection = state.selectionState
        )
        syncDocInState(result.document, markDirty = true) { s ->
            val nextSets = s.actionSets.map { if (it.id == setId) result.updatedSet else it }
            s.copy(
                actionSets = nextSets,
                actionPlaybackReport = result.report,
                activePlaybackStepLabel = null,
                selectionState = if (result.selectionChanged) result.updatedSelection else s.selectionState
            )
        }
        scheduleRender(result.document, immediate = true)
        val rep = result.report
        showHud(
            when {
                rep.hasFailure -> "Error di '${rep.failedStepName}': ${rep.failureReason}"
                rep.skippedSteps.isNotEmpty() -> "Selesai · ${rep.executedSteps.size} sukses, ${rep.skippedSteps.size} dilewati"
                else -> "Action selesai (${rep.executedSteps.size} langkah · ${rep.totalDurationMs} ms)"
            }
        )
    }

    fun runSingleActionStep(setId: String, stepId: String) {
        val state = _uiState.value
        val doc = state.document ?: return
        val set = state.actionSets.firstOrNull { it.id == setId } ?: return
        pushHistory(doc, "Run Step")
        val result = ActionRunner.executeSingleStep(
            doc = doc,
            set = set,
            stepId = stepId,
            activeLayerId = state.selectedLayerId,
            initialSelection = state.selectionState
        )
        syncDocInState(result.document, markDirty = true) { s ->
            val nextSets = s.actionSets.map { if (it.id == setId) result.updatedSet else it }
            s.copy(
                actionSets = nextSets,
                actionPlaybackReport = result.report,
                selectionState = if (result.selectionChanged) result.updatedSelection else s.selectionState
            )
        }
        scheduleRender(result.document, immediate = true)
        if (result.report.hasFailure) {
            showHud("Error: ${result.report.failureReason}")
        }
    }

    fun selectBrush(id: String) {
        _uiState.update { s ->
            val chosen = s.brushes.firstOrNull { it.id == id }
            if (chosen == null) s.copy(activeBrushId = id)
            else s.copy(
                activeBrushId = chosen.id,
                activeBrushSizePx = chosen.diameterPx.coerceIn(1f, 80f),
                activeBrushOpacity = chosen.opacity.coerceIn(0.05f, 1f),
                brushHardness = chosen.hardness.coerceIn(0.05f, 1f),
                brushSpacing = chosen.spacing.coerceIn(0.02f, 1f),
                brushScatter = chosen.scatter.coerceIn(0f, 1f)
            )
        }
        _uiState.value.brushes.firstOrNull { it.id == id }?.let { showHud("Kuas: ${it.name}") }
    }

    private fun persistBrushesAsync(brushes: List<BrushTipPreset>) {
        viewModelScope.launch(Dispatchers.IO) { ActionStyleLibraryRepository.saveBrushes(getApplication(), brushes) }
    }

    fun updateBrushSearchQuery(q: String) {
        _uiState.update { it.copy(brushSearchQuery = q) }
    }

    fun updateBrushScatter(v: Float) {
        val clamped = v.coerceIn(0f, 1f)
        _uiState.update { s ->
            val updated = s.brushes.map { if (it.id == s.activeBrushId) it.copy(scatter = clamped) else it }
            persistBrushesAsync(updated)
            s.copy(brushScatter = clamped, brushes = updated)
        }
    }

    fun createCustomBrush(name: String) {
        val state = _uiState.value
        val activePreset = state.brushes.firstOrNull { it.id == state.activeBrushId }
        val clean = name.trim().ifBlank { "Kuas Kustom ${state.brushes.count { !it.isBuiltIn } + 1}" }
        val preset = BrushTipPreset(
            id = "brush_u_${java.util.UUID.randomUUID().toString().take(8)}",
            name = clean,
            diameterPx = state.activeBrushSizePx.coerceIn(1f, 200f),
            hardness = state.brushHardness.coerceIn(0.05f, 1f),
            spacing = state.brushSpacing.coerceIn(0.02f, 1f),
            opacity = state.activeBrushOpacity.coerceIn(0.05f, 1f),
            scatter = state.brushScatter.coerceIn(0f, 1f),
            tier = if (state.brushScatter > 0.05f) CompatibilityTier.EMULATED else CompatibilityTier.NATIVE_GPU,
            source = "Kustom",
            category = "Kustom",
            styleKind = activePreset?.styleKind ?: com.example.engine.model.BrushStyleKind.TAPER_PEN,
            aspectRatio = activePreset?.aspectRatio ?: 1f,
            nibAngleDeg = activePreset?.nibAngleDeg ?: 38f,
            taperAmount = activePreset?.taperAmount ?: 0.5f,
            grainStrength = activePreset?.grainStrength ?: 0f,
            bleedAmount = activePreset?.bleedAmount ?: 0f,
            isBuiltIn = false
        )
        _uiState.update { s ->
            val next = listOf(preset) + s.brushes
            persistBrushesAsync(next)
            s.copy(brushes = next, activeBrushId = preset.id)
        }
        showHud("Kuas '$clean' disimpan")
    }

    fun duplicateBrush(id: String) {
        val src = _uiState.value.brushes.firstOrNull { it.id == id } ?: return
        val copy = src.copy(
            id = "brush_c_${java.util.UUID.randomUUID().toString().take(8)}",
            name = "${src.name} (Kustom)",
            source = "Kustom",
            category = "Kustom",
            isBuiltIn = false
        )
        _uiState.update { s ->
            val next = listOf(copy) + s.brushes
            persistBrushesAsync(next)
            s.copy(brushes = next, activeBrushId = copy.id)
        }
        showHud("Kuas diduplikasi: ${copy.name}")
    }

    fun renameBrush(id: String, newName: String) {
        val clean = newName.trim().ifBlank { return }
        _uiState.update { s ->
            val next = s.brushes.map { if (it.id == id) it.copy(name = clean) else it }
            persistBrushesAsync(next)
            s.copy(brushes = next)
        }
        showHud("Nama kuas diubah: $clean")
    }

    fun deleteBrush(id: String) {
        val cur = _uiState.value.brushes
        if (cur.size <= 1) {
            showHud("Minimal 1 kuas harus tersisa")
            return
        }
        _uiState.update { s ->
            val next = s.brushes.filterNot { it.id == id }
            persistBrushesAsync(next)
            val nextActive = if (s.activeBrushId == id) next.first().id else s.activeBrushId
            s.copy(brushes = next, activeBrushId = nextActive)
        }
        showHud("Kuas dihapus")
    }

    fun importBrushesUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val name = queryDisplayName(context, uri) ?: "brushes.abr"
            val ext = name.substringAfterLast('.', "").lowercase()
            val bytes = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            }
            if (bytes == null || bytes.isEmpty()) {
                showHud("Gagal membaca $name")
                return@launch
            }
            val result = if (ext == "json") {
                ActionStyleLibraryRepository.deserializeBrushesJson(String(bytes, Charsets.UTF_8))
            } else {
                AbrParser.parse(name, bytes)
            }
            result.onSuccess { tips ->
                _uiState.update { s ->
                    val next = tips + s.brushes
                    persistBrushesAsync(next)
                    val first = tips.first()
                    s.copy(
                        brushes = next,
                        activeBrushId = first.id,
                        activeBrushSizePx = first.diameterPx.coerceIn(1f, 80f),
                        activeBrushOpacity = first.opacity.coerceIn(0.05f, 1f),
                        brushHardness = first.hardness.coerceIn(0.05f, 1f),
                        brushSpacing = first.spacing.coerceIn(0.02f, 1f),
                        brushScatter = first.scatter.coerceIn(0f, 1f)
                    )
                }
                showHud("Impor berhasil · ${tips.size} kuas dari $name")
            }.onFailure { err ->
                showHud("Gagal impor kuas: ${err.message}")
            }
        }
    }

    fun exportBrushesAbrToUri(context: Context, uri: Uri, singleBrushId: String? = null) {
        viewModelScope.launch {
            val targets = if (singleBrushId != null) {
                _uiState.value.brushes.filter { it.id == singleBrushId }
            } else {
                _uiState.value.brushes
            }
            if (targets.isEmpty()) {
                showHud("Tidak ada kuas untuk diekspor")
                return@launch
            }
            val report = AbrWriter.exportAbr(targets)
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(report.bytes)
                        it.flush()
                        true
                    } ?: false
                }.getOrDefault(false)
            }
            showHud(
                when {
                    !ok -> "Gagal mengekspor .abr"
                    report.skippedItems.isNotEmpty() -> "Ekspor .abr · ${report.exportedCount} kuas (${report.skippedItems.size} catatan)"
                    else -> "Ekspor .abr · ${report.exportedCount} kuas tersimpan"
                }
            )
        }
    }

    fun exportBrushesJsonToUri(context: Context, uri: Uri, singleBrushId: String? = null) {
        viewModelScope.launch {
            val targets = if (singleBrushId != null) {
                _uiState.value.brushes.filter { it.id == singleBrushId }
            } else {
                _uiState.value.brushes
            }
            if (targets.isEmpty()) {
                showHud("Tidak ada kuas untuk diekspor")
                return@launch
            }
            val raw = ActionStyleLibraryRepository.serializeBrushesJson(targets)
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(raw.toByteArray(Charsets.UTF_8))
                        it.flush()
                        true
                    } ?: false
                }.getOrDefault(false)
            }
            showHud(if (ok) "Ekspor .json · ${targets.size} kuas lengkap" else "Gagal mengekspor .json")
        }
    }

    fun toggleMaskPaintMode() {
        _uiState.update { it.copy(maskPaintReveal = !it.maskPaintReveal) }
        showHud(if (_uiState.value.maskPaintReveal) "Mask: Reveal (White)" else "Mask: Hide (Black)")
    }

    /** Starts a real smooth brush/eraser/smudge stroke (or mask stroke when Mask mode is enabled). */
    fun beginBrushStroke(normX: Float, normY: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        val sx = normX.coerceIn(0f, 1f)
        val sy = normY.coerceIn(0f, 1f)
        strokeAnchorNorm = sx to sy
        lastStrokeNorm = sx to sy
        strokeUndoRecorded = false
        brushStabilizerEngine.reset(sx, sy)
        if (state.brushPaintMaskMode || state.selectionLayerSelected) {
            pushHistory(doc)
            strokeUndoRecorded = true
            paintMaskSegment(sx, sy, sx, sy)
            return
        }
        // Snapshot undo once per stroke before modifying pixels
        val targetDoc = ensurePaintableLayer(doc, state.selectedLayerId)
        pushHistory(doc)
        strokeUndoRecorded = true
        if (state.activeTool == CanvasTool.SMUDGE) {
            val layer = targetDoc.layers.firstOrNull { it.id == _uiState.value.selectedLayerId }
                ?: targetDoc.layers.lastOrNull { it.kind == LayerKind.RASTER }
            val bmp = layer?.bitmap?.takeIf { !it.isRecycled }
            smudgeSampleColor = if (bmp != null) {
                val px = (sx * (bmp.width - 1)).toInt()
                val py = (sy * (bmp.height - 1)).toInt()
                bmp.getPixel(px, py)
            } else Color.TRANSPARENT
        }
        paintLayerSegment(targetDoc, sx, sy, sx, sy, isFirstDab = true)
    }

    /** Continues the active stroke smoothly from the previous normalized point. */
    fun continueBrushStroke(normX: Float, normY: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        val prev = lastStrokeNorm ?: (normX to normY)
        val anchor = strokeAnchorNorm ?: prev
        val rawX = normX.coerceIn(0f, 1f)
        val rawY = normY.coerceIn(0f, 1f)
        val stab = state.brushStabilizer
        val (inX, inY) = if (!state.drawingRuler.isPerspective &&
            state.drawingRuler.type == DrawingRulerType.OFF &&
            (stab.isSmoothingActive || stab.forceFadeEnabled)
        ) {
            brushStabilizerEngine.advance(rawX, rawY, stab) ?: return
        } else {
            rawX to rawY
        }
        val (cx, cy) = RulerGeometry.snapStrokePoint(
            ruler = state.drawingRuler,
            startNormX = anchor.first,
            startNormY = anchor.second,
            curNormX = inX,
            curNormY = inY,
            docW = doc.width,
            docH = doc.height
        )
        lastStrokeNorm = cx to cy

        if (state.brushPaintMaskMode || state.selectionLayerSelected) {
            paintMaskSegment(prev.first, prev.second, cx, cy)
            return
        }
        paintLayerSegment(doc, prev.first, prev.second, cx, cy, isFirstDab = false)
    }

    /** Finalizes the active stroke and triggers a crisp immediate composite refresh. */
    fun endBrushStroke() {
        lastStrokeNorm = null
        strokeAnchorNorm = null
        strokeUndoRecorded = false
        smudgeSampleColor = Color.TRANSPARENT
        brushStabilizerEngine.clear()
        _uiState.value.document?.let { scheduleRender(it, immediate = true) }
    }

    /**
     * Rolls back the initial accidental dab when a user holds the Brush tool still
     * to trigger the long-press Pipet (Eyedropper), leaving zero dot and clean history.
     */
    fun cancelBrushStrokeForLoupe() {
        val doc = _uiState.value.document
        val shouldRollback = strokeUndoRecorded && doc != null
        lastStrokeNorm = null
        strokeAnchorNorm = null
        strokeUndoRecorded = false
        smudgeSampleColor = Color.TRANSPARENT
        brushStabilizerEngine.clear()
        if (shouldRollback && doc != null) {
            val stack = undoStackFor(doc.id)
            if (stack.isNotEmpty()) {
                val prev = stack.removeLast()
                val labels = historyLabelsFor(doc.id)
                if (labels.size > 1) labels.removeAt(labels.lastIndex)
                syncDocInState(prev, markDirty = stack.isNotEmpty())
                scheduleRender(prev, immediate = true)
            }
        }
    }

    private fun ensurePaintableLayer(doc: KromaDocument, selectedId: String?): KromaDocument {
        val existing = doc.layers.firstOrNull { it.id == selectedId && it.kind == LayerKind.RASTER && !it.locked }
        if (existing != null) return doc
        val anyRaster = doc.layers.lastOrNull { it.kind == LayerKind.RASTER && !it.locked }
        if (anyRaster != null) {
            _uiState.update { it.copy(selectedLayerId = anyRaster.id) }
            return doc
        }
        val blankBmp = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
        val newLayer = LayerNode(
            name = "Layer Kuas",
            kind = LayerKind.RASTER,
            bitmap = blankBmp,
            blendMode = BlendMode.NORMAL,
            opacity = 1f
        )
        val nextDoc = doc.copy(layers = doc.layers + newLayer)
        syncDocInState(nextDoc, markDirty = true) { it.copy(selectedLayerId = newLayer.id) }
        return nextDoc
    }

    private fun paintLayerSegment(
        doc: KromaDocument,
        x0Norm: Float,
        y0Norm: Float,
        x1Norm: Float,
        y1Norm: Float,
        isFirstDab: Boolean
    ) {
        val state = _uiState.value
        val targetIdx = doc.layers.indexOfFirst { it.id == state.selectedLayerId && it.kind == LayerKind.RASTER }
            .takeIf { it >= 0 }
            ?: doc.layers.indexOfLast { it.kind == LayerKind.RASTER }
        if (targetIdx < 0) return
        val layer = doc.layers[targetIdx]
        val existing = layer.bitmap
        val workBmp = if (existing != null && existing.isMutable && !existing.isRecycled && existing.config == Bitmap.Config.ARGB_8888) {
            if (isFirstDab) existing.copy(Bitmap.Config.ARGB_8888, true) else existing
        } else {
            val fresh = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
            if (existing != null && !existing.isRecycled) {
                Canvas(fresh).drawBitmap(existing, null, android.graphics.Rect(0, 0, doc.width, doc.height), null)
            }
            fresh
        }

        val brushPreset = state.brushes.firstOrNull { it.id == state.activeBrushId }
            ?: BrushTipPreset("fallback", "Dip Pen", 6f, 0.94f, 0.03f, 1f)
        val hardness = state.brushHardness.coerceIn(0.05f, 1f)
        val scatter = state.brushScatter.coerceIn(0f, 1f)
        val fadeFactor = if (state.brushStabilizer.forceFadeEnabled) {
            BrushStabilizer.startFadeFactor(brushStabilizerEngine.currentTraveledNorm, state.brushStabilizer)
        } else 1f
        val strokeWidth = (state.activeBrushSizePx * (workBmp.width / 320f) * fadeFactor).coerceIn(1.2f, 260f)
        val opacity = (state.activeBrushOpacity * (0.35f + 0.65f * fadeFactor)).coerceIn(0.04f, 1f)
        val x0 = x0Norm * workBmp.width
        val y0 = y0Norm * workBmp.height
        val x1 = x1Norm * workBmp.width
        val y1 = y1Norm * workBmp.height

        val canvas = Canvas(workBmp)
        val segments = RulerGeometry.expandSymmetrySegments(
            ruler = state.drawingRuler,
            x0 = x0,
            y0 = y0,
            x1 = x1,
            y1 = y1,
            bmpW = workBmp.width.toFloat(),
            bmpH = workBmp.height.toFloat()
        )

        if (state.activeTool == CanvasTool.SMUDGE) {
            val c = if (Color.alpha(smudgeSampleColor) > 8) smudgeSampleColor else state.activeBrushColor
            val alphaInt = (opacity * 255f * 0.42f).toInt().coerceIn(10, 140)
            val smudgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                this.strokeWidth = strokeWidth
                style = if (isFirstDab && x0 == x1 && y0 == y1) Paint.Style.FILL else Paint.Style.STROKE
                color = Color.argb(alphaInt, Color.red(c), Color.green(c), Color.blue(c))
                maskFilter = android.graphics.BlurMaskFilter((strokeWidth * 0.45f).coerceAtLeast(2f), android.graphics.BlurMaskFilter.Blur.NORMAL)
                if (layer.alphaLock) {
                    xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP)
                }
            }
            segments.forEach { seg ->
                if (smudgePaint.style == Paint.Style.FILL) {
                    canvas.drawCircle(seg[2], seg[3], strokeWidth * 0.5f, smudgePaint)
                } else {
                    canvas.drawLine(seg[0], seg[1], seg[2], seg[3], smudgePaint)
                }
            }
        } else {
            val isEraser = state.activeTool == CanvasTool.ERASER
            segments.forEachIndexed { idx, seg ->
                BrushEngine.drawSegment(
                    canvas = canvas,
                    preset = brushPreset,
                    colorArgb = state.activeBrushColor,
                    opacity = opacity,
                    hardness = hardness,
                    spacing = state.brushSpacing,
                    scatter = scatter,
                    strokeWidth = strokeWidth,
                    x0 = seg[0],
                    y0 = seg[1],
                    x1 = seg[2],
                    y1 = seg[3],
                    widthFactor = 1f,
                    isEraser = isEraser,
                    alphaLock = layer.alphaLock,
                    seedOffset = idx * 31.7 + (x1 + y1) * 0.03
                )
            }
        }

        val updatedLayers = doc.layers.toMutableList()
        updatedLayers[targetIdx] = layer.copy(bitmap = workBmp)
        val updatedDoc = doc.copy(layers = updatedLayers)
        syncDocInState(updatedDoc, markDirty = true)
        scheduleRenderLive(updatedDoc)
    }

    /** Paints a soft interpolated stroke onto the selected layer's mask bitmap. */
    fun paintMaskStroke(normX: Float, normY: Float) {
        paintMaskSegment(normX, normY, normX, normY)
    }

    private fun paintMaskSegment(x0Norm: Float, y0Norm: Float, x1Norm: Float, y1Norm: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        val targetId = state.selectedLayerId ?: doc.layers.lastOrNull()?.id ?: return
        val brush = state.brushes.firstOrNull { it.id == state.activeBrushId } ?: state.brushes.first()
        val reveal = state.maskPaintReveal

        val layerIdx = doc.layers.indexOfFirst { it.id == targetId }
        if (layerIdx < 0) return
        val layer = doc.layers[layerIdx]
        val existingMask = layer.mask?.bitmap
        val maskBmp = if (existingMask != null && existingMask.isMutable && !existingMask.isRecycled) {
            existingMask
        } else {
            val fresh = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(fresh)
            if (existingMask != null && !existingMask.isRecycled) {
                c.drawBitmap(existingMask, 0f, 0f, null)
            } else {
                c.drawColor(Color.WHITE)
            }
            fresh
        }

        val strokeW = (state.activeBrushSizePx * (maskBmp.width / 320f)).coerceIn(4f, 220f)
        val shade = if (reveal) 255 else 0
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((state.activeBrushOpacity * 160f).toInt().coerceIn(20, 220), shade, shade, shade)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = strokeW
            maskFilter = if (brush.hardness < 0.85f) {
                android.graphics.BlurMaskFilter((strokeW * 0.3f * (1f - brush.hardness * 0.7f)).coerceAtLeast(2f), android.graphics.BlurMaskFilter.Blur.NORMAL)
            } else null
        }
        val c = Canvas(maskBmp)
        c.drawLine(x0Norm * maskBmp.width, y0Norm * maskBmp.height, x1Norm * maskBmp.width, y1Norm * maskBmp.height, paint)

        val updatedLayers = doc.layers.toMutableList()
        updatedLayers[layerIdx] = layer.copy(mask = (layer.mask ?: LayerMask(enabled = true)).copy(enabled = true, bitmap = maskBmp))
        val updatedDoc = doc.copy(layers = updatedLayers)
        syncDocInState(updatedDoc, markDirty = true)
        scheduleRender(updatedDoc, immediate = false)
    }

    /**
     * Single-tap Text Tool:
     * - Tapping an existing text box selects it for move/rotate/resize without entering text editing.
     * - Otherwise starts a brand-new TextBoxState with its own unique ID so every new text input creates
     *   strictly ONE dedicated TYPE_LAYER named after the text. Committing inserts it above the selected layer.
     */
    fun openTextEditorAt(normX: Float, normY: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        if (state.activeTextEditor != null || isCommittingText) return

        val docW = doc.width.toFloat().coerceAtLeast(1f)
        val docH = doc.height.toFloat().coerceAtLeast(1f)
        val tapX = normX * docW
        val tapY = normY * docH

        val hitExisting = doc.layers.lastOrNull { layer ->
            if (!layer.visible || layer.locked || layer.kind != LayerKind.TYPE_LAYER) return@lastOrNull false
            val ts = layer.textState ?: return@lastOrNull false
            val measured = TextRenderer.measure(ts, docW, fallbackPlaceholder = "Teks")
            val m = ts.buildTransformMatrix(0f, 0f, docW, docH)
            m.containsScreenPoint(
                screenX = tapX,
                screenY = tapY,
                unscaledHalfW = measured.widthPx * 0.5f,
                unscaledHalfH = measured.heightPx * 0.5f,
                extraPadPx = docW * 0.025f
            )
        }

        if (hitExisting != null) {
            selectLayer(hitExisting.id)
        } else {
            textEditInitialDoc = null
            val validCustom = state.lastUsedCustomFontId?.let { cid ->
                state.customFonts.firstOrNull { it.id == cid }
            }
            val tm = state.textManagement
            val base = TextBoxState(
                id = UUID.randomUUID().toString(),
                editingLayerId = null,
                text = "",
                centerNormX = TextScriptEngine.safeNormCenter(normX),
                centerNormY = TextScriptEngine.safeNormCenter(normY),
                align = tm.settings.defaultAlign,
                textColor = state.activeBrushColor,
                fontOption = state.lastUsedFontOption,
                customFontId = validCustom?.id,
                customFontName = validCustom?.name,
                fontWeight = state.lastUsedFontWeight,
                bold = state.lastUsedBold,
                italic = state.lastUsedItalic,
                activeTab = TextPanelTab.TEXT
            )

            // Smart Text Insertion when Auto Text Insertion is enabled and an unprocessed queue line exists
            val smartLine = if (tm.settings.autoTextInsertion) pickActiveQueueLineForInsertion(tm) else null
            val initial = if (smartLine != null) {
                buildSmartTextStateForLine(base, smartLine, tm, docW)
            } else {
                base
            }

            _uiState.update {
                it.copy(
                    activeTextEditor = initial,
                    textManagement = if (smartLine != null && smartLine.index != it.textManagement.activeLineIndex) {
                        it.textManagement.copy(
                            activeLineIndex = smartLine.index,
                            activePageNumber = smartLine.pageNumber
                        )
                    } else it.textManagement,
                    drawerExpanded = false,
                    toolPopoverOpen = false,
                    colorPickerOpen = false,
                    activeInspector = ActiveInspector.NONE
                )
            }
            if (smartLine != null) {
                val pfx = smartLine.matchedPrefixText?.let { "$it → " } ?: ""
                showHud("Teks antrean dimasukkan · $pfx${smartLine.cleanText.take(20)}")
            }
        }
    }

    /** Opens an existing text layer for non-destructive editing while hiding it in the compositor preview. */
    fun editTextLayer(layerId: String) {
        val state = _uiState.value
        val doc = state.document ?: return
        val layer = doc.layers.firstOrNull { it.id == layerId && it.kind == LayerKind.TYPE_LAYER } ?: return
        val ts = layer.textState ?: return
        textEditInitialDoc = doc
        val editor = ts.copy(
            editingLayerId = layer.id,
            activeTab = TextPanelTab.TEXT
        )
        _uiState.update {
            it.copy(
                selectedLayerId = layer.id,
                activeTool = CanvasTool.TEXT,
                activeTextEditor = editor,
                activeTextTransform = null,
                transformingTextLayerId = null,
                lastUsedFontOption = ts.fontOption,
                lastUsedCustomFontId = ts.customFontId,
                lastUsedCustomFontName = ts.customFontName,
                lastUsedFontWeight = ts.fontWeight,
                lastUsedBold = ts.bold,
                lastUsedItalic = ts.italic,
                drawerExpanded = false,
                toolPopoverOpen = false,
                colorPickerOpen = false,
                activeInspector = ActiveInspector.NONE
            )
        }
        persistLastUsedFont(ts.fontOption, ts.customFontId, ts.customFontName, ts.fontWeight, ts.bold, ts.italic)
        // Hide the committed text layer from renderedPreview immediately so only TextCanvasOverlay renders it
        scheduleRender(doc, immediate = true, excludedOverride = setOf(layer.id))
    }

    /** Starts a fresh text layer above a selected text layer, reusing its typography and placement. */
    fun createTextLayerAbove(layerId: String) {
        val state = _uiState.value
        if (state.activeTextEditor != null || isCommittingText) return
        val doc = state.document ?: return
        val layer = doc.layers.firstOrNull {
            it.id == layerId && it.kind == LayerKind.TYPE_LAYER && !it.locked
        } ?: return
        val template = layer.textState ?: return
        textEditInitialDoc = null
        val editor = template.copy(
            id = UUID.randomUUID().toString(),
            editingLayerId = null,
            text = "",
            visible = true,
            activeTab = TextPanelTab.TEXT,
            styledSpans = emptyList(),
            sourceQueueLineIndex = null,
            detectedPrefixLabel = null
        )
        _uiState.update {
            it.copy(
                selectedLayerId = layer.id,
                activeTool = CanvasTool.TEXT,
                activeTextEditor = editor,
                activeTextTransform = null,
                transformingTextLayerId = null,
                drawerExpanded = false,
                toolPopoverOpen = false,
                colorPickerOpen = false,
                activeInspector = ActiveInspector.NONE
            )
        }
    }

    fun updateTextEditor(transform: (TextBoxState) -> TextBoxState) {
        var fontChangedTo: TextBoxState? = null
        _uiState.update { s ->
            val cur = s.activeTextEditor ?: return@update s
            val updated = transform(cur).copy(
                id = cur.id,
                editingLayerId = cur.editingLayerId
            )
            val fontChanged = updated.fontOption != cur.fontOption ||
                updated.customFontId != cur.customFontId ||
                updated.customFontName != cur.customFontName ||
                updated.fontWeight != cur.fontWeight ||
                updated.bold != cur.bold ||
                updated.italic != cur.italic
            if (fontChanged) fontChangedTo = updated
            // Preserve consistent object ID and editingLayerId across all style/font/transform updates
            s.copy(
                activeTextEditor = updated,
                lastUsedFontOption = if (fontChanged) updated.fontOption else s.lastUsedFontOption,
                lastUsedCustomFontId = if (fontChanged) updated.customFontId else s.lastUsedCustomFontId,
                lastUsedCustomFontName = if (fontChanged) updated.customFontName else s.lastUsedCustomFontName,
                lastUsedFontWeight = if (fontChanged) updated.fontWeight else s.lastUsedFontWeight,
                lastUsedBold = if (fontChanged) updated.bold else s.lastUsedBold,
                lastUsedItalic = if (fontChanged) updated.italic else s.lastUsedItalic
            )
        }
        fontChangedTo?.let {
            persistLastUsedFont(it.fontOption, it.customFontId, it.customFontName, it.fontWeight, it.bold, it.italic)
        }
    }

    fun cancelTextEditor() {
        val doc = _uiState.value.document
        textEditInitialDoc = null
        _uiState.update { it.copy(activeTextEditor = null) }
        if (doc != null) {
            scheduleRender(doc, immediate = true, excludedOverride = emptySet())
        }
    }

    fun moveEditingTextLayerOrder(delta: Int) {
        val editingId = _uiState.value.activeTextEditor?.editingLayerId ?: return
        moveLayerOrder(editingId, delta)
    }

    /**
     * Atomically commits the active TextBoxState as a single non-destructive TYPE_LAYER named
     * after the text content. Guards against double-tap duplication and swaps renderedPreview
     * in the SAME state update that clears activeTextEditor so zero duplicate/flicker frames occur.
     */
    fun commitTextEditor() {
        if (isCommittingText) return
        val state = _uiState.value
        val editor = state.activeTextEditor ?: return
        val doc = state.document ?: return
        if (editor.text.isBlank()) {
            cancelTextEditor()
            showHud("Teks kosong dibatalkan")
            return
        }

        isCommittingText = true
        val prevSnapshot = textEditInitialDoc ?: doc
        textEditInitialDoc = null

        viewModelScope.launch {
            try {
                val cleanName = editor.layerDisplayName("Teks")
                val existingId = editor.editingLayerId
                val existingIndex = if (existingId != null) doc.layers.indexOfFirst { it.id == existingId } else -1

                val targetId: String
                val nextDoc: KromaDocument
                val historyLabel: String
                val hudText: String

                if (existingIndex >= 0) {
                    targetId = existingId!!
                    val updatedState = editor.copy(editingLayerId = targetId)
                    val updatedLayers = doc.layers.map { l ->
                        if (l.id == targetId) {
                            l.copy(
                                name = cleanName,
                                bitmap = null, // Non-destructive: rendered directly from textState
                                textState = updatedState,
                                visible = updatedState.visible
                            )
                        } else l
                    }
                    nextDoc = doc.copy(layers = updatedLayers)
                    historyLabel = "Edit teks: $cleanName"
                    hudText = "Teks diperbarui"
                } else {
                    targetId = UUID.randomUUID().toString()
                    val newState = editor.copy(id = editor.id, editingLayerId = targetId)
                    val newLayer = LayerNode(
                        id = targetId,
                        name = cleanName,
                        kind = LayerKind.TYPE_LAYER,
                        bitmap = null, // Non-destructive vector/text layer
                        textState = newState,
                        blendMode = BlendMode.NORMAL,
                        opacity = 1f,
                        visible = newState.visible
                    )
                    val idx = doc.layers.indexOfFirst { it.id == state.selectedLayerId }
                    val nextLayers = doc.layers.toMutableList()
                    if (idx >= 0) nextLayers.add(idx + 1, newLayer) else nextLayers.add(newLayer)
                    nextDoc = doc.copy(layers = nextLayers)
                    historyLabel = "Tambah teks: $cleanName"
                    hudText = "Layer teks ditambahkan: $cleanName"
                }

                val lutMap = state.luts.associateBy { it.id }
                val wireframe = state.showFallbackWireframe
                val composed = withContext(Dispatchers.Default) {
                    CompositorEngine.composite(
                        doc = nextDoc,
                        lutCatalog = lutMap,
                        maxDim = adaptiveBudget.previewMaxDimHq,
                        showFallbackWireframe = wireframe,
                        excludedLayerIds = emptySet(),
                        maxPixels = adaptiveBudget.previewMaxPixelsHq
                    )
                }
                val hist = withContext(Dispatchers.Default) { CompositorEngine.computeHistogram(composed) }

                val newlyCompletedQueueLine = editor.sourceQueueLineIndex?.takeIf { idx ->
                    state.textManagement.lines.any { it.index == idx && !it.processed }
                }
                pendingCommitQueueLineIndex = newlyCompletedQueueLine
                pushHistory(prevSnapshot, historyLabel)
                warmProxyCache.put(nextDoc.id, composed)
                syncDocInState(nextDoc, markDirty = true) { s ->
                    s.copy(
                        activeTextEditor = null,
                        selectedLayerId = targetId,
                        lastUsedFontOption = editor.fontOption,
                        lastUsedCustomFontId = editor.customFontId,
                        lastUsedCustomFontName = editor.customFontName,
                        lastUsedFontWeight = editor.fontWeight,
                        lastUsedBold = editor.bold,
                        lastUsedItalic = editor.italic,
                        renderedPreview = if (s.activeDocId == nextDoc.id) composed else s.renderedPreview,
                        histogram = if (s.activeDocId == nextDoc.id) hist else s.histogram,
                        cacheStatuses = s.cacheStatuses + (nextDoc.id to DocCacheStatus.READY),
                        isRendering = false
                    )
                }
                if (newlyCompletedQueueLine != null) {
                    markQueueLineProcessedAndAdvance(
                        lineIndex = newlyCompletedQueueLine,
                        advance = state.textManagement.settings.autoAdvance
                    )
                }
                persistLastUsedFont(
                    editor.fontOption,
                    editor.customFontId,
                    editor.customFontName,
                    editor.fontWeight,
                    editor.bold,
                    editor.italic
                )
                showHud(hudText)
            } finally {
                pendingCommitQueueLineIndex = null
                isCommittingText = false
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // TypeR-inspired Text Management System (Full Text, Prefix, Script, Queue, Styles, Settings)
    // ---------------------------------------------------------------------------------------------

    private fun updateTextManagement(
        persist: Boolean = true,
        transform: (TextManagementState) -> TextManagementState
    ) {
        var snapshotToSave: TextManagementState? = null
        _uiState.update { s ->
            val next = transform(s.textManagement)
            if (persist && next.settings.autoSaveProgress) snapshotToSave = next
            s.copy(textManagement = next)
        }
        snapshotToSave?.let { toSave ->
            runCatching { TextManagementRepository.save(getApplication(), toSave) }
        }
    }

    private fun recomputePages(lines: List<TextScriptLine>): List<TextScriptPage> {
        val pageMap = linkedMapOf<Int, Pair<String, MutableList<TextScriptLine>>>()
        for (l in lines) {
            val entry = pageMap.getOrPut(l.pageNumber) { l.pageLabel to mutableListOf() }
            if (!l.isPageHeader) entry.second.add(l)
        }
        return pageMap.entries.sortedBy { it.key }.map { (num, pair) ->
            val q = pair.second.filter { !it.isBlank && !it.isIgnored }
            TextScriptPage(
                pageNumber = num,
                label = pair.first,
                lineCount = q.size,
                processedCount = q.count { it.processed }
            )
        }
    }

    private fun reparseTextManagement(
        current: TextManagementState,
        rawScript: String = current.fullScriptText,
        prefixes: List<TextScriptPrefix> = current.prefixes,
        styles: List<TextStylePreset> = current.stylePresets,
        settings: TextScriptSettings = current.settings,
        preservePageNumber: Int? = current.activePageNumber,
        preserveLineIndex: Int? = current.activeLineIndex
    ): TextManagementState {
        val prevProcessed = current.lines.associate { it.index to (it.rawText to it.processed) }
        val (lines, pages, activePair) = TextScriptEngine.parseScript(
            rawScript = rawScript,
            prefixes = prefixes,
            styles = styles,
            settings = settings,
            previousProcessedRawByIdx = prevProcessed,
            preservePageNumber = preservePageNumber,
            preserveLineIndex = preserveLineIndex
        )
        return current.copy(
            fullScriptText = rawScript,
            lines = lines,
            pages = pages,
            activePageNumber = activePair.first,
            activeLineIndex = activePair.second,
            prefixes = prefixes,
            stylePresets = styles,
            settings = settings
        )
    }

    private fun pickActiveQueueLineForInsertion(tm: TextManagementState): TextScriptLine? {
        val current = tm.activeLine
        if (current != null && !current.isPageHeader && !current.isBlank && !current.isIgnored && !current.processed) {
            return current
        }
        val samePageNext = TextScriptEngine.findNextQueueLineIndex(
            lines = tm.lines,
            pageNumber = tm.activePageNumber,
            fromIndexExclusive = (current?.index ?: -1) - 1,
            preferUnprocessed = true
        )
        if (samePageNext != null) {
            return tm.lines.firstOrNull { it.index == samePageNext }
        }
        return tm.queueableLines.firstOrNull { !it.processed }
    }

    private fun buildSmartTextStateForLine(
        base: TextBoxState,
        line: TextScriptLine,
        tm: TextManagementState,
        docWidthPx: Float,
        targetWidthNorm: Float = 0.72f,
        targetHeightNorm: Float = 0.36f
    ): TextBoxState {
        val matchedPreset = if (tm.settings.autoStyleSelection) {
            line.matchedStyleId?.let { sid -> tm.stylePresets.firstOrNull { it.id == sid } }
                ?: tm.settings.defaultStyleId?.let { sid -> tm.stylePresets.firstOrNull { it.id == sid } }
        } else {
            tm.settings.defaultStyleId?.let { sid -> tm.stylePresets.firstOrNull { it.id == sid } }
        }

        val styled = if (matchedPreset != null) {
            TextScriptEngine.applyPresetToTextState(
                base = base,
                preset = matchedPreset,
                textOverride = line.cleanText,
                spansOverride = line.spans
            )
        } else {
            base.copy(
                text = line.cleanText,
                align = tm.settings.defaultAlign,
                styledSpans = line.spans
            )
        }

        val fittedSize = if (tm.settings.autoResize) {
            TextScriptEngine.computeAutoFitFontSize(
                state = styled,
                refWidthPx = docWidthPx.coerceAtLeast(320f),
                targetWidthNorm = targetWidthNorm,
                targetHeightNorm = targetHeightNorm,
                minFontScale = tm.settings.minFontScale
            )
        } else styled.fontSizePx

        return styled.copy(
            fontSizePx = fittedSize,
            boxWidthNorm = targetWidthNorm,
            sourceQueueLineIndex = line.index,
            detectedPrefixLabel = line.matchedPrefixText
        )
    }

    private fun restoreQueueLineOnUndo(lineIndex: Int) {
        updateTextManagement { tm ->
            val target = tm.lines.firstOrNull { it.index == lineIndex } ?: return@updateTextManagement tm
            val nextLines = tm.lines.map { l ->
                if (l.index == lineIndex) l.copy(processed = false) else l
            }
            tm.copy(
                lines = nextLines,
                pages = recomputePages(nextLines),
                activePageNumber = target.pageNumber,
                activeLineIndex = lineIndex
            )
        }
    }

    private fun markQueueLineProcessedAndAdvance(lineIndex: Int, advance: Boolean) {
        updateTextManagement { tm ->
            if (tm.lines.none { it.index == lineIndex }) return@updateTextManagement tm
            val nextLines = tm.lines.map { l ->
                if (l.index == lineIndex) l.copy(processed = true) else l
            }
            val nextPages = recomputePages(nextLines)
            var nextPage = tm.activePageNumber
            var nextActive = tm.activeLineIndex
            if (advance) {
                val samePage = TextScriptEngine.findNextQueueLineIndex(
                    lines = nextLines,
                    pageNumber = tm.activePageNumber,
                    fromIndexExclusive = lineIndex,
                    preferUnprocessed = true
                )
                if (samePage != null) {
                    nextActive = samePage
                } else {
                    val otherUnprocessed = nextLines.firstOrNull { !it.isPageHeader && !it.isBlank && !it.isIgnored && !it.processed }
                    if (otherUnprocessed != null) {
                        nextPage = otherUnprocessed.pageNumber
                        nextActive = otherUnprocessed.index
                    }
                }
            }
            tm.copy(
                lines = nextLines,
                pages = nextPages,
                activePageNumber = nextPage,
                activeLineIndex = nextActive
            )
        }
    }

    fun updateFullScript(rawScript: String) {
        updateTextManagement { tm ->
            reparseTextManagement(tm, rawScript = rawScript)
        }
    }

    fun pasteFullScript(rawScript: String) {
        updateTextManagement { tm ->
            reparseTextManagement(tm, rawScript = rawScript)
        }
        val (lineCount, charCount) = TextScriptEngine.scriptStats(rawScript)
        showHud("Naskah dimuat · $lineCount baris, $charCount karakter")
    }

    fun setScriptSearchQuery(search: String, replace: String? = null) {
        updateTextManagement(persist = false) { tm ->
            tm.copy(
                searchQuery = search,
                replaceQuery = replace ?: tm.replaceQuery
            )
        }
    }

    fun replaceAllInFullScript(caseSensitive: Boolean = false) {
        val tm = _uiState.value.textManagement
        if (tm.searchQuery.isEmpty()) {
            showHud("Masukkan kata yang ingin dicari")
            return
        }
        val (updated, count) = TextScriptEngine.findAndReplace(
            fullScript = tm.fullScriptText,
            query = tm.searchQuery,
            replacement = tm.replaceQuery,
            caseSensitive = caseSensitive
        )
        if (count > 0) {
            updateTextManagement { cur -> reparseTextManagement(cur, rawScript = updated) }
            showHud("$count teks berhasil diganti")
        } else {
            showHud("Kata tidak ditemukan")
        }
    }

    fun setScriptQueueFilter(filter: ScriptQueueFilter) {
        updateTextManagement(persist = false) { it.copy(queueFilter = filter) }
    }

    fun toggleTextPanelExpanded() {
        updateTextManagement(persist = false) { it.copy(panelExpanded = !it.panelExpanded) }
    }

    fun setTextPanelExpanded(expanded: Boolean) {
        updateTextManagement(persist = false) { it.copy(panelExpanded = expanded) }
    }

    fun selectScriptPage(pageNumber: Int) {
        updateTextManagement { tm ->
            val firstIdx = TextScriptEngine.findNextQueueLineIndex(
                lines = tm.lines,
                pageNumber = pageNumber,
                fromIndexExclusive = -1,
                preferUnprocessed = true
            ) ?: tm.lines.firstOrNull { it.pageNumber == pageNumber && !it.isPageHeader && !it.isBlank && !it.isIgnored }?.index
                ?: tm.activeLineIndex
            tm.copy(activePageNumber = pageNumber, activeLineIndex = firstIdx)
        }
    }

    fun selectScriptLine(lineIndex: Int, loadIntoEditor: Boolean = false) {
        val tm = _uiState.value.textManagement
        val line = tm.lines.firstOrNull { it.index == lineIndex } ?: return
        updateTextManagement { cur ->
            cur.copy(activePageNumber = line.pageNumber, activeLineIndex = line.index)
        }
        if (loadIntoEditor && !line.isPageHeader && !line.isBlank) {
            loadQueueLineIntoEditor(line.index)
        }
    }

    fun stepQueueNext() {
        val tm = _uiState.value.textManagement
        val nextSamePage = TextScriptEngine.findNextQueueLineIndex(
            lines = tm.lines,
            pageNumber = tm.activePageNumber,
            fromIndexExclusive = tm.activeLineIndex,
            preferUnprocessed = false
        )
        if (nextSamePage != null) {
            selectScriptLine(nextSamePage, loadIntoEditor = _uiState.value.activeTextEditor != null)
            return
        }
        // Jump to next page with queueable lines
        val nextPageLine = tm.queueableLines.firstOrNull { it.pageNumber > tm.activePageNumber }
        if (nextPageLine != null) {
            selectScriptLine(nextPageLine.index, loadIntoEditor = _uiState.value.activeTextEditor != null)
            showHud("Pindah ke ${nextPageLine.pageLabel}")
        } else {
            showHud("Sudah di akhir antrean")
        }
    }

    fun stepQueuePrev() {
        val tm = _uiState.value.textManagement
        val prevSamePage = TextScriptEngine.findPrevQueueLineIndex(
            lines = tm.lines,
            pageNumber = tm.activePageNumber,
            fromIndexExclusive = tm.activeLineIndex
        )
        if (prevSamePage != null) {
            selectScriptLine(prevSamePage, loadIntoEditor = _uiState.value.activeTextEditor != null)
            return
        }
        val prevPageLine = tm.queueableLines.lastOrNull { it.pageNumber < tm.activePageNumber }
        if (prevPageLine != null) {
            selectScriptLine(prevPageLine.index, loadIntoEditor = _uiState.value.activeTextEditor != null)
            showHud("Kembali ke ${prevPageLine.pageLabel}")
        } else {
            showHud("Sudah di awal antrean")
        }
    }

    fun toggleQueueLineProcessed(lineIndex: Int) {
        updateTextManagement { tm ->
            val nextLines = tm.lines.map { l ->
                if (l.index == lineIndex) l.copy(processed = !l.processed) else l
            }
            tm.copy(lines = nextLines, pages = recomputePages(nextLines))
        }
    }

    fun resetQueueProgress() {
        updateTextManagement { tm ->
            val nextLines = tm.lines.map { it.copy(processed = false) }
            val firstQueueIdx = nextLines.firstOrNull { !it.isPageHeader && !it.isBlank && !it.isIgnored }?.index ?: -1
            val firstPage = nextLines.firstOrNull { it.index == firstQueueIdx }?.pageNumber ?: 1
            tm.copy(
                lines = nextLines,
                pages = recomputePages(nextLines),
                activePageNumber = firstPage,
                activeLineIndex = firstQueueIdx
            )
        }
        showHud("Progres antrean direset")
    }

    fun loadQueueLineIntoEditor(lineIndex: Int) {
        val state = _uiState.value
        val doc = state.document ?: return
        val tm = state.textManagement
        val line = tm.lines.firstOrNull { it.index == lineIndex && !it.isPageHeader && !it.isBlank } ?: return
        val docW = doc.width.toFloat().coerceAtLeast(320f)
        val curEditor = state.activeTextEditor
        if (curEditor != null) {
            val nextEditor = buildSmartTextStateForLine(
                base = curEditor.copy(activeTab = TextPanelTab.TEXT),
                line = line,
                tm = tm,
                docWidthPx = docW
            )
            _uiState.update {
                it.copy(
                    activeTextEditor = nextEditor,
                    textManagement = it.textManagement.copy(
                        activeLineIndex = line.index,
                        activePageNumber = line.pageNumber
                    )
                )
            }
        } else {
            val validCustom = state.lastUsedCustomFontId?.let { cid ->
                state.customFonts.firstOrNull { it.id == cid }
            }
            val base = TextBoxState(
                id = UUID.randomUUID().toString(),
                editingLayerId = null,
                text = "",
                centerNormX = 0.5f,
                centerNormY = 0.5f,
                align = tm.settings.defaultAlign,
                textColor = state.activeBrushColor,
                fontOption = state.lastUsedFontOption,
                customFontId = validCustom?.id,
                customFontName = validCustom?.name,
                fontWeight = state.lastUsedFontWeight,
                bold = state.lastUsedBold,
                italic = state.lastUsedItalic,
                activeTab = TextPanelTab.TEXT
            )
            val nextEditor = buildSmartTextStateForLine(base, line, tm, docW)
            _uiState.update {
                it.copy(
                    activeTextEditor = nextEditor,
                    textManagement = it.textManagement.copy(
                        activeLineIndex = line.index,
                        activePageNumber = line.pageNumber
                    ),
                    drawerExpanded = false,
                    toolPopoverOpen = false,
                    colorPickerOpen = false,
                    activeInspector = ActiveInspector.NONE
                )
            }
        }
        val pfx = line.matchedPrefixText?.let { "$it → " } ?: ""
        showHud("Dimuat · $pfx${line.cleanText.take(22)}")
    }

    fun smartInsertActiveLine() {
        val tm = _uiState.value.textManagement
        val target = pickActiveQueueLineForInsertion(tm)
            ?: tm.activeLine?.takeIf { !it.isPageHeader && !it.isBlank }
        if (target == null) {
            showHud("Tidak ada baris teks dalam antrean")
            return
        }
        loadQueueLineIntoEditor(target.index)
    }

    fun openTextManagementTab(tab: TextPanelTab) {
        val state = _uiState.value
        val doc = state.document
        if (state.activeTextEditor != null) {
            updateTextEditor { it.copy(activeTab = tab) }
        } else if (doc != null) {
            val validCustom = state.lastUsedCustomFontId?.let { cid ->
                state.customFonts.firstOrNull { it.id == cid }
            }
            val editor = TextBoxState(
                id = UUID.randomUUID().toString(),
                text = "",
                centerNormX = 0.5f,
                centerNormY = 0.5f,
                align = state.textManagement.settings.defaultAlign,
                textColor = state.activeBrushColor,
                fontOption = state.lastUsedFontOption,
                customFontId = validCustom?.id,
                customFontName = validCustom?.name,
                fontWeight = state.lastUsedFontWeight,
                bold = state.lastUsedBold,
                italic = state.lastUsedItalic,
                activeTab = tab
            )
            _uiState.update {
                it.copy(
                    activeTool = CanvasTool.TEXT,
                    activeTextEditor = editor,
                    drawerExpanded = false,
                    toolPopoverOpen = false,
                    colorPickerOpen = false,
                    activeInspector = ActiveInspector.NONE
                )
            }
        }
    }

    // --- Prefix CRUD ---

    fun addScriptPrefix(prefix: TextScriptPrefix) {
        if (prefix.prefix.isBlank()) return
        updateTextManagement { tm ->
            val next = tm.prefixes + prefix
            reparseTextManagement(tm, prefixes = next)
        }
        showHud("Prefix '${prefix.prefix}' ditambahkan")
    }

    fun updateScriptPrefix(updated: TextScriptPrefix) {
        updateTextManagement { tm ->
            val next = tm.prefixes.map { if (it.id == updated.id) updated else it }
            reparseTextManagement(tm, prefixes = next)
        }
    }

    fun deleteScriptPrefix(prefixId: String) {
        updateTextManagement { tm ->
            val next = tm.prefixes.filterNot { it.id == prefixId }
            reparseTextManagement(tm, prefixes = next)
        }
        showHud("Prefix dihapus")
    }

    fun toggleScriptPrefixEnabled(prefixId: String) {
        updateTextManagement { tm ->
            val next = tm.prefixes.map { if (it.id == prefixId) it.copy(enabled = !it.enabled) else it }
            reparseTextManagement(tm, prefixes = next)
        }
    }

    fun toggleScriptPrefixIgnored(prefixId: String) {
        updateTextManagement { tm ->
            val next = tm.prefixes.map { if (it.id == prefixId) it.copy(ignored = !it.ignored) else it }
            reparseTextManagement(tm, prefixes = next)
        }
    }

    // --- Style Folders & Presets CRUD ---

    fun selectStyleFolder(folderId: String?) {
        updateTextManagement(persist = false) { it.copy(selectedFolderId = folderId) }
    }

    fun addStyleFolder(name: String, parentId: String? = null) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val folder = TextStyleFolder(
            name = clean,
            parentId = parentId,
            sortOrder = _uiState.value.textManagement.styleFolders.size
        )
        updateTextManagement { tm ->
            tm.copy(styleFolders = tm.styleFolders + folder, selectedFolderId = folder.id)
        }
        showHud("Folder '$clean' dibuat")
    }

    fun deleteStyleFolder(folderId: String) {
        updateTextManagement { tm ->
            val removeIds = mutableSetOf(folderId)
            var changed = true
            while (changed) {
                changed = false
                tm.styleFolders.forEach { f ->
                    if (f.parentId in removeIds && removeIds.add(f.id)) changed = true
                }
            }
            val nextFolders = tm.styleFolders.filterNot { it.id in removeIds }
            val nextStyles = tm.stylePresets.map { s ->
                if (s.folderId in removeIds) s.copy(folderId = null) else s
            }
            tm.copy(
                styleFolders = nextFolders,
                stylePresets = nextStyles,
                selectedFolderId = if (tm.selectedFolderId in removeIds) null else tm.selectedFolderId
            )
        }
        showHud("Folder dihapus")
    }

    fun createOrUpdateTextStyle(preset: TextStylePreset) {
        updateTextManagement { tm ->
            val exists = tm.stylePresets.any { it.id == preset.id }
            val nextStyles = if (exists) {
                tm.stylePresets.map { if (it.id == preset.id) preset else it }
            } else {
                tm.stylePresets + preset.copy(sortOrder = tm.stylePresets.size)
            }
            reparseTextManagement(tm, styles = nextStyles)
        }
    }

    fun duplicateTextStyle(styleId: String) {
        updateTextManagement { tm ->
            val src = tm.stylePresets.firstOrNull { it.id == styleId } ?: return@updateTextManagement tm
            val copy = src.copy(
                id = UUID.randomUUID().toString(),
                name = "${src.name} Salinan",
                sortOrder = tm.stylePresets.size
            )
            tm.copy(stylePresets = tm.stylePresets + copy)
        }
        showHud("Style diduplikasi")
    }

    fun renameTextStyle(styleId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        updateTextManagement { tm ->
            tm.copy(stylePresets = tm.stylePresets.map { if (it.id == styleId) it.copy(name = clean) else it })
        }
    }

    fun deleteTextStyle(styleId: String) {
        updateTextManagement { tm ->
            val nextStyles = tm.stylePresets.filterNot { it.id == styleId }
            val nextPrefixes = tm.prefixes.map { p -> if (p.styleId == styleId) p.copy(styleId = null) else p }
            val nextSettings = if (tm.settings.defaultStyleId == styleId) {
                tm.settings.copy(defaultStyleId = nextStyles.firstOrNull()?.id)
            } else tm.settings
            reparseTextManagement(tm, prefixes = nextPrefixes, styles = nextStyles, settings = nextSettings)
        }
        showHud("Style dihapus")
    }

    fun reorderTextStyle(fromId: String, toId: String) {
        if (fromId == toId) return
        updateTextManagement { tm ->
            val list = tm.stylePresets.sortedBy { it.sortOrder }.toMutableList()
            val fromIdx = list.indexOfFirst { it.id == fromId }
            val toIdx = list.indexOfFirst { it.id == toId }
            if (fromIdx < 0 || toIdx < 0) return@updateTextManagement tm
            val item = list.removeAt(fromIdx)
            list.add(toIdx, item)
            val reindexed = list.mapIndexed { idx, p -> p.copy(sortOrder = idx) }
            tm.copy(stylePresets = reindexed)
        }
    }

    fun copyStyleFromActiveText(name: String, folderId: String? = null) {
        val editor = _uiState.value.activeTextEditor
            ?: _uiState.value.document?.layers?.firstOrNull { it.id == _uiState.value.selectedLayerId }?.textState
        if (editor == null) {
            showHud("Pilih layer teks terlebih dahulu")
            return
        }
        val cleanName = name.trim().ifBlank { "Style dari Canvas" }
        val preset = TextScriptEngine.buildPresetFromTextState(
            state = editor,
            name = cleanName,
            folderId = folderId ?: _uiState.value.textManagement.selectedFolderId
        )
        createOrUpdateTextStyle(preset)
        showHud("Style '$cleanName' disimpan")
    }

    fun applyTextStylePreset(styleId: String) {
        val preset = _uiState.value.textManagement.stylePresets.firstOrNull { it.id == styleId } ?: return
        updateTextEditor { cur ->
            TextScriptEngine.applyPresetToTextState(cur, preset)
        }
        showHud("Style diterapkan: ${preset.name}")
    }

    fun updateTextScriptSettings(transform: (TextScriptSettings) -> TextScriptSettings) {
        updateTextManagement { tm ->
            val nextSettings = transform(tm.settings)
            reparseTextManagement(tm, settings = nextSettings)
        }
    }

    // --- TXT Script & JSON Styles Import/Export (SAF) ---

    fun importScriptTxtUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val content = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
            }
            if (content == null) {
                showHud("Gagal membaca file TXT")
                return@launch
            }
            pasteFullScript(content)
        }
    }

    fun exportScriptTxtUri(context: Context, uri: Uri) {
        val scriptText = _uiState.value.textManagement.fullScriptText
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                        it.write(scriptText)
                    } != null
                }.getOrDefault(false)
            }
            showHud(if (ok) "Naskah TXT berhasil diekspor" else "Gagal mengekspor TXT")
        }
    }

    private fun applyImportedStylePack(pack: TextManagementRepository.ImportedStylePack) {
        updateTextManagement { tm ->
            val mergedFolders = (tm.styleFolders.filterNot { ex -> pack.folders.any { it.id == ex.id } } + pack.folders)
                .mapIndexed { idx, f -> f.copy(sortOrder = idx) }
            val mergedStyles = if (pack.styles.isNotEmpty()) {
                val baseOffset = tm.stylePresets.size
                val existingFiltered = tm.stylePresets.filterNot { ex -> pack.styles.any { it.id == ex.id } }
                existingFiltered + pack.styles.mapIndexed { idx, s -> s.copy(sortOrder = baseOffset + idx) }
            } else tm.stylePresets

            val mergedPrefixes = if (pack.prefixes.isNotEmpty()) {
                val incomingIds = pack.prefixes.map { it.id }.toSet()
                val incomingActiveTokens = pack.prefixes
                    .filter { it.enabled }
                    .map { it.prefix.trim().lowercase() }
                    .toSet()
                val existingUpdated = tm.prefixes
                    .filterNot { it.id in incomingIds }
                    .map { ex ->
                        if (ex.enabled && !ex.ignored && ex.prefix.trim().lowercase() in incomingActiveTokens) {
                            ex.copy(enabled = false)
                        } else ex
                    }
                existingUpdated + pack.prefixes
            } else tm.prefixes

            val nextFolderId = pack.folders.firstOrNull()?.id ?: tm.selectedFolderId
            reparseTextManagement(
                tm.copy(styleFolders = mergedFolders, selectedFolderId = nextFolderId),
                prefixes = mergedPrefixes,
                styles = mergedStyles
            )
        }
        val missingNote = if (pack.unmatchedFontNames.isNotEmpty()) {
            " · ${pack.unmatchedFontNames.size} fon belum terpasang"
        } else ""
        showHud("Impor '${pack.packName}' · ${pack.styles.size} style · ${pack.prefixes.size} prefix$missingNote")
    }

    fun importTextStylesFromJsonText(raw: String) {
        val installed = _uiState.value.customFonts
        TextManagementRepository.importStylePackJson(raw, installed)
            .onSuccess { pack -> applyImportedStylePack(pack) }
            .onFailure { showHud("JSON tidak valid: ${it.message ?: "format salah"}") }
    }

    fun importTextStylesFromUrl(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            showHud("Masukkan tautan Google Drive, URL JSON, atau teks JSON")
            return
        }
        // Allow directly pasting raw JSON into the same dialog
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            importTextStylesFromJsonText(trimmed)
            return
        }
        val downloadUrl = TextManagementRepository.convertGoogleDriveUrlToDownloadUrl(trimmed)
        if (!downloadUrl.startsWith("https://", ignoreCase = true) && !downloadUrl.startsWith("http://", ignoreCase = true)) {
            showHud("URL harus diawali https:// atau tempel isi JSON")
            return
        }
        showHud("Mengunduh preset dari tautan...")
        val installed = _uiState.value.customFonts
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    var currentUrl = downloadUrl
                    var redirects = 0
                    while (redirects < 6) {
                        val conn = (java.net.URL(currentUrl).openConnection() as java.net.HttpURLConnection).apply {
                            requestMethod = "GET"
                            connectTimeout = 12000
                            readTimeout = 15000
                            instanceFollowRedirects = false
                            setRequestProperty("User-Agent", "KromaType V2/1.0")
                        }
                        try {
                            val code = conn.responseCode
                            if (code in 300..399) {
                                val loc = conn.getHeaderField("Location") ?: error("Redirect kosong (HTTP $code)")
                                currentUrl = java.net.URL(java.net.URL(currentUrl), loc).toString()
                                redirects++
                                continue
                            }
                            check(code in 200..299) { "Gagal mengunduh (HTTP $code)" }
                            return@runCatching conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        } finally {
                            conn.disconnect()
                        }
                    }
                    error("Terlalu banyak redirect dari tautan")
                }
            }
            result.onSuccess { raw ->
                TextManagementRepository.importStylePackJson(raw, installed)
                    .onSuccess { pack -> applyImportedStylePack(pack) }
                    .onFailure { showHud("JSON tidak valid: ${it.message ?: "format salah"}") }
            }.onFailure { err ->
                showHud(err.message ?: "Gagal mengunduh file JSON")
            }
        }
    }

    fun importTextStylesJsonUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
            }
            if (raw.isNullOrBlank()) {
                showHud("Gagal membaca file JSON")
                return@launch
            }
            importTextStylesFromJsonText(raw)
        }
    }

    private fun autoLinkInstalledFontToStyles(rec: CustomFontRecord) {
        val installedKey = TextManagementRepository.normalizeFontKey(rec.name)
        if (installedKey.isEmpty()) return
        var linkedCount = 0
        updateTextManagement { tm ->
            val nextStyles = tm.stylePresets.map { st ->
                val wanted = st.customFontName
                if (st.customFontId == null && !wanted.isNullOrBlank() &&
                    TextManagementRepository.normalizeFontKey(wanted) == installedKey
                ) {
                    linkedCount++
                    st.copy(customFontId = rec.id, customFontName = rec.name)
                } else st
            }
            if (linkedCount > 0) reparseTextManagement(tm, styles = nextStyles) else tm
        }
    }

    fun exportTextStylesJsonUri(context: Context, uri: Uri) {
        val tm = _uiState.value.textManagement
        val json = TextManagementRepository.exportStylesJson(
            folders = tm.styleFolders,
            styles = tm.stylePresets,
            prefixes = tm.prefixes
        )
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                        it.write(json)
                    } != null
                }.getOrDefault(false)
            }
            showHud(if (ok) "Text Styles JSON berhasil diekspor" else "Gagal mengekspor JSON")
        }
    }

    /** Begins a direct rotate/resize/move gesture on an already-committed TYPE_LAYER. */
    fun beginTextLayerTransform(layerId: String) {
        val state = _uiState.value
        if (state.activeTextEditor != null || isCommittingTextTransform) return
        val doc = state.document ?: return
        val layer = doc.layers.firstOrNull { it.id == layerId && it.kind == LayerKind.TYPE_LAYER && !it.locked } ?: return
        val ts = layer.textState ?: return
        textTransformInitialDoc = doc
        _uiState.update {
            it.copy(
                selectedLayerId = layer.id,
                transformingTextLayerId = layer.id,
                activeTextTransform = ts.copy(editingLayerId = layer.id)
            )
        }
        scheduleRender(doc, immediate = true, excludedOverride = setOf(layer.id))
    }

    fun updateTextLayerTransform(transform: (TextBoxState) -> TextBoxState) {
        _uiState.update { s ->
            val cur = s.activeTextTransform ?: return@update s
            val updated = transform(cur)
            s.copy(
                activeTextTransform = updated.copy(
                    id = cur.id,
                    editingLayerId = cur.editingLayerId
                )
            )
        }
    }

    /** Commits the post-edit text transform cleanly with a single undo step and zero duplicate frames. */
    fun commitTextLayerTransform() {
        if (isCommittingTextTransform) return
        val state = _uiState.value
        val layerId = state.transformingTextLayerId ?: return
        val updatedTs = state.activeTextTransform ?: return
        val doc = state.document ?: return
        val prevSnapshot = textTransformInitialDoc ?: doc
        textTransformInitialDoc = null

        val origLayer = doc.layers.firstOrNull { it.id == layerId } ?: run {
            _uiState.update { it.copy(activeTextTransform = null, transformingTextLayerId = null) }
            scheduleRender(doc, immediate = true, excludedOverride = emptySet())
            return
        }
        val origTs = origLayer.textState
        val changed = origTs == null ||
            kotlin.math.abs(origTs.centerNormX - updatedTs.centerNormX) > 1e-4f ||
            kotlin.math.abs(origTs.centerNormY - updatedTs.centerNormY) > 1e-4f ||
            kotlin.math.abs(origTs.rotationDeg - updatedTs.rotationDeg) > 1e-3f ||
            kotlin.math.abs(origTs.scaleX - updatedTs.scaleX) > 1e-4f ||
            kotlin.math.abs(origTs.scaleY - updatedTs.scaleY) > 1e-4f ||
            kotlin.math.abs(origTs.boxWidthNorm - updatedTs.boxWidthNorm) > 1e-4f

        val nextDoc = if (changed) {
            doc.copy(
                layers = doc.layers.map { l ->
                    if (l.id == layerId) {
                        l.copy(
                            bitmap = null,
                            textState = updatedTs.copy(editingLayerId = layerId)
                        )
                    } else l
                }
            )
        } else doc

        isCommittingTextTransform = true
        renderJob?.cancel()
        viewModelScope.launch {
            try {
                val lutMap = state.luts.associateBy { it.id }
                val wireframe = state.showFallbackWireframe
                val composed = withContext(Dispatchers.Default) {
                    CompositorEngine.composite(
                        doc = nextDoc,
                        lutCatalog = lutMap,
                        maxDim = adaptiveBudget.previewMaxDimHq,
                        showFallbackWireframe = wireframe,
                        excludedLayerIds = emptySet(),
                        maxPixels = adaptiveBudget.previewMaxPixelsHq
                    )
                }
                val hist = withContext(Dispatchers.Default) { CompositorEngine.computeHistogram(composed) }
                if (changed) pushHistory(prevSnapshot, "Transform teks: ${origLayer.name}")
                warmProxyCache.put(nextDoc.id, composed)
                syncDocInState(nextDoc, markDirty = changed) { s ->
                    s.copy(
                        activeTextTransform = null,
                        transformingTextLayerId = null,
                        renderedPreview = if (s.activeDocId == nextDoc.id) composed else s.renderedPreview,
                        histogram = if (s.activeDocId == nextDoc.id) hist else s.histogram,
                        cacheStatuses = s.cacheStatuses + (nextDoc.id to DocCacheStatus.READY),
                        isRendering = false
                    )
                }
            } finally {
                isCommittingTextTransform = false
            }
        }
    }

    fun toggleCompareSplit() {
        _uiState.update { it.copy(compareSplitEnabled = !it.compareSplitEnabled, diffHeatmapEnabled = false) }
    }

    fun updateCompareSplit(fraction: Float) {
        _uiState.update { it.copy(compareSplitFraction = fraction.coerceIn(0.05f, 0.95f)) }
    }

    fun toggleDiffHeatmap() {
        val next = !_uiState.value.diffHeatmapEnabled
        _uiState.update { it.copy(diffHeatmapEnabled = next, compareSplitEnabled = false) }
        if (next) runPixelDiffValidation()
    }

    fun toggleFallbackWireframe() {
        val next = !_uiState.value.showFallbackWireframe
        _uiState.update { it.copy(showFallbackWireframe = next) }
        _uiState.value.document?.let { scheduleRender(it, immediate = true) }
    }

    fun runPixelDiffValidation() {
        val state = _uiState.value
        val doc = state.document ?: return
        val rendered = state.renderedPreview ?: return
        val ref = doc.referenceComposite ?: return
        viewModelScope.launch {
            val metrics = withContext(Dispatchers.Default) {
                DiffValidator.compare(rendered, ref, doc.sourceFormat)
            }
            _uiState.update { it.copy(diffMetrics = metrics) }
            showHud(String.format("Diff · PSNR %.1f dB · ΔE %.2f", metrics.psnrDb, metrics.meanDeltaE))
        }
    }

    fun updateLoupe(loupe: LoupeState) {
        _uiState.update { it.copy(loupe = loupe) }
    }

    fun commitLoupeColor(colorArgb: Int, hex: String) {
        val cleanColor = Color.rgb(Color.red(colorArgb), Color.green(colorArgb), Color.blue(colorArgb))
        _uiState.update {
            it.copy(
                activeBrushColor = cleanColor,
                recentBrushColors = (listOf(cleanColor) + it.recentBrushColors.filterNot { c -> c == cleanColor }).take(8),
                loupe = it.loupe.copy(active = false)
            )
        }
        showHud("Pipet: $hex")
    }

    fun toggleShowRetouchMask() {
        _uiState.update { it.copy(showRetouchMaskOverlay = !it.showRetouchMaskOverlay) }
    }

    fun toggleCloneSourceLock() {
        val next = !_uiState.value.cloneSourceLocked
        _uiState.update { it.copy(cloneSourceLocked = next, cloneSettingSource = false) }
        showHud(if (next) "Sumber Clone: Tetap" else "Sumber Clone: Ikut gerak")
    }

    fun startPickingCloneSource() {
        _uiState.update { it.copy(cloneSettingSource = true) }
        showHud("Ketuk kanvas untuk menentukan sumber Clone")
    }

    fun setCloneSource(normX: Float, normY: Float) {
        _uiState.update {
            it.copy(
                cloneSourceNorm = normX.coerceIn(0f, 1f) to normY.coerceIn(0f, 1f),
                cloneSettingSource = false
            )
        }
        showHud("Sumber Clone diatur")
    }

    fun beginRemoveStroke() {
        val count = _uiState.value.removeMaskPoints.size
        if (removeStrokeHistory.isEmpty() || removeStrokeHistory.last() != count) {
            removeStrokeHistory.add(count)
        }
        lastRemoveNorm = null
    }

    fun appendRemoveStrokePoint(normX: Float, normY: Float) {
        _uiState.update { s ->
            val target = normX.coerceIn(0f, 1f) to normY.coerceIn(0f, 1f)
            val prev = lastRemoveNorm
            val added = if (prev != null) {
                val dx = target.first - prev.first
                val dy = target.second - prev.second
                val dist = kotlin.math.hypot(dx, dy)
                val step = (s.removeBrushRadiusNorm * 0.42f).coerceAtLeast(0.008f)
                if (dist > step && dist < 0.35f) {
                    val count = (dist / step).toInt().coerceAtMost(24)
                    (1..count).map { i ->
                        val t = i.toFloat() / count.toFloat()
                        (prev.first + dx * t).coerceIn(0f, 1f) to (prev.second + dy * t).coerceIn(0f, 1f)
                    }
                } else {
                    listOf(target)
                }
            } else {
                listOf(target)
            }
            lastRemoveNorm = target
            s.copy(removeMaskPoints = (s.removeMaskPoints + added).takeLast(900))
        }
    }

    fun clearRemoveMask() {
        removeStrokeHistory.clear()
        lastRemoveNorm = null
        _uiState.update { it.copy(removeMaskPoints = emptyList()) }
        showHud("Masker hapus dibersihkan")
    }

    private fun resolveRetouchLayerIndex(doc: KromaDocument, selectedId: String?): Int? {
        if (selectedId == null) {
            showHud("Pilih layer gambar terlebih dahulu")
            return null
        }
        val selected = doc.layers.indexOfFirst { it.id == selectedId }
        if (selected < 0) {
            showHud("Pilih layer gambar terlebih dahulu")
            return null
        }
        val layer = doc.layers[selected]
        if (layer.kind != LayerKind.RASTER) {
            showHud("Layer \"${layer.name}\" bukan layer gambar")
            return null
        }
        if (!layer.visible) {
            showHud("Layer \"${layer.name}\" tersembunyi · tampilkan dulu")
            return null
        }
        if (layer.locked) {
            showHud("Layer \"${layer.name}\" terkunci · buka kunci dulu")
            return null
        }
        if (layer.bitmap == null || layer.bitmap.isRecycled) {
            showHud("Layer \"${layer.name}\" belum memiliki gambar")
            return null
        }
        return selected
    }

    fun applyRemoveStroke() {
        val state = _uiState.value
        val doc = state.document ?: return
        if (state.isApplyingRemove) return
        if (state.removeMaskPoints.isEmpty()) {
            showHud("Oles area yang ingin dihapus terlebih dahulu")
            return
        }
        val targetIdx = resolveRetouchLayerIndex(doc, state.selectedLayerId) ?: return
        val targetLayer = doc.layers[targetIdx]
        val srcBmp = targetLayer.bitmap?.takeIf { !it.isRecycled } ?: return
        val pointsSnapshot = state.removeMaskPoints.toList()
        val radiusNorm = state.removeBrushRadiusNorm
        val lutMap = state.luts.associateBy { it.id }
        // Avoid an expensive context composite when all sibling layers are hidden or empty.
        val hasNeighborLayers = doc.layers.any { layer ->
            layer.id != targetLayer.id && layer.visible && layer.bitmap?.let { !it.isRecycled } == true
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isApplyingRemove = true, hudMessage = null) }
            try {
                pushHistory(doc, "Hapus Objek")
                val result = withContext(Dispatchers.Default) {
                    val contextBmp = if (hasNeighborLayers) {
                        CompositorEngine.composite(
                            doc = doc,
                            lutCatalog = lutMap,
                            maxDim = maxOf(srcBmp.width, srcBmp.height).coerceAtMost(adaptiveBudget.maxRemoveContextDim),
                            showFallbackWireframe = false,
                            excludedLayerIds = setOf(targetLayer.id),
                            maxPixels = adaptiveBudget.previewMaxPixelsHq
                        )
                    } else null
                    try {
                        com.example.engine.retouch.PatchRemoveEngine.removeMaskedRegionWithReport(
                            source = srcBmp,
                            maskPointsNorm = pointsSnapshot,
                            brushRadiusNorm = radiusNorm,
                            featherPx = 6,
                            contextReference = contextBmp
                        )
                    } finally {
                        contextBmp?.takeIf { !it.isRecycled }?.recycle()
                    }
                }
                val nextLayers = doc.layers.toMutableList()
                nextLayers[targetIdx] = targetLayer.copy(bitmap = result.bitmap)
                val nextDoc = doc.copy(layers = nextLayers)
                removeStrokeHistory.clear()
                lastRemoveNorm = null
                syncDocInState(nextDoc, markDirty = true) {
                    it.copy(removeMaskPoints = emptyList(), isApplyingRemove = false)
                }
                scheduleRender(nextDoc, immediate = true)
                showHud("Dihapus")
            } catch (error: Throwable) {
                showHud("Gagal menghapus objek: ${error.message ?: "kesalahan tidak diketahui"}")
            } finally {
                _uiState.update { it.copy(isApplyingRemove = false) }
            }
        }
    }

    fun paintCloneStroke(normX: Float, normY: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        val nx = normX.coerceIn(0f, 1f)
        val ny = normY.coerceIn(0f, 1f)
        if (state.cloneSettingSource) {
            setCloneSource(nx, ny)
            return
        }
        val targetIdx = if (cloneStrokeStarted && cloneTargetLayerIdx in doc.layers.indices) {
            cloneTargetLayerIdx
        } else {
            resolveRetouchLayerIndex(doc, state.selectedLayerId) ?: return
        }
        val targetLayer = doc.layers[targetIdx]
        val existingBmp = targetLayer.bitmap?.takeIf { !it.isRecycled } ?: return

        if (!cloneStrokeStarted) {
            pushHistory(doc, "Clone")
            cloneStrokeStarted = true
            cloneTargetLayerIdx = targetIdx
            cloneStrokeDstStart = nx to ny
            cloneStrokeSrcStart = state.cloneSourceNorm
            cloneSourceSnapshot = existingBmp.copy(Bitmap.Config.ARGB_8888, false)
            cloneWorkingBitmap = existingBmp.copy(Bitmap.Config.ARGB_8888, true)
        }

        val dstStart = cloneStrokeDstStart ?: (nx to ny)
        val srcStart = cloneStrokeSrcStart ?: state.cloneSourceNorm
        val sampleSrcX = if (state.cloneSourceLocked) {
            state.cloneSourceNorm.first
        } else {
            (srcStart.first + (nx - dstStart.first)).coerceIn(0f, 1f)
        }
        val sampleSrcY = if (state.cloneSourceLocked) {
            state.cloneSourceNorm.second
        } else {
            (srcStart.second + (ny - dstStart.second)).coerceIn(0f, 1f)
        }

        val workBmp = cloneWorkingBitmap ?: existingBmp.copy(Bitmap.Config.ARGB_8888, true).also {
            cloneWorkingBitmap = it
        }
        val updated = com.example.engine.retouch.PatchRemoveEngine.cloneStampDab(
            target = workBmp,
            srcNormX = sampleSrcX,
            srcNormY = sampleSrcY,
            dstNormX = nx,
            dstNormY = ny,
            radiusNorm = state.removeBrushRadiusNorm,
            hardness = state.brushHardness.coerceIn(0.1f, 0.95f),
            opacity = state.activeBrushOpacity.coerceIn(0.1f, 1f),
            sourceSnapshot = cloneSourceSnapshot
        )
        cloneWorkingBitmap = updated
        val nextLayers = doc.layers.toMutableList()
        nextLayers[targetIdx] = targetLayer.copy(bitmap = updated)
        val nextDoc = doc.copy(layers = nextLayers)
        syncDocInState(nextDoc, markDirty = true)
        scheduleRenderLive(nextDoc)
    }

    fun endCloneStroke() {
        if (!cloneStrokeStarted) return
        cloneStrokeStarted = false
        cloneStrokeDstStart = null
        cloneStrokeSrcStart = null
        cloneSourceSnapshot = null
        cloneWorkingBitmap = null
        cloneTargetLayerIdx = -1
        _uiState.value.document?.let { scheduleRender(it, immediate = true) }
    }

    fun setToneRange(range: ToneRange) {
        _uiState.update { it.copy(toneRange = range) }
        showHud("Rentang: ${range.label}")
    }

    fun setSpongeMode(mode: SpongeMode) {
        _uiState.update { it.copy(spongeMode = mode) }
        showHud("Sponge: ${mode.label}")
    }

    fun paintToneRetouchStroke(normX: Float, normY: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        val mode = when (state.activeTool) {
            CanvasTool.DODGE -> ToneRetouchMode.DODGE
            CanvasTool.BURN -> ToneRetouchMode.BURN
            CanvasTool.SPONGE -> ToneRetouchMode.SPONGE
            else -> return
        }
        val nx = normX.coerceIn(0f, 1f)
        val ny = normY.coerceIn(0f, 1f)
        val targetIdx = if (toneStrokeStarted && toneTargetLayerIdx in doc.layers.indices) {
            toneTargetLayerIdx
        } else {
            resolveRetouchLayerIndex(doc, state.selectedLayerId) ?: return
        }
        val targetLayer = doc.layers[targetIdx]
        val existingBmp = targetLayer.bitmap?.takeIf { !it.isRecycled } ?: return

        if (!toneStrokeStarted) {
            val label = when (mode) {
                ToneRetouchMode.DODGE -> "Dodge (${state.toneRange.label})"
                ToneRetouchMode.BURN -> "Burn (${state.toneRange.label})"
                ToneRetouchMode.SPONGE -> "Sponge (${state.spongeMode.label})"
            }
            pushHistory(doc, label)
            toneStrokeStarted = true
            toneTargetLayerIdx = targetIdx
            toneWorkingBitmap = existingBmp.copy(Bitmap.Config.ARGB_8888, true)
        }

        val workBmp = toneWorkingBitmap ?: existingBmp.copy(Bitmap.Config.ARGB_8888, true).also {
            toneWorkingBitmap = it
        }
        val radiusNorm = ((state.activeBrushSizePx / 320f) * 0.5f).coerceIn(0.015f, 0.28f)
        val updated = ToneRetouchEngine.applyToneDab(
            target = workBmp,
            normX = nx,
            normY = ny,
            radiusNorm = radiusNorm,
            mode = mode,
            range = state.toneRange,
            spongeMode = state.spongeMode,
            hardness = state.brushHardness.coerceIn(0.08f, 0.90f),
            strength = state.activeBrushOpacity.coerceIn(0.05f, 1f),
            selection = state.selectionState,
            docWidth = doc.width,
            docHeight = doc.height
        )
        toneWorkingBitmap = updated
        val nextLayers = doc.layers.toMutableList()
        nextLayers[targetIdx] = targetLayer.copy(bitmap = updated)
        val nextDoc = doc.copy(layers = nextLayers)
        syncDocInState(nextDoc, markDirty = true)
        scheduleRenderLive(nextDoc)
    }

    fun endToneRetouchStroke() {
        if (!toneStrokeStarted) return
        toneStrokeStarted = false
        toneWorkingBitmap = null
        toneTargetLayerIdx = -1
        _uiState.value.document?.let { scheduleRender(it, immediate = true) }
    }

    fun lassoFillPolygon(polygonNorm: List<Pair<Float, Float>>) {
        val state = _uiState.value
        val doc = state.document ?: return
        if (polygonNorm.size < 3) return
        val targetIdx = resolveRetouchLayerIndex(doc, state.selectedLayerId) ?: return
        val targetLayer = doc.layers[targetIdx]
        val existingBmp = targetLayer.bitmap?.takeIf { !it.isRecycled } ?: return

        pushHistory(doc, "Lasso Isi")
        val updated = ToneRetouchEngine.fillLassoPolygon(
            source = existingBmp,
            polygonNorm = polygonNorm,
            color = state.activeBrushColor,
            opacity = state.activeBrushOpacity,
            alphaLock = targetLayer.alphaLock,
            selection = state.selectionState
        )
        val nextLayers = doc.layers.toMutableList()
        nextLayers[targetIdx] = targetLayer.copy(bitmap = updated)
        val nextDoc = doc.copy(layers = nextLayers)
        syncDocInState(nextDoc, markDirty = true)
        scheduleRender(nextDoc, immediate = true)
        showHud("Area diisi · ${targetLayer.name}")
    }

    fun adjustSelectionTolerance(delta: Int) {
        _uiState.update { it.copy(selectionTolerance = (it.selectionTolerance + delta).coerceIn(4, 128)) }
    }

    fun updateZoomReadout(zoom: Float) {
        _uiState.update { it.copy(zoomReadout = zoom) }
    }

    /** Opens a photo from the Photo Picker as a brand-new project directly in the editor. */
    fun importPhotoAsNewProject(
        context: Context,
        uri: Uri,
        preset: ImageImportPreset = ImageImportPreset.ORIGINAL
    ) {
        viewModelScope.launch {
            val processed = withContext(Dispatchers.IO) {
                runCatching {
                    val decodeOpts = BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                        inScaled = false
                    }
                    val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, decodeOpts)
                    } ?: return@runCatching null
                    val bounded = ImageImportProcessor.boundBitmapPreservingAspect(decoded)
                    if (bounded !== decoded && !decoded.isRecycled) decoded.recycle()
                    val presetOut = ImageImportProcessor.applyPreset(bounded, preset)
                    if (presetOut !== bounded && !bounded.isRecycled) bounded.recycle()
                    presetOut
                }.getOrNull()
            } ?: run {
                showHud("Gagal membuka gambar")
                return@launch
            }
            val rawName = queryDisplayName(context, uri) ?: "untitled.jpg"
            val doc = KromaDocument(
                id = java.util.UUID.randomUUID().toString(),
                name = rawName.take(32).ifBlank { "untitled.jpg" },
                width = processed.width,
                height = processed.height,
                sourceFormat = "Photo",
                layers = listOf(
                    LayerNode(
                        name = when (preset) {
                            ImageImportPreset.ORIGINAL -> "Foto Utama"
                            ImageImportPreset.EXTRACT_LINE_ART -> "Garis Ekstrak"
                            ImageImportPreset.REMOVE_BACKGROUND -> "Subjek (Tanpa Latar)"
                        },
                        kind = LayerKind.RASTER,
                        bitmap = processed,
                        blendMode = BlendMode.NORMAL,
                        opacity = 1f
                    )
                ),
                referenceComposite = processed.copy(Bitmap.Config.ARGB_8888, false)
            )
            activateDocument(doc, markDirty = true, resetHistory = true)
            showHud(
                when (preset) {
                    ImageImportPreset.ORIGINAL -> "Gambar dimuat (${processed.width}×${processed.height})"
                    ImageImportPreset.EXTRACT_LINE_ART -> "Garis diekstrak (${processed.width}×${processed.height})"
                    ImageImportPreset.REMOVE_BACKGROUND -> "Latar dihapus (${processed.width}×${processed.height})"
                }
            )
        }
    }

    /**
     * Imports multiple images at once from the zero-permission Android Photo Picker,
     * automatically creates a brand-new [ProjectGroup], saves all images into it,
     * and opens the first image inside that group so the top-bar Group Gallery tool works immediately.
     */
    fun importMultiplePhotosAsNewGroup(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (uris.size == 1) {
            importPhotoAsNewProject(context, uris.first(), ImageImportPreset.ORIGINAL)
            return
        }
        viewModelScope.launch {
            showHud("Mengimpor ${uris.size} gambar ke grup baru...")
            val existingCount = _uiState.value.projectGroups.size
            val groupPalette = intArrayOf(
                0xFFE86E50.toInt(),
                0xFFE3A84B.toInt(),
                0xFF5CB88A.toInt(),
                0xFF4BA3E3.toInt(),
                0xFF7B93B2.toInt(),
                0xFF9E7BFF.toInt(),
                0xFFE06C9F.toInt()
            )
            val color = groupPalette[existingCount % groupPalette.size]
            val groupName = "Grup ${existingCount + 1}"

            val (groups, createdGroup) = withContext(Dispatchers.IO) {
                ProjectRepository.createGroup(context, groupName, color)
            }
            _uiState.update { it.copy(projectGroups = groups) }

            val importResult = importUrisIntoGroupInternal(context, uris, createdGroup.id)
            val firstDoc = importResult.first
            val latestProjects = importResult.second
            val importedCount = importResult.third

            if (firstDoc == null || importedCount == 0) {
                val (cleanGroups, cleanProjects) = withContext(Dispatchers.IO) {
                    ProjectRepository.deleteGroup(context, createdGroup.id)
                }
                _uiState.update { it.copy(projectGroups = cleanGroups, recentProjects = cleanProjects) }
                showHud("Gagal mengimpor gambar")
                return@launch
            }

            _uiState.update {
                it.copy(
                    recentProjects = latestProjects,
                    activeGroupId = createdGroup.id,
                    groupGalleryOpen = false
                )
            }
            activateDocument(firstDoc, markDirty = false, resetHistory = true)
            showHud("Grup \"${createdGroup.name}\" dibuat ($importedCount gambar)")
        }
    }

    /** Appends one or more picked images directly into an existing [ProjectGroup]. */
    fun importMultiplePhotosIntoGroup(context: Context, uris: List<Uri>, targetGroupId: String) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            showHud("Menambahkan ${uris.size} gambar ke grup...")
            val (_, latestProjects, importedCount) = importUrisIntoGroupInternal(context, uris, targetGroupId)
            if (importedCount == 0) {
                showHud("Gagal menambahkan gambar")
                return@launch
            }
            _uiState.update { it.copy(recentProjects = latestProjects) }
            showHud("$importedCount gambar ditambahkan ke grup")
        }
    }

    private suspend fun importUrisIntoGroupInternal(
        context: Context,
        uris: List<Uri>,
        groupId: String
    ): Triple<KromaDocument?, List<ProjectRecord>, Int> = withContext(Dispatchers.IO) {
        var firstDoc: KromaDocument? = null
        var latestProjects = _uiState.value.recentProjects
        var count = 0
        uris.forEachIndexed { idx, uri ->
            val processed = runCatching {
                val decodeOpts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inScaled = false
                }
                val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return@runCatching null
                val bounded = ImageImportProcessor.boundBitmapPreservingAspect(decoded)
                if (bounded !== decoded && !decoded.isRecycled) decoded.recycle()
                bounded
            }.getOrNull() ?: return@forEachIndexed

            val rawName = queryDisplayName(context, uri) ?: "gambar_${(idx + 1).toString().padStart(2, '0')}.jpg"
            val docId = java.util.UUID.randomUUID().toString()
            val refBmp = processed.copy(Bitmap.Config.ARGB_8888, false)
            val doc = KromaDocument(
                id = docId,
                name = rawName.take(32).ifBlank { "gambar_${(idx + 1).toString().padStart(2, '0')}.jpg" },
                width = processed.width,
                height = processed.height,
                sourceFormat = "Photo",
                layers = listOf(
                    LayerNode(
                        name = "Foto Utama",
                        kind = LayerKind.RASTER,
                        bitmap = processed,
                        blendMode = BlendMode.NORMAL,
                        opacity = 1f
                    )
                ),
                referenceComposite = refBmp
            )
            ProjectRepository.saveSnapshot(context, doc, refBmp)
            latestProjects = ProjectRepository.assignProjectToGroup(context, docId, groupId)
            count++
            if (firstDoc == null) {
                firstDoc = doc
            } else {
                // Free memory right away for non-active imported docs; reload on demand from disk
                if (!processed.isRecycled) processed.recycle()
                if (!refBmp.isRecycled) refBmp.recycle()
            }
        }
        Triple(firstDoc, latestProjects, count)
    }

    /** Routes any real Photoshop file imported via Android Storage Access Framework (zero storage permissions). */
    fun importDocumentUri(context: Context, uri: Uri, openAsNewProject: Boolean = false) {
        viewModelScope.launch {
            val name = queryDisplayName(context, uri) ?: "Imported_Asset"
            val ext = name.substringAfterLast('.', "").lowercase()
            val bytes = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            }
            if (bytes == null || bytes.isEmpty()) {
                showHud("Could not read $name")
                return@launch
            }
            when (ext) {
                "psd", "psb" -> {
                    PsdParser.parse(name, bytes).onSuccess { parsed ->
                        activateDocument(parsed, markDirty = false, resetHistory = true)
                        showHud("Parsed ${parsed.sourceFormat} · ${parsed.layers.size} layers")
                    }.onFailure { err ->
                        showHud("PSD parse error: ${err.message}")
                    }
                }
                "atn" -> {
                    AtnParser.parseAll(name, bytes).onSuccess { rawSets ->
                        val sets = rawSets.map {
                            it.copy(category = LibrarySourceCategory.IMPORTED, folderName = name.substringBeforeLast('.'))
                        }
                        _uiState.update {
                            val nextSets = sets + it.actionSets
                            persistActionsAsync(nextSets)
                            it.copy(
                                actionSets = nextSets,
                                activeActionSetId = sets.first().id,
                                activeTab = DrawerTab.ACTIONS,
                                activeInspector = ActiveInspector.ACTION,
                                drawerExpanded = true,
                                toolPopoverOpen = false
                            )
                        }
                        val totalSteps = sets.sumOf { it.steps.size }
                        val unsup = sets.sumOf { s -> s.steps.count { st -> st.op is ActionOp.UnsupportedAdobeStep } }
                        showHud(
                            if (unsup > 0) "Impor .atn · ${sets.size} action ($totalSteps langkah, $unsup tidak didukung)"
                            else "Impor .atn · ${sets.size} action ($totalSteps langkah)"
                        )
                    }.onFailure { showHud("ATN error: ${it.message}") }
                }
                "json" -> {
                    val raw = String(bytes, Charsets.UTF_8)
                    if (ActionStyleLibraryRepository.looksLikeBrushJson(raw)) {
                        ActionStyleLibraryRepository.deserializeBrushesJson(raw).onSuccess { tips ->
                            _uiState.update { s ->
                                val next = tips + s.brushes
                                persistBrushesAsync(next)
                                val first = tips.first()
                                s.copy(
                                    brushes = next,
                                    activeBrushId = first.id,
                                    activeBrushSizePx = first.diameterPx.coerceIn(1f, 80f),
                                    activeBrushOpacity = first.opacity.coerceIn(0.05f, 1f),
                                    brushHardness = first.hardness.coerceIn(0.05f, 1f),
                                    brushSpacing = first.spacing.coerceIn(0.02f, 1f),
                                    brushScatter = first.scatter.coerceIn(0f, 1f),
                                    activeTab = DrawerTab.ASSETS,
                                    drawerExpanded = true
                                )
                            }
                            showHud("Impor kuas JSON · ${tips.size} kuas")
                        }.onFailure { showHud("Format JSON kuas tidak valid: ${it.message}") }
                    } else {
                        ActionStyleLibraryRepository.deserializeActionsJson(raw).onSuccess { loaded ->
                            val tagged = loaded.map { it.copy(category = LibrarySourceCategory.IMPORTED) }
                            _uiState.update {
                                val nextSets = tagged + it.actionSets
                                persistActionsAsync(nextSets)
                                it.copy(
                                    actionSets = nextSets,
                                    activeActionSetId = tagged.firstOrNull()?.id ?: it.activeActionSetId,
                                    activeTab = DrawerTab.ACTIONS,
                                    activeInspector = ActiveInspector.ACTION,
                                    drawerExpanded = true
                                )
                            }
                            showHud("Impor native · ${tagged.size} action")
                        }.onFailure { showHud("Format JSON tidak valid: ${it.message}") }
                    }
                }
                "asl" -> {
                    AslParser.parseLibrary(name, bytes).onSuccess { rawStyles ->
                        val imported = rawStyles.map {
                            it.copy(
                                category = LibrarySourceCategory.IMPORTED,
                                createdAtMs = System.currentTimeMillis()
                            )
                        }
                        var firstApplied: ImportedLayerStyle? = null
                        var addedCount = 0
                        _uiState.update { s ->
                            val existingByKey = s.importedStyles.associateBy {
                                it.name.trim().lowercase() to it.sourceFile.trim().lowercase()
                            }
                            val mergedNew = mutableListOf<ImportedLayerStyle>()
                            val replacedKeys = mutableSetOf<Pair<String, String>>()
                            imported.forEach { st ->
                                val key = st.name.trim().lowercase() to st.sourceFile.trim().lowercase()
                                val existing = existingByKey[key]
                                if (existing != null) {
                                    replacedKeys.add(key)
                                    val updated = existing.copy(spec = st.spec, category = LibrarySourceCategory.IMPORTED)
                                    mergedNew.add(updated)
                                    if (firstApplied == null) firstApplied = updated
                                } else {
                                    mergedNew.add(st)
                                    addedCount++
                                    if (firstApplied == null) firstApplied = st
                                }
                            }
                            val remaining = s.importedStyles.filterNot {
                                (it.name.trim().lowercase() to it.sourceFile.trim().lowercase()) in replacedKeys
                            }
                            val nextStyles = mergedNew + remaining
                            persistStylesAsync(nextStyles)
                            s.copy(
                                importedStyles = nextStyles,
                                activeTab = DrawerTab.STYLES,
                                activeInspector = ActiveInspector.STYLE,
                                drawerExpanded = true,
                                toolPopoverOpen = false
                            )
                        }
                        firstApplied?.let { applyImportedStyle(it) }
                        showHud(
                            if (addedCount > 0) "Impor .asl · $addedCount gaya baru tersimpan permanen"
                            else "Impor .asl · ${imported.size} gaya diperbarui & tersimpan"
                        )
                    }.onFailure { showHud("ASL error: ${it.message}") }
                }
                "abr" -> {
                    AbrParser.parse(name, bytes).onSuccess { tips ->
                        _uiState.update {
                            val next = tips + it.brushes
                            persistBrushesAsync(next)
                            val first = tips.firstOrNull()
                            it.copy(
                                brushes = next,
                                activeBrushId = first?.id ?: it.activeBrushId,
                                activeBrushSizePx = first?.diameterPx?.coerceIn(1f, 80f) ?: it.activeBrushSizePx,
                                activeBrushOpacity = first?.opacity?.coerceIn(0.05f, 1f) ?: it.activeBrushOpacity,
                                brushHardness = first?.hardness?.coerceIn(0.05f, 1f) ?: it.brushHardness,
                                brushSpacing = first?.spacing?.coerceIn(0.02f, 1f) ?: it.brushSpacing,
                                brushScatter = first?.scatter?.coerceIn(0f, 1f) ?: it.brushScatter,
                                activeTab = DrawerTab.ASSETS,
                                drawerExpanded = true
                            )
                        }
                        showHud("Impor .abr · ${tips.size} kuas tersimpan")
                    }.onFailure { showHud("ABR error: ${it.message}") }
                }
                "grd" -> {
                    GrdParser.parse(name, bytes).onSuccess { grads ->
                        _uiState.update {
                            it.copy(gradients = grads + it.gradients, activeTab = DrawerTab.ASSETS, drawerExpanded = true)
                        }
                        showHud("Imported .grd · ${grads.size} ramps")
                    }.onFailure { showHud("GRD error: ${it.message}") }
                }
                "pat" -> {
                    PatParser.parse(name, bytes).onSuccess { pats ->
                        _uiState.update {
                            it.copy(patterns = pats + it.patterns, activeTab = DrawerTab.ASSETS, drawerExpanded = true)
                        }
                        showHud("Imported .pat · ${pats.size} tiles")
                    }.onFailure { showHud("PAT error: ${it.message}") }
                }
                "cube" -> {
                    CubeLutParser.parse(name, bytes).onSuccess { lut ->
                        _uiState.update { it.copy(luts = listOf(lut) + it.luts) }
                        updateActiveAdjustment(recordUndo = true) { it.copy(lutId = lut.id, lutIntensity = 0.78f) }
                        showHud("Applied 3D LUT · ${lut.size}³")
                    }.onFailure { showHud("LUT error: ${it.message}") }
                }
                else -> {
                    if (openAsNewProject) importPhotoAsNewProject(context, uri)
                    else importPhotoUriAsLayer(context, uri, name)
                }
            }
        }
    }

    /** Zero-permission Android Photo Picker layer import with automatic Touch Placement Mode. */
    fun importPhotoUriAsLayer(context: Context, uri: Uri, forcedName: String? = null) {
        viewModelScope.launch {
            val state = _uiState.value
            val currentDoc = state.document ?: return@launch
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    val decodeOpts = BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                        inScaled = false
                    }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, decodeOpts)
                    }
                }.getOrNull()
            } ?: run {
                showHud("Gagal membuka gambar")
                return@launch
            }
            val bounded = withContext(Dispatchers.Default) {
                val scaled = ImageImportProcessor.boundBitmapPreservingAspect(bmp)
                if (scaled !== bmp && !bmp.isRecycled) bmp.recycle()
                scaled
            }

            val layerName = forcedName ?: queryDisplayName(context, uri) ?: "Imported_Plate.png"
            val newLayer = LayerNode(
                name = layerName.take(28),
                kind = LayerKind.RASTER,
                bitmap = Bitmap.createBitmap(currentDoc.width, currentDoc.height, Bitmap.Config.ARGB_8888),
                blendMode = BlendMode.NORMAL,
                opacity = 1f
            )
            val selectedId = state.selectedLayerId
            mutateDocument(recordUndo = true, immediate = true) { doc ->
                val idx = doc.layers.indexOfFirst { it.id == selectedId }
                val next = doc.layers.toMutableList()
                if (idx >= 0) next.add(idx + 1, newLayer) else next.add(newLayer)
                doc.copy(layers = next)
            }
            _uiState.update {
                it.copy(
                    selectedLayerId = newLayer.id,
                    activeTab = DrawerTab.LAYERS,
                    drawerExpanded = true,
                    placementState = PlacementState(
                        layerId = newLayer.id,
                        bitmap = bounded,
                        txNorm = 0f,
                        tyNorm = 0f,
                        scale = 0.82f,
                        rotationDeg = 0f
                    )
                )
            }
            showHud("Geser / cubit / putar · tekan Selesai")
        }
    }

    fun updatePlacement(txNorm: Float, tyNorm: Float, scale: Float, rotationDeg: Float) {
        _uiState.update { s ->
            val pl = s.placementState ?: return@update s
            s.copy(
                placementState = pl.copy(
                    txNorm = txNorm.coerceIn(-0.8f, 0.8f),
                    tyNorm = tyNorm.coerceIn(-0.8f, 0.8f),
                    scale = scale.coerceIn(0.15f, 6.0f),
                    rotationDeg = rotationDeg
                )
            )
        }
    }

    fun cancelPlacement() {
        val state = _uiState.value
        val pl = state.placementState ?: return
        val doc = state.document
        if (doc != null) {
            val nextLayers = doc.layers.filterNot { it.id == pl.layerId }
            val nextDoc = doc.copy(layers = nextLayers)
            syncDocInState(nextDoc, markDirty = true) { s ->
                s.copy(
                    placementState = null,
                    selectedLayerId = nextLayers.lastOrNull()?.id
                )
            }
            scheduleRender(nextDoc, immediate = true)
        } else {
            _uiState.update { it.copy(placementState = null) }
        }
        showHud("Penempatan dibatalkan")
    }

    fun commitPlacement() {
        val state = _uiState.value
        val pl = state.placementState ?: return
        val doc = state.document ?: return
        viewModelScope.launch {
            val baked = withContext(Dispatchers.Default) {
                val out = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                val src = pl.bitmap
                if (!src.isRecycled && src.width > 0 && src.height > 0) {
                    val imgAspect = src.width.toFloat() / src.height.toFloat().coerceAtLeast(1f)
                    val baseW = minOf(doc.width.toFloat(), doc.height.toFloat() * imgAspect)
                    val baseH = baseW / imgAspect
                    val uniformScale = (baseW / src.width.toFloat()) * pl.scale
                    val cx = doc.width * 0.5f + pl.txNorm * doc.width
                    val cy = doc.height * 0.5f + pl.tyNorm * doc.height

                    val matrix = android.graphics.Matrix().apply {
                        postTranslate(-src.width * 0.5f, -src.height * 0.5f)
                        postScale(uniformScale, uniformScale)
                        postRotate(pl.rotationDeg)
                        postTranslate(cx, cy)
                    }
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(src, matrix, paint)
                }
                out
            }
            val nextLayers = doc.layers.map { l ->
                if (l.id == pl.layerId) l.copy(bitmap = baked) else l
            }
            val nextDoc = doc.copy(layers = nextLayers)
            syncDocInState(nextDoc, markDirty = true) { s ->
                s.copy(placementState = null, selectedLayerId = pl.layerId)
            }
            scheduleRender(nextDoc, immediate = true)
            showHud("Gambar ditempatkan")
        }
    }

    fun exportToUri(context: Context, uri: Uri, format: ExportFormat, targetDocId: String? = null) {
        viewModelScope.launch {
            val state = _uiState.value
            val doc = if (targetDocId != null) {
                state.openDocuments.firstOrNull { it.id == targetDocId } ?: state.document
            } else {
                state.document
            } ?: return@launch
            val lutMap = state.luts.associateBy { it.id }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val exportMaxDim = maxOf(doc.width, doc.height).coerceIn(1, 8192)
                    val full = CompositorEngine.composite(
                        doc = doc,
                        lutCatalog = lutMap,
                        maxDim = exportMaxDim,
                        showFallbackWireframe = false,
                        maxPixels = Long.MAX_VALUE
                    )
                    try {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            val wrote = when (format) {
                                ExportFormat.PNG -> PsdExporter.writePng(full, out)
                                ExportFormat.JPG -> PsdExporter.writeJpg(full, out)
                                ExportFormat.WEBP -> PsdExporter.writeWebp(full, out)
                                ExportFormat.PDF -> PsdExporter.writePdf(full, out)
                                ExportFormat.GIF -> PsdExporter.writeGif(full, out)
                                ExportFormat.PSD -> {
                                    PsdExporter.writeLayeredPsdV1(doc, full, out)
                                    true
                                }
                            }
                            out.flush()
                            wrote
                        } ?: false
                    } finally {
                        if (!full.isRecycled) full.recycle()
                    }
                }.getOrDefault(false)
            }
            if (ok) {
                _uiState.update { s -> s.copy(dirtyFlags = s.dirtyFlags + (doc.id to false)) }
            }
            showHud(if (ok) "Tersimpan sebagai ${format.label}" else "Gagal menyimpan ${format.label}")
        }
    }

    fun showHud(message: String) {
        hudJob?.cancel()
        _uiState.update { it.copy(hudMessage = message) }
        hudJob = viewModelScope.launch {
            delay(2200L)
            _uiState.update { it.copy(hudMessage = null) }
        }
    }

    fun installFontUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                FontRepository.importFontFromUri(context, uri)
            }
            result.onSuccess { rec ->
                _uiState.update { s ->
                    val nextFonts = listOf(rec) + s.customFonts.filterNot { it.id == rec.id }
                    val nextEditor = s.activeTextEditor?.copy(
                        customFontId = rec.id,
                        customFontName = rec.name
                    )
                    s.copy(
                        customFonts = nextFonts,
                        activeTextEditor = nextEditor,
                        lastUsedCustomFontId = rec.id,
                        lastUsedCustomFontName = rec.name
                    )
                }
                autoLinkInstalledFontToStyles(rec)
                val st = _uiState.value
                persistLastUsedFont(st.lastUsedFontOption, rec.id, rec.name, st.lastUsedFontWeight, st.lastUsedBold, st.lastUsedItalic)
                showHud("Fon dipasang: ${rec.name}")
            }.onFailure { err ->
                showHud(err.message ?: "Gagal memasang fon")
            }
        }
    }

    fun deleteCustomFont(context: Context, record: CustomFontRecord) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                FontRepository.deleteFont(context, record.id)
            }
            var clearedLastUsed = false
            _uiState.update { s ->
                val nextEditor = s.activeTextEditor?.let { ed ->
                    if (ed.customFontId == record.id) {
                        ed.copy(customFontId = null, customFontName = null)
                    } else {
                        ed
                    }
                }
                val clearLast = s.lastUsedCustomFontId == record.id
                if (clearLast) clearedLastUsed = true
                s.copy(
                    customFonts = updated,
                    activeTextEditor = nextEditor,
                    lastUsedCustomFontId = if (clearLast) null else s.lastUsedCustomFontId,
                    lastUsedCustomFontName = if (clearLast) null else s.lastUsedCustomFontName
                )
            }
            if (clearedLastUsed) {
                val st = _uiState.value
                persistLastUsedFont(st.lastUsedFontOption, null, null, st.lastUsedFontWeight, st.lastUsedBold, st.lastUsedItalic)
            }
            showHud("Fon dihapus: ${record.name}")
        }
    }

    fun searchGoogleFonts(query: String) {
        val q = query.trim()
        if (q.length < 2) {
            _uiState.update {
                it.copy(googleFontResults = emptyList(), googleFontSearching = false, googleFontError = null)
            }
            return
        }
        _uiState.update { it.copy(googleFontSearching = true, googleFontError = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                FontRepository.searchGoogleFonts(q)
            }
            result.onSuccess { list ->
                _uiState.update {
                    it.copy(googleFontResults = list, googleFontSearching = false, googleFontError = null)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        googleFontResults = emptyList(),
                        googleFontSearching = false,
                        googleFontError = err.message ?: "Gagal menghubungi Google Fonts"
                    )
                }
            }
        }
    }

    fun installGoogleFont(context: Context, family: String) {
        _uiState.update { it.copy(googleFontInstallingFamily = family, googleFontError = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                FontRepository.downloadAndInstallGoogleFont(context, family)
            }
            result.onSuccess { rec ->
                _uiState.update { s ->
                    val nextFonts = listOf(rec) + s.customFonts.filterNot { it.id == rec.id }
                    val nextEditor = s.activeTextEditor?.copy(
                        customFontId = rec.id,
                        customFontName = rec.name
                    )
                    s.copy(
                        customFonts = nextFonts,
                        activeTextEditor = nextEditor,
                        lastUsedCustomFontId = rec.id,
                        lastUsedCustomFontName = rec.name,
                        googleFontInstallingFamily = null,
                        googleFontError = null
                    )
                }
                autoLinkInstalledFontToStyles(rec)
                val st = _uiState.value
                persistLastUsedFont(st.lastUsedFontOption, rec.id, rec.name, st.lastUsedFontWeight, st.lastUsedBold, st.lastUsedItalic)
                showHud("Fon terpasang: ${rec.name}")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        googleFontInstallingFamily = null,
                        googleFontError = err.message ?: "Gagal mengunduh fon $family"
                    )
                }
                showHud(err.message ?: "Gagal mengunduh fon")
            }
        }
    }

    // --- Canvas Appearance, Zoom Commands & Guides ---
    fun sendZoomCommand(action: ZoomAction, customPercent: Float = 100f) {
        _uiState.update { it.copy(zoomCommand = ZoomCommandEvent(action = action, customPercent = customPercent)) }
    }

    fun updateCanvasAppearance(transform: (CanvasAppearanceSettings) -> CanvasAppearanceSettings) {
        var nextAppearance: CanvasAppearanceSettings? = null
        _uiState.update {
            val next = transform(it.canvasAppearance)
            nextAppearance = next
            it.copy(canvasAppearance = next)
        }
        nextAppearance?.let { app ->
            getApplication<Application>().getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(PREF_WORKSPACE_COLOR, app.workspaceColor)
                .putBoolean(PREF_SHOW_BORDER, app.showBorder)
                .putBoolean(PREF_SHOW_SHADOW, app.showShadow)
                .putBoolean(PREF_SHOW_RULER, app.showRuler)
                .putBoolean(PREF_SHOW_GRID, app.showGrid)
                .putInt(PREF_GRID_SIZE_PX, app.gridSizePx)
                .putBoolean(PREF_SNAP_TO_GRID, app.snapToGrid)
                .putBoolean(PREF_SHOW_CENTER_GUIDE, app.showCenterGuide)
                .apply()
        }
    }

    fun toggleCanvasSettingsSheet(open: Boolean? = null) {
        _uiState.update { it.copy(showCanvasSettingsSheet = open ?: !it.showCanvasSettingsSheet) }
    }

    fun toggleAppSettingsSheet(open: Boolean? = null) {
        _uiState.update { it.copy(showAppSettingsSheet = open ?: !it.showAppSettingsSheet) }
    }

    // -------------------------------------------------------------------------
    // Customizable Tools Visibility (Settings / Preferences, instant + persisted)
    // -------------------------------------------------------------------------

    private fun persistToolVisibility(config: ToolVisibilityConfig) {
        getApplication<Application>().getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(PREF_HIDDEN_TOOLS, config.encodeHiddenTools())
            .putStringSet(PREF_HIDDEN_ACTIONS, config.encodeHiddenActions())
            .putString(PREF_TOP_BAR_ORDER, config.encodeTopBarOrder())
            .putString(PREF_BOTTOM_BAR_ORDER, config.encodeBottomBarOrder())
            .putString(PREF_LEFT_BAR_ORDER, config.encodeLeftBarOrder())
            .putString(PREF_RIGHT_BAR_ORDER, config.encodeRightBarOrder())
            .apply()
    }

    fun moveToolbarEntry(entry: ToolbarEntry, delta: Int) {
        val next = _uiState.value.toolVisibility.moveEntry(entry, delta)
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
    }

    fun moveToolbarEntryToBar(entry: ToolbarEntry, targetBar: ToolbarBar) {
        val next = _uiState.value.toolVisibility.moveEntryToBar(entry, targetBar)
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud("${entry.label} dipindah ke ${targetBar.label}")
    }

    fun unpinToolbarTool(tool: CanvasTool) {
        val next = _uiState.value.toolVisibility.unpinTool(tool)
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud("${tool.label} dilepas dari toolbar")
    }

    fun resetToolbarOrder() {
        val next = _uiState.value.toolVisibility.resetBarOrder()
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud("Posisi toolbar atas & bawah dikembalikan ke awal")
    }

    fun setToolVisible(tool: CanvasTool, visible: Boolean) {
        val next = _uiState.value.toolVisibility.setToolVisible(tool, visible)
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud(if (visible) "${tool.label} ditampilkan" else "${tool.label} disembunyikan")
    }

    fun setQuickActionVisible(action: StudioQuickAction, visible: Boolean) {
        val next = _uiState.value.toolVisibility.setActionVisible(action, visible)
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud(if (visible) "${action.label} ditampilkan" else "${action.label} disembunyikan")
    }

    fun showAllTools() {
        val next = _uiState.value.toolVisibility.showAll()
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud("Semua alat ditampilkan")
    }

    fun hideAllTools() {
        val next = _uiState.value.toolVisibility.hideAll()
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud("Semua alat disembunyikan")
    }

    fun resetToolVisibilityToDefault() {
        val next = _uiState.value.toolVisibility.resetToDefault()
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud("Visibilitas & posisi alat dikembalikan ke default")
    }

    fun resetStudioLayout() {
        val nextVisibility = ToolVisibilityConfig.DEFAULT
        persistToolVisibility(nextVisibility)
        _uiState.update { s ->
            s.copy(
                toolVisibility = nextVisibility,
                activeTool = CanvasTool.PAN,
                activeTab = DrawerTab.LAYERS,
                activeInspector = ActiveInspector.NONE,
                drawerExpanded = true,
                drawerTall = false,
                toolPopoverOpen = false,
                colorPickerOpen = false,
                brushPickerOpen = false,
                rulerPopoverOpen = false,
                compareSplitEnabled = false,
                zoomCommand = ZoomCommandEvent(action = ZoomAction.FIT_SCREEN, customPercent = 100f)
            )
        }
        showHud("Tata letak awal dipulihkan")
    }

    fun toggleRulerPopover(open: Boolean? = null) {
        _uiState.update { s ->
            val next = open ?: !s.rulerPopoverOpen
            s.copy(
                rulerPopoverOpen = next,
                toolPopoverOpen = if (next) false else s.toolPopoverOpen,
                colorPickerOpen = if (next) false else s.colorPickerOpen,
                brushPickerOpen = if (next) false else s.brushPickerOpen
            )
        }
    }

    fun updateDrawingRuler(transform: (DrawingRulerState) -> DrawingRulerState) {
        var nextRuler: DrawingRulerState? = null
        _uiState.update { s ->
            val next = transform(s.drawingRuler)
            nextRuler = next
            s.copy(drawingRuler = next)
        }
        nextRuler?.let { r ->
            getApplication<Application>().getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(PREF_RULER_COLOR, r.rulerColor)
                .putInt(PREF_SYMMETRY_COLOR, r.symmetryColor)
                .putFloat(PREF_RULER_SPACING_PX, r.spacingPx)
                .apply()
        }
    }

    fun addStraightRulerPreset() {
        _uiState.update { s ->
            val r = s.drawingRuler
            val idx = r.savedStraightRulers.size + 1
            val preset = RulerGuidePreset(
                id = java.util.UUID.randomUUID().toString(),
                name = "Lurus $idx",
                centerNormX = r.centerNormX,
                centerNormY = r.centerNormY,
                angleDeg = r.angleDeg
            )
            s.copy(
                drawingRuler = r.copy(
                    type = DrawingRulerType.STRAIGHT,
                    savedStraightRulers = r.savedStraightRulers + preset,
                    selectedPresetId = preset.id
                )
            )
        }
        showHud("Penggaris lurus ditambahkan")
    }

    fun selectStraightRulerPreset(preset: RulerGuidePreset) {
        _uiState.update { s ->
            s.copy(
                drawingRuler = s.drawingRuler.copy(
                    type = DrawingRulerType.STRAIGHT,
                    centerNormX = preset.centerNormX,
                    centerNormY = preset.centerNormY,
                    angleDeg = preset.angleDeg,
                    selectedPresetId = preset.id
                )
            )
        }
    }

    fun deleteSelectedStraightRulerPreset() {
        _uiState.update { s ->
            val r = s.drawingRuler
            val targetId = r.selectedPresetId ?: r.savedStraightRulers.lastOrNull()?.id ?: return@update s
            val nextList = r.savedStraightRulers.filterNot { it.id == targetId }
            s.copy(
                drawingRuler = r.copy(
                    savedStraightRulers = nextList,
                    selectedPresetId = nextList.lastOrNull()?.id
                )
            )
        }
        showHud("Penggaris lurus dihapus")
    }

    fun resetCoachMarks() {
        com.example.ui.components.CoachMarkPreferences(getApplication()).resetAll()
        _uiState.update { it.copy(coachResetToken = it.coachResetToken + 1) }
        showHud("Tips panduan akan ditampilkan ulang di editor")
    }

    fun addHorizontalGuide(normY: Float = 0.5f) {
        val clamped = normY.coerceIn(0.02f, 0.98f)
        _uiState.update { s ->
            s.copy(canvasAppearance = s.canvasAppearance.copy(horizontalGuidesNorm = s.canvasAppearance.horizontalGuidesNorm + clamped))
        }
        showHud("Guide horizontal ditambahkan")
    }

    fun addVerticalGuide(normX: Float = 0.5f) {
        val clamped = normX.coerceIn(0.02f, 0.98f)
        _uiState.update { s ->
            s.copy(canvasAppearance = s.canvasAppearance.copy(verticalGuidesNorm = s.canvasAppearance.verticalGuidesNorm + clamped))
        }
        showHud("Guide vertikal ditambahkan")
    }

    fun clearGuides() {
        _uiState.update { s ->
            s.copy(canvasAppearance = s.canvasAppearance.copy(horizontalGuidesNorm = emptyList(), verticalGuidesNorm = emptyList()))
        }
        showHud("Semua guide dibersihkan")
    }

    // --- History / Transform Dialog toggles ---
    fun toggleHistorySheet(open: Boolean? = null) {
        _uiState.update { it.copy(showHistorySheet = open ?: !it.showHistorySheet) }
    }

    fun toggleTransformDialog(open: Boolean? = null) {
        _uiState.update { it.copy(showTransformDialog = open ?: !it.showTransformDialog) }
    }

    // --- 4-Corner Free Distort / Perspective / Skew Transform (Phase 4) ---
    fun startQuadTransform() {
        val state = _uiState.value
        val doc = state.document ?: return
        val layer = doc.layers.firstOrNull { it.id == state.selectedLayerId && it.kind == LayerKind.RASTER }
            ?: run {
                showHud("Pilih layer raster untuk Transform 4-Sudut")
                return
            }
        val bmp = layer.bitmap?.takeIf { !it.isRecycled } ?: run {
            showHud("Layer terpilih belum memiliki gambar raster")
            return
        }
        val lutMap = state.luts.associateBy { it.id }

        viewModelScope.launch {
            val bgWithoutLayer = withContext(Dispatchers.Default) {
                CompositorEngine.composite(
                    doc = doc,
                    lutCatalog = lutMap,
                    maxDim = maxOf(doc.width, doc.height).coerceAtMost(adaptiveBudget.previewMaxDimHq),
                    showFallbackWireframe = false,
                    excludedLayerIds = setOf(layer.id),
                    maxPixels = adaptiveBudget.previewMaxPixelsHq
                )
            }
            _uiState.update { s ->
                s.copy(
                    drawerExpanded = false,
                    activeInspector = ActiveInspector.NONE,
                    toolPopoverOpen = false,
                    showTransformDialog = false,
                    renderedPreview = bgWithoutLayer,
                    quadTransform = QuadTransformState(
                        active = true,
                        targetLayerId = layer.id,
                        targetLayerName = layer.name,
                        mode = QuadTransformMode.DISTORT,
                        corners = QuadCornersNorm.full()
                    ),
                    quadTransformPreviewBitmap = bmp
                )
            }
            showHud("Tarik 4 sudut untuk mengatur ${layer.name}")
        }
    }

    fun selectQuadTransformMode(mode: QuadTransformMode) {
        _uiState.update { s ->
            s.copy(quadTransform = s.quadTransform.copy(mode = mode))
        }
        showHud("Mode: ${mode.label}")
    }

    fun updateQuadTransformCorners(corners: QuadCornersNorm) {
        _uiState.update { s ->
            if (!s.quadTransform.active) s
            else s.copy(quadTransform = s.quadTransform.copy(corners = corners))
        }
    }

    fun resetQuadTransform() {
        _uiState.update { s ->
            s.copy(quadTransform = s.quadTransform.copy(corners = QuadCornersNorm.full()))
        }
    }

    fun cancelQuadTransform() {
        val doc = _uiState.value.document
        _uiState.update { s ->
            s.copy(
                quadTransform = QuadTransformState(),
                quadTransformPreviewBitmap = null
            )
        }
        if (doc != null) scheduleRender(doc, immediate = true)
        showHud("Transform 4-Sudut dibatalkan")
    }

    fun applyQuadTransform() {
        val state = _uiState.value
        val doc = state.document ?: return
        val qt = state.quadTransform
        if (!qt.active) return
        val targetId = qt.targetLayerId ?: return
        val targetIdx = doc.layers.indexOfFirst { it.id == targetId }
        if (targetIdx < 0) {
            cancelQuadTransform()
            return
        }
        val targetLayer = doc.layers[targetIdx]
        val srcBmp = targetLayer.bitmap?.takeIf { !it.isRecycled } ?: run {
            cancelQuadTransform()
            return
        }

        if (qt.corners.isIdentity()) {
            cancelQuadTransform()
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isRendering = true) }
            pushHistory(doc, "Transform ${qt.mode.label}")
            val warped = withContext(Dispatchers.Default) {
                PerspectiveTransformEngine.warpBitmap(
                    source = srcBmp,
                    dstCorners = qt.corners,
                    outputWidth = srcBmp.width,
                    outputHeight = srcBmp.height
                )
            }
            val nextLayers = doc.layers.toMutableList()
            nextLayers[targetIdx] = targetLayer.copy(bitmap = warped)
            val nextDoc = doc.copy(layers = nextLayers)
            syncDocInState(nextDoc, markDirty = true) { s ->
                s.copy(
                    quadTransform = QuadTransformState(),
                    quadTransformPreviewBitmap = null
                )
            }
            scheduleRender(nextDoc, immediate = true)
            showHud("Transform ${qt.mode.label} diterapkan · ${targetLayer.name}")
        }
    }

    // --- Color FG/BG & Brush Dynamics ---
    fun swapColors() {
        _uiState.update { s ->
            s.copy(
                activeBrushColor = s.secondaryColor,
                previousBrushColor = s.activeBrushColor,
                secondaryColor = s.activeBrushColor
            )
        }
        showHud("Warna depan/belakang ditukar")
    }

    fun resetDefaultColors() {
        _uiState.update { s ->
            s.copy(activeBrushColor = Color.BLACK, secondaryColor = Color.WHITE, previousBrushColor = s.activeBrushColor)
        }
        showHud("Warna reset: Hitam / Putih")
    }

    fun updateBrushHardness(v: Float) {
        val clamped = v.coerceIn(0.05f, 1f)
        _uiState.update { s ->
            val updated = s.brushes.map { if (it.id == s.activeBrushId) it.copy(hardness = clamped) else it }
            persistBrushesAsync(updated)
            s.copy(brushHardness = clamped, brushes = updated)
        }
    }
    fun updateBrushFlow(v: Float) { _uiState.update { it.copy(brushFlow = v.coerceIn(0.05f, 1f)) } }
    fun updateBrushSpacing(v: Float) {
        val clamped = v.coerceIn(0.02f, 1f)
        _uiState.update { s ->
            val updated = s.brushes.map { if (it.id == s.activeBrushId) it.copy(spacing = clamped) else it }
            persistBrushesAsync(updated)
            s.copy(brushSpacing = clamped, brushes = updated)
        }
    }

    // --- Selection Operations ---
    fun setSelection(sel: CanvasSelection?) {
        _uiState.update { it.copy(selectionState = sel) }
    }

    fun selectAll() {
        _uiState.update { it.copy(selectionState = CanvasSelection(shape = SelectionShape.ALL)) }
        recordActionIfActive("Select All", "setd", ActionOp.SelectOp(SelectionShape.ALL, clear = false), "All")
        showHud("Semua area dipilih")
    }

    fun deselect() {
        _uiState.update { it.copy(selectionState = null, removeMaskPoints = emptyList()) }
        recordActionIfActive("Deselect", "setd", ActionOp.SelectOp(SelectionShape.ALL, clear = true), "None")
        showHud("Seleksi dibatalkan")
    }

    fun invertSelection() {
        val cur = _uiState.value.selectionState ?: CanvasSelection(shape = SelectionShape.ALL)
        _uiState.update { it.copy(selectionState = cur.copy(inverted = !cur.inverted)) }
        showHud("Seleksi dibalik")
    }

    fun expandSelection(deltaPx: Float) {
        val cur = _uiState.value.selectionState ?: return
        _uiState.update { it.copy(selectionState = cur.copy(expandPx = (cur.expandPx + deltaPx).coerceIn(-80f, 120f))) }
        showHud(if (deltaPx >= 0) "Seleksi diperluas" else "Seleksi diperkecil")
    }

    // --- Advanced Layer Management ---
    fun updateLayerSearchQuery(q: String) {
        _uiState.update { it.copy(layerSearchQuery = q) }
    }

    fun renameLayer(layerId: String, newName: String) {
        val clean = newName.trim().ifBlank { return }
        val doc = _uiState.value.document ?: return
        pushHistory(doc, "Ganti nama layer")
        val next = doc.copy(layers = doc.layers.map { if (it.id == layerId) it.copy(name = clean) else it })
        syncDocInState(next, markDirty = true)
        recordActionIfActive("Rename Layer", "setd", ActionOp.RenameLayer(clean), clean)
        showHud("Nama diubah: $clean")
    }

    fun toggleLayerLock(layerId: String) {
        val doc = _uiState.value.document ?: return
        pushHistory(doc, "Kunci layer")
        val next = doc.copy(layers = doc.layers.map { if (it.id == layerId) it.copy(locked = !it.locked) else it })
        syncDocInState(next, markDirty = true)
    }

    fun toggleMultiSelectLayer(layerId: String) {
        _uiState.update { s ->
            val cur = s.selectedLayerIds
            val next = if (layerId in cur) cur - layerId else cur + layerId
            s.copy(selectedLayerIds = next)
        }
    }

    fun toggleGroupExpanded(groupId: String) {
        mutateDocument(recordUndo = false, immediate = false) { d ->
            d.copy(layers = d.layers.map { if (it.id == groupId) it.copy(expanded = !it.expanded) else it })
        }
    }

    fun groupSelectedLayers() {
        val state = _uiState.value
        val doc = state.document ?: return
        val targets = state.selectedLayerIds.ifEmpty {
            listOfNotNull(state.selectedLayerId).toSet()
        }
        if (targets.isEmpty()) return
        val groupNode = LayerNode(
            name = "Grup ${doc.layers.count { it.kind == LayerKind.GROUP } + 1}",
            kind = LayerKind.GROUP,
            expanded = true
        )
        pushHistory(doc, "Grup layer")
        val insertIdx = (doc.layers.indexOfLast { it.id in targets } + 1).coerceIn(0, doc.layers.size)
        val updated = doc.layers.map { if (it.id in targets) it.copy(parentId = groupNode.id) else it }.toMutableList()
        updated.add(insertIdx.coerceIn(0, updated.size), groupNode)
        val next = doc.copy(layers = updated)
        syncDocInState(next, markDirty = true) {
            it.copy(selectedLayerId = groupNode.id, selectedLayerIds = emptySet())
        }
        scheduleRender(next, immediate = true)
        showHud("Grup dibuat (${targets.size} layer)")
    }

    fun ungroupLayer(groupId: String) {
        val doc = _uiState.value.document ?: return
        val group = doc.layers.firstOrNull { it.id == groupId && it.kind == LayerKind.GROUP } ?: return
        pushHistory(doc, "Buka grup")
        val next = doc.copy(
            layers = doc.layers
                .filterNot { it.id == groupId }
                .map { if (it.parentId == groupId) it.copy(parentId = group.parentId) else it }
        )
        syncDocInState(next, markDirty = true) {
            it.copy(selectedLayerId = next.layers.lastOrNull()?.id)
        }
        scheduleRender(next, immediate = true)
        showHud("Grup dilepas")
    }

    fun mergeVisibleLayers() {
        val state = _uiState.value
        val doc = state.document ?: return
        viewModelScope.launch {
            val lutMap = state.luts.associateBy { it.id }
            val merged = withContext(Dispatchers.Default) {
                CompositorEngine.composite(
                    doc = doc,
                    lutCatalog = lutMap,
                    maxDim = maxOf(doc.width, doc.height).coerceAtLeast(1),
                    showFallbackWireframe = false,
                    maxPixels = Long.MAX_VALUE
                )
            }
            pushHistory(doc, "Gabung visible")
            val hidden = doc.layers.filter { !it.visible && it.kind != LayerKind.GROUP }
            val mergedNode = LayerNode(name = "Gabungan Visible", kind = LayerKind.RASTER, bitmap = merged)
            val next = doc.copy(layers = hidden + mergedNode)
            syncDocInState(next, markDirty = true) { it.copy(selectedLayerId = mergedNode.id) }
            scheduleRender(next, immediate = true)
            showHud("Layer visible digabung")
        }
    }

    fun flattenImage() {
        val state = _uiState.value
        val doc = state.document ?: return
        viewModelScope.launch {
            val lutMap = state.luts.associateBy { it.id }
            val flat = withContext(Dispatchers.Default) {
                CompositorEngine.composite(
                    doc = doc,
                    lutCatalog = lutMap,
                    maxDim = maxOf(doc.width, doc.height).coerceAtLeast(1),
                    showFallbackWireframe = false,
                    maxPixels = Long.MAX_VALUE
                )
            }
            pushHistory(doc, "Flatten gambar")
            val flatNode = LayerNode(name = "Background", kind = LayerKind.RASTER, bitmap = flat)
            val next = doc.copy(layers = listOf(flatNode))
            syncDocInState(next, markDirty = true) { it.copy(selectedLayerId = flatNode.id, selectedLayerIds = emptySet()) }
            scheduleRender(next, immediate = true)
            showHud("Gambar diratakan (Flatten)")
        }
    }

    fun copyLayer(layerId: String) {
        val layer = _uiState.value.document?.layers?.firstOrNull { it.id == layerId } ?: return
        val cloned = layer.copy(
            bitmap = layer.bitmap?.let { if (!it.isRecycled) it.copy(Bitmap.Config.ARGB_8888, true) else null }
        )
        _uiState.update { it.copy(layerClipboard = cloned) }
        showHud("Layer disalin: ${layer.name}")
    }

    fun pasteLayer() {
        val clip = _uiState.value.layerClipboard ?: run {
            showHud("Clipboard layer kosong")
            return
        }
        val doc = _uiState.value.document ?: return
        val copy = clip.copy(
            id = java.util.UUID.randomUUID().toString(),
            name = "${clip.name} Copy",
            bitmap = clip.bitmap?.let { if (!it.isRecycled) it.copy(Bitmap.Config.ARGB_8888, true) else null }
        )
        pushHistory(doc, "Tempel layer")
        val next = doc.copy(layers = doc.layers + copy)
        syncDocInState(next, markDirty = true) { it.copy(selectedLayerId = copy.id) }
        scheduleRender(next, immediate = true)
        showHud("Layer ditempel")
    }

    fun clearLayer(layerId: String) {
        val doc = _uiState.value.document ?: return
        val target = doc.layers.firstOrNull { it.id == layerId } ?: return
        if (target.locked) {
            showHud("Layer terkunci")
            return
        }
        val sel = _uiState.value.selectionState
        pushHistory(doc, "Bersihkan layer")
        val nextLayers = doc.layers.map { l ->
            if (l.id != layerId) l
            else if (sel != null && l.bitmap != null && !l.bitmap.isRecycled) {
                val bmp = l.bitmap.copy(Bitmap.Config.ARGB_8888, true)
                val pixels = IntArray(bmp.width * bmp.height)
                bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                val invW = 1f / bmp.width.coerceAtLeast(1)
                val invH = 1f / bmp.height.coerceAtLeast(1)
                for (y in 0 until bmp.height) {
                    val row = y * bmp.width
                    for (x in 0 until bmp.width) {
                        if (SelectionEngine.contains(sel, x * invW, y * invH, doc.width, doc.height)) {
                            pixels[row + x] = Color.TRANSPARENT
                        }
                    }
                }
                bmp.setPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                l.copy(bitmap = bmp)
            } else {
                l.copy(bitmap = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888))
            }
        }
        val next = doc.copy(layers = nextLayers)
        syncDocInState(next, markDirty = true)
        scheduleRender(next, immediate = true)
        showHud(if (sel != null) "Area seleksi dibersihkan" else "Layer dibersihkan")
    }

    fun updateLayerTransform(
        layerId: String,
        offsetX: Int,
        offsetY: Int,
        scaleX: Float,
        scaleY: Float,
        rotationDeg: Float,
        recordUndo: Boolean = true
    ) {
        val doc = _uiState.value.document ?: return
        val target = doc.layers.firstOrNull { it.id == layerId } ?: return
        if (target.locked) {
            showHud("Layer terkunci")
            return
        }
        if (recordUndo) pushHistory(doc, "Transform layer")
        val next = doc.copy(layers = doc.layers.map { l ->
            if (l.id != layerId) l else l.copy(
                offsetX = offsetX,
                offsetY = offsetY,
                scaleX = scaleX.coerceIn(0.05f, 8f),
                scaleY = scaleY.coerceIn(0.05f, 8f),
                rotationDeg = rotationDeg
            )
        })
        syncDocInState(next, markDirty = true)
        scheduleRender(next, immediate = recordUndo)
        if (recordUndo) {
            recordActionIfActive(
                "Transform Layer",
                "Trnf",
                ActionOp.TransformLayer(offsetX, offsetY, scaleX, scaleY, rotationDeg),
                "${offsetX},${offsetY} · ${rotationDeg.toInt()}°"
            )
        }
    }

    // --- Independent 4-Edge Crop / Canvas Resize & Draw Shape ---
    fun updateCropEdge(edge: CropEdge, deltaNorm: Float) {
        _uiState.update { s ->
            val doc = s.document ?: return@update s
            val minFracW = (32f / doc.width.coerceAtLeast(1)).coerceAtMost(0.5f)
            val minFracH = (32f / doc.height.coerceAtLeast(1)).coerceAtMost(0.5f)
            val maxExpand = 1.5f
            val cur = s.cropFrame
            // Strictly modify ONLY the requested edge — never combine or alter the other 3 edges
            val next = when (edge) {
                CropEdge.TOP -> cur.copy(
                    topNorm = (cur.topNorm + deltaNorm).coerceIn(-maxExpand, cur.bottomNorm - minFracH)
                )
                CropEdge.BOTTOM -> cur.copy(
                    bottomNorm = (cur.bottomNorm + deltaNorm).coerceIn(cur.topNorm + minFracH, 1f + maxExpand)
                )
                CropEdge.LEFT -> cur.copy(
                    leftNorm = (cur.leftNorm + deltaNorm).coerceIn(-maxExpand, cur.rightNorm - minFracW)
                )
                CropEdge.RIGHT -> cur.copy(
                    rightNorm = (cur.rightNorm + deltaNorm).coerceIn(cur.leftNorm + minFracW, 1f + maxExpand)
                )
            }
            s.copy(cropFrame = next)
        }
    }

    fun resetCropFrame() {
        _uiState.update { it.copy(cropFrame = CropFrameState()) }
    }

    fun cancelCropTool() {
        _uiState.update { it.copy(cropFrame = CropFrameState(), activeTool = CanvasTool.PAN) }
    }

    fun applyCropFrame() {
        val state = _uiState.value
        val f = state.cropFrame
        if (!f.isModified()) {
            _uiState.update { it.copy(activeTool = CanvasTool.PAN) }
            showHud("Ukuran kanvas tidak berubah")
            return
        }
        cropDocument(f.leftNorm, f.topNorm, f.rightNorm, f.bottomNorm)
        _uiState.update { it.copy(cropFrame = CropFrameState(), activeTool = CanvasTool.PAN) }
    }

    fun cropDocument(leftNorm: Float, topNorm: Float, rightNorm: Float, bottomNorm: Float) {
        val doc = _uiState.value.document ?: return
        val l = minOf(leftNorm, rightNorm).coerceIn(-1.5f, 2.4f)
        val r = maxOf(leftNorm, rightNorm).coerceIn(l + (32f / doc.width.coerceAtLeast(1)), 2.5f)
        val t = minOf(topNorm, bottomNorm).coerceIn(-1.5f, 2.4f)
        val b = maxOf(topNorm, bottomNorm).coerceIn(t + (32f / doc.height.coerceAtLeast(1)), 2.5f)

        val x0 = (l * doc.width).toInt()
        val y0 = (t * doc.height).toInt()
        val newW = ((r - l) * doc.width).toInt().coerceIn(32, 8192)
        val newH = ((b - t) * doc.height).toInt().coerceIn(32, 8192)

        pushHistory(doc, "Potong/ubah ukuran kanvas")
        val nextLayers = doc.layers.map { layer ->
            val src = layer.bitmap
            val updatedBitmap = if (src == null || src.isRecycled) {
                src
            } else {
                val out = Bitmap.createBitmap(newW, newH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                val dstRect = android.graphics.RectF(
                    -x0.toFloat(),
                    -y0.toFloat(),
                    (doc.width - x0).toFloat(),
                    (doc.height - y0).toFloat()
                )
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(src, null, dstRect, paint)
                out
            }

            val updatedMask = layer.mask?.let { m ->
                val mSrc = m.bitmap
                if (mSrc == null || mSrc.isRecycled) m
                else {
                    val mOut = Bitmap.createBitmap(newW, newH, Bitmap.Config.ARGB_8888)
                    val mc = Canvas(mOut)
                    val dstRect = android.graphics.RectF(
                        -x0.toFloat(),
                        -y0.toFloat(),
                        (doc.width - x0).toFloat(),
                        (doc.height - y0).toFloat()
                    )
                    mc.drawBitmap(mSrc, null, dstRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    m.copy(bitmap = mOut)
                }
            }

            val updatedText = layer.textState?.let { ts ->
                val oldCenterX = ts.centerNormX * doc.width
                val oldCenterY = ts.centerNormY * doc.height
                ts.copy(
                    centerNormX = (oldCenterX - x0) / newW.toFloat(),
                    centerNormY = (oldCenterY - y0) / newH.toFloat(),
                    boxWidthNorm = (ts.boxWidthNorm * doc.width / newW.toFloat()).coerceIn(0.08f, 1.5f),
                    boxHeightNorm = if (ts.boxHeightNorm > 0f) {
                        (ts.boxHeightNorm * doc.height / newH.toFloat()).coerceIn(0.04f, 1.5f)
                    } else 0f
                )
            }

            layer.copy(bitmap = updatedBitmap, mask = updatedMask, textState = updatedText)
        }
        val nextDoc = doc.copy(width = newW, height = newH, layers = nextLayers)
        syncDocInState(nextDoc, markDirty = true)
        scheduleRender(nextDoc, immediate = true)
        sendZoomCommand(ZoomAction.FIT_SCREEN)
        recordActionIfActive("Crop", "Crop", ActionOp.CropNormalized(l, t, r, b), "${newW}×${newH}")
        showHud("Kanvas diperbarui: ${newW}×${newH} px")
    }

    fun floodFillAt(normX: Float, normY: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        val selected = doc.layers.firstOrNull { it.id == state.selectedLayerId }
        if (selected != null && selected.locked) {
            showHud("Layer terkunci")
            return
        }
        val targetRaster = selected?.takeIf { it.kind == LayerKind.RASTER && it.bitmap != null && !it.bitmap.isRecycled }
        val refBmp = state.renderedPreview?.takeIf { !it.isRecycled }
        val fillColor = state.activeBrushColor
        val fillOpacity = state.activeBrushOpacity
        val tolerance = state.selectionTolerance
        val activeSel = state.selectionState

        viewModelScope.launch {
            val baseBmp = if (targetRaster != null && targetRaster.bitmap != null) {
                targetRaster.bitmap
            } else {
                Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
            }
            val filled = withContext(Dispatchers.Default) {
                FloodFillEngine.floodFill(
                    target = baseBmp,
                    normX = normX,
                    normY = normY,
                    fillColor = fillColor,
                    opacity = fillOpacity,
                    tolerance = tolerance,
                    selection = activeSel,
                    referenceForBoundary = if (targetRaster == null) refBmp else null
                )
            }
            pushHistory(doc, "Ember cat")
            val next = if (targetRaster != null) {
                doc.copy(layers = doc.layers.map { if (it.id == targetRaster.id) it.copy(bitmap = filled) else it })
            } else {
                val newLayer = LayerNode(name = "Isi ${doc.layers.size + 1}", kind = LayerKind.RASTER, bitmap = filled)
                doc.copy(layers = doc.layers + newLayer)
            }
            syncDocInState(next, markDirty = true)
            scheduleRender(next, immediate = true)
            showHud("Area diisi warna")
        }
    }

    fun magicSelectAt(normX: Float, normY: Float) {
        val state = _uiState.value
        val source = state.renderedPreview?.takeIf { !it.isRecycled }
            ?: state.document?.layers?.lastOrNull { it.kind == LayerKind.RASTER && it.bitmap != null && !it.bitmap.isRecycled }?.bitmap
            ?: return
        val tolerance = state.selectionTolerance
        viewModelScope.launch {
            val sel = withContext(Dispatchers.Default) {
                FloodFillEngine.magicWandSelect(source, normX, normY, tolerance)
            }
            if (sel != null) {
                setSelection(sel)
                showHud("Area diseleksi (tol $tolerance)")
            } else {
                showHud("Tidak ada area yang cocok")
            }
        }
    }

    fun drawShapeOnActiveLayer(
        isEllipse: Boolean,
        startNorm: Pair<Float, Float>,
        endNorm: Pair<Float, Float>
    ) {
        val state = _uiState.value
        val doc = state.document ?: return
        val mode = if (isEllipse) ShapeDrawMode.ELLIPSE else state.shapeDrawMode
        val filled = state.shapeFilled && mode != ShapeDrawMode.LINE
        val sx = startNorm.first * doc.width
        val sy = startNorm.second * doc.height
        val ex = endNorm.first * doc.width
        val ey = endNorm.second * doc.height
        val x0 = minOf(sx, ex)
        val y0 = minOf(sy, ey)
        val x1 = maxOf(sx, ex)
        val y1 = maxOf(sy, ey)
        if (mode == ShapeDrawMode.LINE) {
            if (kotlin.math.hypot((ex - sx).toDouble(), (ey - sy).toDouble()) < 6.0) return
        } else if (x1 - x0 < 6f || y1 - y0 < 6f) {
            return
        }

        val target = doc.layers.firstOrNull { it.id == state.selectedLayerId && it.kind == LayerKind.RASTER && !it.locked }
        val baseBmp = target?.bitmap?.let { if (!it.isRecycled) it.copy(Bitmap.Config.ARGB_8888, true) else null }
            ?: Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(baseBmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = state.activeBrushColor
            alpha = (state.activeBrushOpacity * 255).toInt().coerceIn(1, 255)
            style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
            strokeWidth = (state.activeBrushSizePx * (doc.width / 320f)).coerceIn(2f, 120f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val rect = android.graphics.RectF(x0, y0, x1, y1)
        when (mode) {
            ShapeDrawMode.RECT -> c.drawRoundRect(rect, 12f, 12f, p)
            ShapeDrawMode.ELLIPSE -> c.drawOval(rect, p)
            ShapeDrawMode.LINE -> c.drawLine(sx, sy, ex, ey, p)
        }

        val label = when (mode) {
            ShapeDrawMode.RECT -> "Gambar kotak"
            ShapeDrawMode.ELLIPSE -> "Gambar elips"
            ShapeDrawMode.LINE -> "Gambar garis"
        }
        pushHistory(doc, label)
        val next = if (target != null) {
            doc.copy(layers = doc.layers.map { if (it.id == target.id) it.copy(bitmap = baseBmp) else it })
        } else {
            val newLayer = LayerNode(name = "Bentuk ${doc.layers.size + 1}", kind = LayerKind.RASTER, bitmap = baseBmp)
            doc.copy(layers = doc.layers + newLayer)
        }
        syncDocInState(next, markDirty = true)
        scheduleRender(next, immediate = true)
    }

    // =========================================================================
    // ADVANCED ACTIONS STUDIO: RECORDING, EDITING, FOLDERS, PLAYBACK & EXPORT
    // =========================================================================
    private fun persistActionsAsync(sets: List<ActionSet>) {
        viewModelScope.launch(Dispatchers.IO) { ActionStyleLibraryRepository.saveActions(getApplication(), sets) }
    }

    private fun persistStylesAsync(styles: List<ImportedLayerStyle>) {
        viewModelScope.launch(Dispatchers.IO) { ActionStyleLibraryRepository.saveStyles(getApplication(), styles) }
    }

    private fun persistPatternsAsync(patterns: List<StylePatternItem>) {
        viewModelScope.launch(Dispatchers.IO) { ActionStyleLibraryRepository.savePatterns(getApplication(), patterns) }
    }

    fun recordActionIfActive(
        name: String,
        eventId: String,
        op: ActionOp,
        paramsSummary: String = "",
        tier: CompatibilityTier = CompatibilityTier.NATIVE_GPU
    ) {
        val state = _uiState.value
        if (!state.isRecordingAction) return
        val recId = state.recordingActionId ?: state.activeActionSetId
        val targetLayerName = state.document?.layers?.firstOrNull { it.id == state.selectedLayerId }?.name
        val step = ActionStep(
            name = name,
            eventId = eventId,
            tier = tier,
            op = op,
            enabled = true,
            paramsSummary = paramsSummary,
            targetLayerName = targetLayerName
        )
        _uiState.update { s ->
            val next = s.actionSets.map { set ->
                if (set.id != recId) set else set.copy(steps = set.steps + step)
            }
            persistActionsAsync(next)
            s.copy(actionSets = next, selectedActionStepId = step.id)
        }
    }

    fun createNewAction(name: String, folderName: String = "User Actions") {
        val trimmed = name.trim().ifBlank { "Action Baru" }
        val newSet = ActionSet(
            name = trimmed,
            source = "User",
            category = LibrarySourceCategory.USER,
            folderName = folderName.ifBlank { "User Actions" },
            steps = emptyList()
        )
        _uiState.update { s ->
            val next = listOf(newSet) + s.actionSets
            persistActionsAsync(next)
            s.copy(actionSets = next, activeActionSetId = newSet.id, selectedActionStepId = null)
        }
        showHud("Action '$trimmed' dibuat")
    }

    fun startRecordingAction(setId: String? = null) {
        val state = _uiState.value
        var targetId = setId ?: state.activeActionSetId
        if (state.actionSets.none { it.id == targetId }) {
            createNewAction("Rekaman ${_uiState.value.actionSets.size + 1}")
            targetId = _uiState.value.activeActionSetId
        }
        _uiState.update { it.copy(isRecordingAction = true, recordingActionId = targetId, activeActionSetId = targetId) }
        showHud("Merekam Action…")
    }

    fun stopRecordingAction() {
        _uiState.update { it.copy(isRecordingAction = false, recordingActionId = null) }
        showHud("Perekaman dihentikan")
    }

    fun stopPlayback() {
        ActionRunner.cancelRequested = true
        showHud("Menghentikan playback…")
    }

    fun playEntireFolder(folderName: String) {
        val state = _uiState.value
        val doc = state.document ?: return
        val actionsInFolder = state.actionSets.filter { it.folderName == folderName }
        if (actionsInFolder.isEmpty()) return
        pushHistory(doc, "Run Set: $folderName")
        var curDoc = doc
        var curSelection = state.selectionState
        var selectionChanged = false
        val executedAll = mutableListOf<String>()
        val skippedAll = mutableListOf<String>()
        val updatedMap = mutableMapOf<String, ActionSet>()
        var totalMs = 0L
        var failName: String? = null
        var failReason: String? = null
        for (act in actionsInFolder) {
            val res = ActionRunner.executeSet(
                doc = curDoc,
                set = act,
                activeLayerId = state.selectedLayerId,
                initialSelection = curSelection
            )
            curDoc = res.document
            if (res.selectionChanged) {
                curSelection = res.updatedSelection
                selectionChanged = true
            }
            updatedMap[act.id] = res.updatedSet
            executedAll += res.report.executedSteps
            skippedAll += res.report.skippedSteps
            totalMs += res.report.totalDurationMs
            if (res.report.hasFailure) {
                failName = "${act.name} → ${res.report.failedStepName}"
                failReason = res.report.failureReason
                break
            }
        }
        val report = ActionPlaybackReport(
            actionName = "Set: $folderName",
            totalSteps = actionsInFolder.sumOf { it.steps.size },
            executedSteps = executedAll,
            skippedSteps = skippedAll,
            pendingSteps = emptyList(),
            failedStepName = failName,
            failureReason = failReason,
            totalDurationMs = totalMs
        )
        syncDocInState(curDoc, markDirty = true) { s ->
            s.copy(
                actionSets = s.actionSets.map { updatedMap[it.id] ?: it },
                actionPlaybackReport = report,
                selectionState = if (selectionChanged) curSelection else s.selectionState
            )
        }
        scheduleRender(curDoc, immediate = true)
        showHud("Set '$folderName' selesai (${executedAll.size} langkah)")
    }

    fun dismissPlaybackReport() {
        _uiState.update { it.copy(actionPlaybackReport = null) }
    }

    fun selectActionStep(stepId: String?) {
        _uiState.update { it.copy(selectedActionStepId = stepId) }
    }

    fun toggleActionExpanded(setId: String) {
        _uiState.update { s ->
            val next = s.actionSets.map { if (it.id == setId) it.copy(expanded = !it.expanded) else it }
            persistActionsAsync(next)
            s.copy(actionSets = next)
        }
    }

    fun toggleActionFavorite(setId: String) {
        _uiState.update { s ->
            val next = s.actionSets.map { if (it.id == setId) it.copy(favorite = !it.favorite) else it }
            persistActionsAsync(next)
            s.copy(actionSets = next)
        }
    }

    fun renameAction(setId: String, newName: String) {
        val trimmed = newName.trim().ifBlank { return }
        _uiState.update { s ->
            val next = s.actionSets.map { if (it.id == setId) it.copy(name = trimmed) else it }
            persistActionsAsync(next)
            s.copy(actionSets = next)
        }
    }

    fun duplicateAction(setId: String) {
        _uiState.update { s ->
            val target = s.actionSets.firstOrNull { it.id == setId } ?: return@update s
            val copy = target.copy(
                id = UUID.randomUUID().toString(),
                name = "${target.name} Copy",
                category = LibrarySourceCategory.USER,
                createdAtMs = System.currentTimeMillis(),
                steps = target.steps.map { it.copy(id = UUID.randomUUID().toString()) }
            )
            val next = listOf(copy) + s.actionSets
            persistActionsAsync(next)
            s.copy(actionSets = next, activeActionSetId = copy.id)
        }
        showHud("Action diduplikat")
    }

    fun deleteAction(setId: String) {
        _uiState.update { s ->
            val next = s.actionSets.filterNot { it.id == setId }
            persistActionsAsync(next)
            s.copy(
                actionSets = next,
                activeActionSetId = if (s.activeActionSetId == setId) next.firstOrNull()?.id.orEmpty() else s.activeActionSetId
            )
        }
        showHud("Action dihapus")
    }

    fun deleteActionStep(setId: String, stepId: String) {
        _uiState.update { s ->
            val next = s.actionSets.map { set ->
                if (set.id != setId) set else set.copy(steps = set.steps.filterNot { it.id == stepId })
            }
            persistActionsAsync(next)
            s.copy(actionSets = next, selectedActionStepId = null)
        }
    }

    fun moveActionStep(setId: String, stepId: String, delta: Int) {
        _uiState.update { s ->
            val next = s.actionSets.map { set ->
                if (set.id != setId) set else {
                    val idx = set.steps.indexOfFirst { it.id == stepId }
                    if (idx < 0) set else {
                        val dst = (idx + delta).coerceIn(0, set.steps.lastIndex)
                        val mut = set.steps.toMutableList()
                        val item = mut.removeAt(idx)
                        mut.add(dst, item)
                        set.copy(steps = mut)
                    }
                }
            }
            persistActionsAsync(next)
            s.copy(actionSets = next)
        }
    }

    fun toggleActionStepDialog(setId: String, stepId: String) {
        _uiState.update { s ->
            val next = s.actionSets.map { set ->
                if (set.id != setId) set else set.copy(steps = set.steps.map { st ->
                    if (st.id == stepId) st.copy(withDialog = !st.withDialog) else st
                })
            }
            persistActionsAsync(next)
            s.copy(actionSets = next)
        }
    }

    fun updateActionStepOp(setId: String, stepId: String, newOp: ActionOp, newSummary: String) {
        _uiState.update { s ->
            val next = s.actionSets.map { set ->
                if (set.id != setId) set else set.copy(steps = set.steps.map { st ->
                    if (st.id == stepId) st.copy(op = newOp, paramsSummary = newSummary) else st
                })
            }
            persistActionsAsync(next)
            s.copy(actionSets = next)
        }
    }

    fun updateActionSearchQuery(q: String) { _uiState.update { it.copy(actionSearchQuery = q) } }
    fun updateActionFilterTab(tab: LibraryFilterTab) { _uiState.update { it.copy(actionFilterTab = tab) } }

    fun exportAtnToUri(context: Context, uri: Uri, setId: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val state = _uiState.value
            val targets = if (setId != null) state.actionSets.filter { it.id == setId } else state.actionSets
            val report = AtnAslWriter.exportAtn("KromaType V2", targets)
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(report.bytes)
                    it.flush()
                } ?: error("Tidak dapat membuka file tujuan")
            }.onSuccess {
                val msg = if (report.skippedItems.isNotEmpty()) {
                    "Ekspor .atn · ${report.exportedCount} langkah (${report.skippedItems.size} dilewati)"
                } else "Ekspor .atn berhasil (${report.exportedCount} langkah)"
                withContext(Dispatchers.Main) { showHud(msg) }
            }.onFailure { err ->
                withContext(Dispatchers.Main) { showHud("Gagal ekspor .atn: ${err.message}") }
            }
        }
    }

    fun exportActionsJsonToUri(context: Context, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val raw = ActionStyleLibraryRepository.serializeActionsJson(_uiState.value.actionSets)
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(raw.toByteArray(Charsets.UTF_8))
                    it.flush()
                } ?: error("Tidak dapat membuka file tujuan")
            }.onSuccess {
                withContext(Dispatchers.Main) { showHud("Action Library disimpan (.json)") }
            }.onFailure { err ->
                withContext(Dispatchers.Main) { showHud("Gagal simpan: ${err.message}") }
            }
        }
    }

    // =========================================================================
    // ADVANCED LAYER STYLES STUDIO: LIBRARY, RASTERIZE, PATTERNS & ASL EXPORT
    // =========================================================================
    fun saveCurrentStylePreset(name: String) {
        val doc = _uiState.value.document ?: return
        val targetId = resolveStyleTargetLayerId(doc) ?: return
        val target = doc.layers.firstOrNull { it.id == targetId } ?: return
        val preset = ImportedLayerStyle(
            name = name.trim().ifBlank { "Style ${_uiState.value.importedStyles.size + 1}" },
            sourceFile = "User",
            spec = target.style,
            category = LibrarySourceCategory.USER,
            createdAtMs = System.currentTimeMillis()
        )
        _uiState.update { s ->
            val next = listOf(preset) + s.importedStyles
            persistStylesAsync(next)
            s.copy(importedStyles = next)
        }
        mutateDocument(recordUndo = false) { d ->
            d.copy(layers = d.layers.map { l ->
                if (l.id == target.id) l.copy(appliedStyleId = preset.id, appliedStyleName = preset.name, stylesExpanded = true) else l
            })
        }
        showHud("Gaya '${preset.name}' disimpan")
    }

    fun duplicateStylePreset(id: String) {
        _uiState.update { s ->
            val src = s.importedStyles.firstOrNull { it.id == id } ?: return@update s
            val copy = src.copy(
                id = UUID.randomUUID().toString(),
                name = "${src.name} Copy",
                category = LibrarySourceCategory.USER,
                createdAtMs = System.currentTimeMillis()
            )
            val next = listOf(copy) + s.importedStyles
            persistStylesAsync(next)
            s.copy(importedStyles = next)
        }
    }

    fun renameStylePreset(id: String, newName: String) {
        val trimmed = newName.trim().ifBlank { return }
        _uiState.update { s ->
            val next = s.importedStyles.map { if (it.id == id) it.copy(name = trimmed) else it }
            persistStylesAsync(next)
            s.copy(importedStyles = next)
        }
    }

    fun deleteStylePreset(id: String) {
        _uiState.update { s ->
            val next = s.importedStyles.filterNot { it.id == id }
            persistStylesAsync(next)
            s.copy(importedStyles = next)
        }
        showHud("Preset gaya dihapus")
    }

    fun toggleStyleFavorite(id: String) {
        _uiState.update { s ->
            val next = s.importedStyles.map { if (it.id == id) it.copy(favorite = !it.favorite) else it }
            persistStylesAsync(next)
            s.copy(importedStyles = next)
        }
    }

    fun resetSelectedLayerStyle() {
        updateSelectedStyle(recordUndo = true) { LayerStyleSpec() }
        recordActionIfActive("Reset Layer Style", "setd", ActionOp.ApplyLayerStyle("Reset", LayerStyleSpec()), "Reset semua FX")
        showHud("Semua efek layer direset")
    }

    fun rasterizeSelectedLayerStyle() {
        val doc = _uiState.value.document ?: return
        val targetId = resolveStyleTargetLayerId(doc) ?: return
        val target = doc.layers.firstOrNull { it.id == targetId } ?: return
        if (!target.style.hasAnyActive()) return
        val textState = target.textState
        val isStyledTextWithBg = target.kind == LayerKind.TYPE_LAYER && textState != null && textState.bgEnabled
        val src = when {
            target.kind == LayerKind.TYPE_LAYER && textState != null -> {
                TextRenderer.renderLayerBitmap(
                    doc.width, doc.height, textState,
                    includeBackground = !isStyledTextWithBg,
                    includeGlyphs = true
                )
            }
            else -> target.bitmap?.takeIf { !it.isRecycled } ?: return
        }
        pushHistory(doc, "Rasterisasi FX")
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (isStyledTextWithBg && textState != null) {
            val bg = TextRenderer.renderLayerBitmap(
                doc.width, doc.height, textState,
                includeBackground = true,
                includeGlyphs = false
            )
            c.drawBitmap(bg, 0f, 0f, null)
            bg.recycle()
        }
        LayerStyleRenderer.renderUnderEffects(src, target.style, 1f)?.let {
            c.drawBitmap(it, 0f, 0f, null)
            it.recycle()
        }
        val over = LayerStyleRenderer.renderOverlayEffects(src, target.style, 1f)
        c.drawBitmap(over ?: src, 0f, 0f, null)
        over?.recycle()
        if (src !== target.bitmap) src.recycle()
        val next = doc.copy(layers = doc.layers.map {
            if (it.id == target.id) it.copy(
                kind = LayerKind.RASTER,
                bitmap = out,
                textState = null,
                style = LayerStyleSpec(),
                appliedStyleId = null,
                appliedStyleName = null,
                effectsVisible = true
            ) else it
        })
        syncDocInState(next, markDirty = true)
        scheduleRender(next, immediate = true)
        showHud("Layer Style dirasterisasi permanen")
    }

    fun updateStyleSearchQuery(q: String) { _uiState.update { it.copy(styleSearchQuery = q) } }
    fun updateStyleFilterTab(tab: LibraryFilterTab) { _uiState.update { it.copy(styleFilterTab = tab) } }
    fun updateStyleSortMode(mode: LibrarySortMode) { _uiState.update { it.copy(styleSortMode = mode) } }

    fun importPatternUri(context: Context, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val name = queryDisplayName(context, uri)?.substringBeforeLast('.') ?: "Pattern"
            val dir = java.io.File(context.filesDir, "kroma_patterns").apply { if (!exists()) mkdirs() }
            val dst = java.io.File(dir, "pat_${System.currentTimeMillis()}.png")
            val ok = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dst.outputStream().use { input.copyTo(it) }
                }
                dst.exists() && dst.length() > 0
            }.getOrDefault(false)
            if (ok) {
                val item = StylePatternItem(name = name, kind = PatternStyleKind.CANVAS, customImagePath = dst.absolutePath)
                withContext(Dispatchers.Main) {
                    _uiState.update { s ->
                        val next = listOf(item) + s.stylePatterns
                        persistPatternsAsync(next)
                        s.copy(stylePatterns = next)
                    }
                    showHud("Pattern '$name' diimpor")
                }
            }
        }
    }

    fun exportAslToUri(context: Context, uri: Uri, styleId: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val state = _uiState.value
            val targets = if (styleId != null) state.importedStyles.filter { it.id == styleId }
            else state.importedStyles
            val report = AtnAslWriter.exportAsl(targets)
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(report.bytes)
                    it.flush()
                } ?: error("Tidak dapat membuka file tujuan")
            }.onSuccess {
                withContext(Dispatchers.Main) { showHud("Ekspor .asl berhasil (${report.exportedCount} gaya)") }
            }.onFailure { err ->
                withContext(Dispatchers.Main) { showHud("Gagal ekspor .asl: ${err.message}") }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Offline Studio Filters (Phase 1): live preview, compare, cancel, apply
    // -------------------------------------------------------------------------

    fun selectFilterCategory(category: StudioFilterCategory) {
        _uiState.update { s ->
            s.copy(studioFilter = s.studioFilter.copy(selectedCategory = category))
        }
    }

    fun selectStudioFilter(kind: StudioFilterKind) {
        val state = _uiState.value
        val doc = state.document ?: return
        val layer = doc.layers.firstOrNull { it.id == state.selectedLayerId && it.kind == LayerKind.RASTER }
        val layerBmp = layer?.bitmap?.takeIf { !it.isRecycled }
        if (layer == null || layerBmp == null) {
            showHud("Pilih layer raster terlebih dahulu")
            return
        }

        // Capture untouched original bitmap once per preview session
        if (filterPreviewLayerId != layer.id || filterPreviewDocId != doc.id || filterPreviewOriginalBitmap == null) {
            filterPreviewOriginalBitmap = layerBmp
            filterPreviewLayerId = layer.id
            filterPreviewDocId = doc.id
            filterPreviewRenderedBitmap = null
        }

        val defaults = kind.defaultParams()
        _uiState.update { s ->
            s.copy(
                studioFilter = s.studioFilter.copy(
                    selectedCategory = kind.category,
                    selectedFilter = kind,
                    params = defaults,
                    comparingOriginal = false,
                    targetLayerName = layer.name,
                    respectsSelection = s.selectionState != null
                )
            )
        }
        scheduleStudioFilterPreview(kind, defaults, debounceMs = 0L)
    }

    fun updateStudioFilterParams(params: StudioFilterParams, finished: Boolean) {
        val kind = _uiState.value.studioFilter.selectedFilter ?: return
        _uiState.update { s ->
            s.copy(
                studioFilter = s.studioFilter.copy(
                    params = params,
                    comparingOriginal = false
                )
            )
        }
        scheduleStudioFilterPreview(kind, params, debounceMs = if (finished) 0L else 48L)
    }

    fun resetStudioFilterParams() {
        val kind = _uiState.value.studioFilter.selectedFilter ?: return
        val defaults = kind.defaultParams()
        _uiState.update { s ->
            s.copy(
                studioFilter = s.studioFilter.copy(
                    params = defaults,
                    comparingOriginal = false
                )
            )
        }
        scheduleStudioFilterPreview(kind, defaults, debounceMs = 0L)
    }

    fun toggleStudioFilterCompare() {
        val state = _uiState.value
        val doc = state.document ?: return
        val orig = filterPreviewOriginalBitmap ?: return
        val targetId = filterPreviewLayerId ?: return
        val showOriginal = !state.studioFilter.comparingOriginal
        val bmpToDisplay = if (showOriginal) orig else (filterPreviewRenderedBitmap ?: orig)

        val idx = doc.layers.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            val nextLayers = doc.layers.toMutableList()
            nextLayers[idx] = nextLayers[idx].copy(bitmap = bmpToDisplay)
            val nextDoc = doc.copy(layers = nextLayers)
            syncDocInState(nextDoc, markDirty = false) { s ->
                s.copy(studioFilter = s.studioFilter.copy(comparingOriginal = showOriginal))
            }
            scheduleRender(nextDoc, immediate = true)
        }
    }

    private fun scheduleStudioFilterPreview(
        kind: StudioFilterKind,
        params: StudioFilterParams,
        debounceMs: Long
    ) {
        val orig = filterPreviewOriginalBitmap?.takeIf { !it.isRecycled } ?: return
        val targetId = filterPreviewLayerId ?: return
        val targetDocId = filterPreviewDocId ?: return
        val selectionSnapshot = _uiState.value.selectionState

        filterPreviewJob?.cancel()
        filterPreviewRenderedBitmap = null
        filterPreviewJob = viewModelScope.launch {
            if (debounceMs > 0L) kotlinx.coroutines.delay(debounceMs)
            _uiState.update { s ->
                s.copy(studioFilter = s.studioFilter.copy(isProcessing = true))
            }
            val rendered = withContext(Dispatchers.Default) {
                val docW = _uiState.value.document?.width ?: orig.width
                val docH = _uiState.value.document?.height ?: orig.height
                StudioFilterEngine.applyFilter(
                    source = orig,
                    kind = kind,
                    params = params,
                    selection = selectionSnapshot,
                    docWidth = docW,
                    docHeight = docH
                )
            }
            // Verify user hasn't cancelled or switched docs/layers mid-render
            val curDoc = _uiState.value.document
            if (curDoc == null || curDoc.id != targetDocId || filterPreviewLayerId != targetId) {
                return@launch
            }
            val idx = curDoc.layers.indexOfFirst { it.id == targetId }
            if (idx < 0) return@launch
            filterPreviewRenderedBitmap = rendered
            val nextLayers = curDoc.layers.toMutableList()
            nextLayers[idx] = nextLayers[idx].copy(bitmap = rendered)
            val previewDoc = curDoc.copy(layers = nextLayers)
            syncDocInState(previewDoc, markDirty = false) { s ->
                s.copy(studioFilter = s.studioFilter.copy(isProcessing = false, comparingOriginal = false))
            }
            scheduleRender(previewDoc, immediate = true)
        }
    }

    fun cancelStudioFilter() {
        cancelStudioFilterIfActive(showFeedback = true)
    }

    private fun cancelStudioFilterIfActive(showFeedback: Boolean) {
        filterPreviewJob?.cancel()
        filterPreviewJob = null
        val orig = filterPreviewOriginalBitmap
        val targetId = filterPreviewLayerId
        val targetDocId = filterPreviewDocId
        val hadFilter = _uiState.value.studioFilter.selectedFilter != null || orig != null

        filterPreviewOriginalBitmap = null
        filterPreviewRenderedBitmap = null
        filterPreviewLayerId = null
        filterPreviewDocId = null

        if (!hadFilter) return

        val curDoc = _uiState.value.document
        if (curDoc != null && orig != null && targetId != null && curDoc.id == targetDocId) {
            val idx = curDoc.layers.indexOfFirst { it.id == targetId }
            if (idx >= 0) {
                val nextLayers = curDoc.layers.toMutableList()
                nextLayers[idx] = nextLayers[idx].copy(bitmap = orig)
                val restoredDoc = curDoc.copy(layers = nextLayers)
                syncDocInState(restoredDoc, markDirty = false) { s ->
                    s.copy(studioFilter = s.studioFilter.copy(selectedFilter = null, comparingOriginal = false, isProcessing = false))
                }
                scheduleRender(restoredDoc, immediate = true)
                if (showFeedback) showHud("Preview filter dibatalkan")
                return
            }
        }
        _uiState.update { s ->
            s.copy(studioFilter = s.studioFilter.copy(selectedFilter = null, comparingOriginal = false, isProcessing = false))
        }
    }

    fun applyStudioFilter() {
        val state = _uiState.value
        val kind = state.studioFilter.selectedFilter ?: return
        val params = state.studioFilter.params
        val curDoc = state.document ?: return
        val targetId = filterPreviewLayerId ?: state.selectedLayerId ?: return
        val orig = filterPreviewOriginalBitmap?.takeIf { !it.isRecycled }
            ?: curDoc.layers.firstOrNull { it.id == targetId }?.bitmap?.takeIf { !it.isRecycled }
            ?: return
        val targetIdx = curDoc.layers.indexOfFirst { it.id == targetId }
        if (targetIdx < 0) return
        val targetLayerName = curDoc.layers[targetIdx].name
        val selectionSnapshot = state.selectionState

        filterPreviewJob?.cancel()
        filterPreviewJob = null

        viewModelScope.launch {
            _uiState.update { s ->
                s.copy(isRendering = true, studioFilter = s.studioFilter.copy(isProcessing = true))
            }
            // Push untouched original document onto Undo stack so Undo restores cleanly
            val origLayers = curDoc.layers.toMutableList()
            origLayers[targetIdx] = origLayers[targetIdx].copy(bitmap = orig)
            val originalDoc = curDoc.copy(layers = origLayers)
            pushHistory(originalDoc, "Filter: ${kind.label}")

            val finalBmp = filterPreviewRenderedBitmap?.takeIf { !it.isRecycled }
                ?: withContext(Dispatchers.Default) {
                    StudioFilterEngine.applyFilter(
                        source = orig,
                        kind = kind,
                        params = params,
                        selection = selectionSnapshot,
                        docWidth = curDoc.width,
                        docHeight = curDoc.height
                    )
                }

            val nextLayers = curDoc.layers.toMutableList()
            nextLayers[targetIdx] = nextLayers[targetIdx].copy(bitmap = finalBmp)
            val committedDoc = curDoc.copy(layers = nextLayers)

            filterPreviewOriginalBitmap = null
            filterPreviewRenderedBitmap = null
            filterPreviewLayerId = null
            filterPreviewDocId = null

            syncDocInState(committedDoc, markDirty = true) { s ->
                s.copy(
                    studioFilter = s.studioFilter.copy(
                        selectedFilter = null,
                        comparingOriginal = false,
                        isProcessing = false
                    )
                )
            }
            scheduleRender(committedDoc, immediate = true)
            showHud("Filter ${kind.label} diterapkan · $targetLayerName")
        }
    }

    // -------------------------------------------------------------------------
    // Phase 5: Comic Panel Divider, Speech Bubbles & Bezier Pen Tool
    // -------------------------------------------------------------------------

    fun openComicSheet(tab: ComicSheetTab) {
        _uiState.update {
            it.copy(
                showComicSheet = true,
                comicSheetTab = tab,
                toolPopoverOpen = false,
                colorPickerOpen = false,
                brushPickerOpen = false
            )
        }
    }

    fun dismissComicSheet() {
        _uiState.update { it.copy(showComicSheet = false) }
    }

    fun createComicPanelLayer(
        preset: ComicPanelPreset,
        marginNorm: Float,
        gutterNorm: Float,
        strokeWidthPx: Float,
        strokeColor: Int,
        fillWhiteGutters: Boolean
    ) {
        val state = _uiState.value
        val doc = state.document ?: return
        val selectedId = state.selectedLayerId
        _uiState.update { it.copy(showComicSheet = false) }

        viewModelScope.launch {
            val bmp = withContext(Dispatchers.Default) {
                ComicAndVectorEngine.renderComicPanelLayer(
                    width = doc.width,
                    height = doc.height,
                    preset = preset,
                    marginNorm = marginNorm,
                    gutterNorm = gutterNorm,
                    strokeWidthPx = strokeWidthPx,
                    strokeColor = strokeColor,
                    fillWhiteGutters = fillWhiteGutters
                )
            }
            val newLayer = LayerNode(
                name = "Panel Komik",
                kind = LayerKind.RASTER,
                bitmap = bmp,
                blendMode = BlendMode.NORMAL,
                opacity = 1f
            )
            mutateDocument(recordUndo = true, immediate = true) { d ->
                val idx = d.layers.indexOfFirst { it.id == selectedId }
                val next = d.layers.toMutableList()
                if (idx >= 0) next.add(idx + 1, newLayer) else next.add(newLayer)
                d.copy(layers = next)
            }
            _uiState.update { it.copy(selectedLayerId = newLayer.id) }
            showHud("Panel komik (${preset.label}) dibuat")
        }
    }

    fun createSpeechBubbleLayer(
        style: SpeechBubbleStyle,
        tailDir: BubbleTailDir,
        strokeWidthPx: Float,
        strokeColor: Int,
        fillColor: Int
    ) {
        val state = _uiState.value
        val doc = state.document ?: return
        val selectedId = state.selectedLayerId
        _uiState.update { it.copy(showComicSheet = false) }

        viewModelScope.launch {
            val bmp = withContext(Dispatchers.Default) {
                ComicAndVectorEngine.renderSpeechBubbleLayer(
                    width = doc.width,
                    height = doc.height,
                    style = style,
                    tailDir = tailDir,
                    strokeWidthPx = strokeWidthPx,
                    strokeColor = strokeColor,
                    fillColor = fillColor
                )
            }
            val newLayer = LayerNode(
                name = "Balon Kata",
                kind = LayerKind.RASTER,
                bitmap = bmp,
                blendMode = BlendMode.NORMAL,
                opacity = 1f
            )
            mutateDocument(recordUndo = true, immediate = true) { d ->
                val idx = d.layers.indexOfFirst { it.id == selectedId }
                val next = d.layers.toMutableList()
                if (idx >= 0) next.add(idx + 1, newLayer) else next.add(newLayer)
                d.copy(layers = next)
            }
            _uiState.update { it.copy(selectedLayerId = newLayer.id) }
            showHud("Balon kata (${style.label}) ditambahkan")
        }
    }

    fun updateVectorPath(next: VectorPathState) {
        _uiState.update { it.copy(vectorPath = next) }
    }

    fun toggleVectorClosed() {
        _uiState.update { s ->
            val vp = s.vectorPath
            if (vp.nodes.size < 3) s
            else {
                val nextClosed = !vp.closed
                s.copy(
                    vectorPath = vp.copy(
                        closed = nextClosed,
                        fillEnabled = if (nextClosed) vp.fillEnabled else false
                    )
                )
            }
        }
    }

    fun toggleVectorFill() {
        _uiState.update { s ->
            val vp = s.vectorPath
            if (!vp.closed || vp.nodes.size < 3) s
            else s.copy(vectorPath = vp.copy(fillEnabled = !vp.fillEnabled))
        }
    }

    fun undoVectorNode() {
        _uiState.update { s ->
            val vp = s.vectorPath
            if (vp.nodes.isEmpty()) s
            else {
                val remaining = vp.nodes.dropLast(1)
                val nextClosed = if (remaining.size < 3) false else vp.closed
                s.copy(
                    vectorPath = vp.copy(
                        nodes = remaining,
                        selectedNodeIndex = remaining.lastIndex,
                        closed = nextClosed,
                        fillEnabled = if (nextClosed) vp.fillEnabled else false
                    )
                )
            }
        }
    }

    fun clearVectorPath() {
        _uiState.update { it.copy(vectorPath = VectorPathState()) }
        showHud("Jalur kurva dibersihkan")
    }

    fun applyVectorPath() {
        val state = _uiState.value
        val doc = state.document ?: return
        val vp = state.vectorPath
        if (vp.nodes.size < 2) {
            showHud("Tambahkan minimal 2 titik kurva")
            return
        }
        val idx = resolveRetouchLayerIndex(doc, state.selectedLayerId)
        if (idx == null) {
            showHud("Pilih layer raster untuk menerapkan kurva")
            return
        }
        val target = doc.layers[idx]
        val srcBmp = target.bitmap?.takeIf { !it.isRecycled } ?: return
        val strokeWidthPx = (state.activeBrushSizePx * (doc.width / 320f)).coerceAtLeast(1.5f)
        val strokeColor = state.activeBrushColor
        val opacity = state.activeBrushOpacity

        pushHistory(doc, "Kurva Vektor")
        viewModelScope.launch {
            val rendered = withContext(Dispatchers.Default) {
                ComicAndVectorEngine.renderVectorPathOntoBitmap(
                    source = srcBmp,
                    nodes = vp.nodes,
                    closed = vp.closed,
                    strokeWidthPx = strokeWidthPx,
                    strokeColor = strokeColor,
                    fillEnabled = vp.fillEnabled,
                    opacity = opacity,
                    alphaLock = target.alphaLock
                )
            }
            val nextLayers = doc.layers.toMutableList()
            nextLayers[idx] = target.copy(bitmap = rendered)
            val nextDoc = doc.copy(layers = nextLayers)
            syncDocInState(nextDoc, markDirty = true) { s ->
                s.copy(vectorPath = VectorPathState())
            }
            scheduleRender(nextDoc, immediate = true)
            showHud("Kurva vektor diterapkan · ${target.name}")
        }
    }

    // ── Phase 6: Brush Stabilizer persistence & updates ─────────────────────

    fun updateBrushStabilizer(transform: (BrushStabilizerConfig) -> BrushStabilizerConfig) {
        val next = transform(_uiState.value.brushStabilizer).let {
            it.copy(
                strength = it.strength.coerceIn(0f, 1f),
                lazyStringNorm = it.lazyStringNorm.coerceIn(0f, 1f),
                forceFadeLength = it.forceFadeLength.coerceIn(0.05f, 1f)
            )
        }
        _uiState.update { it.copy(brushStabilizer = next) }
        getApplication<Application>().getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(PREF_STAB_STRENGTH, next.strength)
            .putFloat(PREF_STAB_LAZY, next.lazyStringNorm)
            .putBoolean(PREF_STAB_FADE_ENABLED, next.forceFadeEnabled)
            .putFloat(PREF_STAB_FADE_LEN, next.forceFadeLength)
            .apply()
    }

    // ── Phase 7: Navigator Mini-Map, Reference Window & Timelapse ───────────

    fun toggleNavigatorMiniMap(open: Boolean? = null) {
        _uiState.update { it.copy(showNavigatorMiniMap = open ?: !it.showNavigatorMiniMap) }
    }

    fun toggleReferenceWindow(open: Boolean? = null) {
        _uiState.update { it.copy(showReferenceWindow = open ?: !it.showReferenceWindow) }
    }

    fun loadReferencePhotoUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val decoded = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    } ?: return@runCatching null
                    val maxDim = 720
                    val longest = maxOf(raw.width, raw.height).coerceAtLeast(1)
                    if (longest <= maxDim) raw
                    else {
                        val ratio = maxDim.toFloat() / longest
                        val w = (raw.width * ratio).toInt().coerceAtLeast(1)
                        val h = (raw.height * ratio).toInt().coerceAtLeast(1)
                        Bitmap.createScaledBitmap(raw, w, h, true).also {
                            if (it !== raw) raw.recycle()
                        }
                    }
                }.getOrNull()
            }
            if (decoded != null) {
                _uiState.update { it.copy(referenceBitmap = decoded, showReferenceWindow = true) }
                showHud("Referensi dimuat")
            } else {
                showHud("Gagal memuat foto referensi")
            }
        }
    }

    fun snapshotCanvasToReference() {
        val src = _uiState.value.renderedPreview?.takeIf { !it.isRecycled }
        if (src == null) {
            showHud("Kanvas belum siap disalin ke referensi")
            return
        }
        val copy = src.copy(Bitmap.Config.ARGB_8888, false)
        _uiState.update { it.copy(referenceBitmap = copy, showReferenceWindow = true) }
        showHud("Kanvas disalin ke jendela referensi")
    }

    private fun captureTimelapseFrameIfDue(docId: String, preview: Bitmap) {
        if (preview.isRecycled || preview.width <= 0 || preview.height <= 0) return
        if (timelapseJob?.isActive == true) return
        val now = System.currentTimeMillis()
        val lastMs = lastTimelapseCaptureMs[docId] ?: 0L
        val existing = timelapseByDoc[docId]
        if (!existing.isNullOrEmpty() && (now - lastMs) < 1500L) return
        lastTimelapseCaptureMs[docId] = now
        val srcW = preview.width
        val srcH = preview.height
        timelapseJob = viewModelScope.launch {
            val thumb = withContext(Dispatchers.Default) {
                if (preview.isRecycled) return@withContext null
                val maxDim = 320
                val longest = maxOf(srcW, srcH).coerceAtLeast(1)
                val scale = (maxDim.toFloat() / longest).coerceAtMost(1f)
                val w = (srcW * scale).toInt().coerceAtLeast(1)
                val h = (srcH * scale).toInt().coerceAtLeast(1)
                runCatching {
                    Bitmap.createScaledBitmap(preview, w, h, true)
                }.getOrNull()
            } ?: return@launch
            val frames = timelapseByDoc.getOrPut(docId) { mutableListOf() }
            frames.add(thumb)
            while (frames.size > adaptiveBudget.maxTimelapseFrames) {
                frames.removeAt(0)
            }
            if (_uiState.value.activeDocId == docId) {
                _uiState.update { it.copy(timelapseFrames = frames.filter { bmp -> !bmp.isRecycled }) }
            }
        }
    }

    fun openTimelapseSheet() {
        val state = _uiState.value
        val docId = state.activeDocId
        val frames = if (docId != null) {
            val list = timelapseByDoc.getOrPut(docId) { mutableListOf() }
            if (list.isEmpty()) {
                state.renderedPreview?.takeIf { !it.isRecycled }?.let { bmp ->
                    val maxDim = 320
                    val longest = maxOf(bmp.width, bmp.height).coerceAtLeast(1)
                    val scale = (maxDim.toFloat() / longest).coerceAtMost(1f)
                    val w = (bmp.width * scale).toInt().coerceAtLeast(1)
                    val h = (bmp.height * scale).toInt().coerceAtLeast(1)
                    runCatching { Bitmap.createScaledBitmap(bmp, w, h, true) }.getOrNull()?.let { list.add(it) }
                }
            }
            list.filter { !it.isRecycled }
        } else emptyList()
        _uiState.update { it.copy(showTimelapseSheet = true, timelapseFrames = frames) }
    }

    fun dismissTimelapseSheet() {
        _uiState.update { it.copy(showTimelapseSheet = false) }
    }

    fun clearTimelapseFrames() {
        val docId = _uiState.value.activeDocId ?: return
        timelapseByDoc.remove(docId)
        lastTimelapseCaptureMs.remove(docId)
        _uiState.update { it.copy(timelapseFrames = emptyList()) }
        showHud("Frame timelapse dibersihkan")
    }

    fun exportTimelapseGifToUri(context: Context, uri: Uri, delayCs: Int) {
        viewModelScope.launch {
            val docId = _uiState.value.activeDocId
            val frames = (docId?.let { timelapseByDoc[it] } ?: emptyList())
                .filter { !it.isRecycled }
            if (frames.isEmpty()) {
                showHud("Belum ada frame timelapse untuk diekspor")
                return@launch
            }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        GifEncoder.writeAnimatedGif(frames, delayCs = delayCs.coerceIn(4, 100), out = out, maxDim = 480, loop = true)
                    } ?: false
                }.getOrDefault(false)
            }
            showHud(if (ok) "Timelapse GIF tersimpan (${frames.size} frame)" else "Gagal mengekspor GIF timelapse")
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    companion object {
        private const val TEXT_PREFS_NAME = "kroma_text_prefs"
        private const val PREF_FONT_OPTION = "last_font_option"
        private const val PREF_CUSTOM_FONT_ID = "last_custom_font_id"
        private const val PREF_CUSTOM_FONT_NAME = "last_custom_font_name"
        private const val PREF_FONT_WEIGHT = "last_font_weight"
        private const val PREF_FONT_BOLD = "last_font_bold"
        private const val PREF_FONT_ITALIC = "last_font_italic"

        private const val APP_PREFS_NAME = "kroma_app_prefs"
        private const val PREF_WORKSPACE_COLOR = "workspace_color"
        private const val PREF_BACKDROP_MODE = "backdrop_mode"
        private const val PREF_SHOW_BORDER = "show_border"
        private const val PREF_SHOW_SHADOW = "show_shadow"
        private const val PREF_SHOW_RULER = "show_ruler"
        private const val PREF_SHOW_GRID = "show_grid"
        private const val PREF_GRID_SIZE_PX = "grid_size_px"
        private const val PREF_SNAP_TO_GRID = "snap_to_grid"
        private const val PREF_SHOW_CENTER_GUIDE = "show_center_guide"
        private const val PREF_RULER_COLOR = "ruler_color"
        private const val PREF_SYMMETRY_COLOR = "symmetry_color"
        private const val PREF_RULER_SPACING_PX = "ruler_spacing_px"
        private const val PREF_HIDDEN_TOOLS = "hidden_tools"
        private const val PREF_HIDDEN_ACTIONS = "hidden_quick_actions"
        private const val PREF_TOP_BAR_ORDER = "toolbar_top_order"
        private const val PREF_BOTTOM_BAR_ORDER = "toolbar_bottom_order"
        private const val PREF_LEFT_BAR_ORDER = "toolbar_left_order"
        private const val PREF_RIGHT_BAR_ORDER = "toolbar_right_order"
        private const val PREF_GROUP_PRIMARY_TOOLS = "group_primary_tools"
        private const val PREF_STAB_STRENGTH = "brush_stab_strength"
        private const val PREF_STAB_LAZY = "brush_stab_lazy"
        private const val PREF_STAB_FADE_ENABLED = "brush_stab_fade_enabled"
        private const val PREF_STAB_FADE_LEN = "brush_stab_fade_len"
    }
}
