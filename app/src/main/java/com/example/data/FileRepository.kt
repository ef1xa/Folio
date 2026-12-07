package com.example.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.model.BreadcrumbSegment
import com.example.model.ConflictResolution
import com.example.model.FileItem
import com.example.model.FileType
import com.example.model.SortOption
import com.example.model.StorageCategoryStats
import com.example.model.StorageDrive
import com.example.model.TransferConflict
import com.example.model.TransferProgressState
import com.example.model.TransferResultSummary
import com.example.model.TrashEntry
import com.example.model.classifyFileType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

class FileRepository(private val context: Context) {

    val internalStorageRoot: File = Environment.getExternalStorageDirectory()
    val usbStorageManager = UsbStorageManager(context)

    private val trashRoot: File = File(context.filesDir, "FolioTrash").apply { mkdirs() }
    private val trashIndexFile: File = File(context.filesDir, "folio_trash_index.tsv")

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            internalStorageRoot.canRead()
        }
    }

    fun listStorageDrives(): List<StorageDrive> = usbStorageManager.listStorageDrives()

    fun allowedDriveRoots(): List<File> {
        return usbStorageManager.listStorageDrives()
            .filter { it.isMounted && !it.rootPath.isNullOrBlank() }
            .map { File(it.rootPath!!) }
            .ifEmpty { listOf(internalStorageRoot) }
    }

    fun isInsideAllowedStorage(file: File): Boolean {
        val targetCanonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        return allowedDriveRoots().any { root ->
            val rootCanonical = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
            targetCanonical == rootCanonical || targetCanonical.startsWith("$rootCanonical/")
        }
    }

    fun isInsideRoot(file: File, root: File): Boolean {
        val rootCanonical = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
        val targetCanonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        return targetCanonical == rootCanonical || targetCanonical.startsWith("$rootCanonical/")
    }

    fun relativePathOf(file: File, rootDir: File = internalStorageRoot): String {
        val rootPath = runCatching { rootDir.canonicalPath }.getOrDefault(rootDir.absolutePath)
        val filePath = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        return when {
            filePath == rootPath -> ""
            filePath.startsWith("$rootPath/") -> filePath.removePrefix("$rootPath/")
            else -> filePath
        }
    }

    fun buildBreadcrumbs(
        currentDir: File,
        rootDir: File = internalStorageRoot,
        rootLabel: String = "Internal Storage",
    ): List<BreadcrumbSegment> {
        val rootPath = runCatching { rootDir.canonicalPath }.getOrDefault(rootDir.absolutePath)
        val safeDir = if (isInsideRoot(currentDir, rootDir)) {
            runCatching { currentDir.canonicalFile }.getOrDefault(currentDir)
        } else {
            runCatching { rootDir.canonicalFile }.getOrDefault(rootDir)
        }
        val segments = mutableListOf(
            BreadcrumbSegment(name = rootLabel, path = rootPath, isRoot = true)
        )
        val rel = relativePathOf(safeDir, rootDir)
        if (rel.isNotEmpty() && !rel.startsWith("/")) {
            var acc = File(rootPath)
            rel.split("/").filter { it.isNotBlank() }.forEach { part ->
                acc = File(acc, part)
                segments.add(BreadcrumbSegment(name = part, path = acc.absolutePath, isRoot = false))
            }
        }
        return segments
    }

    suspend fun listDirectory(
        directory: File,
        rootDir: File,
        sortOption: SortOption,
        showHiddenFiles: Boolean = false,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        if (!hasAllFilesAccess()) return@withContext emptyList()
        val safeDir = if (isInsideRoot(directory, rootDir) && directory.exists()) directory else rootDir
        val children = safeDir.listFiles()?.filter { child ->
            val name = child.name
            name != ".folio_trash" && (showHiddenFiles || !name.startsWith("."))
        } ?: emptyList()
        val mapped = children.map { file -> file.toFileItem(rootDir, showHiddenFiles) }
        sortItems(mapped, sortOption)
    }

    suspend fun listTopFolders(
        rootDir: File,
        showHiddenFiles: Boolean = false,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        if (!hasAllFilesAccess()) return@withContext emptyList()
        rootDir.listFiles()
            ?.filter {
                it.isDirectory &&
                    it.name != ".folio_trash" &&
                    (showHiddenFiles || !it.name.startsWith(".")) &&
                    it.name != "Android" &&
                    it.name != "System Volume Information"
            }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            ?.map { it.toFileItem(rootDir, showHiddenFiles) }
            ?: emptyList()
    }

    suspend fun resolvePinnedFolders(
        pinnedPaths: List<String>,
        rootDir: File,
        showHiddenFiles: Boolean = false,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        if (!hasAllFilesAccess() || pinnedPaths.isEmpty()) return@withContext emptyList()
        pinnedPaths.mapNotNull { path ->
            if (path.startsWith("content://")) return@mapNotNull null
            val dir = File(path)
            if (dir.exists() && dir.isDirectory && isInsideAllowedStorage(dir)) {
                dir.toFileItem(rootDir, showHiddenFiles)
            } else {
                null
            }
        }
    }

    suspend fun computeFolderSizes(
        folders: List<FileItem>,
        showHiddenFiles: Boolean,
        maxEntriesPerFolder: Int = 5_000,
    ): Map<String, Long> = withContext(Dispatchers.IO) {
        val result = HashMap<String, Long>()
        for (folder in folders) {
            ensureActive()
            if (!folder.isDirectory || folder.isSafUri) continue
            val root = folder.file
            if (!root.exists() || !root.isDirectory) continue
            var total = 0L
            var visited = 0
            fun walk(dir: File) {
                if (visited >= maxEntriesPerFolder) return
                ensureActive()
                val children = dir.listFiles() ?: return
                for (child in children) {
                    if (visited >= maxEntriesPerFolder) break
                    val name = child.name
                    if (name == ".folio_trash") continue
                    if (!showHiddenFiles && name.startsWith(".")) continue
                    visited++
                    if (child.isDirectory) {
                        walk(child)
                    } else {
                        total += child.length().coerceAtLeast(0L)
                    }
                }
            }
            walk(root)
            result[folder.path] = total
        }
        result
    }

    suspend fun listRecentFiles(
        maxFiles: Int = 80,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        if (!hasAllFilesAccess()) return@withContext emptyList()
        val collected = mutableListOf<FileItem>()
        fun walk(dir: File, rootDir: File, depth: Int) {
            if (depth > 3 || collected.size >= 400) return
            dir.listFiles()?.filter { !it.name.startsWith(".") && it.name != "Android" && it.name != "System Volume Information" }?.forEach { child ->
                if (child.isDirectory) {
                    walk(child, rootDir, depth + 1)
                } else {
                    collected.add(child.toFileItem(rootDir, showHiddenFiles = false))
                }
            }
        }
        for (root in allowedDriveRoots()) {
            walk(root, root, 1)
        }
        collected.sortedByDescending { it.lastModified }.take(maxFiles)
    }

    suspend fun searchDirectory(
        rootDir: File,
        query: String,
        sortOption: SortOption,
        showHiddenFiles: Boolean = false,
        maxDepth: Int = 4,
        maxResults: Int = 120,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        if (!hasAllFilesAccess()) return@withContext emptyList()
        val trimmed = query.trim().lowercase(Locale.ROOT)
        if (trimmed.isEmpty()) return@withContext emptyList()
        val matches = mutableListOf<FileItem>()

        fun walk(dir: File, depth: Int) {
            if (depth > maxDepth || matches.size >= maxResults) return
            dir.listFiles()?.filter {
                it.name != ".folio_trash" &&
                    (showHiddenFiles || !it.name.startsWith(".")) &&
                    it.name != "Android" &&
                    it.name != "System Volume Information"
            }?.forEach { child ->
                if (matches.size >= maxResults) return@forEach
                if (child.name.lowercase(Locale.ROOT).contains(trimmed)) {
                    matches.add(child.toFileItem(rootDir, showHiddenFiles))
                }
                if (child.isDirectory) walk(child, depth + 1)
            }
        }
        walk(rootDir, 1)
        sortItems(matches, sortOption)
    }

    suspend fun createFolder(parentDir: File, rawName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasAllFilesAccess()) { "Storage access is required." }
            val cleanName = sanitizeName(rawName)
            require(cleanName.isNotBlank()) { "Folder name cannot be empty." }
            require(isInsideAllowedStorage(parentDir)) { "Invalid destination." }
            val target = resolveUniqueTarget(parentDir, cleanName)
            check(target.mkdirs()) { "Could not create folder." }
            target
        }
    }

    suspend fun createTextFile(
        parentDir: File,
        rawName: String,
        initialContent: String,
        overwrite: Boolean = false,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasAllFilesAccess()) { "Storage access is required." }
            val cleanName = sanitizeName(rawName)
            require(cleanName.isNotBlank()) { "File name cannot be empty." }
            require(isInsideAllowedStorage(parentDir)) { "Invalid destination." }
            val target = if (overwrite) {
                File(parentDir, cleanName).also { existing ->
                    if (existing.exists() && existing.isDirectory) {
                        existing.deleteRecursively()
                    }
                }
            } else {
                resolveUniqueTarget(parentDir, cleanName)
            }
            target.writeText(initialContent)
            target
        }
    }

    suspend fun renameFile(file: File, rawNewName: String): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasAllFilesAccess()) { "Storage access is required." }
            val cleanName = sanitizeName(rawNewName)
            require(cleanName.isNotBlank()) { "Name cannot be empty." }
            require(isInsideAllowedStorage(file) && file.exists()) { "File not found." }
            val parent = file.parentFile ?: internalStorageRoot
            val target = File(parent, cleanName)
            require(!target.exists()) { "An item named \"$cleanName\" already exists." }
            val oldPath = file.canonicalPath
            check(file.renameTo(target)) { "Could not rename item." }
            oldPath to target.canonicalPath
        }
    }

    suspend fun duplicateFile(file: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasAllFilesAccess()) { "Storage access is required." }
            require(isInsideAllowedStorage(file) && file.exists()) { "File not found." }
            val parent = file.parentFile ?: internalStorageRoot
            val target = resolveUniqueTarget(parent, file.name)
            if (file.isDirectory) {
                file.copyRecursively(target, overwrite = false)
            } else {
                file.copyTo(target, overwrite = false)
            }
            target
        }
    }

    suspend fun transferFiles(
        files: List<File>,
        targetDir: File,
        isMove: Boolean,
        operationLabel: String,
        destinationName: String,
        onProgress: (TransferProgressState) -> Unit,
        onConflict: suspend (TransferConflict) -> ConflictResolution,
    ): Result<TransferResultSummary> = withContext(Dispatchers.IO) {
        try {
            require(hasAllFilesAccess()) { "Storage access is required." }
            require(isInsideAllowedStorage(targetDir) && targetDir.exists() && targetDir.isDirectory) {
                "Destination folder is unavailable."
            }

            onProgress(
                TransferProgressState(
                    operationLabel = operationLabel,
                    destinationName = destinationName,
                    currentFileName = "Calculating size…",
                    completedFiles = 0,
                    totalFiles = files.size,
                    bytesTransferred = 0L,
                    totalBytes = 0L,
                    speedBytesPerSec = 0L,
                    isPreparing = true,
                )
            )

            // 1. Pre-scan total file count and byte size for accurate progress bar & speed
            var totalFiles = 0
            var totalBytes = 0L
            val validSources = mutableListOf<File>()
            val targetCanonical = targetDir.canonicalPath

            fun scanNode(node: File) {
                ensureActive()
                if (node.isDirectory) {
                    val children = node.listFiles()
                    if (children.isNullOrEmpty()) {
                        totalFiles++
                    } else {
                        children.forEach { scanNode(it) }
                    }
                } else {
                    totalFiles++
                    totalBytes += node.length().coerceAtLeast(0L)
                }
            }

            for (src in files) {
                ensureActive()
                if (!src.exists() || !isInsideAllowedStorage(src)) continue
                val srcCanonical = src.canonicalPath
                if (src.isDirectory && (targetCanonical == srcCanonical || targetCanonical.startsWith("$srcCanonical/"))) {
                    throw IllegalArgumentException("Cannot transfer \"${src.name}\" into itself.")
                }
                validSources.add(src)
                scanNode(src)
            }
            if (totalFiles == 0) totalFiles = validSources.size.coerceAtLeast(1)

            var completedFiles = 0
            var skippedCount = 0
            var replacedCount = 0
            var bytesTransferred = 0L
            val movedPairs = mutableListOf<Pair<String, String>>()
            var stickyResolution: ConflictResolution? = null

            // Speed tracking excluding time spent paused waiting on conflict dialogs
            var activeElapsedMs = 0L
            var segmentStartMs = System.currentTimeMillis()
            var windowStartMs = segmentStartMs
            var windowBytes = 0L
            var smoothedSpeed = 0L
            var lastEmitMs = 0L
            val buffer = ByteArray(128 * 1024)

            fun currentSpeedBytesPerSec(nowMs: Long): Long {
                val windowElapsed = nowMs - windowStartMs
                if (windowElapsed >= 250L) {
                    val instant = (windowBytes * 1000L) / windowElapsed.coerceAtLeast(1L)
                    smoothedSpeed = if (smoothedSpeed == 0L) instant else ((smoothedSpeed * 6 + instant * 4) / 10)
                    windowStartMs = nowMs
                    windowBytes = 0L
                }
                if (smoothedSpeed > 0L) return smoothedSpeed
                val totalElapsed = activeElapsedMs + (nowMs - segmentStartMs)
                return if (totalElapsed > 0L) (bytesTransferred * 1000L) / totalElapsed else 0L
            }

            fun emitProgress(fileName: String, force: Boolean = false) {
                val now = System.currentTimeMillis()
                if (!force && now - lastEmitMs < 65L) return
                lastEmitMs = now
                onProgress(
                    TransferProgressState(
                        operationLabel = operationLabel,
                        destinationName = destinationName,
                        currentFileName = fileName,
                        completedFiles = completedFiles,
                        totalFiles = totalFiles,
                        bytesTransferred = bytesTransferred,
                        totalBytes = totalBytes,
                        speedBytesPerSec = currentSpeedBytesPerSec(now),
                        isPreparing = false,
                    )
                )
            }

            suspend fun resolveConflict(source: File, dest: File): Boolean {
                // Returns true to REPLACE, false to SKIP
                when (stickyResolution) {
                    ConflictResolution.SKIP_ALL -> return false
                    ConflictResolution.REPLACE_ALL -> return true
                    else -> Unit
                }
                // Pause transfer speed clock while waiting for user's conflict decision
                val pauseAt = System.currentTimeMillis()
                activeElapsedMs += (pauseAt - segmentStartMs).coerceAtLeast(0L)

                val choice = onConflict(
                    TransferConflict(
                        fileName = source.name,
                        sourcePath = source.canonicalPath,
                        destPath = dest.canonicalPath,
                        sourceSizeBytes = if (source.isDirectory) directorySizeBytes(source) else source.length(),
                        destSizeBytes = if (dest.isDirectory) directorySizeBytes(dest) else dest.length(),
                        sourceLastModified = source.lastModified(),
                        destLastModified = dest.lastModified(),
                        isDirectory = source.isDirectory || dest.isDirectory,
                    )
                )

                // Resume speed clock
                segmentStartMs = System.currentTimeMillis()
                windowStartMs = segmentStartMs
                windowBytes = 0L

                return when (choice) {
                    ConflictResolution.SKIP -> false
                    ConflictResolution.SKIP_ALL -> {
                        stickyResolution = ConflictResolution.SKIP_ALL
                        false
                    }
                    ConflictResolution.REPLACE -> true
                    ConflictResolution.REPLACE_ALL -> {
                        stickyResolution = ConflictResolution.REPLACE_ALL
                        true
                    }
                }
            }

            fun streamCopyFile(source: File, dest: File) {
                val tempDest = File(dest.parentFile ?: targetDir, ".folio_tmp_${UUID.randomUUID().toString().take(8)}_${dest.name}")
                try {
                    FileInputStream(source).use { input ->
                        FileOutputStream(tempDest).use { output ->
                            while (true) {
                                ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                bytesTransferred += read
                                windowBytes += read
                                emitProgress(source.name)
                            }
                            output.fd.sync()
                        }
                    }
                    if (dest.exists()) {
                        if (dest.isDirectory) dest.deleteRecursively() else dest.delete()
                    }
                    if (!tempDest.renameTo(dest)) {
                        tempDest.copyTo(dest, overwrite = true)
                        tempDest.delete()
                    }
                    runCatching { dest.setLastModified(source.lastModified()) }
                } catch (t: Throwable) {
                    runCatching { tempDest.delete() }
                    throw t
                }
            }

            suspend fun transferSingleFile(source: File, dest: File) {
                ensureActive()
                val sourceCanonical = source.canonicalPath
                val destCanonical = dest.canonicalPath
                val fileSize = source.length().coerceAtLeast(0L)
                var wasReplaced = false

                if (dest.exists()) {
                    val shouldReplace = resolveConflict(source, dest)
                    if (!shouldReplace) {
                        skippedCount++
                        completedFiles++
                        bytesTransferred += fileSize
                        emitProgress(source.name, force = true)
                        return
                    }
                    wasReplaced = true
                    // Guard against truncating a file if pasting onto itself in the same folder
                    if (sourceCanonical == destCanonical) {
                        replacedCount++
                        completedFiles++
                        bytesTransferred += fileSize
                        emitProgress(source.name, force = true)
                        return
                    }
                }

                emitProgress(source.name, force = true)

                if (isMove) {
                    // Delete existing target before rename if replacing
                    if (dest.exists()) {
                        if (dest.isDirectory) dest.deleteRecursively() else dest.delete()
                    }
                    val renamed = source.renameTo(dest)
                    if (renamed) {
                        bytesTransferred += fileSize
                        windowBytes += fileSize
                    } else {
                        streamCopyFile(source, dest)
                        source.delete()
                    }
                    movedPairs.add(sourceCanonical to dest.canonicalPath)
                } else {
                    streamCopyFile(source, dest)
                }

                if (wasReplaced) replacedCount++
                completedFiles++
                emitProgress(source.name, force = true)
            }

            suspend fun transferDirectory(sourceDir: File, destDir: File) {
                ensureActive()
                val sourceCanonical = sourceDir.canonicalPath
                val destCanonical = destDir.canonicalPath
                if (sourceCanonical == destCanonical) {
                    val shouldReplace = resolveConflict(sourceDir, destDir)
                    val nodeBytes = directorySizeBytes(sourceDir)
                    val nodeFiles = countLeafNodes(sourceDir)
                    if (!shouldReplace) skippedCount += nodeFiles else replacedCount += nodeFiles
                    completedFiles += nodeFiles
                    bytesTransferred += nodeBytes
                    emitProgress(sourceDir.name, force = true)
                    return
                }

                // Fast path: same-volume Move when destination directory does not exist
                if (isMove && !destDir.exists()) {
                    emitProgress(sourceDir.name, force = true)
                    if (sourceDir.renameTo(destDir)) {
                        val nodeBytes = directorySizeBytes(destDir)
                        val nodeFiles = countLeafNodes(destDir)
                        bytesTransferred += nodeBytes
                        windowBytes += nodeBytes
                        completedFiles += nodeFiles
                        movedPairs.add(sourceCanonical to destDir.canonicalPath)
                        emitProgress(sourceDir.name, force = true)
                        return
                    }
                }

                // If a regular file occupies the destination folder name, ask Skip/Replace
                if (destDir.exists() && !destDir.isDirectory) {
                    val shouldReplace = resolveConflict(sourceDir, destDir)
                    if (!shouldReplace) {
                        val nodeFiles = countLeafNodes(sourceDir)
                        skippedCount += nodeFiles
                        completedFiles += nodeFiles
                        bytesTransferred += directorySizeBytes(sourceDir)
                        emitProgress(sourceDir.name, force = true)
                        return
                    }
                    destDir.delete()
                    replacedCount++
                }

                if (!destDir.exists()) {
                    destDir.mkdirs()
                }

                val children = sourceDir.listFiles().orEmpty()
                if (children.isEmpty()) {
                    completedFiles++
                    emitProgress(sourceDir.name, force = true)
                } else {
                    for (child in children) {
                        ensureActive()
                        val childDest = File(destDir, child.name)
                        if (child.isDirectory) {
                            transferDirectory(child, childDest)
                        } else {
                            transferSingleFile(child, childDest)
                        }
                    }
                }

                if (isMove && sourceDir.exists() && sourceDir.listFiles().isNullOrEmpty()) {
                    sourceDir.delete()
                }
            }

            for (source in validSources) {
                ensureActive()
                val dest = File(targetDir, source.name)
                if (source.isDirectory) {
                    transferDirectory(source, dest)
                } else {
                    transferSingleFile(source, dest)
                }
            }

            Result.success(
                TransferResultSummary(
                    completedCount = (completedFiles - skippedCount).coerceAtLeast(0),
                    skippedCount = skippedCount,
                    replacedCount = replacedCount,
                    movedAbsolutePairs = movedPairs,
                    totalBytesTransferred = bytesTransferred,
                    cancelled = false,
                )
            )
        } catch (ce: CancellationException) {
            Result.success(
                TransferResultSummary(
                    completedCount = 0,
                    skippedCount = 0,
                    replacedCount = 0,
                    movedAbsolutePairs = emptyList(),
                    totalBytesTransferred = 0L,
                    cancelled = true,
                )
            )
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        if (!dir.isDirectory) return dir.length().coerceAtLeast(0L)
        var total = 0L
        dir.listFiles()?.forEach { child ->
            total += if (child.isDirectory) directorySizeBytes(child) else child.length().coerceAtLeast(0L)
        }
        return total
    }

    private fun countLeafNodes(dir: File): Int {
        if (!dir.isDirectory) return 1
        val children = dir.listFiles()
        if (children.isNullOrEmpty()) return 1
        return children.sumOf { countLeafNodes(it) }
    }

    suspend fun moveFiles(
        files: List<File>,
        targetDir: File,
    ): Result<List<Pair<String, String>>> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasAllFilesAccess()) { "Storage access is required." }
            require(isInsideAllowedStorage(targetDir) && targetDir.exists() && targetDir.isDirectory) {
                "Destination folder is unavailable."
            }
            val movedPairs = mutableListOf<Pair<String, String>>()
            val targetCanonical = targetDir.canonicalPath

            for (source in files) {
                if (!source.exists() || !isInsideAllowedStorage(source)) continue
                val sourceCanonical = source.canonicalPath
                if (source.parentFile?.canonicalPath == targetCanonical) continue
                if (source.isDirectory && (targetCanonical == sourceCanonical || targetCanonical.startsWith("$sourceCanonical/"))) {
                    throw IllegalArgumentException("Cannot move \"${source.name}\" into itself.")
                }

                val dest = resolveUniqueTarget(targetDir, source.name)
                val moved = source.renameTo(dest)
                if (!moved) {
                    if (source.isDirectory) {
                        source.copyRecursively(dest, overwrite = false)
                        source.deleteRecursively()
                    } else {
                        source.copyTo(dest, overwrite = false)
                        source.delete()
                    }
                }
                movedPairs.add(sourceCanonical to dest.canonicalPath)
            }
            movedPairs
        }
    }

    suspend fun quickFormatUsbDrive(drive: StorageDrive): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasAllFilesAccess()) { "Storage access is required." }
            require(drive.isRemovable && !drive.isInternal) { "Only removable USB drives can be formatted." }
            val path = requireNotNull(drive.rootPath) { "USB drive is not currently mounted." }
            val driveRoot = File(path)
            val internalCanonical = runCatching { internalStorageRoot.canonicalPath }.getOrDefault(internalStorageRoot.absolutePath)
            val driveCanonical = runCatching { driveRoot.canonicalPath }.getOrDefault(driveRoot.absolutePath)
            require(driveCanonical != internalCanonical && !driveCanonical.startsWith("$internalCanonical/")) {
                "Cannot format Internal Storage."
            }
            require(driveRoot.exists() && driveRoot.isDirectory) { "USB drive directory is unavailable." }

            var deletedCount = 0
            driveRoot.listFiles()?.forEach { child ->
                if (child.name == "System Volume Information" || child.name == "LOST.DIR") return@forEach
                val deleted = if (child.isDirectory) child.deleteRecursively() else child.delete()
                if (deleted) deletedCount++
            }
            deletedCount
        }
    }

    suspend fun moveToTrash(files: List<File>): Result<List<TrashEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasAllFilesAccess()) { "Storage access is required." }
            trashRoot.mkdirs()
            val entries = loadTrashIndex().toMutableList()
            val added = mutableListOf<TrashEntry>()
            val now = System.currentTimeMillis()

            for (file in files) {
                if (!file.exists() || !isInsideAllowedStorage(file)) continue
                val id = UUID.randomUUID().toString().take(8)
                val trashTarget = File(trashRoot, "${id}_${file.name}")
                val originalPath = file.canonicalPath
                val size = if (file.isDirectory) 0L else file.length()
                val isDir = file.isDirectory
                val fileType = classifyFileType(file)

                val moved = file.renameTo(trashTarget)
                if (!moved) {
                    if (isDir) {
                        file.copyRecursively(trashTarget, overwrite = true)
                        file.deleteRecursively()
                    } else {
                        file.copyTo(trashTarget, overwrite = true)
                        file.delete()
                    }
                }

                val entry = TrashEntry(
                    id = id,
                    trashPath = trashTarget.absolutePath,
                    originalPath = originalPath,
                    displayName = file.name,
                    isDirectory = isDir,
                    sizeBytes = size,
                    deletedAt = now,
                    type = fileType,
                )
                entries.add(0, entry)
                added.add(entry)
            }
            saveTrashIndex(entries)
            added
        }
    }

    suspend fun deleteFilesPermanently(files: List<File>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasAllFilesAccess()) { "Storage access is required." }
            var deletedCount = 0
            for (file in files) {
                if (!file.exists() || !isInsideAllowedStorage(file)) continue
                val ok = if (file.isDirectory) file.deleteRecursively() else file.delete()
                if (ok) deletedCount++
            }
            deletedCount
        }
    }

    suspend fun purgeExpiredTrash(retentionDays: Int = TRASH_RETENTION_DAYS): Int = withContext(Dispatchers.IO) {
        val loaded = loadTrashIndex()
        if (loaded.isEmpty()) return@withContext 0
        val now = System.currentTimeMillis()
        val maxAgeMs = retentionDays * MILLIS_PER_DAY
        val kept = mutableListOf<TrashEntry>()
        var purgedCount = 0

        for (entry in loaded) {
            val trashedFile = File(entry.trashPath)
            if (!trashedFile.exists()) continue
            val isExpired = entry.deletedAt > 0L && (now - entry.deletedAt) >= maxAgeMs
            if (isExpired) {
                if (trashedFile.isDirectory) trashedFile.deleteRecursively() else trashedFile.delete()
                purgedCount++
            } else {
                kept.add(entry)
            }
        }
        if (kept.size != loaded.size) {
            saveTrashIndex(kept)
        }
        purgedCount
    }

    suspend fun listTrash(): List<TrashEntry> = withContext(Dispatchers.IO) {
        purgeExpiredTrash()
        val loaded = loadTrashIndex().filter { File(it.trashPath).exists() }
        saveTrashIndex(loaded)
        loaded
    }

    suspend fun restoreFromTrashEntries(
        entries: List<TrashEntry>,
        onConflict: suspend (TransferConflict) -> ConflictResolution,
    ): Result<TransferResultSummary> = withContext(Dispatchers.IO) {
        val restoredIds = mutableSetOf<String>()
        var completedCount = 0
        var skippedCount = 0
        var replacedCount = 0
        var bytesTransferred = 0L
        var stickyResolution: ConflictResolution? = null

        suspend fun resolveConflict(source: File, dest: File): Boolean {
            when (stickyResolution) {
                ConflictResolution.SKIP_ALL -> return false
                ConflictResolution.REPLACE_ALL -> return true
                else -> Unit
            }
            val choice = onConflict(
                TransferConflict(
                    fileName = dest.name,
                    sourcePath = source.absolutePath,
                    destPath = dest.absolutePath,
                    sourceSizeBytes = if (source.isDirectory) directorySizeBytes(source) else source.length(),
                    destSizeBytes = if (dest.isDirectory) directorySizeBytes(dest) else dest.length(),
                    sourceLastModified = source.lastModified(),
                    destLastModified = dest.lastModified(),
                    isDirectory = source.isDirectory || dest.isDirectory,
                )
            )
            return when (choice) {
                ConflictResolution.SKIP -> false
                ConflictResolution.SKIP_ALL -> {
                    stickyResolution = ConflictResolution.SKIP_ALL
                    false
                }
                ConflictResolution.REPLACE -> true
                ConflictResolution.REPLACE_ALL -> {
                    stickyResolution = ConflictResolution.REPLACE_ALL
                    true
                }
            }
        }

        suspend fun restoreNode(source: File, dest: File): Boolean {
            ensureActive()
            if (source.isDirectory) {
                if (dest.exists() && !dest.isDirectory) {
                    val shouldReplace = resolveConflict(source, dest)
                    if (!shouldReplace) {
                        skippedCount += countLeafNodes(source)
                        return false
                    }
                    dest.delete()
                    replacedCount++
                }
                if (!dest.exists()) {
                    if (source.renameTo(dest)) {
                        completedCount += countLeafNodes(dest)
                        bytesTransferred += directorySizeBytes(dest)
                        return true
                    }
                    dest.mkdirs()
                }
                val children = source.listFiles().orEmpty()
                if (children.isEmpty()) {
                    source.delete()
                    completedCount++
                    return true
                }
                var allMoved = true
                for (child in children) {
                    if (!restoreNode(child, File(dest, child.name))) {
                        allMoved = false
                    }
                }
                if (allMoved && source.exists() && source.listFiles().isNullOrEmpty()) {
                    source.delete()
                }
                return allMoved
            } else {
                var wasReplaced = false
                if (dest.exists()) {
                    val shouldReplace = resolveConflict(source, dest)
                    if (!shouldReplace) {
                        skippedCount++
                        return false
                    }
                    if (dest.isDirectory) dest.deleteRecursively() else dest.delete()
                    wasReplaced = true
                }
                val size = source.length().coerceAtLeast(0L)
                val moved = source.renameTo(dest)
                if (!moved) {
                    source.copyTo(dest, overwrite = true)
                    source.delete()
                }
                bytesTransferred += size
                completedCount++
                if (wasReplaced) replacedCount++
                return true
            }
        }

        try {
            for (entry in entries) {
                ensureActive()
                val trashedFile = File(entry.trashPath)
                if (!trashedFile.exists()) continue
                val originalTarget = File(entry.originalPath)
                val parent = originalTarget.parentFile?.takeIf { it.exists() || it.mkdirs() } ?: internalStorageRoot
                val exactDest = File(parent, originalTarget.name)
                val fullyRestored = restoreNode(trashedFile, exactDest)
                if (fullyRestored) {
                    restoredIds.add(entry.id)
                }
            }
            if (restoredIds.isNotEmpty()) {
                val remaining = loadTrashIndex().filterNot { it.id in restoredIds }
                saveTrashIndex(remaining)
            }
            Result.success(
                TransferResultSummary(
                    completedCount = completedCount,
                    skippedCount = skippedCount,
                    replacedCount = replacedCount,
                    movedAbsolutePairs = emptyList(),
                    totalBytesTransferred = bytesTransferred,
                    cancelled = false,
                )
            )
        } catch (ce: CancellationException) {
            if (restoredIds.isNotEmpty()) {
                val remaining = loadTrashIndex().filterNot { it.id in restoredIds }
                saveTrashIndex(remaining)
            }
            Result.success(
                TransferResultSummary(
                    completedCount = completedCount,
                    skippedCount = skippedCount,
                    replacedCount = replacedCount,
                    movedAbsolutePairs = emptyList(),
                    totalBytesTransferred = bytesTransferred,
                    cancelled = true,
                )
            )
        } catch (t: Throwable) {
            if (restoredIds.isNotEmpty()) {
                val remaining = loadTrashIndex().filterNot { it.id in restoredIds }
                saveTrashIndex(remaining)
            }
            Result.failure(t)
        }
    }

    suspend fun deletePermanently(entry: TrashEntry): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val trashedFile = File(entry.trashPath)
            if (trashedFile.exists()) {
                if (trashedFile.isDirectory) trashedFile.deleteRecursively() else trashedFile.delete()
            }
            val remaining = loadTrashIndex().filterNot { it.id == entry.id }
            saveTrashIndex(remaining)
        }
    }

    suspend fun emptyTrash(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            trashRoot.listFiles()?.forEach { child ->
                if (child.isDirectory) child.deleteRecursively() else child.delete()
            }
            saveTrashIndex(emptyList())
        }
    }

    suspend fun importFromUris(
        uris: List<Uri>,
        targetDir: File,
        destinationName: String = targetDir.name,
        onProgress: (TransferProgressState) -> Unit = {},
        onConflict: suspend (TransferConflict) -> ConflictResolution = { ConflictResolution.REPLACE },
    ): Result<TransferResultSummary> = withContext(Dispatchers.IO) {
        try {
            require(hasAllFilesAccess()) { "Storage access is required." }
            require(isInsideAllowedStorage(targetDir) && targetDir.exists()) { "Invalid target directory." }

            onProgress(
                TransferProgressState(
                    operationLabel = "Importing",
                    destinationName = destinationName,
                    currentFileName = "Preparing files…",
                    completedFiles = 0,
                    totalFiles = uris.size.coerceAtLeast(1),
                    bytesTransferred = 0L,
                    totalBytes = 0L,
                    speedBytesPerSec = 0L,
                    isPreparing = true,
                )
            )

            data class UriSpec(val uri: Uri, val name: String, val sizeBytes: Long, val lastModified: Long)

            val specs = uris.map { uri ->
                ensureActive()
                val rawName = queryDisplayName(uri) ?: "Imported_${System.currentTimeMillis()}.bin"
                val clean = sanitizeName(rawName).ifBlank { "Imported_${System.currentTimeMillis()}.bin" }
                UriSpec(
                    uri = uri,
                    name = clean,
                    sizeBytes = queryUriSize(uri),
                    lastModified = queryUriLastModified(uri),
                )
            }

            val totalFiles = specs.size.coerceAtLeast(1)
            val totalBytes = specs.sumOf { it.sizeBytes }
            var completedFiles = 0
            var skippedCount = 0
            var replacedCount = 0
            var bytesTransferred = 0L
            var stickyResolution: ConflictResolution? = null
            var activeElapsedMs = 0L
            var segmentStartMs = System.currentTimeMillis()
            var windowStartMs = segmentStartMs
            var windowBytes = 0L
            var smoothedSpeed = 0L
            var lastEmitMs = 0L
            val buffer = ByteArray(128 * 1024)

            fun currentSpeed(nowMs: Long): Long {
                val win = nowMs - windowStartMs
                if (win >= 250L) {
                    val instant = (windowBytes * 1000L) / win.coerceAtLeast(1L)
                    smoothedSpeed = if (smoothedSpeed == 0L) instant else ((smoothedSpeed * 6 + instant * 4) / 10)
                    windowStartMs = nowMs
                    windowBytes = 0L
                }
                if (smoothedSpeed > 0L) return smoothedSpeed
                val elapsed = activeElapsedMs + (nowMs - segmentStartMs)
                return if (elapsed > 0L) (bytesTransferred * 1000L) / elapsed else 0L
            }

            fun emitProgress(fileName: String, force: Boolean = false) {
                val now = System.currentTimeMillis()
                if (!force && now - lastEmitMs < 65L) return
                lastEmitMs = now
                onProgress(
                    TransferProgressState(
                        operationLabel = "Importing",
                        destinationName = destinationName,
                        currentFileName = fileName,
                        completedFiles = completedFiles,
                        totalFiles = totalFiles,
                        bytesTransferred = bytesTransferred,
                        totalBytes = totalBytes,
                        speedBytesPerSec = currentSpeed(now),
                        isPreparing = false,
                    )
                )
            }

            for (spec in specs) {
                ensureActive()
                val dest = File(targetDir, spec.name)
                var wasReplaced = false
                if (dest.exists()) {
                    val shouldReplace = when (stickyResolution) {
                        ConflictResolution.SKIP_ALL -> false
                        ConflictResolution.REPLACE_ALL -> true
                        else -> {
                            val pauseAt = System.currentTimeMillis()
                            activeElapsedMs += (pauseAt - segmentStartMs).coerceAtLeast(0L)
                            val choice = onConflict(
                                TransferConflict(
                                    fileName = spec.name,
                                    sourcePath = spec.uri.toString(),
                                    destPath = dest.canonicalPath,
                                    sourceSizeBytes = spec.sizeBytes,
                                    destSizeBytes = if (dest.isDirectory) directorySizeBytes(dest) else dest.length(),
                                    sourceLastModified = spec.lastModified,
                                    destLastModified = dest.lastModified(),
                                    isDirectory = dest.isDirectory,
                                )
                            )
                            segmentStartMs = System.currentTimeMillis()
                            windowStartMs = segmentStartMs
                            windowBytes = 0L
                            when (choice) {
                                ConflictResolution.SKIP -> false
                                ConflictResolution.SKIP_ALL -> {
                                    stickyResolution = ConflictResolution.SKIP_ALL
                                    false
                                }
                                ConflictResolution.REPLACE -> true
                                ConflictResolution.REPLACE_ALL -> {
                                    stickyResolution = ConflictResolution.REPLACE_ALL
                                    true
                                }
                            }
                        }
                    }
                    if (!shouldReplace) {
                        skippedCount++
                        completedFiles++
                        bytesTransferred += spec.sizeBytes
                        emitProgress(spec.name, force = true)
                        continue
                    }
                    wasReplaced = true
                }

                emitProgress(spec.name, force = true)
                val tempDest = File(targetDir, ".folio_imp_${UUID.randomUUID().toString().take(8)}_${spec.name}")
                try {
                    val input = context.contentResolver.openInputStream(spec.uri)
                        ?: error("Could not read \"${spec.name}\".")
                    input.use { ins ->
                        FileOutputStream(tempDest).use { outs ->
                            while (true) {
                                ensureActive()
                                val read = ins.read(buffer)
                                if (read == -1) break
                                outs.write(buffer, 0, read)
                                bytesTransferred += read
                                windowBytes += read
                                emitProgress(spec.name)
                            }
                            outs.fd.sync()
                        }
                    }
                    if (dest.exists()) {
                        if (dest.isDirectory) dest.deleteRecursively() else dest.delete()
                    }
                    if (!tempDest.renameTo(dest)) {
                        tempDest.copyTo(dest, overwrite = true)
                        tempDest.delete()
                    }
                    if (spec.lastModified > 0L) runCatching { dest.setLastModified(spec.lastModified) }
                } catch (t: Throwable) {
                    runCatching { tempDest.delete() }
                    throw t
                }
                if (wasReplaced) replacedCount++
                completedFiles++
                emitProgress(spec.name, force = true)
            }

            Result.success(
                TransferResultSummary(
                    completedCount = (completedFiles - skippedCount).coerceAtLeast(0),
                    skippedCount = skippedCount,
                    replacedCount = replacedCount,
                    movedAbsolutePairs = emptyList(),
                    totalBytesTransferred = bytesTransferred,
                    cancelled = false,
                )
            )
        } catch (ce: CancellationException) {
            Result.success(
                TransferResultSummary(
                    completedCount = 0,
                    skippedCount = 0,
                    replacedCount = 0,
                    movedAbsolutePairs = emptyList(),
                    totalBytesTransferred = 0L,
                    cancelled = true,
                )
            )
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun exportToUri(sourceFile: File, destinationUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceFile.exists() && sourceFile.isFile) { "Only files can be exported." }
            context.contentResolver.openOutputStream(destinationUri)?.use { output ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(output)
                }
            } ?: error("Unable to open destination file.")
            Unit
        }
    }

    suspend fun readTextFile(file: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(isInsideAllowedStorage(file) && file.exists() && file.isFile) { "File unavailable." }
            val maxBytes = 2 * 1024 * 1024
            if (file.length() > maxBytes) {
                FileInputStream(file).use { input ->
                    val buffer = ByteArray(maxBytes)
                    val read = input.read(buffer)
                    String(buffer, 0, read.coerceAtLeast(0), Charsets.UTF_8) + "\n\n[Truncated preview at 2 MB]"
                }
            } else {
                file.readText(Charsets.UTF_8)
            }
        }
    }

    suspend fun writeTextFile(file: File, content: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(isInsideAllowedStorage(file) && file.exists() && file.isFile) { "File unavailable." }
            file.writeText(content, Charsets.UTF_8)
        }
    }

    suspend fun readHexPreview(file: File, maxBytes: Int = 256): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            FileInputStream(file).use { input ->
                val buf = ByteArray(maxBytes)
                val count = input.read(buf).coerceAtLeast(0)
                buildString {
                    var offset = 0
                    while (offset < count) {
                        append(String.format(Locale.US, "%04X  ", offset))
                        val rowEnd = (offset + 16).coerceAtMost(count)
                        for (i in offset until offset + 16) {
                            if (i < rowEnd) {
                                append(String.format(Locale.US, "%02X ", buf[i]))
                            } else {
                                append("   ")
                            }
                        }
                        append(" ")
                        for (i in offset until rowEnd) {
                            val b = buf[i].toInt() and 0xFF
                            append(if (b in 32..126) b.toChar() else '.')
                        }
                        append('\n')
                        offset += 16
                    }
                }
            }
        }
    }

    suspend fun computeStorageBreakdown(rootDir: File = internalStorageRoot): Pair<Long, List<StorageCategoryStats>> = withContext(Dispatchers.IO) {
        if (!hasAllFilesAccess()) return@withContext 0L to emptyList()
        val bytesByType = mutableMapOf<FileType, Long>()
        val countByType = mutableMapOf<FileType, Int>()
        var totalBytes = 0L

        fun walk(dir: File, depth: Int) {
            if (depth > 5) return
            dir.listFiles()?.filter { !it.name.startsWith(".") && it.name != "Android" && it.name != "System Volume Information" }?.forEach { child ->
                if (child.isDirectory) {
                    walk(child, depth + 1)
                } else {
                    val type = classifyFileType(child)
                    val len = child.length()
                    totalBytes += len
                    bytesByType[type] = (bytesByType[type] ?: 0L) + len
                    countByType[type] = (countByType[type] ?: 0) + 1
                }
            }
        }

        walk(rootDir, 1)

        val stats = listOf(
            FileType.IMAGE to "Images",
            FileType.VIDEO to "Videos",
            FileType.PDF to "PDF Documents",
            FileType.WORD to "Word Documents",
            FileType.EXCEL to "Excel Sheets",
            FileType.POWERPOINT to "Presentations",
            FileType.MARKDOWN to "Markdown",
            FileType.CODE to "Code & JSON",
            FileType.CSV to "Spreadsheets",
            FileType.TEXT to "Text Notes",
            FileType.AUDIO to "Audio",
            FileType.APK to "APK Installers",
            FileType.ARCHIVE to "Archives (ZIP/7z/RAR)",
            FileType.OTHER to "Other Files",
        ).mapNotNull { (type, label) ->
            val count = countByType[type] ?: 0
            if (count > 0) {
                StorageCategoryStats(
                    type = type,
                    label = label,
                    bytes = bytesByType[type] ?: 0L,
                    fileCount = count,
                )
            } else {
                null
            }
        }.sortedByDescending { it.bytes }

        totalBytes to stats
    }

    fun getShareUri(file: File): Uri {
        val authority = "${context.packageName}.fileprovider"
        return runCatching {
            FileProvider.getUriForFile(context, authority, file)
        }.getOrElse {
            val sharedDir = File(context.cacheDir, "shared").apply { mkdirs() }
            val tempCopy = File(sharedDir, file.name)
            file.copyTo(tempCopy, overwrite = true)
            FileProvider.getUriForFile(context, authority, tempCopy)
        }
    }

    private fun File.toFileItem(rootDir: File, showHiddenFiles: Boolean = false): FileItem {
        val canonical = runCatching { canonicalPath }.getOrDefault(absolutePath)
        val isDir = isDirectory
        val children = if (isDir) {
            listFiles()?.count { it.name != ".folio_trash" && (showHiddenFiles || !it.name.startsWith(".")) } ?: 0
        } else {
            0
        }
        return FileItem(
            path = canonical,
            relativePath = relativePathOf(this, rootDir),
            name = name,
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else length(),
            lastModified = lastModified(),
            type = classifyFileType(this),
            childCount = children,
        )
    }

    private fun sortItems(items: List<FileItem>, sortOption: SortOption): List<FileItem> {
        val comparator: Comparator<FileItem> = when (sortOption) {
            SortOption.NAME_ASC -> compareByDescending<FileItem> { it.isDirectory }
                .thenBy { it.name.lowercase(Locale.ROOT) }
            SortOption.DATE_DESC -> compareByDescending<FileItem> { it.isDirectory }
                .thenByDescending { it.lastModified }
            SortOption.SIZE_DESC -> compareByDescending<FileItem> { it.isDirectory }
                .thenByDescending { it.sizeBytes }
            SortOption.TYPE -> compareByDescending<FileItem> { it.isDirectory }
                .thenBy { it.type.label }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        }
        return items.sortedWith(comparator)
    }

    fun sanitizeName(raw: String): String {
        return raw.trim()
            .replace("/", "_")
            .replace("\\", "_")
            .replace("\u0000", "")
            .trimStart('.')
    }

    private fun resolveUniqueTarget(parentDir: File, desiredName: String): File {
        var candidate = File(parentDir, desiredName)
        if (!candidate.exists()) return candidate
        val dotIndex = desiredName.lastIndexOf('.')
        val base = if (dotIndex > 0) desiredName.substring(0, dotIndex) else desiredName
        val ext = if (dotIndex > 0) desiredName.substring(dotIndex) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(parentDir, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()
    }

    private fun queryUriSize(uri: Uri): Long {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && cursor.moveToFirst() && !cursor.isNull(idx)) cursor.getLong(idx).coerceAtLeast(0L) else 0L
            }
        }.getOrNull() ?: 0L
    }

    private fun queryUriLastModified(uri: Uri): Long {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0).coerceAtLeast(0L) else 0L
            }
        }.getOrNull() ?: 0L
    }

    private fun loadTrashIndex(): List<TrashEntry> {
        if (!trashIndexFile.exists()) return emptyList()
        return runCatching {
            trashIndexFile.readLines()
                .filter { it.isNotBlank() }
                .mapNotNull { line ->
                    val cols = line.split("\t")
                    if (cols.size < 8) return@mapNotNull null
                    TrashEntry(
                        id = cols[0],
                        trashPath = cols[1],
                        originalPath = cols[2],
                        displayName = cols[3],
                        isDirectory = cols[4].toBoolean(),
                        sizeBytes = cols[5].toLongOrNull() ?: 0L,
                        deletedAt = cols[6].toLongOrNull() ?: 0L,
                        type = runCatching { FileType.valueOf(cols[7]) }.getOrDefault(FileType.OTHER),
                    )
                }
        }.getOrDefault(emptyList())
    }

    private fun saveTrashIndex(entries: List<TrashEntry>) {
        val text = entries.joinToString("\n") { e ->
            listOf(
                e.id,
                e.trashPath.replace("\t", " "),
                e.originalPath.replace("\t", " "),
                e.displayName.replace("\t", " "),
                e.isDirectory.toString(),
                e.sizeBytes.toString(),
                e.deletedAt.toString(),
                e.type.name,
            ).joinToString("\t")
        }
        trashIndexFile.writeText(text)
    }

    companion object {
        const val TRASH_RETENTION_DAYS = 30
        const val MILLIS_PER_DAY = 86_400_000L
    }
}
