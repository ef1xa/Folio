package com.example.data

import android.content.Context
import android.os.StatFs
import com.example.model.BreadcrumbSegment
import com.example.model.ConflictResolution
import com.example.model.FileItem
import com.example.model.ROOT_DRIVE_ID
import com.example.model.SortOption
import com.example.model.StorageDrive
import com.example.model.TransferConflict
import com.example.model.TransferProgressState
import com.example.model.TransferResultSummary
import com.example.model.classifyFileType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

enum class RootAvailability {
    UNKNOWN,
    GRANTED,
    DENIED,
    NOT_ROOTED,
}

data class RootStatus(
    val availability: RootAvailability = RootAvailability.UNKNOWN,
    val suBinaryPath: String? = null,
    val suVersion: String? = null,
    val managerName: String? = null,
    val uid: Int? = null,
    val errorMessage: String? = null,
) {
    val isGranted: Boolean get() = availability == RootAvailability.GRANTED
}

data class RootMountInfo(
    val mountPoint: String,
    val device: String,
    val fsType: String,
    val isReadWrite: Boolean,
)

data class RootFilePermissions(
    val octal: String,
    val owner: String,
    val group: String,
    val seLinuxContext: String? = null,
    val rawMode: String = "",
)

data class RootExecResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean = false,
) {
    val isSuccess: Boolean get() = exitCode == 0 && !timedOut
}

/**
 * High-performance Android superuser (`su`) shell engine compatible with Magisk, KernelSU,
 * APatch, and SuperSU.
 *
 * Uses a persistent interactive `su` session (eliminating per-command process spawn overhead),
 * single-process batched `find | xargs stat` directory sweeps (eliminating per-file forks),
 * and cached `/proc/mounts` lookups.
 */
class RootShellManager(private val context: Context) {

    @Volatile
    private var resolvedSuBinary: String? = null

    @Volatile
    private var supportsMountMaster: Boolean? = null

    private val shellMutex = Mutex()
    private val commandSeq = AtomicLong(1L)
    private var shellProcess: Process? = null
    private var shellStdin: BufferedWriter? = null
    private var shellStdout: BufferedReader? = null
    private var shellStderr: BufferedReader? = null

    @Volatile
    private var cachedMounts: List<RootMountInfo> = emptyList()

    @Volatile
    private var cachedMountsTimestampMs: Long = 0L

    private val rootCacheDir: File
        get() = File(context.cacheDir, "folio_root_cache").apply { mkdirs() }

