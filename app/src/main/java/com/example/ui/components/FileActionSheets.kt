package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AddToDrive
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.FileItem
import com.example.model.FileType
import com.example.model.formatFileSize
import com.example.model.formatTimestamp
import com.example.model.isPrintableFileType
import com.example.ui.theme.FolderAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateActionSheet(
    onDismiss: () -> Unit,
    onCreateFolder: () -> Unit,
    onCreateDocument: () -> Unit,
    onImportPhotos: () -> Unit,
    onImportFiles: () -> Unit,
    title: String = "Add to Folder",
    subtitle: String = "Create new items or bring files into this directory",
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Sheet header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddCircleOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Section 1: Create New
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FolioSectionLabel("Create New")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CreateActionGridTile(
                        icon = Icons.Rounded.CreateNewFolder,
                        label = stringResource(R.string.action_new_folder),
                        subtitle = "Empty subfolder",
                        accent = FolderAmber,
                        onClick = {
                            onDismiss()
                            onCreateFolder()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sheet_new_folder"),
                    )
                    CreateActionGridTile(
                        icon = Icons.Rounded.NoteAdd,
                        label = stringResource(R.string.action_new_file),
                        subtitle = "MD, TXT, JSON, CSV",
                        accent = MaterialTheme.colorScheme.primary,
                        onClick = {
                            onDismiss()
                            onCreateDocument()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sheet_new_file"),
                    )
                }
            }

            // Section 2: Import from Device
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FolioSectionLabel("Import from Device")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CreateActionGridTile(
                        icon = Icons.Rounded.PhotoLibrary,
                        label = stringResource(R.string.action_import_photos),
                        subtitle = "Photo picker",
                        accent = MaterialTheme.colorScheme.tertiary,
                        onClick = {
                            onDismiss()
                            onImportPhotos()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sheet_import_photos"),
                    )
                    CreateActionGridTile(
                        icon = Icons.Rounded.FileUpload,
                        label = stringResource(R.string.action_import_files),
                        subtitle = "Any file format",
                        accent = MaterialTheme.colorScheme.secondary,
                        onClick = {
                            onDismiss()
                            onImportFiles()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sheet_import_files"),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun CreateActionGridTile(
    icon: ImageVector,
    label: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val surfaceBg = MaterialTheme.colorScheme.surface
    val tileBrush = Brush.verticalGradient(
        colors = listOf(
            accent.copy(alpha = 0.12f),
            surfaceBg,
        ),
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = surfaceBg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
        tonalElevation = 1.dp,
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(tileBrush)
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileOptionsSheet(
    item: FileItem,
    recycleBinEnabled: Boolean = true,
    pinnedFoldersEnabled: Boolean = true,
    isPinned: Boolean = false,
    fileInspectorEnabled: Boolean = true,
    showRootPermissions: Boolean = false,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onTogglePin: () -> Unit = {},
    onInspectDetails: () -> Unit = {},
    onEditPermissions: () -> Unit = {},
    onMoveTo: () -> Unit,
    onCopyTo: () -> Unit,
    onCutTo: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onInstallApk: () -> Unit,
    onExtractHere: () -> Unit,
    onExtractToFolder: () -> Unit,
    onCompress: () -> Unit,
    onPrint: () -> Unit,
    onShare: () -> Unit,
    onSendToGoogleDrive: () -> Unit = {},
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onDeletePermanently: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Hero file header card
            val heroAccent = if (item.isDirectory) FolderAmber else MaterialTheme.colorScheme.primary
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, heroAccent.copy(alpha = 0.24f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    heroAccent.copy(alpha = 0.11f),
                                    MaterialTheme.colorScheme.surface,
                                ),
                            ),
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FileThumbnailBadge(item = item, size = 48.dp)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = heroAccent.copy(alpha = 0.14f),
                            ) {
                                Text(
                                    text = if (item.isDirectory) "FOLDER" else item.type.label.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = heroAccent,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                            }
                            if (item.lastModified > 0L) {
                                Text(
                                    text = formatTimestamp(item.lastModified),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (item.isDirectory) {
                                val countText = if (item.childCount == 1) "1 item" else "${item.childCount} items"
                                when {
                                    item.sizeBytes > 0L -> "$countText · ${formatFileSize(item.sizeBytes)}"
                                    item.childCount == 0 -> "$countText · 0 B"
                                    else -> countText
                                }
                            } else {
                                formatFileSize(item.sizeBytes)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Quick Transfer Dock: Move · Copy · Cut
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickTransferTile(
                    icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                    label = "Move",
                    accent = MaterialTheme.colorScheme.primary,
                    onClick = { onDismiss(); onMoveTo() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sheet_move_to"),
                )
                QuickTransferTile(
                    icon = Icons.Rounded.ContentCopy,
                    label = "Copy",
                    accent = MaterialTheme.colorScheme.secondary,
                    onClick = { onDismiss(); onCopyTo() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sheet_copy_to"),
                )
                QuickTransferTile(
                    icon = Icons.Rounded.ContentCut,
                    label = "Cut",
                    accent = MaterialTheme.colorScheme.tertiary,
                    onClick = { onDismiss(); onCutTo() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sheet_cut_to"),
                )
            }

            // Section: Open & Contextual Actions
            SheetActionGroup(title = "Open & Actions") {
                if (item.type == FileType.APK) {
                    SheetActionRow(
                        icon = Icons.Rounded.InstallMobile,
                        label = stringResource(R.string.action_install_apk),
                        subtitle = "Launch Android package installer",
                        accent = MaterialTheme.colorScheme.primary,
                        showDivider = true,
                    ) {
                        onDismiss(); onInstallApk()
                    }
                }
                if (item.type == FileType.ARCHIVE) {
                    SheetActionRow(
                        icon = Icons.Rounded.FolderOpen,
                        label = stringResource(R.string.action_extract_folder),
                        subtitle = "Unpack cleanly into a new subfolder",
                        accent = MaterialTheme.colorScheme.primary,
                        showDivider = true,
                    ) {
                        onDismiss(); onExtractToFolder()
                    }
                    SheetActionRow(
                        icon = Icons.Rounded.Unarchive,
                        label = stringResource(R.string.action_extract_here),
                        subtitle = "Extract contents into current folder",
                        accent = MaterialTheme.colorScheme.secondary,
                        showDivider = true,
                    ) {
                        onDismiss(); onExtractHere()
                    }
                }
                SheetActionRow(
                    icon = Icons.Rounded.Visibility,
                    label = when {
                        item.isDirectory -> "Open Folder"
                        item.type == FileType.APK -> "Inspect APK Details"
                        item.type == FileType.ARCHIVE -> "Browse Archive Contents"
                        else -> "Open in Viewer"
                    },
                    subtitle = when {
                        item.isDirectory -> "Browse files inside"
                        item.type == FileType.APK -> "View package info & permissions"
                        item.type == FileType.ARCHIVE -> "Preview packed entries"
                        else -> "Preview or edit in built-in viewer"
                    },
                    accent = MaterialTheme.colorScheme.primary,
                    showDivider = false,
                ) {
                    onDismiss(); onOpen()
                }
            }

            // Section: Organize & Edit
            SheetActionGroup(title = "Organize & Edit") {
                val showPin = pinnedFoldersEnabled && item.isDirectory && !item.isSafUri
                if (showPin) {
                    SheetActionRow(
                        icon = Icons.Rounded.PushPin,
                        label = if (isPinned) "Unpin Folder" else "Pin Folder to Quick Access",
                        accent = FolderAmber,
                        showDivider = true,
                        modifier = Modifier.testTag("sheet_toggle_pin_folder"),
                    ) {
                        onDismiss(); onTogglePin()
                    }
                }
                if (showRootPermissions) {
                    SheetActionRow(
                        icon = Icons.Rounded.AdminPanelSettings,
                        label = "Permissions (chmod / chown)",
                        subtitle = listOfNotNull(item.permissions, item.ownerGroup)
                            .joinToString(" · ")
                            .ifBlank { "Change POSIX mode & ownership via su" },
                        accent = MaterialTheme.colorScheme.error,
                        showDivider = true,
                        modifier = Modifier.testTag("sheet_root_permissions"),
                    ) {
                        onDismiss(); onEditPermissions()
                    }
                }
                if (fileInspectorEnabled) {
                    SheetActionRow(
                        icon = Icons.Rounded.Info,
                        label = if (item.isDirectory) "Folder Properties" else "Properties & Checksums",
                        accent = MaterialTheme.colorScheme.primary,
                        showDivider = true,
                        modifier = Modifier.testTag("sheet_inspect_details"),
                    ) {
                        onDismiss(); onInspectDetails()
                    }
                }
                SheetActionRow(
                    icon = Icons.Rounded.FolderZip,
                    label = stringResource(R.string.action_compress),
                    accent = MaterialTheme.colorScheme.secondary,
                    showDivider = true,
                ) {
                    onDismiss(); onCompress()
                }
                SheetActionRow(
                    icon = Icons.Rounded.DriveFileRenameOutline,
                    label = stringResource(R.string.action_rename),
                    accent = MaterialTheme.colorScheme.onSurface,
                    showDivider = true,
                ) {
                    onDismiss(); onRename()
                }
                SheetActionRow(
                    icon = Icons.Rounded.FileCopy,
                    label = stringResource(R.string.action_duplicate),
                    accent = MaterialTheme.colorScheme.onSurface,
                    showDivider = false,
                ) {
                    onDismiss(); onDuplicate()
                }
            }

            // Section: Share & Export
            val hasDrive = true
            val hasFileExports = !item.isDirectory
            if (hasDrive || hasFileExports) {
                SheetActionGroup(title = "Share & Export") {
                    if (hasDrive) {
                        SheetActionRow(
                            icon = Icons.Rounded.AddToDrive,
                            label = stringResource(R.string.action_send_to_drive),
                            accent = MaterialTheme.colorScheme.primary,
                            showDivider = hasFileExports,
                            modifier = Modifier.testTag("sheet_send_to_google_drive"),
                        ) {
                            onDismiss(); onSendToGoogleDrive()
                        }
                    }
                    if (hasFileExports) {
                        if (isPrintableFileType(item.type)) {
                            SheetActionRow(
                                icon = Icons.Rounded.Print,
                                label = stringResource(R.string.action_print),
                                accent = MaterialTheme.colorScheme.onSurface,
                                showDivider = true,
                            ) {
                                onDismiss(); onPrint()
                            }
                        }
                        SheetActionRow(
                            icon = Icons.Rounded.Share,
                            label = stringResource(R.string.action_share),
                            accent = MaterialTheme.colorScheme.secondary,
                            showDivider = true,
                        ) {
                            onDismiss(); onShare()
                        }
                        SheetActionRow(
                            icon = Icons.Rounded.FileDownload,
                            label = stringResource(R.string.action_export),
                            accent = MaterialTheme.colorScheme.tertiary,
                            showDivider = false,
                        ) {
                            onDismiss(); onExport()
                        }
                    }
                }
            }

            // Section: Danger Zone
            val canUseRecycleBin = recycleBinEnabled && !item.isSafUri
            SheetActionGroup(
                title = "Remove",
                titleColor = MaterialTheme.colorScheme.error,
                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.16f),
                borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.24f),
            ) {
                if (canUseRecycleBin) {
                    SheetActionRow(
                        icon = Icons.Rounded.DeleteOutline,
                        label = stringResource(R.string.action_move_to_recycle_bin),
                        subtitle = "Recoverable for 30 days",
                        accent = MaterialTheme.colorScheme.onSurface,
                        showDivider = true,
                        modifier = Modifier.testTag("sheet_move_to_recycle_bin"),
                    ) {
                        onDismiss(); onDelete()
                    }
                }
                SheetActionRow(
                    icon = Icons.Rounded.DeleteForever,
                    label = stringResource(R.string.action_delete_permanently),
                    subtitle = "Erase immediately without Recycle Bin",
                    accent = MaterialTheme.colorScheme.error,
                    labelColor = MaterialTheme.colorScheme.error,
                    showDivider = false,
                    modifier = Modifier.testTag("sheet_delete_permanently"),
                ) {
                    onDismiss(); onDeletePermanently()
                }
            }
        }
    }
}

@Composable
private fun QuickTransferTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.26f)),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 11.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SheetActionGroup(
    title: String,
    titleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FolioSectionLabel(
            text = title,
            color = titleColor,
            modifier = Modifier.padding(start = 4.dp),
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                content = content,
            )
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    accent: Color,
    subtitle: String? = null,
    labelColor: Color = MaterialTheme.colorScheme.onSurface,
    showDivider: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.size(18.dp),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                modifier = Modifier.padding(start = 60.dp, end = 14.dp),
            )
        }
    }
}
