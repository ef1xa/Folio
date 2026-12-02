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

sealed interface UndoAction {
    data class RestoreFromTrash(val entries: List<TrashEntry>) : UndoAction
    data class ReverseMove(val movedRelativePairs: List<Pair<String, String>>) : UndoAction
}

data class SnackFeedback(
    val id: Long = System.currentTimeMillis(),
    val message: String,
    val undoAction: UndoAction? = null,
)

data class FileManagerUiState(
    val currentTab: AppTab = AppTab.FILES,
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
    val isBrowsingPhoneStorage: Boolean get() = activeMountedFolder != null
    val activeRootPath: String
        get() = activeMountedFolder?.let {
            DocumentsContract.buildDocumentUriUsingTree(Uri.parse(it.treeUri), it.rootDocumentId).toString()
        } ?: ""
}

class FileManagerViewModel(application: Application) : AndroidViewModel(application) {

    val repository = FileRepository(application)
    val phoneStorage = PhoneStorageRepository(application)
    private val preferences = WorkspacePreferences(application)

    private var latestPrefs = UserPrefsState()
    private var phoneNavStack: List<BreadcrumbSegment> = emptyList()

    private val _uiState = MutableStateFlow(
        FileManagerUiState(
            currentDirPath = repository.workspaceRoot.absolutePath,
            breadcrumbs = repository.buildBreadcrumbs(repository.workspaceRoot),
        )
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

    fun mountPhoneFolder(treeUri: Uri) {
        viewModelScope.launch {
            phoneStorage.mountTree(treeUri)
                .onSuccess { folder ->
                    preferences.addMountedTreeUri(folder.treeUri)
                    openMountedPhoneFolder(folder)
                    showFeedback("Connected phone folder \"${folder.displayName}\"")
                }
                .onFailure { err ->
                    showFeedback(err.message ?: "Could not connect phone folder")
                }
        }
    }

    fun unmountPhoneFolder(folder: MountedPhoneFolder) {
        viewModelScope.launch {
            phoneStorage.releaseTree(Uri.parse(folder.treeUri))
            preferences.removeMountedTreeUri(folder.treeUri)
            if (_uiState.value.activeMountedFolder?.treeUri == folder.treeUri) {
                switchToWorkspace()
            } else {
                refreshAll()
            }
            showFeedback("Disconnected \"${folder.displayName}\"")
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

    fun switchToWorkspace() {
        phoneNavStack = emptyList()
        val root = repository.workspaceRoot.canonicalFile
        _uiState.update {
            it.copy(
                currentTab = AppTab.FILES,
                activeMountedFolder = null,
                currentDirPath = root.absolutePath,
                canNavigateUp = false,
                breadcrumbs = repository.buildBreadcrumbs(root),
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
        val activeMounted = _uiState.value.activeMountedFolder
        if (activeMounted != null && path.startsWith("content://")) {
            val existingIdx = phoneNavStack.indexOfFirst { it.path == path }
            if (existingIdx >= 0) {
                phoneNavStack = phoneNavStack.take(existingIdx + 1)
            } else {
                val matchingFolder = (_uiState.value.items + _uiState.value.allFolders)
                    .firstOrNull { it.path == path }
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

        // Local workspace navigation
        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory) return
        phoneNavStack = emptyList()
        _uiState.update {
            it.copy(
                currentTab = AppTab.FILES,
                activeMountedFolder = null,
                currentDirPath = dir.canonicalPath,
                canNavigateUp = dir.canonicalPath != repository.workspaceRoot.canonicalPath,
                breadcrumbs = repository.buildBreadcrumbs(dir),
                selectedPaths = emptySet(),
                isSearchActive = false,
                searchQuery = "",
            )
        }
        refreshAll()
    }

    fun navigateUp(): Boolean {
        val activeMounted = _uiState.value.activeMountedFolder
        if (activeMounted != null) {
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

        val current = File(_uiState.value.currentDirPath)
        if (current.canonicalPath == repository.workspaceRoot.canonicalPath) return false
        val parent = current.parentFile ?: repository.workspaceRoot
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
                        val parent = item.file.parentFile ?: repository.workspaceRoot
                        repository.listDirectory(parent, latestPrefs.starredRelativePaths, SortOption.NAME_ASC)
                            .filter { it.type == FileType.IMAGE }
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
            if (activeMounted != null) {
                val parentDocId = currentPhoneDocId(activeMounted)
                phoneStorage.createFolder(Uri.parse(activeMounted.treeUri), parentDocId, name)
                    .onSuccess {
                        showFeedback("Created folder \"$name\" on phone")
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
            if (activeMounted != null) {
                val parentDocId = currentPhoneDocId(activeMounted)
                phoneStorage.createTextFile(Uri.parse(activeMounted.treeUri), parentDocId, name, content)
                    .onSuccess {
                        showFeedback("Created \"$name\" on phone")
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
                        showFeedback("Renamed to \"${pair.second.substringAfterLast('/')}\"")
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
                    .onFailure { err -> showFeedback(err.message ?: "Could not move items on phone") }
                return@launch
            }

            val targetDir = File(targetFolderPath)
            repository.moveFiles(items.map { it.file }, targetDir)
                .onSuccess { movedPairs ->
                    if (movedPairs.isEmpty()) {
                        showFeedback("Already inside $targetFolderName")
                    } else {
                        preferences.remapPaths(movedPairs)
                        val label = if (movedPairs.size == 1) {
                            "Moved \"${items.first().name}\" to $targetFolderName"
                        } else {
                            "Moved ${movedPairs.size} items to $targetFolderName"
                        }
                        _uiState.update { it.copy(selectedPaths = emptySet()) }
                        showFeedback(label, UndoAction.ReverseMove(movedPairs))
                        refreshAll()
                    }
                }
                .onFailure { err ->
                    showFeedback(err.message ?: "Could not move items")
                }
        }
    }

    fun moveItemsToParent(items: List<FileItem>) {
        val activeMounted = _uiState.value.activeMountedFolder
        if (activeMounted != null) {
            if (phoneNavStack.size <= 1) {
                showFeedback("Already at ${activeMounted.displayName} root")
                return
            }
            val parentCrumb = phoneNavStack[phoneNavStack.size - 2]
            moveItemsToFolder(items, parentCrumb.path, parentCrumb.name)
            return
        }

        val current = File(_uiState.value.currentDirPath)
        if (current.canonicalPath == repository.workspaceRoot.canonicalPath) {
            showFeedback("Already at Home folder")
            return
        }
        val parent = current.parentFile ?: repository.workspaceRoot
        val parentName = if (parent.canonicalPath == repository.workspaceRoot.canonicalPath) "Home" else parent.name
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
                            "Deleted \"${items.first().name}\" from phone"
                        } else {
                            "Deleted $count items from phone"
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
                    .onFailure { err -> showFeedback(err.message ?: "Could not delete phone file") }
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
                    for ((oldRel, newRel) in action.movedRelativePairs) {
                        val currentFile = File(repository.workspaceRoot, newRel)
                        val origParent = File(repository.workspaceRoot, oldRel).parentFile ?: repository.workspaceRoot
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
            if (activeMounted != null) {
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
            val mountedList = phoneStorage.resolveMountedFolders(latestPrefs.mountedTreeUris)
            val activeMounted = state.activeMountedFolder?.let { cur ->
                mountedList.firstOrNull { it.treeUri == cur.treeUri }
            }

            val dirItems: List<FileItem>
            val allFolders: List<FileItem>
            val currentPath: String
            val crumbs: List<BreadcrumbSegment>
            val canUp: Boolean

            if (activeMounted != null) {
                val treeUri = Uri.parse(activeMounted.treeUri)
                if (phoneNavStack.isEmpty()) {
                    val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, activeMounted.rootDocumentId).toString()
                    phoneNavStack = listOf(
                        BreadcrumbSegment(
                            name = activeMounted.displayName,
                            path = rootDocUri,
                            isRoot = true,
                            documentId = activeMounted.rootDocumentId,
                        )
                    )
                }
                val currentDocId = currentPhoneDocId(activeMounted)
                dirItems = if (state.isSearchActive && state.searchQuery.isNotBlank()) {
                    phoneStorage.searchInTree(treeUri, activeMounted.rootDocumentId, state.searchQuery, starred, sort)
                } else {
                    phoneStorage.listChildren(treeUri, currentDocId, starred, sort)
                }
                allFolders = phoneStorage.listFoldersInTree(treeUri, activeMounted.rootDocumentId, starred, maxDepth = 2)
                currentPath = phoneNavStack.last().path
                crumbs = phoneNavStack
                canUp = phoneNavStack.size > 1
            } else {
                val currentDir = File(state.currentDirPath).takeIf { it.exists() && it.isDirectory }
                    ?: repository.workspaceRoot
                dirItems = if (state.isSearchActive && state.searchQuery.isNotBlank()) {
                    repository.searchWorkspace(state.searchQuery, starred, sort)
                } else {
                    repository.listDirectory(currentDir, starred, sort)
                }
                allFolders = repository.listAllFolders(starred)
                currentPath = currentDir.canonicalPath
                crumbs = repository.buildBreadcrumbs(currentDir)
                canUp = currentPath != repository.workspaceRoot.canonicalPath
            }

            val allWorkspaceFiles = repository.listAllFiles(starred)
            val recentRank = latestPrefs.recentRelativePaths.withIndex().associate { it.value to it.index }
            val recentOrdered = allWorkspaceFiles.sortedWith(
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
                    allWorkspaceFiles.firstOrNull { it.path == viewing.path } ?: viewing
                } else {
                    null
                }
            }

            _uiState.update {
                it.copy(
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

    private fun currentPhoneDocId(mounted: MountedPhoneFolder): String {
        return phoneNavStack.lastOrNull()?.documentId ?: mounted.rootDocumentId
    }

    private fun showFeedback(message: String, undoAction: UndoAction? = null) {
        _uiState.update {
            it.copy(feedback = SnackFeedback(message = message, undoAction = undoAction))
        }
    }
}
