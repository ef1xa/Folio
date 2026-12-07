package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.network.SpeedTestPhase
import com.example.network.SpeedTestResult
import com.example.network.SpeedTestServer
import com.example.network.WifiConnectionSnapshot
import com.example.network.WifiSpeedTestUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private val OOKLA_SCALE_MARKS = listOf(0.0, 5.0, 10.0, 50.0, 100.0, 250.0, 500.0, 1000.0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiSpeedTestPanel(
    state: WifiSpeedTestUiState,
    wifiSnapshot: WifiConnectionSnapshot,
    onStartTest: () -> Unit,
    onCancelTest: () -> Unit,
    onRefreshServers: () -> Unit,
    onSelectServer: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showServerPicker by remember { mutableStateOf(false) }

    val downloadAccent = MaterialTheme.colorScheme.primary
    val uploadAccent = MaterialTheme.colorScheme.tertiary
    val pingAccent = MaterialTheme.colorScheme.secondary

    val activeDownloadMbps = when {
        state.isRunning -> state.live.downloadMbps
        state.live.phase == SpeedTestPhase.COMPLETE -> state.live.downloadMbps
        else -> state.latestResult?.downloadMbps ?: 0.0
    }
    val activeUploadMbps = when {
        state.isRunning -> state.live.uploadMbps
        state.live.phase == SpeedTestPhase.COMPLETE -> state.live.uploadMbps
        else -> state.latestResult?.uploadMbps ?: 0.0
    }
    val activePingMs = when {
        state.isRunning -> state.live.pingMs
        state.live.phase == SpeedTestPhase.COMPLETE -> state.live.pingMs
        else -> state.latestResult?.pingMs ?: (state.selectedServer?.latencyMs ?: 0.0)
    }
    val activeJitterMs = when {
        state.isRunning -> state.live.jitterMs
        state.live.phase == SpeedTestPhase.COMPLETE -> state.live.jitterMs
        else -> state.latestResult?.jitterMs ?: 0.0
    }
    val activeDlLoadedPing = when {
        state.isRunning || state.live.phase == SpeedTestPhase.COMPLETE -> state.live.downloadLoadedPingMs
        else -> state.latestResult?.downloadLoadedPingMs ?: 0.0
    }
    val activeUlLoadedPing = when {
        state.isRunning || state.live.phase == SpeedTestPhase.COMPLETE -> state.live.uploadLoadedPingMs
        else -> state.latestResult?.uploadLoadedPingMs ?: 0.0
    }

    val gaugeMbps = when (state.live.phase) {
        SpeedTestPhase.DOWNLOAD -> state.live.currentMbps
        SpeedTestPhase.UPLOAD -> state.live.currentMbps
        SpeedTestPhase.COMPLETE -> state.latestResult?.downloadMbps ?: state.live.downloadMbps
        SpeedTestPhase.IDLE -> state.latestResult?.downloadMbps ?: 0.0
        else -> 0.0
    }

    val gaugeAccent by animateColorAsState(
        targetValue = when (state.live.phase) {
            SpeedTestPhase.UPLOAD -> uploadAccent
            SpeedTestPhase.PING, SpeedTestPhase.DISCOVERING -> pingAccent
            SpeedTestPhase.ERROR -> MaterialTheme.colorScheme.error
            else -> downloadAccent
        },
        animationSpec = tween(320),
        label = "gaugeAccent",
    )

    val dlSamples = if (state.live.downloadSamples.isNotEmpty()) {
        state.live.downloadSamples
    } else {
        state.latestResult?.downloadSamples.orEmpty()
    }
    val ulSamples = if (state.live.uploadSamples.isNotEmpty()) {
        state.live.uploadSamples
    } else {
        state.latestResult?.uploadSamples.orEmpty()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 640.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Hero Ookla-style Speedometer Gauge Card
        item(key = "speedtest_gauge_hero") {
            SpeedTestHeroGaugeCard(
                phase = state.live.phase,
                phaseProgress = state.live.phaseProgress,
                statusDetail = state.live.statusDetail,
                gaugeMbps = gaugeMbps,
                accentColor = gaugeAccent,
                isRunning = state.isRunning,
                isDiscoveringServers = state.isDiscoveringServers,
                selectedServer = state.selectedServer,
                onStartTest = onStartTest,
                onCancelTest = onCancelTest,
            )
        }

        // 2. Error banner if needed
        if (!state.errorMessage.isNullOrBlank()) {
            item(key = "speedtest_error") {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "Speedtest error",
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // 3. Download / Upload / Ping + Jitter Telemetry Grid
        item(key = "speedtest_metrics") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SpeedMetricTile(
                        title = "Download",
                        valueText = formatMbps(activeDownloadMbps),
                        unit = "Mbps",
                        loadedPingMs = activeDlLoadedPing,
                        icon = Icons.Rounded.ArrowDownward,
                        accent = downloadAccent,
                        highlighted = state.live.phase == SpeedTestPhase.DOWNLOAD,
                        modifier = Modifier.weight(1f),
                    )
                    SpeedMetricTile(
                        title = "Upload",
                        valueText = formatMbps(activeUploadMbps),
                        unit = "Mbps",
                        loadedPingMs = activeUlLoadedPing,
                        icon = Icons.Rounded.ArrowUpward,
                        accent = uploadAccent,
                        highlighted = state.live.phase == SpeedTestPhase.UPLOAD,
                        modifier = Modifier.weight(1f),
                    )
                }

                // Ping & Jitter compact telemetry strip
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        LatencyChipStat(
                            label = "Idle Ping",
                            value = if (activePingMs > 0.0) String.format(Locale.US, "%.0f ms", activePingMs) else "—",
                            accent = pingAccent,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(28.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        )
                        LatencyChipStat(
                            label = "Jitter",
                            value = if (activeJitterMs > 0.0) String.format(Locale.US, "%.1f ms", activeJitterMs) else "—",
                            accent = pingAccent,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(28.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        )
                        LatencyChipStat(
                            label = "Wi-Fi Link",
                            value = if (wifiSnapshot.isWifiConnected && wifiSnapshot.linkSpeedMbps > 0) {
                                "${wifiSnapshot.linkSpeedMbps} Mbps"
                            } else {
                                "—"
                            },
                            accent = downloadAccent,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // 4. Live Throughput Curve Chart
        item(key = "speedtest_waveform") {
            AnimatedVisibility(visible = dlSamples.size >= 2 || ulSamples.size >= 2) {
                ThroughputGraphCard(
                    downloadSamples = dlSamples,
                    uploadSamples = ulSamples,
                    downloadAccent = downloadAccent,
                    uploadAccent = uploadAccent,
                )
            }
        }

        // 5. Server & Connection Info Card
        item(key = "speedtest_server_card") {
            ServerAndConnectionCard(
                state = state,
                wifiSnapshot = wifiSnapshot,
                onRefreshServers = onRefreshServers,
                onOpenServerPicker = { showServerPicker = true },
            )
        }

        // 6. Recent Speed Tests History
        if (state.history.isNotEmpty()) {
            item(key = "speedtest_history_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Recent Results (${state.history.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    TextButton(
                        onClick = onClearHistory,
                        modifier = Modifier.testTag("wifi_speedtest_clear_history_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear speedtest history",
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }

            items(state.history, key = { it.id }) { result ->
                SpeedTestHistoryRow(
                    result = result,
                    downloadAccent = downloadAccent,
                    uploadAccent = uploadAccent,
                )
            }
        }

        item(key = "speedtest_bottom_spacer") {
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showServerPicker) {
        ModalBottomSheet(
            onDismissRequest = { showServerPicker = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            ServerPickerSheetContent(
                servers = state.servers,
                selectedServerId = state.selectedServer?.id,
                isDiscovering = state.isDiscoveringServers,
                onRefresh = onRefreshServers,
                onSelect = { serverId ->
                    onSelectServer(serverId)
                    showServerPicker = false
                },
            )
        }
    }
}

@Composable
private fun SpeedTestHeroGaugeCard(
    phase: SpeedTestPhase,
    phaseProgress: Float,
    statusDetail: String,
    gaugeMbps: Double,
    accentColor: Color,
    isRunning: Boolean,
    isDiscoveringServers: Boolean,
    selectedServer: SpeedTestServer?,
    onStartTest: () -> Unit,
    onCancelTest: () -> Unit,
) {
    val targetFraction = mbpsToGaugeFraction(gaugeMbps)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "speedGaugeSweep",
    )

    val pulseTransition = rememberInfiniteTransition(label = "goPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.16f,
        targetValue = 0.42f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "goPulseAlpha",
    )

    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val needleCore = MaterialTheme.colorScheme.onSurface

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isRunning) accentColor.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Header row: Ookla Speedtest badge + server pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        color = accentColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = "Ookla Speedtest",
                            tint = accentColor,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(18.dp),
                        )
                    }
                    Column {
                        Text(
                            text = "Ookla Speedtest",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = when {
                                isRunning && statusDetail.isNotBlank() -> statusDetail
                                isDiscoveringServers -> "Locating nearest Ookla servers…"
                                selectedServer != null -> "${selectedServer.displayTitle} · ${selectedServer.displayLocation}"
                                else -> "Multi-stream HTTPS throughput test"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Live phase badge
                Surface(
                    color = accentColor.copy(alpha = if (isRunning) 0.18f else 0.10f),
                    shape = CircleShape,
                ) {
                    Text(
                        text = phase.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Radial Speedometer Dial
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(228.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(
                    modifier = Modifier
                        .size(228.dp)
                        .padding(12.dp),
                ) {
                    val strokePx = 15.dp.toPx()
                    val inset = strokePx / 2f + 10.dp.toPx()
                    val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                    val topLeft = Offset(inset, inset)
                    val startAngle = 150f
                    val sweepTotal = 240f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val outerRadius = arcSize.width / 2f

                    // Outer subtle halo when running
                    if (isRunning) {
                        drawArc(
                            color = accentColor.copy(alpha = pulseAlpha * 0.32f),
                            startAngle = startAngle,
                            sweepAngle = sweepTotal * animatedFraction.coerceIn(0.02f, 1f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx + 10.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }

                    // Background track arc
                    drawArc(
                        color = trackColor,
                        startAngle = startAngle,
                        sweepAngle = sweepTotal,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )

                    // Active gradient sweep arc
                    val sweep = sweepTotal * animatedFraction.coerceIn(0f, 1f)
                    if (sweep > 0.5f) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                0.0f to accentColor.copy(alpha = 0.55f),
                                0.5f to accentColor,
                                1.0f to accentColor,
                                center = center,
                            ),
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }

                    // Scale tick marks along inner rim
                    val majorCount = OOKLA_SCALE_MARKS.size - 1
                    val totalTicks = majorCount * 4
                    for (i in 0..totalTicks) {
                        val frac = i.toFloat() / totalTicks.toFloat()
                        val angleRad = ((startAngle + sweepTotal * frac) * PI / 180.0)
                        val isMajor = i % 4 == 0
                        val rOuter = outerRadius - strokePx * 0.85f
                        val rInner = rOuter - (if (isMajor) 9.dp.toPx() else 4.5.dp.toPx())
                        val p1 = Offset(
                            x = center.x + (cos(angleRad) * rInner).toFloat(),
                            y = center.y + (sin(angleRad) * rInner).toFloat(),
                        )
                        val p2 = Offset(
                            x = center.x + (cos(angleRad) * rOuter).toFloat(),
                            y = center.y + (sin(angleRad) * rOuter).toFloat(),
                        )
                        drawLine(
                            color = if (frac <= animatedFraction) accentColor.copy(alpha = 0.85f) else tickColor,
                            start = p1,
                            end = p2,
                            strokeWidth = if (isMajor) 2.2.dp.toPx() else 1.2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }

                    // Indicator dot on active arc tip
                    val tipRad = ((startAngle + sweep) * PI / 180.0)
                    val tipPos = Offset(
                        x = center.x + (cos(tipRad) * outerRadius).toFloat(),
                        y = center.y + (sin(tipRad) * outerRadius).toFloat(),
                    )
                    if (isRunning || gaugeMbps > 0.0) {
                        drawCircle(
                            color = accentColor,
                            radius = 7.dp.toPx(),
                            center = tipPos,
                        )
                        drawCircle(
                            color = needleCore,
                            radius = 3.dp.toPx(),
                            center = tipPos,
                        )
                    }
                }

                // Center digital speed readout
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 14.dp),
                ) {
                    val phaseCaption = when (phase) {
                        SpeedTestPhase.DOWNLOAD -> "DOWNLOAD"
                        SpeedTestPhase.UPLOAD -> "UPLOAD"
                        SpeedTestPhase.PING -> "PING"
                        SpeedTestPhase.DISCOVERING -> "CONNECTING"
                        SpeedTestPhase.COMPLETE -> "DOWNLOAD"
                        SpeedTestPhase.ERROR -> "ERROR"
                        SpeedTestPhase.IDLE -> if (gaugeMbps > 0.0) "LAST DOWNLOAD" else "READY"
                    }
                    Text(
                        text = phaseCaption,
                        style = MaterialTheme.typography.labelSmall,
                        letterSpacing = 1.4.sp,
                        color = accentColor,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (phase == SpeedTestPhase.PING || phase == SpeedTestPhase.DISCOVERING) {
                            "···"
                        } else {
                            formatMbps(gaugeMbps)
                        },
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Mbps",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Bottom-left and bottom-right dial range labels
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .width(164.dp)
                        .padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "0",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "1000+",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Phase progress bar when running
            if (isRunning) {
                LinearProgressIndicator(
                    progress = { phaseProgress.coerceIn(0.02f, 1f) },
                    color = accentColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(5.dp)
                        .clip(CircleShape),
                )
                Spacer(Modifier.height(14.dp))
            } else {
                Spacer(Modifier.height(6.dp))
            }

            // Primary GO / STOP button
            if (isRunning) {
                OutlinedButton(
                    onClick = onCancelTest,
                    shape = CircleShape,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .height(50.dp)
                        .widthIn(min = 160.dp)
                        .testTag("wifi_speedtest_go_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "Stop speedtest",
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Stop Test",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                Button(
                    onClick = onStartTest,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .height(52.dp)
                        .widthIn(min = 180.dp)
                        .testTag("wifi_speedtest_go_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = "Start Ookla Speedtest",
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (phase == SpeedTestPhase.COMPLETE) "GO AGAIN" else "GO",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeedMetricTile(
    title: String,
    valueText: String,
    unit: String,
    loadedPingMs: Double,
    icon: ImageVector,
    accent: Color,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = if (highlighted) accent.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            width = if (highlighted) 1.5.dp else 1.dp,
            color = if (highlighted) accent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        ),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accent,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }

            Text(
                text = if (loadedPingMs > 0.0) {
                    String.format(Locale.US, "Loaded ping %.0f ms", loadedPingMs)
                } else {
                    "Loaded ping —"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LatencyChipStat(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
            fontWeight = FontWeight.Bold,
            color = if (value == "—") MaterialTheme.colorScheme.onSurfaceVariant else accent,
            maxLines = 1,
        )
    }
}

@Composable
private fun ThroughputGraphCard(
    downloadSamples: List<Double>,
    uploadSamples: List<Double>,
    downloadAccent: Color,
    uploadAccent: Color,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val peakMbps = max(
        10.0,
        max(downloadSamples.maxOrNull() ?: 0.0, uploadSamples.maxOrNull() ?: 0.0) * 1.12,
    )

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = "Live throughput chart",
                        tint = downloadAccent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Throughput Stability",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LegendDot("DL", downloadAccent)
                    LegendDot("UL", uploadAccent)
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp),
            ) {
                val w = size.width
                val h = size.height
                val topPad = 6.dp.toPx()
                val bottomPad = 4.dp.toPx()
                val usableH = (h - topPad - bottomPad).coerceAtLeast(1f)

                // Horizontal reference grid lines
                for (step in 0..2) {
                    val y = topPad + usableH * (step / 2f)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                fun drawSeries(samples: List<Double>, color: Color) {
                    if (samples.size < 2) return
                    val linePath = Path()
                    val fillPath = Path()
                    val stepX = w / (samples.size - 1).coerceAtLeast(1)
                    samples.forEachIndexed { idx, value ->
                        val x = idx * stepX
                        val norm = (value / peakMbps).toFloat().coerceIn(0f, 1f)
                        val y = topPad + usableH * (1f - norm)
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
                            colors = listOf(color.copy(alpha = 0.24f), Color.Transparent),
                            startY = topPad,
                            endY = h,
                        ),
                    )
                    drawPath(
                        path = linePath,
                        color = color,
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
                    )
                }

                drawSeries(downloadSamples, downloadAccent)
                drawSeries(uploadSamples, uploadAccent)
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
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

@Composable
private fun ServerAndConnectionCard(
    state: WifiSpeedTestUiState,
    wifiSnapshot: WifiConnectionSnapshot,
    onRefreshServers: () -> Unit,
    onOpenServerPicker: () -> Unit,
) {
    val server = state.selectedServer
    val wifiTitle = if (wifiSnapshot.isWifiConnected) {
        val cleanSsid = wifiSnapshot.ssid.takeIf { it.isNotBlank() && it != "Not Connected" } ?: "Connected Wi-Fi"
        "$cleanSsid · ${wifiSnapshot.band.label}"
    } else {
        "Mobile Data / External Network"
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Client / ISP / Wi-Fi row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = CircleShape,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (wifiSnapshot.isWifiConnected) Icons.Rounded.Wifi else Icons.Rounded.Public,
                            contentDescription = "Connection",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.clientInfo.ispName.ifBlank { "Detecting ISP…" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(wifiTitle)
                            if (state.clientInfo.publicIp != "—") {
                                append(" · ")
                                append(state.clientInfo.publicIp)
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            // Selected Ookla Server row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = CircleShape,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (state.isDiscoveringServers) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Dns,
                                contentDescription = "Selected Speedtest server",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = server?.displayTitle ?: if (state.isDiscoveringServers) "Finding servers…" else "Auto-Select Server",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (server != null) {
                            buildString {
                                append(server.displayLocation.ifBlank { server.host })
                                server.latencyMs?.let {
                                    append(" · ")
                                    append(String.format(Locale.US, "%.0f ms", it))
                                }
                                if (server.distanceKm > 0.5) {
                                    append(" · ")
                                    append(String.format(Locale.US, "%.0f km", server.distanceKm))
                                }
                            }
                        } else {
                            "Ookla Speedtest Network"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = onRefreshServers,
                    enabled = !state.isRunning && !state.isDiscoveringServers,
                    modifier = Modifier.testTag("wifi_speedtest_refresh_servers_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh Speedtest servers",
                    )
                }
            }

            OutlinedButton(
                onClick = onOpenServerPicker,
                enabled = !state.isRunning,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("wifi_speedtest_change_server_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = "Change server",
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (state.servers.isNotEmpty()) {
                        "Change Server (${state.servers.size} available)"
                    } else {
                        "Choose Speedtest Server"
                    },
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun ServerPickerSheetContent(
    servers: List<SpeedTestServer>,
    selectedServerId: String?,
    isDiscovering: Boolean,
    onRefresh: () -> Unit,
    onSelect: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = "Select Speedtest Server",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Sorted by lowest latency from your connection",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onRefresh,
                enabled = !isDiscovering,
            ) {
                if (isDiscovering) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh servers")
                }
            }
        }

        if (servers.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = if (isDiscovering) "Discovering nearby Ookla servers…" else "No servers discovered yet. Tap Refresh to try again.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(servers, key = { it.id }) { srv ->
                    val isSelected = srv.id == selectedServerId
                    Surface(
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelect(srv.id) }
                            .testTag("wifi_speedtest_server_item_${srv.id}"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.Router,
                                contentDescription = srv.displayTitle,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = srv.displayTitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = buildString {
                                        append(srv.displayLocation.ifBlank { srv.host })
                                        if (srv.distanceKm > 0.5) {
                                            append(" · ")
                                            append(String.format(Locale.US, "%.0f km", srv.distanceKm))
                                        }
                                        if (!srv.isOoklaNode) {
                                            append(" · Edge Fallback")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text(
                                    text = srv.latencyMs?.let { String.format(Locale.US, "%.0f ms", it) } ?: "—",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedTestHistoryRow(
    result: SpeedTestResult,
    downloadAccent: Color,
    uploadAccent: Color,
) {
    val timeText = remember(result.timestampMs) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(result.timestampMs))
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = result.server.displayTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = "Download",
                        tint = downloadAccent,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "${formatMbps(result.downloadMbps)} Mbps",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        fontWeight = FontWeight.Bold,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = "Upload",
                        tint = uploadAccent,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "${formatMbps(result.uploadMbps)} Mbps",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        fontWeight = FontWeight.Bold,
                    )
                }

                Text(
                    text = String.format(Locale.US, "Ping %.0f ms", result.pingMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun mbpsToGaugeFraction(mbps: Double): Float {
    if (mbps <= 0.0) return 0f
    val maxMark = OOKLA_SCALE_MARKS.last()
    if (mbps >= maxMark) return 1f
    val segments = OOKLA_SCALE_MARKS.size - 1
    for (i in 0 until segments) {
        val low = OOKLA_SCALE_MARKS[i]
        val high = OOKLA_SCALE_MARKS[i + 1]
        if (mbps <= high) {
            val segFraction = ((mbps - low) / (high - low)).coerceIn(0.0, 1.0)
            return ((i + segFraction) / segments.toDouble()).toFloat()
        }
    }
    return 1f
}

private fun formatMbps(value: Double): String {
    if (value <= 0.0) return "0.0"
    return when {
        value >= 100.0 -> String.format(Locale.US, "%.0f", value)
        value >= 10.0 -> String.format(Locale.US, "%.1f", value)
        else -> String.format(Locale.US, "%.2f", value)
    }
}
