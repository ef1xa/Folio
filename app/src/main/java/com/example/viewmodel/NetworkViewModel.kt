package com.example.viewmodel

import android.app.Application
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppLogCategory
import com.example.data.AppLogger
import com.example.data.NetworkProfileStore
import com.example.model.ConflictResolution
import com.example.model.TransferConflict
import com.example.model.TransferProgressState
import com.example.network.DiscoveredLanHost
import com.example.network.FtpClientManager
import com.example.network.FtpServerProfile
import com.example.network.LocalWifiHttpServer
import com.example.network.NetworkToolTab
import com.example.network.PingProbeResult
import com.example.network.RemoteFileEntry
import com.example.network.SmbClientManager
import com.example.network.SmbServerProfile
import com.example.network.WifiAccessPointInfo
import com.example.network.WifiAnalyzerEngine
import com.example.network.WifiApSortMode
import com.example.network.WifiBand
import com.example.network.WifiChannelScore
import com.example.network.WifiConnectionSnapshot
import com.example.network.WifiTransferConfig
import com.example.network.WifiTransferEvent
import com.example.network.WifiTransferState
import com.example.service.FolioTransferService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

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
    // Cross-tab signals
    val activeTransfer: TransferProgressState? = null,
    val isTransferBackgrounded: Boolean = false,
    val activeConflict: TransferConflict? = null,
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
    private var activeTransferJob: Job? = null
    private var conflictDeferred: CompletableDeferred<ConflictResolution>? = null
    @Volatile
    private var backgroundOpsEnabled: Boolean = true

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
            }
        } else {
            stopLiveWifiTicker()
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    fun setBackgroundFileOpsEnabled(enabled: Boolean) {
        backgroundOpsEnabled = enabled
        if (!enabled) {
            _uiState.update { it.copy(isTransferBackgrounded = false) }
            FolioTransferService.stop(appContext)
        }
    }

    fun moveTransferToBackground() {
        val current = _uiState.value.activeTransfer ?: return
        _uiState.update { it.copy(isTransferBackgrounded = true) }
        FolioTransferService.startOrUpdate(
            context = appContext,
            progress = current,
            onCancelRequested = ::cancelConflictTransfer,
        )
        emitFeedback("Transfer running in background")
    }

    fun expandBackgroundTransfer() {
        _uiState.update { it.copy(isTransferBackgrounded = false) }
    }

    fun resolveConflict(resolution: ConflictResolution) {
        val deferred = conflictDeferred
        conflictDeferred = null
        _uiState.update { it.copy(activeConflict = null) }
        deferred?.complete(resolution)
    }

    fun cancelConflictTransfer() {
        conflictDeferred?.cancel()
        conflictDeferred = null
        activeTransferJob?.cancel()
        activeTransferJob = null
        FolioTransferService.stop(appContext)
        _uiState.update {
            it.copy(
                activeTransfer = null,
                isTransferBackgrounded = false,
                activeConflict = null,
                isFtpBusy = false,
                isSmbBusy = false,
            )
        }
        emitFeedback("Transfer cancelled")
    }

    private inner class NetworkTransferMeter(
        private val operationLabel: String,
        private val destinationName: String,
        private val totalFiles: Int,
        private val totalBytes: Long,
    ) {
        private var activeElapsedMs = 0L
        private var segmentStartMs = SystemClock.elapsedRealtime()
        private var lastSampleTimeMs = segmentStartMs
        private var lastSampleBytes = 0L
        private var lastUiEmitMs = 0L
        private var smoothedSpeedBps = 0L
        private var completedFiles = 0

        fun pauseClock() {
            val now = SystemClock.elapsedRealtime()
            activeElapsedMs += (now - segmentStartMs).coerceAtLeast(0L)
        }

        fun resumeClock() {
            val now = SystemClock.elapsedRealtime()
            segmentStartMs = now
            lastSampleTimeMs = now
        }

        fun onFileStarted(fileName: String, currentTotalBytes: Long) {
            emit(fileName = fileName, bytesTransferred = currentTotalBytes, force = true)
        }

        fun onBytes(fileName: String, currentTotalBytes: Long) {
            emit(fileName = fileName, bytesTransferred = currentTotalBytes, force = false)
        }

        fun onFileCompleted(fileName: String, currentTotalBytes: Long) {
            completedFiles = (completedFiles + 1).coerceAtMost(totalFiles)
            emit(fileName = fileName, bytesTransferred = currentTotalBytes, force = true)
        }

        private fun emit(fileName: String, bytesTransferred: Long, force: Boolean) {
            val now = SystemClock.elapsedRealtime()
            val clampedBytes = if (totalBytes > 0L) bytesTransferred.coerceIn(0L, totalBytes) else bytesTransferred.coerceAtLeast(0L)
            val deltaMs = now - lastSampleTimeMs
            if (deltaMs >= 250L) {
                val deltaBytes = (clampedBytes - lastSampleBytes).coerceAtLeast(0L)
                val instantSpeed = (deltaBytes * 1000L) / deltaMs
                smoothedSpeedBps = if (smoothedSpeedBps <= 0L) {
                    instantSpeed
                } else {
                    ((smoothedSpeedBps * 65L) + (instantSpeed * 35L)) / 100L
                }
                lastSampleTimeMs = now
                lastSampleBytes = clampedBytes
            } else if (smoothedSpeedBps == 0L && clampedBytes > 0L) {
                val totalElapsed = activeElapsedMs + (now - segmentStartMs).coerceAtLeast(0L)
                if (totalElapsed > 0L) {
                    smoothedSpeedBps = (clampedBytes * 1000L) / totalElapsed
                }
            }

            if (!force && (now - lastUiEmitMs) < 120L) return
            lastUiEmitMs = now

            val progressState = TransferProgressState(
                operationLabel = operationLabel,
                destinationName = destinationName,
                currentFileName = fileName,
                completedFiles = completedFiles,
                totalFiles = totalFiles,
                bytesTransferred = clampedBytes,
                totalBytes = maxOf(totalBytes, clampedBytes),
                speedBytesPerSec = smoothedSpeedBps,
                isPreparing = false,
            )
            _uiState.update { it.copy(activeTransfer = progressState) }
            if (backgroundOpsEnabled || _uiState.value.isTransferBackgrounded) {
                FolioTransferService.startOrUpdate(
                    context = appContext,
                    progress = progressState,
                    onCancelRequested = ::cancelConflictTransfer,
                )
            }
        }
    }

    private inner class NetworkConflictSession(
        private val onPauseClock: (() -> Unit)? = null,
        private val onResumeClock: (() -> Unit)? = null,
    ) {
        private var sticky: ConflictResolution? = null

        suspend fun shouldReplace(
            fileName: String,
            sourcePath: String,
            destPath: String,
            sourceSizeBytes: Long,
            destSizeBytes: Long,
            sourceLastModified: Long,
            destLastModified: Long,
            isDirectory: Boolean = false,
        ): Boolean {
            when (sticky) {
                ConflictResolution.SKIP_ALL -> return false
                ConflictResolution.REPLACE_ALL -> return true
                else -> Unit
            }
            onPauseClock?.invoke()
            val deferred = CompletableDeferred<ConflictResolution>()
            conflictDeferred = deferred
            _uiState.update {
                it.copy(
                    activeConflict = TransferConflict(
                        fileName = fileName,
                        sourcePath = sourcePath,
                        destPath = destPath,
                        sourceSizeBytes = sourceSizeBytes,
                        destSizeBytes = destSizeBytes,
                        sourceLastModified = sourceLastModified,
                        destLastModified = destLastModified,
                        isDirectory = isDirectory,
                    ),
                    isTransferBackgrounded = false,
                )
            }
            val choice = try {
                deferred.await()
            } finally {
                if (conflictDeferred === deferred) conflictDeferred = null
                _uiState.update { it.copy(activeConflict = null) }
                onResumeClock?.invoke()
            }
            return when (choice) {
                ConflictResolution.SKIP -> false
                ConflictResolution.SKIP_ALL -> {
                    sticky = ConflictResolution.SKIP_ALL
                    false
                }
                ConflictResolution.REPLACE -> true
                ConflictResolution.REPLACE_ALL -> {
                    sticky = ConflictResolution.REPLACE_ALL
                    true
                }
            }
        }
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
                appLogger.log(
                    AppLogCategory.NETWORK,
                    "Wi-Fi Transfer started (port=${cfg.port}, readOnly=${cfg.readOnly}, pinProtected=${cfg.pinCode.isNotBlank()})",
                )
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
            appLogger.log(AppLogCategory.NETWORK, "FTP connecting (protocol=${profile.protocol.name}, port=${profile.port})")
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
                    appLogger.log(AppLogCategory.NETWORK, "FTP connected (protocol=${profile.protocol.name}, entries=${entries.size})")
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
                appLogger.logError(AppLogCategory.NETWORK, "FTP connect failed (protocol=${profile.protocol.name}, port=${profile.port})", err)
                _uiState.update { it.copy(isFtpBusy = false, ftpError = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun disconnectFtp() {
        conflictDeferred?.cancel()
        conflictDeferred = null
        activeTransferJob?.cancel()
        activeTransferJob = null
        viewModelScope.launch {
            ftpManager.disconnect()
            _uiState.update {
                it.copy(
                    connectedFtpProfile = null,
                    ftpCurrentPath = "/",
                    ftpEntries = emptyList(),
                    isFtpBusy = false,
                    ftpError = null,
                    activeConflict = null,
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
        downloadFtpFiles(listOf(entry))
    }

    fun downloadFtpFiles(entries: List<RemoteFileEntry>) {
        val files = entries.filterNot { it.isDirectory }
        if (files.isEmpty()) {
            emitFeedback("Select at least one file to download")
            return
        }
        if (activeTransferJob?.isActive == true) {
            emitFeedback("Another network transfer is already in progress")
            return
        }
        activeTransferJob = viewModelScope.launch {
            val totalBytes = files.sumOf { it.sizeBytes.coerceAtLeast(0L) }
            val prepProgress = TransferProgressState(
                operationLabel = "Downloading",
                destinationName = "Folio Downloads",
                currentFileName = files.first().name,
                completedFiles = 0,
                totalFiles = files.size,
                bytesTransferred = 0L,
                totalBytes = totalBytes,
                speedBytesPerSec = 0L,
                isPreparing = true,
            )
            _uiState.update {
                it.copy(
                    isFtpBusy = true,
                    ftpError = null,
                    activeTransfer = prepProgress,
                    isTransferBackgrounded = false,
                )
            }
            if (backgroundOpsEnabled) {
                FolioTransferService.startOrUpdate(appContext, prepProgress, ::cancelConflictTransfer)
            }
            val meter = NetworkTransferMeter(
                operationLabel = "Downloading",
                destinationName = "Folio Downloads",
                totalFiles = files.size,
                totalBytes = totalBytes,
            )
            val session = NetworkConflictSession(
                onPauseClock = meter::pauseClock,
                onResumeClock = meter::resumeClock,
            )
            val baseDir = resolveDownloadsDir()
            var committedBytes = 0L
            var downloadedCount = 0
            var replacedCount = 0
            var skippedCount = 0
            var lastError: String? = null
            try {
                for (entry in files) {
                    currentCoroutineContext().ensureActive()
                    val targetFile = File(baseDir, entry.name)
                    var wasReplaced = false
                    if (targetFile.exists()) {
                        val replace = session.shouldReplace(
                            fileName = entry.name,
                            sourcePath = entry.fullPath,
                            destPath = targetFile.absolutePath,
                            sourceSizeBytes = entry.sizeBytes,
                            destSizeBytes = if (targetFile.isDirectory) 0L else targetFile.length(),
                            sourceLastModified = entry.lastModified,
                            destLastModified = targetFile.lastModified(),
                            isDirectory = targetFile.isDirectory,
                        )
                        if (!replace) {
                            skippedCount++
                            committedBytes += entry.sizeBytes.coerceAtLeast(0L)
                            meter.onFileCompleted(entry.name, committedBytes)
                            continue
                        }
                        wasReplaced = true
                    }
                    meter.onFileStarted(entry.name, committedBytes)
                    val tempFile = File(baseDir, ".folio_ftp_${UUID.randomUUID().toString().take(8)}_${entry.name}")
                    var lastFileBytes = 0L
                    ftpManager.downloadFile(
                        remotePath = entry.fullPath,
                        destinationFile = tempFile,
                        onBytesProgress = { bytes ->
                            lastFileBytes = bytes
                            meter.onBytes(entry.name, committedBytes + bytes)
                        },
                    ).onSuccess { downloaded ->
                        withContext(Dispatchers.IO) {
                            if (targetFile.exists()) {
                                if (targetFile.isDirectory) targetFile.deleteRecursively() else targetFile.delete()
                            }
                            if (!downloaded.renameTo(targetFile)) {
                                downloaded.copyTo(targetFile, overwrite = true)
                                downloaded.delete()
                            }
                            if (entry.lastModified > 0L) runCatching { targetFile.setLastModified(entry.lastModified) }
                        }
                        committedBytes += maxOf(entry.sizeBytes.coerceAtLeast(0L), lastFileBytes)
                        meter.onFileCompleted(entry.name, committedBytes)
                        downloadedCount++
                        if (wasReplaced) replacedCount++
                    }.onFailure { err ->
                        withContext(Dispatchers.IO) { runCatching { tempFile.delete() } }
                        lastError = err.message ?: "Download failed"
                    }
                }
                _uiState.update {
                    it.copy(
                        isFtpBusy = false,
                        activeTransfer = null,
                        isTransferBackgrounded = false,
                        ftpError = if (downloadedCount == 0 && skippedCount == 0) lastError else null,
                        localFilesChangedNonce = if (downloadedCount > 0) System.nanoTime() else it.localFilesChangedNonce,
                    )
                }
                val msg = when {
                    downloadedCount == 1 && files.size == 1 && skippedCount == 0 -> {
                        val suffix = if (replacedCount > 0) " (overwritten)" else ""
                        "Downloaded \"${files.first().name}\" to Folio Downloads$suffix"
                    }
                    downloadedCount > 0 -> buildString {
                        append("Downloaded $downloadedCount file${if (downloadedCount == 1) "" else "s"} to Folio Downloads")
                        if (replacedCount > 0) append(" ($replacedCount overwritten)")
                        if (skippedCount > 0) append(", $skippedCount skipped")
                    }
                    skippedCount > 0 -> "Skipped $skippedCount conflicting file(s)"
                    lastError != null -> lastError
                    else -> null
                }
                if (msg != null) emitFeedback(msg)
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isFtpBusy = false,
                        activeTransfer = null,
                        isTransferBackgrounded = false,
                        activeConflict = null,
                    )
                }
            } finally {
                activeTransferJob = null
                FolioTransferService.stop(appContext)
            }
        }
    }

    fun uploadFtpUris(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.connectedFtpProfile == null) return
        if (activeTransferJob?.isActive == true) {
            emitFeedback("Another network transfer is already in progress")
            return
        }
        val remoteDir = _uiState.value.ftpCurrentPath
        val serverLabel = _uiState.value.connectedFtpProfile?.name?.ifBlank { "FTP Server" } ?: "FTP Server"
        activeTransferJob = viewModelScope.launch {
            val prepProgress = TransferProgressState(
                operationLabel = "Uploading",
                destinationName = serverLabel,
                currentFileName = "Preparing ${uris.size} file${if (uris.size == 1) "" else "s"}…",
                completedFiles = 0,
                totalFiles = uris.size,
                bytesTransferred = 0L,
                totalBytes = 0L,
                speedBytesPerSec = 0L,
                isPreparing = true,
            )
            _uiState.update {
                it.copy(
                    isFtpBusy = true,
                    ftpError = null,
                    activeTransfer = prepProgress,
                    isTransferBackgrounded = false,
                )
            }
            if (backgroundOpsEnabled) {
                FolioTransferService.startOrUpdate(appContext, prepProgress, ::cancelConflictTransfer)
            }
            try {
                data class PlannedUpload(val uri: Uri, val name: String, val size: Long, val lastMod: Long)
                val planned = withContext(Dispatchers.IO) {
                    uris.map { uri ->
                        PlannedUpload(
                            uri = uri,
                            name = resolveDisplayName(uri),
                            size = resolveUriSize(uri).coerceAtLeast(0L),
                            lastMod = resolveUriLastModified(uri),
                        )
                    }
                }
                val totalBytes = planned.sumOf { it.size }
                val meter = NetworkTransferMeter(
                    operationLabel = "Uploading",
                    destinationName = serverLabel,
                    totalFiles = planned.size,
                    totalBytes = totalBytes,
                )
                val session = NetworkConflictSession(
                    onPauseClock = meter::pauseClock,
                    onResumeClock = meter::resumeClock,
                )
                val remoteEntries = ftpManager.listDirectory(remoteDir).getOrNull()?.second
                    ?: _uiState.value.ftpEntries
                val existingByName = remoteEntries.associateBy { it.name }
                var committedBytes = 0L
                var uploaded = 0
                var replaced = 0
                var skipped = 0
                var lastError: String? = null

                for (item in planned) {
                    currentCoroutineContext().ensureActive()
                    val fileName = item.name
                    val existing = existingByName[fileName]
                    var isReplace = false
                    if (existing != null) {
                        val replace = session.shouldReplace(
                            fileName = fileName,
                            sourcePath = item.uri.toString(),
                            destPath = existing.fullPath,
                            sourceSizeBytes = item.size,
                            destSizeBytes = existing.sizeBytes,
                            sourceLastModified = item.lastMod,
                            destLastModified = existing.lastModified,
                            isDirectory = existing.isDirectory,
                        )
                        if (!replace) {
                            skipped++
                            committedBytes += item.size
                            meter.onFileCompleted(fileName, committedBytes)
                            continue
                        }
                        isReplace = true
                    }
                    meter.onFileStarted(fileName, committedBytes)
                    val stream = withContext(Dispatchers.IO) {
                        runCatching { appContext.contentResolver.openInputStream(item.uri) }.getOrNull()
                    }
                    if (stream == null) {
                        lastError = "Could not read $fileName"
                        continue
                    }
                    var lastFileBytes = 0L
                    val res = ftpManager.uploadStream(
                        remoteDirPath = remoteDir,
                        fileName = fileName,
                        input = stream,
                        onBytesProgress = { bytes ->
                            lastFileBytes = bytes
                            meter.onBytes(fileName, committedBytes + bytes)
                        },
                    )
                    res.onSuccess {
                        committedBytes += maxOf(item.size, lastFileBytes)
                        meter.onFileCompleted(fileName, committedBytes)
                        uploaded++
                        if (isReplace) replaced++
                    }.onFailure { lastError = it.message }
                }
                val msg = when {
                    uploaded > 0 -> buildString {
                        append("Uploaded $uploaded file${if (uploaded == 1) "" else "s"} to FTP")
                        if (replaced > 0) append(" ($replaced overwritten)")
                        if (skipped > 0) append(", $skipped skipped")
                    }
                    skipped > 0 -> "Skipped $skipped conflicting file(s)"
                    lastError != null -> lastError
                    else -> null
                }
                _uiState.update {
                    it.copy(
                        isFtpBusy = false,
                        activeTransfer = null,
                        isTransferBackgrounded = false,
                    )
                }
                if (msg != null) emitFeedback(msg)
                refreshFtp()
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isFtpBusy = false,
                        activeTransfer = null,
                        isTransferBackgrounded = false,
                        activeConflict = null,
                    )
                }
                refreshFtp()
            } finally {
                activeTransferJob = null
                FolioTransferService.stop(appContext)
            }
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
        deleteFtpEntries(listOf(entry))
    }

    fun deleteFtpEntries(entries: List<RemoteFileEntry>) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isFtpBusy = true, ftpError = null) }
            var deleted = 0
            var lastError: String? = null
            entries.forEach { entry ->
                ftpManager.deleteEntry(entry).onSuccess { deleted++ }.onFailure { err ->
                    lastError = err.message ?: "Delete failed"
                }
            }
            if (deleted > 0) {
                val msg = if (deleted == 1 && entries.size == 1) {
                    "Deleted \"${entries.first().name}\""
                } else {
                    "Deleted $deleted item(s)"
                }
                emitFeedback(msg)
                refreshFtp()
            } else {
                val msg = lastError ?: "Delete failed"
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
            appLogger.log(AppLogCategory.NETWORK, "Started LAN SMB/FTP subnet scan")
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
            val authMode = when {
                profile.guest -> "guest"
                profile.username.isBlank() -> "anonymous"
                profile.domain.isNotBlank() -> "domain-credentials"
                else -> "credentials"
            }
            appLogger.log(AppLogCategory.NETWORK, "SMB connecting (auth=$authMode)")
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
                    appLogger.log(AppLogCategory.NETWORK, "SMB connected (entries=${entries.size})")
                    emitFeedback("Connected to \\\\${profile.host}\\${profile.shareName}")
                }.onFailure { err ->
                    smbManager.disconnect()
                    val msg = SmbClientManager.formatSmbError(err, profile)
                    appLogger.logError(AppLogCategory.NETWORK, "SMB list failed", err)
                    _uiState.update { it.copy(isSmbBusy = false, smbError = msg) }
                    emitFeedback(msg)
                }
            }.onFailure { err ->
                val msg = SmbClientManager.formatSmbError(err, profile)
                appLogger.logError(AppLogCategory.NETWORK, "SMB connect failed (auth=$authMode)", err)
                _uiState.update { it.copy(isSmbBusy = false, smbError = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun disconnectSmb() {
        conflictDeferred?.cancel()
        conflictDeferred = null
        activeTransferJob?.cancel()
        activeTransferJob = null
        viewModelScope.launch {
            smbManager.disconnect()
            _uiState.update {
                it.copy(
                    connectedSmbProfile = null,
                    smbCurrentPath = "",
                    smbEntries = emptyList(),
                    isSmbBusy = false,
                    smbError = null,
                    activeConflict = null,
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
        downloadSmbFiles(listOf(entry))
    }

    fun downloadSmbFiles(entries: List<RemoteFileEntry>) {
        val files = entries.filterNot { it.isDirectory }
        if (files.isEmpty()) {
            emitFeedback("Select at least one file to download")
            return
        }
        if (activeTransferJob?.isActive == true) {
            emitFeedback("Another network transfer is already in progress")
            return
        }
        activeTransferJob = viewModelScope.launch {
            val totalBytes = files.sumOf { it.sizeBytes.coerceAtLeast(0L) }
            val prepProgress = TransferProgressState(
                operationLabel = "Downloading",
                destinationName = "Folio Downloads",
                currentFileName = files.first().name,
                completedFiles = 0,
                totalFiles = files.size,
                bytesTransferred = 0L,
                totalBytes = totalBytes,
                speedBytesPerSec = 0L,
                isPreparing = true,
            )
            _uiState.update {
                it.copy(
                    isSmbBusy = true,
                    smbError = null,
                    activeTransfer = prepProgress,
                    isTransferBackgrounded = false,
                )
            }
            if (backgroundOpsEnabled) {
                FolioTransferService.startOrUpdate(appContext, prepProgress, ::cancelConflictTransfer)
            }
            val meter = NetworkTransferMeter(
                operationLabel = "Downloading",
                destinationName = "Folio Downloads",
                totalFiles = files.size,
                totalBytes = totalBytes,
            )
            val session = NetworkConflictSession(
                onPauseClock = meter::pauseClock,
                onResumeClock = meter::resumeClock,
            )
            val baseDir = resolveDownloadsDir()
            var committedBytes = 0L
            var downloadedCount = 0
            var replacedCount = 0
            var skippedCount = 0
            var lastError: String? = null
            try {
                for (entry in files) {
                    currentCoroutineContext().ensureActive()
                    val targetFile = File(baseDir, entry.name)
                    var wasReplaced = false
                    if (targetFile.exists()) {
                        val replace = session.shouldReplace(
                            fileName = entry.name,
                            sourcePath = entry.fullPath,
                            destPath = targetFile.absolutePath,
                            sourceSizeBytes = entry.sizeBytes,
                            destSizeBytes = if (targetFile.isDirectory) 0L else targetFile.length(),
                            sourceLastModified = entry.lastModified,
                            destLastModified = targetFile.lastModified(),
                            isDirectory = targetFile.isDirectory,
                        )
                        if (!replace) {
                            skippedCount++
                            committedBytes += entry.sizeBytes.coerceAtLeast(0L)
                            meter.onFileCompleted(entry.name, committedBytes)
                            continue
                        }
                        wasReplaced = true
                    }
                    meter.onFileStarted(entry.name, committedBytes)
                    val tempFile = File(baseDir, ".folio_smb_${UUID.randomUUID().toString().take(8)}_${entry.name}")
                    var lastFileBytes = 0L
                    smbManager.downloadFile(
                        remotePath = entry.fullPath,
                        destinationFile = tempFile,
                        onBytesProgress = { bytes ->
                            lastFileBytes = bytes
                            meter.onBytes(entry.name, committedBytes + bytes)
                        },
                    ).onSuccess { downloaded ->
                        withContext(Dispatchers.IO) {
                            if (targetFile.exists()) {
                                if (targetFile.isDirectory) targetFile.deleteRecursively() else targetFile.delete()
                            }
                            if (!downloaded.renameTo(targetFile)) {
                                downloaded.copyTo(targetFile, overwrite = true)
                                downloaded.delete()
                            }
                            if (entry.lastModified > 0L) runCatching { targetFile.setLastModified(entry.lastModified) }
                        }
                        committedBytes += maxOf(entry.sizeBytes.coerceAtLeast(0L), lastFileBytes)
                        meter.onFileCompleted(entry.name, committedBytes)
                        downloadedCount++
                        if (wasReplaced) replacedCount++
                    }.onFailure { err ->
                        withContext(Dispatchers.IO) { runCatching { tempFile.delete() } }
                        lastError = err.message ?: "SMB download failed"
                    }
                }
                _uiState.update {
                    it.copy(
                        isSmbBusy = false,
                        activeTransfer = null,
                        isTransferBackgrounded = false,
                        smbError = if (downloadedCount == 0 && skippedCount == 0) lastError else null,
                        localFilesChangedNonce = if (downloadedCount > 0) System.nanoTime() else it.localFilesChangedNonce,
                    )
                }
                val msg = when {
                    downloadedCount == 1 && files.size == 1 && skippedCount == 0 -> {
                        val suffix = if (replacedCount > 0) " (overwritten)" else ""
                        "Downloaded \"${files.first().name}\" to Folio Downloads$suffix"
                    }
                    downloadedCount > 0 -> buildString {
                        append("Downloaded $downloadedCount file${if (downloadedCount == 1) "" else "s"} to Folio Downloads")
                        if (replacedCount > 0) append(" ($replacedCount overwritten)")
                        if (skippedCount > 0) append(", $skippedCount skipped")
                    }
                    skippedCount > 0 -> "Skipped $skippedCount conflicting file(s)"
                    lastError != null -> lastError
                    else -> null
                }
                if (msg != null) emitFeedback(msg)
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isSmbBusy = false,
                        activeTransfer = null,
                        isTransferBackgrounded = false,
                        activeConflict = null,
                    )
                }
            } finally {
                activeTransferJob = null
                FolioTransferService.stop(appContext)
            }
        }
    }

    fun uploadSmbUris(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.connectedSmbProfile == null) return
        if (activeTransferJob?.isActive == true) {
            emitFeedback("Another network transfer is already in progress")
            return
        }
        val remoteDir = _uiState.value.smbCurrentPath
        val shareLabel = _uiState.value.connectedSmbProfile?.name?.ifBlank { "SMB Share" } ?: "SMB Share"
        activeTransferJob = viewModelScope.launch {
            val prepProgress = TransferProgressState(
                operationLabel = "Uploading",
                destinationName = shareLabel,
                currentFileName = "Preparing ${uris.size} file${if (uris.size == 1) "" else "s"}…",
                completedFiles = 0,
                totalFiles = uris.size,
                bytesTransferred = 0L,
                totalBytes = 0L,
                speedBytesPerSec = 0L,
                isPreparing = true,
            )
            _uiState.update {
                it.copy(
                    isSmbBusy = true,
                    smbError = null,
                    activeTransfer = prepProgress,
                    isTransferBackgrounded = false,
                )
            }
            if (backgroundOpsEnabled) {
                FolioTransferService.startOrUpdate(appContext, prepProgress, ::cancelConflictTransfer)
            }
            try {
                data class PlannedUpload(val uri: Uri, val name: String, val size: Long, val lastMod: Long)
                val planned = withContext(Dispatchers.IO) {
                    uris.map { uri ->
                        PlannedUpload(
                            uri = uri,
                            name = resolveDisplayName(uri),
                            size = resolveUriSize(uri).coerceAtLeast(0L),
                            lastMod = resolveUriLastModified(uri),
                        )
                    }
                }
                val totalBytes = planned.sumOf { it.size }
                val meter = NetworkTransferMeter(
                    operationLabel = "Uploading",
                    destinationName = shareLabel,
                    totalFiles = planned.size,
                    totalBytes = totalBytes,
                )
                val session = NetworkConflictSession(
                    onPauseClock = meter::pauseClock,
                    onResumeClock = meter::resumeClock,
                )
                val remoteEntries = smbManager.listDirectory(remoteDir).getOrNull()?.second
                    ?: _uiState.value.smbEntries
                val existingByName = remoteEntries.associateBy { it.name.lowercase(Locale.ROOT) }
                var committedBytes = 0L
                var uploaded = 0
                var replaced = 0
                var skipped = 0
                var lastError: String? = null

                for (item in planned) {
                    currentCoroutineContext().ensureActive()
                    val fileName = item.name
                    val existing = existingByName[fileName.lowercase(Locale.ROOT)]
                    var isReplace = false
                    if (existing != null) {
                        val replace = session.shouldReplace(
                            fileName = fileName,
                            sourcePath = item.uri.toString(),
                            destPath = existing.fullPath,
                            sourceSizeBytes = item.size,
                            destSizeBytes = existing.sizeBytes,
                            sourceLastModified = item.lastMod,
                            destLastModified = existing.lastModified,
                            isDirectory = existing.isDirectory,
                        )
                        if (!replace) {
                            skipped++
                            committedBytes += item.size
                            meter.onFileCompleted(fileName, committedBytes)
                            continue
                        }
                        isReplace = true
                    }
                    meter.onFileStarted(fileName, committedBytes)
                    val stream = withContext(Dispatchers.IO) {
                        runCatching { appContext.contentResolver.openInputStream(item.uri) }.getOrNull()
                    }
                    if (stream == null) {
                        lastError = "Could not read $fileName"
                        continue
                    }
                    var lastFileBytes = 0L
                    val res = smbManager.uploadStream(
                        remoteDirPath = remoteDir,
                        fileName = fileName,
                        input = stream,
                        onBytesProgress = { bytes ->
                            lastFileBytes = bytes
                            meter.onBytes(fileName, committedBytes + bytes)
                        },
                    )
                    res.onSuccess {
                        committedBytes += maxOf(item.size, lastFileBytes)
                        meter.onFileCompleted(fileName, committedBytes)
                        uploaded++
                        if (isReplace) replaced++
                    }.onFailure { lastError = it.message }
                }
                val msg = when {
                    uploaded > 0 -> buildString {
                        append("Uploaded $uploaded file${if (uploaded == 1) "" else "s"} to SMB share")
                        if (replaced > 0) append(" ($replaced overwritten)")
                        if (skipped > 0) append(", $skipped skipped")
                    }
                    skipped > 0 -> "Skipped $skipped conflicting file(s)"
                    lastError != null -> lastError
                    else -> null
                }
                _uiState.update {
                    it.copy(
                        isSmbBusy = false,
                        activeTransfer = null,
                        isTransferBackgrounded = false,
                    )
                }
                if (msg != null) emitFeedback(msg)
                refreshSmb()
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isSmbBusy = false,
                        activeTransfer = null,
                        isTransferBackgrounded = false,
                        activeConflict = null,
                    )
                }
                refreshSmb()
            } finally {
                activeTransferJob = null
                FolioTransferService.stop(appContext)
            }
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
        deleteSmbEntries(listOf(entry))
    }

    fun deleteSmbEntries(entries: List<RemoteFileEntry>) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSmbBusy = true, smbError = null) }
            var deleted = 0
            var lastError: String? = null
            entries.forEach { entry ->
                smbManager.deleteEntry(entry).onSuccess { deleted++ }.onFailure { err ->
                    lastError = err.message ?: "SMB delete failed"
                }
            }
            if (deleted > 0) {
                val msg = if (deleted == 1 && entries.size == 1) {
                    "Deleted \"${entries.first().name}\""
                } else {
                    "Deleted $deleted item(s)"
                }
                emitFeedback(msg)
                refreshSmb()
            } else {
                val msg = lastError ?: "SMB delete failed"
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
                    "Wi-Fi Analyzer scan: rssi=${result.second.rssiDbm} dBm, aps=${result.third.size}, locPerm=${result.first}",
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
    // HELPERS
    // -------------------------------------------------------------------------

    private fun resolveDownloadsDir(): File {
        val baseDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "Folio Downloads",
        )
        baseDir.mkdirs()
        return baseDir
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

    private fun resolveUriSize(uri: Uri): Long {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0).coerceAtLeast(0L) else 0L
            }
        }.getOrNull() ?: 0L
    }

    private fun resolveUriLastModified(uri: Uri): Long {
        return runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0).coerceAtLeast(0L) else 0L
            }
        }.getOrNull() ?: 0L
    }

    override fun onCleared() {
        super.onCleared()
        conflictDeferred?.cancel()
        conflictDeferred = null
        activeTransferJob?.cancel()
        stopLiveWifiTicker()
        lanScanJob?.cancel()
        localHttpServer.stop()
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            runCatching { ftpManager.disconnect() }
            runCatching { smbManager.disconnect() }
        }
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
