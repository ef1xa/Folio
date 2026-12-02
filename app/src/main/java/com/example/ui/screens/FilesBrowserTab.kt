package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.FileItem
import com.example.model.MountedPhoneFolder
import com.example.model.ViewMode
import com.example.ui.components.BreadcrumbDropBar
import com.example.ui.components.DraggableFileGridCard
import com.example.ui.components.DraggableFileListRow
import com.example.ui.components.FolderTreeSidebar
import com.example.ui.components.QuickDropShelf
import com.example.ui.components.StorageSourceBar
import com.example.ui.dragdrop.DropTarget
import com.example.viewmodel.FileManagerUiState

@Composable
fun FilesBrowserTab(
    state: FileManagerUiState,
    activeRootPath: String,
    onSelectInternalStorage: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onSelectWorkspace: () -> Unit,
    onSelectMountedFolder: (MountedPhoneFolder) -> Unit,
    onDisconnectFolder: (MountedPhoneFolder) -> Unit,
    onConnectPhoneFolder: () -> Unit,
    onNavigateFolder: (String) -> Unit,
    onOpenItem: (FileItem) -> Unit,
    onToggleSelect: (String) -> Unit,
    onOpenOptions: (FileItem) -> Unit,
    onDropComplete: (List<FileItem>, DropTarget) -> Unit,
    onDismissDragTip: () -> Unit,
    onRequestCreateFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rootLabel = state.activeRootLabel

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val showSidebar = maxWidth >= 720.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (showSidebar) {
                FolderTreeSidebar(
                    activeRootPath = activeRootPath,
                    rootLabel = rootLabel,
                    currentDirPath = state.currentDirPath,
                    folders = state.allFolders,
                    onFolderClick = onNavigateFolder,
                )
            }

            Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                if (!state.isSearchActive) {
                    StorageSourceBar(
                        storageMode = state.storageMode,
                        hasAllFilesAccess = state.hasAllFilesAccess,
                        mountedFolders = state.mountedFolders,
                        activeMountedFolder = state.activeMountedFolder,
                        onSelectInternalStorage = {
                            if (state.hasAllFilesAccess) onSelectInternalStorage() else onRequestAllFilesAccess()
                        },
                        onSelectWorkspace = onSelectWorkspace,
                        onSelectMountedFolder = onSelectMountedFolder,
                        onDisconnectFolder = onDisconnectFolder,
                        onConnectPhoneFolder = onConnectPhoneFolder,
                    )

                    // Clear one-tap banner to enable full Internal Storage access when not yet granted
                    AnimatedVisibility(visible = !state.hasAllFilesAccess) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .testTag("internal_storage_permission_banner"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Storage,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(26.dp),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.internal_storage_banner_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                    Text(
                                        text = stringResource(R.string.internal_storage_banner_body),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                    )
                                }
                                Button(
                                    onClick = onRequestAllFilesAccess,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("grant_internal_storage_button"),
                                ) {
                                    Text(stringResource(R.string.action_allow_access))
                                }
                            }
                        }
                    }

                    BreadcrumbDropBar(
                        segments = state.breadcrumbs,
                        onSegmentClick = onNavigateFolder,
                    )
                }

                // Quick Drop Shelf for effortless cross-folder drag-and-drop on handheld screens
                AnimatedVisibility(visible = !showSidebar && state.showQuickShelf && !state.isSearchActive) {
                    QuickDropShelf(
                        folders = state.allFolders,
                        currentDirPath = state.currentDirPath,
                        activeRootPath = activeRootPath,
                        rootLabel = rootLabel,
                        onFolderClick = onNavigateFolder,
                    )
                }

                // First-run dismissible drag-and-drop tip banner
                AnimatedVisibility(visible = state.showDragTip && !state.isSearchActive) {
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

                if (state.items.isEmpty() && !state.isLoading) {
                    EmptyWorkspaceState(
                        title = if (state.isSearchActive) {
                            "No results for \"${state.searchQuery}\""
                        } else {
                            stringResource(R.string.empty_folder_title)
                        },
                        subtitle = if (state.isSearchActive) {
                            "Try searching by file extension like .pdf, .jpg, or .md."
                        } else {
                            stringResource(R.string.empty_folder_subtitle)
                        },
                        showCreateButton = !state.isSearchActive,
                        onCreateFolder = onRequestCreateFolder,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                } else {
                    val dragBatchFor: (FileItem) -> List<FileItem> = { item ->
                        if (item.path in state.selectedPaths && state.selectedPaths.size > 1) {
                            state.items.filter { it.path in state.selectedPaths }
                        } else {
                            listOf(item)
                        }
                    }

                    if (state.viewMode == ViewMode.LIST) {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("files_list_view"),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(state.items, key = { it.path }) { item ->
                                DraggableFileListRow(
                                    item = item,
                                    isSelected = item.path in state.selectedPaths,
                                    isMultiSelectMode = state.isMultiSelectMode,
                                    dragBatchProvider = { dragBatchFor(item) },
                                    onClick = { onOpenItem(item) },
                                    onToggleSelect = { onToggleSelect(item.path) },
                                    onMoreClick = { onOpenOptions(item) },
                                    onDropComplete = onDropComplete,
                                )
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 156.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("files_grid_view"),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(state.items, key = { it.path }) { item ->
                                DraggableFileGridCard(
                                    item = item,
                                    isSelected = item.path in state.selectedPaths,
                                    isMultiSelectMode = state.isMultiSelectMode,
                                    dragBatchProvider = { dragBatchFor(item) },
                                    onClick = { onOpenItem(item) },
                                    onToggleSelect = { onToggleSelect(item.path) },
                                    onMoreClick = { onOpenOptions(item) },
                                    onDropComplete = onDropComplete,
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
private fun EmptyWorkspaceState(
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
