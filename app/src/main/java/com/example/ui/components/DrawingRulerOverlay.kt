package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.CanvasViewportTransform
import com.example.engine.model.DrawingRulerState
import com.example.engine.model.DrawingRulerType
import com.example.engine.model.RulerGeometry
import com.example.engine.model.SymmetryRulerType
import com.example.engine.retouch.SelectionEngine
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class RulerDragMode { NONE, MOVE, ROTATE, RADIUS, MOVE_SYM, MOVE_VP1, MOVE_VP2, MOVE_VP3 }

private fun docNormToOverlay(
    nx: Float,
    ny: Float,
    vt: CanvasViewportTransform
): Offset {
    val docCenterX = vt.docLeft + vt.docWidthPx * 0.5f
    val docCenterY = vt.docTop + vt.docHeightPx * 0.5f
    val ux = vt.docLeft + nx * vt.docWidthPx
    val uy = vt.docTop + ny * vt.docHeightPx
    val (sx, sy) = SelectionEngine.rotatePoint(ux, uy, docCenterX, docCenterY, vt.rotationDeg)
    return Offset(sx, sy)
}

/**
 * Interactive ibisPaint-style drawing & symmetry ruler overlay.
 * - Parallel lines for Straight Ruler with center move (⊕) and dual rotate (○) handles
 * - Circle, Ellipse & Radial guides with live handles
 * - Symmetry axis lines (blue by default) with draggable center handle
 * - Floating dark translucent readout HUD showing live angle (°) and document coordinates (x, y)
 * - Only the handles consume touches; the rest of the canvas passes straight through to painting/zooming.
 *
 * IMPORTANT: `.offset { ... }.size(...)` MUST be applied BEFORE `.pointerInput(...)` so each
 * handle's hit target tracks its visual position, and drag angles/deltas are calculated in
 * root coordinates via `LayoutCoordinates.localToRoot` so moving handles never cancel their own drag.
 */
