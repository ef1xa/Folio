package com.example.network

import com.example.model.FileType
import com.example.model.classifyExtension
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
                    .withSecurityProvider(BCSecurityProvider())
                    .withMultiProtocolNegotiate(true)
                    .withTimeout(12, TimeUnit.SECONDS)
                    .withSoTimeout(15, TimeUnit.SECONDS)
                    .build()
                val client = SMBClient(config)
                val conn = client.connect(profile.host.trim(), profile.port.coerceIn(1, 65535))
                val primaryAuth = buildAuthContext(profile)
                val sess = try {
                    conn.authenticate(primaryAuth)
                } catch (primaryErr: Throwable) {
                    val fallbackAuth = buildFallbackAuthContext(profile, primaryAuth, primaryErr)
                    if (fallbackAuth != null) {
                        conn.authenticate(fallbackAuth)
                    } else {
                        throw primaryErr
                    }
                }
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

    suspend fun downloadFile(
        remotePath: String,
        destinationFile: File,
        onBytesProgress: ((Long) -> Unit)? = null,
    ): Result<File> = withContext(Dispatchers.IO) {
        val ctx = currentCoroutineContext()
        mutex.withLock {
            try {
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
                            val buffer = ByteArray(64 * 1024)
                            var total = 0L
                            while (true) {
                                ctx.ensureActive()
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                total += read
                                onBytesProgress?.invoke(total)
                            }
                        }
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
                            val buffer = ByteArray(64 * 1024)
                            var total = 0L
                            while (true) {
                                ctx.ensureActive()
                                val read = src.read(buffer)
                                if (read <= 0) break
                                dst.write(buffer, 0, read)
                                total += read
                                onBytesProgress?.invoke(total)
                            }
                        }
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
        internal fun buildAuthContext(profile: SmbServerProfile): AuthenticationContext {
            if (profile.guest) return AuthenticationContext.guest()
            val rawUser = profile.username.trim()
            if (rawUser.isBlank()) return AuthenticationContext.anonymous()

            val explicitDomain = profile.domain.trim()
            val (parsedUser, parsedDomain) = if (rawUser.contains('\\')) {
                val dom = rawUser.substringBefore('\\').trim()
                val usr = rawUser.substringAfter('\\').trim()
                usr to explicitDomain.ifBlank { dom }
            } else if (rawUser.contains('@')) {
                // Microsoft Account / UPN logins fail if domain is set to WORKGROUP.
                val dom = if (explicitDomain.equals("WORKGROUP", ignoreCase = true)) "" else explicitDomain
                rawUser to dom
            } else {
                rawUser to explicitDomain
            }

            return AuthenticationContext(
                parsedUser,
                profile.password.toCharArray(),
                parsedDomain,
            )
        }

        private fun buildFallbackAuthContext(
            profile: SmbServerProfile,
            primary: AuthenticationContext,
            err: Throwable,
        ): AuthenticationContext? {
            if (profile.guest || primary.username.isNullOrBlank()) return null
            val raw = generateSequence(err) { it.cause }
                .mapNotNull { it.message }
                .joinToString(" | ")
                .lowercase(Locale.ROOT)
            // Only attempt a single domain normalization retry on STATUS_LOGON_FAILURE (never on lockout 0xc0000234).
            val isLogonFailure = "0xc000006d" in raw || "status_logon_failure" in raw
            if (!isLogonFailure) return null

            val user = primary.username
            val dom = primary.domain.orEmpty()
            return when {
                user.contains('@') && dom.isBlank() ->
                    AuthenticationContext(user, profile.password.toCharArray(), "MicrosoftAccount")
                user.contains('@') && dom.equals("MicrosoftAccount", ignoreCase = true) ->
                    AuthenticationContext(user, profile.password.toCharArray(), "")
                !user.contains('@') && dom.equals("WORKGROUP", ignoreCase = true) ->
                    AuthenticationContext(user, profile.password.toCharArray(), "")
                else -> null
            }
        }

        fun formatSmbError(err: Throwable, profile: SmbServerProfile? = null): String {
            val raw = generateSequence(err) { it.cause }
                .mapNotNull { it.message }
                .joinToString(" | ")
            val lower = raw.lowercase(Locale.ROOT)
            val shareHint = profile?.shareName?.takeIf { it.isNotBlank() }?.let { "\"$it\"" } ?: "the share"
            return when {
                "0xc0000234" in lower || "status_account_locked_out" in lower ->
                    "Windows account is temporarily locked after too many failed sign-ins (0xc0000234). Wait ~10 minutes, then sign in with your full Microsoft Account email & account password (not your PIN), or a local Windows account."
                "0xc000006d" in lower || "status_logon_failure" in lower ->
                    "Windows rejected the credentials (STATUS_LOGON_FAILURE / 0xc000006d). For a Windows Microsoft Account, use your full email address and Microsoft account password — not your Windows Hello PIN or 5-letter C:\\Users folder name — and leave Domain blank."
                "0xc00000cc" in lower || "status_bad_network_name" in lower ->
                    "Share $shareHint was not found on ${profile?.host ?: "the host"} (STATUS_BAD_NETWORK_NAME). Verify the exact share name in Windows folder Sharing settings."
                "0xc0000022" in lower || "status_access_denied" in lower ->
                    "Access denied to $shareHint (STATUS_ACCESS_DENIED). Make sure your Windows user has Read/Change permissions in both the Sharing and Security tabs."
                "0xc0000072" in lower || "status_account_disabled" in lower ->
                    "This Windows account is disabled (0xc0000072). Enable the account on Windows or use another user."
                "0xc0000071" in lower || "0xc0000224" in lower || "password_expired" in lower ->
                    "Windows requires a password update for this account before SMB sign-in (0xc0000071)."
                "0xc000015b" in lower || "logon_type_not_granted" in lower ->
                    "This user is not allowed to sign in over the network (0xc000015b). Check Windows local security policy or share permissions."
                else -> err.message ?: "SMB connection failed"
            }
        }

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

            val semaphore = Semaphore(48)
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
                                val smbOpen = probeTcpPort(targetIp, 445, timeoutMs = 480)
                                val ftpOpen = probeTcpPort(targetIp, 21, timeoutMs = 260)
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
