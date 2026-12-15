package com.example.network

import com.example.model.FileType
import com.example.model.classifyExtension
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import org.apache.commons.net.util.TrustManagerUtils
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.util.Locale

class FtpClientManager {
    private val mutex = Mutex()
    private var client: FTPClient? = null
    private var activeProfile: FtpServerProfile? = null

    suspend fun connect(profile: FtpServerProfile): Result<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            disconnectInternal()
            runCatching {
                val ftp = when (profile.protocol) {
                    FtpProtocolMode.FTP -> FTPClient()
                    FtpProtocolMode.FTPS_EXPLICIT -> FTPSClient(false).apply {
                        trustManager = TrustManagerUtils.getAcceptAllTrustManager()
                    }
                    FtpProtocolMode.FTPS_IMPLICIT -> FTPSClient(true).apply {
                        trustManager = TrustManagerUtils.getAcceptAllTrustManager()
                    }
                }
                ftp.controlEncoding = "UTF-8"
                ftp.connectTimeout = 10_000
                ftp.defaultTimeout = 15_000
                ftp.connect(profile.host.trim(), profile.port)
                if (!FTPReply.isPositiveCompletion(ftp.replyCode)) {
                    val reply = ftp.replyString?.trim().orEmpty()
                    runCatching { ftp.disconnect() }
                    throw IllegalStateException("FTP server refused connection: $reply")
                }

                if (ftp is FTPSClient) {
                    runCatching {
                        ftp.execPBSZ(0)
                        ftp.execPROT("P")
                    }
                }

                val user = if (profile.anonymous) "anonymous" else profile.username.ifBlank { "anonymous" }
                val pass = if (profile.anonymous) "folio@local" else profile.password
                if (!ftp.login(user, pass)) {
                    val reply = ftp.replyString?.trim().orEmpty()
                    runCatching { ftp.disconnect() }
                    throw IllegalStateException("FTP login failed: $reply")
                }

                ftp.setFileType(FTP.BINARY_FILE_TYPE)
                if (profile.passiveMode) {
                    ftp.enterLocalPassiveMode()
                } else {
                    ftp.enterLocalActiveMode()
                }

                val startPath = profile.initialPath.trim().ifBlank { "/" }
                val resolvedPath = if (startPath != "/" && ftp.changeWorkingDirectory(startPath)) {
                    ftp.printWorkingDirectory() ?: startPath
                } else {
                    ftp.printWorkingDirectory() ?: "/"
                }

                client = ftp
                activeProfile = profile
                resolvedPath
            }
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        mutex.withLock {
            disconnectInternal()
        }
    }

    private fun disconnectInternal() {
        val existing = client
        client = null
        activeProfile = null
        if (existing != null) {
            runCatching { if (existing.isConnected) existing.logout() }
            runCatching { existing.disconnect() }
        }
    }

    suspend fun listDirectory(path: String): Result<Pair<String, List<RemoteFileEntry>>> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val ftp = ensureConnected()
                val normalized = normalizeRemotePath(path)
                if (!ftp.changeWorkingDirectory(normalized)) {
                    throw IllegalStateException("Could not open folder \"$normalized\": ${ftp.replyString?.trim().orEmpty()}")
                }
                val pwd = normalizeRemotePath(ftp.printWorkingDirectory() ?: normalized)
                val rawFiles = ftp.listFiles(pwd) ?: emptyArray()
                val entries = rawFiles
                    .filter { it != null && it.name != "." && it.name != ".." }
                    .map { f ->
                        val isDir = f.isDirectory
                        val childPath = if (pwd == "/") "/${f.name}" else "$pwd/${f.name}"
                        val ext = if (isDir) "" else f.name.substringAfterLast('.', "")
                        RemoteFileEntry(
                            name = f.name,
                            fullPath = childPath,
                            isDirectory = isDir,
                            sizeBytes = if (isDir) 0L else f.size.coerceAtLeast(0L),
                            lastModified = f.timestamp?.timeInMillis ?: 0L,
                            type = if (isDir) FileType.FOLDER else classifyExtension(ext),
                            permissions = f.rawListing?.take(10).orEmpty(),
                        )
                    }
                    .sortedWith(compareBy<RemoteFileEntry> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
                pwd to entries
            }
        }
    }

    suspend fun downloadFile(
        remotePath: String,
        destinationFile: File,
        onBytesProgress: ((Long) -> Unit)? = null,
    ): Result<File> = withContext(Dispatchers.IO) {
        val ctx = currentCoroutineContext()
        mutex.withLock {
            try {
                val ftp = ensureConnected()
                destinationFile.parentFile?.mkdirs()
                var total = 0L
                val countingOut = object : FilterOutputStream(FileOutputStream(destinationFile)) {
                    override fun write(b: Int) {
                        ctx.ensureActive()
                        out.write(b)
                        total++
                        onBytesProgress?.invoke(total)
                    }
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        ctx.ensureActive()
                        out.write(b, off, len)
                        total += len
                        onBytesProgress?.invoke(total)
                    }
                }
                countingOut.use { fos ->
                    val ok = ftp.retrieveFile(remotePath, fos)
                    if (!ok) {
                        destinationFile.delete()
                        throw IllegalStateException("Download failed: ${ftp.replyString?.trim().orEmpty()}")
                    }
                }
                Result.success(destinationFile)
            } catch (ce: CancellationException) {
                runCatching { destinationFile.delete() }
                throw ce
            } catch (err: Exception) {
                runCatching { destinationFile.delete() }
                Result.failure(err)
            }
        }
    }

    suspend fun uploadStream(
        remoteDirPath: String,
        fileName: String,
        input: InputStream,
        onBytesProgress: ((Long) -> Unit)? = null,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val ctx = currentCoroutineContext()
        mutex.withLock {
            try {
                val ftp = ensureConnected()
                val targetPath = joinRemotePath(remoteDirPath, fileName)
                var total = 0L
                val countingIn = object : FilterInputStream(input) {
                    override fun read(): Int {
                        ctx.ensureActive()
                        val v = super.read()
                        if (v >= 0) {
                            total++
                            onBytesProgress?.invoke(total)
                        }
                        return v
                    }
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        ctx.ensureActive()
                        val count = super.read(b, off, len)
                        if (count > 0) {
                            total += count
                            onBytesProgress?.invoke(total)
                        }
                        return count
                    }
                }
                countingIn.use { stream ->
                    val ok = ftp.storeFile(targetPath, stream)
                    if (!ok) {
                        throw IllegalStateException("Upload failed: ${ftp.replyString?.trim().orEmpty()}")
                    }
                }
                Result.success(Unit)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Exception) {
                Result.failure(err)
            }
        }
    }

    suspend fun createDirectory(parentPath: String, folderName: String): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val ftp = ensureConnected()
                val targetPath = joinRemotePath(parentPath, folderName.trim())
                if (!ftp.makeDirectory(targetPath)) {
                    throw IllegalStateException("Could not create folder: ${ftp.replyString?.trim().orEmpty()}")
                }
            }
        }
    }

    suspend fun renameEntry(entry: RemoteFileEntry, newName: String): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val ftp = ensureConnected()
                val parent = entry.fullPath.substringBeforeLast('/', "")
                val newPath = joinRemotePath(parent.ifEmpty { "/" }, newName.trim())
                if (!ftp.rename(entry.fullPath, newPath)) {
                    throw IllegalStateException("Rename failed: ${ftp.replyString?.trim().orEmpty()}")
                }
            }
        }
    }

    suspend fun deleteEntry(entry: RemoteFileEntry): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val ftp = ensureConnected()
                if (entry.isDirectory) {
                    deleteDirectoryRecursive(ftp, entry.fullPath)
                } else {
                    if (!ftp.deleteFile(entry.fullPath)) {
                        throw IllegalStateException("Delete failed: ${ftp.replyString?.trim().orEmpty()}")
                    }
                }
            }
        }
    }

    private fun deleteDirectoryRecursive(ftp: FTPClient, dirPath: String) {
        val children = ftp.listFiles(dirPath) ?: emptyArray()
        for (child in children) {
            if (child == null || child.name == "." || child.name == "..") continue
            val childPath = joinRemotePath(dirPath, child.name)
            if (child.isDirectory) {
                deleteDirectoryRecursive(ftp, childPath)
            } else {
                ftp.deleteFile(childPath)
            }
        }
        if (!ftp.removeDirectory(dirPath)) {
            throw IllegalStateException("Could not delete folder: ${ftp.replyString?.trim().orEmpty()}")
        }
    }

    private fun ensureConnected(): FTPClient {
        val current = client
        if (current != null && current.isConnected && runCatching { current.sendNoOp() }.getOrDefault(false)) {
            return current
        }
        val profile = activeProfile ?: throw IllegalStateException("Not connected to any FTP server")
        disconnectInternal()
        val ftp = when (profile.protocol) {
            FtpProtocolMode.FTP -> FTPClient()
            FtpProtocolMode.FTPS_EXPLICIT -> FTPSClient(false).apply {
                trustManager = TrustManagerUtils.getAcceptAllTrustManager()
            }
            FtpProtocolMode.FTPS_IMPLICIT -> FTPSClient(true).apply {
                trustManager = TrustManagerUtils.getAcceptAllTrustManager()
            }
        }
        ftp.controlEncoding = "UTF-8"
        ftp.connectTimeout = 10_000
        ftp.defaultTimeout = 15_000
        ftp.connect(profile.host.trim(), profile.port)
        if (ftp is FTPSClient) {
            runCatching {
                ftp.execPBSZ(0)
                ftp.execPROT("P")
            }
        }
        val user = if (profile.anonymous) "anonymous" else profile.username.ifBlank { "anonymous" }
        val pass = if (profile.anonymous) "folio@local" else profile.password
        if (!ftp.login(user, pass)) {
            runCatching { ftp.disconnect() }
            throw IllegalStateException("FTP reconnect failed")
        }
        ftp.setFileType(FTP.BINARY_FILE_TYPE)
        if (profile.passiveMode) ftp.enterLocalPassiveMode() else ftp.enterLocalActiveMode()
        client = ftp
        activeProfile = profile
        return ftp
    }

    companion object {
        fun normalizeRemotePath(raw: String): String {
            val trimmed = raw.trim().replace('\\', '/')
            if (trimmed.isEmpty() || trimmed == "/") return "/"
            val cleaned = "/" + trimmed.trim('/')
            return cleaned
        }

        fun joinRemotePath(parent: String, child: String): String {
            val base = normalizeRemotePath(parent)
            val name = child.trim().trim('/')
            return if (base == "/") "/$name" else "$base/$name"
        }
    }
}
