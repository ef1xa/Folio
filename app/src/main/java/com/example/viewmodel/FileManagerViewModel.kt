package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppLogCategory
import com.example.data.AppLogEntry
import com.example.data.AppLogLevel
import com.example.data.AppLogSanitizer
import com.example.data.AppLogger
import com.example.data.ArchiveManager
import com.example.data.FileRepository
import com.example.data.RootAvailability
import com.example.data.RootFilePermissions
import com.example.data.RootMountInfo
import com.example.data.RootShellManager
import com.example.data.RootStatus
import com.example.data.SafUsbRepository
import com.example.data.SettingsBackupManager
import com.example.data.StorageCleaner
import com.example.data.StorageCleanerProgress
import com.example.data.StorageCleanerReport
import com.example.data.UserPrefsState
import com.example.data.WorkspacePreferences
import com.example.model.AppTab
import com.example.model.ArchiveCompressionLevel
import com.example.model.ArchiveFormat
import com.example.model.BreadcrumbSegment
import com.example.model.ClipboardMode
import com.example.model.ConflictResolution
import com.example.model.FileClipboard
import com.example.model.FileItem
import com.example.model.FileType
import com.example.model.FilesQuickFilter
import com.example.model.FilesTabConfig
import com.example.model.FolioNotificationClassifier
import com.example.model.FolioNotificationItem
import com.example.model.ROOT_DRIVE_ID
import com.example.model.SortOption
import com.example.model.StorageCategoryStats
import com.example.model.StorageDrive
import com.example.model.ThemeConfig
import com.example.model.TransferConflict
import com.example.model.TransferProgressState
import com.example.model.TrashEntry
import com.example.model.ViewMode
import com.example.model.formatFileSize
import com.example.print.FilePrintService
import com.example.service.FolioTransferService
import com.example.usb.FilesystemFormatter
import com.example.usb.PartitionScheme
import com.example.usb.PartitionTableManager
import com.example.usb.UsbBlockDevice
import com.example.usb.UsbDiskInspection
import com.example.usb.UsbFormatMode
import com.example.usb.UsbFormatProgress
import com.example.usb.UsbHardwareDeviceInfo
import com.example.usb.UsbPartitionDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

sealed interface UndoAction {
    data class RestoreFromTrash(val entries: List<TrashEntry>) : UndoAction
    data class ReverseMove(val movedAbsolutePairs: List<Pair<String, String>>) : UndoAction
}

data class SnackFeedback(
    val id: Long = System.currentTimeMillis(),
    val message: String,
    val undoAction: UndoAction? = null,
)

data class FileManagerUiState(
    val currentTab: AppTab = AppTab.FILES,
    val hasAllFilesAccess: Boolean = false,
    val drives: List<StorageDrive> = emptyList(),
    val activeDriveId: String = "internal_primary",
    val currentDirPath: String = "",
    val canNavigateUp: Boolean = false,
    val breadcrumbs: List<BreadcrumbSegment> = emptyList(),
    val items: List<FileItem> = emptyList(),
    val allFolders: List<FileItem> = emptyList(),
    val recentFiles: List<FileItem> = emptyList(),
    val trashEntries: List<TrashEntry> = emptyList(),
    val storageTotalBytes: Long = 0L,
    val storageBreakdown: List<StorageCategoryStats> = emptyList(),
    val viewMode: ViewMode = ViewMode.LIST,
    val sortOption: SortOption = SortOption.NAME_ASC,
    val showDragTip: Boolean = true,
    val showQuickShelf: Boolean = true,
    val quickShelfHeightDp: Float = 64f,
    val quickShelfSizeLocked: Boolean = false,
    val recentTabsHeightDp: Float = 56f,
    val recentTabsSizeLocked: Boolean = false,
    val dragAndDropEnabled: Boolean = false,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val recentFilter: FileType? = null,
    val selectedPaths: Set<String> = emptySet(),
    val clipboard: FileClipboard? = null,
    val transferProgress: TransferProgressState? = null,
    val isTransferBackgrounded: Boolean = false,
    val activeConflict: TransferConflict? = null,
    val viewingFile: FileItem? = null,
    val viewerSiblingImages: List<FileItem> = emptyList(),
    val viewerSiblingAudio: List<FileItem> = emptyList(),
    val pendingSafGrantDrive: StorageDrive? = null,
    val showPartitionManager: Boolean = false,
    val usbHardwareDevices: List<UsbHardwareDeviceInfo> = emptyList(),
    val usbInspection: UsbDiskInspection? = null,
    val isInspectingUsb: Boolean = false,
    val usbFormatProgress: UsbFormatProgress? = null,
    val usbFormatCompletedSummary: String? = null,
    val usbPartitionError: String? = null,
    val appLoggingEnabled: Boolean = false,
    val appLogEntries: List<AppLogEntry> = emptyList(),
    val showAppLogs: Boolean = false,
    val recycleBinEnabled: Boolean = true,
    val backgroundFileOpsEnabled: Boolean = true,
    val pinnedFoldersEnabled: Boolean = true,
    val pinnedFolders: List<FileItem> = emptyList(),
    val pinnedFolderPaths: Set<String> = emptySet(),
    val storageCleanerEnabled: Boolean = true,
    val showStorageCleaner: Boolean = false,
    val showStorageSpeedTest: Boolean = false,
    val isScanningCleaner: Boolean = false,
    val cleanerProgress: StorageCleanerProgress? = null,
    val cleanerReport: StorageCleanerReport? = null,
    val fileInspectorEnabled: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val showFolderSizes: Boolean = true,
    val showFileTimestamps: Boolean = false,
    val rootModeEnabled: Boolean = false,
    val rootStatus: RootStatus = RootStatus(),
    val isCheckingRoot: Boolean = false,
    val currentRootMountInfo: RootMountInfo? = null,
    val isRemountingRoot: Boolean = false,
    val themeConfig: ThemeConfig = ThemeConfig(),
    val filesTabConfig: FilesTabConfig = FilesTabConfig(),
    val filesQuickFilter: FilesQuickFilter = FilesQuickFilter.ALL,
    val settingsLastSavedAt: Long = 0L,
    val hasSavedSettingsSnapshot: Boolean = false,
    val isLoading: Boolean = true,
    val feedback: SnackFeedback? = null,
    val activeNotification: FolioNotificationItem? = null,
    val notifications: List<FolioNotificationItem> = emptyList(),
) {
    val isMultiSelectMode: Boolean get() = selectedPaths.isNotEmpty()
    val unreadNotificationCount: Int get() = notifications.count { !it.isRead }
    val activeDrive: StorageDrive?
        get() = drives.firstOrNull { it.id == activeDriveId } ?: drives.firstOrNull()
    val isRootDriveActive: Boolean
        get() = activeDrive?.isRoot == true
    val activeRootLabel: String
        get() = activeDrive?.label ?: "Internal Storage"
}

class FileManagerViewModel(application: Application) : AndroidViewModel(application) {

    val repository = FileRepository(application)
    val safUsb = SafUsbRepository(application)
    val rootShell = RootShellManager(application)
    val appLogger = AppLogger.getInstance(application)
    private val preferences = WorkspacePreferences(application)
    private val settingsBackup = SettingsBackupManager(application)

    private var latestPrefs = UserPrefsState()
    private var hadAllFilesAccessBefore: Boolean = repository.hasAllFilesAccess()
    private var refreshJob: Job? = null
    private var secondaryRefreshJob: Job? = null
    private var lastSecondaryRefreshMs: Long = 0L
    private var folderSizeJob: Job? = null
    private var cleanerScanJob: Job? = null
    private var usbPollJob: Job? = null
    private var usbFormatJob: Job? = null
    private val notificationIdSeq = AtomicLong(1L)
    private val notificationUndoActions = LinkedHashMap<Long, UndoAction>()
    private var notificationAutoDismissJob: Job? = null
    private var transferJob: Job? = null
    private var conflictDeferred: CompletableDeferred<ConflictResolution>? = null
    private var viewingSafOrigin: Pair<String, String>? = null // (localCachePath, safDocUri)
    private var viewingRootOrigin: Pair<String, String>? = null // (localCachePath, rootPath)
    private var hasInitializedOnce = false
    private var hasAutoVerifiedRoot = false
    private val lastDirByDrive = LinkedHashMap<String, String>()
    private var pendingStartupRootPath: String? = null

