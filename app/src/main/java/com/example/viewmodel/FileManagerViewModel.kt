package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FileRepository
import com.example.data.UserPrefsState
import com.example.data.WorkspacePreferences
import com.example.model.AppTab
import com.example.model.BreadcrumbSegment
import com.example.model.FileItem
import com.example.model.FileType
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
}

class FileManagerViewModel(application: Application) : AndroidViewModel(application) {

    val repository = FileRepository(application)
    private val preferences = WorkspacePreferences(application)

    private var latestPrefs = UserPrefsState()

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
        if (!dir.exists() || !dir.isDirectory) return
        _uiState.update {
            it.copy(
                currentTab = AppTab.FILES,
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
        val current = File(_uiState.value.currentDirPath)
        if (current.canonicalPath == repository.workspaceRoot.canonicalPath) return false
        val parent = current.parentFile ?: repository.workspaceRoot
        navigateToDirectory(parent.absolutePath)
        return true
    }

    fun openItem(item: FileItem) {
        if (item.isDirectory) {
            navigateToDirectory(item.path)
        } else {
            viewModelScope.launch {
                preferences.recordRecentOpen(item.relativePath)
                val siblings = if (item.type == FileType.IMAGE) {
                    val parent = item.file.parentFile ?: repository.workspaceRoot
                    repository.listDirectory(parent, latestPrefs.starredRelativePaths, SortOption.NAME_ASC)
                        .filter { it.type == FileType.IMAGE }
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
            preferences.recordRecentOpen(item.relativePath)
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
            val dir = File(_uiState.value.currentDirPath)
            repository.createFolder(dir, name)
                .onSuccess { created ->
                    showFeedback("Created folder \"${created.name}\"")
                    refreshAll()
                }
                .onFailure { err ->
                    showFeedback(err.message ?: "Could not create folder")
                }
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
                .onFailure { err ->
                    showFeedback(err.message ?: "Could not create file")
                }
        }
    }

    fun renameItem(item: FileItem, newName: String) {
        viewModelScope.launch {
            repository.renameFile(item.file, newName)
                .onSuccess { pair ->
                    preferences.remapPaths(listOf(pair))
                    showFeedback("Renamed to \"${pair.second.substringAfterLast('/')}\"")
                    refreshAll()
                }
                .onFailure { err ->
                    showFeedback(err.message ?: "Rename failed")
                }
        }
    }

    fun duplicateItem(item: FileItem) {
        viewModelScope.launch {
            repository.duplicateFile(item.file)
                .onSuccess { copy ->
                    showFeedback("Duplicated as \"${copy.name}\"")
                    refreshAll()
                }
                .onFailure { err ->
                    showFeedback(err.message ?: "Duplicate failed")
                }
        }
    }

    fun moveItemsToFolder(items: List<FileItem>, targetFolderPath: String, targetFolderName: String) {
        if (items.isEmpty()) return
        viewModelScope.launch {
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
            preferences.setStarred(items.map { it.relativePath }, starred = targetState)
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
            val dir = File(_uiState.value.currentDirPath)
            repository.importFromUris(uris, dir)
                .onSuccess { count ->
                    showFeedback("Imported $count file(s)")
                    refreshAll()
                }
                .onFailure { err ->
                    showFeedback(err.message ?: "Import failed")
                }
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
        viewModelScope.launch {
            val state = _uiState.value
            val starred = latestPrefs.starredRelativePaths
            val sort = latestPrefs.sortOption
            val currentDir = File(state.currentDirPath).takeIf { it.exists() && it.isDirectory }
                ?: repository.workspaceRoot

            val dirItems = if (state.isSearchActive && state.searchQuery.isNotBlank()) {
                repository.searchWorkspace(state.searchQuery, starred, sort)
            } else {
                repository.listDirectory(currentDir, starred, sort)
            }

            val allFolders = repository.listAllFolders(starred)
            val allFiles = repository.listAllFiles(starred)
            val recentRank = latestPrefs.recentRelativePaths.withIndex().associate { it.value to it.index }
            val recentOrdered = allFiles.sortedWith(
                compareBy<FileItem> { recentRank[it.relativePath] ?: Int.MAX_VALUE }
                    .thenByDescending { it.lastModified }
            )
            val starredItems = repository.listStarredItems(starred)
            val trash = repository.listTrash()
            val (totalBytes, breakdown) = repository.computeStorageBreakdown()

            val updatedViewing = state.viewingFile?.let { viewing ->
                if (viewing.file.exists()) {
                    allFiles.firstOrNull { it.path == viewing.path } ?: viewing
                } else {
                    null
                }
            }

            _uiState.update {
                it.copy(
                    currentDirPath = currentDir.canonicalPath,
                    canNavigateUp = currentDir.canonicalPath != repository.workspaceRoot.canonicalPath,
                    breadcrumbs = repository.buildBreadcrumbs(currentDir),
                    items = dirItems,
                    allFolders = allFolders,
                    recentFiles = recentOrdered,
                    starredItems = starredItems,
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
