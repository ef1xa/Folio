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
    MARKDOWN("Markdown"),
    CODE("Code"),
    TEXT("Text"),
    CSV("Table"),
    AUDIO("Audio"),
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
    RECENT,
    STARRED,
    STORAGE,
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
    val isStarred: Boolean = false,
) {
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
    val originalRelativePath: String,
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

fun classifyExtension(extension: String): FileType {
    return when (extension.lowercase(Locale.ROOT)) {
        "png", "jpg", "jpeg", "webp", "gif", "bmp", "heic" -> FileType.IMAGE
        "pdf" -> FileType.PDF
        "md", "markdown" -> FileType.MARKDOWN
        "kt", "kts", "java", "json", "xml", "py", "js", "ts", "tsx", "html", "css", "yaml", "yml", "gradle", "sh", "sql" -> FileType.CODE
        "csv", "tsv" -> FileType.CSV
        "txt", "log", "ini", "cfg", "properties" -> FileType.TEXT
        "wav", "mp3", "m4a", "ogg", "aac", "flac" -> FileType.AUDIO
        else -> FileType.OTHER
    }
}

fun inferMimeType(file: File): String {
    return when (file.extension.lowercase(Locale.ROOT)) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "pdf" -> "application/pdf"
        "md", "markdown" -> "text/markdown"
        "json" -> "application/json"
        "csv" -> "text/csv"
        "xml" -> "application/xml"
        "html" -> "text/html"
        "txt", "log", "kt", "java", "py", "js" -> "text/plain"
        "wav" -> "audio/wav"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "ogg" -> "audio/ogg"
        else -> "application/octet-stream"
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
