package com.example.viewmodel

import android.app.Application
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FileRepository
import com.example.data.PhoneStorageRepository
import com.example.data.UserPrefsState
import com.example.data.WorkspacePreferences
import com.example.model.AppTab
import com.example.model.BreadcrumbSegment
import com.example.model.FileItem
import com.example.model.FileType
import com.example.model.MountedPhoneFolder
import com.example.model.SortOption
import com.example.model.StorageCategoryStats
import com.example.model.TrashEntry
import com.example.model.ViewMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class StorageSourceMode {
    INTERNAL_STORAGE,
    WORKSPACE,
    SAF_MOUNT,
}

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
    val storageMode: StorageSourceMode = StorageSourceMode.WORKSPACE,
    val hasAllFilesAccess: Boolean = false,
    val mountedFolders: List<MountedPhoneFolder> = emptyList(),
    val activeMountedFolder: MountedPhoneFolder? = null,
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
    val viewingFile: FileItem? = null,
    val viewerSiblingImages: List<FileItem> = emptyList(),
    val isLoading: Boolean = true,
    val feedback: SnackFeedback? = null,
) {
    val isMultiSelectMode: Boolean get() = selectedPaths.isNotEmpty()
    val isBrowsingInternalStorage: Boolean get() = storageMode == StorageSourceMode.INTERNAL_STORAGE
    val isBrowsingSafMount: Boolean get() = storageMode == StorageSourceMode.SAF_MOUNT && activeMountedFolder != null
    val activeRootLabel: String
        get() = when (storageMode) {
            StorageSourceMode.INTERNAL_STORAGE -> "Internal Storage"
            StorageSourceMode.WORKSPACE -> "Home"
            StorageSourceMode.SAF_MOUNT -> activeMountedFolder?.displayName ?: "Phone Folder"
        }
}

class FileManagerViewModel(application: Application) : AndroidViewModel(application) {

    val repository = FileRepository(application)
    val phoneStorage = PhoneStorageRepository(application)
    private val preferences = WorkspacePreferences(application)

    private var latestPrefs = UserPrefsState()
    private var phoneNavStack: List<BreadcrumbSegment> = emptyList()
    private var hadAllFilesAccessBefore: Boolean = repository.hasAllFilesAccess()

