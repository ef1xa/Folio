package com.example.network

import com.example.model.FileType
import kotlinx.coroutines.Dispatchers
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
     * Streams a local file or document URI to Google Drive using the resumable upload protocol
     * so large uploads do not buffer into RAM and report smooth progress.
     */
    suspend fun uploadFile(
        accessToken: String,
        parentId: String,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        inputStream: InputStream,
        onProgress: (Float) -> Unit = {},
    ): DriveDiskEntry = withContext(Dispatchers.IO) {
        val safeParent = if (parentId == "root") "root" else requireValidDriveId(parentId)
        val resolvedMime = mimeType.ifBlank { "application/octet-stream" }
        val metadata = JSONObject().apply {
            put("name", fileName.trim().ifBlank { "upload_${System.currentTimeMillis()}" })
            put("parents", JSONArray().put(safeParent))
        }.toString().toByteArray(Charsets.UTF_8)

        // Step 1: Initiate resumable upload session
        val initConn = openConnection(
            url = "$DRIVE_UPLOAD_BASE/files?uploadType=resumable&fields=${encode("id,name,mimeType,size,modifiedTime,starred,trashed,parents,webViewLink")}",
            method = "POST",
            accessToken = accessToken,
        )
        val uploadSessionUrl = try {
            initConn.doOutput = true
            initConn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            initConn.setRequestProperty("X-Upload-Content-Type", resolvedMime)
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

        // Step 2: Stream file bytes to the resumable session URI
        val uploadConn = openConnection(
            url = uploadSessionUrl,
            method = "PUT",
            accessToken = accessToken,
            readTimeoutMs = 120_000,
        )
        try {
            uploadConn.doOutput = true
            uploadConn.setRequestProperty("Content-Type", resolvedMime)
            if (sizeBytes > 0L) {
                uploadConn.setFixedLengthStreamingMode(sizeBytes)
            } else {
                uploadConn.setChunkedStreamingMode(64 * 1024)
            }

            var uploaded = 0L
            val buffer = ByteArray(64 * 1024)
            BufferedOutputStream(uploadConn.outputStream, 64 * 1024).use { out ->
                BufferedInputStream(inputStream, 64 * 1024).use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        uploaded += read
                        if (sizeBytes > 0L) {
                            onProgress((uploaded.toDouble() / sizeBytes.toDouble()).toFloat().coerceIn(0f, 1f))
                        }
                    }
                }
                out.flush()
            }

            val code = uploadConn.responseCode
            checkResponseCode(uploadConn, code)
            val responseText = uploadConn.inputStream.bufferedReader().use { it.readText() }
            onProgress(1f)
            parseEntry(JSONObject(responseText))
                ?: error("Upload completed, but response metadata was empty.")
        } finally {
            uploadConn.disconnect()
        }
    }

    /**
     * Downloads a binary file (via alt=media) or exports a Google Workspace document
     * (Docs -> PDF, Sheets -> XLSX, Slides -> PPTX, Drawings -> PNG) into [destDir]
     * with strict filename sanitization and canonical-path confinement.
     */
    suspend fun downloadFileToDir(
        accessToken: String,
        entry: DriveDiskEntry,
        destDir: File,
        overwrite: Boolean = false,
        onProgress: (Float) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        val safeId = requireValidDriveId(entry.id)
        if (!destDir.exists()) destDir.mkdirs()

        val exportSpec = workspaceExportSpec(entry.mimeType)
        val rawName = if (exportSpec != null) {
            val base = sanitizeDriveFileName(entry.name)
            if (base.lowercase(Locale.US).endsWith(exportSpec.extension)) base else "$base${exportSpec.extension}"
        } else {
            sanitizeDriveFileName(entry.name)
        }

        val target = resolveConfinedFile(destDir, rawName, overwrite)
        val downloadUrl = if (exportSpec != null) {
            "$DRIVE_API_BASE/files/$safeId/export?mimeType=${encode(exportSpec.exportMimeType)}"
        } else {
            "$DRIVE_API_BASE/files/$safeId?alt=media"
        }

        val conn = openConnection(
            url = downloadUrl,
            method = "GET",
            accessToken = accessToken,
            readTimeoutMs = 120_000,
        )
        try {
            val code = conn.responseCode
            checkResponseCode(conn, code)

            val expectedBytes = conn.contentLengthLong.takeIf { it > 0L } ?: entry.sizeBytes
            val buffer = ByteArray(64 * 1024)
            var downloaded = 0L
            BufferedInputStream(conn.inputStream, 64 * 1024).use { input ->
                BufferedOutputStream(FileOutputStream(target), 64 * 1024).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (expectedBytes > 0L) {
                            onProgress((downloaded.toDouble() / expectedBytes.toDouble()).toFloat().coerceIn(0f, 1f))
                        }
                    }
                    output.flush()
                }
            }
            onProgress(1f)
            target
        } catch (e: Exception) {
            runCatching { if (target.exists()) target.delete() }
            throw e
        } finally {
            conn.disconnect()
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
        return parsed.protocol.equals("https", ignoreCase = true) &&
            parsed.host.equals("www.googleapis.com", ignoreCase = true)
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
        private val VALID_DRIVE_ID_REGEX = Regex("^[A-Za-z0-9._-]{1,128}$")
    }
}
