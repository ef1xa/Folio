package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddToDrive
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.FileItem
import com.example.model.formatFileSize
import com.example.network.DriveDiskEntry
import com.example.ui.components.FolioOperationDialog
import com.example.ui.components.FolioOptionActionCard
import com.example.ui.components.FolioSelectionSummaryCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriveEntryOptionsSheet(
    entry: DriveDiskEntry,
    destinationFolderLabel: String,
    onDismiss: () -> Unit,
    onOpenOrPreview: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onDownload: () -> Unit,
    onMoveToLocal: () -> Unit,
    onRename: () -> Unit,
    onToggleStar: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = buildString {
                        append(if (entry.isFolder) "Google Drive Folder" else entry.fileType.label)
                        if (!entry.isFolder && entry.sizeBytes > 0L) {
                            append(" · ")
                            append(formatFileSize(entry.sizeBytes))
                        }
                        if (entry.isGoogleWorkspaceDoc) {
                            append(" · Exports on download")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            if (!entry.trashed) {
                DriveSheetActionRow(
                    icon = Icons.Rounded.Visibility,
                    title = if (entry.isFolder) "Open Folder" else "Open / Preview in Folio",
                    subtitle = if (entry.isFolder) "Browse contents" else "Streams directly into Folio viewer",
                    accent = MaterialTheme.colorScheme.primary,
                    onClick = { onDismiss(); onOpenOrPreview() },
                    testTag = "gdrive_action_open",
                )

                DriveSheetActionRow(
                    icon = Icons.Rounded.ContentCopy,
                    title = "Copy",
                    subtitle = "Paste into any local storage, USB, or Google Drive folder",
                    accent = MaterialTheme.colorScheme.primary,
                    onClick = { onDismiss(); onCopy() },
                    testTag = "gdrive_action_copy",
                )

                DriveSheetActionRow(
                    icon = Icons.Rounded.ContentCut,
                    title = "Cut / Move",
                    subtitle = "Move to any local storage, USB, or Google Drive folder",
                    accent = MaterialTheme.colorScheme.secondary,
                    onClick = { onDismiss(); onCut() },
                    testTag = "gdrive_action_cut",
                )

                DriveSheetActionRow(
                    icon = Icons.Rounded.CloudDownload,
                    title = "Copy to $destinationFolderLabel",
                    subtitle = when {
                        entry.isFolder -> "Downloads full folder & files into local storage"
                        entry.isGoogleWorkspaceDoc -> "Exports as PDF / Office document to local storage"
                        else -> "Saves copy directly to local storage"
                    },
                    accent = MaterialTheme.colorScheme.secondary,
                    onClick = { onDismiss(); onDownload() },
                    testTag = "gdrive_action_download",
                )

                DriveSheetActionRow(
                    icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                    title = "Move to $destinationFolderLabel",
                    subtitle = "Downloads to local storage, then moves Drive copy to Trash",
                    accent = MaterialTheme.colorScheme.tertiary,
                    onClick = { onDismiss(); onMoveToLocal() },
                    testTag = "gdrive_action_move_local",
                )

                DriveSheetActionRow(
                    icon = Icons.Rounded.DriveFileRenameOutline,
                    title = "Rename",
                    subtitle = "Change name on Google Drive",
                    accent = MaterialTheme.colorScheme.onSurface,
                    onClick = { onDismiss(); onRename() },
                    testTag = "gdrive_action_rename",
                )

                DriveSheetActionRow(
                    icon = if (entry.starred) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    title = if (entry.starred) "Remove Star" else "Add to Starred",
                    subtitle = if (entry.starred) "Remove from quick-access starred items" else "Pin to Starred section",
                    accent = MaterialTheme.colorScheme.tertiary,
                    onClick = { onDismiss(); onToggleStar() },
                    testTag = "gdrive_action_star",
                )

                DriveSheetActionRow(
                    icon = Icons.Rounded.Delete,
                    title = "Move to Drive Trash",
                    subtitle = "Recoverable from Trash section",
                    accent = MaterialTheme.colorScheme.error,
                    onClick = { onDismiss(); onTrash() },
                    testTag = "gdrive_action_trash",
                )
            } else {
                DriveSheetActionRow(
                    icon = Icons.Rounded.RestoreFromTrash,
                    title = "Restore from Trash",
                    subtitle = "Returns item to Google Drive",
                    accent = MaterialTheme.colorScheme.primary,
                    onClick = { onDismiss(); onRestore() },
                    testTag = "gdrive_action_restore",
                )

                DriveSheetActionRow(
                    icon = Icons.Rounded.DeleteForever,
                    title = "Delete Permanently",
                    subtitle = "Erases item from Google Drive forever",
                    accent = MaterialTheme.colorScheme.error,
                    onClick = { onDismiss(); onDeleteForever() },
                    testTag = "gdrive_action_delete_forever",
                )
            }
        }
    }
}

