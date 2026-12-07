package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppLogCategory
import com.example.data.AppLogLevel
import com.example.data.AppLogger
import com.example.model.ClipboardMode
import com.example.model.FileItem
import com.example.model.FileType
import com.example.model.TransferProgressState
import com.example.model.formatFileSize
import com.example.network.DriveAccountInfo
import com.example.network.DriveAuthOutcome
import com.example.network.DriveBreadcrumb
import com.example.network.DriveDiskEntry
import com.example.network.DriveSection
import com.example.network.DriveSortOption
import com.example.network.DriveStorageQuota
import com.example.network.DriveUnauthorizedException
import com.example.network.GoogleDriveAuthManager
import com.example.network.GoogleDriveDiskClient
import com.example.network.GoogleDriveShareHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

enum class DriveTransferDirection {
    SENT,
    IMPORTED,
}

data class DriveTransferRecord(
    val id: Long,
    val title: String,
    val subtitle: String,
    val direction: DriveTransferDirection,
    val timestampMs: Long,
)

data class DriveClipboard(
    val items: List<DriveDiskEntry>,
    val mode: ClipboardMode,
) {
    val totalBytes: Long
        get() = items.sumOf { if (it.isFolder) 0L else it.sizeBytes }
}

data class GoogleDriveUiState(
    // Online Storage Disk state (Google Drive REST API v3 via OAuth)
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false,
    val account: DriveAccountInfo = DriveAccountInfo(),
    val quota: DriveStorageQuota = DriveStorageQuota(),
    val activeSection: DriveSection = DriveSection.MY_DRIVE,
    val breadcrumbs: List<DriveBreadcrumb> = listOf(DriveBreadcrumb("root", "My Drive")),
    val entries: List<DriveDiskEntry> = emptyList(),
    val selectedEntryIds: Set<String> = emptySet(),
    val clipboard: DriveClipboard? = null,
    val searchQuery: String = "",
    val sortOption: DriveSortOption = DriveSortOption.NAME_ASC,
    val isLoadingList: Boolean = false,
    val transferProgress: Float? = null,
    val activeTransfer: TransferProgressState? = null,
    val pendingConsentRequest: IntentSenderRequest? = null,
    val previewReadyItem: Pair<Long, FileItem>? = null,
    // Shared busy/transfer/status fields
    val isDriveAppInstalled: Boolean = true,
    val isBusy: Boolean = false,
    val busyLabel: String? = null,
    val recentTransfers: List<DriveTransferRecord> = emptyList(),
    val error: String? = null,
    val isAuthConfigError: Boolean = false,
    val installedPackageName: String = "",
    val installedApkSha1: String = "",
    val feedbackMessage: Pair<Long, String>? = null,
    val localFilesChangedNonce: Long = 0L,
) {
    val currentFolderId: String
        get() = breadcrumbs.lastOrNull()?.id ?: "root"

    val currentFolderName: String
        get() = breadcrumbs.lastOrNull()?.name ?: activeSection.label

    val canNavigateUp: Boolean
        get() = breadcrumbs.size > 1

    val isMultiSelectMode: Boolean
        get() = selectedEntryIds.isNotEmpty()

    val selectedEntries: List<DriveDiskEntry>
        get() = entries.filter { it.id in selectedEntryIds }
}

/**
 * Manages Folio's mounted Google Drive Online Storage Disk (OAuth 2.0 + Drive REST API v3)
 * alongside optional Google Drive app handoff & SAF quick-import fallbacks.
 */
class GoogleDriveViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val appLogger = AppLogger.getInstance(appContext)
    private val authManager = GoogleDriveAuthManager(appContext)
    private val diskClient = GoogleDriveDiskClient()
    private var nextRecordId = 1L
    private var listJob: Job? = null
    private var searchDebounceJob: Job? = null
    private var activeTransferJob: Job? = null

    private val _uiState = MutableStateFlow(
        GoogleDriveUiState(
            isDriveAppInstalled = GoogleDriveShareHelper.isGoogleDriveAppInstalled(appContext),
            installedPackageName = authManager.installedPackageName(),
            installedApkSha1 = authManager.readInstalledApkSigningSha1().orEmpty(),
        )
    )
    val uiState: StateFlow<GoogleDriveUiState> = _uiState.asStateFlow()

    init {
        if (authManager.wasPreviouslyConnected()) {
            trySilentReconnect()
        }
    }

    // -------------------------------------------------------------------------
    // 1. OAUTH MOUNT / DISCONNECT
    // -------------------------------------------------------------------------

    private fun trySilentReconnect() {
        viewModelScope.launch {
            _uiState.update { it.copy(isConnecting = true) }
            when (val outcome = authManager.requestAuthorization()) {
                is DriveAuthOutcome.Authorized -> {
                    onAuthorizedTokenReady(outcome.accessToken, silent = true)
                }
                else -> {
                    // Wait for explicit user tap before launching interactive consent dialog
                    _uiState.update { it.copy(isConnecting = false, isConnected = false) }
                }
            }
        }
    }

    fun connectDriveDisk() {
        if (_uiState.value.isConnecting) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isConnecting = true,
                    error = null,
                    isAuthConfigError = false,
                )
            }
            when (val outcome = authManager.requestAuthorization()) {
                is DriveAuthOutcome.Authorized -> {
                    onAuthorizedTokenReady(outcome.accessToken, silent = false)
                }
                is DriveAuthOutcome.NeedsResolution -> {
                    _uiState.update {
                        it.copy(
                            isConnecting = false,
                            pendingConsentRequest = outcome.intentSenderRequest,
                        )
                    }
                }
                is DriveAuthOutcome.Failure -> {
                    appLogger.log(AppLogCategory.DRIVE, "Drive auth failed: ${outcome.message}", level = AppLogLevel.ERROR)
                    _uiState.update {
                        it.copy(
                            isConnecting = false,
                            isConnected = false,
                            error = outcome.message,
                            isAuthConfigError = outcome.isConfigError,
                        )
                    }
                    notify(outcome.message)
                }
            }
        }
    }

    fun consumePendingConsent() {
        _uiState.update { it.copy(pendingConsentRequest = null) }
    }

    fun onConsentActivityResult(data: Intent?) {
        _uiState.update { it.copy(pendingConsentRequest = null, isConnecting = true, error = null) }
        when (val outcome = authManager.handleAuthorizationResultIntent(data)) {
            is DriveAuthOutcome.Authorized -> {
                viewModelScope.launch {
                    onAuthorizedTokenReady(outcome.accessToken, silent = false)
                }
            }
            is DriveAuthOutcome.NeedsResolution -> {
                _uiState.update {
                    it.copy(isConnecting = false, pendingConsentRequest = outcome.intentSenderRequest)
                }
            }
            is DriveAuthOutcome.Failure -> {
                appLogger.log(AppLogCategory.DRIVE, "Drive consent failed: ${outcome.message}", level = AppLogLevel.ERROR)
                _uiState.update {
                    it.copy(
                        isConnecting = false,
                        isConnected = false,
                        error = outcome.message,
                        isAuthConfigError = outcome.isConfigError,
                    )
                }
                notify(outcome.message)
            }
        }
    }

    private suspend fun onAuthorizedTokenReady(token: String, silent: Boolean) {
        try {
            val (account, quota) = diskClient.fetchAccountAndQuota(token)
            val section = _uiState.value.activeSection
            val folderId = _uiState.value.currentFolderId
            val entries = diskClient.listFiles(
                accessToken = token,
                folderId = folderId,
                section = section,
                searchQuery = _uiState.value.searchQuery,
                sortOption = _uiState.value.sortOption,
            )
            _uiState.update {
                it.copy(
                    isConnected = true,
                    isConnecting = false,
                    isLoadingList = false,
                    account = account,
                    quota = quota,
                    entries = entries,
                    error = null,
                    isAuthConfigError = false,
                )
            }
            appLogger.log(
                AppLogCategory.DRIVE,
                "Mounted Google Drive online disk (${account.emailAddress.ifBlank { account.displayName }}, ${formatFileSize(quota.freeBytes)} free)",
            )
            if (!silent) {
                notify("Google Drive mounted as online disk")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Exception) {
            val msg = err.localizedMessage ?: "Connected to Google, but failed to load Drive files."
            appLogger.log(AppLogCategory.DRIVE, "Drive mount load failed: $msg", level = AppLogLevel.ERROR)
            _uiState.update {
                it.copy(
                    isConnecting = false,
                    isLoadingList = false,
                    error = msg,
                )
            }
            if (!silent) notify(msg)
        }
    }

    fun disconnectDriveDisk() {
        listJob?.cancel()
        searchDebounceJob?.cancel()
        activeTransferJob?.cancel()
        activeTransferJob = null
        val tokenToRevoke = authManager.currentAccessToken()
        authManager.clearSession()
        _uiState.update {
            it.copy(
                isConnected = false,
                isConnecting = false,
                isLoadingList = false,
                isBusy = false,
                busyLabel = null,
                transferProgress = null,
                activeTransfer = null,
                account = DriveAccountInfo(),
                quota = DriveStorageQuota(),
                activeSection = DriveSection.MY_DRIVE,
                breadcrumbs = listOf(DriveBreadcrumb("root", "My Drive")),
                entries = emptyList(),
                selectedEntryIds = emptySet(),
                clipboard = null,
                searchQuery = "",
                error = null,
                isAuthConfigError = false,
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            if (!tokenToRevoke.isNullOrBlank()) {
                diskClient.revokeAccessToken(tokenToRevoke)
            }
            runCatching { drivePreviewCacheDir().deleteRecursively() }
        }
        appLogger.log(AppLogCategory.DRIVE, "Disconnected Google Drive online disk")
        notify("Google Drive disk disconnected")
    }

    // -------------------------------------------------------------------------
    // 2. ONLINE DISK BROWSING, SEARCH & SORT
    // -------------------------------------------------------------------------

    fun refreshCurrentFolder(refreshQuota: Boolean = true) {
        if (!_uiState.value.isConnected) return
        listJob?.cancel()
        listJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingList = true, error = null) }
            runWithToken(
                onError = { msg ->
                    _uiState.update { it.copy(isLoadingList = false, error = msg) }
                },
            ) { token ->
                val st = _uiState.value
                val entries = diskClient.listFiles(
                    accessToken = token,
                    folderId = st.currentFolderId,
                    section = st.activeSection,
                    searchQuery = st.searchQuery,
                    sortOption = st.sortOption,
                )
                val refreshedQuota = if (refreshQuota) {
                    runCatching { diskClient.fetchAccountAndQuota(token) }.getOrNull()
                } else {
                    null
                }
                _uiState.update { cur ->
                    cur.copy(
                        isLoadingList = false,
                        entries = entries,
                        account = refreshedQuota?.first ?: cur.account,
                        quota = refreshedQuota?.second ?: cur.quota,
                        error = null,
                    )
                }
            }
        }
    }

    fun selectSection(section: DriveSection) {
        _uiState.update {
            it.copy(
                activeSection = section,
                breadcrumbs = listOf(DriveBreadcrumb("root", section.label)),
                selectedEntryIds = emptySet(),
                searchQuery = "",
                error = null,
            )
        }
        refreshCurrentFolder(refreshQuota = false)
    }

    fun openFolder(entry: DriveDiskEntry) {
        if (!entry.isFolder) return
        _uiState.update { st ->
            val updatedCrumbs = if (st.breadcrumbs.any { it.id == entry.id }) {
                st.breadcrumbs.takeWhile { it.id != entry.id } + DriveBreadcrumb(entry.id, entry.name)
            } else {
                st.breadcrumbs + DriveBreadcrumb(entry.id, entry.name)
            }
            st.copy(
                breadcrumbs = updatedCrumbs,
                selectedEntryIds = emptySet(),
                searchQuery = "",
                error = null,
            )
        }
        refreshCurrentFolder(refreshQuota = false)
    }

    fun navigateBreadcrumb(index: Int) {
        val crumbs = _uiState.value.breadcrumbs
        if (index !in crumbs.indices) return
        _uiState.update {
            it.copy(
                breadcrumbs = crumbs.take(index + 1),
                selectedEntryIds = emptySet(),
                searchQuery = "",
                error = null,
            )
        }
        refreshCurrentFolder(refreshQuota = false)
    }

    fun navigateUp(): Boolean {
        val crumbs = _uiState.value.breadcrumbs
        if (crumbs.size <= 1) return false
        navigateBreadcrumb(crumbs.lastIndex - 1)
        return true
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query, selectedEntryIds = emptySet()) }
        searchDebounceJob?.cancel()
        searchDebounceJob = viewModelScope.launch {
            delay(320L)
            refreshCurrentFolder(refreshQuota = false)
        }
    }

    fun setSortOption(option: DriveSortOption) {
        if (_uiState.value.sortOption == option) return
        _uiState.update { it.copy(sortOption = option) }
        refreshCurrentFolder(refreshQuota = false)
    }

    // -------------------------------------------------------------------------
    // 2B. SELECTION & CROSS-STORAGE CLIPBOARD (DRIVE <-> LOCAL & DRIVE <-> DRIVE)
    // -------------------------------------------------------------------------

    fun toggleEntrySelection(entryId: String) {
        _uiState.update { st ->
            val next = st.selectedEntryIds.toMutableSet()
            if (!next.add(entryId)) {
                next.remove(entryId)
            }
            st.copy(selectedEntryIds = next)
        }
    }

    fun selectAllEntries() {
        _uiState.update { st ->
            st.copy(selectedEntryIds = st.entries.map { it.id }.toSet())
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedEntryIds = emptySet()) }
    }

    fun stageDriveClipboard(items: List<DriveDiskEntry>, mode: ClipboardMode) {
        val valid = items.filterNot { it.trashed }
        if (valid.isEmpty()) return
        _uiState.update {
            it.copy(
                clipboard = DriveClipboard(items = valid, mode = mode),
                selectedEntryIds = emptySet(),
            )
        }
        val verb = if (mode == ClipboardMode.CUT) "Cut" else "Copied"
        val label = if (valid.size == 1) "\"${valid.first().name}\"" else "${valid.size} items"
        notify("$verb $label from Google Drive — open any local or Drive folder and tap Paste")
    }

    fun clearDriveClipboard() {
        _uiState.update { it.copy(clipboard = null) }
    }

    fun pasteDriveClipboardToLocal(destinationDirPath: String) {
        val clip = _uiState.value.clipboard ?: return
        downloadEntriesToLocal(
            entries = clip.items,
            destinationDirPath = destinationDirPath,
            moveFromDrive = clip.mode == ClipboardMode.CUT,
            clearClipboardOnSuccess = true,
        )
    }

    fun pasteDriveClipboardInDrive() {
        val clip = _uiState.value.clipboard ?: return
        if (!_uiState.value.isConnected || _uiState.value.isBusy) return
        if (_uiState.value.activeSection == DriveSection.TRASH) {
            notify("Cannot paste into Google Drive Trash")
            return
        }
        val targetFolderId = resolveUploadParentId()
        val targetFolderLabel = _uiState.value.currentFolderName
        val isCut = clip.mode == ClipboardMode.CUT

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyLabel = if (isCut) {
                        "Moving ${clip.items.size} item(s) to $targetFolderLabel…"
                    } else {
                        "Copying ${clip.items.size} item(s) to $targetFolderLabel…"
                    },
                    transferProgress = null,
                    error = null,
                )
            }
            runWithToken(
                onError = { msg ->
                    _uiState.update { it.copy(isBusy = false, busyLabel = null, transferProgress = null, error = msg) }
                    notify(msg)
                },
            ) { token ->
                var processedCount = 0

                suspend fun copyRecursivelyInDrive(entry: DriveDiskEntry, destParentId: String) {
                    if (entry.isFolder) {
                        require(entry.id != destParentId) { "Cannot copy folder \"${entry.name}\" into itself." }
                        _uiState.update { it.copy(busyLabel = "Creating folder \"${entry.name}\"…") }
                        val created = diskClient.createFolder(token, destParentId, entry.name)
                        processedCount++
                        val children = diskClient.listFolderChildren(token, entry.id)
                        for (child in children) {
                            copyRecursivelyInDrive(child, created.id)
                        }
                    } else {
                        _uiState.update { it.copy(busyLabel = "Copying \"${entry.name}\"…") }
                        diskClient.copyFile(token, entry.id, destParentId)
                        processedCount++
                    }
                }

                clip.items.forEach { entry ->
                    if (isCut) {
                        if (entry.id == targetFolderId) {
                            error("Cannot move \"${entry.name}\" into itself.")
                        }
                        if (entry.parentId != targetFolderId) {
                            _uiState.update { it.copy(busyLabel = "Moving \"${entry.name}\"…") }
                            diskClient.moveFile(token, entry.id, entry.parentId, targetFolderId)
                        }
                        processedCount++
                    } else {
                        copyRecursivelyInDrive(entry, targetFolderId)
                    }
                }

                val summary = if (isCut) {
                    if (clip.items.size == 1) "Moved \"${clip.items.first().name}\" to $targetFolderLabel"
                    else "Moved $processedCount items to $targetFolderLabel"
                } else {
                    if (clip.items.size == 1 && !clip.items.first().isFolder) "Copied \"${clip.items.first().name}\" to $targetFolderLabel"
                    else "Copied $processedCount item(s) to $targetFolderLabel"
                }
                appLogger.log(AppLogCategory.DRIVE, summary)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
                        clipboard = null,
                    )
                }
                notify(summary)
                refreshCurrentFolder(refreshQuota = !isCut)
            }
        }
    }

    // -------------------------------------------------------------------------
    // 3. ONLINE DISK FILE OPERATIONS (CREATE, UPLOAD, DOWNLOAD, PREVIEW, EDIT)
    // -------------------------------------------------------------------------

    fun cancelActiveTransfer() {
        val job = activeTransferJob ?: return
        activeTransferJob = null
        job.cancel()
        _uiState.update {
            it.copy(
                isBusy = false,
                busyLabel = null,
                transferProgress = null,
                activeTransfer = null,
            )
        }
        appLogger.log(AppLogCategory.DRIVE, "Cancelled Google Drive transfer")
        notify("Google Drive transfer cancelled")
    }

    fun createFolder(folderName: String) {
        val trimmed = folderName.trim()
        if (trimmed.isEmpty() || _uiState.value.isBusy) return
        val parentId = resolveUploadParentId()

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyLabel = "Creating folder \"$trimmed\"…", transferProgress = null, error = null) }
            runWithToken(
                onError = { msg ->
                    _uiState.update { it.copy(isBusy = false, busyLabel = null, error = msg) }
                    notify(msg)
                },
            ) { token ->
                diskClient.createFolder(token, parentId, trimmed)
                appLogger.log(AppLogCategory.DRIVE, "Created Google Drive folder \"$trimmed\"")
                _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                notify("Created folder \"$trimmed\" on Google Drive")
                refreshCurrentFolder(refreshQuota = false)
            }
        }
    }

    fun createTextFile(fileName: String, content: String) {
        val trimmed = fileName.trim()
        if (trimmed.isEmpty() || _uiState.value.isBusy) return
        val parentId = resolveUploadParentId()
        val payload = content.toByteArray(Charsets.UTF_8)
        val mime = guessMimeType(trimmed).let {
            if (it == "application/octet-stream") "text/plain" else it
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyLabel = "Creating \"$trimmed\"…", transferProgress = null, error = null) }
            runWithToken(
                onError = { msg ->
                    _uiState.update { it.copy(isBusy = false, busyLabel = null, error = msg) }
                    notify(msg)
                },
            ) { token ->
                ByteArrayInputStream(payload).use { stream ->
                    diskClient.uploadFile(
                        accessToken = token,
                        parentId = parentId,
                        fileName = trimmed,
                        mimeType = mime,
                        sizeBytes = payload.size.toLong(),
                        inputStream = stream,
                    )
                }
                appLogger.log(AppLogCategory.DRIVE, "Created Google Drive file \"$trimmed\"")
                _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                notify("Created \"$trimmed\" on Google Drive")
                refreshCurrentFolder(refreshQuota = true)
            }
        }
    }

    fun uploadPickedUrisToDisk(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.isBusy) return
        val targetFolderId = resolveUploadParentId()
        val targetFolderLabel = _uiState.value.currentFolderName

        activeTransferJob = viewModelScope.launch {
            try {
                _uiState.update {
                    it.copy(
                        isBusy = true,
                        busyLabel = "Preparing ${uris.size} file${if (uris.size == 1) "" else "s"} for Google Drive…",
                        transferProgress = 0f,
                        activeTransfer = TransferProgressState(
                            operationLabel = "Uploading",
                            destinationName = targetFolderLabel,
                            currentFileName = "Preparing upload…",
                            completedFiles = 0,
                            totalFiles = uris.size,
                            bytesTransferred = 0L,
                            totalBytes = 0L,
                            speedBytesPerSec = 0L,
                            isPreparing = true,
                        ),
                        error = null,
                    )
                }
                runWithToken(
                    onError = { msg ->
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                busyLabel = null,
                                transferProgress = null,
                                activeTransfer = null,
                                error = msg,
                            )
                        }
                        notify(msg)
                    },
                ) { token ->
                    data class PickedMeta(val uri: Uri, val name: String, val size: Long, val mime: String)
                    val planned = withContext(Dispatchers.IO) {
                        uris.map { uri ->
                            val name = queryDisplayName(uri) ?: "upload_${System.currentTimeMillis()}"
                            val size = queryFileSize(uri)
                            val mime = appContext.contentResolver.getType(uri) ?: guessMimeType(name)
                            PickedMeta(uri, name, size, mime)
                        }
                    }
                    val totalBytes = planned.sumOf { it.size.coerceAtLeast(0L) }
                    val meter = DriveTransferMeter(
                        operationLabel = "Uploading",
                        destinationName = targetFolderLabel,
                        totalFiles = planned.size,
                        totalBytes = totalBytes,
                    )
                    var committedBytes = 0L
                    val uploadedNames = mutableListOf<String>()

                    planned.forEach { item ->
                        meter.onFileStarted(item.name, committedBytes)
                        var lastFileBytes = 0L
                        val input = appContext.contentResolver.openInputStream(item.uri)
                            ?: error("Could not read \"${item.name}\"")
                        input.use { stream ->
                            diskClient.uploadFile(
                                accessToken = token,
                                parentId = targetFolderId,
                                fileName = item.name,
                                mimeType = item.mime,
                                sizeBytes = item.size,
                                inputStream = stream,
                                onBytesProgress = { fileBytes ->
                                    lastFileBytes = fileBytes
                                    meter.onBytes(item.name, committedBytes + fileBytes)
                                },
                            )
                        }
                        committedBytes += if (item.size > 0L) item.size else lastFileBytes
                        meter.onFileCompleted(item.name, committedBytes)
                        uploadedNames.add(item.name)
                    }

                    val summary = if (uploadedNames.size == 1) {
                        "Uploaded \"${uploadedNames.first()}\" to $targetFolderLabel"
                    } else {
                        "Uploaded ${uploadedNames.size} files to $targetFolderLabel"
                    }
                    recordTransfer(
                        title = if (uploadedNames.size == 1) "Uploaded \"${uploadedNames.first()}\"" else "Uploaded ${uploadedNames.size} files",
                        subtitle = "Saved to Drive · $targetFolderLabel",
                        direction = DriveTransferDirection.SENT,
                    )
                    appLogger.log(AppLogCategory.DRIVE, summary)
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            transferProgress = null,
                            activeTransfer = null,
                        )
                    }
                    notify(summary)
                    refreshCurrentFolder(refreshQuota = true)
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
                        activeTransfer = null,
                    )
                }
            } finally {
                activeTransferJob = null
            }
        }
    }

    /**
     * Uploads (or moves, when [deleteLocalAfterUpload] is true) local files or entire local folder
     * trees straight into the mounted Google Drive online disk using chunked resumable uploads
     * with live byte/speed progress reporting and automatic retry on transient network drops.
     * Local source files are only deleted after their cloud upload completes with zero errors.
     */
    fun uploadLocalFileItemsToDisk(
        items: List<FileItem>,
        deleteLocalAfterUpload: Boolean = false,
        onFinished: (() -> Unit)? = null,
    ) {
        val localFiles = items.map { File(it.path) }.filter { it.exists() }
        if (localFiles.isEmpty() || _uiState.value.isBusy) return
        if (!_uiState.value.isConnected) {
            notify("Connect Google Drive first to transfer files to your cloud disk.")
            return
        }
        val targetFolderId = resolveUploadParentId()
        val targetFolderLabel = _uiState.value.currentFolderName
        val opLabel = if (deleteLocalAfterUpload) "Moving" else "Uploading"

        activeTransferJob = viewModelScope.launch {
            try {
                _uiState.update {
                    it.copy(
                        isBusy = true,
                        busyLabel = "Preparing $opLabel to $targetFolderLabel…",
                        transferProgress = 0f,
                        activeTransfer = TransferProgressState(
                            operationLabel = opLabel,
                            destinationName = targetFolderLabel,
                            currentFileName = localFiles.first().name,
                            completedFiles = 0,
                            totalFiles = localFiles.size,
                            bytesTransferred = 0L,
                            totalBytes = 0L,
                            speedBytesPerSec = 0L,
                            isPreparing = true,
                        ),
                        error = null,
                    )
                }
                runWithToken(
                    onError = { msg ->
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                busyLabel = null,
                                transferProgress = null,
                                activeTransfer = null,
                                error = msg,
                            )
                        }
                        notify(msg)
                    },
                ) { token ->
                    val (plannedFileCount, plannedTotalBytes) = withContext(Dispatchers.IO) {
                        var filesCount = 0
                        var bytesSum = 0L
                        fun scan(f: File) {
                            if (f.isDirectory) {
                                f.listFiles().orEmpty().forEach { scan(it) }
                            } else if (f.isFile) {
                                filesCount++
                                bytesSum += f.length().coerceAtLeast(0L)
                            }
                        }
                        localFiles.forEach { scan(it) }
                        filesCount to bytesSum
                    }

                    val meter = DriveTransferMeter(
                        operationLabel = opLabel,
                        destinationName = targetFolderLabel,
                        totalFiles = plannedFileCount.coerceAtLeast(1),
                        totalBytes = plannedTotalBytes,
                    )
                    var committedBytes = 0L
                    var uploadedFileCount = 0
                    var createdFolderCount = 0
                    var localRemoved = false

                    suspend fun uploadRecursively(file: File, parentDriveId: String) {
                        if (file.isDirectory) {
                            meter.onStatusOnly("Creating folder \"${file.name}\"…", committedBytes)
                            val created = diskClient.createFolder(token, parentDriveId, file.name)
                            createdFolderCount++
                            file.listFiles().orEmpty().sortedBy { it.name.lowercase(Locale.US) }.forEach { child ->
                                uploadRecursively(child, created.id)
                            }
                        } else if (file.isFile) {
                            val fileLen = file.length().coerceAtLeast(0L)
                            meter.onFileStarted(file.name, committedBytes)
                            diskClient.uploadLocalFile(
                                accessToken = token,
                                parentId = parentDriveId,
                                file = file,
                                mimeType = guessMimeType(file.name),
                                onBytesProgress = { fileBytes ->
                                    meter.onBytes(file.name, committedBytes + fileBytes)
                                },
                            )
                            committedBytes += fileLen
                            uploadedFileCount++
                            meter.onFileCompleted(file.name, committedBytes)
                        }
                    }

                    localFiles.forEach { file ->
                        uploadRecursively(file, targetFolderId)
                        if (deleteLocalAfterUpload) {
                            withContext(Dispatchers.IO) {
                                if (file.deleteRecursively()) {
                                    localRemoved = true
                                }
                            }
                        }
                    }

                    val verb = if (deleteLocalAfterUpload) "Moved" else "Uploaded"
                    val summary = when {
                        createdFolderCount > 0 -> "$verb $uploadedFileCount file(s) & $createdFolderCount folder(s) to $targetFolderLabel"
                        uploadedFileCount == 1 -> "$verb \"${localFiles.first().name}\" to $targetFolderLabel"
                        else -> "$verb $uploadedFileCount files to $targetFolderLabel"
                    }
                    recordTransfer(
                        title = summary,
                        subtitle = if (deleteLocalAfterUpload) {
                            "Moved from local storage to Google Drive"
                        } else {
                            "Direct upload to mounted Google Drive disk"
                        },
                        direction = DriveTransferDirection.SENT,
                    )
                    appLogger.log(AppLogCategory.DRIVE, summary)
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            transferProgress = null,
                            activeTransfer = null,
                            localFilesChangedNonce = if (localRemoved) it.localFilesChangedNonce + 1L else it.localFilesChangedNonce,
                        )
                    }
                    notify(summary)
                    onFinished?.invoke()
                    refreshCurrentFolder(refreshQuota = true)
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
                        activeTransfer = null,
                    )
                }
            } finally {
                activeTransferJob = null
            }
        }
    }

    fun downloadEntryToLocal(
        entry: DriveDiskEntry,
        destinationDirPath: String,
        moveFromDrive: Boolean = false,
    ) {
        downloadEntriesToLocal(
            entries = listOf(entry),
            destinationDirPath = destinationDirPath,
            moveFromDrive = moveFromDrive,
            clearClipboardOnSuccess = false,
        )
    }

    private sealed interface PlannedDownloadNode {
        data class FileNode(val entry: DriveDiskEntry) : PlannedDownloadNode
        data class FolderNode(val entry: DriveDiskEntry, val children: List<PlannedDownloadNode>) : PlannedDownloadNode
    }

    /**
     * Downloads (or moves, when [moveFromDrive] is true) one or more Google Drive files or entire
     * folder trees into [destinationDirPath] with Range-resumable streaming and live size/speed
     * progress tracking. When [moveFromDrive] is enabled, each Drive source item is moved to Drive
     * Trash only after its local copy finishes cleanly.
     */
    fun downloadEntriesToLocal(
        entries: List<DriveDiskEntry>,
        destinationDirPath: String,
        moveFromDrive: Boolean = false,
        clearClipboardOnSuccess: Boolean = false,
    ) {
        val valid = entries.filterNot { it.trashed }
        if (valid.isEmpty() || _uiState.value.isBusy) return
        val opLabel = if (moveFromDrive) "Moving" else "Downloading"

        activeTransferJob = viewModelScope.launch {
            try {
                val destDir = withContext(Dispatchers.IO) { resolveWritableDestinationDir(destinationDirPath) }
                val destLabel = when (destDir.absolutePath.trimEnd('/')) {
                    "/storage/emulated/0", "/sdcard" -> "Internal Storage"
                    else -> destDir.name.ifBlank { "Internal Storage" }
                }
                _uiState.update {
                    it.copy(
                        isBusy = true,
                        busyLabel = "Preparing $opLabel to $destLabel…",
                        transferProgress = 0f,
                        activeTransfer = TransferProgressState(
                            operationLabel = opLabel,
                            destinationName = destLabel,
                            currentFileName = valid.first().name,
                            completedFiles = 0,
                            totalFiles = valid.size,
                            bytesTransferred = 0L,
                            totalBytes = 0L,
                            speedBytesPerSec = 0L,
                            isPreparing = true,
                        ),
                        error = null,
                    )
                }
                runWithToken(
                    onError = { msg ->
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                busyLabel = null,
                                transferProgress = null,
                                activeTransfer = null,
                                error = msg,
                            )
                        }
                        notify(msg)
                    },
                ) { token ->
                    var plannedFiles = 0
                    var plannedBytes = 0L

                    suspend fun buildPlan(entry: DriveDiskEntry): PlannedDownloadNode {
                        return if (entry.isFolder) {
                            val children = diskClient.listFolderChildren(token, entry.id)
                            PlannedDownloadNode.FolderNode(entry, children.map { buildPlan(it) })
                        } else {
                            plannedFiles++
                            plannedBytes += entry.sizeBytes.coerceAtLeast(0L)
                            PlannedDownloadNode.FileNode(entry)
                        }
                    }

                    val plannedNodes = valid.map { buildPlan(it) }
                    val meter = DriveTransferMeter(
                        operationLabel = opLabel,
                        destinationName = destLabel,
                        totalFiles = plannedFiles.coerceAtLeast(1),
                        totalBytes = plannedBytes,
                    )

                    var committedBytes = 0L
                    var downloadedFileCount = 0
                    var createdFolderCount = 0
                    var lastSavedName = valid.first().name

                    suspend fun executeNode(node: PlannedDownloadNode, targetLocalDir: File) {
                        when (node) {
                            is PlannedDownloadNode.FolderNode -> {
                                val safeName = node.entry.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "Drive Folder" }
                                val subDir = withContext(Dispatchers.IO) {
                                    resolveUniqueDirectory(targetLocalDir, safeName).also { it.mkdirs() }
                                }
                                createdFolderCount++
                                lastSavedName = subDir.name
                                meter.onStatusOnly("Creating folder \"${node.entry.name}\"…", committedBytes)
                                for (child in node.children) {
                                    executeNode(child, subDir)
                                }
                            }
                            is PlannedDownloadNode.FileNode -> {
                                val entry = node.entry
                                meter.onFileStarted(entry.name, committedBytes)
                                val savedFile = diskClient.downloadFileToDir(
                                    accessToken = token,
                                    entry = entry,
                                    destDir = targetLocalDir,
                                    overwrite = false,
                                    onBytesProgress = { fileBytes ->
                                        meter.onBytes(entry.name, committedBytes + fileBytes)
                                    },
                                )
                                committedBytes += maxOf(entry.sizeBytes.coerceAtLeast(0L), savedFile.length())
                                downloadedFileCount++
                                lastSavedName = savedFile.name
                                meter.onFileCompleted(entry.name, committedBytes)
                            }
                        }
                    }

                    plannedNodes.forEachIndexed { idx, node ->
                        executeNode(node, destDir)
                        if (moveFromDrive) {
                            diskClient.setTrashed(token, valid[idx].id, trashed = true)
                        }
                    }

                    val verb = if (moveFromDrive) "Moved" else "Downloaded"
                    val summary = when {
                        createdFolderCount > 0 -> "$verb $downloadedFileCount file(s) & $createdFolderCount folder(s) to $destLabel"
                        downloadedFileCount == 1 -> "$verb \"$lastSavedName\" to $destLabel"
                        else -> "$verb $downloadedFileCount files to $destLabel"
                    }
                    recordTransfer(
                        title = summary,
                        subtitle = if (moveFromDrive) "Moved from Drive to $destLabel" else "Saved to $destLabel",
                        direction = DriveTransferDirection.IMPORTED,
                    )
                    appLogger.log(AppLogCategory.DRIVE, summary)
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            transferProgress = null,
                            activeTransfer = null,
                            selectedEntryIds = emptySet(),
                            clipboard = if (clearClipboardOnSuccess) null else it.clipboard,
                            localFilesChangedNonce = it.localFilesChangedNonce + 1L,
                        )
                    }
                    notify(summary)
                    if (moveFromDrive) {
                        refreshCurrentFolder(refreshQuota = true)
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
                        activeTransfer = null,
                    )
                }
            } finally {
                activeTransferJob = null
            }
        }
    }

    /**
     * Streams a file from Google Drive into Folio's secure preview cache and triggers Folio's
     * built-in file viewer so users can view images, PDFs, code, audio, video, or archives on demand.
     */
    fun openEntryInFolioViewer(entry: DriveDiskEntry) {
        if (entry.isFolder) {
            openFolder(entry)
            return
        }
        if (_uiState.value.isBusy) return
        activeTransferJob = viewModelScope.launch {
            try {
                val meter = DriveTransferMeter(
                    operationLabel = "Opening",
                    destinationName = "Folio Viewer",
                    totalFiles = 1,
                    totalBytes = entry.sizeBytes.coerceAtLeast(0L),
                )
                _uiState.update {
                    it.copy(
                        isBusy = true,
                        busyLabel = "Opening \"${entry.name}\" from Google Drive…",
                        transferProgress = 0f,
                        error = null,
                    )
                }
                meter.onFileStarted(entry.name, 0L)
                runWithToken(
                    onError = { msg ->
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                busyLabel = null,
                                transferProgress = null,
                                activeTransfer = null,
                                error = msg,
                            )
                        }
                        notify(msg)
                    },
                ) { token ->
                    val cacheDir = drivePreviewCacheDir()
                    val cachedFile = diskClient.downloadFileToDir(
                        accessToken = token,
                        entry = entry,
                        destDir = cacheDir,
                        overwrite = true,
                        onBytesProgress = { bytes ->
                            meter.onBytes(entry.name, bytes)
                        },
                    )
                    meter.onFileCompleted(entry.name, maxOf(entry.sizeBytes, cachedFile.length()))
                    val fileItem = FileItem(
                        path = cachedFile.absolutePath,
                        relativePath = "Google Drive/${cachedFile.name}",
                        name = cachedFile.name,
                        isDirectory = false,
                        sizeBytes = cachedFile.length(),
                        lastModified = entry.modifiedTimeMs.takeIf { it > 0L } ?: cachedFile.lastModified(),
                        type = resolveLocalFileType(cachedFile.name, entry.fileType),
                        childCount = 0,
                    )
                    appLogger.log(AppLogCategory.DRIVE, "Opened \"${entry.name}\" from Google Drive in Folio viewer")
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            transferProgress = null,
                            activeTransfer = null,
                            previewReadyItem = System.nanoTime() to fileItem,
                        )
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
                        activeTransfer = null,
                    )
                }
            } finally {
                activeTransferJob = null
            }
        }
    }

    private inner class DriveTransferMeter(
        private val operationLabel: String,
        private val destinationName: String,
        private val totalFiles: Int,
        private val totalBytes: Long,
    ) {
        private val startedAtMs = SystemClock.elapsedRealtime()
        private var lastSampleTimeMs = startedAtMs
        private var lastSampleBytes = 0L
        private var lastUiEmitMs = 0L
        private var smoothedSpeedBps = 0L
        private var completedFiles = 0

        fun onFileStarted(fileName: String, currentTotalBytes: Long) {
            emit(fileName = fileName, bytesTransferred = currentTotalBytes, force = true)
        }

        fun onStatusOnly(statusLabel: String, currentTotalBytes: Long) {
            emit(fileName = statusLabel, bytesTransferred = currentTotalBytes, force = true)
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
            } else if (smoothedSpeedBps == 0L && now > startedAtMs && clampedBytes > 0L) {
                smoothedSpeedBps = (clampedBytes * 1000L) / (now - startedAtMs).coerceAtLeast(1L)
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
            _uiState.update {
                it.copy(
                    busyLabel = "$operationLabel \"$fileName\"…",
                    transferProgress = progressState.progressFraction,
                    activeTransfer = progressState,
                )
            }
        }
    }

    fun consumePreviewReadyItem() {
        _uiState.update { it.copy(previewReadyItem = null) }
    }

    fun renameEntry(entry: DriveDiskEntry, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed == entry.name || _uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyLabel = "Renaming to \"$trimmed\"…", error = null) }
            runWithToken(
                onError = { msg ->
                    _uiState.update { it.copy(isBusy = false, busyLabel = null, error = msg) }
                    notify(msg)
                },
            ) { token ->
                diskClient.renameFile(token, entry.id, trimmed)
                appLogger.log(AppLogCategory.DRIVE, "Renamed Drive item \"${entry.name}\" -> \"$trimmed\"")
                _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                notify("Renamed to \"$trimmed\"")
                refreshCurrentFolder(refreshQuota = false)
            }
        }
    }

    fun toggleStar(entry: DriveDiskEntry) {
        val targetStar = !entry.starred
        viewModelScope.launch {
            runWithToken(
                onError = { msg -> notify(msg) },
            ) { token ->
                diskClient.setStarred(token, entry.id, targetStar)
                _uiState.update { st ->
                    val updated = st.entries.map {
                        if (it.id == entry.id) it.copy(starred = targetStar) else it
                    }.filter {
                        !(st.activeSection == DriveSection.STARRED && !it.starred)
                    }
                    st.copy(entries = updated)
                }
                notify(if (targetStar) "Starred \"${entry.name}\"" else "Removed star from \"${entry.name}\"")
            }
        }
    }

    fun trashEntry(entry: DriveDiskEntry) {
        trashEntries(listOf(entry))
    }

    fun trashEntries(entries: List<DriveDiskEntry>) {
        if (entries.isEmpty() || _uiState.value.isBusy) return
        val label = if (entries.size == 1) "\"${entries.first().name}\"" else "${entries.size} items"
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyLabel = "Moving $label to Drive Trash…", error = null) }
            runWithToken(
                onError = { msg ->
                    _uiState.update { it.copy(isBusy = false, busyLabel = null, error = msg) }
                    notify(msg)
                },
            ) { token ->
                entries.forEach { entry ->
                    diskClient.setTrashed(token, entry.id, trashed = true)
                }
                appLogger.log(AppLogCategory.DRIVE, "Moved $label to Google Drive Trash")
                _uiState.update { it.copy(isBusy = false, busyLabel = null, selectedEntryIds = emptySet()) }
                notify("Moved $label to Drive Trash")
                refreshCurrentFolder(refreshQuota = true)
            }
        }
    }

    fun restoreEntry(entry: DriveDiskEntry) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyLabel = "Restoring \"${entry.name}\"…", error = null) }
            runWithToken(
                onError = { msg ->
                    _uiState.update { it.copy(isBusy = false, busyLabel = null, error = msg) }
                    notify(msg)
                },
            ) { token ->
                diskClient.setTrashed(token, entry.id, trashed = false)
                appLogger.log(AppLogCategory.DRIVE, "Restored \"${entry.name}\" from Google Drive Trash")
                _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                notify("Restored \"${entry.name}\"")
                refreshCurrentFolder(refreshQuota = true)
            }
        }
    }

    fun deleteEntryPermanently(entry: DriveDiskEntry) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyLabel = "Deleting \"${entry.name}\" forever…", error = null) }
            runWithToken(
                onError = { msg ->
                    _uiState.update { it.copy(isBusy = false, busyLabel = null, error = msg) }
                    notify(msg)
                },
            ) { token ->
                diskClient.deletePermanently(token, entry.id)
                appLogger.log(AppLogCategory.DRIVE, "Permanently deleted \"${entry.name}\" from Google Drive")
                _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                notify("Deleted \"${entry.name}\" permanently")
                refreshCurrentFolder(refreshQuota = true)
            }
        }
    }

    // -------------------------------------------------------------------------
    // 4. GOOGLE DRIVE APP / SAF QUICK-TRANSFER HELPERS
    // -------------------------------------------------------------------------

    fun refreshDriveAppStatus() {
        _uiState.update {
            it.copy(isDriveAppInstalled = GoogleDriveShareHelper.isGoogleDriveAppInstalled(appContext))
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null, isAuthConfigError = false) }
    }

    fun clearRecentTransfers() {
        _uiState.update { it.copy(recentTransfers = emptyList()) }
    }

    fun openDriveApp() {
        GoogleDriveShareHelper.openGoogleDriveApp(appContext)
            .onSuccess { notify(it) }
            .onFailure { err ->
                val msg = err.localizedMessage ?: "Google Drive app is not installed"
                _uiState.update { it.copy(error = msg) }
                notify(msg)
            }
    }

    fun sendPickedUrisToDrive(uris: List<Uri>) {
        if (uris.isEmpty()) return
        GoogleDriveShareHelper.sendUrisViaDriveApp(appContext, uris)
            .onSuccess { msg ->
                recordTransfer(
                    title = if (uris.size == 1) "Sent 1 file to Google Drive" else "Sent ${uris.size} files to Google Drive",
                    subtitle = "Handed off to Google Drive app",
                    direction = DriveTransferDirection.SENT,
                )
                _uiState.update { it.copy(error = null) }
                notify(msg)
            }
            .onFailure { err ->
                val msg = err.localizedMessage ?: "Could not open Google Drive"
                appLogger.log(AppLogCategory.DRIVE, "Send URIs failed: $msg", level = AppLogLevel.ERROR)
                _uiState.update { it.copy(error = msg) }
                notify(msg)
            }
    }

    fun sendLocalTargetsAsFiles(
        targets: List<File>,
        getShareUri: (File) -> Uri,
        onFinished: (() -> Unit)? = null,
    ) {
        GoogleDriveShareHelper.sendFilesViaDriveApp(appContext, targets, getShareUri)
            .onSuccess { msg ->
                val label = if (targets.size == 1) targets.first().name else "${targets.size} items"
                recordTransfer(
                    title = "Sent \"$label\" to Google Drive",
                    subtitle = msg,
                    direction = DriveTransferDirection.SENT,
                )
                _uiState.update { it.copy(error = null) }
                notify(msg)
                onFinished?.invoke()
            }
            .onFailure { err ->
                val msg = err.localizedMessage ?: "No files found to send to Google Drive"
                appLogger.log(AppLogCategory.DRIVE, "Send local files failed: $msg", level = AppLogLevel.ERROR)
                _uiState.update { it.copy(error = msg) }
                notify(msg)
            }
    }

    fun sendLocalTargetsAsZip(
        targets: List<File>,
        getShareUri: (File) -> Uri,
        onFinished: (() -> Unit)? = null,
    ) {
        if (_uiState.value.isBusy) return
        val label = if (targets.size == 1) targets.first().name else "${targets.size} items"
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyLabel = "Packing \"$label\" as ZIP…", error = null) }
            GoogleDriveShareHelper.packAndSendAsZipViaDriveApp(appContext, targets, getShareUri)
                .onSuccess { msg ->
                    recordTransfer(
                        title = "Sent \"$label.zip\" to Google Drive",
                        subtitle = "Full folder tree preserved as ZIP",
                        direction = DriveTransferDirection.SENT,
                    )
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                    notify(msg)
                    onFinished?.invoke()
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: "Failed to pack folder for Google Drive"
                    appLogger.log(AppLogCategory.DRIVE, "Pack ZIP failed: $msg", level = AppLogLevel.ERROR)
                    _uiState.update { it.copy(isBusy = false, busyLabel = null, error = msg) }
                    notify(msg)
                }
        }
    }

    fun sendFileItemsAsFiles(
        items: List<FileItem>,
        getShareUri: (File) -> Uri,
        onFinished: (() -> Unit)? = null,
    ) {
        sendLocalTargetsAsFiles(items.map { File(it.path) }, getShareUri, onFinished)
    }

    fun sendFileItemsAsZip(
        items: List<FileItem>,
        getShareUri: (File) -> Uri,
        onFinished: (() -> Unit)? = null,
    ) {
        sendLocalTargetsAsZip(items.map { File(it.path) }, getShareUri, onFinished)
    }

    fun importFromGoogleDrive(uris: List<Uri>, destinationDirPath: String) {
        if (uris.isEmpty() || _uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyLabel = "Importing ${uris.size} file${if (uris.size == 1) "" else "s"} from Google Drive…",
                    error = null,
                )
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val destDir = resolveWritableDestinationDir(destinationDirPath)
                    val importedNames = mutableListOf<String>()
                    uris.forEach { uri ->
                        val rawName = queryDisplayName(uri) ?: "drive_file_${System.currentTimeMillis()}"
                        val safeName = rawName.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "drive_file" }
                        val target = resolveUniqueFile(destDir, safeName)
                        appContext.contentResolver.openInputStream(uri)?.use { input ->
                            BufferedOutputStream(FileOutputStream(target), 64 * 1024).use { output ->
                                input.copyTo(output, bufferSize = 64 * 1024)
                            }
                        } ?: error("Unable to read selected Drive file \"$safeName\"")
                        importedNames.add(target.name)
                    }
                    Pair(destDir, importedNames)
                }
            }

            result.onSuccess { (destDir, names) ->
                val count = names.size
                val destLabel = when (destDir.absolutePath.trimEnd('/')) {
                    "/storage/emulated/0", "/sdcard" -> "Internal Storage"
                    else -> destDir.name.ifBlank { "Internal Storage" }
                }
                val summary = if (count == 1) {
                    "Imported \"${names.first()}\" into $destLabel"
                } else {
                    "Imported $count files into $destLabel"
                }
                appLogger.log(AppLogCategory.DRIVE, summary)
                recordTransfer(
                    title = if (count == 1) "Imported \"${names.first()}\"" else "Imported $count files from Drive",
                    subtitle = "Saved to $destLabel",
                    direction = DriveTransferDirection.IMPORTED,
                )
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        localFilesChangedNonce = it.localFilesChangedNonce + 1L,
                    )
                }
                notify(summary)
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Failed to import from Google Drive"
                appLogger.log(AppLogCategory.DRIVE, "Drive import failed: $msg", level = AppLogLevel.ERROR)
                _uiState.update { it.copy(isBusy = false, busyLabel = null, error = msg) }
                notify(msg)
            }
        }
    }

    // -------------------------------------------------------------------------
    // INTERNAL HELPERS
    // -------------------------------------------------------------------------

    private suspend fun runWithToken(
        onError: (String) -> Unit,
        block: suspend (token: String) -> Unit,
    ) {
        val initialToken = authManager.currentAccessToken() ?: when (val auth = authManager.requestAuthorization()) {
            is DriveAuthOutcome.Authorized -> auth.accessToken
            is DriveAuthOutcome.NeedsResolution -> {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
                        activeTransfer = null,
                        isLoadingList = false,
                        pendingConsentRequest = auth.intentSenderRequest,
                    )
                }
                return
            }
            is DriveAuthOutcome.Failure -> {
                onError(auth.message)
                return
            }
        }

        try {
            block(initialToken)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: DriveUnauthorizedException) {
            // Silently refresh short-lived access token once and retry
            when (val refreshed = authManager.requestAuthorization()) {
                is DriveAuthOutcome.Authorized -> {
                    try {
                        block(refreshed.accessToken)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (err: Exception) {
                        val msg = err.localizedMessage ?: "Google Drive operation failed."
                        appLogger.log(AppLogCategory.DRIVE, "Drive retry failed: $msg", level = AppLogLevel.ERROR)
                        onError(msg)
                    }
                }
                is DriveAuthOutcome.NeedsResolution -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            transferProgress = null,
                            activeTransfer = null,
                            isLoadingList = false,
                            pendingConsentRequest = refreshed.intentSenderRequest,
                        )
                    }
                }
                is DriveAuthOutcome.Failure -> {
                    onError(refreshed.message)
                }
            }
        } catch (err: Exception) {
            val msg = err.localizedMessage ?: "Google Drive operation failed."
            appLogger.log(AppLogCategory.DRIVE, "Drive operation failed: $msg", level = AppLogLevel.ERROR)
            onError(msg)
        }
    }

    private fun resolveUploadParentId(): String {
        val st = _uiState.value
        return if (st.activeSection == DriveSection.MY_DRIVE || st.breadcrumbs.size > 1) {
            st.currentFolderId
        } else {
            "root"
        }
    }

    private fun drivePreviewCacheDir(): File = File(appContext.cacheDir, "drive_preview").apply { mkdirs() }

    private fun resolveWritableDestinationDir(preferredPath: String): File {
        val preferred = File(preferredPath)
        if (preferred.exists() && preferred.isDirectory && preferred.canWrite()) {
            return preferred
        }
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val fallback = File(downloads, "Google Drive")
        if (!fallback.exists()) fallback.mkdirs()
        if (fallback.exists() && fallback.canWrite()) return fallback
        return appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: appContext.filesDir
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()
    }

    private fun queryFileSize(uri: Uri): Long {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && cursor.moveToFirst() && !cursor.isNull(idx)) cursor.getLong(idx) else -1L
            }
        }.getOrNull() ?: -1L
    }

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isBlank()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun resolveLocalFileType(fileName: String, fallback: FileType): FileType {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            "pdf" -> FileType.PDF
            "md", "markdown" -> FileType.MARKDOWN
            "png", "jpg", "jpeg", "webp", "gif", "bmp" -> FileType.IMAGE
            "mp4", "mkv", "mov", "webm" -> FileType.VIDEO
            "mp3", "wav", "flac", "ogg", "m4a" -> FileType.AUDIO
            "zip", "7z", "rar", "tar", "gz" -> FileType.ARCHIVE
            "apk" -> FileType.APK
            "txt", "log", "csv", "json", "xml", "kt", "java", "py", "js", "ts" -> FileType.CODE
            else -> fallback
        }
    }

    private fun resolveUniqueFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val dot = desiredName.lastIndexOf('.')
        val stem = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, "$stem ($index)$ext")
            index++
        }
        return candidate
    }

    private fun resolveUniqueDirectory(parentDir: File, desiredName: String): File {
        var candidate = File(parentDir, desiredName)
        if (!candidate.exists()) return candidate
        var index = 1
        while (candidate.exists()) {
            candidate = File(parentDir, "$desiredName ($index)")
            index++
        }
        return candidate
    }

    private fun recordTransfer(title: String, subtitle: String, direction: DriveTransferDirection) {
        val record = DriveTransferRecord(
            id = nextRecordId++,
            title = title,
            subtitle = subtitle,
            direction = direction,
            timestampMs = System.currentTimeMillis(),
        )
        _uiState.update {
            it.copy(recentTransfers = (listOf(record) + it.recentTransfers).take(20))
        }
    }

    private fun notify(message: String) {
        _uiState.update {
            it.copy(feedbackMessage = System.nanoTime() to message)
        }
    }
}
