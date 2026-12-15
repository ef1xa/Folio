package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.example.ui.components.fileTypeAccent
import com.example.ui.components.fileTypeIcon
import com.example.ui.dragdrop.DropTarget
import com.example.ui.dragdrop.LocalDragDropController
import com.example.ui.dragdrop.RegisterDropTargetEffect
import com.example.ui.dragdrop.dropTargetBounds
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
    destinationFolderLabel: String? = null,
    dragAndDropEnabled: Boolean = true,
    onDropDriveEntries: (List<DriveDiskEntry>, DropTarget) -> Unit = { _, _ -> },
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
    onOpenFileFromDrive: (Uri) -> Unit = {},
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
    val localFolderLabel = remember(currentBrowsedPath, isStorageRoot, destinationFolderLabel) {
        destinationFolderLabel?.takeIf { it.isNotBlank() }
            ?: if (isStorageRoot) "Internal Storage" else currentFolder.name.ifBlank { "Internal Storage" }
    }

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

    val openFromDriveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) onOpenFileFromDrive(uri)
        },
    )

    var optionsEntry by remember { mutableStateOf<DriveDiskEntry?>(null) }
    var renameEntry by remember { mutableStateOf<DriveDiskEntry?>(null) }
    var deleteConfirmEntry by remember { mutableStateOf<DriveDiskEntry?>(null) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var isSearchExpanded by remember { mutableStateOf(false) }

    val controller = LocalDragDropController.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 780.dp),
    ) {
        if (state.isConnecting || state.isLoadingList) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
            )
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
                onPickOpenInViewer = { openFromDriveLauncher.launch(arrayOf("*/*")) },
                onSendCurrentFolderAsZip = { onSendCurrentFolderAsZip(currentFolder) },
                onSendCurrentFolderFiles = { onSendCurrentFolderFiles(currentFolder) },
                onClearRecent = onClearRecent,
            )
        } else {
            // Compact Pinned Top Bar: Account + Free Space + Search/Sort/Refresh/Disconnect + Sections + Breadcrumbs
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                CompactDriveStatusBar(
                    state = state,
                    isSearchExpanded = isSearchExpanded || state.searchQuery.isNotEmpty(),
                    showSortMenu = showSortMenu,
                    onToggleSearch = {
                        if (isSearchExpanded || state.searchQuery.isNotEmpty()) {
                            isSearchExpanded = false
                            if (state.searchQuery.isNotEmpty()) onSearchQueryChange("")
                        } else {
                            isSearchExpanded = true
                        }
                    },
                    onToggleSortMenu = { showSortMenu = it },
                    onSelectSortOption = {
                        showSortMenu = false
                        onSelectSortOption(it)
                    },
                    onRefresh = onRefreshFolder,
                    onDisconnect = onDisconnectDisk,
                )

                // On-demand compact search input
                AnimatedVisibility(visible = isSearchExpanded || state.searchQuery.isNotEmpty()) {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = {
                            Text(
                                text = "Search Google Drive…",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Search Google Drive",
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    onSearchQueryChange("")
                                    isSearchExpanded = false
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Close Drive search",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gdrive_search_input"),
                    )
                }

                // Slim Section Pill Row
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(DriveSection.entries, key = { it.name }) { section ->
                        val selected = state.activeSection == section
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                },
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectSection(section) }
                                .testTag("gdrive_section_${section.name.lowercase()}"),
                        ) {
                            Text(
                                text = section.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                // Compact Breadcrumbs (shown when inside a subfolder; parent crumbs are drop targets)
                if (state.breadcrumbs.size > 1 && state.searchQuery.isBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.canNavigateUp) {
                            IconButton(
                                onClick = onNavigateUp,
                                modifier = Modifier
                                    .size(30.dp)
                                    .testTag("gdrive_up_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Parent folder",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        LazyRow(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp),
                        ) {
                            itemsIndexed(state.breadcrumbs, key = { idx, c -> "${idx}_${c.id}" }) { idx, crumb ->
                                val isLast = idx == state.breadcrumbs.lastIndex
                                if (idx > 0) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                                val crumbDropTarget = remember(crumb.id, crumb.name) {
                                    DropTarget.DriveFolderTarget(
                                        key = "gdrive_crumb_${crumb.id}",
                                        folderId = crumb.id,
                                        folderName = crumb.name,
                                        priority = 2,
                                    )
                                }
                                val canDropCrumb = dragAndDropEnabled && !isLast && state.activeSection != DriveSection.TRASH
                                RegisterDropTargetEffect(target = crumbDropTarget, enabled = canDropCrumb)
                                val isCrumbHovered = canDropCrumb && controller.isTargetHovered(crumbDropTarget.key)

                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = when {
                                        isCrumbHovered -> MaterialTheme.colorScheme.primary
                                        isLast -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                                    },
                                    modifier = Modifier
                                        .then(
                                            if (canDropCrumb) {
                                                Modifier.dropTargetBounds(controller, crumbDropTarget, enabled = true)
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = !isLast) { onNavigateBreadcrumb(idx) },
                                ) {
                                    Text(
                                        text = if (isCrumbHovered) "${crumb.name} · Drop" else crumb.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isLast || isCrumbHovered) FontWeight.Bold else FontWeight.Medium,
                                        color = when {
                                            isCrumbHovered -> MaterialTheme.colorScheme.onPrimary
                                            isLast -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Active Metadata Operation Banner (data transfers use TransferProgressDialog)
                if (state.isBusy && state.activeTransfer == null) {
                    item(key = "gdrive_busy_banner") {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = state.busyLabel ?: "Syncing with Google Drive…",
                                        style = MaterialTheme.typography.bodySmall,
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
                                            .height(4.dp)
                                            .clip(CircleShape),
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(CircleShape),
                                    )
                                }
                            }
                        }
                    }
                }

                // Error Banner
                if (!state.error.isNullOrBlank()) {
                    item(key = "gdrive_error_banner") {
                        DriveErrorCard(message = state.error)
                    }
                }

                // Entries List / Empty State
                if (state.entries.isEmpty() && !state.isLoadingList) {
                    item(key = "gdrive_empty") {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cloud,
                                    contentDescription = "Empty cloud folder",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.size(34.dp),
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
                                    text = "Tap + Add below to create a folder, create a file, or upload directly to Google Drive.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    val dragBatchFor: (DriveDiskEntry) -> List<DriveDiskEntry> = { entry ->
                        if (entry.id in state.selectedEntryIds && state.selectedEntryIds.size > 1) {
                            state.entries.filter { it.id in state.selectedEntryIds }
                        } else {
                            listOf(entry)
                        }
                    }

                    items(state.entries, key = { it.id }) { entry ->
                        val isSelected = entry.id in state.selectedEntryIds
                        DriveDiskEntryRow(
                            entry = entry,
                            isSelected = isSelected,
                            isMultiSelectMode = state.isMultiSelectMode,
                            dragEnabled = dragAndDropEnabled && !entry.trashed,
                            dragBatchProvider = { dragBatchFor(entry) },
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
                            onToggleSelect = {
                                onToggleEntrySelect(entry.id)
                            },
                            onDropComplete = onDropDriveEntries,
                            onOpenOptions = { optionsEntry = entry },
                        )
                    }
                }

                // Recent Cloud Transfers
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
private fun CompactDriveStatusBar(
    state: GoogleDriveUiState,
    isSearchExpanded: Boolean,
    showSortMenu: Boolean,
    onToggleSearch: () -> Unit,
    onToggleSortMenu: (Boolean) -> Unit,
    onSelectSortOption: (DriveSortOption) -> Unit,
    onRefresh: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val quota = state.quota
    val accountLabel = state.account.emailAddress.ifBlank { state.account.displayName }.ifBlank { "Google Drive" }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gdrive_compact_header"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudDone,
                    contentDescription = "Google Drive Mounted",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = accountLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (quota.limitBytes > 0L) {
                        Text(
                            text = "${formatFileSize(quota.freeBytes)} free · ${formatFileSize(quota.usageBytes)} / ${formatFileSize(quota.limitBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = onToggleSearch,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("gdrive_toggle_search_button"),
                ) {
                    Icon(
                        imageVector = if (isSearchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = "Search Google Drive",
                        tint = if (isSearchExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Box {
                    IconButton(
                        onClick = { onToggleSortMenu(true) },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("gdrive_sort_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Sort,
                            contentDescription = "Sort Drive files",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { onToggleSortMenu(false) },
                    ) {
                        DriveSortOption.entries.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = option.label,
                                        fontWeight = if (state.sortOption == option) FontWeight.Bold else FontWeight.Normal,
                                    )
                                },
                                onClick = { onSelectSortOption(option) },
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("gdrive_refresh_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh Google Drive",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = onDisconnect,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("gdrive_disconnect_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = "Disconnect Google Drive",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (quota.limitBytes > 0L) {
                LinearProgressIndicator(
                    progress = { quota.usedFraction },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                )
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
    dragEnabled: Boolean,
    dragBatchProvider: () -> List<DriveDiskEntry>,
    onClick: () -> Unit,
    onToggleSelect: () -> Unit,
    onDropComplete: (List<DriveDiskEntry>, DropTarget) -> Unit,
    onOpenOptions: () -> Unit,
) {
    val controller = LocalDragDropController.current
    val currentBatchProvider by rememberUpdatedState(dragBatchProvider)
    val currentOnDrop by rememberUpdatedState(onDropComplete)
    var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val folderDropTarget = remember(entry.id, entry.name) {
        if (entry.isFolder && !entry.trashed) {
            DropTarget.DriveFolderTarget(
                key = "gdrive_folder_${entry.id}",
                folderId = entry.id,
                folderName = entry.name,
                priority = 1,
            )
        } else {
            null
        }
    }
    if (folderDropTarget != null) {
        RegisterDropTargetEffect(target = folderDropTarget, enabled = dragEnabled)
    }

    val isBeingDragged = dragEnabled && controller.isDriveEntryBeingDragged(entry.id)
    val isHoveredDropTarget = dragEnabled && folderDropTarget != null && controller.isTargetHovered(folderDropTarget.key)
    val scale by animateFloatAsState(
        targetValue = if (isHoveredDropTarget) 1.02f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "gdrive_row_drop_scale",
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            isHoveredDropTarget -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        label = "gdrive_row_bg",
    )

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

    val interactionModifier = if (dragEnabled) {
        Modifier
            .clickable(onClick = onClick)
            .pointerInput(entry.id, dragEnabled) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { localOffset ->
                        val coords = rowCoords
                        val rootPos = if (coords != null && coords.isAttached) {
                            coords.positionInRoot() + localOffset
                        } else {
                            localOffset
                        }
                        controller.startDriveDrag(currentBatchProvider(), rootPos)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        controller.updateDrag(dragAmount)
                    },
                    onDragEnd = {
                        controller.endDriveDrag { entries, target ->
                            currentOnDrop(entries, target)
                        }
                    },
                    onDragCancel = { controller.cancelDrag() },
                )
            }
    } else {
        Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onToggleSelect,
        )
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (isHoveredDropTarget) 2.dp else if (isSelected) 1.5.dp else 1.dp,
            color = when {
                isHoveredDropTarget || isSelected -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .alpha(if (isBeingDragged) 0.35f else 1f)
            .onGloballyPositioned { coords ->
                rowCoords = coords
                if (dragEnabled && folderDropTarget != null && coords.isAttached) {
                    controller.registerTarget(folderDropTarget, coords.boundsInRoot())
                }
            }
            .clip(RoundedCornerShape(14.dp))
            .then(interactionModifier)
            .testTag("gdrive_entry_${entry.id}"),
    ) {
        val haptics = LocalHapticFeedback.current
        val iconBadgeBg by animateColorAsState(
            targetValue = if (isSelected) MaterialTheme.colorScheme.primary else tint.copy(alpha = 0.14f),
            label = "gdrive_icon_badge_bg",
        )
        val iconBadgeScale by animateFloatAsState(
            targetValue = if (isSelected) 1.06f else 1f,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "gdrive_icon_badge_scale",
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .clickable(
                        onClickLabel = if (isSelected) "Deselect ${entry.name}" else "Select ${entry.name}",
                    ) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleSelect()
                    }
                    .testTag("gdrive_icon_select_${entry.id}"),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .scale(iconBadgeScale)
                        .clip(RoundedCornerShape(11.dp))
                        .background(iconBadgeBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when {
                            isSelected -> Icons.Rounded.CheckCircle
                            isHoveredDropTarget && entry.isFolder -> Icons.Rounded.FolderOpen
                            entry.isFolder -> Icons.Rounded.Folder
                            else -> fileTypeIcon(entry.fileType)
                        },
                        contentDescription = if (isSelected) "Selected" else entry.fileType.label,
                        tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else tint,
                        modifier = Modifier.size(21.dp),
                    )
                }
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
                    text = if (isHoveredDropTarget) {
                        "Drop to move or copy into ${entry.name}"
                    } else {
                        buildString {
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
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isHoveredDropTarget) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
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
    onPickOpenInViewer: () -> Unit,
    onSendCurrentFolderAsZip: () -> Unit,
    onSendCurrentFolderFiles: () -> Unit,
    onClearRecent: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("gdrive_disconnected_panel"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Hero Card: Mount Google Drive as an External Drive
        item(key = "gdrive_connect_hero") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)),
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
                                    contentDescription = "Google Drive External Drive",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Google Drive",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = CircleShape,
                                ) {
                                    Text(
                                        text = "External Drive",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                            Text(
                                text = "Mount your Google Drive directly inside Folio like an external drive — browse My Drive, Shared, Starred & Trash, preview & print, copy/move folders across drives, drag & drop, and check duplicates with Skip All or Overwrite All.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Button(
                        onClick = onConnectDisk,
                        enabled = !state.isConnecting && !state.isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("gdrive_mount_disk_button"),
                    ) {
                        if (state.isConnecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Mounting Google Drive…", fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.CloudDone,
                                contentDescription = "Mount Google Drive as External Drive",
                                modifier = Modifier.size(19.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Sign in & Mount Google Drive",
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (!state.error.isNullOrBlank()) {
            item(key = "gdrive_runtime_error") {
                DriveErrorCard(message = state.error)
            }
        }

        if (state.isAuthConfigError) {
            item(key = "gdrive_oauth_setup_guide") {
                DriveAndroidOAuthSetupCard(
                    packageName = state.installedPackageName,
                    sha1Fingerprint = state.installedApkSha1,
                    isConnecting = state.isConnecting,
                    onRetryConnect = onConnectDisk,
                )
            }
        }

        // 2. Quick Drive App & System Picker Tools (always available even before mounting)
        item(key = "gdrive_quick_tools_card") {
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Quick Drive Tools",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = CircleShape,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = if (state.isDriveAppInstalled) "No Setup" else "System Picker",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Text(
                        text = "Import into \"$localFolderLabel\", open any Drive file in Folio's viewer, or send files using your phone's Google Drive app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = onPickImportViaSaf,
                            enabled = !state.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("gdrive_import_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDownload,
                                contentDescription = "Import from Google Drive",
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Import", maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = onPickSendViaApp,
                            enabled = !state.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("gdrive_send_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudUpload,
                                contentDescription = "Send files to Google Drive",
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Send Files", maxLines = 1)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onPickOpenInViewer,
                            enabled = !state.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("gdrive_open_viewer_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Visibility,
                                contentDescription = "Open file from Google Drive in Folio viewer",
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Open & View", maxLines = 1)
                        }
                        if (state.isDriveAppInstalled) {
                            OutlinedButton(
                                onClick = onOpenDriveApp,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("gdrive_open_app_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Open Google Drive app",
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Drive App", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // 3. Active Folder Quick Backup Card
        if (currentFolder.exists() && currentFolder.isDirectory) {
            item(key = "gdrive_folder_backup_card") {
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Current Folder · $localFolderLabel",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "Back up \"$localFolderLabel\" straight to Google Drive as a ZIP archive or individual files.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onSendCurrentFolderAsZip,
                                enabled = !state.isBusy,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("gdrive_zip_folder_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderZip,
                                    contentDescription = "Send current folder as ZIP to Google Drive",
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("ZIP & Send", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onSendCurrentFolderFiles,
                                enabled = !state.isBusy,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("gdrive_send_folder_files_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudUpload,
                                    contentDescription = "Send individual folder files to Google Drive",
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Send Files", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // 4. Recent Transfers
        if (state.recentTransfers.isNotEmpty()) {
            item(key = "gdrive_recent_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Recent Activity",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    TextButton(
                        onClick = onClearRecent,
                        modifier = Modifier.testTag("gdrive_clear_recent_button"),
                    ) {
                        Text("Clear")
                    }
                }
            }
            items(state.recentTransfers.take(8), key = { it.id }) { record ->
                DriveTransferHistoryRow(record = record)
            }
        }
    }
}

@Composable
private fun DriveAndroidOAuthSetupCard(
    packageName: String,
    sha1Fingerprint: String,
    isConnecting: Boolean,
    onRetryConnect: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var copiedField by remember { mutableStateOf<String?>(null) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gdrive_oauth_setup_card"),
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
                    contentDescription = "Google Cloud Android OAuth setup",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "One-Time Android OAuth Client Setup",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = "To mount Google Drive directly inside Folio, register an Android OAuth 2.0 Client ID in your Google Cloud Console project using this APK's exact values, enable Google Drive API, and add your Google account under OAuth Consent Screen → Test users (or publish the app).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OAuthCopyFieldRow(
                label = "Package Name",
                value = packageName.ifBlank { "Unavailable" },
                copied = copiedField == "pkg",
                onCopy = {
                    if (packageName.isNotBlank()) {
                        clipboard.setText(AnnotatedString(packageName))
                        copiedField = "pkg"
                    }
                },
                testTag = "gdrive_copy_package_button",
            )

            OAuthCopyFieldRow(
                label = "APK Signing SHA-1",
                value = sha1Fingerprint.ifBlank { "Unavailable" },
                copied = copiedField == "sha1",
                onCopy = {
                    if (sha1Fingerprint.isNotBlank()) {
                        clipboard.setText(AnnotatedString(sha1Fingerprint))
                        copiedField = "sha1"
                    }
                },
                testTag = "gdrive_copy_sha1_button",
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://console.cloud.google.com/apis/credentials"),
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("gdrive_open_cloud_credentials_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "Open Google Cloud Credentials",
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text("Cloud Credentials", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://console.cloud.google.com/apis/library/drive.googleapis.com"),
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("gdrive_open_drive_api_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "Enable Google Drive API",
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text("Drive API", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            Button(
                onClick = onRetryConnect,
                enabled = !isConnecting,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("gdrive_retry_mount_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Retry mounting Google Drive",
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Retry Sign-In & Mount", fontWeight = FontWeight.SemiBold)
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
    testTag: String,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FilledTonalButton(
                onClick = onCopy,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag(testTag),
            ) {
                Icon(
                    imageVector = if (copied) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
                    contentDescription = "Copy $label",
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(if (copied) "Copied" else "Copy", style = MaterialTheme.typography.labelSmall)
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
