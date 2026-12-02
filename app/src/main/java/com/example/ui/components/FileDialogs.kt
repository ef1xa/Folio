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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.AddToDrive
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
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.ArchiveCompressionLevel
import com.example.model.ArchiveFormat
import com.example.model.ConflictResolution
import com.example.model.FileItem
import com.example.model.FileTransferOperation
import com.example.model.FileType
import com.example.model.StorageDrive
import com.example.model.TransferConflict
import com.example.model.TransferProgressState
import com.example.model.formatFileSize
import com.example.model.formatTimestamp
import com.example.model.formatTransferSpeed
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
    recycleBinEnabled: Boolean = true,
    pinnedFoldersEnabled: Boolean = true,
    isPinned: Boolean = false,
    fileInspectorEnabled: Boolean = true,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onTogglePin: () -> Unit = {},
    onInspectDetails: () -> Unit = {},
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
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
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
                            val countText = if (item.childCount == 1) "1 item" else "${item.childCount} items"
                            when {
                                item.sizeBytes > 0L -> "$countText · ${formatFileSize(item.sizeBytes)}"
                                item.childCount == 0 -> "$countText · 0 B"
                                else -> countText
                            }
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

            if (item.type == FileType.APK) {
                SheetMenuRow(
                    icon = Icons.Rounded.InstallMobile,
                    label = stringResource(R.string.action_install_apk),
                    tint = MaterialTheme.colorScheme.primary,
                ) {
                    onDismiss(); onInstallApk()
                }
            }
            if (item.type == FileType.ARCHIVE) {
                SheetMenuRow(
                    icon = Icons.Rounded.FolderOpen,
                    label = stringResource(R.string.action_extract_folder),
                    tint = MaterialTheme.colorScheme.primary,
                ) {
                    onDismiss(); onExtractToFolder()
                }
                SheetMenuRow(
                    icon = Icons.Rounded.Unarchive,
                    label = stringResource(R.string.action_extract_here),
                    tint = MaterialTheme.colorScheme.primary,
                ) {
                    onDismiss(); onExtractHere()
                }
            }
            SheetMenuRow(
                Icons.Rounded.Visibility,
                when {
                    item.isDirectory -> "Open Folder"
                    item.type == FileType.APK -> "Inspect APK Details"
                    item.type == FileType.ARCHIVE -> "Browse Archive Contents"
                    else -> "Open in Viewer"
                },
            ) {
                onDismiss(); onOpen()
            }
            if (pinnedFoldersEnabled && item.isDirectory && !item.isSafUri) {
                SheetMenuRow(
                    icon = Icons.Rounded.PushPin,
                    label = if (isPinned) "Unpin Folder" else "Pin Folder to Quick Access",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("sheet_toggle_pin_folder"),
                ) {
                    onDismiss(); onTogglePin()
                }
            }
            if (fileInspectorEnabled) {
                SheetMenuRow(
                    icon = Icons.Rounded.Info,
                    label = if (item.isDirectory) "Folder Properties" else "Properties & Checksums",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("sheet_inspect_details"),
                ) {
                    onDismiss(); onInspectDetails()
                }
            }
            if (!item.isSafUri) {
                SheetMenuRow(
                    icon = Icons.Rounded.AddToDrive,
                    label = stringResource(R.string.action_send_to_drive),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("sheet_send_to_google_drive"),
                ) {
                    onDismiss(); onSendToGoogleDrive()
                }
            }
            SheetMenuRow(Icons.Rounded.FolderZip, stringResource(R.string.action_compress)) {
                onDismiss(); onCompress()
            }
            SheetMenuRow(Icons.Rounded.DriveFileRenameOutline, stringResource(R.string.action_rename)) {
                onDismiss(); onRename()
            }
            SheetMenuRow(Icons.Rounded.FileCopy, stringResource(R.string.action_duplicate)) {
                onDismiss(); onDuplicate()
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
            val canUseRecycleBin = recycleBinEnabled && !item.isSafUri
            if (canUseRecycleBin) {
                SheetMenuRow(
                    icon = Icons.Rounded.DeleteOutline,
                    label = stringResource(R.string.action_move_to_recycle_bin),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("sheet_move_to_recycle_bin"),
                ) {
                    onDismiss(); onDelete()
                }
            }
            SheetMenuRow(
                icon = Icons.Rounded.DeleteForever,
                label = stringResource(R.string.action_delete_permanently),
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("sheet_delete_permanently"),
            ) {
                onDismiss(); onDeletePermanently()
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

                    if (drive.isMounted && drive.isDirectlyAccessible) {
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
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = {
            Text(text = label, style = MaterialTheme.typography.bodyLarge, color = tint)
        },
        leadingContent = {
            Icon(imageVector = icon, contentDescription = null, tint = tint)
        },
        modifier = modifier.clickable(onClick = onClick),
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
        drives.filter { drive ->
            val dest = drive.rootPath ?: drive.safTreeUri?.let { tree ->
                runCatching {
                    val uri = android.net.Uri.parse(tree)
                    android.provider.DocumentsContract.buildDocumentUriUsingTree(
                        uri,
                        android.provider.DocumentsContract.getTreeDocumentId(uri),
                    ).toString()
                }.getOrNull()
            }
            drive.isMounted && !dest.isNullOrBlank() && dest != activeRootPath
        }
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
                                val dest = drive.rootPath ?: drive.safTreeUri?.let { tree ->
                                    val uri = android.net.Uri.parse(tree)
                                    android.provider.DocumentsContract.buildDocumentUriUsingTree(
                                        uri,
                                        android.provider.DocumentsContract.getTreeDocumentId(uri),
                                    ).toString()
                                }
                                if (!dest.isNullOrBlank()) {
                                    onSelectDestination(dest, drive.label)
                                    onDismiss()
                                }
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

@Composable
fun TransferProgressDialog(
    progress: TransferProgressState,
    onCancel: () -> Unit,
) {
    val percent = (progress.progressFraction * 100f).toInt().coerceIn(0, 100)
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${progress.operationLabel} to ${progress.destinationName}",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (progress.isPreparing) "…" else "$percent%",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("transfer_progress_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = progress.currentFileName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (progress.isPreparing) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { progress.progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (progress.totalBytes > 0L) {
                            "${formatFileSize(progress.bytesTransferred)} / ${formatFileSize(progress.totalBytes)}"
                        } else {
                            "File ${progress.completedFiles.coerceAtMost(progress.totalFiles)} of ${progress.totalFiles}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = if (progress.speedBytesPerSec > 0L) {
                                formatTransferSpeed(progress.speedBytesPerSec)
                            } else {
                                "Starting…"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }

                if (progress.totalBytes > 0L && progress.totalFiles > 0) {
                    Text(
                        text = "Item ${progress.completedFiles.coerceAtMost(progress.totalFiles)} of ${progress.totalFiles}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.testTag("cancel_transfer_button"),
            ) {
                Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.error)
            }
        },
    )
}

@Composable
fun FileConflictDialog(
    conflict: TransferConflict,
    onResolve: (ConflictResolution) -> Unit,
    onCancelTransfer: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(30.dp),
            )
        },
        title = {
            Text(
                text = stringResource(R.string.conflict_dialog_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("file_conflict_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "\"${conflict.fileName}\" already exists in the destination folder. What would you like to do?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "New file: ${formatFileSize(conflict.sourceSizeBytes)} · ${formatTimestamp(conflict.sourceLastModified)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Existing: ${formatFileSize(conflict.destSizeBytes)} · ${formatTimestamp(conflict.destLastModified)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { onResolve(ConflictResolution.REPLACE) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("conflict_replace_button"),
                    ) {
                        Text(stringResource(R.string.action_replace), maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = { onResolve(ConflictResolution.REPLACE_ALL) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("conflict_replace_all_button"),
                    ) {
                        Text(stringResource(R.string.action_replace_all), maxLines = 1)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onResolve(ConflictResolution.SKIP) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("conflict_skip_button"),
                    ) {
                        Text(stringResource(R.string.action_skip), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onResolve(ConflictResolution.SKIP_ALL) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("conflict_skip_all_button"),
                    ) {
                        Text(stringResource(R.string.action_skip_all), maxLines = 1)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onCancelTransfer,
                modifier = Modifier.testTag("conflict_cancel_transfer"),
            ) {
                Text("Cancel Transfer", color = MaterialTheme.colorScheme.error)
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompressArchiveDialog(
    itemsToPack: List<FileItem>,
    onDismiss: () -> Unit,
    onConfirm: (archiveBaseName: String, format: ArchiveFormat, level: ArchiveCompressionLevel) -> Unit,
) {
    val defaultName = remember(itemsToPack) {
        if (itemsToPack.size == 1) {
            itemsToPack.first().name.substringBeforeLast('.').ifBlank { itemsToPack.first().name }
        } else {
            "Archive_${itemsToPack.size}_items"
        }
    }
    var archiveName by remember(defaultName) { mutableStateOf(defaultName) }
    var selectedFormat by remember { mutableStateOf(ArchiveFormat.ZIP) }
    var selectedLevel by remember { mutableStateOf(ArchiveCompressionLevel.NORMAL) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.FolderZip,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
        },
        title = { Text(stringResource(R.string.archive_compress_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("compress_archive_dialog"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val summary = if (itemsToPack.size == 1) {
                    "Packing \"${itemsToPack.first().name}\""
                } else {
                    "Packing ${itemsToPack.size} selected items"
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = archiveName,
                    onValueChange = { archiveName = it },
                    singleLine = true,
                    label = { Text("Archive name") },
                    suffix = { Text(".${selectedFormat.extension}", style = MaterialTheme.typography.labelMedium) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("compress_archive_name_input"),
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Format",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ArchiveFormat.entries.forEach { format ->
                            FilterChip(
                                selected = selectedFormat == format,
                                onClick = { selectedFormat = format },
                                label = { Text(format.label) },
                                modifier = Modifier.testTag("compress_format_${format.extension}"),
                            )
                        }
                    }
                    Text(
                        text = "Supports extracting ZIP, 7z, and RAR. Packing creates standard ZIP or 7z archives.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Compression level",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ArchiveCompressionLevel.entries.forEach { level ->
                            FilterChip(
                                selected = selectedLevel == level,
                                onClick = { selectedLevel = level },
                                label = { Text(level.label, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (archiveName.isNotBlank()) {
                        onConfirm(archiveName.trim(), selectedFormat, selectedLevel)
                        onDismiss()
                    }
                },
                enabled = archiveName.isNotBlank(),
                modifier = Modifier.testTag("confirm_compress_archive"),
            ) {
                Text("Pack")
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
fun DeleteConfirmationDialog(
    items: List<FileItem>,
    recycleBinEnabled: Boolean,
    initialForcePermanent: Boolean = false,
    onConfirm: (permanent: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val allSaf = items.all { it.isSafUri }
    val mustBePermanent = initialForcePermanent || !recycleBinEnabled || allSaf
    var deletePermanently by remember(items, recycleBinEnabled, initialForcePermanent) {
        mutableStateOf(mustBePermanent)
    }
    val targetDescription = when {
        items.size == 1 -> "\"${items.first().name}\""
        items.size <= 3 -> items.joinToString(", ") { "\"${it.name}\"" }
        else -> "${items.size} selected items"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (deletePermanently) Icons.Rounded.DeleteForever else Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(30.dp),
            )
        },
        title = {
            Text(
                text = if (deletePermanently) "Delete Permanently?" else "Move to Recycle Bin?",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("delete_confirmation_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = if (deletePermanently) {
                        "Are you sure you want to permanently delete $targetDescription? This action cannot be undone."
                    } else {
                        "Move $targetDescription to the Recycle Bin? Items in the Recycle Bin are automatically deleted after 30 days."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (allSaf && recycleBinEnabled) {
                    Text(
                        text = "USB drive items are erased directly and bypass the local Recycle Bin.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (!mustBePermanent) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (deletePermanently) {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = BorderStroke(
                            1.dp,
                            if (deletePermanently) {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { deletePermanently = !deletePermanently }
                            .testTag("delete_permanently_checkbox_row"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = deletePermanently,
                                onCheckedChange = { deletePermanently = it },
                                modifier = Modifier.testTag("delete_permanently_checkbox"),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.action_delete_permanently),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (deletePermanently) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                                Text(
                                    text = "Skip Recycle Bin and erase immediately",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(deletePermanently)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("confirm_delete_button"),
            ) {
                Text(
                    text = stringResource(
                        if (deletePermanently) R.string.action_delete_permanently else R.string.action_move_to_recycle_bin
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_delete_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

