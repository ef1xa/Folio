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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import com.example.model.FileItem
import com.example.model.MountedPhoneFolder
import com.example.ui.dragdrop.DropTarget
import com.example.ui.dragdrop.LocalDragDropController
import com.example.ui.dragdrop.RegisterDropTargetEffect
import com.example.ui.dragdrop.dropTargetBounds
import com.example.ui.theme.FolderAmber
import com.example.viewmodel.StorageSourceMode

@Composable
fun StorageSourceBar(
    storageMode: StorageSourceMode,
    hasAllFilesAccess: Boolean,
    mountedFolders: List<MountedPhoneFolder>,
    activeMountedFolder: MountedPhoneFolder?,
    onSelectInternalStorage: () -> Unit,
    onSelectWorkspace: () -> Unit,
    onSelectMountedFolder: (MountedPhoneFolder) -> Unit,
    onDisconnectFolder: (MountedPhoneFolder) -> Unit,
    onConnectPhoneFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("storage_source_bar"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "source_internal_storage") {
            val selected = storageMode == StorageSourceMode.INTERNAL_STORAGE
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = when {
                    selected -> MaterialTheme.colorScheme.primary
                    !hasAllFilesAccess -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                    else -> MaterialTheme.colorScheme.surface
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (selected || !hasAllFilesAccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .clickable(onClick = onSelectInternalStorage)
                    .testTag("source_chip_internal_storage"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (hasAllFilesAccess) Icons.Rounded.Storage else Icons.Rounded.LockOpen,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (hasAllFilesAccess) {
                            stringResource(R.string.internal_storage_label)
                        } else {
                            "Unlock Internal Storage"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else if (!hasAllFilesAccess) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
        }

        item(key = "source_workspace") {
            val selected = storageMode == StorageSourceMode.WORKSPACE
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .clickable(onClick = onSelectWorkspace)
                    .testTag("source_chip_workspace"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Home,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.workspace_source_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        items(mountedFolders, key = { it.treeUri }) { folder ->
            val selected = activeMountedFolder?.treeUri == folder.treeUri
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .clickable { onSelectMountedFolder(folder) }
                    .testTag("source_chip_phone_${folder.displayName}"),
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = folder.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Disconnect ${folder.displayName}",
                        tint = if (selected) {
                            MaterialTheme.colorScheme.onTertiary.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { onDisconnectFolder(folder) },
                    )
                }
            }
        }

        item(key = "source_connect_phone") {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .clickable(onClick = onConnectPhoneFolder)
                    .testTag("connect_phone_folder_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.action_connect_phone_folder),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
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
                            imageVector = Icons.Rounded.Home,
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
                imageVector = if (isHome) Icons.Rounded.Home else if (isHovered) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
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
                imageVector = if (isHome) Icons.Rounded.Home else if (isActive || isHovered) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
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
