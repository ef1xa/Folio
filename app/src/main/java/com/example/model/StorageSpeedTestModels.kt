package com.example.model

import java.util.Locale

enum class SpeedTestSizeUnit(
    val label: String,
    val bytesPerUnit: Long,
) {
    MB("MB", 1024L * 1024L),
    GB("GB", 1024L * 1024L * 1024L),
}

enum class SpeedTestSizePreset(
    val label: String,
    val sizeMb: Int,
    val subtitle: String,
    val inputValue: String,
    val unit: SpeedTestSizeUnit,
) {
    QUICK("64 MB", 64, "Quick", "64", SpeedTestSizeUnit.MB),
    STANDARD("128 MB", 128, "Balanced", "128", SpeedTestSizeUnit.MB),
    DEEP("256 MB", 256, "Sustained", "256", SpeedTestSizeUnit.MB),
    HEAVY("1 GB", 1024, "Heavy", "1", SpeedTestSizeUnit.GB),
    ;

    val sizeBytes: Long get() = sizeMb.toLong() * 1024L * 1024L
}

object SpeedTestSizeLimits {
    const val MIN_BYTES: Long = 16L * 1024L * 1024L // 16 MB
    const val MAX_BYTES: Long = 16L * 1024L * 1024L * 1024L // 16 GB

    data class ValidationResult(
        val bytes: Long?,
        val error: String?,
    )

    fun validate(rawInput: String, unit: SpeedTestSizeUnit): ValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return ValidationResult(null, "Enter a test file size (16 MB – 16 GB)")
        }
        val parsed = trimmed.toDoubleOrNull()
            ?: return ValidationResult(null, "Enter a valid number")
        if (!parsed.isFinite() || parsed <= 0.0) {
            return ValidationResult(null, "Size must be greater than 0")
        }
        val bytesDouble = parsed * unit.bytesPerUnit.toDouble()
        if (bytesDouble < MIN_BYTES.toDouble()) {
            return ValidationResult(null, "Minimum test size is 16 MB")
        }
        if (bytesDouble > MAX_BYTES.toDouble()) {
            return ValidationResult(null, "Maximum test size is 16 GB")
        }
        // Align to 1 MB boundary so sequential 1 MB blocks fill cleanly
        val mbAligned = (bytesDouble / (1024.0 * 1024.0)).toLong().coerceAtLeast(16L)
        return ValidationResult(mbAligned * 1024L * 1024L, null)
    }
}

enum class SpeedTestPhase(val label: String, val shortLabel: String) {
    PREPARING("Preparing test file…", "PREP"),
    SEQ_WRITE("Sequential Write", "SEQ WRITE"),
    SEQ_READ("Sequential Read", "SEQ READ"),
    RANDOM_WRITE("Random 4K Write", "4K WRITE"),
    RANDOM_READ("Random 4K Read", "4K READ"),
    CLEANING_UP("Cleaning up temp file…", "CLEANUP"),
}

data class SpeedTestSample(
    val phase: SpeedTestPhase,
    val progress: Float,
    val speedMBps: Double,
)

data class SpeedTestProgress(
    val driveId: String,
    val driveLabel: String,
    val phase: SpeedTestPhase,
    val phaseProgress: Float,
    val overallProgress: Float,
    val currentSpeedMBps: Double,
    val peakSpeedMBps: Double,
    val currentIops: Double = 0.0,
    val bytesProcessed: Long = 0L,
    val totalPhaseBytes: Long = 0L,
    val batchIndex: Int = 0,
    val batchTotal: Int = 1,
    val samples: List<SpeedTestSample> = emptyList(),
)

