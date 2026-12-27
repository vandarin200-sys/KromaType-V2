package com.example

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.lifecycle.lifecycleScope
import com.example.engine.core.PerformanceMonitor
import com.example.engine.core.TempStorageCleaner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GifBox
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.engine.data.CustomFontRecord
import com.example.engine.export.ExportFormat
import com.example.engine.model.ActiveInspector
import com.example.engine.model.BlendMode
import com.example.engine.model.CanvasTool
import com.example.engine.model.CanvasViewportTransform
import com.example.engine.model.DrawerTab
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.ShapeDrawMode
import com.example.engine.model.TextPanelTab
import com.example.engine.retouch.ImageImportPreset
import com.example.ui.AppScreen
import com.example.ui.KromaUiState
import com.example.ui.KromaViewModel
import com.example.ui.components.ActionsStudioPanel
import com.example.ui.components.AdjustCurvesPanel
import com.example.ui.components.FiltersStudioPanel
import com.example.ui.components.AppSettingsSheet
import com.example.ui.components.AssetsVaultPanel
import com.example.ui.components.BottomToolBar
import com.example.ui.components.BrushPickerPanel
import com.example.ui.components.CanvasSettingsSheet
import com.example.ui.components.CanvasViewport
import com.example.ui.components.CoachMarkBubble
import com.example.ui.components.CoachMarkStep
import com.example.engine.comic.ComicSheetTab
import com.example.ui.components.ColorPickerPanel
import com.example.ui.components.ComicToolsSheet
import com.example.ui.components.CropEdgesOverlay
import com.example.ui.components.PerspectiveTransformOverlay
import com.example.ui.components.VectorPathOverlay
import com.example.ui.components.DrawingRulerOverlay
import com.example.ui.components.RulerPopover
import com.example.ui.components.rememberCoachMarkState
import com.example.ui.components.DrawerGripHandle
import com.example.ui.components.GroupGallerySheet
import com.example.ui.components.HistorySheet
import com.example.ui.components.ImagePlacementOverlay
import com.example.ui.components.LandingScreen
import com.example.ui.components.LayersAtelierPanel
import com.example.ui.components.LayerStylesStudioPanel
import com.example.ui.components.NavigatorMiniMap
import com.example.ui.components.ReferenceWindowOverlay
import com.example.ui.components.SheetActionRow
import com.example.ui.components.StudioMicroHeader
import com.example.ui.components.TextCanvasOverlay
import com.example.ui.components.TextEditorPanel
import com.example.ui.components.TextManagementCallbacks
import com.example.ui.components.EdgeFloatingToolsColumn
import com.example.ui.components.TimelapseSheet
import com.example.ui.components.ToolbarCallbacks
import com.example.ui.components.ToolbarRenderState
import com.example.ui.components.ToolGridPopover
import com.example.ui.components.TransformLayerDialog
import com.example.ui.components.SelectionGroupTools
import com.example.ui.components.ShapeOrFillGroupTools
import com.example.ui.components.TransformGroupTools
import com.example.ui.components.isPaintGroupTool
import com.example.ui.components.isRetouchGroupTool
import com.example.ui.components.isSelectionGroupTool
import com.example.ui.components.isShapeOrFillGroupTool
import com.example.ui.components.isTransformGroupTool
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.KromaTypeV2Theme
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val launchStartMs = SystemClock.elapsedRealtime()
        super.onCreate(savedInstanceState)
        com.example.engine.retouch.LamaInpainter.init(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            KromaTypeV2Theme {
                KromaAppRoot()
            }
        }
        window.decorView.post {
            PerformanceMonitor.recordStartupElapsedMs(
                (SystemClock.elapsedRealtime() - launchStartMs).coerceAtLeast(1L)
            )
            val appCacheDir = applicationContext.cacheDir
            lifecycleScope.launch(Dispatchers.IO) {
                TempStorageCleaner.cleanStaleTempFiles(appCacheDir)
            }
        }
    }
}

