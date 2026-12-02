package com.example.network

import com.example.model.FileType
import com.example.model.classifyExtension
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.EnumSet
import java.util.Locale
import java.util.concurrent.TimeUnit

class SmbClientManager {
    private val mutex = Mutex()
    private var smbClient: SMBClient? = null
    private var connection: Connection? = null
    private var session: Session? = null
    private var diskShare: DiskShare? = null
    private var activeProfile: SmbServerProfile? = null

    suspend fun connect(profile: SmbServerProfile): Result<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            disconnectInternal()
            runCatching {
                require(profile.host.isNotBlank()) { "Host / IP address is required" }
                require(profile.shareName.isNotBlank()) { "Share name is required (e.g. Users, Public, Media)" }

                val config = SmbConfig.builder()
                    .withTimeout(12, TimeUnit.SECONDS)
                    .withSoTimeout(15, TimeUnit.SECONDS)
                    .build()
                val client = SMBClient(config)
                val conn = client.connect(profile.host.trim(), profile.port.coerceIn(1, 65535))
                val auth = when {
                    profile.guest -> AuthenticationContext.guest()
                    profile.username.isBlank() -> AuthenticationContext.anonymous()
                    else -> AuthenticationContext(
                        profile.username.trim(),
                        profile.password.toCharArray(),
                        profile.domain.trim().ifBlank { null },
                    )
                }
                val sess = conn.authenticate(auth)
                val share = sess.connectShare(profile.shareName.trim()) as? DiskShare
                    ?: throw IllegalStateException("\"${profile.shareName}\" is not a file share")

                smbClient = client
                connection = conn
                session = sess
                diskShare = share
                activeProfile = profile

                normalizeSmbPath(profile.initialPath)
            }.onFailure {
                disconnectInternal()
            }
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        mutex.withLock {
            disconnectInternal()
        }
    }

    private fun disconnectInternal() {
        runCatching { diskShare?.close() }
        runCatching { session?.close() }
        runCatching { connection?.close() }
        runCatching { smbClient?.close() }
        diskShare = null
        session = null
        connection = null
        smbClient = null
        activeProfile = null
    }

    suspend fun listDirectory(path: String): Result<Pair<String, List<RemoteFileEntry>>> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val share = diskShare ?: throw IllegalStateException("Not connected to any SMB share")
                val normalized = normalizeSmbPath(path)
                val list = share.list(normalized)
                val entries = list
                    .filter { info -> info.fileName != "." && info.fileName != ".." }
                    .map { info ->
                        val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                        val childPath = if (normalized.isEmpty()) info.fileName else "$normalized\\${info.fileName}"
                        val ext = if (isDir) "" else info.fileName.substringAfterLast('.', "")
                        RemoteFileEntry(
                            name = info.fileName,
                            fullPath = childPath,
                            isDirectory = isDir,
                            sizeBytes = if (isDir) 0L else info.endOfFile.coerceAtLeast(0L),
                            lastModified = info.lastWriteTime?.toEpochMillis() ?: 0L,
                            type = if (isDir) FileType.FOLDER else classifyExtension(ext),
                        )
                    }
                    .sortedWith(compareBy<RemoteFileEntry> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
                normalized to entries
            }
        }
    }

    suspend fun downloadFile(remotePath: String, destinationFile: File): Result<File> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val share = diskShare ?: throw IllegalStateException("Not connected to any SMB share")
                destinationFile.parentFile?.mkdirs()
                share.openFile(
                    remotePath,
                    EnumSet.of(AccessMask.GENERIC_READ),
                    null,
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_OPEN,
                    null,
                ).use { smbFile ->
                    smbFile.inputStream.use { input ->
                        FileOutputStream(destinationFile).use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                        }
                    }
                }
                destinationFile
            }
        }
    }

    suspend fun uploadStream(remoteDirPath: String, fileName: String, input: InputStream): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val share = diskShare ?: throw IllegalStateException("Not connected to any SMB share")
                val targetPath = joinSmbPath(remoteDirPath, fileName)
                share.openFile(
                    targetPath,
                    EnumSet.of(AccessMask.GENERIC_WRITE, AccessMask.DELETE),
                    EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_OVERWRITE_IF,
                    null,
                ).use { smbFile ->
                    input.use { src ->
                        smbFile.outputStream.use { dst ->
                            src.copyTo(dst, bufferSize = 64 * 1024)
                        }
                    }
                }
                Unit
            }
        }
    }

    suspend fun createDirectory(parentPath: String, folderName: String): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val share = diskShare ?: throw IllegalStateException("Not connected to any SMB share")
                val targetPath = joinSmbPath(parentPath, folderName.trim())
                share.mkdir(targetPath)
            }
        }
    }

    suspend fun renameEntry(entry: RemoteFileEntry, newName: String): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val share = diskShare ?: throw IllegalStateException("Not connected to any SMB share")
                val parent = entry.fullPath.substringBeforeLast('\\', "")
                val targetPath = joinSmbPath(parent, newName.trim())
                if (entry.isDirectory) {
                    share.openDirectory(
                        entry.fullPath,
                        EnumSet.of(AccessMask.DELETE, AccessMask.GENERIC_WRITE),
                        null,
                        SMB2ShareAccess.ALL,
                        SMB2CreateDisposition.FILE_OPEN,
                        null,
                    ).use { dir ->
                        dir.rename(targetPath, false)
                    }
                } else {
                    share.openFile(
                        entry.fullPath,
                        EnumSet.of(AccessMask.DELETE, AccessMask.GENERIC_WRITE),
                        null,
                        SMB2ShareAccess.ALL,
                        SMB2CreateDisposition.FILE_OPEN,
                        null,
                    ).use { file ->
                        file.rename(targetPath, false)
                    }
                }
            }
        }
    }

    suspend fun deleteEntry(entry: RemoteFileEntry): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val share = diskShare ?: throw IllegalStateException("Not connected to any SMB share")
                if (entry.isDirectory) {
                    share.rmdir(entry.fullPath, true)
                } else {
                    share.rm(entry.fullPath)
                }
            }
        }
    }

    companion object {
        fun normalizeSmbPath(raw: String): String {
            return raw.trim()
                .replace('/', '\\')
                .trim('\\')
        }

        fun joinSmbPath(parent: String, child: String): String {
            val base = normalizeSmbPath(parent)
            val name = child.trim().trim('\\', '/')
            return if (base.isEmpty()) name else "$base\\$name"
        }

        /**
         * Scans the local /24 Wi-Fi subnet for live Microsoft Network (SMB port 445)
         * and FTP (port 21) hosts using bounded parallel TCP probes.
         */
        suspend fun scanLanForServers(
            localIp: String?,
            onHostFound: (DiscoveredLanHost) -> Unit,
        ): List<DiscoveredLanHost> = withContext(Dispatchers.IO) {
            val ip = localIp ?: LocalWifiHttpServer.detectLocalWifiIpv4() ?: return@withContext emptyList()
            val parts = ip.split('.')
            if (parts.size != 4) return@withContext emptyList()
            val prefix = "${parts[0]}.${parts[1]}.${parts[2]}"
            val selfLastOctet = parts[3].toIntOrNull() ?: -1

            val semaphore = Semaphore(36)
            val found = mutableListOf<DiscoveredLanHost>()
            val listLock = Mutex()

            coroutineScope {
                (1..254)
                    .filter { it != selfLastOctet }
                    .map { octet ->
                        async {
                            semaphore.withPermit {
                                val targetIp = "$prefix.$octet"
                                val startNs = System.nanoTime()
                                val smbOpen = probeTcpPort(targetIp, 445, timeoutMs = 240)
                                val ftpOpen = probeTcpPort(targetIp, 21, timeoutMs = 180)
                                if (smbOpen || ftpOpen) {
                                    val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                                    val hostName = runCatching {
                                        val resolved = InetAddress.getByName(targetIp).canonicalHostName
                                        if (resolved == targetIp) "LAN Device ($octet)" else resolved.substringBefore('.')
                                    }.getOrDefault("LAN Device ($octet)")
                                    val host = DiscoveredLanHost(
                                        ipAddress = targetIp,
                                        hostName = hostName,
                                        smbOpen = smbOpen,
                                        ftpOpen = ftpOpen,
                                        latencyMs = elapsedMs,
                                    )
                                    listLock.withLock { found.add(host) }
                                    onHostFound(host)
                                }
                            }
                        }
                    }
                    .awaitAll()
            }

            found.sortedBy { it.ipAddress.substringAfterLast('.').toIntOrNull() ?: 0 }
        }

        private fun probeTcpPort(ip: String, port: Int, timeoutMs: Int): Boolean {
            return runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(ip, port), timeoutMs)
                    true
                }
            }.getOrDefault(false)
        }
    }
}
