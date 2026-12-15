package com.example.model

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

enum class FileType(val label: String) {
    FOLDER("Folder"),
    IMAGE("Image"),
    PDF("PDF"),
    WORD("Word"),
    EXCEL("Excel"),
    POWERPOINT("Slides"),
    MARKDOWN("Markdown"),
    CODE("Code"),
    TEXT("Text"),
    CSV("Table"),
    VIDEO("Video"),
    AUDIO("Audio"),
    APK("APK"),
    ARCHIVE("Archive"),
    OTHER("File"),
}

enum class SortOption(val label: String) {
    NAME_ASC("Name (A–Z)"),
    DATE_DESC("Newest First"),
    SIZE_DESC("Largest First"),
    TYPE("File Type"),
}

enum class ViewMode {
    LIST,
    GRID,
}

enum class AppTab {
    FILES,
    NETWORK,
    RECYCLE_BIN,
    STORAGE,
    SETTINGS,
}

enum class ClipboardMode {
    COPY,
    CUT,
}

data class FileClipboard(
    val items: List<FileItem>,
    val mode: ClipboardMode,
) {
    val totalBytes: Long get() = items.sumOf { it.sizeBytes }
}

enum class FileTransferOperation(val label: String) {
    MOVE("Move to"),
    COPY("Copy to"),
    CUT("Cut to"),
}

enum class ConflictResolution {
    SKIP,
    SKIP_ALL,
    REPLACE,
    REPLACE_ALL,
}

data class TransferConflict(
    val fileName: String,
    val sourcePath: String,
    val destPath: String,
    val sourceSizeBytes: Long,
    val destSizeBytes: Long,
    val sourceLastModified: Long,
    val destLastModified: Long,
    val isDirectory: Boolean,
)

