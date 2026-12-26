package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.BackHand
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.model.CurveChannel
import com.example.engine.model.CurvePoint
import com.example.engine.shader.CompositorEngine
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentCoralSoft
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
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Clean, unified dark-studio top toolbar organized into 3 recessed segmented clusters:
 * [Undo | Redo]   [Compare · Seleksi · Tangan · Bentuk · Penggaris]   [Dokumen]
 * Eliminates loose floating shadows and outlines so the canvas remains crisp and distraction-free.
 */
@Composable
fun StudioMicroHeader(
    canUndo: Boolean,
    canRedo: Boolean,
    compareActive: Boolean,
    selectionActive: Boolean,
    handActive: Boolean,
    shapeActive: Boolean,
    rulerActive: Boolean,
    openDocCount: Int,
    showSelectionButton: Boolean = true,
    showHandButton: Boolean = true,
    showShapeButton: Boolean = true,
    toolbarState: ToolbarRenderState? = null,
    toolbarCallbacks: ToolbarCallbacks? = null,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleCompare: () -> Unit,
    onToggleSelection: () -> Unit,
    onToggleHand: () -> Unit,
    onToggleShape: () -> Unit,
    onOpenCanvasSettings: () -> Unit,
    onOpenOverflow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    if (toolbarState != null && toolbarCallbacks != null) {
        val hasActiveGroup = toolbarState.activeGroupId != null && toolbarState.groupProjectCount > 0
        val visibleTop = visibleToolbarEntries(
            entries = toolbarState.toolVisibility.topBarOrder,
            visibility = toolbarState.toolVisibility,
            hasActiveGroup = hasActiveGroup
        )
        if (visibleTop.isNotEmpty()) {
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .testTag("top_toolbar_dynamic"),
                contentAlignment = Alignment.Center
            ) {
                DynamicToolbarRow(
                    entries = toolbarState.toolVisibility.topBarOrder,
                    state = toolbarState,
                    callbacks = toolbarCallbacks,
                    isTopBar = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                )
            }
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioBackdrop.copy(alpha = 0.94f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Cluster 2: Quick Canvas Tools (Compare, Selection, Hand, Shape, Ruler)
            Box(
                modifier = Modifier
                    .weight(5f)
                    .height(48.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StudioSheet,
                    border = BorderStroke(1.dp, StudioDivider),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                ) {}
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HeaderBarButton(
                        enabled = true,
                        active = compareActive,
                        contentDescription = stringResource(R.string.cd_compare_split),
                        testTag = "compare_split_button",
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleCompare()
                        },
                        modifier = Modifier.weight(1f)
                    ) { tint ->
                        Icon(
                            imageVector = Icons.Rounded.Compare,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (showSelectionButton) {
                        HeaderBarButton(
                            enabled = true,
                            active = selectionActive,
                            contentDescription = "Alat seleksi",
                            testTag = "header_selection_button",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleSelection()
                            },
                            modifier = Modifier.weight(1f)
                        ) { tint ->
                            Icon(
                                imageVector = Icons.Rounded.CropFree,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    if (showHandButton) {
                        HeaderBarButton(
                            enabled = true,
                            active = handActive,
                            contentDescription = "Alat tangan (geser kanvas)",
                            testTag = "header_hand_button",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleHand()
                            },
                            modifier = Modifier.weight(1f)
                        ) { tint ->
                            Icon(
                                imageVector = Icons.Rounded.BackHand,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    if (showShapeButton) {
                        HeaderBarButton(
                            enabled = true,
                            active = shapeActive,
                            contentDescription = "Alat bentuk",
                            testTag = "header_shape_button",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleShape()
                            },
                            modifier = Modifier.weight(1f)
                        ) { tint ->
                            Icon(
                                imageVector = Icons.Rounded.Category,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    HeaderBarButton(
                        enabled = true,
                        active = rulerActive,
                        contentDescription = "Penggaris, grid & zoom",
                        testTag = "header_ruler_button",
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenCanvasSettings()
                        },
                        modifier = Modifier.weight(1f)
                    ) { tint ->
                        Icon(
                            imageVector = Icons.Rounded.Straighten,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            // Cluster 3: Documents & Image Menu
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StudioSheet,
                    border = BorderStroke(1.dp, StudioDivider),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                ) {}
                HeaderBarButton(
                    enabled = true,
                    active = false,
                    contentDescription = "Menu gambar & dokumen",
                    testTag = "header_overflow_button",
                    badgeCount = if (openDocCount > 1) openDocCount else 0,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenOverflow()
                    },
                    modifier = Modifier.fillMaxSize()
                ) { tint ->
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        HorizontalDivider(color = StudioDivider, thickness = 1.dp)
    }
}

@Composable
private fun HeaderBarButton(
    enabled: Boolean,
    active: Boolean,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeCount: Int = 0,
    content: @Composable (tint: Color) -> Unit
) {
    val capsuleColor by animateColorAsState(
        targetValue = if (active) AccentCoralSoft else Color.Transparent,
        animationSpec = tween(durationMillis = 160),
        label = "headerCapsuleBg"
    )
    val capsuleBorder by animateColorAsState(
        targetValue = if (active) AccentCoral.copy(alpha = 0.72f) else Color.Transparent,
        animationSpec = tween(durationMillis = 160),
        label = "headerCapsuleBorder"
    )
    val iconTint by animateColorAsState(
        targetValue = when {
            active -> AccentCoral
            !enabled -> InkMuted.copy(alpha = 0.42f)
            else -> InkPrimary
        },
        animationSpec = tween(durationMillis = 160),
        label = "headerIconTint"
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(48.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = capsuleColor,
            border = if (active) BorderStroke(1.dp, capsuleBorder) else null,
            modifier = Modifier.size(width = 36.dp, height = 32.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                content(iconTint)
                if (badgeCount > 0) {
                    Surface(
                        shape = CircleShape,
                        color = AccentCoral,
                        border = BorderStroke(1.dp, StudioSheet),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 1.dp, end = 1.dp)
                            .size(14.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (badgeCount > 9) "9+" else "$badgeCount",
                                style = NumericReadoutStyle.copy(fontSize = 8.sp),
                                color = StudioBackdrop,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Tactile modern studio slider with smooth capsule track, center/default anchor tick,
 * double-tap reset, haptic detents, and tabular numeric readout.
 */
@Composable
fun StudioSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueFormat: (Float) -> String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
    defaultValue: Float = 0f,
    testTag: String = "studio_slider"
) {
    val haptic = LocalHapticFeedback.current
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val zeroFrac = ((defaultValue - valueRange.start) / span).coerceIn(0f, 1f)
    val isAdjusted = abs(value - defaultValue) > span * 0.015f
    var lastDetent by remember { mutableIntStateOf(-1) }

    fun updateFromNorm(norm: Float) {
        val clamped = norm.coerceIn(0f, 1f)
        val detent = (clamped * 4f).roundToInt()
        if (detent != lastDetent && abs(clamped - detent * 0.25f) < 0.03f) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            lastDetent = detent
        }
        onValueChange(valueRange.start + clamped * span)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isAdjusted) InkPrimary else InkSecondary
            )
            Text(
                text = valueFormat(value),
                style = NumericReadoutStyle,
                color = if (isAdjusted) AccentIvory else InkMuted
            )
        }
        Spacer(Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .pointerInput(valueRange) {
                    detectTapGestures(
                        onDoubleTap = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onValueChange(defaultValue)
                            onValueChangeFinished()
                        },
                        onTap = { pos ->
                            updateFromNorm(pos.x / size.width.toFloat())
                            onValueChangeFinished()
                        }
                    )
                }
                .pointerInput(valueRange) {
                    detectHorizontalDragGestures(
                        onDragEnd = { onValueChangeFinished() },
                        onDragCancel = { onValueChangeFinished() },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            updateFromNorm(change.position.x / size.width.toFloat())
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val trackH = 4.dp.toPx()
                val cy = size.height * 0.5f
                val padX = 8.dp.toPx()
                val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
                val xCurr = padX + usableW * fraction
                val xZero = padX + usableW * zeroFrac

                // Inactive capsule track
                drawRoundRect(
                    color = StudioCardElevated,
                    topLeft = Offset(padX, cy - trackH * 0.5f),
                    size = Size(usableW, trackH),
                    cornerRadius = CornerRadius(trackH, trackH)
                )

                // Active fill from default anchor to thumb
                val fillLeft = minOf(xZero, xCurr)
                val fillRight = maxOf(xZero, xCurr)
                if (fillRight - fillLeft > 1f) {
                    drawRoundRect(
                        color = if (isAdjusted) AccentIvory else InkMuted,
                        topLeft = Offset(fillLeft, cy - trackH * 0.5f),
                        size = Size(fillRight - fillLeft, trackH),
                        cornerRadius = CornerRadius(trackH, trackH)
                    )
                }

                // Subtle anchor dot at default value
                drawCircle(
                    color = InkMuted.copy(alpha = 0.65f),
                    radius = 2.5.dp.toPx(),
                    center = Offset(xZero, cy)
                )

                // Crisp circular thumb
                drawCircle(
                    color = StudioBackdrop,
                    radius = 9.dp.toPx(),
                    center = Offset(xCurr, cy)
                )
                drawCircle(
                    color = AccentIvory,
                    radius = 7.dp.toPx(),
                    center = Offset(xCurr, cy)
                )
            }
        }
    }
}

/**
 * Clean 5-point Catmull-Rom Curves Editor overlaid on a soft luminance histogram.
 */
@Composable
fun InteractiveCurvesEditor(
    channel: CurveChannel,
    points: List<CurvePoint>,
    histogram: FloatArray,
    onPointsChanged: (List<CurvePoint>, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val lineColor = when (channel) {
        CurveChannel.RGB -> InkPrimary
        CurveChannel.RED -> Color(0xFFE86E50)
        CurveChannel.GREEN -> Color(0xFF5CB88A)
        CurveChannel.BLUE -> Color(0xFF6B9BE0)
    }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(152.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(StudioCard)
            .pointerInput(points, channel) {
                detectDragGestures(
                    onDragStart = { start ->
                        val nx = (start.x / size.width).coerceIn(0f, 1f)
                        val ny = (1f - start.y / size.height).coerceIn(0f, 1f)
                        val closest = points.withIndex().minByOrNull { hypot(it.value.x - nx, it.value.y - ny) }
                        draggingIndex = if (closest != null && hypot(closest.value.x - nx, closest.value.y - ny) < 0.2f) {
                            closest.index
                        } else null
                    },
                    onDragEnd = {
                        draggingIndex = null
                        onPointsChanged(points, true)
                    },
                    onDragCancel = { draggingIndex = null },
                    onDrag = { change, _ ->
                        val idx = draggingIndex ?: return@detectDragGestures
                        change.consume()
                        val nx = (change.position.x / size.width).coerceIn(0f, 1f)
                        val ny = (1f - change.position.y / size.height).coerceIn(0f, 1f)
                        val updated = points.toMutableList()
                        val fixedX = when (idx) {
                            0 -> 0f
                            points.lastIndex -> 1f
                            else -> nx.coerceIn(points[idx - 1].x + 0.05f, points[idx + 1].x - 0.05f)
                        }
                        updated[idx] = CurvePoint(fixedX, ny)
                        onPointsChanged(updated, false)
                    }
                )
            }
            .testTag("curves_editor_canvas")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Soft grid
            for (i in 1..3) {
                val gx = w * (i / 4f)
                val gy = h * (i / 4f)
                drawLine(StudioDivider, Offset(gx, 0f), Offset(gx, h), 1f)
                drawLine(StudioDivider, Offset(0f, gy), Offset(w, gy), 1f)
            }
            drawLine(StudioDivider, Offset(0f, h), Offset(w, 0f), 1.5f)

            // Soft luminance histogram
            if (histogram.isNotEmpty()) {
                val histPath = Path().apply {
                    moveTo(0f, h)
                    histogram.forEachIndexed { idx, v ->
                        val x = w * (idx.toFloat() / (histogram.size - 1).coerceAtLeast(1))
                        val y = h - (v * h * 0.72f)
                        lineTo(x, y)
                    }
                    lineTo(w, h)
                    close()
                }
                drawPath(histPath, color = Color.White.copy(alpha = 0.08f))
            }

            // Smooth curve spline
            val lut = CompositorEngine.buildCurveLut256(points)
            val curvePath = Path().apply {
                for (i in 0..255) {
                    val x = w * (i / 255f)
                    val y = h - lut[i] * h
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
            }
            drawPath(curvePath, color = lineColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))

            // Tactile control nodes
            points.forEachIndexed { idx, pt ->
                val cx = pt.x * w
                val cy = h - pt.y * h
                val active = draggingIndex == idx
                drawCircle(color = StudioSheet, radius = (if (active) 7.5.dp else 5.5.dp).toPx(), center = Offset(cx, cy))
                drawCircle(
                    color = if (active) AccentIvory else lineColor,
                    radius = (if (active) 7.5.dp else 5.5.dp).toPx(),
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
    }
}
