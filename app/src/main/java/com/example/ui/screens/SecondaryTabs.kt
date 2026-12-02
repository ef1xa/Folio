package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.example.model.TrashEntry
import com.example.model.formatFileSize
import com.example.model.formatTimestamp
import com.example.ui.components.DraggableFileListRow
import com.example.ui.components.fileTypeAccent
import com.example.ui.components.fileTypeIcon
import com.example.ui.dragdrop.DropTarget

@Composable
fun RecentFilesTab(
    files: List<FileItem>,
    selectedFilter: FileType?,
    onSelectFilter: (FileType?) -> Unit,
    onOpenItem: (FileItem) -> Unit,
    onOpenOptions: (FileItem) -> Unit,
    onDropComplete: (List<FileItem>, DropTarget) -> Unit,
    dragAndDropEnabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val filters = listOf(
        null to "All",
        FileType.IMAGE to "Images",
        FileType.VIDEO to "Videos",
        FileType.AUDIO to "Audio",
        FileType.PDF to "PDF",
        FileType.WORD to "Word",
        FileType.EXCEL to "Excel",
        FileType.POWERPOINT to "Slides",
        FileType.MARKDOWN to "Markdown",
        FileType.CODE to "Code",
        FileType.CSV to "Tables",
        FileType.ARCHIVE to "Archives",
        FileType.APK to "APKs",
    )

    val filtered = remember(files, selectedFilter) {
        if (selectedFilter == null) files else files.filter { it.type == selectedFilter }
    }

    Column(modifier = modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.testTag("recent_filter_row"),
        ) {
            items(filters) { (type, label) ->
                FilterChip(
                    selected = selectedFilter == type,
                    onClick = { onSelectFilter(type) },
                    label = { Text(label) },
                )
            }
        }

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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 100.dp),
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
                    )
                }
            }
        }
    }
}

@Composable
fun RecycleBinTab(
    trashEntries: List<TrashEntry>,
    recycleBinEnabled: Boolean,
    onToggleRecycleBin: (Boolean) -> Unit,
    onRestoreTrash: (TrashEntry) -> Unit,
    onDeleteForever: (TrashEntry) -> Unit,
    onEmptyTrash: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmEmptyTrash by remember { mutableStateOf(false) }
    var pendingPurgeEntry by remember { mutableStateOf<TrashEntry?>(null) }

    pendingPurgeEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingPurgeEntry = null },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp),
                )
            },
            title = { Text(stringResource(R.string.action_delete_permanently)) },
            text = {
                Text("Permanently delete \"${entry.displayName}\" from the Recycle Bin? This cannot be undone.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingPurgeEntry = null
                        onDeleteForever(entry)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_purge_trash_item"),
                ) {
                    Text(stringResource(R.string.action_delete_permanently))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPurgeEntry = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (confirmEmptyTrash) {
        AlertDialog(
            onDismissRequest = { confirmEmptyTrash = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp),
                )
            },
            title = { Text(stringResource(R.string.action_empty_trash)) },
            text = { Text("Permanently remove all ${trashEntries.size} item(s) in the Recycle Bin? This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmEmptyTrash = false
                        onEmptyTrash()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.action_empty_trash))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmptyTrash = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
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
                shape = RoundedCornerShape(20.dp),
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

        // Section Header + Empty Recycle Bin button
        item(key = "trash_header") {
            val totalTrashBytes = remember(trashEntries) { trashEntries.sumOf { it.sizeBytes } }
            Row(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = if (trashEntries.isEmpty()) {
                            "Deleted Items"
                        } else {
                            "${trashEntries.size} item(s) · ${formatFileSize(totalTrashBytes)}"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (trashEntries.isNotEmpty()) {
                        Text(
                            text = "Items are automatically removed after ${FileRepository.TRASH_RETENTION_DAYS} days",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (trashEntries.isNotEmpty()) {
                    TextButton(
                        onClick = { confirmEmptyTrash = true },
                        modifier = Modifier.testTag("empty_trash_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_empty_trash),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        if (trashEntries.isEmpty()) {
            item(key = "empty_trash_card") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.size(48.dp),
                        )
                        Text(
                            text = if (recycleBinEnabled) {
                                stringResource(R.string.empty_trash_title)
                            } else {
                                "Recycle Bin is turned off"
                            },
                            style = MaterialTheme.typography.titleMedium,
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
                val elapsedDays = ((System.currentTimeMillis() - entry.deletedAt).coerceAtLeast(0L) /
                    FileRepository.MILLIS_PER_DAY).toInt()
                val daysLeft = (FileRepository.TRASH_RETENTION_DAYS - elapsedDays).coerceAtLeast(0)
                val retentionLabel = when {
                    daysLeft <= 0 -> "Deletes today"
                    daysLeft == 1 -> "1 day left"
                    else -> "$daysLeft days left"
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .testTag("trash_item_${entry.displayName}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(fileTypeAccent(entry.type).copy(alpha = 0.13f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = fileTypeIcon(entry.type),
                                contentDescription = null,
                                tint = fileTypeAccent(entry.type),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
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
    appLoggingEnabled: Boolean,
    appLogCount: Int,
    onRequestAllFilesAccess: () -> Unit,
    onRefreshDrives: () -> Unit,
    onOpenDrive: (StorageDrive) -> Unit,
    onFormatDrive: (StorageDrive) -> Unit,
    onOpenPartitionManager: () -> Unit,
    onToggleAppLogging: (Boolean) -> Unit,
    onOpenAppLogs: () -> Unit,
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

        // Whole-App Logging Option Card
        item(key = "app_logging_card") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .testTag("app_logging_card"),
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
                        Icon(
                            imageVector = Icons.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.app_logging_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.app_logging_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = appLoggingEnabled,
                            onCheckedChange = onToggleAppLogging,
                            modifier = Modifier.testTag("storage_app_logging_switch"),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (appLoggingEnabled) {
                                "Recording · $appLogCount event(s)"
                            } else {
                                "Off · $appLogCount saved event(s)"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (appLoggingEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        FilledTonalButton(
                            onClick = onOpenAppLogs,
                            modifier = Modifier.testTag("open_app_logs_button"),
                        ) {
                            Icon(Icons.Rounded.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_view_app_logs))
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
