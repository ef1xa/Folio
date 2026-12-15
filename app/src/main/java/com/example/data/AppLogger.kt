package com.example.data

import android.content.Context
import android.os.Build
import com.example.model.FileItem
import com.example.model.StorageDrive
import com.example.model.formatFileSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class AppLogCategory(val label: String) {
    APP("App"),
    NAV("Navigation"),
    FILES("Files"),
    TRANSFER("Transfer"),
    ARCHIVE("Archive"),
    VIEWER("Viewer"),
    USB("USB"),
    STORAGE("Storage"),
    NETWORK("Network"),
    DRIVE("Drive"),
    ERROR("Error"),
}

enum class AppLogLevel(val label: String) {
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERROR"),
}

data class AppLogEntry(
    val id: Long,
    val timestampMs: Long,
    val category: AppLogCategory,
    val level: AppLogLevel,
    val message: String,
)

/**
 * Defense-in-depth sanitizer ensuring diagnostic logs never record or export
 * personal data (file/folder names, user paths, emails, usernames, IP addresses,
 * Wi-Fi SSIDs, SMB/FTP hostnames, volume UUIDs, or content URIs) while preserving
 * technical error causes, storage tiers, file types, counts, and sizes needed
 * for troubleshooting and repair.
 */
object AppLogSanitizer {

