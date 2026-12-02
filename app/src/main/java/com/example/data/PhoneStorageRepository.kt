package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.model.FileItem
import com.example.model.MountedPhoneFolder
import com.example.model.SortOption
import com.example.model.classifyFromNameAndMime
import com.example.model.inferMimeTypeFromName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Zero-permission Storage Access Framework (SAF) repository for browsing, viewing,
 * editing, and drag-and-drop organizing real folders on the user's Android device.
 */
class PhoneStorageRepository(private val context: Context) {

    private val resolver get() = context.contentResolver

    private val docProjection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
    )

    suspend fun mountTree(treeUri: Uri): Result<MountedPhoneFolder> = withContext(Dispatchers.IO) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { resolver.takePersistableUriPermission(treeUri, flags) }
                .onFailure {
                    // Fallback to read-only persistable grant if provider is read-only
                    runCatching {
                        resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
            resolveSingleFolder(treeUri)
                ?: error("Unable to access the selected phone folder.")
        }
    }

    suspend fun releaseTree(treeUri: Uri) = withContext(Dispatchers.IO) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            resolver.releasePersistableUriPermission(treeUri, flags)
        }
    }

    suspend fun resolveMountedFolders(savedUris: Set<String>): List<MountedPhoneFolder> =
        withContext(Dispatchers.IO) {
            val persistedSet = resolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri.toString() }
                .toSet()

            val allCandidateUris = (savedUris + persistedSet).distinct()
            allCandidateUris.mapNotNull { uriStr ->
                runCatching {
                    val uri = Uri.parse(uriStr)
                    if (uriStr in persistedSet || uriStr in savedUris) {
                        resolveSingleFolder(uri)
                    } else {
                        null
                    }
                }.getOrNull()
            }.sortedBy { it.displayName.lowercase(Locale.ROOT) }
        }

    private fun resolveSingleFolder(treeUri: Uri): MountedPhoneFolder? {
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return null
        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        val displayName = querySingleDisplayName(rootDocUri)
            ?.takeIf { it.isNotBlank() }
            ?: deriveNameFromDocId(rootDocId)
        return MountedPhoneFolder(
            treeUri = treeUri.toString(),
            displayName = displayName,
            rootDocumentId = rootDocId,
        )
    }

    suspend fun listChildren(
        treeUri: Uri,
        parentDocId: String,
        starredKeys: Set<String>,
        sortOption: SortOption,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val items = mutableListOf<FileItem>()

        runCatching {
            resolver.query(childrenUri, docProjection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "Untitled" else "Untitled"
                    if (name.startsWith(".")) continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val modified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()

                    items.add(
                        FileItem(
                            path = docUri,
                            relativePath = docId,
                            name = name,
                            isDirectory = isDir,
                            sizeBytes = size,
                            lastModified = modified,
                            type = classifyFromNameAndMime(name, mime),
                            childCount = 0,
                            isStarred = docUri in starredKeys,
                            contentUri = docUri,
                            treeUri = treeUri.toString(),
                            documentId = docId,
                            parentDocumentId = parentDocId,
                            mimeType = mime,
                        )
                    )
                }
            }
        }
        sortItems(items, sortOption)
    }

    suspend fun listFoldersInTree(
        treeUri: Uri,
        rootDocId: String,
        starredKeys: Set<String>,
        maxDepth: Int = 2,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val result = mutableListOf<FileItem>()
        suspend fun walk(parentId: String, depth: Int) {
            if (depth > maxDepth) return
            val children = listChildren(treeUri, parentId, starredKeys, SortOption.NAME_ASC)
                .filter { it.isDirectory }
            for (folder in children) {
                result.add(folder)
                folder.documentId?.let { walk(it, depth + 1) }
            }
        }
        walk(rootDocId, 1)
        result
    }

    suspend fun searchInTree(
        treeUri: Uri,
        rootDocId: String,
        query: String,
        starredKeys: Set<String>,
        sortOption: SortOption,
        maxDepth: Int = 3,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim().lowercase(Locale.ROOT)
        if (trimmed.isEmpty()) return@withContext emptyList()
        val matches = mutableListOf<FileItem>()

        suspend fun walk(parentId: String, depth: Int) {
            if (depth > maxDepth) return
            val children = listChildren(treeUri, parentId, starredKeys, SortOption.NAME_ASC)
            for (child in children) {
                if (child.name.lowercase(Locale.ROOT).contains(trimmed)) {
                    matches.add(child)
                }
                if (child.isDirectory) {
                    child.documentId?.let { walk(it, depth + 1) }
                }
            }
        }
        walk(rootDocId, 1)
        sortItems(matches, sortOption)
    }

    suspend fun createFolder(treeUri: Uri, parentDocId: String, rawName: String): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanName = rawName.trim().replace("/", "_").replace("\\", "_")
                require(cleanName.isNotBlank()) { "Folder name cannot be empty." }
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                DocumentsContract.createDocument(
                    resolver,
                    parentUri,
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    cleanName,
                ) ?: error("Unable to create folder in phone storage.")
            }
        }

    suspend fun createTextFile(
        treeUri: Uri,
        parentDocId: String,
        rawName: String,
        content: String,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanName = rawName.trim().replace("/", "_").replace("\\", "_")
            require(cleanName.isNotBlank()) { "File name cannot be empty." }
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val mime = inferMimeTypeFromName(cleanName)
            val created = DocumentsContract.createDocument(resolver, parentUri, mime, cleanName)
                ?: error("Unable to create file in phone storage.")
            resolver.openOutputStream(created, "wt")?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            }
            created
        }
    }

    suspend fun renameDocument(item: FileItem, rawNewName: String): Result<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanName = rawNewName.trim().replace("/", "_").replace("\\", "_")
                require(cleanName.isNotBlank()) { "Name cannot be empty." }
                val uri = item.parsedUri ?: error("Invalid phone document URI.")
                val renamedUri = DocumentsContract.renameDocument(resolver, uri, cleanName)
                    ?: error("This storage provider does not allow renaming.")
                item.starKey to renamedUri.toString()
            }
        }

    suspend fun duplicateDocument(item: FileItem): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            require(!item.isDirectory) { "Duplicating folders is only supported in Folio Workspace." }
            val sourceUri = item.parsedUri ?: error("Invalid source URI.")
            val treeUri = item.treeUri?.let { Uri.parse(it) } ?: error("Missing tree URI.")
            val parentDocId = item.parentDocumentId ?: error("Missing parent folder.")
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val dotIdx = item.name.lastIndexOf('.')
            val copyName = if (dotIdx > 0) {
                "${item.name.substring(0, dotIdx)} (Copy)${item.name.substring(dotIdx)}"
            } else {
                "${item.name} (Copy)"
            }
            val mime = item.mimeType ?: inferMimeTypeFromName(item.name)
            val created = DocumentsContract.createDocument(resolver, parentUri, mime, copyName)
                ?: error("Could not create duplicate file.")
            resolver.openInputStream(sourceUri)?.use { input ->
                resolver.openOutputStream(created)?.use { output ->
                    input.copyTo(output)
                }
            }
            created
        }
    }

    suspend fun moveDocuments(
        items: List<FileItem>,
        targetTreeUri: Uri,
        targetParentDocId: String,
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val targetParentUri = DocumentsContract.buildDocumentUriUsingTree(targetTreeUri, targetParentDocId)
            var movedCount = 0

            for (item in items) {
                val sourceUri = item.parsedUri ?: continue
                val sourceTreeStr = item.treeUri ?: continue
                val sourceDocId = item.documentId ?: continue
                val sourceParentDocId = item.parentDocumentId ?: continue

                if (sourceParentDocId == targetParentDocId && sourceTreeStr == targetTreeUri.toString()) {
                    continue
                }
                if (item.isDirectory && (sourceDocId == targetParentDocId || targetParentDocId.startsWith("$sourceDocId/"))) {
                    throw IllegalArgumentException("Cannot move \"${item.name}\" into itself.")
                }

                val sameTree = sourceTreeStr == targetTreeUri.toString()
                var movedNatively = false

                if (sameTree) {
                    val sourceParentUri = DocumentsContract.buildDocumentUriUsingTree(targetTreeUri, sourceParentDocId)
                    movedNatively = runCatching {
                        DocumentsContract.moveDocument(resolver, sourceUri, sourceParentUri, targetParentUri) != null
                    }.getOrDefault(false)
                }

                if (!movedNatively) {
                    if (item.isDirectory) {
                        throw IllegalArgumentException("This phone storage provider does not support moving folders across locations.")
                    }
                    val mime = item.mimeType ?: inferMimeTypeFromName(item.name)
                    val destUri = DocumentsContract.createDocument(resolver, targetParentUri, mime, item.name)
                        ?: error("Could not move \"${item.name}\" to target folder.")
                    resolver.openInputStream(sourceUri)?.use { input ->
                        resolver.openOutputStream(destUri)?.use { output ->
                            input.copyTo(output)
                        }
                    } ?: error("Could not read \"${item.name}\".")
                    DocumentsContract.deleteDocument(resolver, sourceUri)
                }
                movedCount++
            }
            movedCount
        }
    }

    suspend fun deleteDocuments(items: List<FileItem>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var count = 0
            for (item in items) {
                val uri = item.parsedUri ?: continue
                if (DocumentsContract.deleteDocument(resolver, uri)) {
                    count++
                }
            }
            count
        }
    }

    suspend fun importUrisIntoTree(uris: List<Uri>, treeUri: Uri, parentDocId: String): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                var count = 0
                for (uri in uris) {
                    val name = querySingleDisplayName(uri) ?: "Imported_${System.currentTimeMillis()}"
                    val mime = resolver.getType(uri) ?: inferMimeTypeFromName(name)
                    val created = DocumentsContract.createDocument(resolver, parentUri, mime, name)
                        ?: continue
                    resolver.openInputStream(uri)?.use { input ->
                        resolver.openOutputStream(created)?.use { output ->
                            input.copyTo(output)
                        }
                    }
                    count++
                }
                count
            }
        }

    suspend fun readText(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val maxBytes = 2 * 1024 * 1024
            resolver.openInputStream(uri)?.use { input ->
                val bytes = input.readBytes()
                if (bytes.size > maxBytes) {
                    String(bytes, 0, maxBytes, Charsets.UTF_8) + "\n\n[Truncated preview at 2 MB]"
                } else {
                    String(bytes, Charsets.UTF_8)
                }
            } ?: error("Unable to open phone file for reading.")
        }
    }

    suspend fun writeText(uri: Uri, content: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull()
                ?: resolver.openOutputStream(uri)
                ?: error("File is read-only or unavailable.")
            stream.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            }
            Unit
        }
    }

    suspend fun readHexPreview(uri: Uri, maxBytes: Int = 256): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            resolver.openInputStream(uri)?.use { input ->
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
            } ?: error("Unable to read binary preview.")
        }
    }

    suspend fun exportUriToUri(sourceUri: Uri, destinationUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            resolver.openInputStream(sourceUri)?.use { input ->
                resolver.openOutputStream(destinationUri)?.use { output ->
                    input.copyTo(output)
                } ?: error("Unable to open destination.")
            } ?: error("Unable to read source file.")
            Unit
        }
    }

    suspend fun queryItemByUri(uri: Uri, treeUriStr: String? = null, starredKeys: Set<String> = emptySet()): FileItem? =
        withContext(Dispatchers.IO) {
            runCatching {
                resolver.query(uri, docProjection, null, null, null)?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use null
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "Untitled" else "Untitled"
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val modified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                    val uriStr = uri.toString()

                    FileItem(
                        path = uriStr,
                        relativePath = docId ?: name,
                        name = name,
                        isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                        sizeBytes = size,
                        lastModified = modified,
                        type = classifyFromNameAndMime(name, mime),
                        isStarred = uriStr in starredKeys,
                        contentUri = uriStr,
                        treeUri = treeUriStr,
                        documentId = docId,
                        mimeType = mime,
                    )
                }
            }.getOrNull()
        }

    private fun querySingleDisplayName(uri: Uri): String? {
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()
    }

    private fun deriveNameFromDocId(docId: String): String {
        val afterColon = docId.substringAfter(':', docId)
        val leaf = afterColon.trimEnd('/').substringAfterLast('/')
        return leaf.ifBlank { "Phone Storage" }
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
}
