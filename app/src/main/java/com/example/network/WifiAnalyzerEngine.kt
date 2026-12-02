package com.example.network

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow

class WifiAnalyzerEngine(private val context: Context) {

    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val connectivityManager: ConnectivityManager? =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun readConnectionSnapshot(): WifiConnectionSnapshot {
        val cm = connectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = if (activeNetwork != null) cm.getNetworkCapabilities(activeNetwork) else null
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val linkProps = if (activeNetwork != null) cm.getLinkProperties(activeNetwork) else null

        val wifiInfo: WifiInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            (caps?.transportInfo as? WifiInfo) ?: @Suppress("DEPRECATION") wifiManager?.connectionInfo
        } else {
            @Suppress("DEPRECATION")
            wifiManager?.connectionInfo
        }

        val rawSsid = wifiInfo?.ssid?.trim('"').orEmpty()
        val ssid = when {
            !isWifi -> "Not Connected to Wi-Fi"
            rawSsid.isBlank() || rawSsid == "<unknown ssid>" -> {
                if (hasLocationPermission()) "Connected Wi-Fi" else "Grant Location to view SSID"
            }
            else -> rawSsid
        }
        val bssid = wifiInfo?.bssid?.takeIf { it != "02:00:00:00:00:00" } ?: "—"
        val rssi = if (isWifi && wifiInfo != null && wifiInfo.rssi in -120..-1) wifiInfo.rssi else -100
        val freq = if (isWifi && wifiInfo != null) wifiInfo.frequency else 0
        val band = frequencyToBand(freq)
        val channel = frequencyToChannel(freq)
        val linkSpeed = if (isWifi && wifiInfo != null) wifiInfo.linkSpeed.coerceAtLeast(0) else 0
        val txSpeed = if (isWifi && wifiInfo != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            wifiInfo.txLinkSpeedMbps.coerceAtLeast(0)
        } else {
            linkSpeed
        }
        val rxSpeed = if (isWifi && wifiInfo != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            wifiInfo.rxLinkSpeedMbps.coerceAtLeast(0)
        } else {
            linkSpeed
        }
        val standard = if (isWifi && wifiInfo != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            decodeWifiStandard(wifiInfo.wifiStandard)
        } else if (isWifi) {
            if (freq >= 5000) "Wi-Fi 5 (802.11ac)" else "Wi-Fi 4 (802.11n)"
        } else {
            "—"
        }

        val ipv4Link = linkProps?.linkAddresses?.firstOrNull { it.address is Inet4Address }
        val ipv4 = ipv4Link?.address?.hostAddress ?: LocalWifiHttpServer.detectLocalWifiIpv4() ?: "—"
        val prefixLen = ipv4Link?.prefixLength ?: 0
        val ipv6 = linkProps?.linkAddresses
            ?.firstOrNull { it.address is Inet6Address && !it.address.isLinkLocalAddress }
            ?.address?.hostAddress
            ?: linkProps?.linkAddresses?.firstOrNull { it.address is Inet6Address }?.address?.hostAddress
            ?: "—"

        val gateway = linkProps?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress
            ?: linkProps?.routes?.firstOrNull { it.gateway is Inet4Address }?.gateway?.hostAddress
            ?: "—"

        val dns = linkProps?.dnsServers
            ?.mapNotNull { it.hostAddress }
            ?.distinct()
            ?: emptyList()

        val security = if (isWifi && wifiInfo != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            when (wifiInfo.currentSecurityType) {
                WifiInfo.SECURITY_TYPE_OPEN -> "Open"
                WifiInfo.SECURITY_TYPE_WEP -> "WEP"
                WifiInfo.SECURITY_TYPE_PSK -> "WPA2-PSK"
                WifiInfo.SECURITY_TYPE_EAP -> "WPA2-Enterprise"
                WifiInfo.SECURITY_TYPE_SAE -> "WPA3-SAE"
                WifiInfo.SECURITY_TYPE_OWE -> "Enhanced Open (OWE)"
                WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE,
                WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT,
                -> "WPA3-Enterprise"
                else -> "Secured"
            }
        } else if (isWifi) {
            "Secured"
        } else {
            "—"
        }

