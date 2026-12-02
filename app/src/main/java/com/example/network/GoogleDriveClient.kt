package com.example.network

import com.example.model.FileType
import com.example.model.classifyExtension
import com.example.model.inferMimeTypeFromName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class GoogleDriveAccount(
    val displayName: String,
    val email: String,
    val storageUsedBytes: Long = 0L,
    val storageLimitBytes: Long = 0L,
)

data class GoogleDriveItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedTimeMs: Long,
    val type: FileType,
)

data class GoogleDriveFolderCrumb(
    val id: String,
    val name: String,
)

data class GoogleDriveUploadProgress(
    val currentItemName: String,
    val completedFiles: Int,
    val totalFiles: Int,
    val createdFolders: Int,
    val bytesUploaded: Long,
    val totalBytes: Long,
    val destinationName: String,
) {
    val fraction: Float
        get() = when {
            totalBytes > 0L -> (bytesUploaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            totalFiles > 0 -> (completedFiles.toFloat() / totalFiles.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

data class GoogleDriveUploadSummary(
    val uploadedFiles: Int,
    val createdFolders: Int,
    val totalBytesUploaded: Long,
    val cancelled: Boolean = false,
)

class GoogleDriveClient {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    suspend fun fetchAccountInfo(accessToken: String): Result<GoogleDriveAccount> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$DRIVE_API_BASE/about".toHttpUrl().newBuilder()
                .addQueryParameter("fields", "user(displayName,emailAddress),storageQuota(limit,usage)")
                .build()
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw buildApiException(resp.code, body, "Could not load Google Drive account")
                }
                val json = JSONObject(body)
                val user = json.optJSONObject("user")
                val quota = json.optJSONObject("storageQuota")
                GoogleDriveAccount(
                    displayName = user?.optString("displayName").orEmpty().ifBlank { "Google Drive" },
                    email = user?.optString("emailAddress").orEmpty(),
                    storageUsedBytes = quota?.optString("usage")?.toLongOrNull() ?: 0L,
                    storageLimitBytes = quota?.optString("limit")?.toLongOrNull() ?: 0L,
                )
            }
        }
    }

    suspend fun listFolder(
        accessToken: String,
        folderId: String = "root",
        foldersOnly: Boolean = false,
    ): Result<List<GoogleDriveItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val safeId = validateDriveId(folderId)
            val query = buildString {
                append("'$safeId' in parents and trashed = false")
                if (foldersOnly) {
                    append(" and mimeType = '$DRIVE_FOLDER_MIME'")
                }
            }
            val url = "$DRIVE_API_BASE/files".toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("fields", "files(id,name,mimeType,size,modifiedTime)")
                .addQueryParameter("orderBy", "folder,name_natural")
                .addQueryParameter("pageSize", "200")
                .build()

            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw buildApiException(resp.code, body, "Could not list Google Drive folder")
                }
                val files = JSONObject(body).optJSONArray("files") ?: JSONArray()
                buildList {
                    for (i in 0 until files.length()) {
                        val obj = files.getJSONObject(i)
                        add(parseDriveItem(obj))
                    }
                }
            }
        }
    }

    suspend fun createFolder(
        accessToken: String,
        parentId: String,
        name: String,
    ): Result<GoogleDriveItem> = withContext(Dispatchers.IO) {
        runCatching {
            val safeParent = validateDriveId(parentId)
            val cleanName = name.trim()
            require(cleanName.isNotEmpty()) { "Folder name cannot be empty" }

            val payload = JSONObject().apply {
                put("name", cleanName)
                put("mimeType", DRIVE_FOLDER_MIME)
                put("parents", JSONArray().put(safeParent))
            }
            val url = "$DRIVE_API_BASE/files".toHttpUrl().newBuilder()
                .addQueryParameter("fields", "id,name,mimeType,size,modifiedTime")
                .build()
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw buildApiException(resp.code, body, "Could not create Google Drive folder")
                }
                parseDriveItem(JSONObject(body))
            }
        }
    }

    suspend fun uploadFileResumable(
        accessToken: String,
        parentId: String,
        fileName: String,
        mimeType: String,
        totalBytes: Long,
        openStream: () -> InputStream,
        onBytesDelta: (Long) -> Unit,
        isCancelled: () -> Boolean,
    ): Result<GoogleDriveItem> = withContext(Dispatchers.IO) {
        runCatching {
            val safeParent = validateDriveId(parentId)
            val cleanName = fileName.trim().ifBlank { "file" }
            val resolvedMime = mimeType.ifBlank { inferMimeTypeFromName(cleanName) }

            // 1. Start resumable upload session
            val metadata = JSONObject().apply {
                put("name", cleanName)
                put("parents", JSONArray().put(safeParent))
            }
            val initUrl = "$DRIVE_UPLOAD_BASE/files".toHttpUrl().newBuilder()
                .addQueryParameter("uploadType", "resumable")
                .addQueryParameter("fields", "id,name,mimeType,size,modifiedTime")
                .build()

            val initReqBuilder = Request.Builder()
                .url(initUrl)
                .header("Authorization", "Bearer $accessToken")
                .header("X-Upload-Content-Type", resolvedMime)
                .post(metadata.toString().toRequestBody(JSON_MEDIA_TYPE))
            if (totalBytes >= 0L) {
                initReqBuilder.header("X-Upload-Content-Length", totalBytes.toString())
            }

            val uploadSessionUrl = client.newCall(initReqBuilder.build()).execute().use { resp ->
                val errBody = if (!resp.isSuccessful) resp.body?.string().orEmpty() else ""
                if (!resp.isSuccessful) {
                    throw buildApiException(resp.code, errBody, "Failed to start upload for $cleanName")
                }
                resp.header("Location")
                    ?: throw IOException("Google Drive did not return a resumable upload session URL")
            }

            // Security check: only send file data to Google's official Drive upload endpoint over HTTPS
            validateGoogleUploadUrl(uploadSessionUrl)

            if (isCancelled()) throw UploadCancelledException()

            // 2. Stream bytes directly from disk/URI to the resumable session URL
            val streamingBody = object : RequestBody() {
                override fun contentType() = resolvedMime.toMediaType()
                override fun contentLength(): Long = if (totalBytes >= 0L) totalBytes else -1L
                override fun isOneShot(): Boolean = true

                override fun writeTo(sink: BufferedSink) {
                    if (totalBytes == 0L) return
                    openStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (isCancelled()) throw UploadCancelledException()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            sink.write(buffer, 0, read)
                            onBytesDelta(read.toLong())
                        }
                        sink.flush()
                    }
                }
            }

            val putReq = Request.Builder()
                .url(uploadSessionUrl)
                .header("Authorization", "Bearer $accessToken")
                .put(streamingBody)
                .build()

            client.newCall(putReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw buildApiException(resp.code, body, "Failed uploading $cleanName")
                }
                parseDriveItem(JSONObject(body))
            }
        }
    }

    /**
     * Recursively uploads a list of local files and/or folders (preserving full directory trees)
     * into the specified Google Drive destination folder.
     */
    suspend fun uploadLocalFilesRecursively(
        accessToken: String,
        destinationFolderId: String,
        destinationName: String,
        localTargets: List<File>,
        onProgress: (GoogleDriveUploadProgress) -> Unit,
        isCancelled: () -> Boolean,
    ): Result<GoogleDriveUploadSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val safeRootDest = validateDriveId(destinationFolderId)
            var totalFiles = 0
            var totalBytes = 0L

            fun scanTotals(file: File) {
                if (!file.exists()) return
                if (file.name == ".folio_trash") return
                if (file.isDirectory) {
                    file.listFiles()?.forEach { child -> scanTotals(child) }
                } else if (file.isFile) {
                    totalFiles++
                    totalBytes += file.length().coerceAtLeast(0L)
                }
            }
            localTargets.forEach { scanTotals(it) }

            var completedFiles = 0
            var createdFolders = 0
            var bytesUploaded = 0L

            fun emitProgress(currentName: String) {
                onProgress(
                    GoogleDriveUploadProgress(
                        currentItemName = currentName,
                        completedFiles = completedFiles,
                        totalFiles = totalFiles,
                        createdFolders = createdFolders,
                        bytesUploaded = bytesUploaded,
                        totalBytes = totalBytes,
                        destinationName = destinationName,
                    )
                )
            }

            suspend fun uploadNode(node: File, parentDriveId: String) {
                if (isCancelled()) throw UploadCancelledException()
                if (!node.exists() || node.name == ".folio_trash") return

                if (node.isDirectory) {
                    emitProgress("Creating folder ${node.name}…")
                    val created = createFolder(accessToken, parentDriveId, node.name).getOrThrow()
                    createdFolders++
                    emitProgress(node.name)
                    val children = node.listFiles()
                        ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
                        .orEmpty()
                    for (child in children) {
                        uploadNode(child, created.id)
                    }
                } else if (node.isFile) {
                    emitProgress(node.name)
                    val mime = inferMimeTypeFromName(node.name)
                    val fileLen = node.length().coerceAtLeast(0L)
                    uploadFileResumable(
                        accessToken = accessToken,
                        parentId = parentDriveId,
                        fileName = node.name,
                        mimeType = mime,
                        totalBytes = fileLen,
                        openStream = { FileInputStream(node) },
                        onBytesDelta = { delta ->
                            bytesUploaded += delta
                            emitProgress(node.name)
                        },
                        isCancelled = isCancelled,
                    ).getOrThrow()
                    completedFiles++
                    emitProgress(node.name)
                }
            }

            try {
                for (target in localTargets) {
                    uploadNode(target, safeRootDest)
                }
                GoogleDriveUploadSummary(
                    uploadedFiles = completedFiles,
                    createdFolders = createdFolders,
                    totalBytesUploaded = bytesUploaded,
                    cancelled = false,
                )
            } catch (_: UploadCancelledException) {
                GoogleDriveUploadSummary(
                    uploadedFiles = completedFiles,
                    createdFolders = createdFolders,
                    totalBytesUploaded = bytesUploaded,
                    cancelled = true,
                )
            }
        }
    }

    suspend fun downloadFile(
        accessToken: String,
        item: GoogleDriveItem,
        destinationDir: File,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val safeId = validateDriveId(item.id)
            require(!item.isDirectory) { "Cannot download a folder directly" }
            destinationDir.mkdirs()

            val isGoogleWorkspaceDoc = item.mimeType.startsWith("application/vnd.google-apps.")
            val url = if (isGoogleWorkspaceDoc) {
                "$DRIVE_API_BASE/files/$safeId/export".toHttpUrl().newBuilder()
                    .addQueryParameter("mimeType", "application/pdf")
                    .build()
            } else {
                "$DRIVE_API_BASE/files/$safeId".toHttpUrl().newBuilder()
                    .addQueryParameter("alt", "media")
                    .build()
            }

            val rawName = sanitizeDownloadName(item.name)
            val finalName = if (isGoogleWorkspaceDoc && !rawName.lowercase(Locale.ROOT).endsWith(".pdf")) {
                "$rawName.pdf"
            } else {
                rawName
            }
            val destFile = resolveSafeUniqueFile(destinationDir, finalName)

            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    throw buildApiException(resp.code, err, "Download failed for ${item.name}")
                }
                val stream = resp.body?.byteStream() ?: throw IOException("Empty download stream")
                FileOutputStream(destFile).use { fos ->
                    stream.copyTo(fos, bufferSize = 64 * 1024)
                }
            }
            destFile
        }
    }

    suspend fun renameItem(
        accessToken: String,
        fileId: String,
        newName: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val safeId = validateDriveId(fileId)
            val clean = newName.trim()
            require(clean.isNotEmpty()) { "Name cannot be empty" }
            val payload = JSONObject().put("name", clean)
            val req = Request.Builder()
                .url("$DRIVE_API_BASE/files/$safeId")
                .header("Authorization", "Bearer $accessToken")
                .patch(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    throw buildApiException(resp.code, body, "Rename failed")
                }
            }
        }
    }

    suspend fun trashItem(
        accessToken: String,
        fileId: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val safeId = validateDriveId(fileId)
            val payload = JSONObject().put("trashed", true)
            val req = Request.Builder()
                .url("$DRIVE_API_BASE/files/$safeId")
                .header("Authorization", "Bearer $accessToken")
                .patch(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    throw buildApiException(resp.code, body, "Could not move item to Drive Trash")
                }
            }
        }
    }

    private fun parseDriveItem(obj: JSONObject): GoogleDriveItem {
        val id = obj.optString("id")
        val name = obj.optString("name", "Untitled")
        val mime = obj.optString("mimeType", "application/octet-stream")
        val isDir = mime == DRIVE_FOLDER_MIME
        val size = if (isDir) 0L else obj.optString("size").toLongOrNull() ?: 0L
        val modMs = parseRfc3339(obj.optString("modifiedTime"))
        val ext = if (isDir) "" else name.substringAfterLast('.', "")
        val type = when {
            isDir -> FileType.FOLDER
            mime == "application/vnd.google-apps.document" -> FileType.WORD
            mime == "application/vnd.google-apps.spreadsheet" -> FileType.EXCEL
            mime == "application/vnd.google-apps.presentation" -> FileType.POWERPOINT
            else -> classifyExtension(ext)
        }
        return GoogleDriveItem(
            id = id,
            name = name,
            mimeType = mime,
            isDirectory = isDir,
            sizeBytes = size,
            modifiedTimeMs = modMs,
            type = type,
        )
    }

    private fun buildApiException(statusCode: Int, body: String, fallback: String): IOException {
        if (statusCode == 401) {
            return DriveAuthExpiredException("Google Drive session expired. Please reconnect your Google account.")
        }
        val apiMessage = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")
        return IOException(if (apiMessage.isNotBlank()) "$fallback: $apiMessage" else "$fallback (HTTP $statusCode)")
    }

    private fun validateDriveId(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed == "root") return "root"
        require(SAFE_DRIVE_ID_REGEX.matches(trimmed)) { "Invalid Google Drive folder/file ID" }
        return trimmed
    }

    private fun validateGoogleUploadUrl(url: String) {
        require(url.startsWith("https://www.googleapis.com/upload/drive/v3/")) {
            "Unexpected Google Drive upload endpoint"
        }
    }

    private fun sanitizeDownloadName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\').replace("..", "_").trim()
        return base.ifBlank { "drive_file" }
    }

    private fun resolveSafeUniqueFile(dir: File, fileName: String): File {
        val canonicalDir = dir.canonicalFile
        var candidate = File(canonicalDir, fileName)
        if (candidate.exists()) {
            val dot = fileName.lastIndexOf('.')
            val stem = if (dot > 0) fileName.substring(0, dot) else fileName
            val ext = if (dot > 0) fileName.substring(dot) else ""
            var i = 1
            while (candidate.exists()) {
                candidate = File(canonicalDir, "$stem ($i)$ext")
                i++
            }
        }
        val canonicalCandidate = candidate.canonicalFile
        require(canonicalCandidate.path.startsWith("${canonicalDir.path}${File.separator}")) {
            "Destination path escapes download directory"
        }
        return canonicalCandidate
    }

    private fun parseRfc3339(raw: String): Long {
        if (raw.isBlank()) return 0L
        val patterns = arrayOf("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")
        for (p in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(p, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(raw)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return 0L
    }

    class UploadCancelledException : IOException("Upload cancelled")
    class DriveAuthExpiredException(message: String) : IOException(message)

    companion object {
        const val DRIVE_FOLDER_MIME = "application/vnd.google-apps.folder"
        const val SCOPE_DRIVE = "https://www.googleapis.com/auth/drive"
        const val SCOPE_EMAIL = "https://www.googleapis.com/auth/userinfo.email"
        private const val DRIVE_API_BASE = "https://www.googleapis.com/drive/v3"
        private const val DRIVE_UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val SAFE_DRIVE_ID_REGEX = Regex("^[a-zA-Z0-9_-]{4,128}$")
    }
}
