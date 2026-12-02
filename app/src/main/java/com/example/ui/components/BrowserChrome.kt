package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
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

@Composable
fun DriveSelectorBar(
    drives: List<StorageDrive>,
    activeDriveId: String,
    onSelectDrive: (StorageDrive) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (drives.size <= 1) return

    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("drive_selector_bar"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(drives, key = { it.id }) { drive ->
            val selected = drive.id == activeDriveId
            val accent = if (drive.isRemovable) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected) accent else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .clickable { onSelectDrive(drive) }
                    .testTag("drive_chip_${drive.id}"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (drive.isRemovable) Icons.Rounded.Usb else Icons.Rounded.Storage,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.onPrimary else accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Column {
                        Text(
                            text = drive.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subtext = when {
                            drive.totalBytes > 0L -> "${formatFileSize(drive.freeBytes)} free"
                            drive.needsSafGrant || !drive.isMounted -> drive.stateLabel
                            else -> null
                        }
                        if (subtext != null) {
                            Text(
                                text = subtext,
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
        }
    }
}

@Composable
fun ClipboardActionBar(
    clipboard: FileClipboard,
    destinationFolderName: String,
    isInFilesBrowser: Boolean,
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
                    text = if (isInFilesBrowser) {
                        "Browse to any folder · Target: $destinationFolderName"
                    } else {
                        "Tap Paste to switch to Files and pick a folder"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Button(
                onClick = onPasteHere,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag("paste_here_button"),
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isInFilesBrowser) stringResource(R.string.action_paste_here) else "Open Files",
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

@Composable
fun QuickDropShelf(
    folders: List<FileItem>,
    currentDirPath: String,
    activeRootPath: String,
    rootLabel: String,
    onFolderClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val controller = LocalDragDropController.current
    val topFolders = remember(folders, currentDirPath) {
        folders.filter { it.path != currentDirPath }.take(8)
    }
    if (topFolders.isEmpty() && currentDirPath == activeRootPath) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
    ) {
        Text(
            text = if (controller.isDragging) {
                "DROP INTO ANY FOLDER"
            } else {
                stringResource(R.string.quick_folders_label).uppercase()
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (controller.isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.testTag("quick_drop_shelf"),
        ) {
            if (currentDirPath != activeRootPath) {
                item(key = "shelf_root") {
                    QuickShelfPill(
                        key = "shelf_root_target",
                        folderPath = activeRootPath,
                        label = rootLabel,
                        isHome = true,
                        onClick = { onFolderClick(activeRootPath) },
                    )
                }
            }
            items(topFolders, key = { "shelf_${it.path}" }) { folder ->
                QuickShelfPill(
                    key = "shelf_${folder.path}",
                    folderPath = folder.path,
                    label = folder.name,
                    isHome = false,
                    onClick = { onFolderClick(folder.path) },
                )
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
    onClick: () -> Unit,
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
        targetValue = if (isHovered) 1.07f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "shelf_pill_scale",
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            isHovered -> MaterialTheme.colorScheme.primary
            isDragging -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else -> MaterialTheme.colorScheme.surface
        },
        label = "shelf_pill_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isHovered -> MaterialTheme.colorScheme.primary
            isDragging -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        label = "shelf_pill_border",
    )

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(if (isHovered || isDragging) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .scale(scale)
            .dropTargetBounds(controller, target)
            .clickable(onClick = onClick)
            .testTag("shelf_folder_$label"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = if (isHome) Icons.Rounded.Storage else if (isHovered) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                contentDescription = null,
                tint = if (isHovered) MaterialTheme.colorScheme.onPrimary else if (isHome) MaterialTheme.colorScheme.primary else FolderAmber,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (isHovered) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
                imageVector = if (isHome) Icons.Rounded.Storage else if (isActive || isHovered) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                contentDescription = null,
                tint = when {
                    isHovered -> MaterialTheme.colorScheme.onPrimary
                    isHome -> MaterialTheme.colorScheme.primary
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
