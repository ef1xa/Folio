package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.FileItem
import com.example.model.FileTransferOperation
import com.example.model.StorageDrive
import com.example.model.formatFileSize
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
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Add to Folder",
                style = MaterialTheme.typography.titleLarge,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ActionGridTile(
                    icon = Icons.Rounded.CreateNewFolder,
                    label = stringResource(R.string.action_new_folder),
                    accent = FolderAmber,
                    onClick = {
                        onDismiss()
                        onCreateFolder()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sheet_new_folder"),
                )
                ActionGridTile(
                    icon = Icons.Rounded.NoteAdd,
                    label = stringResource(R.string.action_new_file),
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ActionGridTile(
                    icon = Icons.Rounded.PhotoLibrary,
                    label = stringResource(R.string.action_import_photos),
                    accent = MaterialTheme.colorScheme.tertiary,
                    onClick = {
                        onDismiss()
                        onImportPhotos()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sheet_import_photos"),
                )
                ActionGridTile(
                    icon = Icons.Rounded.FileUpload,
                    label = stringResource(R.string.action_import_files),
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
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ActionGridTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(26.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileOptionsSheet(
    item: FileItem,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onMoveTo: () -> Unit,
    onCopyTo: () -> Unit,
    onCutTo: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onToggleStar: () -> Unit,
    onPrint: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FileThumbnailBadge(item = item, size = 46.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (item.isDirectory) {
                            if (item.childCount == 1) "1 item" else "${item.childCount} items"
                        } else {
                            "${item.type.label} · ${formatFileSize(item.sizeBytes)}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Quick Cut / Copy / Move row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { onDismiss(); onMoveTo() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sheet_move_to"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Move")
                }
                FilledTonalButton(
                    onClick = { onDismiss(); onCopyTo() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sheet_copy_to"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Copy")
                }
                FilledTonalButton(
                    onClick = { onDismiss(); onCutTo() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sheet_cut_to"),
                ) {
                    Icon(Icons.Rounded.ContentCut, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Cut")
                }
            }

            SheetMenuRow(Icons.Rounded.Visibility, if (item.isDirectory) "Open Folder" else "Open in Viewer") {
                onDismiss(); onOpen()
            }
            SheetMenuRow(Icons.Rounded.DriveFileRenameOutline, stringResource(R.string.action_rename)) {
                onDismiss(); onRename()
            }
            SheetMenuRow(Icons.Rounded.FileCopy, stringResource(R.string.action_duplicate)) {
                onDismiss(); onDuplicate()
            }
            SheetMenuRow(
                if (item.isStarred) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                if (item.isStarred) stringResource(R.string.action_unstar) else stringResource(R.string.action_star),
            ) {
                onDismiss(); onToggleStar()
            }
            if (!item.isDirectory) {
                if (isPrintableFileType(item.type)) {
                    SheetMenuRow(Icons.Rounded.Print, stringResource(R.string.action_print)) {
                        onDismiss(); onPrint()
                    }
                }
                SheetMenuRow(Icons.Rounded.Share, stringResource(R.string.action_share)) {
                    onDismiss(); onShare()
                }
                SheetMenuRow(Icons.Rounded.FileDownload, stringResource(R.string.action_export)) {
                    onDismiss(); onExport()
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SheetMenuRow(
                icon = Icons.Rounded.DeleteOutline,
                label = stringResource(R.string.action_delete),
                tint = MaterialTheme.colorScheme.error,
            ) {
                onDismiss(); onDelete()
            }
        }
    }
}

@Composable
fun DropActionDialog(
    items: List<FileItem>,
    targetFolderName: String,
    onMoveHere: () -> Unit,
    onCopyHere: () -> Unit,
    onCutHere: () -> Unit,
    onDismiss: () -> Unit,
) {
    val label = if (items.size == 1) "\"${items.first().name}\"" else "${items.size} items"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Drop into $targetFolderName",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Choose how to organize $label:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = {
                        onDismiss()
                        onMoveHere()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("drop_action_move"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Move to $targetFolderName")
                }
                FilledTonalButton(
                    onClick = {
                        onDismiss()
                        onCopyHere()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("drop_action_copy"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Copy to $targetFolderName")
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onCutHere()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("drop_action_cut"),
                ) {
                    Icon(Icons.Rounded.ContentCut, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Cut to $targetFolderName")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
fun FormatUsbDriveDialog(
    drive: StorageDrive,
    onQuickFormat: () -> Unit,
    onOpenSystemFormat: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmQuickErase by remember(drive.id) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(30.dp),
            )
        },
        title = { Text("Format ${drive.label}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (confirmQuickErase) {
                        "This will permanently erase every file and folder on \"${drive.label}\". This cannot be undone."
                    } else {
                        "Choose how you want to format \"${drive.label}\". Full filesystem formatting (FAT32/exFAT) is performed by Android Storage Settings; Quick Format erases all files directly."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (!confirmQuickErase) {
                    Button(
                        onClick = {
                            onDismiss()
                            onOpenSystemFormat()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("usb_system_format_button"),
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.action_system_format))
                    }

                    if (drive.isMounted && !drive.rootPath.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = { confirmQuickErase = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("usb_quick_format_button"),
                        ) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.action_quick_format))
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (confirmQuickErase) {
                Button(
                    onClick = {
                        onDismiss()
                        onQuickFormat()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("usb_confirm_quick_format"),
                ) {
                    Text("Erase All Files")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun SheetMenuRow(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = {
            Text(text = label, style = MaterialTheme.typography.bodyLarge, color = tint)
        },
        leadingContent = {
            Icon(imageVector = icon, contentDescription = null, tint = tint)
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
fun CreateFolderDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_new_folder)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Folder name") },
                placeholder = { Text("e.g. Client Deliverables") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("folder_name_input"),
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onConfirm(name.trim())
                        onDismiss()
                    }
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("confirm_create_folder"),
            ) {
                Text(stringResource(R.string.action_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateTextFileDialog(
    onDismiss: () -> Unit,
    onConfirm: (fileName: String, initialContent: String) -> Unit,
) {
    var baseName by remember { mutableStateOf("") }
    var selectedExt by remember { mutableStateOf("md") }
    var content by remember { mutableStateOf("") }
    val extensions = listOf("md", "txt", "json", "csv")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_new_file)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = baseName,
                    onValueChange = { baseName = it },
                    singleLine = true,
                    label = { Text("File name") },
                    placeholder = { Text("Project_Notes") },
                    suffix = { Text(".$selectedExt", style = MaterialTheme.typography.labelMedium) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("file_name_input"),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    extensions.forEach { ext ->
                        FilterChip(
                            selected = selectedExt == ext,
                            onClick = { selectedExt = ext },
                            label = { Text(".$ext", style = MaterialTheme.typography.labelMedium) },
                        )
                    }
                }
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    minLines = 3,
                    maxLines = 6,
                    label = { Text("Initial content (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = baseName.trim()
                    if (trimmed.isNotBlank()) {
                        val finalName = if (trimmed.contains('.')) trimmed else "$trimmed.$selectedExt"
                        val body = content.ifBlank {
                            when (selectedExt) {
                                "md" -> "# $trimmed\n\nStart writing your notes here.\n"
                                "json" -> "{\n  \"name\": \"$trimmed\",\n  \"created\": true\n}\n"
                                "csv" -> "Item,Category,Value\nSample,General,100\n"
                                else -> ""
                            }
                        }
                        onConfirm(finalName, body)
                        onDismiss()
                    }
                },
                enabled = baseName.isNotBlank(),
                modifier = Modifier.testTag("confirm_create_file"),
            ) {
                Text(stringResource(R.string.action_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
fun RenameItemDialog(
    item: FileItem,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(item.path) { mutableStateOf(item.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_rename)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("New name") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rename_input"),
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && name.trim() != item.name) {
                        onConfirm(name.trim())
                        onDismiss()
                    }
                },
                enabled = name.isNotBlank() && name.trim() != item.name,
                modifier = Modifier.testTag("confirm_rename"),
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
fun TransferToFolderDialog(
    itemsToTransfer: List<FileItem>,
    operation: FileTransferOperation,
    activeRootPath: String,
    rootLabel: String,
    drives: List<StorageDrive>,
    allFolders: List<FileItem>,
    onDismiss: () -> Unit,
    onStageToClipboard: () -> Unit,
    onSelectDestination: (folderPath: String, folderName: String) -> Unit,
) {
    val validFolders = remember(itemsToTransfer, allFolders) {
        val movingPaths = itemsToTransfer.map { it.path }.toSet()
        allFolders.filter { folder ->
            folder.path !in movingPaths &&
                itemsToTransfer.none { src -> src.isDirectory && folder.path.startsWith("${src.path}/") }
        }
    }
    val otherMountedDrives = remember(drives, activeRootPath) {
        drives.filter { it.isMounted && !it.rootPath.isNullOrBlank() && it.rootPath != activeRootPath }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            val label = if (itemsToTransfer.size == 1) "\"${itemsToTransfer.first().name}\"" else "${itemsToTransfer.size} items"
            Text("${operation.label} $label…")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (operation == FileTransferOperation.COPY || operation == FileTransferOperation.CUT) {
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            onStageToClipboard()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = if (operation == FileTransferOperation.CUT) Icons.Rounded.ContentCut else Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (operation == FileTransferOperation.CUT) {
                                "Cut to Clipboard & Browse Folder"
                            } else {
                                "Copy to Clipboard & Browse Folder"
                            },
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp),
                ) {
                    item(key = "transfer_root") {
                        ListItem(
                            headlineContent = { Text(rootLabel) },
                            leadingContent = {
                                Icon(Icons.Rounded.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            modifier = Modifier.clickable {
                                onSelectDestination(activeRootPath, rootLabel)
                                onDismiss()
                            },
                        )
                    }
                    items(otherMountedDrives, key = { "drive_${it.id}" }) { drive ->
                        ListItem(
                            headlineContent = { Text(drive.label) },
                            supportingContent = {
                                Text(
                                    text = if (drive.isRemovable) "USB Drive" else "Internal Storage",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            leadingContent = {
                                Icon(
                                    imageVector = if (drive.isRemovable) Icons.Rounded.Usb else Icons.Rounded.Storage,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                )
                            },
                            modifier = Modifier.clickable {
                                onSelectDestination(drive.rootPath!!, drive.label)
                                onDismiss()
                            },
                        )
                    }
                    items(validFolders, key = { it.path }) { folder ->
                        ListItem(
                            headlineContent = { Text(folder.name) },
                            supportingContent = {
                                Text(
                                    text = folder.relativePath,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingContent = {
                                Icon(Icons.Rounded.Folder, contentDescription = null, tint = FolderAmber)
                            },
                            modifier = Modifier.clickable {
                                onSelectDestination(folder.path, folder.name)
                                onDismiss()
                            },
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