    private val EMAIL_REGEX = Regex("""\b[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}\b""")
    private val URL_REGEX = Regex("""\b(https?|ftps?|sftp|smb)://([^\s,;\)\]"']+)""", RegexOption.IGNORE_CASE)
    private val UNC_REGEX = Regex("""\\\\[^\s,;\)\]"']+""")
    private val CONTENT_URI_REGEX = Regex("""content://[^\s,;\)\]"']+""", RegexOption.IGNORE_CASE)
    private val FILE_URI_REGEX = Regex("""file://[^\s,;\)\]"']+""", RegexOption.IGNORE_CASE)
    private val SENSITIVE_KV_REGEX = Regex(
        """\b(user|username|domain|password|pass|token|secret|auth|ssid|bssid|email|account|host|hostname|hint|uuid|serial|share|server)=([^\s,;\)\]]+)""",
        RegexOption.IGNORE_CASE,
    )
    private val IPV4_REGEX = Regex("""\b(?:\d{1,3}\.){3}\d{1,3}(?::\d{1,5})?\b""")
    private val IPV6_REGEX = Regex("""\b(?:[0-9A-Fa-f]{1,4}:){2,7}[0-9A-Fa-f]{0,4}\b""")
    private val MAC_REGEX = Regex("""\b(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}\b""")
    private val INTERNAL_PATH_REGEX = Regex("""(?:/storage/emulated/\d+|/sdcard|/data/media/\d+)(?:/[^\s:,;\)\]"']*)?""")
    private val REMOVABLE_PATH_REGEX = Regex("""/storage/[A-Za-z0-9_\-]{3,}(?:/[^\s:,;\)\]"']*)?""")
    private val MNT_PATH_REGEX = Regex("""/mnt/(?:media_rw|user|pass_through|runtime)/[^\s:,;\)\]"']*""")
    private val APP_DATA_PATH_REGEX = Regex("""/data/(?:user/\d+|data)/[^\s:,;\)\]"']*""")
    private val QUOTED_TEXT_REGEX = Regex(""""[^"]+"""")
    private val MULTI_SPACE_REGEX = Regex("""\s{2,}""")

    private val SAFE_ROOT_TOP_DIRS = setOf(
        "system", "vendor", "product", "system_ext", "odm", "apex",
        "etc", "proc", "sys", "dev", "sbin", "bin", "lib", "lib64",
        "boot", "cache", "tmp", "config", "metadata", "linkerconfig",
    )

    fun sanitizeMessage(raw: String): String {
        var text = raw
            .replace('\n', ' ')
            .replace('\r', ' ')
            .replace('\t', ' ')
            .trim()
        if (text.isEmpty()) return ""

        // 1. Redact URLs (preserve scheme & port for diagnostics; allow generic Google Cloud docs domain)
        text = URL_REGEX.replace(text) { match ->
            val scheme = match.groupValues[1].lowercase(Locale.US)
            val rest = match.groupValues[2]
            val lowerRest = rest.lowercase(Locale.US)
            if (lowerRest.startsWith("console.cloud.google.com") || lowerRest.startsWith("www.googleapis.com")) {
                "$scheme://${rest.substringBefore('?')}"
            } else {
                val authority = rest.substringBefore('/').substringAfterLast('@')
                val port = authority.substringAfter(':', "").takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
                if (port != null) "$scheme://[redacted-host]:$port" else "$scheme://[redacted-host]"
            }
        }

        // 2. Redact emails, SMB UNC paths, content/file URIs
        text = EMAIL_REGEX.replace(text, "[redacted-email]")
        text = UNC_REGEX.replace(text, """\\[redacted-smb]""")
        text = CONTENT_URI_REGEX.replace(text, "content://[redacted-uri]")
        text = FILE_URI_REGEX.replace(text, "file://[redacted-path]")

        // 3. Redact sensitive key=value fields (usernames, domains, SSIDs, hosts, tokens, UUIDs)
        text = SENSITIVE_KV_REGEX.replace(text) { match ->
            "${match.groupValues[1]}=[redacted]"
        }

        // 4. Redact storage paths that may contain personal folder or file names
        text = INTERNAL_PATH_REGEX.replace(text, "[internal-storage]")
        text = REMOVABLE_PATH_REGEX.replace(text, "[removable-storage]")
        text = MNT_PATH_REGEX.replace(text, "[mounted-storage]")
        text = APP_DATA_PATH_REGEX.replace(text, "[app-storage]")

        // 5. Redact IPv4, MAC, and IPv6 addresses
        text = IPV4_REGEX.replace(text, "[redacted-ip]")
        text = MAC_REGEX.replace(text, "[redacted-mac]")
        text = IPV6_REGEX.replace(text) { match ->
            // Avoid redacting standard HH:mm:ss timestamps (which have 2 colons and only digits)
            val v = match.value
            val parts = v.split(':')
            val looksLikeClock = parts.size == 3 && parts.all { it.length == 2 && it.all(Char::isDigit) }
            if (looksLikeClock) v else "[redacted-ip]"
        }

        // 6. Redact any stray double-quoted names (e.g., filenames inside third-party exception messages)
        text = QUOTED_TEXT_REGEX.replace(text, "[redacted-name]")

        return MULTI_SPACE_REGEX.replace(text, " ").trim()
    }

    fun describeDrive(drive: StorageDrive): String = when {
        drive.isRoot -> "Root (/)"
        drive.isInternal -> "Internal Storage"
        drive.isSafDrive -> "Removable Drive (SAF)"
        drive.isRemovable -> "Removable Drive"
        else -> "Storage Volume"
    }

    fun describeDriveByLabel(label: String, isInternal: Boolean = false, isRoot: Boolean = false): String = when {
        isRoot || label.equals("Root (/)", ignoreCase = true) -> "Root (/)"
        isInternal || label.equals("Internal Storage", ignoreCase = true) -> "Internal Storage"
        else -> "Removable Drive"
    }

    fun describeFile(item: FileItem): String {
        val tier = when {
            item.isRootItem -> "root"
            item.isSafUri -> "usb-saf"
            else -> "local"
        }
        if (item.isDirectory) return "folder, $tier"
        val ext = item.extension.takeIf { it.isNotBlank() }?.let { ".$it" } ?: "no-ext"
        return "${item.type.label}, $ext, ${formatFileSize(item.sizeBytes)}, $tier"
    }

    fun describeFileExtension(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return if (ext.isNotBlank() && ext.length <= 10 && ext != fileName.lowercase(Locale.US)) ".$ext" else "no-ext"
    }

    fun describeStorageTier(path: String, isRoot: Boolean = false): String = when {
        isRoot -> "root-fs"
        path.startsWith("content://", ignoreCase = true) -> "usb-saf"
        path.startsWith("/storage/emulated") || path.startsWith("/sdcard") -> "internal-storage"
        path.startsWith("/storage/") || path.startsWith("/mnt/") -> "removable-storage"
        else -> "local-storage"
    }

    fun describeRootArea(path: String): String {
        val clean = path.trim().ifBlank { "/" }
        if (clean == "/") return "/"
        val segments = clean.split('/').filter { it.isNotBlank() }
        val top = segments.firstOrNull()?.lowercase(Locale.US) ?: return "/"
        return if (top in SAFE_ROOT_TOP_DIRS) {
            "/$top (depth=${segments.size})"
        } else {
            "[protected-area] (depth=${segments.size})"
        }
    }
}

class AppLogger(private val context: Context) {

