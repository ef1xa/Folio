package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.system.Os
import com.example.model.BreadcrumbSegment
import com.example.model.ConflictResolution
import com.example.model.FileItem
import com.example.model.FileType
import com.example.model.SortOption
import com.example.model.TransferConflict
import com.example.model.TransferProgressState
import com.example.model.TransferResultSummary
import com.example.model.classifyExtension
import com.example.model.inferMimeTypeFromName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

/**
 * High-speed Storage Access Framework (DocumentsContract) backend for removable USB OTG drives
 * whose mount points (e.g. /mnt/media_rw/<UUID> on OPPO/ColorOS, Samsung, Pixel exFAT volumes)
 * are protected from direct POSIX java.io.File access by SELinux.
 */
class SafUsbRepository(private val context: Context) {

    private val resolver = context.contentResolver

    private data class SafChild(
        val docId: String,
        val uri: Uri,
        val name: String,
        val mimeType: String,
        val isDirectory: Boolean,
        val sizeBytes: Long,
        val lastModified: Long,
    )

    fun findPersistedTreeUriForUuid(uuid: String?): Uri? {
        if (uuid.isNullOrBlank()) return null
        val targetPrefix = "$uuid:"
        val persisted = runCatching { resolver.persistedUriPermissions }.getOrDefault(emptyList())
        for (perm in persisted) {
            if (!perm.isReadPermission) continue
            val uri = perm.uri
            val treeId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: continue
            if (treeId.equals(targetPrefix, ignoreCase = true) ||
                treeId.startsWith(targetPrefix, ignoreCase = true) ||
                treeId.equals(uuid, ignoreCase = true)
            ) {
                if (isTreeAccessible(uri)) return uri
            }
        }
        return null
    }

    fun isTreeAccessible(treeUri: Uri): Boolean {
        return runCatching {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            resolver.query(
                rootDocUri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null,
            )?.use { cursor -> cursor.moveToFirst() } ?: false
        }.getOrDefault(false)
    }

    fun rootDocId(treeUri: Uri): String = DocumentsContract.getTreeDocumentId(treeUri)

