package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.BreadcrumbSegment
import com.example.model.ClipboardMode
import com.example.model.FileClipboard
import com.example.model.FileItem
import com.example.model.StorageDrive
import com.example.model.formatFileSize
import com.example.ui.dragdrop.DropTarget
import com.example.ui.dragdrop.LocalDragDropController
import com.example.ui.dragdrop.RegisterDropTargetEffect
import com.example.ui.dragdrop.dropTargetBounds
import com.example.ui.theme.FolderAmber
import com.example.viewmodel.DriveClipboard

@Composable
fun DriveSelectorBar(
    drives: List<StorageDrive>,
    activeDriveId: String,
    onSelectDrive: (StorageDrive) -> Unit,
    isGoogleDriveSelected: Boolean = false,
    isGoogleDriveMounted: Boolean = false,
    googleDriveFreeBytes: Long = 0L,
    googleDriveFolderName: String = "My Drive",
    dragAndDropEnabled: Boolean = false,
    onOpenGoogleDriveDisk: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (drives.isEmpty() && onOpenGoogleDriveDisk == null) return
    val controller = LocalDragDropController.current

    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("drive_selector_bar"),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(drives, key = { it.id }) { drive ->
            val selected = !isGoogleDriveSelected && drive.id == activeDriveId
            val accent = when {
                drive.isRoot -> MaterialTheme.colorScheme.error
                drive.isRemovable -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.primary
            }
            val resolvedRootPath = remember(drive.rootPath, drive.safTreeUri) {
                drive.rootPath ?: drive.safTreeUri?.let { tree ->
                    runCatching {
                        val uri = android.net.Uri.parse(tree)
                        android.provider.DocumentsContract.buildDocumentUriUsingTree(
                            uri,
                            android.provider.DocumentsContract.getTreeDocumentId(uri),
                        ).toString()
                    }.getOrNull()
                }
            }
            val dropTarget = remember(drive.id, drive.label, resolvedRootPath, drive.safTreeUri) {
                resolvedRootPath?.let { root ->
                    DropTarget.DriveChipTarget(
                        key = "drive_chip_target_${drive.id}",
                        driveId = drive.id,
                        driveLabel = drive.label,
                        rootPath = root,
                        safTreeUri = drive.safTreeUri,
                    )
                }
            }
            val canAcceptDrop = dragAndDropEnabled && !selected && drive.isDirectlyAccessible && dropTarget != null
            if (dropTarget != null) {
                RegisterDropTargetEffect(target = dropTarget, enabled = canAcceptDrop)
            }
            val isHovered = canAcceptDrop && dropTarget != null && controller.isTargetHovered(dropTarget.key)
            val isDragHint = canAcceptDrop && controller.isDragging && !isHovered
            val chipScale by animateFloatAsState(
                targetValue = if (isHovered) 1.07f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                label = "drive_chip_scale",
            )
            val chipBg by animateColorAsState(
                targetValue = when {
                    isHovered -> accent
                    selected -> accent
                    isDragHint -> accent.copy(alpha = 0.14f)
                    else -> MaterialTheme.colorScheme.surface
                },
                label = "drive_chip_bg",
            )
            val chipBorder = when {
                isHovered -> accent
                selected -> accent
                isDragHint -> accent.copy(alpha = 0.7f)
                else -> MaterialTheme.colorScheme.outlineVariant
            }
            val highlighted = selected || isHovered

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = chipBg,
                border = BorderStroke(
                    width = if (isHovered || isDragHint) 1.75.dp else 1.dp,
                    color = chipBorder,
                ),
                modifier = Modifier
                    .scale(chipScale)
                    .then(
                        if (canAcceptDrop && dropTarget != null) {
                            Modifier.dropTargetBounds(controller, dropTarget, enabled = true)
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelectDrive(drive) }
                    .testTag("drive_chip_${drive.id}"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = when {
                            drive.isRoot -> Icons.Rounded.AdminPanelSettings
                            drive.isRemovable -> Icons.Rounded.Usb
                            else -> Icons.Rounded.Storage
                        },
                        contentDescription = null,
                        tint = if (highlighted) MaterialTheme.colorScheme.onPrimary else accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Column {
                        Text(
                            text = if (isHovered) "${drive.label} · Drop" else drive.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subtext = when {
                            isHovered -> "Release to transfer"
                            drive.isRoot -> "Superuser"
                            drive.totalBytes > 0L -> "${formatFileSize(drive.freeBytes)} free"
                            drive.needsSafGrant || !drive.isMounted -> drive.stateLabel
                            else -> null
                        }
                        if (subtext != null) {
                            Text(
                                text = subtext,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (highlighted) {
                                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }
        }

        if (onOpenGoogleDriveDisk != null) {
            item(key = "google_drive_online_disk") {
                val cloudAccent = MaterialTheme.colorScheme.secondary
                val gdriveTarget = remember(googleDriveFolderName, isGoogleDriveMounted) {
                    DropTarget.GoogleDriveChipTarget(
                        folderName = googleDriveFolderName,
                        isConnected = isGoogleDriveMounted,
                    )
                }
                val canDropToDrive = dragAndDropEnabled && !isGoogleDriveSelected
                RegisterDropTargetEffect(target = gdriveTarget, enabled = canDropToDrive)
                val isHovered = canDropToDrive && controller.isTargetHovered(gdriveTarget.key)
                val isDragHint = canDropToDrive && controller.isDragging && !controller.isDraggingDriveEntries && !isHovered
                val chipScale by animateFloatAsState(
                    targetValue = if (isHovered) 1.07f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                    label = "gdrive_chip_scale",
                )
                val highlighted = isGoogleDriveSelected || isHovered
                val chipBg by animateColorAsState(
                    targetValue = when {
                        highlighted -> cloudAccent
                        isDragHint -> cloudAccent.copy(alpha = 0.2f)
                        isGoogleDriveMounted -> cloudAccent.copy(alpha = 0.12f)
                        else -> MaterialTheme.colorScheme.surface
                    },
                    label = "gdrive_chip_bg",
                )
                val chipBorder = when {
                    highlighted -> cloudAccent
                    isDragHint -> cloudAccent
                    isGoogleDriveMounted -> cloudAccent.copy(alpha = 0.6f)
                    else -> MaterialTheme.colorScheme.outlineVariant
                }
                val primaryTextColor = if (highlighted) {
                    MaterialTheme.colorScheme.onSecondary
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                val secondaryTextColor = when {
                    highlighted -> MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.85f)
                    isGoogleDriveMounted -> cloudAccent
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = chipBg,
                    border = BorderStroke(
                        width = if (isHovered || isDragHint) 1.75.dp else 1.dp,
                        color = chipBorder,
                    ),
                    modifier = Modifier
                        .scale(chipScale)
                        .dropTargetBounds(controller, gdriveTarget, enabled = canDropToDrive)
                        .clickable(onClick = onOpenGoogleDriveDisk)
                        .testTag("drive_chip_google_drive"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (isGoogleDriveMounted) Icons.Rounded.CloudDone else Icons.Rounded.Cloud,
                            contentDescription = "Google Drive online disk",
                            tint = if (highlighted) MaterialTheme.colorScheme.onSecondary else cloudAccent,
                            modifier = Modifier.size(16.dp),
                        )
                        Column {
                            Text(
                                text = if (isHovered) "Google Drive · Drop" else "Google Drive",
                                style = MaterialTheme.typography.labelLarge,
                                color = primaryTextColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when {
                                    isHovered && isGoogleDriveMounted -> "Upload to $googleDriveFolderName"
                                    isHovered -> "Drop to upload / send"
                                    isGoogleDriveMounted && googleDriveFreeBytes > 0L -> "${formatFileSize(googleDriveFreeBytes)} free"
                                    isGoogleDriveMounted -> "Mounted"
                                    else -> "External Drive"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = secondaryTextColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ClipboardActionBar(
    clipboard: FileClipboard,
    destinationFolderName: String,
    isInFilesBrowser: Boolean,
    isViewingGoogleDrive: Boolean = false,
    isGoogleDriveConnected: Boolean = false,
    googleDriveFolderName: String = "My Drive",
    isBusy: Boolean = false,
    onPasteHere: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isCut = clipboard.mode == ClipboardMode.CUT
    val count = clipboard.items.size
    val itemSummary = if (count == 1) {
        "\"${clipboard.items.first().name}\""
    } else {
        "$count items"
    }
    val sizeSuffix = if (clipboard.totalBytes > 0L) " · ${formatFileSize(clipboard.totalBytes)}" else ""
    val canPasteNow = !isBusy && (!isViewingGoogleDrive || isGoogleDriveConnected)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isCut) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        border = BorderStroke(
            width = 1.25.dp,
            color = if (isCut) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
        ),
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("clipboard_paste_bar"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (isCut) Icons.Rounded.ContentCut else Icons.Rounded.ContentCopy,
                contentDescription = null,
                tint = if (isCut) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isCut) "Cut: $itemSummary$sizeSuffix" else "Copy: $itemSummary$sizeSuffix",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        !isInFilesBrowser -> "Tap Open Files to pick a local or Drive folder"
                        isViewingGoogleDrive && isGoogleDriveConnected ->
                            "Target: Google Drive · $googleDriveFolderName"
                        isViewingGoogleDrive ->
                            "Sign in to Google Drive above to transfer here"
                        else ->
                            "Target: $destinationFolderName · or switch to Google Drive"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Button(
                onClick = onPasteHere,
                enabled = canPasteNow,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag("paste_here_button"),
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = when {
                        !isInFilesBrowser -> "Open Files"
                        isViewingGoogleDrive && isCut -> "Move to Drive"
                        isViewingGoogleDrive -> "Paste to Drive"
                        else -> stringResource(R.string.action_paste_here)
                    },
                    maxLines = 1,
                )
            }
            IconButton(
                onClick = onClear,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Cancel clipboard", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun DriveClipboardActionBar(
    clipboard: DriveClipboard,
    localDestinationName: String,
    driveDestinationName: String,
    isInFilesBrowser: Boolean,
    isViewingGoogleDrive: Boolean,
    isDriveTrashSection: Boolean,
    isBusy: Boolean,
    onPasteHere: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isCut = clipboard.mode == ClipboardMode.CUT
    val count = clipboard.items.size
    val itemSummary = if (count == 1) {
        "\"${clipboard.items.first().name}\""
    } else {
        "$count Drive items"
    }
    val sizeSuffix = if (clipboard.totalBytes > 0L) " · ${formatFileSize(clipboard.totalBytes)}" else ""
    val canPaste = !isBusy && !(isInFilesBrowser && isViewingGoogleDrive && isDriveTrashSection)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isCut) {
            MaterialTheme.colorScheme.tertiaryContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        border = BorderStroke(
            width = 1.25.dp,
            color = if (isCut) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
        ),
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("drive_clipboard_paste_bar"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (isCut) Icons.Rounded.ContentCut else Icons.Rounded.CloudDone,
                contentDescription = null,
                tint = if (isCut) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isCut) "Move from Drive: $itemSummary$sizeSuffix" else "Copy from Drive: $itemSummary$sizeSuffix",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        !isInFilesBrowser -> "Tap Open Files to pick a local or Drive folder"
                        isViewingGoogleDrive && isDriveTrashSection -> "Switch out of Drive Trash to paste"
                        isViewingGoogleDrive -> "Target: Google Drive · $driveDestinationName"
                        else -> "Target: Local · $localDestinationName"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Button(
                onClick = onPasteHere,
                enabled = canPaste,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag("drive_paste_here_button"),
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = when {
                        !isInFilesBrowser -> "Open Files"
                        !isViewingGoogleDrive && isCut -> "Move Here"
                        !isViewingGoogleDrive -> "Paste Here"
                        isCut -> "Move Here"
                        else -> "Paste Here"
                    },
                    maxLines = 1,
                )
            }
            IconButton(
                onClick = onClear,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Cancel Drive clipboard", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun BreadcrumbDropBar(
    segments: List<BreadcrumbSegment>,
    onSegmentClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val controller = LocalDragDropController.current

    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("breadcrumb_bar"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(segments, key = { _, seg -> seg.path }) { index, segment ->
            val isLast = index == segments.lastIndex
            val dropTarget = remember(segment.path, segment.name) {
                DropTarget.FolderTarget(
                    key = "crumb_${segment.path}",
                    folderPath = segment.path,
                    folderName = segment.name,
                    priority = 2,
                )
            }
            RegisterDropTargetEffect(target = dropTarget, enabled = !isLast)
            val isHovered = !isLast && controller.isTargetHovered(dropTarget.key)

            val bgColor by animateColorAsState(
                targetValue = when {
                    isHovered -> MaterialTheme.colorScheme.primary
                    isLast -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                },
                label = "crumb_bg",
            )
            val contentColor by animateColorAsState(
                targetValue = when {
                    isHovered -> MaterialTheme.colorScheme.onPrimary
                    isLast -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                label = "crumb_fg",
            )
            val scale by animateFloatAsState(
                targetValue = if (isHovered) 1.07f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                label = "crumb_scale",
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = bgColor,
                border = BorderStroke(
                    width = if (isHovered) 1.5.dp else 1.dp,
                    color = if (isHovered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .scale(scale)
                    .then(
                        if (!isLast) {
                            Modifier.dropTargetBounds(controller, dropTarget)
                        } else {
                            Modifier
                        }
                    )
                    .clickable(enabled = !isLast) { onSegmentClick(segment.path) }
                    .testTag("breadcrumb_${segment.name}"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (segment.isRoot) {
                        Icon(
                            imageVector = Icons.Rounded.Storage,
                            contentDescription = segment.name,
                            tint = contentColor,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = if (isHovered) "${segment.name} · Drop" else segment.name,
                        style = MaterialTheme.typography.labelLarge,
                        color = contentColor,
                        maxLines = 1,
                    )
                }
            }

            if (!isLast) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private data class ShelfFolderEntry(
    val key: String,
    val path: String,
    val label: String,
    val isHome: Boolean,
    val isPinned: Boolean = false,
)

@Composable
fun PinnedFoldersBar(
    pinnedFolders: List<FileItem>,
    currentDirPath: String,
    onFolderClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (pinnedFolders.isEmpty()) return

    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("pinned_folders_bar"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(pinnedFolders, key = { "pin_bar_${it.path}" }) { folder ->
            val isCurrent = folder.path == currentDirPath
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .clickable { onFolderClick(folder.path) }
                    .testTag("pinned_bar_${folder.name}"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun QuickDropShelf(
    folders: List<FileItem>,
    pinnedFolders: List<FileItem>,
    pinnedFoldersEnabled: Boolean,
    currentDirPath: String,
    activeRootPath: String,
    rootLabel: String,
    shelfHeightDp: Float,
    isSizeLocked: Boolean,
    onShelfHeightChange: (Float) -> Unit,
    onToggleSizeLocked: () -> Unit,
    onFolderClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val controller = LocalDragDropController.current
    val density = LocalDensity.current

    val entries = remember(folders, pinnedFolders, pinnedFoldersEnabled, currentDirPath, activeRootPath, rootLabel) {
        buildList {
            val seenPaths = mutableSetOf<String>()
            if (pinnedFoldersEnabled) {
                pinnedFolders
                    .filter { it.path != currentDirPath }
                    .forEach { pinned ->
                        if (seenPaths.add(pinned.path)) {
                            add(
                                ShelfFolderEntry(
                                    key = "shelf_pin_${pinned.path}",
                                    path = pinned.path,
                                    label = pinned.name,
                                    isHome = false,
                                    isPinned = true,
                                )
                            )
                        }
                    }
            }
            if (currentDirPath != activeRootPath && seenPaths.add(activeRootPath)) {
                add(
                    ShelfFolderEntry(
                        key = "shelf_root_target",
                        path = activeRootPath,
                        label = rootLabel,
                        isHome = true,
                    )
                )
            }
            folders
                .filter { it.path != currentDirPath && it.path !in seenPaths }
                .take(24)
                .forEach { folder ->
                    seenPaths.add(folder.path)
                    add(
                        ShelfFolderEntry(
                            key = "shelf_${folder.path}",
                            path = folder.path,
                            label = folder.name,
                            isHome = false,
                        )
                    )
                }
        }
    }
    if (entries.isEmpty()) return

    val minHeightDp = 52f
    val maxHeightDp = 260f
    var liveHeightDp by remember { mutableFloatStateOf(shelfHeightDp.coerceIn(minHeightDp, maxHeightDp)) }
    var isResizing by remember { mutableStateOf(false) }

    LaunchedEffect(shelfHeightDp) {
        if (!isResizing) {
            liveHeightDp = shelfHeightDp.coerceIn(minHeightDp, maxHeightDp)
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
            liveHeightDp < 92f -> 124f
            liveHeightDp < 168f -> 204f
            else -> 60f
        }
        liveHeightDp = next
        onShelfHeightChange(next)
    }

    Surface(
        color = if (controller.isDragging) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (isResizing || controller.isDragging) 1.25.dp else 1.dp,
            color = if (isResizing || controller.isDragging) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .testTag("quick_drop_shelf_container"),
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
                    text = when {
                        controller.isDragging -> "DROP INTO ANY FOLDER"
                        isResizing -> "${stringResource(R.string.quick_folders_label).uppercase()} · ${liveHeightDp.toInt()}dp"
                        else -> "${stringResource(R.string.quick_folders_label).uppercase()} (${entries.size})"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (controller.isDragging || isResizing) {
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
                            .testTag("quick_shelf_lock_size_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = if (isSizeLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = if (isSizeLocked) "Unlock Quick Drop Shelf size" else "Lock Quick Drop Shelf size",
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
                                .testTag("quick_shelf_resize_cycle_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(
                                    imageVector = if (liveHeightDp >= 168f) Icons.Rounded.UnfoldLess else Icons.Rounded.UnfoldMore,
                                    contentDescription = "Resize Quick Drop Shelf",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = when {
                                        liveHeightDp < 92f -> "Expand"
                                        liveHeightDp < 168f -> "More"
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

            // Full-Width Adaptive Multi-Column Drop Grid
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(liveHeightDp.dp),
            ) {
                val maxCols = (maxWidth / 118.dp).toInt().coerceIn(2, 5)
                val columns = minOf(entries.size, maxCols).coerceAtLeast(1)

                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(liveHeightDp.dp)
                        .testTag("quick_drop_shelf"),
                ) {
                    items(entries, key = { it.key }) { entry ->
                        QuickShelfPill(
                            key = entry.key,
                            folderPath = entry.path,
                            label = entry.label,
                            isHome = entry.isHome,
                            isPinned = entry.isPinned,
                            onClick = { onFolderClick(entry.path) },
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
                                    onShelfHeightChange(liveHeightDp)
                                },
                                onDragCancel = {
                                    isResizing = false
                                    onShelfHeightChange(liveHeightDp)
                                },
                            )
                        }
                        .testTag("quick_shelf_resize_handle"),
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
private fun QuickShelfPill(
    key: String,
    folderPath: String,
    label: String,
    isHome: Boolean,
    isPinned: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val controller = LocalDragDropController.current
    val target = remember(key, folderPath, label) {
        DropTarget.FolderTarget(
            key = key,
            folderPath = folderPath,
            folderName = label,
            priority = 2,
        )
    }
    RegisterDropTargetEffect(target = target)
    val isHovered = controller.isTargetHovered(target.key)
    val isDragging = controller.isDragging

    val scale by animateFloatAsState(
        targetValue = if (isHovered) 1.04f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "shelf_pill_scale",
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            isHovered -> MaterialTheme.colorScheme.primary
            isDragging -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            isPinned -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
            else -> MaterialTheme.colorScheme.surface
        },
        label = "shelf_pill_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isHovered -> MaterialTheme.colorScheme.primary
            isDragging -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            isPinned -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        label = "shelf_pill_border",
    )

    Surface(
        shape = MaterialTheme.shapes.small,
        color = bgColor,
        border = BorderStroke(if (isHovered || isDragging) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .scale(scale)
            .dropTargetBounds(controller, target)
            .clickable(onClick = onClick)
            .testTag("shelf_folder_$label"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = when {
                    isPinned -> Icons.Rounded.PushPin
                    isHome -> Icons.Rounded.Storage
                    isHovered -> Icons.Rounded.FolderOpen
                    else -> Icons.Rounded.Folder
                },
                contentDescription = null,
                tint = when {
                    isHovered -> MaterialTheme.colorScheme.onPrimary
                    isPinned || isHome -> MaterialTheme.colorScheme.primary
                    else -> FolderAmber
                },
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (isHovered) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun FolderTreeSidebar(
    activeRootPath: String,
    rootLabel: String,
    currentDirPath: String,
    folders: List<FileItem>,
    pinnedFolders: List<FileItem> = emptyList(),
    pinnedFoldersEnabled: Boolean = true,
    onFolderClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val controller = LocalDragDropController.current

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .fillMaxHeight()
            .width(248.dp)
            .padding(start = 12.dp, top = 8.dp, bottom = 12.dp),
    ) {
        Column(modifier = Modifier.fillMaxHeight()) {
            Text(
                text = "FOLDERS & DROP TARGETS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            LazyColumn(
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (pinnedFoldersEnabled && pinnedFolders.isNotEmpty()) {
                    item(key = "sidebar_pinned_header") {
                        Text(
                            text = "PINNED",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    items(pinnedFolders, key = { "sidebar_pin_${it.path}" }) { pinned ->
                        SidebarFolderItem(
                            key = "sidebar_target_pin_${pinned.path}",
                            path = pinned.path,
                            name = pinned.name,
                            depth = 0,
                            isActive = currentDirPath == pinned.path,
                            isHome = false,
                            isPinned = true,
                            onClick = { onFolderClick(pinned.path) },
                        )
                    }
                    item(key = "sidebar_pinned_divider") {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                    }
                }
                item(key = "sidebar_root") {
                    SidebarFolderItem(
                        key = "sidebar_target_root",
                        path = activeRootPath,
                        name = rootLabel,
                        depth = 0,
                        isActive = currentDirPath == activeRootPath,
                        isHome = true,
                        onClick = { onFolderClick(activeRootPath) },
                    )
                }
                items(folders, key = { "sidebar_${it.path}" }) { folder ->
                    val depth = folder.relativePath.count { it == '/' } + 1
                    SidebarFolderItem(
                        key = "sidebar_target_${folder.path}",
                        path = folder.path,
                        name = folder.name,
                        depth = depth.coerceAtMost(3),
                        isActive = currentDirPath == folder.path,
                        isHome = false,
                        onClick = { onFolderClick(folder.path) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SidebarFolderItem(
    key: String,
    path: String,
    name: String,
    depth: Int,
    isActive: Boolean,
    isHome: Boolean,
    isPinned: Boolean = false,
    onClick: () -> Unit,
) {
    val controller = LocalDragDropController.current
    val target = remember(key, path, name) {
        DropTarget.FolderTarget(key = key, folderPath = path, folderName = name, priority = 2)
    }
    RegisterDropTargetEffect(target = target)
    val isHovered = controller.isTargetHovered(target.key)

    val bg by animateColorAsState(
        targetValue = when {
            isHovered -> MaterialTheme.colorScheme.primary
            isActive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        label = "sidebar_bg",
    )

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
        modifier = Modifier
            .fillMaxWidth()
            .dropTargetBounds(controller, target)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = (10 + depth * 12).dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = when {
                    isPinned -> Icons.Rounded.PushPin
                    isHome -> Icons.Rounded.Storage
                    isActive || isHovered -> Icons.Rounded.FolderOpen
                    else -> Icons.Rounded.Folder
                },
                contentDescription = null,
                tint = when {
                    isHovered -> MaterialTheme.colorScheme.onPrimary
                    isPinned || isHome -> MaterialTheme.colorScheme.primary
                    else -> FolderAmber
                },
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color = when {
                    isHovered -> MaterialTheme.colorScheme.onPrimary
                    isActive -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
