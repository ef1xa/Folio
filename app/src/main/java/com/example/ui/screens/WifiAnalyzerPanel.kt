package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.network.PingProbeResult
import com.example.network.WifiAccessPointInfo
import com.example.network.WifiApSortMode
import com.example.network.WifiBand
import com.example.network.WifiChannelScore
import com.example.network.WifiConnectionSnapshot
import java.util.Locale
import kotlin.math.abs

private val SpectrumPalette = listOf(
    Color(0xFF2563EB),
    Color(0xFF16A34A),
    Color(0xFFD97706),
    Color(0xFF9333EA),
    Color(0xFFDC2626),
    Color(0xFF0891B2),
    Color(0xFFDB2777),
    Color(0xFF65A30D),
)

@Composable
fun WifiAnalyzerPanel(
    hasLocationPermission: Boolean,
    snapshot: WifiConnectionSnapshot,
    rssiHistory: List<Int>,
    accessPoints: List<WifiAccessPointInfo>,
    selectedBand: WifiBand,
    apSortMode: WifiApSortMode,
    channelScores: List<WifiChannelScore>,
    isScanningWifi: Boolean,
    isLiveMonitoring: Boolean,
    pingResult: PingProbeResult?,
    isPinging: Boolean,
    onPermissionResult: () -> Unit,
    onRefreshScan: () -> Unit,
    onToggleLiveMonitoring: (Boolean) -> Unit,
    onSelectBand: (WifiBand) -> Unit,
    onSelectSortMode: (WifiApSortMode) -> Unit,
    onRunPing: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pingHostInput by remember { mutableStateOf("1.1.1.1") }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { onPermissionResult() },
    )

    val bandAps = remember(accessPoints, selectedBand) {
        accessPoints.filter { it.band == selectedBand }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 760.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Runtime Location Permission Banner (required by Android for SSID & Wi-Fi Spectrum Scans)
        if (!hasLocationPermission) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(
                                Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Text(
                                text = "Location Access Required for Spectrum Scan",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                        Text(
                            text = "Android requires Fine Location permission to read your Wi-Fi SSID and scan nearby access points & channel congestion.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Button(
                            onClick = {
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                    )
                                )
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("wifi_analyzer_grant_location_button"),
                        ) {
                            Text("Grant Location Permission")
                        }
                    }
                }
            }
        }

        // 2. Live Connection Telemetry Dashboard
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (snapshot.isWifiConnected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Wifi,
                                contentDescription = "Wi-Fi Connection",
                                tint = if (snapshot.isWifiConnected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = snapshot.ssid,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (snapshot.isWifiConnected) {
                                    "${snapshot.wifiStandard} · Ch ${snapshot.channel} (${snapshot.frequencyMhz} MHz)"
                                } else {
                                    "Connect to a Wi-Fi network for live link metrics"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = { onToggleLiveMonitoring(!isLiveMonitoring) },
                            modifier = Modifier.testTag("wifi_analyzer_live_toggle"),
                        ) {
                            Icon(
                                imageVector = if (isLiveMonitoring) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isLiveMonitoring) "Pause live monitor" else "Resume live monitor",
                            )
                        }
                        IconButton(
                            onClick = onRefreshScan,
                            enabled = !isScanningWifi,
                            modifier = Modifier.testTag("wifi_analyzer_scan_button"),
                        ) {
                            if (isScanningWifi) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Radar, contentDescription = "Scan Wi-Fi now")
                            }
                        }
                    }

                    if (snapshot.isWifiConnected) {
                        val signalColor = signalQualityColor(snapshot.rssiDbm)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TelemetryBadgeBox(
                                label = "Signal",
                                value = "${snapshot.rssiDbm} dBm",
                                sub = "${snapshot.qualityPercent}% quality",
                                accent = signalColor,
                                modifier = Modifier.weight(1f),
                            )
                            TelemetryBadgeBox(
                                label = "Link Speed",
                                value = "${snapshot.linkSpeedMbps} Mbps",
                                sub = "TX ${snapshot.txLinkSpeedMbps} / RX ${snapshot.rxLinkSpeedMbps}",
                                accent = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        LinearProgressIndicator(
                            progress = { (snapshot.qualityPercent / 100f).coerceIn(0f, 1f) },
                            color = signalColor,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        )
                    }

                    HorizontalDivider()

                    // Detailed IP & Routing specs
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        NetworkSpecRow("IPv4 Address", if (snapshot.subnetPrefix > 0 && snapshot.ipv4Address != "—") "${snapshot.ipv4Address}/${snapshot.subnetPrefix}" else snapshot.ipv4Address)
                        NetworkSpecRow("Gateway", snapshot.gatewayIp)
                        NetworkSpecRow("DNS Servers", snapshot.dnsServers.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "—")
                        NetworkSpecRow("BSSID (AP MAC)", snapshot.bssid)
                        NetworkSpecRow("Security", snapshot.securitySummary)
                        if (snapshot.ipv6Address != "—") {
                            NetworkSpecRow("IPv6", snapshot.ipv6Address)
                        }
                    }
                }
            }
        }

        // 3. Real-Time Signal Strength History Graph
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Real-Time Signal History (dBm)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        if (snapshot.isWifiConnected) {
                            Text(
                                text = "${snapshot.rssiDbm} dBm",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                color = signalQualityColor(snapshot.rssiDbm),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    RssiHistoryChart(
                        history = rssiHistory,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                    )
                }
            }
        }

        // 4. Band Spectrum & Channel Congestion Analyzer
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.CellTower,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Channel Congestion Spectrum",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${bandAps.size} APs",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WifiBand.entries.forEach { band ->
                            FilterChip(
                                selected = selectedBand == band,
                                onClick = { onSelectBand(band) },
                                label = { Text(band.label) },
                                modifier = Modifier.testTag("wifi_band_${band.name.lowercase()}"),
                            )
                        }
                    }

                    ChannelSpectrumChart(
                        band = selectedBand,
                        accessPoints = bandAps,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(175.dp),
                    )

                    // Recommended channels strip
                    if (channelScores.isNotEmpty()) {
                        val best = channelScores.firstOrNull { it.isRecommended }
                        if (best != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Star,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "Best ${selectedBand.label} Channel: Ch ${best.channel} (${String.format(Locale.US, "%.1f", best.ratingStars)}★ · ${best.apCount} APs)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(channelScores, key = { "${it.band.name}_${it.channel}" }) { score ->
                                ChannelScoreChip(score = score)
                            }
                        }
                    }
                }
            }
        }

        // 5. Quick Ping & Latency Diagnostics
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            Icons.Rounded.NetworkPing,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Ping & Latency Probe",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val quickTargets = buildList {
                            if (snapshot.gatewayIp != "—") add("Gateway (${snapshot.gatewayIp})" to snapshot.gatewayIp)
                            add("Cloudflare (1.1.1.1)" to "1.1.1.1")
                            add("Google DNS (8.8.8.8)" to "8.8.8.8")
                        }
                        items(quickTargets) { (label, target) ->
                            AssistChip(
                                onClick = {
                                    pingHostInput = target
                                    onRunPing(target)
                                },
                                label = { Text(label) },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = pingHostInput,
                            onValueChange = { pingHostInput = it },
                            label = { Text("Host or IP") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("wifi_ping_host_input"),
                        )
                        FilledTonalButton(
                            onClick = { onRunPing(pingHostInput) },
                            enabled = !isPinging && pingHostInput.isNotBlank(),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("wifi_ping_run_button"),
                        ) {
                            if (isPinging) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Ping")
                            }
                        }
                    }

                    pingResult?.let { res ->
                        Surface(
                            color = if (res.reachable) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "${res.host} (${res.resolvedIp}) — ${if (res.reachable) "Reachable" else "Unreachable"}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = if (res.reachable) {
                                        "Avg ${res.avgLatencyMs} ms · Min ${res.minLatencyMs} ms · Max ${res.maxLatencyMs} ms · ${res.packetsReceived}/${res.packetsSent} ok (${res.method})"
                                    } else {
                                        "0/${res.packetsSent} responses (${res.method})"
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. Nearby Access Points Header + Sort Chips
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Nearby Networks (${accessPoints.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WifiApSortMode.entries.forEach { mode ->
                        FilterChip(
                            selected = apSortMode == mode,
                            onClick = { onSelectSortMode(mode) },
                            label = { Text(mode.label) },
                        )
                    }
                }
            }
        }

        if (accessPoints.isEmpty()) {
            item {
                OutlinedCard(
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Router,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(30.dp),
                        )
                        Text(
                            text = if (hasLocationPermission) "No nearby access points found yet" else "Grant Location permission to list nearby APs",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(accessPoints, key = { "${it.bssid}_${it.frequencyMhz}" }) { ap ->
                AccessPointCard(ap = ap)
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun TelemetryBadgeBox(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun NetworkSpecRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RssiHistoryChart(
    history: List<Int>,
    modifier: Modifier = Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val minDbm = -100f
                val maxDbm = -30f

                // Horizontal reference grid lines (-40, -60, -80 dBm)
                listOf(-40f, -60f, -80f).forEach { dbm ->
                    val y = h * (1f - ((dbm - minDbm) / (maxDbm - minDbm)))
                    drawLine(
                        color = gridColor.copy(alpha = 0.55f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.5f,
                    )
                }

                if (history.size >= 2) {
                    val stepX = w / (history.size - 1).coerceAtLeast(1)
                    val strokePath = Path()
                    val fillPath = Path()

                    history.forEachIndexed { idx, rssi ->
                        val clamped = rssi.toFloat().coerceIn(minDbm, maxDbm)
                        val x = idx * stepX
                        val y = h * (1f - ((clamped - minDbm) / (maxDbm - minDbm)))
                        if (idx == 0) {
                            strokePath.moveTo(x, y)
                            fillPath.moveTo(x, h)
                            fillPath.lineTo(x, y)
                        } else {
                            strokePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    fillPath.lineTo(w, h)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(lineColor.copy(alpha = 0.30f), Color.Transparent),
                        ),
                    )
                    drawPath(
                        path = strokePath,
                        color = lineColor,
                        style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                } else if (history.size == 1) {
                    val clamped = history.first().toFloat().coerceIn(minDbm, maxDbm)
                    val y = h * (1f - ((clamped - minDbm) / (maxDbm - minDbm)))
                    drawCircle(color = lineColor, radius = 6f, center = Offset(w / 2f, y))
                }
            }
            if (history.isEmpty()) {
                Text(
                    text = "Waiting for live Wi-Fi samples...",
                    style = MaterialTheme.typography.bodySmall,
                    color = labelColor,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("-100 dBm (Weak)", style = MaterialTheme.typography.labelSmall, color = labelColor)
            Text("-60 dBm (Good)", style = MaterialTheme.typography.labelSmall, color = labelColor)
            Text("-30 dBm (Peak)", style = MaterialTheme.typography.labelSmall, color = labelColor)
        }
    }
}

@Composable
private fun ChannelSpectrumChart(
    band: WifiBand,
    accessPoints: List<WifiAccessPointInfo>,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val (minCh, maxCh, tickLabels) = remember(band) {
        when (band) {
            WifiBand.BAND_2_4 -> Triple(0f, 14f, listOf("1", "3", "6", "9", "11", "13"))
            WifiBand.BAND_5 -> Triple(32f, 170f, listOf("36", "48", "64", "100", "132", "149", "165"))
            WifiBand.BAND_6 -> Triple(0f, 70f, listOf("1", "17", "33", "49", "65"))
        }
    }

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val minDbm = -100f
                val maxDbm = -25f

                // Grid lines
                listOf(-40f, -60f, -80f).forEach { dbm ->
                    val y = h * (1f - ((dbm - minDbm) / (maxDbm - minDbm)))
                    drawLine(
                        color = gridColor.copy(alpha = 0.45f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.2f,
                    )
                }

                // Baseline
                drawLine(
                    color = gridColor,
                    start = Offset(0f, h - 1f),
                    end = Offset(w, h - 1f),
                    strokeWidth = 2f,
                )

                accessPoints.forEachIndexed { idx, ap ->
                    val ch = ap.channel.toFloat()
                    if (ch < minCh || ch > maxCh) return@forEachIndexed
                    val color = SpectrumPalette[abs(ap.bssid.hashCode() + idx) % SpectrumPalette.size]
                    val halfSpan = when (band) {
                        WifiBand.BAND_2_4 -> if (ap.channelWidthMhz >= 40) 4.0f else 2.2f
                        WifiBand.BAND_5 -> (ap.channelWidthMhz / 10f).coerceIn(2f, 16f)
                        WifiBand.BAND_6 -> (ap.channelWidthMhz / 10f).coerceIn(2f, 16f)
                    }

                    val centerX = ((ch - minCh) / (maxCh - minCh)) * w
                    val leftX = (((ch - halfSpan) - minCh) / (maxCh - minCh)) * w
                    val rightX = (((ch + halfSpan) - minCh) / (maxCh - minCh)) * w
                    val clampedDbm = ap.rssiDbm.toFloat().coerceIn(minDbm, maxDbm)
                    val peakY = h * (1f - ((clampedDbm - minDbm) / (maxDbm - minDbm)))

                    val lobe = Path().apply {
                        moveTo(leftX, h)
                        quadraticTo(centerX, peakY - (h - peakY) * 0.25f, rightX, h)
                    }
                    val fillLobe = Path().apply {
                        addPath(lobe)
                        close()
                    }

                    drawPath(
                        path = fillLobe,
                        color = color.copy(alpha = if (ap.isConnected) 0.30f else 0.14f),
                    )
                    drawPath(
                        path = lobe,
                        color = color,
                        style = Stroke(
                            width = if (ap.isConnected) 4.5f else 2.5f,
                            cap = StrokeCap.Round,
                        ),
                    )
                }
            }

            if (accessPoints.isEmpty()) {
                Text(
                    text = "No ${band.label} access points detected",
                    style = MaterialTheme.typography.bodySmall,
                    color = labelColor,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            tickLabels.forEach { ch ->
                Text(
                    text = "Ch $ch",
                    style = MaterialTheme.typography.labelSmall,
                    color = labelColor,
                )
            }
        }
    }
}

@Composable
private fun ChannelScoreChip(score: WifiChannelScore) {
    Surface(
        color = if (score.isRecommended) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Ch ${score.channel}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (score.isRecommended) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Text(
                text = "${String.format(Locale.US, "%.1f", score.ratingStars)}★ · ${score.apCount}",
                style = MaterialTheme.typography.labelSmall,
                color = if (score.isRecommended) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun AccessPointCard(ap: WifiAccessPointInfo) {
    val sigColor = signalQualityColor(ap.rssiDbm)
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (ap.isConnected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(sigColor),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = ap.ssid,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (ap.isConnected) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = "Connected",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = "${ap.rssiDbm} dBm",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.Bold,
                    color = sigColor,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Ch ${ap.channel} (${ap.channelWidthMhz} MHz) · ${ap.band.label} · ~${String.format(Locale.US, "%.1f", ap.estimatedDistanceMeters)} m",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        Icons.Rounded.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = ap.security,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = ap.bssid,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = ap.wifiStandard,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun signalQualityColor(rssiDbm: Int): Color = when {
    rssiDbm >= -55 -> Color(0xFF16A34A)
    rssiDbm >= -70 -> Color(0xFF0EA5E9)
    rssiDbm >= -82 -> Color(0xFFD97706)
    else -> Color(0xFFDC2626)
}