    private val lock = Any()
    private val nextId = AtomicLong(1L)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val logFile: File = File(context.filesDir, LOG_FILE_NAME)

    private val _isEnabled = MutableStateFlow(false)
    val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    private val _entries = MutableStateFlow<List<AppLogEntry>>(emptyList())
    val entries: StateFlow<List<AppLogEntry>> = _entries.asStateFlow()

    init {
        ioScope.launch {
            val (loaded, scrubbedAny) = loadAndScrubPersistedEntries()
            if (loaded.isNotEmpty()) {
                val mergedSnapshot: List<AppLogEntry>
                synchronized(lock) {
                    val merged = (loaded + _entries.value)
                        .distinctBy { "${it.timestampMs}|${it.category}|${it.message}" }
                        .sortedByDescending { it.timestampMs }
                        .take(MAX_ENTRIES)
                    _entries.value = merged
                    mergedSnapshot = merged
                }
                if (scrubbedAny) {
                    persistEntries(mergedSnapshot)
                }
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        val previous = _isEnabled.value
        _isEnabled.value = enabled
        if (enabled && !previous) {
            log(AppLogCategory.APP, "Diagnostic logging enabled (privacy redaction active)")
        }
    }

    fun log(
        category: AppLogCategory,
        message: String,
        level: AppLogLevel = AppLogLevel.INFO,
    ) {
        if (!_isEnabled.value) return
        val cleanMessage = AppLogSanitizer.sanitizeMessage(message)
        if (cleanMessage.isEmpty()) return

        val entry = AppLogEntry(
            id = nextId.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            category = category,
            level = level,
            message = cleanMessage,
        )

        val snapshot: List<AppLogEntry>
        synchronized(lock) {
            val updated = ArrayList<AppLogEntry>(minOf(_entries.value.size + 1, MAX_ENTRIES))
            updated.add(entry)
            updated.addAll(_entries.value.take(MAX_ENTRIES - 1))
            _entries.value = updated
            snapshot = updated
        }

        ioScope.launch {
            persistEntries(snapshot)
        }
    }

    fun logError(category: AppLogCategory, message: String, error: Throwable? = null) {
        val rawDetail = error?.message?.takeIf { it.isNotBlank() }?.let {
            val typeTag = error.javaClass.simpleName.takeIf { name -> name.isNotBlank() }
            if (typeTag != null && !it.startsWith(typeTag)) "$message [$typeTag]: $it" else "$message: $it"
        } ?: message
        log(category = category, message = rawDetail, level = AppLogLevel.ERROR)
    }

    fun clear() {
        synchronized(lock) {
            _entries.value = emptyList()
        }
        ioScope.launch {
            runCatching {
                if (logFile.exists()) logFile.writeText("")
            }
        }
    }

    fun buildFullReport(
        hasAllFilesAccess: Boolean,
        drives: List<StorageDrive>,
    ): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        val entriesChronological = _entries.value.asReversed()
        val primaryAbi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "unknown" }
        var removableIndex = 0
        return buildString {
            appendLine("=== Folio Diagnostic Log ===")
            appendLine("Generated: ${dateFormat.format(Date())}")
            appendLine("Privacy: Personal data automatically redacted (no file/folder names, emails, IPs, SSIDs, or usernames)")
            appendLine("Platform: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ABI=$primaryAbi")
            appendLine("LoggingEnabled: ${_isEnabled.value}")
            appendLine("AllFilesAccess: $hasAllFilesAccess")
            appendLine("Drives (${drives.size}):")
            drives.forEach { d ->
                val safeName = when {
                    d.isRoot -> "Root (/)"
                    d.isInternal -> "Internal Storage"
                    d.isRemovable -> {
                        removableIndex += 1
                        "Removable Drive #$removableIndex"
                    }
                    else -> "Storage Volume"
                }
                val typeTag = when {
                    d.isRoot -> "root"
                    d.isInternal -> "internal"
                    d.isRemovable -> "removable"
                    else -> "other"
                }
                val accessTag = when {
                    d.isRoot -> "root"
                    d.isSafDrive -> "saf"
                    !d.rootPath.isNullOrBlank() -> "direct"
                    else -> "unmounted"
                }
                appendLine(
                    "  - $safeName [type=$typeTag, mounted=${d.isMounted}, state=${d.stateLabel}, " +
                        "access=$accessTag, total=${d.totalBytes}]"
                )
            }
            appendLine()
            appendLine("-- Activity Log (${entriesChronological.size} entries) --")
            if (entriesChronological.isEmpty()) {
                appendLine("(no log entries recorded)")
            } else {
                entriesChronological.forEach { entry ->
                    val ts = dateFormat.format(Date(entry.timestampMs))
                    val safeMsg = AppLogSanitizer.sanitizeMessage(entry.message)
                    appendLine("[$ts] [${entry.level.label}] [${entry.category.label}] $safeMsg")
                }
            }
        }
    }