data class StorageSpeedTestResult(
    val id: String = "${System.currentTimeMillis()}_${(1000..9999).random()}",
    val driveId: String,
    val driveLabel: String,
    val isInternal: Boolean,
    val accessModeLabel: String,
    val testSizeBytes: Long,
    val flushWriteCache: Boolean,
    val usedDirectIoRead: Boolean = false,
    val readCacheAffected: Boolean = false,
    val ioMethodDetail: String = "",
    val seqWriteMBps: Double,
    val seqReadMBps: Double,
    val random4kWriteMBps: Double?,
    val random4kWriteIops: Double?,
    val random4kReadMBps: Double?,
    val random4kReadIops: Double?,
    val avgRandomLatencyMs: Double?,
    val durationMs: Long,
    val testedAtMillis: Long = System.currentTimeMillis(),
    val writeSamples: List<Double> = emptyList(),
    val readSamples: List<Double> = emptyList(),
    val note: String? = null,
) {
    val speedTier: SpeedTierRating
        get() = classifySpeedTier(
            seqWriteMBps = seqWriteMBps,
            seqReadMBps = seqReadMBps,
            isInternal = isInternal,
            readCacheAffected = readCacheAffected,
        )
}

data class SpeedTierRating(
    val title: String,
    val subtitle: String,
    val scorePercent: Int,
)

fun classifySpeedTier(
    seqWriteMBps: Double,
    seqReadMBps: Double,
    isInternal: Boolean,
    readCacheAffected: Boolean = false,
): SpeedTierRating {
    // If OS RAM page cache contaminated the read test (e.g. SAF blocked O_DIRECT & fadvise),
    // never let a multi-GB/s RAM read inflate a USB drive's rating — rate using verified flushed write speed.
    val combined = if (readCacheAffected) {
        seqWriteMBps
    } else {
        (seqWriteMBps * 0.6) + (seqReadMBps * 0.4)
    }
    return when {
        combined >= 900.0 -> SpeedTierRating(
            title = if (isInternal) "Flagship UFS 4.0 Class" else "Ultra-Fast NVMe / USB4",
            subtitle = "Instant app loads & effortless 4K/8K transfers",
            scorePercent = 98,
        )
        combined >= 450.0 -> SpeedTierRating(
            title = if (isInternal) "High-Speed UFS 3.x" else "External SSD / USB 3.2",
            subtitle = "Great for large videos, backups & fast editing",
            scorePercent = 86,
        )
        combined >= 180.0 -> SpeedTierRating(
            title = if (isInternal) "Fast UFS / eMMC+" else "Fast USB 3.0 / UHS-II",
            subtitle = "Smooth HD media & quick everyday transfers",
            scorePercent = 70,
        )
        combined >= 60.0 -> SpeedTierRating(
            title = if (isInternal) "Standard Storage" else "USB 3.0 / U3 SD Class",
            subtitle = "Reliable for documents, photos & music",
            scorePercent = 52,
        )
        combined >= 20.0 -> SpeedTierRating(
            title = "USB 2.0 / Class 10",
            subtitle = "Suitable for everyday files; large transfers take longer",
            scorePercent = 34,
        )
        else -> SpeedTierRating(
            title = "Basic / Slow Media",
            subtitle = "Low throughput detected — consider a faster drive for large backups",
            scorePercent = 18,
        )
    }
}

fun formatSpeedMBps(mbps: Double): String {
    if (!mbps.isFinite() || mbps <= 0.0) return "0.0 MB/s"
    return when {
        mbps >= 1000.0 -> String.format(Locale.US, "%.0f MB/s", mbps)
        mbps >= 100.0 -> String.format(Locale.US, "%.1f MB/s", mbps)
        else -> String.format(Locale.US, "%.2f MB/s", mbps)
    }
}

fun formatIops(iops: Double?): String {
    if (iops == null || !iops.isFinite() || iops <= 0.0) return "—"
    return if (iops >= 1000.0) {
        String.format(Locale.US, "%.1fk IOPS", iops / 1000.0)
    } else {
        String.format(Locale.US, "%.0f IOPS", iops)
    }
}

fun formatLatencyMs(ms: Double?): String {
    if (ms == null || !ms.isFinite() || ms <= 0.0) return "—"
    return if (ms < 1.0) {
        String.format(Locale.US, "%.2f ms", ms)
    } else {
        String.format(Locale.US, "%.1f ms", ms)
    }
}
