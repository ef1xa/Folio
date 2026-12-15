package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppLogCategory
import com.example.data.AppLogLevel
import com.example.data.AppLogSanitizer
import com.example.data.AppLogger
import com.example.model.ClipboardMode
import com.example.model.ConflictResolution
import com.example.model.FileItem
import com.example.model.FileType
import com.example.model.TransferConflict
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
    val isTransferBackgrounded: Boolean = false,
    val activeConflict: TransferConflict? = null,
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
    private var conflictDeferred: CompletableDeferred<ConflictResolution>? = null
    @Volatile
    private var backgroundOpsEnabled: Boolean = true

    fun resolveConflict(resolution: ConflictResolution) {
        val deferred = conflictDeferred
        conflictDeferred = null
        _uiState.update { it.copy(activeConflict = null) }
        deferred?.complete(resolution)
    }

    private inner class DriveConflictSession(
        private val onPauseClock: (() -> Unit)? = null,
        private val onResumeClock: (() -> Unit)? = null,
    ) {
        private var stickyResolution: ConflictResolution? = null

        suspend fun shouldReplace(conflict: TransferConflict): Boolean {
            when (stickyResolution) {
                ConflictResolution.SKIP_ALL -> return false
                ConflictResolution.REPLACE_ALL -> return true
                else -> Unit
            }
            onPauseClock?.invoke()
            val deferred = CompletableDeferred<ConflictResolution>()
            conflictDeferred = deferred
            _uiState.update { it.copy(activeConflict = conflict, isTransferBackgrounded = false) }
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
                    stickyResolution = ConflictResolution.SKIP_ALL
                    false
                }
                ConflictResolution.REPLACE -> true
                ConflictResolution.REPLACE_ALL -> {
                    stickyResolution = ConflictResolution.REPLACE_ALL
                    true
                }
            }
        }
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
            onCancelRequested = ::cancelActiveTransfer,
        )
        notify("Transfer running in background")
    }

    fun expandBackgroundTransfer() {
        _uiState.update { it.copy(isTransferBackgrounded = false) }
    }

    private val _uiState = MutableStateFlow(
        GoogleDriveUiState(
            isDriveAppInstalled = GoogleDriveShareHelper.isGoogleDriveAppInstalled(appContext),
            installedPackageName = authManager.installedPackageName(),
            installedApkSha1 = authManager.readInstalledApkSigningSha1().orEmpty(),
        )
    )
    val uiState: StateFlow<GoogleDriveUiState> = _uiState.asStateFlow()

    init {
        // Silent Play Services OAuth auto-reconnect is intentionally disabled in the regular-user
        // SAF/Drive-App build so users never hit Google Cloud OAuth errors on startup.
        // See backups/pre-saf-drive-oauth/REVERT_TO_OAUTH_BUILD.md to re-enable OAuth mounting.
        // if (authManager.wasPreviouslyConnected()) {
        //     trySilentReconnect()
        // }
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
                "Mounted Google Drive online disk (${formatFileSize(quota.freeBytes)} free, entries=${entries.size})",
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
        conflictDeferred?.cancel()
        conflictDeferred = null
        activeTransferJob?.cancel()
        activeTransferJob = null
        FolioTransferService.stop(appContext)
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
                isTransferBackgrounded = false,
                activeConflict = null,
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

    fun pasteDriveClipboardToLocal(
        destinationDirPath: String,
        destinationSafTreeUri: String? = null,
        destinationLabelOverride: String? = null,
    ) {
        val clip = _uiState.value.clipboard ?: return
        downloadEntriesToLocal(
            entries = clip.items,
            destinationDirPath = destinationDirPath,
            moveFromDrive = clip.mode == ClipboardMode.CUT,
            clearClipboardOnSuccess = true,
            destinationSafTreeUri = destinationSafTreeUri,
            destinationLabelOverride = destinationLabelOverride,
        )
    }

    fun moveDriveEntriesToParent(entries: List<DriveDiskEntry>) {
        val crumbs = _uiState.value.breadcrumbs
        if (crumbs.size <= 1) return
        val parentCrumb = crumbs[crumbs.lastIndex - 1]
        moveOrCopyDriveEntriesToFolder(
            entries = entries,
            targetFolderId = parentCrumb.id,
            targetFolderName = parentCrumb.name,
            isMove = true,
        )
    }

    fun moveOrCopyDriveEntriesToFolder(
        entries: List<DriveDiskEntry>,
        targetFolderId: String,
        targetFolderName: String,
        isMove: Boolean,
    ) {
        executeInDriveTransfer(
            entries = entries,
            targetFolderId = targetFolderId,
            targetFolderLabel = targetFolderName,
            isMove = isMove,
            clearClipboardOnSuccess = false,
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
        executeInDriveTransfer(
            entries = clip.items,
            targetFolderId = targetFolderId,
            targetFolderLabel = targetFolderLabel,
            isMove = clip.mode == ClipboardMode.CUT,
            clearClipboardOnSuccess = true,
        )
    }

    private fun executeInDriveTransfer(
        entries: List<DriveDiskEntry>,
        targetFolderId: String,
        targetFolderLabel: String,
        isMove: Boolean,
        clearClipboardOnSuccess: Boolean,
    ) {
        val valid = entries.filterNot { it.trashed }
        if (valid.isEmpty() || !_uiState.value.isConnected || _uiState.value.isBusy) return
        val opLabel = if (isMove) "Moving" else "Copying"

        activeTransferJob = viewModelScope.launch {
            try {
                _uiState.update {
                    it.copy(
                        isBusy = true,
                        busyLabel = "$opLabel ${valid.size} item(s) to $targetFolderLabel…",
                        transferProgress = null,
                        activeTransfer = TransferProgressState(
                            operationLabel = opLabel,
                            destinationName = targetFolderLabel,
                            currentFileName = valid.first().name,
                            completedFiles = 0,
                            totalFiles = valid.size,
                            bytesTransferred = 0L,
                            totalBytes = 0L,
                            speedBytesPerSec = 0L,
                            isPreparing = true,
                        ),
                        isTransferBackgrounded = false,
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
                                isTransferBackgrounded = false,
                                activeConflict = null,
                                error = msg,
                            )
                        }
                        notify(msg)
                    },
                ) { token ->
                    val conflictSession = DriveConflictSession()
                    val folderChildrenCache = mutableMapOf<String, MutableList<DriveDiskEntry>>()

                    suspend fun getChildren(folderId: String): MutableList<DriveDiskEntry> {
                        return folderChildrenCache.getOrPut(folderId) {
                            diskClient.listFolderChildren(token, folderId).toMutableList()
                        }
                    }

                    var processedCount = 0
                    var replacedCount = 0
                    var skippedCount = 0

                    suspend fun transferNodeInDrive(entry: DriveDiskEntry, destParentId: String): Boolean {
                        if (entry.isFolder && entry.id == destParentId) {
                            error("Cannot ${if (isMove) "move" else "copy"} folder \"${entry.name}\" into itself.")
                        }
                        val destChildren = getChildren(destParentId)
                        val existing = destChildren.firstOrNull {
                            !it.trashed && it.name.equals(entry.name, ignoreCase = false)
                        }

                        if (entry.isFolder) {
                            if (existing != null && existing.id == entry.id) {
                                // Same folder in same parent
                                val replace = conflictSession.shouldReplace(
                                    TransferConflict(
                                        fileName = entry.name,
                                        sourcePath = "Google Drive/${entry.name}",
                                        destPath = "Google Drive/$targetFolderLabel/${entry.name}",
                                        sourceSizeBytes = entry.sizeBytes,
                                        destSizeBytes = existing.sizeBytes,
                                        sourceLastModified = entry.modifiedTimeMs,
                                        destLastModified = existing.modifiedTimeMs,
                                        isDirectory = true,
                                    )
                                )
                                if (!replace) {
                                    skippedCount++
                                    return false
                                }
                                replacedCount++
                                processedCount++
                                return true
                            }

                            if (existing != null && existing.isFolder) {
                                // Merge into existing folder and check every child for conflicts
                                _uiState.update { it.copy(busyLabel = "Merging folder \"${entry.name}\"…") }
                                val children = diskClient.listFolderChildren(token, entry.id)
                                var allChildrenDone = true
                                for (child in children) {
                                    if (!transferNodeInDrive(child, existing.id)) {
                                        allChildrenDone = false
                                    }
                                }
                                if (isMove && allChildrenDone) {
                                    diskClient.setTrashed(token, entry.id, trashed = true)
                                }
                                return allChildrenDone
                            }

                            if (existing != null && !existing.isFolder) {
                                val replace = conflictSession.shouldReplace(
                                    TransferConflict(
                                        fileName = entry.name,
                                        sourcePath = "Google Drive/${entry.name}",
                                        destPath = "Google Drive/$targetFolderLabel/${entry.name}",
                                        sourceSizeBytes = entry.sizeBytes,
                                        destSizeBytes = existing.sizeBytes,
                                        sourceLastModified = entry.modifiedTimeMs,
                                        destLastModified = existing.modifiedTimeMs,
                                        isDirectory = true,
                                    )
                                )
                                if (!replace) {
                                    skippedCount++
                                    return false
                                }
                                diskClient.setTrashed(token, existing.id, trashed = true)
                                destChildren.removeAll { it.id == existing.id }
                                replacedCount++
                            }

                            if (isMove) {
                                _uiState.update { it.copy(busyLabel = "Moving \"${entry.name}\"…") }
                                val moved = diskClient.moveFile(token, entry.id, entry.parentId, destParentId)
                                destChildren.add(moved)
                                processedCount++
                                return true
                            } else {
                                _uiState.update { it.copy(busyLabel = "Creating folder \"${entry.name}\"…") }
                                val created = diskClient.createFolder(token, destParentId, entry.name)
                                destChildren.add(created)
                                processedCount++
                                val children = diskClient.listFolderChildren(token, entry.id)
                                var allOk = true
                                for (child in children) {
                                    if (!transferNodeInDrive(child, created.id)) allOk = false
                                }
                                return allOk
                            }
                        } else {
                            if (existing != null) {
                                val replace = conflictSession.shouldReplace(
                                    TransferConflict(
                                        fileName = entry.name,
                                        sourcePath = "Google Drive/${entry.name}",
                                        destPath = "Google Drive/$targetFolderLabel/${entry.name}",
                                        sourceSizeBytes = entry.sizeBytes,
                                        destSizeBytes = existing.sizeBytes,
                                        sourceLastModified = entry.modifiedTimeMs,
                                        destLastModified = existing.modifiedTimeMs,
                                        isDirectory = existing.isFolder,
                                    )
                                )
                                if (!replace) {
                                    skippedCount++
                                    return false
                                }
                                if (existing.id == entry.id) {
                                    // Same exact Drive item in same folder — treat Replace as keep in place
                                    replacedCount++
                                    processedCount++
                                    return true
                                }
                                diskClient.setTrashed(token, existing.id, trashed = true)
                                destChildren.removeAll { it.id == existing.id }
                                replacedCount++
                            }

                            if (isMove) {
                                _uiState.update { it.copy(busyLabel = "Moving \"${entry.name}\"…") }
                                val moved = diskClient.moveFile(token, entry.id, entry.parentId, destParentId)
                                destChildren.add(moved)
                            } else {
                                _uiState.update { it.copy(busyLabel = "Copying \"${entry.name}\"…") }
                                val copied = diskClient.copyFile(token, entry.id, destParentId)
                                destChildren.add(copied)
                            }
                            processedCount++
                            return true
                        }
                    }

                    valid.forEach { entry ->
                        transferNodeInDrive(entry, targetFolderId)
                    }

                    val verbPast = if (isMove) "Moved" else "Copied"
                    val summary = buildString {
                        if (processedCount > 0) {
                            if (valid.size == 1 && processedCount == 1 && skippedCount == 0) {
                                append("$verbPast \"${valid.first().name}\" to $targetFolderLabel")
                            } else {
                                append("$verbPast $processedCount item(s) to $targetFolderLabel")
                            }
                            if (replacedCount > 0) append(" ($replacedCount replaced)")
                            if (skippedCount > 0) append(", $skippedCount skipped")
                        } else if (skippedCount > 0) {
                            append("Skipped $skippedCount conflicting item(s)")
                        } else {
                            append("Nothing to transfer")
                        }
                    }
                    appLogger.log(
                        AppLogCategory.DRIVE,
                        "Drive ${if (isMove) "move" else "copy"} finished: processed=$processedCount, replaced=$replacedCount, skipped=$skippedCount",
                    )
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            transferProgress = null,
                            activeTransfer = null,
                            isTransferBackgrounded = false,
                            activeConflict = null,
                            selectedEntryIds = emptySet(),
                            clipboard = if (clearClipboardOnSuccess) null else it.clipboard,
                        )
                    }
                    notify(summary)
                    refreshCurrentFolder(refreshQuota = !isMove || replacedCount > 0)
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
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

    // -------------------------------------------------------------------------
    // 3. ONLINE DISK FILE OPERATIONS (CREATE, UPLOAD, DOWNLOAD, PREVIEW, EDIT)
    // -------------------------------------------------------------------------

    fun cancelActiveTransfer() {
        conflictDeferred?.cancel()
        conflictDeferred = null
        val job = activeTransferJob
        activeTransferJob = null
        job?.cancel()
        FolioTransferService.stop(appContext)
        _uiState.update {
            it.copy(
                isBusy = false,
                busyLabel = null,
                transferProgress = null,
                activeTransfer = null,
                isTransferBackgrounded = false,
                activeConflict = null,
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
                appLogger.log(AppLogCategory.DRIVE, "Created Google Drive folder")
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
        val targetFolderLabel = _uiState.value.currentFolderName
        val payload = content.toByteArray(Charsets.UTF_8)
        val mime = guessMimeType(trimmed).let {
            if (it == "application/octet-stream") "text/plain" else it
        }

        activeTransferJob = viewModelScope.launch {
            try {
                _uiState.update { it.copy(isBusy = true, busyLabel = "Creating \"$trimmed\"…", transferProgress = null, error = null) }
                runWithToken(
                    onError = { msg ->
                        _uiState.update { it.copy(isBusy = false, busyLabel = null, activeConflict = null, error = msg) }
                        notify(msg)
                    },
                ) { token ->
                    val existing = diskClient.listFolderChildren(token, parentId)
                        .firstOrNull { !it.trashed && it.name.equals(trimmed, ignoreCase = false) }
                    var existingIdForOverwrite: String? = null
                    if (existing != null) {
                        val conflictSession = DriveConflictSession()
                        val shouldReplace = conflictSession.shouldReplace(
                            TransferConflict(
                                fileName = trimmed,
                                sourcePath = trimmed,
                                destPath = "Google Drive/$targetFolderLabel/$trimmed",
                                sourceSizeBytes = payload.size.toLong(),
                                destSizeBytes = existing.sizeBytes,
                                sourceLastModified = System.currentTimeMillis(),
                                destLastModified = existing.modifiedTimeMs,
                                isDirectory = existing.isFolder,
                            )
                        )
                        if (!shouldReplace) {
                            _uiState.update { it.copy(isBusy = false, busyLabel = null, activeConflict = null) }
                            notify("Skipped \"$trimmed\"")
                            return@runWithToken
                        }
                        if (!existing.isFolder && !existing.isGoogleWorkspaceDoc) {
                            existingIdForOverwrite = existing.id
                        } else {
                            diskClient.setTrashed(token, existing.id, trashed = true)
                        }
                    }

                    ByteArrayInputStream(payload).use { stream ->
                        diskClient.uploadFile(
                            accessToken = token,
                            parentId = parentId,
                            fileName = trimmed,
                            mimeType = mime,
                            sizeBytes = payload.size.toLong(),
                            inputStream = stream,
                            existingFileId = existingIdForOverwrite,
                        )
                    }
                    val verb = if (existing != null) "Replaced" else "Created"
                    appLogger.log(
                        AppLogCategory.DRIVE,
                        "$verb Google Drive file (${AppLogSanitizer.describeFileExtension(trimmed)}, ${formatFileSize(payload.size.toLong())})",
                    )
                    _uiState.update { it.copy(isBusy = false, busyLabel = null, activeConflict = null) }
                    notify("$verb \"$trimmed\" on Google Drive")
                    refreshCurrentFolder(refreshQuota = true)
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isBusy = false, busyLabel = null, activeConflict = null) }
            } finally {
                activeTransferJob = null
            }
        }
    }

    /**
     * Copies a single SAF-picked Google Drive file into Folio's preview cache with live progress,
     * dynamic speed, background notification, and cancel support, then opens it in Folio's viewer.
     */
    fun openPickedDriveFileInViewer(uri: Uri) {
        if (_uiState.value.isBusy) return
        activeTransferJob = viewModelScope.launch {
            try {
                val prepProgress = TransferProgressState(
                    operationLabel = "Opening",
                    destinationName = "Folio Viewer",
                    currentFileName = "Preparing Google Drive file…",
                    completedFiles = 0,
                    totalFiles = 1,
                    bytesTransferred = 0L,
                    totalBytes = 0L,
                    speedBytesPerSec = 0L,
                    isPreparing = true,
                )
                _uiState.update {
                    it.copy(
                        isBusy = true,
                        busyLabel = "Opening file from Google Drive…",
                        transferProgress = 0f,
                        activeTransfer = prepProgress,
                        isTransferBackgrounded = false,
                        error = null,
                    )
                }
                if (backgroundOpsEnabled) {
                    FolioTransferService.startOrUpdate(appContext, prepProgress, ::cancelActiveTransfer)
                }

                val (safeName, srcSize, lastMod) = withContext(Dispatchers.IO) {
                    val rawName = queryDisplayName(uri) ?: "drive_file_${System.currentTimeMillis()}"
                    val clean = rawName.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "drive_file" }
                    Triple(clean, queryFileSize(uri).coerceAtLeast(0L), queryLastModified(uri))
                }
                val meter = DriveTransferMeter(
                    operationLabel = "Opening",
                    destinationName = "Folio Viewer",
                    totalFiles = 1,
                    totalBytes = srcSize,
                )
                meter.onFileStarted(safeName, 0L)

                val fileItem = withContext(Dispatchers.IO) {
                    val ctx = currentCoroutineContext()
                    val cacheDir = drivePreviewCacheDir()
                    val cutoff = System.currentTimeMillis() - 60 * 60_000L
                    cacheDir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { runCatching { it.delete() } }

                    val cachedFile = File(cacheDir, "${System.currentTimeMillis()}_$safeName")
                    val tempOut = File(cacheDir, ".folio_prev_${java.util.UUID.randomUUID().toString().take(8)}_$safeName")
                    var copiedBytes = 0L
                    try {
                        appContext.contentResolver.openInputStream(uri)?.use { input ->
                            BufferedOutputStream(FileOutputStream(tempOut), 64 * 1024).use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    ctx.ensureActive()
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    output.write(buffer, 0, read)
                                    copiedBytes += read
                                    meter.onBytes(safeName, copiedBytes)
                                }
                            }
                        } ?: error("Unable to open the selected Google Drive file")
                        ctx.ensureActive()
                        if (!tempOut.renameTo(cachedFile)) {
                            tempOut.copyTo(cachedFile, overwrite = true)
                            tempOut.delete()
                        }
                    } catch (t: Throwable) {
                        runCatching { tempOut.delete() }
                        runCatching { cachedFile.delete() }
                        throw t
                    }
                    meter.onFileCompleted(safeName, maxOf(srcSize, cachedFile.length()))
                    FileItem(
                        path = cachedFile.absolutePath,
                        relativePath = "Google Drive/$safeName",
                        name = safeName,
                        isDirectory = false,
                        sizeBytes = cachedFile.length(),
                        lastModified = lastMod.takeIf { it > 0L } ?: cachedFile.lastModified(),
                        type = resolveLocalFileType(safeName, FileType.OTHER),
                        childCount = 0,
                    )
                }
                appLogger.log(
                    AppLogCategory.DRIVE,
                    "Opened SAF Google Drive file in viewer (${fileItem.type.label}, ${AppLogSanitizer.describeFileExtension(fileItem.name)}, ${formatFileSize(fileItem.sizeBytes)})",
                )
                recordTransfer(
                    title = "Opened \"${fileItem.name}\"",
                    subtitle = "Viewed in Folio (${formatFileSize(fileItem.sizeBytes)})",
                    direction = DriveTransferDirection.IMPORTED,
                )
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
                        activeTransfer = null,
                        isTransferBackgrounded = false,
                        previewReadyItem = System.nanoTime() to fileItem,
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
                        activeTransfer = null,
                        isTransferBackgrounded = false,
                    )
                }
            } catch (err: Exception) {
                val msg = err.localizedMessage ?: "Could not open file from Google Drive"
                appLogger.log(AppLogCategory.DRIVE, "SAF Drive preview failed: $msg", level = AppLogLevel.ERROR)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
                        activeTransfer = null,
                        isTransferBackgrounded = false,
                        error = msg,
                    )
                }
                notify(msg)
            } finally {
                activeTransferJob = null
                FolioTransferService.stop(appContext)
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
                        isTransferBackgrounded = false,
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
                                isTransferBackgrounded = false,
                                activeConflict = null,
                                error = msg,
                            )
                        }
                        notify(msg)
                    },
                ) { token ->
                    data class PickedMeta(val uri: Uri, val name: String, val size: Long, val mime: String, val modifiedMs: Long)
                    val planned = withContext(Dispatchers.IO) {
                        uris.map { uri ->
                            val name = queryDisplayName(uri) ?: "upload_${System.currentTimeMillis()}"
                            val size = queryFileSize(uri)
                            val mime = appContext.contentResolver.getType(uri) ?: guessMimeType(name)
                            val mod = queryLastModified(uri)
                            PickedMeta(uri, name, size, mime, mod)
                        }
                    }
                    val totalBytes = planned.sumOf { it.size.coerceAtLeast(0L) }
                    val meter = DriveTransferMeter(
                        operationLabel = "Uploading",
                        destinationName = targetFolderLabel,
                        totalFiles = planned.size,
                        totalBytes = totalBytes,
                    )
                    val conflictSession = DriveConflictSession(
                        onPauseClock = meter::pauseClock,
                        onResumeClock = meter::resumeClock,
                    )
                    val existingChildren = diskClient.listFolderChildren(token, targetFolderId).toMutableList()
                    var committedBytes = 0L
                    val uploadedNames = mutableListOf<String>()
                    var replacedCount = 0
                    var skippedCount = 0

                    for (item in planned) {
                        val existing = existingChildren.firstOrNull {
                            !it.trashed && it.name.equals(item.name, ignoreCase = false)
                        }
                        var existingIdForOverwrite: String? = null
                        if (existing != null) {
                            val shouldReplace = conflictSession.shouldReplace(
                                TransferConflict(
                                    fileName = item.name,
                                    sourcePath = item.uri.toString(),
                                    destPath = "Google Drive/$targetFolderLabel/${item.name}",
                                    sourceSizeBytes = item.size.coerceAtLeast(0L),
                                    destSizeBytes = existing.sizeBytes,
                                    sourceLastModified = item.modifiedMs,
                                    destLastModified = existing.modifiedTimeMs,
                                    isDirectory = existing.isFolder,
                                )
                            )
                            if (!shouldReplace) {
                                skippedCount++
                                committedBytes += item.size.coerceAtLeast(0L)
                                meter.onFileCompleted(item.name, committedBytes)
                                continue
                            }
                            if (!existing.isFolder && !existing.isGoogleWorkspaceDoc) {
                                existingIdForOverwrite = existing.id
                            } else {
                                diskClient.setTrashed(token, existing.id, trashed = true)
                                existingChildren.removeAll { it.id == existing.id }
                            }
                            replacedCount++
                        }

                        meter.onFileStarted(item.name, committedBytes)
                        var lastFileBytes = 0L
                        val input = appContext.contentResolver.openInputStream(item.uri)
                            ?: error("Could not read \"${item.name}\"")
                        val uploadedEntry = input.use { stream ->
                            diskClient.uploadFile(
                                accessToken = token,
                                parentId = targetFolderId,
                                fileName = item.name,
                                mimeType = item.mime,
                                sizeBytes = item.size,
                                inputStream = stream,
                                existingFileId = existingIdForOverwrite,
                                onBytesProgress = { fileBytes ->
                                    lastFileBytes = fileBytes
                                    meter.onBytes(item.name, committedBytes + fileBytes)
                                },
                            )
                        }
                        existingChildren.removeAll { it.id == uploadedEntry.id }
                        existingChildren.add(uploadedEntry)
                        committedBytes += if (item.size > 0L) item.size else lastFileBytes
                        meter.onFileCompleted(item.name, committedBytes)
                        uploadedNames.add(item.name)
                    }

                    val summary = buildString {
                        when {
                            uploadedNames.isEmpty() && skippedCount > 0 ->
                                append("Skipped $skippedCount conflicting file(s)")
                            uploadedNames.size == 1 -> {
                                append("Uploaded \"${uploadedNames.first()}\" to $targetFolderLabel")
                                if (replacedCount > 0) append(" (replaced)")
                                if (skippedCount > 0) append(", $skippedCount skipped")
                            }
                            else -> {
                                append("Uploaded ${uploadedNames.size} files to $targetFolderLabel")
                                if (replacedCount > 0) append(" ($replacedCount replaced)")
                                if (skippedCount > 0) append(", $skippedCount skipped")
                            }
                        }
                    }
                    if (uploadedNames.isNotEmpty()) {
                        recordTransfer(
                            title = if (uploadedNames.size == 1) "Uploaded \"${uploadedNames.first()}\"" else "Uploaded ${uploadedNames.size} files",
                            subtitle = "Saved to Drive · $targetFolderLabel",
                            direction = DriveTransferDirection.SENT,
                        )
                    }
                    appLogger.log(
                        AppLogCategory.DRIVE,
                        "Uploaded to Drive: files=${uploadedNames.size}, replaced=$replacedCount, skipped=$skippedCount",
                    )
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            transferProgress = null,
                            activeTransfer = null,
                            isTransferBackgrounded = false,
                            activeConflict = null,
                        )
                    }
                    notify(summary)
                    refreshCurrentFolder(refreshQuota = uploadedNames.isNotEmpty())
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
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

    private data class SafSourceNode(
        val treeUri: Uri,
        val docId: String,
        val uri: Uri,
        val name: String,
        val mimeType: String,
        val isDirectory: Boolean,
        val sizeBytes: Long,
        val lastModified: Long = 0L,
        val children: List<SafSourceNode> = emptyList(),
    )

    private data class ExistingSafChild(
        val docId: String,
        val uri: Uri,
        val name: String,
        val isDirectory: Boolean,
        val sizeBytes: Long,
        val lastModified: Long,
    )

    private fun findExistingSafChild(treeUri: Uri, parentDocId: String, desiredName: String): ExistingSafChild? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        return runCatching {
            appContext.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    val cId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val cName = if (nameIdx >= 0) cursor.getString(nameIdx) else continue
                    if (cId.isNullOrBlank() || cName.isNullOrBlank()) continue
                    if (cName.equals(desiredName, ignoreCase = true)) {
                        val cMime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        val cSize = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                        val cMod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                        val cIsDir = cMime == DocumentsContract.Document.MIME_TYPE_DIR
                        val cUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, cId)
                        return@use ExistingSafChild(
                            docId = cId,
                            uri = cUri,
                            name = cName,
                            isDirectory = cIsDir,
                            sizeBytes = if (cIsDir) 0L else cSize.coerceAtLeast(0L),
                            lastModified = cMod.coerceAtLeast(0L),
                        )
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun scanSafSourceNode(
        treeUri: Uri,
        docId: String,
        name: String,
        mimeType: String,
        isDir: Boolean,
        sizeBytes: Long,
        lastModified: Long = 0L,
    ): SafSourceNode {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        if (!isDir) {
            return SafSourceNode(treeUri, docId, uri, name, mimeType, false, sizeBytes.coerceAtLeast(0L), lastModified)
        }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val childNodes = mutableListOf<SafSourceNode>()
        runCatching {
            appContext.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    val cId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val cName = if (nameIdx >= 0) cursor.getString(nameIdx) else continue
                    if (cId.isNullOrBlank() || cName.isNullOrBlank()) continue
                    val cMime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                    val cSize = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val cMod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                    val cIsDir = cMime == DocumentsContract.Document.MIME_TYPE_DIR
                    childNodes.add(scanSafSourceNode(treeUri, cId, cName, cMime, cIsDir, cSize, cMod))
                }
            }
        }
        return SafSourceNode(
            treeUri = treeUri,
            docId = docId,
            uri = uri,
            name = name,
            mimeType = mimeType,
            isDirectory = true,
            sizeBytes = 0L,
            lastModified = lastModified,
            children = childNodes.sortedBy { it.name.lowercase(Locale.US) },
        )
    }

    /**
     * Uploads (or moves, when [deleteLocalAfterUpload] is true) local files/folders from Internal
     * Storage OR USB Storage (both POSIX mounts and SAF `content://` volumes) straight into the
     * mounted Google Drive online disk using 8 MB chunked resumable uploads with live progress,
     * speed metering, and automatic retry on transient network drops.
     */
    fun uploadLocalFileItemsToDisk(
        items: List<FileItem>,
        deleteLocalAfterUpload: Boolean = false,
        targetDriveFolderId: String? = null,
        targetDriveFolderName: String? = null,
        onFinished: (() -> Unit)? = null,
    ) {
        val validItems = items.filter { item ->
            if (item.isSafUri) !item.safTreeUri.isNullOrBlank() || item.path.startsWith("content://")
            else File(item.path).exists()
        }
        if (validItems.isEmpty() || _uiState.value.isBusy) return
        if (!_uiState.value.isConnected) {
            notify("Connect Google Drive first to transfer files to your cloud disk.")
            return
        }
        val targetFolderId = targetDriveFolderId ?: resolveUploadParentId()
        val targetFolderLabel = targetDriveFolderName ?: _uiState.value.currentFolderName
        val opLabel = if (deleteLocalAfterUpload) "Moving" else "Uploading"

        activeTransferJob = viewModelScope.launch {
            try {
                val prepProgress = TransferProgressState(
                    operationLabel = opLabel,
                    destinationName = targetFolderLabel,
                    currentFileName = validItems.first().name,
                    completedFiles = 0,
                    totalFiles = validItems.size,
                    bytesTransferred = 0L,
                    totalBytes = 0L,
                    speedBytesPerSec = 0L,
                    isPreparing = true,
                )
                _uiState.update {
                    it.copy(
                        isBusy = true,
                        busyLabel = "Preparing $opLabel to $targetFolderLabel…",
                        transferProgress = 0f,
                        activeTransfer = prepProgress,
                        isTransferBackgrounded = false,
                        error = null,
                    )
                }
                if (backgroundOpsEnabled) {
                    FolioTransferService.startOrUpdate(appContext, prepProgress, ::cancelActiveTransfer)
                }
                runWithToken(
                    onError = { msg ->
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                busyLabel = null,
                                transferProgress = null,
                                activeTransfer = null,
                                isTransferBackgrounded = false,
                                error = msg,
                            )
                        }
                        notify(msg)
                    },
                ) { token ->
                    val safPlans = mutableMapOf<String, SafSourceNode>()
                    val (plannedFileCount, plannedTotalBytes) = withContext(Dispatchers.IO) {
                        var filesCount = 0
                        var bytesSum = 0L
                        fun scanFile(f: File) {
                            if (f.isDirectory) {
                                f.listFiles().orEmpty().forEach { scanFile(it) }
                            } else if (f.isFile) {
                                filesCount++
                                bytesSum += f.length().coerceAtLeast(0L)
                            }
                        }
                        fun countSaf(node: SafSourceNode) {
                            if (node.isDirectory) {
                                node.children.forEach { countSaf(it) }
                            } else {
                                filesCount++
                                bytesSum += node.sizeBytes.coerceAtLeast(0L)
                            }
                        }
                        validItems.forEach { item ->
                            if (item.isSafUri) {
                                val parsedUri = Uri.parse(item.path)
                                val treeUri = item.safTreeUri?.let { Uri.parse(it) } ?: parsedUri
                                val docId = item.safDocumentId
                                    ?: runCatching { DocumentsContract.getDocumentId(parsedUri) }.getOrNull()
                                    ?: ""
                                val node = if (docId.isNotBlank() && item.safTreeUri != null) {
                                    scanSafSourceNode(
                                        treeUri = treeUri,
                                        docId = docId,
                                        name = item.name,
                                        mimeType = if (item.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else guessMimeType(item.name),
                                        isDir = item.isDirectory,
                                        sizeBytes = item.sizeBytes,
                                        lastModified = item.lastModified,
                                    )
                                } else {
                                    SafSourceNode(
                                        treeUri = treeUri,
                                        docId = docId,
                                        uri = parsedUri,
                                        name = item.name,
                                        mimeType = appContext.contentResolver.getType(parsedUri) ?: guessMimeType(item.name),
                                        isDirectory = false,
                                        sizeBytes = item.sizeBytes.takeIf { it > 0L } ?: queryFileSize(parsedUri).coerceAtLeast(0L),
                                        lastModified = item.lastModified.takeIf { it > 0L } ?: queryLastModified(parsedUri),
                                    )
                                }
                                safPlans[item.path] = node
                                countSaf(node)
                            } else {
                                scanFile(File(item.path))
                            }
                        }
                        filesCount to bytesSum
                    }

                    val meter = DriveTransferMeter(
                        operationLabel = opLabel,
                        destinationName = targetFolderLabel,
                        totalFiles = plannedFileCount.coerceAtLeast(1),
                        totalBytes = plannedTotalBytes,
                    )
                    val conflictSession = DriveConflictSession(
                        onPauseClock = meter::pauseClock,
                        onResumeClock = meter::resumeClock,
                    )
                    val driveChildrenCache = mutableMapOf<String, MutableList<DriveDiskEntry>>()

                    suspend fun getDriveChildren(folderId: String): MutableList<DriveDiskEntry> {
                        return driveChildrenCache.getOrPut(folderId) {
                            diskClient.listFolderChildren(token, folderId).toMutableList()
                        }
                    }

                    var committedBytes = 0L
                    var uploadedFileCount = 0
                    var createdFolderCount = 0
                    var replacedCount = 0
                    var skippedCount = 0
                    var localRemoved = false

                    suspend fun uploadPosixRecursively(file: File, parentDriveId: String): Boolean {
                        val destChildren = getDriveChildren(parentDriveId)
                        val existing = destChildren.firstOrNull {
                            !it.trashed && it.name.equals(file.name, ignoreCase = false)
                        }
                        if (file.isDirectory) {
                            val targetSubFolderId = if (existing != null && existing.isFolder) {
                                existing.id
                            } else {
                                if (existing != null) {
                                    val shouldReplace = conflictSession.shouldReplace(
                                        TransferConflict(
                                            fileName = file.name,
                                            sourcePath = file.absolutePath,
                                            destPath = "Google Drive/$targetFolderLabel/${file.name}",
                                            sourceSizeBytes = 0L,
                                            destSizeBytes = existing.sizeBytes,
                                            sourceLastModified = file.lastModified(),
                                            destLastModified = existing.modifiedTimeMs,
                                            isDirectory = true,
                                        )
                                    )
                                    if (!shouldReplace) {
                                        skippedCount++
                                        return false
                                    }
                                    diskClient.setTrashed(token, existing.id, trashed = true)
                                    destChildren.removeAll { it.id == existing.id }
                                    replacedCount++
                                }
                                meter.onStatusOnly("Creating folder \"${file.name}\"…", committedBytes)
                                val created = diskClient.createFolder(token, parentDriveId, file.name)
                                destChildren.add(created)
                                createdFolderCount++
                                created.id
                            }

                            var allChildrenTransferred = true
                            val children = file.listFiles().orEmpty().sortedBy { it.name.lowercase(Locale.US) }
                            for (child in children) {
                                if (!uploadPosixRecursively(child, targetSubFolderId)) {
                                    allChildrenTransferred = false
                                }
                            }
                            if (deleteLocalAfterUpload && allChildrenTransferred) {
                                withContext(Dispatchers.IO) {
                                    if (file.exists() && file.listFiles().isNullOrEmpty() && file.delete()) {
                                        localRemoved = true
                                    }
                                }
                            }
                            return allChildrenTransferred
                        } else if (file.isFile) {
                            val fileLen = file.length().coerceAtLeast(0L)
                            var existingIdForOverwrite: String? = null
                            if (existing != null) {
                                val shouldReplace = conflictSession.shouldReplace(
                                    TransferConflict(
                                        fileName = file.name,
                                        sourcePath = file.absolutePath,
                                        destPath = "Google Drive/$targetFolderLabel/${file.name}",
                                        sourceSizeBytes = fileLen,
                                        destSizeBytes = existing.sizeBytes,
                                        sourceLastModified = file.lastModified(),
                                        destLastModified = existing.modifiedTimeMs,
                                        isDirectory = existing.isFolder,
                                    )
                                )
                                if (!shouldReplace) {
                                    skippedCount++
                                    committedBytes += fileLen
                                    meter.onFileCompleted(file.name, committedBytes)
                                    return false
                                }
                                if (!existing.isFolder && !existing.isGoogleWorkspaceDoc) {
                                    existingIdForOverwrite = existing.id
                                } else {
                                    diskClient.setTrashed(token, existing.id, trashed = true)
                                    destChildren.removeAll { it.id == existing.id }
                                }
                                replacedCount++
                            }

                            meter.onFileStarted(file.name, committedBytes)
                            val uploaded = diskClient.uploadLocalFile(
                                accessToken = token,
                                parentId = parentDriveId,
                                file = file,
                                mimeType = guessMimeType(file.name),
                                existingFileId = existingIdForOverwrite,
                                onBytesProgress = { fileBytes ->
                                    meter.onBytes(file.name, committedBytes + fileBytes)
                                },
                            )
                            destChildren.removeAll { it.id == uploaded.id }
                            destChildren.add(uploaded)
                            committedBytes += fileLen
                            uploadedFileCount++
                            meter.onFileCompleted(file.name, committedBytes)
                            if (deleteLocalAfterUpload) {
                                withContext(Dispatchers.IO) {
                                    if (file.delete()) localRemoved = true
                                }
                            }
                            return true
                        }
                        return true
                    }

                    suspend fun uploadSafRecursively(node: SafSourceNode, parentDriveId: String): Boolean {
                        val destChildren = getDriveChildren(parentDriveId)
                        val existing = destChildren.firstOrNull {
                            !it.trashed && it.name.equals(node.name, ignoreCase = false)
                        }
                        if (node.isDirectory) {
                            val targetSubFolderId = if (existing != null && existing.isFolder) {
                                existing.id
                            } else {
                                if (existing != null) {
                                    val shouldReplace = conflictSession.shouldReplace(
                                        TransferConflict(
                                            fileName = node.name,
                                            sourcePath = node.uri.toString(),
                                            destPath = "Google Drive/$targetFolderLabel/${node.name}",
                                            sourceSizeBytes = 0L,
                                            destSizeBytes = existing.sizeBytes,
                                            sourceLastModified = node.lastModified,
                                            destLastModified = existing.modifiedTimeMs,
                                            isDirectory = true,
                                        )
                                    )
                                    if (!shouldReplace) {
                                        skippedCount++
                                        return false
                                    }
                                    diskClient.setTrashed(token, existing.id, trashed = true)
                                    destChildren.removeAll { it.id == existing.id }
                                    replacedCount++
                                }
                                meter.onStatusOnly("Creating folder \"${node.name}\"…", committedBytes)
                                val created = diskClient.createFolder(token, parentDriveId, node.name)
                                destChildren.add(created)
                                createdFolderCount++
                                created.id
                            }

                            var allChildrenTransferred = true
                            for (child in node.children) {
                                if (!uploadSafRecursively(child, targetSubFolderId)) {
                                    allChildrenTransferred = false
                                }
                            }
                            if (deleteLocalAfterUpload && allChildrenTransferred) {
                                withContext(Dispatchers.IO) {
                                    if (runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, node.uri) }.getOrDefault(false)) {
                                        localRemoved = true
                                    }
                                }
                            }
                            return allChildrenTransferred
                        } else {
                            var existingIdForOverwrite: String? = null
                            if (existing != null) {
                                val shouldReplace = conflictSession.shouldReplace(
                                    TransferConflict(
                                        fileName = node.name,
                                        sourcePath = node.uri.toString(),
                                        destPath = "Google Drive/$targetFolderLabel/${node.name}",
                                        sourceSizeBytes = node.sizeBytes.coerceAtLeast(0L),
                                        destSizeBytes = existing.sizeBytes,
                                        sourceLastModified = node.lastModified,
                                        destLastModified = existing.modifiedTimeMs,
                                        isDirectory = existing.isFolder,
                                    )
                                )
                                if (!shouldReplace) {
                                    skippedCount++
                                    committedBytes += node.sizeBytes.coerceAtLeast(0L)
                                    meter.onFileCompleted(node.name, committedBytes)
                                    return false
                                }
                                if (!existing.isFolder && !existing.isGoogleWorkspaceDoc) {
                                    existingIdForOverwrite = existing.id
                                } else {
                                    diskClient.setTrashed(token, existing.id, trashed = true)
                                    destChildren.removeAll { it.id == existing.id }
                                }
                                replacedCount++
                            }

                            meter.onFileStarted(node.name, committedBytes)
                            var lastBytes = 0L
                            val mime = node.mimeType.ifBlank { guessMimeType(node.name) }
                            val input = appContext.contentResolver.openInputStream(node.uri)
                                ?: error("Unable to read \"${node.name}\" from USB storage.")
                            val uploaded = input.use { stream ->
                                diskClient.uploadFile(
                                    accessToken = token,
                                    parentId = parentDriveId,
                                    fileName = node.name,
                                    mimeType = mime,
                                    sizeBytes = node.sizeBytes.takeIf { it >= 0L } ?: -1L,
                                    inputStream = stream,
                                    existingFileId = existingIdForOverwrite,
                                    onBytesProgress = { fileBytes ->
                                        lastBytes = fileBytes
                                        meter.onBytes(node.name, committedBytes + fileBytes)
                                    },
                                )
                            }
                            destChildren.removeAll { it.id == uploaded.id }
                            destChildren.add(uploaded)
                            committedBytes += maxOf(node.sizeBytes, lastBytes)
                            uploadedFileCount++
                            meter.onFileCompleted(node.name, committedBytes)
                            if (deleteLocalAfterUpload) {
                                withContext(Dispatchers.IO) {
                                    if (runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, node.uri) }.getOrDefault(false)) {
                                        localRemoved = true
                                    }
                                }
                            }
                            return true
                        }
                    }

                    validItems.forEach { item ->
                        if (item.isSafUri) {
                            val node = safPlans[item.path] ?: return@forEach
                            uploadSafRecursively(node, targetFolderId)
                        } else {
                            val file = File(item.path)
                            uploadPosixRecursively(file, targetFolderId)
                        }
                    }

                    val verb = if (deleteLocalAfterUpload) "Moved" else "Uploaded"
                    val summary = buildString {
                        when {
                            uploadedFileCount == 0 && createdFolderCount == 0 && skippedCount > 0 ->
                                append("Skipped $skippedCount conflicting item(s)")
                            createdFolderCount > 0 -> {
                                append("$verb $uploadedFileCount file(s) & $createdFolderCount folder(s) to $targetFolderLabel")
                                if (replacedCount > 0) append(" ($replacedCount replaced)")
                                if (skippedCount > 0) append(", $skippedCount skipped")
                            }
                            uploadedFileCount == 1 && skippedCount == 0 -> {
                                append("$verb \"${validItems.first().name}\" to $targetFolderLabel")
                                if (replacedCount > 0) append(" (replaced)")
                            }
                            else -> {
                                append("$verb $uploadedFileCount file(s) to $targetFolderLabel")
                                if (replacedCount > 0) append(" ($replacedCount replaced)")
                                if (skippedCount > 0) append(", $skippedCount skipped")
                            }
                        }
                    }
                    if (uploadedFileCount > 0 || createdFolderCount > 0) {
                        recordTransfer(
                            title = summary,
                            subtitle = if (deleteLocalAfterUpload) {
                                "Moved to Google Drive"
                            } else {
                                "Direct upload to mounted Google Drive disk"
                            },
                            direction = DriveTransferDirection.SENT,
                        )
                    }
                    appLogger.log(
                        AppLogCategory.DRIVE,
                        "Drive ${if (deleteLocalAfterUpload) "move-upload" else "upload"} finished: files=$uploadedFileCount, folders=$createdFolderCount, replaced=$replacedCount, skipped=$skippedCount",
                    )
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            transferProgress = null,
                            activeTransfer = null,
                            isTransferBackgrounded = false,
                            activeConflict = null,
                            localFilesChangedNonce = if (localRemoved) it.localFilesChangedNonce + 1L else it.localFilesChangedNonce,
                        )
                    }
                    notify(summary)
                    onFinished?.invoke()
                    refreshCurrentFolder(refreshQuota = uploadedFileCount > 0 || createdFolderCount > 0)
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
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

    fun downloadEntryToLocal(
        entry: DriveDiskEntry,
        destinationDirPath: String,
        moveFromDrive: Boolean = false,
        destinationSafTreeUri: String? = null,
        destinationLabelOverride: String? = null,
    ) {
        downloadEntriesToLocal(
            entries = listOf(entry),
            destinationDirPath = destinationDirPath,
            moveFromDrive = moveFromDrive,
            clearClipboardOnSuccess = false,
            destinationSafTreeUri = destinationSafTreeUri,
            destinationLabelOverride = destinationLabelOverride,
        )
    }

    private sealed interface PlannedDownloadNode {
        data class FileNode(val entry: DriveDiskEntry) : PlannedDownloadNode
        data class FolderNode(val entry: DriveDiskEntry, val children: List<PlannedDownloadNode>) : PlannedDownloadNode
    }

    /**
     * Downloads (or moves, when [moveFromDrive] is true) one or more Google Drive files or entire
     * folder trees into Internal Storage OR USB Storage (both POSIX directories and SAF `content://`
     * USB trees) with Range-resumable streaming and live size/speed progress tracking.
     */
    fun downloadEntriesToLocal(
        entries: List<DriveDiskEntry>,
        destinationDirPath: String,
        moveFromDrive: Boolean = false,
        clearClipboardOnSuccess: Boolean = false,
        destinationSafTreeUri: String? = null,
        destinationLabelOverride: String? = null,
    ) {
        val valid = entries.filterNot { it.trashed }
        if (valid.isEmpty() || _uiState.value.isBusy) return
        val opLabel = if (moveFromDrive) "Moving" else "Downloading"
        val destIsSaf = destinationDirPath.startsWith("content://") && !destinationSafTreeUri.isNullOrBlank()

        activeTransferJob = viewModelScope.launch {
            try {
                val destDir = if (!destIsSaf) {
                    withContext(Dispatchers.IO) { resolveWritableDestinationDir(destinationDirPath) }
                } else {
                    null
                }
                val destLabel = destinationLabelOverride?.takeIf { it.isNotBlank() } ?: when {
                    destIsSaf -> "USB Storage"
                    destDir != null -> when (destDir.absolutePath.trimEnd('/')) {
                        "/storage/emulated/0", "/sdcard" -> "Internal Storage"
                        else -> destDir.name.ifBlank { "Internal Storage" }
                    }
                    else -> "Internal Storage"
                }
                val prepProgress = TransferProgressState(
                    operationLabel = opLabel,
                    destinationName = destLabel,
                    currentFileName = valid.first().name,
                    completedFiles = 0,
                    totalFiles = valid.size,
                    bytesTransferred = 0L,
                    totalBytes = 0L,
                    speedBytesPerSec = 0L,
                    isPreparing = true,
                )
                _uiState.update {
                    it.copy(
                        isBusy = true,
                        busyLabel = "Preparing $opLabel to $destLabel…",
                        transferProgress = 0f,
                        activeTransfer = prepProgress,
                        isTransferBackgrounded = false,
                        error = null,
                    )
                }
                if (backgroundOpsEnabled) {
                    FolioTransferService.startOrUpdate(appContext, prepProgress, ::cancelActiveTransfer)
                }
                runWithToken(
                    onError = { msg ->
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                busyLabel = null,
                                transferProgress = null,
                                activeTransfer = null,
                                isTransferBackgrounded = false,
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
                    val conflictSession = DriveConflictSession(
                        onPauseClock = meter::pauseClock,
                        onResumeClock = meter::resumeClock,
                    )

                    var committedBytes = 0L
                    var downloadedFileCount = 0
                    var createdFolderCount = 0
                    var replacedCount = 0
                    var skippedCount = 0
                    var driveRemovedAny = false
                    var lastSavedName = valid.first().name

                    suspend fun executePosixNode(node: PlannedDownloadNode, targetLocalDir: File): Boolean {
                        return when (node) {
                            is PlannedDownloadNode.FolderNode -> {
                                val safeName = node.entry.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "Drive Folder" }
                                val subDir = File(targetLocalDir, safeName)
                                if (subDir.exists() && !subDir.isDirectory) {
                                    val shouldReplace = conflictSession.shouldReplace(
                                        TransferConflict(
                                            fileName = safeName,
                                            sourcePath = "Google Drive/${node.entry.name}",
                                            destPath = subDir.absolutePath,
                                            sourceSizeBytes = 0L,
                                            destSizeBytes = subDir.length(),
                                            sourceLastModified = node.entry.modifiedTimeMs,
                                            destLastModified = subDir.lastModified(),
                                            isDirectory = true,
                                        )
                                    )
                                    if (!shouldReplace) {
                                        skippedCount++
                                        return false
                                    }
                                    withContext(Dispatchers.IO) { subDir.delete() }
                                    replacedCount++
                                }
                                val newlyCreated = !subDir.exists()
                                if (newlyCreated) {
                                    withContext(Dispatchers.IO) { subDir.mkdirs() }
                                    createdFolderCount++
                                }
                                lastSavedName = subDir.name
                                meter.onStatusOnly(
                                    if (newlyCreated) "Creating folder \"${node.entry.name}\"…" else "Merging folder \"${node.entry.name}\"…",
                                    committedBytes,
                                )
                                var allChildrenDone = true
                                for (child in node.children) {
                                    if (!executePosixNode(child, subDir)) {
                                        allChildrenDone = false
                                    }
                                }
                                if (moveFromDrive && allChildrenDone) {
                                    diskClient.setTrashed(token, node.entry.id, trashed = true)
                                    driveRemovedAny = true
                                }
                                allChildrenDone
                            }
                            is PlannedDownloadNode.FileNode -> {
                                val entry = node.entry
                                val resolvedName = diskClient.resolveDownloadFileName(entry)
                                val existingTarget = File(targetLocalDir, resolvedName)
                                var shouldOverwrite = false
                                if (existingTarget.exists()) {
                                    val shouldReplace = conflictSession.shouldReplace(
                                        TransferConflict(
                                            fileName = resolvedName,
                                            sourcePath = "Google Drive/${entry.name}",
                                            destPath = existingTarget.absolutePath,
                                            sourceSizeBytes = entry.sizeBytes.coerceAtLeast(0L),
                                            destSizeBytes = if (existingTarget.isDirectory) 0L else existingTarget.length().coerceAtLeast(0L),
                                            sourceLastModified = entry.modifiedTimeMs,
                                            destLastModified = existingTarget.lastModified(),
                                            isDirectory = existingTarget.isDirectory,
                                        )
                                    )
                                    if (!shouldReplace) {
                                        skippedCount++
                                        committedBytes += entry.sizeBytes.coerceAtLeast(0L)
                                        meter.onFileCompleted(resolvedName, committedBytes)
                                        return false
                                    }
                                    shouldOverwrite = true
                                    replacedCount++
                                }

                                meter.onFileStarted(resolvedName, committedBytes)
                                val savedFile = diskClient.downloadFileToDir(
                                    accessToken = token,
                                    entry = entry,
                                    destDir = targetLocalDir,
                                    overwrite = shouldOverwrite,
                                    onBytesProgress = { fileBytes ->
                                        meter.onBytes(resolvedName, committedBytes + fileBytes)
                                    },
                                )
                                committedBytes += maxOf(entry.sizeBytes.coerceAtLeast(0L), savedFile.length())
                                downloadedFileCount++
                                lastSavedName = savedFile.name
                                meter.onFileCompleted(resolvedName, committedBytes)
                                if (moveFromDrive) {
                                    diskClient.setTrashed(token, entry.id, trashed = true)
                                    driveRemovedAny = true
                                }
                                true
                            }
                        }
                    }

                    suspend fun executeSafNode(node: PlannedDownloadNode, treeUri: Uri, parentDocId: String): Boolean {
                        return when (node) {
                            is PlannedDownloadNode.FolderNode -> {
                                val safeName = node.entry.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "Drive Folder" }
                                val existing = withContext(Dispatchers.IO) {
                                    findExistingSafChild(treeUri, parentDocId, safeName)
                                }
                                val targetFolderDocId = if (existing != null && existing.isDirectory) {
                                    meter.onStatusOnly("Merging folder \"${node.entry.name}\"…", committedBytes)
                                    existing.docId
                                } else {
                                    if (existing != null) {
                                        val shouldReplace = conflictSession.shouldReplace(
                                            TransferConflict(
                                                fileName = safeName,
                                                sourcePath = "Google Drive/${node.entry.name}",
                                                destPath = existing.uri.toString(),
                                                sourceSizeBytes = 0L,
                                                destSizeBytes = existing.sizeBytes,
                                                sourceLastModified = node.entry.modifiedTimeMs,
                                                destLastModified = existing.lastModified,
                                                isDirectory = true,
                                            )
                                        )
                                        if (!shouldReplace) {
                                            skippedCount++
                                            return false
                                        }
                                        withContext(Dispatchers.IO) {
                                            runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, existing.uri) }
                                        }
                                        replacedCount++
                                    }
                                    meter.onStatusOnly("Creating folder \"${node.entry.name}\"…", committedBytes)
                                    val createdId = withContext(Dispatchers.IO) {
                                        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                                        val createdUri = DocumentsContract.createDocument(
                                            appContext.contentResolver,
                                            parentUri,
                                            DocumentsContract.Document.MIME_TYPE_DIR,
                                            safeName,
                                        ) ?: error("Unable to create folder \"$safeName\" on USB storage.")
                                        DocumentsContract.getDocumentId(createdUri)
                                    }
                                    createdFolderCount++
                                    createdId
                                }
                                lastSavedName = safeName
                                var allChildrenDone = true
                                for (child in node.children) {
                                    if (!executeSafNode(child, treeUri, targetFolderDocId)) {
                                        allChildrenDone = false
                                    }
                                }
                                if (moveFromDrive && allChildrenDone) {
                                    diskClient.setTrashed(token, node.entry.id, trashed = true)
                                    driveRemovedAny = true
                                }
                                allChildrenDone
                            }
                            is PlannedDownloadNode.FileNode -> {
                                val entry = node.entry
                                val resolvedName = diskClient.resolveDownloadFileName(entry)
                                val existing = withContext(Dispatchers.IO) {
                                    findExistingSafChild(treeUri, parentDocId, resolvedName)
                                }
                                var existingUriToReplace: Uri? = null
                                if (existing != null) {
                                    val shouldReplace = conflictSession.shouldReplace(
                                        TransferConflict(
                                            fileName = resolvedName,
                                            sourcePath = "Google Drive/${entry.name}",
                                            destPath = existing.uri.toString(),
                                            sourceSizeBytes = entry.sizeBytes.coerceAtLeast(0L),
                                            destSizeBytes = existing.sizeBytes,
                                            sourceLastModified = entry.modifiedTimeMs,
                                            destLastModified = existing.lastModified,
                                            isDirectory = existing.isDirectory,
                                        )
                                    )
                                    if (!shouldReplace) {
                                        skippedCount++
                                        committedBytes += entry.sizeBytes.coerceAtLeast(0L)
                                        meter.onFileCompleted(resolvedName, committedBytes)
                                        return false
                                    }
                                    existingUriToReplace = existing.uri
                                    replacedCount++
                                }

                                meter.onFileStarted(resolvedName, committedBytes)
                                var lastFileBytes = 0L
                                val savedName = diskClient.downloadFileToSafDir(
                                    context = appContext,
                                    accessToken = token,
                                    entry = entry,
                                    treeUri = treeUri,
                                    parentDocId = parentDocId,
                                    existingDocUri = existingUriToReplace,
                                    onBytesProgress = { fileBytes ->
                                        lastFileBytes = fileBytes
                                        meter.onBytes(resolvedName, committedBytes + fileBytes)
                                    },
                                )
                                committedBytes += maxOf(entry.sizeBytes.coerceAtLeast(0L), lastFileBytes)
                                downloadedFileCount++
                                lastSavedName = savedName
                                meter.onFileCompleted(resolvedName, committedBytes)
                                if (moveFromDrive) {
                                    diskClient.setTrashed(token, entry.id, trashed = true)
                                    driveRemovedAny = true
                                }
                                true
                            }
                        }
                    }

                    if (destIsSaf) {
                        val treeUri = Uri.parse(destinationSafTreeUri!!)
                        val parentDocId = runCatching {
                            DocumentsContract.getDocumentId(Uri.parse(destinationDirPath))
                        }.getOrElse {
                            DocumentsContract.getTreeDocumentId(treeUri)
                        }
                        plannedNodes.forEach { node ->
                            executeSafNode(node, treeUri, parentDocId)
                        }
                    } else {
                        plannedNodes.forEach { node ->
                            executePosixNode(node, destDir!!)
                        }
                    }

                    val verb = if (moveFromDrive) "Moved" else "Downloaded"
                    val summary = buildString {
                        when {
                            downloadedFileCount == 0 && createdFolderCount == 0 && skippedCount > 0 ->
                                append("Skipped $skippedCount conflicting item(s)")
                            createdFolderCount > 0 -> {
                                append("$verb $downloadedFileCount file(s) & $createdFolderCount folder(s) to $destLabel")
                                if (replacedCount > 0) append(" ($replacedCount replaced)")
                                if (skippedCount > 0) append(", $skippedCount skipped")
                            }
                            downloadedFileCount == 1 && skippedCount == 0 -> {
                                append("$verb \"$lastSavedName\" to $destLabel")
                                if (replacedCount > 0) append(" (replaced)")
                            }
                            else -> {
                                append("$verb $downloadedFileCount file(s) to $destLabel")
                                if (replacedCount > 0) append(" ($replacedCount replaced)")
                                if (skippedCount > 0) append(", $skippedCount skipped")
                            }
                        }
                    }
                    if (downloadedFileCount > 0 || createdFolderCount > 0) {
                        recordTransfer(
                            title = summary,
                            subtitle = if (moveFromDrive) "Moved from Drive to $destLabel" else "Saved to $destLabel",
                            direction = DriveTransferDirection.IMPORTED,
                        )
                    }
                    appLogger.log(
                        AppLogCategory.DRIVE,
                        "Drive ${if (moveFromDrive) "move-download" else "download"} finished: files=$downloadedFileCount, folders=$createdFolderCount, replaced=$replacedCount, skipped=$skippedCount",
                    )
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            transferProgress = null,
                            activeTransfer = null,
                            isTransferBackgrounded = false,
                            activeConflict = null,
                            selectedEntryIds = emptySet(),
                            clipboard = if (clearClipboardOnSuccess) null else it.clipboard,
                            localFilesChangedNonce = if (downloadedFileCount > 0 || createdFolderCount > 0) {
                                it.localFilesChangedNonce + 1L
                            } else {
                                it.localFilesChangedNonce
                            },
                        )
                    }
                    notify(summary)
                    if (driveRemovedAny) {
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
                        isTransferBackgrounded = false,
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
                                isTransferBackgrounded = false,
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
                    appLogger.log(
                        AppLogCategory.DRIVE,
                        "Opened Google Drive file in viewer (${fileItem.type.label}, ${AppLogSanitizer.describeFileExtension(cachedFile.name)}, ${formatFileSize(cachedFile.length())})",
                    )
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            transferProgress = null,
                            activeTransfer = null,
                            isTransferBackgrounded = false,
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
                        isTransferBackgrounded = false,
                    )
                }
            } finally {
                activeTransferJob = null
                FolioTransferService.stop(appContext)
            }
        }
    }

    private inner class DriveTransferMeter(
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
            _uiState.update {
                it.copy(
                    busyLabel = "$operationLabel \"$fileName\"…",
                    transferProgress = progressState.progressFraction,
                    activeTransfer = progressState,
                )
            }
            if (backgroundOpsEnabled || _uiState.value.isTransferBackgrounded) {
                FolioTransferService.startOrUpdate(
                    context = appContext,
                    progress = progressState,
                    onCancelRequested = ::cancelActiveTransfer,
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
                appLogger.log(
                    AppLogCategory.DRIVE,
                    "Renamed Google Drive ${if (entry.isFolder) "folder" else "file"} (${AppLogSanitizer.describeFileExtension(trimmed)})",
                )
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
                appLogger.log(AppLogCategory.DRIVE, "Moved ${entries.size} item(s) to Google Drive Trash")
                _uiState.update { it.copy(isBusy = false, busyLabel = null, selectedEntryIds = emptySet()) }
                notify("Moved $label to Drive Trash")
                refreshCurrentFolder(refreshQuota = true)
            }
        }
    }

    fun restoreEntry(entry: DriveDiskEntry) {
        restoreEntries(listOf(entry))
    }

    fun restoreEntries(entries: List<DriveDiskEntry>) {
        if (entries.isEmpty() || _uiState.value.isBusy) return
        val label = if (entries.size == 1) "\"${entries.first().name}\"" else "${entries.size} items"
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyLabel = "Restoring $label…", error = null) }
            runWithToken(
                onError = { msg ->
                    _uiState.update { it.copy(isBusy = false, busyLabel = null, error = msg) }
                    notify(msg)
                },
            ) { token ->
                entries.forEach { entry ->
                    diskClient.setTrashed(token, entry.id, trashed = false)
                }
                appLogger.log(AppLogCategory.DRIVE, "Restored ${entries.size} item(s) from Google Drive Trash")
                _uiState.update { it.copy(isBusy = false, busyLabel = null, selectedEntryIds = emptySet()) }
                notify("Restored $label")
                refreshCurrentFolder(refreshQuota = true)
            }
        }
    }

    fun deleteEntryPermanently(entry: DriveDiskEntry) {
        deleteEntriesPermanently(listOf(entry))
    }

    fun deleteEntriesPermanently(entries: List<DriveDiskEntry>) {
        if (entries.isEmpty() || _uiState.value.isBusy) return
        val label = if (entries.size == 1) "\"${entries.first().name}\"" else "${entries.size} items"
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyLabel = "Deleting $label forever…", error = null) }
            runWithToken(
                onError = { msg ->
                    _uiState.update { it.copy(isBusy = false, busyLabel = null, error = msg) }
                    notify(msg)
                },
            ) { token ->
                entries.forEach { entry ->
                    diskClient.deletePermanently(token, entry.id)
                }
                appLogger.log(AppLogCategory.DRIVE, "Permanently deleted ${entries.size} item(s) from Google Drive")
                _uiState.update { it.copy(isBusy = false, busyLabel = null, selectedEntryIds = emptySet()) }
                notify("Deleted $label permanently")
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
        activeTransferJob = viewModelScope.launch {
            try {
                val prepProgress = TransferProgressState(
                    operationLabel = "Packing ZIP",
                    destinationName = "Google Drive",
                    currentFileName = "Scanning \"$label\"…",
                    completedFiles = 0,
                    totalFiles = targets.size,
                    bytesTransferred = 0L,
                    totalBytes = 0L,
                    speedBytesPerSec = 0L,
                    isPreparing = true,
                )
                _uiState.update {
                    it.copy(
                        isBusy = true,
                        busyLabel = "Packing \"$label\" as ZIP…",
                        transferProgress = 0f,
                        activeTransfer = prepProgress,
                        isTransferBackgrounded = false,
                        error = null,
                    )
                }
                if (backgroundOpsEnabled) {
                    FolioTransferService.startOrUpdate(appContext, prepProgress, ::cancelActiveTransfer)
                }

                var meter: DriveTransferMeter? = null
                GoogleDriveShareHelper.packAndSendAsZipViaDriveApp(
                    context = appContext,
                    targets = targets,
                    getShareUri = getShareUri,
                    onTotalPlanned = { totalFiles, totalBytes ->
                        meter = DriveTransferMeter(
                            operationLabel = "Packing ZIP",
                            destinationName = "Google Drive",
                            totalFiles = totalFiles,
                            totalBytes = totalBytes,
                        )
                    },
                    onFileStarted = { name, bytes -> meter?.onFileStarted(name, bytes) },
                    onBytesProgress = { name, bytes -> meter?.onBytes(name, bytes) },
                    onFileCompleted = { name, bytes -> meter?.onFileCompleted(name, bytes) },
                )
                    .onSuccess { msg ->
                        recordTransfer(
                            title = "Sent \"$label.zip\" to Google Drive",
                            subtitle = "Full folder tree preserved as ZIP",
                            direction = DriveTransferDirection.SENT,
                        )
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                busyLabel = null,
                                transferProgress = null,
                                activeTransfer = null,
                                isTransferBackgrounded = false,
                            )
                        }
                        notify(msg)
                        onFinished?.invoke()
                    }
                    .onFailure { err ->
                        val msg = err.localizedMessage ?: "Failed to pack folder for Google Drive"
                        appLogger.log(AppLogCategory.DRIVE, "Pack ZIP failed: $msg", level = AppLogLevel.ERROR)
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                busyLabel = null,
                                transferProgress = null,
                                activeTransfer = null,
                                isTransferBackgrounded = false,
                                error = msg,
                            )
                        }
                        notify(msg)
                    }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
                        activeTransfer = null,
                        isTransferBackgrounded = false,
                    )
                }
            } finally {
                activeTransferJob = null
                FolioTransferService.stop(appContext)
            }
        }
    }

    fun sendFileItemsAsFiles(
        items: List<FileItem>,
        getShareUri: (File) -> Uri,
        onFinished: (() -> Unit)? = null,
    ) {
        val safUris = items.filter { it.isSafUri && !it.isDirectory }.map { Uri.parse(it.path) }
        val localTargets = items.filterNot { it.isSafUri }.map { File(it.path) }
        if (safUris.isNotEmpty() && localTargets.isEmpty()) {
            sendPickedUrisToDrive(safUris)
            onFinished?.invoke()
            return
        }
        sendLocalTargetsAsFiles(localTargets, getShareUri, onFinished)
    }

    fun sendFileItemsAsZip(
        items: List<FileItem>,
        getShareUri: (File) -> Uri,
        onFinished: (() -> Unit)? = null,
    ) {
        val localTargets = items.filterNot { it.isSafUri }.map { File(it.path) }
        if (localTargets.isEmpty()) {
            notify("Select individual files from USB storage to send to Google Drive.")
            return
        }
        sendLocalTargetsAsZip(localTargets, getShareUri, onFinished)
    }

    fun importFromGoogleDrive(uris: List<Uri>, destinationDirPath: String) {
        if (uris.isEmpty() || _uiState.value.isBusy) return
        activeTransferJob = viewModelScope.launch {
            try {
                val destDir = withContext(Dispatchers.IO) { resolveWritableDestinationDir(destinationDirPath) }
                val destLabel = when (destDir.absolutePath.trimEnd('/')) {
                    "/storage/emulated/0", "/sdcard" -> "Internal Storage"
                    else -> destDir.name.ifBlank { "Internal Storage" }
                }
                val prepProgress = TransferProgressState(
                    operationLabel = "Importing",
                    destinationName = destLabel,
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
                        isBusy = true,
                        busyLabel = "Importing ${uris.size} file${if (uris.size == 1) "" else "s"} from Google Drive…",
                        transferProgress = 0f,
                        activeTransfer = prepProgress,
                        isTransferBackgrounded = false,
                        error = null,
                    )
                }
                if (backgroundOpsEnabled) {
                    FolioTransferService.startOrUpdate(appContext, prepProgress, ::cancelActiveTransfer)
                }

                data class PlannedImport(val uri: Uri, val safeName: String, val size: Long, val lastMod: Long)
                val planned = withContext(Dispatchers.IO) {
                    uris.map { uri ->
                        val rawName = queryDisplayName(uri) ?: "drive_file_${System.currentTimeMillis()}"
                        val clean = rawName.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "drive_file" }
                        PlannedImport(uri, clean, queryFileSize(uri).coerceAtLeast(0L), queryLastModified(uri))
                    }
                }
                val totalBytes = planned.sumOf { it.size }
                val meter = DriveTransferMeter(
                    operationLabel = "Importing",
                    destinationName = destLabel,
                    totalFiles = planned.size,
                    totalBytes = totalBytes,
                )
                val conflictSession = DriveConflictSession(
                    onPauseClock = meter::pauseClock,
                    onResumeClock = meter::resumeClock,
                )
                val importedNames = mutableListOf<String>()
                var committedBytes = 0L
                var replacedCount = 0
                var skippedCount = 0

                for (item in planned) {
                    currentCoroutineContext().ensureActive()
                    val safeName = item.safeName
                    val target = File(destDir, safeName)
                    if (target.exists()) {
                        val shouldReplace = conflictSession.shouldReplace(
                            TransferConflict(
                                fileName = safeName,
                                sourcePath = item.uri.toString(),
                                destPath = target.absolutePath,
                                sourceSizeBytes = item.size,
                                destSizeBytes = if (target.isDirectory) 0L else target.length().coerceAtLeast(0L),
                                sourceLastModified = item.lastMod,
                                destLastModified = target.lastModified(),
                                isDirectory = target.isDirectory,
                            )
                        )
                        if (!shouldReplace) {
                            skippedCount++
                            committedBytes += item.size
                            meter.onFileCompleted(safeName, committedBytes)
                            continue
                        }
                        replacedCount++
                    }

                    meter.onFileStarted(safeName, committedBytes)
                    val copiedFileBytes = withContext(Dispatchers.IO) {
                        val ctx = currentCoroutineContext()
                        val tempOut = File(destDir, ".folio_imp_${java.util.UUID.randomUUID().toString().take(8)}_$safeName")
                        var fileBytes = 0L
                        try {
                            appContext.contentResolver.openInputStream(item.uri)?.use { input ->
                                BufferedOutputStream(FileOutputStream(tempOut), 64 * 1024).use { output ->
                                    val buffer = ByteArray(64 * 1024)
                                    while (true) {
                                        ctx.ensureActive()
                                        val read = input.read(buffer)
                                        if (read <= 0) break
                                        output.write(buffer, 0, read)
                                        fileBytes += read
                                        meter.onBytes(safeName, committedBytes + fileBytes)
                                    }
                                }
                            } ?: error("Unable to read selected Drive file \"$safeName\"")
                            ctx.ensureActive()
                            if (target.exists()) {
                                if (target.isDirectory) target.deleteRecursively() else target.delete()
                            }
                            if (!tempOut.renameTo(target)) {
                                tempOut.copyTo(target, overwrite = true)
                                tempOut.delete()
                            }
                            fileBytes
                        } catch (t: Throwable) {
                            runCatching { tempOut.delete() }
                            throw t
                        }
                    }
                    committedBytes += if (item.size > 0L) item.size else copiedFileBytes
                    meter.onFileCompleted(safeName, committedBytes)
                    importedNames.add(target.name)
                }

                val count = importedNames.size
                val summary = buildString {
                    when {
                        count == 0 && skippedCount > 0 -> append("Skipped $skippedCount conflicting file(s)")
                        count == 1 -> {
                            append("Imported \"${importedNames.first()}\" into $destLabel")
                            if (replacedCount > 0) append(" (overwritten)")
                            if (skippedCount > 0) append(", $skippedCount skipped")
                        }
                        else -> {
                            append("Imported $count files into $destLabel")
                            if (replacedCount > 0) append(" ($replacedCount overwritten)")
                            if (skippedCount > 0) append(", $skippedCount skipped")
                        }
                    }
                }
                appLogger.log(
                    AppLogCategory.DRIVE,
                    "Imported from Drive: files=$count, replaced=$replacedCount, skipped=$skippedCount",
                )
                if (count > 0) {
                    recordTransfer(
                        title = if (count == 1) "Imported \"${importedNames.first()}\"" else "Imported $count files from Drive",
                        subtitle = "Saved to $destLabel",
                        direction = DriveTransferDirection.IMPORTED,
                    )
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
                        activeTransfer = null,
                        isTransferBackgrounded = false,
                        activeConflict = null,
                        localFilesChangedNonce = if (count > 0) it.localFilesChangedNonce + 1L else it.localFilesChangedNonce,
                    )
                }
                notify(summary)
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
                        activeTransfer = null,
                        isTransferBackgrounded = false,
                        activeConflict = null,
                    )
                }
            } catch (err: Exception) {
                val msg = err.localizedMessage ?: "Failed to import from Google Drive"
                appLogger.log(AppLogCategory.DRIVE, "Drive import failed: $msg", level = AppLogLevel.ERROR)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyLabel = null,
                        transferProgress = null,
                        activeTransfer = null,
                        isTransferBackgrounded = false,
                        activeConflict = null,
                        error = msg,
                    )
                }
                notify(msg)
            } finally {
                activeTransferJob = null
                FolioTransferService.stop(appContext)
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

    private fun queryLastModified(uri: Uri): Long {
        return runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                null,
                null,
                null,
            )?.use { cursor ->
                val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                if (idx >= 0 && cursor.moveToFirst() && !cursor.isNull(idx)) cursor.getLong(idx) else 0L
            }
        }.getOrNull() ?: 0L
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
            "doc", "docx", "rtf", "odt" -> FileType.WORD
            "xls", "xlsx", "ods" -> FileType.EXCEL
            "ppt", "pptx", "odp" -> FileType.POWERPOINT
            "md", "markdown" -> FileType.MARKDOWN
            "csv", "tsv" -> FileType.CSV
            "txt", "log" -> FileType.TEXT
            "png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif", "avif", "svg" -> FileType.IMAGE
            "mp4", "mkv", "mov", "webm", "avi", "m4v" -> FileType.VIDEO
            "mp3", "wav", "flac", "ogg", "m4a", "aac", "opus" -> FileType.AUDIO
            "zip", "7z", "rar", "tar", "gz", "tgz", "bz2", "xz" -> FileType.ARCHIVE
            "apk", "apks", "xapk" -> FileType.APK
            "json", "xml", "html", "htm", "css", "kt", "java", "py", "js", "ts", "tsx", "jsx", "c", "cpp", "h", "sh", "yaml", "yml", "toml", "ini", "sql" -> FileType.CODE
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
