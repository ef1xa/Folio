package com.example.data

import android.content.Context
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.example.model.FileItem
import com.example.model.FileType
import com.example.model.formatFileSize
import com.example.model.inferMimeTypeFromName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

data class FileInspectionDetails(
    val item: FileItem,
    val displayPath: String,
    val parentPath: String,
    val exactBytes: Long,
    val formattedSize: String,
    val mimeType: String,
    val permissionsText: String,
    val isHidden: Boolean,
    val folderFileCount: Int = 0,
    val folderSubdirCount: Int = 0,
    val imageResolution: String? = null,
    val exifMetadata: List<Pair<String, String>> = emptyList(),
    val mediaMetadata: List<Pair<String, String>> = emptyList(),
)

data class FileChecksums(
    val md5: String,
    val sha256: String,
)

object FileInspector {

    suspend fun inspect(context: Context, item: FileItem): FileInspectionDetails = withContext(Dispatchers.IO) {
        val file = item.file
        val isLocal = !item.isSafUri && file.exists()
        val displayPath = if (item.isSafUri) item.relativePath.ifBlank { item.name } else file.absolutePath
        val parentPath = if (item.isSafUri) "USB Drive" else (file.parent ?: "/")
        val mime = if (item.isDirectory) "inode/directory" else inferMimeTypeFromName(item.name)

        var exactBytes = item.sizeBytes
        var folderFiles = 0
        var folderSubdirs = 0
        if (item.isDirectory && isLocal) {
            var visited = 0
            fun walkDir(dir: File) {
                if (visited >= 8_000) return
                dir.listFiles()?.forEach { child ->
                    if (visited >= 8_000) return@forEach
                    visited++
                    if (child.isDirectory) {
                        folderSubdirs++
                        walkDir(child)
                    } else {
                        folderFiles++
                        exactBytes += child.length().coerceAtLeast(0L)
                    }
                }
            }
            exactBytes = 0L
            walkDir(file)
        } else if (isLocal) {
            exactBytes = file.length().coerceAtLeast(0L)
        }

        val perms = if (isLocal) {
            buildList {
                if (file.canRead()) add("Read")
                if (file.canWrite()) add("Write")
                if (file.canExecute()) add("Exec")
            }.joinToString(" · ").ifBlank { "Restricted" }
        } else {
            "SAF Volume"
        }

        var resolution: String? = null
        val exifList = mutableListOf<Pair<String, String>>()
        val mediaList = mutableListOf<Pair<String, String>>()

        if (!item.isDirectory && item.type == FileType.IMAGE && isLocal) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, opts)
                if (opts.outWidth > 0 && opts.outHeight > 0) {
                    resolution = "${opts.outWidth} × ${opts.outHeight} px"
                }
            }
            runCatching {
                val exif = ExifInterface(file.absolutePath)
                val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
                val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
                val camera = listOf(make, model).filter { it.isNotBlank() }.distinct().joinToString(" ")
                if (camera.isNotBlank()) exifList.add("Camera" to camera)
                exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { exifList.add("Date Taken" to it) }
                exif.getAttribute(ExifInterface.TAG_F_NUMBER)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { exifList.add("Aperture" to "f/$it") }
                exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)
                    ?.toDoubleOrNull()
                    ?.let { exp ->
                        val label = if (exp > 0.0 && exp < 1.0) "1/${(1.0 / exp).toInt()} s" else "${exp} s"
                        exifList.add("Exposure" to label)
                    }
                @Suppress("DEPRECATION")
                val iso = exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)
                    ?: exif.getAttribute("PhotographicSensitivity")
                iso?.takeIf { it.isNotBlank() }
                    ?.let { exifList.add("ISO" to it) }
                exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { exifList.add("Focal Length" to it) }
            }
        }

        if (!item.isDirectory && (item.type == FileType.VIDEO || item.type == FileType.AUDIO)) {
            val retriever = MediaMetadataRetriever()
            runCatching {
                if (item.isSafUri) {
                    retriever.setDataSource(context, Uri.parse(item.path))
                } else if (isLocal) {
                    retriever.setDataSource(file.absolutePath)
                }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?.takeIf { it > 0L }
                    ?.let { ms -> mediaList.add("Duration" to formatDurationMs(ms)) }
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                if (w != null && h != null && w > 0 && h > 0) {
                    mediaList.add("Resolution" to "$w × $h px")
                }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toLongOrNull()
                    ?.takeIf { it > 0L }
                    ?.let { bps -> mediaList.add("Bitrate" to "${bps / 1000L} kbps") }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { mediaList.add("Title" to it) }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { mediaList.add("Artist" to it) }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { mediaList.add("Album" to it) }
            }
            runCatching { retriever.release() }
        }

        FileInspectionDetails(
            item = item,
            displayPath = displayPath,
            parentPath = parentPath,
            exactBytes = exactBytes,
            formattedSize = formatFileSize(exactBytes),
            mimeType = mime,
            permissionsText = perms,
            isHidden = item.name.startsWith("."),
            folderFileCount = folderFiles,
            folderSubdirCount = folderSubdirs,
            imageResolution = resolution,
            exifMetadata = exifList,
            mediaMetadata = mediaList,
        )
    }

    suspend fun computeChecksums(
        context: Context,
        item: FileItem,
        onProgress: (Float) -> Unit,
    ): Result<FileChecksums> = withContext(Dispatchers.IO) {
        runCatching {
            val md5 = MessageDigest.getInstance("MD5")
            val sha256 = MessageDigest.getInstance("SHA-256")
            val total = item.sizeBytes.coerceAtLeast(1L)
            val stream = if (item.isSafUri) {
                context.contentResolver.openInputStream(Uri.parse(item.path))
                    ?: error("Unable to open USB file stream.")
            } else {
                FileInputStream(item.file)
            }
            stream.use { input ->
                val buf = ByteArray(128 * 1024)
                var readTotal = 0L
                var lastEmit = 0L
                while (true) {
                    ensureActive()
                    val read = input.read(buf)
                    if (read <= 0) break
                    md5.update(buf, 0, read)
                    sha256.update(buf, 0, read)
                    readTotal += read
                    val now = System.currentTimeMillis()
                    if (now - lastEmit >= 80L) {
                        lastEmit = now
                        onProgress((readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                    }
                }
            }
            onProgress(1f)
            FileChecksums(
                md5 = md5.digest().toHexString(),
                sha256 = sha256.digest().toHexString(),
            )
        }
    }

    private fun formatDurationMs(ms: Long): String {
        val totalSeconds = ms / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    private fun ByteArray.toHexString(): String {
        val chars = CharArray(size * 2)
        val hex = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }
}
