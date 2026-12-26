package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.ListAlt
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NavigateBefore
import androidx.compose.material.icons.rounded.NavigateNext
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.example.engine.data.TextManagementRepository
import com.example.engine.text.TextManagementState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.data.CustomFontRecord
import com.example.engine.data.GoogleFontResult
import com.example.engine.model.CanvasViewportTransform
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextPanelTab
import com.example.engine.model.TextTransformHandle
import com.example.engine.model.TextTransformMatrix
import com.example.engine.model.TextWarpStyle
import com.example.engine.retouch.SelectionEngine
import com.example.engine.shader.TextRenderer
import com.example.engine.shader.TextWarpEngine
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentCoralSoft
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val TextSwatchPalette = listOf(
    0xFF111214.toInt(),
    0xFFFFFFFF.toInt(),
    0xFFD45C48.toInt(),
    0xFFD99B26.toInt(),
    0xFF5888AC.toInt(),
    0xFF5C9276.toInt(),
    0xFF7A808A.toInt(),
    0xFF2A2E36.toInt()
)

/**
 * On-canvas live Text transform overlay synced to CanvasViewport's EXACT single-source
 * CanvasViewportTransform so bounding box, corners, pivot, rotate stem, and glyphs never
 * drift during zoom (50%/100%/200%+), pan, rotation (45°/90°/any), IME open/close, or resize.
 */
