package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AddToDrive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.FileType
import com.example.model.formatFileSize
import com.example.network.DriveDiskEntry
import com.example.network.DriveSection
import com.example.network.DriveSortOption
import com.example.network.GoogleDriveAuthManager
import com.example.ui.components.fileTypeAccent
import com.example.ui.components.fileTypeIcon
import com.example.viewmodel.DriveTransferDirection
import com.example.viewmodel.DriveTransferRecord
import com.example.viewmodel.GoogleDriveUiState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GoogleDrivePanel(
    state: GoogleDriveUiState,
    currentBrowsedPath: String,
    onRefreshStatus: () -> Unit,
    onConnectDisk: () -> Unit,
    onConsumePendingConsent: () -> Unit,
    onConsentResult: (Intent?) -> Unit,
    onDisconnectDisk: () -> Unit,
    onRefreshFolder: () -> Unit,
    onSelectSection: (DriveSection) -> Unit,
    onOpenFolder: (DriveDiskEntry) -> Unit,
    onNavigateBreadcrumb: (Int) -> Unit,
    onNavigateUp: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectSortOption: (DriveSortOption) -> Unit,
    onCreateFolder: (String) -> Unit,
    onUploadPickedUrisToDisk: (List<Uri>) -> Unit,
    onToggleEntrySelect: (String) -> Unit,
    onCopyEntry: (DriveDiskEntry) -> Unit,
    onCutEntry: (DriveDiskEntry) -> Unit,
    onDownloadEntry: (DriveDiskEntry) -> Unit,
    onMoveEntryToLocal: (DriveDiskEntry) -> Unit,
    onOpenEntryInViewer: (DriveDiskEntry) -> Unit,
    onRenameEntry: (DriveDiskEntry, String) -> Unit,
    onToggleStar: (DriveDiskEntry) -> Unit,
    onTrashEntry: (DriveDiskEntry) -> Unit,
    onRestoreEntry: (DriveDiskEntry) -> Unit,
    onDeleteEntryPermanently: (DriveDiskEntry) -> Unit,
    onOpenDriveApp: () -> Unit,
    onSendPickedUris: (List<Uri>) -> Unit,
    onSendCurrentFolderAsZip: (File) -> Unit,
    onSendCurrentFolderFiles: (File) -> Unit,
    onImportFromDrive: (List<Uri>) -> Unit,
    onClearRecent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) {
        onRefreshStatus()
    }

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
        onResult = { activityResult ->
            onConsentResult(activityResult.data)
        },
    )

    LaunchedEffect(state.pendingConsentRequest) {
        val req = state.pendingConsentRequest ?: return@LaunchedEffect
        onConsumePendingConsent()
        consentLauncher.launch(req)
    }

    val currentFolder = remember(currentBrowsedPath) { File(currentBrowsedPath) }
    val isStorageRoot = remember(currentBrowsedPath) {
        val normalized = currentBrowsedPath.trimEnd('/')
        normalized == "/storage/emulated/0" || normalized == "/sdcard" || normalized == "/storage"
    }
    val localFolderLabel = remember(currentBrowsedPath, isStorageRoot) {
        if (isStorageRoot) "Internal Storage" else currentFolder.name.ifBlank { "Internal Storage" }
    }

    val uploadToDiskLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) onUploadPickedUrisToDisk(uris)
        },
    )

    val sendViaAppLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) onSendPickedUris(uris)
        },
    )

    val importViaSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) onImportFromDrive(uris)
        },
    )

    var optionsEntry by remember { mutableStateOf<DriveDiskEntry?>(null) }
    var renameEntry by remember { mutableStateOf<DriveDiskEntry?>(null) }
    var deleteConfirmEntry by remember { mutableStateOf<DriveDiskEntry?>(null) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 780.dp),
    ) {
        if (state.isConnecting || state.isLoadingList) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (!state.isConnected) {
            DisconnectedDriveDiskView(
                state = state,
                localFolderLabel = localFolderLabel,
                currentFolder = currentFolder,
                onConnectDisk = onConnectDisk,
                onOpenDriveApp = onOpenDriveApp,
                onPickSendViaApp = { sendViaAppLauncher.launch(arrayOf("*/*")) },
                onPickImportViaSaf = { importViaSafLauncher.launch(arrayOf("*/*")) },
                onSendCurrentFolderAsZip = { onSendCurrentFolderAsZip(currentFolder) },
                onSendCurrentFolderFiles = { onSendCurrentFolderFiles(currentFolder) },
                onClearRecent = onClearRecent,
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // 1. Mounted Cloud Disk Header & Quota Card
                item(key = "gdrive_mounted_header") {
                    MountedDriveHeaderCard(
                        state = state,
                        onRefresh = onRefreshFolder,
                        onDisconnect = onDisconnectDisk,
                    )
                }

                // 2. Active Metadata Operation Banner (data transfers use the full TransferProgressDialog)
                if (state.isBusy && state.activeTransfer == null) {
                    item(key = "gdrive_busy_banner") {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.2.dp,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = state.busyLabel ?: "Syncing with Google Drive…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    state.transferProgress?.let { frac ->
                                        Text(
                                            text = "${(frac * 100f).toInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                                val progress = state.transferProgress
                                if (progress != null) {
                                    LinearProgressIndicator(
                                        progress = { progress.coerceIn(0f, 1f) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(5.dp)
                                            .clip(CircleShape),
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(5.dp)
                                            .clip(CircleShape),
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Error Banner
                if (!state.error.isNullOrBlank()) {
                    item(key = "gdrive_error_banner") {
                        DriveErrorCard(message = state.error)
                    }
                }

                // 4. Drive Sections Strip (My Drive / Shared / Starred / Recent / Trash)
                item(key = "gdrive_sections") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(DriveSection.entries, key = { it.name }) { section ->
                            FilterChip(
                                selected = state.activeSection == section,
                                onClick = { onSelectSection(section) },
                                label = { Text(section.label) },
                                modifier = Modifier.testTag("gdrive_section_${section.name.lowercase()}"),
                            )
                        }
                    }
                }

                // 5. Search Bar + Sort Menu
                item(key = "gdrive_search_sort") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = { Text("Search Google Drive…") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Search Google Drive",
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            trailingIcon = if (state.searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                    }
                                }
                            } else {
                                null
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("gdrive_search_input"),
                        )

                        Box {
                            Surface(
                                onClick = { showSortMenu = true },
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .size(52.dp)
                                    .testTag("gdrive_sort_button"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                                        contentDescription = "Sort Drive files",
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                            ) {
                                DriveSortOption.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = option.label,
                                                fontWeight = if (state.sortOption == option) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        },
                                        onClick = {
                                            showSortMenu = false
                                            onSelectSortOption(option)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // 6. Breadcrumb Path + Quick Disk Actions
                item(key = "gdrive_path_actions") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.breadcrumbs.isNotEmpty() && state.searchQuery.isBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (state.canNavigateUp) {
                                        IconButton(
                                            onClick = onNavigateUp,
                                            modifier = Modifier
                                                .size(36.dp)
                                                .testTag("gdrive_up_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                                contentDescription = "Parent folder",
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    LazyRow(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        contentPadding = PaddingValues(horizontal = 6.dp),
                                    ) {
                                        itemsIndexed(state.breadcrumbs) { idx, crumb ->
                                            val isLast = idx == state.breadcrumbs.lastIndex
                                            if (idx > 0) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                            TextButton(
                                                onClick = { onNavigateBreadcrumb(idx) },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            ) {
                                                Text(
                                                    text = crumb.name,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isLast) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (state.activeSection != DriveSection.TRASH) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = { uploadToDiskLauncher.launch(arrayOf("*/*")) },
                                    enabled = !state.isBusy,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("gdrive_upload_files_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudUpload,
                                        contentDescription = "Upload files to Drive",
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Upload Files", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }

                                FilledTonalButton(
                                    onClick = { showCreateFolderDialog = true },
                                    enabled = !state.isBusy,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("gdrive_new_folder_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CreateNewFolder,
                                        contentDescription = "Create Drive folder",
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("New Folder", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                // 7. Entries List / Empty State
                if (state.entries.isEmpty() && !state.isLoadingList) {
                    item(key = "gdrive_empty") {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cloud,
                                    contentDescription = "Empty cloud folder",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.size(36.dp),
                                )
                                Text(
                                    text = if (state.searchQuery.isNotBlank()) {
                                        "No Drive files match \"${state.searchQuery}\""
                                    } else {
                                        "This Google Drive folder is empty"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Upload files or create a folder to store content directly on your online cloud disk.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    items(state.entries, key = { it.id }) { entry ->
                        val isSelected = entry.id in state.selectedEntryIds
                        DriveDiskEntryRow(
                            entry = entry,
                            isSelected = isSelected,
                            isMultiSelectMode = state.isMultiSelectMode,
                            onClick = {
                                if (state.isMultiSelectMode) {
                                    onToggleEntrySelect(entry.id)
                                } else if (entry.isFolder && !entry.trashed) {
                                    onOpenFolder(entry)
                                } else if (!entry.trashed) {
                                    onOpenEntryInViewer(entry)
                                } else {
                                    optionsEntry = entry
                                }
                            },
                            onLongClick = {
                                if (!entry.trashed) {
                                    onToggleEntrySelect(entry.id)
                                } else {
                                    optionsEntry = entry
                                }
                            },
                            onOpenOptions = { optionsEntry = entry },
                        )
                    }
                }

                // 8. Recent Cloud Transfers
                if (state.recentTransfers.isNotEmpty()) {
                    item(key = "gdrive_recent_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Recent Cloud Transfers",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            TextButton(onClick = onClearRecent) {
                                Text("Clear")
                            }
                        }
                    }
                    items(state.recentTransfers.take(6), key = { it.id }) { record ->
                        DriveTransferHistoryRow(record = record)
                    }
                }

                item(key = "gdrive_bottom_spacer") {
                    Spacer(Modifier.height(104.dp))
                }
            }
        }
    }

    // Dialogs & Bottom Sheets
    optionsEntry?.let { entry ->
        DriveEntryOptionsSheet(
            entry = entry,
            destinationFolderLabel = localFolderLabel,
            onDismiss = { optionsEntry = null },
            onOpenOrPreview = {
                if (entry.isFolder) onOpenFolder(entry) else onOpenEntryInViewer(entry)
            },
            onCopy = { onCopyEntry(entry) },
            onCut = { onCutEntry(entry) },
            onDownload = { onDownloadEntry(entry) },
            onMoveToLocal = { onMoveEntryToLocal(entry) },
            onRename = { renameEntry = entry },
            onToggleStar = { onToggleStar(entry) },
            onTrash = { onTrashEntry(entry) },
            onRestore = { onRestoreEntry(entry) },
            onDeleteForever = { deleteConfirmEntry = entry },
        )
    }

    renameEntry?.let { entry ->
        DriveRenameDialog(
            entry = entry,
            onDismiss = { renameEntry = null },
            onConfirm = { newName ->
                renameEntry = null
                onRenameEntry(entry, newName)
            },
        )
    }

    deleteConfirmEntry?.let { entry ->
        DrivePermanentDeleteDialog(
            entry = entry,
            onDismiss = { deleteConfirmEntry = null },
            onConfirm = {
                deleteConfirmEntry = null
                onDeleteEntryPermanently(entry)
            },
        )
    }

    if (showCreateFolderDialog) {
        DriveCreateFolderDialog(
            parentFolderName = state.currentFolderName,
            onDismiss = { showCreateFolderDialog = false },
            onCreate = { name ->
                showCreateFolderDialog = false
                onCreateFolder(name)
            },
        )
    }
}

@Composable
private fun MountedDriveHeaderCard(
    state: GoogleDriveUiState,
    onRefresh: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val quota = state.quota
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDone,
                            contentDescription = "Google Drive Mounted",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Google Drive Disk",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            shape = CircleShape,
                        ) {
                            Text(
                                text = "Mounted",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = state.account.emailAddress.ifBlank { state.account.displayName },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("gdrive_refresh_button"),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Google Drive")
                }
                IconButton(
                    onClick = onDisconnect,
                    modifier = Modifier.testTag("gdrive_disconnect_button"),
                ) {
                    Icon(Icons.Rounded.CloudOff, contentDescription = "Disconnect Google Drive")
                }
            }

            if (quota.limitBytes > 0L) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { quota.usedFraction },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(CircleShape),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${formatFileSize(quota.usageBytes)} used of ${formatFileSize(quota.limitBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${formatFileSize(quota.freeBytes)} free",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DriveDiskEntryRow(
    entry: DriveDiskEntry,
    isSelected: Boolean,
    isMultiSelectMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpenOptions: () -> Unit,
) {
    val dateLabel = remember(entry.modifiedTimeMs) {
        if (entry.modifiedTimeMs > 0L) {
            SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(entry.modifiedTimeMs))
        } else {
            ""
        }
    }
    val tint = if (entry.isFolder) {
        MaterialTheme.colorScheme.primary
    } else {
        fileTypeAccent(entry.fileType)
    }

    Surface(
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .testTag("gdrive_entry_${entry.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary else tint.copy(alpha = 0.14f),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isSelected) {
                        Icons.Rounded.CheckCircle
                    } else if (entry.isFolder) {
                        Icons.Rounded.Folder
                    } else {
                        fileTypeIcon(entry.fileType)
                    },
                    contentDescription = if (isSelected) "Selected" else entry.fileType.label,
                    tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else tint,
                    modifier = Modifier.size(22.dp),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (entry.starred) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = "Starred",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = buildString {
                        if (entry.isFolder) {
                            append("Folder")
                        } else if (entry.isGoogleWorkspaceDoc) {
                            append("Google Workspace")
                        } else if (entry.sizeBytes > 0L) {
                            append(formatFileSize(entry.sizeBytes))
                        } else {
                            append(entry.fileType.label)
                        }
                        if (dateLabel.isNotBlank()) {
                            append(" · ")
                            append(dateLabel)
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(
                onClick = onOpenOptions,
                modifier = Modifier.testTag("gdrive_entry_more_${entry.id}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Options for ${entry.name}",
                )
            }
        }
    }
}

@Composable
private fun DisconnectedDriveDiskView(
    state: GoogleDriveUiState,
    localFolderLabel: String,
    currentFolder: File,
    onConnectDisk: () -> Unit,
    onOpenDriveApp: () -> Unit,
    onPickSendViaApp: () -> Unit,
    onPickImportViaSaf: () -> Unit,
    onSendCurrentFolderAsZip: () -> Unit,
    onSendCurrentFolderFiles: () -> Unit,
    onClearRecent: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Hero Mount Online Disk Card
        item(key = "gdrive_connect_hero") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.size(52.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.AddToDrive,
                                    contentDescription = "Google Drive Online Disk",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Google Drive Online Disk",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Mount your Google Drive inside Folio to browse folders, preview files, upload, download, rename, and manage cloud storage.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Button(
                        onClick = onConnectDisk,
                        enabled = !state.isConnecting,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("gdrive_mount_disk_button"),
                    ) {
                        if (state.isConnecting) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Mounting Google Drive…", fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.CloudDone,
                                contentDescription = "Mount Google Drive",
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Sign in & Mount Google Drive", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (!state.error.isNullOrBlank()) {
            item(key = "gdrive_disconnected_error") {
                DriveErrorCard(message = state.error)
            }
        }

        if (state.isAuthConfigError) {
            item(key = "gdrive_oauth_setup_guide") {
                DriveAndroidOAuthSetupCard(
                    packageName = state.installedPackageName,
                    sha1Fingerprint = state.installedApkSha1,
                    onRetry = onConnectDisk,
                )
            }
        }

        // Quick Drive App / SAF Transfer Fallback Card
        item(key = "gdrive_app_fallback") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Quick Transfer via Drive App",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Prefer to send or import files through the installed Google Drive app without mounting?",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = onPickSendViaApp,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                        ) {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = "Send files", modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Send Files", maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = onPickImportViaSaf,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                        ) {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = "Import files", modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Import", maxLines = 1)
                        }
                    }
                    if (currentFolder.exists() && currentFolder.isDirectory) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onSendCurrentFolderAsZip,
                                enabled = !state.isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp),
                            ) {
                                Icon(Icons.Rounded.FolderZip, contentDescription = "Zip folder", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("ZIP $localFolderLabel", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (state.isDriveAppInstalled) {
                                OutlinedButton(
                                    onClick = onOpenDriveApp,
                                    modifier = Modifier.height(44.dp),
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open Drive app", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Drive App")
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.recentTransfers.isNotEmpty()) {
            item(key = "gdrive_fallback_recent_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Recent Transfers",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    TextButton(onClick = onClearRecent) {
                        Text("Clear")
                    }
                }
            }
            items(state.recentTransfers.take(6), key = { it.id }) { record ->
                DriveTransferHistoryRow(record = record)
            }
        }
    }
}

@Composable
private fun DriveAndroidOAuthSetupCard(
    packageName: String,
    sha1Fingerprint: String,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var copiedLabel by remember { mutableStateOf<String?>(null) }

    fun openExternalUrl(url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Key,
                    contentDescription = "Android OAuth Setup",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "One-Time Android OAuth Registration",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }

            Text(
                text = "Google Play Services requires an Android OAuth 2.0 Client ID in Google Cloud Console matching this APK's package name and SHA-1 fingerprint, plus the Google Drive API enabled:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OAuthCopyFieldRow(
                label = "Package Name",
                value = packageName.ifBlank { "com.aistudio.foliofiles.kxmpzr" },
                copied = copiedLabel == "pkg",
                onCopy = {
                    clipboard.setText(AnnotatedString(packageName.ifBlank { "com.aistudio.foliofiles.kxmpzr" }))
                    copiedLabel = "pkg"
                },
            )

            if (sha1Fingerprint.isNotBlank()) {
                OAuthCopyFieldRow(
                    label = "APK Signing SHA-1",
                    value = sha1Fingerprint,
                    copied = copiedLabel == "sha1",
                    onCopy = {
                        clipboard.setText(AnnotatedString(sha1Fingerprint))
                        copiedLabel = "sha1"
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        openExternalUrl(
                            "https://console.cloud.google.com/apis/credentials?project=${GoogleDriveAuthManager.CLOUD_PROJECT_ID}",
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                ) {
                    Text("Cloud Credentials", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        openExternalUrl(
                            "https://console.cloud.google.com/apis/library/drive.googleapis.com?project=${GoogleDriveAuthManager.CLOUD_PROJECT_ID}",
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                ) {
                    Text("Enable Drive API", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            FilledTonalButton(
                onClick = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Retry sign-in", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Retry Sign-In")
            }
        }
    }
}

@Composable
private fun OAuthCopyFieldRow(
    label: String,
    value: String,
    copied: Boolean,
    onCopy: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (copied) "$label (Copied)" else label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onCopy) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copy $label",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun DriveErrorCard(message: String) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = "Google Drive error",
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DriveTransferHistoryRow(record: DriveTransferRecord) {
    val timeLabel = remember(record.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(record.timestampMs))
    }
    val isSent = record.direction == DriveTransferDirection.SENT

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (isSent) Icons.Rounded.CloudUpload else Icons.Rounded.CloudDownload,
                contentDescription = if (isSent) "Uploaded" else "Downloaded",
                tint = if (isSent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = record.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = timeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
