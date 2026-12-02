package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AddToDrive
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.FileItem
import com.example.model.formatFileSize
import com.example.viewmodel.DriveTransferDirection
import com.example.viewmodel.DriveTransferRecord
import com.example.viewmodel.GoogleDriveUiState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GoogleDrivePanel(
    state: GoogleDriveUiState,
    currentBrowsedPath: String,
    onRefreshStatus: () -> Unit,
    onOpenDriveApp: () -> Unit,
    onSendPickedUris: (List<Uri>) -> Unit,
    onSendCurrentFolderAsZip: (File) -> Unit,
    onSendCurrentFolderFiles: (File) -> Unit,
    onImportFromDrive: (List<Uri>) -> Unit,
    onClearRecent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) {
        onRefreshStatus()
    }

    val currentFolder = remember(currentBrowsedPath) { File(currentBrowsedPath) }
    val isStorageRoot = remember(currentBrowsedPath) {
        val normalized = currentBrowsedPath.trimEnd('/')
        normalized == "/storage/emulated/0" || normalized == "/sdcard" || normalized == "/storage"
    }
    val currentFolderName = remember(currentBrowsedPath, isStorageRoot) {
        if (isStorageRoot) "Internal Storage" else currentFolder.name.ifBlank { "Internal Storage" }
    }

    val sendFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) onSendPickedUris(uris)
        },
    )

    val importFromDriveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) onImportFromDrive(uris)
        },
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 760.dp),
    ) {
        if (state.isBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header Card: Ready status + Open Google Drive App
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (state.isDriveAppInstalled) Icons.Rounded.CloudDone else Icons.Rounded.AddToDrive,
                                    contentDescription = "Google Drive",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Google Drive",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = if (state.isDriveAppInstalled) {
                                        "Ready — uses the Google Drive app on your phone with zero setup."
                                    } else {
                                        "Send & import files via Android Drive share and system file picker."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (state.isBusy && !state.busyLabel.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Text(
                                        text = state.busyLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                        }

                        if (state.error != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = state.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }

                        if (state.isDriveAppInstalled) {
                            FilledTonalButton(
                                onClick = onOpenDriveApp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("drive_open_app_button"),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Open Google Drive App")
                            }
                        }
                    }
                }
            }

            // Send to Google Drive Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.CloudUpload,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Send Files & Folders to Drive",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        Button(
                            onClick = { sendFilesLauncher.launch(arrayOf("*/*")) },
                            enabled = !state.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("drive_pick_send_files_button"),
                        ) {
                            Icon(Icons.Rounded.Send, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Pick & Send Files to Drive")
                        }

                        if (!isStorageRoot && currentFolder.exists() && currentFolder.isDirectory) {
                            OutlinedButton(
                                onClick = { onSendCurrentFolderAsZip(currentFolder) },
                                enabled = !state.isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("drive_send_current_folder_zip_button"),
                            ) {
                                Icon(Icons.Rounded.FolderZip, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Send \"$currentFolderName\" as ZIP",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            OutlinedButton(
                                onClick = { onSendCurrentFolderFiles(currentFolder) },
                                enabled = !state.isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("drive_send_current_folder_files_button"),
                            ) {
                                Icon(Icons.Rounded.CloudUpload, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Send Files in \"$currentFolderName\"",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Text(
                            text = "You can also tap the menu (⋮) on any file or folder in the Files tab—or multi-select items—and tap \"Send to Google Drive\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Import from Google Drive Card
            item {
                OutlinedCard(
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.CloudDownload,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Import from Google Drive",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            text = "Open Android's file picker, choose Google Drive from the side menu (☰), and copy selected Drive files straight into \"$currentFolderName\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FilledTonalButton(
                            onClick = { importFromDriveLauncher.launch(arrayOf("*/*")) },
                            enabled = !state.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("drive_import_files_button"),
                        ) {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Import Files from Google Drive")
                        }
                    }
                }
            }

            // Recent Drive Activity
            if (state.recentTransfers.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Recent Drive Activity",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onClearRecent) {
                            Text("Clear")
                        }
                    }
                }

                items(state.recentTransfers, key = { it.id }) { record ->
                    DriveActivityRow(record = record)
                }
            }
        }
    }
}

@Composable
private fun DriveActivityRow(record: DriveTransferRecord) {
    val timeLabel = remember(record.timestampMs) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(record.timestampMs))
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (record.direction == DriveTransferDirection.SENT) {
                    Icons.Rounded.CloudUpload
                } else {
                    Icons.Rounded.CloudDownload
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = record.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = timeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Clean, zero-setup modal dialog triggered from any File / Folder options sheet or Multi-Select
 * action bar to send files and entire folders straight to the Google Drive app.
 */
@Composable
fun SendToGoogleDriveDialog(
    itemsToSend: List<FileItem>,
    isBusy: Boolean,
    busyLabel: String?,
    onDismiss: () -> Unit,
    onSendAsZip: () -> Unit,
    onSendAsFiles: () -> Unit,
) {
    val folderCount = itemsToSend.count { it.isDirectory }
    val fileCount = itemsToSend.count { !it.isDirectory }
    val hasFolders = folderCount > 0

    val selectionSummary = remember(itemsToSend) {
        when {
            itemsToSend.size == 1 -> {
                val single = itemsToSend.first()
                if (single.isDirectory) "Folder: ${single.name} (includes all subfolders & files)"
                else "File: ${single.name} (${formatFileSize(single.sizeBytes)})"
            }
            folderCount > 0 && fileCount > 0 ->
                "$folderCount folder${if (folderCount == 1) "" else "s"} & $fileCount file${if (fileCount == 1) "" else "s"}"
            folderCount > 0 ->
                "$folderCount folder${if (folderCount == 1) "" else "s"} (includes all subfolders & files)"
            else ->
                "$fileCount file${if (fileCount == 1) "" else "s"}"
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!isBusy) onDismiss()
        },
        icon = {
            Icon(
                Icons.Rounded.AddToDrive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text("Send to Google Drive") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = selectionSummary,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }

                Text(
                    text = if (hasFolders) {
                        "Choose how to send to your Google Drive app. Packing as a ZIP keeps your exact subfolder layout intact."
                    } else {
                        "Opens Google Drive so you can pick the destination Drive folder and upload right away."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (hasFolders) {
                    Button(
                        onClick = onSendAsZip,
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("send_drive_app_zip_button"),
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(busyLabel ?: "Packing Folder…")
                        } else {
                            Icon(Icons.Rounded.FolderZip, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Send Folder as ZIP to Drive")
                        }
                    }

                    OutlinedButton(
                        onClick = onSendAsFiles,
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("send_drive_app_files_button"),
                    ) {
                        Icon(Icons.Rounded.Send, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Send All Files Inside Folder")
                    }
                } else {
                    Button(
                        onClick = onSendAsFiles,
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("send_drive_app_direct_button"),
                    ) {
                        Icon(Icons.Rounded.Send, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Send via Google Drive App")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            if (!isBusy) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )
}
