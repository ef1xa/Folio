package com.example.viewmodel

import android.app.Application
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppLogCategory
import com.example.data.AppLogger
import com.example.data.NetworkProfileStore
import com.example.network.DiscoveredLanHost
import com.example.network.FtpClientManager
import com.example.network.FtpServerProfile
import com.example.network.LocalWifiHttpServer
import com.example.network.NetworkToolTab
import com.example.network.OoklaSpeedTestEngine
import com.example.network.PingProbeResult
import com.example.network.RemoteFileEntry
import com.example.network.SmbClientManager
import com.example.network.SmbServerProfile
import com.example.network.SpeedTestLiveProgress
import com.example.network.SpeedTestPhase
import com.example.network.WifiAccessPointInfo
import com.example.network.WifiAnalyzerEngine
import com.example.network.WifiApSortMode
import com.example.network.WifiBand
import com.example.network.WifiChannelScore
import com.example.network.WifiConnectionSnapshot
import com.example.network.WifiSpeedTestUiState
import com.example.network.WifiTransferConfig
import com.example.network.WifiTransferEvent
import com.example.network.WifiTransferState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class NetworkUiState(
    val activeToolTab: NetworkToolTab = NetworkToolTab.WIFI_TRANSFER,
    val detectedLocalIp: String = "",
    // Local Wi-Fi Transfer
    val wifiConfig: WifiTransferConfig = WifiTransferConfig(),
    val wifiTransfer: WifiTransferState = WifiTransferState(),
    // FTP Manager
    val ftpProfiles: List<FtpServerProfile> = emptyList(),
    val connectedFtpProfile: FtpServerProfile? = null,
    val ftpCurrentPath: String = "/",
    val ftpEntries: List<RemoteFileEntry> = emptyList(),
    val isFtpBusy: Boolean = false,
    val ftpError: String? = null,
    val prefillFtpHost: String? = null,
    // Microsoft Network (SMB)
    val smbProfiles: List<SmbServerProfile> = emptyList(),
    val connectedSmbProfile: SmbServerProfile? = null,
    val smbCurrentPath: String = "",
    val smbEntries: List<RemoteFileEntry> = emptyList(),
    val isSmbBusy: Boolean = false,
    val smbError: String? = null,
    val isScanningLan: Boolean = false,
    val discoveredHosts: List<DiscoveredLanHost> = emptyList(),
    val prefillSmbHost: DiscoveredLanHost? = null,
    // Advanced Wi-Fi Analyzer
    val hasLocationPermission: Boolean = false,
    val wifiSnapshot: WifiConnectionSnapshot = WifiConnectionSnapshot(),
    val rssiHistory: List<Int> = emptyList(),
    val accessPoints: List<WifiAccessPointInfo> = emptyList(),
    val selectedBand: WifiBand = WifiBand.BAND_2_4,
    val apSortMode: WifiApSortMode = WifiApSortMode.SIGNAL,
    val channelScores: List<WifiChannelScore> = emptyList(),
    val isScanningWifi: Boolean = false,
    val isLiveMonitoring: Boolean = true,
    val lastWifiScanMs: Long = 0L,
    val pingResult: PingProbeResult? = null,
    val isPinging: Boolean = false,
    // Ookla Speedtest
    val wifiSpeedTest: WifiSpeedTestUiState = WifiSpeedTestUiState(),
    // Cross-tab signals
    val feedbackMessage: Pair<Long, String>? = null,
    val localFilesChangedNonce: Long = 0L,
)

class NetworkViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val appLogger = AppLogger.getInstance(appContext)
    private val profileStore = NetworkProfileStore(appContext)
    private val ftpManager = FtpClientManager()
    private val smbManager = SmbClientManager()
    private val wifiAnalyzer = WifiAnalyzerEngine(appContext)
    private val ooklaSpeedTest = OoklaSpeedTestEngine()

    private val _uiState = MutableStateFlow(
        NetworkUiState(
            hasLocationPermission = wifiAnalyzer.hasLocationPermission(),
            detectedLocalIp = LocalWifiHttpServer.detectLocalWifiIpv4().orEmpty(),
        )
    )
    val uiState: StateFlow<NetworkUiState> = _uiState.asStateFlow()

    private val localHttpServer = LocalWifiHttpServer(
        onEvent = { clientIp, action, detail ->
            val evt = WifiTransferEvent(
                clientIp = clientIp,
                action = action,
                detail = detail,
            )
            _uiState.update { st ->
                st.copy(
                    wifiTransfer = st.wifiTransfer.copy(
                        recentEvents = (listOf(evt) + st.wifiTransfer.recentEvents).take(40),
                    ),
                    localFilesChangedNonce = if (action == "UPLOAD" || action == "MKDIR") {
                        System.nanoTime()
                    } else {
                        st.localFilesChangedNonce
                    },
                )
            }
        },
        onStatsDelta = { activeDelta, dlDelta, ulDelta ->
            _uiState.update { st ->
                val cur = st.wifiTransfer
                st.copy(
                    wifiTransfer = cur.copy(
                        activeRequests = (cur.activeRequests + activeDelta).coerceAtLeast(0),
                        totalDownloads = (cur.totalDownloads + dlDelta).coerceAtLeast(0),
                        totalUploads = (cur.totalUploads + ulDelta).coerceAtLeast(0),
                    )
                )
            }
        },
    )

    private var liveWifiJob: Job? = null
    private var lanScanJob: Job? = null
    private var speedTestDiscoveryJob: Job? = null
    private var speedTestRunJob: Job? = null

    init {
        viewModelScope.launch {
            profileStore.stateFlow.collect { stored ->
                _uiState.update { st ->
                    st.copy(
                        ftpProfiles = stored.ftpProfiles,
                        smbProfiles = stored.smbProfiles,
                        wifiConfig = stored.wifiConfig,
                    )
                }
            }
        }
        refreshWifiTelemetry(triggerActiveScan = false)
    }

    fun selectToolTab(tab: NetworkToolTab) {
        _uiState.update { it.copy(activeToolTab = tab) }
        appLogger.log(AppLogCategory.NETWORK, "Switched Network tool to ${tab.label}")
        if (tab == NetworkToolTab.WIFI_TRANSFER) {
            refreshLocalIp()
            stopLiveWifiTicker()
        } else if (tab == NetworkToolTab.WIFI_ANALYZER) {
            refreshLocationPermission()
            refreshWifiTelemetry(triggerActiveScan = false)
            if (_uiState.value.isLiveMonitoring) startLiveWifiTicker()
        } else if (tab == NetworkToolTab.SPEED_TEST) {
            stopLiveWifiTicker()
            refreshWifiTelemetry(triggerActiveScan = false)
            if (_uiState.value.wifiSpeedTest.servers.isEmpty() && !_uiState.value.wifiSpeedTest.isDiscoveringServers) {
                discoverSpeedTestServers(forceRefresh = false)
            }
        } else {
            stopLiveWifiTicker()
        }
    }

    fun onNetworkingTabVisibilityChanged(visible: Boolean) {
        if (visible) {
            refreshLocalIp()
            if (_uiState.value.activeToolTab == NetworkToolTab.WIFI_ANALYZER && _uiState.value.isLiveMonitoring) {
                refreshLocationPermission()
                refreshWifiTelemetry(triggerActiveScan = false)
                startLiveWifiTicker()
            } else if (_uiState.value.activeToolTab == NetworkToolTab.SPEED_TEST) {
                refreshWifiTelemetry(triggerActiveScan = false)
                if (_uiState.value.wifiSpeedTest.servers.isEmpty() && !_uiState.value.wifiSpeedTest.isDiscoveringServers) {
                    discoverSpeedTestServers(forceRefresh = false)
                }
            }
        } else {
            stopLiveWifiTicker()
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    private fun emitFeedback(message: String) {
        _uiState.update { it.copy(feedbackMessage = System.nanoTime() to message) }
    }

    // -------------------------------------------------------------------------
    // 1. LOCAL WI-FI TRANSFER (HTTP/1.1 LAN SERVER)
    // -------------------------------------------------------------------------

    fun refreshLocalIp() {
        viewModelScope.launch(Dispatchers.IO) {
            val ip = LocalWifiHttpServer.detectLocalWifiIpv4().orEmpty()
            _uiState.update { it.copy(detectedLocalIp = ip) }
        }
    }

    fun updateWifiConfig(
        port: Int? = null,
        rootPath: String? = null,
        readOnly: Boolean? = null,
        pinCode: String? = null,
    ) {
        val current = _uiState.value.wifiConfig
        val updated = current.copy(
            port = (port ?: current.port).coerceIn(1024, 65535),
            rootPath = rootPath ?: current.rootPath,
            readOnly = readOnly ?: current.readOnly,
            pinCode = (pinCode ?: current.pinCode).take(12),
        )
        _uiState.update { it.copy(wifiConfig = updated) }
        viewModelScope.launch {
            profileStore.saveWifiTransferConfig(updated)
        }
    }

    fun startWifiServer(fallbackRootPath: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val cfg = _uiState.value.wifiConfig
            val chosenPath = cfg.rootPath.takeIf { it.isNotBlank() && File(it).isDirectory }
                ?: fallbackRootPath.takeIf { it.isNotBlank() && File(it).isDirectory }
                ?: Environment.getExternalStorageDirectory().absolutePath
            val rootDir = File(chosenPath)
            val result = localHttpServer.start(
                rootDirectory = rootDir,
                port = cfg.port,
                readOnly = cfg.readOnly,
                pinCode = cfg.pinCode,
            )
            result.onSuccess { url ->
                val ip = LocalWifiHttpServer.detectLocalWifiIpv4().orEmpty()
                _uiState.update { st ->
                    st.copy(
                        detectedLocalIp = ip,
                        wifiTransfer = st.wifiTransfer.copy(
                            isRunning = true,
                            serverUrl = url,
                            localIp = ip,
                            port = cfg.port,
                            sharedRootPath = rootDir.absolutePath,
                            readOnly = cfg.readOnly,
                            pinCode = cfg.pinCode.trim(),
                            error = null,
                        ),
                    )
                }
                appLogger.log(AppLogCategory.NETWORK, "Wi-Fi Transfer started at $url (root=${rootDir.absolutePath}, readOnly=${cfg.readOnly})")
                emitFeedback("Wi-Fi Transfer active at $url")
            }.onFailure { err ->
                val msg = err.message ?: "Could not start local Wi-Fi server"
                appLogger.logError(AppLogCategory.NETWORK, "Wi-Fi Transfer failed to start", err)
                _uiState.update { st ->
                    st.copy(
                        wifiTransfer = st.wifiTransfer.copy(
                            isRunning = false,
                            error = msg,
                        )
                    )
                }
                emitFeedback(msg)
            }
        }
    }

    fun stopWifiServer() {
        viewModelScope.launch(Dispatchers.IO) {
            localHttpServer.stop()
            appLogger.log(AppLogCategory.NETWORK, "Wi-Fi Transfer server stopped")
            _uiState.update { st ->
                st.copy(
                    wifiTransfer = st.wifiTransfer.copy(
                        isRunning = false,
                        serverUrl = "",
                        activeRequests = 0,
                        error = null,
                    )
                )
            }
            emitFeedback("Wi-Fi Transfer server stopped")
        }
    }

    fun clearWifiEvents() {
        _uiState.update { st ->
            st.copy(wifiTransfer = st.wifiTransfer.copy(recentEvents = emptyList()))
        }
    }

    // -------------------------------------------------------------------------
    // 2. FTP / FTPS MANAGER
    // -------------------------------------------------------------------------

    fun saveFtpProfile(profile: FtpServerProfile) {
        viewModelScope.launch {
            profileStore.saveFtpProfile(profile)
            emitFeedback("Saved FTP server \"${profile.name}\"")
        }
    }

    fun deleteFtpProfile(profileId: String) {
        viewModelScope.launch {
            if (_uiState.value.connectedFtpProfile?.id == profileId) {
                ftpManager.disconnect()
                _uiState.update {
                    it.copy(connectedFtpProfile = null, ftpEntries = emptyList(), ftpCurrentPath = "/")
                }
            }
            profileStore.deleteFtpProfile(profileId)
            emitFeedback("Removed FTP server")
        }
    }

    fun openFtpPrefill(hostIp: String) {
        _uiState.update {
            it.copy(
                activeToolTab = NetworkToolTab.FTP,
                prefillFtpHost = hostIp,
            )
        }
    }

    fun consumeFtpPrefill() {
        _uiState.update { it.copy(prefillFtpHost = null) }
    }

    fun connectFtp(profile: FtpServerProfile) {
        viewModelScope.launch {
            _uiState.update { it.copy(isFtpBusy = true, ftpError = null) }
            appLogger.log(AppLogCategory.NETWORK, "FTP connecting to ${profile.host}:${profile.port} (${profile.protocol.name})")
            val connResult = ftpManager.connect(profile)
            connResult.onSuccess { initialPath ->
                val listResult = ftpManager.listDirectory(initialPath)
                listResult.onSuccess { (pwd, entries) ->
                    _uiState.update {
                        it.copy(
                            connectedFtpProfile = profile,
                            ftpCurrentPath = pwd,
                            ftpEntries = entries,
                            isFtpBusy = false,
                            ftpError = null,
                        )
                    }
                    appLogger.log(AppLogCategory.NETWORK, "FTP connected to ${profile.name} ($pwd, ${entries.size} entries)")
                    emitFeedback("Connected to ${profile.name}")
                }.onFailure { err ->
                    ftpManager.disconnect()
                    val msg = err.message ?: "Failed to list FTP directory"
                    appLogger.logError(AppLogCategory.NETWORK, "FTP list failed", err)
                    _uiState.update { it.copy(isFtpBusy = false, ftpError = msg) }
                    emitFeedback(msg)
                }
            }.onFailure { err ->
                val msg = err.message ?: "FTP connection failed"
                appLogger.logError(AppLogCategory.NETWORK, "FTP connect failed (${profile.host}:${profile.port})", err)
                _uiState.update { it.copy(isFtpBusy = false, ftpError = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun disconnectFtp() {
        viewModelScope.launch {
            ftpManager.disconnect()
            _uiState.update {
                it.copy(
                    connectedFtpProfile = null,
                    ftpCurrentPath = "/",
                    ftpEntries = emptyList(),
                    isFtpBusy = false,
                    ftpError = null,
                )
            }
            emitFeedback("Disconnected from FTP")
        }
    }

    fun navigateFtp(path: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isFtpBusy = true, ftpError = null) }
            ftpManager.listDirectory(path).onSuccess { (pwd, entries) ->
                _uiState.update {
                    it.copy(
                        ftpCurrentPath = pwd,
                        ftpEntries = entries,
                        isFtpBusy = false,
                    )
                }
            }.onFailure { err ->
                val msg = err.message ?: "Could not open remote folder"
                _uiState.update { it.copy(isFtpBusy = false, ftpError = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun navigateFtpUp() {
        val cur = _uiState.value.ftpCurrentPath.trimEnd('/')
        if (cur.isEmpty() || cur == "/") return
        val parent = cur.substringBeforeLast('/', "").ifBlank { "/" }
        navigateFtp(parent)
    }

    fun refreshFtp() {
        if (_uiState.value.connectedFtpProfile == null) return
        navigateFtp(_uiState.value.ftpCurrentPath)
    }

    fun downloadFtpFile(entry: RemoteFileEntry) {
        if (entry.isDirectory) return
        viewModelScope.launch {
            _uiState.update { it.copy(isFtpBusy = true, ftpError = null) }
            val destFile = resolveDownloadDestination(entry.name)
            ftpManager.downloadFile(entry.fullPath, destFile).onSuccess { saved ->
                _uiState.update {
                    it.copy(
                        isFtpBusy = false,
                        localFilesChangedNonce = System.nanoTime(),
                    )
                }
                emitFeedback("Downloaded \"${saved.name}\" to Folio Downloads")
            }.onFailure { err ->
                val msg = err.message ?: "Download failed"
                _uiState.update { it.copy(isFtpBusy = false, ftpError = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun uploadFtpUris(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.connectedFtpProfile == null) return
        val remoteDir = _uiState.value.ftpCurrentPath
        viewModelScope.launch {
            _uiState.update { it.copy(isFtpBusy = true, ftpError = null) }
            var uploaded = 0
            var lastError: String? = null
            for (uri in uris) {
                val fileName = resolveDisplayName(uri)
                val stream = withContext(Dispatchers.IO) {
                    runCatching { appContext.contentResolver.openInputStream(uri) }.getOrNull()
                }
                if (stream == null) {
                    lastError = "Could not read $fileName"
                    continue
                }
                val res = ftpManager.uploadStream(remoteDir, fileName, stream)
                res.onSuccess { uploaded++ }.onFailure { lastError = it.message }
            }
            if (uploaded > 0) {
                emitFeedback("Uploaded $uploaded file${if (uploaded == 1) "" else "s"} to FTP")
            } else if (lastError != null) {
                emitFeedback(lastError)
            }
            refreshFtp()
        }
    }

    fun createFtpFolder(folderName: String) {
        val clean = folderName.trim()
        if (clean.isBlank()) return
        val parent = _uiState.value.ftpCurrentPath
        viewModelScope.launch {
            _uiState.update { it.copy(isFtpBusy = true, ftpError = null) }
            ftpManager.createDirectory(parent, clean).onSuccess {
                emitFeedback("Created folder \"$clean\"")
                refreshFtp()
            }.onFailure { err ->
                val msg = err.message ?: "Could not create folder"
                _uiState.update { it.copy(isFtpBusy = false, ftpError = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun renameFtpEntry(entry: RemoteFileEntry, newName: String) {
        val clean = newName.trim()
        if (clean.isBlank() || clean == entry.name) return
        viewModelScope.launch {
            _uiState.update { it.copy(isFtpBusy = true, ftpError = null) }
            ftpManager.renameEntry(entry, clean).onSuccess {
                emitFeedback("Renamed to \"$clean\"")
                refreshFtp()
            }.onFailure { err ->
                val msg = err.message ?: "Rename failed"
                _uiState.update { it.copy(isFtpBusy = false, ftpError = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun deleteFtpEntry(entry: RemoteFileEntry) {
        viewModelScope.launch {
            _uiState.update { it.copy(isFtpBusy = true, ftpError = null) }
            ftpManager.deleteEntry(entry).onSuccess {
                emitFeedback("Deleted \"${entry.name}\"")
                refreshFtp()
            }.onFailure { err ->
                val msg = err.message ?: "Delete failed"
                _uiState.update { it.copy(isFtpBusy = false, ftpError = msg) }
                emitFeedback(msg)
            }
        }
    }

    // -------------------------------------------------------------------------
    // 3. MICROSOFT NETWORK MANAGER (SMB2 / SMB3) + LAN SCANNER
    // -------------------------------------------------------------------------

    fun saveSmbProfile(profile: SmbServerProfile) {
        viewModelScope.launch {
            profileStore.saveSmbProfile(profile)
            emitFeedback("Saved SMB share \"${profile.name}\"")
        }
    }

    fun deleteSmbProfile(profileId: String) {
        viewModelScope.launch {
            if (_uiState.value.connectedSmbProfile?.id == profileId) {
                smbManager.disconnect()
                _uiState.update {
                    it.copy(connectedSmbProfile = null, smbEntries = emptyList(), smbCurrentPath = "")
                }
            }
            profileStore.deleteSmbProfile(profileId)
            emitFeedback("Removed SMB share")
        }
    }

    fun consumeSmbPrefill() {
        _uiState.update { it.copy(prefillSmbHost = null) }
    }

    fun openSmbPrefill(host: DiscoveredLanHost) {
        _uiState.update {
            it.copy(
                activeToolTab = NetworkToolTab.SMB,
                prefillSmbHost = host,
            )
        }
    }

    fun scanLanHosts() {
        lanScanJob?.cancel()
        lanScanJob = viewModelScope.launch {
            val ip = withContext(Dispatchers.IO) { LocalWifiHttpServer.detectLocalWifiIpv4() }
            if (ip.isNullOrBlank()) {
                appLogger.log(AppLogCategory.NETWORK, "LAN scan skipped: no Wi-Fi IPv4 address")
                emitFeedback("Connect to Wi-Fi to scan your local network")
                return@launch
            }
            appLogger.log(AppLogCategory.NETWORK, "Started LAN SMB/FTP scan on subnet of $ip")
            _uiState.update {
                it.copy(
                    detectedLocalIp = ip,
                    isScanningLan = true,
                    discoveredHosts = emptyList(),
                )
            }
            val allFound = SmbClientManager.scanLanForServers(
                localIp = ip,
                onHostFound = { host ->
                    _uiState.update { st ->
                        val updated = (st.discoveredHosts.filterNot { it.ipAddress == host.ipAddress } + host)
                            .sortedBy { it.ipAddress.substringAfterLast('.').toIntOrNull() ?: 0 }
                        st.copy(discoveredHosts = updated)
                    }
                },
            )
            _uiState.update {
                it.copy(
                    isScanningLan = false,
                    discoveredHosts = allFound,
                )
            }
            appLogger.log(AppLogCategory.NETWORK, "LAN scan completed: ${allFound.size} host(s) found")
            emitFeedback(
                if (allFound.isEmpty()) {
                    "LAN scan finished — no SMB or FTP servers detected"
                } else {
                    "Found ${allFound.size} network server${if (allFound.size == 1) "" else "s"} on your Wi-Fi"
                }
            )
        }
    }

    fun connectSmb(profile: SmbServerProfile) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSmbBusy = true, smbError = null) }
            appLogger.log(AppLogCategory.NETWORK, "SMB connecting to \\\\${profile.host}\\${profile.shareName}")
            val connRes = smbManager.connect(profile)
            connRes.onSuccess { initialPath ->
                smbManager.listDirectory(initialPath).onSuccess { (pwd, entries) ->
                    _uiState.update {
                        it.copy(
                            connectedSmbProfile = profile,
                            smbCurrentPath = pwd,
                            smbEntries = entries,
                            isSmbBusy = false,
                            smbError = null,
                        )
                    }
                    appLogger.log(AppLogCategory.NETWORK, "SMB connected to \\\\${profile.host}\\${profile.shareName} (${entries.size} entries)")
                    emitFeedback("Connected to \\\\${profile.host}\\${profile.shareName}")
                }.onFailure { err ->
                    smbManager.disconnect()
                    val msg = err.message ?: "Failed to browse SMB share"
                    appLogger.logError(AppLogCategory.NETWORK, "SMB list failed", err)
                    _uiState.update { it.copy(isSmbBusy = false, smbError = msg) }
                    emitFeedback(msg)
                }
            }.onFailure { err ->
                val msg = err.message ?: "SMB connection failed"
                appLogger.logError(AppLogCategory.NETWORK, "SMB connect failed (\\\\${profile.host}\\${profile.shareName})", err)
                _uiState.update { it.copy(isSmbBusy = false, smbError = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun disconnectSmb() {
        viewModelScope.launch {
            smbManager.disconnect()
            _uiState.update {
                it.copy(
                    connectedSmbProfile = null,
                    smbCurrentPath = "",
                    smbEntries = emptyList(),
                    isSmbBusy = false,
                    smbError = null,
                )
            }
            emitFeedback("Disconnected from SMB share")
        }
    }

    fun navigateSmb(path: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSmbBusy = true, smbError = null) }
            smbManager.listDirectory(path).onSuccess { (pwd, entries) ->
                _uiState.update {
                    it.copy(
                        smbCurrentPath = pwd,
                        smbEntries = entries,
                        isSmbBusy = false,
                    )
                }
            }.onFailure { err ->
                val msg = err.message ?: "Could not open SMB folder"
                _uiState.update { it.copy(isSmbBusy = false, smbError = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun navigateSmbUp() {
        val cur = _uiState.value.smbCurrentPath.trim('\\')
        if (cur.isEmpty()) return
        val parent = cur.substringBeforeLast('\\', "")
        navigateSmb(parent)
    }

    fun refreshSmb() {
        if (_uiState.value.connectedSmbProfile == null) return
        navigateSmb(_uiState.value.smbCurrentPath)
    }

    fun downloadSmbFile(entry: RemoteFileEntry) {
        if (entry.isDirectory) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSmbBusy = true, smbError = null) }
            val destFile = resolveDownloadDestination(entry.name)
            smbManager.downloadFile(entry.fullPath, destFile).onSuccess { saved ->
                _uiState.update {
                    it.copy(
                        isSmbBusy = false,
                        localFilesChangedNonce = System.nanoTime(),
                    )
                }
                emitFeedback("Downloaded \"${saved.name}\" to Folio Downloads")
            }.onFailure { err ->
                val msg = err.message ?: "SMB download failed"
                _uiState.update { it.copy(isSmbBusy = false, smbError = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun uploadSmbUris(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.connectedSmbProfile == null) return
        val remoteDir = _uiState.value.smbCurrentPath
        viewModelScope.launch {
            _uiState.update { it.copy(isSmbBusy = true, smbError = null) }
            var uploaded = 0
            var lastError: String? = null
            for (uri in uris) {
                val fileName = resolveDisplayName(uri)
                val stream = withContext(Dispatchers.IO) {
                    runCatching { appContext.contentResolver.openInputStream(uri) }.getOrNull()
                }
                if (stream == null) {
                    lastError = "Could not read $fileName"
                    continue
                }
                val res = smbManager.uploadStream(remoteDir, fileName, stream)
                res.onSuccess { uploaded++ }.onFailure { lastError = it.message }
            }
            if (uploaded > 0) {
                emitFeedback("Uploaded $uploaded file${if (uploaded == 1) "" else "s"} to SMB share")
            } else if (lastError != null) {
                emitFeedback(lastError)
            }
            refreshSmb()
        }
    }

    fun createSmbFolder(folderName: String) {
        val clean = folderName.trim()
        if (clean.isBlank()) return
        val parent = _uiState.value.smbCurrentPath
        viewModelScope.launch {
            _uiState.update { it.copy(isSmbBusy = true, smbError = null) }
            smbManager.createDirectory(parent, clean).onSuccess {
                emitFeedback("Created folder \"$clean\"")
                refreshSmb()
            }.onFailure { err ->
                val msg = err.message ?: "Could not create SMB folder"
                _uiState.update { it.copy(isSmbBusy = false, smbError = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun renameSmbEntry(entry: RemoteFileEntry, newName: String) {
        val clean = newName.trim()
        if (clean.isBlank() || clean == entry.name) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSmbBusy = true, smbError = null) }
            smbManager.renameEntry(entry, clean).onSuccess {
                emitFeedback("Renamed to \"$clean\"")
                refreshSmb()
            }.onFailure { err ->
                val msg = err.message ?: "SMB rename failed"
                _uiState.update { it.copy(isSmbBusy = false, smbError = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun deleteSmbEntry(entry: RemoteFileEntry) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSmbBusy = true, smbError = null) }
            smbManager.deleteEntry(entry).onSuccess {
                emitFeedback("Deleted \"${entry.name}\"")
                refreshSmb()
            }.onFailure { err ->
                val msg = err.message ?: "SMB delete failed"
                _uiState.update { it.copy(isSmbBusy = false, smbError = msg) }
                emitFeedback(msg)
            }
        }
    }

    // -------------------------------------------------------------------------
    // 4. ADVANCED WI-FI ANALYZER
    // -------------------------------------------------------------------------

    fun refreshLocationPermission() {
        val granted = wifiAnalyzer.hasLocationPermission()
        _uiState.update { it.copy(hasLocationPermission = granted) }
        if (granted) {
            refreshWifiTelemetry(triggerActiveScan = true)
        }
    }

    fun refreshWifiTelemetry(triggerActiveScan: Boolean) {
        viewModelScope.launch {
            if (triggerActiveScan) {
                _uiState.update { it.copy(isScanningWifi = true) }
            }
            val result = withContext(Dispatchers.IO) {
                val hasPerm = wifiAnalyzer.hasLocationPermission()
                val scanTriggered = if (triggerActiveScan && hasPerm) wifiAnalyzer.triggerScan() else false
                if (scanTriggered) {
                    delay(900)
                }
                val snap = wifiAnalyzer.readConnectionSnapshot()
                val aps = wifiAnalyzer.readScanResults(snap.bssid)
                val band = _uiState.value.selectedBand
                val scores = wifiAnalyzer.computeChannelScores(aps, band)
                Quadruple(hasPerm, snap, aps, scores)
            }
            _uiState.update { st ->
                val nextHistory = if (result.second.isWifiConnected) {
                    (st.rssiHistory + result.second.rssiDbm).takeLast(40)
                } else {
                    st.rssiHistory
                }
                st.copy(
                    hasLocationPermission = result.first,
                    wifiSnapshot = result.second,
                    rssiHistory = nextHistory,
                    accessPoints = sortAccessPoints(result.third, st.apSortMode),
                    channelScores = result.fourth,
                    isScanningWifi = false,
                    lastWifiScanMs = System.currentTimeMillis(),
                )
            }
            if (triggerActiveScan) {
                appLogger.log(
                    AppLogCategory.NETWORK,
                    "Wi-Fi Analyzer scan: ssid=${result.second.ssid}, rssi=${result.second.rssiDbm} dBm, aps=${result.third.size}, locPerm=${result.first}",
                )
            }
        }
    }

    fun setLiveMonitoring(enabled: Boolean) {
        _uiState.update { it.copy(isLiveMonitoring = enabled) }
        if (enabled && _uiState.value.activeToolTab == NetworkToolTab.WIFI_ANALYZER) {
            startLiveWifiTicker()
        } else {
            stopLiveWifiTicker()
        }
    }

    fun selectWifiBand(band: WifiBand) {
        val scores = wifiAnalyzer.computeChannelScores(_uiState.value.accessPoints, band)
        _uiState.update {
            it.copy(
                selectedBand = band,
                channelScores = scores,
            )
        }
    }

    fun setWifiApSortMode(mode: WifiApSortMode) {
        _uiState.update { st ->
            st.copy(
                apSortMode = mode,
                accessPoints = sortAccessPoints(st.accessPoints, mode),
            )
        }
    }

    fun runPing(host: String) {
        val cleaned = host.trim().ifBlank {
            _uiState.value.wifiSnapshot.gatewayIp.takeIf { it != "—" } ?: "1.1.1.1"
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isPinging = true) }
            val result = wifiAnalyzer.runPingProbe(cleaned, count = 4)
            _uiState.update { it.copy(isPinging = false, pingResult = result) }
        }
    }

    private fun startLiveWifiTicker() {
        if (liveWifiJob?.isActive == true) return
        liveWifiJob = viewModelScope.launch {
            while (isActive) {
                delay(2_000L)
                if (_uiState.value.isLiveMonitoring && _uiState.value.activeToolTab == NetworkToolTab.WIFI_ANALYZER) {
                    refreshWifiTelemetry(triggerActiveScan = false)
                }
            }
        }
    }

    private fun stopLiveWifiTicker() {
        liveWifiJob?.cancel()
        liveWifiJob = null
    }

    private fun sortAccessPoints(
        list: List<WifiAccessPointInfo>,
        mode: WifiApSortMode,
    ): List<WifiAccessPointInfo> = when (mode) {
        WifiApSortMode.SIGNAL -> list.sortedWith(compareByDescending<WifiAccessPointInfo> { it.isConnected }.thenByDescending { it.rssiDbm })
        WifiApSortMode.CHANNEL -> list.sortedWith(compareBy<WifiAccessPointInfo> { it.band.ordinal }.thenBy { it.channel }.thenByDescending { it.rssiDbm })
        WifiApSortMode.NAME -> list.sortedBy { it.ssid.lowercase(Locale.ROOT) }
    }

    // -------------------------------------------------------------------------
    // 5. OOKLA SPEEDTEST
    // -------------------------------------------------------------------------

    fun discoverSpeedTestServers(forceRefresh: Boolean = false) {
        val current = _uiState.value.wifiSpeedTest
        if (current.isDiscoveringServers && !forceRefresh) return
        speedTestDiscoveryJob?.cancel()
        speedTestDiscoveryJob = viewModelScope.launch {
            _uiState.update { st ->
                st.copy(
                    wifiSpeedTest = st.wifiSpeedTest.copy(
                        isDiscoveringServers = true,
                        errorMessage = null,
                    )
                )
            }
            try {
                val discovery = ooklaSpeedTest.discoverServersAndClient()
                _uiState.update { st ->
                    val prevSelected = st.wifiSpeedTest.selectedServerId
                    val nextSelected = if (!forceRefresh && prevSelected != null && discovery.servers.any { it.id == prevSelected }) {
                        prevSelected
                    } else {
                        discovery.servers.firstOrNull()?.id
                    }
                    st.copy(
                        wifiSpeedTest = st.wifiSpeedTest.copy(
                            isDiscoveringServers = false,
                            clientInfo = discovery.clientInfo,
                            servers = discovery.servers,
                            selectedServerId = nextSelected,
                            errorMessage = null,
                        )
                    )
                }
                val best = discovery.servers.firstOrNull()
                if (best != null) {
                    appLogger.log(
                        AppLogCategory.NETWORK,
                        "Ookla Speedtest discovered ${discovery.servers.size} servers; nearest: ${best.displayTitle} (${best.latencyMs?.let { String.format(Locale.US, "%.0f ms", it) } ?: "—"})",
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update { st ->
                    st.copy(
                        wifiSpeedTest = st.wifiSpeedTest.copy(
                            isDiscoveringServers = false,
                            errorMessage = e.message ?: "Unable to reach Speedtest servers.",
                        )
                    )
                }
                appLogger.log(AppLogCategory.NETWORK, "Speedtest server discovery failed: ${e.message}")
            }
        }
    }

    fun selectSpeedTestServer(serverId: String) {
        if (_uiState.value.wifiSpeedTest.isRunning) return
        _uiState.update { st ->
            st.copy(
                wifiSpeedTest = st.wifiSpeedTest.copy(
                    selectedServerId = serverId,
                    errorMessage = null,
                )
            )
        }
    }

    fun startWifiSpeedTest() {
        speedTestRunJob?.cancel()
        speedTestRunJob = viewModelScope.launch {
            refreshWifiTelemetry(triggerActiveScan = false)
            _uiState.update { st ->
                st.copy(
                    wifiSpeedTest = st.wifiSpeedTest.copy(
                        isRunning = true,
                        errorMessage = null,
                        live = SpeedTestLiveProgress(
                            phase = SpeedTestPhase.DISCOVERING,
                            phaseProgress = 0.05f,
                            statusDetail = "Finding optimal Ookla server…",
                        ),
                    )
                )
            }

            try {
                var speedState = _uiState.value.wifiSpeedTest
                var targetServer = speedState.selectedServer
                var clientInfo = speedState.clientInfo

                if (targetServer == null) {
                    val discovery = ooklaSpeedTest.discoverServersAndClient()
                    clientInfo = discovery.clientInfo
                    targetServer = discovery.servers.firstOrNull()
                    _uiState.update { st ->
                        st.copy(
                            wifiSpeedTest = st.wifiSpeedTest.copy(
                                isDiscoveringServers = false,
                                clientInfo = discovery.clientInfo,
                                servers = discovery.servers,
                                selectedServerId = targetServer?.id,
                            )
                        )
                    }
                }

                if (targetServer == null) {
                    throw IllegalStateException("No Speedtest server available. Check your internet connection.")
                }

                val snap = _uiState.value.wifiSnapshot
                val networkLabel = if (snap.isWifiConnected) {
                    val cleanSsid = snap.ssid.takeIf { it.isNotBlank() && it != "Not Connected" } ?: "Wi-Fi"
                    if (snap.linkSpeedMbps > 0) "$cleanSsid (${snap.band.label} · ${snap.linkSpeedMbps} Mbps)" else "$cleanSsid (${snap.band.label})"
                } else {
                    "Mobile / Ethernet"
                }

                appLogger.log(
                    AppLogCategory.NETWORK,
                    "Starting Ookla Speedtest via ${targetServer.displayTitle} (${targetServer.displayLocation}) on $networkLabel",
                )

                val result = ooklaSpeedTest.runFullTest(
                    server = targetServer,
                    clientInfo = clientInfo,
                    networkLabel = networkLabel,
                ) { progress ->
                    _uiState.update { st ->
                        st.copy(
                            wifiSpeedTest = st.wifiSpeedTest.copy(
                                live = progress,
                            )
                        )
                    }
                }

                _uiState.update { st ->
                    val updatedServers = st.wifiSpeedTest.servers.map { srv ->
                        if (srv.id == targetServer.id) srv.copy(latencyMs = result.pingMs) else srv
                    }
                    st.copy(
                        wifiSpeedTest = st.wifiSpeedTest.copy(
                            isRunning = false,
                            servers = updatedServers,
                            latestResult = result,
                            history = (listOf(result) + st.wifiSpeedTest.history).take(15),
                            errorMessage = null,
                        )
                    )
                }

                val summary = String.format(
                    Locale.US,
                    "Speedtest done: ↓ %.1f Mbps · ↑ %.1f Mbps · Ping %.0f ms",
                    result.downloadMbps,
                    result.uploadMbps,
                    result.pingMs,
                )
                appLogger.log(AppLogCategory.NETWORK, "$summary (${result.server.displayTitle})")
                emitFeedback(summary)
            } catch (ce: CancellationException) {
                _uiState.update { st ->
                    st.copy(
                        wifiSpeedTest = st.wifiSpeedTest.copy(
                            isRunning = false,
                            live = SpeedTestLiveProgress(phase = SpeedTestPhase.IDLE),
                        )
                    )
                }
                throw ce
            } catch (e: Exception) {
                val msg = e.message?.takeIf { it.isNotBlank() } ?: "Speedtest failed. Verify internet connectivity."
                _uiState.update { st ->
                    st.copy(
                        wifiSpeedTest = st.wifiSpeedTest.copy(
                            isRunning = false,
                            errorMessage = msg,
                            live = st.wifiSpeedTest.live.copy(
                                phase = SpeedTestPhase.ERROR,
                                statusDetail = msg,
                            ),
                        )
                    )
                }
                appLogger.log(AppLogCategory.NETWORK, "Ookla Speedtest failed: $msg")
                emitFeedback("Speedtest failed: $msg")
            }
        }
    }

    fun cancelWifiSpeedTest() {
        speedTestRunJob?.cancel()
        speedTestRunJob = null
        _uiState.update { st ->
            st.copy(
                wifiSpeedTest = st.wifiSpeedTest.copy(
                    isRunning = false,
                    live = SpeedTestLiveProgress(phase = SpeedTestPhase.IDLE),
                )
            )
        }
        appLogger.log(AppLogCategory.NETWORK, "Ookla Speedtest cancelled by user")
    }

    fun clearSpeedTestHistory() {
        _uiState.update { st ->
            st.copy(
                wifiSpeedTest = st.wifiSpeedTest.copy(
                    latestResult = null,
                    history = emptyList(),
                )
            )
        }
    }

    // -------------------------------------------------------------------------
    // HELPERS
    // -------------------------------------------------------------------------

    private fun resolveDownloadDestination(fileName: String): File {
        val baseDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "Folio Downloads",
        )
        baseDir.mkdirs()
        var candidate = File(baseDir, fileName)
        if (!candidate.exists()) return candidate
        val dot = fileName.lastIndexOf('.')
        val stem = if (dot > 0) fileName.substring(0, dot) else fileName
        val ext = if (dot > 0) fileName.substring(dot) else ""
        var index = 1
        while (candidate.exists()) {
            candidate = File(baseDir, "$stem ($index)$ext")
            index++
        }
        return candidate
    }

    private fun resolveDisplayName(uri: Uri): String {
        runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(0)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "upload_${System.currentTimeMillis()}" }
            ?: "upload_${System.currentTimeMillis()}"
    }

    override fun onCleared() {
        super.onCleared()
        stopLiveWifiTicker()
        lanScanJob?.cancel()
        speedTestDiscoveryJob?.cancel()
        speedTestRunJob?.cancel()
        localHttpServer.stop()
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            runCatching { ftpManager.disconnect() }
            runCatching { smbManager.disconnect() }
        }
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
