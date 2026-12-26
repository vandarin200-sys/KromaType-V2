package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BlurCircular
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class ColorPickerTab(val label: String) {
    PALET("Palet"),
    RGB("MHB"),
    HSB("HSB")
}

private val DefaultPaletteColors: List<Int> = listOf(
    0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFFF0000.toInt(), 0xFFFF5500.toInt(),
    0xFFFFAA00.toInt(), 0xFFFFFF00.toInt(), 0xFFAAFF00.toInt(), 0xFF55FF00.toInt(),
    0xFF00FF00.toInt(), 0xFF00FF55.toInt(), 0xFF00FFAA.toInt(), 0xFF00FFFF.toInt(),
    0xFF00AAFF.toInt(), 0xFF0055FF.toInt(), 0xFF0000FF.toInt(), 0xFF5500FF.toInt(),
    0xFFAA00FF.toInt(), 0xFFFF00FF.toInt(), 0xFFFF00AA.toInt(), 0xFFFF0055.toInt(),
    0xFFF6EFE0.toInt(), 0xFFFCECC0.toInt(), 0xFFFBE2A8.toInt(), 0xFFF7C39B.toInt(),
    0xFFB8926A.toInt()
)

private enum class WheelDragZone { NONE, RING, DIAMOND }

private data class WheelGeometry(
    val cx: Float,
    val cy: Float,
    val outerR: Float,
    val ringThickness: Float,
    val ringMidR: Float,
    val innerR: Float,
    val diamondHalf: Float,
    val diamondSide: Float
)

private fun computeWheelGeometry(width: Float, height: Float, outerPadPx: Float, gapPx: Float): WheelGeometry {
    val cx = width * 0.5f
    val cy = height * 0.5f
    val outerR = (minOf(width, height) * 0.5f - outerPadPx).coerceAtLeast(24f)
    val ringThickness = (outerR * 0.21f).coerceAtLeast(10f)
    val ringMidR = outerR - ringThickness * 0.5f
    val innerR = (outerR - ringThickness).coerceAtLeast(12f)
    // Guarantee the 4 rotated corners of the SV square stay strictly inside innerR with clear margin
    val diamondHalf = ((innerR - gapPx) / sqrt(2f)).coerceAtLeast(8f)
    return WheelGeometry(
        cx = cx,
        cy = cy,
        outerR = outerR,
        ringThickness = ringThickness,
        ringMidR = ringMidR,
        innerR = innerR,
        diamondHalf = diamondHalf,
        diamondSide = diamondHalf * 2f
    )
}

/**
 * Compact darkroom "Warna" picker panel inspired by ibisPaint:
 * - Crisp non-overlapping Hue Ring + 45° rotated SV Diamond (mathematically bounded inside ring)
 * - Clamped gradient sliders with − / + steppers (thumbs never overlap buttons)
 * - Bounded height with vertical scroll fallback so it never clips or collides on smaller screens
 */
