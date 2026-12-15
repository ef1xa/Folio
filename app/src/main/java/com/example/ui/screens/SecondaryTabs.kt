package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddToDrive
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import com.example.ui.components.FolioDialogSectionCard
import com.example.ui.components.FolioOperationDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FileRepository
import com.example.model.FileItem
import com.example.model.FileType
import com.example.model.StorageCategoryStats
import com.example.model.StorageDrive
import com.example.model.StorageSpeedTestResult
import com.example.model.TrashEntry
import com.example.model.formatFileSize
import com.example.model.formatSpeedMBps
import com.example.model.formatTimestamp
import com.example.ui.components.DraggableFileListRow
import com.example.ui.components.fileTypeAccent
import com.example.ui.components.fileTypeIcon
import com.example.ui.dragdrop.DropTarget

private data class RecentFilterOption(
    val type: FileType?,
    val label: String,
)

@Composable
fun RecentFilesTab(
    files: List<FileItem>,
    selectedFilter: FileType?,
    tabsHeightDp: Float,
    isTabsSizeLocked: Boolean,
    onTabsHeightChange: (Float) -> Unit,
    onToggleTabsSizeLocked: () -> Unit,
    onSelectFilter: (FileType?) -> Unit,
    onOpenItem: (FileItem) -> Unit,
    onOpenOptions: (FileItem) -> Unit,
    onDropComplete: (List<FileItem>, DropTarget) -> Unit,
    dragAndDropEnabled: Boolean = true,
    showFileTimestamps: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val filters = remember {
        listOf(
            RecentFilterOption(null, "All"),
            RecentFilterOption(FileType.IMAGE, "Images"),
            RecentFilterOption(FileType.VIDEO, "Videos"),
            RecentFilterOption(FileType.AUDIO, "Audio"),
            RecentFilterOption(FileType.PDF, "PDF"),
            RecentFilterOption(FileType.WORD, "Word"),
            RecentFilterOption(FileType.EXCEL, "Excel"),
            RecentFilterOption(FileType.POWERPOINT, "Slides"),
            RecentFilterOption(FileType.MARKDOWN, "Markdown"),
            RecentFilterOption(FileType.CODE, "Code"),
            RecentFilterOption(FileType.CSV, "Tables"),
            RecentFilterOption(FileType.ARCHIVE, "Archives"),
            RecentFilterOption(FileType.APK, "APKs"),
        )
    }

    val countsByType = remember(files) {
        files.groupingBy { it.type }.eachCount()
    }

    val filtered = remember(files, selectedFilter) {
        if (selectedFilter == null) files else files.filter { it.type == selectedFilter }
    }

    Column(modifier = modifier.fillMaxSize()) {
        RecentFilterTabsTray(
            filters = filters,
            totalFilesCount = files.size,
            countsByType = countsByType,
            selectedFilter = selectedFilter,
            tabsHeightDp = tabsHeightDp,
            isSizeLocked = isTabsSizeLocked,
            onTabsHeightChange = onTabsHeightChange,
            onToggleSizeLocked = onToggleTabsSizeLocked,
            onSelectFilter = onSelectFilter,
        )

        if (filtered.isEmpty()) {
            CenteredEmptyMessage(
                icon = Icons.Rounded.History,
                title = stringResource(R.string.empty_recent_title),
                subtitle = stringResource(R.string.empty_recent_subtitle),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("recent_files_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filtered, key = { it.path }) { item ->
                    DraggableFileListRow(
                        item = item,
                        isSelected = false,
                        isMultiSelectMode = false,
                        dragBatchProvider = { listOf(item) },
                        onClick = { onOpenItem(item) },
                        onToggleSelect = {},
                        onMoreClick = { onOpenOptions(item) },
                        onDropComplete = onDropComplete,
                        selectionEnabled = false,
                        dragEnabled = dragAndDropEnabled,
                        showTimestamp = showFileTimestamps,
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentFilterTabsTray(
    filters: List<RecentFilterOption>,
    totalFilesCount: Int,
    countsByType: Map<FileType, Int>,
    selectedFilter: FileType?,
    tabsHeightDp: Float,
    isSizeLocked: Boolean,
    onTabsHeightChange: (Float) -> Unit,
    onToggleSizeLocked: () -> Unit,
    onSelectFilter: (FileType?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val minHeightDp = 48f
    val maxHeightDp = 240f
    var liveHeightDp by remember { mutableFloatStateOf(tabsHeightDp.coerceIn(minHeightDp, maxHeightDp)) }
    var isResizing by remember { mutableStateOf(false) }

    LaunchedEffect(tabsHeightDp) {
        if (!isResizing) {
            liveHeightDp = tabsHeightDp.coerceIn(minHeightDp, maxHeightDp)
        }
    }

    LaunchedEffect(isSizeLocked) {
        if (isSizeLocked) {
            isResizing = false
        }
    }

    fun cyclePresetHeight() {
        if (isSizeLocked) return
        val next = when {
            liveHeightDp < 88f -> 122f
            liveHeightDp < 176f -> 228f
            else -> 56f
        }
        liveHeightDp = next
        onTabsHeightChange(next)
    }

    val activeFilterLabel = remember(filters, selectedFilter) {
        filters.firstOrNull { it.type == selectedFilter }?.label ?: "All"
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (isResizing) 1.25.dp else 1.dp,
            color = if (isResizing) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .testTag("recent_tabs_tray"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Compact Header Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 8.dp, top = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (isResizing) {
                        "RECENT TABS · ${liveHeightDp.toInt()}dp"
                    } else {
                        "RECENT TABS · ${activeFilterLabel.uppercase()}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isResizing) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = FontWeight.SemiBold,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSizeLocked) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
                        },
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSizeLocked) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onToggleSizeLocked)
                            .testTag("recent_tabs_lock_size_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = if (isSizeLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = if (isSizeLocked) "Unlock Recent Tabs size" else "Lock Recent Tabs size",
                                tint = if (isSizeLocked) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = if (isSizeLocked) "Locked" else "Lock Size",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSizeLocked) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSizeLocked) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }

                    if (!isSizeLocked) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { cyclePresetHeight() }
                                .testTag("recent_tabs_resize_cycle_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(
                                    imageVector = if (liveHeightDp >= 176f) Icons.Rounded.UnfoldLess else Icons.Rounded.UnfoldMore,
                                    contentDescription = "Resize Recent Tabs",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = when {
                                        liveHeightDp < 88f -> "Expand"
                                        liveHeightDp < 176f -> "All"
                                        else -> "Compact"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Full-Width Adaptive Multi-Column Tabs Grid
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(liveHeightDp.dp),
            ) {
                val columns = (maxWidth / 106.dp).toInt().coerceIn(3, 6)

                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(liveHeightDp.dp)
                        .testTag("recent_filter_row"),
                ) {
                    items(filters, key = { it.label }) { option ->
                        val count = if (option.type == null) totalFilesCount else (countsByType[option.type] ?: 0)
                        RecentFilterTabTile(
                            option = option,
                            count = count,
                            selected = selectedFilter == option.type,
                            onClick = { onSelectFilter(option.type) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Full-Width Draggable Resize Handle Bar (hidden while size is locked)
            if (!isSizeLocked) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = { cyclePresetHeight() },
                            )
                        }
                        .pointerInput(density) {
                            detectVerticalDragGestures(
                                onDragStart = { isResizing = true },
                                onVerticalDrag = { change, dragAmountPx ->
                                    change.consume()
                                    val deltaDp = with(density) { dragAmountPx.toDp().value }
                                    liveHeightDp = (liveHeightDp + deltaDp).coerceIn(minHeightDp, maxHeightDp)
                                },
                                onDragEnd = {
                                    isResizing = false
                                    onTabsHeightChange(liveHeightDp)
                                },
                                onDragCancel = {
                                    isResizing = false
                                    onTabsHeightChange(liveHeightDp)
                                },
                            )
                        }
                        .testTag("recent_tabs_resize_handle"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(if (isResizing) 56.dp else 40.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (isResizing) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                }
                            ),
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun RecentFilterTabTile(
    option: RecentFilterOption,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        label = "recent_tab_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        label = "recent_tab_border",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        label = "recent_tab_fg",
    )
    val iconTint = if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else if (option.type == null) {
        MaterialTheme.colorScheme.primary
    } else {
        fileTypeAccent(option.type)
    }

    Surface(
        shape = MaterialTheme.shapes.small,
        color = bgColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .testTag("recent_tab_${option.label.lowercase()}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = if (option.type == null) Icons.Rounded.Apps else fileTypeIcon(option.type),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = option.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (count > 0) {
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecycleBinTab(
    trashEntries: List<TrashEntry>,
    recycleBinEnabled: Boolean,
    onToggleRecycleBin: (Boolean) -> Unit,
    onRestoreTrash: (TrashEntry) -> Unit,
    onDeleteForever: (TrashEntry) -> Unit,
    onEmptyTrash: () -> Unit,
    modifier: Modifier = Modifier,
    onRestoreTrashBatch: (List<TrashEntry>) -> Unit = { list -> list.forEach(onRestoreTrash) },
    onDeleteForeverBatch: (List<TrashEntry>) -> Unit = { list -> list.forEach(onDeleteForever) },
) {
    var confirmEmptyTrash by remember { mutableStateOf(false) }
    var pendingPurgeEntry by remember { mutableStateOf<TrashEntry?>(null) }
    var pendingBatchPurge by remember { mutableStateOf<List<TrashEntry>?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(trashEntries) {
        val validIds = trashEntries.mapTo(HashSet()) { it.id }
        val pruned = selectedIds.filterTo(HashSet()) { it in validIds }
        if (pruned.size != selectedIds.size) {
            selectedIds = pruned
        }
    }

    val isMultiSelectMode = selectedIds.isNotEmpty()
    val selectedEntries = remember(trashEntries, selectedIds) {
        trashEntries.filter { it.id in selectedIds }
    }
    BackHandler(enabled = isMultiSelectMode) {
        selectedIds = emptySet()
    }

    pendingBatchPurge?.let { batch ->
        FolioOperationDialog(
            onDismissRequest = { pendingBatchPurge = null },
            title = stringResource(R.string.action_delete_permanently),
            categoryLabel = "Recycle Bin",
            subtitle = "${batch.size} item(s) cannot be recovered after deletion",
            icon = Icons.Rounded.DeleteForever,
            accent = MaterialTheme.colorScheme.error,
            footer = {
                TextButton(onClick = { pendingBatchPurge = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        pendingBatchPurge = null
                        selectedIds = emptySet()
                        onDeleteForeverBatch(batch)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("confirm_purge_trash_batch"),
                ) {
                    Text("Delete ${batch.size}")
                }
            },
        ) {
            FolioDialogSectionCard(
                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.2f),
                borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.3f),
            ) {
                Text(
                    text = "Permanently remove ${batch.size} selected item(s) from your Recycle Bin? This action cannot be undone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }

    pendingPurgeEntry?.let { entry ->
        FolioOperationDialog(
            onDismissRequest = { pendingPurgeEntry = null },
            title = stringResource(R.string.action_delete_permanently),
            categoryLabel = "Recycle Bin",
            subtitle = "This item cannot be recovered after deletion",
            icon = Icons.Rounded.DeleteForever,
            accent = MaterialTheme.colorScheme.error,
            footer = {
                TextButton(onClick = { pendingPurgeEntry = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        pendingPurgeEntry = null
                        onDeleteForever(entry)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("confirm_purge_trash_item"),
                ) {
                    Text(stringResource(R.string.action_delete_permanently))
                }
            },
        ) {
            FolioDialogSectionCard(
                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.2f),
                borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.3f),
            ) {
                Text(
                    text = entry.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Permanently remove this item from your Recycle Bin? This action cannot be undone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (confirmEmptyTrash) {
        FolioOperationDialog(
            onDismissRequest = { confirmEmptyTrash = false },
            title = stringResource(R.string.action_empty_trash),
            categoryLabel = "Recycle Bin",
            subtitle = "${trashEntries.size} item(s) will be erased forever",
            icon = Icons.Rounded.DeleteSweep,
            accent = MaterialTheme.colorScheme.error,
            footer = {
                TextButton(onClick = { confirmEmptyTrash = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        confirmEmptyTrash = false
                        onEmptyTrash()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(stringResource(R.string.action_empty_trash))
                }
            },
        ) {
            FolioDialogSectionCard(
                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.2f),
                borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.3f),
            ) {
                Text(
                    text = "Permanently remove all ${trashEntries.size} item(s) in the Recycle Bin? Freed storage is reclaimed immediately and items cannot be restored.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("recycle_bin_tab"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Recycle Bin On/Off Toggle & 30-Day Retention Card
        item(key = "recycle_bin_toggle_card") {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .testTag("recycle_bin_toggle_card"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = if (recycleBinEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.recycle_bin_toggle_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(
                                if (recycleBinEnabled) {
                                    R.string.recycle_bin_toggle_subtitle_on
                                } else {
                                    R.string.recycle_bin_toggle_subtitle_off
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = recycleBinEnabled,
                        onCheckedChange = onToggleRecycleBin,
                        modifier = Modifier.testTag("recycle_bin_toggle_switch"),
                    )
                }
            }
        }

        // Section Header + Empty Bin button (weighted text column prevents button squishing/wrapping)
        item(key = "trash_header") {
            val totalTrashBytes = remember(trashEntries) { trashEntries.sumOf { it.sizeBytes } }
            Row(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (trashEntries.isEmpty()) {
                            "Deleted Items"
                        } else {
                            "${trashEntries.size} item(s) · ${formatFileSize(totalTrashBytes)}"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (trashEntries.isNotEmpty()) {
                        Text(
                            text = "Auto-deletes after ${FileRepository.TRASH_RETENTION_DAYS} days",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (trashEntries.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { confirmEmptyTrash = true },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("empty_trash_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = stringResource(R.string.action_empty_trash),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Empty Bin",
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        // Multi-select action bar when user taps any Recycle Bin item icon
        if (isMultiSelectMode) {
            item(key = "trash_multiselect_bar") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .testTag("trash_multiselect_bar"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { selectedIds = emptySet() },
                            modifier = Modifier.testTag("trash_clear_selection"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear selection",
                            )
                        }
                        Text(
                            text = "${selectedEntries.size} selected",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        IconButton(
                            onClick = {
                                selectedIds = if (selectedIds.size == trashEntries.size) {
                                    emptySet()
                                } else {
                                    trashEntries.mapTo(HashSet()) { it.id }
                                }
                            },
                            modifier = Modifier.testTag("trash_select_all"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SelectAll,
                                contentDescription = "Select all Recycle Bin items",
                            )
                        }
                        IconButton(
                            onClick = {
                                val batch = selectedEntries
                                selectedIds = emptySet()
                                onRestoreTrashBatch(batch)
                            },
                            modifier = Modifier.testTag("trash_restore_selected"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestoreFromTrash,
                                contentDescription = "Restore selected items",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(
                            onClick = { pendingBatchPurge = selectedEntries },
                            modifier = Modifier.testTag("trash_delete_selected"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteForever,
                                contentDescription = "Delete selected permanently",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }

        if (trashEntries.isEmpty()) {
            item(key = "empty_trash_card") {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .testTag("empty_trash_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        Text(
                            text = if (recycleBinEnabled) {
                                stringResource(R.string.empty_trash_title)
                            } else {
                                "Recycle Bin is turned off"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = if (recycleBinEnabled) {
                                stringResource(R.string.empty_trash_subtitle)
                            } else {
                                "Turn on the switch above to keep deleted files for 30 days before automatic removal."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            items(trashEntries, key = { it.id }) { entry ->
                val isSelected = entry.id in selectedIds
                val toggleSelection = {
                    selectedIds = if (isSelected) selectedIds - entry.id else selectedIds + entry.id
                }
                val haptics = LocalHapticFeedback.current
                val elapsedDays = ((System.currentTimeMillis() - entry.deletedAt).coerceAtLeast(0L) /
                    FileRepository.MILLIS_PER_DAY).toInt()
                val daysLeft = (FileRepository.TRASH_RETENTION_DAYS - elapsedDays).coerceAtLeast(0)
                val retentionLabel = when {
                    daysLeft <= 0 -> "Deletes today"
                    daysLeft == 1 -> "1 day left"
                    else -> "$daysLeft days left"
                }
                val cardBg by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    label = "trash_card_bg",
                )
                val badgeBg by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        fileTypeAccent(entry.type).copy(alpha = 0.13f)
                    },
                    label = "trash_badge_bg",
                )
                val badgeScale by animateFloatAsState(
                    targetValue = if (isSelected) 1.06f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "trash_badge_scale",
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cardBg,
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .combinedClickable(
                            onClick = {
                                if (isMultiSelectMode) toggleSelection()
                            },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                toggleSelection()
                            },
                        )
                        .testTag("trash_item_${entry.displayName}"),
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
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(
                                    onClickLabel = if (isSelected) "Deselect ${entry.displayName}" else "Select ${entry.displayName}",
                                ) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    toggleSelection()
                                }
                                .testTag("trash_icon_select_${entry.displayName}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .scale(badgeScale)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(badgeBg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (isSelected) Icons.Rounded.CheckCircle else fileTypeIcon(entry.type),
                                    contentDescription = if (isSelected) "Selected" else entry.displayName,
                                    tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else fileTypeAccent(entry.type),
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${formatFileSize(entry.sizeBytes)} · Deleted ${formatTimestamp(entry.deletedAt)} · $retentionLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { onRestoreTrash(entry) },
                            modifier = Modifier.testTag("restore_trash_${entry.displayName}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestoreFromTrash,
                                contentDescription = "Restore ${entry.displayName}",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(
                            onClick = { pendingPurgeEntry = entry },
                            modifier = Modifier.testTag("purge_trash_${entry.displayName}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteForever,
                                contentDescription = "Delete ${entry.displayName} permanently",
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
fun StorageAndTrashTab(
    totalBytes: Long,
    breakdown: List<StorageCategoryStats>,
    hasAllFilesAccess: Boolean,
    drives: List<StorageDrive>,
    onRequestAllFilesAccess: () -> Unit,
    onRefreshDrives: () -> Unit,
    onOpenDrive: (StorageDrive) -> Unit,
    onFormatDrive: (StorageDrive) -> Unit,
    onOpenPartitionManager: () -> Unit,
    storageCleanerEnabled: Boolean = true,
    onOpenStorageCleaner: () -> Unit = {},
    latestSpeedTestResults: Map<String, StorageSpeedTestResult> = emptyMap(),
    onOpenSpeedTest: (StorageDrive?) -> Unit = {},
    isGoogleDriveMounted: Boolean = false,
    isGoogleDriveConnecting: Boolean = false,
    googleDriveEmail: String = "",
    googleDriveUsedBytes: Long = 0L,
    googleDriveTotalBytes: Long = 0L,
    googleDriveFreeBytes: Long = 0L,
    onOpenGoogleDrive: () -> Unit = {},
    onMountGoogleDrive: () -> Unit = {},
    onUnmountGoogleDrive: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val usbDrives = remember(drives) { drives.filter { it.isRemovable } }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("storage_trash_tab"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!hasAllFilesAccess) {
            item(key = "storage_access_prompt") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(R.string.internal_storage_banner_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Text(
                            text = stringResource(R.string.internal_storage_banner_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = onRequestAllFilesAccess,
                            modifier = Modifier.testTag("storage_allow_access_button"),
                        ) {
                            Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.action_allow_access))
                        }
                    }
                }
            }
        } else {
            // Storage Breakdown Visual Card
            item(key = "storage_card") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.storage_overview_title),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                Text(
                                    text = "${breakdown.sumOf { it.fileCount }} files indexed on device",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = formatFileSize(totalBytes),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }

                        // Donut chart + Category breakdown
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            Box(
                                modifier = Modifier.size(124.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val strokeWidth = 18.dp.toPx()
                                    val inset = strokeWidth / 2f
                                    val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                                    val topLeft = Offset(inset, inset)

                                    drawArc(
                                        color = trackColor,
                                        startAngle = 0f,
                                        sweepAngle = 360f,
                                        useCenter = false,
                                        topLeft = topLeft,
                                        size = arcSize,
                                        style = Stroke(width = strokeWidth),
                                    )

                                    if (totalBytes > 0L) {
                                        var startAngle = -90f
                                        breakdown.forEach { cat ->
                                            val sweep = ((cat.bytes.toFloat() / totalBytes.toFloat()) * 360f)
                                                .coerceAtLeast(4f)
                                            drawArc(
                                                color = fileTypeAccent(cat.type),
                                                startAngle = startAngle,
                                                sweepAngle = (sweep - 2f).coerceAtLeast(2f),
                                                useCenter = false,
                                                topLeft = topLeft,
                                                size = arcSize,
                                                style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
                                            )
                                            startAngle += sweep
                                        }
                                    }
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = formatFileSize(totalBytes),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "Used",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                breakdown.take(6).forEach { cat ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(fileTypeAccent(cat.type)),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = cat.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = formatFileSize(cat.bytes),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (storageCleanerEnabled) {
                item(key = "storage_cleaner_card") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxWidth()
                            .testTag("storage_cleaner_card"),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoFixHigh,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Storage Cleaner",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "Find exact duplicate files, large files & empty folders",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            FilledTonalButton(
                                onClick = onOpenStorageCleaner,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("open_storage_cleaner_button"),
                            ) {
                                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Open Storage Cleaner")
                            }
                        }
                    }
                }
            }
        }

        // Storage Speed Test Card (Internal + All Connected USB / SD Drives)
        item(key = "storage_speed_test_card") {
            val latestAny = remember(latestSpeedTestResults) {
                latestSpeedTestResults.values.maxByOrNull { it.testedAtMillis }
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .testTag("storage_speed_test_card"),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.tertiaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.storage_speed_test_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (latestAny != null) {
                                    "${latestAny.driveLabel}: W ${formatSpeedMBps(latestAny.seqWriteMBps)} · R ${formatSpeedMBps(latestAny.seqReadMBps)}"
                                } else {
                                    "Benchmark sequential & 4K I/O on ${drives.size} drive${if (drives.size == 1) "" else "s"}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Button(
                        onClick = { onOpenSpeedTest(null) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_storage_speed_test_button"),
                    ) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.action_open_speed_test))
                    }
                }
            }
        }

        // Google Drive External Drive Card
        item(key = "google_drive_external_card") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isGoogleDriveMounted) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                ),
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .testTag("google_drive_external_card"),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = if (isGoogleDriveMounted) Icons.Rounded.CloudDone else Icons.Rounded.AddToDrive,
                                contentDescription = "Google Drive external drive",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column {
                                Text(
                                    text = "Google Drive",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = if (isGoogleDriveMounted && googleDriveEmail.isNotBlank()) {
                                        googleDriveEmail
                                    } else {
                                        "Cloud External Drive"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (isGoogleDriveMounted) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                        ) {
                            Text(
                                text = if (isGoogleDriveMounted) "Mounted" else "Not Mounted",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isGoogleDriveMounted) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }

                    if (isGoogleDriveMounted) {
                        if (googleDriveTotalBytes > 0L) {
                            val ratio = (googleDriveUsedBytes.toFloat() / googleDriveTotalBytes.toFloat()).coerceIn(0f, 1f)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "${formatFileSize(googleDriveUsedBytes)} of ${formatFileSize(googleDriveTotalBytes)} used",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (googleDriveFreeBytes > 0L) {
                                        Text(
                                            text = "${formatFileSize(googleDriveFreeBytes)} free",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onOpenGoogleDrive,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("storage_open_gdrive_button"),
                            ) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open Drive", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onUnmountGoogleDrive,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("storage_unmount_gdrive_button"),
                            ) {
                                Icon(Icons.Rounded.CloudOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Unmount", maxLines = 1)
                            }
                        }
                    } else {
                        Text(
                            text = "Mount your Google Drive as an external drive to browse folders, preview & print, and copy or move files directly between local, USB, and cloud storage.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onMountGoogleDrive,
                                enabled = !isGoogleDriveConnecting,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("storage_mount_gdrive_button"),
                            ) {
                                if (isGoogleDriveConnecting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Mounting…", maxLines = 1)
                                } else {
                                    Icon(Icons.Rounded.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Mount Drive", maxLines = 1)
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenGoogleDrive,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("storage_open_gdrive_tab_button"),
                            ) {
                                Text("Open", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // USB & External Drives Card with Format Option
        item(key = "usb_drives_card") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .testTag("usb_drives_card"),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Usb,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                            )
                            Text(
                                text = stringResource(R.string.usb_drives_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        TextButton(
                            onClick = onRefreshDrives,
                            modifier = Modifier.testTag("refresh_usb_drives_button"),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.action_refresh_drives))
                        }
                    }

                    if (usbDrives.isEmpty()) {
                        Text(
                            text = "No USB drive detected. Plug in a USB-C / OTG flash drive or SD card to mount and browse files directly inside Folio.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = onRefreshDrives,
                            modifier = Modifier.testTag("usb_scan_drives_button"),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Scan for USB Drives")
                        }
                    } else {
                        usbDrives.forEach { drive ->
                            var showDriveMenu by remember(drive.id) { mutableStateOf(false) }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("usb_drive_item_${drive.id}"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Usb,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = drive.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val subtitle = if (drive.totalBytes > 0L) {
                                                "${formatFileSize(drive.usedBytes)} used of ${formatFileSize(drive.totalBytes)} · ${drive.stateLabel}"
                                            } else {
                                                drive.stateLabel
                                            }
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        // Separate overflow menu for destructive formatting so it is never triggered by mounting/opening
                                        Box {
                                            IconButton(
                                                onClick = { showDriveMenu = true },
                                                modifier = Modifier.testTag("usb_drive_menu_${drive.id}"),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.MoreVert,
                                                    contentDescription = "Drive options for ${drive.label}",
                                                )
                                            }
                                            DropdownMenu(
                                                expanded = showDriveMenu,
                                                onDismissRequest = { showDriveMenu = false },
                                            ) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(stringResource(R.string.action_test_drive_speed))
                                                    },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Speed,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.tertiary,
                                                        )
                                                    },
                                                    onClick = {
                                                        showDriveMenu = false
                                                        onOpenSpeedTest(drive)
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            text = stringResource(R.string.action_format_usb_option),
                                                            color = MaterialTheme.colorScheme.error,
                                                        )
                                                    },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = Icons.Rounded.CleaningServices,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.error,
                                                        )
                                                    },
                                                    onClick = {
                                                        showDriveMenu = false
                                                        onFormatDrive(drive)
                                                    },
                                                )
                                            }
                                        }
                                    }

                                    if (drive.totalBytes > 0L) {
                                        val ratio = (drive.usedBytes.toFloat() / drive.totalBytes.toFloat()).coerceIn(0f, 1f)
                                        LinearProgressIndicator(
                                            progress = { ratio },
                                            color = MaterialTheme.colorScheme.tertiary,
                                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(3.dp)),
                                        )
                                    }

                                    // Primary action is strictly mounting / opening the USB drive
                                    Button(
                                        onClick = { onOpenDrive(drive) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("open_usb_drive_${drive.id}"),
                                    ) {
                                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = when {
                                                drive.isMounted && drive.isDirectlyAccessible -> stringResource(R.string.action_open_drive)
                                                drive.needsSafGrant -> "Unlock & Open Drive"
                                                else -> stringResource(R.string.action_mount_drive)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    // Dedicated separate Partition & Format Manager section
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Partition & Format Manager",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Text(
                                text = "Quick Format · FAT32 & exFAT partitions",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onOpenPartitionManager,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                            modifier = Modifier.testTag("separate_format_usb_button"),
                        ) {
                            Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_partition_format))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CenteredEmptyMessage(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(52.dp),
            )
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
