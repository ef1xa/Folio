package com.example.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.model.BreadcrumbSegment
import com.example.model.FileItem
import com.example.model.FileType
import com.example.model.SortOption
import com.example.model.StorageCategoryStats
import com.example.model.StorageDrive
import com.example.model.TrashEntry
import com.example.model.classifyFileType
import kotlinx.coroutines.Dispatchers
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
        starredPaths: Set<String>,
        sortOption: SortOption,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        if (!hasAllFilesAccess()) return@withContext emptyList()
        val safeDir = if (isInsideRoot(directory, rootDir) && directory.exists()) directory else rootDir
        val children = safeDir.listFiles()?.filter { !it.name.startsWith(".") } ?: emptyList()
        val mapped = children.map { file -> file.toFileItem(rootDir, starredPaths) }
        sortItems(mapped, sortOption)
    }

    suspend fun listTopFolders(
        rootDir: File,
        starredPaths: Set<String>,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        if (!hasAllFilesAccess()) return@withContext emptyList()
        rootDir.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") && it.name != "Android" && it.name != "System Volume Information" }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            ?.map { it.toFileItem(rootDir, starredPaths) }
            ?: emptyList()
    }

    suspend fun listRecentFiles(
        starredPaths: Set<String>,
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
                    collected.add(child.toFileItem(rootDir, starredPaths))
                }
            }
        }
        for (root in allowedDriveRoots()) {
            walk(root, root, 1)
        }
        collected.sortedByDescending { it.lastModified }.take(maxFiles)
    }

    suspend fun listStarredItems(starredPaths: Set<String>): List<FileItem> = withContext(Dispatchers.IO) {
        if (!hasAllFilesAccess()) return@withContext emptyList()
        val roots = allowedDriveRoots()
        starredPaths.mapNotNull { path ->
            val file = File(path)
            val matchingRoot = roots.firstOrNull { isInsideRoot(file, it) }
            if (file.exists() && matchingRoot != null) {
                file.toFileItem(matchingRoot, starredPaths)
            } else {
                null
            }
        }.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
    }

    suspend fun searchDirectory(
        rootDir: File,
        query: String,
        starredPaths: Set<String>,
        sortOption: SortOption,
        maxDepth: Int = 4,
        maxResults: Int = 120,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        if (!hasAllFilesAccess()) return@withContext emptyList()
        val trimmed = query.trim().lowercase(Locale.ROOT)
        if (trimmed.isEmpty()) return@withContext emptyList()
        val matches = mutableListOf<FileItem>()

        fun walk(dir: File, depth: Int) {
            if (depth > maxDepth || matches.size >= maxResults) return
            dir.listFiles()?.filter { !it.name.startsWith(".") && it.name != "Android" && it.name != "System Volume Information" }?.forEach { child ->
                if (matches.size >= maxResults) return@forEach
                if (child.name.lowercase(Locale.ROOT).contains(trimmed)) {
                    matches.add(child.toFileItem(rootDir, starredPaths))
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
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasAllFilesAccess()) { "Storage access is required." }
            val cleanName = sanitizeName(rawName)
            require(cleanName.isNotBlank()) { "File name cannot be empty." }
            require(isInsideAllowedStorage(parentDir)) { "Invalid destination." }
            val target = resolveUniqueTarget(parentDir, cleanName)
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

    suspend fun copyFiles(
        files: List<File>,
        targetDir: File,
    ): Result<List<File>> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasAllFilesAccess()) { "Storage access is required." }
            require(isInsideAllowedStorage(targetDir) && targetDir.exists() && targetDir.isDirectory) {
                "Destination folder is unavailable."
            }
            val copied = mutableListOf<File>()
            val targetCanonical = targetDir.canonicalPath

            for (source in files) {
                if (!source.exists() || !isInsideAllowedStorage(source)) continue
                val sourceCanonical = source.canonicalPath
                if (source.isDirectory && (targetCanonical == sourceCanonical || targetCanonical.startsWith("$sourceCanonical/"))) {
                    throw IllegalArgumentException("Cannot copy \"${source.name}\" into itself.")
                }
                val dest = resolveUniqueTarget(targetDir, source.name)
                if (source.isDirectory) {
                    source.copyRecursively(dest, overwrite = false)
                } else {
                    source.copyTo(dest, overwrite = false)
                }
                copied.add(dest)
            }
            copied
        }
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

    suspend fun listTrash(): List<TrashEntry> = withContext(Dispatchers.IO) {
        val loaded = loadTrashIndex().filter { File(it.trashPath).exists() }
        saveTrashIndex(loaded)
        loaded
    }

    suspend fun restoreFromTrash(entry: TrashEntry): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val trashedFile = File(entry.trashPath)
            require(trashedFile.exists()) { "Item no longer exists in Trash." }
            val originalTarget = File(entry.originalPath)
            val parent = originalTarget.parentFile?.takeIf { it.exists() || it.mkdirs() } ?: internalStorageRoot
            val finalTarget = resolveUniqueTarget(parent, originalTarget.name)

            val moved = trashedFile.renameTo(finalTarget)
            if (!moved) {
                if (trashedFile.isDirectory) {
                    trashedFile.copyRecursively(finalTarget, overwrite = false)
                    trashedFile.deleteRecursively()
                } else {
                    trashedFile.copyTo(finalTarget, overwrite = false)
                    trashedFile.delete()
                }
            }
            val remaining = loadTrashIndex().filterNot { it.id == entry.id }
            saveTrashIndex(remaining)
            finalTarget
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

    suspend fun importFromUris(uris: List<Uri>, targetDir: File): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            require(hasAllFilesAccess()) { "Storage access is required." }
            require(isInsideAllowedStorage(targetDir) && targetDir.exists()) { "Invalid target directory." }
            var importedCount = 0
            for (uri in uris) {
                val displayName = queryDisplayName(uri) ?: "Imported_${System.currentTimeMillis()}.bin"
                val dest = resolveUniqueTarget(targetDir, sanitizeName(displayName))
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output)
                    }
                    importedCount++
                }
            }
            importedCount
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
            FileType.PDF to "PDF Documents",
            FileType.WORD to "Word Documents",
            FileType.EXCEL to "Excel Sheets",
            FileType.POWERPOINT to "Presentations",
            FileType.MARKDOWN to "Markdown",
            FileType.CODE to "Code & JSON",
            FileType.CSV to "Spreadsheets",
            FileType.TEXT to "Text Notes",
            FileType.AUDIO to "Audio",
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

    private fun File.toFileItem(rootDir: File, starredPaths: Set<String>): FileItem {
        val canonical = runCatching { canonicalPath }.getOrDefault(absolutePath)
        val isDir = isDirectory
        val children = if (isDir) listFiles()?.count { !it.name.startsWith(".") } ?: 0 else 0
        return FileItem(
            path = canonical,
            relativePath = relativePathOf(this, rootDir),
            name = name,
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else length(),
            lastModified = lastModified(),
            type = classifyFileType(this),
            childCount = children,
            isStarred = canonical in starredPaths,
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

    private fun sanitizeName(raw: String): String {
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
}
