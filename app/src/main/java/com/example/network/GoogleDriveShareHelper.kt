package com.example.network

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.example.data.AppLogCategory
import com.example.data.AppLogger
import com.example.model.inferMimeTypeFromName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object GoogleDriveShareHelper {

    const val GOOGLE_DRIVE_PACKAGE = "com.google.android.apps.docs"

    fun isGoogleDriveAppInstalled(context: Context): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    GOOGLE_DRIVE_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(GOOGLE_DRIVE_PACKAGE, 0)
            }
            true
        }.getOrDefault(false)
    }

    fun openGoogleDriveApp(context: Context): Result<String> = runCatching {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(GOOGLE_DRIVE_PACKAGE)
            ?: error("Google Drive app is not installed on this device")
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        AppLogger.getInstance(context).log(AppLogCategory.DRIVE, "Opened Google Drive app")
        "Opened Google Drive"
    }

    /**
     * Collects all regular files recursively from [targets] and launches the official
     * Google Drive Android app (or system share sheet if Drive app isn't installed).
     */
    fun sendFilesViaDriveApp(
        context: Context,
        targets: List<File>,
        getShareUri: (File) -> Uri,
    ): Result<String> = runCatching {
        val allFiles = mutableListOf<File>()
        fun collect(node: File) {
            if (!node.exists() || node.name == ".folio_trash") return
            if (node.isDirectory) {
                node.listFiles()?.sortedBy { it.name.lowercase(Locale.ROOT) }?.forEach { collect(it) }
            } else if (node.isFile) {
                allFiles.add(node)
            }
        }
        targets.forEach { collect(it) }
        require(allFiles.isNotEmpty()) { "No files found to send to Google Drive" }

        val uris = ArrayList<Uri>(allFiles.size)
        allFiles.forEach { file -> uris.add(getShareUri(file)) }

        launchDriveSendIntent(
            context = context,
            uris = uris,
            singleMime = if (allFiles.size == 1) inferMimeTypeFromName(allFiles.first().name) else "*/*",
            title = if (allFiles.size == 1) "Send ${allFiles.first().name} to Google Drive" else "Send ${allFiles.size} files to Google Drive",
        )
        AppLogger.getInstance(context).log(
            AppLogCategory.DRIVE,
            "Launched Google Drive app upload for ${allFiles.size} file(s)",
        )
        "Opened Google Drive to upload ${allFiles.size} file${if (allFiles.size == 1) "" else "s"}"
    }

    /**
     * Hands already-picked content URIs directly to the official Google Drive Android app.
     */
    fun sendUrisViaDriveApp(
        context: Context,
        uris: List<Uri>,
    ): Result<String> = runCatching {
        require(uris.isNotEmpty()) { "No files selected to send to Google Drive" }
        val mime = if (uris.size == 1) {
            context.contentResolver.getType(uris.first()) ?: "*/*"
        } else {
            "*/*"
        }
        launchDriveSendIntent(
            context = context,
            uris = ArrayList(uris),
            singleMime = mime,
            title = if (uris.size == 1) "Send file to Google Drive" else "Send ${uris.size} files to Google Drive",
        )
        AppLogger.getInstance(context).log(
            AppLogCategory.DRIVE,
            "Launched Google Drive app upload for ${uris.size} picked URI(s)",
        )
        "Opened Google Drive to upload ${uris.size} file${if (uris.size == 1) "" else "s"}"
    }

    /**
     * Packs folders and files into a clean ZIP archive (preserving the exact folder structure)
     * in app cache and hands it directly to the Google Drive Android app.
     * Supports live progress callbacks and cooperative coroutine cancellation.
     */
    suspend fun packAndSendAsZipViaDriveApp(
        context: Context,
        targets: List<File>,
        getShareUri: (File) -> Uri,
        onTotalPlanned: ((totalFiles: Int, totalBytes: Long) -> Unit)? = null,
        onFileStarted: ((fileName: String, processedBytes: Long) -> Unit)? = null,
        onBytesProgress: ((fileName: String, processedBytes: Long) -> Unit)? = null,
        onFileCompleted: ((fileName: String, processedBytes: Long) -> Unit)? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        val valid = targets.filter { it.exists() }
        if (valid.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No local files or folders selected"))
        }

        val cacheDir = File(context.cacheDir, "drive_share").apply { mkdirs() }
        val cutoff = System.currentTimeMillis() - 15 * 60_000L
        cacheDir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { runCatching { it.delete() } }

        val baseName = if (valid.size == 1) {
            valid.first().name.replace(Regex("[^a-zA-Z0-9._ -]"), "_").ifBlank { "Folio_Folder" }
        } else {
            "Folio_Bundle_${valid.size}_items"
        }
        val zipFile = File(cacheDir, "$baseName.zip")

        try {
            var totalFiles = 0
            var totalBytes = 0L
            fun scan(node: File) {
                if (!node.exists() || node.name == ".folio_trash") return
                if (node.isDirectory) {
                    node.listFiles()?.forEach { scan(it) }
                } else if (node.isFile) {
                    totalFiles++
                    totalBytes += node.length().coerceAtLeast(0L)
                }
            }
            valid.forEach { scan(it) }
            onTotalPlanned?.invoke(totalFiles.coerceAtLeast(1), totalBytes)

            var processedBytes = 0L
            val ctx = currentCoroutineContext()

            ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
                val buffer = ByteArray(64 * 1024)
                fun addEntry(file: File, entryPath: String) {
                    ctx.ensureActive()
                    if (!file.exists() || file.name == ".folio_trash") return
                    if (file.isDirectory) {
                        val dirPath = if (entryPath.endsWith("/")) entryPath else "$entryPath/"
                        zos.putNextEntry(ZipEntry(dirPath))
                        zos.closeEntry()
                        file.listFiles()
                            ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
                            ?.forEach { child ->
                                addEntry(child, "$dirPath${child.name}")
                            }
                    } else if (file.isFile) {
                        onFileStarted?.invoke(file.name, processedBytes)
                        zos.putNextEntry(ZipEntry(entryPath))
                        BufferedInputStream(FileInputStream(file), 64 * 1024).use { bis ->
                            while (true) {
                                ctx.ensureActive()
                                val read = bis.read(buffer)
                                if (read <= 0) break
                                zos.write(buffer, 0, read)
                                processedBytes += read
                                onBytesProgress?.invoke(file.name, processedBytes)
                            }
                        }
                        zos.closeEntry()
                        onFileCompleted?.invoke(file.name, processedBytes)
                    }
                }

                valid.forEach { target ->
                    addEntry(target, target.name)
                }
            }

            ctx.ensureActive()
            val zipUri = getShareUri(zipFile)
            withContext(Dispatchers.Main) {
                launchDriveSendIntent(
                    context = context,
                    uris = arrayListOf(zipUri),
                    singleMime = "application/zip",
                    title = "Send ${zipFile.name} to Google Drive",
                )
            }
            AppLogger.getInstance(context).log(
                AppLogCategory.DRIVE,
                "Packed ${valid.size} item(s) into ZIP (${zipFile.length()} bytes) and launched Google Drive app",
            )
            Result.success("Packed \"${zipFile.name}\" and opened Google Drive")
        } catch (ce: CancellationException) {
            runCatching { zipFile.delete() }
            throw ce
        } catch (err: Exception) {
            runCatching { zipFile.delete() }
            Result.failure(err)
        }
    }

    private fun launchDriveSendIntent(
        context: Context,
        uris: ArrayList<Uri>,
        singleMime: String,
        title: String,
    ) {
        val driveInstalled = isGoogleDriveAppInstalled(context)
        val baseIntent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = singleMime
                putExtra(Intent.EXTRA_STREAM, uris.first())
                clipData = ClipData.newRawUri(title, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                val clip = ClipData.newRawUri(title, uris.first())
                for (i in 1 until uris.size) {
                    clip.addItem(ClipData.Item(uris[i]))
                }
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        if (driveInstalled) {
            val direct = Intent(baseIntent).apply {
                setPackage(GOOGLE_DRIVE_PACKAGE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val launched = runCatching { context.startActivity(direct) }.isSuccess
            if (launched) return
        }

        val chooser = Intent.createChooser(baseIntent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