@Composable
fun ColorPickerPanel(
    selectedColor: Int,
    previousColor: Int,
    opacity: Float,
    savedPaletteColors: List<Int>,
    recentColors: List<Int>,
    onColorChange: (Int) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onSaveCurrentColor: (Int) -> Unit,
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var activeTab by remember { mutableStateOf(ColorPickerTab.HSB) }

    // Canonical HSV state so hue stays intact even when saturation/value hit 0 (black/white/gray)
    var hue by remember { mutableFloatStateOf(0f) }
    var sat by remember { mutableFloatStateOf(0f) }
    var bri by remember { mutableFloatStateOf(0f) }
    var lastEmitted by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(selectedColor) {
        if (lastEmitted == selectedColor) return@LaunchedEffect
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(selectedColor, hsv)
        if (hsv[1] > 0.005f) hue = hsv[0]
        sat = hsv[1]
        bri = hsv[2]
    }

    fun emitHsv(h: Float, s: Float, v: Float) {
        val nh = ((h % 360f) + 360f) % 360f
        val ns = s.coerceIn(0f, 1f)
        val nv = v.coerceIn(0f, 1f)
        hue = nh
        sat = ns
        bri = nv
        val argb = AndroidColor.HSVToColor(floatArrayOf(nh, ns, nv))
        lastEmitted = argb
        onColorChange(argb)
    }

    fun emitRgb(r: Int, g: Int, b: Int) {
        val argb = AndroidColor.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(argb, hsv)
        if (hsv[1] > 0.005f) hue = hsv[0]
        sat = hsv[1]
        bri = hsv[2]
        lastEmitted = argb
        onColorChange(argb)
    }

    val currentR = AndroidColor.red(selectedColor)
    val currentG = AndroidColor.green(selectedColor)
    val currentB = AndroidColor.blue(selectedColor)
    val hexText = remember(selectedColor) {
        String.format("#%02X%02X%02X", currentR, currentG, currentB)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .background(StudioSheet)
            .border(1.dp, StudioDivider, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .testTag("color_picker_panel")
    ) {
        // Header row: "Warna" + dual [current | previous] swatch box + Close button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Warna",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = InkPrimary,
                modifier = Modifier.weight(1f)
            )
            Row(
                modifier = Modifier
                    .width(68.dp)
                    .height(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.dp, StudioDivider, RoundedCornerShape(6.dp))
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(Color(selectedColor))
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxSize()
                        .background(StudioDivider)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(Color(previousColor))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onColorChange(previousColor)
                        }
                        .testTag("color_picker_previous_swatch")
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("color_picker_close_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Tutup panel warna",
                    tint = InkSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        HorizontalDivider(color = StudioDivider, thickness = 1.dp)

        // Scrollable tab content container so smaller/split viewports never clip or crush controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
        ) {
            when (activeTab) {
                ColorPickerTab.PALET -> {
                    PaletteTabContent(
                        selectedColor = selectedColor,
                        savedColors = savedPaletteColors,
                        recentColors = recentColors,
                        onPickColor = { c ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onColorChange(c)
                        },
                        onSaveColor = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSaveCurrentColor(selectedColor)
                        }
                    )
                }

                ColorPickerTab.RGB, ColorPickerTab.HSB -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Bounded square Hue Ring + 45° rotated SV diamond
                        HueRingAndDiamond(
                            hue = hue,
                            sat = sat,
                            bri = bri,
                            currentColor = selectedColor,
                            onChange = { nh, ns, nv -> emitHsv(nh, ns, nv) },
                            modifier = Modifier
                                .size(196.dp)
                                .padding(2.dp)
                        )

                        Spacer(Modifier.height(2.dp))

                        // Hex readout
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = hexText,
                                style = NumericReadoutStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                                color = InkPrimary
                            )
                            Text(
                                text = "R $currentR  G $currentG  B $currentB",
                                style = NumericReadoutStyle.copy(fontSize = 10.sp),
                                color = InkSecondary
                            )
                        }

                        Spacer(Modifier.height(4.dp))

                        if (activeTab == ColorPickerTab.HSB) {
                            GradientSliderRow(
                                readout = "${hue.roundToInt()}°",
                                fraction = hue / 360f,
                                gradientColors = listOf(
                                    Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00),
                                    Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000)
                                ),
                                checkerboard = false,
                                onFractionChange = { f -> emitHsv(f * 360f, sat, bri) },
                                onStep = { d -> emitHsv(hue + d * 2f, sat, bri) }
                            )
                            val satStart = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 0f, bri)))
                            val satEnd = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, bri)))
                            GradientSliderRow(
                                readout = "${(sat * 100).roundToInt()}%",
                                fraction = sat,
                                gradientColors = listOf(satStart, satEnd),
                                checkerboard = false,
                                onFractionChange = { f -> emitHsv(hue, f, bri) },
                                onStep = { d -> emitHsv(hue, sat + d * 0.02f, bri) }
                            )
                            val briEnd = Color(AndroidColor.HSVToColor(floatArrayOf(hue, sat, 1f)))
                            GradientSliderRow(
                                readout = "${(bri * 100).roundToInt()}%",
                                fraction = bri,
                                gradientColors = listOf(Color.Black, briEnd),
                                checkerboard = false,
                                onFractionChange = { f -> emitHsv(hue, sat, f) },
                                onStep = { d -> emitHsv(hue, sat, bri + d * 0.02f) }
                            )
                        } else {
                            GradientSliderRow(
                                readout = "$currentR",
                                fraction = currentR / 255f,
                                gradientColors = listOf(
                                    Color(AndroidColor.rgb(0, currentG, currentB)),
                                    Color(AndroidColor.rgb(255, currentG, currentB))
                                ),
                                checkerboard = false,
                                onFractionChange = { f -> emitRgb((f * 255f).roundToInt(), currentG, currentB) },
                                onStep = { d -> emitRgb(currentR + d, currentG, currentB) }
                            )
                            GradientSliderRow(
                                readout = "$currentG",
                                fraction = currentG / 255f,
                                gradientColors = listOf(
                                    Color(AndroidColor.rgb(currentR, 0, currentB)),
                                    Color(AndroidColor.rgb(currentR, 255, currentB))
                                ),
                                checkerboard = false,
                                onFractionChange = { f -> emitRgb(currentR, (f * 255f).roundToInt(), currentB) },
                                onStep = { d -> emitRgb(currentR, currentG + d, currentB) }
                            )
                            GradientSliderRow(
                                readout = "$currentB",
                                fraction = currentB / 255f,
                                gradientColors = listOf(
                                    Color(AndroidColor.rgb(currentR, currentG, 0)),
                                    Color(AndroidColor.rgb(currentR, currentG, 255))
                                ),
                                checkerboard = false,
                                onFractionChange = { f -> emitRgb(currentR, currentG, (f * 255f).roundToInt()) },
                                onStep = { d -> emitRgb(currentR, currentG, currentB + d) }
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = StudioDivider, thickness = 1.dp)

        // Shared Opacity Bar (always visible across all 3 tabs)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(StudioCard)
                .padding(horizontal = 12.dp, vertical = 2.dp)
        ) {
            GradientSliderRow(
                readout = "${(opacity * 100).roundToInt()}%",
                fraction = opacity,
                gradientColors = listOf(Color.Transparent, Color(selectedColor)),
                checkerboard = true,
                onFractionChange = { f -> onOpacityChange(f.coerceIn(0.05f, 1f)) },
                onStep = { d -> onOpacityChange((opacity + d * 0.05f).coerceIn(0.05f, 1f)) }
            )
        }

        HorizontalDivider(color = StudioDivider, thickness = 1.dp)

        // Bottom 3-tab switcher: Palet | MHB | HSB
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(StudioBackdrop),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ColorTabButton(
                icon = Icons.Rounded.GridView,
                label = "Palet",
                selected = activeTab == ColorPickerTab.PALET,
                onClick = { activeTab = ColorPickerTab.PALET },
                modifier = Modifier.weight(1f).testTag("color_tab_palet")
            )
            ColorTabButton(
                icon = Icons.Rounded.BlurCircular,
                label = "MHB",
                selected = activeTab == ColorPickerTab.RGB,
                onClick = { activeTab = ColorPickerTab.RGB },
                modifier = Modifier.weight(1f).testTag("color_tab_rgb")
            )
            ColorTabButton(
                icon = Icons.Rounded.DonutLarge,
                label = "HSB",
                selected = activeTab == ColorPickerTab.HSB,
                onClick = { activeTab = ColorPickerTab.HSB },
                modifier = Modifier.weight(1f).testTag("color_tab_hsb")
            )
        }
    }
}

