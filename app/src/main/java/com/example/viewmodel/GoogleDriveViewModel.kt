package com.example.viewmodel

import android.app.Application
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppLogCategory
import com.example.data.AppLogger
import com.example.model.FileItem
import com.example.model.inferMimeTypeFromName
import com.example.network.GoogleDriveAccount
import com.example.network.GoogleDriveClient
import com.example.network.GoogleDriveFolderCrumb
import com.example.network.GoogleDriveItem
import com.example.network.GoogleDriveUploadProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class GoogleDriveUiState(
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false,
    val account: GoogleDriveAccount? = null,
    val breadcrumbs: List<GoogleDriveFolderCrumb> = listOf(GoogleDriveFolderCrumb("root", "My Drive")),
    val items: List<GoogleDriveItem> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    // Upload picker / active upload state
    val uploadProgress: GoogleDriveUploadProgress? = null,
    val pickerBreadcrumbs: List<GoogleDriveFolderCrumb> = listOf(GoogleDriveFolderCrumb("root", "My Drive")),
    val pickerFolders: List<GoogleDriveItem> = emptyList(),
    val isPickerLoading: Boolean = false,
    val pickerError: String? = null,
    // Cross-tab signals
    val feedbackMessage: Pair<Long, String>? = null,
    val localFilesChangedNonce: Long = 0L,
) {
    val currentFolderId: String get() = breadcrumbs.lastOrNull()?.id ?: "root"
    val currentFolderName: String get() = breadcrumbs.lastOrNull()?.name ?: "My Drive"
    val pickerFolderId: String get() = pickerBreadcrumbs.lastOrNull()?.id ?: "root"
    val pickerFolderName: String get() = pickerBreadcrumbs.lastOrNull()?.name ?: "My Drive"
}

class GoogleDriveViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val appLogger = AppLogger.getInstance(appContext)
    private val driveClient = GoogleDriveClient()

    // Kept strictly in memory (never written to disk or logs)
    @Volatile
    private var accessToken: String? = null

    private var uploadJob: Job? = null
    private val uploadCancelled = AtomicBoolean(false)

    private val _uiState = MutableStateFlow(GoogleDriveUiState())
    val uiState: StateFlow<GoogleDriveUiState> = _uiState.asStateFlow()

    fun setConnecting(connecting: Boolean) {
        _uiState.update { it.copy(isConnecting = connecting, error = if (connecting) null else it.error) }
    }

    fun onAuthorizationError(message: String) {
        appLogger.logError(AppLogCategory.DRIVE, "OAuth sign-in error: $message")
        _uiState.update { it.copy(isConnecting = false, error = message) }
        emitFeedback(message)
    }

    fun onAccessTokenObtained(token: String) {
        accessToken = token
        appLogger.log(AppLogCategory.DRIVE, "OAuth token acquired; fetching Google Drive account info")
        viewModelScope.launch {
            _uiState.update { it.copy(isConnecting = true, error = null) }
            val accountRes = driveClient.fetchAccountInfo(token)
            accountRes.onSuccess { account ->
                appLogger.log(AppLogCategory.DRIVE, "Connected Google Drive account (${account.email.ifBlank { account.displayName }})")
                _uiState.update {
                    it.copy(
                        isConnected = true,
                        isConnecting = false,
                        account = account,
                        breadcrumbs = listOf(GoogleDriveFolderCrumb("root", "My Drive")),
                        pickerBreadcrumbs = listOf(GoogleDriveFolderCrumb("root", "My Drive")),
                        error = null,
                    )
                }
                emitFeedback("Connected Google Drive (${account.email.ifBlank { account.displayName }})")
                loadFolder("root")
                loadPickerFolders("root")
            }.onFailure { err ->
                if (err is GoogleDriveClient.DriveAuthExpiredException) {
                    accessToken = null
                }
                val msg = err.message ?: "Failed to connect Google Drive"
                appLogger.logError(AppLogCategory.DRIVE, "Failed fetching Drive account info", err)
                _uiState.update { it.copy(isConnecting = false, error = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun disconnect() {
        cancelUpload()
        accessToken = null
        appLogger.log(AppLogCategory.DRIVE, "Disconnected Google Drive")
        _uiState.update {
            GoogleDriveUiState(
                feedbackMessage = System.nanoTime() to "Disconnected Google Drive",
            )
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    private fun emitFeedback(message: String) {
        _uiState.update { it.copy(feedbackMessage = System.nanoTime() to message) }
    }

    private fun handleAuthFailure(err: Throwable) {
        if (err is GoogleDriveClient.DriveAuthExpiredException) {
            accessToken = null
            _uiState.update {
                it.copy(
                    isConnected = false,
                    isLoading = false,
                    isPickerLoading = false,
                    uploadProgress = null,
                    error = err.message,
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // DRIVE BROWSER (Network -> Drive panel)
    // -------------------------------------------------------------------------

    fun refreshCurrentFolder() {
        loadFolder(_uiState.value.currentFolderId)
    }

    fun openFolder(item: GoogleDriveItem) {
        if (!item.isDirectory) return
        _uiState.update { st ->
            st.copy(breadcrumbs = st.breadcrumbs + GoogleDriveFolderCrumb(item.id, item.name))
        }
        loadFolder(item.id)
    }

    fun navigateToBreadcrumb(crumb: GoogleDriveFolderCrumb) {
        val current = _uiState.value.breadcrumbs
        val idx = current.indexOfFirst { it.id == crumb.id }
        if (idx >= 0) {
            _uiState.update { it.copy(breadcrumbs = current.take(idx + 1)) }
            loadFolder(crumb.id)
        }
    }

    fun navigateUp(): Boolean {
        val current = _uiState.value.breadcrumbs
        if (current.size <= 1) return false
        val trimmed = current.dropLast(1)
        _uiState.update { it.copy(breadcrumbs = trimmed) }
        loadFolder(trimmed.last().id)
        return true
    }

    private fun loadFolder(folderId: String) {
        val token = accessToken ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            driveClient.listFolder(token, folderId, foldersOnly = false).onSuccess { list ->
                _uiState.update { it.copy(items = list, isLoading = false, error = null) }
            }.onFailure { err ->
                handleAuthFailure(err)
                val msg = err.message ?: "Failed to load Drive folder"
                _uiState.update { it.copy(isLoading = false, error = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun createFolderInBrowser(name: String) {
        val token = accessToken ?: return
        val parentId = _uiState.value.currentFolderId
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            driveClient.createFolder(token, parentId, name).onSuccess { created ->
                emitFeedback("Created Drive folder \"${created.name}\"")
                loadFolder(parentId)
            }.onFailure { err ->
                handleAuthFailure(err)
                val msg = err.message ?: "Could not create folder"
                _uiState.update { it.copy(isLoading = false, error = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun downloadDriveFile(item: GoogleDriveItem) {
        val token = accessToken ?: return
        if (item.isDirectory) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val destDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "Folio Downloads",
            )
            driveClient.downloadFile(token, item, destDir).onSuccess { saved ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        localFilesChangedNonce = System.nanoTime(),
                    )
                }
                emitFeedback("Downloaded \"${saved.name}\" to Folio Downloads")
            }.onFailure { err ->
                handleAuthFailure(err)
                val msg = err.message ?: "Download failed"
                _uiState.update { it.copy(isLoading = false, error = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun renameDriveItem(item: GoogleDriveItem, newName: String) {
        val token = accessToken ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            driveClient.renameItem(token, item.id, newName).onSuccess {
                emitFeedback("Renamed to \"${newName.trim()}\"")
                loadFolder(_uiState.value.currentFolderId)
            }.onFailure { err ->
                handleAuthFailure(err)
                val msg = err.message ?: "Rename failed"
                _uiState.update { it.copy(isLoading = false, error = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun trashDriveItem(item: GoogleDriveItem) {
        val token = accessToken ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            driveClient.trashItem(token, item.id).onSuccess {
                emitFeedback("Moved \"${item.name}\" to Google Drive Trash")
                loadFolder(_uiState.value.currentFolderId)
            }.onFailure { err ->
                handleAuthFailure(err)
                val msg = err.message ?: "Delete failed"
                _uiState.update { it.copy(isLoading = false, error = msg) }
                emitFeedback(msg)
            }
        }
    }

    fun uploadPickedUrisToCurrentFolder(uris: List<Uri>) {
        val token = accessToken ?: return
        if (uris.isEmpty()) return
        val destId = _uiState.value.currentFolderId
        val destName = _uiState.value.currentFolderName

        uploadJob?.cancel()
        uploadCancelled.set(false)
        uploadJob = viewModelScope.launch {
            var completed = 0
            var totalBytesUploaded = 0L
            var lastError: String? = null

            for (uri in uris) {
                if (uploadCancelled.get()) break
                val (name, size) = withContext(Dispatchers.IO) { resolveUriMetadata(uri) }
                _uiState.update {
                    it.copy(
                        uploadProgress = GoogleDriveUploadProgress(
                            currentItemName = name,
                            completedFiles = completed,
                            totalFiles = uris.size,
                            createdFolders = 0,
                            bytesUploaded = totalBytesUploaded,
                            totalBytes = size.coerceAtLeast(0L),
                            destinationName = destName,
                        )
                    )
                }
                val res = driveClient.uploadFileResumable(
                    accessToken = token,
                    parentId = destId,
                    fileName = name,
                    mimeType = inferMimeTypeFromName(name),
                    totalBytes = size,
                    openStream = {
                        appContext.contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException("Could not open $name")
                    },
                    onBytesDelta = { delta ->
                        totalBytesUploaded += delta
                        _uiState.update { st ->
                            st.copy(
                                uploadProgress = st.uploadProgress?.copy(bytesUploaded = totalBytesUploaded)
                            )
                        }
                    },
                    isCancelled = { uploadCancelled.get() },
                )
                res.onSuccess { completed++ }.onFailure { err ->
                    handleAuthFailure(err)
                    lastError = err.message
                }
            }

            _uiState.update { it.copy(uploadProgress = null) }
            if (completed > 0) {
                emitFeedback("Uploaded $completed file${if (completed == 1) "" else "s"} to Google Drive")
                loadFolder(destId)
                refreshAccountQuota(token)
            } else if (lastError != null) {
                emitFeedback(lastError)
            }
        }
    }

    // -------------------------------------------------------------------------
    // DESTINATION FOLDER PICKER + RECURSIVE SEND TO GOOGLE DRIVE
    // -------------------------------------------------------------------------

    fun resetPickerToRoot() {
        _uiState.update {
            it.copy(
                pickerBreadcrumbs = listOf(GoogleDriveFolderCrumb("root", "My Drive")),
                pickerError = null,
            )
        }
        if (accessToken != null) {
            loadPickerFolders("root")
        }
    }

    fun openPickerFolder(folder: GoogleDriveItem) {
        if (!folder.isDirectory) return
        _uiState.update { st ->
            st.copy(pickerBreadcrumbs = st.pickerBreadcrumbs + GoogleDriveFolderCrumb(folder.id, folder.name))
        }
        loadPickerFolders(folder.id)
    }

    fun navigatePickerBreadcrumb(crumb: GoogleDriveFolderCrumb) {
        val current = _uiState.value.pickerBreadcrumbs
        val idx = current.indexOfFirst { it.id == crumb.id }
        if (idx >= 0) {
            _uiState.update { it.copy(pickerBreadcrumbs = current.take(idx + 1)) }
            loadPickerFolders(crumb.id)
        }
    }

    fun createFolderInPicker(name: String) {
        val token = accessToken ?: return
        val parentId = _uiState.value.pickerFolderId
        viewModelScope.launch {
            _uiState.update { it.copy(isPickerLoading = true, pickerError = null) }
            driveClient.createFolder(token, parentId, name).onSuccess { created ->
                emitFeedback("Created folder \"${created.name}\" in Drive")
                loadPickerFolders(parentId)
                if (_uiState.value.currentFolderId == parentId) {
                    loadFolder(parentId)
                }
            }.onFailure { err ->
                handleAuthFailure(err)
                _uiState.update { it.copy(isPickerLoading = false, pickerError = err.message) }
            }
        }
    }

    private fun loadPickerFolders(folderId: String) {
        val token = accessToken ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isPickerLoading = true, pickerError = null) }
            driveClient.listFolder(token, folderId, foldersOnly = true).onSuccess { folders ->
                _uiState.update { it.copy(pickerFolders = folders, isPickerLoading = false, pickerError = null) }
            }.onFailure { err ->
                handleAuthFailure(err)
                _uiState.update {
                    it.copy(isPickerLoading = false, pickerError = err.message ?: "Failed to load Drive folders")
                }
            }
        }
    }

    fun sendLocalItemsToDrive(
        items: List<FileItem>,
        destinationFolderId: String,
        destinationFolderName: String,
        onFinished: () -> Unit,
    ) {
        val token = accessToken
        if (token == null) {
            emitFeedback("Connect Google Drive first to upload files")
            return
        }
        val localFiles = items
            .filterNot { it.isSafUri }
            .map { it.file }
            .filter { it.exists() }
        if (localFiles.isEmpty()) {
            emitFeedback("Selected items cannot be read directly from local storage")
            return
        }

        uploadJob?.cancel()
        uploadCancelled.set(false)
        uploadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    uploadProgress = GoogleDriveUploadProgress(
                        currentItemName = "Preparing files…",
                        completedFiles = 0,
                        totalFiles = localFiles.size,
                        createdFolders = 0,
                        bytesUploaded = 0L,
                        totalBytes = 0L,
                        destinationName = destinationFolderName,
                    )
                )
            }

            val result = driveClient.uploadLocalFilesRecursively(
                accessToken = token,
                destinationFolderId = destinationFolderId,
                destinationName = destinationFolderName,
                localTargets = localFiles,
                onProgress = { progress ->
                    _uiState.update { it.copy(uploadProgress = progress) }
                },
                isCancelled = { uploadCancelled.get() },
            )

            _uiState.update { it.copy(uploadProgress = null) }
            result.onSuccess { summary ->
                val msg = when {
                    summary.cancelled -> "Upload cancelled (${summary.uploadedFiles} files sent)"
                    summary.createdFolders > 0 && summary.uploadedFiles > 0 ->
                        "Sent ${summary.createdFolders} folder${if (summary.createdFolders == 1) "" else "s"} & ${summary.uploadedFiles} file${if (summary.uploadedFiles == 1) "" else "s"} to $destinationFolderName"
                    summary.createdFolders > 0 ->
                        "Created ${summary.createdFolders} folder${if (summary.createdFolders == 1) "" else "s"} in $destinationFolderName"
                    else ->
                        "Sent ${summary.uploadedFiles} file${if (summary.uploadedFiles == 1) "" else "s"} to $destinationFolderName"
                }
                appLogger.log(AppLogCategory.DRIVE, msg)
                emitFeedback(msg)
                loadFolder(_uiState.value.currentFolderId)
                refreshAccountQuota(token)
                onFinished()
            }.onFailure { err ->
                handleAuthFailure(err)
                appLogger.logError(AppLogCategory.DRIVE, "Google Drive upload failed", err)
                emitFeedback(err.message ?: "Google Drive upload failed")
            }
        }
    }

    fun cancelUpload() {
        uploadCancelled.set(true)
        uploadJob?.cancel()
        uploadJob = null
        _uiState.update { it.copy(uploadProgress = null) }
    }

    private fun refreshAccountQuota(token: String) {
        viewModelScope.launch {
            driveClient.fetchAccountInfo(token).onSuccess { account ->
                _uiState.update { it.copy(account = account) }
            }
        }
    }

    private fun resolveUriMetadata(uri: Uri): Pair<String, Long> {
        var name: String? = null
        var size = -1L
        runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    name = cursor.getString(0)
                    if (!cursor.isNull(1)) size = cursor.getLong(1)
                }
            }
        }
        val safeName = name?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "upload_${System.currentTimeMillis()}" }
            ?: "upload_${System.currentTimeMillis()}"
        return safeName to size
    }

    override fun onCleared() {
        super.onCleared()
        cancelUpload()
        accessToken = null
    }
}