@Composable
private fun DriveSheetActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (accent == MaterialTheme.colorScheme.error) accent else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun DriveCreateFolderDialog(
    parentFolderName: String,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    var folderName by remember { mutableStateOf("") }
    val canSubmit = folderName.trim().isNotEmpty()

    FolioOperationDialog(
        onDismissRequest = onDismiss,
        title = "New Cloud Folder",
        categoryLabel = "Google Drive",
        subtitle = "Create inside $parentFolderName",
        icon = Icons.Rounded.CreateNewFolder,
        accent = MaterialTheme.colorScheme.primary,
        footer = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { onCreate(folderName.trim()) },
                enabled = canSubmit,
                modifier = Modifier.testTag("gdrive_create_folder_confirm"),
            ) {
                Text("Create")
            }
        },
    ) {
        OutlinedTextField(
            value = folderName,
            onValueChange = { folderName = it },
            label = { Text("Folder name") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("gdrive_create_folder_input"),
        )
    }
}

@Composable
fun DriveRenameDialog(
    entry: DriveDiskEntry,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var newName by remember(entry.id) { mutableStateOf(entry.name) }
    val trimmed = newName.trim()
    val canSubmit = trimmed.isNotEmpty() && trimmed != entry.name

    FolioOperationDialog(
        onDismissRequest = onDismiss,
        title = "Rename on Google Drive",
        categoryLabel = "Google Drive",
        subtitle = entry.name,
        icon = Icons.Rounded.DriveFileRenameOutline,
        accent = MaterialTheme.colorScheme.primary,
        footer = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { onConfirm(trimmed) },
                enabled = canSubmit,
                modifier = Modifier.testTag("gdrive_rename_confirm"),
            ) {
                Text("Rename")
            }
        },
    ) {
        OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            label = { Text("New name") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("gdrive_rename_input"),
        )
    }
}

@Composable
fun DrivePermanentDeleteDialog(
    entry: DriveDiskEntry,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    FolioOperationDialog(
        onDismissRequest = onDismiss,
        title = "Delete Forever?",
        categoryLabel = "Google Drive Trash",
        subtitle = "This permanently removes \"${entry.name}\" from Google Drive and cannot be undone.",
        icon = Icons.Rounded.DeleteForever,
        accent = MaterialTheme.colorScheme.error,
        footer = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.testTag("gdrive_delete_forever_confirm"),
            ) {
                Text("Delete Forever")
            }
        },
    ) {}
}

/**
 * Modal dialog triggered from any local/USB File or Folder options sheet or Multi-Select bar.
 * When Google Drive is mounted as an online disk, offers direct cloud upload straight into
 * the mounted Drive folder, alongside optional Google Drive app ZIP / file sharing.
 */
