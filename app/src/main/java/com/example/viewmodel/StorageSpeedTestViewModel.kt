package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppLogCategory
import com.example.data.AppLogLevel
import com.example.data.AppLogger
import com.example.data.StorageSpeedTestEngine
import com.example.model.SpeedTestProgress
import com.example.model.SpeedTestSizePreset
import com.example.model.StorageDrive
import com.example.model.StorageSpeedTestResult
import com.example.model.formatIops
import com.example.model.formatLatencyMs
import com.example.model.formatSpeedMBps
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StorageSpeedTestUiState(
    val selectedDriveId: String = "internal_primary",
    val preset: SpeedTestSizePreset = SpeedTestSizePreset.STANDARD,
    val includeRandom4k: Boolean = true,
    val flushWriteCache: Boolean = true,
    val isRunning: Boolean = false,
    val isBatchRun: Boolean = false,
    val progress: SpeedTestProgress? = null,
    val latestByDriveId: Map<String, StorageSpeedTestResult> = emptyMap(),
    val history: List<StorageSpeedTestResult> = emptyList(),
    val lastError: String? = null,
) {
    val activeResult: StorageSpeedTestResult?
        get() = latestByDriveId[selectedDriveId] ?: history.firstOrNull()
}

class StorageSpeedTestViewModel(application: Application) : AndroidViewModel(application) {

    private val engine = StorageSpeedTestEngine(application)
    private val appLogger = AppLogger.getInstance(application)

    private val _uiState = MutableStateFlow(StorageSpeedTestUiState())
    val uiState: StateFlow<StorageSpeedTestUiState> = _uiState.asStateFlow()

    private var benchmarkJob: Job? = null

    fun selectDrive(driveId: String) {
        _uiState.update { it.copy(selectedDriveId = driveId, lastError = null) }
    }

    fun selectPreset(preset: SpeedTestSizePreset) {
        if (_uiState.value.isRunning) return
        _uiState.update { it.copy(preset = preset) }
    }

    fun setIncludeRandom4k(enabled: Boolean) {
        if (_uiState.value.isRunning) return
        _uiState.update { it.copy(includeRandom4k = enabled) }
    }

    fun setFlushWriteCache(enabled: Boolean) {
        if (_uiState.value.isRunning) return
        _uiState.update { it.copy(flushWriteCache = enabled) }
    }

    fun dismissError() {
        _uiState.update { it.copy(lastError = null) }
    }

    fun clearHistory() {
        if (_uiState.value.isRunning) return
        _uiState.update {
            it.copy(
                latestByDriveId = emptyMap(),
                history = emptyList(),
                lastError = null,
            )
        }
    }

