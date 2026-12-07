package com.example.network

import com.example.model.FileType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

enum class DriveSection(val label: String) {
    MY_DRIVE("My Drive"),
    SHARED_WITH_ME("Shared"),
    STARRED("Starred"),
    RECENT("Recent"),
    TRASH("Trash"),
}

enum class DriveSortOption(val label: String, val apiOrderBy: String) {
    NAME_ASC("Name (A–Z)", "folder,name_natural"),
    MODIFIED_DESC("Recently Modified", "folder,modifiedTime desc"),
    SIZE_DESC("Largest First", "folder,quotaBytesUsed desc"),
}

data class DriveAccountInfo(
    val displayName: String = "Google Drive",
    val emailAddress: String = "",
    val photoLink: String? = null,
)

data class DriveStorageQuota(
    val limitBytes: Long = 0L,
    val usageBytes: Long = 0L,
    val usageInDriveBytes: Long = 0L,
    val usageInTrashBytes: Long = 0L,
) {
    val freeBytes: Long
        get() = if (limitBytes > 0L) (limitBytes - usageBytes).coerceAtLeast(0L) else 0L

    val usedFraction: Float
        get() = if (limitBytes > 0L) (usageBytes.toDouble() / limitBytes.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
}

data class DriveBreadcrumb(
    val id: String,
    val name: String,
)

data class DriveDiskEntry(
    val id: String,
    val name: String,
    val mimeType: String,
    val isFolder: Boolean,
    val isGoogleWorkspaceDoc: Boolean,
    val sizeBytes: Long,
    val modifiedTimeMs: Long,
    val starred: Boolean,
    val trashed: Boolean,
    val parentId: String?,
    val webViewLink: String?,
    val fileType: FileType,
)

class DriveUnauthorizedException(message: String = "Google Drive session expired") : Exception(message)

/**
 * Real HTTPS Google Drive REST API v3 client supporting online disk browsing, quota inspection,
 * search, folder creation, resumable streaming uploads, binary & Workspace exports/downloads,
 * rename, star, trash/restore, and permanent deletion.
 */
class GoogleDriveDiskClient {

    suspend fun fetchAccountAndQuota(accessToken: String): Pair<DriveAccountInfo, DriveStorageQuota> =
        withContext(Dispatchers.IO) {
            val fields = encode("user(displayName,emailAddress,photoLink),storageQuota(limit,usage,usageInDrive,usageInDriveTrash)")
            val json = executeJsonRequest(
                url = "$DRIVE_API_BASE/about?fields=$fields",
                method = "GET",
                accessToken = accessToken,
            )
            val userObj = json.optJSONObject("user")
            val account = DriveAccountInfo(
                displayName = userObj?.optString("displayName").orEmpty().ifBlank { "Google Drive" },
                emailAddress = userObj?.optString("emailAddress").orEmpty(),
                photoLink = userObj?.optString("photoLink")?.takeIf { it.isNotBlank() },
            )
            val quotaObj = json.optJSONObject("storageQuota")
            val quota = DriveStorageQuota(
                limitBytes = quotaObj?.optString("limit")?.toLongOrNull() ?: 0L,
                usageBytes = quotaObj?.optString("usage")?.toLongOrNull() ?: 0L,
                usageInDriveBytes = quotaObj?.optString("usageInDrive")?.toLongOrNull() ?: 0L,
                usageInTrashBytes = quotaObj?.optString("usageInDriveTrash")?.toLongOrNull() ?: 0L,
            )
            account to quota
        }

    suspend fun listFiles(
        accessToken: String,
        folderId: String,
        section: DriveSection,
        searchQuery: String,
        sortOption: DriveSortOption,
    ): List<DriveDiskEntry> = withContext(Dispatchers.IO) {
        val cleanedQuery = searchQuery.trim()
        val queryParts = mutableListOf<String>()

        if (cleanedQuery.isNotEmpty()) {
            val escaped = escapeDriveQuery(cleanedQuery)
            queryParts.add("name contains '$escaped'")
            if (section == DriveSection.TRASH) {
                queryParts.add("trashed = true")
            } else {
                queryParts.add("trashed = false")
            }
        } else {
            when (section) {
                DriveSection.MY_DRIVE -> {
                    val safeFolderId = if (folderId == "root") "root" else requireValidDriveId(folderId)
                    queryParts.add("'$safeFolderId' in parents")
                    queryParts.add("trashed = false")
                }
                DriveSection.SHARED_WITH_ME -> {
                    if (folderId != "root") {
                        queryParts.add("'${requireValidDriveId(folderId)}' in parents")
                    } else {
                        queryParts.add("sharedWithMe = true")
                    }
                    queryParts.add("trashed = false")
                }
                DriveSection.STARRED -> {
                    if (folderId != "root") {
                        queryParts.add("'${requireValidDriveId(folderId)}' in parents")
                    } else {
                        queryParts.add("starred = true")
                    }
                    queryParts.add("trashed = false")
                }
                DriveSection.RECENT -> {
                    queryParts.add("mimeType != '$FOLDER_MIME'")
                    queryParts.add("trashed = false")
                }
                DriveSection.TRASH -> {
                    queryParts.add("trashed = true")
                }
            }
        }

        val orderBy = when {
            section == DriveSection.RECENT && cleanedQuery.isEmpty() -> "viewedByMeTime desc,modifiedTime desc"
            else -> sortOption.apiOrderBy
        }

        val fields = encode(
            "files(id,name,mimeType,size,modifiedTime,starred,trashed,parents,webViewLink)",
        )
        val qParam = encode(queryParts.joinToString(" and "))
        val orderParam = encode(orderBy)

        val url = "$DRIVE_API_BASE/files?q=$qParam&orderBy=$orderParam&pageSize=200&fields=$fields&spaces=drive"
        val json = executeJsonRequest(url = url, method = "GET", accessToken = accessToken)
        val filesArr = json.optJSONArray("files") ?: JSONArray()
        buildList(filesArr.length()) {
            for (i in 0 until filesArr.length()) {
                val obj = filesArr.optJSONObject(i) ?: continue
                parseEntry(obj)?.let { add(it) }
            }
        }
    }

    suspend fun createFolder(
        accessToken: String,
        parentId: String,
        folderName: String,
    ): DriveDiskEntry = withContext(Dispatchers.IO) {
        val cleanName = folderName.trim().ifBlank { error("Folder name cannot be empty.") }
        val safeParent = if (parentId == "root") "root" else requireValidDriveId(parentId)
        val body = JSONObject().apply {
            put("name", cleanName)
            put("mimeType", FOLDER_MIME)
            put("parents", JSONArray().put(safeParent))
        }
        val fields = encode("id,name,mimeType,size,modifiedTime,starred,trashed,parents,webViewLink")
        val json = executeJsonRequest(
            url = "$DRIVE_API_BASE/files?fields=$fields",
            method = "POST",
            accessToken = accessToken,
            jsonBody = body,
        )
        parseEntry(json) ?: error("Google Drive did not return created folder metadata.")
    }

    /**
     * Uploads a local [File] to Google Drive using 8 MB chunked resumable uploads with automatic
     * session-status recovery (`Content-Range: bytes * /total`) and retry backoff so multi-GB files
     * survive Wi-Fi/socket resets ("Software caused connection abort") without restarting from zero.
     */
    suspend fun uploadLocalFile(
        accessToken: String,
        parentId: String,
        file: File,
        mimeType: String,
        existingFileId: String? = null,
        onBytesProgress: (Long) -> Unit = {},
    ): DriveDiskEntry = withContext(Dispatchers.IO) {
        val totalBytes = file.length().coerceAtLeast(0L)
        if (totalBytes == 0L) {
            return@withContext if (!existingFileId.isNullOrBlank()) {
                replaceWithEmptyFile(
                    accessToken = accessToken,
                    existingFileId = existingFileId,
                    fileName = file.name,
                    mimeType = mimeType,
                )
            } else {
                createEmptyFile(
                    accessToken = accessToken,
                    parentId = parentId,
                    fileName = file.name,
                    mimeType = mimeType,
                )
            }
        }

        val resolvedMime = mimeType.ifBlank { "application/octet-stream" }
        var sessionRestartCount = 0

        while (true) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val uploadSessionUrl = initiateResumableUploadSession(
                accessToken = accessToken,
                parentId = parentId,
                fileName = file.name,
                mimeType = resolvedMime,
                sizeBytes = totalBytes,
                existingFileId = existingFileId,
            )

            var offset = 0L
            val ioBuf = ByteArray(IO_BUFFER_SIZE)
            var sessionExpired = false

            java.io.RandomAccessFile(file, "r").use { raf ->
                var retriesWithoutProgress = 0
                while (offset < totalBytes) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val chunkSize = minOf(UPLOAD_CHUNK_BYTES.toLong(), totalBytes - offset)
                    val endInclusive = offset + chunkSize - 1L
                    var attempt = 0

                    while (true) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        try {
                            raf.seek(offset)
                            val conn = openConnection(
                                url = uploadSessionUrl,
                                method = "PUT",
                                accessToken = accessToken,
                                readTimeoutMs = 90_000,
                            )
                            val result = try {
                                conn.doOutput = true
                                conn.setRequestProperty("Content-Type", resolvedMime)
                                conn.setRequestProperty("Content-Range", "bytes $offset-$endInclusive/$totalBytes")
                                conn.setFixedLengthStreamingMode(chunkSize)

                                var sentInChunk = 0L
                                var lastReportedAt = 0L
                                BufferedOutputStream(conn.outputStream, IO_BUFFER_SIZE).use { out ->
                                    while (sentInChunk < chunkSize) {
                                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                                        val toRead = minOf(ioBuf.size.toLong(), chunkSize - sentInChunk).toInt()
                                        val read = raf.read(ioBuf, 0, toRead)
                                        if (read <= 0) break
                                        out.write(ioBuf, 0, read)
                                        sentInChunk += read
                                        val now = android.os.SystemClock.elapsedRealtime()
                                        if (now - lastReportedAt >= 80L || sentInChunk >= chunkSize) {
                                            lastReportedAt = now
                                            onBytesProgress(offset + sentInChunk)
                                        }
                                    }
                                    out.flush()
                                }

                                val code = conn.responseCode
                                handleChunkResponse(conn, code, offset + sentInChunk)
                            } finally {
                                conn.disconnect()
                            }

                            when (result) {
                                is ChunkUploadResult.Completed -> {
                                    onBytesProgress(totalBytes)
                                    return@withContext result.entry
                                }
                                is ChunkUploadResult.ContinueAt -> {
                                    if (result.nextOffset > offset) {
                                        retriesWithoutProgress = 0
                                    }
                                    offset = result.nextOffset
                                    onBytesProgress(offset)
                                    break
                                }
                                ChunkUploadResult.SessionExpired -> {
                                    sessionExpired = true
                                    break
                                }
                            }
                        } catch (ce: kotlinx.coroutines.CancellationException) {
                            throw ce
                        } catch (authErr: DriveUnauthorizedException) {
                            throw authErr
                        } catch (err: Exception) {
                            if (!isRetryableNetworkError(err) || attempt >= MAX_CHUNK_RETRIES || retriesWithoutProgress >= MAX_CHUNK_RETRIES) {
                                throw err
                            }
                            attempt++
                            retriesWithoutProgress++
                            kotlinx.coroutines.delay(retryDelayMs(attempt))
                            // Query Google Drive for exact committed byte offset before resuming
                            when (val probe = queryResumableUploadStatus(accessToken, uploadSessionUrl, totalBytes)) {
                                is ChunkUploadResult.Completed -> {
                                    onBytesProgress(totalBytes)
                                    return@withContext probe.entry
                                }
                                is ChunkUploadResult.ContinueAt -> {
                                    val nextOffset = probe.nextOffset.coerceIn(0L, totalBytes)
                                    if (nextOffset > offset) {
                                        retriesWithoutProgress = 0
                                    }
                                    offset = nextOffset
                                    onBytesProgress(offset)
                                    // Break inner attempt loop so outer loop recalculates chunkSize from updated offset
                                    break
                                }
                                ChunkUploadResult.SessionExpired -> {
                                    sessionExpired = true
                                    break
                                }
                                null -> {
                                    // Probe itself failed transiently; retry same chunk on next iteration
                                }
                            }
                        }
                    }

                    if (sessionExpired) break
                }
            }

            if (sessionExpired && sessionRestartCount < 1) {
                sessionRestartCount++
                continue
            }
            break
        }
        error("Google Drive upload ended unexpectedly before completion.")
    }

    /**
     * Streams a document URI or in-memory stream to Google Drive using 8 MB buffered resumable
     * chunks with automatic per-chunk retry on transient network resets.
     */
    suspend fun uploadFile(
        accessToken: String,
        parentId: String,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        inputStream: InputStream,
        existingFileId: String? = null,
        onBytesProgress: (Long) -> Unit = {},
    ): DriveDiskEntry = withContext(Dispatchers.IO) {
        if (sizeBytes == 0L) {
            return@withContext if (!existingFileId.isNullOrBlank()) {
                replaceWithEmptyFile(
                    accessToken = accessToken,
                    existingFileId = existingFileId,
                    fileName = fileName,
                    mimeType = mimeType,
                )
            } else {
                createEmptyFile(
                    accessToken = accessToken,
                    parentId = parentId,
                    fileName = fileName,
                    mimeType = mimeType,
                )
            }
        }

        val resolvedMime = mimeType.ifBlank { "application/octet-stream" }
        val uploadSessionUrl = initiateResumableUploadSession(
            accessToken = accessToken,
            parentId = parentId,
            fileName = fileName,
            mimeType = resolvedMime,
            sizeBytes = sizeBytes,
            existingFileId = existingFileId,
        )

        val chunkBuffer = ByteArray(UPLOAD_CHUNK_BYTES)
        var offset = 0L
        val bufferedInput = BufferedInputStream(inputStream, IO_BUFFER_SIZE)

        while (true) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            var filled = 0
            while (filled < chunkBuffer.size) {
                val read = bufferedInput.read(chunkBuffer, filled, chunkBuffer.size - filled)
                if (read <= 0) break
                filled += read
            }

            if (filled == 0) {
                if (offset == 0L) {
                    return@withContext if (!existingFileId.isNullOrBlank()) {
                        replaceWithEmptyFile(accessToken, existingFileId, fileName, resolvedMime)
                    } else {
                        createEmptyFile(accessToken, parentId, fileName, resolvedMime)
                    }
                }
                error("Google Drive upload stream ended before final server acknowledgment.")
            }

            // Peek 1 byte when size is unknown so we know if this is the final chunk
            val isFinalChunk = if (sizeBytes > 0L) {
                offset + filled >= sizeBytes
            } else {
                bufferedInput.mark(1)
                val nextByte = bufferedInput.read()
                if (nextByte == -1) {
                    true
                } else {
                    bufferedInput.reset()
                    false
                }
            }

            val totalForHeader = when {
                sizeBytes > 0L -> sizeBytes.toString()
                isFinalChunk -> (offset + filled).toString()
                else -> "*"
            }

            var chunkStartInBuffer = 0
            var attempt = 0
            while (true) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val sendOffset = offset + chunkStartInBuffer
                val sendLen = filled - chunkStartInBuffer
                val endInclusive = sendOffset + sendLen - 1L
                try {
                    val conn = openConnection(
                        url = uploadSessionUrl,
                        method = "PUT",
                        accessToken = accessToken,
                        readTimeoutMs = 90_000,
                    )
                    val result = try {
                        conn.doOutput = true
                        conn.setRequestProperty("Content-Type", resolvedMime)
                        conn.setRequestProperty("Content-Range", "bytes $sendOffset-$endInclusive/$totalForHeader")
                        conn.setFixedLengthStreamingMode(sendLen)

                        var sent = 0
                        var lastReportedAt = 0L
                        BufferedOutputStream(conn.outputStream, IO_BUFFER_SIZE).use { out ->
                            while (sent < sendLen) {
                                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                                val step = minOf(IO_BUFFER_SIZE, sendLen - sent)
                                out.write(chunkBuffer, chunkStartInBuffer + sent, step)
                                sent += step
                                val now = android.os.SystemClock.elapsedRealtime()
                                if (now - lastReportedAt >= 80L || sent >= sendLen) {
                                    lastReportedAt = now
                                    onBytesProgress(sendOffset + sent)
                                }
                            }
                            out.flush()
                        }

                        val code = conn.responseCode
                        handleChunkResponse(conn, code, sendOffset + sent)
                    } finally {
                        conn.disconnect()
                    }

                    when (result) {
                        is ChunkUploadResult.Completed -> {
                            onBytesProgress(offset + filled)
                            return@withContext result.entry
                        }
                        is ChunkUploadResult.ContinueAt -> {
                            val next = result.nextOffset
                            if (next >= offset + filled) {
                                offset = next
                                onBytesProgress(offset)
                                break
                            } else if (next >= offset) {
                                chunkStartInBuffer = (next - offset).toInt()
                                onBytesProgress(next)
                            } else {
                                error("Google Drive requested re-send before buffered range.")
                            }
                        }
                        ChunkUploadResult.SessionExpired -> {
                            error("Google Drive upload session expired. Please retry.")
                        }
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (authErr: DriveUnauthorizedException) {
                    throw authErr
                } catch (err: Exception) {
                    if (!isRetryableNetworkError(err) || attempt >= MAX_CHUNK_RETRIES) {
                        throw err
                    }
                    attempt++
                    kotlinx.coroutines.delay(retryDelayMs(attempt))
                    val probeTotal = if (sizeBytes > 0L) sizeBytes else -1L
                    when (val probe = queryResumableUploadStatus(accessToken, uploadSessionUrl, probeTotal)) {
                        is ChunkUploadResult.Completed -> {
                            onBytesProgress(offset + filled)
                            return@withContext probe.entry
                        }
                        is ChunkUploadResult.ContinueAt -> {
                            val next = probe.nextOffset
                            if (next >= offset + filled) {
                                offset = next
                                onBytesProgress(offset)
                                break
                            } else if (next >= offset) {
                                chunkStartInBuffer = (next - offset).toInt()
                                onBytesProgress(next)
                            }
                        }
                        ChunkUploadResult.SessionExpired -> {
                            error("Google Drive upload session expired. Please retry.")
                        }
                        null -> Unit
                    }
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("Google Drive upload ended unexpectedly before completion.")
    }

    private sealed interface ChunkUploadResult {
        data class Completed(val entry: DriveDiskEntry) : ChunkUploadResult
        data class ContinueAt(val nextOffset: Long) : ChunkUploadResult
        data object SessionExpired : ChunkUploadResult
    }

    private fun createEmptyFile(
        accessToken: String,
        parentId: String,
        fileName: String,
        mimeType: String,
    ): DriveDiskEntry {
        val safeParent = if (parentId == "root") "root" else requireValidDriveId(parentId)
        val body = JSONObject().apply {
            put("name", fileName.trim().ifBlank { "untitled" })
            put("mimeType", mimeType.ifBlank { "application/octet-stream" })
            put("parents", JSONArray().put(safeParent))
        }
        val fields = encode("id,name,mimeType,size,modifiedTime,starred,trashed,parents,webViewLink")
        val json = executeJsonRequest(
            url = "$DRIVE_API_BASE/files?fields=$fields",
            method = "POST",
            accessToken = accessToken,
            jsonBody = body,
        )
        return parseEntry(json) ?: error("Google Drive did not return created file metadata.")
    }

    private fun replaceWithEmptyFile(
        accessToken: String,
        existingFileId: String,
        fileName: String,
        mimeType: String,
    ): DriveDiskEntry {
        val safeId = requireValidDriveId(existingFileId)
        val fields = encode("id,name,mimeType,size,modifiedTime,starred,trashed,parents,webViewLink")
        val conn = openConnection(
            url = "$DRIVE_UPLOAD_BASE/files/$safeId?uploadType=media&fields=$fields",
            method = "POST",
            accessToken = accessToken,
        )
        return try {
            conn.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", mimeType.ifBlank { "application/octet-stream" })
            conn.setFixedLengthStreamingMode(0)
            conn.outputStream.use { }
            val code = conn.responseCode
            checkResponseCode(conn, code)
            val text = conn.inputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            parseEntry(JSONObject(text)) ?: error("Google Drive did not return updated file metadata for \"$fileName\".")
        } finally {
            conn.disconnect()
        }
    }

    private fun initiateResumableUploadSession(
        accessToken: String,
        parentId: String,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        existingFileId: String? = null,
    ): String {
        val isUpdate = !existingFileId.isNullOrBlank()
        val metadata = JSONObject().apply {
            put("name", fileName.trim().ifBlank { "upload_${System.currentTimeMillis()}" })
            if (!isUpdate) {
                val safeParent = if (parentId == "root") "root" else requireValidDriveId(parentId)
                put("parents", JSONArray().put(safeParent))
            }
        }.toString().toByteArray(Charsets.UTF_8)

        val fieldsParam = encode("id,name,mimeType,size,modifiedTime,starred,trashed,parents,webViewLink")
        val targetUrl = if (isUpdate) {
            val safeId = requireValidDriveId(existingFileId!!)
            "$DRIVE_UPLOAD_BASE/files/$safeId?uploadType=resumable&fields=$fieldsParam"
        } else {
            "$DRIVE_UPLOAD_BASE/files?uploadType=resumable&fields=$fieldsParam"
        }

        val initConn = openConnection(
            url = targetUrl,
            method = "POST",
            accessToken = accessToken,
        )
        return try {
            if (isUpdate) {
                initConn.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            }
            initConn.doOutput = true
            initConn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            initConn.setRequestProperty("X-Upload-Content-Type", mimeType)
            if (sizeBytes >= 0L) {
                initConn.setRequestProperty("X-Upload-Content-Length", sizeBytes.toString())
            }
            initConn.setFixedLengthStreamingMode(metadata.size)
            initConn.outputStream.use { it.write(metadata) }

            val code = initConn.responseCode
            checkResponseCode(initConn, code)
            initConn.getHeaderField("Location")
                ?.takeIf { isAllowedGoogleApiUrl(it) }
                ?: error("Google Drive did not return a valid resumable upload URL.")
        } finally {
            initConn.disconnect()
        }
    }

    private fun handleChunkResponse(
        conn: HttpURLConnection,
        code: Int,
        fallbackNextOffset: Long,
    ): ChunkUploadResult {
        return when (code) {
            in 200..299 -> {
                val responseText = conn.inputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val entry = parseEntry(JSONObject(responseText))
                    ?: error("Upload completed, but response metadata was empty.")
                ChunkUploadResult.Completed(entry)
            }
            308 -> {
                val rangeHeader = conn.getHeaderField("Range")
                val parsedNext = parseCommittedEndOffset(rangeHeader)?.plus(1L) ?: fallbackNextOffset
                ChunkUploadResult.ContinueAt(parsedNext)
            }
            404, 410 -> ChunkUploadResult.SessionExpired
            429, 500, 502, 503, 504 -> throw java.io.IOException("Transient Google Drive HTTP $code")
            else -> {
                checkResponseCode(conn, code)
                error("Unexpected Google Drive upload response (HTTP $code)")
            }
        }
    }

    private fun queryResumableUploadStatus(
        accessToken: String,
        uploadSessionUrl: String,
        totalBytes: Long,
    ): ChunkUploadResult? {
        return runCatching {
            val conn = openConnection(
                url = uploadSessionUrl,
                method = "PUT",
                accessToken = accessToken,
                readTimeoutMs = 20_000,
            )
            try {
                conn.doOutput = true
                val totalToken = if (totalBytes > 0L) totalBytes.toString() else "*"
                conn.setRequestProperty("Content-Range", "bytes */$totalToken")
                conn.setFixedLengthStreamingMode(0)
                conn.outputStream.use { }

                val code = conn.responseCode
                when (code) {
                    in 200..299 -> {
                        val responseText = conn.inputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        val entry = parseEntry(JSONObject(responseText)) ?: return@runCatching null
                        ChunkUploadResult.Completed(entry)
                    }
                    308 -> {
                        val rangeHeader = conn.getHeaderField("Range")
                        val nextOffset = parseCommittedEndOffset(rangeHeader)?.plus(1L) ?: 0L
                        ChunkUploadResult.ContinueAt(nextOffset)
                    }
                    404, 410 -> ChunkUploadResult.SessionExpired
                    401 -> throw DriveUnauthorizedException()
                    else -> null
                }
            } finally {
                conn.disconnect()
            }
        }.getOrElse { err ->
            if (err is DriveUnauthorizedException) throw err
            null
        }
    }

    private fun parseCommittedEndOffset(rangeHeader: String?): Long? {
        if (rangeHeader.isNullOrBlank()) return null
        // Format: "bytes=0-8388607"
        return rangeHeader.substringAfterLast('-', "").trim().toLongOrNull()
    }

    private fun isRetryableNetworkError(err: Throwable): Boolean {
        return err is java.io.IOException
    }

    private fun retryDelayMs(attempt: Int): Long = (1_000L * (1L shl (attempt - 1).coerceAtMost(3))).coerceAtMost(8_000L)

    fun resolveDownloadFileName(entry: DriveDiskEntry): String {
        val exportSpec = workspaceExportSpec(entry.mimeType)
        return if (exportSpec != null) {
            val base = sanitizeDriveFileName(entry.name)
            if (base.lowercase(Locale.US).endsWith(exportSpec.extension)) base else "$base${exportSpec.extension}"
        } else {
            sanitizeDriveFileName(entry.name)
        }
    }

    /**
     * Downloads a binary file (via alt=media with automatic HTTP Range resume on socket drops)
     * or exports a Google Workspace document (Docs -> PDF, Sheets -> XLSX, Slides -> PPTX,
     * Drawings -> PNG) into [destDir] with strict filename sanitization and canonical-path confinement.
     * When [overwrite] is true, streams into a temporary staging file first and swaps atomically
     * so cancelling or failing mid-transfer never destroys the existing destination file.
     */
    suspend fun downloadFileToDir(
        accessToken: String,
        entry: DriveDiskEntry,
        destDir: File,
        overwrite: Boolean = false,
        onBytesProgress: (Long) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        val safeId = requireValidDriveId(entry.id)
        if (!destDir.exists()) destDir.mkdirs()

        val exportSpec = workspaceExportSpec(entry.mimeType)
        val rawName = resolveDownloadFileName(entry)

        val target = resolveConfinedFile(destDir, rawName, overwrite)
        val useStagingTemp = overwrite && target.exists()
        val activeFile = if (useStagingTemp) {
            File(destDir, ".folio_dl_tmp_${java.util.UUID.randomUUID().toString().take(8)}_$rawName")
        } else {
            target
        }
        val downloadUrl = if (exportSpec != null) {
            "$DRIVE_API_BASE/files/$safeId/export?mimeType=${encode(exportSpec.exportMimeType)}"
        } else {
            "$DRIVE_API_BASE/files/$safeId?alt=media"
        }

        var downloaded = 0L
        var attempt = 0

        try {
            while (true) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val conn = openConnection(
                    url = downloadUrl,
                    method = "GET",
                    accessToken = accessToken,
                    readTimeoutMs = 90_000,
                )
                try {
                    val canResume = exportSpec == null && downloaded > 0L && activeFile.exists() && activeFile.length() == downloaded
                    if (canResume) {
                        conn.setRequestProperty("Range", "bytes=$downloaded-")
                    }

                    val code = conn.responseCode
                    if (code == 416 && canResume) {
                        if (useStagingTemp) {
                            if (target.exists()) {
                                if (target.isDirectory) target.deleteRecursively() else target.delete()
                            }
                            if (!activeFile.renameTo(target)) {
                                activeFile.copyTo(target, overwrite = true)
                                activeFile.delete()
                            }
                        }
                        if (entry.modifiedTimeMs > 0L) runCatching { target.setLastModified(entry.modifiedTimeMs) }
                        onBytesProgress(downloaded)
                        return@withContext target
                    }
                    if (code in setOf(429, 500, 502, 503, 504)) {
                        throw java.io.IOException("Transient Google Drive HTTP $code")
                    }
                    checkResponseCode(conn, code)

                    val appendMode = canResume && code == 206
                    if (!appendMode) {
                        downloaded = 0L
                    }

                    val buffer = ByteArray(IO_BUFFER_SIZE)
                    var lastReportedAt = 0L
                    val bytesBeforeConn = downloaded
                    BufferedInputStream(conn.inputStream, IO_BUFFER_SIZE).use { input ->
                        BufferedOutputStream(FileOutputStream(activeFile, appendMode), IO_BUFFER_SIZE).use { output ->
                            while (true) {
                                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                if (downloaded > bytesBeforeConn + IO_BUFFER_SIZE) {
                                    attempt = 0
                                }
                                val now = android.os.SystemClock.elapsedRealtime()
                                if (now - lastReportedAt >= 80L) {
                                    lastReportedAt = now
                                    onBytesProgress(downloaded)
                                }
                            }
                            output.flush()
                        }
                    }
                    if (useStagingTemp) {
                        if (target.exists()) {
                            if (target.isDirectory) target.deleteRecursively() else target.delete()
                        }
                        if (!activeFile.renameTo(target)) {
                            activeFile.copyTo(target, overwrite = true)
                            activeFile.delete()
                        }
                    }
                    if (entry.modifiedTimeMs > 0L) runCatching { target.setLastModified(entry.modifiedTimeMs) }
                    onBytesProgress(downloaded)
                    return@withContext target
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (authErr: DriveUnauthorizedException) {
                    throw authErr
                } catch (err: Exception) {
                    if (!isRetryableNetworkError(err) || attempt >= MAX_CHUNK_RETRIES) {
                        throw err
                    }
                    attempt++
                    kotlinx.coroutines.delay(retryDelayMs(attempt))
                } finally {
                    conn.disconnect()
                }
            }
            @Suppress("UNREACHABLE_CODE")
            target
        } catch (e: Exception) {
            runCatching { if (activeFile.exists()) activeFile.delete() }
            throw e
        }
    }

    /**
     * Streams a Google Drive file (or exports a Workspace document) directly into an Android
     * Storage Access Framework (SAF) directory such as an exFAT/NTFS USB OTG drive, with
     * automatic retry on transient socket resets. When [existingDocUri] is provided, replaces it cleanly.
     */
    suspend fun downloadFileToSafDir(
        context: android.content.Context,
        accessToken: String,
        entry: DriveDiskEntry,
        treeUri: android.net.Uri,
        parentDocId: String,
        existingDocUri: android.net.Uri? = null,
        onBytesProgress: (Long) -> Unit = {},
    ): String = withContext(Dispatchers.IO) {
        val safeId = requireValidDriveId(entry.id)
        val resolver = context.contentResolver
        val exportSpec = workspaceExportSpec(entry.mimeType)
        val rawName = resolveDownloadFileName(entry)
        val targetMime = exportSpec?.exportMimeType
            ?: entry.mimeType.takeIf { it.isNotBlank() && !it.startsWith("application/vnd.google-apps.") }
            ?: "application/octet-stream"

        if (existingDocUri != null) {
            runCatching { android.provider.DocumentsContract.deleteDocument(resolver, existingDocUri) }
        }

        val parentUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val createdUri = android.provider.DocumentsContract.createDocument(
            resolver,
            parentUri,
            targetMime,
            rawName,
        ) ?: error("Unable to create \"$rawName\" on USB storage.")

        val downloadUrl = if (exportSpec != null) {
            "$DRIVE_API_BASE/files/$safeId/export?mimeType=${encode(exportSpec.exportMimeType)}"
        } else {
            "$DRIVE_API_BASE/files/$safeId?alt=media"
        }

        var downloaded = 0L
        var attempt = 0

        try {
            while (true) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val conn = openConnection(
                    url = downloadUrl,
                    method = "GET",
                    accessToken = accessToken,
                    readTimeoutMs = 90_000,
                )
                try {
                    val canResume = exportSpec == null && downloaded > 0L
                    if (canResume) {
                        conn.setRequestProperty("Range", "bytes=$downloaded-")
                    }

                    val code = conn.responseCode
                    if (code == 416 && canResume) {
                        onBytesProgress(downloaded)
                        return@withContext rawName
                    }
                    if (code in setOf(429, 500, 502, 503, 504)) {
                        throw java.io.IOException("Transient Google Drive HTTP $code")
                    }
                    checkResponseCode(conn, code)

                    val appendRequested = canResume && code == 206
                    val outStream = if (appendRequested) {
                        runCatching { resolver.openOutputStream(createdUri, "wa") }.getOrNull()
                    } else {
                        null
                    }
                    val activeOut = if (outStream != null) {
                        outStream
                    } else {
                        if (appendRequested) {
                            // Provider does not support append mode — restart full stream cleanly
                            downloaded = 0L
                            conn.disconnect()
                            continue
                        }
                        downloaded = 0L
                        resolver.openOutputStream(createdUri, "w")
                            ?: error("Unable to open USB output stream for \"$rawName\".")
                    }

                    val buffer = ByteArray(IO_BUFFER_SIZE)
                    var lastReportedAt = 0L
                    val bytesBeforeConn = downloaded
                    BufferedInputStream(conn.inputStream, IO_BUFFER_SIZE).use { input ->
                        BufferedOutputStream(activeOut, IO_BUFFER_SIZE).use { output ->
                            while (true) {
                                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                if (downloaded > bytesBeforeConn + IO_BUFFER_SIZE) {
                                    attempt = 0
                                }
                                val now = android.os.SystemClock.elapsedRealtime()
                                if (now - lastReportedAt >= 80L) {
                                    lastReportedAt = now
                                    onBytesProgress(downloaded)
                                }
                            }
                            output.flush()
                        }
                    }
                    onBytesProgress(downloaded)
                    return@withContext rawName
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (authErr: DriveUnauthorizedException) {
                    throw authErr
                } catch (err: Exception) {
                    if (!isRetryableNetworkError(err) || attempt >= MAX_CHUNK_RETRIES) {
                        throw err
                    }
                    attempt++
                    kotlinx.coroutines.delay(retryDelayMs(attempt))
                } finally {
                    conn.disconnect()
                }
            }
            @Suppress("UNREACHABLE_CODE")
            rawName
        } catch (e: Exception) {
            runCatching { android.provider.DocumentsContract.deleteDocument(resolver, createdUri) }
            throw e
        }
    }

    suspend fun renameFile(
        accessToken: String,
        fileId: String,
        newName: String,
    ): DriveDiskEntry = withContext(Dispatchers.IO) {
        val safeId = requireValidDriveId(fileId)
        val cleanName = newName.trim().ifBlank { error("Name cannot be empty.") }
        val body = JSONObject().put("name", cleanName)
        val fields = encode("id,name,mimeType,size,modifiedTime,starred,trashed,parents,webViewLink")
        val json = executeJsonRequest(
            url = "$DRIVE_API_BASE/files/$safeId?fields=$fields",
            method = "PATCH",
            accessToken = accessToken,
            jsonBody = body,
        )
        parseEntry(json) ?: error("Rename failed.")
    }

    suspend fun setStarred(
        accessToken: String,
        fileId: String,
        starred: Boolean,
    ): DriveDiskEntry = withContext(Dispatchers.IO) {
        val safeId = requireValidDriveId(fileId)
        val body = JSONObject().put("starred", starred)
        val fields = encode("id,name,mimeType,size,modifiedTime,starred,trashed,parents,webViewLink")
        val json = executeJsonRequest(
            url = "$DRIVE_API_BASE/files/$safeId?fields=$fields",
            method = "PATCH",
            accessToken = accessToken,
            jsonBody = body,
        )
        parseEntry(json) ?: error("Failed to update star status.")
    }

    suspend fun setTrashed(
        accessToken: String,
        fileId: String,
        trashed: Boolean,
    ) = withContext(Dispatchers.IO) {
        val safeId = requireValidDriveId(fileId)
        val body = JSONObject().put("trashed", trashed)
        executeJsonRequest(
            url = "$DRIVE_API_BASE/files/$safeId",
            method = "PATCH",
            accessToken = accessToken,
            jsonBody = body,
        )
        Unit
    }

    suspend fun listFolderChildren(
        accessToken: String,
        folderId: String,
    ): List<DriveDiskEntry> = listFiles(
        accessToken = accessToken,
        folderId = folderId,
        section = DriveSection.MY_DRIVE,
        searchQuery = "",
        sortOption = DriveSortOption.NAME_ASC,
    )

    suspend fun copyFile(
        accessToken: String,
        fileId: String,
        newParentId: String,
        newName: String? = null,
    ): DriveDiskEntry = withContext(Dispatchers.IO) {
        val safeId = requireValidDriveId(fileId)
        val safeParent = if (newParentId == "root") "root" else requireValidDriveId(newParentId)
        val body = JSONObject().apply {
            put("parents", JSONArray().put(safeParent))
            if (!newName.isNullOrBlank()) {
                put("name", newName.trim())
            }
        }
        val fields = encode("id,name,mimeType,size,modifiedTime,starred,trashed,parents,webViewLink")
        val json = executeJsonRequest(
            url = "$DRIVE_API_BASE/files/$safeId/copy?fields=$fields",
            method = "POST",
            accessToken = accessToken,
            jsonBody = body,
        )
        parseEntry(json) ?: error("Failed to copy Google Drive item.")
    }

    suspend fun moveFile(
        accessToken: String,
        fileId: String,
        previousParentId: String?,
        newParentId: String,
    ): DriveDiskEntry = withContext(Dispatchers.IO) {
        val safeId = requireValidDriveId(fileId)
        val safeNewParent = if (newParentId == "root") "root" else requireValidDriveId(newParentId)
        require(safeId != safeNewParent) { "Cannot move a folder into itself." }

        val parentsToRemove = if (!previousParentId.isNullOrBlank()) {
            listOf(if (previousParentId == "root") "root" else requireValidDriveId(previousParentId))
        } else {
            val meta = executeJsonRequest(
                url = "$DRIVE_API_BASE/files/$safeId?fields=${encode("parents")}",
                method = "GET",
                accessToken = accessToken,
            )
            val arr = meta.optJSONArray("parents")
            buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val p = arr.optString(i)
                        if (p.isNotBlank()) add(p)
                    }
                }
            }
        }.filter { it != safeNewParent }

        val fields = encode("id,name,mimeType,size,modifiedTime,starred,trashed,parents,webViewLink")
        val url = buildString {
            append("$DRIVE_API_BASE/files/$safeId?addParents=${encode(safeNewParent)}")
            if (parentsToRemove.isNotEmpty()) {
                append("&removeParents=${encode(parentsToRemove.joinToString(","))}")
            }
            append("&fields=$fields")
        }
        val json = executeJsonRequest(
            url = url,
            method = "PATCH",
            accessToken = accessToken,
            jsonBody = JSONObject(),
        )
        parseEntry(json) ?: error("Failed to move Google Drive item.")
    }

    suspend fun deletePermanently(
        accessToken: String,
        fileId: String,
    ) = withContext(Dispatchers.IO) {
        val safeId = requireValidDriveId(fileId)
        val conn = openConnection(
            url = "$DRIVE_API_BASE/files/$safeId",
            method = "DELETE",
            accessToken = accessToken,
        )
        try {
            val code = conn.responseCode
            checkResponseCode(conn, code)
        } finally {
            conn.disconnect()
        }
    }

    suspend fun revokeAccessToken(accessToken: String) = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("https://oauth2.googleapis.com/revoke").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
            try {
                val payload = "token=${encode(accessToken)}".toByteArray(Charsets.UTF_8)
                conn.setFixedLengthStreamingMode(payload.size)
                conn.outputStream.use { it.write(payload) }
                conn.responseCode
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun executeJsonRequest(
        url: String,
        method: String,
        accessToken: String,
        jsonBody: JSONObject? = null,
    ): JSONObject {
        // HttpURLConnection on some Android APIs requires POST + X-HTTP-Method-Override for PATCH
        val useOverride = method == "PATCH"
        val conn = openConnection(
            url = url,
            method = if (useOverride) "POST" else method,
            accessToken = accessToken,
        )
        try {
            if (useOverride) {
                conn.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            }
            if (jsonBody != null) {
                val bytes = jsonBody.toString().toByteArray(Charsets.UTF_8)
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { it.write(bytes) }
            }
            val code = conn.responseCode
            checkResponseCode(conn, code)
            val text = conn.inputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun openConnection(
        url: String,
        method: String,
        accessToken: String,
        readTimeoutMs: Int = 25_000,
    ): HttpURLConnection {
        require(isAllowedGoogleApiUrl(url)) { "Only trusted HTTPS Google Drive endpoints are permitted." }
        return (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = readTimeoutMs
            useCaches = false
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
        }
    }

    private fun isAllowedGoogleApiUrl(rawUrl: String): Boolean {
        val parsed = runCatching { URL(rawUrl) }.getOrNull() ?: return false
        val host = parsed.host.lowercase(Locale.US)
        return parsed.protocol.equals("https", ignoreCase = true) &&
            (host == "www.googleapis.com" || host.endsWith(".googleapis.com"))
    }

    private fun checkResponseCode(conn: HttpURLConnection, code: Int) {
        if (code in 200..299) return
        val errBody = runCatching {
            conn.errorStream?.bufferedReader()?.use { it.readText() }
        }.getOrNull().orEmpty()
        val parsedMsg = runCatching {
            JSONObject(errBody).optJSONObject("error")?.optString("message")
        }.getOrNull()?.takeIf { it.isNotBlank() }

        if (code == 401) {
            throw DriveUnauthorizedException(parsedMsg ?: "Google Drive session expired. Re-authorizing…")
        }
        val detail = parsedMsg ?: "Google Drive request failed (HTTP $code)"
        throw IllegalStateException(detail)
    }

    private fun parseEntry(obj: JSONObject): DriveDiskEntry? {
        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
        val name = obj.optString("name").ifBlank { "Untitled" }
        val mime = obj.optString("mimeType").ifBlank { "application/octet-stream" }
        val isFolder = mime == FOLDER_MIME
        val isWorkspaceDoc = !isFolder && mime.startsWith("application/vnd.google-apps.")
        val sizeBytes = obj.optString("size").toLongOrNull() ?: 0L
        val modifiedMs = parseIso8601(obj.optString("modifiedTime"))
        val parents = obj.optJSONArray("parents")
        val parentId = if (parents != null && parents.length() > 0) parents.optString(0) else null
        return DriveDiskEntry(
            id = id,
            name = name,
            mimeType = mime,
            isFolder = isFolder,
            isGoogleWorkspaceDoc = isWorkspaceDoc,
            sizeBytes = sizeBytes,
            modifiedTimeMs = modifiedMs,
            starred = obj.optBoolean("starred", false),
            trashed = obj.optBoolean("trashed", false),
            parentId = parentId,
            webViewLink = obj.optString("webViewLink").takeIf { it.isNotBlank() },
            fileType = resolveDriveFileType(name, mime, isFolder),
        )
    }

    private data class WorkspaceExportSpec(val exportMimeType: String, val extension: String)

    private fun workspaceExportSpec(mimeType: String): WorkspaceExportSpec? = when (mimeType) {
        "application/vnd.google-apps.document" -> WorkspaceExportSpec("application/pdf", ".pdf")
        "application/vnd.google-apps.spreadsheet" -> WorkspaceExportSpec(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            ".xlsx",
        )
        "application/vnd.google-apps.presentation" -> WorkspaceExportSpec("application/pdf", ".pdf")
        "application/vnd.google-apps.drawing" -> WorkspaceExportSpec("image/png", ".png")
        "application/vnd.google-apps.script" -> WorkspaceExportSpec("application/vnd.google-apps.script+json", ".json")
        else -> null
    }

    private fun resolveDriveFileType(name: String, mime: String, isFolder: Boolean): FileType {
        if (isFolder) return FileType.FOLDER
        if (mime.startsWith("image/")) return FileType.IMAGE
        if (mime.startsWith("video/")) return FileType.VIDEO
        if (mime.startsWith("audio/")) return FileType.AUDIO
        if (mime == "application/pdf") return FileType.PDF
        if (mime == "application/vnd.google-apps.document") return FileType.WORD
        if (mime == "application/vnd.google-apps.spreadsheet") return FileType.EXCEL
        if (mime == "application/vnd.google-apps.presentation") return FileType.POWERPOINT
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            "pdf" -> FileType.PDF
            "doc", "docx", "rtf", "odt" -> FileType.WORD
            "xls", "xlsx", "ods" -> FileType.EXCEL
            "ppt", "pptx", "odp" -> FileType.POWERPOINT
            "csv" -> FileType.CSV
            "md", "markdown" -> FileType.MARKDOWN
            "kt", "java", "py", "js", "ts", "json", "xml", "yaml", "yml", "html", "css", "sh", "c", "cpp" -> FileType.CODE
            "txt", "log", "ini", "conf" -> FileType.TEXT
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "svg" -> FileType.IMAGE
            "mp4", "mkv", "mov", "avi", "webm", "m4v" -> FileType.VIDEO
            "mp3", "wav", "flac", "ogg", "m4a", "aac", "opus" -> FileType.AUDIO
            "zip", "7z", "rar", "tar", "gz", "xz", "bz2" -> FileType.ARCHIVE
            "apk" -> FileType.APK
            else -> FileType.OTHER
        }
    }

    private fun escapeDriveQuery(raw: String): String =
        raw.replace("\\", "\\\\").replace("'", "\\'")

    private fun requireValidDriveId(id: String): String {
        val trimmed = id.trim()
        require(VALID_DRIVE_ID_REGEX.matches(trimmed)) { "Invalid Google Drive item identifier." }
        return trimmed
    }

    private fun sanitizeDriveFileName(raw: String): String {
        val cleaned = raw
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .trim()
            .trimStart('.')
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") {
            "drive_file_${System.currentTimeMillis()}"
        } else {
            cleaned.take(180)
        }
    }

    private fun resolveConfinedFile(destDir: File, fileName: String, overwrite: Boolean): File {
        val baseCanonical = destDir.canonicalPath
        val basePrefix = if (baseCanonical.endsWith(File.separator)) baseCanonical else "$baseCanonical${File.separator}"

        var candidate = File(destDir, fileName)
        if (!overwrite && candidate.exists()) {
            val dot = fileName.lastIndexOf('.')
            val stem = if (dot > 0) fileName.substring(0, dot) else fileName
            val ext = if (dot > 0) fileName.substring(dot) else ""
            var index = 1
            while (candidate.exists()) {
                candidate = File(destDir, "$stem ($index)$ext")
                index++
            }
        }
        require(candidate.canonicalPath.startsWith(basePrefix)) {
            "Resolved download path escapes destination folder."
        }
        return candidate
    }

    private fun parseIso8601(raw: String): Long {
        if (raw.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(raw)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return 0L
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    companion object {
        private const val DRIVE_API_BASE = "https://www.googleapis.com/drive/v3"
        private const val DRIVE_UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3"
        const val FOLDER_MIME = "application/vnd.google-apps.folder"
        // 8 MB chunk size (strict multiple of 256 KB as required by Google Drive Resumable Upload API)
        private const val UPLOAD_CHUNK_BYTES = 8 * 1024 * 1024
        private const val IO_BUFFER_SIZE = 64 * 1024
        private const val MAX_CHUNK_RETRIES = 6
        private val VALID_DRIVE_ID_REGEX = Regex("^[A-Za-z0-9._-]{1,128}$")
    }
}