@Composable
fun DrawingRulerOverlay(
    ruler: DrawingRulerState,
    docWidth: Int,
    docHeight: Int,
    viewportTransform: CanvasViewportTransform?,
    onUpdateRuler: ((DrawingRulerState) -> DrawingRulerState) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!ruler.isAnyActive) return
    val vt = viewportTransform ?: return
    if (vt.docWidthPx <= 1f || vt.docHeightPx <= 1f) return

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    var dragMode by remember { mutableStateOf(RulerDragMode.NONE) }
    var lastSnapped by remember { mutableStateOf(false) }
    var overlayCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val latestRuler by rememberUpdatedState(ruler)
    val latestVt by rememberUpdatedState(vt)
    val latestOnUpdate by rememberUpdatedState(onUpdateRuler)

    val rulerColor = Color(ruler.rulerColor)
    val symColor = Color(ruler.symmetryColor)
    val rulerCenterScreen = docNormToOverlay(ruler.centerNormX, ruler.centerNormY, vt)
    val symCenterScreen = docNormToOverlay(ruler.symCenterNormX, ruler.symCenterNormY, vt)
    val totalAngleDeg = ruler.angleDeg + vt.rotationDeg
    val totalAngleRad = Math.toRadians(totalAngleDeg.toDouble())
    val dirX = cos(totalAngleRad).toFloat()
    val dirY = sin(totalAngleRad).toFloat()
    val perpX = -dirY
    val perpY = dirX

    val handleHitDp = 52.dp
    val halfHandlePx = with(density) { (handleHitDp / 2f).toPx() }
    val rotateHandleDistPx = with(density) { 104.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { overlayCoords = it }
    ) {
        // Drawn ruler guides (non-touch-blocking)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val diag = hypot(size.width.toDouble(), size.height.toDouble()).toFloat() * 1.4f

            // 1. Drawing Ruler Guides
            when (ruler.type) {
                DrawingRulerType.OFF -> Unit

                DrawingRulerType.STRAIGHT -> {
                    val spacingScreen = (ruler.spacingPx * (vt.docWidthPx / docWidth.coerceAtLeast(1).toFloat()))
                        .coerceIn(with(density) { 22.dp.toPx() }, with(density) { 140.dp.toPx() })
                    val count = ((diag / spacingScreen).toInt()).coerceIn(6, 28)
                    val guideColor = rulerColor.copy(alpha = 0.58f)
                    val mainStroke = 2.5.dp.toPx()
                    val guideStroke = 1.dp.toPx()

                    for (i in -count..count) {
                        val ox = rulerCenterScreen.x + perpX * (i * spacingScreen)
                        val oy = rulerCenterScreen.y + perpY * (i * spacingScreen)
                        drawLine(
                            color = if (i == 0) rulerColor else guideColor,
                            start = Offset(ox - dirX * diag, oy - dirY * diag),
                            end = Offset(ox + dirX * diag, oy + dirY * diag),
                            strokeWidth = if (i == 0) mainStroke else guideStroke
                        )
                    }
                }

                DrawingRulerType.CIRCLE -> {
                    val baseR = ruler.circleRadiusNorm * minOf(vt.docWidthPx, vt.docHeightPx)
                    for (mult in floatArrayOf(0.5f, 1f, 1.5f, 2f)) {
                        drawCircle(
                            color = if (mult == 1f) rulerColor else rulerColor.copy(alpha = 0.45f),
                            radius = (baseR * mult).coerceAtLeast(8f),
                            center = rulerCenterScreen,
                            style = Stroke(width = if (mult == 1f) 2.2.dp.toPx() else 1.dp.toPx())
                        )
                    }
                }

                DrawingRulerType.ELLIPSE -> {
                    val rx = (ruler.ellipseRxNorm * vt.docWidthPx).coerceAtLeast(16f)
                    val ry = (ruler.ellipseRyNorm * vt.docHeightPx).coerceAtLeast(16f)
                    withTransform({
                        rotate(degrees = totalAngleDeg, pivot = rulerCenterScreen)
                    }) {
                        for (mult in floatArrayOf(0.65f, 1f, 1.35f)) {
                            val crx = rx * mult
                            val cry = ry * mult
                            drawOval(
                                color = if (mult == 1f) rulerColor else rulerColor.copy(alpha = 0.45f),
                                topLeft = Offset(rulerCenterScreen.x - crx, rulerCenterScreen.y - cry),
                                size = Size(crx * 2f, cry * 2f),
                                style = Stroke(width = if (mult == 1f) 2.2.dp.toPx() else 1.dp.toPx())
                            )
                        }
                    }
                }

                DrawingRulerType.RADIAL -> {
                    val spokes = 24
                    for (i in 0 until spokes) {
                        val a = Math.toRadians((i * (360f / spokes) + totalAngleDeg).toDouble())
                        val ex = rulerCenterScreen.x + cos(a).toFloat() * diag
                        val ey = rulerCenterScreen.y + sin(a).toFloat() * diag
                        drawLine(
                            color = if (i % 6 == 0) rulerColor else rulerColor.copy(alpha = 0.45f),
                            start = rulerCenterScreen,
                            end = Offset(ex, ey),
                            strokeWidth = if (i % 6 == 0) 2.dp.toPx() else 1.dp.toPx()
                        )
                    }
                }

                DrawingRulerType.PERSP_1,
                DrawingRulerType.PERSP_2,
                DrawingRulerType.PERSP_3 -> {
                    val vp1 = docNormToOverlay(ruler.vp1NormX, ruler.vp1NormY, vt)
                    val vp2 = docNormToOverlay(ruler.vp2NormX, ruler.vp2NormY, vt)
                    val vp3 = docNormToOverlay(ruler.vp3NormX, ruler.vp3NormY, vt)

                    // Optional horizon line
                    if (ruler.showHorizonLine) {
                        val hDir = if (ruler.type == DrawingRulerType.PERSP_1) {
                            val a = Math.toRadians(vt.rotationDeg.toDouble())
                            Offset(cos(a).toFloat(), sin(a).toFloat())
                        } else {
                            val dx = vp2.x - vp1.x
                            val dy = vp2.y - vp1.y
                            val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1e-3f)
                            Offset(dx / len, dy / len)
                        }
                        drawLine(
                            color = rulerColor.copy(alpha = 0.92f),
                            start = Offset(vp1.x - hDir.x * diag, vp1.y - hDir.y * diag),
                            end = Offset(vp1.x + hDir.x * diag, vp1.y + hDir.y * diag),
                            strokeWidth = 2.dp.toPx()
                        )
                    }

                    // Converging rays for each active vanishing point
                    fun drawVpRays(center: Offset, rayColor: Color, count: Int = 14) {
                        for (i in 0 until count) {
                            val a = Math.toRadians((i * (360f / count)).toDouble())
                            val ex = center.x + cos(a).toFloat() * diag
                            val ey = center.y + sin(a).toFloat() * diag
                            drawLine(
                                color = rayColor.copy(alpha = 0.42f),
                                start = center,
                                end = Offset(ex, ey),
                                strokeWidth = 1.dp.toPx()
                            )
                        }
                    }

                    drawVpRays(vp1, rulerColor)
                    if (ruler.type == DrawingRulerType.PERSP_2 || ruler.type == DrawingRulerType.PERSP_3) {
                        drawVpRays(vp2, Color(0xFFFFB74D))
                    }
                    if (ruler.type == DrawingRulerType.PERSP_3) {
                        drawVpRays(vp3, Color(0xFF4DD0E1))
                    }
                }
            }

            // 2. Symmetry Ruler Axis Lines (Blue by default)
            when (ruler.symmetryType) {
                SymmetryRulerType.OFF -> Unit
                SymmetryRulerType.MIRROR_H -> {
                    val a = Math.toRadians((90f + vt.rotationDeg).toDouble())
                    val ux = cos(a).toFloat(); val uy = sin(a).toFloat()
                    drawLine(
                        color = symColor,
                        start = Offset(symCenterScreen.x - ux * diag, symCenterScreen.y - uy * diag),
                        end = Offset(symCenterScreen.x + ux * diag, symCenterScreen.y + uy * diag),
                        strokeWidth = 2.dp.toPx()
                    )
                }
                SymmetryRulerType.MIRROR_V -> {
                    val a = Math.toRadians(vt.rotationDeg.toDouble())
                    val ux = cos(a).toFloat(); val uy = sin(a).toFloat()
                    drawLine(
                        color = symColor,
                        start = Offset(symCenterScreen.x - ux * diag, symCenterScreen.y - uy * diag),
                        end = Offset(symCenterScreen.x + ux * diag, symCenterScreen.y + uy * diag),
                        strokeWidth = 2.dp.toPx()
                    )
                }
                SymmetryRulerType.QUAD -> {
                    val ah = Math.toRadians(vt.rotationDeg.toDouble())
                    val av = Math.toRadians((90f + vt.rotationDeg).toDouble())
                    val hx = cos(ah).toFloat(); val hy = sin(ah).toFloat()
                    val vx = cos(av).toFloat(); val vy = sin(av).toFloat()
                    drawLine(symColor, Offset(symCenterScreen.x - hx * diag, symCenterScreen.y - hy * diag), Offset(symCenterScreen.x + hx * diag, symCenterScreen.y + hy * diag), 2.dp.toPx())
                    drawLine(symColor, Offset(symCenterScreen.x - vx * diag, symCenterScreen.y - vy * diag), Offset(symCenterScreen.x + vx * diag, symCenterScreen.y + vy * diag), 2.dp.toPx())
                }
                SymmetryRulerType.RADIAL_6 -> {
                    for (i in 0 until 3) {
                        val a = Math.toRadians((i * 60f + vt.rotationDeg).toDouble())
                        val ux = cos(a).toFloat(); val uy = sin(a).toFloat()
                        drawLine(
                            color = symColor,
                            start = Offset(symCenterScreen.x - ux * diag, symCenterScreen.y - uy * diag),
                            end = Offset(symCenterScreen.x + ux * diag, symCenterScreen.y + uy * diag),
                            strokeWidth = 1.8.dp.toPx()
                        )
                    }
                }
            }
        }

        // 3. Interactive Handles for Drawing Ruler (skip center handle in perspective mode)
        if (ruler.type != DrawingRulerType.OFF && !ruler.isPerspective) {
            // Center Move Handle (⊕)
            RulerCircleHandle(
                center = rulerCenterScreen,
                hitSize = handleHitDp,
                halfHitPx = halfHandlePx,
                accentColor = rulerColor,
                showPlus = true,
                active = dragMode == RulerDragMode.MOVE,
                testTag = "ruler_move_handle",
                pointerModifier = { coordsRef ->
                    Modifier.pointerInput("ruler_move") {
                        var startCenterNorm = Offset.Zero
                        var startPointerRoot = Offset.Zero
                        detectDragGestures(
                            onDragStart = { startLocal ->
                                val c = coordsRef() ?: return@detectDragGestures
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                dragMode = RulerDragMode.MOVE
                                startCenterNorm = Offset(latestRuler.centerNormX, latestRuler.centerNormY)
                                startPointerRoot = c.localToRoot(startLocal)
                            },
                            onDragEnd = { dragMode = RulerDragMode.NONE },
                            onDragCancel = { dragMode = RulerDragMode.NONE },
                            onDrag = { change, _ ->
                                val c = coordsRef() ?: return@detectDragGestures
                                change.consume()
                                val curRoot = c.localToRoot(change.position)
                                val deltaRoot = curRoot - startPointerRoot
                                val v = latestVt
                                val (ldx, ldy) = SelectionEngine.rotatePoint(deltaRoot.x, deltaRoot.y, 0f, 0f, -v.rotationDeg)
                                latestOnUpdate { r ->
                                    r.copy(
                                        centerNormX = (startCenterNorm.x + ldx / v.docWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f),
                                        centerNormY = (startCenterNorm.y + ldy / v.docHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    )
                                }
                            }
                        )
                    }
                }
            )

            // Rotation handles (○) on both sides for Straight, Ellipse & Radial
            if (ruler.type == DrawingRulerType.STRAIGHT ||
                ruler.type == DrawingRulerType.ELLIPSE ||
                ruler.type == DrawingRulerType.RADIAL
            ) {
                listOf(-1f, 1f).forEachIndexed { idx, sign ->
                    val hDist = when (ruler.type) {
                        DrawingRulerType.ELLIPSE ->
                            (ruler.ellipseRxNorm * vt.docWidthPx).coerceIn(with(density) { 56.dp.toPx() }, with(density) { 180.dp.toPx() })
                        DrawingRulerType.RADIAL ->
                            with(density) { 92.dp.toPx() }
                        else -> rotateHandleDistPx
                    }
                    val hPos = Offset(
                        rulerCenterScreen.x + dirX * hDist * sign,
                        rulerCenterScreen.y + dirY * hDist * sign
                    )
                    RulerCircleHandle(
                        center = hPos,
                        hitSize = handleHitDp,
                        halfHitPx = halfHandlePx,
                        accentColor = rulerColor,
                        showPlus = false,
                        active = dragMode == RulerDragMode.ROTATE,
                        testTag = "ruler_rotate_handle_$idx",
                        pointerModifier = { coordsRef ->
                            Modifier.pointerInput("ruler_rot_$idx") {
                                var startPointerAngle = 0f
                                var startRulerAngle = 0f
                                detectDragGestures(
                                    onDragStart = { startLocal ->
                                        val c = coordsRef() ?: return@detectDragGestures
                                        val o = overlayCoords ?: return@detectDragGestures
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        dragMode = RulerDragMode.ROTATE
                                        startRulerAngle = latestRuler.angleDeg
                                        val pivotRoot = o.localToRoot(
                                            docNormToOverlay(latestRuler.centerNormX, latestRuler.centerNormY, latestVt)
                                        )
                                        val startRoot = c.localToRoot(startLocal)
                                        startPointerAngle = Math.toDegrees(
                                            atan2((startRoot.y - pivotRoot.y).toDouble(), (startRoot.x - pivotRoot.x).toDouble())
                                        ).toFloat()
                                        lastSnapped = false
                                    },
                                    onDragEnd = {
                                        dragMode = RulerDragMode.NONE
                                        lastSnapped = false
                                    },
                                    onDragCancel = {
                                        dragMode = RulerDragMode.NONE
                                        lastSnapped = false
                                    },
                                    onDrag = { change, _ ->
                                        val c = coordsRef() ?: return@detectDragGestures
                                        val o = overlayCoords ?: return@detectDragGestures
                                        change.consume()
                                        val pivotRoot = o.localToRoot(
                                            docNormToOverlay(latestRuler.centerNormX, latestRuler.centerNormY, latestVt)
                                        )
                                        val curRoot = c.localToRoot(change.position)
                                        val curPointerAngle = Math.toDegrees(
                                            atan2((curRoot.y - pivotRoot.y).toDouble(), (curRoot.x - pivotRoot.x).toDouble())
                                        ).toFloat()
                                        val rawAngle = RulerGeometry.normalizeAngleDeg(
                                            startRulerAngle + (curPointerAngle - startPointerAngle)
                                        )
                                        val (snapped, didSnap) = RulerGeometry.snapAngleDeg(rawAngle, thresholdDeg = 2.6f)
                                        if (didSnap && !lastSnapped) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        lastSnapped = didSnap
                                        latestOnUpdate { it.copy(angleDeg = snapped) }
                                    }
                                )
                            }
                        }
                    )
                }
            }

            // Radius handle for Circle
            if (ruler.type == DrawingRulerType.CIRCLE) {
                val rPx = (ruler.circleRadiusNorm * minOf(vt.docWidthPx, vt.docHeightPx)).coerceAtLeast(16f)
                val radPos = Offset(rulerCenterScreen.x + rPx, rulerCenterScreen.y)
                RulerCircleHandle(
                    center = radPos,
                    hitSize = handleHitDp,
                    halfHitPx = halfHandlePx,
                    accentColor = rulerColor,
                    showPlus = false,
                    active = dragMode == RulerDragMode.RADIUS,
                    testTag = "ruler_radius_handle",
                    pointerModifier = { coordsRef ->
                        Modifier.pointerInput("ruler_radius") {
                            detectDragGestures(
                                onDragStart = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    dragMode = RulerDragMode.RADIUS
                                },
                                onDragEnd = { dragMode = RulerDragMode.NONE },
                                onDragCancel = { dragMode = RulerDragMode.NONE },
                                onDrag = { change, _ ->
                                    val c = coordsRef() ?: return@detectDragGestures
                                    val o = overlayCoords ?: return@detectDragGestures
                                    change.consume()
                                    val v = latestVt
                                    val pivotRoot = o.localToRoot(
                                        docNormToOverlay(latestRuler.centerNormX, latestRuler.centerNormY, v)
                                    )
                                    val curRoot = c.localToRoot(change.position)
                                    val distPx = hypot((curRoot.x - pivotRoot.x).toDouble(), (curRoot.y - pivotRoot.y).toDouble()).toFloat()
                                    val minDim = minOf(v.docWidthPx, v.docHeightPx).coerceAtLeast(1f)
                                    latestOnUpdate { r ->
                                        r.copy(circleRadiusNorm = (distPx / minDim).coerceIn(0.05f, 0.85f))
                                    }
                                }
                            )
                        }
                    }
                )
            }
        }

        // 3b. Draggable Vanishing Point Handles (VP1, VP2, VP3) for Perspective Rulers
        if (ruler.isPerspective) {
            val vpSpecs = buildList {
                add(Triple(RulerDragMode.MOVE_VP1, "vp_handle_1", rulerColor))
                if (ruler.type == DrawingRulerType.PERSP_2 || ruler.type == DrawingRulerType.PERSP_3) {
                    add(Triple(RulerDragMode.MOVE_VP2, "vp_handle_2", Color(0xFFFFB74D)))
                }
                if (ruler.type == DrawingRulerType.PERSP_3) {
                    add(Triple(RulerDragMode.MOVE_VP3, "vp_handle_3", Color(0xFF4DD0E1)))
                }
            }
            vpSpecs.forEach { (mode, tag, color) ->
                val vpScreen = when (mode) {
                    RulerDragMode.MOVE_VP1 -> docNormToOverlay(ruler.vp1NormX, ruler.vp1NormY, vt)
                    RulerDragMode.MOVE_VP2 -> docNormToOverlay(ruler.vp2NormX, ruler.vp2NormY, vt)
                    else -> docNormToOverlay(ruler.vp3NormX, ruler.vp3NormY, vt)
                }
                RulerCircleHandle(
                    center = vpScreen,
                    hitSize = handleHitDp,
                    halfHitPx = halfHandlePx,
                    accentColor = color,
                    showPlus = true,
                    active = dragMode == mode,
                    testTag = tag,
                    pointerModifier = { coordsRef ->
                        Modifier.pointerInput(tag) {
                            var startNorm = Offset.Zero
                            var startPointerRoot = Offset.Zero
                            detectDragGestures(
                                onDragStart = { startLocal ->
                                    val c = coordsRef() ?: return@detectDragGestures
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    dragMode = mode
                                    val r = latestRuler
                                    startNorm = when (mode) {
                                        RulerDragMode.MOVE_VP1 -> Offset(r.vp1NormX, r.vp1NormY)
                                        RulerDragMode.MOVE_VP2 -> Offset(r.vp2NormX, r.vp2NormY)
                                        else -> Offset(r.vp3NormX, r.vp3NormY)
                                    }
                                    startPointerRoot = c.localToRoot(startLocal)
                                },
                                onDragEnd = { dragMode = RulerDragMode.NONE },
                                onDragCancel = { dragMode = RulerDragMode.NONE },
                                onDrag = { change, _ ->
                                    val c = coordsRef() ?: return@detectDragGestures
                                    change.consume()
                                    val curRoot = c.localToRoot(change.position)
                                    val deltaRoot = curRoot - startPointerRoot
                                    val v = latestVt
                                    val (ldx, ldy) = SelectionEngine.rotatePoint(deltaRoot.x, deltaRoot.y, 0f, 0f, -v.rotationDeg)
                                    val nx = (startNorm.x + ldx / v.docWidthPx.coerceAtLeast(1f)).coerceIn(-0.45f, 1.45f)
                                    val ny = (startNorm.y + ldy / v.docHeightPx.coerceAtLeast(1f)).coerceIn(-0.45f, 1.45f)
                                    latestOnUpdate { r ->
                                        when (mode) {
                                            RulerDragMode.MOVE_VP1 -> r.copy(vp1NormX = nx, vp1NormY = ny)
                                            RulerDragMode.MOVE_VP2 -> r.copy(vp2NormX = nx, vp2NormY = ny)
                                            else -> r.copy(vp3NormX = nx, vp3NormY = ny)
                                        }
                                    }
                                }
                            )
                        }
                    }
                )
            }
        }

        // 4. Interactive Center Move Handle for Symmetry Ruler
        if (ruler.symmetryType != SymmetryRulerType.OFF) {
            RulerCircleHandle(
                center = symCenterScreen,
                hitSize = handleHitDp,
                halfHitPx = halfHandlePx,
                accentColor = symColor,
                showPlus = true,
                active = dragMode == RulerDragMode.MOVE_SYM,
                testTag = "symmetry_move_handle",
                pointerModifier = { coordsRef ->
                    Modifier.pointerInput("sym_move") {
                        var startCenterNorm = Offset.Zero
                        var startPointerRoot = Offset.Zero
                        detectDragGestures(
                            onDragStart = { startLocal ->
                                val c = coordsRef() ?: return@detectDragGestures
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                dragMode = RulerDragMode.MOVE_SYM
                                startCenterNorm = Offset(latestRuler.symCenterNormX, latestRuler.symCenterNormY)
                                startPointerRoot = c.localToRoot(startLocal)
                            },
                            onDragEnd = { dragMode = RulerDragMode.NONE },
                            onDragCancel = { dragMode = RulerDragMode.NONE },
                            onDrag = { change, _ ->
                                val c = coordsRef() ?: return@detectDragGestures
                                change.consume()
                                val curRoot = c.localToRoot(change.position)
                                val deltaRoot = curRoot - startPointerRoot
                                val v = latestVt
                                val (ldx, ldy) = SelectionEngine.rotatePoint(deltaRoot.x, deltaRoot.y, 0f, 0f, -v.rotationDeg)
                                latestOnUpdate { r ->
                                    r.copy(
                                        symCenterNormX = (startCenterNorm.x + ldx / v.docWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f),
                                        symCenterNormY = (startCenterNorm.y + ldy / v.docHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    )
                                }
                            }
                        )
                    }
                }
            )
        }

        // 5. Floating ibisPaint-style live readout HUD (Angle° + X, Y coordinates)
        if (dragMode != RulerDragMode.NONE) {
            val isSym = dragMode == RulerDragMode.MOVE_SYM
            val pxX = ((if (isSym) ruler.symCenterNormX else ruler.centerNormX) * docWidth).roundToInt()
            val pxY = ((if (isSym) ruler.symCenterNormY else ruler.centerNormY) * docHeight).roundToInt()
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioBackdrop.copy(alpha = 0.88f))
                    .border(
                        width = 1.dp,
                        color = (if (isSym) symColor else rulerColor).copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("ruler_hud_readout"),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (!isSym && (ruler.type == DrawingRulerType.STRAIGHT ||
                        ruler.type == DrawingRulerType.ELLIPSE ||
                        ruler.type == DrawingRulerType.RADIAL)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = InkPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f°", ruler.angleDeg),
                            style = NumericReadoutStyle.copy(fontSize = 11.5.sp),
                            color = InkPrimary
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenWith,
                        contentDescription = null,
                        tint = InkPrimary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "( $pxX, $pxY )",
                        style = NumericReadoutStyle.copy(fontSize = 11.5.sp),
                        color = InkPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun RulerCircleHandle(
    center: Offset,
    hitSize: Dp,
    halfHitPx: Float,
    accentColor: Color,
    showPlus: Boolean,
    active: Boolean,
    testTag: String,
    pointerModifier: (() -> LayoutCoordinates?) -> Modifier
) {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val pointerMod = remember(pointerModifier) { pointerModifier { coords } }

    // CRITICAL ORDER: offset & size FIRST so onGloballyPositioned & pointerInput match visual position.
    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    (center.x - halfHitPx).roundToInt(),
                    (center.y - halfHitPx).roundToInt()
                )
            }
            .size(hitSize)
            .onGloballyPositioned { coords = it }
            .then(pointerMod)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(if (active) 26.dp else 22.dp)
                .clip(CircleShape)
                .background(if (active) accentColor.copy(alpha = 0.28f) else StudioBackdrop.copy(alpha = 0.78f))
                .border(
                    width = if (active) 2.6.dp else 2.dp,
                    color = accentColor,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (showPlus) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Geser penggaris",
                    tint = accentColor,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
