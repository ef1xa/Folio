package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ArchiveManager
import com.example.data.FileRepository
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
import com.example.model.SortOption
import com.example.model.StorageCategoryStats
import com.example.model.StorageDrive
import com.example.model.TransferConflict
import com.example.model.TransferProgressState
import com.example.model.TrashEntry
import com.example.model.ViewMode
import com.example.model.formatFileSize
import com.example.print.FilePrintService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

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
    val starredItems: List<FileItem> = emptyList(),
    val trashEntries: List<TrashEntry> = emptyList(),
    val storageTotalBytes: Long = 0L,
    val storageBreakdown: List<StorageCategoryStats> = emptyList(),
    val viewMode: ViewMode = ViewMode.LIST,
    val sortOption: SortOption = SortOption.NAME_ASC,
    val showDragTip: Boolean = true,
    val showQuickShelf: Boolean = true,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val recentFilter: FileType? = null,
    val selectedPaths: Set<String> = emptySet(),
    val clipboard: FileClipboard? = null,
    val transferProgress: TransferProgressState? = null,
    val activeConflict: TransferConflict? = null,
    val viewingFile: FileItem? = null,
    val viewerSiblingImages: List<FileItem> = emptyList(),
    val isLoading: Boolean = true,
    val feedback: SnackFeedback? = null,
) {
    val isMultiSelectMode: Boolean get() = selectedPaths.isNotEmpty()
    val activeDrive: StorageDrive?
        get() = drives.firstOrNull { it.id == activeDriveId } ?: drives.firstOrNull()
    val activeRootLabel: String
        get() = activeDrive?.label ?: "Internal Storage"
}

class FileManagerViewModel(application: Application) : AndroidViewModel(application) {

    val repository = FileRepository(application)
    private val preferences = WorkspacePreferences(application)