data class TransferProgressState(
    val operationLabel: String,
    val destinationName: String,
    val currentFileName: String,
    val completedFiles: Int,
    val totalFiles: Int,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val isPreparing: Boolean = false,
) {
    val progressFraction: Float
        get() = when {
            totalBytes > 0L -> (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            totalFiles > 0 -> (completedFiles.toFloat() / totalFiles.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

data class TransferResultSummary(
    val completedCount: Int,
    val skippedCount: Int,
    val replacedCount: Int,
    val movedAbsolutePairs: List<Pair<String, String>>,
    val totalBytesTransferred: Long,
    val cancelled: Boolean = false,
)

enum class ArchiveFormat(val extension: String, val label: String) {
    ZIP("zip", "ZIP (.zip)"),
    SEVEN_Z("7z", "7-Zip (.7z)"),
}

enum class ArchiveCompressionLevel(val label: String) {
    STORE("Store (Fastest)"),
    NORMAL("Normal"),
    BEST("Maximum"),
}

data class ArchiveEntryInfo(
    val name: String,
    val isDirectory: Boolean,
    val uncompressedBytes: Long,
    val compressedBytes: Long,
    val lastModified: Long,
)

const val ROOT_DRIVE_ID = "root_filesystem"

data class StorageDrive(
    val id: String,
    val label: String,
    val rootPath: String?,
    val isInternal: Boolean,
    val isRemovable: Boolean,
    val isMounted: Boolean,
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val stateLabel: String = "Mounted",
    val safTreeUri: String? = null,
    val volumeUuid: String? = null,
    val isRoot: Boolean = false,
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
    val isSafDrive: Boolean get() = !safTreeUri.isNullOrBlank()
    val isDirectlyAccessible: Boolean get() = !rootPath.isNullOrBlank() || isSafDrive
    val needsSafGrant: Boolean get() = isRemovable && isMounted && rootPath.isNullOrBlank() && safTreeUri.isNullOrBlank()
}

data class FileItem(
    val path: String,
    val relativePath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val type: FileType,
    val childCount: Int = 0,
    val safTreeUri: String? = null,
    val safDocumentId: String? = null,
    val isRootItem: Boolean = false,
    val permissions: String? = null,
    val ownerGroup: String? = null,
    val symlinkTarget: String? = null,
) {
    val isSafUri: Boolean get() = path.startsWith("content://")
    val file: File get() = File(path)
    val extension: String
        get() = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase(Locale.ROOT)
}

data class BreadcrumbSegment(
    val name: String,
    val path: String,
    val isRoot: Boolean,
)

data class StorageCategoryStats(
    val type: FileType,
    val label: String,
    val bytes: Long,
    val fileCount: Int,
)

data class TrashEntry(
    val id: String,
    val trashPath: String,
    val originalPath: String,
    val displayName: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val deletedAt: Long,
    val type: FileType,
)

fun classifyFileType(file: File): FileType {
    if (file.isDirectory) return FileType.FOLDER
    return classifyExtension(file.extension)
}

fun classifyFileType(name: String, isDirectory: Boolean): FileType {
    if (isDirectory) return FileType.FOLDER
    val ext = name.substringAfterLast('.', "")
    if (ext == name) {
        val lower = name.lowercase(Locale.ROOT)
        if (lower in setOf("hosts", "fstab", "environ", "cmdline", "version", "mounts", "cpuinfo", "meminfo")) {
            return FileType.TEXT
        }
        return FileType.OTHER
    }
    return classifyExtension(ext)
}

fun classifyExtension(extension: String): FileType {
    return when (extension.lowercase(Locale.ROOT)) {
        "png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif", "avif", "svg" -> FileType.IMAGE
        "pdf" -> FileType.PDF
        "docx", "doc", "rtf", "odt" -> FileType.WORD
        "xlsx", "xls", "ods" -> FileType.EXCEL
        "pptx", "ppt", "odp" -> FileType.POWERPOINT
        "md", "markdown" -> FileType.MARKDOWN
        "kt", "kts", "java", "json", "xml", "py", "js", "ts", "tsx", "html", "htm", "xhtml", "css", "yaml", "yml", "gradle", "sh", "sql", "c", "cpp", "h", "hpp", "cs", "go", "rs", "php", "rb", "swift", "toml" -> FileType.CODE
        "csv", "tsv" -> FileType.CSV
        "txt", "log", "ini", "cfg", "conf", "prop", "rc", "properties", "env" -> FileType.TEXT
        "mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v", "ts", "flv", "wmv", "mpg", "mpeg" -> FileType.VIDEO
        "wav", "mp3", "m4a", "ogg", "aac", "flac", "opus", "wma", "amr", "mid", "midi", "aiff" -> FileType.AUDIO
        "apk" -> FileType.APK
        "zip", "7z", "rar" -> FileType.ARCHIVE
        else -> FileType.OTHER
    }
}

fun inferMimeTypeFromName(name: String): String {
    return when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "pdf" -> "application/pdf"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "doc" -> "application/msword"
        "rtf" -> "application/rtf"
        "odt" -> "application/vnd.oasis.opendocument.text"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "xls" -> "application/vnd.ms-excel"
        "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "ppt" -> "application/vnd.ms-powerpoint"
        "odp" -> "application/vnd.oasis.opendocument.presentation"
        "md", "markdown" -> "text/markdown"
        "json" -> "application/json"
        "csv" -> "text/csv"
        "xml" -> "application/xml"
        "html" -> "text/html"
        "txt", "log", "kt", "java", "py", "js" -> "text/plain"
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "avi" -> "video/x-msvideo"
        "3gp" -> "video/3gpp"
        "wmv" -> "video/x-ms-wmv"
        "flv" -> "video/x-flv"
        "ts" -> "video/mp2t"
        "mpg", "mpeg" -> "video/mpeg"
        "wav" -> "audio/wav"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "ogg" -> "audio/ogg"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "opus" -> "audio/opus"
        "wma" -> "audio/x-ms-wma"
        "amr" -> "audio/amr"
        "mid", "midi" -> "audio/midi"
        "apk" -> "application/vnd.android.package-archive"
        "zip" -> "application/zip"
        "7z" -> "application/x-7z-compressed"
        "rar" -> "application/vnd.rar"
        else -> "application/octet-stream"
    }
}

fun isPrintableFileType(type: FileType): Boolean = when (type) {
    FileType.IMAGE,
    FileType.PDF,
    FileType.WORD,
    FileType.EXCEL,
    FileType.POWERPOINT,
    FileType.MARKDOWN,
    FileType.CODE,
    FileType.TEXT,
    FileType.CSV,
    -> true
    FileType.FOLDER, FileType.VIDEO, FileType.AUDIO, FileType.APK, FileType.ARCHIVE, FileType.OTHER -> false
}

fun isPrintableFile(item: FileItem): Boolean = !item.isDirectory && isPrintableFileType(item.type)

fun canPrintSelection(items: List<FileItem>): Boolean {
    if (items.isEmpty()) return false
    if (items.size == 1) return isPrintableFile(items.first())
    return items.all { !it.isDirectory && it.type == FileType.IMAGE }
}

fun printableFormatSubtitle(item: FileItem): String {
    val ext = item.extension
    return when {
        ext in setOf("html", "htm", "xhtml") -> "Print formatted HTML page"
        ext == "svg" -> "Print vector graphic"
        item.type == FileType.PDF -> "Print PDF via Android Print"
        item.type == FileType.IMAGE -> "Print image fitted to page"
        item.type == FileType.WORD -> "Print Word / rich document"
        item.type == FileType.EXCEL -> "Print spreadsheet workbook"
        item.type == FileType.POWERPOINT -> "Print presentation slides"
        item.type == FileType.MARKDOWN -> "Print Markdown document"
        item.type == FileType.CSV -> "Print CSV / table data"
        item.type == FileType.CODE -> "Print source code"
        item.type == FileType.TEXT -> "Print plain text document"
        else -> "Send to Android Print Service"
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val digitGroup = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
    val value = bytes / 1024.0.pow(digitGroup.toDouble())
    return if (digitGroup == 0) {
        "$bytes B"
    } else {
        String.format(Locale.US, "%.1f %s", value, units[digitGroup])
    }
}

fun formatTransferSpeed(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return "0 B/s"
    return "${formatFileSize(bytesPerSec)}/s"
}

fun formatTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return "—"
    val now = System.currentTimeMillis()
    val diffMs = now - epochMs
    return when {
        diffMs < 60_000L -> "Just now"
        diffMs < 3_600_000L -> "${diffMs / 60_000L}m ago"
        diffMs < 86_400_000L -> "${diffMs / 3_600_000L}h ago"
        else -> SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(epochMs))
    }
}

fun formatFullTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return "—"
    return SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.US).format(Date(epochMs))
}