@Composable
fun TextCanvasOverlay(
    state: TextBoxState,
    docWidth: Int,
    docHeight: Int,
    zoom: Float,
    panOffset: Offset,
    viewportTransform: CanvasViewportTransform = CanvasViewportTransform(),
    onUpdate: ((TextBoxState) -> TextBoxState) -> Unit,
    drawTextContent: Boolean = true,
    onTransformStart: (() -> Unit)? = null,
    onTransformEnd: (() -> Unit)? = null,
    onTapInside: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val latestState by rememberUpdatedState(state)
    val latestZoom by rememberUpdatedState(zoom)
    val latestPan by rememberUpdatedState(panOffset)
    val latestTransform by rememberUpdatedState(viewportTransform)
    val latestOnUpdate by rememberUpdatedState(onUpdate)
    val latestOnTransformStart by rememberUpdatedState(onTransformStart)
    val latestOnTransformEnd by rememberUpdatedState(onTransformEnd)
    val latestOnTapInside by rememberUpdatedState(onTapInside)

    var snapX by remember { mutableStateOf(false) }
    var snapY by remember { mutableStateOf(false) }
    var snapAngle by remember { mutableStateOf(false) }
    var activeHandle by remember { mutableStateOf(TextTransformHandle.NONE) }

    LaunchedEffect(state.id) {
        snapX = false
        snapY = false
        snapAngle = false
        activeHandle = TextTransformHandle.NONE
    }

    fun resolveDocRect(vpW: Float, vpH: Float): Rect {
        val vt = latestTransform
        if (vt.isValid && abs(vt.viewportWidthPx - vpW) < 2f && abs(vt.viewportHeightPx - vpH) < 2f) {
            return Rect(vt.docLeft, vt.docTop, vt.docLeft + vt.docWidthPx, vt.docTop + vt.docHeightPx)
        }
        // Identical fallback geometry matching CanvasViewport's 18.dp padding
        val pad = with(density) { 18.dp.toPx() }
        val availW = (vpW - pad * 2f).coerceAtLeast(1f)
        val availH = (vpH - pad * 2f).coerceAtLeast(1f)
        val fitScale = minOf(
            availW / docWidth.toFloat().coerceAtLeast(1f),
            availH / docHeight.toFloat().coerceAtLeast(1f)
        )
        val drawW = docWidth * fitScale * latestZoom
        val drawH = docHeight * fitScale * latestZoom
        val left = (vpW - drawW) * 0.5f + latestPan.x
        val top = (vpH - drawH) * 0.5f + latestPan.y
        return Rect(left, top, left + drawW, top + drawH)
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(docWidth, docHeight, state.id) {
                val handleHitRadius = with(density) { 26.dp.toPx() }
                val stemLen = with(density) { 38.dp.toPx() }
                val widthGap = with(density) { 24.dp.toPx() }
                val boxHitPad = with(density) { 16.dp.toPx() }
                val moveSlopPx = with(density) { 4.dp.toPx() }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val s = latestState
                    val rect = resolveDocRect(size.width.toFloat(), size.height.toFloat())
                    if (rect.width <= 1f || rect.height <= 1f) return@awaitEachGesture
                    val canvasRot = latestTransform.rotationDeg
                    fun toDocScreen(p: Offset): Offset {
                        if (abs(canvasRot) <= 0.02f) return p
                        val (rx, ry) = SelectionEngine.rotatePoint(p.x, p.y, rect.center.x, rect.center.y, -canvasRot)
                        return Offset(rx, ry)
                    }
                    val downDoc = toDocScreen(down.position)

                    val measured = TextRenderer.measure(s, rect.width, fallbackPlaceholder = "Teks")
                    val halfW = measured.widthPx * 0.5f
                    val halfH = measured.heightPx * 0.5f
                    val matrix = s.buildTransformMatrix(rect.left, rect.top, rect.width, rect.height)

                    val mode = matrix.hitTestHandle(
                        screenX = downDoc.x,
                        screenY = downDoc.y,
                        unscaledHalfW = halfW,
                        unscaledHalfH = halfH,
                        stemLenPx = stemLen,
                        widthGapPx = widthGap,
                        handleHitRadiusPx = handleHitRadius,
                        boxHitPadPx = boxHitPad
                    )
                    if (mode == TextTransformHandle.NONE) return@awaitEachGesture
                    down.consume()

                    activeHandle = mode
                    if (mode != TextTransformHandle.MOVE) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }

                    val activePointerId = down.id
                    val pivotX = matrix.centerX
                    val pivotY = matrix.centerY
                    val startAngle = TextTransformMatrix.angleDegAroundPivot(downDoc.x, downDoc.y, pivotX, pivotY)
                    var prevAngle = startAngle
                    val startRot = s.rotationDeg
                    var unSnappedRot = startRot
                    val startScaleX = s.scaleX
                    val startScaleY = s.scaleY
                    val startWidthNorm = s.boxWidthNorm
                    val startCenterX = s.centerNormX
                    val startCenterY = s.centerNormY
                    val startDown = downDoc
                    val lockAspect = s.lockAspectRatio
                    val startRad = startRot * PI / 180.0
                    val startCos = cos(startRad).toFloat()
                    val startSin = sin(startRad).toFloat()

                    var lastRawPos = down.position
                    var transformStarted = false
                    var abortedMultitouch = false
                    try {
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount == 0) break
                            if (pressedCount >= 2) {
                                abortedMultitouch = true
                                break
                            }
                            val ch = event.changes.firstOrNull { it.id == activePointerId && it.pressed } ?: break
                            ch.consume()
                            val rawPos = ch.position
                            if ((rawPos - lastRawPos).getDistance() < 0.35f) continue
                            lastRawPos = rawPos
                            val curPos = toDocScreen(rawPos)

                            val distFromDown = (curPos - startDown).getDistance()
                            if (!transformStarted) {
                                val threshold = if (mode == TextTransformHandle.MOVE) moveSlopPx else 1.5f
                                if (distFromDown < threshold) continue
                                transformStarted = true
                                latestOnTransformStart?.invoke()
                            }

                            when (mode) {
                                TextTransformHandle.MOVE -> {
                                    val delta = curPos - startDown
                                    var nx = (startCenterX + delta.x / rect.width).coerceIn(0.02f, 0.98f)
                                    var ny = (startCenterY + delta.y / rect.height).coerceIn(0.02f, 0.98f)
                                    val hitX = abs(nx - 0.5f) < 0.018f
                                    val hitY = abs(ny - 0.5f) < 0.018f
                                    if (hitX) nx = 0.5f
                                    if (hitY) ny = 0.5f
                                    if ((hitX && !snapX) || (hitY && !snapY)) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    snapX = hitX
                                    snapY = hitY
                                    latestOnUpdate { it.copy(centerNormX = nx, centerNormY = ny) }
                                }

                                TextTransformHandle.ROTATE -> {
                                    val curAngle = TextTransformMatrix.angleDegAroundPivot(curPos.x, curPos.y, pivotX, pivotY)
                                    val distFromPivot = kotlin.math.hypot((curPos.x - pivotX).toDouble(), (curPos.y - pivotY).toDouble())
                                    if (distFromPivot > 6.0) {
                                        val deltaDeg = TextTransformMatrix.normalizeAngle(curAngle - prevAngle)
                                        prevAngle = curAngle
                                        unSnappedRot = TextTransformMatrix.normalizeAngle(unSnappedRot + deltaDeg)
                                        val (snapped, didSnap) = TextTransformMatrix.snapRotation(unSnappedRot)
                                        if (didSnap && !snapAngle) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        snapAngle = didSnap
                                        latestOnUpdate { it.copy(rotationDeg = snapped) }
                                    }
                                }

                                TextTransformHandle.RESIZE_WIDTH -> {
                                    val dX = curPos.x - startDown.x
                                    val dY = curPos.y - startDown.y
                                    val projected = (dX * startCos + dY * startSin) / startScaleX.coerceAtLeast(0.2f)
                                    val nextW = (startWidthNorm + (projected * 2f) / rect.width).coerceIn(0.12f, 0.96f)
                                    latestOnUpdate { it.copy(boxWidthNorm = nextW) }
                                }

                                TextTransformHandle.CORNER_TL,
                                TextTransformHandle.CORNER_TR,
                                TextTransformHandle.CORNER_BR,
                                TextTransformHandle.CORNER_BL -> {
                                    val (nextSX, nextSY) = TextTransformMatrix.computeCornerResize(
                                        pivotX = pivotX,
                                        pivotY = pivotY,
                                        rotationDeg = startRot,
                                        startScaleX = startScaleX,
                                        startScaleY = startScaleY,
                                        unscaledHalfW = halfW,
                                        unscaledHalfH = halfH,
                                        startTouchX = startDown.x,
                                        startTouchY = startDown.y,
                                        curTouchX = curPos.x,
                                        curTouchY = curPos.y,
                                        lockAspect = lockAspect
                                    )
                                    latestOnUpdate { it.copy(scaleX = nextSX, scaleY = nextSY) }
                                }

                                TextTransformHandle.NONE -> Unit
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        if (transformStarted) {
                            latestOnTransformEnd?.invoke()
                        } else if (!abortedMultitouch && mode == TextTransformHandle.MOVE) {
                            latestOnTapInside?.invoke()
                        }
                        snapX = false
                        snapY = false
                        snapAngle = false
                        activeHandle = TextTransformHandle.NONE
                    }
                }
            }
            .testTag("text_canvas_overlay")
    ) {
        val rect = resolveDocRect(size.width, size.height)
        if (rect.width <= 1f || rect.height <= 1f) return@Canvas
        val canvasRot = viewportTransform.rotationDeg

        val cx = rect.left + state.centerNormX * rect.width
        val cy = rect.top + state.centerNormY * rect.height
        // Transform bounding box & handles (ibisPaint-style crisp controls)
        val stemLen = 38.dp.toPx()

        withTransform({
            if (abs(canvasRot) > 0.02f) {
                rotate(degrees = canvasRot, pivot = rect.center)
            }
        }) {
        // Center snap guide lines while dragging
        if (snapX) {
            drawLine(
                color = AccentCoral.copy(alpha = 0.85f),
                start = Offset(rect.center.x, rect.top),
                end = Offset(rect.center.x, rect.bottom),
                strokeWidth = 1.dp.toPx()
            )
        }
        if (snapY) {
            drawLine(
                color = AccentCoral.copy(alpha = 0.85f),
                start = Offset(rect.left, rect.center.y),
                end = Offset(rect.right, rect.center.y),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Single authoritative live render via shared TextRenderer (Translate * Rotate * Scale)
        // In idle post-commit transform selection mode, skip glyph drawing to prevent duplication with renderedPreview.
        var measuredW = 0f
        var measuredH = 0f
        if (drawTextContent) {
            drawIntoCanvas { canvas ->
                val m = TextRenderer.drawTextBox(
                    canvas = canvas.nativeCanvas,
                    state = state,
                    centerX = cx,
                    centerY = cy,
                    refWidthPx = rect.width,
                    fallbackPlaceholder = "Teks"
                )
                measuredW = m.widthPx
                measuredH = m.heightPx
            }
        } else {
            val m = TextRenderer.measure(state, rect.width, fallbackPlaceholder = "Teks")
            measuredW = m.widthPx
            measuredH = m.heightPx
        }

        // Scaled extents in the rotated local frame (keeps handle circles crisp & un-stretched!)
        val scaledW = measuredW * abs(state.scaleX)
        val scaledH = measuredH * abs(state.scaleY)
        // Compute box corners & handles
        val halfW = scaledW * 0.5f
        val halfH = scaledH * 0.5f
        val widthGap = 24.dp.toPx()
        val handleR = 13.dp.toPx()
        val cornerR = 6.5.dp.toPx()

        withTransform({
            translate(cx, cy)
            rotate(degrees = state.rotationDeg, pivot = Offset.Zero)
        }) {
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f), 0f)
            drawRect(
                color = Color.White.copy(alpha = 0.88f),
                topLeft = Offset(-halfW, -halfH),
                size = Size(scaledW, scaledH),
                style = Stroke(width = 1.5.dp.toPx())
            )
            drawRect(
                color = if (snapAngle || activeHandle != TextTransformHandle.NONE) AccentIvory else AccentCoral,
                topLeft = Offset(-halfW, -halfH),
                size = Size(scaledW, scaledH),
                style = Stroke(width = 1.5.dp.toPx(), pathEffect = dashEffect)
            )

            // Center pivot marker
            drawCircle(
                color = AccentCoral.copy(alpha = 0.8f),
                radius = 2.6.dp.toPx(),
                center = Offset.Zero
            )

            // 4 corner resize handles (locked to rotated bounding box corners)
            val cornerOffsets = listOf(
                Offset(-halfW, -halfH),
                Offset(halfW, -halfH),
                Offset(halfW, halfH),
                Offset(-halfW, halfH)
            )
            cornerOffsets.forEach { corner ->
                drawCircle(color = StudioBackdrop, radius = cornerR + 1.dp.toPx(), center = corner)
                drawCircle(color = AccentIvory, radius = cornerR, center = corner)
                drawCircle(
                    color = AccentCoral,
                    radius = cornerR,
                    center = corner,
                    style = Stroke(width = 1.3.dp.toPx())
                )
            }

            // Vertical stem to top Rotate handle
            drawLine(
                color = InkPrimary.copy(alpha = 0.85f),
                start = Offset(0f, -halfH),
                end = Offset(0f, -(halfH + stemLen - handleR)),
                strokeWidth = 1.2.dp.toPx()
            )

            // Top circular Rotate handle
            val rotCenter = Offset(0f, -(halfH + stemLen))
            drawCircle(color = StudioBackdrop, radius = handleR, center = rotCenter)
            drawCircle(
                color = if (snapAngle || activeHandle == TextTransformHandle.ROTATE) AccentCoral else AccentIvory.copy(alpha = 0.92f),
                radius = handleR,
                center = rotCenter,
                style = Stroke(width = 1.3.dp.toPx())
            )
            drawArc(
                color = AccentIvory,
                startAngle = 30f,
                sweepAngle = 290f,
                useCenter = false,
                topLeft = Offset(rotCenter.x - 5.5.dp.toPx(), rotCenter.y - 5.5.dp.toPx()),
                size = Size(11.dp.toPx(), 11.dp.toPx()),
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
            )
            drawLine(
                color = AccentIvory,
                start = Offset(rotCenter.x + 4.8.dp.toPx(), rotCenter.y + 2.8.dp.toPx()),
                end = Offset(rotCenter.x + 6.4.dp.toPx(), rotCenter.y - 0.6.dp.toPx()),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Right circular Width Resize (<->) handle
            val resCenter = Offset(halfW + widthGap, 0f)
            drawCircle(color = StudioBackdrop, radius = handleR * 0.92f, center = resCenter)
            drawCircle(
                color = if (activeHandle == TextTransformHandle.RESIZE_WIDTH) AccentCoral else AccentIvory.copy(alpha = 0.92f),
                radius = handleR * 0.92f,
                center = resCenter,
                style = Stroke(width = 1.2.dp.toPx())
            )
            val ah = 5.5.dp.toPx()
            drawLine(AccentIvory, Offset(resCenter.x - ah, resCenter.y), Offset(resCenter.x + ah, resCenter.y), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(AccentIvory, Offset(resCenter.x - ah, resCenter.y), Offset(resCenter.x - ah + 2.8.dp.toPx(), resCenter.y - 2.8.dp.toPx()), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(AccentIvory, Offset(resCenter.x - ah, resCenter.y), Offset(resCenter.x - ah + 2.8.dp.toPx(), resCenter.y + 2.8.dp.toPx()), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(AccentIvory, Offset(resCenter.x + ah, resCenter.y), Offset(resCenter.x + ah - 2.8.dp.toPx(), resCenter.y - 2.8.dp.toPx()), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(AccentIvory, Offset(resCenter.x + ah, resCenter.y), Offset(resCenter.x + ah - 2.8.dp.toPx(), resCenter.y + 2.8.dp.toPx()), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
        }
        }
    }
}

/**
 * Floating "Teks" editor sheet providing full non-destructive controls:
 * Text/Weight/Align, Size/Scale/Aspect-Lock, Style (B/I/U/S/Outline/Shadow/Opacity),
 * Background (Color/Opacity/Padding/Corner/Border), Spacing (Letter/Line/Paragraph), and Order/Rotation.
 */
@Composable
fun TextEditorPanel(
    state: TextBoxState,
    customFonts: List<CustomFontRecord>,
    canMoveOrder: Boolean,
    onUpdate: ((TextBoxState) -> TextBoxState) -> Unit,
    onInstallFont: () -> Unit,
    onDeleteFont: (CustomFontRecord) -> Unit,
    onMoveLayerOrder: (Int) -> Unit,
    onCancel: () -> Unit,
    onCommit: () -> Unit,
    googleFontResults: List<GoogleFontResult> = emptyList(),
    googleFontSearching: Boolean = false,
    googleFontInstallingFamily: String? = null,
    googleFontError: String? = null,
    onSearchGoogleFonts: (String) -> Unit = {},
    onInstallGoogleFont: (String) -> Unit = {},
    textManagement: TextManagementState = TextManagementRepository.defaultState(),
    tmCallbacks: TextManagementCallbacks = TextManagementCallbacks(),
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val focusRequester = remember { FocusRequester() }
    var fontDialogOpen by remember { mutableStateOf(false) }
    var customBodyHeightDp by remember { mutableFloatStateOf(168f) }

    val isManagementTab = state.activeTab in setOf(
        TextPanelTab.FULL_TEXT,
        TextPanelTab.QUEUE,
        TextPanelTab.SCRIPT,
        TextPanelTab.PREFIX,
        TextPanelTab.TEXT_STYLES,
        TextPanelTab.SETTINGS
    )
    val effectiveMaxHeight = when {
        textManagement.panelExpanded -> maxOf(customBodyHeightDp, 300f).coerceIn(220f, 380f)
        isManagementTab -> maxOf(customBodyHeightDp, 224f).coerceIn(180f, 380f)
        else -> customBodyHeightDp.coerceIn(148f, 360f)
    }

    LaunchedEffect(state.id) {
        if (state.activeTab == TextPanelTab.TEXT) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .background(StudioSheet)
            .border(1.dp, StudioDivider, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .testTag("text_editor_panel")
    ) {
        // Resizable top grip handle (drag vertically or tap to expand/collapse)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .clickable {
                    tmCallbacks.onTogglePanelExpanded()
                    customBodyHeightDp = if (!textManagement.panelExpanded) 300f else 168f
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { _, dragAmount ->
                        val deltaDp = with(density) { dragAmount.toDp().value }
                        val next = (customBodyHeightDp - deltaDp).coerceIn(148f, 380f)
                        customBodyHeightDp = next
                        if (next >= 285f && !textManagement.panelExpanded) {
                            tmCallbacks.onSetPanelExpanded(true)
                        } else if (next < 210f && textManagement.panelExpanded) {
                            tmCallbacks.onSetPanelExpanded(false)
                        }
                    }
                }
                .testTag("text_panel_resize_handle"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(InkMuted.copy(alpha = 0.55f))
            )
        }

        // Header row: "Teks" left + prefix/warp badge, Cancel × and Apply ✓ right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (state.editingLayerId != null) "Edit Teks" else "Teks Baru",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!state.detectedPrefixLabel.isNullOrBlank()) {
                        Text(
                            text = state.detectedPrefixLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = AccentCoral,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(AccentCoralSoft)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    if (state.allCaps) {
                        Text(
                            text = "TT",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = AccentIvory,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(StudioCard)
                                .border(1.dp, StudioDivider, RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
                if (state.warpStyle != TextWarpStyle.NONE) {
                    Text(
                        text = state.warpStyle.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = AccentCoral,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCancel()
                },
                modifier = Modifier.testTag("text_cancel_button")
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Batal", tint = InkSecondary, modifier = Modifier.size(20.dp))
            }
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onCommit()
                },
                modifier = Modifier.testTag("text_commit_button")
            ) {
                Icon(Icons.Rounded.Check, contentDescription = "Terapkan teks", tint = AccentIvory, modifier = Modifier.size(22.dp))
            }
        }

        // Compact TypeR Quick Queue Strip (visible when script has queueable lines)
        if (textManagement.totalQueueCount > 0) {
            val activeLine = textManagement.activeLine
            val activePfx = activeLine?.matchedPrefixId?.let { pid ->
                textManagement.prefixes.firstOrNull { it.id == pid }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StudioBackdrop)
                    .padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (activePfx != null) Color(activePfx.colorArgb) else InkMuted)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "${textManagement.processedQueueCount}/${textManagement.totalQueueCount}",
                    style = NumericReadoutStyle.copy(fontSize = 10.sp),
                    color = AccentIvory
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = activeLine?.cleanText?.ifBlank { activeLine.rawText } ?: "Antrean selesai",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onUpdate { it.copy(activeTab = TextPanelTab.QUEUE) } }
                )
                IconButton(
                    onClick = tmCallbacks.onQueuePrev,
                    modifier = Modifier.testTag("quick_queue_prev")
                ) {
                    Icon(Icons.Rounded.NavigateBefore, contentDescription = "Baris sebelumnya", tint = InkSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = tmCallbacks.onSmartInsertActive,
                    modifier = Modifier.testTag("quick_queue_insert")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Masukkan baris aktif", tint = AccentCoral, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = tmCallbacks.onQueueNext,
                    modifier = Modifier.testTag("quick_queue_next")
                ) {
                    Icon(Icons.Rounded.NavigateNext, contentDescription = "Baris berikutnya", tint = InkSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }

        HorizontalDivider(color = StudioDivider, thickness = 1.dp)

        // Active Tab Body (resizable so both compact typing & full script editing feel effortless)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = effectiveMaxHeight.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            when (state.activeTab) {
                TextPanelTab.TEXT -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val editorFontFamily = remember(
                            state.fontOption,
                            state.customFontId,
                            state.fontWeight,
                            state.bold,
                            state.italic,
                            customFonts
                        ) {
                            runCatching { FontFamily(TextRenderer.typefaceForState(state)) }
                                .getOrDefault(FontFamily.Default)
                        }
                        val editorTextAlign = when (state.align) {
                            com.example.engine.model.TextAlignMode.LEFT -> TextAlign.Start
                            com.example.engine.model.TextAlignMode.CENTER -> TextAlign.Center
                            com.example.engine.model.TextAlignMode.RIGHT -> TextAlign.End
                        }
                        val editorDecoration = when {
                            state.underline && state.strikethrough -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                            state.underline -> TextDecoration.Underline
                            state.strikethrough -> TextDecoration.LineThrough
                            else -> TextDecoration.None
                        }
                        val editorTextStyle = TextStyle(
                            color = Color(0xFF111214),
                            fontSize = 17.sp,
                            fontFamily = editorFontFamily,
                            textAlign = editorTextAlign,
                            letterSpacing = (state.letterSpacing.coerceIn(-0.1f, 0.8f) * 17f).sp,
                            textDecoration = editorDecoration
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFFF6F6F4))
                                .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            if (state.text.isEmpty()) {
                                Text(
                                    text = "Ketik teks di sini...",
                                    style = editorTextStyle.copy(
                                        color = Color(0xFF8A8E96),
                                        textDecoration = TextDecoration.None
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            BasicTextField(
                                value = state.text,
                                onValueChange = { next -> onUpdate { it.copy(text = next) } },
                                textStyle = editorTextStyle,
                                cursorBrush = SolidColor(AccentCoral),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .focusRequester(focusRequester)
                                    .testTag("text_input_field")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val activeFontLabel = when {
                                state.customFontId == null && !state.customFontName.isNullOrBlank() -> "${state.customFontName}*"
                                else -> state.customFontName ?: state.fontOption.label
                            }
                            TextOptionPill(
                                label = "Fon · $activeFontLabel",
                                onClick = { fontDialogOpen = true },
                                testTag = "text_font_pill",
                                modifier = Modifier.weight(1.2f)
                            )
                            TextOptionPill(
                                label = state.align.label,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdate { it.copy(align = it.align.next()) }
                                },
                                testTag = "text_align_pill",
                                modifier = Modifier.weight(0.95f)
                            )
                            TextOptionPill(
                                label = state.orientation.label,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdate { it.copy(orientation = it.orientation.toggle()) }
                                },
                                testTag = "text_orientation_pill",
                                modifier = Modifier.weight(0.95f)
                            )
                        }

                        // Weight selector row
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Bobot", style = MaterialTheme.typography.labelSmall, color = InkMuted, modifier = Modifier.padding(end = 2.dp))
                            listOf(400 to "Reg", 500 to "Med", 600 to "Semi", 700 to "Bold", 900 to "Black").forEach { (w, lbl) ->
                                val selected = state.fontWeight == w
                                TextToggleChip(
                                    label = lbl,
                                    selected = selected,
                                    onClick = { onUpdate { it.copy(fontWeight = w, bold = w >= 700) } },
                                    tag = "text_weight_$w"
                                )
                            }
                        }
                    }
                }

                TextPanelTab.SIZE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextSliderRow("Ukuran", state.fontSizePx, 16f..220f, "${state.fontSizePx.roundToInt()} px") { v ->
                            onUpdate { it.copy(fontSizePx = v) }
                        }
                        TextSliderRow("Lebar Box", state.boxWidthNorm, 0.14f..0.96f, "${(state.boxWidthNorm * 100).roundToInt()}%") { v ->
                            onUpdate { it.copy(boxWidthNorm = v) }
                        }
                        TextSliderRow("Tinggi Min", state.boxHeightNorm, 0f..0.75f, if (state.boxHeightNorm <= 0.01f) "Auto" else "${(state.boxHeightNorm * 100).roundToInt()}%") { v ->
                            onUpdate { it.copy(boxHeightNorm = v) }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextToggleChip(
                                label = if (state.lockAspectRatio) "Rasio Terkunci" else "Bebas (Free)",
                                selected = state.lockAspectRatio,
                                icon = if (state.lockAspectRatio) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                onClick = { onUpdate { it.copy(lockAspectRatio = !it.lockAspectRatio) } },
                                tag = "text_aspect_lock"
                            )
                            Spacer(Modifier.weight(1f))
                            TextToggleChip(
                                label = "Reset Skala",
                                selected = false,
                                onClick = { onUpdate { it.copy(scaleX = 1f, scaleY = 1f, boxHeightNorm = 0f) } },
                                tag = "text_reset_scale"
                            )
                        }
                        TextSliderRow("Skala X", state.scaleX, 0.25f..4.0f, "${(state.scaleX * 100).roundToInt()}%") { v ->
                            onUpdate { cur ->
                                if (cur.lockAspectRatio) {
                                    val ratio = if (cur.scaleX > 0.01f) v / cur.scaleX else 1f
                                    cur.copy(scaleX = v, scaleY = (cur.scaleY * ratio).coerceIn(0.25f, 4.0f))
                                } else cur.copy(scaleX = v)
                            }
                        }
                        TextSliderRow("Skala Y", state.scaleY, 0.25f..4.0f, "${(state.scaleY * 100).roundToInt()}%") { v ->
                            onUpdate { cur ->
                                if (cur.lockAspectRatio) {
                                    val ratio = if (cur.scaleY > 0.01f) v / cur.scaleY else 1f
                                    cur.copy(scaleY = v, scaleX = (cur.scaleX * ratio).coerceIn(0.25f, 4.0f))
                                } else cur.copy(scaleY = v)
                            }
                        }
                    }
                }

                TextPanelTab.STYLE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TextToggleChip("B", state.bold, { onUpdate { it.copy(bold = !it.bold, fontWeight = if (!it.bold) 700 else 400) } }, "text_bold_btn")
                            TextToggleChip("I", state.italic, { onUpdate { it.copy(italic = !it.italic) } }, "text_italic_btn")
                            TextToggleChip("U", state.underline, { onUpdate { it.copy(underline = !it.underline) } }, "text_underline_btn")
                            TextToggleChip("S", state.strikethrough, { onUpdate { it.copy(strikethrough = !it.strikethrough) } }, "text_strike_btn")
                            TextToggleChip("TT", state.allCaps, { onUpdate { it.copy(allCaps = !it.allCaps) } }, "text_all_caps_btn")
                            TextToggleChip("Bayangan", state.shadowEnabled, { onUpdate { it.copy(shadowEnabled = !it.shadowEnabled) } }, "text_shadow_toggle")
                        }
                        Text("Warna Teks", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
                        SwatchStrip(state.textColor) { c -> onUpdate { it.copy(textColor = c) } }
                        TextSliderRow("Opasitas", state.opacity, 0.05f..1f, "${(state.opacity * 100).roundToInt()}%") { v ->
                            onUpdate { it.copy(opacity = v) }
                        }
                        TextSliderRow("Outline", state.strokeWidthPx, 0f..18f, "${state.strokeWidthPx.roundToInt()} px") { v ->
                            onUpdate { it.copy(strokeWidthPx = v) }
                        }
                        if (state.strokeWidthPx > 0.2f) {
                            SwatchStrip(state.strokeColor) { c -> onUpdate { it.copy(strokeColor = c) } }
                        }
                        if (state.shadowEnabled) {
                            TextSliderRow("Blur Shadow", state.shadowBlurPx, 0f..28f, "${state.shadowBlurPx.roundToInt()} px") { v ->
                                onUpdate { it.copy(shadowBlurPx = v) }
                            }
                            TextSliderRow("Offset X", state.shadowOffsetX, -20f..20f, "${state.shadowOffsetX.roundToInt()}") { v ->
                                onUpdate { it.copy(shadowOffsetX = v) }
                            }
                            TextSliderRow("Offset Y", state.shadowOffsetY, -20f..20f, "${state.shadowOffsetY.roundToInt()}") { v ->
                                onUpdate { it.copy(shadowOffsetY = v) }
                            }
                            SwatchStrip(state.shadowColor) { c -> onUpdate { it.copy(shadowColor = (0x99 shl 24) or (c and 0x00FFFFFF)) } }
                        }
                    }
                }

                TextPanelTab.WARP -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Gaya Warp · ${state.warpStyle.label}",
                                style = MaterialTheme.typography.labelMedium,
                                color = InkPrimary
                            )
                            if (state.warpStyle != TextWarpStyle.NONE) {
                                TextToggleChip(
                                    label = "Reset",
                                    selected = false,
                                    onClick = {
                                        onUpdate {
                                            it.copy(
                                                warpStyle = TextWarpStyle.NONE,
                                                warpBend = 0.45f,
                                                warpHorizontalDistort = 0f,
                                                warpVerticalDistort = 0f
                                            )
                                        }
                                    },
                                    tag = "text_warp_reset"
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TextWarpStyle.entries.forEach { ws ->
                                val selected = state.warpStyle == ws
                                Column(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .width(68.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) AccentCoral.copy(alpha = 0.16f) else StudioCard)
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) AccentCoral else StudioDivider,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onUpdate { cur ->
                                                cur.copy(
                                                    warpStyle = ws,
                                                    warpBend = if (ws != TextWarpStyle.NONE && abs(cur.warpBend) < 0.05f) 0.45f else cur.warpBend
                                                )
                                            }
                                        }
                                        .padding(horizontal = 4.dp, vertical = 6.dp)
                                        .testTag("text_warp_${ws.name.lowercase()}"),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    WarpMiniPreviewIcon(
                                        style = ws,
                                        tint = if (selected) AccentCoral else AccentIvory
                                    )
                                    Text(
                                        text = ws.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                        color = if (selected) InkPrimary else InkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }

                        if (state.warpStyle != TextWarpStyle.NONE) {
                            TextSliderRow(
                                label = "Lengkungan",
                                value = state.warpBend,
                                range = -1f..1f,
                                readout = "${if (state.warpBend > 0.005f) "+" else ""}${(state.warpBend * 100).roundToInt()}%"
                            ) { v ->
                                onUpdate { it.copy(warpBend = v) }
                            }
                            TextSliderRow(
                                label = "Distorsi H",
                                value = state.warpHorizontalDistort,
                                range = -1f..1f,
                                readout = "${if (state.warpHorizontalDistort > 0.005f) "+" else ""}${(state.warpHorizontalDistort * 100).roundToInt()}%"
                            ) { v ->
                                onUpdate { it.copy(warpHorizontalDistort = v) }
                            }
                            TextSliderRow(
                                label = "Distorsi V",
                                value = state.warpVerticalDistort,
                                range = -1f..1f,
                                readout = "${if (state.warpVerticalDistort > 0.005f) "+" else ""}${(state.warpVerticalDistort * 100).roundToInt()}%"
                            ) { v ->
                                onUpdate { it.copy(warpVerticalDistort = v) }
                            }
                        } else {
                            Text(
                                text = "Pilih gaya lengkungan untuk membentuk teks seperti Busur, Gelombang, atau Mata Ikan.",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )
                        }
                    }
                }

                TextPanelTab.BACKGROUND -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Latar Belakang", style = MaterialTheme.typography.labelMedium, color = InkPrimary, modifier = Modifier.weight(1f))
                            TextOptionPill(
                                label = "Balon Komik",
                                onClick = {
                                    onUpdate {
                                        it.copy(
                                            bgEnabled = true,
                                            bgColor = 0xFFFFFFFF.toInt(),
                                            bgAlpha = 1f,
                                            bgCornerRadiusPx = 40f,
                                            bgPaddingPx = 28f,
                                            bgBorderWidthPx = 4f,
                                            bgBorderColor = 0xFF111214.toInt(),
                                            textColor = 0xFF111214.toInt()
                                        )
                                    }
                                },
                                testTag = "text_comic_bubble_preset"
                            )
                            Switch(
                                checked = state.bgEnabled,
                                onCheckedChange = { on -> onUpdate { it.copy(bgEnabled = on) } },
                                colors = SwitchDefaults.colors(checkedThumbColor = StudioBackdrop, checkedTrackColor = AccentIvory)
                            )
                        }
                        if (state.bgEnabled) {
                            SwatchStrip(state.bgColor) { c -> onUpdate { it.copy(bgColor = c) } }
                            TextSliderRow("Opasitas", state.bgAlpha, 0.05f..1f, "${(state.bgAlpha * 100).roundToInt()}%") { v ->
                                onUpdate { it.copy(bgAlpha = v) }
                            }
                            TextSliderRow("Padding", state.bgPaddingPx, 4f..64f, "${state.bgPaddingPx.roundToInt()} px") { v ->
                                onUpdate { it.copy(bgPaddingPx = v) }
                            }
                            TextSliderRow("Sudut", state.bgCornerRadiusPx, 0f..90f, "${state.bgCornerRadiusPx.roundToInt()} px") { v ->
                                onUpdate { it.copy(bgCornerRadiusPx = v) }
                            }
                            TextSliderRow("Tepi", state.bgBorderWidthPx, 0f..14f, "${state.bgBorderWidthPx.roundToInt()} px") { v ->
                                onUpdate { it.copy(bgBorderWidthPx = v) }
                            }
                        }
                    }
                }

                TextPanelTab.SPACING -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextSliderRow("Huruf", state.letterSpacing, -0.05f..0.6f, String.format("%.2f", state.letterSpacing)) { v ->
                            onUpdate { it.copy(letterSpacing = v) }
                        }
                        TextSliderRow("Baris", state.lineHeightMul, 0.8f..2.2f, String.format("%.2f", state.lineHeightMul)) { v ->
                            onUpdate { it.copy(lineHeightMul = v) }
                        }
                        TextSliderRow("Paragraf", state.paragraphSpacingPx, 0f..80f, "${state.paragraphSpacingPx.roundToInt()} px") { v ->
                            onUpdate { it.copy(paragraphSpacingPx = v) }
                        }
                    }
                }

                TextPanelTab.ORDER -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextSliderRow("Rotasi", state.rotationDeg, -180f..180f, "${state.rotationDeg.roundToInt()}°") { v ->
                            onUpdate { it.copy(rotationDeg = TextTransformMatrix.normalizeAngle(v)) }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(-90f to "-90°", 0f to "0°", 45f to "45°", 90f to "90°").forEach { (ang, lbl) ->
                                TextToggleChip(
                                    label = lbl,
                                    selected = abs(state.rotationDeg - ang) < 1f,
                                    onClick = { onUpdate { it.copy(rotationDeg = ang) } },
                                    tag = "text_rot_${ang.toInt()}"
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextOptionPill("Tampil", onClick = { onUpdate { it.copy(visible = !it.visible) } }, testTag = "text_vis_toggle", modifier = Modifier.weight(1f))
                            TextOptionPill("Naik", onClick = { onMoveLayerOrder(1) }, enabled = canMoveOrder, testTag = "text_order_up", modifier = Modifier.weight(1f))
                            TextOptionPill("Turun", onClick = { onMoveLayerOrder(-1) }, enabled = canMoveOrder, testTag = "text_order_down", modifier = Modifier.weight(1f))
                        }
                    }
                }

                TextPanelTab.FULL_TEXT -> {
                    FullTextScriptTab(tm = textManagement, callbacks = tmCallbacks)
                }

                TextPanelTab.QUEUE -> {
                    TextQueueTab(tm = textManagement, callbacks = tmCallbacks)
                }

                TextPanelTab.SCRIPT -> {
                    ScriptOverviewTab(tm = textManagement, callbacks = tmCallbacks)
                }

                TextPanelTab.PREFIX -> {
                    PrefixManagementTab(tm = textManagement, callbacks = tmCallbacks)
                }

                TextPanelTab.TEXT_STYLES -> {
                    TextStylesManagerTab(tm = textManagement, activeText = state, callbacks = tmCallbacks)
                }

                TextPanelTab.SETTINGS -> {
                    TextScriptSettingsTab(tm = textManagement, callbacks = tmCallbacks)
                }
            }
        }

        HorizontalDivider(color = StudioDivider, thickness = 1.dp)

        // Bottom scrollable icon + label tab strip (classic text tools + TypeR script management menus)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(StudioBackdrop)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextTabItem(Icons.Rounded.Title, "Teks", state.activeTab == TextPanelTab.TEXT) {
                onUpdate { it.copy(activeTab = TextPanelTab.TEXT) }
            }
            TextTabItem(Icons.Rounded.Description, "Teks Lengkap", state.activeTab == TextPanelTab.FULL_TEXT) {
                onUpdate { it.copy(activeTab = TextPanelTab.FULL_TEXT) }
            }
            TextTabItem(Icons.Rounded.FormatListBulleted, "Text Queue", state.activeTab == TextPanelTab.QUEUE) {
                onUpdate { it.copy(activeTab = TextPanelTab.QUEUE) }
            }
            TextTabItem(Icons.Rounded.ListAlt, "Script", state.activeTab == TextPanelTab.SCRIPT) {
                onUpdate { it.copy(activeTab = TextPanelTab.SCRIPT) }
            }
            TextTabItem(Icons.Rounded.Label, "Prefix", state.activeTab == TextPanelTab.PREFIX) {
                onUpdate { it.copy(activeTab = TextPanelTab.PREFIX) }
            }
            TextTabItem(Icons.Rounded.Style, "Text Styles", state.activeTab == TextPanelTab.TEXT_STYLES) {
                onUpdate { it.copy(activeTab = TextPanelTab.TEXT_STYLES) }
            }
            TextTabItem(Icons.Rounded.Settings, "Pengaturan", state.activeTab == TextPanelTab.SETTINGS) {
                onUpdate { it.copy(activeTab = TextPanelTab.SETTINGS) }
            }
            TextTabItem(Icons.Rounded.FontDownload, "Fon", fontDialogOpen) {
                fontDialogOpen = true
            }
            TextTabItem(Icons.Rounded.FormatSize, "Ukuran", state.activeTab == TextPanelTab.SIZE) {
                onUpdate { it.copy(activeTab = TextPanelTab.SIZE) }
            }
            TextTabItem(Icons.Rounded.BorderColor, "Gaya", state.activeTab == TextPanelTab.STYLE) {
                onUpdate { it.copy(activeTab = TextPanelTab.STYLE) }
            }
            TextTabItem(Icons.Rounded.TextFields, "Outline", state.activeTab == TextPanelTab.STYLE && state.strokeWidthPx > 0.2f) {
                onUpdate { cur ->
                    cur.copy(
                        activeTab = TextPanelTab.STYLE,
                        strokeWidthPx = if (cur.strokeWidthPx <= 0.2f) 4f else cur.strokeWidthPx
                    )
                }
            }
            TextTabItem(Icons.Rounded.Waves, "Warp", state.activeTab == TextPanelTab.WARP || state.warpStyle != TextWarpStyle.NONE) {
                onUpdate { it.copy(activeTab = TextPanelTab.WARP) }
            }
            TextTabItem(Icons.Rounded.ViewAgenda, "Latar Belakang", state.activeTab == TextPanelTab.BACKGROUND) {
                onUpdate { it.copy(activeTab = TextPanelTab.BACKGROUND) }
            }
            TextTabItem(Icons.Rounded.SpaceBar, "Jarak Spasi", state.activeTab == TextPanelTab.SPACING) {
                onUpdate { it.copy(activeTab = TextPanelTab.SPACING) }
            }
            TextTabItem(Icons.Rounded.ArrowUpward, "Urut", state.activeTab == TextPanelTab.ORDER) {
                onUpdate { it.copy(activeTab = TextPanelTab.ORDER) }
            }
        }
    }

    if (fontDialogOpen) {
        FontPickerDialog(
            selectedBuiltIn = state.fontOption,
            selectedCustomFontId = state.customFontId,
            customFonts = customFonts,
            googleResults = googleFontResults,
            googleSearching = googleFontSearching,
            googleInstallingFamily = googleFontInstallingFamily,
            googleError = googleFontError,
            onSearchGoogle = onSearchGoogleFonts,
            onInstallGoogleFont = onInstallGoogleFont,
            onSelectBuiltIn = { opt ->
                fontDialogOpen = false
                onUpdate { it.copy(fontOption = opt, customFontId = null, customFontName = null) }
            },
            onSelectCustom = { rec ->
                fontDialogOpen = false
                onUpdate { it.copy(customFontId = rec.id, customFontName = rec.name) }
            },
            onDeleteCustom = { rec ->
                onDeleteFont(rec)
                if (state.customFontId == rec.id) {
                    onUpdate { it.copy(customFontId = null, customFontName = null) }
                }
            },
            onInstallFromDevice = onInstallFont,
            onDismiss = { fontDialogOpen = false }
        )
    }
}

