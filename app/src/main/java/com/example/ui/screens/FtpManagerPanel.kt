package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.formatFileSize
import com.example.network.FtpProtocolMode
import com.example.network.FtpServerProfile
import com.example.network.RemoteFileEntry
import com.example.ui.components.fileTypeAccent
import com.example.ui.components.fileTypeIcon
import java.util.UUID

@Composable
fun FtpManagerPanel(
    profiles: List<FtpServerProfile>,
    connectedProfile: FtpServerProfile?,
    currentPath: String,
    entries: List<RemoteFileEntry>,
    isBusy: Boolean,
    error: String?,
    prefillHost: String?,
    onConsumePrefill: () -> Unit,
    onSaveProfile: (FtpServerProfile) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onConnect: (FtpServerProfile) -> Unit,
    onDisconnect: () -> Unit,
    onNavigate: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onDownload: (RemoteFileEntry) -> Unit,
    onUploadUris: (List<Uri>) -> Unit,
    onCreateFolder: (String) -> Unit,
    onRename: (RemoteFileEntry, String) -> Unit,
    onDeleteEntry: (RemoteFileEntry) -> Unit,
    modifier: Modifier = Modifier,
    onDownloadMultiple: (List<RemoteFileEntry>) -> Unit = { list -> list.firstOrNull { !it.isDirectory }?.let(onDownload) },
    onDeleteMultiple: (List<RemoteFileEntry>) -> Unit = { list -> list.forEach(onDeleteEntry) },
) {
    var editingProfile by remember { mutableStateOf<FtpServerProfile?>(null) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var renamingEntry by remember { mutableStateOf<RemoteFileEntry?>(null) }
    var deletingEntry by remember { mutableStateOf<RemoteFileEntry?>(null) }

    val uploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) onUploadUris(uris)
        },
    )

    LaunchedEffect(prefillHost) {
        if (!prefillHost.isNullOrBlank()) {
            editingProfile = FtpServerProfile(
                name = "FTP ($prefillHost)",
                host = prefillHost,
                port = 21,
                protocol = FtpProtocolMode.FTP,
                anonymous = false,
            )
            showProfileDialog = true
            onConsumePrefill()
        }
    }

    BackHandler(enabled = connectedProfile != null) {
        if (currentPath != "/" && currentPath.isNotBlank()) {
            onNavigateUp()
        } else {
            onDisconnect()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 760.dp),
    ) {
        if (isBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (connectedProfile == null) {
            FtpServerListView(
                profiles = profiles,
                error = error,
                isBusy = isBusy,
                onAddClick = {
                    editingProfile = null
                    showProfileDialog = true
                },
                onConnect = onConnect,
                onEdit = { profile ->
                    editingProfile = profile
                    showProfileDialog = true
                },
                onDelete = onDeleteProfile,
            )
        } else {
            FtpRemoteBrowserView(
                profile = connectedProfile,
                currentPath = currentPath,
                entries = entries,
                error = error,
                isBusy = isBusy,
                onDisconnect = onDisconnect,
                onRefresh = onRefresh,
                onNavigate = onNavigate,
                onNavigateUp = onNavigateUp,
                onUploadClick = { uploadLauncher.launch(arrayOf("*/*")) },
                onCreateFolderClick = { showCreateFolderDialog = true },
                onDownload = onDownload,
                onDownloadMultiple = onDownloadMultiple,
                onRenameClick = { renamingEntry = it },
                onDeleteClick = { deletingEntry = it },
                onDeleteMultiple = onDeleteMultiple,
            )
        }
    }

    if (showProfileDialog) {
        FtpProfileDialog(
            initial = editingProfile,
            onDismiss = {
                showProfileDialog = false
                editingProfile = null
            },
            onSave = { profile, connectNow ->
                onSaveProfile(profile)
                showProfileDialog = false
                editingProfile = null
                if (connectNow) onConnect(profile)
            },
        )
    }

    if (showCreateFolderDialog) {
        RemoteNamePromptDialog(
            title = "New FTP Folder",
            label = "Folder name",
            initialValue = "",
            confirmLabel = "Create",
            onDismiss = { showCreateFolderDialog = false },
            onConfirm = { name ->
                showCreateFolderDialog = false
                onCreateFolder(name)
            },
        )
    }

    renamingEntry?.let { entry ->
        RemoteNamePromptDialog(
            title = "Rename Remote Item",
            label = "New name",
            initialValue = entry.name,
            confirmLabel = "Rename",
            onDismiss = { renamingEntry = null },
            onConfirm = { newName ->
                renamingEntry = null
                onRename(entry, newName)
            },
        )
    }

    deletingEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { deletingEntry = null },
            title = { Text("Delete Remote ${if (entry.isDirectory) "Folder" else "File"}?") },
            text = {
                Text("Permanently delete \"${entry.name}\" from the FTP server? This cannot be undone.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        deletingEntry = null
                        onDeleteEntry(entry)
                    },
                    modifier = Modifier.testTag("ftp_confirm_delete_button"),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingEntry = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun FtpServerListView(
    profiles: List<FtpServerProfile>,
    error: String?,
    isBusy: Boolean,
    onAddClick: () -> Unit,
    onConnect: (FtpServerProfile) -> Unit,
    onEdit: (FtpServerProfile) -> Unit,
    onDelete: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Dns,
                            contentDescription = "FTP Manager",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "FTP / FTPS Manager",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Connect to standard FTP or encrypted FTPS servers to browse, upload & download files.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (error != null) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        item {
            Button(
                onClick = onAddClick,
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("ftp_add_server_button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Add FTP / FTPS Server")
            }
        }

        if (profiles.isEmpty()) {
            item {
                OutlinedCard(
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = "No Saved FTP Servers",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Tap \"Add FTP / FTPS Server\" to connect to a NAS, router USB drive, or remote host.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(profiles, key = { it.id }) { profile ->
                OutlinedCard(
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isBusy) { onConnect(profile) }
                        .testTag("ftp_profile_card_${profile.id}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = profile.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(6.dp),
                                ) {
                                    Text(
                                        text = when (profile.protocol) {
                                            FtpProtocolMode.FTP -> "FTP"
                                            FtpProtocolMode.FTPS_EXPLICIT -> "FTPS"
                                            FtpProtocolMode.FTPS_IMPLICIT -> "FTPS-I"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                text = "${profile.host}:${profile.port}${profile.initialPath.ifBlank { "/" }}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (profile.anonymous) "Anonymous login" else "User: ${profile.username.ifBlank { "anonymous" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { onEdit(profile) },
                            modifier = Modifier.testTag("ftp_edit_${profile.id}"),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit FTP server")
                        }
                        IconButton(
                            onClick = { onDelete(profile.id) },
                            modifier = Modifier.testTag("ftp_delete_${profile.id}"),
                        ) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "Delete FTP server",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FtpRemoteBrowserView(
    profile: FtpServerProfile,
    currentPath: String,
    entries: List<RemoteFileEntry>,
    error: String?,
    isBusy: Boolean,
    onDisconnect: () -> Unit,
    onRefresh: () -> Unit,
    onNavigate: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onUploadClick: () -> Unit,
    onCreateFolderClick: () -> Unit,
    onDownload: (RemoteFileEntry) -> Unit,
    onDownloadMultiple: (List<RemoteFileEntry>) -> Unit,
    onRenameClick: (RemoteFileEntry) -> Unit,
    onDeleteClick: (RemoteFileEntry) -> Unit,
    onDeleteMultiple: (List<RemoteFileEntry>) -> Unit,
) {
    var selectedPaths by remember(currentPath) { mutableStateOf<Set<String>>(emptySet()) }
    var pendingBatchDelete by remember { mutableStateOf<List<RemoteFileEntry>?>(null) }

    LaunchedEffect(entries) {
        val valid = entries.mapTo(HashSet()) { it.fullPath }
        val pruned = selectedPaths.filterTo(HashSet()) { it in valid }
        if (pruned.size != selectedPaths.size) {
            selectedPaths = pruned
        }
    }

    val isMultiSelectMode = selectedPaths.isNotEmpty()
    val selectedEntries = remember(entries, selectedPaths) {
        entries.filter { it.fullPath in selectedPaths }
    }
    BackHandler(enabled = isMultiSelectMode) {
        selectedPaths = emptySet()
    }

    pendingBatchDelete?.let { batch ->
        AlertDialog(
            onDismissRequest = { pendingBatchDelete = null },
            title = { Text("Delete ${batch.size} remote item(s)?") },
            text = { Text("Permanently delete ${batch.size} selected item(s) from \"${profile.name}\"?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingBatchDelete = null
                        selectedPaths = emptySet()
                        onDeleteMultiple(batch)
                    },
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingBatchDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    val segments = remember(currentPath) {
        val parts = currentPath.trim('/').split('/').filter { it.isNotBlank() }
        buildList {
            add("/" to "/")
            var acc = ""
            parts.forEach { seg ->
                acc = "$acc/$seg"
                add(seg to acc)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Connected header card
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.CloudDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${profile.host}:${profile.port}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onRefresh, enabled = !isBusy, modifier = Modifier.testTag("ftp_refresh_button")) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh folder")
                    }
                    IconButton(onClick = onUploadClick, enabled = !isBusy, modifier = Modifier.testTag("ftp_upload_button")) {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = "Upload files")
                    }
                    IconButton(onClick = onCreateFolderClick, enabled = !isBusy, modifier = Modifier.testTag("ftp_mkdir_button")) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = "New remote folder")
                    }
                    IconButton(onClick = onDisconnect, modifier = Modifier.testTag("ftp_disconnect_button")) {
                        Icon(Icons.Rounded.LinkOff, contentDescription = "Disconnect FTP")
                    }
                }

                // Breadcrumb bar
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(segments, key = { it.second }) { (label, fullPath) ->
                        AssistChip(
                            onClick = { onNavigate(fullPath) },
                            label = { Text(label, maxLines = 1) },
                        )
                    }
                }
            }
        }

        if (isMultiSelectMode) {
            RemoteSelectionActionBar(
                selectedCount = selectedEntries.size,
                hasDownloadableFiles = selectedEntries.any { !it.isDirectory },
                enabled = !isBusy,
                onClearSelection = { selectedPaths = emptySet() },
                onSelectAll = {
                    selectedPaths = if (selectedPaths.size == entries.size) {
                        emptySet()
                    } else {
                        entries.mapTo(HashSet()) { it.fullPath }
                    }
                },
                onDownloadSelected = {
                    val files = selectedEntries.filterNot { it.isDirectory }
                    selectedPaths = emptySet()
                    if (files.isNotEmpty()) onDownloadMultiple(files)
                },
                onDeleteSelected = { pendingBatchDelete = selectedEntries },
                tagPrefix = "ftp",
            )
        }

        if (error != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (currentPath != "/" && currentPath.isNotBlank()) {
                item(key = "ftp_parent_up") {
                    OutlinedCard(
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isBusy, onClick = onNavigateUp)
                            .testTag("ftp_parent_dir_row"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Parent folder")
                            Text(".. (Parent folder)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            if (entries.isEmpty() && !isBusy) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "This remote folder is empty",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(entries, key = { it.fullPath }) { entry ->
                    val isSelected = entry.fullPath in selectedPaths
                    RemoteFileEntryRow(
                        entry = entry,
                        enabled = !isBusy,
                        isSelected = isSelected,
                        isMultiSelectMode = isMultiSelectMode,
                        onToggleSelect = {
                            selectedPaths = if (isSelected) {
                                selectedPaths - entry.fullPath
                            } else {
                                selectedPaths + entry.fullPath
                            }
                        },
                        onOpen = {
                            if (entry.isDirectory) onNavigate(entry.fullPath) else onDownload(entry)
                        },
                        onDownload = { onDownload(entry) },
                        onRename = { onRenameClick(entry) },
                        onDelete = { onDeleteClick(entry) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun RemoteSelectionActionBar(
    selectedCount: Int,
    hasDownloadableFiles: Boolean,
    enabled: Boolean,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onDownloadSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    tagPrefix: String,
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${tagPrefix}_multiselect_bar"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onClearSelection,
                modifier = Modifier.testTag("${tagPrefix}_clear_selection"),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
            }
            Text(
                text = "$selectedCount selected",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(
                onClick = onSelectAll,
                enabled = enabled,
                modifier = Modifier.testTag("${tagPrefix}_select_all"),
            ) {
                Icon(Icons.Rounded.SelectAll, contentDescription = "Select all remote items")
            }
            if (hasDownloadableFiles) {
                IconButton(
                    onClick = onDownloadSelected,
                    enabled = enabled,
                    modifier = Modifier.testTag("${tagPrefix}_download_selected"),
                ) {
                    Icon(
                        Icons.Rounded.Download,
                        contentDescription = "Download selected files",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            IconButton(
                onClick = onDeleteSelected,
                enabled = enabled,
                modifier = Modifier.testTag("${tagPrefix}_delete_selected"),
            ) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = "Delete selected items",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RemoteFileEntryRow(
    entry: RemoteFileEntry,
    enabled: Boolean,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    isSelected: Boolean = false,
    isMultiSelectMode: Boolean = false,
    onToggleSelect: () -> Unit = {},
) {
    var showMenu by remember { mutableStateOf(false) }
    val accent = fileTypeAccent(entry.type)
    val haptics = LocalHapticFeedback.current
    val cardBg by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        label = "remote_row_bg",
    )
    val badgeBg by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else accent.copy(alpha = 0.14f),
        label = "remote_badge_bg",
    )
    val badgeScale by animateFloatAsState(
        targetValue = if (isSelected) 1.06f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "remote_badge_scale",
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                enabled = enabled,
                onClick = {
                    if (isMultiSelectMode) onToggleSelect() else onOpen()
                },
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleSelect()
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .clickable(
                        enabled = enabled,
                        onClickLabel = if (isSelected) "Deselect ${entry.name}" else "Select ${entry.name}",
                    ) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleSelect()
                    }
                    .testTag("remote_icon_select_${entry.name}"),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .scale(badgeScale)
                        .clip(RoundedCornerShape(12.dp))
                        .background(badgeBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isSelected) Icons.Rounded.CheckCircle else fileTypeIcon(entry.type),
                        contentDescription = if (isSelected) "Selected" else entry.type.label,
                        tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (entry.isDirectory) {
                        "Folder"
                    } else {
                        buildString {
                            append(formatFileSize(entry.sizeBytes))
                            if (entry.permissions.isNotBlank()) {
                                append(" · ${entry.permissions}")
                            }
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Item options")
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                ) {
                    if (!entry.isDirectory) {
                        DropdownMenuItem(
                            text = { Text("Download to Phone") },
                            leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                onDownload()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        },
                        onClick = {
                            showMenu = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FtpProfileDialog(
    initial: FtpServerProfile?,
    onDismiss: () -> Unit,
    onSave: (profile: FtpServerProfile, connectNow: Boolean) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var host by remember { mutableStateOf(initial?.host ?: "") }
    var protocol by remember { mutableStateOf(initial?.protocol ?: FtpProtocolMode.FTP) }
    var port by remember { mutableStateOf((initial?.port ?: protocol.defaultPort).toString()) }
    var anonymous by remember { mutableStateOf(initial?.anonymous ?: false) }
    var username by remember { mutableStateOf(initial?.username ?: "") }
    var password by remember { mutableStateOf(initial?.password ?: "") }
    var showPassword by remember { mutableStateOf(false) }
    var passiveMode by remember { mutableStateOf(initial?.passiveMode ?: true) }
    var initialPath by remember { mutableStateOf(initial?.initialPath ?: "/") }

    val canSubmit = host.trim().isNotBlank()

    fun buildProfile(): FtpServerProfile = FtpServerProfile(
        id = initial?.id ?: UUID.randomUUID().toString(),
        name = name.trim().ifBlank { host.trim() },
        host = host.trim(),
        port = port.toIntOrNull()?.coerceIn(1, 65535) ?: protocol.defaultPort,
        protocol = protocol,
        anonymous = anonymous,
        username = username.trim(),
        password = password,
        passiveMode = passiveMode,
        initialPath = initialPath.trim().ifBlank { "/" },
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add FTP / FTPS Server" else "Edit FTP Server") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name") },
                    placeholder = { Text("Home NAS") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Host / IP") },
                        placeholder = { Text("192.168.1.10") },
                        singleLine = true,
                        modifier = Modifier.weight(2f),
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }

                Text("Protocol", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(FtpProtocolMode.entries) { mode ->
                        FilterChip(
                            selected = protocol == mode,
                            onClick = {
                                protocol = mode
                                port = mode.defaultPort.toString()
                            },
                            label = { Text(mode.label) },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Anonymous Login", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = anonymous, onCheckedChange = { anonymous = it })
                }

                if (!anonymous) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle password visibility",
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                OutlinedTextField(
                    value = initialPath,
                    onValueChange = { initialPath = it },
                    label = { Text("Initial Folder Path") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Passive Mode (PASV)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = passiveMode, onCheckedChange = { passiveMode = it })
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { onSave(buildProfile(), false) },
                    enabled = canSubmit,
                    modifier = Modifier.testTag("ftp_dialog_save_button"),
                ) {
                    Text("Save")
                }
                Button(
                    onClick = { onSave(buildProfile(), true) },
                    enabled = canSubmit,
                    modifier = Modifier.testTag("ftp_dialog_connect_button"),
                ) {
                    Text("Connect")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
internal fun RemoteNamePromptDialog(
    title: String,
    label: String,
    initialValue: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(value.trim()) },
                enabled = value.trim().isNotBlank(),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