@Composable
private fun PaletteTabContent(
    selectedColor: Int,
    savedColors: List<Int>,
    recentColors: List<Int>,
    onPickColor: (Int) -> Unit,
    onSaveColor: () -> Unit
) {
    val combined = remember(savedColors) { DefaultPaletteColors + savedColors }
    val columns = 8
    val rows = 5

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Section header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(StudioBackdrop)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Palet", style = MaterialTheme.typography.labelMedium, color = InkPrimary, modifier = Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onSaveColor)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("palette_save_swatch"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Simpan warna", tint = AccentIvory, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(2.dp))
                Text("Simpan", style = MaterialTheme.typography.labelSmall, color = AccentIvory)
            }
        }

        // Compact 8x5 swatch grid (fixed 36dp row height keeps tab footprint uniform)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, StudioDivider, RoundedCornerShape(8.dp))
        ) {
            for (r in 0 until rows) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                ) {
                    for (c in 0 until columns) {
                        val idx = r * columns + c
                        val swatchColor = combined.getOrNull(idx)
                        val isSelected = swatchColor != null && swatchColor == selectedColor
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .background(if ((r + c) % 2 == 0) Color(0xFF424750) else Color(0xFF343840))
                                .then(
                                    if (swatchColor != null) Modifier.background(Color(swatchColor)) else Modifier
                                )
                                .border(
                                    width = if (isSelected) 2.dp else 0.5.dp,
                                    color = if (isSelected) AccentIvory else StudioBackdrop.copy(alpha = 0.4f)
                                )
                                .clickable {
                                    if (swatchColor != null) onPickColor(swatchColor) else onSaveColor()
                                }
                        )
                    }
                }
            }
        }

        // Recent colors bar
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Terakhir Dipakai",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = InkSecondary
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.dp, StudioDivider, RoundedCornerShape(6.dp))
            ) {
                for (i in 0 until 8) {
                    val rc = recentColors.getOrNull(i)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .background(if (i % 2 == 0) Color(0xFF424750) else Color(0xFF343840))
                            .then(if (rc != null) Modifier.background(Color(rc)) else Modifier)
                            .border(0.5.dp, StudioBackdrop.copy(alpha = 0.35f))
                            .clickable(enabled = rc != null) {
                                if (rc != null) onPickColor(rc)
                            }
                    )
                }
            }
        }
    }
}