    private val candidateSuPaths = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/su/bin/su",
        "/magisk/.core/bin/su",
        "/data/adb/ksu/bin/su",
        "/data/adb/ap/bin/su",
        "/data/adb/magisk/su",
        "/vendor/bin/su",
        "/debug_ramdisk/su",
    )

    fun shellQuote(arg: String): String = "'" + arg.replace("'", "'\\''") + "'"

    fun sanitizeName(raw: String): String {
        return raw.trim()
            .replace('/', '_')
            .replace('\\', '_')
            .replace("\u0000", "")
            .trim()
    }

    fun normalizePath(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty() || trimmed == "/") return "/"
        val collapsed = trimmed.replace(Regex("/+"), "/")
        return if (collapsed.length > 1) collapsed.trimEnd('/') else "/"
    }

    fun joinPath(parent: String, child: String): String {
        val cleanParent = normalizePath(parent)
        val cleanChild = child.trimStart('/')
        return if (cleanParent == "/") "/$cleanChild" else "$cleanParent/$cleanChild"
    }

    fun parentPath(path: String): String? {
        val norm = normalizePath(path)
        if (norm == "/") return null
        val idx = norm.lastIndexOf('/')
        return if (idx <= 0) "/" else norm.substring(0, idx)
    }

    fun close() {
        destroyShellUnlocked()
    }

    private fun destroyShellUnlocked() {
        runCatching { shellStdin?.close() }
        runCatching { shellStdout?.close() }
        runCatching { shellStderr?.close() }
        runCatching { shellProcess?.destroyForcibly() }
        shellStdin = null
        shellStdout = null
        shellStderr = null
        shellProcess = null
    }

    private fun findSuBinary(): String? {
        resolvedSuBinary?.let { cached ->
            if (cached == "su" || File(cached).exists()) return cached
        }
        for (candidate in candidateSuPaths) {
            if (runCatching { File(candidate).exists() }.getOrDefault(false)) {
                resolvedSuBinary = candidate
                return candidate
            }
        }
        val fromPath = runCatching {
            val proc = ProcessBuilder("sh", "-c", "command -v su || which su")
                .redirectErrorStream(false)
                .start()
            val finished = proc.waitFor(2, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                null
            } else {
                proc.inputStream.bufferedReader().readText().trim().lineSequence().firstOrNull()?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
        if (!fromPath.isNullOrBlank()) {
            resolvedSuBinary = fromPath
            return fromPath
        }
        return null
    }

    private fun startPersistentShellUnlocked(): Boolean {
        val existing = shellProcess
        if (existing != null && existing.isAlive && shellStdin != null && shellStdout != null && shellStderr != null) {
            return true
        }
        destroyShellUnlocked()

        val suBin = findSuBinary() ?: "su"
        val attempts: List<Pair<List<String>, Boolean>> = when (supportsMountMaster) {
            true -> listOf(listOf(suBin, "-mm") to true)
            false -> listOf(listOf(suBin) to false)
            null -> listOf(listOf(suBin, "-mm") to true, listOf(suBin) to false)
        }

        for ((cmd, isMm) in attempts) {
            val proc = runCatching {
                ProcessBuilder(cmd)
                    .redirectErrorStream(false)
                    .start()
            }.getOrNull() ?: continue

            val stdin = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))
            val stdout = BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8), 32 * 1024)
            val stderr = BufferedReader(InputStreamReader(proc.errorStream, Charsets.UTF_8), 8 * 1024)

            val probeToken = "__FOLIO_READY_${commandSeq.incrementAndGet()}__"
            val probeOk = runCatching {
                stdin.write("id; printf '\\n$probeToken\\n'; printf '\\n$probeToken\\n' >&2\n")
                stdin.flush()
                val errDrain = Thread {
                    runCatching {
                        while (true) {
                            val line = stderr.readLine() ?: break
                            if (line == probeToken) break
                        }
                    }
                }
                errDrain.isDaemon = true
                errDrain.start()

                var hasRoot = false
                val deadline = System.currentTimeMillis() + 8_000L
                while (System.currentTimeMillis() < deadline) {
                    val line = stdout.readLine() ?: break
                    if (line == probeToken) break
                    if (line.contains("uid=0")) hasRoot = true
                }
                errDrain.join(400)
                hasRoot && proc.isAlive
            }.getOrDefault(false)

            if (probeOk) {
                supportsMountMaster = isMm
                shellProcess = proc
                shellStdin = stdin
                shellStdout = stdout
                shellStderr = stderr
                return true
            } else {
                runCatching { stdin.close() }
                runCatching { stdout.close() }
                runCatching { stderr.close() }
                runCatching { proc.destroyForcibly() }
            }
        }
        return false
    }

    private suspend fun execInPersistentShell(script: String, timeoutSec: Long): RootExecResult? {
        return shellMutex.withLock {
            if (!startPersistentShellUnlocked()) {
                return@withLock null
            }
            val stdin = shellStdin ?: return@withLock null
            val stdout = shellStdout ?: return@withLock null
            val stderr = shellStderr ?: return@withLock null
            val token = "__FOLIO_END_${commandSeq.incrementAndGet()}_${System.nanoTime()}__"

            val payload = buildString(script.length + 160) {
                append("(\n")
                append(script)
                append("\n)\n")
                append("__folio_rc=$?\n")
                append("printf '\\n")
                append(token)
                append(":%d\\n' \"${'$'}__folio_rc\"\n")
                append("printf '\\n")
                append(token)
                append("\\n' >&2\n")
            }

            try {
                stdin.write(payload)
                stdin.flush()
            } catch (_: Exception) {
                destroyShellUnlocked()
                return@withLock null
            }

            val result = withTimeoutOrNull(timeoutSec * 1000L) {
                coroutineScope {
                    val errJob = async(Dispatchers.IO) {
                        val sb = StringBuilder()
                        while (true) {
                            val line = stderr.readLine() ?: break
                            if (line == token) break
                            if (sb.isNotEmpty()) sb.append('\n')
                            sb.append(line)
                        }
                        sb.toString()
                    }
                    val outJob = async(Dispatchers.IO) {
                        val sb = StringBuilder()
                        var exitCode = -1
                        while (true) {
                            val line = stdout.readLine() ?: break
                            if (line.startsWith("$token:")) {
                                exitCode = line.substringAfter("$token:").trim().toIntOrNull() ?: 0
                                break
                            }
                            if (sb.isNotEmpty()) sb.append('\n')
                            sb.append(line)
                        }
                        exitCode to sb.toString()
                    }
                    val (exitCode, outText) = outJob.await()
                    val errText = errJob.await()
                    if (exitCode == -1 && shellProcess?.isAlive != true) {
                        destroyShellUnlocked()
                        null
                    } else {
                        RootExecResult(
                            exitCode = if (exitCode == -1) 0 else exitCode,
                            stdout = outText,
                            stderr = errText,
                            timedOut = false,
                        )
                    }
                }
            }

            if (result == null) {
                destroyShellUnlocked()
                RootExecResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = "Root command timed out after ${timeoutSec}s",
                    timedOut = true,
                )
            } else {
                result
            }
        }
    }

    private fun execDirect(command: List<String>, timeoutSec: Long): RootExecResult {
        var process: Process? = null
        return try {
            process = ProcessBuilder(command).start()
            val stdoutBuilder = StringBuilder()
            val stderrBuilder = StringBuilder()

            val outThread = Thread {
                runCatching {
                    process.inputStream.bufferedReader().use { reader ->
                        val buf = CharArray(8192)
                        var n: Int
                        while (reader.read(buf).also { n = it } != -1) {
                            stdoutBuilder.append(buf, 0, n)
                        }
                    }
                }
            }
            val errThread = Thread {
                runCatching {
                    process.errorStream.bufferedReader().use { reader ->
                        val buf = CharArray(4096)
                        var n: Int
                        while (reader.read(buf).also { n = it } != -1) {
                            stderrBuilder.append(buf, 0, n)
                        }
                    }
                }
            }
            outThread.start()
            errThread.start()

            val completed = process.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!completed) {
                process.destroyForcibly()
                outThread.join(300)
                errThread.join(300)
                return RootExecResult(
                    exitCode = -1,
                    stdout = stdoutBuilder.toString(),
                    stderr = "Root command timed out after ${timeoutSec}s",
                    timedOut = true,
                )
            }
            outThread.join(1500)
            errThread.join(1500)
            RootExecResult(
                exitCode = process.exitValue(),
                stdout = stdoutBuilder.toString(),
                stderr = stderrBuilder.toString(),
                timedOut = false,
            )
        } catch (e: Exception) {
            process?.destroyForcibly()
            RootExecResult(
                exitCode = -1,
                stdout = "",
                stderr = e.message ?: "Failed to execute su",
            )
        }
    }

    suspend fun runSu(script: String, timeoutSec: Long = 15L): RootExecResult = withContext(Dispatchers.IO) {
        // Fast path: reuse persistent interactive su shell (~2-15ms, zero process spawn overhead)
        val persistentResult = execInPersistentShell(script, timeoutSec)
        if (persistentResult != null && !persistentResult.timedOut) {
            return@withContext persistentResult
        }

        // Fallback: one-shot su execution
        val suBin = findSuBinary() ?: "su"
        val useMm = supportsMountMaster
        if (useMm == true) {
            return@withContext execDirect(listOf(suBin, "-mm", "-c", script), timeoutSec)
        }
        if (useMm == false) {
            return@withContext execDirect(listOf(suBin, "-c", script), timeoutSec)
        }
        val mmResult = execDirect(listOf(suBin, "-mm", "-c", script), timeoutSec)
        if (mmResult.isSuccess) {
            supportsMountMaster = true
            return@withContext mmResult
        }
        val plainResult = execDirect(listOf(suBin, "-c", script), timeoutSec)
        if (plainResult.isSuccess) {
            supportsMountMaster = false
        }
        plainResult
    }

    suspend fun checkRootStatus(): RootStatus = withContext(Dispatchers.IO) {
        shellMutex.withLock {
            destroyShellUnlocked()
            supportsMountMaster = null
        }
        val foundBin = findSuBinary()
        val suCmd = foundBin ?: "su"

        val probeScript = "id; echo '---VER---'; su -v 2>/dev/null || su -V 2>/dev/null || true"
        var res = execDirect(listOf(suCmd, "-mm", "-c", probeScript), timeoutSec = 14L)
        if (res.isSuccess && res.stdout.contains("uid=0")) {
            supportsMountMaster = true
        } else {
            val fallback = execDirect(listOf(suCmd, "-c", probeScript), timeoutSec = 14L)
            if (fallback.isSuccess && fallback.stdout.contains("uid=0")) {
                supportsMountMaster = false
                res = fallback
            } else if (!fallback.timedOut && fallback.stderr.isNotBlank()) {
                res = fallback
            }
        }

        if (res.isSuccess && res.stdout.contains("uid=0")) {
            val parts = res.stdout.split("---VER---")
            val versionLine = parts.getOrNull(1)?.trim()?.lineSequence()?.firstOrNull()?.takeIf { it.isNotBlank() }
            val manager = detectManagerName(versionLine, foundBin)
            // Warm up persistent shell right away so the first folder open is instant
            shellMutex.withLock { startPersistentShellUnlocked() }
            return@withContext RootStatus(
                availability = RootAvailability.GRANTED,
                suBinaryPath = foundBin ?: "su",
                suVersion = versionLine,
                managerName = manager,
                uid = 0,
            )
        }

        val errText = res.stderr.trim()
        val missingBinary = foundBin == null && (
            errText.contains("No such file", ignoreCase = true) ||
                errText.contains("error=2", ignoreCase = true) ||
                errText.contains("not found", ignoreCase = true) ||
                errText.contains("Cannot run program", ignoreCase = true)
            )
        if (missingBinary) {
            return@withContext RootStatus(
                availability = RootAvailability.NOT_ROOTED,
                suBinaryPath = null,
                errorMessage = "No su binary detected on this device. Install Magisk, KernelSU, or APatch to use Root Explorer.",
            )
        }

        RootStatus(
            availability = RootAvailability.DENIED,
            suBinaryPath = foundBin,
            errorMessage = when {
                res.timedOut -> "Superuser prompt timed out. Grant root access to Folio in your root manager and retry."
                errText.isNotBlank() -> "Root access denied: $errText"
                else -> "Root permission was denied by the superuser manager."
            },
        )
    }

    private fun detectManagerName(versionLine: String?, suPath: String?): String {
        val combined = "${versionLine.orEmpty()} ${suPath.orEmpty()}".lowercase(Locale.ROOT)
        return when {
            "magisk" in combined -> "Magisk"
            "kernelsu" in combined || "ksu" in combined -> "KernelSU"
            "apatch" in combined || "/ap/" in combined -> "APatch"
            "supersu" in combined -> "SuperSU"
            else -> "Superuser"
        }
    }

    fun buildRootDrive(): StorageDrive {
        val (total, free) = runCatching {
            val stat = StatFs("/")
            stat.totalBytes to stat.availableBytes
        }.getOrDefault(0L to 0L)
        return StorageDrive(
            id = ROOT_DRIVE_ID,
            label = "Root (/)",
            rootPath = "/",
            isInternal = false,
            isRemovable = false,
            isMounted = true,
            totalBytes = total,
            freeBytes = free,
            stateLabel = "Superuser",
            isRoot = true,
        )
    }

    fun buildBreadcrumbs(dirPath: String): List<BreadcrumbSegment> {
        val norm = normalizePath(dirPath)
        val segments = mutableListOf(
            BreadcrumbSegment(name = "/", path = "/", isRoot = true)
        )
        if (norm == "/") return segments
        var acc = ""
        norm.trimStart('/').split('/').filter { it.isNotBlank() }.forEach { part ->
            acc = "$acc/$part"
            segments.add(BreadcrumbSegment(name = part, path = acc, isRoot = false))
        }
        return segments
    }

    /**
     * Resolves [preferredPath] to the nearest existing root directory (walking up to `/`).
     */
    suspend fun resolveExistingDirectory(preferredPath: String): String = withContext(Dispatchers.IO) {
        val norm = normalizePath(preferredPath)
        if (norm == "/") return@withContext "/"
        val qPath = shellQuote(norm)
        val script = """
            p=$qPath
            while [ -n "${'$'}p" ] && [ "${'$'}p" != "/" ]; do
                if [ -d "${'$'}p" ]; then
                    printf '%s\n' "${'$'}p"
                    exit 0
                fi
                p=${'$'}{p%/*}
                [ -z "${'$'}p" ] && p="/"
            done
            printf '/\n'
        """.trimIndent()
        val res = runSu(script, timeoutSec = 8L)
        val resolved = res.stdout.lineSequence().firstOrNull { it.startsWith("/") }?.trim()
        if (!resolved.isNullOrBlank()) normalizePath(resolved) else "/"
    }

    /**
     * Lists a directory as root using a single batched `find | xargs stat` C-process sweep
     * inside the persistent `su` shell (zero per-file forks). Symlinks are resolved in a
     * lightweight secondary pass touching only symlink entries.
     */
    suspend fun listDirectory(
        dirPath: String,
        sortOption: SortOption,
        showHiddenFiles: Boolean = true,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val normDir = normalizePath(dirPath)
        val qDir = shellQuote(normDir)

        val script = """
            D=$qDir
            if [ ! -d "${'$'}D" ]; then exit 2; fi
            cd "${'$'}D" 2>/dev/null || exit 3
            find . -maxdepth 1 -mindepth 1 -print0 2>/dev/null | xargs -0 stat -c '%F|%A|%U|%G|%s|%Y|%n' 2>/dev/null
            printf '%s\n' '---FOLIO_LINKS---'
            find . -maxdepth 1 -mindepth 1 -type l 2>/dev/null | while IFS= read -r l; do
                if [ -d "${'$'}l" ]; then isd=1; else isd=0; fi
                tgt=${'$'}(readlink "${'$'}l" 2>/dev/null || true)
                printf '%s\t%s\t%s\n' "${'$'}isd" "${'$'}tgt" "${'$'}l"
            done
        """.trimIndent()

        val result = runSu(script, timeoutSec = 20L)
        if (!result.isSuccess && result.stdout.isBlank()) {
            return@withContext emptyList()
        }

        val statLines = mutableListOf<String>()
        val linkInfoByName = HashMap<String, Pair<Boolean, String?>>()
        var inLinksSection = false

        for (line in result.stdout.lineSequence()) {
            if (line == "---FOLIO_LINKS---") {
                inLinksSection = true
                continue
            }
            if (line.isBlank()) continue
            if (inLinksSection) {
                val cols = line.split('\t', limit = 3)
                if (cols.size >= 3) {
                    val isDirTarget = cols[0] == "1"
                    val target = cols[1].takeIf { it.isNotBlank() }
                    val cleanName = cols[2].removePrefix("./")
                    if (cleanName.isNotEmpty()) {
                        linkInfoByName[cleanName] = isDirTarget to target
                    }
                }
            } else {
                statLines.add(line)
            }
        }

        val items = ArrayList<FileItem>(statLines.size)
        for (line in statLines) {
            val cols = line.split('|', limit = 7)
            if (cols.size < 7) continue
            val fileTypeDesc = cols[0]
            val rawMode = cols[1].takeIf { it.isNotBlank() && it != "?" }
            val owner = cols[2].takeIf { it.isNotBlank() && it != "-" }
            val group = cols[3].takeIf { it.isNotBlank() && it != "-" }
            val sizeBytes = cols[4].toLongOrNull() ?: 0L
            val mtimeSec = cols[5].toLongOrNull() ?: 0L
            val name = cols[6].removePrefix("./")
            if (name.isEmpty() || name == "." || name == "..") continue
            if (!showHiddenFiles && name.startsWith(".")) continue

            val isSymlink = rawMode?.startsWith("l") == true || fileTypeDesc.contains("link", ignoreCase = true)
            val linkMeta = if (isSymlink) linkInfoByName[name] else null
            val isDir = when {
                isSymlink -> linkMeta?.first ?: false
                rawMode?.startsWith("d") == true -> true
                fileTypeDesc.contains("directory", ignoreCase = true) -> true
                else -> false
            }
            val symlinkTarget = linkMeta?.second

            val fullPath = joinPath(normDir, name)
            val ownerGroup = if (!owner.isNullOrBlank() && !group.isNullOrBlank()) "$owner:$group" else owner
            items.add(
                FileItem(
                    path = fullPath,
                    relativePath = fullPath.trimStart('/'),
                    name = name,
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else sizeBytes,
                    lastModified = mtimeSec * 1000L,
                    type = classifyFileType(name, isDir),
                    childCount = 0,
                    isRootItem = true,
                    permissions = rawMode,
                    ownerGroup = ownerGroup,
                    symlinkTarget = symlinkTarget,
                )
            )
        }

        // Compatibility fallback if find/xargs -0 wasn't supported on a minimal device
        if (items.isEmpty() && statLines.isEmpty()) {
            val fallbackItems = listDirectoryViaLsFallback(normDir, showHiddenFiles)
            return@withContext sortRootItems(fallbackItems, sortOption)
        }

        sortRootItems(items, sortOption)
    }

    private suspend fun listDirectoryViaLsFallback(
        normDir: String,
        showHiddenFiles: Boolean,
    ): List<FileItem> {
        val qDir = shellQuote(normDir)
        val res = runSu("ls -lA $qDir 2>/dev/null || ls -la $qDir 2>/dev/null", timeoutSec = 15L)
        if (res.stdout.isBlank()) return emptyList()

        val items = mutableListOf<FileItem>()
        for (line in res.stdout.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("total ")) continue
            val parts = trimmed.split(Regex("\\s+"), limit = 8)
            if (parts.size < 8) continue
            val mode = parts[0]
            if (mode.length < 4) continue
            val owner = parts[2]
            val group = parts[3]
            val sizeBytes = parts[4].toLongOrNull() ?: 0L
            val rawNameAndTarget = parts[7]
            val isSymlink = mode.startsWith('l')
            val name: String
            val symlinkTarget: String?
            if (isSymlink && rawNameAndTarget.contains(" -> ")) {
                name = rawNameAndTarget.substringBefore(" -> ")
                symlinkTarget = rawNameAndTarget.substringAfter(" -> ").takeIf { it.isNotBlank() }
            } else {
                name = rawNameAndTarget
                symlinkTarget = null
            }
            if (name.isEmpty() || name == "." || name == "..") continue
            if (!showHiddenFiles && name.startsWith(".")) continue
            val isDir = mode.startsWith('d')
            val fullPath = joinPath(normDir, name)
            items.add(
                FileItem(
                    path = fullPath,
                    relativePath = fullPath.trimStart('/'),
                    name = name,
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else sizeBytes,
                    lastModified = 0L,
                    type = classifyFileType(name, isDir),
                    childCount = 0,
                    isRootItem = true,
                    permissions = mode,
                    ownerGroup = "$owner:$group",
                    symlinkTarget = symlinkTarget,
                )
            )
        }
        return items
    }

    suspend fun searchDirectory(
        baseDir: String,
        query: String,
        sortOption: SortOption,
        showHiddenFiles: Boolean = true,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        val normBase = normalizePath(baseDir)
        val safePattern = trimmed.replace("*", "").replace("?", "")
        val qBase = shellQuote(normBase)
        val qPat = shellQuote("*$safePattern*")
        val script = """
            find $qBase -maxdepth 4 -iname $qPat 2>/dev/null | head -n 150 | tr '\n' '\0' | xargs -0 stat -c '%F|%A|%U|%G|%s|%Y|%n' 2>/dev/null
        """.trimIndent()
        val res = runSu(script, timeoutSec = 25L)
        val items = mutableListOf<FileItem>()
        for (line in res.stdout.lineSequence()) {
            val cols = line.split('|', limit = 7)
            if (cols.size < 7) continue
            val fileTypeDesc = cols[0]
            val rawMode = cols[1].takeIf { it.isNotBlank() && it != "?" }
            val owner = cols[2].takeIf { it.isNotBlank() && it != "-" }
            val group = cols[3].takeIf { it.isNotBlank() && it != "-" }
            val sizeBytes = cols[4].toLongOrNull() ?: 0L
            val mtimeSec = cols[5].toLongOrNull() ?: 0L
            val fullPath = normalizePath(cols[6])
            if (fullPath == normBase) continue
            val name = fullPath.substringAfterLast('/')
            if (name.isEmpty()) continue
            if (!showHiddenFiles && name.startsWith(".")) continue
            val isDir = rawMode?.startsWith("d") == true || fileTypeDesc.contains("directory", ignoreCase = true)
            val ownerGroup = if (!owner.isNullOrBlank() && !group.isNullOrBlank()) "$owner:$group" else owner
            items.add(
                FileItem(
                    path = fullPath,
                    relativePath = fullPath.trimStart('/'),
                    name = name,
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else sizeBytes,
                    lastModified = mtimeSec * 1000L,
                    type = classifyFileType(name, isDir),
                    childCount = 0,
                    isRootItem = true,
                    permissions = rawMode,
                    ownerGroup = ownerGroup,
                )
            )
        }
        sortRootItems(items, sortOption)
    }

    private fun sortRootItems(items: List<FileItem>, sortOption: SortOption): List<FileItem> {
        val comparator = when (sortOption) {
            SortOption.NAME_ASC -> compareByDescending<FileItem> { it.isDirectory }
                .thenBy { it.name.lowercase(Locale.ROOT) }
            SortOption.DATE_DESC -> compareByDescending<FileItem> { it.isDirectory }
                .thenByDescending { it.lastModified }
                .thenBy { it.name.lowercase(Locale.ROOT) }
            SortOption.SIZE_DESC -> compareByDescending<FileItem> { it.isDirectory }
                .thenByDescending { it.sizeBytes }
                .thenBy { it.name.lowercase(Locale.ROOT) }
            SortOption.TYPE -> compareByDescending<FileItem> { it.isDirectory }
                .thenBy { it.type.label }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        }
        return items.sortedWith(comparator)
    }

    suspend fun statPath(path: String): FileItem? = withContext(Dispatchers.IO) {
        val norm = normalizePath(path)
        val qPath = shellQuote(norm)
        val script = """
            if [ ! -e $qPath ] && [ ! -L $qPath ]; then exit 1; fi
            if [ -d $qPath ]; then isd=1; else isd=0; fi
            if [ -L $qPath ]; then tgt=${'$'}(readlink $qPath 2>/dev/null || true); else tgt=""; fi
            st=${'$'}(stat -c '%A|%U|%G|%s|%Y' $qPath 2>/dev/null || echo '?|-|-|0|0')
            printf '%s\t%s\t%s\n' "${'$'}isd" "${'$'}st" "${'$'}tgt"
        """.trimIndent()
        val res = runSu(script, timeoutSec = 10L)
        if (!res.isSuccess) return@withContext null
        val line = res.stdout.lineSequence().firstOrNull { it.isNotBlank() } ?: return@withContext null
        val cols = line.split('\t')
        if (cols.size < 2) return@withContext null
        val isDir = cols[0] == "1"
        val statParts = cols[1].split('|')
        val rawMode = statParts.getOrNull(0)?.takeIf { it != "?" }
        val owner = statParts.getOrNull(1)?.takeIf { it != "-" }
        val group = statParts.getOrNull(2)?.takeIf { it != "-" }
        val sizeBytes = statParts.getOrNull(3)?.toLongOrNull() ?: 0L
        val mtimeSec = statParts.getOrNull(4)?.toLongOrNull() ?: 0L
        val target = cols.getOrNull(2)?.takeIf { it.isNotBlank() }
        val name = if (norm == "/") "/" else norm.substringAfterLast('/')
        val ownerGroup = if (!owner.isNullOrBlank() && !group.isNullOrBlank()) "$owner:$group" else owner
        FileItem(
            path = norm,
            relativePath = norm.trimStart('/'),
            name = name,
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else sizeBytes,
            lastModified = mtimeSec * 1000L,
            type = classifyFileType(name, isDir),
            isRootItem = true,
            permissions = rawMode,
            ownerGroup = ownerGroup,
            symlinkTarget = target,
        )
    }

    suspend fun materializeToCache(item: FileItem): Result<File> = withContext(Dispatchers.IO) {
        val safeName = sanitizeName(item.name).ifBlank { "root_file" }
        val cacheFile = File(rootCacheDir, "${System.currentTimeMillis()}_$safeName")
        val qSrc = shellQuote(normalizePath(item.path))
        val qDst = shellQuote(cacheFile.absolutePath)
        val appUid = android.os.Process.myUid()
        val script = "cp -f $qSrc $qDst && chown $appUid:$appUid $qDst && chmod 600 $qDst"
        val res = runSu(script, timeoutSec = 30L)
        if (res.isSuccess && cacheFile.exists()) {
            Result.success(cacheFile)
        } else {
            runCatching { cacheFile.delete() }
            Result.failure(IllegalStateException(res.stderr.trim().ifBlank { "Could not read ${item.name} as root" }))
        }
    }

    suspend fun writeCacheBackToRoot(cacheFile: File, rootTargetPath: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!cacheFile.exists()) return@withContext Result.failure(IllegalStateException("Cached file no longer exists"))
        val normTarget = normalizePath(rootTargetPath)
        val qSrc = shellQuote(cacheFile.absolutePath)
        val qDst = shellQuote(normTarget)
        val script = "cat $qSrc > $qDst"
        val res = runSu(script, timeoutSec = 30L)
        if (res.isSuccess) {
            Result.success(Unit)
        } else {
            Result.failure(
                IllegalStateException(
                    res.stderr.trim().ifBlank {
                        "Could not write to $normTarget (partition may be mounted Read-Only)"
                    }
                )
            )
        }
    }

    suspend fun createDirectory(parentDir: String, rawName: String): Result<String> = withContext(Dispatchers.IO) {
        val clean = sanitizeName(rawName)
        if (clean.isBlank()) return@withContext Result.failure(IllegalArgumentException("Folder name cannot be empty"))
        val target = joinPath(parentDir, clean)
        val qTarget = shellQuote(target)
        val res = runSu("mkdir -p $qTarget")
        if (res.isSuccess) {
            Result.success(clean)
        } else {
            Result.failure(IllegalStateException(res.stderr.trim().ifBlank { "Could not create folder (partition may be Read-Only)" }))
        }
    }

    suspend fun createTextFile(
        parentDir: String,
        rawName: String,
        content: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        val clean = sanitizeName(rawName)
        if (clean.isBlank()) return@withContext Result.failure(IllegalArgumentException("File name cannot be empty"))
        val tempFile = File(rootCacheDir, "new_${System.currentTimeMillis()}_$clean")
        try {
            tempFile.writeText(content, Charsets.UTF_8)
            val target = joinPath(parentDir, clean)
            val qSrc = shellQuote(tempFile.absolutePath)
            val qDst = shellQuote(target)
            val res = runSu("cp -f $qSrc $qDst && chmod 644 $qDst")
            if (res.isSuccess) {
                Result.success(clean)
            } else {
                Result.failure(IllegalStateException(res.stderr.trim().ifBlank { "Could not create file (partition may be Read-Only)" }))
            }
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    suspend fun rename(oldPath: String, rawNewName: String): Result<String> = withContext(Dispatchers.IO) {
        val clean = sanitizeName(rawNewName)
        if (clean.isBlank()) return@withContext Result.failure(IllegalArgumentException("Name cannot be empty"))
        val normOld = normalizePath(oldPath)
        val parent = parentPath(normOld) ?: return@withContext Result.failure(IllegalArgumentException("Cannot rename root /"))
        val newPath = joinPath(parent, clean)
        if (newPath == normOld) return@withContext Result.success(newPath)
        val qOld = shellQuote(normOld)
        val qNew = shellQuote(newPath)
        val res = runSu("if [ -e $qNew ]; then echo 'Already exists' >&2; exit 17; fi; mv $qOld $qNew")
        if (res.isSuccess) {
            Result.success(newPath)
        } else {
            Result.failure(IllegalStateException(res.stderr.trim().ifBlank { "Rename failed" }))
        }
    }

    suspend fun duplicate(item: FileItem): Result<String> = withContext(Dispatchers.IO) {
        val normOld = normalizePath(item.path)
        val parent = parentPath(normOld) ?: return@withContext Result.failure(IllegalArgumentException("Cannot duplicate /"))
        val base = item.name.substringBeforeLast('.', item.name)
        val ext = if (!item.isDirectory && item.name.contains('.')) ".${item.name.substringAfterLast('.')}" else ""
        var candidateName = "${base}_copy$ext"
        var index = 2
        while (statPath(joinPath(parent, candidateName)) != null && index < 50) {
            candidateName = "${base}_copy_$index$ext"
            index++
        }
        val destPath = joinPath(parent, candidateName)
        val qSrc = shellQuote(normOld)
        val qDst = shellQuote(destPath)
        val res = runSu("cp -a $qSrc $qDst", timeoutSec = 60L)
        if (res.isSuccess) {
            Result.success(candidateName)
        } else {
            Result.failure(IllegalStateException(res.stderr.trim().ifBlank { "Duplicate failed" }))
        }
    }

    suspend fun deleteItems(items: List<FileItem>): Result<Int> = withContext(Dispatchers.IO) {
        val safePaths = items.map { normalizePath(it.path) }.filter { it.isNotBlank() && it != "/" }
        if (safePaths.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Refusing to delete root filesystem /"))
        }
        var deleted = 0
        var lastErr = ""
        for (path in safePaths) {
            val qPath = shellQuote(path)
            val res = runSu("rm -rf $qPath", timeoutSec = 30L)
            if (res.isSuccess) {
                deleted++
            } else {
                lastErr = res.stderr.trim()
            }
        }
        if (deleted > 0) {
            Result.success(deleted)
        } else {
            Result.failure(IllegalStateException(lastErr.ifBlank { "Could not delete item(s) as root" }))
        }
    }

    suspend fun transferFiles(
        sources: List<FileItem>,
        targetDirPath: String,
        isMove: Boolean,
        operationLabel: String,
        destinationName: String,
        onProgress: (TransferProgressState) -> Unit,
        onConflict: suspend (TransferConflict) -> ConflictResolution,
    ): Result<TransferResultSummary> = withContext(Dispatchers.IO) {
        val normTargetDir = normalizePath(targetDirPath)
        val totalFiles = sources.size.coerceAtLeast(1)
        val totalBytes = sources.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        var completed = 0
        var skipped = 0
        var replaced = 0
        var transferredBytes = 0L
        val movedPairs = mutableListOf<Pair<String, String>>()
        var applyAllChoice: ConflictResolution? = null
        val startMs = System.currentTimeMillis()

        onProgress(
            TransferProgressState(
                operationLabel = operationLabel,
                destinationName = destinationName,
                currentFileName = sources.firstOrNull()?.name ?: "",
                completedFiles = 0,
                totalFiles = totalFiles,
                bytesTransferred = 0L,
                totalBytes = totalBytes,
                speedBytesPerSec = 0L,
                isPreparing = true,
            )
        )

        try {
            for (src in sources) {
                ensureActive()
                val normSrc = normalizePath(src.path)
                val destPath = joinPath(normTargetDir, src.name)
                if (normSrc == destPath) {
                    skipped++
                    continue
                }
                if (src.isDirectory && (destPath == normSrc || destPath.startsWith("$normSrc/"))) {
                    return@withContext Result.failure(IllegalArgumentException("Cannot transfer \"${src.name}\" into itself"))
                }

                val existing = statPath(destPath)
                if (existing != null) {
                    val resolution = applyAllChoice ?: onConflict(
                        TransferConflict(
                            fileName = src.name,
                            sourcePath = normSrc,
                            destPath = destPath,
                            sourceSizeBytes = src.sizeBytes,
                            destSizeBytes = existing.sizeBytes,
                            sourceLastModified = src.lastModified,
                            destLastModified = existing.lastModified,
                            isDirectory = existing.isDirectory,
                        )
                    )
                    if (resolution == ConflictResolution.SKIP_ALL || resolution == ConflictResolution.REPLACE_ALL) {
                        applyAllChoice = resolution
                    }
                    if (resolution == ConflictResolution.SKIP || resolution == ConflictResolution.SKIP_ALL) {
                        skipped++
                        continue
                    }
                    replaced++
                }

                val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(250L)) / 1000.0
                onProgress(
                    TransferProgressState(
                        operationLabel = operationLabel,
                        destinationName = destinationName,
                        currentFileName = src.name,
                        completedFiles = completed,
                        totalFiles = totalFiles,
                        bytesTransferred = transferredBytes,
                        totalBytes = totalBytes,
                        speedBytesPerSec = (transferredBytes / elapsedSec).toLong(),
                        isPreparing = false,
                    )
                )

                val qSrc = shellQuote(normSrc)
                val qDst = shellQuote(destPath)
                val cmd = buildString {
                    if (existing != null) append("rm -rf $qDst && ")
                    if (isMove) {
                        append("(mv $qSrc $qDst 2>/dev/null || (cp -a $qSrc $qDst && rm -rf $qSrc))")
                    } else {
                        append("cp -a $qSrc $qDst")
                    }
                }
                val res = runSu(cmd, timeoutSec = 120L)
                if (!res.isSuccess) {
                    return@withContext Result.failure(
                        IllegalStateException(
                            res.stderr.trim().ifBlank { "Failed to transfer \"${src.name}\"" }
                        )
                    )
                }

                completed++
                transferredBytes += src.sizeBytes.coerceAtLeast(0L)
                if (isMove) {
                    movedPairs.add(normSrc to destPath)
                }
            }

            Result.success(
                TransferResultSummary(
                    completedCount = completed,
                    skippedCount = skipped,
                    replacedCount = replaced,
                    movedAbsolutePairs = movedPairs,
                    totalBytesTransferred = transferredBytes,
                    cancelled = false,
                )
            )
        } catch (_: CancellationException) {
            Result.success(
                TransferResultSummary(
                    completedCount = completed,
                    skippedCount = skipped,
                    replacedCount = replaced,
                    movedAbsolutePairs = movedPairs,
                    totalBytesTransferred = transferredBytes,
                    cancelled = true,
                )
            )
        }
    }

    suspend fun getPermissions(path: String): Result<RootFilePermissions> = withContext(Dispatchers.IO) {
        val norm = normalizePath(path)
        val qPath = shellQuote(norm)
        val script = """
            st=${'$'}(stat -c '%a|%A|%U|%G' $qPath 2>/dev/null) || exit 1
            se=${'$'}(ls -dZ $qPath 2>/dev/null | awk '{print ${'$'}1}' || true)
            printf '%s|%s\n' "${'$'}st" "${'$'}se"
        """.trimIndent()
        val res = runSu(script, timeoutSec = 10L)
        if (!res.isSuccess) {
            return@withContext Result.failure(IllegalStateException(res.stderr.trim().ifBlank { "Unable to read permissions" }))
        }
        val line = res.stdout.lineSequence().firstOrNull { it.isNotBlank() }
            ?: return@withContext Result.failure(IllegalStateException("Empty stat response"))
        val parts = line.split('|')
        val rawOctal = parts.getOrNull(0)?.trim().orEmpty().padStart(4, '0').takeLast(4)
        val rawMode = parts.getOrNull(1)?.trim().orEmpty()
        val owner = parts.getOrNull(2)?.trim().orEmpty().ifBlank { "root" }
        val group = parts.getOrNull(3)?.trim().orEmpty().ifBlank { "root" }
        val seContext = parts.getOrNull(4)?.trim()?.takeIf { it.contains(':') }
        Result.success(
            RootFilePermissions(
                octal = rawOctal,
                owner = owner,
                group = group,
                seLinuxContext = seContext,
                rawMode = rawMode,
            )
        )
    }

    suspend fun applyPermissions(
        path: String,
        octalMode: String,
        owner: String,
        group: String,
        recursive: Boolean,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanOctal = octalMode.trim().filter { it in '0'..'7' }
        if (cleanOctal.length !in 3..4) {
            return@withContext Result.failure(IllegalArgumentException("Invalid octal permission mode: $octalMode"))
        }
        val norm = normalizePath(path)
        val qPath = shellQuote(norm)
        val recFlag = if (recursive) "-R " else ""
        val cleanOwner = owner.trim().filter { it.isLetterOrDigit() || it == '_' || it == '-' || it == '.' }
        val cleanGroup = group.trim().filter { it.isLetterOrDigit() || it == '_' || it == '-' || it == '.' }

        val cmd = buildString {
            append("chmod ${recFlag}$cleanOctal $qPath")
            if (cleanOwner.isNotBlank() && cleanGroup.isNotBlank()) {
                append(" && chown ${recFlag}${shellQuote("$cleanOwner:$cleanGroup")} $qPath")
            } else if (cleanOwner.isNotBlank()) {
                append(" && chown ${recFlag}${shellQuote(cleanOwner)} $qPath")
            }
        }
        val res = runSu(cmd, timeoutSec = 30L)
        if (res.isSuccess) {
            Result.success(Unit)
        } else {
            Result.failure(
                IllegalStateException(
                    res.stderr.trim().ifBlank { "Permission change failed (partition may be Read-Only)" }
                )
            )
        }
    }

    suspend fun getMountInfo(path: String, forceRefresh: Boolean = false): RootMountInfo? = withContext(Dispatchers.IO) {
        val norm = normalizePath(path)
        val now = System.currentTimeMillis()
        var mounts = cachedMounts
        if (forceRefresh || mounts.isEmpty() || (now - cachedMountsTimestampMs) > MOUNT_CACHE_TTL_MS) {
            // Direct read of /proc/mounts is sub-millisecond and avoids any su round-trip on most devices
            val text = runCatching { File("/proc/mounts").readText() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: runSu("cat /proc/mounts", timeoutSec = 8L).takeIf { it.isSuccess }?.stdout
                ?: ""
            if (text.isBlank()) return@withContext null

            val parsed = ArrayList<RootMountInfo>(64)
            for (line in text.lineSequence()) {
                val cols = line.split(' ')
                if (cols.size < 4) continue
                val options = cols[3].split(',')
                parsed.add(
                    RootMountInfo(
                        mountPoint = cols[1],
                        device = cols[0],
                        fsType = cols[2],
                        isReadWrite = options.contains("rw"),
                    )
                )
            }
            mounts = parsed
            cachedMounts = parsed
            cachedMountsTimestampMs = now
        }

        var best: RootMountInfo? = null
        var bestLen = -1
        for (entry in mounts) {
            val mp = entry.mountPoint
            val matches = mp == "/" || norm == mp || norm.startsWith("$mp/")
            if (matches && mp.length > bestLen) {
                bestLen = mp.length
                best = entry
            }
        }
        best
    }

    suspend fun remount(mountPoint: String, readWrite: Boolean): Result<RootMountInfo?> = withContext(Dispatchers.IO) {
        val normMount = normalizePath(mountPoint)
        val mode = if (readWrite) "rw" else "ro"
        val qMount = shellQuote(normMount)
        val script = "mount -o $mode,remount $qMount 2>&1 || toybox mount -o $mode,remount $qMount 2>&1"
        val res = runSu(script, timeoutSec = 15L)
        cachedMountsTimestampMs = 0L
        val updated = getMountInfo(normMount, forceRefresh = true)
        if (res.isSuccess && (updated == null || updated.isReadWrite == readWrite)) {
            Result.success(updated)
        } else {
            val msg = res.stdout.trim().ifBlank { res.stderr.trim() }.ifBlank {
                "Could not remount $normMount as ${mode.uppercase(Locale.ROOT)} (dynamic/EROFS partitions on newer Android may be read-only by kernel design)"
            }
            Result.failure(IllegalStateException(msg))
        }
    }

    companion object {
        private const val MOUNT_CACHE_TTL_MS = 30_000L
    }
}
