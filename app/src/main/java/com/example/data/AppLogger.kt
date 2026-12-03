package com.example.data

import android.content.Context
import android.os.Build
import com.example.model.StorageDrive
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
            val loaded = loadPersistedEntries()
            if (loaded.isNotEmpty()) {
                synchronized(lock) {
                    val merged = (loaded + _entries.value)
                        .distinctBy { "${it.timestampMs}|${it.category}|${it.message}" }
                        .sortedByDescending { it.timestampMs }
                        .take(MAX_ENTRIES)
                    _entries.value = merged
                }
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        val previous = _isEnabled.value
        _isEnabled.value = enabled
        if (enabled && !previous) {
            log(AppLogCategory.APP, "Whole-app logging enabled")
        }
    }

    fun log(
        category: AppLogCategory,
        message: String,
        level: AppLogLevel = AppLogLevel.INFO,
    ) {
        if (!_isEnabled.value) return
        val cleanMessage = message.replace('\n', ' ').replace('\r', ' ').trim()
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
        val detail = error?.message?.takeIf { it.isNotBlank() }?.let { "$message: $it" } ?: message
        log(category = category, message = detail, level = AppLogLevel.ERROR)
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
        return buildString {
            appendLine("=== Folio App Log ===")
            appendLine("Generated: ${dateFormat.format(Date())}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
            appendLine("LoggingEnabled: ${_isEnabled.value}")
            appendLine("AllFilesAccess: $hasAllFilesAccess")
            appendLine("Drives (${drives.size}):")
            drives.forEach { d ->
                appendLine(
                    "  - ${d.label} [id=${d.id}, removable=${d.isRemovable}, mounted=${d.isMounted}, " +
                        "state=${d.stateLabel}, path=${d.rootPath ?: "SAF"}, total=${d.totalBytes}]"
                )
            }
            appendLine()
            appendLine("-- Activity Log (${entriesChronological.size} entries) --")
            if (entriesChronological.isEmpty()) {
                appendLine("(no log entries recorded)")
            } else {
                entriesChronological.forEach { entry ->
                    val ts = dateFormat.format(Date(entry.timestampMs))
                    appendLine("[$ts] [${entry.level.label}] [${entry.category.label}] ${entry.message}")
                }
            }
        }
    }

    private fun loadPersistedEntries(): List<AppLogEntry> {
        return runCatching {
            if (!logFile.exists()) return emptyList()
            logFile.readLines()
                .mapNotNull { line -> parseLine(line) }
                .sortedByDescending { it.timestampMs }
                .take(MAX_ENTRIES)
        }.getOrDefault(emptyList())
    }

    private fun persistEntries(entriesNewestFirst: List<AppLogEntry>) {
        runCatching {
            val content = buildString {
                entriesNewestFirst.asReversed().forEach { entry ->
                    append(entry.timestampMs)
                    append('\t')
                    append(entry.category.name)
                    append('\t')
                    append(entry.level.name)
                    append('\t')
                    append(entry.message.replace('\t', ' '))
                    append('\n')
                }
            }
            logFile.writeText(content)
        }
    }

    private fun parseLine(line: String): AppLogEntry? {
        if (line.isBlank()) return null
        val parts = line.split('\t', limit = 4)
        if (parts.size < 4) return null
        val ts = parts[0].toLongOrNull() ?: return null
        val cat = runCatching { AppLogCategory.valueOf(parts[1]) }.getOrDefault(AppLogCategory.APP)
        val level = runCatching { AppLogLevel.valueOf(parts[2]) }.getOrDefault(AppLogLevel.INFO)
        val msg = parts[3].trim()
        if (msg.isEmpty()) return null
        return AppLogEntry(
            id = nextId.getAndIncrement(),
            timestampMs = ts,
            category = cat,
            level = level,
            message = msg,
        )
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