@Composable
fun SendToGoogleDriveDialog(
    itemsToSend: List<FileItem>,
    isDriveDiskConnected: Boolean,
    mountedFolderName: String,
    isBusy: Boolean,
    busyLabel: String?,
    onDismiss: () -> Unit,
    onUploadDirectToDisk: () -> Unit,
    onMoveDirectToDisk: () -> Unit = {},
    onSendAsZip: () -> Unit,
    onSendAsFiles: () -> Unit,
) {
    val hasFolders = itemsToSend.any { it.isDirectory }

    FolioOperationDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = "Send to Google Drive",
        categoryLabel = if (isDriveDiskConnected) "Mounted External Drive" else "Cloud Upload",
        subtitle = if (isDriveDiskConnected) {
            "Copy or move directly to your mounted Google Drive ($mountedFolderName), or hand off to the Drive app"
        } else if (hasFolders) {
            "Pack as ZIP to preserve subfolder layout, or upload files directly"
        } else {
            "Pick your destination Drive folder right in the Google Drive app"
        },
        icon = Icons.Rounded.AddToDrive,
        accent = MaterialTheme.colorScheme.primary,
        dismissible = !isBusy,
        footer = if (!isBusy) {
            {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        } else {
            null
        },
    ) {
        FolioSelectionSummaryCard(
            items = itemsToSend,
            accent = MaterialTheme.colorScheme.primary,
        )

        if (isDriveDiskConnected) {
            FolioOptionActionCard(
                icon = Icons.Rounded.CloudUpload,
                title = if (isBusy) (busyLabel ?: "Uploading to Drive…") else "Copy to Drive ($mountedFolderName)",
                subtitle = if (hasFolders) {
                    "Streams files and recreates subfolders straight inside your mounted Drive disk"
                } else {
                    "Copies directly into Google Drive while keeping local files"
                },
                accent = MaterialTheme.colorScheme.primary,
                emphasized = true,
                enabled = !isBusy,
                onClick = onUploadDirectToDisk,
                trailing = if (isBusy) {
                    {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                } else {
                    null
                },
                modifier = Modifier.testTag("send_drive_disk_direct_button"),
            )

            FolioOptionActionCard(
                icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                title = "Move to Drive ($mountedFolderName)",
                subtitle = "Uploads to Google Drive, then removes local source after verified upload",
                accent = MaterialTheme.colorScheme.secondary,
                enabled = !isBusy,
                onClick = onMoveDirectToDisk,
                modifier = Modifier.testTag("move_drive_disk_direct_button"),
            )
        }

        if (hasFolders) {
            FolioOptionActionCard(
                icon = Icons.Rounded.FolderZip,
                title = if (!isDriveDiskConnected && isBusy) (busyLabel ?: "Packing Folder…") else "Send Folder as ZIP via Drive App",
                subtitle = "Keeps your exact subfolder hierarchy intact",
                accent = MaterialTheme.colorScheme.secondary,
                emphasized = !isDriveDiskConnected,
                enabled = !isBusy,
                onClick = onSendAsZip,
                modifier = Modifier.testTag("send_drive_app_zip_button"),
            )

            FolioOptionActionCard(
                icon = Icons.AutoMirrored.Rounded.Send,
                title = "Send Individual Files via Drive App",
                subtitle = "Uploads individual files without zipping",
                accent = MaterialTheme.colorScheme.tertiary,
                enabled = !isBusy,
                onClick = onSendAsFiles,
                modifier = Modifier.testTag("send_drive_app_files_button"),
            )
        } else {
            FolioOptionActionCard(
                icon = Icons.AutoMirrored.Rounded.Send,
                title = if (!isDriveDiskConnected && isBusy) (busyLabel ?: "Preparing upload…") else "Send via Google Drive App",
                subtitle = "Opens Drive so you can choose a cloud folder",
                accent = if (isDriveDiskConnected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                emphasized = !isDriveDiskConnected,
                enabled = !isBusy,
                onClick = onSendAsFiles,
                modifier = Modifier.testTag("send_drive_app_direct_button"),
            )
        }
    }
}
