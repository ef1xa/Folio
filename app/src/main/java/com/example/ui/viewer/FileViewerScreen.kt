package com.example.ui.viewer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.example.data.FileRepository
import com.example.model.FileItem
import com.example.model.FileType
import com.example.model.formatFileSize
import com.example.model.isPrintableFileType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileViewerScreen(
    file: FileItem,
    siblingImages: List<FileItem>,
    repository: FileRepository,
    onBack: () -> Unit,
    onSwitchImage: (FileItem) -> Unit,
    onToggleStar: (FileItem) -> Unit,
    onInstallApk: (FileItem) -> Unit,
    onExtractHere: (FileItem) -> Unit,
    onExtractToFolder: (FileItem) -> Unit,
    onPrint: (FileItem) -> Unit,
    onShare: (FileItem) -> Unit,
    onExport: (FileItem) -> Unit,
    onDelete: (FileItem) -> Unit,
    onFileModified: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("built_in_file_viewer"),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("viewer_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Close viewer",
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = file.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${file.type.label.uppercase()} · ${formatFileSize(file.sizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (isPrintableFileType(file.type)) {
                        IconButton(
                            onClick = { onPrint(file) },
                            modifier = Modifier.testTag("viewer_print_button"),
                        ) {
                            Icon(Icons.Rounded.Print, contentDescription = "Print file")
                        }
                    }
                    IconButton(
                        onClick = { onToggleStar(file) },
                        modifier = Modifier.testTag("viewer_star_button"),
                    ) {
                        Icon(
                            imageVector = if (file.isStarred) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                            contentDescription = if (file.isStarred) "Unstar file" else "Star file",
                            tint = if (file.isStarred) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = { onShare(file) },
                        modifier = Modifier.testTag("viewer_share_button"),
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share file")
                    }
                    IconButton(
                        onClick = { onExport(file) },
                        modifier = Modifier.testTag("viewer_export_button"),
                    ) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = "Export file")
                    }
                    IconButton(
                        onClick = { onDelete(file) },
                        modifier = Modifier.testTag("viewer_delete_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Move to trash",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        val contentMod = Modifier
            .fillMaxSize()
            .padding(innerPadding)

        when (file.type) {
            FileType.IMAGE -> ImageViewerPane(
                item = file,
                siblingImages = siblingImages,
                onSwitchImage = onSwitchImage,
                modifier = contentMod,
            )
            FileType.PDF -> PdfViewerPane(
                item = file,
                modifier = contentMod,
            )
            FileType.WORD -> WordDocumentViewerPane(
                item = file,
                modifier = contentMod,
            )
            FileType.EXCEL -> ExcelWorkbookViewerPane(
                item = file,
                modifier = contentMod,
            )
            FileType.POWERPOINT -> PowerPointViewerPane(
                item = file,
                modifier = contentMod,
            )
            FileType.MARKDOWN, FileType.CODE, FileType.TEXT -> TextCodeMarkdownViewerPane(
                item = file,
                repository = repository,
                onSaved = onFileModified,
                modifier = contentMod,
            )
            FileType.CSV -> CsvTableViewerPane(
                item = file,
                repository = repository,
                modifier = contentMod,
            )
            FileType.AUDIO -> AudioPlayerPane(
                item = file,
                modifier = contentMod,
            )
            FileType.APK -> ApkInstallerPane(
                item = file,
                onInstallApk = onInstallApk,
                modifier = contentMod,
            )
            FileType.ARCHIVE -> ArchiveViewerPane(
                item = file,
                onExtractHere = onExtractHere,
                onExtractToFolder = onExtractToFolder,
                modifier = contentMod,
            )
            FileType.OTHER, FileType.FOLDER -> BinaryInspectorPane(
                item = file,
                repository = repository,
                modifier = contentMod,
            )
        }
    }
}