    private var latestPrefs = UserPrefsState()
    private var hadAllFilesAccessBefore: Boolean = repository.hasAllFilesAccess()
    private var refreshJob: Job? = null
    private var usbPollJob: Job? = null
    private var transferJob: Job? = null
    private var conflictDeferred: CompletableDeferred<ConflictResolution>? = null
    private var hasInitializedOnce = false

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
            )
        }
    )
    val uiState: StateFlow<FileManagerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            preferences.prefsFlow.collectLatest { prefs ->
                val prev = latestPrefs
                latestPrefs = prefs
                _uiState.update {
                    it.copy(
                        viewMode = prefs.viewMode,
                        sortOption = prefs.sortOption,
                        showDragTip = prefs.showDragTip,
                        showQuickShelf = prefs.showQuickShelf,
                    )
                }
                val needsFullReload = !hasInitializedOnce ||
                    prev.sortOption != prefs.sortOption ||
                    prev.starredPaths != prefs.starredPaths
                hasInitializedOnce = true
                if (needsFullReload) {
                    refreshAll()
                }
            }
        }
    }

    fun activeRootPath(): String {
        val driveRoot = _uiState.value.activeDrive?.rootPath
        if (!driveRoot.isNullOrBlank()) return driveRoot
        return runCatching { repository.internalStorageRoot.canonicalPath }
            .getOrDefault(repository.internalStorageRoot.absolutePath)
    }

    private fun activeRootFile(): File = File(activeRootPath())

    fun onCheckAllFilesPermission() {
        val granted = repository.hasAllFilesAccess()
        val newlyGranted = granted && !hadAllFilesAccessBefore
        hadAllFilesAccessBefore = granted

        if (newlyGranted) {
            val drives = repository.listStorageDrives()
            val root = repository.internalStorageRoot
            val rootPath = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
            _uiState.update {
                it.copy(
                    hasAllFilesAccess = true,
                    drives = drives,
                    activeDriveId = drives.firstOrNull()?.id ?: "internal_primary",
                    currentDirPath = rootPath,
                    canNavigateUp = false,
                    breadcrumbs = repository.buildBreadcrumbs(root, root, "Internal Storage"),
                    isLoading = true,
                )
            }
            showFeedback("Internal Storage access enabled")
        } else {
            _uiState.update { it.copy(hasAllFilesAccess = granted) }
        }
        refreshAll()
    }

    fun refreshDrives(notify: Boolean = false) {
        val drives = repository.listStorageDrives()
        val currentActiveId = _uiState.value.activeDriveId
        val activeStillMounted = drives.any { it.id == currentActiveId && it.isMounted && !it.rootPath.isNullOrBlank() }

        if (!activeStillMounted) {
            val fallback = drives.firstOrNull()
            val root = File(fallback?.rootPath ?: repository.internalStorageRoot.absolutePath)
            val label = fallback?.label ?: "Internal Storage"
            _uiState.update {
                it.copy(
                    drives = drives,
                    activeDriveId = fallback?.id ?: "internal_primary",
                    currentDirPath = root.absolutePath,
                    canNavigateUp = false,
                    breadcrumbs = repository.buildBreadcrumbs(root, root, label),
                    selectedPaths = emptySet(),
                )
            }
        } else {
            _uiState.update { it.copy(drives = drives) }
        }
        if (notify) {
            val usbCount = drives.count { it.isRemovable }
            showFeedback(if (usbCount > 0) "Detected $usbCount USB drive(s)" else "No USB drives detected")
        }
        refreshAll()
    }

    fun getUsbDiagnosticLog(): String = repository.usbStorageManager.buildDiagnosticReport()

    fun onUsbEventReceived(action: String? = null, dataPath: String? = null) {
        repository.usbStorageManager.logEvent("Broadcast action=$action path=$dataPath")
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
                    repository.usbStorageManager.logEvent("Auto-opened mounted USB: ${matched.label} (${matched.rootPath})")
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
        repository.usbStorageManager.logEvent("Intent: USB_DEVICE_ATTACHED")
        val drives = repository.listStorageDrives()
        val mountedUsb = drives.firstOrNull { it.isRemovable && it.isMounted && !it.rootPath.isNullOrBlank() }
        if (mountedUsb != null) {
            openMountedDrive(mountedUsb, drives)
            showFeedback("Opened ${mountedUsb.label}")
            return
        }
        _uiState.update { it.copy(currentTab = AppTab.FILES, drives = drives) }
        showFeedback("USB drive connected — mounting inside Folio…")
        usbPollJob?.cancel()
        usbPollJob = viewModelScope.launch {
            repeat(6) {
                delay(750L)
                val latest = repository.listStorageDrives()
                val ready = latest.firstOrNull { it.isRemovable && it.isMounted && !it.rootPath.isNullOrBlank() }
                if (ready != null) {
                    openMountedDrive(ready, latest)
                    showFeedback("Opened ${ready.label}")
                    return@launch
                }
                _uiState.update { it.copy(drives = latest) }
            }
        }
    }

    fun onExternalFolderOpenIntent(hintPathOrUuid: String?) {
        repository.usbStorageManager.logEvent("Intent: ACTION_VIEW hint=$hintPathOrUuid")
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
            drive.isMounted && !drive.rootPath.isNullOrBlank() && (
                drive.id.equals(hintPathOrUuid, ignoreCase = true) ||
                    File(drive.rootPath).name.equals(hintPathOrUuid, ignoreCase = true) ||
                    drive.rootPath.equals(hintPathOrUuid, ignoreCase = true)
                )
        } ?: latestDrives.firstOrNull { it.isRemovable && it.isMounted && !it.rootPath.isNullOrBlank() }

        if (matched != null) {
            openMountedDrive(matched, latestDrives)
            showFeedback("Opened ${matched.label}")
        } else {
            onExternalUsbAttachIntent()
        }
    }

    fun selectDrive(drive: StorageDrive) {
        repository.usbStorageManager.logEvent("selectDrive: id=${drive.id} label=${drive.label} mounted=${drive.isMounted} path=${drive.rootPath}")
        val latestDrives = repository.listStorageDrives()
        val resolved = latestDrives.firstOrNull { it.id == drive.id && it.isMounted && !it.rootPath.isNullOrBlank() }
            ?: latestDrives.firstOrNull { !drive.rootPath.isNullOrBlank() && it.rootPath == drive.rootPath && it.isMounted }
            ?: if (drive.isRemovable) {
                latestDrives.firstOrNull { it.isRemovable && it.isMounted && !it.rootPath.isNullOrBlank() }
            } else {
                latestDrives.firstOrNull { it.isInternal }
            }
            ?: latestDrives.firstOrNull { it.id == drive.id }
            ?: drive

        val path = resolved.rootPath
        if (!resolved.isMounted || path.isNullOrBlank()) {
            _uiState.update { it.copy(drives = latestDrives) }
            showFeedback("Mounting ${resolved.label}…")
            usbPollJob?.cancel()
            usbPollJob = viewModelScope.launch {
                repeat(4) {
                    delay(800L)
                    val refreshed = repository.listStorageDrives()
                    val ready = refreshed.firstOrNull { it.id == resolved.id && it.isMounted && !it.rootPath.isNullOrBlank() }
                        ?: refreshed.firstOrNull { it.isRemovable && it.isMounted && !it.rootPath.isNullOrBlank() }
                    if (ready != null && !ready.rootPath.isNullOrBlank()) {
                        openMountedDrive(ready, refreshed)
                        return@launch
                    }
                    _uiState.update { it.copy(drives = refreshed) }
                }
                showFeedback("${resolved.label} is not mounted yet — check the USB connection or tap Refresh")
            }
            return
        }
        openMountedDrive(resolved, latestDrives)
    }

    private fun openMountedDrive(drive: StorageDrive, latestDrives: List<StorageDrive>) {
        val path = drive.rootPath ?: return
        val root = File(path)
        _uiState.update {
            it.copy(
                currentTab = AppTab.FILES,
                drives = latestDrives,
                activeDriveId = drive.id,
                currentDirPath = root.absolutePath,
                canNavigateUp = false,
                breadcrumbs = repository.buildBreadcrumbs(root, root, drive.label),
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
            repository.quickFormatUsbDrive(drive)
                .onSuccess { deletedCount ->
                    val drives = repository.listStorageDrives()
                    val refreshedDrive = drives.firstOrNull { it.id == drive.id }
                    if (_uiState.value.activeDriveId == drive.id && refreshedDrive?.rootPath != null) {
                        val root = File(refreshedDrive.rootPath)
                        _uiState.update {
                            it.copy(
                                drives = drives,
                                currentDirPath = root.absolutePath,
                                canNavigateUp = false,
                                breadcrumbs = repository.buildBreadcrumbs(root, root, refreshedDrive.label),
                                selectedPaths = emptySet(),
                            )
                        }
                    } else {
                        _uiState.update { it.copy(drives = drives) }
                    }
                    showFeedback("Formatted \"${drive.label}\" ($deletedCount item(s) erased)")
                    refreshAll()
                }
                .onFailure { err ->
                    showFeedback(err.message ?: "Could not format ${drive.label}")
                }
        }
    }

    fun selectTab(tab: AppTab) {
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
        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory || !repository.isInsideAllowedStorage(dir)) return
        val canonicalDir = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)

        // Match which drive contains this directory
        val drives = _uiState.value.drives.ifEmpty { repository.listStorageDrives() }
        val matchingDrive = drives.firstOrNull { drive ->
            val rp = drive.rootPath ?: return@firstOrNull false
            repository.isInsideRoot(dir, File(rp))
        }
        val rootDir = File(matchingDrive?.rootPath ?: activeRootPath())
        val rootPath = runCatching { rootDir.canonicalPath }.getOrDefault(rootDir.absolutePath)
        val rootLabel = matchingDrive?.label ?: _uiState.value.activeRootLabel

        _uiState.update {
            it.copy(
                currentTab = AppTab.FILES,
                activeDriveId = matchingDrive?.id ?: it.activeDriveId,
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
        val rootPath = activeRootPath()
        val current = File(_uiState.value.currentDirPath)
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

        // Open viewer IMMEDIATELY on single tap — no async delay, cannot be clobbered by DataStore refresh!
        val immediateSiblings = if (item.type == FileType.IMAGE) {
            val fromCurrentList = _uiState.value.items.filter { it.type == FileType.IMAGE }
            if (fromCurrentList.any { it.path == item.path }) fromCurrentList else listOf(item)
        } else {
            emptyList()
        }

        _uiState.update {
            it.copy(
                viewingFile = item,
                viewerSiblingImages = immediateSiblings,
            )
        }

        viewModelScope.launch {
            preferences.recordRecentOpen(item.path)
            if (item.type == FileType.IMAGE) {
                val parent = item.file.parentFile ?: activeRootFile()
                val matchingRoot = repository.allowedDriveRoots()
                    .firstOrNull { repository.isInsideRoot(parent, it) }
                    ?: activeRootFile()
                val siblings = repository.listDirectory(
                    directory = parent,
                    rootDir = matchingRoot,
                    starredPaths = latestPrefs.starredPaths,
                    sortOption = SortOption.NAME_ASC,
                ).filter { it.type == FileType.IMAGE }

                if (siblings.isNotEmpty()) {
                    _uiState.update { state ->
                        if (state.viewingFile?.path == item.path) {
                            state.copy(viewerSiblingImages = siblings)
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
        _uiState.update { it.copy(viewingFile = null, viewerSiblingImages = emptyList()) }
        refreshAll()
    }

    fun printFile(context: Context, item: FileItem) {
        viewModelScope.launch {
            FilePrintService.printFile(context, item)
                .onFailure { err ->
                    showFeedback(err.message ?: "Unable to print \"${item.name}\"")
                }
        }
    }

    fun stageClipboard(items: List<FileItem>, mode: ClipboardMode) {
        if (items.isEmpty()) return
        val label = if (items.size == 1) "\"${items.first().name}\"" else "${items.size} items"
        val verb = if (mode == ClipboardMode.CUT) "Cut" else "Copied"
        _uiState.update {
            it.copy(
                currentTab = AppTab.FILES,
                clipboard = FileClipboard(items = items, mode = mode),
                selectedPaths = emptySet(),
            )
        }
        showFeedback("$verb $label — browse to destination folder and tap Paste Here")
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
        val isMove = clip.mode == ClipboardMode.CUT
        val opLabel = if (isMove) "Moving" else "Copying"
        executeTransfer(
            items = clip.items,
            targetFolderPath = destPath,
            targetFolderName = destName,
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

    fun cancelTransfer() {
        conflictDeferred?.cancel()
        conflictDeferred = null
        transferJob?.cancel()
        transferJob = null
        _uiState.update { it.copy(transferProgress = null, activeConflict = null) }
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
        viewModelScope.launch { preferences.setViewMode(next) }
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

    fun createFolder(name: String) {
        viewModelScope.launch {
            val dir = File(_uiState.value.currentDirPath)
            repository.createFolder(dir, name)
                .onSuccess { created ->
                    showFeedback("Created folder \"${created.name}\"")
                    refreshAll()
                }
                .onFailure { err -> showFeedback(err.message ?: "Could not create folder") }
        }
    }

    fun createTextFile(name: String, content: String) {
        viewModelScope.launch {
            val dir = File(_uiState.value.currentDirPath)
            repository.createTextFile(dir, name, content)
                .onSuccess { created ->
                    showFeedback("Created \"${created.name}\"")
                    refreshAll()
                }
                .onFailure { err -> showFeedback(err.message ?: "Could not create file") }
        }
    }

    fun renameItem(item: FileItem, newName: String) {
        viewModelScope.launch {
            repository.renameFile(item.file, newName)
                .onSuccess { pair ->
                    preferences.remapPaths(listOf(pair))
                    showFeedback("Renamed to \"$newName\"")
                    refreshAll()
                }
                .onFailure { err -> showFeedback(err.message ?: "Rename failed") }
        }
    }

    fun duplicateItem(item: FileItem) {
        viewModelScope.launch {
            repository.duplicateFile(item.file)
                .onSuccess { copy ->
                    showFeedback("Duplicated as \"${copy.name}\"")
                    refreshAll()
                }
                .onFailure { err -> showFeedback(err.message ?: "Duplicate failed") }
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

        _uiState.update { it.copy(selectedPaths = emptySet()) }
        transferJob = viewModelScope.launch {
            val targetDir = File(targetFolderPath)
            val result = repository.transferFiles(
                files = items.map { it.file },
                targetDir = targetDir,
                isMove = isMove,
                operationLabel = operationLabel,
                destinationName = targetFolderName,
                onProgress = { progress ->
                    _uiState.update { it.copy(transferProgress = progress) }
                },
                onConflict = { conflict ->
                    val deferred = CompletableDeferred<ConflictResolution>()
                    conflictDeferred = deferred
                    _uiState.update { it.copy(activeConflict = conflict) }
                    deferred.await()
                },
            )

            _uiState.update { state ->
                state.copy(
                    transferProgress = null,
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
                val undo = if (isMove && summary.movedAbsolutePairs.isNotEmpty() && summary.replacedCount == 0) {
                    UndoAction.ReverseMove(summary.movedAbsolutePairs)
                } else {
                    null
                }
                showFeedback(message, undo)
                refreshAll()
            }.onFailure { err ->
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

        val outputFile = resolveUniqueArchiveFile(targetDir, cleanedBase, format.extension)
        _uiState.update { it.copy(selectedPaths = emptySet()) }

        transferJob = viewModelScope.launch {
            val result = ArchiveManager.packFiles(
                sources = items.map { it.file },
                outputFile = outputFile,
                format = format,
                compressionLevel = level,
                onProgress = { progress ->
                    _uiState.update { it.copy(transferProgress = progress) }
                },
            )

            _uiState.update { it.copy(transferProgress = null, activeConflict = null) }

            result.onSuccess { created ->
                showFeedback("Packed \"${created.name}\" (${formatFileSize(created.length())})")
                refreshAll()
            }.onFailure { err ->
                showFeedback(err.message ?: "Could not create archive")
                refreshAll()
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

        _uiState.update { it.copy(selectedPaths = emptySet()) }

        transferJob = viewModelScope.launch {
            val result = ArchiveManager.extractArchive(
                archiveFile = item.file,
                destDir = destDir,
                onProgress = { progress ->
                    _uiState.update { it.copy(transferProgress = progress) }
                },
                onConflict = { conflict ->
                    val deferred = CompletableDeferred<ConflictResolution>()
                    conflictDeferred = deferred
                    _uiState.update { it.copy(activeConflict = conflict) }
                    deferred.await()
                },
            )

            _uiState.update { it.copy(transferProgress = null, activeConflict = null) }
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
                    _uiState.update { it.copy(viewingFile = null, viewerSiblingImages = emptyList()) }
                }
                showFeedback(message)
                if (extractToSubfolder && destDir.exists() && destDir.isDirectory && repository.isInsideAllowedStorage(destDir)) {
                    navigateToDirectory(destDir.absolutePath)
                } else {
                    refreshAll()
                }
            }.onFailure { err ->
                showFeedback(err.message ?: "Extraction failed")
                refreshAll()
            }
        }
    }

    private fun resolveUniqueArchiveFile(parentDir: File, baseName: String, extension: String): File {
        var candidate = File(parentDir, "$baseName.$extension")
        var counter = 1
        while (candidate.exists()) {
            candidate = File(parentDir, "$baseName ($counter).$extension")
            counter++
        }
        return candidate
    }

    fun moveItemsToParent(items: List<FileItem>) {
        val rootPath = activeRootPath()
        val rootLabel = _uiState.value.activeRootLabel
        val current = File(_uiState.value.currentDirPath)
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

    fun toggleStarItems(items: List<FileItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val allCurrentlyStarred = items.all { it.isStarred }
            val targetState = !allCurrentlyStarred
            preferences.setStarred(items.map { it.path }, starred = targetState)
            val label = when {
                items.size == 1 && targetState -> "Starred \"${items.first().name}\""
                items.size == 1 && !targetState -> "Removed star from \"${items.first().name}\""
                targetState -> "Starred ${items.size} items"
                else -> "Unstarred ${items.size} items"
            }
            _uiState.update { it.copy(selectedPaths = emptySet()) }
            showFeedback(label)
            refreshAll()
        }
    }

    fun moveItemsToTrash(items: List<FileItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            repository.moveToTrash(items.map { it.file })
                .onSuccess { entries ->
                    if (entries.isNotEmpty()) {
                        val label = if (entries.size == 1) {
                            "Moved \"${entries.first().displayName}\" to Trash"
                        } else {
                            "Moved ${entries.size} items to Trash"
                        }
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
                    showFeedback(err.message ?: "Could not delete items")
                }
        }
    }

    fun performUndo(action: UndoAction) {
        viewModelScope.launch {
            when (action) {
                is UndoAction.RestoreFromTrash -> {
                    action.entries.forEach { repository.restoreFromTrash(it) }
                    showFeedback("Restored ${action.entries.size} item(s)")
                    refreshAll()
                }
                is UndoAction.ReverseMove -> {
                    val reversedPairs = mutableListOf<Pair<String, String>>()
                    for ((oldAbs, newAbs) in action.movedAbsolutePairs) {
                        val currentFile = File(newAbs)
                        val origParent = File(oldAbs).parentFile ?: continue
                        if (currentFile.exists() && origParent.exists()) {
                            repository.moveFiles(listOf(currentFile), origParent).getOrNull()?.let {
                                reversedPairs.addAll(it)
                            }
                        }
                    }
                    if (reversedPairs.isNotEmpty()) {
                        preferences.remapPaths(reversedPairs)
                        showFeedback("Move undone")
                    }
                    refreshAll()
                }
            }
        }
    }

    fun restoreTrashEntry(entry: TrashEntry) {
        viewModelScope.launch {
            repository.restoreFromTrash(entry)
                .onSuccess {
                    showFeedback("Restored \"${entry.displayName}\"")
                    refreshAll()
                }
                .onFailure { err -> showFeedback(err.message ?: "Restore failed") }
        }
    }

    fun deleteTrashEntryPermanently(entry: TrashEntry) {
        viewModelScope.launch {
            repository.deletePermanently(entry)
                .onSuccess {
                    showFeedback("Deleted \"${entry.displayName}\" permanently")
                    refreshAll()
                }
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
        viewModelScope.launch {
            val dir = File(_uiState.value.currentDirPath)
            repository.importFromUris(uris, dir)
                .onSuccess { count ->
                    showFeedback("Imported $count file(s)")
                    refreshAll()
                }
                .onFailure { err -> showFeedback(err.message ?: "Import failed") }
        }
    }

    fun exportFile(item: FileItem, destinationUri: Uri) {
        viewModelScope.launch {
            repository.exportToUri(item.file, destinationUri)
                .onSuccess { showFeedback("Exported \"${item.name}\"") }
                .onFailure { err -> showFeedback(err.message ?: "Export failed") }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedback = null) }
    }

    fun refreshAll() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val snapshot = _uiState.value
            val starred = latestPrefs.starredPaths
            val sort = latestPrefs.sortOption
            val allFilesGranted = repository.hasAllFilesAccess()
            val drives = repository.listStorageDrives()

            val activeDrive = drives.firstOrNull { it.id == snapshot.activeDriveId && it.isMounted && !it.rootPath.isNullOrBlank() }
                ?: drives.firstOrNull()
            val root = File(activeDrive?.rootPath ?: repository.internalStorageRoot.absolutePath)
            val rootCanonical = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
            val rootLabel = activeDrive?.label ?: "Internal Storage"

            val currentDir = File(snapshot.currentDirPath)
                .takeIf { allFilesGranted && it.exists() && it.isDirectory && repository.isInsideRoot(it, root) }
                ?: root
            val currentCanonical = runCatching { currentDir.canonicalPath }.getOrDefault(currentDir.absolutePath)

            val dirItems = if (!allFilesGranted) {
                emptyList()
            } else if (snapshot.isSearchActive && snapshot.searchQuery.isNotBlank()) {
                repository.searchDirectory(root, snapshot.searchQuery, starred, sort)
            } else {
                repository.listDirectory(currentDir, root, starred, sort)
            }

            val topFolders = if (allFilesGranted) {
                repository.listTopFolders(root, starred)
            } else {
                emptyList()
            }

            val recentSourceFiles = if (allFilesGranted) {
                repository.listRecentFiles(starred)
            } else {
                emptyList()
            }
            val recentRank = latestPrefs.recentPaths.withIndex().associate { it.value to it.index }
            val recentOrdered = recentSourceFiles.sortedWith(
                compareBy<FileItem> { recentRank[it.path] ?: Int.MAX_VALUE }
                    .thenByDescending { it.lastModified }
            )

            val starredList = if (allFilesGranted) {
                repository.listStarredItems(starred)
            } else {
                emptyList()
            }

            val trash = repository.listTrash()
            val (totalBytes, breakdown) = if (allFilesGranted) {
                repository.computeStorageBreakdown(repository.internalStorageRoot)
            } else {
                0L to emptyList()
            }

            // Compute updatedViewing against LIVE state inside update{} so we NEVER close a viewer opened mid-refresh!
            _uiState.update { current ->
                val updatedViewing = current.viewingFile?.let { viewing ->
                    if (viewing.file.exists()) {
                        dirItems.firstOrNull { it.path == viewing.path }
                            ?: viewing.copy(isStarred = viewing.path in starred)
                    } else {
                        null
                    }
                }
                current.copy(
                    hasAllFilesAccess = allFilesGranted,
                    drives = drives,
                    activeDriveId = activeDrive?.id ?: current.activeDriveId,
                    currentDirPath = currentCanonical,
                    canNavigateUp = allFilesGranted && currentCanonical != rootCanonical,
                    breadcrumbs = repository.buildBreadcrumbs(currentDir, root, rootLabel),
                    items = dirItems,
                    allFolders = topFolders,
                    recentFiles = recentOrdered,
                    starredItems = starredList,
                    trashEntries = trash,
                    storageTotalBytes = totalBytes,
                    storageBreakdown = breakdown,
                    viewingFile = updatedViewing,
                    isLoading = false,
                )
            }
        }
    }

    private fun showFeedback(message: String, undoAction: UndoAction? = null) {
        _uiState.update {
            it.copy(feedback = SnackFeedback(message = message, undoAction = undoAction))
        }
    }
}
