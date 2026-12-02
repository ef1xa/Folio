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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.StarOutline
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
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
    modifier: Modifier = Modifier,
) {
    val filters = listOf(
        null to "All",
        FileType.IMAGE to "Images",
        FileType.PDF to "PDF",
        FileType.WORD to "Word",
        FileType.EXCEL to "Excel",
        FileType.POWERPOINT to "Slides",
        FileType.MARKDOWN to "Markdown",
        FileType.CODE to "Code",
        FileType.CSV to "Tables",
        FileType.AUDIO to "Audio",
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
                    )
                }
            }
        }
    }
}

@Composable
fun StarredItemsTab(
    items: List<FileItem>,
    onOpenItem: (FileItem) -> Unit,
    onOpenOptions: (FileItem) -> Unit,
    onDropComplete: (List<FileItem>, DropTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) {
        CenteredEmptyMessage(
            icon = Icons.Rounded.StarOutline,
            title = stringResource(R.string.empty_starred_title),
            subtitle = stringResource(R.string.empty_starred_subtitle),
            modifier = modifier.fillMaxSize(),
        )
    } else {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .testTag("starred_items_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items, key = { it.path }) { item ->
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
                )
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
    trashEntries: List<TrashEntry>,
    onRequestAllFilesAccess: () -> Unit,
    onRefreshDrives: () -> Unit,
    onOpenDrive: (StorageDrive) -> Unit,
    onFormatDrive: (StorageDrive) -> Unit,
    onReadUsbLog: () -> String,
    onOpenSystemStorageSettings: () -> Unit,
    onRestoreTrash: (TrashEntry) -> Unit,
    onDeleteForever: (TrashEntry) -> Unit,
    onEmptyTrash: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmEmptyTrash by remember { mutableStateOf(false) }
    var usbLogText by remember { mutableStateOf<String?>(null) }
    val clipboardManager = LocalClipboardManager.current
    val usbDrives = remember(drives) { drives.filter { it.isRemovable } }

    usbLogText?.let { logText ->
        AlertDialog(
            onDismissRequest = { usbLogText = null },
            title = { Text("USB Drive Diagnostic Log") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    SelectionContainer {
                        Text(
                            text = logText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(logText))
                        usbLogText = null
                    },
                    modifier = Modifier.testTag("copy_usb_log_button"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy Log")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { usbLogText = onReadUsbLog() }) {
                        Text("Refresh")
                    }
                    TextButton(onClick = { usbLogText = null }) {
                        Text("Close")
                    }
                }
            },
        )
    }

    if (confirmEmptyTrash) {
        AlertDialog(
            onDismissRequest = { confirmEmptyTrash = false },
            title = { Text(stringResource(R.string.action_empty_trash)) },
            text = { Text("Permanently remove all ${trashEntries.size} item(s) in Trash? This cannot be undone.") },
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = { usbLogText = onReadUsbLog() },
                                modifier = Modifier.testTag("usb_diagnostic_log_button"),
                            ) {
                                Icon(Icons.Rounded.BugReport, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("USB Log")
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

                        // Dedicated separate Format Drive section, fully detached from drive mounting/browsing
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Drive Formatting",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(
                                    text = "Erase or format a connected USB drive separately from browsing",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = { onFormatDrive(usbDrives.first()) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                                modifier = Modifier.testTag("separate_format_usb_button"),
                            ) {
                                Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_format_drive))
                            }
                        }
                    }
                }
            }
        }

        // Recycle Bin / Trash Header
        item(key = "trash_header") {
            Row(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        text = "${stringResource(R.string.trash_section_title)} (${trashEntries.size})",
                        style = MaterialTheme.typography.titleLarge,
                    )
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
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.empty_trash_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.empty_trash_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            items(trashEntries, key = { it.id }) { entry ->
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
                                text = "${formatFileSize(entry.sizeBytes)} · Deleted ${formatTimestamp(entry.deletedAt)}",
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
                            onClick = { onDeleteForever(entry) },
                            modifier = Modifier.testTag("purge_trash_${entry.displayName}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteForever,
                                contentDescription = "Delete ${entry.displayName} forever",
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
