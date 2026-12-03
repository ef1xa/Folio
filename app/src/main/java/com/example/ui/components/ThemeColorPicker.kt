package com.example.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Interactive 2D Saturation-Brightness color pad + spectrum Hue strip + quick swatch bar + Hex editor.
 * Optionally displays a live WCAG contrast ratio pill when [contrastReferenceColor] is provided.
 */
@Composable
fun StudioColorPicker(
    roleKey: String,
    roleLabel: String,
    colorArgb: Long,
    quickSwatches: List<Long>,
    onColorChanged: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contrastReferenceColor: Color? = null,
) {
    val initialHsv = remember(roleKey) {
        FloatArray(3).also { AndroidColor.colorToHSV(colorArgb.toInt(), it) }
    }
    var hue by remember(roleKey) { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember(roleKey) { mutableFloatStateOf(initialHsv[1]) }
    var brightness by remember(roleKey) { mutableFloatStateOf(initialHsv[2]) }
    var hexInput by remember(roleKey) { mutableStateOf(formatHexColor(colorArgb)) }

    LaunchedEffect(colorArgb, roleKey) {
        val formatted = formatHexColor(colorArgb)
        if (!hexInput.equals(formatted, ignoreCase = true)) {
            val hsv = FloatArray(3)
            AndroidColor.colorToHSV(colorArgb.toInt(), hsv)
            if (hsv[1] > 0.01f && hsv[2] > 0.01f) {
                hue = hsv[0]
            }
            saturation = hsv[1]
            brightness = hsv[2]
            hexInput = formatted
        }
    }

    fun emitHsv(h: Float, s: Float, v: Float) {
        val clampedH = h.coerceIn(0f, 360f)
        val clampedS = s.coerceIn(0f, 1f)
        val clampedV = v.coerceIn(0f, 1f)
        val rgbInt = AndroidColor.HSVToColor(floatArrayOf(clampedH, clampedS, clampedV))
        val argbLong = rgbInt.toLong() and 0xFFFFFFFFL
        hexInput = formatHexColor(argbLong)
        onColorChanged(argbLong)
    }

    val activeColor = Color(AndroidColor.HSVToColor(floatArrayOf(hue, saturation, brightness)))
    val pureHueColor = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
    val rainbowColors = remember {
        listOf(
            Color(0xFFFF0000),
            Color(0xFFFFFF00),
            Color(0xFF00FF00),
            Color(0xFF00FFFF),
            Color(0xFF0000FF),
            Color(0xFFFF00FF),
            Color(0xFFFF0000),
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 2D Saturation / Brightness Canvas Pad
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(164.dp)
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                .pointerInput(roleKey) {
                    detectTapGestures { offset ->
                        val s = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val v = (1f - offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        saturation = s
                        brightness = v
                        emitHsv(hue, s, v)
                    }
                }
                .pointerInput(roleKey) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val pos = change.position
                        val s = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val v = (1f - pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        saturation = s
                        brightness = v
                        emitHsv(hue, s, v)
                    }
                }
                .testTag("studio_color_pad_$roleKey"),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Horizontal saturation gradient: white -> pure hue
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.White, pureHueColor),
                    ),
                )
                // Vertical brightness gradient: transparent -> black
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black),
                    ),
                )
                // Reticle thumb
                val thumbX = (saturation * size.width).coerceIn(10f, size.width - 10f)
                val thumbY = ((1f - brightness) * size.height).coerceIn(10f, size.height - 10f)
                val center = Offset(thumbX, thumbY)
                drawCircle(
                    color = Color.Black.copy(alpha = 0.35f),
                    radius = 12.dp.toPx(),
                    center = center,
                )
                drawCircle(
                    color = activeColor,
                    radius = 9.dp.toPx(),
                    center = center,
                )
                drawCircle(
                    color = Color.White,
                    radius = 10.5.dp.toPx(),
                    center = center,
                    style = Stroke(width = 2.5.dp.toPx()),
                )
            }
        }

        // Interactive Spectrum Hue Bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .pointerInput(roleKey) {
                    detectTapGestures { offset ->
                        val nextHue = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f) * 360f
                        hue = nextHue
                        emitHsv(nextHue, saturation, brightness)
                    }
                }
                .pointerInput(roleKey) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val nextHue = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f) * 360f
                        hue = nextHue
                        emitHsv(nextHue, saturation, brightness)
                    }
                }
                .testTag("studio_hue_bar_$roleKey"),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val barHeight = 14.dp.toPx()
                val top = (size.height - barHeight) / 2f
                drawRoundRect(
                    brush = Brush.horizontalGradient(rainbowColors),
                    topLeft = Offset(0f, top),
                    size = androidx.compose.ui.geometry.Size(size.width, barHeight),
                    cornerRadius = CornerRadius(barHeight / 2f, barHeight / 2f),
                )
                val thumbX = ((hue / 360f) * size.width).coerceIn(12.dp.toPx(), size.width - 12.dp.toPx())
                val center = Offset(thumbX, size.height / 2f)
                drawCircle(
                    color = Color.Black.copy(alpha = 0.28f),
                    radius = 12.dp.toPx(),
                    center = center,
                )
                drawCircle(
                    color = pureHueColor,
                    radius = 9.dp.toPx(),
                    center = center,
                )
                drawCircle(
                    color = Color.White,
                    radius = 10.5.dp.toPx(),
                    center = center,
                    style = Stroke(width = 2.5.dp.toPx()),
                )
            }
        }

        // Quick Swatch Strip
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
        ) {
            items(quickSwatches, key = { "${roleKey}_$it" }) { swatchArgb ->
                val swatchColor = Color(swatchArgb)
                val isSelected = (swatchArgb and 0x00FFFFFFL) == (colorArgb and 0x00FFFFFFL)
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(swatchColor)
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape,
                        )
                        .clickable {
                            val hsv = FloatArray(3)
                            AndroidColor.colorToHSV(swatchArgb.toInt(), hsv)
                            hue = hsv[0]
                            saturation = hsv[1]
                            brightness = hsv[2]
                            hexInput = formatHexColor(swatchArgb)
                            onColorChanged(swatchArgb)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected swatch",
                            tint = if (swatchColor.luminance() > 0.45f) Color.Black else Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        // Preview Swatch + Hex Input + Optional Contrast Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(activeColor)
                    .border(1.5.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium),
            )
            OutlinedTextField(
                value = hexInput,
                onValueChange = { raw ->
                    val cleaned = raw.uppercase(Locale.US).filter { it in "0123456789ABCDEF#" }.take(7)
                    hexInput = cleaned
                    parseHexColorOrNull(cleaned)?.let { parsedArgb ->
                        val hsv = FloatArray(3)
                        AndroidColor.colorToHSV(parsedArgb.toInt(), hsv)
                        hue = hsv[0]
                        saturation = hsv[1]
                        brightness = hsv[2]
                        onColorChanged(parsedArgb)
                    }
                },
                singleLine = true,
                label = { Text("$roleLabel Hex") },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier
                    .weight(1f)
                    .testTag("custom_color_hex_input"),
            )
            if (contrastReferenceColor != null) {
                val ratio = computeContrastRatio(activeColor, contrastReferenceColor)
                val (badgeLabel, badgeContainer, badgeContent) = when {
                    ratio >= 7.0 -> Triple(
                        String.format(Locale.US, "%.1f:1 AAA", ratio),
                        MaterialTheme.colorScheme.tertiaryContainer,
                        MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    ratio >= 4.5 -> Triple(
                        String.format(Locale.US, "%.1f:1 AA", ratio),
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    else -> Triple(
                        String.format(Locale.US, "%.1f:1 Low", ratio),
                        MaterialTheme.colorScheme.errorContainer,
                        MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = badgeContainer,
                    border = BorderStroke(1.dp, badgeContent.copy(alpha = 0.22f)),
                ) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeContent,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

private fun computeContrastRatio(c1: Color, c2: Color): Double {
    val l1 = c1.luminance().toDouble()
    val l2 = c2.luminance().toDouble()
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)
}

internal fun formatHexColor(argb: Long): String {
    val rgb = argb.toInt() and 0x00FFFFFF
    return String.format(Locale.US, "#%06X", rgb)
}

internal fun parseHexColorOrNull(input: String): Long? {
    val stripped = input.removePrefix("#")
    if (stripped.length != 6) return null
    val rgb = stripped.toLongOrNull(16) ?: return null
    return 0xFF000000L or rgb
}