    fun startSingleTest(
        drive: StorageDrive,
        onNotify: (String) -> Unit = {},
    ) {
        if (_uiState.value.isRunning) return
        val snapshot = _uiState.value
        _uiState.update {
            it.copy(
                selectedDriveId = drive.id,
                isRunning = true,
                isBatchRun = false,
                lastError = null,
                progress = null,
            )
        }
        appLogger.log(
            AppLogCategory.STORAGE,
            "Starting storage speed test on ${drive.label} (${snapshot.preset.label}, 4K=${snapshot.includeRandom4k}, fsync=${snapshot.flushWriteCache})",
        )

        benchmarkJob?.cancel()
        benchmarkJob = viewModelScope.launch {
            try {
                val result = engine.runBenchmark(
                    drive = drive,
                    preset = snapshot.preset,
                    includeRandom4k = snapshot.includeRandom4k,
                    flushWriteCache = snapshot.flushWriteCache,
                    batchIndex = 0,
                    batchTotal = 1,
                    onProgress = { prog ->
                        _uiState.update { it.copy(progress = prog) }
                    },
                )
                recordResult(result)
                _uiState.update {
                    it.copy(
                        isRunning = false,
                        isBatchRun = false,
                        progress = null,
                    )
                }
                appLogger.log(
                    AppLogCategory.STORAGE,
                    "Speed test finished on ${result.driveLabel}: Write ${formatSpeedMBps(result.seqWriteMBps)}, Read ${formatSpeedMBps(result.seqReadMBps)}",
                )
                onNotify("${result.driveLabel}: ${formatSpeedMBps(result.seqWriteMBps)} write · ${formatSpeedMBps(result.seqReadMBps)} read")
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isRunning = false, isBatchRun = false, progress = null) }
                throw ce
            } catch (err: Throwable) {
                val msg = err.message ?: "Speed test failed on ${drive.label}"
                appLogger.log(AppLogCategory.STORAGE, "Speed test failed (${drive.label}): $msg", level = AppLogLevel.ERROR)
                _uiState.update {
                    it.copy(
                        isRunning = false,
                        isBatchRun = false,
                        progress = null,
                        lastError = msg,
                    )
                }
            }
        }
    }

    fun startAllDrivesTest(
        drives: List<StorageDrive>,
        onNotify: (String) -> Unit = {},
    ) {
        if (_uiState.value.isRunning) return
        val testable = drives.filter { drive ->
            drive.isMounted &&
                !drive.stateLabel.equals("Read-only", ignoreCase = true) &&
                (drive.isInternal || drive.isDirectlyAccessible)
        }
        if (testable.isEmpty()) {
            _uiState.update { it.copy(lastError = "No writable storage drives are ready to test.") }
            return
        }

        val snapshot = _uiState.value
        _uiState.update {
            it.copy(
                selectedDriveId = testable.first().id,
                isRunning = true,
                isBatchRun = true,
                lastError = null,
                progress = null,
            )
        }
        appLogger.log(
            AppLogCategory.STORAGE,
            "Starting batch storage speed test across ${testable.size} drive(s): ${testable.joinToString { it.label }}",
        )

        benchmarkJob?.cancel()
        benchmarkJob = viewModelScope.launch {
            var completed = 0
            val errors = mutableListOf<String>()
            try {
                testable.forEachIndexed { idx, drive ->
                    _uiState.update { it.copy(selectedDriveId = drive.id) }
                    try {
                        val result = engine.runBenchmark(
                            drive = drive,
                            preset = snapshot.preset,
                            includeRandom4k = snapshot.includeRandom4k,
                            flushWriteCache = snapshot.flushWriteCache,
                            batchIndex = idx,
                            batchTotal = testable.size,
                            onProgress = { prog ->
                                _uiState.update { it.copy(progress = prog) }
                            },
                        )
                        recordResult(result)
                        completed++
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (err: Throwable) {
                        val msg = "${drive.label}: ${err.message ?: "Failed"}"
                        errors.add(msg)
                        appLogger.log(AppLogCategory.STORAGE, "Batch speed test error: $msg", level = AppLogLevel.ERROR)
                    }
                }
                _uiState.update {
                    it.copy(
                        isRunning = false,
                        isBatchRun = false,
                        progress = null,
                        lastError = errors.takeIf { e -> e.isNotEmpty() }?.joinToString("\n"),
                    )
                }
                if (completed > 0) {
                    onNotify("Completed speed test on $completed of ${testable.size} drive(s)")
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isRunning = false, isBatchRun = false, progress = null) }
                throw ce
            }
        }
    }

    fun cancelTest(onNotify: (String) -> Unit = {}) {
        benchmarkJob?.cancel()
        benchmarkJob = null
        _uiState.update {
            it.copy(
                isRunning = false,
                isBatchRun = false,
                progress = null,
            )
        }
        appLogger.log(AppLogCategory.STORAGE, "Storage speed test cancelled by user")
        onNotify("Speed test cancelled")
    }

    fun buildSummaryText(result: StorageSpeedTestResult): String {
        return buildString {
            appendLine("Folio Storage Speed Test — ${result.driveLabel}")
            appendLine("Mode: ${result.accessModeLabel} · Size: ${result.testSizeBytes / (1024 * 1024)} MB · fsync: ${if (result.flushWriteCache) "On" else "Off"}")
            appendLine("Sequential Write: ${formatSpeedMBps(result.seqWriteMBps)}")
            appendLine("Sequential Read:  ${formatSpeedMBps(result.seqReadMBps)}")
            if (result.random4kWriteMBps != null && result.random4kReadMBps != null) {
                appendLine("Random 4K Write:  ${formatSpeedMBps(result.random4kWriteMBps)} (${formatIops(result.random4kWriteIops)})")
                appendLine("Random 4K Read:   ${formatSpeedMBps(result.random4kReadMBps)} (${formatIops(result.random4kReadIops)})")
                appendLine("Avg 4K Latency:   ${formatLatencyMs(result.avgRandomLatencyMs)}")
            }
            append("Rating: ${result.speedTier.title}")
        }
    }

    private fun recordResult(result: StorageSpeedTestResult) {
        _uiState.update { current ->
            current.copy(
                latestByDriveId = current.latestByDriveId + (result.driveId to result),
                history = (listOf(result) + current.history).take(20),
            )
        }
    }

    override fun onCleared() {
        benchmarkJob?.cancel()
        super.onCleared()
    }
}