@Composable
private fun HueRingAndDiamond(
    hue: Float,
    sat: Float,
    bri: Float,
    currentColor: Int,
    onChange: (Float, Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val outerPadPx = with(density) { 8.dp.toPx() }
    val gapPx = with(density) { 8.dp.toPx() }

    val latestHue by rememberUpdatedState(hue)
    val latestSat by rememberUpdatedState(sat)
    val latestBri by rememberUpdatedState(bri)
    val latestOnChange by rememberUpdatedState(onChange)

    val svBitmap = remember(hue.roundToInt()) {
        val sz = 96
        val pixels = IntArray(sz * sz)
        val h = hue
        for (y in 0 until sz) {
            val v = 1f - (y.toFloat() / (sz - 1))
            val rowOff = y * sz
            for (x in 0 until sz) {
                val s = x.toFloat() / (sz - 1)
                pixels[rowOff + x] = AndroidColor.HSVToColor(floatArrayOf(h, s, v))
            }
        }
        Bitmap.createBitmap(pixels, sz, sz, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    val ringColors = remember {
        listOf(
            Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00),
            Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000)
        )
    }

    Canvas(
        modifier = modifier
            .clipToBounds()
            .pointerInput(outerPadPx, gapPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val g = computeWheelGeometry(size.width.toFloat(), size.height.toFloat(), outerPadPx, gapPx)
                    val dist = (down.position - Offset(g.cx, g.cy)).getDistance()
                    val zone = when {
                        dist >= g.innerR - 6f -> WheelDragZone.RING
                        else -> WheelDragZone.DIAMOND
                    }

                    fun applyAt(pos: Offset) {
                        val dx = pos.x - g.cx
                        val dy = pos.y - g.cy
                        if (zone == WheelDragZone.RING) {
                            val angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                            val nh = (angle + 360f) % 360f
                            latestOnChange(nh, latestSat, latestBri)
                        } else if (zone == WheelDragZone.DIAMOND) {
                            val invSqrt2 = 0.70710677f
                            val rx = (dx + dy) * invSqrt2
                            val ry = (-dx + dy) * invSqrt2
                            val s = ((rx / g.diamondSide) + 0.5f).coerceIn(0f, 1f)
                            val v = (0.5f - (ry / g.diamondSide)).coerceIn(0f, 1f)
                            latestOnChange(latestHue, s, v)
                        }
                    }

                    applyAt(down.position)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val ch = event.changes.firstOrNull { it.pressed } ?: break
                        ch.consume()
                        applyAt(ch.position)
                    } while (event.changes.any { it.pressed })
                }
            }
            .testTag("color_wheel_canvas")
    ) {
        val g = computeWheelGeometry(size.width, size.height, outerPadPx, gapPx)

        // Outer smooth 360° Hue Ring
        drawCircle(
            brush = Brush.sweepGradient(ringColors, center = Offset(g.cx, g.cy)),
            radius = g.ringMidR,
            center = Offset(g.cx, g.cy),
            style = Stroke(width = g.ringThickness)
        )

        // Subtle crisp outline on inner & outer edge of ring
        drawCircle(
            color = StudioDivider,
            radius = g.outerR,
            center = Offset(g.cx, g.cy),
            style = Stroke(width = 1.dp.toPx())
        )
        drawCircle(
            color = StudioDivider,
            radius = g.innerR,
            center = Offset(g.cx, g.cy),
            style = Stroke(width = 1.dp.toPx())
        )

        // Rotated 45° SV Diamond strictly inside the ring
        withTransform({
            translate(g.cx, g.cy)
            rotate(45f)
        }) {
            val sidePx = g.diamondSide.roundToInt().coerceAtLeast(1)
            val offPx = (-g.diamondHalf).roundToInt()
            drawImage(
                image = svBitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(svBitmap.width, svBitmap.height),
                dstOffset = IntOffset(offPx, offPx),
                dstSize = IntSize(sidePx, sidePx),
                filterQuality = FilterQuality.Medium
            )
            drawRect(
                color = StudioDivider,
                topLeft = Offset(-g.diamondHalf, -g.diamondHalf),
                size = Size(g.diamondSide, g.diamondSide),
                style = Stroke(width = 1.dp.toPx())
            )

            // SV thumb indicator
            val tx = (sat - 0.5f) * g.diamondSide
            val ty = (0.5f - bri) * g.diamondSide
            drawCircle(color = Color(currentColor), radius = 7.dp.toPx(), center = Offset(tx, ty))
            drawCircle(color = Color.Black.copy(alpha = 0.55f), radius = 8.dp.toPx(), center = Offset(tx, ty), style = Stroke(width = 2.8.dp.toPx()))
            drawCircle(color = Color.White, radius = 8.dp.toPx(), center = Offset(tx, ty), style = Stroke(width = 1.8.dp.toPx()))
        }

        // Hue thumb indicator on the outer ring
        val rad = hue * PI / 180.0
        val hx = g.cx + (cos(rad) * g.ringMidR).toFloat()
        val hy = g.cy + (sin(rad) * g.ringMidR).toFloat()
        drawCircle(color = Color.Black.copy(alpha = 0.5f), radius = 8.5.dp.toPx(), center = Offset(hx, hy), style = Stroke(width = 3.dp.toPx()))
        drawCircle(color = Color.White, radius = 8.5.dp.toPx(), center = Offset(hx, hy), style = Stroke(width = 2.2.dp.toPx()))
    }
}