@Composable
fun KromaAppRoot(vm: KromaViewModel = viewModel()) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingExportDocId by remember { mutableStateOf<String?>(null) }
    var pendingImportPhotoUri by remember { mutableStateOf<Uri?>(null) }

    DisposableEffect(context, vm) {
        val callbacks = object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                vm.onTrimMemory(level)
            }
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() {
                vm.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
            }
        }
        context.applicationContext.registerComponentCallbacks(callbacks)
        onDispose {
            context.applicationContext.unregisterComponentCallbacks(callbacks)
        }
    }

    // Zero-permission Photo Picker supporting single or multiple images:
    // 1 image -> preset import dialog, 2+ images -> auto-create a new group containing all images
    val homePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        when {
            uris.size == 1 -> pendingImportPhotoUri = uris.first()
            uris.size > 1 -> vm.importMultiplePhotosAsNewGroup(context, uris)
        }
    }

    // Zero-permission Photo Picker for adding multiple images directly into the active group
    val groupAddPhotosPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        val gid = state.activeGroupId
        if (uris.isNotEmpty() && gid != null) {
            vm.importMultiplePhotosIntoGroup(context, uris, gid)
        }
    }

    // Zero-permission Photo Picker for adding a photo layer inside the Editor
    val editorPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) vm.importPhotoUriAsLayer(context, uri)
    }

    // SAF Document Picker for PSD/PSB/ATN/ASL/ABR/GRD/PAT/CUBE files
    val homeFileImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importDocumentUri(context, uri, openAsNewProject = true)
    }

    val editorFileImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importDocumentUri(context, uri, openAsNewProject = false)
    }

    // SAF Document Picker for installing custom .ttf / .otf fonts (zero storage permissions)
    val fontImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.installFontUri(context, uri)
    }

    val pngExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.PNG.mimeType)
    ) { uri ->
        val docId = pendingExportDocId
        pendingExportDocId = null
        if (uri != null) vm.exportToUri(context, uri, ExportFormat.PNG, docId)
    }

    val jpgExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.JPG.mimeType)
    ) { uri ->
        val docId = pendingExportDocId
        pendingExportDocId = null
        if (uri != null) vm.exportToUri(context, uri, ExportFormat.JPG, docId)
    }

    val psdExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.PSD.mimeType)
    ) { uri ->
        val docId = pendingExportDocId
        pendingExportDocId = null
        if (uri != null) vm.exportToUri(context, uri, ExportFormat.PSD, docId)
    }

    val webpExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.WEBP.mimeType)
    ) { uri ->
        val docId = pendingExportDocId
        pendingExportDocId = null
        if (uri != null) vm.exportToUri(context, uri, ExportFormat.WEBP, docId)
    }

    val pdfExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.PDF.mimeType)
    ) { uri ->
        val docId = pendingExportDocId
        pendingExportDocId = null
        if (uri != null) vm.exportToUri(context, uri, ExportFormat.PDF, docId)
    }

    val gifExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.GIF.mimeType)
    ) { uri ->
        val docId = pendingExportDocId
        pendingExportDocId = null
        if (uri != null) vm.exportToUri(context, uri, ExportFormat.GIF, docId)
    }

    var pendingTimelapseDelayCs by remember { mutableIntStateOf(22) }
    val timelapseGifExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/gif")
    ) { uri ->
        if (uri != null) vm.exportTimelapseGifToUri(context, uri, pendingTimelapseDelayCs)
    }

    val referencePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) vm.loadReferencePhotoUri(context, uri)
    }

    var pendingExportActionId by remember { mutableStateOf<String?>(null) }
    var pendingExportStyleId by remember { mutableStateOf<String?>(null) }
    var pendingExportBrushId by remember { mutableStateOf<String?>(null) }

    val atnExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val setId = pendingExportActionId
        pendingExportActionId = null
        if (uri != null) vm.exportAtnToUri(context, uri, setId)
    }

    val actionsJsonExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) vm.exportActionsJsonToUri(context, uri)
    }

    val aslExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val styleId = pendingExportStyleId
        pendingExportStyleId = null
        if (uri != null) vm.exportAslToUri(context, uri, styleId)
    }

    val brushImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importBrushesUri(context, uri)
    }

    val abrExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val bId = pendingExportBrushId
        pendingExportBrushId = null
        if (uri != null) vm.exportBrushesAbrToUri(context, uri, bId)
    }

    val brushesJsonExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val bId = pendingExportBrushId
        pendingExportBrushId = null
        if (uri != null) vm.exportBrushesJsonToUri(context, uri, bId)
    }

    val patternPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) vm.importPatternUri(context, uri)
    }

    val scriptTxtImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importScriptTxtUri(context, uri)
    }

    val scriptTxtExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) vm.exportScriptTxtUri(context, uri)
    }

    val textStylesJsonImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importTextStylesJsonUri(context, uri)
    }

    val textStylesJsonExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) vm.exportTextStylesJsonUri(context, uri)
    }

    val launchExportForDoc: (String?, ExportFormat) -> Unit = { docId, format ->
        val targetDoc = if (docId != null) {
            state.openDocuments.firstOrNull { it.id == docId } ?: state.document
        } else {
            state.document
        }
        pendingExportDocId = targetDoc?.id
        val base = targetDoc?.name?.substringBeforeLast('.')?.replace(' ', '_') ?: "kroma_export"
        when (format) {
            ExportFormat.PNG -> pngExporter.launch("${base}.png")
            ExportFormat.JPG -> jpgExporter.launch("${base}.jpg")
            ExportFormat.PSD -> psdExporter.launch("${base}.psd")
            ExportFormat.WEBP -> webpExporter.launch("${base}.webp")
            ExportFormat.PDF -> pdfExporter.launch("${base}.pdf")
            ExportFormat.GIF -> gifExporter.launch("${base}.gif")
        }
    }

    Crossfade(targetState = state.currentScreen, label = "screenTransition") { screen ->
        when (screen) {
            AppScreen.HOME -> LandingScreen(
                projects = state.recentProjects,
                groups = state.projectGroups,
                onOpenProject = vm::openProject,
                onCreateBlank = vm::createBlankProject,
                onImportImage = {
                    homePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onImportFile = { homeFileImporter.launch(arrayOf("*/*")) },
                onDeleteProject = vm::deleteProject,
                onRenameProject = vm::renameProject,
                onCreateGroup = vm::createProjectGroup,
                onUpdateGroup = vm::updateProjectGroup,
                onDeleteGroup = vm::deleteProjectGroup,
                onAssignProjectToGroup = vm::assignProjectToGroup,
                onOpenSettings = { vm.toggleAppSettingsSheet(true) }
            )

            AppScreen.EDITOR -> {
                BackHandler {
                    when {
                        state.activeTextEditor != null -> vm.cancelTextEditor()
                        state.groupGalleryOpen -> vm.toggleGroupGallery(false)
                        state.rulerPopoverOpen -> vm.toggleRulerPopover(false)
                        state.brushPickerOpen -> vm.dismissBrushPicker()
                        state.colorPickerOpen -> vm.dismissColorPicker()
                        state.toolPopoverOpen -> vm.dismissToolPopover()
                        state.selectionState != null -> vm.deselect()
                        else -> vm.returnToHome()
                    }
                }
                KromaStudioScreen(
                    state = state,
                    vm = vm,
                    onCreateBlank = { vm.createBlankProject(960, 1280, "Untitled") },
                    onImportNewPhoto = {
                        homePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onImportFile = { editorFileImporter.launch(arrayOf("*/*")) },
                    onImportPhoto = {
                        editorPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onInstallFont = { fontImporter.launch(arrayOf("*/*")) },
                    onDeleteFont = { rec -> vm.deleteCustomFont(context, rec) },
                    onExport = { fmt -> launchExportForDoc(state.activeDocId, fmt) },
                    onExportDoc = { docId, fmt -> launchExportForDoc(docId, fmt) },
                    onExportAtn = { setId ->
                        pendingExportActionId = setId
                        val name = state.actionSets.firstOrNull { it.id == setId }?.name?.replace(' ', '_') ?: "kroma_actions"
                        atnExporter.launch("${name}.atn")
                    },
                    onExportActionsJson = { actionsJsonExporter.launch("kroma_actions.json") },
                    onExportAsl = { styleId ->
                        pendingExportStyleId = styleId
                        val name = state.importedStyles.firstOrNull { it.id == styleId }?.name?.replace(' ', '_') ?: "kroma_styles"
                        aslExporter.launch("${name}.asl")
                    },
                    onImportBrushes = { brushImporter.launch(arrayOf("*/*")) },
                    onExportBrushesAbr = { brushId ->
                        pendingExportBrushId = brushId
                        val name = if (brushId != null) {
                            state.brushes.firstOrNull { it.id == brushId }?.name?.replace(' ', '_') ?: "kroma_brush"
                        } else "kroma_brushes"
                        abrExporter.launch("${name}.abr")
                    },
                    onExportBrushesJson = { brushId ->
                        pendingExportBrushId = brushId
                        val name = if (brushId != null) {
                            state.brushes.firstOrNull { it.id == brushId }?.name?.replace(' ', '_') ?: "kroma_brush"
                        } else "kroma_brushes"
                        brushesJsonExporter.launch("${name}.json")
                    },
                    onImportPattern = {
                        patternPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onPickReferencePhoto = {
                        referencePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onExportTimelapseGif = { delayCs ->
                        pendingTimelapseDelayCs = delayCs
                        val base = state.document?.name?.substringBeforeLast('.')?.replace(' ', '_') ?: "kroma_timelapse"
                        timelapseGifExporter.launch("${base}_timelapse.gif")
                    },
                    onAddImagesToActiveGroup = {
                        groupAddPhotosPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onImportScriptTxt = { scriptTxtImporter.launch(arrayOf("text/plain", "*/*")) },
                    onExportScriptTxt = { scriptTxtExporter.launch("kroma_script.txt") },
                    onImportTextStylesJson = { textStylesJsonImporter.launch(arrayOf("application/json", "*/*")) },
                    onExportTextStylesJson = { textStylesJsonExporter.launch("kroma_text_styles.json") },
                    onBackToHome = vm::returnToHome
                )
            }
        }
    }

    // Optional quick-import presets dialog on image import (keeps Home screen & PSD/PSB flow uncluttered)
    val importUri = pendingImportPhotoUri
    if (importUri != null) {
        AlertDialog(
            onDismissRequest = { pendingImportPhotoUri = null },
            containerColor = StudioSheet,
            title = {
                Text(
                    text = "Impor Gambar",
                    style = MaterialTheme.typography.titleMedium,
                    color = InkPrimary
                )
            },
            text = {
                Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Pilih mode impor untuk gambar ini:",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary
                    )
                    Spacer(Modifier.height(2.dp))
                    ImageImportPreset.entries.forEach { preset ->
                        Surface(
                            onClick = {
                                pendingImportPhotoUri = null
                                vm.importPhotoAsNewProject(context, importUri, preset)
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = StudioCardElevated,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (preset == ImageImportPreset.ORIGINAL) AccentCoral.copy(alpha = 0.7f) else StudioDivider
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = InkPrimary
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = preset.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkMuted
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { pendingImportPhotoUri = null }) {
                    Text("Batal", color = InkSecondary)
                }
            }
        )
    }

    if (state.showAppSettingsSheet) {
        AppSettingsSheet(
            appearance = state.canvasAppearance,
            backdropMode = state.canvasBackdropMode,
            toolVisibility = state.toolVisibility,
            onUpdateAppearance = vm::updateCanvasAppearance,
            onChangeBackdropMode = vm::setCanvasBackdropMode,
            onSetToolVisible = vm::setToolVisible,
            onSetQuickActionVisible = vm::setQuickActionVisible,
            onMoveToolbarEntry = vm::moveToolbarEntry,
            onMoveToolbarEntryToBar = vm::moveToolbarEntryToBar,
            onUnpinToolbarTool = vm::unpinToolbarTool,
            onResetToolbarOrder = vm::resetToolbarOrder,
            onShowAllTools = vm::showAllTools,
            onHideAllTools = vm::hideAllTools,
            onResetToolVisibility = vm::resetToolVisibilityToDefault,
            onResetLayout = vm::resetStudioLayout,
            onResetCoachMarks = {
                vm.resetCoachMarks()
                vm.toggleAppSettingsSheet(false)
            },
            onDismiss = { vm.toggleAppSettingsSheet(false) }
        )
    }
}

/**
 * Returns the full-resolution raster bitmap for viewport-cropped tile rendering when a document
 * consists of a single unmodified raster layer (ideal for sharp tall webtoon/comic strips).
 */
private fun resolveHighResTileSource(doc: KromaDocument?): Bitmap? {
    if (doc == null) return null
    val visibleLeaves = doc.layers.filter { it.visible && it.kind != LayerKind.GROUP }
    if (visibleLeaves.size != 1) return null
    val layer = visibleLeaves.first()
    val bmp = layer.bitmap ?: return null
    if (bmp.isRecycled) return null
    val unmodified = layer.kind == LayerKind.RASTER &&
        layer.opacity >= 0.999f &&
        layer.fill >= 0.999f &&
        layer.blendMode == BlendMode.NORMAL &&
        layer.mask == null &&
        layer.adjustment == null &&
        !layer.style.hasAnyActive() &&
        layer.offsetX == 0 &&
        layer.offsetY == 0 &&
        layer.scaleX == 1f &&
        layer.scaleY == 1f &&
        layer.rotationDeg == 0f
    return if (unmodified) bmp else null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KromaStudioScreen(
    state: KromaUiState,
    vm: KromaViewModel,
    onCreateBlank: () -> Unit,
    onImportNewPhoto: () -> Unit,
    onImportFile: () -> Unit,
    onImportPhoto: () -> Unit,
    onInstallFont: () -> Unit,
    onDeleteFont: (CustomFontRecord) -> Unit,
    onExport: (ExportFormat) -> Unit,
    onExportDoc: (String, ExportFormat) -> Unit,
    onExportAtn: (String?) -> Unit,
    onExportActionsJson: () -> Unit,
    onExportAsl: (String?) -> Unit,
    onImportBrushes: () -> Unit,
    onExportBrushesAbr: (String?) -> Unit,
    onExportBrushesJson: (String?) -> Unit,
    onImportPattern: () -> Unit,
    onPickReferencePhoto: () -> Unit,
    onExportTimelapseGif: (Int) -> Unit,
    onAddImagesToActiveGroup: () -> Unit,
    onImportScriptTxt: () -> Unit,
    onExportScriptTxt: () -> Unit,
    onImportTextStylesJson: () -> Unit,
    onExportTextStylesJson: () -> Unit,
    onBackToHome: () -> Unit
) {
    val context = LocalContext.current
    var overflowSheetOpen by remember { mutableStateOf(false) }
    var showSizeStrip by remember { mutableStateOf(false) }
    var canvasZoom by remember { mutableFloatStateOf(1f) }
    var canvasPanOffset by remember { mutableStateOf(Offset.Zero) }
    var viewportTransform by remember { mutableStateOf(CanvasViewportTransform()) }
    val highResTileSource = remember(state.document) { resolveHighResTileSource(state.document) }
    val (coachStep, dismissCoachStep) = rememberCoachMarkState(context, state.coachResetToken)

    val layersActive = state.drawerExpanded && state.activeTab == DrawerTab.LAYERS && state.activeInspector == ActiveInspector.NONE
    val usesBrushSize = isPaintGroupTool(state.activeTool) ||
        isRetouchGroupTool(state.activeTool) ||
        (state.activeTool == CanvasTool.VECTOR && !(state.vectorPath.fillEnabled && state.vectorPath.closed)) ||
        (state.activeTool == CanvasTool.SHAPE && (!state.shapeFilled || state.shapeDrawMode == ShapeDrawMode.LINE))
    val usesOpacityOnly = state.activeTool == CanvasTool.FILL ||
        state.activeTool == CanvasTool.LASSO_FILL ||
        (state.activeTool == CanvasTool.VECTOR && state.vectorPath.fillEnabled && state.vectorPath.closed) ||
        (state.activeTool == CanvasTool.SHAPE && state.shapeFilled && state.shapeDrawMode != ShapeDrawMode.LINE)
    val activeGroupProjects = remember(state.recentProjects, state.activeGroupId) {
        val gid = state.activeGroupId
        if (gid == null) emptyList() else state.recentProjects.filter { it.groupId == gid }
    }
    val activeGroup = remember(state.projectGroups, state.activeGroupId) {
        val gid = state.activeGroupId
        if (gid == null) null else state.projectGroups.firstOrNull { it.id == gid }
    }
    val toolbarRenderState = ToolbarRenderState(
        canUndo = state.canUndo,
        canRedo = state.canRedo,
        compareActive = state.compareSplitEnabled,
        selectionActive = state.selectionState != null || isSelectionGroupTool(state.activeTool),
        handActive = isTransformGroupTool(state.activeTool),
        shapeActive = isShapeOrFillGroupTool(state.activeTool),
        rulerActive = state.drawingRuler.isAnyActive || state.canvasAppearance.showRuler || state.rulerPopoverOpen,
        openDocCount = state.openDocuments.size,
        activeGroupId = state.activeGroupId,
        groupProjectCount = activeGroupProjects.size,
        groupGalleryOpen = state.groupGalleryOpen,
        activeTool = state.activeTool,
        toolPopoverOpen = state.toolPopoverOpen,
        brushPickerOpen = state.brushPickerOpen,
        colorPickerOpen = state.colorPickerOpen,
        showSizeStrip = showSizeStrip,
        sizeRingInteractive = usesBrushSize || usesOpacityOnly,
        usesBrushSize = usesBrushSize,
        usesOpacityOnly = usesOpacityOnly,
        brushSizePx = state.activeBrushSizePx,
        brushOpacity = state.activeBrushOpacity,
        brushColor = state.activeBrushColor,
        layersActive = layersActive,
        toolVisibility = state.toolVisibility
    )
    val toolbarCallbacks = ToolbarCallbacks(
        onUndo = vm::undo,
        onRedo = vm::redo,
        onToggleCompare = vm::toggleCompareSplit,
        onToggleSelection = {
            val fallback = state.toolVisibility.firstVisibleIn(SelectionGroupTools) ?: CanvasTool.RECT_SELECT
            val next = if (isSelectionGroupTool(state.activeTool)) CanvasTool.BRUSH else fallback
            vm.selectTool(next)
        },
        onToggleHand = {
            val fallback = state.toolVisibility.firstVisibleIn(TransformGroupTools) ?: CanvasTool.PAN
            val next = if (isTransformGroupTool(state.activeTool)) CanvasTool.BRUSH else fallback
            vm.selectTool(next)
        },
        onToggleShape = {
            val fallback = state.toolVisibility.firstVisibleIn(ShapeOrFillGroupTools) ?: CanvasTool.SHAPE
            val next = if (isShapeOrFillGroupTool(state.activeTool)) CanvasTool.BRUSH else fallback
            vm.selectTool(next)
        },
        onOpenRuler = { vm.toggleRulerPopover() },
        onOpenGroupGallery = { vm.toggleGroupGallery(true) },
        onOpenOverflow = { overflowSheetOpen = true },
        onToggleToolPopover = {
            showSizeStrip = false
            vm.toggleToolPopover()
        },
        onTapActiveTool = {
            showSizeStrip = false
            if (isPaintGroupTool(state.activeTool)) vm.toggleBrushPicker() else vm.toggleToolPopover()
        },
        onToggleSizeStrip = { showSizeStrip = !showSizeStrip },
        onToggleColorPicker = {
            showSizeStrip = false
            vm.toggleColorPicker()
        },
        onOpenLayers = {
            showSizeStrip = false
            vm.selectTab(DrawerTab.LAYERS)
        },
        onExport = onExport,
        onOpenSettings = { vm.toggleAppSettingsSheet(true) },
        onBackToHome = onBackToHome,
        onSelectTool = { tool ->
            showSizeStrip = false
            vm.selectTool(tool)
        }
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioBackdrop)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val sc = state.textManagement.settings.shortcuts
                when {
                    matchesShortcutBinding(event, sc.nextLine) -> { vm.stepQueueNext(); true }
                    matchesShortcutBinding(event, sc.prevLine) -> { vm.stepQueuePrev(); true }
                    matchesShortcutBinding(event, sc.insertActiveLine) -> { vm.smartInsertActiveLine(); true }
                    matchesShortcutBinding(event, sc.toggleQueueTab) -> { vm.openTextManagementTab(TextPanelTab.QUEUE); true }
                    matchesShortcutBinding(event, sc.openFullTextTab) -> { vm.openTextManagementTab(TextPanelTab.FULL_TEXT); true }
                    state.activeTextEditor != null -> false
                    event.isCtrlPressed && event.isShiftPressed && event.key == Key.Z -> { vm.redo(); true }
                    event.isCtrlPressed && event.key == Key.Z -> { vm.undo(); true }
                    event.isCtrlPressed && event.key == Key.A -> { vm.selectAll(); true }
                    event.isCtrlPressed && event.key == Key.D -> { vm.deselect(); true }
                    event.isCtrlPressed && event.key == Key.J -> { vm.duplicateSelectedLayer(); true }
                    event.isCtrlPressed && event.key == Key.T -> { vm.toggleTransformDialog(true); true }
                    !event.isCtrlPressed && event.key == Key.B -> { vm.selectTool(CanvasTool.BRUSH); true }
                    !event.isCtrlPressed && event.key == Key.E -> { vm.selectTool(CanvasTool.ERASER); true }
                    !event.isCtrlPressed && event.key == Key.V -> { vm.selectTool(CanvasTool.PAN); true }
                    !event.isCtrlPressed && event.key == Key.H -> { vm.selectTool(CanvasTool.HAND); true }
                    !event.isCtrlPressed && event.key == Key.Z -> { vm.selectTool(CanvasTool.ZOOM); true }
                    else -> false
                }
            }
    ) {
        val isExpandedWidth = maxWidth >= 760.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Dark status-bar band so system icons remain crisp over bright/white comic strips
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StudioBackdrop)
                    .windowInsetsPadding(WindowInsets.statusBars)
            )

            // Workspace + Floating 2-column ToolGridPopover above the single BottomToolBar
            // (Open-projects strip removed from above toolbar and moved into the Top Toolbar's Photo/Group Gallery tool)
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (isExpandedWidth) {
                        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                CanvasViewport(
                                    renderedBitmap = state.renderedPreview,
                                    beforeBitmap = state.beforePreview,
                                    highResTileSource = highResTileSource,
                                    diffMetrics = state.diffMetrics,
                                    activeTool = state.activeTool,
                                    compareSplitEnabled = state.compareSplitEnabled,
                                    compareSplitFraction = state.compareSplitFraction,
                                    diffHeatmapEnabled = state.diffHeatmapEnabled,
                                    loupe = state.loupe,
                                    hudMessage = state.hudMessage,
                                    canvasBackdropMode = state.canvasBackdropMode,
                                    appearance = state.canvasAppearance,
                                    selectionState = state.selectionState,
                                    zoomCommand = state.zoomCommand,
                                    docWidthOverride = state.document?.width,
                                    docHeightOverride = state.document?.height,
                                    canUndo = state.canUndo,
                                    canRedo = state.canRedo,
                                    brushColor = state.activeBrushColor,
                                    brushSizePx = state.activeBrushSizePx,
                                    brushOpacity = state.activeBrushOpacity,
                                    brushMaskMode = state.brushPaintMaskMode,
                                    removeMaskPoints = state.removeMaskPoints,
                                    removeBrushRadiusNorm = state.removeBrushRadiusNorm,
                                    showRetouchMaskOverlay = state.showRetouchMaskOverlay,
                                    cloneSourceNorm = state.cloneSourceNorm,
                                    cloneSettingSource = state.cloneSettingSource,
                                    shapeDrawMode = state.shapeDrawMode,
                                    shapeFilled = state.shapeFilled,
                                    onCompareSplitChange = vm::updateCompareSplit,
                                    onTwoFingerUndo = { vm.undo() },
                                    onThreeFingerRedo = { vm.redo() },
                                    onZoomChange = vm::updateZoomReadout,
                                    suppressTapText = state.activeTextEditor != null,
                                    onOpenCanvasSettings = { vm.toggleCanvasSettingsSheet(true) },
                                    onViewportTransformChange = { z, p ->
                                        canvasZoom = z
                                        canvasPanOffset = p
                                    },
                                    onViewportTransform = { viewportTransform = it },
                                    onStrokeStart = vm::beginBrushStroke,
                                    onStrokeMove = vm::continueBrushStroke,
                                    onStrokeEnd = vm::endBrushStroke,
                                    onCancelStrokeForLoupe = vm::cancelBrushStrokeForLoupe,
                                    onBeginRemoveStroke = vm::beginRemoveStroke,
                                    onCancelRemoveStroke = vm::undoRemoveStroke,
                                    onPaintRemove = vm::appendRemoveStrokePoint,
                                    onPaintClone = vm::paintCloneStroke,
                                    onEndCloneStroke = vm::endCloneStroke,
                                    onPaintToneRetouch = vm::paintToneRetouchStroke,
                                    onEndToneRetouch = vm::endToneRetouchStroke,
                                    onTapText = vm::openTextEditorAt,
                                    onTapFill = vm::floodFillAt,
                                    onCommitLassoFill = vm::lassoFillPolygon,
                                    onTapMagicSelect = vm::magicSelectAt,
                                    onCommitSelection = vm::setSelection,
                                    onDeselectSelection = vm::deselect,
                                    onCommitShape = vm::drawShapeOnActiveLayer,
                                    onCommitCrop = vm::cropDocument,
                                    onUpdateLoupe = vm::updateLoupe,
                                    onCommitLoupeColor = vm::commitLoupeColor,
                                    modifier = Modifier.fillMaxSize()
                                )
                                val textEd = state.activeTextEditor
                                val docForText = state.document
                                if (docForText != null) {
                                    if (textEd != null) {
                                        TextCanvasOverlay(
                                            state = textEd,
                                            docWidth = docForText.width,
                                            docHeight = docForText.height,
                                            zoom = canvasZoom,
                                            panOffset = canvasPanOffset,
                                            viewportTransform = viewportTransform,
                                            onUpdate = vm::updateTextEditor,
                                            drawTextContent = true
                                        )
                                    } else if (
                                        state.placementState == null &&
                                        (state.activeTool == CanvasTool.TEXT || state.activeTool == CanvasTool.PAN)
                                    ) {
                                        val selTextLayer = docForText.layers.firstOrNull {
                                            it.id == state.selectedLayerId &&
                                                it.kind == LayerKind.TYPE_LAYER &&
                                                it.visible &&
                                                !it.locked &&
                                                it.textState != null &&
                                                it.textState.text.isNotEmpty()
                                        }
                                        val activeTf = state.activeTextTransform
                                        val isTransforming = selTextLayer != null &&
                                            state.transformingTextLayerId == selTextLayer.id &&
                                            activeTf != null
                                        val overlayText = if (isTransforming) activeTf else selTextLayer?.textState
                                        if (selTextLayer != null && overlayText != null) {
                                            TextCanvasOverlay(
                                                state = overlayText,
                                                docWidth = docForText.width,
                                                docHeight = docForText.height,
                                                zoom = canvasZoom,
                                                panOffset = canvasPanOffset,
                                                viewportTransform = viewportTransform,
                                                onUpdate = vm::updateTextLayerTransform,
                                                drawTextContent = isTransforming,
                                                onTransformStart = { vm.beginTextLayerTransform(selTextLayer.id) },
                                                onTransformEnd = vm::commitTextLayerTransform,
                                                onTapInside = if (state.activeTool == CanvasTool.TEXT) {
                                                    { vm.createTextLayerAbove(selTextLayer.id) }
                                                } else null
                                            )
                                        }
                                    }
                                }
                                state.placementState?.let { pl ->
                                    val doc = state.document
                                    if (doc != null) {
                                        ImagePlacementOverlay(
                                            image = pl.bitmap,
                                            docWidth = doc.width,
                                            docHeight = doc.height,
                                            txNorm = pl.txNorm,
                                            tyNorm = pl.tyNorm,
                                            scale = pl.scale,
                                            rotationDeg = pl.rotationDeg,
                                            onTransformChange = vm::updatePlacement,
                                            onCancel = vm::cancelPlacement,
                                            onCommit = vm::commitPlacement
                                        )
                                    }
                                }
                                if (state.activeTool == CanvasTool.CROP && state.document != null && state.activeTextEditor == null && state.placementState == null && !state.quadTransform.active) {
                                    CropEdgesOverlay(
                                        frame = state.cropFrame,
                                        docWidth = state.document.width,
                                        docHeight = state.document.height,
                                        viewportTransform = viewportTransform,
                                        onDragEdgeDelta = vm::updateCropEdge
                                    )
                                }
                                if (state.quadTransform.active && state.document != null) {
                                    PerspectiveTransformOverlay(
                                        state = state.quadTransform,
                                        previewBitmap = state.quadTransformPreviewBitmap,
                                        viewportTransform = viewportTransform,
                                        onUpdateCorners = vm::updateQuadTransformCorners
                                    )
                                }
                                if (state.activeTool == CanvasTool.VECTOR && state.document != null && !state.quadTransform.active && state.activeTextEditor == null && state.placementState == null) {
                                    VectorPathOverlay(
                                        state = state.vectorPath,
                                        strokeColor = state.activeBrushColor,
                                        strokeWidthPx = state.activeBrushSizePx,
                                        opacity = state.activeBrushOpacity,
                                        viewportTransform = viewportTransform,
                                        onUpdatePath = vm::updateVectorPath
                                    )
                                }
                                if (state.drawingRuler.isAnyActive && state.document != null && state.activeTextEditor == null && state.placementState == null && state.activeTool != CanvasTool.CROP) {
                                    DrawingRulerOverlay(
                                        ruler = state.drawingRuler,
                                        docWidth = state.document.width,
                                        docHeight = state.document.height,
                                        viewportTransform = viewportTransform,
                                        onUpdateRuler = vm::updateDrawingRuler
                                    )
                                }
                                if (state.showNavigatorMiniMap && state.activeTextEditor == null) {
                                    NavigatorMiniMap(
                                        previewBitmap = state.renderedPreview,
                                        zoom = canvasZoom,
                                        panOffset = canvasPanOffset,
                                        onZoomAction = { vm.sendZoomCommand(it) },
                                        onClose = { vm.toggleNavigatorMiniMap(false) },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = 62.dp, end = 10.dp)
                                    )
                                }
                                if (state.showReferenceWindow && state.activeTextEditor == null) {
                                    ReferenceWindowOverlay(
                                        referenceBitmap = state.referenceBitmap,
                                        onPickPhoto = onPickReferencePhoto,
                                        onSnapshotCanvas = vm::snapshotCanvasToReference,
                                        onClose = { vm.toggleReferenceWindow(false) },
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(top = 62.dp, start = 10.dp)
                                    )
                                }
                                if (state.activeTextEditor == null && state.toolVisibility.leftBarOrder.isNotEmpty()) {
                                    EdgeFloatingToolsColumn(
                                        entries = state.toolVisibility.leftBarOrder,
                                        state = toolbarRenderState,
                                        callbacks = toolbarCallbacks,
                                        isLeftEdge = true,
                                        modifier = Modifier
                                            .align(Alignment.CenterStart)
                                            .padding(top = 56.dp, bottom = 8.dp)
                                    )
                                }
                                if (state.activeTextEditor == null && state.toolVisibility.rightBarOrder.isNotEmpty()) {
                                    EdgeFloatingToolsColumn(
                                        entries = state.toolVisibility.rightBarOrder,
                                        state = toolbarRenderState,
                                        callbacks = toolbarCallbacks,
                                        isLeftEdge = false,
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .padding(top = 56.dp, bottom = 8.dp)
                                    )
                                }
                                if (state.activeTextEditor == null) {
                                    StudioMicroHeader(
                                        canUndo = state.canUndo,
                                        canRedo = state.canRedo,
                                        compareActive = state.compareSplitEnabled,
                                        selectionActive = state.selectionState != null || isSelectionGroupTool(state.activeTool),
                                        handActive = isTransformGroupTool(state.activeTool),
                                        shapeActive = isShapeOrFillGroupTool(state.activeTool),
                                        rulerActive = state.drawingRuler.isAnyActive || state.canvasAppearance.showRuler || state.rulerPopoverOpen,
                                        openDocCount = state.openDocuments.size,
                                        showSelectionButton = state.toolVisibility.isAnyVisible(SelectionGroupTools),
                                        showHandButton = state.toolVisibility.isAnyVisible(TransformGroupTools),
                                        showShapeButton = state.toolVisibility.isAnyVisible(ShapeOrFillGroupTools),
                                        toolbarState = toolbarRenderState,
                                        toolbarCallbacks = toolbarCallbacks,
                                        onUndo = vm::undo,
                                        onRedo = vm::redo,
                                        onToggleCompare = vm::toggleCompareSplit,
                                        onToggleSelection = {
                                            val fallback = state.toolVisibility.firstVisibleIn(SelectionGroupTools) ?: CanvasTool.RECT_SELECT
                                            val next = if (isSelectionGroupTool(state.activeTool)) CanvasTool.BRUSH else fallback
                                            vm.selectTool(next)
                                        },
                                        onToggleHand = {
                                            val fallback = state.toolVisibility.firstVisibleIn(TransformGroupTools) ?: CanvasTool.PAN
                                            val next = if (isTransformGroupTool(state.activeTool)) CanvasTool.BRUSH else fallback
                                            vm.selectTool(next)
                                        },
                                        onToggleShape = {
                                            val fallback = state.toolVisibility.firstVisibleIn(ShapeOrFillGroupTools) ?: CanvasTool.SHAPE
                                            val next = if (isShapeOrFillGroupTool(state.activeTool)) CanvasTool.BRUSH else fallback
                                            vm.selectTool(next)
                                        },
                                        onOpenCanvasSettings = { vm.toggleRulerPopover() },
                                        onOpenOverflow = { overflowSheetOpen = true },
                                        modifier = Modifier.align(Alignment.TopCenter)
                                    )
                                }
                            }
                            VerticalDivider(color = StudioDivider, thickness = 1.dp)
                            Column(
                                modifier = Modifier
                                    .width(360.dp)
                                    .fillMaxHeight()
                                    .background(StudioSheet)
                            ) {
                                DrawerContent(
                                    state = state,
                                    vm = vm,
                                    onImportAsset = onImportFile,
                                    onImportPhoto = onImportPhoto,
                                    onExport = onExport,
                                    onExportAtn = onExportAtn,
                                    onExportActionsJson = onExportActionsJson,
                                    onExportAsl = onExportAsl,
                                    onImportBrushes = onImportBrushes,
                                    onExportBrushesAbr = { onExportBrushesAbr(null) },
                                    onExportBrushesJson = { onExportBrushesJson(null) },
                                    onImportPattern = onImportPattern,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    } else {
                        val baseHeight = if (state.activeTab == DrawerTab.LAYERS) 384.dp else 310.dp
                        val tallHeight = if (state.activeTab == DrawerTab.LAYERS) 472.dp else 430.dp
                        val drawerHeight by animateDpAsState(
                            targetValue = if (state.drawerTall) tallHeight else baseHeight,
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                            label = "drawerHeight"
                        )

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            CanvasViewport(
                                renderedBitmap = state.renderedPreview,
                                beforeBitmap = state.beforePreview,
                                highResTileSource = highResTileSource,
                                diffMetrics = state.diffMetrics,
                                activeTool = state.activeTool,
                                compareSplitEnabled = state.compareSplitEnabled,
                                compareSplitFraction = state.compareSplitFraction,
                                diffHeatmapEnabled = state.diffHeatmapEnabled,
                                loupe = state.loupe,
                                hudMessage = state.hudMessage,
                                canvasBackdropMode = state.canvasBackdropMode,
                                appearance = state.canvasAppearance,
                                selectionState = state.selectionState,
                                zoomCommand = state.zoomCommand,
                                docWidthOverride = state.document?.width,
                                docHeightOverride = state.document?.height,
                                canUndo = state.canUndo,
                                canRedo = state.canRedo,
                                brushColor = state.activeBrushColor,
                                brushSizePx = state.activeBrushSizePx,
                                brushOpacity = state.activeBrushOpacity,
                                brushMaskMode = state.brushPaintMaskMode,
                                removeMaskPoints = state.removeMaskPoints,
                                removeBrushRadiusNorm = state.removeBrushRadiusNorm,
                                showRetouchMaskOverlay = state.showRetouchMaskOverlay,
                                cloneSourceNorm = state.cloneSourceNorm,
                                cloneSettingSource = state.cloneSettingSource,
                                shapeDrawMode = state.shapeDrawMode,
                                shapeFilled = state.shapeFilled,
                                onCompareSplitChange = vm::updateCompareSplit,
                                onTwoFingerUndo = { vm.undo() },
                                onThreeFingerRedo = { vm.redo() },
                                onZoomChange = vm::updateZoomReadout,
                                suppressTapText = state.activeTextEditor != null,
                                onOpenCanvasSettings = { vm.toggleCanvasSettingsSheet(true) },
                                onViewportTransformChange = { z, p ->
                                    canvasZoom = z
                                    canvasPanOffset = p
                                },
                                onViewportTransform = { viewportTransform = it },
                                onStrokeStart = vm::beginBrushStroke,
                                onStrokeMove = vm::continueBrushStroke,
                                onStrokeEnd = vm::endBrushStroke,
                                onCancelStrokeForLoupe = vm::cancelBrushStrokeForLoupe,
                                onBeginRemoveStroke = vm::beginRemoveStroke,
                                onCancelRemoveStroke = vm::undoRemoveStroke,
                                onPaintRemove = vm::appendRemoveStrokePoint,
                                onPaintClone = vm::paintCloneStroke,
                                onEndCloneStroke = vm::endCloneStroke,
                                onPaintToneRetouch = vm::paintToneRetouchStroke,
                                onEndToneRetouch = vm::endToneRetouchStroke,
                                onTapText = vm::openTextEditorAt,
                                onTapFill = vm::floodFillAt,
                                onCommitLassoFill = vm::lassoFillPolygon,
                                onTapMagicSelect = vm::magicSelectAt,
                                onCommitSelection = vm::setSelection,
                                onDeselectSelection = vm::deselect,
                                onCommitShape = vm::drawShapeOnActiveLayer,
                                onCommitCrop = vm::cropDocument,
                                onUpdateLoupe = vm::updateLoupe,
                                onCommitLoupeColor = vm::commitLoupeColor,
                                modifier = Modifier.fillMaxSize()
                            )
                            val textEd = state.activeTextEditor
                            val docForText = state.document
                            if (docForText != null) {
                                if (textEd != null) {
                                    TextCanvasOverlay(
                                        state = textEd,
                                        docWidth = docForText.width,
                                        docHeight = docForText.height,
                                        zoom = canvasZoom,
                                        panOffset = canvasPanOffset,
                                        viewportTransform = viewportTransform,
                                        onUpdate = vm::updateTextEditor,
                                        drawTextContent = true
                                    )
                                } else if (
                                    state.placementState == null &&
                                    (state.activeTool == CanvasTool.TEXT || state.activeTool == CanvasTool.PAN)
                                ) {
                                    val selTextLayer = docForText.layers.firstOrNull {
                                        it.id == state.selectedLayerId &&
                                            it.kind == LayerKind.TYPE_LAYER &&
                                            it.visible &&
                                            !it.locked &&
                                            it.textState != null &&
                                            it.textState.text.isNotEmpty()
                                    }
                                    val activeTf = state.activeTextTransform
                                    val isTransforming = selTextLayer != null &&
                                        state.transformingTextLayerId == selTextLayer.id &&
                                        activeTf != null
                                    val overlayText = if (isTransforming) activeTf else selTextLayer?.textState
                                    if (selTextLayer != null && overlayText != null) {
                                        TextCanvasOverlay(
                                            state = overlayText,
                                            docWidth = docForText.width,
                                            docHeight = docForText.height,
                                            zoom = canvasZoom,
                                            panOffset = canvasPanOffset,
                                            viewportTransform = viewportTransform,
                                            onUpdate = vm::updateTextLayerTransform,
                                            drawTextContent = isTransforming,
                                            onTransformStart = { vm.beginTextLayerTransform(selTextLayer.id) },
                                            onTransformEnd = vm::commitTextLayerTransform,
                                            onTapInside = if (state.activeTool == CanvasTool.TEXT) {
                                                { vm.createTextLayerAbove(selTextLayer.id) }
                                            } else null
                                        )
                                    }
                                }
                            }
                            state.placementState?.let { pl ->
                                val doc = state.document
                                if (doc != null) {
                                    ImagePlacementOverlay(
                                        image = pl.bitmap,
                                        docWidth = doc.width,
                                        docHeight = doc.height,
                                        txNorm = pl.txNorm,
                                        tyNorm = pl.tyNorm,
                                        scale = pl.scale,
                                        rotationDeg = pl.rotationDeg,
                                        onTransformChange = vm::updatePlacement,
                                        onCancel = vm::cancelPlacement,
                                        onCommit = vm::commitPlacement
                                    )
                                }
                            }
                            if (state.activeTool == CanvasTool.CROP && state.document != null && state.activeTextEditor == null && state.placementState == null && !state.quadTransform.active) {
                                CropEdgesOverlay(
                                    frame = state.cropFrame,
                                    docWidth = state.document.width,
                                    docHeight = state.document.height,
                                    viewportTransform = viewportTransform,
                                    onDragEdgeDelta = vm::updateCropEdge
                                )
                            }
                            if (state.quadTransform.active && state.document != null) {
                                PerspectiveTransformOverlay(
                                    state = state.quadTransform,
                                    previewBitmap = state.quadTransformPreviewBitmap,
                                    viewportTransform = viewportTransform,
                                    onUpdateCorners = vm::updateQuadTransformCorners
                                )
                            }
                            if (state.activeTool == CanvasTool.VECTOR && state.document != null && !state.quadTransform.active && state.activeTextEditor == null && state.placementState == null) {
                                VectorPathOverlay(
                                    state = state.vectorPath,
                                    strokeColor = state.activeBrushColor,
                                    strokeWidthPx = state.activeBrushSizePx,
                                    opacity = state.activeBrushOpacity,
                                    viewportTransform = viewportTransform,
                                    onUpdatePath = vm::updateVectorPath
                                )
                            }
                            if (state.drawingRuler.isAnyActive && state.document != null && state.activeTextEditor == null && state.placementState == null && state.activeTool != CanvasTool.CROP) {
                                DrawingRulerOverlay(
                                    ruler = state.drawingRuler,
                                    docWidth = state.document.width,
                                    docHeight = state.document.height,
                                    viewportTransform = viewportTransform,
                                    onUpdateRuler = vm::updateDrawingRuler
                                )
                            }
                            if (state.showNavigatorMiniMap && state.activeTextEditor == null) {
                                NavigatorMiniMap(
                                    previewBitmap = state.renderedPreview,
                                    zoom = canvasZoom,
                                    panOffset = canvasPanOffset,
                                    onZoomAction = vm::sendZoomCommand,
                                    onClose = { vm.toggleNavigatorMiniMap(false) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 62.dp, end = 10.dp)
                                )
                            }
                            if (state.showReferenceWindow && state.activeTextEditor == null) {
                                ReferenceWindowOverlay(
                                    referenceBitmap = state.referenceBitmap,
                                    onPickPhoto = onPickReferencePhoto,
                                    onSnapshotCanvas = vm::snapshotCanvasToReference,
                                    onClose = { vm.toggleReferenceWindow(false) },
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(top = 62.dp, start = 10.dp)
                                )
                            }
                            if (state.activeTextEditor == null && state.toolVisibility.leftBarOrder.isNotEmpty()) {
                                EdgeFloatingToolsColumn(
                                    entries = state.toolVisibility.leftBarOrder,
                                    state = toolbarRenderState,
                                    callbacks = toolbarCallbacks,
                                    isLeftEdge = true,
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .padding(top = 56.dp, bottom = 8.dp)
                                )
                            }
                            if (state.activeTextEditor == null && state.toolVisibility.rightBarOrder.isNotEmpty()) {
                                EdgeFloatingToolsColumn(
                                    entries = state.toolVisibility.rightBarOrder,
                                    state = toolbarRenderState,
                                    callbacks = toolbarCallbacks,
                                    isLeftEdge = false,
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .padding(top = 56.dp, bottom = 8.dp)
                                )
                            }
                            if (state.activeTextEditor == null) {
                                StudioMicroHeader(
                                    canUndo = state.canUndo,
                                    canRedo = state.canRedo,
                                    compareActive = state.compareSplitEnabled,
                                    selectionActive = state.selectionState != null || isSelectionGroupTool(state.activeTool),
                                    handActive = isTransformGroupTool(state.activeTool),
                                    shapeActive = isShapeOrFillGroupTool(state.activeTool),
                                    rulerActive = state.drawingRuler.isAnyActive || state.canvasAppearance.showRuler || state.rulerPopoverOpen,
                                    openDocCount = state.openDocuments.size,
                                    showSelectionButton = state.toolVisibility.isAnyVisible(SelectionGroupTools),
                                    showHandButton = state.toolVisibility.isAnyVisible(TransformGroupTools),
                                    showShapeButton = state.toolVisibility.isAnyVisible(ShapeOrFillGroupTools),
                                    toolbarState = toolbarRenderState,
                                    toolbarCallbacks = toolbarCallbacks,
                                    onUndo = vm::undo,
                                    onRedo = vm::redo,
                                    onToggleCompare = vm::toggleCompareSplit,
                                    onToggleSelection = {
                                        val fallback = state.toolVisibility.firstVisibleIn(SelectionGroupTools) ?: CanvasTool.RECT_SELECT
                                        val next = if (isSelectionGroupTool(state.activeTool)) CanvasTool.BRUSH else fallback
                                        vm.selectTool(next)
                                    },
                                    onToggleHand = {
                                        val fallback = state.toolVisibility.firstVisibleIn(TransformGroupTools) ?: CanvasTool.PAN
                                        val next = if (isTransformGroupTool(state.activeTool)) CanvasTool.BRUSH else fallback
                                        vm.selectTool(next)
                                    },
                                    onToggleShape = {
                                        val fallback = state.toolVisibility.firstVisibleIn(ShapeOrFillGroupTools) ?: CanvasTool.SHAPE
                                        val next = if (isShapeOrFillGroupTool(state.activeTool)) CanvasTool.BRUSH else fallback
                                        vm.selectTool(next)
                                    },
                                    onOpenCanvasSettings = { vm.toggleRulerPopover() },
                                    onOpenOverflow = { overflowSheetOpen = true },
                                    modifier = Modifier.align(Alignment.TopCenter)
                                )
                            }
                        }

                        if (state.drawerExpanded) {
                            DrawerGripHandle(
                                expanded = true,
                                tall = state.drawerTall,
                                onToggleExpand = vm::toggleDrawerExpanded,
                                onSetTall = vm::setDrawerTall
                            )
                        }

                        AnimatedVisibility(
                            visible = state.drawerExpanded,
                            enter = expandVertically(spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMedium)),
                            exit = shrinkVertically(spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMedium))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(drawerHeight)
                                    .background(StudioSheet)
                            ) {
                                DrawerContent(
                                    state = state,
                                    vm = vm,
                                    onImportAsset = onImportFile,
                                    onImportPhoto = onImportPhoto,
                                    onExport = onExport,
                                    onExportAtn = onExportAtn,
                                    onExportActionsJson = onExportActionsJson,
                                    onExportAsl = onExportAsl,
                                    onImportBrushes = onImportBrushes,
                                    onExportBrushesAbr = { onExportBrushesAbr(null) },
                                    onExportBrushesJson = { onExportBrushesJson(null) },
                                    onImportPattern = onImportPattern,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }

                // Dismiss scrim + ibisPaint-style floating RulerPopover anchored below header Ruler button
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.rulerPopoverOpen,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                                onClick = { vm.toggleRulerPopover(false) }
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 62.dp, end = 10.dp)
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() },
                                    onClick = {}
                                )
                        ) {
                            RulerPopover(
                                ruler = state.drawingRuler,
                                appearance = state.canvasAppearance,
                                zoomPercent = (state.zoomReadout * 100f).toInt(),
                                onUpdateRuler = vm::updateDrawingRuler,
                                onAddStraightPreset = vm::addStraightRulerPreset,
                                onSelectStraightPreset = vm::selectStraightRulerPreset,
                                onDeleteStraightPreset = vm::deleteSelectedStraightRulerPreset,
                                onZoomCommand = vm::sendZoomCommand,
                                onUpdateAppearance = vm::updateCanvasAppearance,
                                onAddHGuide = { vm.addHorizontalGuide(0.5f) },
                                onAddVGuide = { vm.addVerticalGuide(0.5f) },
                                onClearGuides = vm::clearGuides
                            )
                        }
                    }
                }

                // Dismiss scrim + anchored 2-column ToolGridPopover right above BottomToolBar
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.toolPopoverOpen,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                                onClick = vm::dismissToolPopover
                            )
                    ) {
                        ToolGridPopover(
                            activeTool = state.activeTool,
                            activeInspector = state.activeInspector,
                            onSelectTool = vm::selectTool,
                            toolVisibility = state.toolVisibility,
                            groupPrimaryTools = state.groupPrimaryTools,
                            onOpenSettings = {
                                vm.dismissToolPopover()
                                vm.toggleAppSettingsSheet(true)
                            },
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 6.dp, bottom = 2.dp)
                        )
                    }
                }

                // Dismiss scrim + compact darkroom "Warna" ColorPickerPanel cleanly above BottomToolBar
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.colorPickerOpen,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.52f))
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                                onClick = vm::dismissColorPicker
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .widthIn(max = 420.dp)
                                .padding(horizontal = 6.dp)
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() },
                                    onClick = {}
                                )
                        ) {
                            ColorPickerPanel(
                                selectedColor = state.activeBrushColor,
                                previousColor = state.previousBrushColor,
                                opacity = state.activeBrushOpacity,
                                savedPaletteColors = state.savedPaletteColors,
                                recentColors = state.recentBrushColors,
                                onColorChange = vm::updateBrushColor,
                                onOpacityChange = vm::updateBrushOpacity,
                                onSaveCurrentColor = vm::savePaletteColor,
                                onDismiss = vm::dismissColorPicker
                            )
                        }
                    }
                }

                // Dismiss scrim + Studio Kuas BrushPickerPanel cleanly above BottomToolBar
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.brushPickerOpen,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.52f))
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                                onClick = vm::dismissBrushPicker
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .widthIn(max = 460.dp)
                                .padding(horizontal = 6.dp)
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() },
                                    onClick = {}
                                )
                        ) {
                            BrushPickerPanel(
                                brushes = state.brushes,
                                activeBrushId = state.activeBrushId,
                                activeBrushSizePx = state.activeBrushSizePx,
                                activeBrushOpacity = state.activeBrushOpacity,
                                brushHardness = state.brushHardness,
                                brushSpacing = state.brushSpacing,
                                brushScatter = state.brushScatter,
                                brushColor = state.activeBrushColor,
                                brushStabilizer = state.brushStabilizer,
                                searchQuery = state.brushSearchQuery,
                                onSearchChange = vm::updateBrushSearchQuery,
                                onSelectBrush = vm::selectBrush,
                                onSizeChange = vm::updateBrushSize,
                                onOpacityChange = vm::updateBrushOpacity,
                                onHardnessChange = vm::updateBrushHardness,
                                onSpacingChange = vm::updateBrushSpacing,
                                onScatterChange = vm::updateBrushScatter,
                                onUpdateStabilizer = vm::updateBrushStabilizer,
                                onCreateBrush = vm::createCustomBrush,
                                onDuplicateBrush = vm::duplicateBrush,
                                onRenameBrush = vm::renameBrush,
                                onDeleteBrush = vm::deleteBrush,
                                onImportBrushes = onImportBrushes,
                                onExportAbr = onExportBrushesAbr,
                                onExportJson = onExportBrushesJson,
                                onDismiss = vm::dismissBrushPicker
                            )
                        }
                    }
                }

                // Dismissible first-time coach-mark tooltips (sequential, persisted in SharedPreferences)
                val showCoach = coachStep != null &&
                    state.activeTextEditor == null &&
                    !state.toolPopoverOpen &&
                    !state.colorPickerOpen &&
                    !state.brushPickerOpen &&
                    !state.drawerExpanded &&
                    state.placementState == null
                if (showCoach) {
                    val coachAlignment = when (coachStep) {
                        CoachMarkStep.UNDO_REDO -> Alignment.TopStart
                        CoachMarkStep.PINCH_ZOOM -> Alignment.TopCenter
                        CoachMarkStep.BRUSH_BAR -> Alignment.BottomCenter
                        null -> Alignment.TopCenter
                    }
                    val coachPadding = when (coachStep) {
                        CoachMarkStep.UNDO_REDO -> Modifier.padding(start = 10.dp, top = 60.dp)
                        CoachMarkStep.PINCH_ZOOM -> Modifier.padding(top = 62.dp, start = 12.dp, end = 12.dp)
                        CoachMarkStep.BRUSH_BAR -> Modifier.padding(bottom = 54.dp, start = 12.dp, end = 12.dp)
                        null -> Modifier
                    }
                    CoachMarkBubble(
                        step = coachStep,
                        onDismiss = dismissCoachStep,
                        modifier = Modifier
                            .align(coachAlignment)
                            .then(coachPadding)
                    )
                }
            }

            // Always pinned stationary at the bottom — never pushed upward by soft keyboard
            BottomToolBar(
                activeTool = state.activeTool,
                activeTab = state.activeTab,
                activeInspector = state.activeInspector,
                drawerExpanded = state.drawerExpanded,
                toolPopoverOpen = state.toolPopoverOpen,
                colorPickerOpen = state.colorPickerOpen,
                brushPickerOpen = state.brushPickerOpen,
                activeBrushName = state.brushes.firstOrNull { it.id == state.activeBrushId }?.name ?: "Kuas",
                activeLayerName = state.document?.layers?.firstOrNull { it.id == state.selectedLayerId }?.name.orEmpty(),
                layerCount = state.document?.layers?.size ?: 0,
                brushSizePx = state.activeBrushSizePx,
                brushOpacity = state.activeBrushOpacity,
                brushColor = state.activeBrushColor,
                brushMaskMode = state.brushPaintMaskMode,
                removePointCount = state.removeMaskPoints.size,
                isApplyingRemove = state.isApplyingRemove,
                cloneSourceLocked = state.cloneSourceLocked,
                cloneSettingSource = state.cloneSettingSource,
                maskRevealMode = state.maskPaintReveal,
                selectionTolerance = state.selectionTolerance,
                selectionState = state.selectionState,
                shapeDrawMode = state.shapeDrawMode,
                shapeFilled = state.shapeFilled,
                cropResultWidthPx = state.document?.let { state.cropFrame.resultWidthPx(it.width) } ?: 0,
                cropResultHeightPx = state.document?.let { state.cropFrame.resultHeightPx(it.height) } ?: 0,
                cropModified = state.cropFrame.isModified(),
                toneRange = state.toneRange,
                spongeMode = state.spongeMode,
                quadTransformActive = state.quadTransform.active,
                quadTransformMode = state.quadTransform.mode,
                vectorNodeCount = state.vectorPath.nodes.size,
                vectorClosed = state.vectorPath.closed,
                vectorFillEnabled = state.vectorPath.fillEnabled,
                toolVisibility = state.toolVisibility,
                showSizeStripExternal = showSizeStrip,
                onShowSizeStripChange = { showSizeStrip = it },
                toolbarState = toolbarRenderState,
                toolbarCallbacks = toolbarCallbacks,
                onSelectTool = vm::selectTool,
                onSelectToneRange = vm::setToneRange,
                onSelectSpongeMode = vm::setSpongeMode,
                onStartQuadTransform = vm::startQuadTransform,
                onSelectQuadTransformMode = vm::selectQuadTransformMode,
                onResetQuadTransform = vm::resetQuadTransform,
                onCancelQuadTransform = vm::cancelQuadTransform,
                onApplyQuadTransform = vm::applyQuadTransform,
                onSelectShapeMode = vm::setShapeDrawMode,
                onToggleShapeFilled = vm::toggleShapeFilled,
                onAddSolidColorLayer = vm::addSolidColorLayer,
                onOpenComicPanels = { vm.openComicSheet(ComicSheetTab.PANELS) },
                onOpenSpeechBubbles = { vm.openComicSheet(ComicSheetTab.BUBBLES) },
                onToggleVectorClosed = vm::toggleVectorClosed,
                onToggleVectorFill = vm::toggleVectorFill,
                onUndoVectorNode = vm::undoVectorNode,
                onClearVectorPath = vm::clearVectorPath,
                onApplyVectorPath = vm::applyVectorPath,
                onZoomAction = vm::sendZoomCommand,
                onQuickAddText = { vm.openTextEditorAt(0.5f, 0.44f) },
                onResetCrop = vm::resetCropFrame,
                onCancelCrop = vm::cancelCropTool,
                onApplyCrop = vm::applyCropFrame,
                onOpenSettings = { vm.toggleAppSettingsSheet(true) },
                onToggleToolPopover = vm::toggleToolPopover,
                onToggleColorPicker = vm::toggleColorPicker,
                onToggleBrushPicker = vm::toggleBrushPicker,
                onBrushSizeChange = vm::updateBrushSize,
                onBrushOpacityChange = vm::updateBrushOpacity,
                onBrushColorChange = vm::updateBrushColor,
                onToggleBrushMaskMode = vm::toggleBrushMaskMode,
                onUndoRemoveStroke = vm::undoRemoveStroke,
                onApplyRemove = vm::applyRemoveStroke,
                onClearRemove = vm::clearRemoveMask,
                onPickCloneSource = vm::startPickingCloneSource,
                onToggleCloneLock = vm::toggleCloneSourceLock,
                onToggleMaskMode = vm::toggleMaskPaintMode,
                onAdjustTolerance = vm::adjustSelectionTolerance,
                onSelectAll = vm::selectAll,
                onDeselect = vm::deselect,
                onInvertSelection = vm::invertSelection,
                onClearSelectionContent = {
                    val targetId = state.selectedLayerId ?: state.document?.layers?.lastOrNull()?.id
                    if (targetId != null) vm.clearLayer(targetId)
                },
                onToggleCollapsePanel = {
                    if (state.toolPopoverOpen) vm.dismissToolPopover() else vm.toggleDrawerExpanded()
                },
                onOpenLayers = { vm.selectTab(DrawerTab.LAYERS) },
                onExport = onExport,
                onBackToHome = onBackToHome
            )
        }

        // Floating TextEditorPanel overlay — ONLY this panel glides above the keyboard,
        // leaving the header, document tabs, canvas frame, and BottomToolBar completely anchored.
        val activeText = state.activeTextEditor
        if (activeText != null) {
            val tmCallbacks = remember(vm, onImportScriptTxt, onExportScriptTxt, onImportTextStylesJson, onExportTextStylesJson) {
                TextManagementCallbacks(
                    onUpdateFullScript = vm::updateFullScript,
                    onPasteFullScript = vm::pasteFullScript,
                    onSetSearch = vm::setScriptSearchQuery,
                    onReplaceAll = vm::replaceAllInFullScript,
                    onImportScriptTxt = onImportScriptTxt,
                    onExportScriptTxt = onExportScriptTxt,
                    onSelectPage = vm::selectScriptPage,
                    onSelectLine = vm::selectScriptLine,
                    onQueueNext = vm::stepQueueNext,
                    onQueuePrev = vm::stepQueuePrev,
                    onSmartInsertActive = vm::smartInsertActiveLine,
                    onToggleLineProcessed = vm::toggleQueueLineProcessed,
                    onResetQueue = vm::resetQueueProgress,
                    onSetQueueFilter = vm::setScriptQueueFilter,
                    onTogglePanelExpanded = vm::toggleTextPanelExpanded,
                    onSetPanelExpanded = vm::setTextPanelExpanded,
                    onAddPrefix = vm::addScriptPrefix,
                    onUpdatePrefix = vm::updateScriptPrefix,
                    onDeletePrefix = vm::deleteScriptPrefix,
                    onTogglePrefixEnabled = vm::toggleScriptPrefixEnabled,
                    onTogglePrefixIgnored = vm::toggleScriptPrefixIgnored,
                    onSelectFolder = vm::selectStyleFolder,
                    onAddFolder = vm::addStyleFolder,
                    onDeleteFolder = vm::deleteStyleFolder,
                    onUpsertStyle = vm::createOrUpdateTextStyle,
                    onDuplicateStyle = vm::duplicateTextStyle,
                    onRenameStyle = vm::renameTextStyle,
                    onDeleteStyle = vm::deleteTextStyle,
                    onReorderStyle = vm::reorderTextStyle,
                    onCopyStyleFromCanvas = vm::copyStyleFromActiveText,
                    onApplyStyle = vm::applyTextStylePreset,
                    onImportStylesJson = onImportTextStylesJson,
                    onImportStylesFromUrl = vm::importTextStylesFromUrl,
                    onExportStylesJson = onExportTextStylesJson,
                    onUpdateSettings = vm::updateTextScriptSettings
                )
            }
            TextEditorPanel(
                state = activeText,
                customFonts = state.customFonts,
                canMoveOrder = activeText.editingLayerId != null,
                onUpdate = vm::updateTextEditor,
                onMoveLayerOrder = vm::moveEditingTextLayerOrder,
                onInstallFont = onInstallFont,
                onDeleteFont = onDeleteFont,
                onCancel = vm::cancelTextEditor,
                onCommit = vm::commitTextEditor,
                googleFontResults = state.googleFontResults,
                googleFontSearching = state.googleFontSearching,
                googleFontInstallingFamily = state.googleFontInstallingFamily,
                googleFontError = state.googleFontError,
                onSearchGoogleFonts = vm::searchGoogleFonts,
                onInstallGoogleFont = { fam -> vm.installGoogleFont(context, fam) },
                textManagement = state.textManagement,
                tmCallbacks = tmCallbacks,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 620.dp)
            )
        }
    }

    if (state.groupGalleryOpen && activeGroup != null) {
        GroupGallerySheet(
            group = activeGroup,
            projects = activeGroupProjects,
            activeDocId = state.activeDocId,
            dirtyFlags = state.dirtyFlags,
            onSelectProject = { rec -> vm.openProject(rec, enteredGroupId = activeGroup.id) },
            onAddImagesToGroup = onAddImagesToActiveGroup,
            onAddBlankToGroup = { vm.createBlankProject(960, 1280, "Untitled", groupId = activeGroup.id) },
            onDismiss = { vm.toggleGroupGallery(false) }
        )
    }

    if (overflowSheetOpen) {
        val active = state.document
        ModalBottomSheet(
            onDismissRequest = { overflowSheetOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = StudioSheet,
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 8.dp)
                        .width(34.dp)
                        .height(3.dp)
                        .background(InkMuted.copy(alpha = 0.5f))
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Dokumen",
                        style = MaterialTheme.typography.titleSmall,
                        color = InkPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    if (active != null) {
                        Text(
                            text = "${active.width}×${active.height} · ${(state.zoomReadout * 100).toInt()}%",
                            style = NumericReadoutStyle.copy(fontSize = 11.sp),
                            color = InkMuted
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)

                SheetActionRow(Icons.Rounded.NoteAdd, "Kanvas baru", InkPrimary) {
                    overflowSheetOpen = false
                    onCreateBlank()
                }
                SheetActionRow(Icons.Rounded.PhotoLibrary, "Buka foto sebagai tab baru", InkPrimary) {
                    overflowSheetOpen = false
                    onImportNewPhoto()
                }
                SheetActionRow(Icons.Rounded.AddPhotoAlternate, "Tambah foto (layer)", InkPrimary) {
                    overflowSheetOpen = false
                    onImportPhoto()
                }
                SheetActionRow(Icons.Rounded.FolderOpen, "Impor PSD / LUT / preset", InkPrimary) {
                    overflowSheetOpen = false
                    onImportFile()
                }

                HorizontalDivider(color = StudioDivider, thickness = 1.dp)

                SheetActionRow(Icons.Rounded.Tune, "Kanvas & Zoom (Guide / Grid / Ruler)", InkPrimary) {
                    overflowSheetOpen = false
                    vm.toggleCanvasSettingsSheet(true)
                }
                SheetActionRow(Icons.Rounded.History, "Riwayat Perubahan (History)", InkPrimary) {
                    overflowSheetOpen = false
                    vm.toggleHistorySheet(true)
                }
                SheetActionRow(Icons.Rounded.OpenWith, "Transformasi Numerik (Ctrl+T)", InkPrimary) {
                    overflowSheetOpen = false
                    vm.toggleTransformDialog(true)
                }
                SheetActionRow(Icons.Rounded.Settings, "Pengaturan & Visibilitas Tools", InkPrimary) {
                    overflowSheetOpen = false
                    vm.toggleAppSettingsSheet(true)
                }

                HorizontalDivider(color = StudioDivider, thickness = 1.dp)

                SheetActionRow(
                    Icons.Rounded.Map,
                    if (state.showNavigatorMiniMap) "Sembunyikan Navigator Mini-Map" else "Navigator Mini-Map",
                    if (state.showNavigatorMiniMap) AccentIvory else InkPrimary
                ) {
                    overflowSheetOpen = false
                    vm.toggleNavigatorMiniMap()
                }
                SheetActionRow(
                    Icons.Rounded.PictureInPictureAlt,
                    if (state.showReferenceWindow) "Sembunyikan Jendela Referensi" else "Jendela Referensi",
                    if (state.showReferenceWindow) AccentIvory else InkPrimary
                ) {
                    overflowSheetOpen = false
                    vm.toggleReferenceWindow()
                }
                SheetActionRow(Icons.Rounded.Movie, "Timelapse & Ekspor GIF", InkPrimary) {
                    overflowSheetOpen = false
                    vm.openTimelapseSheet()
                }

                HorizontalDivider(color = StudioDivider, thickness = 1.dp)

                SheetActionRow(Icons.Rounded.Image, "Simpan sebagai PNG", InkPrimary) {
                    overflowSheetOpen = false
                    onExport(ExportFormat.PNG)
                }
                SheetActionRow(Icons.Rounded.Photo, "Simpan sebagai JPG", InkPrimary) {
                    overflowSheetOpen = false
                    onExport(ExportFormat.JPG)
                }
                SheetActionRow(Icons.Rounded.Image, "Simpan sebagai WebP", InkPrimary) {
                    overflowSheetOpen = false
                    onExport(ExportFormat.WEBP)
                }
                SheetActionRow(Icons.Rounded.PictureAsPdf, "Simpan sebagai PDF", InkPrimary) {
                    overflowSheetOpen = false
                    onExport(ExportFormat.PDF)
                }
                SheetActionRow(Icons.Rounded.GifBox, "Simpan sebagai GIF", InkPrimary) {
                    overflowSheetOpen = false
                    onExport(ExportFormat.GIF)
                }
                SheetActionRow(Icons.Rounded.Layers, "Simpan sebagai PSD", InkPrimary) {
                    overflowSheetOpen = false
                    onExport(ExportFormat.PSD)
                }

                HorizontalDivider(color = StudioDivider, thickness = 1.dp)

                SheetActionRow(Icons.AutoMirrored.Rounded.ArrowBack, "Kembali ke Beranda", AccentCoral) {
                    overflowSheetOpen = false
                    onBackToHome()
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (state.showCanvasSettingsSheet) {
        CanvasSettingsSheet(
            zoomPercent = (state.zoomReadout * 100f).toInt(),
            appearance = state.canvasAppearance,
            onZoomCommand = vm::sendZoomCommand,
            onUpdateAppearance = vm::updateCanvasAppearance,
            onAddHGuide = { vm.addHorizontalGuide(0.5f) },
            onAddVGuide = { vm.addVerticalGuide(0.5f) },
            onClearGuides = vm::clearGuides,
            onDismiss = { vm.toggleCanvasSettingsSheet(false) }
        )
    }

    if (state.showHistorySheet) {
        HistorySheet(
            entries = state.historyEntries,
            activeIndex = state.historyIndex,
            onJumpToIndex = vm::jumpToHistory,
            onDismiss = { vm.toggleHistorySheet(false) }
        )
    }

    if (state.showTransformDialog) {
        val targetLayer = state.document?.layers?.firstOrNull { it.id == state.selectedLayerId }
            ?: state.document?.layers?.lastOrNull()
        if (targetLayer != null) {
            TransformLayerDialog(
                layer = targetLayer,
                onFlipH = vm::flipSelectedLayerHorizontal,
                onFlipV = vm::flipSelectedLayerVertical,
                onOpenPerspectiveTransform = vm::startQuadTransform,
                onApply = { ox, oy, sx, sy, rot ->
                    vm.updateLayerTransform(targetLayer.id, ox, oy, sx, sy, rot, recordUndo = true)
                },
                onDismiss = { vm.toggleTransformDialog(false) }
            )
        }
    }

    if (state.showComicSheet) {
        ComicToolsSheet(
            initialTab = state.comicSheetTab,
            onCreatePanelLayer = vm::createComicPanelLayer,
            onCreateBubbleLayer = vm::createSpeechBubbleLayer,
            onDismiss = vm::dismissComicSheet
        )
    }

    if (state.showTimelapseSheet) {
        TimelapseSheet(
            frames = state.timelapseFrames,
            docName = state.document?.name ?: "Kroma",
            onExportGif = onExportTimelapseGif,
            onClearFrames = vm::clearTimelapseFrames,
            onDismiss = vm::dismissTimelapseSheet
        )
    }
}

@Composable
private fun DrawerContent(
    state: KromaUiState,
    vm: KromaViewModel,
    onImportAsset: () -> Unit,
    onImportPhoto: () -> Unit,
    onExport: (ExportFormat) -> Unit,
    onExportAtn: (String?) -> Unit,
    onExportActionsJson: () -> Unit,
    onExportAsl: (String?) -> Unit,
    onImportBrushes: () -> Unit,
    onExportBrushesAbr: () -> Unit,
    onExportBrushesJson: () -> Unit,
    onImportPattern: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        // Single contextual inspector switcher row when Adjust / Styles (ASL) / Actions (ATN) is active
        if (state.activeInspector != ActiveInspector.NONE) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(StudioBackdrop)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val items = listOf(
                    DrawerTab.ADJUST to "Adjust",
                    DrawerTab.FILTERS to "Filter",
                    DrawerTab.STYLES to "FX / ASL",
                    DrawerTab.ACTIONS to "Actions",
                    DrawerTab.ASSETS to "Library"
                )
                items.forEach { (tab, label) ->
                    val selected = state.activeTab == tab
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                            .background(if (selected) StudioCardElevated else StudioBackdrop)
                            .clickable { vm.selectTab(tab) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = if (selected) AccentIvory else InkSecondary
                        )
                    }
                }
            }
            HorizontalDivider(color = StudioDivider, thickness = 1.dp)
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (state.activeTab) {
                DrawerTab.LAYERS -> LayersAtelierPanel(
                    state = state,
                    onSelectLayer = vm::selectLayer,
                    onSelectSelectionLayer = vm::selectSelectionLayer,
                    onToggleVisibility = vm::toggleLayerVisibility,
                    onOpacityChange = vm::updateLayerOpacity,
                    onFillChange = vm::updateLayerFill,
                    onBlendModeChange = vm::updateLayerBlendMode,
                    onToggleMask = vm::toggleLayerMask,
                    onToggleClip = vm::toggleLayerClip,
                    onToggleAlphaLock = vm::toggleLayerAlphaLock,
                    onMoveOrder = vm::moveLayerOrder,
                    onFlipHorizontal = vm::flipSelectedLayerHorizontal,
                    onFlipVertical = vm::flipSelectedLayerVertical,
                    onMergeDown = vm::mergeSelectedLayerDown,
                    onAddBlank = vm::addBlankLayer,
                    onAddDuplicate = vm::duplicateSelectedLayer,
                    onAddAdjustment = vm::addAdjustmentLayer,
                    onAddColorFill = vm::addSolidColorLayer,
                    onAddPhoto = onImportPhoto,
                    onDeleteSelected = vm::deleteSelectedLayer,
                    onSelectTool = vm::selectTool,
                    onSelectBackdrop = vm::setCanvasBackdropMode,
                    onStyleChange = vm::updateSelectedStyle,
                    onImportAsl = onImportAsset,
                    onExport = onExport,
                    onRenameLayer = vm::renameLayer,
                    onToggleLock = vm::toggleLayerLock,
                    onGroupSelected = vm::groupSelectedLayers,
                    onUngroup = vm::ungroupLayer,
                    onToggleGroupExpanded = vm::toggleGroupExpanded,
                    onToggleMultiSelect = vm::toggleMultiSelectLayer,
                    onMergeVisible = vm::mergeVisibleLayers,
                    onFlattenImage = vm::flattenImage,
                    onCopyLayer = vm::copyLayer,
                    onPasteLayer = vm::pasteLayer,
                    onClearLayer = vm::clearLayer,
                    onEditTextLayer = vm::editTextLayer,
                    onSearchChange = vm::updateLayerSearchQuery,
                    onOpenTransform = { vm.toggleTransformDialog(true) },
                    onSelectAll = vm::selectAll,
                    onDeselect = vm::deselect,
                    onInvertSelection = vm::invertSelection,
                    onToggleStylesExpanded = vm::toggleLayerStylesExpanded,
                    onToggleEffectsVisible = vm::toggleLayerEffectsVisible,
                    onToggleLayerEffect = vm::toggleLayerEffect,
                    onClearLayerStyle = vm::clearLayerStyle,
                    onOpenStylesForLayer = vm::openStylesForLayer
                )
                DrawerTab.ADJUST -> AdjustCurvesPanel(
                    state = state,
                    onSelectChannel = vm::selectCurveChannel,
                    onCurveChange = vm::updateCurvePoints,
                    onResetCurve = vm::resetActiveCurve,
                    onAdjustChange = vm::updateActiveAdjustment
                )
                DrawerTab.FILTERS -> FiltersStudioPanel(
                    state = state,
                    filterState = state.studioFilter,
                    onSelectCategory = vm::selectFilterCategory,
                    onSelectFilter = vm::selectStudioFilter,
                    onParamsChange = vm::updateStudioFilterParams,
                    onResetParams = vm::resetStudioFilterParams,
                    onToggleCompareOriginal = vm::toggleStudioFilterCompare,
                    onCancelFilter = vm::cancelStudioFilter,
                    onApplyFilter = vm::applyStudioFilter
                )
                DrawerTab.STYLES -> LayerStylesStudioPanel(
                    state = state,
                    onStyleChange = vm::updateSelectedStyle,
                    onApplyImportedStyle = vm::applyImportedStyle,
                    onSavePreset = vm::saveCurrentStylePreset,
                    onDuplicatePreset = vm::duplicateStylePreset,
                    onRenamePreset = vm::renameStylePreset,
                    onDeletePreset = vm::deleteStylePreset,
                    onToggleFavorite = vm::toggleStyleFavorite,
                    onResetAll = vm::resetSelectedLayerStyle,
                    onRasterize = vm::rasterizeSelectedLayerStyle,
                    onSearchChange = vm::updateStyleSearchQuery,
                    onFilterChange = vm::updateStyleFilterTab,
                    onSortChange = vm::updateStyleSortMode,
                    onImportAsl = onImportAsset,
                    onExportAsl = onExportAsl,
                    onImportPattern = onImportPattern
                )
                DrawerTab.ACTIONS -> ActionsStudioPanel(
                    state = state,
                    onSelectSet = vm::selectActionSet,
                    onToggleExpanded = vm::toggleActionExpanded,
                    onToggleFavorite = vm::toggleActionFavorite,
                    onCreateAction = vm::createNewAction,
                    onRenameAction = vm::renameAction,
                    onDuplicateAction = vm::duplicateAction,
                    onDeleteAction = vm::deleteAction,
                    onStartRecording = vm::startRecordingAction,
                    onStopRecording = vm::stopRecordingAction,
                    onStopPlayback = vm::stopPlayback,
                    onRunSet = vm::runActionSet,
                    onPlayFolder = vm::playEntireFolder,
                    onRunStep = vm::runSingleActionStep,
                    onSelectStep = vm::selectActionStep,
                    onToggleStep = vm::toggleActionStepEnabled,
                    onToggleStepDialog = vm::toggleActionStepDialog,
                    onMoveStep = vm::moveActionStep,
                    onDeleteStep = vm::deleteActionStep,
                    onUpdateStepOp = vm::updateActionStepOp,
                    onSearchChange = vm::updateActionSearchQuery,
                    onFilterChange = vm::updateActionFilterTab,
                    onDismissReport = vm::dismissPlaybackReport,
                    onImportFile = onImportAsset,
                    onExportAtn = onExportAtn,
                    onExportJson = onExportActionsJson
                )
                DrawerTab.ASSETS -> AssetsVaultPanel(
                    state = state,
                    onSelectBrush = vm::selectBrush,
                    onOpenBrushPicker = vm::toggleBrushPicker,
                    onImportBrushes = onImportBrushes,
                    onExportBrushesAbr = onExportBrushesAbr,
                    onExportBrushesJson = onExportBrushesJson,
                    onToggleMaskPaintMode = vm::toggleMaskPaintMode,
                    onApplyGradient = vm::addGradientLayer,
                    onImportAsset = onImportAsset,
                    onSwitchPlate = vm::loadSamplePlate
                )
            }
        }
    }
}