    private val _uiState = MutableStateFlow(
        run {
            val granted = repository.hasAllFilesAccess()
            val startMode = if (granted) StorageSourceMode.INTERNAL_STORAGE else StorageSourceMode.WORKSPACE
            val startRoot = if (granted) repository.internalStorageRoot else repository.workspaceRoot
            val startLabel = if (granted) "Internal Storage" else "Home"
            FileManagerUiState(
                storageMode = startMode,
                hasAllFilesAccess = granted,
                currentDirPath = startRoot.absolutePath,
                breadcrumbs = repository.buildBreadcrumbs(startRoot, startRoot, startLabel),
            )
        }
    )
    val uiState: StateFlow<FileManagerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val initialStarred = repository.ensureInitialized()
            if (initialStarred.isNotEmpty()) {
                preferences.setStarred(initialStarred, starred = true)
            }
            preferences.prefsFlow.collectLatest { prefs ->
                latestPrefs = prefs
                _uiState.update {
                    it.copy(
                        viewMode = prefs.viewMode,
                        sortOption = prefs.sortOption,
                        showDragTip = prefs.showDragTip,
                        showQuickShelf = prefs.showQuickShelf,
                    )
                }
                refreshAll()
            }
        }
    }

    fun activeRootPath(): String {
        val state = _uiState.value
        return when (state.storageMode) {
            StorageSourceMode.INTERNAL_STORAGE -> repository.internalStorageRoot.canonicalPath
            StorageSourceMode.WORKSPACE -> repository.workspaceRoot.canonicalPath
            StorageSourceMode.SAF_MOUNT -> state.activeMountedFolder?.let {
                DocumentsContract.buildDocumentUriUsingTree(Uri.parse(it.treeUri), it.rootDocumentId).toString()
            } ?: repository.workspaceRoot.canonicalPath
        }
    }

    fun onCheckAllFilesPermission(autoSwitchOnGrant: Boolean = false) {
        val granted = repository.hasAllFilesAccess()
        val newlyGranted = granted && !hadAllFilesAccessBefore
        hadAllFilesAccessBefore = granted

        _uiState.update { it.copy(hasAllFilesAccess = granted) }

        if (granted && (newlyGranted || autoSwitchOnGrant)) {
            switchToInternalStorage()
            if (newlyGranted) {
                showFeedback("Internal Storage access enabled")
            }
        } else {
            refreshAll()
        }
    }

    fun switchToInternalStorage() {
        if (!repository.hasAllFilesAccess()) {
            showFeedback("Grant All Files Access in Settings to browse Internal Storage")
            return
        }
        phoneNavStack = emptyList()
        val root = repository.internalStorageRoot.canonicalFile
        _uiState.update {
            it.copy(
                currentTab = AppTab.FILES,
                storageMode = StorageSourceMode.INTERNAL_STORAGE,
                hasAllFilesAccess = true,
                activeMountedFolder = null,
                currentDirPath = root.absolutePath,
                canNavigateUp = false,
                breadcrumbs = repository.buildBreadcrumbs(root, root, "Internal Storage"),
                selectedPaths = emptySet(),
                isSearchActive = false,
                searchQuery = "",
                isLoading = true,
            )
        }
        refreshAll()
    }

    fun switchToWorkspace() {
        phoneNavStack = emptyList()
        val root = repository.workspaceRoot.canonicalFile
        _uiState.update {
            it.copy(
                currentTab = AppTab.FILES,
                storageMode = StorageSourceMode.WORKSPACE,
                activeMountedFolder = null,
                currentDirPath = root.absolutePath,
                canNavigateUp = false,
                breadcrumbs = repository.buildBreadcrumbs(root, root, "Home"),
                selectedPaths = emptySet(),
                isSearchActive = false,
                searchQuery = "",
                isLoading = true,
            )
        }
        refreshAll()
    }

    fun mountPhoneFolder(treeUri: Uri) {
        viewModelScope.launch {
            phoneStorage.mountTree(treeUri)
                .onSuccess { folder ->
                    preferences.addMountedTreeUri(folder.treeUri)
                    openMountedPhoneFolder(folder)
                    showFeedback("Mounted folder \"${folder.displayName}\"")
                }
                .onFailure { err ->
                    showFeedback(err.message ?: "Could not mount folder")
                }
        }
    }

    fun unmountPhoneFolder(folder: MountedPhoneFolder) {
        viewModelScope.launch {
            phoneStorage.releaseTree(Uri.parse(folder.treeUri))
            preferences.removeMountedTreeUri(folder.treeUri)
            if (_uiState.value.activeMountedFolder?.treeUri == folder.treeUri) {
                if (repository.hasAllFilesAccess()) switchToInternalStorage() else switchToWorkspace()
            } else {
                refreshAll()
            }
            showFeedback("Unmounted \"${folder.displayName}\"")
        }
    }

    fun openMountedPhoneFolder(folder: MountedPhoneFolder) {
        val treeUri = Uri.parse(folder.treeUri)
        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, folder.rootDocumentId).toString()
        val rootCrumb = BreadcrumbSegment(
            name = folder.displayName,
            path = rootDocUri,
            isRoot = true,
            documentId = folder.rootDocumentId,
        )
        phoneNavStack = listOf(rootCrumb)
        _uiState.update {
            it.copy(
                currentTab = AppTab.FILES,
                storageMode = StorageSourceMode.SAF_MOUNT,
                activeMountedFolder = folder,
                currentDirPath = rootDocUri,
                canNavigateUp = false,
                breadcrumbs = phoneNavStack,
                selectedPaths = emptySet(),
                isSearchActive = false,
                searchQuery = "",
                isLoading = true,
            )
        }
        refreshAll()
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
        val state = _uiState.value
        val activeMounted = state.activeMountedFolder
        if (state.storageMode == StorageSourceMode.SAF_MOUNT && activeMounted != null && path.startsWith("content://")) {
            val existingIdx = phoneNavStack.indexOfFirst { it.path == path }
            if (existingIdx >= 0) {
                phoneNavStack = phoneNavStack.take(existingIdx + 1)
            } else {
                val matchingFolder = (state.items + state.allFolders).firstOrNull { it.path == path }
                val docId = matchingFolder?.documentId
                    ?: runCatching { DocumentsContract.getDocumentId(Uri.parse(path)) }.getOrNull()
                    ?: activeMounted.rootDocumentId
                val name = matchingFolder?.name ?: docId.substringAfterLast('/')
                phoneNavStack = phoneNavStack + BreadcrumbSegment(
                    name = name,
                    path = path,
                    isRoot = false,
                    documentId = docId,
                )
            }
            _uiState.update {
                it.copy(
                    currentTab = AppTab.FILES,
                    currentDirPath = path,
                    canNavigateUp = phoneNavStack.size > 1,
                    breadcrumbs = phoneNavStack,
                    selectedPaths = emptySet(),
                    isSearchActive = false,
                    searchQuery = "",
                )
            }
            refreshAll()
            return
        }

        // Standard filesystem navigation (Internal Storage OR Workspace)
        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory) return
        val isInternal = repository.hasAllFilesAccess() && repository.isInsideRoot(dir, repository.internalStorageRoot)
        val rootDir = if (isInternal) repository.internalStorageRoot else repository.workspaceRoot
        val rootLabel = if (isInternal) "Internal Storage" else "Home"
        val nextMode = if (isInternal) StorageSourceMode.INTERNAL_STORAGE else StorageSourceMode.WORKSPACE

        phoneNavStack = emptyList()
        _uiState.update {
            it.copy(
                currentTab = AppTab.FILES,
                storageMode = nextMode,
                activeMountedFolder = null,
                currentDirPath = dir.canonicalPath,
                canNavigateUp = dir.canonicalPath != rootDir.canonicalPath,
                breadcrumbs = repository.buildBreadcrumbs(dir, rootDir, rootLabel),
                selectedPaths = emptySet(),
                isSearchActive = false,
                searchQuery = "",
            )
        }
        refreshAll()
    }

    fun navigateUp(): Boolean {
        val state = _uiState.value
        if (state.storageMode == StorageSourceMode.SAF_MOUNT) {
            if (phoneNavStack.size <= 1) return false
            phoneNavStack = phoneNavStack.dropLast(1)
            val parentCrumb = phoneNavStack.last()
            _uiState.update {
                it.copy(
                    currentDirPath = parentCrumb.path,
                    canNavigateUp = phoneNavStack.size > 1,
                    breadcrumbs = phoneNavStack,
                    selectedPaths = emptySet(),
                )
            }
            refreshAll()
            return true
        }

        val rootDir = if (state.storageMode == StorageSourceMode.INTERNAL_STORAGE) {
            repository.internalStorageRoot
        } else {
            repository.workspaceRoot
        }
        val current = File(state.currentDirPath)
        if (current.canonicalPath == rootDir.canonicalPath) return false
        val parent = current.parentFile ?: rootDir
        navigateToDirectory(parent.absolutePath)
        return true
    }

    fun openItem(item: FileItem) {
        if (item.isDirectory) {
            if (item.isPhoneStorage) {
                val matchingMount = _uiState.value.mountedFolders.firstOrNull { it.treeUri == item.treeUri }
                if (matchingMount != null && _uiState.value.activeMountedFolder?.treeUri != matchingMount.treeUri) {
                    openMountedPhoneFolder(matchingMount)
                }
            }
            navigateToDirectory(item.path)
        } else {
            viewModelScope.launch {
                preferences.recordRecentOpen(item.starKey)
                val siblings = if (item.type == FileType.IMAGE) {
                    if (item.isPhoneStorage) {
                        _uiState.value.items.filter { it.type == FileType.IMAGE }
                    } else {
                        val parent = item.file.parentFile ?: currentLocalRootDir()
                        val root = if (repository.isInsideRoot(parent, repository.internalStorageRoot)) {
                            repository.internalStorageRoot
                        } else {
                            repository.workspaceRoot
                        }
                        repository.listDirectory(
                            directory = parent,
                            rootDir = root,
                            starredKeys = latestPrefs.starredRelativePaths,
                            sortOption = SortOption.NAME_ASC,
                            fastFolderStats = true,
                        ).filter { it.type == FileType.IMAGE }
                    }
                } else {
                    emptyList()
                }
                _uiState.update {
                    it.copy(
                        viewingFile = item,
                        viewerSiblingImages = siblings,
                    )
                }
            }
        }
    }

    fun switchViewerFile(item: FileItem) {
        _uiState.update { it.copy(viewingFile = item) }
        viewModelScope.launch {
            preferences.recordRecentOpen(item.starKey)
        }
    }

    fun closeViewer() {
        _uiState.update { it.copy(viewingFile = null, viewerSiblingImages = emptyList()) }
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
            state.copy(selectedPaths = state.items.map { it.path }.toSet())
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
            val activeMounted = _uiState.value.activeMountedFolder
            if (_uiState.value.storageMode == StorageSourceMode.SAF_MOUNT && activeMounted != null) {
                val parentDocId = currentPhoneDocId(activeMounted)
                phoneStorage.createFolder(Uri.parse(activeMounted.treeUri), parentDocId, name)
                    .onSuccess {
                        showFeedback("Created folder \"$name\"")
                        refreshAll()
                    }
                    .onFailure { err -> showFeedback(err.message ?: "Could not create folder") }
            } else {
                val dir = File(_uiState.value.currentDirPath)
                repository.createFolder(dir, name)
                    .onSuccess { created ->
                        showFeedback("Created folder \"${created.name}\"")
                        refreshAll()
                    }
                    .onFailure { err -> showFeedback(err.message ?: "Could not create folder") }
            }
        }
    }

    fun createTextFile(name: String, content: String) {
        viewModelScope.launch {
            val activeMounted = _uiState.value.activeMountedFolder
            if (_uiState.value.storageMode == StorageSourceMode.SAF_MOUNT && activeMounted != null) {
                val parentDocId = currentPhoneDocId(activeMounted)
                phoneStorage.createTextFile(Uri.parse(activeMounted.treeUri), parentDocId, name, content)
                    .onSuccess {
                        showFeedback("Created \"$name\"")
                        refreshAll()
                    }
                    .onFailure { err -> showFeedback(err.message ?: "Could not create file") }
            } else {
                val dir = File(_uiState.value.currentDirPath)
                repository.createTextFile(dir, name, content)
                    .onSuccess { created ->
                        showFeedback("Created \"${created.name}\"")
                        refreshAll()
                    }
                    .onFailure { err -> showFeedback(err.message ?: "Could not create file") }
            }
        }
    }

    fun renameItem(item: FileItem, newName: String) {
        viewModelScope.launch {
            if (item.isPhoneStorage) {
                phoneStorage.renameDocument(item, newName)
                    .onSuccess { pair ->
                        preferences.remapPaths(listOf(pair))
                        showFeedback("Renamed to \"$newName\"")
                        refreshAll()
                    }
                    .onFailure { err -> showFeedback(err.message ?: "Rename failed") }
            } else {
                repository.renameFile(item.file, newName)
                    .onSuccess { pair ->
                        preferences.remapPaths(listOf(pair))
                        showFeedback("Renamed to \"$newName\"")
                        refreshAll()
                    }
                    .onFailure { err -> showFeedback(err.message ?: "Rename failed") }
            }
        }
    }

    fun duplicateItem(item: FileItem) {
        viewModelScope.launch {
            if (item.isPhoneStorage) {
                phoneStorage.duplicateDocument(item)
                    .onSuccess {
                        showFeedback("Duplicated \"${item.name}\"")
                        refreshAll()
                    }
                    .onFailure { err -> showFeedback(err.message ?: "Duplicate failed") }
            } else {
                repository.duplicateFile(item.file)
                    .onSuccess { copy ->
                        showFeedback("Duplicated as \"${copy.name}\"")
                        refreshAll()
                    }
                    .onFailure { err -> showFeedback(err.message ?: "Duplicate failed") }
            }
        }
    }

    fun moveItemsToFolder(items: List<FileItem>, targetFolderPath: String, targetFolderName: String) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val activeMounted = _uiState.value.activeMountedFolder
            if (items.first().isPhoneStorage && activeMounted != null && targetFolderPath.startsWith("content://")) {
                val targetDocId = phoneNavStack.firstOrNull { it.path == targetFolderPath }?.documentId
                    ?: (_uiState.value.items + _uiState.value.allFolders).firstOrNull { it.path == targetFolderPath }?.documentId
                    ?: runCatching { DocumentsContract.getDocumentId(Uri.parse(targetFolderPath)) }.getOrNull()
                    ?: activeMounted.rootDocumentId

                phoneStorage.moveDocuments(items, Uri.parse(activeMounted.treeUri), targetDocId)
                    .onSuccess { count ->
                        if (count == 0) {
                            showFeedback("Already inside $targetFolderName")
                        } else {
                            val label = if (count == 1) {
                                "Moved \"${items.first().name}\" to $targetFolderName"
                            } else {
                                "Moved $count items to $targetFolderName"
                            }
                            _uiState.update { it.copy(selectedPaths = emptySet()) }
                            showFeedback(label)
                            refreshAll()
                        }
                    }
                    .onFailure { err -> showFeedback(err.message ?: "Could not move items") }
                return@launch
            }

            val targetDir = File(targetFolderPath)
            repository.moveFiles(items.map { it.file }, targetDir)
                .onSuccess { movedAbsolutePairs ->
                    if (movedAbsolutePairs.isEmpty()) {
                        showFeedback("Already inside $targetFolderName")
                    } else {
                        preferences.remapPaths(movedAbsolutePairs)
                        val label = if (movedAbsolutePairs.size == 1) {
                            "Moved \"${items.first().name}\" to $targetFolderName"
                        } else {
                            "Moved ${movedAbsolutePairs.size} items to $targetFolderName"
                        }
                        _uiState.update { it.copy(selectedPaths = emptySet()) }
                        showFeedback(label, UndoAction.ReverseMove(movedAbsolutePairs))
                        refreshAll()
                    }
                }
                .onFailure { err ->
                    showFeedback(err.message ?: "Could not move items")
                }
        }
    }

    fun moveItemsToParent(items: List<FileItem>) {
        val state = _uiState.value
        val activeMounted = state.activeMountedFolder
        if (state.storageMode == StorageSourceMode.SAF_MOUNT && activeMounted != null) {
            if (phoneNavStack.size <= 1) {
                showFeedback("Already at ${activeMounted.displayName} root")
                return
            }
            val parentCrumb = phoneNavStack[phoneNavStack.size - 2]
            moveItemsToFolder(items, parentCrumb.path, parentCrumb.name)
            return
        }

        val rootDir = currentLocalRootDir()
        val current = File(state.currentDirPath)
        if (current.canonicalPath == rootDir.canonicalPath) {
            showFeedback("Already at ${state.activeRootLabel}")
            return
        }
        val parent = current.parentFile ?: rootDir
        val parentName = if (parent.canonicalPath == rootDir.canonicalPath) state.activeRootLabel else parent.name
        moveItemsToFolder(items, parent.absolutePath, parentName)
    }

    fun toggleStarItems(items: List<FileItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val allCurrentlyStarred = items.all { it.isStarred }
            val targetState = !allCurrentlyStarred
            preferences.setStarred(items.map { it.starKey }, starred = targetState)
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
            if (items.first().isPhoneStorage) {
                phoneStorage.deleteDocuments(items)
                    .onSuccess { count ->
                        val label = if (count == 1) {
                            "Deleted \"${items.first().name}\""
                        } else {
                            "Deleted $count items"
                        }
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
                    .onFailure { err -> showFeedback(err.message ?: "Could not delete file") }
                return@launch
            }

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
            val activeMounted = _uiState.value.activeMountedFolder
            if (_uiState.value.storageMode == StorageSourceMode.SAF_MOUNT && activeMounted != null) {
                val parentDocId = currentPhoneDocId(activeMounted)
                phoneStorage.importUrisIntoTree(uris, Uri.parse(activeMounted.treeUri), parentDocId)
                    .onSuccess { count ->
                        showFeedback("Added $count file(s) to ${activeMounted.displayName}")
                        refreshAll()
                    }
                    .onFailure { err -> showFeedback(err.message ?: "Import failed") }
            } else {
                val dir = File(_uiState.value.currentDirPath)
                repository.importFromUris(uris, dir)
                    .onSuccess { count ->
                        showFeedback("Imported $count file(s)")
                        refreshAll()
                    }
                    .onFailure { err -> showFeedback(err.message ?: "Import failed") }
            }
        }
    }

    fun exportFile(item: FileItem, destinationUri: Uri) {
        viewModelScope.launch {
            val result = item.parsedUri?.let { phoneStorage.exportUriToUri(it, destinationUri) }
                ?: repository.exportToUri(item.file, destinationUri)
            result
                .onSuccess { showFeedback("Exported \"${item.name}\"") }
                .onFailure { err -> showFeedback(err.message ?: "Export failed") }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedback = null) }
    }

    fun refreshAll() {
        viewModelScope.launch {
            val state = _uiState.value
            val starred = latestPrefs.starredRelativePaths
            val sort = latestPrefs.sortOption
            val allFilesGranted = repository.hasAllFilesAccess()
            val mountedList = phoneStorage.resolveMountedFolders(latestPrefs.mountedTreeUris)

            var effectiveMode = state.storageMode
            if (effectiveMode == StorageSourceMode.INTERNAL_STORAGE && !allFilesGranted) {
                effectiveMode = StorageSourceMode.WORKSPACE
            }
            val activeMounted = if (effectiveMode == StorageSourceMode.SAF_MOUNT) {
                state.activeMountedFolder?.let { cur -> mountedList.firstOrNull { it.treeUri == cur.treeUri } }
            } else {
                null
            }
            if (effectiveMode == StorageSourceMode.SAF_MOUNT && activeMounted == null) {
                effectiveMode = if (allFilesGranted) StorageSourceMode.INTERNAL_STORAGE else StorageSourceMode.WORKSPACE
            }

            val dirItems: List<FileItem>
            val allFolders: List<FileItem>
            val currentPath: String
            val crumbs: List<BreadcrumbSegment>
            val canUp: Boolean

            when (effectiveMode) {
                StorageSourceMode.SAF_MOUNT -> {
                    val mounted = activeMounted!!
                    val treeUri = Uri.parse(mounted.treeUri)
                    if (phoneNavStack.isEmpty()) {
                        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, mounted.rootDocumentId).toString()
                        phoneNavStack = listOf(
                            BreadcrumbSegment(
                                name = mounted.displayName,
                                path = rootDocUri,
                                isRoot = true,
                                documentId = mounted.rootDocumentId,
                            )
                        )
                    }
                    val currentDocId = currentPhoneDocId(mounted)
                    dirItems = if (state.isSearchActive && state.searchQuery.isNotBlank()) {
                        phoneStorage.searchInTree(treeUri, mounted.rootDocumentId, state.searchQuery, starred, sort)
                    } else {
                        phoneStorage.listChildren(treeUri, currentDocId, starred, sort)
                    }
                    allFolders = phoneStorage.listFoldersInTree(treeUri, mounted.rootDocumentId, starred, maxDepth = 2)
                    currentPath = phoneNavStack.last().path
                    crumbs = phoneNavStack
                    canUp = phoneNavStack.size > 1
                }
                StorageSourceMode.INTERNAL_STORAGE -> {
                    val root = repository.internalStorageRoot
                    val currentDir = File(state.currentDirPath)
                        .takeIf { it.exists() && it.isDirectory && repository.isInsideRoot(it, root) }
                        ?: root
                    dirItems = if (state.isSearchActive && state.searchQuery.isNotBlank()) {
                        repository.searchDirectory(root, state.searchQuery, starred, sort, maxDepth = 4)
                    } else {
                        repository.listDirectory(currentDir, root, starred, sort, fastFolderStats = true)
                    }
                    allFolders = repository.listFoldersUnder(root, starred, maxDepth = 1, fastFolderStats = true)
                    currentPath = currentDir.canonicalPath
                    crumbs = repository.buildBreadcrumbs(currentDir, root, "Internal Storage")
                    canUp = currentPath != root.canonicalPath
                }
                StorageSourceMode.WORKSPACE -> {
                    val root = repository.workspaceRoot
                    val currentDir = File(state.currentDirPath)
                        .takeIf { it.exists() && it.isDirectory && repository.isInsideRoot(it, root) }
                        ?: root
                    dirItems = if (state.isSearchActive && state.searchQuery.isNotBlank()) {
                        repository.searchDirectory(root, state.searchQuery, starred, sort)
                    } else {
                        repository.listDirectory(currentDir, root, starred, sort, fastFolderStats = false)
                    }
                    allFolders = repository.listFoldersUnder(root, starred, maxDepth = 3, fastFolderStats = false)
                    currentPath = currentDir.canonicalPath
                    crumbs = repository.buildBreadcrumbs(currentDir, root, "Home")
                    canUp = currentPath != root.canonicalPath
                }
            }

            val recentSourceFiles = if (allFilesGranted) {
                repository.listRecentInternalFiles(starred) + repository.listAllWorkspaceFiles(starred)
            } else {
                repository.listAllWorkspaceFiles(starred)
            }.distinctBy { it.path }

            val recentRank = latestPrefs.recentRelativePaths.withIndex().associate { it.value to it.index }
            val recentOrdered = recentSourceFiles.sortedWith(
                compareBy<FileItem> { recentRank[it.starKey] ?: Int.MAX_VALUE }
                    .thenByDescending { it.lastModified }
            )

            val localStarred = repository.listStarredItems(starred)
            val phoneStarred = starred.filter { it.startsWith("content://") }.mapNotNull { uriStr ->
                phoneStorage.queryItemByUri(Uri.parse(uriStr), starredKeys = starred)
            }
            val combinedStarred = (localStarred + phoneStarred).sortedWith(
                compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() }
            )

            val trash = repository.listTrash()
            val (totalBytes, breakdown) = repository.computeStorageBreakdown()

            val updatedViewing = state.viewingFile?.let { viewing ->
                if (viewing.isPhoneStorage) {
                    dirItems.firstOrNull { it.path == viewing.path } ?: viewing.copy(isStarred = viewing.starKey in starred)
                } else if (viewing.file.exists()) {
                    dirItems.firstOrNull { it.path == viewing.path } ?: viewing.copy(isStarred = viewing.starKey in starred)
                } else {
                    null
                }
            }

            _uiState.update {
                it.copy(
                    storageMode = effectiveMode,
                    hasAllFilesAccess = allFilesGranted,
                    mountedFolders = mountedList,
                    activeMountedFolder = activeMounted,
                    currentDirPath = currentPath,
                    canNavigateUp = canUp,
                    breadcrumbs = crumbs,
                    items = dirItems,
                    allFolders = allFolders,
                    recentFiles = recentOrdered,
                    starredItems = combinedStarred,
                    trashEntries = trash,
                    storageTotalBytes = totalBytes,
                    storageBreakdown = breakdown,
                    viewingFile = updatedViewing,
                    isLoading = false,
                )
            }
        }
    }

    private fun currentLocalRootDir(): File {
        return if (_uiState.value.storageMode == StorageSourceMode.INTERNAL_STORAGE) {
            repository.internalStorageRoot
        } else {
            repository.workspaceRoot
        }
    }

    private fun currentPhoneDocId(mounted: MountedPhoneFolder): String {
        return phoneNavStack.lastOrNull()?.documentId ?: mounted.rootDocumentId
    }

    private fun showFeedback(message: String, undoAction: UndoAction? = null) {
        _uiState.update {
            it.copy(feedback = SnackFeedback(message = message, undoAction = undoAction))
        }
    }
}