        return WifiConnectionSnapshot(
            isWifiConnected = isWifi,
            ssid = ssid,
            bssid = bssid,
            rssiDbm = rssi,
            qualityPercent = if (isWifi) rssiToPercent(rssi) else 0,
            linkSpeedMbps = linkSpeed,
            txLinkSpeedMbps = txSpeed,
            rxLinkSpeedMbps = rxSpeed,
            frequencyMhz = freq,
            channel = channel,
            band = band,
            wifiStandard = standard,
            ipv4Address = ipv4,
            ipv6Address = ipv6,
            gatewayIp = gateway,
            dnsServers = dns,
            subnetPrefix = prefixLen,
            securitySummary = security,
        )
    }

    @Suppress("DEPRECATION")
    fun triggerScan(): Boolean {
        if (!hasLocationPermission()) return false
        return runCatching { wifiManager?.startScan() == true }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun readScanResults(connectedBssid: String): List<WifiAccessPointInfo> {
        if (!hasLocationPermission()) return emptyList()
        val raw = runCatching { wifiManager?.scanResults.orEmpty() }.getOrDefault(emptyList())
        return raw.mapNotNull { sr ->
            val bssid = sr.BSSID ?: return@mapNotNull null
            val ssid = extractSsid(sr)
            val freq = sr.frequency
            val band = frequencyToBand(freq)
            val widthMhz = decodeChannelWidthMhz(sr.channelWidth)
            val centerFreq = if (sr.centerFreq0 > 0) sr.centerFreq0 else freq
            val channel = frequencyToChannel(freq)
            val rssi = sr.level.coerceIn(-110, -10)
            val standard = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                decodeWifiStandard(sr.wifiStandard)
            } else {
                if (freq >= 5000) "802.11ac" else "802.11n"
            }
            WifiAccessPointInfo(
                ssid = ssid.ifBlank { "<Hidden Network>" },
                bssid = bssid,
                rssiDbm = rssi,
                qualityPercent = rssiToPercent(rssi),
                frequencyMhz = freq,
                centerFreqMhz = centerFreq,
                channel = channel,
                channelWidthMhz = widthMhz,
                band = band,
                security = decodeCapabilities(sr.capabilities.orEmpty()),
                wifiStandard = standard,
                estimatedDistanceMeters = estimateDistanceMeters(rssi, freq),
                isConnected = connectedBssid != "—" && bssid.equals(connectedBssid, ignoreCase = true),
            )
        }.sortedByDescending { it.rssiDbm }
    }

    fun computeChannelScores(
        accessPoints: List<WifiAccessPointInfo>,
        band: WifiBand,
    ): List<WifiChannelScore> {
        val candidateChannels = when (band) {
            WifiBand.BAND_2_4 -> (1..11).toList()
            WifiBand.BAND_5 -> listOf(36, 40, 44, 48, 52, 56, 60, 64, 100, 104, 108, 112, 116, 120, 124, 128, 132, 136, 140, 144, 149, 153, 157, 161, 165)
            WifiBand.BAND_6 -> listOf(1, 5, 9, 13, 17, 21, 25, 29, 33, 37, 41, 45, 49, 53, 57, 61, 65)
        }
        val bandAps = accessPoints.filter { it.band == band }

        val rawScores = candidateChannels.map { ch ->
            var interference = 0f
            var directCount = 0
            bandAps.forEach { ap ->
                val dist = abs(ap.channel - ch)
                val weight = ((ap.rssiDbm + 100).coerceIn(5, 80) / 80f)
                if (band == WifiBand.BAND_2_4) {
                    if (dist == 0) {
                        directCount++
                        interference += weight * 1.4f
                    } else if (dist <= 4) {
                        // Overlapping 2.4 GHz adjacent channels
                        val overlapFactor = (5 - dist) / 5f
                        interference += weight * overlapFactor
                    }
                } else {
                    val halfSpanChannels = (ap.channelWidthMhz / 10).coerceAtLeast(2)
                    if (dist == 0) {
                        directCount++
                        interference += weight * 1.4f
                    } else if (dist <= halfSpanChannels) {
                        interference += weight * 0.7f
                    }
                }
            }
            val stars = (5.0f - (interference * 1.25f)).coerceIn(1.0f, 5.0f)
            WifiChannelScore(
                channel = ch,
                band = band,
                apCount = directCount,
                overlapScore = interference,
                ratingStars = stars,
            )
        }

        // For 2.4 GHz, prefer non-overlapping channels 1, 6, 11 when recommending
        val bestPool = if (band == WifiBand.BAND_2_4) {
            rawScores.filter { it.channel in setOf(1, 6, 11) }
        } else {
            rawScores
        }
        val bestChannel = bestPool.maxByOrNull { it.ratingStars }?.channel
        return rawScores.map { it.copy(isRecommended = it.channel == bestChannel) }
    }

    suspend fun runPingProbe(targetHost: String, count: Int = 4): PingProbeResult = withContext(Dispatchers.IO) {
        val cleaned = targetHost.trim().ifBlank { "1.1.1.1" }
        val resolvedAddr = runCatching { InetAddress.getByName(cleaned) }.getOrNull()
        val resolvedIp = resolvedAddr?.hostAddress ?: "Unresolved"
        if (resolvedAddr == null) {
            return@withContext PingProbeResult(
                host = cleaned,
                resolvedIp = resolvedIp,
                reachable = false,
                avgLatencyMs = 0L,
                minLatencyMs = 0L,
                maxLatencyMs = 0L,
                packetsSent = count,
                packetsReceived = 0,
                method = "DNS failed",
            )
        }

        val latencies = mutableListOf<Long>()
        var methodUsed = "ICMP / Reachable"
        repeat(count) {
            val start = System.nanoTime()
            var ok = runCatching { resolvedAddr.isReachable(1200) }.getOrDefault(false)
            if (!ok) {
                // Fallback to TCP handshake on port 443 / 80 / 53 (since Android restricts raw ICMP on some networks)
                for (port in intArrayOf(443, 80, 53)) {
                    val tcpOk = runCatching {
                        Socket().use { s ->
                            s.connect(InetSocketAddress(resolvedAddr, port), 1000)
                            true
                        }
                    }.getOrDefault(false)
                    if (tcpOk) {
                        ok = true
                        methodUsed = "TCP ($port)"
                        break
                    }
                }
            }
            if (ok) {
                val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                latencies.add(elapsedMs)
            }
        }

        PingProbeResult(
            host = cleaned,
            resolvedIp = resolvedIp,
            reachable = latencies.isNotEmpty(),
            avgLatencyMs = if (latencies.isNotEmpty()) latencies.average().toLong() else 0L,
            minLatencyMs = latencies.minOrNull() ?: 0L,
            maxLatencyMs = latencies.maxOrNull() ?: 0L,
            packetsSent = count,
            packetsReceived = latencies.size,
            method = methodUsed,
        )
    }

    private fun extractSsid(sr: ScanResult): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            sr.wifiSsid?.toString()?.trim('"').orEmpty()
        } else {
            @Suppress("DEPRECATION")
            sr.SSID.orEmpty()
        }
    }

    private fun decodeChannelWidthMhz(widthCode: Int): Int = when (widthCode) {
        ScanResult.CHANNEL_WIDTH_20MHZ -> 20
        ScanResult.CHANNEL_WIDTH_40MHZ -> 40
        ScanResult.CHANNEL_WIDTH_80MHZ -> 80
        ScanResult.CHANNEL_WIDTH_160MHZ, ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
        else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && widthCode == ScanResult.CHANNEL_WIDTH_320MHZ) 320 else 20
    }

    private fun decodeWifiStandard(std: Int): String = when (std) {
        ScanResult.WIFI_STANDARD_LEGACY -> "802.11a/b/g"
        ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4 (802.11n)"
        ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5 (802.11ac)"
        ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6 (802.11ax)"
        else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && std == ScanResult.WIFI_STANDARD_11BE) {
            "Wi-Fi 7 (802.11be)"
        } else {
            "Wi-Fi"
        }
    }

    private fun decodeCapabilities(caps: String): String {
        val upper = caps.uppercase()
        return when {
            "SAE" in upper || "WPA3" in upper -> "WPA3"
            "WPA2" in upper || "RSN" in upper -> "WPA2"
            "WPA" in upper -> "WPA"
            "WEP" in upper -> "WEP"
            "OWE" in upper -> "OWE"
            else -> "Open"
        }
    }

    companion object {
        fun frequencyToBand(freqMhz: Int): WifiBand = when {
            freqMhz in 2400..2500 -> WifiBand.BAND_2_4
            freqMhz in 4900..5900 -> WifiBand.BAND_5
            freqMhz >= 5925 -> WifiBand.BAND_6
            else -> WifiBand.BAND_2_4
        }

        fun frequencyToChannel(freqMhz: Int): Int = when {
            freqMhz == 2484 -> 14
            freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
            freqMhz in 5170..5895 -> (freqMhz - 5000) / 5
            freqMhz in 5955..7115 -> (freqMhz - 5950) / 5
            else -> 0
        }

        fun rssiToPercent(rssiDbm: Int): Int {
            return when {
                rssiDbm <= -100 -> 0
                rssiDbm >= -50 -> 100
                else -> (2 * (rssiDbm + 100)).coerceIn(0, 100)
            }
        }

        fun estimateDistanceMeters(rssiDbm: Int, freqMhz: Int): Double {
            if (freqMhz <= 0) return 0.0
            val exp = (27.55 - (20.0 * log10(freqMhz.toDouble())) + abs(rssiDbm.toDouble())) / 20.0
            return 10.0.pow(exp).coerceIn(0.3, 150.0)
        }
    }
}