private fun matchesShortcutBinding(event: KeyEvent, bindingRaw: String): Boolean {
    val cleaned = bindingRaw.trim()
    if (cleaned.isEmpty()) return false
    val parts = cleaned.split('+').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    if (parts.isEmpty()) return false
    val needCtrl = "ctrl" in parts || "control" in parts
    val needShift = "shift" in parts
    val needAlt = "alt" in parts
    if (event.isCtrlPressed != needCtrl) return false
    if (event.isShiftPressed != needShift) return false
    if (event.isAltPressed != needAlt) return false
    val keyToken = parts.lastOrNull { it !in setOf("ctrl", "control", "shift", "alt") } ?: return false
    val expectedKey = when (keyToken) {
        "down", "arrowdown" -> Key.DirectionDown
        "up", "arrowup" -> Key.DirectionUp
        "left", "arrowleft" -> Key.DirectionLeft
        "right", "arrowright" -> Key.DirectionRight
        "enter", "return" -> Key.Enter
        "space" -> Key.Spacebar
        "tab" -> Key.Tab
        "q" -> Key.Q
        "e" -> Key.E
        "n" -> Key.N
        "p" -> Key.P
        "i" -> Key.I
        "t" -> Key.T
        "s" -> Key.S
        "j" -> Key.J
        "k" -> Key.K
        "l" -> Key.L
        "m" -> Key.M
        "f" -> Key.F
        "g" -> Key.G
        "r" -> Key.R
        "w" -> Key.W
        "x" -> Key.X
        "y" -> Key.Y
        "a" -> Key.A
        "b" -> Key.B
        "c" -> Key.C
        "d" -> Key.D
        "v" -> Key.V
        "z" -> Key.Z
        else -> return false
    }
    return event.key == expectedKey
}

