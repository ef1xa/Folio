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
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.FileItem
import com.example.model.formatFileSize
import com.example.ui.theme.FolderAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateActionSheet(
    onDismiss: () -> Unit,
    onCreateFolder: () -> Unit,
    onCreateDocument: () -> Unit,
    onImportPhotos: () -> Unit,
    onImportFiles: () -> Unit,
    onConnectPhoneFolder: () -> Unit,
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
                text = "Add or Connect",
                style = MaterialTheme.typography.titleLarge,
            )

            ActionGridTile(
                icon = Icons.Rounded.PhoneAndroid,
                label = stringResource(R.string.action_connect_phone_folder),
                accent = MaterialTheme.colorScheme.tertiary,
                onClick = {
                    onDismiss()
                    onConnectPhoneFolder()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sheet_connect_phone_folder"),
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
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onMove: () -> Unit,
    onToggleStar: () -> Unit,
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
                            "${item.childCount} items · ${formatFileSize(item.sizeBytes)}"
                        } else {
                            "${item.type.label} · ${formatFileSize(item.sizeBytes)}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SheetMenuRow(Icons.Rounded.Visibility, if (item.isDirectory) "Open Folder" else "Open in Viewer") {
                onDismiss(); onOpen()
            }
            SheetMenuRow(Icons.AutoMirrored.Rounded.DriveFileMove, stringResource(R.string.action_move)) {
                onDismiss(); onMove()
            }
            SheetMenuRow(Icons.Rounded.DriveFileRenameOutline, stringResource(R.string.action_rename)) {
                onDismiss(); onRename()
            }
            SheetMenuRow(Icons.Rounded.ContentCopy, stringResource(R.string.action_duplicate)) {
                onDismiss(); onDuplicate()
            }
            SheetMenuRow(
                if (item.isStarred) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                if (item.isStarred) stringResource(R.string.action_unstar) else stringResource(R.string.action_star),
            ) {
                onDismiss(); onToggleStar()
            }
            if (!item.isDirectory) {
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
fun MoveToFolderDialog(
    itemsToMove: List<FileItem>,
    activeRootPath: String,
    rootLabel: String,
    allFolders: List<FileItem>,
    onDismiss: () -> Unit,
    onSelectDestination: (folderPath: String, folderName: String) -> Unit,
) {
    val validFolders = remember(itemsToMove, allFolders) {
        val movingPaths = itemsToMove.map { it.path }.toSet()
        allFolders.filter { folder ->
            folder.path !in movingPaths &&
                itemsToMove.none { src -> src.isDirectory && folder.path.startsWith("${src.path}/") }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            val label = if (itemsToMove.size == 1) "\"${itemsToMove.first().name}\"" else "${itemsToMove.size} items"
            Text("Move $label to…")
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
            ) {
                item(key = "move_root") {
                    ListItem(
                        headlineContent = { Text(rootLabel) },
                        leadingContent = {
                            Icon(Icons.Rounded.Home, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        },
                        modifier = Modifier.clickable {
                            onSelectDestination(activeRootPath, rootLabel)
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
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
