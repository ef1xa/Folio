package com.example.network

import com.example.model.FileType
import java.util.UUID

enum class NetworkToolTab(val label: String) {
    WIFI_TRANSFER("Wi-Fi"),
    FTP("FTP"),
    SMB("SMB"),
    GOOGLE_DRIVE("Drive"),
    WIFI_ANALYZER("Analyzer"),
    SPEED_TEST("Speed"),
}

enum class FtpProtocolMode(val label: String, val defaultPort: Int) {
    FTP("FTP (Standard)", 21),
    FTPS_EXPLICIT("FTPS (Explicit TLS)", 21),
    FTPS_IMPLICIT("FTPS (Implicit TLS)", 990),
}

data class FtpServerProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val host: String,
    val port: Int = 21,
    val protocol: FtpProtocolMode = FtpProtocolMode.FTP,
    val anonymous: Boolean = false,
    val username: String = "",
    val password: String = "",
    val passiveMode: Boolean = true,
    val initialPath: String = "/",
)

data class SmbServerProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val host: String,
    val port: Int = 445,
    val shareName: String,
    val domain: String = "",
    val guest: Boolean = false,
    val username: String = "",
    val password: String = "",
    val initialPath: String = "",
)

data class RemoteFileEntry(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val type: FileType,
    val permissions: String = "",
)

data class WifiTransferConfig(
    val port: Int = 8080,
    val rootPath: String = "",
    val readOnly: Boolean = false,
    val pinCode: String = "",
)

data class WifiTransferEvent(
    val id: Long = System.nanoTime(),
    val timestampMs: Long = System.currentTimeMillis(),
    val clientIp: String,
    val action: String,
    val detail: String,
)

data class WifiTransferState(
    val isRunning: Boolean = false,
    val serverUrl: String = "",
    val localIp: String = "",
    val port: Int = 8080,
    val sharedRootPath: String = "",
    val readOnly: Boolean = false,
    val pinCode: String = "",
    val activeRequests: Int = 0,
    val totalDownloads: Int = 0,
    val totalUploads: Int = 0,
    val recentEvents: List<WifiTransferEvent> = emptyList(),
    val error: String? = null,
)

data class DiscoveredLanHost(
    val ipAddress: String,
    val hostName: String,
    val smbOpen: Boolean,
    val ftpOpen: Boolean,
    val latencyMs: Long,
)

enum class WifiBand(val label: String) {
    BAND_2_4("2.4 GHz"),
    BAND_5("5 GHz"),
    BAND_6("6 GHz"),
}

enum class WifiApSortMode(val label: String) {
    SIGNAL("Signal"),
    CHANNEL("Channel"),
    NAME("SSID"),
}

data class WifiConnectionSnapshot(
    val isWifiConnected: Boolean = false,
    val ssid: String = "Not Connected",
    val bssid: String = "—",
    val rssiDbm: Int = -100,
    val qualityPercent: Int = 0,
    val linkSpeedMbps: Int = 0,
    val txLinkSpeedMbps: Int = 0,
    val rxLinkSpeedMbps: Int = 0,
    val frequencyMhz: Int = 0,
    val channel: Int = 0,
    val band: WifiBand = WifiBand.BAND_2_4,
    val wifiStandard: String = "Unknown",
    val ipv4Address: String = "—",
    val ipv6Address: String = "—",
    val gatewayIp: String = "—",
    val dnsServers: List<String> = emptyList(),
    val subnetPrefix: Int = 0,
    val securitySummary: String = "—",
)

data class WifiAccessPointInfo(
    val ssid: String,
    val bssid: String,
    val rssiDbm: Int,
    val qualityPercent: Int,
    val frequencyMhz: Int,
    val centerFreqMhz: Int,
    val channel: Int,
    val channelWidthMhz: Int,
    val band: WifiBand,
    val security: String,
    val wifiStandard: String,
    val estimatedDistanceMeters: Double,
    val isConnected: Boolean = false,
)

data class WifiChannelScore(
    val channel: Int,
    val band: WifiBand,
    val apCount: Int,
    val overlapScore: Float,
    val ratingStars: Float, // 1.0 .. 5.0
    val isRecommended: Boolean = false,
)

data class PingProbeResult(
    val host: String,
    val resolvedIp: String,
    val reachable: Boolean,
    val avgLatencyMs: Long,
    val minLatencyMs: Long,
    val maxLatencyMs: Long,
    val packetsSent: Int,
    val packetsReceived: Int,
    val method: String,
)

enum class SpeedTestPhase(val label: String) {
    IDLE("Ready"),
    DISCOVERING("Finding Optimal Server"),
    PING("Testing Ping & Jitter"),
    DOWNLOAD("Testing Download"),
    UPLOAD("Testing Upload"),
    COMPLETE("Complete"),
    ERROR("Failed"),
}

data class SpeedTestServer(
    val id: String,
    val sponsor: String,
    val city: String,
    val country: String,
    val host: String,
    val baseUrl: String,
    val distanceKm: Double = 0.0,
    val latencyMs: Double? = null,
    val isOoklaNode: Boolean = true,
) {
    val displayTitle: String
        get() = sponsor.ifBlank { city }

    val displayLocation: String
        get() = listOf(city, country).filter { it.isNotBlank() }.joinToString(", ")
}

data class SpeedTestClientInfo(
    val publicIp: String = "—",
    val ispName: String = "Detecting ISP…",
    val location: String = "",
)

data class SpeedTestLiveProgress(
    val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
    val phaseProgress: Float = 0f,
    val currentMbps: Double = 0.0,
    val pingMs: Double = 0.0,
    val jitterMs: Double = 0.0,
    val downloadMbps: Double = 0.0,
    val downloadLoadedPingMs: Double = 0.0,
    val uploadMbps: Double = 0.0,
    val uploadLoadedPingMs: Double = 0.0,
    val downloadSamples: List<Double> = emptyList(),
    val uploadSamples: List<Double> = emptyList(),
    val statusDetail: String = "",
)

data class SpeedTestResult(
    val id: Long = System.currentTimeMillis(),
    val timestampMs: Long = System.currentTimeMillis(),
    val server: SpeedTestServer,
    val clientInfo: SpeedTestClientInfo,
    val networkLabel: String,
    val pingMs: Double,
    val jitterMs: Double,
    val downloadMbps: Double,
    val uploadMbps: Double,
    val downloadLoadedPingMs: Double,
    val uploadLoadedPingMs: Double,
    val downloadSamples: List<Double>,
    val uploadSamples: List<Double>,
    val bytesDownloaded: Long,
    val bytesUploaded: Long,
)

data class WifiSpeedTestUiState(
    val isDiscoveringServers: Boolean = false,
    val isRunning: Boolean = false,
    val clientInfo: SpeedTestClientInfo = SpeedTestClientInfo(),
    val servers: List<SpeedTestServer> = emptyList(),
    val selectedServerId: String? = null,
    val live: SpeedTestLiveProgress = SpeedTestLiveProgress(),
    val latestResult: SpeedTestResult? = null,
    val history: List<SpeedTestResult> = emptyList(),
    val errorMessage: String? = null,
) {
    val selectedServer: SpeedTestServer?
        get() = servers.firstOrNull { it.id == selectedServerId } ?: servers.firstOrNull()
}
