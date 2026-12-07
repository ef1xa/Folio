package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.network.DiscoveredLanHost
import com.example.network.RemoteFileEntry
import com.example.network.SmbServerProfile
import java.util.UUID

@Composable
fun SmbManagerPanel(
    profiles: List<SmbServerProfile>,
    connectedProfile: SmbServerProfile?,
    currentPath: String,
    entries: List<RemoteFileEntry>,
    isBusy: Boolean,
    error: String?,
    isScanningLan: Boolean,
    discoveredHosts: List<DiscoveredLanHost>,
    prefillHost: DiscoveredLanHost?,
    onConsumePrefill: () -> Unit,
    onScanLan: () -> Unit,
    onConfigureFtpForHost: (String) -> Unit,
    onSaveProfile: (SmbServerProfile) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onConnect: (SmbServerProfile) -> Unit,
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
    var editingProfile by remember { mutableStateOf<SmbServerProfile?>(null) }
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
        if (prefillHost != null) {
            editingProfile = SmbServerProfile(
                name = prefillHost.hostName,
                host = prefillHost.ipAddress,
                port = 445,
                shareName = "",
            )
            showProfileDialog = true
            onConsumePrefill()
        }
    }

    BackHandler(enabled = connectedProfile != null) {
        if (currentPath.isNotBlank()) {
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
            SmbShareListView(
                profiles = profiles,
                error = error,
                isBusy = isBusy,
                isScanningLan = isScanningLan,
                discoveredHosts = discoveredHosts,
                onScanLan = onScanLan,
                onSelectDiscoveredSmb = { host ->
                    editingProfile = SmbServerProfile(
                        name = host.hostName,
                        host = host.ipAddress,
                        port = 445,
                        shareName = "",
                    )
                    showProfileDialog = true
                },
                onConfigureFtpForHost = onConfigureFtpForHost,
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
            SmbRemoteBrowserView(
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
        SmbProfileDialog(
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
            title = "New Network Folder",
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
            title = "Rename Network Item",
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
                Text("Permanently delete \"${entry.name}\" from the SMB share? This cannot be undone.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        deletingEntry = null
                        onDeleteEntry(entry)
                    },
                    modifier = Modifier.testTag("smb_confirm_delete_button"),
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
private fun SmbShareListView(
    profiles: List<SmbServerProfile>,
    error: String?,
    isBusy: Boolean,
    isScanningLan: Boolean,
    discoveredHosts: List<DiscoveredLanHost>,
    onScanLan: () -> Unit,
    onSelectDiscoveredSmb: (DiscoveredLanHost) -> Unit,
    onConfigureFtpForHost: (String) -> Unit,
    onAddClick: () -> Unit,
    onConnect: (SmbServerProfile) -> Unit,
    onEdit: (SmbServerProfile) -> Unit,
    onDelete: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header + LAN Auto-Discovery card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.tertiaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Lan,
                                contentDescription = "Microsoft Network",
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Microsoft Network (SMB2 / SMB3)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Browse shared folders on Windows PCs, macOS, Samba, and NAS servers.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilledTonalButton(
                            onClick = onScanLan,
                            enabled = !isScanningLan,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("smb_scan_lan_button"),
                        ) {
                            if (isScanningLan) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(if (isScanningLan) "Scanning LAN..." else "Scan Local Network")
                        }
                        Button(
                            onClick = onAddClick,
                            enabled = !isBusy,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("smb_add_share_button"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Add")
                        }
                    }

                    if (discoveredHosts.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Discovered on Wi-Fi (${discoveredHosts.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            discoveredHosts.forEach { host ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            Icons.Rounded.Computer,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = host.hostName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${host.ipAddress} · ${host.latencyMs} ms",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        if (host.smbOpen) {
                                            TextButton(
                                                onClick = { onSelectDiscoveredSmb(host) },
                                                modifier = Modifier.testTag("discovered_smb_${host.ipAddress}"),
                                            ) {
                                                Text("SMB")
                                            }
                                        }
                                        if (host.ftpOpen) {
                                            TextButton(
                                                onClick = { onConfigureFtpForHost(host.ipAddress) },
                                                modifier = Modifier.testTag("discovered_ftp_${host.ipAddress}"),
                                            ) {
                                                Text("FTP")
                                            }
                                        }
                                    }
                                }
                            }
                        }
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
                            Icons.Rounded.Computer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = "No Saved Windows / SMB Shares",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Scan your local Wi-Fi above or tap \"Add\" to connect to a Windows PC, macOS share, or NAS.",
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
                        .testTag("smb_profile_card_${profile.id}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = profile.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "\\\\${profile.host}\\${profile.shareName}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when {
                                    profile.guest -> "Guest access"
                                    profile.username.isBlank() -> "Anonymous"
                                    profile.domain.isNotBlank() -> "${profile.domain}\\${profile.username}"
                                    else -> "User: ${profile.username}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { onEdit(profile) },
                            modifier = Modifier.testTag("smb_edit_${profile.id}"),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit SMB share")
                        }
                        IconButton(
                            onClick = { onDelete(profile.id) },
                            modifier = Modifier.testTag("smb_delete_${profile.id}"),
                        ) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "Delete SMB share",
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
private fun SmbRemoteBrowserView(
    profile: SmbServerProfile,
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
            title = { Text("Delete ${batch.size} shared item(s)?") },
            text = { Text("Permanently delete ${batch.size} selected item(s) from \\\\${profile.host}\\${profile.shareName}?") },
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

    val segments = remember(currentPath, profile.shareName) {
        val parts = currentPath.trim('\\').split('\\').filter { it.isNotBlank() }
        buildList {
            add(profile.shareName to "")
            var acc = ""
            parts.forEach { seg ->
                acc = if (acc.isEmpty()) seg else "$acc\\$seg"
                add(seg to acc)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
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
                        Icons.Rounded.Computer,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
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
                            text = "\\\\${profile.host}\\${profile.shareName}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onRefresh, enabled = !isBusy, modifier = Modifier.testTag("smb_refresh_button")) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh share")
                    }
                    IconButton(onClick = onUploadClick, enabled = !isBusy, modifier = Modifier.testTag("smb_upload_button")) {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = "Upload files")
                    }
                    IconButton(onClick = onCreateFolderClick, enabled = !isBusy, modifier = Modifier.testTag("smb_mkdir_button")) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = "New SMB folder")
                    }
                    IconButton(onClick = onDisconnect, modifier = Modifier.testTag("smb_disconnect_button")) {
                        Icon(Icons.Rounded.LinkOff, contentDescription = "Disconnect SMB share")
                    }
                }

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
                tagPrefix = "smb",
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
            if (currentPath.isNotBlank()) {
                item(key = "smb_parent_up") {
                    OutlinedCard(
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isBusy, onClick = onNavigateUp)
                            .testTag("smb_parent_dir_row"),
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
                            text = "This shared folder is empty",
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
private fun SmbProfileDialog(
    initial: SmbServerProfile?,
    onDismiss: () -> Unit,
    onSave: (profile: SmbServerProfile, connectNow: Boolean) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var host by remember { mutableStateOf(initial?.host ?: "") }
    var port by remember { mutableStateOf((initial?.port ?: 445).toString()) }
    var shareName by remember { mutableStateOf(initial?.shareName ?: "") }
    var domain by remember { mutableStateOf(initial?.domain ?: "") }
    var guest by remember { mutableStateOf(initial?.guest ?: false) }
    var username by remember { mutableStateOf(initial?.username ?: "") }
    var password by remember { mutableStateOf(initial?.password ?: "") }
    var showPassword by remember { mutableStateOf(false) }
    var initialPath by remember { mutableStateOf(initial?.initialPath ?: "") }

    val canSubmit = host.trim().isNotBlank() && shareName.trim().isNotBlank()

    fun buildProfile(): SmbServerProfile = SmbServerProfile(
        id = initial?.id ?: UUID.randomUUID().toString(),
        name = name.trim().ifBlank { "${host.trim()} (${shareName.trim()})" },
        host = host.trim(),
        port = port.toIntOrNull()?.coerceIn(1, 65535) ?: 445,
        shareName = shareName.trim().trim('\\', '/'),
        domain = domain.trim(),
        guest = guest,
        username = username.trim(),
        password = password,
        initialPath = initialPath.trim(),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial?.shareName.isNullOrBlank()) "Add Windows / SMB Share" else "Edit SMB Share") },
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
                    placeholder = { Text("Office Windows PC") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Host / IP") },
                        placeholder = { Text("192.168.1.25") },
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
                OutlinedTextField(
                    value = shareName,
                    onValueChange = { shareName = it },
                    label = { Text("Share Name (Required)") },
                    placeholder = { Text("Users, Public, Media") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Guest Login", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = guest, onCheckedChange = { guest = it })
                }

                if (!guest) {
                    OutlinedTextField(
                        value = domain,
                        onValueChange = { domain = it },
                        label = { Text("Domain (Optional)") },
                        placeholder = { Text("Leave blank for Windows / Microsoft Account") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Windows Username or Microsoft Email") },
                        placeholder = { Text("name@outlook.com or local user") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Account Password (Not PIN)") },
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
                    Text(
                        text = "Tip: For a Windows PC signed into a Microsoft Account, use your full email and Microsoft account password (not your Windows Hello PIN or 5-letter user folder name).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                OutlinedTextField(
                    value = initialPath,
                    onValueChange = { initialPath = it },
                    label = { Text("Subfolder (Optional)") },
                    placeholder = { Text("Documents\\Shared") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { onSave(buildProfile(), false) },
                    enabled = canSubmit,
                    modifier = Modifier.testTag("smb_dialog_save_button"),
                ) {
                    Text("Save")
                }
                Button(
                    onClick = { onSave(buildProfile(), true) },
                    enabled = canSubmit,
                    modifier = Modifier.testTag("smb_dialog_connect_button"),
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