@Composable
private fun TextSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    readout: String,
    onValueChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = InkSecondary,
            modifier = Modifier.width(66.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = AccentIvory,
                activeTrackColor = AccentIvory,
                inactiveTrackColor = StudioDivider
            ),
            modifier = Modifier.weight(1f).height(28.dp)
        )
        Text(
            text = readout,
            style = NumericReadoutStyle.copy(fontSize = 10.sp),
            color = InkPrimary,
            modifier = Modifier.width(46.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun TextToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
    icon: ImageVector? = null
) {
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) AccentIvory else StudioBackdrop)
            .border(1.dp, if (selected) AccentIvory else StudioDivider, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (selected) StudioBackdrop else InkSecondary, modifier = Modifier.size(14.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) StudioBackdrop else InkPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun TextOptionPill(
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(50))
            .background(if (enabled) StudioBackdrop else StudioCard)
            .border(1.dp, StudioDivider, RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
            color = if (enabled) InkPrimary else InkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TextTabItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .height(54.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) AccentCoral else InkPrimary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = if (selected) AccentCoral else InkSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun SwatchStrip(
    selectedColor: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        TextSwatchPalette.forEach { argb ->
            val selected = (argb and 0x00FFFFFF) == (selectedColor and 0x00FFFFFF)
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable { onSelect(argb) },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) AccentCoral else StudioDivider,
                            shape = CircleShape
                        )
                )
            }
        }
    }
}

@Composable
private fun WarpMiniPreviewIcon(
    style: TextWarpStyle,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .width(42.dp)
            .height(22.dp)
    ) {
        val boxW = size.width * 0.68f
        val boxH = size.height * 0.42f
        val cx = size.width * 0.5f
        val cy = size.height * 0.54f
        val bend = if (style == TextWarpStyle.NONE) 0f else 0.58f
        val steps = 10

        listOf(-1f, 0f, 1f).forEach { v ->
            val path = androidx.compose.ui.graphics.Path()
            for (i in 0..steps) {
                val u = (i.toFloat() / steps) * 2f - 1f
                val (wx, wy) = TextWarpEngine.warpPoint(
                    u = u,
                    v = v,
                    widthPx = boxW,
                    heightPx = boxH,
                    style = style,
                    bendRaw = bend,
                    hDistRaw = 0f,
                    vDistRaw = 0f
                )
                val px = cx + wx
                val py = cy + wy
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(
                path = path,
                color = if (v == 0f) tint else tint.copy(alpha = 0.55f),
                style = Stroke(width = if (v == 0f) 1.8.dp.toPx() else 1.1.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}
