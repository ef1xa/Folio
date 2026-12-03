package com.example.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.system.Os
import android.system.OsConstants
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Low-level Android/Linux direct I/O, page-alignment, page-cache eviction, and SAF cold-file
 * discovery helpers used by [StorageSpeedTestEngine] to eliminate RAM page-cache inflation.
 */
internal object StorageDirectIoHelper {

    private const val POSIX_FADV_DONTNEED = 4
    private const val F_GETFL = 3
    private const val F_SETFL = 4
    private const val MIN_COLD_FILE_BYTES = 2L * 1024L * 1024L // 2 MB minimum per cold file
    private const val MAX_COLD_SCAN_DIRS = 64
    private const val MAX_COLD_SCAN_DEPTH = 3

    // Tracks SAF URIs already read in this process so we never treat a now-warmed file as cold
    private val warmedSafUris = ConcurrentHashMap.newKeySet<String>()

    /**
     * Exact kernel ABI value for O_DIRECT:
     *  - ARM / ARM64: O_DIRECTORY == 0x4000, O_DIRECT == 0200000 (octal) == 0x10000
     *  - x86 / x86_64 / RISC-V: O_DIRECTORY == 0x10000, O_DIRECT == 0040000 (octal) == 0x4000
     */
    fun linuxODirectFlag(): Int {
        runCatching {
            val direct = OsConstants::class.java.getField("O_DIRECT").getInt(null)
            if (direct != 0) return direct
        }
        runCatching {
            val directory = OsConstants::class.java.getField("O_DIRECTORY").getInt(null)
            if (directory == 0x4000) return 0x10000
            if (directory == 0x10000) return 0x4000
        }
        val arch = (System.getProperty("os.arch") ?: Build.SUPPORTED_ABIS.firstOrNull().orEmpty())
            .lowercase()
        val isArm = arch.contains("aarch64") || arch.contains("arm")
        return if (isArm) 0x10000 else 0x4000
    }