@Composable
private fun GradientSliderRow(
    readout: String,
    fraction: Float,
    gradientColors: List<Color>,
    checkerboard: Boolean,
    onFractionChange: (Float) -> Unit,
    onStep: (Int) -> Unit
) {
    val density = LocalDensity.current
    val thumbRPx = with(density) { 8.5.dp.toPx() }
    val latestOnFraction by rememberUpdatedState(onFractionChange)
    val clamped = fraction.coerceIn(0f, 1f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = readout,
            style = NumericReadoutStyle.copy(fontSize = 11.sp),
            color = InkPrimary,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier
                .width(38.dp)
                .padding(end = 4.dp)
        )
        StepperDotButton(icon = Icons.Rounded.Remove, contentDescription = "Kurangi", onClick = { onStep(-1) })

        Box(
            modifier = Modifier
                .weight(1f)
                .height(34.dp)
                .pointerInput(thumbRPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val trackW = (size.width.toFloat() - thumbRPx * 2f).coerceAtLeast(1f)
                        latestOnFraction(((down.position.x - thumbRPx) / trackW).coerceIn(0f, 1f))
                        do {
                            val ev = awaitPointerEvent(PointerEventPass.Main)
                            val ch = ev.changes.firstOrNull { it.pressed } ?: break
                            ch.consume()
                            latestOnFraction(((ch.position.x - thumbRPx) / trackW).coerceIn(0f, 1f))
                        } while (ev.changes.any { it.pressed })
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
            ) {
                val trackLeft = thumbRPx
                val trackW = (size.width - thumbRPx * 2f).coerceAtLeast(1f)
                val trackH = 10.dp.toPx()
                val top = (size.height - trackH) * 0.5f
                val r = CornerRadius(trackH * 0.5f, trackH * 0.5f)
                val clip = Path().apply {
                    addRoundRect(RoundRect(trackLeft, top, trackLeft + trackW, top + trackH, r))
                }
                clipPath(clip) {
                    if (checkerboard) {
                        val cell = trackH * 0.5f
                        drawRect(Color(0xFFDADCE0), Offset(trackLeft, top), Size(trackW, trackH))
                        var x = trackLeft
                        var col = 0
                        while (x < trackLeft + trackW) {
                            val rowOffset = if (col % 2 == 0) 0f else cell
                            drawRect(Color(0xFF9AA0AA), Offset(x, top + rowOffset), Size(cell, cell))
                            x += cell
                            col++
                        }
                    }
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = gradientColors,
                            startX = trackLeft,
                            endX = trackLeft + trackW
                        ),
                        topLeft = Offset(trackLeft, top),
                        size = Size(trackW, trackH)
                    )
                }

                // Thumb clamped strictly inside [trackLeft, trackLeft + trackW] so it never overlaps - / +
                val thumbX = trackLeft + clamped * trackW
                val thumbY = size.height * 0.5f
                drawCircle(color = Color.Black.copy(alpha = 0.45f), radius = thumbRPx + 1.dp.toPx(), center = Offset(thumbX, thumbY))
                drawCircle(color = Color.White, radius = thumbRPx, center = Offset(thumbX, thumbY))
            }
        }

        StepperDotButton(icon = Icons.Rounded.Add, contentDescription = "Tambah", onClick = { onStep(1) })
    }
}

@Composable
private fun StepperDotButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(StudioBackdrop)
                .border(1.dp, StudioDivider, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = InkPrimary,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

@Composable
private fun ColorTabButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) AccentCoral else InkPrimary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = if (selected) AccentCoral else InkSecondary,
            maxLines = 1
        )
    }
}
