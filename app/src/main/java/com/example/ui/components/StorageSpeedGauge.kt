package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.model.formatIops
import com.example.model.formatSpeedMBps
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin

/**
 * Maps MB/s onto a smooth logarithmic [0..1] gauge fraction so both USB 2.0 (~25 MB/s)
 * and flagship UFS 4.0 (~2500 MB/s) read expressively across the full dial.
 */
private fun speedToLogFraction(mbps: Double): Float {
    if (!mbps.isFinite() || mbps <= 0.0) return 0f
    val maxRef = 2600.0
    val frac = ln(1.0 + mbps) / ln(1.0 + maxRef)
    return frac.toFloat().coerceIn(0f, 1f)
}

@Composable
fun StorageSpeedGauge(
    speedMBps: Double,
    peakSpeedMBps: Double,
    phaseShortLabel: String,
    statusSubtitle: String,
    iops: Double = 0.0,
    isActive: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    secondaryAccent: Color = MaterialTheme.colorScheme.tertiary,
    modifier: Modifier = Modifier,
) {
    val targetFraction = speedToLogFraction(speedMBps)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "speed_gauge_sweep",
    )
    val peakFraction = speedToLogFraction(peakSpeedMBps)

    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val peakColor = MaterialTheme.colorScheme.secondary

    Box(
        modifier = modifier.size(228.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 18.dp.toPx()
            val pad = strokePx + 6.dp.toPx()
            val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
            val topLeft = Offset(pad, pad)
            val startAngle = 150f
            val totalSweep = 240f

            // Background dial track
            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = totalSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )

            // Precision tick marks around outer ring
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerR = (arcSize.width / 2f) + strokePx * 0.78f
            val innerR = outerR - 5.dp.toPx()
            val tickCount = 24
            for (i in 0..tickCount) {
                val frac = i.toFloat() / tickCount.toFloat()
                val angleDeg = startAngle + frac * totalSweep
                val angleRad = angleDeg * (PI / 180.0)
                val isMajor = i % 6 == 0
                val r1 = if (isMajor) innerR - 3.dp.toPx() else innerR
                val p1 = Offset(
                    x = center.x + (r1 * cos(angleRad)).toFloat(),
                    y = center.y + (r1 * sin(angleRad)).toFloat(),
                )
                val p2 = Offset(
                    x = center.x + (outerR * cos(angleRad)).toFloat(),
                    y = center.y + (outerR * sin(angleRad)).toFloat(),
                )
                drawLine(
                    color = if (frac <= animatedFraction && animatedFraction > 0.01f) {
                        accentColor.copy(alpha = 0.75f)
                    } else {
                        tickColor
                    },
                    start = p1,
                    end = p2,
                    strokeWidth = if (isMajor) 2.2.dp.toPx() else 1.2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Active gradient speed sweep
            val sweepAngle = (animatedFraction * totalSweep).coerceAtLeast(if (isActive) 3f else 0f)
            if (sweepAngle > 0.5f) {
                val gradient = Brush.sweepGradient(
                    0.0f to accentColor,
                    0.5f to secondaryAccent,
                    1.0f to accentColor,
                    center = center,
                )
                drawArc(
                    brush = gradient,
                    startAngle = startAngle,
                    sweepAngle = sweepAngle,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )

                // Glowing tip indicator on active end of arc
                val tipRad = (startAngle + sweepAngle) * (PI / 180.0)
                val arcRadius = arcSize.width / 2f
                val tipCenter = Offset(
                    x = center.x + (arcRadius * cos(tipRad)).toFloat(),
                    y = center.y + (arcRadius * sin(tipRad)).toFloat(),
                )
                drawCircle(
                    color = accentColor.copy(alpha = 0.25f),
                    radius = 12.dp.toPx(),
                    center = tipCenter,
                )
                drawCircle(
                    color = Color.White,
                    radius = 4.5.dp.toPx(),
                    center = tipCenter,
                )
            }

            // Peak marker dot
            if (peakFraction > 0.02f) {
                val peakRad = (startAngle + peakFraction * totalSweep) * (PI / 180.0)
                val arcRadius = arcSize.width / 2f
                val peakPos = Offset(
                    x = center.x + (arcRadius * cos(peakRad)).toFloat(),
                    y = center.y + (arcRadius * sin(peakRad)).toFloat(),
                )
                drawCircle(
                    color = peakColor,
                    radius = 3.5.dp.toPx(),
                    center = peakPos,
                )
            }
        }

        // Center Telemetry Readout
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 24.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isActive) accentColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = phaseShortLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isActive) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }

            val valueText = if (speedMBps > 0.0) {
                formatSpeedMBps(speedMBps).substringBefore(" ")
            } else {
                "—"
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = "MB/s",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (iops > 0.0) {
                Text(
                    text = formatIops(iops),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                )
            } else if (statusSubtitle.isNotBlank()) {
                Text(
                    text = statusSubtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun ThroughputSparklineChart(
    writeSamples: List<Double>,
    readSamples: List<Double>,
    modifier: Modifier = Modifier,
) {
    if (writeSamples.size < 2 && readSamples.size < 2) return

    val writeColor = MaterialTheme.colorScheme.primary
    val readColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val maxVal = (writeSamples + readSamples).maxOrNull()?.coerceAtLeast(10.0) ?: 100.0

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Throughput Stability",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LegendDot(color = writeColor, label = "Write")
                LegendDot(color = readColor, label = "Read")
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            // Subtle horizontal reference grid lines
            for (row in 0..2) {
                val y = h * (row / 2f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            fun drawSeries(series: List<Double>, strokeColor: Color) {
                if (series.size < 2) return
                val linePath = Path()
                val fillPath = Path()
                val stepX = w / (series.size - 1).coerceAtLeast(1)
                series.forEachIndexed { idx, value ->
                    val x = idx * stepX
                    val normY = (value / maxVal).toFloat().coerceIn(0f, 1f)
                    val y = h - (normY * h * 0.92f)
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, h)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                fillPath.lineTo(w, h)
                fillPath.close()

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(strokeColor.copy(alpha = 0.22f), Color.Transparent),
                        startY = 0f,
                        endY = h,
                    ),
                )
                drawPath(
                    path = linePath,
                    color = strokeColor,
                    style = Stroke(
                        width = 2.4.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }

            drawSeries(writeSamples, writeColor)
            drawSeries(readSamples, readColor)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "0 MB/s",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Peak ${formatSpeedMBps(maxVal)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