    private fun loadAndScrubPersistedEntries(): Pair<List<AppLogEntry>, Boolean> {
        return runCatching {
            if (!logFile.exists()) return emptyList<AppLogEntry>() to false
            var scrubbedAny = false
            val parsed = logFile.readLines()
                .mapNotNull { line ->
                    val result = parseAndSanitizeLine(line)
                    if (result != null && result.second) scrubbedAny = true
                    result?.first
                }
                .sortedByDescending { it.timestampMs }
                .take(MAX_ENTRIES)
            parsed to scrubbedAny
        }.getOrDefault(emptyList<AppLogEntry>() to false)
    }

    private fun persistEntries(entriesNewestFirst: List<AppLogEntry>) {
        runCatching {
            val content = buildString {
                entriesNewestFirst.asReversed().forEach { entry ->
                    val safeMsg = AppLogSanitizer.sanitizeMessage(entry.message)
                    if (safeMsg.isNotEmpty()) {
                        append(entry.timestampMs)
                        append('\t')
                        append(entry.category.name)
                        append('\t')
                        append(entry.level.name)
                        append('\t')
                        append(safeMsg)
                        append('\n')
                    }
                }
            }
            logFile.writeText(content)
        }
    }

    private fun parseAndSanitizeLine(line: String): Pair<AppLogEntry, Boolean>? {
        if (line.isBlank()) return null
        val parts = line.split('\t', limit = 4)
        if (parts.size < 4) return null
        val ts = parts[0].toLongOrNull() ?: return null
        val cat = runCatching { AppLogCategory.valueOf(parts[1]) }.getOrDefault(AppLogCategory.APP)
        val level = runCatching { AppLogLevel.valueOf(parts[2]) }.getOrDefault(AppLogLevel.INFO)
        val rawMsg = parts[3].trim()
        if (rawMsg.isEmpty()) return null
        val sanitized = AppLogSanitizer.sanitizeMessage(rawMsg)
        if (sanitized.isEmpty()) return null
        val entry = AppLogEntry(
            id = nextId.getAndIncrement(),
            timestampMs = ts,
            category = cat,
            level = level,
            message = sanitized,
        )
        return entry to (sanitized != rawMsg)
    }

    companion object {
        private const val LOG_FILE_NAME = "folio_app.log"
        private const val MAX_ENTRIES = 500

        @Volatile
        private var instance: AppLogger? = null

        fun getInstance(context: Context): AppLogger {
            return instance ?: synchronized(this) {
                instance ?: AppLogger(context.applicationContext).also { instance = it }
            }
        }
    }
}