    fun rootDocUriString(treeUri: Uri): String {
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId(treeUri)).toString()
    }

    fun extractDocId(docUriString: String, treeUri: Uri): String {
        return runCatching { DocumentsContract.getDocumentId(Uri.parse(docUriString)) }
            .getOrElse { rootDocId(treeUri) }
    }

    fun parentDocUriString(treeUri: Uri, currentDocUriString: String): String? {
        val rootId = rootDocId(treeUri)
        val currentId = extractDocId(currentDocUriString, treeUri)
        if (currentId == rootId) return null
        val colonIdx = currentId.indexOf(':')
        if (colonIdx < 0) return null
        val volumePart = currentId.substring(0, colonIdx + 1)
        val relPath = currentId.substring(colonIdx + 1).trimEnd('/')
        if (relPath.isEmpty()) return null
        val lastSlash = relPath.lastIndexOf('/')
        val parentRel = if (lastSlash > 0) relPath.substring(0, lastSlash) else ""
        val parentId = "$volumePart$parentRel"
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId).toString()
    }

    fun queryDriveSpace(treeUri: Uri): Pair<Long, Long> {
        return runCatching {
            val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId(treeUri))
            resolver.openFileDescriptor(rootUri, "r")?.use { pfd ->
                val stat = Os.fstatvfs(pfd.fileDescriptor)
                val total = stat.f_blocks * stat.f_frsize
                val free = stat.f_bavail * stat.f_frsize
                total to free
            } ?: (0L to 0L)
        }.getOrDefault(0L to 0L)
    }

    fun buildBreadcrumbs(
        treeUri: Uri,
        currentDocUriString: String,
        rootLabel: String,
    ): List<BreadcrumbSegment> {
        val rootId = rootDocId(treeUri)
        val rootUriStr = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId).toString()
        val segments = mutableListOf(
            BreadcrumbSegment(name = rootLabel, path = rootUriStr, isRoot = true)
        )
        val currentId = extractDocId(currentDocUriString, treeUri)
        if (currentId == rootId) return segments

        val colonIdx = currentId.indexOf(':')
        if (colonIdx < 0) return segments
        val volumePart = currentId.substring(0, colonIdx + 1)
        val relPath = currentId.substring(colonIdx + 1).trim('/')
        if (relPath.isEmpty()) return segments

        var acc = ""
        relPath.split('/').filter { it.isNotBlank() }.forEach { part ->
            acc = if (acc.isEmpty()) part else "$acc/$part"
            val segId = "$volumePart$acc"
            val segUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, segId).toString()
            segments.add(BreadcrumbSegment(name = part, path = segUri, isRoot = false))
        }
        return segments
    }

    suspend fun listDirectory(
        treeUri: Uri,
        parentDocUriString: String,
        sortOption: SortOption,
        showHiddenFiles: Boolean = false,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val parentDocId = extractDocId(parentDocUriString, treeUri)
        val children = queryChildren(treeUri, parentDocId)
            .filter { showHiddenFiles || !it.name.startsWith(".") }
        val items = children.map { it.toFileItem(treeUri) }
        sortItems(items, sortOption)
    }

    suspend fun listTopFolders(
        treeUri: Uri,
        showHiddenFiles: Boolean = false,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val rootId = rootDocId(treeUri)
        queryChildren(treeUri, rootId)
            .filter {
                it.isDirectory &&
                    (showHiddenFiles || !it.name.startsWith(".")) &&
                    it.name != "Android" &&
                    it.name != "System Volume Information" &&
                    it.name != "LOST.DIR"
            }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
            .map { it.toFileItem(treeUri) }
    }

    suspend fun searchDirectory(
        treeUri: Uri,
        query: String,
        sortOption: SortOption,
        showHiddenFiles: Boolean = false,
        maxDepth: Int = 3,
        maxResults: Int = 100,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim().lowercase(Locale.ROOT)
        if (trimmed.isEmpty()) return@withContext emptyList()
        val matches = mutableListOf<FileItem>()

        fun walk(docId: String, depth: Int) {
            if (depth > maxDepth || matches.size >= maxResults) return
            val children = queryChildren(treeUri, docId)
                .filter { (showHiddenFiles || !it.name.startsWith(".")) && it.name != "Android" && it.name != "System Volume Information" }
            for (child in children) {
                if (matches.size >= maxResults) break
                if (child.name.lowercase(Locale.ROOT).contains(trimmed)) {
                    matches.add(child.toFileItem(treeUri))
                }
                if (child.isDirectory) walk(child.docId, depth + 1)
            }
        }
        walk(rootDocId(treeUri), 1)
        sortItems(matches, sortOption)
    }

    suspend fun createFolder(treeUri: Uri, parentDocUriString: String, rawName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = sanitizeName(rawName)
            require(clean.isNotBlank()) { "Folder name cannot be empty." }
            val parentUri = Uri.parse(parentDocUriString)
            val created = DocumentsContract.createDocument(
                resolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                clean,
            ) ?: error("Could not create folder on USB drive.")
            clean
        }
    }

    suspend fun findExistingChild(
        treeUri: Uri,
        parentDocUriString: String,
        desiredName: String,
    ): FileItem? = withContext(Dispatchers.IO) {
        val clean = sanitizeName(desiredName)
        if (clean.isBlank()) return@withContext null
        val parentDocId = extractDocId(parentDocUriString, treeUri)
        queryChildren(treeUri, parentDocId)
            .firstOrNull { it.name.equals(clean, ignoreCase = true) }
            ?.toFileItem(treeUri)
    }

    suspend fun createTextFile(
        treeUri: Uri,
        parentDocUriString: String,
        rawName: String,
        content: String,
        overwriteExistingUri: String? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = sanitizeName(rawName)
            require(clean.isNotBlank()) { "File name cannot be empty." }
            if (!overwriteExistingUri.isNullOrBlank()) {
                runCatching { DocumentsContract.deleteDocument(resolver, Uri.parse(overwriteExistingUri)) }
            }
            val parentUri = Uri.parse(parentDocUriString)
            val mime = inferMimeTypeFromName(clean)
            val created = DocumentsContract.createDocument(resolver, parentUri, mime, clean)
                ?: error("Could not create file on USB drive.")
            resolver.openOutputStream(created, "w")?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("Could not write file on USB drive.")
            clean
        }
    }

    suspend fun importFromUris(
        treeUri: Uri,
        parentDocUriString: String,
        uris: List<Uri>,
        destinationName: String,
        onProgress: (TransferProgressState) -> Unit,
        onConflict: suspend (TransferConflict) -> ConflictResolution,
    ): Result<TransferResultSummary> = withContext(Dispatchers.IO) {
        try {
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

            data class UriSpec(val uri: Uri, val name: String, val sizeBytes: Long, val lastModified: Long, val mime: String)

            val specs = uris.map { uri ->
                ensureActive()
                var name: String? = null
                var size = 0L
                var lastMod = 0L
                runCatching {
                    resolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                        null,
                        null,
                        null,
                    )?.use { c ->
                        if (c.moveToFirst()) {
                            val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                            if (nameIdx >= 0 && !c.isNull(nameIdx)) name = c.getString(nameIdx)
                            if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx).coerceAtLeast(0L)
                        }
                    }
                }
                runCatching {
                    resolver.query(
                        uri,
                        arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                        null,
                        null,
                        null,
                    )?.use { c ->
                        if (c.moveToFirst() && !c.isNull(0)) lastMod = c.getLong(0).coerceAtLeast(0L)
                    }
                }
                val clean = sanitizeName(name?.takeIf { it.isNotBlank() } ?: "imported_${System.currentTimeMillis()}")
                    .ifBlank { "imported_${System.currentTimeMillis()}" }
                val mime = resolver.getType(uri) ?: inferMimeTypeFromName(clean)
                UriSpec(uri, clean, size, lastMod, mime)
            }

            val totalFiles = specs.size.coerceAtLeast(1)
            val totalBytes = specs.sumOf { it.sizeBytes }
            val parentUri = Uri.parse(parentDocUriString)
            val parentDocId = extractDocId(parentDocUriString, treeUri)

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
                val existing = queryChildren(treeUri, parentDocId)
                    .firstOrNull { it.name.equals(spec.name, ignoreCase = true) }
                if (existing != null) {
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
                                    destPath = existing.uri.toString(),
                                    sourceSizeBytes = spec.sizeBytes,
                                    destSizeBytes = existing.sizeBytes,
                                    sourceLastModified = spec.lastModified,
                                    destLastModified = existing.lastModified,
                                    isDirectory = existing.isDirectory,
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
                    DocumentsContract.deleteDocument(resolver, existing.uri)
                    replacedCount++
                }

                emitProgress(spec.name, force = true)
                val created = DocumentsContract.createDocument(resolver, parentUri, spec.mime, spec.name)
                    ?: error("Could not create \"${spec.name}\" on USB drive.")
                val input = resolver.openInputStream(spec.uri)
                    ?: error("Could not read \"${spec.name}\".")
                val output = resolver.openOutputStream(created, "w")
                    ?: error("Could not write \"${spec.name}\" to USB drive.")
                input.use { ins ->
                    output.use { outs ->
                        while (true) {
                            ensureActive()
                            val read = ins.read(buffer)
                            if (read == -1) break
                            outs.write(buffer, 0, read)
                            bytesTransferred += read
                            windowBytes += read
                            emitProgress(spec.name)
                        }
                        outs.flush()
                    }
                }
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

    suspend fun renameItem(docUriString: String, rawNewName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = sanitizeName(rawNewName)
            require(clean.isNotBlank()) { "Name cannot be empty." }
            val renamed = DocumentsContract.renameDocument(resolver, Uri.parse(docUriString), clean)
                ?: error("Could not rename item on USB drive.")
            renamed.toString()
        }
    }

    suspend fun deleteItems(items: List<FileItem>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var count = 0
            for (item in items) {
                if (item.isSafUri) {
                    val deleted = runCatching {
                        DocumentsContract.deleteDocument(resolver, Uri.parse(item.path))
                    }.getOrDefault(false)
                    if (deleted) count++
                }
            }
            count
        }
    }

    suspend fun quickFormatDrive(treeUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val children = queryChildren(treeUri, rootDocId(treeUri))
            var deletedCount = 0
            for (child in children) {
                if (child.name == "System Volume Information" || child.name == "LOST.DIR") continue
                val ok = runCatching { DocumentsContract.deleteDocument(resolver, child.uri) }.getOrDefault(false)
                if (ok) deletedCount++
            }
            deletedCount
        }
    }

    /**
     * Copies a SAF USB file into a fast local cache file so Folio's built-in viewer,
     * printer, APK installer, and archive inspector can open it natively.
     */
    suspend fun materializeToCache(item: FileItem): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(item.isSafUri && !item.isDirectory) { "Not a readable USB file." }
            val cacheRoot = File(context.cacheDir, "usb_preview").apply { mkdirs() }
            val safeName = item.name.replace('/', '_').replace('\\', '_')
            val hashPrefix = (item.path.hashCode().toUInt().toString(16)).take(8)
            val subDir = File(cacheRoot, hashPrefix).apply { mkdirs() }
            val cachedFile = File(subDir, safeName)

            val uri = Uri.parse(item.path)
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(cachedFile).use { output ->
                    input.copyTo(output, bufferSize = 128 * 1024)
                }
            } ?: error("Could not read \"${item.name}\" from USB drive.")
            cachedFile
        }
    }

    suspend fun writeLocalFileBackToSaf(localFile: File, safDocUriString: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(safDocUriString)
            resolver.openOutputStream(uri, "wt")?.use { output ->
                FileInputStream(localFile).use { input ->
                    input.copyTo(output, bufferSize = 128 * 1024)
                }
                output.flush()
            } ?: error("Could not save changes back to USB drive.")
        }
    }

    /**
     * Unified high-speed Cut / Copy / Paste engine supporting ANY direction:
     *   - Internal Storage (File) -> USB Drive (SAF)
     *   - USB Drive (SAF) -> Internal Storage (File)
     *   - USB Drive (SAF) -> USB Drive (SAF)
     * with live progress bar, transfer speed (MB/s), cancellation, and Skip / Skip All / Replace / Replace All conflicts.
     */
    suspend fun transferCrossStorage(
        sources: List<FileItem>,
        targetDirPath: String,
        targetSafTreeUri: Uri?,
        isMove: Boolean,
        operationLabel: String,
        destinationName: String,
        onProgress: (TransferProgressState) -> Unit,
        onConflict: suspend (TransferConflict) -> ConflictResolution,
    ): Result<TransferResultSummary> = withContext(Dispatchers.IO) {
        try {
            onProgress(
                TransferProgressState(
                    operationLabel = operationLabel,
                    destinationName = destinationName,
                    currentFileName = "Scanning files…",
                    completedFiles = 0,
                    totalFiles = sources.size,
                    bytesTransferred = 0L,
                    totalBytes = 0L,
                    speedBytesPerSec = 0L,
                    isPreparing = true,
                )
            )

            var totalFiles = 0
            var totalBytes = 0L

            fun scanLocal(node: File) {
                ensureActive()
                if (node.isDirectory) {
                    val children = node.listFiles()
                    if (children.isNullOrEmpty()) totalFiles++ else children.forEach { scanLocal(it) }
                } else {
                    totalFiles++
                    totalBytes += node.length().coerceAtLeast(0L)
                }
            }

            fun scanSaf(treeUri: Uri, docId: String, isDir: Boolean, size: Long) {
                ensureActive()
                if (isDir) {
                    val children = queryChildren(treeUri, docId)
                    if (children.isEmpty()) {
                        totalFiles++
                    } else {
                        children.forEach { scanSaf(treeUri, it.docId, it.isDirectory, it.sizeBytes) }
                    }
                } else {
                    totalFiles++
                    totalBytes += size.coerceAtLeast(0L)
                }
            }

            for (src in sources) {
                ensureActive()
                if (src.isSafUri) {
                    val srcTree = Uri.parse(src.safTreeUri ?: continue)
                    val srcDocId = src.safDocumentId ?: extractDocId(src.path, srcTree)
                    scanSaf(srcTree, srcDocId, src.isDirectory, src.sizeBytes)
                } else {
                    val f = src.file
                    if (f.exists()) scanLocal(f)
                }
            }
            if (totalFiles == 0) totalFiles = sources.size.coerceAtLeast(1)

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
                        operationLabel = operationLabel,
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

            suspend fun askConflict(
                name: String,
                srcPath: String,
                dstPath: String,
                srcSize: Long,
                dstSize: Long,
                srcMod: Long,
                dstMod: Long,
                isDir: Boolean,
            ): Boolean {
                when (stickyResolution) {
                    ConflictResolution.SKIP_ALL -> return false
                    ConflictResolution.REPLACE_ALL -> return true
                    else -> Unit
                }
                val pauseAt = System.currentTimeMillis()
                activeElapsedMs += (pauseAt - segmentStartMs).coerceAtLeast(0L)
                val choice = onConflict(
                    TransferConflict(
                        fileName = name,
                        sourcePath = srcPath,
                        destPath = dstPath,
                        sourceSizeBytes = srcSize,
                        destSizeBytes = dstSize,
                        sourceLastModified = srcMod,
                        destLastModified = dstMod,
                        isDirectory = isDir,
                    )
                )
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

            fun streamTransfer(input: java.io.InputStream, output: java.io.OutputStream, displayName: String) {
                input.use { ins ->
                    output.use { outs ->
                        while (true) {
                            ensureActive()
                            val read = ins.read(buffer)
                            if (read == -1) break
                            outs.write(buffer, 0, read)
                            bytesTransferred += read
                            windowBytes += read
                            emitProgress(displayName)
                        }
                        outs.flush()
                    }
                }
            }

            // Copy a local File/Dir into a SAF USB directory
            suspend fun copyLocalToSaf(src: File, destTree: Uri, destParentUri: Uri, destParentDocId: String): Boolean {
                ensureActive()
                val existing = queryChildren(destTree, destParentDocId)
                    .firstOrNull { it.name.equals(src.name, ignoreCase = true) }
                if (src.isDirectory) {
                    val targetDirUri = if (existing != null && existing.isDirectory) {
                        existing.uri
                    } else {
                        if (existing != null) {
                            val replace = askConflict(src.name, src.absolutePath, existing.uri.toString(), 0L, existing.sizeBytes, src.lastModified(), existing.lastModified, true)
                            if (!replace) {
                                skippedCount++
                                completedFiles++
                                emitProgress(src.name, force = true)
                                return false
                            }
                            DocumentsContract.deleteDocument(resolver, existing.uri)
                            replacedCount++
                        }
                        DocumentsContract.createDocument(resolver, destParentUri, DocumentsContract.Document.MIME_TYPE_DIR, src.name)
                            ?: error("Could not create folder \"${src.name}\" on USB drive.")
                    }
                    val targetDocId = DocumentsContract.getDocumentId(targetDirUri)
                    val children = src.listFiles().orEmpty()
                    if (children.isEmpty()) {
                        completedFiles++
                        emitProgress(src.name, force = true)
                        return true
                    }
                    var allCopied = true
                    for (child in children) {
                        if (!copyLocalToSaf(child, destTree, targetDirUri, targetDocId)) allCopied = false
                    }
                    return allCopied
                } else {
                    if (existing != null) {
                        val replace = askConflict(src.name, src.absolutePath, existing.uri.toString(), src.length(), existing.sizeBytes, src.lastModified(), existing.lastModified, false)
                        if (!replace) {
                            skippedCount++
                            bytesTransferred += src.length().coerceAtLeast(0L)
                            completedFiles++
                            emitProgress(src.name, force = true)
                            return false
                        }
                        DocumentsContract.deleteDocument(resolver, existing.uri)
                        replacedCount++
                    }
                    val createdUri = DocumentsContract.createDocument(
                        resolver,
                        destParentUri,
                        inferMimeTypeFromName(src.name),
                        src.name,
                    ) ?: error("Could not create \"${src.name}\" on USB drive.")
                    val out = resolver.openOutputStream(createdUri, "w")
                        ?: error("Could not write \"${src.name}\" to USB drive.")
                    streamTransfer(FileInputStream(src), out, src.name)
                    completedFiles++
                    emitProgress(src.name, force = true)
                    return true
                }
            }

            // Copy a SAF USB file/folder into a local File directory
            suspend fun copySafToLocal(srcTree: Uri, srcDoc: SafChild, destDir: File): Boolean {
                ensureActive()
                val target = File(destDir, srcDoc.name)
                if (srcDoc.isDirectory) {
                    if (target.exists() && !target.isDirectory) {
                        val replace = askConflict(srcDoc.name, srcDoc.uri.toString(), target.absolutePath, 0L, target.length(), srcDoc.lastModified, target.lastModified(), true)
                        if (!replace) {
                            skippedCount++
                            completedFiles++
                            emitProgress(srcDoc.name, force = true)
                            return false
                        }
                        target.delete()
                        replacedCount++
                    }
                    if (!target.exists()) target.mkdirs()
                    val children = queryChildren(srcTree, srcDoc.docId)
                    if (children.isEmpty()) {
                        completedFiles++
                        emitProgress(srcDoc.name, force = true)
                        return true
                    }
                    var allCopied = true
                    for (child in children) {
                        if (!copySafToLocal(srcTree, child, target)) allCopied = false
                    }
                    return allCopied
                } else {
                    if (target.exists()) {
                        val replace = askConflict(srcDoc.name, srcDoc.uri.toString(), target.absolutePath, srcDoc.sizeBytes, target.length(), srcDoc.lastModified, target.lastModified(), false)
                        if (!replace) {
                            skippedCount++
                            bytesTransferred += srcDoc.sizeBytes.coerceAtLeast(0L)
                            completedFiles++
                            emitProgress(srcDoc.name, force = true)
                            return false
                        }
                        if (target.isDirectory) target.deleteRecursively() else target.delete()
                        replacedCount++
                    }
                    val input = resolver.openInputStream(srcDoc.uri)
                        ?: error("Could not read \"${srcDoc.name}\" from USB drive.")
                    streamTransfer(input, FileOutputStream(target), srcDoc.name)
                    if (srcDoc.lastModified > 0L) runCatching { target.setLastModified(srcDoc.lastModified) }
                    completedFiles++
                    emitProgress(srcDoc.name, force = true)
                    return true
                }
            }

            // Copy a SAF USB file/folder into another SAF USB directory
            suspend fun copySafToSaf(
                srcTree: Uri,
                srcDoc: SafChild,
                destTree: Uri,
                destParentUri: Uri,
                destParentDocId: String,
            ): Boolean {
                ensureActive()
                if (srcDoc.docId == destParentDocId || (srcDoc.isDirectory && destParentDocId.startsWith("${srcDoc.docId}/"))) {
                    throw IllegalArgumentException("Cannot transfer \"${srcDoc.name}\" into itself.")
                }
                val existing = queryChildren(destTree, destParentDocId)
                    .firstOrNull { it.name.equals(srcDoc.name, ignoreCase = true) }
                if (srcDoc.isDirectory) {
                    if (existing != null && existing.docId == srcDoc.docId) {
                        val replace = askConflict(srcDoc.name, srcDoc.uri.toString(), existing.uri.toString(), 0L, existing.sizeBytes, srcDoc.lastModified, existing.lastModified, true)
                        if (!replace) skippedCount++ else replacedCount++
                        completedFiles++
                        emitProgress(srcDoc.name, force = true)
                        return false
                    }
                    val targetDirUri = if (existing != null && existing.isDirectory) {
                        existing.uri
                    } else {
                        if (existing != null) {
                            val replace = askConflict(srcDoc.name, srcDoc.uri.toString(), existing.uri.toString(), 0L, existing.sizeBytes, srcDoc.lastModified, existing.lastModified, true)
                            if (!replace) {
                                skippedCount++
                                completedFiles++
                                emitProgress(srcDoc.name, force = true)
                                return false
                            }
                            DocumentsContract.deleteDocument(resolver, existing.uri)
                            replacedCount++
                        }
                        DocumentsContract.createDocument(resolver, destParentUri, DocumentsContract.Document.MIME_TYPE_DIR, srcDoc.name)
                            ?: error("Could not create folder \"${srcDoc.name}\" on USB drive.")
                    }
                    val targetDocId = DocumentsContract.getDocumentId(targetDirUri)
                    val children = queryChildren(srcTree, srcDoc.docId)
                    if (children.isEmpty()) {
                        completedFiles++
                        emitProgress(srcDoc.name, force = true)
                        return true
                    }
                    var allCopied = true
                    for (child in children) {
                        if (!copySafToSaf(srcTree, child, destTree, targetDirUri, targetDocId)) allCopied = false
                    }
                    return allCopied
                } else {
                    if (existing != null) {
                        val replace = askConflict(srcDoc.name, srcDoc.uri.toString(), existing.uri.toString(), srcDoc.sizeBytes, existing.sizeBytes, srcDoc.lastModified, existing.lastModified, false)
                        if (!replace) {
                            skippedCount++
                            bytesTransferred += srcDoc.sizeBytes.coerceAtLeast(0L)
                            completedFiles++
                            emitProgress(srcDoc.name, force = true)
                            return false
                        }
                        // Guard against destroying the source file when pasting onto itself in the same SAF folder
                        if (existing.docId == srcDoc.docId) {
                            replacedCount++
                            bytesTransferred += srcDoc.sizeBytes.coerceAtLeast(0L)
                            completedFiles++
                            emitProgress(srcDoc.name, force = true)
                            return false
                        }
                        DocumentsContract.deleteDocument(resolver, existing.uri)
                        replacedCount++
                    }
                    val createdUri = DocumentsContract.createDocument(
                        resolver,
                        destParentUri,
                        inferMimeTypeFromName(srcDoc.name),
                        srcDoc.name,
                    ) ?: error("Could not create \"${srcDoc.name}\" on USB drive.")
                    val input = resolver.openInputStream(srcDoc.uri)
                        ?: error("Could not read \"${srcDoc.name}\" from USB drive.")
                    val out = resolver.openOutputStream(createdUri, "w")
                        ?: error("Could not write \"${srcDoc.name}\" to USB drive.")
                    streamTransfer(input, out, srcDoc.name)
                    completedFiles++
                    emitProgress(srcDoc.name, force = true)
                    return true
                }
            }

            val destIsSaf = targetSafTreeUri != null && targetDirPath.startsWith("content://")
            val destLocalDir = if (!destIsSaf) File(targetDirPath) else null
            val destSafParentUri = if (destIsSaf) Uri.parse(targetDirPath) else null
            val destSafParentDocId = if (destIsSaf && targetSafTreeUri != null) {
                extractDocId(targetDirPath, targetSafTreeUri)
            } else {
                null
            }

            for (src in sources) {
                ensureActive()
                val fullyTransferred = when {
                    !src.isSafUri && destIsSaf && targetSafTreeUri != null && destSafParentUri != null && destSafParentDocId != null -> {
                        val f = src.file
                        if (!f.exists()) false else copyLocalToSaf(f, targetSafTreeUri, destSafParentUri, destSafParentDocId)
                    }
                    src.isSafUri && !destIsSaf && destLocalDir != null -> {
                        val srcTree = Uri.parse(src.safTreeUri ?: continue)
                        val srcChild = SafChild(
                            docId = src.safDocumentId ?: extractDocId(src.path, srcTree),
                            uri = Uri.parse(src.path),
                            name = src.name,
                            mimeType = if (src.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else inferMimeTypeFromName(src.name),
                            isDirectory = src.isDirectory,
                            sizeBytes = src.sizeBytes,
                            lastModified = src.lastModified,
                        )
                        copySafToLocal(srcTree, srcChild, destLocalDir)
                    }
                    src.isSafUri && destIsSaf && targetSafTreeUri != null && destSafParentUri != null && destSafParentDocId != null -> {
                        val srcTree = Uri.parse(src.safTreeUri ?: continue)
                        val srcChild = SafChild(
                            docId = src.safDocumentId ?: extractDocId(src.path, srcTree),
                            uri = Uri.parse(src.path),
                            name = src.name,
                            mimeType = if (src.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else inferMimeTypeFromName(src.name),
                            isDirectory = src.isDirectory,
                            sizeBytes = src.sizeBytes,
                            lastModified = src.lastModified,
                        )
                        copySafToSaf(srcTree, srcChild, targetSafTreeUri, destSafParentUri, destSafParentDocId)
                    }
                    else -> false
                }

                if (isMove && fullyTransferred) {
                    if (src.isSafUri) {
                        runCatching { DocumentsContract.deleteDocument(resolver, Uri.parse(src.path)) }
                    } else {
                        val f = src.file
                        if (f.isDirectory) f.deleteRecursively() else f.delete()
                    }
                }
            }

            Result.success(
                TransferResultSummary(
                    completedCount = (completedFiles - skippedCount).coerceAtLeast(0),
                    skippedCount = skippedCount,
                    replacedCount = replacedCount,
                    movedAbsolutePairs = emptyList(),
                    totalBytesTransferred = bytesTransferred,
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

    private fun queryChildren(treeUri: Uri, parentDocId: String): List<SafChild> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val results = mutableListOf<SafChild>()
        runCatching {
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else continue
                    if (docId.isNullOrBlank() || name.isNullOrBlank()) continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val mod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    results.add(
                        SafChild(
                            docId = docId,
                            uri = uri,
                            name = name,
                            mimeType = mime,
                            isDirectory = isDir,
                            sizeBytes = if (isDir) 0L else size.coerceAtLeast(0L),
                            lastModified = mod.coerceAtLeast(0L),
                        )
                    )
                }
            }
        }
        return results
    }

    private fun SafChild.toFileItem(treeUri: Uri): FileItem {
        val uriStr = uri.toString()
        val rel = docId.substringAfter(':', name)
        val type = if (isDirectory) FileType.FOLDER else classifyExtension(name.substringAfterLast('.', ""))
        return FileItem(
            path = uriStr,
            relativePath = rel,
            name = name,
            isDirectory = isDirectory,
            sizeBytes = sizeBytes,
            lastModified = lastModified,
            type = type,
            childCount = 0,
            safTreeUri = treeUri.toString(),
            safDocumentId = docId,
        )
    }

    private fun sortItems(items: List<FileItem>, sortOption: SortOption): List<FileItem> {
        return when (sortOption) {
            SortOption.NAME_ASC -> items.sortedWith(
                compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) }
            )
            SortOption.DATE_DESC -> items.sortedWith(
                compareByDescending<FileItem> { it.isDirectory }.thenByDescending { it.lastModified }
            )
            SortOption.SIZE_DESC -> items.sortedWith(
                compareByDescending<FileItem> { it.isDirectory }.thenByDescending { it.sizeBytes }
            )
            SortOption.TYPE -> items.sortedWith(
                compareByDescending<FileItem> { it.isDirectory }.thenBy { it.type.ordinal }.thenBy { it.name.lowercase(Locale.ROOT) }
            )
        }
    }

    fun sanitizeName(raw: String): String {
        return raw.trim()
            .replace("/", "")
            .replace("\\", "")
            .replace("\u0000", "")
            .take(120)
    }
}