    private val _uiState = MutableStateFlow(
        run {
            val drives = repository.listStorageDrives()
            val root = repository.internalStorageRoot
            FileManagerUiState(
                hasAllFilesAccess = hadAllFilesAccessBefore,
                drives = drives,
                activeDriveId = drives.firstOrNull()?.id ?: "internal_primary",
                currentDirPath = root.absolutePath,
                breadcrumbs = repository.buildBreadcrumbs(root, root, "Internal Storage"),
                hasSavedSettingsSnapshot = settingsBackup.hasSavedSnapshot(),
            )
        }
    )
    val uiState: StateFlow<FileManagerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            preferences.prefsFlow.collectLatest { prefs ->
                val prev = latestPrefs
                latestPrefs = prefs
                appLogger.setEnabled(prefs.appLoggingEnabled)
                _uiState.update {
                    it.copy(
                        viewMode = prefs.viewMode,
                        sortOption = prefs.sortOption,
                        showDragTip = prefs.showDragTip,
                        showQuickShelf = prefs.showQuickShelf,
                        quickShelfHeightDp = prefs.quickShelfHeightDp,
                        quickShelfSizeLocked = prefs.quickShelfSizeLocked,
                        recentTabsHeightDp = prefs.recentTabsHeightDp,
                        recentTabsSizeLocked = prefs.recentTabsSizeLocked,
                        dragAndDropEnabled = prefs.dragAndDropEnabled,
                        appLoggingEnabled = prefs.appLoggingEnabled,
                        recycleBinEnabled = prefs.recycleBinEnabled,
                        backgroundFileOpsEnabled = prefs.backgroundFileOpsEnabled,
                        pinnedFoldersEnabled = prefs.pinnedFoldersEnabled,
                        pinnedFolderPaths = prefs.pinnedFolderPaths.toSet(),
                        storageCleanerEnabled = prefs.storageCleanerEnabled,
                        showStorageCleaner = if (prefs.storageCleanerEnabled) it.showStorageCleaner else false,
                        fileInspectorEnabled = prefs.fileInspectorEnabled,
                        showHiddenFiles = prefs.showHiddenFiles,
                        showFolderSizes = prefs.showFolderSizes,
                        showFileTimestamps = prefs.showFileTimestamps,
                        rootModeEnabled = prefs.rootModeEnabled,
                        themeConfig = prefs.themeConfig,
                        filesTabConfig = prefs.filesTabConfig,
                        filesQuickFilter = if (prefs.filesTabConfig.showCategoryFilterBar) it.filesQuickFilter else FilesQuickFilter.ALL,
                        settingsLastSavedAt = prefs.settingsLastSavedAt,
                        hasSavedSettingsSnapshot = settingsBackup.hasSavedSnapshot(),
                    )
                }
                if (!hasInitializedOnce) {
                    prefs.lastDirByDrive.forEach { (driveId, savedPath) ->
                        if (driveId !in lastDirByDrive) {
                            lastDirByDrive[driveId] = savedPath
                        }
                    }
                    restoreInitialLocationFromPrefs(prefs)
                }
                if (prefs.rootModeEnabled && !hasAutoVerifiedRoot) {
                    hasAutoVerifiedRoot = true
                    recheckRootAccess(silent = true)
                }
                val needsFullReload = !hasInitializedOnce ||
                    prev.sortOption != prefs.sortOption ||
                    prev.showHiddenFiles != prefs.showHiddenFiles ||
                    prev.showFolderSizes != prefs.showFolderSizes ||
                    prev.pinnedFolderPaths != prefs.pinnedFolderPaths ||
                    prev.filesTabConfig.foldersFirst != prefs.filesTabConfig.foldersFirst
                hasInitializedOnce = true
                if (needsFullReload) {
                    refreshAll(forceMetadata = true)
                }
            }
        }
        viewModelScope.launch {
            appLogger.entries.collectLatest { entries ->
                _uiState.update { it.copy(appLogEntries = entries) }
            }
        }
    }

    private fun rememberDriveLocation(driveId: String, path: String, persist: Boolean = true) {
        val cleanDrive = driveId.trim()
        val cleanPath = path.trim()
        if (cleanDrive.isEmpty() || cleanPath.isEmpty()) return
        lastDirByDrive[cleanDrive] = cleanPath
        if (persist) {
            viewModelScope.launch {
                preferences.saveLastLocation(cleanDrive, cleanPath)
            }
        }
    }

    private fun resolveLocalDirectoryOrNearestAncestor(preferredPath: String?, root: File): File {
        val rootCanonical = runCatching { root.canonicalFile }.getOrDefault(root)
        if (preferredPath.isNullOrBlank() || preferredPath.startsWith("content://")) {
            return rootCanonical
        }
        var candidate: File? = File(preferredPath)
        while (candidate != null) {
            if (candidate.exists() && candidate.isDirectory && repository.isInsideRoot(candidate, rootCanonical)) {
                return runCatching { candidate.canonicalFile }.getOrDefault(candidate)
            }
            val canonicalCand = runCatching { candidate.canonicalPath }.getOrDefault(candidate.absolutePath)
            if (canonicalCand == rootCanonical.absolutePath) break
            candidate = candidate.parentFile
        }
        return rootCanonical
    }

    private fun restoreInitialLocationFromPrefs(prefs: UserPrefsState) {
        val savedDriveId = prefs.lastActiveDriveId
        if (savedDriveId == ROOT_DRIVE_ID && prefs.rootModeEnabled) {
            pendingStartupRootPath = rootShell.normalizePath(prefs.lastDirByDrive[ROOT_DRIVE_ID] ?: "/")
        }

        val allFilesGranted = repository.hasAllFilesAccess()
        val drives = repository.listStorageDrives()
        val targetDrive = drives.firstOrNull {
            it.id == savedDriveId && it.isMounted && it.isDirectlyAccessible
        } ?: drives.firstOrNull() ?: return

        if (targetDrive.isSafDrive && !targetDrive.safTreeUri.isNullOrBlank()) {
            val treeUri = Uri.parse(targetDrive.safTreeUri)
            val rootDocUri = safUsb.rootDocUriString(treeUri)
            val restoredUri = lastDirByDrive[targetDrive.id]
                ?.takeIf { it.startsWith("content://") }
                ?: rootDocUri
            _uiState.update {
                it.copy(
                    drives = drives,
                    activeDriveId = targetDrive.id,
                    currentDirPath = restoredUri,
                    canNavigateUp = restoredUri != rootDocUri,
                    breadcrumbs = safUsb.buildBreadcrumbs(treeUri, restoredUri, targetDrive.label),
                )
            }
            return
        }

        val root = File(targetDrive.rootPath ?: repository.internalStorageRoot.absolutePath)
        val rootCanonical = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
        val restoredDir = if (allFilesGranted) {
            resolveLocalDirectoryOrNearestAncestor(lastDirByDrive[targetDrive.id], root)
        } else {
            root
        }
        val restoredCanonical = runCatching { restoredDir.canonicalPath }.getOrDefault(restoredDir.absolutePath)
        _uiState.update {
            it.copy(
                drives = drives,
                activeDriveId = targetDrive.id,
                currentDirPath = restoredCanonical,
                canNavigateUp = allFilesGranted && restoredCanonical != rootCanonical,
                breadcrumbs = repository.buildBreadcrumbs(restoredDir, root, targetDrive.label),
            )
        }
    }

    override fun onCleared() {
        rootShell.close()
        super.onCleared()
    }

    fun setQuickShelfHeightDp(heightDp: Float) {
        val clamped = heightDp.coerceIn(52f, 280f)
        _uiState.update { it.copy(quickShelfHeightDp = clamped) }
        viewModelScope.launch { preferences.setQuickShelfHeightDp(clamped) }
    }

    fun toggleQuickShelfSizeLocked() {
        val next = !_uiState.value.quickShelfSizeLocked
        _uiState.update { it.copy(quickShelfSizeLocked = next) }
        viewModelScope.launch { preferences.setQuickShelfSizeLocked(next) }
    }

    fun setRecentTabsHeightDp(heightDp: Float) {
        val clamped = heightDp.coerceIn(48f, 240f)
        _uiState.update { it.copy(recentTabsHeightDp = clamped) }
        viewModelScope.launch { preferences.setRecentTabsHeightDp(clamped) }
    }

    fun toggleRecentTabsSizeLocked() {
        val next = !_uiState.value.recentTabsSizeLocked
        _uiState.update { it.copy(recentTabsSizeLocked = next) }
        viewModelScope.launch { preferences.setRecentTabsSizeLocked(next) }
    }

    fun setDragAndDropEnabled(enabled: Boolean) {
        _uiState.update { it.copy(dragAndDropEnabled = enabled) }
        viewModelScope.launch { preferences.setDragAndDropEnabled(enabled) }
        appLogger.log(
            AppLogCategory.APP,
            if (enabled) "Drag and drop files enabled" else "Drag and drop files disabled",
        )
        showFeedback(if (enabled) "Drag and drop enabled" else "Drag and drop disabled")
    }

    fun updateThemeConfig(transform: (ThemeConfig) -> ThemeConfig) {
        val next = transform(_uiState.value.themeConfig)
        _uiState.update { it.copy(themeConfig = next) }
        viewModelScope.launch { preferences.saveThemeConfig(next) }
    }

    fun resetThemeConfig() {
        val defaults = ThemeConfig()
        _uiState.update { it.copy(themeConfig = defaults) }
        viewModelScope.launch { preferences.saveThemeConfig(defaults) }
        appLogger.log(AppLogCategory.APP, "Theme settings reset to defaults")
        showFeedback("Theme reset to defaults")
    }

    private fun buildCurrentPrefsSnapshot(): UserPrefsState {
        val current = _uiState.value
        return UserPrefsState(
            recentPaths = latestPrefs.recentPaths,
            viewMode = current.viewMode,
            sortOption = current.sortOption,
            showDragTip = current.showDragTip,
            showQuickShelf = current.showQuickShelf,
            quickShelfHeightDp = current.quickShelfHeightDp,
            quickShelfSizeLocked = current.quickShelfSizeLocked,
            recentTabsHeightDp = current.recentTabsHeightDp,
            recentTabsSizeLocked = current.recentTabsSizeLocked,
            dragAndDropEnabled = current.dragAndDropEnabled,
            appLoggingEnabled = current.appLoggingEnabled,
            recycleBinEnabled = current.recycleBinEnabled,
            backgroundFileOpsEnabled = current.backgroundFileOpsEnabled,
            pinnedFoldersEnabled = current.pinnedFoldersEnabled,
            pinnedFolderPaths = current.pinnedFolderPaths.toList(),
            storageCleanerEnabled = current.storageCleanerEnabled,
            fileInspectorEnabled = current.fileInspectorEnabled,
            showHiddenFiles = current.showHiddenFiles,
            showFolderSizes = current.showFolderSizes,
            showFileTimestamps = current.showFileTimestamps,
            rootModeEnabled = current.rootModeEnabled,
            themeConfig = current.themeConfig,
            filesTabConfig = current.filesTabConfig,
            settingsLastSavedAt = current.settingsLastSavedAt,
        )
    }

    fun saveAllSettings() {
        val now = System.currentTimeMillis()
        val snapshot = buildCurrentPrefsSnapshot()
        viewModelScope.launch {
            preferences.saveAllSettings(snapshot, now)
            val result = settingsBackup.saveLocalSnapshot(snapshot, now)
            _uiState.update {
                it.copy(
                    settingsLastSavedAt = now,
                    hasSavedSettingsSnapshot = settingsBackup.hasSavedSnapshot(),
                )
            }
            if (result.isSuccess) {
                appLogger.log(AppLogCategory.APP, "Saved all settings & local snapshot")
                showFeedback("All settings saved")
            } else {
                appLogger.log(
                    AppLogCategory.APP,
                    "Settings saved to preferences; snapshot failed: ${result.exceptionOrNull()?.message}",
                    AppLogLevel.WARN,
                )
                showFeedback("Settings saved")
            }
        }
    }

    fun restoreSavedSettingsSnapshot() {
        viewModelScope.launch {
            val loaded = settingsBackup.loadLocalSnapshot()
            loaded.onSuccess { restored ->
                applyImportedSettings(restored, sourceLabel = "saved snapshot")
            }.onFailure { err ->
                showFeedback(err.message ?: "No saved settings snapshot available")
            }
        }
    }

    fun exportSettingsToUri(uri: Uri) {
        val now = System.currentTimeMillis()
        val snapshot = buildCurrentPrefsSnapshot()
        viewModelScope.launch {
            preferences.saveAllSettings(snapshot, now)
            settingsBackup.saveLocalSnapshot(snapshot, now)
            val exported = settingsBackup.exportToUri(uri, snapshot, now)
            _uiState.update {
                it.copy(
                    settingsLastSavedAt = now,
                    hasSavedSettingsSnapshot = settingsBackup.hasSavedSnapshot(),
                )
            }
            exported.onSuccess {
                appLogger.log(AppLogCategory.APP, "Exported all settings to JSON file")
                showFeedback("All settings exported to JSON")
            }.onFailure { err ->
                appLogger.log(AppLogCategory.APP, "Settings export failed: ${err.message}", AppLogLevel.ERROR)
                showFeedback("Export failed: ${err.message ?: "Unknown error"}")
            }
        }
    }

    fun importSettingsFromUri(uri: Uri) {
        viewModelScope.launch {
            val imported = settingsBackup.importFromUri(uri)
            imported.onSuccess { restored ->
                applyImportedSettings(restored, sourceLabel = "backup file")
            }.onFailure { err ->
                appLogger.log(AppLogCategory.APP, "Settings import failed: ${err.message}", AppLogLevel.ERROR)
                showFeedback("Import failed: invalid or unreadable settings file")
            }
        }
    }

    private suspend fun applyImportedSettings(restored: UserPrefsState, sourceLabel: String) {
        val savedAt = restored.settingsLastSavedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
        preferences.saveAllSettings(restored, savedAt)
        _uiState.update {
            it.copy(
                viewMode = restored.viewMode,
                sortOption = restored.sortOption,
                showDragTip = restored.showDragTip,
                showQuickShelf = restored.showQuickShelf,
                quickShelfHeightDp = restored.quickShelfHeightDp,
                quickShelfSizeLocked = restored.quickShelfSizeLocked,
                recentTabsHeightDp = restored.recentTabsHeightDp,
                recentTabsSizeLocked = restored.recentTabsSizeLocked,
                dragAndDropEnabled = restored.dragAndDropEnabled,
                appLoggingEnabled = restored.appLoggingEnabled,
                recycleBinEnabled = restored.recycleBinEnabled,
                backgroundFileOpsEnabled = restored.backgroundFileOpsEnabled,
                pinnedFoldersEnabled = restored.pinnedFoldersEnabled,
                pinnedFolderPaths = restored.pinnedFolderPaths.toSet(),
                storageCleanerEnabled = restored.storageCleanerEnabled,
                fileInspectorEnabled = restored.fileInspectorEnabled,
                showHiddenFiles = restored.showHiddenFiles,
                showFolderSizes = restored.showFolderSizes,
                showFileTimestamps = restored.showFileTimestamps,
                themeConfig = restored.themeConfig,
                filesTabConfig = restored.filesTabConfig,
                settingsLastSavedAt = savedAt,
                hasSavedSettingsSnapshot = settingsBackup.hasSavedSnapshot(),
            )
        }
        appLogger.log(AppLogCategory.APP, "Restored all settings from $sourceLabel")
        showFeedback("All settings restored from $sourceLabel")
        refreshAll()
    }

    fun updateFilesTabConfig(transform: (FilesTabConfig) -> FilesTabConfig) {
        val prev = _uiState.value.filesTabConfig
        val next = transform(prev)
        _uiState.update {
            it.copy(
                filesTabConfig = next,
                filesQuickFilter = if (next.showCategoryFilterBar) it.filesQuickFilter else FilesQuickFilter.ALL,
            )
        }
        viewModelScope.launch { preferences.saveFilesTabConfig(next) }
        if (prev.foldersFirst != next.foldersFirst) {
            refreshAll()
        }
    }

    fun resetFilesTabConfig() {
        val defaults = FilesTabConfig()
        _uiState.update {
            it.copy(
                filesTabConfig = defaults,
                filesQuickFilter = FilesQuickFilter.ALL,
            )
        }
        viewModelScope.launch {
            preferences.saveFilesTabConfig(defaults)
            preferences.setViewMode(ViewMode.LIST)
            preferences.setSortOption(SortOption.NAME_ASC)
        }
        appLogger.log(AppLogCategory.APP, "Files tab customization reset to defaults")
        showFeedback("Files tab reset to defaults")
    }

    fun setFilesQuickFilter(filter: FilesQuickFilter) {
        _uiState.update { it.copy(filesQuickFilter = filter) }
    }

    fun setRecycleBinEnabled(enabled: Boolean) {
        _uiState.update { it.copy(recycleBinEnabled = enabled) }
        viewModelScope.launch { preferences.setRecycleBinEnabled(enabled) }
        appLogger.log(
            AppLogCategory.APP,
            if (enabled) "Recycle Bin enabled (30-day auto-delete)" else "Recycle Bin disabled (permanent delete)",
        )
        showFeedback(
            if (enabled) "Recycle Bin turned on (30-day retention)" else "Recycle Bin turned off — deletions will be permanent"
        )
    }

    fun setBackgroundFileOpsEnabled(enabled: Boolean) {
        _uiState.update {
            it.copy(
                backgroundFileOpsEnabled = enabled,
                isTransferBackgrounded = if (enabled) it.isTransferBackgrounded else false,
            )
        }
        viewModelScope.launch { preferences.setBackgroundFileOpsEnabled(enabled) }
        if (!enabled) {
            FolioTransferService.stop(getApplication())
        }
        appLogger.log(
            AppLogCategory.APP,
            if (enabled) "Background file operations enabled" else "Background file operations disabled",
        )
        showFeedback(
            if (enabled) "Background file operations enabled" else "Background file operations disabled"
        )
    }

    fun moveTransferToBackground() {
        val current = _uiState.value
        val active = current.transferProgress ?: return
        if (!current.backgroundFileOpsEnabled) return
        _uiState.update { it.copy(isTransferBackgrounded = true) }
        FolioTransferService.startOrUpdate(
            context = getApplication(),
            progress = active,
            onCancelRequested = ::cancelTransfer,
        )
    }

    fun expandBackgroundTransfer() {
        _uiState.update { it.copy(isTransferBackgrounded = false) }
    }

    fun setAppLoggingEnabled(enabled: Boolean) {
        appLogger.setEnabled(enabled)
        _uiState.update { it.copy(appLoggingEnabled = enabled) }
        viewModelScope.launch { preferences.setAppLoggingEnabled(enabled) }
        showFeedback(if (enabled) "Whole-app logging enabled" else "Whole-app logging turned off")
    }

    fun openAppLogs() {
        _uiState.update { it.copy(showAppLogs = true) }
    }

    fun closeAppLogs() {
        _uiState.update { it.copy(showAppLogs = false) }
    }

    fun setPinnedFoldersEnabled(enabled: Boolean) {
        _uiState.update { it.copy(pinnedFoldersEnabled = enabled) }
        viewModelScope.launch { preferences.setPinnedFoldersEnabled(enabled) }
        appLogger.log(AppLogCategory.APP, if (enabled) "Pinned folders enabled" else "Pinned folders disabled")
        showFeedback(if (enabled) "Pinned folders enabled" else "Pinned folders disabled")
    }

    fun togglePinFolder(item: FileItem) {
        if (!item.isDirectory || item.isSafUri) return
        viewModelScope.launch {
            val nowPinned = preferences.togglePinnedFolder(item.path)
            appLogger.log(
                AppLogCategory.FILES,
                if (nowPinned) "Pinned folder to Quick Access" else "Unpinned folder from Quick Access",
            )
            showFeedback(if (nowPinned) "Pinned \"${item.name}\"" else "Unpinned \"${item.name}\"")
        }
    }

    fun setStorageCleanerEnabled(enabled: Boolean) {
        if (!enabled) {
            cleanerScanJob?.cancel()
            cleanerScanJob = null
        }
        _uiState.update {
            it.copy(
                storageCleanerEnabled = enabled,
                showStorageCleaner = if (enabled) it.showStorageCleaner else false,
                isScanningCleaner = if (enabled) it.isScanningCleaner else false,
            )
        }
        viewModelScope.launch { preferences.setStorageCleanerEnabled(enabled) }
        appLogger.log(AppLogCategory.APP, if (enabled) "Storage Cleaner enabled" else "Storage Cleaner disabled")
        showFeedback(if (enabled) "Storage Cleaner enabled" else "Storage Cleaner disabled")
    }

    fun openStorageCleaner() {
        if (!_uiState.value.storageCleanerEnabled) return
        _uiState.update { it.copy(showStorageCleaner = true) }
    }

    fun closeStorageCleaner() {
        cleanerScanJob?.cancel()
        cleanerScanJob = null
        _uiState.update { it.copy(showStorageCleaner = false, isScanningCleaner = false) }
    }

    fun openStorageSpeedTest() {
        refreshDrives(notify = false)
        _uiState.update { it.copy(showStorageSpeedTest = true) }
    }

    fun closeStorageSpeedTest() {
        _uiState.update { it.copy(showStorageSpeedTest = false) }
    }

    fun requestSafUnlockForDrive(drive: StorageDrive) {
        appLogger.log(AppLogCategory.USB, "Prompting SAF unlock for ${AppLogSanitizer.describeDrive(drive)}")
        _uiState.update { it.copy(pendingSafGrantDrive = drive) }
    }

    fun startCleanerScan(drive: StorageDrive) {
        val rootPath = drive.rootPath ?: return
        cleanerScanJob?.cancel()
        cleanerScanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanningCleaner = true,
                    cleanerProgress = StorageCleanerProgress(0, "Scanning ${drive.label}…", ""),
                )
            }
            try {
                val report = StorageCleaner.scan(
                    rootDir = File(rootPath),
                    rootLabel = drive.label,
                    showHiddenFiles = _uiState.value.showHiddenFiles,
                    onProgress = { prog ->
                        _uiState.update { it.copy(cleanerProgress = prog) }
                    },
                )
                appLogger.log(
                    AppLogCategory.FILES,
                    "Cleaner scan finished (${AppLogSanitizer.describeDrive(drive)}): ${report.duplicateGroups.size} dup groups, ${report.largeFiles.size} large files, ${report.emptyFolders.size} empty folders",
                )
                _uiState.update {
                    it.copy(
                        isScanningCleaner = false,
                        cleanerProgress = null,
                        cleanerReport = report,
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isScanningCleaner = false, cleanerProgress = null) }
                throw ce
            } catch (err: Exception) {
                _uiState.update { it.copy(isScanningCleaner = false, cleanerProgress = null) }
                showFeedback(err.message ?: "Storage scan failed")
            }
        }
    }

    fun cancelCleanerScan() {
        cleanerScanJob?.cancel()
        cleanerScanJob = null
        _uiState.update { it.copy(isScanningCleaner = false, cleanerProgress = null) }
        showFeedback("Storage scan cancelled")
    }

    fun setFileInspectorEnabled(enabled: Boolean) {
        _uiState.update { it.copy(fileInspectorEnabled = enabled) }
        viewModelScope.launch { preferences.setFileInspectorEnabled(enabled) }
        appLogger.log(AppLogCategory.APP, if (enabled) "Details & Checksum Inspector enabled" else "Details & Checksum Inspector disabled")
        showFeedback(if (enabled) "Details & Checksum Inspector enabled" else "Details & Checksum Inspector disabled")
    }

    fun setShowHiddenFiles(show: Boolean) {
        _uiState.update { it.copy(showHiddenFiles = show) }
        viewModelScope.launch { preferences.setShowHiddenFiles(show) }
        appLogger.log(AppLogCategory.APP, if (show) "Show hidden files enabled" else "Show hidden files disabled")
        showFeedback(if (show) "Hidden files visible" else "Hidden files hidden")
    }

    fun setShowFolderSizes(show: Boolean) {
        if (!show) {
            folderSizeJob?.cancel()
            folderSizeJob = null
        }
        _uiState.update { it.copy(showFolderSizes = show) }
        viewModelScope.launch { preferences.setShowFolderSizes(show) }
        appLogger.log(AppLogCategory.APP, if (show) "Show folder sizes enabled" else "Show folder sizes disabled")
        showFeedback(if (show) "Folder sizes enabled" else "Folder sizes hidden")
    }

    fun setShowFileTimestamps(show: Boolean) {
        _uiState.update { it.copy(showFileTimestamps = show) }
        viewModelScope.launch { preferences.setShowFileTimestamps(show) }
        appLogger.log(AppLogCategory.APP, if (show) "File list timestamps enabled" else "File list timestamps disabled")
        showFeedback(if (show) "Timestamps shown in lists" else "Timestamps moved to Properties only")
    }

    fun notifyFeedback(message: String) {
        showFeedback(message)
    }

    fun clearAppLogs() {
        appLogger.clear()
    }

    fun buildFullAppLogReport(): String {
        val state = _uiState.value
        return appLogger.buildFullReport(
            hasAllFilesAccess = state.hasAllFilesAccess,
            drives = state.drives,
        )
    }

    private fun listAllDrives(
        rootEnabled: Boolean = _uiState.value.rootModeEnabled,
        rootStatus: RootStatus = _uiState.value.rootStatus,
    ): List<StorageDrive> {
        val base = repository.listStorageDrives()
        return if (rootEnabled && rootStatus.isGranted) {
            base + rootShell.buildRootDrive()
        } else {
            base
        }
    }

    fun setRootModeEnabled(enabled: Boolean) {
        if (!enabled) {
            viewModelScope.launch { preferences.setRootModeEnabled(false) }
            val leavingRoot = _uiState.value.activeDriveId == ROOT_DRIVE_ID
            val baseDrives = repository.listStorageDrives()
            val fallback = baseDrives.firstOrNull()
            val fallbackId = fallback?.id ?: "internal_primary"
            val fallbackRoot = File(fallback?.rootPath ?: repository.internalStorageRoot.absolutePath)
            val restoredLocal = resolveLocalDirectoryOrNearestAncestor(lastDirByDrive[fallbackId], fallbackRoot)
            val fallbackRootCanonical = runCatching { fallbackRoot.canonicalPath }.getOrDefault(fallbackRoot.absolutePath)
            val restoredCanonical = runCatching { restoredLocal.canonicalPath }.getOrDefault(restoredLocal.absolutePath)
            _uiState.update { state ->
                if (leavingRoot) {
                    state.copy(
                        rootModeEnabled = false,
                        currentRootMountInfo = null,
                        drives = baseDrives,
                        activeDriveId = fallbackId,
                        currentDirPath = restoredCanonical,
                        canNavigateUp = restoredCanonical != fallbackRootCanonical,
                        breadcrumbs = repository.buildBreadcrumbs(restoredLocal, fallbackRoot, fallback?.label ?: "Internal Storage"),
                        selectedPaths = emptySet(),
                    )
                } else {
                    state.copy(
                        rootModeEnabled = false,
                        currentRootMountInfo = null,
                        drives = baseDrives,
                    )
                }
            }
            if (leavingRoot) {
                rememberDriveLocation(fallbackId, restoredCanonical)
            }
            appLogger.log(AppLogCategory.APP, "Root Mode disabled")
            showFeedback("Root Explorer disabled")
            if (leavingRoot) refreshAll()
            return
        }

        // Enabling Root Mode: verify su access first
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingRoot = true) }
            val status = rootShell.checkRootStatus()
            if (status.isGranted) {
                preferences.setRootModeEnabled(true)
                val updatedDrives = listAllDrives(rootEnabled = true, rootStatus = status)
                _uiState.update {
                    it.copy(
                        rootModeEnabled = true,
                        rootStatus = status,
                        isCheckingRoot = false,
                        drives = updatedDrives,
                    )
                }
                val mgr = status.managerName ?: "Superuser"
                appLogger.log(AppLogCategory.APP, "Root access granted via $mgr (${status.suVersion ?: status.suBinaryPath})")
                showFeedback("Root Explorer enabled ($mgr)")
            } else {
                preferences.setRootModeEnabled(false)
                _uiState.update {
                    it.copy(
                        rootModeEnabled = false,
                        rootStatus = status,
                        isCheckingRoot = false,
                        drives = repository.listStorageDrives(),
                    )
                }
                appLogger.log(
                    AppLogCategory.APP,
                    "Root check failed (${status.availability}): ${status.errorMessage}",
                    AppLogLevel.WARN,
                )
                showFeedback(status.errorMessage ?: "Root access unavailable")
            }
        }
    }

    fun recheckRootAccess(silent: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingRoot = true) }
            val status = rootShell.checkRootStatus()
            val keepEnabled = _uiState.value.rootModeEnabled && status.isGranted
            if (_uiState.value.rootModeEnabled && !status.isGranted) {
                preferences.setRootModeEnabled(false)
            }
            val updatedDrives = listAllDrives(rootEnabled = keepEnabled, rootStatus = status)
            val restoreRootPath = if (keepEnabled) pendingStartupRootPath else null
            pendingStartupRootPath = null
            if (restoreRootPath != null) {
                val verifiedRootPath = rootShell.resolveExistingDirectory(restoreRootPath)
                lastDirByDrive[ROOT_DRIVE_ID] = verifiedRootPath
                _uiState.update {
                    it.copy(
                        rootModeEnabled = true,
                        rootStatus = status,
                        isCheckingRoot = false,
                        drives = updatedDrives,
                        activeDriveId = ROOT_DRIVE_ID,
                        currentDirPath = verifiedRootPath,
                        canNavigateUp = verifiedRootPath != "/",
                        breadcrumbs = rootShell.buildBreadcrumbs(verifiedRootPath),
                        isLoading = true,
                    )
                }
                refreshAll()
            } else {
                _uiState.update {
                    it.copy(
                        rootModeEnabled = keepEnabled,
                        rootStatus = status,
                        isCheckingRoot = false,
                        drives = updatedDrives,
                    )
                }
                if (!silent) {
                    if (status.isGranted) {
                        val mgr = status.managerName ?: "Superuser"
                        appLogger.log(AppLogCategory.APP, "Root test succeeded: uid=0 via $mgr")
                        showFeedback("Root access verified ($mgr · uid=0)")
                    } else {
                        appLogger.log(
                            AppLogCategory.APP,
                            "Root test failed (${status.availability}): ${status.errorMessage}",
                            AppLogLevel.WARN,
                        )
                        showFeedback(status.errorMessage ?: "Device is not rooted or permission was denied")
                    }
                } else if (status.isGranted) {
                    refreshAll()
                }
            }
        }
    }

    fun openRootDrive() {
        val state = _uiState.value
        if (!state.rootModeEnabled || !state.rootStatus.isGranted) {
            showFeedback("Enable Root Mode in Settings first")
            return
        }
        val drives = listAllDrives()
        val rootDrive = drives.firstOrNull { it.isRoot } ?: rootShell.buildRootDrive()
        openMountedDrive(rootDrive, drives)
    }

    fun remountCurrentRootPartition(readWrite: Boolean) {
        val mountInfo = _uiState.value.currentRootMountInfo ?: return
        if (_uiState.value.isRemountingRoot) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRemountingRoot = true) }
            rootShell.remount(mountInfo.mountPoint, readWrite)
                .onSuccess { updated ->
                    val label = if (readWrite) "R/W" else "R/O"
                    appLogger.log(AppLogCategory.APP, "Remounted ${mountInfo.mountPoint} as $label")
                    _uiState.update {
                        it.copy(
                            isRemountingRoot = false,
                            currentRootMountInfo = updated ?: mountInfo.copy(isReadWrite = readWrite),
                        )
                    }
                    showFeedback("Mounted ${mountInfo.mountPoint} as $label")
                }
                .onFailure { err ->
                    appLogger.logError(AppLogCategory.APP, "Remount ${mountInfo.mountPoint} failed", err)
                    _uiState.update { it.copy(isRemountingRoot = false) }
                    showFeedback(err.message ?: "Remount failed")
                }
        }
    }

    suspend fun loadRootPermissions(path: String): Result<RootFilePermissions> {
        return rootShell.getPermissions(path)
    }

    fun applyRootPermissions(
        item: FileItem,
        octalMode: String,
        owner: String,
        group: String,
        recursive: Boolean,
    ) {
        viewModelScope.launch {
            rootShell.applyPermissions(item.path, octalMode, owner, group, recursive)
                .onSuccess {
                    val recSuffix = if (recursive) " (recursive)" else ""
                    appLogger.log(
                        AppLogCategory.FILES,
                        "Updated root permissions (${AppLogSanitizer.describeRootArea(item.path)}): mode=$octalMode$recSuffix",
                    )
                    showFeedback("Updated permissions on \"${item.name}\" ($octalMode)")
                    refreshAll()
                }
                .onFailure { err ->
                    appLogger.logError(
                        AppLogCategory.FILES,
                        "chmod/chown failed (${AppLogSanitizer.describeRootArea(item.path)})",
                        err,
                    )
                    showFeedback(err.message ?: "Failed to update permissions")
                }
        }
    }

    fun activeRootPath(): String {
        val drive = _uiState.value.activeDrive
        if (drive?.isRoot == true) return "/"
        if (drive?.isSafDrive == true && !drive.safTreeUri.isNullOrBlank()) {
            return safUsb.rootDocUriString(Uri.parse(drive.safTreeUri))
        }
        val driveRoot = drive?.rootPath
        if (!driveRoot.isNullOrBlank()) return driveRoot
        return runCatching { repository.internalStorageRoot.canonicalPath }
            .getOrDefault(repository.internalStorageRoot.absolutePath)
    }

    private fun activeRootFile(): File = File(
        _uiState.value.activeDrive?.rootPath ?: repository.internalStorageRoot.absolutePath
    )

    fun dismissSafGrantPrompt() {
        _uiState.update { it.copy(pendingSafGrantDrive = null) }
    }

    fun onSafUsbPermissionGranted(drive: StorageDrive?, treeUri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { resolver.takePersistableUriPermission(treeUri, flags) }
        appLogger.log(AppLogCategory.USB, "SAF USB permission granted")

        val drives = repository.listStorageDrives()
        val matched = drives.firstOrNull {
            it.isSafDrive && it.safTreeUri.equals(treeUri.toString(), ignoreCase = true)
        } ?: drives.firstOrNull {
            drive != null && it.id == drive.id && it.isDirectlyAccessible
        } ?: drives.firstOrNull {
            it.isRemovable && it.isDirectlyAccessible
        } ?: StorageDrive(
            id = drive?.id ?: "saf_${treeUri.hashCode()}",
            label = drive?.label ?: "USB Drive",
            rootPath = null,
            isInternal = false,
            isRemovable = true,
            isMounted = true,
            stateLabel = "Mounted",
            safTreeUri = treeUri.toString(),
            volumeUuid = drive?.volumeUuid,
        )

        val updatedDrives = if (drives.any { it.id == matched.id }) drives else drives + matched
        if (_uiState.value.showStorageSpeedTest) {
            _uiState.update { it.copy(drives = updatedDrives, pendingSafGrantDrive = null) }
            showFeedback("Unlocked \"${matched.label}\" — ready for speed test")
        } else {
            _uiState.update { it.copy(pendingSafGrantDrive = null) }
            openMountedDrive(matched, updatedDrives)
            showFeedback("Unlocked \"${matched.label}\" inside Folio")
        }
    }

    fun onCheckAllFilesPermission() {
        val granted = repository.hasAllFilesAccess()
        val newlyGranted = granted && !hadAllFilesAccessBefore
        hadAllFilesAccessBefore = granted

        if (newlyGranted) {
            val drives = listAllDrives()
            val primaryDrive = drives.firstOrNull { !it.isRoot } ?: drives.firstOrNull()
            val primaryId = primaryDrive?.id ?: "internal_primary"
            val root = File(primaryDrive?.rootPath ?: repository.internalStorageRoot.absolutePath)
            val rootCanonical = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
            val restoredDir = resolveLocalDirectoryOrNearestAncestor(lastDirByDrive[primaryId], root)
            val restoredPath = runCatching { restoredDir.canonicalPath }.getOrDefault(restoredDir.absolutePath)
            _uiState.update {
                it.copy(
                    hasAllFilesAccess = true,
                    drives = drives,
                    activeDriveId = primaryId,
                    currentDirPath = restoredPath,
                    canNavigateUp = restoredPath != rootCanonical,
                    breadcrumbs = repository.buildBreadcrumbs(restoredDir, root, primaryDrive?.label ?: "Internal Storage"),
                    isLoading = true,
                )
            }
            appLogger.log(AppLogCategory.APP, "All Files Access enabled")
            showFeedback("Internal Storage access enabled")
            refreshAll(forceMetadata = true)
        } else {
            _uiState.update { it.copy(hasAllFilesAccess = granted) }
            if (hasInitializedOnce) {
                refreshAll()
            }
        }
    }

    fun refreshDrives(notify: Boolean = false) {
        val drives = listAllDrives()
        val currentActiveId = _uiState.value.activeDriveId
        val activeStillMounted = drives.any { it.id == currentActiveId && it.isMounted && it.isDirectlyAccessible }

        if (!activeStillMounted) {
            val fallback = drives.firstOrNull()
            val fallbackId = fallback?.id ?: "internal_primary"
            val root = File(fallback?.rootPath ?: repository.internalStorageRoot.absolutePath)
            val rootCanonical = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
            val restoredDir = resolveLocalDirectoryOrNearestAncestor(lastDirByDrive[fallbackId], root)
            val restoredPath = runCatching { restoredDir.canonicalPath }.getOrDefault(restoredDir.absolutePath)
            val label = fallback?.label ?: "Internal Storage"
            _uiState.update {
                it.copy(
                    drives = drives,
                    activeDriveId = fallbackId,
                    currentDirPath = restoredPath,
                    canNavigateUp = restoredPath != rootCanonical,
                    breadcrumbs = repository.buildBreadcrumbs(restoredDir, root, label),
                    selectedPaths = emptySet(),
                )
            }
        } else {
            _uiState.update { it.copy(drives = drives) }
        }
        if (notify) {
            val usbCount = drives.count { it.isRemovable }
            appLogger.log(AppLogCategory.USB, "Refreshed drives: ${drives.size} total, $usbCount removable")
            showFeedback(if (usbCount > 0) "Detected $usbCount USB drive(s)" else "No USB drives detected")
        }
        refreshAll()
    }

    fun onUsbEventReceived(action: String? = null, dataPath: String? = null) {
        appLogger.log(AppLogCategory.USB, "USB broadcast received: action=${action ?: "none"}, hasPath=${!dataPath.isNullOrBlank()}")
        when (action) {
            Intent.ACTION_MEDIA_MOUNTED -> {
                if (!dataPath.isNullOrBlank()) {
                    repository.usbStorageManager.registerObservedMountPath(dataPath)
                }
                refreshDrives(notify = false)
                val mountedDrives = repository.listStorageDrives()
                val matched = mountedDrives.firstOrNull { drive ->
                    drive.isRemovable && drive.isMounted && !drive.rootPath.isNullOrBlank() &&
                        (dataPath.isNullOrBlank() ||
                            drive.rootPath == dataPath ||
                            File(drive.rootPath).name.equals(File(dataPath).name, ignoreCase = true))
                }
                if (matched != null) {
                    appLogger.log(AppLogCategory.USB, "Auto-opened mounted ${AppLogSanitizer.describeDrive(matched)}")
                    openMountedDrive(matched, mountedDrives)
                    showFeedback("Mounted ${matched.label}")
                    return
                }
            }
            Intent.ACTION_MEDIA_UNMOUNTED,
            Intent.ACTION_MEDIA_REMOVED,
            Intent.ACTION_MEDIA_EJECT,
            -> {
                repository.usbStorageManager.unregisterObservedMountPath(dataPath)
                refreshDrives(notify = false)
                return
            }
        }

        refreshDrives(notify = false)
        // Android's vold daemon often finishes mounting a newly attached USB OTG drive
        // 1-2.5 seconds after ACTION_USB_DEVICE_ATTACHED. Re-check briefly so the drive opens seamlessly.
        usbPollJob?.cancel()
        usbPollJob = viewModelScope.launch {
            delay(1000L)
            refreshDrives(notify = false)
            delay(1600L)
            refreshDrives(notify = false)
        }
    }

    fun onExternalUsbAttachIntent() {
        appLogger.log(AppLogCategory.USB, "Intent: USB_DEVICE_ATTACHED")
        val drives = repository.listStorageDrives()
        val mountedUsb = drives.firstOrNull { it.isRemovable && it.isMounted && it.isDirectlyAccessible }
        if (mountedUsb != null) {
            openMountedDrive(mountedUsb, drives)
            showFeedback("Opened ${mountedUsb.label}")
            return
        }
        val needsUnlock = drives.firstOrNull { it.needsSafGrant }
        if (needsUnlock != null) {
            _uiState.update { it.copy(currentTab = AppTab.FILES, drives = drives, pendingSafGrantDrive = needsUnlock) }
            return
        }
        _uiState.update { it.copy(currentTab = AppTab.FILES, drives = drives) }
        showFeedback("USB drive connected — mounting inside Folio…")
        usbPollJob?.cancel()
        usbPollJob = viewModelScope.launch {
            repeat(6) {
                delay(750L)
                val latest = repository.listStorageDrives()
                val ready = latest.firstOrNull { it.isRemovable && it.isMounted && it.isDirectlyAccessible }
                if (ready != null) {
                    openMountedDrive(ready, latest)
                    showFeedback("Opened ${ready.label}")
                    return@launch
                }
                val grantable = latest.firstOrNull { it.needsSafGrant }
                if (grantable != null) {
                    _uiState.update { it.copy(drives = latest, pendingSafGrantDrive = grantable) }
                    return@launch
                }
                _uiState.update { it.copy(drives = latest) }
            }
        }
    }

    fun onExternalFolderOpenIntent(hintPathOrUuid: String?) {
        appLogger.log(AppLogCategory.NAV, "External folder intent received (hasHint=${!hintPathOrUuid.isNullOrBlank()})")
        if (hintPathOrUuid.isNullOrBlank()) {
            onExternalUsbAttachIntent()
            return
        }

        val directFile = File(hintPathOrUuid)
        if (directFile.exists() && directFile.isDirectory) {
            repository.usbStorageManager.registerObservedMountPath(directFile.absolutePath)
            val drives = repository.listStorageDrives()
            _uiState.update { it.copy(drives = drives, currentTab = AppTab.FILES) }
            if (repository.isInsideAllowedStorage(directFile)) {
                navigateToDirectory(directFile.absolutePath)
                return
            }
        }

        val uuidCandidate = File("/storage/$hintPathOrUuid")
        if (uuidCandidate.exists() && uuidCandidate.isDirectory) {
            repository.usbStorageManager.registerObservedMountPath(uuidCandidate.absolutePath)
        }

        val latestDrives = repository.listStorageDrives()
        val matched = latestDrives.firstOrNull { drive ->
            drive.isMounted && drive.isDirectlyAccessible && (
                drive.id.equals(hintPathOrUuid, ignoreCase = true) ||
                    drive.volumeUuid.equals(hintPathOrUuid, ignoreCase = true) ||
                    (drive.rootPath != null && (
                        File(drive.rootPath).name.equals(hintPathOrUuid, ignoreCase = true) ||
                            drive.rootPath.equals(hintPathOrUuid, ignoreCase = true)
                        ))
                )
        } ?: latestDrives.firstOrNull { it.isRemovable && it.isMounted && it.isDirectlyAccessible }

        if (matched != null) {
            openMountedDrive(matched, latestDrives)
            showFeedback("Opened ${matched.label}")
        } else {
            val unlockCandidate = latestDrives.firstOrNull { it.needsSafGrant }
            if (unlockCandidate != null) {
                _uiState.update { it.copy(currentTab = AppTab.FILES, drives = latestDrives, pendingSafGrantDrive = unlockCandidate) }
            } else {
                onExternalUsbAttachIntent()
            }
        }
    }

    fun selectDrive(drive: StorageDrive) {
        appLogger.log(
            AppLogCategory.NAV,
            "Select drive: ${AppLogSanitizer.describeDrive(drive)} (state=${drive.stateLabel}, mounted=${drive.isMounted})",
        )
        val latestDrives = listAllDrives()
        if (drive.isRoot) {
            val rootDrive = latestDrives.firstOrNull { it.isRoot }
            if (rootDrive != null) {
                openMountedDrive(rootDrive, latestDrives)
            } else {
                showFeedback("Enable Root Mode in Settings to browse /")
            }
            return
        }
        val resolved = latestDrives.firstOrNull { it.id == drive.id && it.isMounted && it.isDirectlyAccessible }
            ?: latestDrives.firstOrNull { !drive.rootPath.isNullOrBlank() && it.rootPath == drive.rootPath && it.isMounted }
            ?: if (drive.isRemovable) {
                latestDrives.firstOrNull { it.isRemovable && it.isMounted && it.isDirectlyAccessible }
            } else {
                latestDrives.firstOrNull { it.isInternal }
            }
            ?: latestDrives.firstOrNull { it.id == drive.id }
            ?: drive

        if (resolved.isDirectlyAccessible) {
            openMountedDrive(resolved, latestDrives)
            return
        }

        if (resolved.needsSafGrant) {
            appLogger.log(AppLogCategory.USB, "Prompting SAF unlock for ${AppLogSanitizer.describeDrive(resolved)}")
            _uiState.update { it.copy(drives = latestDrives, pendingSafGrantDrive = resolved) }
            return
        }

        _uiState.update { it.copy(drives = latestDrives) }
        showFeedback("Mounting ${resolved.label}…")
        usbPollJob?.cancel()
        usbPollJob = viewModelScope.launch {
            repeat(4) {
                delay(800L)
                val refreshed = listAllDrives()
                val ready = refreshed.firstOrNull { it.id == resolved.id && it.isMounted && it.isDirectlyAccessible }
                    ?: refreshed.firstOrNull { it.isRemovable && it.isMounted && it.isDirectlyAccessible }
                if (ready != null) {
                    openMountedDrive(ready, refreshed)
                    return@launch
                }
                val grantable = refreshed.firstOrNull { it.needsSafGrant }
                if (grantable != null) {
                    _uiState.update { it.copy(drives = refreshed, pendingSafGrantDrive = grantable) }
                    return@launch
                }
                _uiState.update { it.copy(drives = refreshed) }
            }
            showFeedback("${resolved.label} is not mounted yet — check the USB connection or tap Refresh")
        }
    }

    private fun openMountedDrive(
        drive: StorageDrive,
        latestDrives: List<StorageDrive>,
        forceRoot: Boolean = false,
    ) {
        // Save the outgoing drive's current folder before switching drives
        val previous = _uiState.value
        if (previous.activeDriveId.isNotBlank() && previous.currentDirPath.isNotBlank()) {
            lastDirByDrive[previous.activeDriveId] = previous.currentDirPath
        }

        if (drive.isRoot) {
            val targetPath = if (forceRoot) {
                "/"
            } else {
                lastDirByDrive[drive.id]
                    ?.takeIf { it.startsWith("/") && !it.startsWith("content://") }
                    ?.let { rootShell.normalizePath(it) }
                    ?: "/"
            }
            rememberDriveLocation(drive.id, targetPath)
            _uiState.update {
                it.copy(
                    currentTab = AppTab.FILES,
                    drives = latestDrives,
                    activeDriveId = drive.id,
                    currentDirPath = targetPath,
                    canNavigateUp = targetPath != "/",
                    breadcrumbs = rootShell.buildBreadcrumbs(targetPath),
                    selectedPaths = emptySet(),
                    isSearchActive = false,
                    searchQuery = "",
                    isLoading = true,
                )
            }
            refreshAll()
            return
        }

        if (drive.isSafDrive && !drive.safTreeUri.isNullOrBlank()) {
            val treeUri = Uri.parse(drive.safTreeUri)
            val rootDocUri = safUsb.rootDocUriString(treeUri)
            val targetUri = if (forceRoot) {
                rootDocUri
            } else {
                lastDirByDrive[drive.id]
                    ?.takeIf { it.startsWith("content://") }
                    ?: rootDocUri
            }
            rememberDriveLocation(drive.id, targetUri)
            _uiState.update {
                it.copy(
                    currentTab = AppTab.FILES,
                    drives = latestDrives,
                    activeDriveId = drive.id,
                    currentDirPath = targetUri,
                    canNavigateUp = targetUri != rootDocUri,
                    breadcrumbs = safUsb.buildBreadcrumbs(treeUri, targetUri, drive.label),
                    currentRootMountInfo = null,
                    selectedPaths = emptySet(),
                    isSearchActive = false,
                    searchQuery = "",
                    isLoading = true,
                )
            }
            refreshAll()
            return
        }

        val path = drive.rootPath ?: return
        val root = File(path)
        val rootCanonical = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
        val targetDir = if (forceRoot) {
            root
        } else {
            resolveLocalDirectoryOrNearestAncestor(lastDirByDrive[drive.id], root)
        }
        val targetCanonical = runCatching { targetDir.canonicalPath }.getOrDefault(targetDir.absolutePath)
        rememberDriveLocation(drive.id, targetCanonical)
        _uiState.update {
            it.copy(
                currentTab = AppTab.FILES,
                drives = latestDrives,
                activeDriveId = drive.id,
                currentDirPath = targetCanonical,
                canNavigateUp = targetCanonical != rootCanonical,
                breadcrumbs = repository.buildBreadcrumbs(targetDir, root, drive.label),
                currentRootMountInfo = null,
                selectedPaths = emptySet(),
                isSearchActive = false,
                searchQuery = "",
                isLoading = true,
            )
        }
        refreshAll()
    }

    fun quickFormatUsbDrive(drive: StorageDrive) {
        viewModelScope.launch {
            val result = if (drive.isSafDrive && !drive.safTreeUri.isNullOrBlank()) {
                safUsb.quickFormatDrive(Uri.parse(drive.safTreeUri))
            } else {
                repository.quickFormatUsbDrive(drive)
            }
            result.onSuccess { deletedCount ->
                val drives = repository.listStorageDrives()
                val refreshedDrive = drives.firstOrNull { it.id == drive.id }
                if (_uiState.value.activeDriveId == drive.id && refreshedDrive != null && refreshedDrive.isDirectlyAccessible) {
                    openMountedDrive(refreshedDrive, drives, forceRoot = true)
                } else {
                    _uiState.update { it.copy(drives = drives) }
                }
                showFeedback("Formatted \"${drive.label}\" ($deletedCount item(s) erased)")
                refreshAll(forceMetadata = true)
            }.onFailure { err ->
                showFeedback(err.message ?: "Could not format ${drive.label}")
            }
        }
    }

    // ============================================================================================
    // USB Partition Manager & Low-Level Formatter (MBR/GPT · FAT32/exFAT · Quick Format)
    // ============================================================================================

    fun openPartitionManager() {
        appLogger.log(AppLogCategory.USB, "Opened Partition & Format Manager")
        _uiState.update {
            it.copy(
                showPartitionManager = true,
                usbPartitionError = null,
                usbFormatCompletedSummary = null,
            )
        }
        refreshUsbHardware(autoInspectFirstPermitted = true)
    }

    fun closePartitionManager() {
        if (usbFormatJob?.isActive == true) return
        _uiState.update {
            it.copy(
                showPartitionManager = false,
                usbPartitionError = null,
                usbFormatCompletedSummary = null,
            )
        }
    }

    fun refreshUsbHardware(autoInspectFirstPermitted: Boolean = false) {
        val hwList = UsbBlockDevice.listMassStorageDevices(getApplication())
        appLogger.log(AppLogCategory.USB, "PartitionManager scan: ${hwList.size} USB mass-storage device(s)")
        _uiState.update { state ->
            val keepInspection = state.usbInspection?.takeIf { insp ->
                hwList.any { it.deviceId == insp.hardware.deviceId }
            }
            state.copy(
                usbHardwareDevices = hwList,
                usbInspection = keepInspection,
            )
        }
        if (autoInspectFirstPermitted) {
            val firstPermitted = hwList.firstOrNull { it.hasPermission }
            if (firstPermitted != null) {
                inspectUsbHardware(firstPermitted.deviceId)
            }
        }
    }

    fun onUsbHostPermissionResult(deviceId: Int, granted: Boolean) {
        appLogger.log(AppLogCategory.USB, "USB Host permission result: deviceId=$deviceId granted=$granted")
        refreshUsbHardware(autoInspectFirstPermitted = false)
        if (granted) {
            inspectUsbHardware(deviceId)
        } else {
            _uiState.update {
                it.copy(
                    usbPartitionError = "USB Host hardware permission was denied. Grant access to inspect or format USB partitions."
                )
            }
        }
    }

    fun inspectUsbHardware(deviceId: Int) {
        if (_uiState.value.isInspectingUsb || usbFormatJob?.isActive == true) return
        _uiState.update { it.copy(isInspectingUsb = true, usbPartitionError = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    UsbBlockDevice.open(getApplication(), deviceId).use { dev ->
                        PartitionTableManager.inspectDisk(dev)
                    }
                }
            }
            result.onSuccess { inspection ->
                appLogger.log(
                    AppLogCategory.USB,
                    "Inspected USB disk: ${inspection.hardware.displayName} total=${inspection.totalBytes} scheme=${inspection.detectedScheme} parts=${inspection.partitions.size}"
                )
                _uiState.update {
                    it.copy(
                        isInspectingUsb = false,
                        usbInspection = inspection,
                        usbHardwareDevices = UsbBlockDevice.listMassStorageDevices(getApplication()),
                    )
                }
            }.onFailure { err ->
                appLogger.logError(AppLogCategory.USB, "USB inspect error", err)
                _uiState.update {
                    it.copy(
                        isInspectingUsb = false,
                        usbPartitionError = err.message ?: "Could not read USB disk geometry.",
                    )
                }
            }
        }
    }

    fun runUsbPartitionAndFormat(
        deviceId: Int,
        scheme: PartitionScheme,
        drafts: List<UsbPartitionDraft>,
        mode: UsbFormatMode,
    ) {
        if (usbFormatJob?.isActive == true) return
        _uiState.update {
            it.copy(
                usbPartitionError = null,
                usbFormatCompletedSummary = null,
                usbFormatProgress = UsbFormatProgress(
                    stageTitle = "Opening USB Drive…",
                    detail = "Claiming exclusive USB Mass Storage interface…",
                    bytesProcessed = 0L,
                    totalBytes = 100L,
                    speedBytesPerSec = 0L,
                    currentPartitionIndex = 0,
                    totalPartitions = drafts.size,
                    isIndeterminate = true,
                ),
            )
        }

        usbFormatJob = viewModelScope.launch {
            try {
                val summary = withContext(Dispatchers.IO) {
                    UsbBlockDevice.open(getApplication(), deviceId).use { dev ->
                        val planned = PartitionTableManager.planPartitions(
                            totalBlocks = dev.totalBlocks,
                            blockSize = dev.blockSize,
                            scheme = scheme,
                            drafts = drafts,
                        )
                        FilesystemFormatter.formatDisk(
                            device = dev,
                            scheme = scheme,
                            partitions = planned,
                            mode = mode,
                            onProgress = { progress ->
                                _uiState.update { it.copy(usbFormatProgress = progress) }
                            },
                        )
                        buildString {
                            append("Formatted \"${dev.deviceInfo.displayName}\" using ${scheme.label} (${mode.label}):\n")
                            planned.forEach { p ->
                                val size = formatFileSize(p.sectorCount * dev.blockSize.toLong())
                                append("• #${p.index} \"${p.label}\" — ${p.filesystem.label} ($size)\n")
                            }
                        }.trimEnd()
                    }
                }
                appLogger.log(AppLogCategory.USB, "USB format success: $summary")
                _uiState.update {
                    it.copy(
                        usbFormatProgress = null,
                        usbFormatCompletedSummary = summary,
                        usbInspection = null,
                    )
                }
                refreshDrives(notify = false)
            } catch (_: CancellationException) {
                appLogger.log(AppLogCategory.USB, "USB format cancelled by user", AppLogLevel.WARN)
                _uiState.update { it.copy(usbFormatProgress = null) }
                showFeedback("USB formatting cancelled")
            } catch (err: Throwable) {
                appLogger.logError(AppLogCategory.USB, "USB format failed", err)
                _uiState.update {
                    it.copy(
                        usbFormatProgress = null,
                        usbPartitionError = err.message ?: "USB formatting failed.",
                    )
                }
            }
        }
    }

    fun cancelUsbFormat() {
        usbFormatJob?.cancel()
    }

    fun dismissUsbFormatSummary() {
        _uiState.update { it.copy(usbFormatCompletedSummary = null) }
    }

    fun dismissUsbPartitionError() {
        _uiState.update { it.copy(usbPartitionError = null) }
    }

    fun selectTab(tab: AppTab) {
        appLogger.log(AppLogCategory.NAV, "Switched tab to ${tab.name}")
        _uiState.update {
            it.copy(
                currentTab = tab,
                selectedPaths = emptySet(),
                isSearchActive = false,
                searchQuery = "",
            )
        }
        refreshAll()
    }

    fun navigateToDirectory(path: String) {
        if (_uiState.value.isRootDriveActive && !path.startsWith("content://")) {
            val norm = rootShell.normalizePath(path)
            appLogger.log(AppLogCategory.NAV, "Opened root directory (${AppLogSanitizer.describeRootArea(norm)})")
            rememberDriveLocation(ROOT_DRIVE_ID, norm)
            _uiState.update {
                it.copy(
                    currentTab = AppTab.FILES,
                    activeDriveId = ROOT_DRIVE_ID,
                    currentDirPath = norm,
                    canNavigateUp = norm != "/",
                    breadcrumbs = rootShell.buildBreadcrumbs(norm),
                    selectedPaths = emptySet(),
                    isSearchActive = false,
                    searchQuery = "",
                    isLoading = true,
                )
            }
            refreshAll()
            return
        }

        if (path.startsWith("content://")) {
            val drives = _uiState.value.drives.ifEmpty { listAllDrives() }
            val matchingDrive = drives.firstOrNull { it.id == _uiState.value.activeDriveId && it.isSafDrive }
                ?: drives.firstOrNull { drive ->
                    drive.isSafDrive && !drive.volumeUuid.isNullOrBlank() &&
                        path.contains(drive.volumeUuid, ignoreCase = true)
                }
                ?: drives.firstOrNull { it.isSafDrive }
                ?: return
            val treeUri = Uri.parse(matchingDrive.safTreeUri!!)
            val rootUriStr = safUsb.rootDocUriString(treeUri)
            rememberDriveLocation(matchingDrive.id, path)
            _uiState.update {
                it.copy(
                    currentTab = AppTab.FILES,
                    activeDriveId = matchingDrive.id,
                    currentDirPath = path,
                    canNavigateUp = path != rootUriStr,
                    breadcrumbs = safUsb.buildBreadcrumbs(treeUri, path, matchingDrive.label),
                    selectedPaths = emptySet(),
                    isSearchActive = false,
                    searchQuery = "",
                )
            }
            refreshAll()
            return
        }

        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory || !repository.isInsideAllowedStorage(dir)) return
        val canonicalDir = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)

        // Match which drive contains this directory
        val drives = _uiState.value.drives.ifEmpty { listAllDrives() }
        val matchingDrive = drives.firstOrNull { drive ->
            if (drive.isRoot) return@firstOrNull false
            val rp = drive.rootPath ?: return@firstOrNull false
            repository.isInsideRoot(dir, File(rp))
        }
        val targetDriveId = matchingDrive?.id ?: _uiState.value.activeDriveId
        val rootDir = File(matchingDrive?.rootPath ?: activeRootPath())
        val rootPath = runCatching { rootDir.canonicalPath }.getOrDefault(rootDir.absolutePath)
        val rootLabel = matchingDrive?.label ?: _uiState.value.activeRootLabel

        appLogger.log(AppLogCategory.NAV, "Opened directory (${AppLogSanitizer.describeStorageTier(canonicalDir)})")
        rememberDriveLocation(targetDriveId, canonicalDir)
        _uiState.update {
            it.copy(
                currentTab = AppTab.FILES,
                activeDriveId = targetDriveId,
                currentDirPath = canonicalDir,
                canNavigateUp = canonicalDir != rootPath,
                breadcrumbs = repository.buildBreadcrumbs(dir, rootDir, rootLabel),
                selectedPaths = emptySet(),
                isSearchActive = false,
                searchQuery = "",
            )
        }
        refreshAll()
    }

    fun navigateUp(): Boolean {
        val currentPath = _uiState.value.currentDirPath
        if (_uiState.value.isRootDriveActive) {
            val parent = rootShell.parentPath(currentPath) ?: return false
            navigateToDirectory(parent)
            return true
        }
        if (currentPath.startsWith("content://")) {
            val safTree = _uiState.value.activeDrive?.safTreeUri ?: return false
            val parent = safUsb.parentDocUriString(Uri.parse(safTree), currentPath) ?: return false
            navigateToDirectory(parent)
            return true
        }
        val rootPath = activeRootPath()
        val current = File(currentPath)
        val currentCanonical = runCatching { current.canonicalPath }.getOrDefault(current.absolutePath)
        if (currentCanonical == rootPath) return false
        val parent = current.parentFile ?: activeRootFile()
        navigateToDirectory(parent.absolutePath)
        return true
    }

    fun openItem(item: FileItem) {
        if (item.isDirectory) {
            navigateToDirectory(item.path)
            return
        }

        if (item.isRootItem) {
            viewModelScope.launch {
                showFeedback("Opening \"${item.name}\" as root…")
                rootShell.materializeToCache(item)
                    .onSuccess { cachedFile ->
                        val localPreviewItem = item.copy(
                            path = cachedFile.absolutePath,
                            sizeBytes = cachedFile.length(),
                        )
                        viewingSafOrigin = null
                        viewingRootOrigin = cachedFile.absolutePath to item.path
                        notificationAutoDismissJob?.cancel()
                        appLogger.log(AppLogCategory.VIEWER, "Opened root file (${AppLogSanitizer.describeFile(item)})")
                        _uiState.update {
                            it.copy(
                                viewingFile = localPreviewItem,
                                viewerSiblingImages = if (item.type == FileType.IMAGE) listOf(localPreviewItem) else emptyList(),
                                viewerSiblingAudio = if (item.type == FileType.AUDIO) listOf(localPreviewItem) else emptyList(),
                                activeNotification = null,
                                feedback = null,
                            )
                        }
                    }
                    .onFailure { err ->
                        appLogger.logError(AppLogCategory.VIEWER, "Failed to open root file (${AppLogSanitizer.describeFile(item)})", err)
                        showFeedback(err.message ?: "Could not open \"${item.name}\" as root")
                    }
            }
            return
        }

        if (item.isSafUri) {
            viewModelScope.launch {
                showFeedback("Opening \"${item.name}\" from USB…")
                safUsb.materializeToCache(item)
                    .onSuccess { cachedFile ->
                        val localPreviewItem = item.copy(
                            path = cachedFile.absolutePath,
                            sizeBytes = cachedFile.length(),
                        )
                        viewingRootOrigin = null
                        viewingSafOrigin = cachedFile.absolutePath to item.path
                        notificationAutoDismissJob?.cancel()
                        _uiState.update {
                            it.copy(
                                viewingFile = localPreviewItem,
                                viewerSiblingImages = if (item.type == FileType.IMAGE) listOf(localPreviewItem) else emptyList(),
                                viewerSiblingAudio = if (item.type == FileType.AUDIO) listOf(localPreviewItem) else emptyList(),
                                activeNotification = null,
                                feedback = null,
                            )
                        }
                    }
                    .onFailure { err ->
                        showFeedback(err.message ?: "Could not open \"${item.name}\" from USB")
                    }
            }
            return
        }

        viewingSafOrigin = null
        viewingRootOrigin = null
        appLogger.log(AppLogCategory.VIEWER, "Opened file (${AppLogSanitizer.describeFile(item)})")
        // Open viewer IMMEDIATELY on single tap — no async delay, cannot be clobbered by DataStore refresh!
        val immediateSiblings = if (item.type == FileType.IMAGE) {
            val fromCurrentList = _uiState.value.items.filter { it.type == FileType.IMAGE }
            if (fromCurrentList.any { it.path == item.path }) fromCurrentList else listOf(item)
        } else {
            emptyList()
        }
        val immediateAudioSiblings = if (item.type == FileType.AUDIO) {
            val fromCurrentList = _uiState.value.items.filter { it.type == FileType.AUDIO }
            if (fromCurrentList.any { it.path == item.path }) fromCurrentList else listOf(item)
        } else {
            emptyList()
        }

        _uiState.update {
            it.copy(
                viewingFile = item,
                viewerSiblingImages = immediateSiblings,
                viewerSiblingAudio = immediateAudioSiblings,
            )
        }

        viewModelScope.launch {
            preferences.recordRecentOpen(item.path)
            if (item.type == FileType.IMAGE || item.type == FileType.AUDIO) {
                val parent = item.file.parentFile ?: activeRootFile()
                val matchingRoot = repository.allowedDriveRoots()
                    .firstOrNull { repository.isInsideRoot(parent, it) }
                    ?: activeRootFile()
                val siblings = repository.listDirectory(
                    directory = parent,
                    rootDir = matchingRoot,
                    sortOption = SortOption.NAME_ASC,
                ).filter { it.type == item.type }

                if (siblings.isNotEmpty()) {
                    _uiState.update { state ->
                        if (state.viewingFile?.path == item.path) {
                            if (item.type == FileType.IMAGE) {
                                state.copy(viewerSiblingImages = siblings)
                            } else {
                                state.copy(viewerSiblingAudio = siblings)
                            }
                        } else {
                            state
                        }
                    }
                }
            }
        }
    }

    fun switchViewerFile(item: FileItem) {
        _uiState.update { it.copy(viewingFile = item) }
        viewModelScope.launch {
            preferences.recordRecentOpen(item.path)
        }
    }

    fun closeViewer() {
        _uiState.update { it.copy(viewingFile = null, viewerSiblingImages = emptyList(), viewerSiblingAudio = emptyList()) }
        refreshAll()
    }

    fun printFile(context: Context, item: FileItem) {
        appLogger.log(AppLogCategory.VIEWER, "Print requested (${AppLogSanitizer.describeFile(item)})")
        viewModelScope.launch {
            FilePrintService.printFile(context, item, rootShell)
                .onFailure { err ->
                    appLogger.logError(AppLogCategory.VIEWER, "Print failed (${AppLogSanitizer.describeFile(item)})", err)
                    showFeedback(err.message ?: "Unable to print \"${item.name}\"")
                }
        }
    }

    fun printItems(context: Context, items: List<FileItem>) {
        if (items.isEmpty()) return
        if (items.size == 1) {
            printFile(context, items.first())
            return
        }
        appLogger.log(AppLogCategory.VIEWER, "Batch print requested (${items.size} items)")
        viewModelScope.launch {
            FilePrintService.printImages(context, items, rootShell)
                .onFailure { err ->
                    appLogger.logError(AppLogCategory.VIEWER, "Batch print failed (${items.size} items)", err)
                    showFeedback(err.message ?: "Unable to print selected files")
                }
        }
    }

    fun stageClipboard(items: List<FileItem>, mode: ClipboardMode) {
        if (items.isEmpty()) return
        val verb = if (mode == ClipboardMode.CUT) "Cut" else "Copied"
        appLogger.log(AppLogCategory.TRANSFER, "$verb ${items.size} item(s) to clipboard")
        _uiState.update {
            it.copy(
                currentTab = AppTab.FILES,
                clipboard = FileClipboard(items = items, mode = mode),
                selectedPaths = emptySet(),
            )
        }
    }

    fun clearClipboard() {
        _uiState.update { it.copy(clipboard = null) }
    }

    fun pasteClipboardHere() {
        val clip = _uiState.value.clipboard ?: return
        if (_uiState.value.currentTab != AppTab.FILES) {
            _uiState.update { it.copy(currentTab = AppTab.FILES) }
            return
        }
        val destPath = _uiState.value.currentDirPath
        val destName = _uiState.value.breadcrumbs.lastOrNull()?.name ?: _uiState.value.activeRootLabel
        pasteClipboardToFolder(destPath, destName)
    }

    fun pasteClipboardToFolder(targetFolderPath: String, targetFolderName: String) {
        val clip = _uiState.value.clipboard ?: return
        val isMove = clip.mode == ClipboardMode.CUT
        val opLabel = if (isMove) "Moving" else "Copying"
        executeTransfer(
            items = clip.items,
            targetFolderPath = targetFolderPath,
            targetFolderName = targetFolderName,
            isMove = isMove,
            operationLabel = opLabel,
            clearClipboardOnSuccess = true,
        )
    }

    fun resolveConflict(resolution: ConflictResolution) {
        val deferred = conflictDeferred
        conflictDeferred = null
        _uiState.update { it.copy(activeConflict = null) }
        deferred?.complete(resolution)
    }

    private suspend fun awaitConflict(conflict: TransferConflict): ConflictResolution {
        val deferred = CompletableDeferred<ConflictResolution>()
        conflictDeferred = deferred
        _uiState.update { it.copy(activeConflict = conflict, isTransferBackgrounded = false) }
        return try {
            deferred.await()
        } finally {
            if (conflictDeferred === deferred) conflictDeferred = null
            _uiState.update { it.copy(activeConflict = null) }
        }
    }

    fun cancelTransfer() {
        conflictDeferred?.cancel()
        conflictDeferred = null
        transferJob?.cancel()
        transferJob = null
        FolioTransferService.stop(getApplication())
        _uiState.update {
            it.copy(
                transferProgress = null,
                isTransferBackgrounded = false,
                activeConflict = null,
            )
        }
        showFeedback("Transfer cancelled")
        refreshAll()
    }

    fun toggleSelection(path: String) {
        _uiState.update { state ->
            val updated = state.selectedPaths.toMutableSet()
            if (!updated.add(path)) updated.remove(path)
            state.copy(selectedPaths = updated)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedPaths = emptySet()) }
    }

    fun selectAllInCurrentView() {
        _uiState.update { state ->
            val allPaths = state.items.map { it.path }.toSet()
            val next = if (allPaths.isNotEmpty() && state.selectedPaths.containsAll(allPaths)) {
                emptySet()
            } else {
                allPaths
            }
            state.copy(selectedPaths = next)
        }
    }

    fun setSearchActive(active: Boolean) {
        _uiState.update {
            it.copy(
                isSearchActive = active,
                searchQuery = if (active) it.searchQuery else "",
            )
        }
        refreshAll()
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        refreshAll()
    }

    fun setRecentFilter(type: FileType?) {
        _uiState.update { it.copy(recentFilter = type) }
    }

    fun toggleViewMode() {
        val next = if (_uiState.value.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
        setViewMode(next)
    }

    fun setViewMode(mode: ViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
        viewModelScope.launch { preferences.setViewMode(mode) }
    }

    fun setSortOption(option: SortOption) {
        viewModelScope.launch { preferences.setSortOption(option) }
    }

    fun dismissDragTip() {
        viewModelScope.launch { preferences.dismissDragTip() }
    }

    fun toggleQuickShelf() {
        val next = !_uiState.value.showQuickShelf
        viewModelScope.launch { preferences.setShowQuickShelf(next) }
    }

    fun onViewerFileModified() {
        val rootOrigin = viewingRootOrigin
        if (rootOrigin != null) {
            val (localCachePath, rootFilePath) = rootOrigin
            viewModelScope.launch {
                rootShell.writeCacheBackToRoot(File(localCachePath), rootFilePath)
                    .onSuccess {
                        appLogger.log(AppLogCategory.FILES, "Saved root file edits (${AppLogSanitizer.describeRootArea(rootFilePath)})")
                    }
                    .onFailure { err ->
                        appLogger.logError(AppLogCategory.FILES, "Failed to save root edits (${AppLogSanitizer.describeRootArea(rootFilePath)})", err)
                        showFeedback(err.message ?: "Could not save edits back to root filesystem")
                    }
                refreshAll()
            }
            return
        }
        val origin = viewingSafOrigin
        if (origin != null) {
            val (localCachePath, safDocUri) = origin
            viewModelScope.launch {
                safUsb.writeLocalFileBackToSaf(File(localCachePath), safDocUri)
                    .onFailure { err -> showFeedback(err.message ?: "Could not save edits back to USB") }
                refreshAll()
            }
        } else {
            refreshAll()
        }
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            val currentPath = _uiState.value.currentDirPath
            if (_uiState.value.isRootDriveActive) {
                rootShell.createDirectory(currentPath, name)
                    .onSuccess { createdName ->
                        appLogger.log(AppLogCategory.FILES, "Created folder (root-fs, ${AppLogSanitizer.describeRootArea(currentPath)})")
                        showFeedback("Created folder \"$createdName\"")
                        refreshAll()
                    }
                    .onFailure { err ->
                        appLogger.logError(AppLogCategory.FILES, "Create root folder failed", err)
                        showFeedback(err.message ?: "Could not create folder as root")
                    }
                return@launch
            }
            val safTree = _uiState.value.activeDrive?.safTreeUri
            if (currentPath.startsWith("content://") && !safTree.isNullOrBlank()) {
                safUsb.createFolder(Uri.parse(safTree), currentPath, name)
                    .onSuccess { createdName ->
                        appLogger.log(AppLogCategory.FILES, "Created folder (usb-saf)")
                        showFeedback("Created folder \"$createdName\"")
                        refreshAll()
                    }
                    .onFailure { err ->
                        appLogger.logError(AppLogCategory.FILES, "Create folder failed (usb-saf)", err)
                        showFeedback(err.message ?: "Could not create folder")
                    }
                return@launch
            }
            val dir = File(currentPath)
            repository.createFolder(dir, name)
                .onSuccess { created ->
                    appLogger.log(AppLogCategory.FILES, "Created folder (${AppLogSanitizer.describeStorageTier(currentPath)})")
                    showFeedback("Created folder \"${created.name}\"")
                    refreshAll()
                }
                .onFailure { err ->
                    appLogger.logError(AppLogCategory.FILES, "Create folder failed", err)
                    showFeedback(err.message ?: "Could not create folder")
                }
        }
    }

    fun createTextFile(name: String, content: String) {
        if (transferJob?.isActive == true) {
            showFeedback("Another operation is already in progress")
            return
        }
        transferJob = viewModelScope.launch {
            try {
                val currentPath = _uiState.value.currentDirPath
                val contentBytes = content.toByteArray(Charsets.UTF_8).size.toLong()
                if (_uiState.value.isRootDriveActive) {
                    val cleanName = rootShell.sanitizeName(name)
                    if (cleanName.isBlank()) {
                        showFeedback("File name cannot be empty")
                        return@launch
                    }
                    val targetPath = rootShell.joinPath(currentPath, cleanName)
                    val existing = rootShell.statPath(targetPath)
                    if (existing != null) {
                        val choice = awaitConflict(
                            TransferConflict(
                                fileName = cleanName,
                                sourcePath = cleanName,
                                destPath = targetPath,
                                sourceSizeBytes = contentBytes,
                                destSizeBytes = existing.sizeBytes,
                                sourceLastModified = System.currentTimeMillis(),
                                destLastModified = existing.lastModified,
                                isDirectory = existing.isDirectory,
                            )
                        )
                        if (choice == ConflictResolution.SKIP || choice == ConflictResolution.SKIP_ALL) {
                            showFeedback("Skipped \"$cleanName\"")
                            return@launch
                        }
                    }
                    rootShell.createTextFile(currentPath, cleanName, content)
                        .onSuccess { createdName ->
                            val verb = if (existing != null) "Replaced" else "Created"
                            appLogger.log(
                                AppLogCategory.FILES,
                                "$verb file (root-fs, ${AppLogSanitizer.describeFileExtension(createdName)}, ${formatFileSize(contentBytes)})",
                            )
                            showFeedback("$verb \"$createdName\"")
                            refreshAll()
                        }
                        .onFailure { err ->
                            appLogger.logError(AppLogCategory.FILES, "Create root file failed", err)
                            showFeedback(err.message ?: "Could not create file as root")
                        }
                    return@launch
                }
                val safTree = _uiState.value.activeDrive?.safTreeUri
                if (currentPath.startsWith("content://") && !safTree.isNullOrBlank()) {
                    val treeUri = Uri.parse(safTree)
                    val cleanName = safUsb.sanitizeName(name)
                    if (cleanName.isBlank()) {
                        showFeedback("File name cannot be empty")
                        return@launch
                    }
                    val existing = safUsb.findExistingChild(treeUri, currentPath, cleanName)
                    if (existing != null) {
                        val choice = awaitConflict(
                            TransferConflict(
                                fileName = cleanName,
                                sourcePath = cleanName,
                                destPath = existing.path,
                                sourceSizeBytes = contentBytes,
                                destSizeBytes = existing.sizeBytes,
                                sourceLastModified = System.currentTimeMillis(),
                                destLastModified = existing.lastModified,
                                isDirectory = existing.isDirectory,
                            )
                        )
                        if (choice == ConflictResolution.SKIP || choice == ConflictResolution.SKIP_ALL) {
                            showFeedback("Skipped \"$cleanName\"")
                            return@launch
                        }
                    }
                    safUsb.createTextFile(treeUri, currentPath, name, content, overwriteExistingUri = existing?.path)
                        .onSuccess { createdName ->
                            val verb = if (existing != null) "Replaced" else "Created"
                            appLogger.log(
                                AppLogCategory.FILES,
                                "$verb file (usb-saf, ${AppLogSanitizer.describeFileExtension(createdName)}, ${formatFileSize(contentBytes)})",
                            )
                            showFeedback("$verb \"$createdName\"")
                            refreshAll()
                        }
                        .onFailure { err ->
                            appLogger.logError(AppLogCategory.FILES, "Create file failed (usb-saf)", err)
                            showFeedback(err.message ?: "Could not create file")
                        }
                    return@launch
                }
                val dir = File(currentPath)
                val cleanName = repository.sanitizeName(name)
                if (cleanName.isBlank()) {
                    showFeedback("File name cannot be empty")
                    return@launch
                }
                val existing = File(dir, cleanName)
                val existed = existing.exists()
                if (existed) {
                    val choice = awaitConflict(
                        TransferConflict(
                            fileName = cleanName,
                            sourcePath = cleanName,
                            destPath = existing.absolutePath,
                            sourceSizeBytes = contentBytes,
                            destSizeBytes = if (existing.isDirectory) 0L else existing.length(),
                            sourceLastModified = System.currentTimeMillis(),
                            destLastModified = existing.lastModified(),
                            isDirectory = existing.isDirectory,
                        )
                    )
                    if (choice == ConflictResolution.SKIP || choice == ConflictResolution.SKIP_ALL) {
                        showFeedback("Skipped \"$cleanName\"")
                        return@launch
                    }
                }
                repository.createTextFile(dir, name, content, overwrite = existed)
                    .onSuccess { created ->
                        val verb = if (existed) "Replaced" else "Created"
                        appLogger.log(
                            AppLogCategory.FILES,
                            "$verb file (${AppLogSanitizer.describeStorageTier(currentPath)}, ${AppLogSanitizer.describeFileExtension(created.name)}, ${formatFileSize(contentBytes)})",
                        )
                        showFeedback("$verb \"${created.name}\"")
                        refreshAll()
                    }
                    .onFailure { err ->
                        appLogger.logError(AppLogCategory.FILES, "Create file failed", err)
                        showFeedback(err.message ?: "Could not create file")
                    }
            } catch (_: CancellationException) {
                // Handled by cancelTransfer()
            } finally {
                _uiState.update { it.copy(activeConflict = null) }
            }
        }
    }

    fun renameItem(item: FileItem, newName: String) {
        viewModelScope.launch {
            if (item.isRootItem) {
                rootShell.rename(item.path, newName)
                    .onSuccess {
                        appLogger.log(
                            AppLogCategory.FILES,
                            "Renamed item (root-fs, ${if (item.isDirectory) "folder" else AppLogSanitizer.describeFileExtension(newName)})",
                        )
                        showFeedback("Renamed to \"$newName\"")
                        refreshAll()
                    }
                    .onFailure { err ->
                        appLogger.logError(AppLogCategory.FILES, "Root rename failed", err)
                        showFeedback(err.message ?: "Rename failed")
                    }
                return@launch
            }
            if (item.isSafUri) {
                safUsb.renameItem(item.path, newName)
                    .onSuccess {
                        appLogger.log(
                            AppLogCategory.FILES,
                            "Renamed item (usb-saf, ${if (item.isDirectory) "folder" else AppLogSanitizer.describeFileExtension(newName)})",
                        )
                        showFeedback("Renamed to \"$newName\"")
                        refreshAll()
                    }
                    .onFailure { err ->
                        appLogger.logError(AppLogCategory.FILES, "Rename failed (usb-saf)", err)
                        showFeedback(err.message ?: "Rename failed")
                    }
                return@launch
            }
            repository.renameFile(item.file, newName)
                .onSuccess { pair ->
                    preferences.remapPaths(listOf(pair))
                    appLogger.log(
                        AppLogCategory.FILES,
                        "Renamed item (local, ${if (item.isDirectory) "folder" else AppLogSanitizer.describeFileExtension(newName)})",
                    )
                    showFeedback("Renamed to \"$newName\"")
                    refreshAll()
                }
                .onFailure { err ->
                    appLogger.logError(AppLogCategory.FILES, "Rename failed", err)
                    showFeedback(err.message ?: "Rename failed")
                }
        }
    }

    fun copyItemsToFolder(items: List<FileItem>, targetFolderPath: String, targetFolderName: String) {
        if (items.isEmpty()) return
        executeTransfer(
            items = items,
            targetFolderPath = targetFolderPath,
            targetFolderName = targetFolderName,
            isMove = false,
            operationLabel = "Copying",
            clearClipboardOnSuccess = false,
        )
    }

    fun cutItemsToFolder(items: List<FileItem>, targetFolderPath: String, targetFolderName: String) {
        if (items.isEmpty()) return
        executeTransfer(
            items = items,
            targetFolderPath = targetFolderPath,
            targetFolderName = targetFolderName,
            isMove = true,
            operationLabel = "Moving",
            clearClipboardOnSuccess = false,
        )
    }

    fun moveItemsToFolder(
        items: List<FileItem>,
        targetFolderPath: String,
        targetFolderName: String,
        verb: String = "Moved",
    ) {
        if (items.isEmpty()) return
        executeTransfer(
            items = items,
            targetFolderPath = targetFolderPath,
            targetFolderName = targetFolderName,
            isMove = true,
            operationLabel = if (verb.equals("Cut", ignoreCase = true)) "Moving" else "Moving",
            clearClipboardOnSuccess = false,
        )
    }

    private fun executeTransfer(
        items: List<FileItem>,
        targetFolderPath: String,
        targetFolderName: String,
        isMove: Boolean,
        operationLabel: String,
        clearClipboardOnSuccess: Boolean,
    ) {
        if (items.isEmpty()) return
        if (transferJob?.isActive == true) {
            showFeedback("Another file transfer is already in progress")
            return
        }

        _uiState.update { it.copy(selectedPaths = emptySet(), isTransferBackgrounded = false) }
        val appContext = getApplication<Application>()
        transferJob = viewModelScope.launch {
            val targetIsSaf = targetFolderPath.startsWith("content://")
            val anySourceIsSaf = items.any { it.isSafUri }
            val anySourceIsRoot = items.any { it.isRootItem }
            val targetIsRoot = !targetIsSaf && (_uiState.value.isRootDriveActive || !repository.isInsideAllowedStorage(File(targetFolderPath)))

            val reportProgress: (TransferProgressState) -> Unit = { progress ->
                _uiState.update { it.copy(transferProgress = progress) }
                if (_uiState.value.backgroundFileOpsEnabled || _uiState.value.isTransferBackgrounded) {
                    FolioTransferService.startOrUpdate(
                        context = appContext,
                        progress = progress,
                        onCancelRequested = ::cancelTransfer,
                    )
                }
            }

            val result = if (targetIsSaf || anySourceIsSaf) {
                val targetSafTree = if (targetIsSaf) {
                    val drives = _uiState.value.drives.ifEmpty { listAllDrives() }
                    val matched = drives.firstOrNull { it.id == _uiState.value.activeDriveId && it.isSafDrive }
                        ?: drives.firstOrNull { d ->
                            d.isSafDrive && !d.volumeUuid.isNullOrBlank() &&
                                targetFolderPath.contains(d.volumeUuid, ignoreCase = true)
                        }
                        ?: drives.firstOrNull { it.isSafDrive }
                    matched?.safTreeUri?.let { Uri.parse(it) }
                } else {
                    null
                }
                safUsb.transferCrossStorage(
                    sources = items,
                    targetDirPath = targetFolderPath,
                    targetSafTreeUri = targetSafTree,
                    isMove = isMove,
                    operationLabel = operationLabel,
                    destinationName = targetFolderName,
                    onProgress = reportProgress,
                    onConflict = ::awaitConflict,
                )
            } else if ((targetIsRoot || anySourceIsRoot) && _uiState.value.rootStatus.isGranted) {
                rootShell.transferFiles(
                    sources = items,
                    targetDirPath = targetFolderPath,
                    isMove = isMove,
                    operationLabel = operationLabel,
                    destinationName = targetFolderName,
                    onProgress = reportProgress,
                    onConflict = ::awaitConflict,
                )
            } else {
                val targetDir = File(targetFolderPath)
                repository.transferFiles(
                    files = items.map { it.file },
                    targetDir = targetDir,
                    isMove = isMove,
                    operationLabel = operationLabel,
                    destinationName = targetFolderName,
                    onProgress = reportProgress,
                    onConflict = ::awaitConflict,
                )
            }

            FolioTransferService.stop(appContext)
            _uiState.update { state ->
                state.copy(
                    transferProgress = null,
                    isTransferBackgrounded = false,
                    activeConflict = null,
                    clipboard = if (clearClipboardOnSuccess && result.isSuccess && result.getOrNull()?.cancelled == false) {
                        null
                    } else {
                        state.clipboard
                    },
                )
            }
            conflictDeferred = null

            result.onSuccess { summary ->
                if (summary.cancelled) {
                    showFeedback("Transfer cancelled")
                    refreshAll()
                    return@onSuccess
                }
                if (summary.movedAbsolutePairs.isNotEmpty()) {
                    preferences.remapPaths(summary.movedAbsolutePairs)
                }
                val verbPast = if (isMove) "Moved" else "Copied"
                val message = buildString {
                    if (summary.completedCount > 0) {
                        append("$verbPast ${summary.completedCount} item(s) to $targetFolderName")
                        if (summary.replacedCount > 0) append(" (${summary.replacedCount} replaced)")
                        if (summary.skippedCount > 0) append(", ${summary.skippedCount} skipped")
                    } else if (summary.skippedCount > 0) {
                        append("Skipped ${summary.skippedCount} conflicting item(s)")
                    } else {
                        append("Nothing to transfer")
                    }
                }
                appLogger.log(
                    AppLogCategory.TRANSFER,
                    "$verbPast ${summary.completedCount} item(s) (replaced=${summary.replacedCount}, skipped=${summary.skippedCount}, dest=${AppLogSanitizer.describeStorageTier(targetFolderPath, isRoot = _uiState.value.isRootDriveActive)})",
                )
                val undo = if (isMove && summary.movedAbsolutePairs.isNotEmpty() && summary.replacedCount == 0) {
                    UndoAction.ReverseMove(summary.movedAbsolutePairs)
                } else {
                    null
                }
                showFeedback(message, undo)
                refreshAll()
            }.onFailure { err ->
                appLogger.logError(
                    AppLogCategory.TRANSFER,
                    "Transfer failed (dest=${AppLogSanitizer.describeStorageTier(targetFolderPath, isRoot = _uiState.value.isRootDriveActive)})",
                    err,
                )
                showFeedback(err.message ?: "File transfer failed")
                refreshAll()
            }
        }
    }

    fun packItemsToArchive(
        items: List<FileItem>,
        baseName: String,
        format: ArchiveFormat,
        level: ArchiveCompressionLevel,
    ) {
        if (items.isEmpty()) return
        if (transferJob?.isActive == true) {
            showFeedback("Another operation is already in progress")
            return
        }

        val cleanedBase = baseName.trim()
            .replace('/', '_')
            .replace('\\', '_')
            .removeSuffix(".${format.extension}")
            .ifBlank { "Archive" }

        val targetDir = if (_uiState.value.currentTab == AppTab.FILES) {
            File(_uiState.value.currentDirPath)
        } else {
            items.first().file.parentFile ?: File(_uiState.value.currentDirPath)
        }

        val outputFile = File(targetDir, "$cleanedBase.${format.extension}")
        _uiState.update { it.copy(selectedPaths = emptySet(), isTransferBackgrounded = false) }
        val appContext = getApplication<Application>()

        transferJob = viewModelScope.launch {
            try {
                if (outputFile.exists()) {
                    val estimatedSourceSize = items.sumOf { it.sizeBytes.coerceAtLeast(0L) }
                    val choice = awaitConflict(
                        TransferConflict(
                            fileName = outputFile.name,
                            sourcePath = "${items.size} item(s)",
                            destPath = outputFile.absolutePath,
                            sourceSizeBytes = estimatedSourceSize,
                            destSizeBytes = if (outputFile.isDirectory) 0L else outputFile.length(),
                            sourceLastModified = System.currentTimeMillis(),
                            destLastModified = outputFile.lastModified(),
                            isDirectory = outputFile.isDirectory,
                        )
                    )
                    if (choice == ConflictResolution.SKIP || choice == ConflictResolution.SKIP_ALL) {
                        showFeedback("Skipped \"${outputFile.name}\"")
                        return@launch
                    }
                    if (outputFile.isDirectory) {
                        withContext(Dispatchers.IO) { outputFile.deleteRecursively() }
                    }
                }

                val result = ArchiveManager.packFiles(
                    sources = items.map { it.file },
                    outputFile = outputFile,
                    format = format,
                    compressionLevel = level,
                    onProgress = { progress ->
                        _uiState.update { it.copy(transferProgress = progress) }
                        if (_uiState.value.backgroundFileOpsEnabled || _uiState.value.isTransferBackgrounded) {
                            FolioTransferService.startOrUpdate(appContext, progress, ::cancelTransfer)
                        }
                    },
                )

                FolioTransferService.stop(appContext)
                _uiState.update { it.copy(transferProgress = null, isTransferBackgrounded = false, activeConflict = null) }

                result.onSuccess { created ->
                    appLogger.log(
                        AppLogCategory.ARCHIVE,
                        "Packed ${items.size} item(s) into .${format.extension} (${formatFileSize(created.length())})",
                    )
                    showFeedback("Packed \"${created.name}\" (${formatFileSize(created.length())})")
                    refreshAll()
                }.onFailure { err ->
                    appLogger.logError(AppLogCategory.ARCHIVE, "Archive packing failed (.${format.extension})", err)
                    showFeedback(err.message ?: "Could not create archive")
                    refreshAll()
                }
            } catch (_: CancellationException) {
                FolioTransferService.stop(appContext)
                _uiState.update { it.copy(transferProgress = null, isTransferBackgrounded = false, activeConflict = null) }
            }
        }
    }

    fun extractArchive(item: FileItem, extractToSubfolder: Boolean) {
        if (item.isDirectory || !item.file.exists()) return
        if (transferJob?.isActive == true) {
            showFeedback("Another operation is already in progress")
            return
        }

        val parentDir = item.file.parentFile ?: File(_uiState.value.currentDirPath)
        val destDir = if (extractToSubfolder) {
            val folderName = item.name.substringBeforeLast('.').ifBlank { "${item.name}_extracted" }
            File(parentDir, folderName)
        } else {
            parentDir
        }

        _uiState.update { it.copy(selectedPaths = emptySet(), isTransferBackgrounded = false) }
        val appContext = getApplication<Application>()

        transferJob = viewModelScope.launch {
            val result = ArchiveManager.extractArchive(
                archiveFile = item.file,
                destDir = destDir,
                onProgress = { progress ->
                    _uiState.update { it.copy(transferProgress = progress) }
                    if (_uiState.value.backgroundFileOpsEnabled || _uiState.value.isTransferBackgrounded) {
                        FolioTransferService.startOrUpdate(appContext, progress, ::cancelTransfer)
                    }
                },
                onConflict = ::awaitConflict,
            )

            FolioTransferService.stop(appContext)
            _uiState.update { it.copy(transferProgress = null, isTransferBackgrounded = false, activeConflict = null) }
            conflictDeferred = null

            result.onSuccess { summary ->
                if (summary.cancelled) {
                    showFeedback("Extraction cancelled")
                    refreshAll()
                    return@onSuccess
                }
                val message = buildString {
                    if (summary.completedCount > 0) {
                        append("Extracted ${summary.completedCount} item(s) to ${destDir.name}")
                        if (summary.replacedCount > 0) append(" (${summary.replacedCount} replaced)")
                        if (summary.skippedCount > 0) append(", ${summary.skippedCount} skipped")
                    } else if (summary.skippedCount > 0) {
                        append("Skipped ${summary.skippedCount} existing item(s)")
                    } else {
                        append("Archive was empty")
                    }
                }
                val wasViewingThis = _uiState.value.viewingFile?.path == item.path
                if (wasViewingThis) {
                    _uiState.update { it.copy(viewingFile = null, viewerSiblingImages = emptyList(), viewerSiblingAudio = emptyList()) }
                }
                appLogger.log(
                    AppLogCategory.ARCHIVE,
                    "Extracted ${summary.completedCount} item(s) (replaced=${summary.replacedCount}, skipped=${summary.skippedCount}, subfolder=$extractToSubfolder)",
                )
                showFeedback(message)
                if (extractToSubfolder && destDir.exists() && destDir.isDirectory && repository.isInsideAllowedStorage(destDir)) {
                    navigateToDirectory(destDir.absolutePath)
                } else {
                    refreshAll()
                }
            }.onFailure { err ->
                appLogger.logError(AppLogCategory.ARCHIVE, "Archive extraction failed (${AppLogSanitizer.describeFile(item)})", err)
                showFeedback(err.message ?: "Extraction failed")
                refreshAll()
            }
        }
    }

    fun moveItemsToParent(items: List<FileItem>) {
        val currentPath = _uiState.value.currentDirPath
        val rootLabel = _uiState.value.activeRootLabel
        if (_uiState.value.isRootDriveActive) {
            val parent = rootShell.parentPath(currentPath)
            if (parent == null) {
                showFeedback("Already at /")
                return
            }
            val parentName = if (parent == "/") "/" else parent.substringAfterLast('/')
            moveItemsToFolder(items, parent, parentName)
            return
        }
        if (currentPath.startsWith("content://")) {
            val safTree = _uiState.value.activeDrive?.safTreeUri ?: return
            val parent = safUsb.parentDocUriString(Uri.parse(safTree), currentPath)
            if (parent == null) {
                showFeedback("Already at $rootLabel")
                return
            }
            val parentName = _uiState.value.breadcrumbs.dropLast(1).lastOrNull()?.name ?: rootLabel
            moveItemsToFolder(items, parent, parentName)
            return
        }
        val rootPath = activeRootPath()
        val current = File(currentPath)
        val currentCanonical = runCatching { current.canonicalPath }.getOrDefault(current.absolutePath)
        if (currentCanonical == rootPath) {
            showFeedback("Already at $rootLabel")
            return
        }
        val parent = current.parentFile ?: activeRootFile()
        val parentCanonical = runCatching { parent.canonicalPath }.getOrDefault(parent.absolutePath)
        val parentName = if (parentCanonical == rootPath) rootLabel else parent.name
        moveItemsToFolder(items, parent.absolutePath, parentName)
    }

    fun deleteItems(items: List<FileItem>, forcePermanent: Boolean = false) {
        if (items.isEmpty()) return
        val rootItems = items.filter { it.isRootItem }
        val safItems = items.filter { it.isSafUri && !it.isRootItem }
        val localItems = items.filterNot { it.isSafUri || it.isRootItem }
        val useRecycleBin = _uiState.value.recycleBinEnabled && !forcePermanent

        viewModelScope.launch {
            if (rootItems.isNotEmpty() && localItems.isEmpty() && safItems.isEmpty()) {
                rootShell.deleteItems(rootItems)
                    .onSuccess { deleted ->
                        val label = if (deleted == 1 && rootItems.size == 1) {
                            "Deleted \"${rootItems.first().name}\" permanently as root"
                        } else {
                            "Deleted $deleted item(s) permanently as root"
                        }
                        appLogger.log(AppLogCategory.FILES, "Deleted $deleted item(s) permanently (root-fs)")
                        _uiState.update { state ->
                            val closeViewer = state.viewingFile?.path in items.map { it.path }
                            state.copy(
                                selectedPaths = emptySet(),
                                viewingFile = if (closeViewer) null else state.viewingFile,
                            )
                        }
                        showFeedback(label)
                        refreshAll()
                    }
                    .onFailure { err ->
                        appLogger.logError(AppLogCategory.FILES, "Root delete failed", err)
                        showFeedback(err.message ?: "Could not delete items as root")
                    }
                return@launch
            }

            if (safItems.isNotEmpty() && localItems.isEmpty()) {
                safUsb.deleteItems(safItems)
                    .onSuccess { deleted ->
                        appLogger.log(AppLogCategory.FILES, "Deleted $deleted item(s) permanently (usb-saf)")
                        _uiState.update { state ->
                            val closeViewer = state.viewingFile?.path in items.map { it.path }
                            state.copy(
                                selectedPaths = emptySet(),
                                viewingFile = if (closeViewer) null else state.viewingFile,
                            )
                        }
                        showFeedback("Deleted $deleted item(s) from USB drive")
                        refreshAll()
                    }
                    .onFailure { err ->
                        appLogger.logError(AppLogCategory.FILES, "Delete USB items failed", err)
                        showFeedback(err.message ?: "Could not delete USB items")
                    }
                return@launch
            }

            if (!useRecycleBin) {
                repository.deleteFilesPermanently(localItems.map { it.file })
                    .onSuccess { deleted ->
                        val safDeleted = if (safItems.isNotEmpty()) {
                            safUsb.deleteItems(safItems).getOrDefault(0)
                        } else {
                            0
                        }
                        val totalDeleted = deleted + safDeleted
                        if (totalDeleted > 0) {
                            val label = if (totalDeleted == 1 && items.size == 1) {
                                "Deleted \"${items.first().name}\" permanently"
                            } else {
                                "Deleted $totalDeleted item(s) permanently"
                            }
                            appLogger.log(AppLogCategory.FILES, "Deleted $totalDeleted item(s) permanently (local)")
                            _uiState.update { state ->
                                val closeViewer = state.viewingFile?.path in items.map { it.path }
                                state.copy(
                                    selectedPaths = emptySet(),
                                    viewingFile = if (closeViewer) null else state.viewingFile,
                                )
                            }
                            showFeedback(label)
                            refreshAll()
                        }
                    }
                    .onFailure { err ->
                        appLogger.logError(AppLogCategory.FILES, "Permanent delete failed", err)
                        showFeedback(err.message ?: "Could not delete items")
                    }
                return@launch
            }

            repository.moveToTrash(localItems.map { it.file })
                .onSuccess { entries ->
                    if (safItems.isNotEmpty()) {
                        safUsb.deleteItems(safItems)
                    }
                    if (entries.isNotEmpty()) {
                        val label = if (entries.size == 1) {
                            "Moved \"${entries.first().displayName}\" to Recycle Bin"
                        } else {
                            "Moved ${entries.size} items to Recycle Bin"
                        }
                        appLogger.log(AppLogCategory.FILES, "Moved ${entries.size} item(s) to Recycle Bin")
                        _uiState.update { state ->
                            val closeViewer = state.viewingFile?.path in items.map { it.path }
                            state.copy(
                                selectedPaths = emptySet(),
                                viewingFile = if (closeViewer) null else state.viewingFile,
                            )
                        }
                        showFeedback(label, UndoAction.RestoreFromTrash(entries))
                        refreshAll()
                    }
                }
                .onFailure { err ->
                    appLogger.logError(AppLogCategory.FILES, "Move to Recycle Bin failed", err)
                    showFeedback(err.message ?: "Could not delete items")
                }
        }
    }

    fun performUndo(action: UndoAction) {
        when (action) {
            is UndoAction.RestoreFromTrash -> {
                restoreTrashEntriesInternal(action.entries)
            }
            is UndoAction.ReverseMove -> {
                if (transferJob?.isActive == true) {
                    showFeedback("Another operation is already in progress")
                    return
                }
                val appContext = getApplication<Application>()
                transferJob = viewModelScope.launch {
                    val grouped = LinkedHashMap<File, MutableList<File>>()
                    for ((oldAbs, newAbs) in action.movedAbsolutePairs) {
                        val currentFile = File(newAbs)
                        val origParent = File(oldAbs).parentFile ?: continue
                        if (currentFile.exists() && origParent.exists()) {
                            grouped.getOrPut(origParent) { mutableListOf() }.add(currentFile)
                        }
                    }
                    val reversedPairs = mutableListOf<Pair<String, String>>()
                    var totalSkipped = 0
                    var totalReplaced = 0
                    var wasCancelled = false
                    var lastError: Throwable? = null

                    for ((origParent, files) in grouped) {
                        val res = repository.transferFiles(
                            files = files,
                            targetDir = origParent,
                            isMove = true,
                            operationLabel = "Undoing move",
                            destinationName = origParent.name,
                            onProgress = { progress ->
                                _uiState.update { it.copy(transferProgress = progress) }
                                if (_uiState.value.backgroundFileOpsEnabled || _uiState.value.isTransferBackgrounded) {
                                    FolioTransferService.startOrUpdate(appContext, progress, ::cancelTransfer)
                                }
                            },
                            onConflict = ::awaitConflict,
                        )
                        res.onSuccess { summary ->
                            reversedPairs.addAll(summary.movedAbsolutePairs)
                            totalSkipped += summary.skippedCount
                            totalReplaced += summary.replacedCount
                            if (summary.cancelled) wasCancelled = true
                        }.onFailure { err ->
                            lastError = err
                        }
                        if (wasCancelled) break
                    }

                    FolioTransferService.stop(appContext)
                    _uiState.update { it.copy(transferProgress = null, isTransferBackgrounded = false, activeConflict = null) }
                    conflictDeferred = null

                    if (reversedPairs.isNotEmpty()) {
                        preferences.remapPaths(reversedPairs)
                    }
                    when {
                        wasCancelled -> showFeedback("Undo cancelled")
                        reversedPairs.isNotEmpty() -> {
                            val msg = buildString {
                                append("Move undone")
                                if (totalReplaced > 0) append(" ($totalReplaced replaced)")
                                if (totalSkipped > 0) append(", $totalSkipped skipped")
                            }
                            showFeedback(msg)
                        }
                        totalSkipped > 0 -> showFeedback("Skipped $totalSkipped conflicting item(s)")
                        lastError != null -> showFeedback(lastError?.message ?: "Could not undo move")
                    }
                    refreshAll()
                }
            }
        }
    }

    fun restoreTrashEntry(entry: TrashEntry) {
        restoreTrashEntriesInternal(listOf(entry))
    }

    fun restoreTrashEntries(entries: List<TrashEntry>) {
        restoreTrashEntriesInternal(entries)
    }

    private fun restoreTrashEntriesInternal(entries: List<TrashEntry>) {
        if (entries.isEmpty()) return
        if (transferJob?.isActive == true) {
            showFeedback("Another operation is already in progress")
            return
        }
        transferJob = viewModelScope.launch {
            val result = repository.restoreFromTrashEntries(
                entries = entries,
                onConflict = ::awaitConflict,
            )
            _uiState.update { it.copy(activeConflict = null) }
            conflictDeferred = null

            result.onSuccess { summary ->
                val message = when {
                    summary.cancelled -> "Restore cancelled"
                    summary.completedCount > 0 && entries.size == 1 && summary.skippedCount == 0 -> {
                        val suffix = if (summary.replacedCount > 0) " (replaced existing)" else ""
                        "Restored \"${entries.first().displayName}\"$suffix"
                    }
                    summary.completedCount > 0 -> buildString {
                        append("Restored ${summary.completedCount} item(s)")
                        if (summary.replacedCount > 0) append(" (${summary.replacedCount} replaced)")
                        if (summary.skippedCount > 0) append(", ${summary.skippedCount} skipped")
                    }
                    summary.skippedCount > 0 -> "Skipped ${summary.skippedCount} conflicting item(s)"
                    else -> "Nothing to restore"
                }
                showFeedback(message)
                refreshAll()
            }.onFailure { err ->
                showFeedback(err.message ?: "Restore failed")
                refreshAll()
            }
        }
    }

    fun deleteTrashEntryPermanently(entry: TrashEntry) {
        deleteTrashEntriesPermanently(listOf(entry))
    }

    fun deleteTrashEntriesPermanently(entries: List<TrashEntry>) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            var deleted = 0
            entries.forEach { entry ->
                repository.deletePermanently(entry).onSuccess { deleted++ }
            }
            if (deleted > 0) {
                val msg = if (deleted == 1 && entries.size == 1) {
                    "Deleted \"${entries.first().displayName}\" permanently"
                } else {
                    "Deleted $deleted item(s) permanently"
                }
                showFeedback(msg)
            }
            refreshAll()
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            repository.emptyTrash()
                .onSuccess {
                    showFeedback("Trash emptied")
                    refreshAll()
                }
        }
    }

    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (transferJob?.isActive == true) {
            showFeedback("Another operation is already in progress")
            return
        }
        val currentPath = _uiState.value.currentDirPath
        val destName = _uiState.value.breadcrumbs.lastOrNull()?.name ?: _uiState.value.activeRootLabel
        val safTree = _uiState.value.activeDrive?.safTreeUri
        val appContext = getApplication<Application>()
        _uiState.update { it.copy(isTransferBackgrounded = false) }

        transferJob = viewModelScope.launch {
            val reportProgress: (TransferProgressState) -> Unit = { progress ->
                _uiState.update { it.copy(transferProgress = progress) }
                if (_uiState.value.backgroundFileOpsEnabled || _uiState.value.isTransferBackgrounded) {
                    FolioTransferService.startOrUpdate(
                        context = appContext,
                        progress = progress,
                        onCancelRequested = ::cancelTransfer,
                    )
                }
            }

            val isSafDest = currentPath.startsWith("content://") && !safTree.isNullOrBlank()
            val result = if (isSafDest) {
                safUsb.importFromUris(
                    treeUri = Uri.parse(safTree!!),
                    parentDocUriString = currentPath,
                    uris = uris,
                    destinationName = destName,
                    onProgress = reportProgress,
                    onConflict = ::awaitConflict,
                )
            } else {
                repository.importFromUris(
                    uris = uris,
                    targetDir = File(currentPath),
                    destinationName = destName,
                    onProgress = reportProgress,
                    onConflict = ::awaitConflict,
                )
            }

            FolioTransferService.stop(appContext)
            _uiState.update { it.copy(transferProgress = null, isTransferBackgrounded = false, activeConflict = null) }
            conflictDeferred = null

            result.onSuccess { summary ->
                if (summary.cancelled) {
                    showFeedback("Import cancelled")
                    refreshAll()
                    return@onSuccess
                }
                val suffixDest = if (isSafDest) " to USB drive" else ""
                val message = buildString {
                    if (summary.completedCount > 0) {
                        append("Imported ${summary.completedCount} file(s)$suffixDest")
                        if (summary.replacedCount > 0) append(" (${summary.replacedCount} replaced)")
                        if (summary.skippedCount > 0) append(", ${summary.skippedCount} skipped")
                    } else if (summary.skippedCount > 0) {
                        append("Skipped ${summary.skippedCount} conflicting file(s)")
                    } else {
                        append("No files imported")
                    }
                }
                appLogger.log(AppLogCategory.FILES, message)
                showFeedback(message)
                refreshAll()
            }.onFailure { err ->
                appLogger.logError(AppLogCategory.FILES, "Import failed", err)
                showFeedback(err.message ?: "Import failed")
                refreshAll()
            }
        }
    }

    fun exportFile(item: FileItem, destinationUri: Uri) {
        viewModelScope.launch {
            if (item.isSafUri) {
                val app = getApplication<Application>()
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val resolver = app.contentResolver
                        resolver.openInputStream(Uri.parse(item.path))?.use { input ->
                            resolver.openOutputStream(destinationUri, "w")?.use { output ->
                                input.copyTo(output, bufferSize = 64 * 1024)
                            } ?: error("Cannot open export destination")
                        } ?: error("Cannot read source USB file")
                    }
                }
                res.onSuccess { showFeedback("Exported \"${item.name}\"") }
                    .onFailure { err -> showFeedback(err.message ?: "Export failed") }
                return@launch
            }
            repository.exportToUri(item.file, destinationUri)
                .onSuccess { showFeedback("Exported \"${item.name}\"") }
                .onFailure { err -> showFeedback(err.message ?: "Export failed") }
        }
    }

    fun clearFeedback() {
        notificationAutoDismissJob?.cancel()
        _uiState.update { it.copy(feedback = null, activeNotification = null) }
    }

    fun dismissActiveNotification() {
        notificationAutoDismissJob?.cancel()
        _uiState.update { it.copy(activeNotification = null, feedback = null) }
    }

    fun markAllNotificationsRead() {
        _uiState.update { state ->
            state.copy(notifications = state.notifications.map { it.copy(isRead = true) })
        }
    }

    fun dismissNotification(id: Long) {
        notificationUndoActions.remove(id)
        if (_uiState.value.activeNotification?.id == id) {
            notificationAutoDismissJob?.cancel()
        }
        _uiState.update { state ->
            state.copy(
                activeNotification = if (state.activeNotification?.id == id) null else state.activeNotification,
                notifications = state.notifications.filterNot { it.id == id },
            )
        }
    }

    fun clearAllNotifications() {
        notificationAutoDismissJob?.cancel()
        notificationUndoActions.clear()
        _uiState.update { it.copy(activeNotification = null, notifications = emptyList(), feedback = null) }
    }

    fun performNotificationUndo(id: Long) {
        val action = notificationUndoActions.remove(id) ?: return
        _uiState.update { state ->
            state.copy(
                activeNotification = if (state.activeNotification?.id == id) null else state.activeNotification,
                notifications = state.notifications.map { item ->
                    if (item.id == id) item.copy(isUndoable = false, actionLabel = null, isRead = true) else item
                },
            )
        }
        performUndo(action)
    }

    fun refreshAll(forceMetadata: Boolean = false) {
        refreshJob?.cancel()
        folderSizeJob?.cancel()
        refreshJob = viewModelScope.launch {
            val snapshot = _uiState.value
            val sort = latestPrefs.sortOption
            val showHidden = latestPrefs.showHiddenFiles
            val showFolderSizes = latestPrefs.showFolderSizes
            val pinnedPaths = latestPrefs.pinnedFolderPaths
            val allFilesGranted = repository.hasAllFilesAccess()
            val drives = listAllDrives(snapshot.rootModeEnabled, snapshot.rootStatus)

            val activeDrive = drives.firstOrNull { it.id == snapshot.activeDriveId && it.isMounted && it.isDirectlyAccessible }
                ?: drives.firstOrNull()
            val rootLabel = activeDrive?.label ?: "Internal Storage"

            val resolvedCurrentPath: String
            val resolvedCanNavigateUp: Boolean
            val resolvedBreadcrumbs: List<BreadcrumbSegment>
            val dirItems: List<FileItem>
            val topFolders: List<FileItem>
            val activeRootForPins: File
            var resolvedMountInfo: RootMountInfo? = null

            if (activeDrive?.isRoot == true) {
                activeRootForPins = repository.internalStorageRoot
                val currentRootPath = if (snapshot.currentDirPath.startsWith("/") && !snapshot.currentDirPath.startsWith("content://")) {
                    rootShell.normalizePath(snapshot.currentDirPath)
                } else {
                    lastDirByDrive[ROOT_DRIVE_ID]?.takeIf { it.startsWith("/") } ?: "/"
                }
                resolvedCurrentPath = currentRootPath
                resolvedCanNavigateUp = currentRootPath != "/"
                resolvedBreadcrumbs = rootShell.buildBreadcrumbs(currentRootPath)
                resolvedMountInfo = rootShell.getMountInfo(currentRootPath)
                dirItems = if (snapshot.isSearchActive && snapshot.searchQuery.isNotBlank()) {
                    rootShell.searchDirectory(currentRootPath, snapshot.searchQuery, sort, showHiddenFiles = true)
                } else {
                    rootShell.listDirectory(currentRootPath, sort, showHiddenFiles = showHidden || currentRootPath == "/")
                }
                topFolders = listOf(
                    "/data",
                    "/system",
                    "/vendor",
                    "/etc",
                    "/sdcard",
                    "/mnt",
                ).map { quickPath ->
                    FileItem(
                        path = quickPath,
                        relativePath = quickPath.trimStart('/'),
                        name = quickPath.substringAfterLast('/'),
                        isDirectory = true,
                        sizeBytes = 0L,
                        lastModified = 0L,
                        type = FileType.FOLDER,
                        isRootItem = true,
                    )
                }
            } else if (activeDrive?.isSafDrive == true && !activeDrive.safTreeUri.isNullOrBlank()) {
                activeRootForPins = repository.internalStorageRoot
                val treeUri = Uri.parse(activeDrive.safTreeUri)
                val rootUriStr = safUsb.rootDocUriString(treeUri)
                val currentUriStr = if (snapshot.currentDirPath.startsWith("content://")) {
                    snapshot.currentDirPath
                } else {
                    lastDirByDrive[activeDrive.id]?.takeIf { it.startsWith("content://") } ?: rootUriStr
                }
                resolvedCurrentPath = currentUriStr
                resolvedCanNavigateUp = currentUriStr != rootUriStr
                resolvedBreadcrumbs = safUsb.buildBreadcrumbs(treeUri, currentUriStr, rootLabel)
                dirItems = if (snapshot.isSearchActive && snapshot.searchQuery.isNotBlank()) {
                    safUsb.searchDirectory(treeUri, snapshot.searchQuery, sort, showHiddenFiles = showHidden)
                } else {
                    safUsb.listDirectory(treeUri, currentUriStr, sort, showHiddenFiles = showHidden)
                }
                topFolders = safUsb.listTopFolders(treeUri, showHiddenFiles = showHidden)
            } else {
                val root = File(activeDrive?.rootPath ?: repository.internalStorageRoot.absolutePath)
                activeRootForPins = root
                val rootCanonical = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
                val currentDir = if (allFilesGranted) {
                    resolveLocalDirectoryOrNearestAncestor(snapshot.currentDirPath, root)
                } else {
                    root
                }
                val currentCanonical = runCatching { currentDir.canonicalPath }.getOrDefault(currentDir.absolutePath)

                resolvedCurrentPath = currentCanonical
                resolvedCanNavigateUp = allFilesGranted && currentCanonical != rootCanonical
                resolvedBreadcrumbs = repository.buildBreadcrumbs(currentDir, root, rootLabel)
                dirItems = if (!allFilesGranted) {
                    emptyList()
                } else if (snapshot.isSearchActive && snapshot.searchQuery.isNotBlank()) {
                    repository.searchDirectory(root, snapshot.searchQuery, sort, showHiddenFiles = showHidden)
                } else {
                    repository.listDirectory(currentDir, root, sort, showHiddenFiles = showHidden)
                }
                topFolders = if (allFilesGranted) {
                    repository.listTopFolders(root, showHiddenFiles = showHidden)
                } else {
                    emptyList()
                }
            }

            val resolvedDriveId = activeDrive?.id ?: snapshot.activeDriveId
            if (resolvedDriveId.isNotBlank() && resolvedCurrentPath.isNotBlank()) {
                lastDirByDrive[resolvedDriveId] = resolvedCurrentPath
            }

            // Stage 1: Publish directory listing immediately so navigation (especially in Root Explorer) is instant
            _uiState.update { current ->
                val updatedViewing = current.viewingFile?.let { viewing ->
                    if (viewing.isRootItem || viewing.file.exists()) {
                        dirItems.firstOrNull { it.path == viewing.path } ?: viewing
                    } else {
                        null
                    }
                }
                val updatedCleanerReport = current.cleanerReport?.let { rep ->
                    rep.copy(
                        duplicateGroups = rep.duplicateGroups.mapNotNull { grp ->
                            val existing = grp.files.filter { it.file.exists() }
                            if (existing.size >= 2) grp.copy(files = existing) else null
                        },
                        largeFiles = rep.largeFiles.filter { it.file.exists() },
                        emptyFolders = rep.emptyFolders.filter { it.file.exists() },
                    )
                }
                val foldersFirst = latestPrefs.filesTabConfig.foldersFirst
                val orderedDirItems = applySortOrder(dirItems, sort, foldersFirst)
                current.copy(
                    hasAllFilesAccess = allFilesGranted,
                    drives = drives,
                    activeDriveId = resolvedDriveId,
                    currentDirPath = resolvedCurrentPath,
                    canNavigateUp = resolvedCanNavigateUp,
                    breadcrumbs = resolvedBreadcrumbs,
                    currentRootMountInfo = resolvedMountInfo,
                    items = orderedDirItems,
                    allFolders = topFolders,
                    viewingFile = updatedViewing,
                    cleanerReport = updatedCleanerReport,
                    isLoading = false,
                )
            }

            // Stage 2: Refresh secondary metadata (pinned folders, recent files, trash, storage breakdown)
            // asynchronously without blocking directory navigation.
            val nowMs = System.currentTimeMillis()
            val needsSecondary = forceMetadata ||
                lastSecondaryRefreshMs == 0L ||
                snapshot.currentTab == AppTab.STORAGE ||
                snapshot.currentTab == AppTab.RECYCLE_BIN ||
                (nowMs - lastSecondaryRefreshMs) > 12_000L
            if (needsSecondary) {
                lastSecondaryRefreshMs = nowMs
                secondaryRefreshJob?.cancel()
                secondaryRefreshJob = viewModelScope.launch {
                    val resolvedPinnedFolders = if (allFilesGranted && pinnedPaths.isNotEmpty()) {
                        repository.resolvePinnedFolders(pinnedPaths, activeRootForPins, showHiddenFiles = showHidden)
                    } else {
                        emptyList()
                    }
                    val recentSourceFiles = if (allFilesGranted) {
                        repository.listRecentFiles()
                    } else {
                        emptyList()
                    }
                    val recentRank = latestPrefs.recentPaths.withIndex().associate { it.value to it.index }
                    val recentOrdered = recentSourceFiles.sortedWith(
                        compareBy<FileItem> { recentRank[it.path] ?: Int.MAX_VALUE }
                            .thenByDescending { it.lastModified }
                    )
                    val autoPurged = repository.purgeExpiredTrash()
                    if (autoPurged > 0) {
                        appLogger.log(
                            AppLogCategory.FILES,
                            "Auto-deleted $autoPurged expired item(s) older than ${FileRepository.TRASH_RETENTION_DAYS} days from Recycle Bin",
                        )
                    }
                    val trash = repository.listTrash()
                    val (totalBytes, breakdown) = if (allFilesGranted) {
                        repository.computeStorageBreakdown(repository.internalStorageRoot)
                    } else {
                        0L to emptyList()
                    }
                    _uiState.update { current ->
                        current.copy(
                            pinnedFolders = resolvedPinnedFolders,
                            recentFiles = recentOrdered,
                            trashEntries = trash,
                            storageTotalBytes = totalBytes,
                            storageBreakdown = breakdown,
                        )
                    }
                }
            }

            // Asynchronously populate inline recursive folder sizes when enabled
            if (showFolderSizes && allFilesGranted && activeDrive?.isRoot != true) {
                val localFolders = dirItems.filter { it.isDirectory && !it.isSafUri && !it.isRootItem }
                if (localFolders.isNotEmpty()) {
                    folderSizeJob = viewModelScope.launch {
                        val sizes = repository.computeFolderSizes(localFolders, showHiddenFiles = showHidden)
                        if (sizes.isNotEmpty()) {
                            _uiState.update { current ->
                                if (current.currentDirPath != resolvedCurrentPath || !current.showFolderSizes) {
                                    current
                                } else {
                                    val updatedItems = current.items.map { item ->
                                        val computed = sizes[item.path]
                                        if (computed != null) item.copy(sizeBytes = computed) else item
                                    }
                                    val reordered = if (current.sortOption == SortOption.SIZE_DESC) {
                                        applySortOrder(updatedItems, current.sortOption, current.filesTabConfig.foldersFirst)
                                    } else {
                                        updatedItems
                                    }
                                    current.copy(items = reordered)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun applySortOrder(
        items: List<FileItem>,
        sortOption: SortOption,
        foldersFirst: Boolean,
    ): List<FileItem> {
        val base: Comparator<FileItem> = when (sortOption) {
            SortOption.NAME_ASC -> compareBy { it.name.lowercase(Locale.ROOT) }
            SortOption.DATE_DESC -> compareByDescending<FileItem> { it.lastModified }
                .thenBy { it.name.lowercase(Locale.ROOT) }
            SortOption.SIZE_DESC -> compareByDescending<FileItem> { it.sizeBytes }
                .thenBy { it.name.lowercase(Locale.ROOT) }
            SortOption.TYPE -> compareBy<FileItem> { it.type.label }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        }
        val finalComparator = if (foldersFirst) {
            compareByDescending<FileItem> { it.isDirectory }.then(base)
        } else {
            base
        }
        return items.sortedWith(finalComparator)
    }

    private fun showFeedback(message: String, undoAction: UndoAction? = null) {
        val id = notificationIdSeq.getAndIncrement()
        val item = FolioNotificationClassifier.create(
            id = id,
            rawMessage = message,
            hasUndo = undoAction != null,
        )
        if (undoAction != null) {
            notificationUndoActions[id] = undoAction
            if (notificationUndoActions.size > 15) {
                val oldestKey = notificationUndoActions.keys.firstOrNull()
                if (oldestKey != null) notificationUndoActions.remove(oldestKey)
            }
        }
        _uiState.update { current ->
            current.copy(
                feedback = SnackFeedback(id = id, message = message, undoAction = undoAction),
                activeNotification = item,
                notifications = (listOf(item) + current.notifications).take(40),
            )
        }
        notificationAutoDismissJob?.cancel()
        val autoDismissMs = when {
            item.isUndoable -> 5800L
            item.severity == com.example.model.FolioNotificationSeverity.ERROR -> 5400L
            else -> 3800L
        }
        notificationAutoDismissJob = viewModelScope.launch {
            delay(autoDismissMs)
            _uiState.update { current ->
                if (current.activeNotification?.id == id) {
                    current.copy(activeNotification = null, feedback = null)
                } else {
                    current
                }
            }
        }
    }
}
