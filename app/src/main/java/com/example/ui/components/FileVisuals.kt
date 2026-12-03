package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.FileItem
import com.example.model.FileType
import com.example.ui.theme.AudioRose
import com.example.ui.theme.BinarySlate
import com.example.ui.theme.CodeEmerald
import com.example.ui.theme.CsvTeal
import com.example.ui.theme.DocumentCobalt
import com.example.ui.theme.ExcelGreen
import com.example.ui.theme.FolderAmber
import com.example.ui.theme.ImageViolet
import com.example.ui.theme.PdfCrimson
import com.example.ui.theme.PowerPointOrange
import com.example.ui.theme.VideoIndigo
import com.example.ui.theme.LocalThemeConfig
import com.example.ui.theme.WordBlue

fun fileTypeIcon(type: FileType): ImageVector = when (type) {
    FileType.FOLDER -> Icons.Rounded.Folder
    FileType.IMAGE -> Icons.Rounded.Image
    FileType.PDF -> Icons.Rounded.PictureAsPdf
    FileType.WORD -> Icons.Rounded.Article
    FileType.EXCEL -> Icons.Rounded.GridOn
    FileType.POWERPOINT -> Icons.Rounded.Slideshow
    FileType.MARKDOWN -> Icons.Rounded.Description
    FileType.CODE -> Icons.Rounded.Code
    FileType.TEXT -> Icons.Rounded.TextSnippet
    FileType.CSV -> Icons.Rounded.TableChart
    FileType.VIDEO -> Icons.Rounded.VideoFile
    FileType.AUDIO -> Icons.Rounded.AudioFile
    FileType.APK -> Icons.Rounded.Android
    FileType.ARCHIVE -> Icons.Rounded.FolderZip
    FileType.OTHER -> Icons.Rounded.InsertDriveFile
}

fun fileTypeAccent(type: FileType): Color = when (type) {
    FileType.FOLDER -> FolderAmber
    FileType.IMAGE -> ImageViolet
    FileType.PDF -> PdfCrimson
    FileType.WORD -> WordBlue
    FileType.EXCEL -> ExcelGreen
    FileType.POWERPOINT -> PowerPointOrange
    FileType.MARKDOWN -> DocumentCobalt
    FileType.CODE -> CodeEmerald
    FileType.TEXT -> DocumentCobalt
    FileType.CSV -> CsvTeal
    FileType.VIDEO -> VideoIndigo
    FileType.AUDIO -> AudioRose
    FileType.APK -> CodeEmerald
    FileType.ARCHIVE -> PowerPointOrange
    FileType.OTHER -> BinarySlate
}

@Composable
fun FileThumbnailBadge(
    item: FileItem,
    size: Dp = 44.dp,
    cornerRadius: Dp = 12.dp,
    showThumbnail: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val themeConfig = LocalThemeConfig.current
    val accent = if (themeConfig.useCustomIconColor) {
        Color(themeConfig.customIconArgb)
    } else {
        fileTypeAccent(item.type)
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(accent.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        if (showThumbnail && item.type == FileType.IMAGE && item.file.exists()) {
            AsyncImage(
                model = item.file,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = fileTypeIcon(item.type),
                contentDescription = item.type.label,
                tint = accent,
                modifier = Modifier.size(size * 0.54f),
            )
        }
    }
}