    /**
     * Allocates a native direct ByteBuffer guaranteed to be aligned to the OS page size
     * (4 KB or 16 KB on modern Android 15–17 devices). Required by Linux O_DIRECT so Scudo's
     * 16-byte allocation header does not trigger EINVAL.
     */
    fun allocatePageAlignedDirectBuffer(capacityBytes: Int): ByteBuffer {
        val pageSize = runCatching {
            Os.sysconf(OsConstants._SC_PAGESIZE).toInt()
        }.getOrDefault(4096).coerceIn(4096, 65536)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val allocBytes = maxOf(capacityBytes, pageSize) + (pageSize * 2)
            val raw = ByteBuffer.allocateDirect(allocBytes)
            val aligned = raw.alignedSlice(pageSize)
            aligned.position(0)
            aligned.limit(capacityBytes)
            return aligned.slice()
        }
        return ByteBuffer.allocateDirect(capacityBytes)
    }

    /**
     * Attempts posix_fadvise(fd, 0, 0, POSIX_FADV_DONTNEED) to evict clean pages from the
     * Linux kernel RAM page cache before benchmarking reads.
     */
    fun tryEvictPageCache(fd: FileDescriptor): Boolean {
        // 1. Try android.system.Os.posix_fadvise if exposed
        val viaOs = runCatching {
            val method = Os::class.java.getMethod(
                "posix_fadvise",
                FileDescriptor::class.java,
                Long::class.javaPrimitiveType,
                Long::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            method.invoke(null, fd, 0L, 0L, POSIX_FADV_DONTNEED)
            true
        }.getOrDefault(false)
        if (viaOs) return true

        // 2. Try libcore.io.Libcore.os.posix_fadvise if accessible
        return runCatching {
            val libcoreClass = Class.forName("libcore.io.Libcore")
            val osField = libcoreClass.getField("os")
            val osInstance = osField.get(null) ?: return false
            val method = osInstance.javaClass.getMethod(
                "posix_fadvise",
                FileDescriptor::class.java,
                Long::class.javaPrimitiveType,
                Long::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            method.invoke(osInstance, fd, 0L, 0L, POSIX_FADV_DONTNEED)
            true
        }.getOrDefault(false)
    }

    /**
     * Attempts fcntl(fd, F_SETFL, currentFlags | O_DIRECT) and verifies the flag took effect.
     */
    fun tryEnableODirectOnFd(fd: FileDescriptor): Boolean {
        val directFlag = linuxODirectFlag()
        return runCatching {
            val fcntlInt = Os::class.java.getMethod(
                "fcntlInt",
                FileDescriptor::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            val currentFlags = (fcntlInt.invoke(null, fd, F_GETFL, 0) as? Int) ?: return false
            fcntlInt.invoke(null, fd, F_SETFL, currentFlags or directFlag)
            val verifiedFlags = (fcntlInt.invoke(null, fd, F_GETFL, 0) as? Int) ?: return false
            (verifiedFlags and directFlag) != 0
        }.getOrDefault(false)
    }

    data class DirectFdHandle(
        val fd: FileDescriptor,
        val mustClose: Boolean,
        val method: String,
        val resolvedPath: String?,
    ) {
        fun closeQuietly() {
            if (mustClose) {
                runCatching { Os.close(fd) }
            }
        }
    }

    data class DirectFdAttempt(
        val handle: DirectFdHandle?,
        val resolvedPath: String?,
        val failureReason: String?,
    )

    /**
     * Attempts to obtain an O_DIRECT FileDescriptor backed by an already-open SAF ParcelFileDescriptor.
     */
    fun tryOpenDirectFromParcelFd(
        pfd: ParcelFileDescriptor,
        openAccessMode: Int,
    ): DirectFdAttempt {
        val directFlag = linuxODirectFlag()
        val procPath = "/proc/self/fd/${pfd.fd}"
        val resolvedPath = runCatching { Os.readlink(procPath) }.getOrNull()
        val errors = mutableListOf<String>()

        // Strategy 1: Public API Os.open("/proc/self/fd/N", mode | O_DIRECT)
        runCatching {
            val fd = Os.open(procPath, openAccessMode or directFlag, 0)
            return DirectFdAttempt(
                handle = DirectFdHandle(fd = fd, mustClose = true, method = "proc-fd O_DIRECT", resolvedPath = resolvedPath),
                resolvedPath = resolvedPath,
                failureReason = null,
            )
        }.onFailure { err ->
            errors.add("proc-fd:${err.message ?: err.javaClass.simpleName}")
        }

        // Strategy 2: Open resolved underlying filesystem path directly if SELinux allows
        if (!resolvedPath.isNullOrBlank() &&
            resolvedPath.startsWith("/") &&
            !resolvedPath.startsWith("/proc/") &&
            !resolvedPath.contains("anon_inode")
        ) {
            runCatching {
                val fd = Os.open(resolvedPath, openAccessMode or directFlag, 0)
                return DirectFdAttempt(
                    handle = DirectFdHandle(fd = fd, mustClose = true, method = "path O_DIRECT", resolvedPath = resolvedPath),
                    resolvedPath = resolvedPath,
                    failureReason = null,
                )
            }.onFailure { err ->
                errors.add("path:${err.message ?: err.javaClass.simpleName}")
            }
        }

        // Strategy 3: Set O_DIRECT on the existing delegated FD via fcntl(F_SETFL)
        if (tryEnableODirectOnFd(pfd.fileDescriptor)) {
            return DirectFdAttempt(
                handle = DirectFdHandle(
                    fd = pfd.fileDescriptor,
                    mustClose = false,
                    method = "fcntl O_DIRECT",
                    resolvedPath = resolvedPath,
                ),
                resolvedPath = resolvedPath,
                failureReason = null,
            )
        } else {
            errors.add("fcntl:blocked")
        }

        return DirectFdAttempt(
            handle = null,
            resolvedPath = resolvedPath,
            failureReason = errors.joinToString("; "),
        )
    }

    data class ColdSafFile(
        val uri: Uri,
        val name: String,
        val sizeBytes: Long,
    )

    fun markSafUriWarmed(uri: Uri) {
        warmedSafUris.add(uri.toString())
    }

    /**
     * Discovers existing large cold files on a SAF volume (never written or read in this session)
     * so we can measure genuine hardware USB read speed even if Android blocks O_DIRECT & fadvise on SAF.
     */
    fun findColdSafFiles(
        context: Context,
        treeUri: Uri,
        targetTotalBytes: Long,
    ): List<ColdSafFile> {
        val resolver = context.contentResolver
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )

        val candidates = mutableListOf<ColdSafFile>()
        val queue = ArrayDeque<Pair<String, Int>>()
        queue.add(rootDocId to 0)
        var dirsScanned = 0

        while (queue.isNotEmpty() && dirsScanned < MAX_COLD_SCAN_DIRS) {
            val (dirId, depth) = queue.removeFirst()
            dirsScanned++
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirId)
            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    while (cursor.moveToNext()) {
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                        if (docId.isNullOrBlank()) continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                        if (name.startsWith(".folio_speedtest_") || name.startsWith(".")) continue
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (depth < MAX_COLD_SCAN_DEPTH) {
                                queue.add(docId to (depth + 1))
                            }
                            continue
                        }
                        val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                        if (size >= MIN_COLD_FILE_BYTES) {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            if (docUri.toString() !in warmedSafUris) {
                                candidates.add(ColdSafFile(uri = docUri, name = name, sizeBytes = size))
                            }
                        }
                    }
                }
            }
        }

        if (candidates.isEmpty()) return emptyList()

        // Prefer the largest cold files so sequential streaming reflects sustained USB throughput
        candidates.sortByDescending { it.sizeBytes }
        val selected = mutableListOf<ColdSafFile>()
        var accumulated = 0L
        for (file in candidates) {
            selected.add(file)
            accumulated += file.sizeBytes
            if (accumulated >= targetTotalBytes) break
        }
        return selected
    }
}
