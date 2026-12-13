package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.FileItem
import com.example.model.FileListDensity
import com.example.model.FilesQuickFilter
import com.example.model.StorageDrive
import com.example.model.ViewMode
import com.example.model.formatFileSize
import com.example.model.matchesQuickFilter
import com.example.ui.components.BreadcrumbDropBar
import com.example.ui.components.DraggableFileGridCard
import com.example.ui.components.DraggableFileListRow
import com.example.ui.components.DriveSelectorBar
import com.example.ui.components.FolderTreeSidebar
import com.example.ui.components.PinnedFoldersBar
import com.example.ui.components.QuickDropShelf
import com.example.ui.dragdrop.DropTarget
import com.example.viewmodel.FileManagerUiState

@Composable
fun FilesBrowserTab(
    state: FileManagerUiState,
    activeRootPath: String,
    onRequestAllFilesAccess: () -> Unit,
    onSelectDrive: (StorageDrive) -> Unit,
    onNavigateFolder: (String) -> Unit,
    onOpenItem: (FileItem) -> Unit,
    onToggleSelect: (String) -> Unit,
    onOpenOptions: (FileItem) -> Unit,
    onDropComplete: (List<FileItem>, DropTarget) -> Unit,
    onDismissDragTip: () -> Unit,
    onRequestCreateFolder: () -> Unit,
    onQuickShelfHeightChange: (Float) -> Unit,
    onToggleQuickShelfSizeLocked: () -> Unit,
    onSelectQuickFilter: (FilesQuickFilter) -> Unit = {},
    onRemountRoot: (Boolean) -> Unit = {},
    isViewingGoogleDrive: Boolean = false,
    isGoogleDriveMounted: Boolean = false,
    googleDriveFreeBytes: Long = 0L,
    googleDriveFolderName: String = "My Drive",
    onOpenGoogleDriveDisk: (() -> Unit)? = null,
    googleDriveContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val rootLabel = state.activeRootLabel
    val cfg = state.filesTabConfig

    if (isViewingGoogleDrive && googleDriveContent != null) {
        Column(
            modifier = modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DriveSelectorBar(
                drives = state.drives,
                activeDriveId = state.activeDriveId,
                onSelectDrive = onSelectDrive,
                isGoogleDriveSelected = true,
                isGoogleDriveMounted = isGoogleDriveMounted,
                googleDriveFreeBytes = googleDriveFreeBytes,
                googleDriveFolderName = googleDriveFolderName,
                dragAndDropEnabled = state.dragAndDropEnabled,
                onOpenGoogleDriveDisk = onOpenGoogleDriveDisk,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.TopCenter,
            ) {
                googleDriveContent()
            }
        }
        return
    }

    if (!state.hasAllFilesAccess && !state.isRootDriveActive) {
        InternalStoragePermissionGate(
            onRequestAllFilesAccess = onRequestAllFilesAccess,
            modifier = modifier.fillMaxSize(),
        )
        return
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val showSidebar = maxWidth >= 720.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (showSidebar) {
                FolderTreeSidebar(
                    activeRootPath = activeRootPath,
                    rootLabel = rootLabel,
                    currentDirPath = state.currentDirPath,
                    folders = state.allFolders,
                    pinnedFolders = state.pinnedFolders,
                    pinnedFoldersEnabled = state.pinnedFoldersEnabled,
                    onFolderClick = onNavigateFolder,
                )
            }

            Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                // Quick Drop Shelf for effortless cross-folder drag-and-drop on handheld screens
                AnimatedVisibility(visible = state.dragAndDropEnabled && !showSidebar && state.showQuickShelf && !state.isSearchActive) {
                    QuickDropShelf(
                        folders = state.allFolders,
                        pinnedFolders = state.pinnedFolders,
                        pinnedFoldersEnabled = state.pinnedFoldersEnabled,
                        currentDirPath = state.currentDirPath,
                        activeRootPath = activeRootPath,
                        rootLabel = rootLabel,
                        shelfHeightDp = state.quickShelfHeightDp,
                        isSizeLocked = state.quickShelfSizeLocked,
                        onShelfHeightChange = onQuickShelfHeightChange,
                        onToggleSizeLocked = onToggleQuickShelfSizeLocked,
                        onFolderClick = onNavigateFolder,
                    )
                }

                // Standalone Pinned Folders quick-access strip when Quick Drop Shelf is hidden or Drag & Drop is off
                AnimatedVisibility(
                    visible = state.pinnedFoldersEnabled &&
                        state.pinnedFolders.isNotEmpty() &&
                        (!state.dragAndDropEnabled || !state.showQuickShelf) &&
                        !showSidebar &&
                        !state.isSearchActive,
                ) {
                    PinnedFoldersBar(
                        pinnedFolders = state.pinnedFolders,
                        currentDirPath = state.currentDirPath,
                        onFolderClick = onNavigateFolder,
                    )
                }

                if (!state.isSearchActive) {
                    if (cfg.showDriveBar) {
                        DriveSelectorBar(
                            drives = state.drives,
                            activeDriveId = state.activeDriveId,
                            onSelectDrive = onSelectDrive,
                            isGoogleDriveSelected = false,
                            isGoogleDriveMounted = isGoogleDriveMounted,
                            googleDriveFreeBytes = googleDriveFreeBytes,
                            googleDriveFolderName = googleDriveFolderName,
                            dragAndDropEnabled = state.dragAndDropEnabled,
                            onOpenGoogleDriveDisk = onOpenGoogleDriveDisk,
                        )
                    }

                    if (cfg.showBreadcrumbs) {
                        BreadcrumbDropBar(
                            segments = state.breadcrumbs,
                            onSegmentClick = onNavigateFolder,
                        )
                    }

                    val rootMount = state.currentRootMountInfo
                    if (state.isRootDriveActive && rootMount != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                                .testTag("root_mount_banner"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AdminPanelSettings,
                                    contentDescription = "Superuser Root Mode",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "ROOT · ${rootMount.mountPoint} (${rootMount.fsType})",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (rootMount.isReadWrite) "Mounted Read-Write (R/W)" else "Mounted Read-Only (R/O)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = { onRemountRoot(!rootMount.isReadWrite) },
                                    enabled = !state.isRemountingRoot,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("root_remount_button"),
                                ) {
                                    if (state.isRemountingRoot) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Text(
                                            text = if (rootMount.isReadWrite) "Mount R/O" else "Mount R/W",
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = cfg.showCategoryFilterBar) {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("files_quick_filter_bar"),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(FilesQuickFilter.entries, key = { it.name }) { filter ->
                                FilterChip(
                                    selected = state.filesQuickFilter == filter,
                                    onClick = { onSelectQuickFilter(filter) },
                                    label = { Text(filter.label) },
                                    modifier = Modifier.testTag("files_filter_${filter.name.lowercase()}"),
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = cfg.showFolderSummaryBar) {
                        val folderCount = state.items.count { it.isDirectory }
                        val fileCount = state.items.count { !it.isDirectory }
                        val totalSize = state.items.sumOf { if (it.isDirectory) 0L else it.sizeBytes }
                        val summaryLabel = buildString {
                            append("$folderCount folder${if (folderCount == 1) "" else "s"}")
                            append(" · ")
                            append("$fileCount file${if (fileCount == 1) "" else "s"}")
                            if (totalSize > 0L) {
                                append(" · ")
                                append(formatFileSize(totalSize))
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .testTag("files_folder_summary_bar"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = summaryLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (cfg.showCategoryFilterBar && state.filesQuickFilter != FilesQuickFilter.ALL) {
                                    TextButton(
                                        onClick = { onSelectQuickFilter(FilesQuickFilter.ALL) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    ) {
                                        Text("Show all", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }

                // First-run dismissible drag-and-drop tip banner
                AnimatedVisibility(visible = state.dragAndDropEnabled && state.showDragTip && !state.isSearchActive) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TouchApp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.drag_tip_banner),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = onDismissDragTip,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss tip",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                val visibleItems = remember(state.items, state.filesQuickFilter, cfg.showCategoryFilterBar, state.isSearchActive) {
                    if (state.isSearchActive || !cfg.showCategoryFilterBar || state.filesQuickFilter == FilesQuickFilter.ALL) {
                        state.items
                    } else {
                        state.items.filter { it.matchesQuickFilter(state.filesQuickFilter) }
                    }
                }

                if (visibleItems.isEmpty() && !state.isLoading) {
                    EmptyFolderState(
                        title = when {
                            state.isSearchActive -> "No results for \"${state.searchQuery}\""
                            cfg.showCategoryFilterBar && state.filesQuickFilter != FilesQuickFilter.ALL ->
                                "No ${state.filesQuickFilter.label.lowercase()} here"
                            else -> stringResource(R.string.empty_folder_title)
                        },
                        subtitle = when {
                            state.isSearchActive -> "Try searching by file extension like .pdf, .docx, .xlsx, or .jpg."
                            cfg.showCategoryFilterBar && state.filesQuickFilter != FilesQuickFilter.ALL ->
                                "Switch back to All to see other items in this folder."
                            else -> stringResource(R.string.empty_folder_subtitle)
                        },
                        showCreateButton = !state.isSearchActive && state.filesQuickFilter == FilesQuickFilter.ALL,
                        onCreateFolder = onRequestCreateFolder,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                } else {
                    val dragBatchFor: (FileItem) -> List<FileItem> = { item ->
                        if (item.path in state.selectedPaths && state.selectedPaths.size > 1) {
                            visibleItems.filter { it.path in state.selectedPaths }
                        } else {
                            listOf(item)
                        }
                    }

                    val listSpacing = when (cfg.listDensity) {
                        FileListDensity.COMPACT -> 4.dp
                        FileListDensity.COMFORTABLE -> if (state.themeConfig.compactListDensity) 5.dp else 8.dp
                        FileListDensity.SPACIOUS -> 12.dp
                    }
                    val gridSpacing = when (cfg.listDensity) {
                        FileListDensity.COMPACT -> 6.dp
                        FileListDensity.COMFORTABLE -> 10.dp
                        FileListDensity.SPACIOUS -> 14.dp
                    }

                    if (state.viewMode == ViewMode.LIST) {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("files_list_view"),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
                            verticalArrangement = Arrangement.spacedBy(listSpacing),
                        ) {
                            items(visibleItems, key = { it.path }) { item ->
                                DraggableFileListRow(
                                    item = item,
                                    isSelected = item.path in state.selectedPaths,
                                    isMultiSelectMode = state.isMultiSelectMode,
                                    dragBatchProvider = { dragBatchFor(item) },
                                    onClick = { onOpenItem(item) },
                                    onToggleSelect = { onToggleSelect(item.path) },
                                    onMoreClick = { onOpenOptions(item) },
                                    onDropComplete = onDropComplete,
                                    dragEnabled = state.dragAndDropEnabled,
                                    isPinned = state.pinnedFoldersEnabled && item.path in state.pinnedFolderPaths,
                                    showTimestamp = state.showFileTimestamps,
                                    filesTabConfig = cfg,
                                )
                            }
                        }
                    } else {
                        val gridCells = cfg.gridColumns.fixedCount?.let { GridCells.Fixed(it) }
                            ?: GridCells.Adaptive(minSize = 156.dp)
                        LazyVerticalGrid(
                            columns = gridCells,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("files_grid_view"),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
                            horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                            verticalArrangement = Arrangement.spacedBy(gridSpacing),
                        ) {
                            items(visibleItems, key = { it.path }) { item ->
                                DraggableFileGridCard(
                                    item = item,
                                    isSelected = item.path in state.selectedPaths,
                                    isMultiSelectMode = state.isMultiSelectMode,
                                    dragBatchProvider = { dragBatchFor(item) },
                                    onClick = { onOpenItem(item) },
                                    onToggleSelect = { onToggleSelect(item.path) },
                                    onMoreClick = { onOpenOptions(item) },
                                    onDropComplete = onDropComplete,
                                    dragEnabled = state.dragAndDropEnabled,
                                    isPinned = state.pinnedFoldersEnabled && item.path in state.pinnedFolderPaths,
                                    showTimestamp = state.showFileTimestamps,
                                    filesTabConfig = cfg,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InternalStoragePermissionGate(
    onRequestAllFilesAccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 2.dp,
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .testTag("internal_storage_permission_gate"),
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Storage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp),
                    )
                }

                Text(
                    text = stringResource(R.string.internal_storage_banner_title),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )

                Text(
                    text = stringResource(R.string.internal_storage_banner_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = onRequestAllFilesAccess,
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("grant_internal_storage_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LockOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_allow_access))
                }
            }
        }
    }
}

@Composable
private fun EmptyFolderState(
    title: String,
    subtitle: String,
    showCreateButton: Boolean,
    onCreateFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(56.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (showCreateButton) {
                Spacer(modifier = Modifier.height(6.dp))
                FilledTonalButton(onClick = onCreateFolder) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_new_folder))
                }
            }
        }
    }
}
