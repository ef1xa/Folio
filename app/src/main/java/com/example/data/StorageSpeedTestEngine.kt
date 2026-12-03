package com.example.data

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.provider.DocumentsContract
import android.system.Os
import android.system.OsConstants
import com.example.model.SpeedTestPhase
import com.example.model.SpeedTestProgress
import com.example.model.SpeedTestSample
import com.example.model.StorageDrive
import com.example.model.StorageSpeedTestResult
import com.example.model.formatFileSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Random

/**
 * Hardware-accurate storage benchmark engine supporting:
 *  - Internal Storage (native F2FS/ext4 via app cache dir on the internal flash partition,
 *    using page-aligned Linux O_DIRECT for both writes and reads so RAM page cache is bypassed)
 *  - POSIX-mounted removable drives (USB OTG flash drives, SD cards, external SSDs)
 *  - SAF-granted removable drives (attempts O_DIRECT on the delegated FD, posix_fadvise eviction,
 *    periodic fdatasync write pacing, cold-file uncached read fallback, and honest RAM-cache detection)
 *
 * All temporary benchmark files are strictly cleaned up in finally blocks, even on cancellation.
 */
class StorageSpeedTestEngine(private val context: Context) {

    companion object {
        private const val SEQ_BLOCK_BYTES = 1024 * 1024 // 1 MB sequential transfer block (page aligned)
        private const val RANDOM_BLOCK_BYTES = 4 * 1024 // 4 KB random I/O block
        private const val RANDOM_OPS_POSIX = 512
        private const val RANDOM_OPS_SAF = 256
        private const val RANDOM_MIN_OPS = 32
        private const val RANDOM_MAX_DURATION_NS = 3_500_000_000L // Cap slow media 4K phase to ~3.5s
        private const val SAFETY_HEADROOM_BYTES = 64L * 1024L * 1024L // Keep at least 64 MB free
        private const val MIN_TEST_BYTES = 16L * 1024L * 1024L
        private const val MIN_COLD_READ_BYTES = 16L * 1024L * 1024L
        private const val MAX_COLD_READ_BYTES = 256L * 1024L * 1024L
        private const val POSIX_FDATASYNC_STEP_BYTES = 16L * 1024L * 1024L // Flush every 16 MB on buffered POSIX writes
        private const val SAF_FDATASYNC_STEP_BYTES = 8L * 1024L * 1024L // Flush every 8 MB on buffered SAF USB writes
        private const val SAMPLE_INTERVAL_NS = 40_000_000L // 40 ms live telemetry cadence
        private const val MIN_DIRECT_READ_DURATION_NS = 900_000_000L // ~0.9s window for O_DIRECT stabilization
        private const val MAX_DIRECT_READ_PASSES = 10
    }

    private data class WriteBenchmarkOutput(
        val avgMBps: Double,
        val usedDirectIo: Boolean,
        val evictedCache: Boolean,
        val methodLabel: String,
    )

    private data class ReadBenchmarkOutput(
        val avgMBps: Double,
        val usedDirectIo: Boolean,
        val usedColdFiles: Boolean,
        val cacheAffected: Boolean,
        val passesCompleted: Int,
        val methodLabel: String,
    )

    private data class Random4kMetrics(
        val writeMBps: Double,
        val writeIops: Double,
        val readMBps: Double,
        val readIops: Double,
        val avgLatencyMs: Double,
    )

    suspend fun runBenchmark(
        drive: StorageDrive,
        requestedBytes: Long,
        includeRandom4k: Boolean,
        flushWriteCache: Boolean,
        batchIndex: Int = 0,
        batchTotal: Int = 1,
        onProgress: (SpeedTestProgress) -> Unit,
    ): StorageSpeedTestResult = withContext(Dispatchers.IO) {
        val startWallMs = System.currentTimeMillis()
        if (!drive.isMounted) {
            throw IllegalStateException("\"${drive.label}\" is not mounted yet.")
        }
        if (drive.stateLabel.equals("Read-only", ignoreCase = true)) {
            throw IllegalStateException("\"${drive.label}\" is mounted read-only and cannot run a write benchmark.")
        }

        val samples = mutableListOf<SpeedTestSample>()
        val writeSamples = mutableListOf<Double>()
        val readSamples = mutableListOf<Double>()

        fun emit(
            phase: SpeedTestPhase,
            phaseProgress: Float,
            overallProgress: Float,
            speedMBps: Double,
            peakMBps: Double,
            iops: Double = 0.0,
            bytesProcessed: Long = 0L,
            totalPhaseBytes: Long = 0L,
            recordSample: Boolean = false,
        ) {
            if (recordSample && speedMBps.isFinite() && speedMBps > 0.0) {
                samples.add(SpeedTestSample(phase, phaseProgress.coerceIn(0f, 1f), speedMBps))
                if (samples.size > 96) samples.removeAt(0)
                when (phase) {
                    SpeedTestPhase.SEQ_WRITE -> writeSamples.add(speedMBps)
                    SpeedTestPhase.SEQ_READ -> readSamples.add(speedMBps)
                    else -> Unit
                }
            }
            onProgress(
                SpeedTestProgress(
                    driveId = drive.id,
                    driveLabel = drive.label,
                    phase = phase,
                    phaseProgress = phaseProgress.coerceIn(0f, 1f),
                    overallProgress = overallProgress.coerceIn(0f, 1f),
                    currentSpeedMBps = speedMBps,
                    peakSpeedMBps = peakMBps,
                    currentIops = iops,
                    bytesProcessed = bytesProcessed,
                    totalPhaseBytes = totalPhaseBytes,
                    batchIndex = batchIndex,
                    batchTotal = batchTotal,
                    samples = samples.toList(),
                )
            )
        }

        emit(SpeedTestPhase.PREPARING, 0f, 0.02f, 0.0, 0.0)
        val seqPattern = buildNonCompressibleBlock(SEQ_BLOCK_BYTES)
        val randomWritePattern = buildNonCompressibleBlock(RANDOM_BLOCK_BYTES)

        val posixDir = resolveWritablePosixDir(drive)
        return@withContext when {
            posixDir != null -> {
                runPosixBenchmark(
                    drive = drive,
                    targetDir = posixDir,
                    requestedBytes = requestedBytes,
                    includeRandom4k = includeRandom4k,
                    flushWriteCache = flushWriteCache,
                    seqPattern = seqPattern,
                    randomWritePattern = randomWritePattern,
                    startWallMs = startWallMs,
                    writeSamples = writeSamples,
                    readSamples = readSamples,
                    emit = ::emit,
                )
            }
            drive.isSafDrive -> {
                val treeUri = Uri.parse(drive.safTreeUri!!)
                runSafBenchmark(
                    drive = drive,
                    treeUri = treeUri,
                    requestedBytes = requestedBytes,
                    includeRandom4k = includeRandom4k,
                    flushWriteCache = flushWriteCache,
                    seqPattern = seqPattern,
                    randomWritePattern = randomWritePattern,
                    startWallMs = startWallMs,
                    writeSamples = writeSamples,
                    readSamples = readSamples,
                    emit = ::emit,
                )
            }
            drive.needsSafGrant -> {
                throw IllegalStateException("Unlock \"${drive.label}\" first to grant read/write permission for speed testing.")
            }
            else -> {
                throw IllegalStateException("Cannot access \"${drive.label}\" for benchmarking. Check permissions and reconnect the drive.")
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // POSIX Benchmark (Internal F2FS/ext4 cacheDir & directly-accessible external POSIX mounts)
    // ---------------------------------------------------------------------------------------------

    private suspend fun runPosixBenchmark(
        drive: StorageDrive,
        targetDir: File,
        requestedBytes: Long,
        includeRandom4k: Boolean,
        flushWriteCache: Boolean,
        seqPattern: ByteArray,
        randomWritePattern: ByteArray,
        startWallMs: Long,
        writeSamples: List<Double>,
        readSamples: List<Double>,
        emit: (SpeedTestPhase, Float, Float, Double, Double, Double, Long, Long, Boolean) -> Unit,
    ): StorageSpeedTestResult {
        val availableBytes = runCatching { StatFs(targetDir.absolutePath).availableBytes }.getOrDefault(drive.freeBytes)
        val effectiveBytes = computeEffectiveTestSize(availableBytes, requestedBytes, drive.label)
        val tempFile = File(targetDir, ".folio_speedtest_${System.currentTimeMillis()}.tmp")

        val phaseWeightSeqWrite = if (includeRandom4k) 0.36f else 0.48f
        val phaseWeightSeqRead = if (includeRandom4k) 0.34f else 0.48f
        val phaseWeightRandWrite = 0.14f
        val phaseWeightRandRead = 0.12f

        var peakMBps = 0.0
        try {
            // 1. Sequential Write (page-aligned O_DIRECT when flushWriteCache=true, else periodic fdatasync)
            val seqWriteOut = measurePosixSequentialWrite(
                file = tempFile,
                totalBytes = effectiveBytes,
                block = seqPattern,
                flushWriteCache = flushWriteCache,
            ) { written, instMBps ->
                if (instMBps > peakMBps) peakMBps = instMBps
                val p = (written.toFloat() / effectiveBytes.toFloat()).coerceIn(0f, 1f)
                emit(
                    SpeedTestPhase.SEQ_WRITE,
                    p,
                    0.04f + p * phaseWeightSeqWrite,
                    instMBps,
                    peakMBps,
                    0.0,
                    written,
                    effectiveBytes,
                    true,
                )
            }
            if (seqWriteOut.avgMBps > peakMBps) peakMBps = seqWriteOut.avgMBps

            // 2. Sequential Read (page-aligned O_DIRECT uncached flash read)
            val seqReadOut = measurePosixSequentialRead(
                file = tempFile,
                totalBytes = effectiveBytes,
                writeWasUncached = seqWriteOut.usedDirectIo || seqWriteOut.evictedCache,
            ) { phaseFraction, bytesReadSoFar, totalPhaseBytes, instMBps ->
                if (instMBps > peakMBps) peakMBps = instMBps
                emit(
                    SpeedTestPhase.SEQ_READ,
                    phaseFraction,
                    0.04f + phaseWeightSeqWrite + phaseFraction * phaseWeightSeqRead,
                    instMBps,
                    peakMBps,
                    0.0,
                    bytesReadSoFar,
                    totalPhaseBytes,
                    true,
                )
            }
            if (!seqReadOut.cacheAffected && seqReadOut.avgMBps > peakMBps) {
                peakMBps = seqReadOut.avgMBps
            }

            // 3 & 4. Random 4K Write & Read
            var randWriteMBps: Double? = null
            var randWriteIops: Double? = null
            var randReadMBps: Double? = null
            var randReadIops: Double? = null
            var avgLatencyMs: Double? = null

            if (includeRandom4k) {
                val baseAfterSeq = 0.04f + phaseWeightSeqWrite + phaseWeightSeqRead
                val (rwMBps, rwIops, rwLatMs) = measurePosixRandom4kWrite(
                    file = tempFile,
                    fileSizeBytes = effectiveBytes,
                    opsCount = RANDOM_OPS_POSIX,
                    block = randomWritePattern,
                    flushWriteCache = flushWriteCache,
                ) { doneOps, instMBps, instIops ->
                    val p = doneOps.toFloat() / RANDOM_OPS_POSIX.toFloat()
                    emit(
                        SpeedTestPhase.RANDOM_WRITE,
                        p,
                        baseAfterSeq + p * phaseWeightRandWrite,
                        instMBps,
                        peakMBps,
                        instIops,
                        doneOps.toLong() * RANDOM_BLOCK_BYTES,
                        RANDOM_OPS_POSIX.toLong() * RANDOM_BLOCK_BYTES,
                        false,
                    )
                }
                randWriteMBps = rwMBps
                randWriteIops = rwIops

                val (rrMBps, rrIops, rrLatMs) = measurePosixRandom4kRead(
                    file = tempFile,
                    fileSizeBytes = effectiveBytes,
                    opsCount = RANDOM_OPS_POSIX,
                    preferDirectIo = seqReadOut.usedDirectIo,
                ) { doneOps, instMBps, instIops ->
                    val p = doneOps.toFloat() / RANDOM_OPS_POSIX.toFloat()
                    emit(
                        SpeedTestPhase.RANDOM_READ,
                        p,
                        baseAfterSeq + phaseWeightRandWrite + p * phaseWeightRandRead,
                        instMBps,
                        peakMBps,
                        instIops,
                        doneOps.toLong() * RANDOM_BLOCK_BYTES,
                        RANDOM_OPS_POSIX.toLong() * RANDOM_BLOCK_BYTES,
                        false,
                    )
                }
                randReadMBps = rrMBps
                randReadIops = rrIops
                avgLatencyMs = (rwLatMs + rrLatMs) / 2.0
            }

            emit(SpeedTestPhase.CLEANING_UP, 0.5f, 0.99f, 0.0, peakMBps, 0.0, 0L, 0L, false)

            val accessModeLabel = when {
                drive.isInternal && seqReadOut.usedDirectIo -> "Internal Direct I/O"
                drive.isInternal -> "Internal POSIX"
                seqReadOut.usedDirectIo -> "External Direct I/O"
                else -> "External POSIX"
            }

            val ioDetail = "write=${seqWriteOut.methodLabel}, read=${seqReadOut.methodLabel}"
            val note = buildResultNote(
                requestedBytes = requestedBytes,
                effectiveBytes = effectiveBytes,
                flushWriteCache = flushWriteCache,
                usedDirectIoRead = seqReadOut.usedDirectIo,
                usedColdFiles = false,
                readCacheAffected = seqReadOut.cacheAffected,
                readPasses = seqReadOut.passesCompleted,
                isSaf = false,
                usedRandomFallback = false,
            )

            return StorageSpeedTestResult(
                driveId = drive.id,
                driveLabel = drive.label,
                isInternal = drive.isInternal,
                accessModeLabel = accessModeLabel,
                testSizeBytes = effectiveBytes,
                flushWriteCache = flushWriteCache,
                usedDirectIoRead = seqReadOut.usedDirectIo,
                readCacheAffected = seqReadOut.cacheAffected,
                ioMethodDetail = ioDetail,
                seqWriteMBps = seqWriteOut.avgMBps,
                seqReadMBps = seqReadOut.avgMBps,
                random4kWriteMBps = randWriteMBps,
                random4kWriteIops = randWriteIops,
                random4kReadMBps = randReadMBps,
                random4kReadIops = randReadIops,
                avgRandomLatencyMs = avgLatencyMs,
                durationMs = (System.currentTimeMillis() - startWallMs).coerceAtLeast(1L),
                writeSamples = writeSamples.toList(),
                readSamples = readSamples.toList(),
                note = note,
            )
        } finally {
            runCatching { if (tempFile.exists()) tempFile.delete() }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // SAF USB Benchmark (attempts O_DIRECT, fadvise, periodic fdatasync, and cold-file read fallback)
    // ---------------------------------------------------------------------------------------------

    private suspend fun runSafBenchmark(
        drive: StorageDrive,
        treeUri: Uri,
        requestedBytes: Long,
        includeRandom4k: Boolean,
        flushWriteCache: Boolean,
        seqPattern: ByteArray,
        randomWritePattern: ByteArray,
        startWallMs: Long,
        writeSamples: List<Double>,
        readSamples: List<Double>,
        emit: (SpeedTestPhase, Float, Float, Double, Double, Double, Long, Long, Boolean) -> Unit,
    ): StorageSpeedTestResult {
        val resolver = context.contentResolver
        val safRepo = SafUsbRepository(context)
        val (_, liveFree) = safRepo.queryDriveSpace(treeUri)
        val availableBytes = if (liveFree > 0L) liveFree else drive.freeBytes
        val effectiveBytes = computeEffectiveTestSize(availableBytes, requestedBytes, drive.label)

        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        val tempName = ".folio_speedtest_${System.currentTimeMillis()}.tmp"
        val createdUri = DocumentsContract.createDocument(
            resolver,
            rootDocUri,
            "application/octet-stream",
            tempName,
        ) ?: throw IllegalStateException("Could not create temporary benchmark file on \"${drive.label}\".")

        val phaseWeightSeqWrite = if (includeRandom4k) 0.36f else 0.48f
        val phaseWeightSeqRead = if (includeRandom4k) 0.34f else 0.48f
        val phaseWeightRandWrite = 0.14f
        val phaseWeightRandRead = 0.12f

        var peakMBps = 0.0
        var usedRandomFallback = false
        try {
            // 1. Sequential Write (tries O_DIRECT on delegated SAF FD, else periodic 8 MB fdatasync + fadvise)
            val seqWriteOut = measureSafSequentialWrite(
                uri = createdUri,
                totalBytes = effectiveBytes,
                block = seqPattern,
                flushWriteCache = flushWriteCache,
            ) { written, instMBps ->
                if (instMBps > peakMBps) peakMBps = instMBps
                val p = (written.toFloat() / effectiveBytes.toFloat()).coerceIn(0f, 1f)
                emit(
                    SpeedTestPhase.SEQ_WRITE,
                    p,
                    0.04f + p * phaseWeightSeqWrite,
                    instMBps,
                    peakMBps,
                    0.0,
                    written,
                    effectiveBytes,
                    true,
                )
            }
            if (seqWriteOut.avgMBps > peakMBps) peakMBps = seqWriteOut.avgMBps

            // 2. Sequential Read (tries O_DIRECT -> fadvise -> cold existing USB files -> flagged cached fallback)
            val seqReadOut = measureSafSequentialRead(
                treeUri = treeUri,
                tempUri = createdUri,
                totalBytes = effectiveBytes,
                writeWasUncached = seqWriteOut.usedDirectIo || seqWriteOut.evictedCache,
            ) { phaseFraction, readBytes, totalPhaseBytes, instMBps, isCached ->
                if (!isCached && instMBps > peakMBps) peakMBps = instMBps
                emit(
                    SpeedTestPhase.SEQ_READ,
                    phaseFraction,
                    0.04f + phaseWeightSeqWrite + phaseFraction * phaseWeightSeqRead,
                    instMBps,
                    peakMBps,
                    0.0,
                    readBytes,
                    totalPhaseBytes,
                    true,
                )
            }
            if (!seqReadOut.cacheAffected && seqReadOut.avgMBps > peakMBps) {
                peakMBps = seqReadOut.avgMBps
            }

            // 3 & 4. Random 4K Write & Read
            var randWriteMBps: Double? = null
            var randWriteIops: Double? = null
            var randReadMBps: Double? = null
            var randReadIops: Double? = null
            var avgLatencyMs: Double? = null

            if (includeRandom4k) {
                val baseAfterSeq = 0.04f + phaseWeightSeqWrite + phaseWeightSeqRead
                val randomRes = runCatching {
                    measureSafRandom4k(
                        uri = createdUri,
                        fileSizeBytes = effectiveBytes,
                        opsCount = RANDOM_OPS_SAF,
                        writeBlock = randomWritePattern,
                        flushWriteCache = flushWriteCache,
                        onWriteProgress = { doneOps, instMBps, instIops ->
                            val p = doneOps.toFloat() / RANDOM_OPS_SAF.toFloat()
                            emit(
                                SpeedTestPhase.RANDOM_WRITE,
                                p,
                                baseAfterSeq + p * phaseWeightRandWrite,
                                instMBps,
                                peakMBps,
                                instIops,
                                doneOps.toLong() * RANDOM_BLOCK_BYTES,
                                RANDOM_OPS_SAF.toLong() * RANDOM_BLOCK_BYTES,
                                false,
                            )
                        },
                        onReadProgress = { doneOps, instMBps, instIops ->
                            val p = doneOps.toFloat() / RANDOM_OPS_SAF.toFloat()
                            emit(
                                SpeedTestPhase.RANDOM_READ,
                                p,
                                baseAfterSeq + phaseWeightRandWrite + p * phaseWeightRandRead,
                                instMBps,
                                peakMBps,
                                instIops,
                                doneOps.toLong() * RANDOM_BLOCK_BYTES,
                                RANDOM_OPS_SAF.toLong() * RANDOM_BLOCK_BYTES,
                                false,
                            )
                        },
                    )
                }.getOrNull()

                if (randomRes != null) {
                    randWriteMBps = randomRes.writeMBps
                    randWriteIops = randomRes.writeIops
                    randReadMBps = randomRes.readMBps
                    randReadIops = randomRes.readIops
                    avgLatencyMs = randomRes.avgLatencyMs
                } else {
                    usedRandomFallback = true
                }
            }

            emit(SpeedTestPhase.CLEANING_UP, 0.5f, 0.99f, 0.0, peakMBps, 0.0, 0L, 0L, false)

            val accessModeLabel = when {
                seqReadOut.usedDirectIo -> "USB Direct I/O"
                seqReadOut.usedColdFiles -> "USB SAF (Cold Read)"
                seqReadOut.cacheAffected -> "USB SAF (Cached Read)"
                else -> "USB SAF"
            }

            val ioDetail = "write=${seqWriteOut.methodLabel}, read=${seqReadOut.methodLabel}"
            val note = buildResultNote(
                requestedBytes = requestedBytes,
                effectiveBytes = effectiveBytes,
                flushWriteCache = flushWriteCache,
                usedDirectIoRead = seqReadOut.usedDirectIo,
                usedColdFiles = seqReadOut.usedColdFiles,
                readCacheAffected = seqReadOut.cacheAffected,
                readPasses = seqReadOut.passesCompleted,
                isSaf = true,
                usedRandomFallback = usedRandomFallback,
            )

            return StorageSpeedTestResult(
                driveId = drive.id,
                driveLabel = drive.label,
                isInternal = false,
                accessModeLabel = accessModeLabel,
                testSizeBytes = effectiveBytes,
                flushWriteCache = flushWriteCache,
                usedDirectIoRead = seqReadOut.usedDirectIo,
                readCacheAffected = seqReadOut.cacheAffected,
                ioMethodDetail = ioDetail,
                seqWriteMBps = seqWriteOut.avgMBps,
                seqReadMBps = seqReadOut.avgMBps,
                random4kWriteMBps = randWriteMBps,
                random4kWriteIops = randWriteIops,
                random4kReadMBps = randReadMBps,
                random4kReadIops = randReadIops,
                avgRandomLatencyMs = avgLatencyMs,
                durationMs = (System.currentTimeMillis() - startWallMs).coerceAtLeast(1L),
                writeSamples = writeSamples.toList(),
                readSamples = readSamples.toList(),
                note = note,
            )
        } finally {
            runCatching { DocumentsContract.deleteDocument(resolver, createdUri) }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // POSIX Sequential Write & Read
    // ---------------------------------------------------------------------------------------------

    private suspend fun measurePosixSequentialWrite(
        file: File,
        totalBytes: Long,
        block: ByteArray,
        flushWriteCache: Boolean,
        onTick: (written: Long, instMBps: Double) -> Unit,
    ): WriteBenchmarkOutput {
        if (flushWriteCache) {
            val directOut = tryDirectPosixSequentialWrite(file, totalBytes, block, onTick)
            if (directOut != null) return directOut
        }

        val ctx = currentCoroutineContext()
        val sampleByteStep = maxOf(SEQ_BLOCK_BYTES.toLong(), totalBytes / 24L)
        var written = 0L
        var windowBytes = 0L
        var bytesSinceSync = 0L
        var evicted = false
        val startNs = System.nanoTime()
        var windowStartNs = startNs

        FileOutputStream(file).use { fos ->
            while (written < totalBytes) {
                ctx.ensureActive()
                val toWrite = minOf(block.size.toLong(), totalBytes - written).toInt()
                fos.write(block, 0, toWrite)
                written += toWrite
                windowBytes += toWrite
                bytesSinceSync += toWrite

                val shouldSync = flushWriteCache && bytesSinceSync >= POSIX_FDATASYNC_STEP_BYTES
                if (shouldSync) {
                    runCatching { Os.fdatasync(fos.fd) }.onFailure { runCatching { fos.fd.sync() } }
                    bytesSinceSync = 0L
                }

                val nowNs = System.nanoTime()
                if (shouldSync || (!flushWriteCache && (nowNs - windowStartNs >= SAMPLE_INTERVAL_NS || windowBytes >= sampleByteStep))) {
                    val elapsedNs = (nowNs - windowStartNs).coerceAtLeast(1L)
                    val instMBps = bytesPerNsToMBps(windowBytes, elapsedNs)
                    onTick(written, instMBps)
                    windowStartNs = nowNs
                    windowBytes = 0L
                }
            }
            fos.flush()
            if (flushWriteCache) {
                runCatching { Os.fdatasync(fos.fd) }.onFailure { runCatching { fos.fd.sync() } }
            }
            evicted = StorageDirectIoHelper.tryEvictPageCache(fos.fd)
        }

        val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
        val avgMBps = bytesPerNsToMBps(written, totalNs)
        onTick(written, avgMBps)
        return WriteBenchmarkOutput(
            avgMBps = avgMBps,
            usedDirectIo = false,
            evictedCache = evicted,
            methodLabel = if (flushWriteCache) "POSIX fdatasync${if (evicted) "+fadvise" else ""}" else "POSIX buffered",
        )
    }

    private suspend fun tryDirectPosixSequentialWrite(
        file: File,
        totalBytes: Long,
        block: ByteArray,
        onTick: (written: Long, instMBps: Double) -> Unit,
    ): WriteBenchmarkOutput? {
        val ctx = currentCoroutineContext()
        val directFlag = StorageDirectIoHelper.linuxODirectFlag()
        val fd = runCatching {
            Os.open(
                file.absolutePath,
                OsConstants.O_WRONLY or OsConstants.O_CREAT or OsConstants.O_TRUNC or directFlag,
                0x180, // 0600
            )
        }.getOrNull() ?: return null

        val directBuf = StorageDirectIoHelper.allocatePageAlignedDirectBuffer(SEQ_BLOCK_BYTES)
        directBuf.clear()
        directBuf.put(block, 0, SEQ_BLOCK_BYTES)
        directBuf.flip()

        // Probe first 1 MB O_DIRECT write to verify alignment & filesystem support
        val startNs = System.nanoTime()
        val firstWritten = runCatching {
            var done = 0
            while (directBuf.hasRemaining()) {
                val n = Os.write(fd, directBuf)
                if (n <= 0) break
                done += n
            }
            done
        }.getOrElse {
            runCatching { Os.close(fd) }
            runCatching { file.delete() }
            return null
        }

        if (firstWritten != SEQ_BLOCK_BYTES) {
            runCatching { Os.close(fd) }
            runCatching { file.delete() }
            return null
        }

        try {
            val sampleByteStep = maxOf(SEQ_BLOCK_BYTES.toLong(), totalBytes / 24L)
            var written = firstWritten.toLong()
            var windowBytes = firstWritten.toLong()
            var windowStartNs = startNs

            while (written < totalBytes) {
                ctx.ensureActive()
                val toWrite = minOf(SEQ_BLOCK_BYTES.toLong(), totalBytes - written).toInt()
                directBuf.position(0)
                directBuf.limit(toWrite)
                var chunkWritten = 0
                while (directBuf.hasRemaining()) {
                    val n = Os.write(fd, directBuf)
                    if (n <= 0) break
                    chunkWritten += n
                }
                if (chunkWritten <= 0) break
                written += chunkWritten
                windowBytes += chunkWritten

                val nowNs = System.nanoTime()
                if (nowNs - windowStartNs >= SAMPLE_INTERVAL_NS || windowBytes >= sampleByteStep) {
                    val elapsedNs = (nowNs - windowStartNs).coerceAtLeast(1L)
                    onTick(written, bytesPerNsToMBps(windowBytes, elapsedNs))
                    windowStartNs = nowNs
                    windowBytes = 0L
                }
            }
            runCatching { Os.fdatasync(fd) }
            val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
            val avgMBps = bytesPerNsToMBps(written, totalNs)
            onTick(written, avgMBps)
            return WriteBenchmarkOutput(
                avgMBps = avgMBps,
                usedDirectIo = true,
                evictedCache = true,
                methodLabel = "POSIX O_DIRECT",
            )
        } finally {
            runCatching { Os.close(fd) }
        }
    }

    private suspend fun measurePosixSequentialRead(
        file: File,
        totalBytes: Long,
        writeWasUncached: Boolean,
        onTick: (phaseFraction: Float, bytesRead: Long, totalPhaseBytes: Long, instMBps: Double) -> Unit,
    ): ReadBenchmarkOutput {
        val directResult = tryDirectPosixSequentialRead(file, totalBytes, onTick)
        if (directResult != null) return directResult

        val ctx = currentCoroutineContext()
        val buffer = ByteArray(SEQ_BLOCK_BYTES)
        val sampleByteStep = maxOf(SEQ_BLOCK_BYTES.toLong(), totalBytes / 24L)
        var totalRead = 0L
        var windowBytes = 0L
        var evicted = false
        val startNs: Long
        var windowStartNs: Long

        FileInputStream(file).use { fis ->
            evicted = StorageDirectIoHelper.tryEvictPageCache(fis.fd)
            startNs = System.nanoTime()
            windowStartNs = startNs
            while (totalRead < totalBytes) {
                ctx.ensureActive()
                val read = fis.read(buffer)
                if (read == -1) break
                if (read == 0) continue
                totalRead += read
                windowBytes += read

                val nowNs = System.nanoTime()
                if (nowNs - windowStartNs >= SAMPLE_INTERVAL_NS || windowBytes >= sampleByteStep) {
                    val elapsedNs = (nowNs - windowStartNs).coerceAtLeast(1L)
                    val instMBps = bytesPerNsToMBps(windowBytes, elapsedNs)
                    val frac = (totalRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    onTick(frac, totalRead, totalBytes, instMBps)
                    windowStartNs = nowNs
                    windowBytes = 0L
                }
            }
        }
        if (totalRead <= 0L) {
            throw IllegalStateException("Sequential read returned 0 bytes from ${file.name}.")
        }
        val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
        val avgMBps = bytesPerNsToMBps(totalRead, totalNs)
        onTick(1f, totalRead, totalBytes, avgMBps)
        val isUncached = writeWasUncached || evicted
        return ReadBenchmarkOutput(
            avgMBps = avgMBps,
            usedDirectIo = false,
            usedColdFiles = false,
            cacheAffected = !isUncached,
            passesCompleted = 1,
            methodLabel = if (evicted) "POSIX fadvise" else if (writeWasUncached) "POSIX cold-after-ODirect" else "POSIX buffered (cached)",
        )
    }

    private suspend fun tryDirectPosixSequentialRead(
        file: File,
        totalBytes: Long,
        onTick: (phaseFraction: Float, bytesRead: Long, totalPhaseBytes: Long, instMBps: Double) -> Unit,
    ): ReadBenchmarkOutput? {
        val directFlag = StorageDirectIoHelper.linuxODirectFlag()
        val fd = runCatching {
            Os.open(file.absolutePath, OsConstants.O_RDONLY or directFlag, 0)
        }.getOrNull() ?: return null

        return try {
            runDirectReadLoop(
                fd = fd,
                totalBytes = totalBytes,
                methodName = "POSIX O_DIRECT",
                onTick = onTick,
            )
        } finally {
            runCatching { Os.close(fd) }
        }
    }

    /**
     * Shared page-aligned Linux O_DIRECT sequential read loop used by both POSIX and SAF FDs.
     */
    private suspend fun runDirectReadLoop(
        fd: FileDescriptor,
        totalBytes: Long,
        methodName: String,
        onTick: (phaseFraction: Float, bytesRead: Long, totalPhaseBytes: Long, instMBps: Double) -> Unit,
    ): ReadBenchmarkOutput? {
        val ctx = currentCoroutineContext()
        val directBuf = StorageDirectIoHelper.allocatePageAlignedDirectBuffer(SEQ_BLOCK_BYTES)
        runCatching { Os.lseek(fd, 0L, OsConstants.SEEK_SET) }

        val probeStartNs = System.nanoTime()
        val firstBlockRead = runCatching {
            directBuf.clear()
            var blockRead = 0
            while (directBuf.hasRemaining()) {
                val n = Os.read(fd, directBuf)
                if (n <= 0) break
                blockRead += n
            }
            blockRead
        }.getOrNull() ?: return null

        if (firstBlockRead <= 0) return null

        val sampleByteStep = maxOf(SEQ_BLOCK_BYTES.toLong(), totalBytes / 24L)
        var totalBytesRead = firstBlockRead.toLong()
        var passBytesRead = firstBlockRead.toLong()
        var windowBytes = firstBlockRead.toLong()
        val startNs = probeStartNs
        var windowStartNs = probeStartNs
        var passes = 1

        while (true) {
            while (passBytesRead < totalBytes) {
                ctx.ensureActive()
                directBuf.clear()
                val remainingInPass = (totalBytes - passBytesRead).coerceAtMost(SEQ_BLOCK_BYTES.toLong()).toInt()
                directBuf.limit(remainingInPass)
                var chunkRead = 0
                while (directBuf.hasRemaining()) {
                    val n = Os.read(fd, directBuf)
                    if (n <= 0) break
                    chunkRead += n
                }
                if (chunkRead <= 0) break

                passBytesRead += chunkRead
                totalBytesRead += chunkRead
                windowBytes += chunkRead

                val nowNs = System.nanoTime()
                if (nowNs - windowStartNs >= SAMPLE_INTERVAL_NS || windowBytes >= sampleByteStep) {
                    val elapsedWindowNs = (nowNs - windowStartNs).coerceAtLeast(1L)
                    val instMBps = bytesPerNsToMBps(windowBytes, elapsedWindowNs)
                    val elapsedTotalNs = (nowNs - startNs).coerceAtLeast(1L)
                    val passFrac = (passBytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    val timeFrac = (elapsedTotalNs.toFloat() / MIN_DIRECT_READ_DURATION_NS.toFloat()).coerceIn(0f, 1f)
                    val progressFrac = if (passes == 1 && elapsedTotalNs >= MIN_DIRECT_READ_DURATION_NS) {
                        passFrac
                    } else {
                        maxOf(passFrac * 0.5f, timeFrac).coerceIn(0f, 0.99f)
                    }
                    onTick(progressFrac, totalBytesRead, totalBytes * passes, instMBps)
                    windowStartNs = nowNs
                    windowBytes = 0L
                }
            }

            val elapsedTotalNs = System.nanoTime() - startNs
            if (elapsedTotalNs >= MIN_DIRECT_READ_DURATION_NS || passes >= MAX_DIRECT_READ_PASSES || passBytesRead < totalBytes) {
                break
            }

            Os.lseek(fd, 0L, OsConstants.SEEK_SET)
            passBytesRead = 0L
            passes++
        }

        if (totalBytesRead <= 0L) return null
        val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
        val avgMBps = bytesPerNsToMBps(totalBytesRead, totalNs)
        onTick(1f, totalBytesRead, totalBytesRead, avgMBps)
        return ReadBenchmarkOutput(
            avgMBps = avgMBps,
            usedDirectIo = true,
            usedColdFiles = false,
            cacheAffected = false,
            passesCompleted = passes,
            methodLabel = "$methodName (${passes}p)",
        )
    }

    // ---------------------------------------------------------------------------------------------
    // POSIX Random 4K Write & Read
    // ---------------------------------------------------------------------------------------------

    private suspend fun measurePosixRandom4kWrite(
        file: File,
        fileSizeBytes: Long,
        opsCount: Int,
        block: ByteArray,
        flushWriteCache: Boolean,
        onTick: (doneOps: Int, instMBps: Double, instIops: Double) -> Unit,
    ): Triple<Double, Double, Double> {
        if (flushWriteCache) {
            val direct = tryDirectPosixRandom4kWrite(file, fileSizeBytes, opsCount, block, onTick)
            if (direct != null) return direct
        }

        val ctx = currentCoroutineContext()
        val maxBlocks = (fileSizeBytes / RANDOM_BLOCK_BYTES).toInt().coerceAtLeast(1)
        val rng = Random(0x5A17_2026L)
        val startNs = System.nanoTime()
        var lastTickNs = startNs
        var windowOps = 0
        var completedOps = 0

        // "rwd" opens with O_DSYNC so random 4K writes hit flash instead of RAM page cache
        val mode = if (flushWriteCache) "rwd" else "rw"
        RandomAccessFile(file, mode).use { raf ->
            for (i in 1..opsCount) {
                ctx.ensureActive()
                val offset = rng.nextInt(maxBlocks).toLong() * RANDOM_BLOCK_BYTES
                raf.seek(offset)
                raf.write(block, 0, RANDOM_BLOCK_BYTES)
                completedOps = i
                windowOps++

                val nowNs = System.nanoTime()
                val timeBoxExceeded = i >= RANDOM_MIN_OPS && (nowNs - startNs) >= RANDOM_MAX_DURATION_NS
                if (nowNs - lastTickNs >= SAMPLE_INTERVAL_NS || i == opsCount || timeBoxExceeded) {
                    val elapsedNs = (nowNs - lastTickNs).coerceAtLeast(1L)
                    val instBytes = windowOps.toLong() * RANDOM_BLOCK_BYTES
                    val instMBps = bytesPerNsToMBps(instBytes, elapsedNs)
                    val instIops = windowOps.toDouble() / (elapsedNs / 1_000_000_000.0)
                    onTick(if (timeBoxExceeded) opsCount else i, instMBps, instIops)
                    lastTickNs = nowNs
                    windowOps = 0
                    if (timeBoxExceeded) break
                }
            }
            if (flushWriteCache) {
                runCatching { Os.fdatasync(raf.fd) }
            }
        }

        val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
        val totalBytes = completedOps.toLong() * RANDOM_BLOCK_BYTES
        val avgMBps = bytesPerNsToMBps(totalBytes, totalNs)
        val iops = completedOps.toDouble() / (totalNs / 1_000_000_000.0)
        val avgLatMs = (totalNs / 1_000_000.0) / completedOps.coerceAtLeast(1).toDouble()
        return Triple(avgMBps, iops, avgLatMs)
    }

    private suspend fun tryDirectPosixRandom4kWrite(
        file: File,
        fileSizeBytes: Long,
        opsCount: Int,
        block: ByteArray,
        onTick: (doneOps: Int, instMBps: Double, instIops: Double) -> Unit,
    ): Triple<Double, Double, Double>? {
        val ctx = currentCoroutineContext()
        val directFlag = StorageDirectIoHelper.linuxODirectFlag()
        val fd = runCatching {
            Os.open(file.absolutePath, OsConstants.O_RDWR or directFlag, 0)
        }.getOrNull() ?: return null

        val direct4k = StorageDirectIoHelper.allocatePageAlignedDirectBuffer(RANDOM_BLOCK_BYTES)
        direct4k.clear()
        direct4k.put(block, 0, RANDOM_BLOCK_BYTES)
        direct4k.flip()

        val maxBlocks = (fileSizeBytes / RANDOM_BLOCK_BYTES).toInt().coerceAtLeast(1)
        val rng = Random(0x5A17_2026L)

        try {
            val startNs = System.nanoTime()
            var lastTickNs = startNs
            var windowOps = 0
            var completedOps = 0

            for (i in 1..opsCount) {
                ctx.ensureActive()
                val offset = rng.nextInt(maxBlocks).toLong() * RANDOM_BLOCK_BYTES
                direct4k.rewind()
                var writePos = offset
                while (direct4k.hasRemaining()) {
                    val n = runCatching { Os.pwrite(fd, direct4k, writePos) }.getOrElse {
                        if (i == 1) return null else throw it
                    }
                    if (n <= 0) break
                    writePos += n
                }
                completedOps = i
                windowOps++

                val nowNs = System.nanoTime()
                val timeBoxExceeded = i >= RANDOM_MIN_OPS && (nowNs - startNs) >= RANDOM_MAX_DURATION_NS
                if (nowNs - lastTickNs >= SAMPLE_INTERVAL_NS || i == opsCount || timeBoxExceeded) {
                    val elapsedNs = (nowNs - lastTickNs).coerceAtLeast(1L)
                    val instBytes = windowOps.toLong() * RANDOM_BLOCK_BYTES
                    val instMBps = bytesPerNsToMBps(instBytes, elapsedNs)
                    val instIops = windowOps.toDouble() / (elapsedNs / 1_000_000_000.0)
                    onTick(if (timeBoxExceeded) opsCount else i, instMBps, instIops)
                    lastTickNs = nowNs
                    windowOps = 0
                    if (timeBoxExceeded) break
                }
            }
            runCatching { Os.fdatasync(fd) }

            val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
            val totalBytes = completedOps.toLong() * RANDOM_BLOCK_BYTES
            val avgMBps = bytesPerNsToMBps(totalBytes, totalNs)
            val iops = completedOps.toDouble() / (totalNs / 1_000_000_000.0)
            val avgLatMs = (totalNs / 1_000_000.0) / completedOps.coerceAtLeast(1).toDouble()
            return Triple(avgMBps, iops, avgLatMs)
        } finally {
            runCatching { Os.close(fd) }
        }
    }

    private suspend fun measurePosixRandom4kRead(
        file: File,
        fileSizeBytes: Long,
        opsCount: Int,
        preferDirectIo: Boolean,
        onTick: (doneOps: Int, instMBps: Double, instIops: Double) -> Unit,
    ): Triple<Double, Double, Double> {
        if (preferDirectIo) {
            val direct = tryDirectPosixRandom4kRead(file, fileSizeBytes, opsCount, onTick)
            if (direct != null) return direct
        }

        val ctx = currentCoroutineContext()
        val maxBlocks = (fileSizeBytes / RANDOM_BLOCK_BYTES).toInt().coerceAtLeast(1)
        val rng = Random(0x9C31_4096L)
        val buffer = ByteArray(RANDOM_BLOCK_BYTES)
        val startNs = System.nanoTime()
        var lastTickNs = startNs
        var windowOps = 0
        var completedOps = 0

        RandomAccessFile(file, "r").use { raf ->
            StorageDirectIoHelper.tryEvictPageCache(raf.fd)
            for (i in 1..opsCount) {
                ctx.ensureActive()
                val offset = rng.nextInt(maxBlocks).toLong() * RANDOM_BLOCK_BYTES
                raf.seek(offset)
                raf.readFully(buffer)
                completedOps = i
                windowOps++

                val nowNs = System.nanoTime()
                val timeBoxExceeded = i >= RANDOM_MIN_OPS && (nowNs - startNs) >= RANDOM_MAX_DURATION_NS
                if (nowNs - lastTickNs >= SAMPLE_INTERVAL_NS || i == opsCount || timeBoxExceeded) {
                    val elapsedNs = (nowNs - lastTickNs).coerceAtLeast(1L)
                    val instBytes = windowOps.toLong() * RANDOM_BLOCK_BYTES
                    val instMBps = bytesPerNsToMBps(instBytes, elapsedNs)
                    val instIops = windowOps.toDouble() / (elapsedNs / 1_000_000_000.0)
                    onTick(if (timeBoxExceeded) opsCount else i, instMBps, instIops)
                    lastTickNs = nowNs
                    windowOps = 0
                    if (timeBoxExceeded) break
                }
            }
        }

        val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
        val totalBytes = completedOps.toLong() * RANDOM_BLOCK_BYTES
        val avgMBps = bytesPerNsToMBps(totalBytes, totalNs)
        val iops = completedOps.toDouble() / (totalNs / 1_000_000_000.0)
        val avgLatMs = (totalNs / 1_000_000.0) / completedOps.coerceAtLeast(1).toDouble()
        return Triple(avgMBps, iops, avgLatMs)
    }

    private suspend fun tryDirectPosixRandom4kRead(
        file: File,
        fileSizeBytes: Long,
        opsCount: Int,
        onTick: (doneOps: Int, instMBps: Double, instIops: Double) -> Unit,
    ): Triple<Double, Double, Double>? {
        val ctx = currentCoroutineContext()
        val fd = runCatching {
            Os.open(file.absolutePath, OsConstants.O_RDONLY or StorageDirectIoHelper.linuxODirectFlag(), 0)
        }.getOrNull() ?: return null

        val direct4k = StorageDirectIoHelper.allocatePageAlignedDirectBuffer(RANDOM_BLOCK_BYTES)
        val maxBlocks = (fileSizeBytes / RANDOM_BLOCK_BYTES).toInt().coerceAtLeast(1)
        val rng = Random(0x9C31_4096L)

        try {
            val startNs = System.nanoTime()
            var lastTickNs = startNs
            var windowOps = 0
            var completedOps = 0

            for (i in 1..opsCount) {
                ctx.ensureActive()
                val offset = rng.nextInt(maxBlocks).toLong() * RANDOM_BLOCK_BYTES
                direct4k.clear()
                var readPos = offset
                while (direct4k.hasRemaining()) {
                    val n = runCatching { Os.pread(fd, direct4k, readPos) }.getOrElse {
                        if (i == 1) return null else throw it
                    }
                    if (n <= 0) break
                    readPos += n
                }
                completedOps = i
                windowOps++

                val nowNs = System.nanoTime()
                val timeBoxExceeded = i >= RANDOM_MIN_OPS && (nowNs - startNs) >= RANDOM_MAX_DURATION_NS
                if (nowNs - lastTickNs >= SAMPLE_INTERVAL_NS || i == opsCount || timeBoxExceeded) {
                    val elapsedNs = (nowNs - lastTickNs).coerceAtLeast(1L)
                    val instBytes = windowOps.toLong() * RANDOM_BLOCK_BYTES
                    val instMBps = bytesPerNsToMBps(instBytes, elapsedNs)
                    val instIops = windowOps.toDouble() / (elapsedNs / 1_000_000_000.0)
                    onTick(if (timeBoxExceeded) opsCount else i, instMBps, instIops)
                    lastTickNs = nowNs
                    windowOps = 0
                    if (timeBoxExceeded) break
                }
            }

            val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
            val totalBytes = completedOps.toLong() * RANDOM_BLOCK_BYTES
            val avgMBps = bytesPerNsToMBps(totalBytes, totalNs)
            val iops = completedOps.toDouble() / (totalNs / 1_000_000_000.0)
            val avgLatMs = (totalNs / 1_000_000.0) / completedOps.coerceAtLeast(1).toDouble()
            return Triple(avgMBps, iops, avgLatMs)
        } finally {
            runCatching { Os.close(fd) }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // SAF Sequential Write & Read (Uncached O_DIRECT -> fadvise -> Cold-File Read -> Honest Flag)
    // ---------------------------------------------------------------------------------------------

    private suspend fun measureSafSequentialWrite(
        uri: Uri,
        totalBytes: Long,
        block: ByteArray,
        flushWriteCache: Boolean,
        onTick: (written: Long, instMBps: Double) -> Unit,
    ): WriteBenchmarkOutput {
        val ctx = currentCoroutineContext()
        val resolver = context.contentResolver
        val sampleByteStep = maxOf(SEQ_BLOCK_BYTES.toLong(), totalBytes / 24L)

        val pfd: ParcelFileDescriptor? = runCatching { resolver.openFileDescriptor(uri, "wt") }.getOrNull()
            ?: runCatching { resolver.openFileDescriptor(uri, "rw") }.getOrNull()
            ?: runCatching { resolver.openFileDescriptor(uri, "w") }.getOrNull()

        if (pfd != null) {
            pfd.use { descriptor ->
                // 1. Try O_DIRECT write through the SAF ParcelFileDescriptor (zero page-cache pollution!)
                if (flushWriteCache) {
                    val directAttempt = StorageDirectIoHelper.tryOpenDirectFromParcelFd(
                        pfd = descriptor,
                        openAccessMode = OsConstants.O_WRONLY,
                    )
                    val handle = directAttempt.handle
                    if (handle != null) {
                        val directRes = try {
                            tryDirectWriteOnFd(
                                fd = handle.fd,
                                totalBytes = totalBytes,
                                block = block,
                                methodLabel = "SAF ${handle.method}",
                                onTick = onTick,
                            )
                        } finally {
                            handle.closeQuietly()
                        }
                        if (directRes != null) return directRes
                    }
                }

                // 2. Fallback: SAF FileOutputStream with periodic 8 MB Os.fdatasync so write speed & peaks are genuine
                var written = 0L
                var windowBytes = 0L
                var bytesSinceSync = 0L
                val startNs = System.nanoTime()
                var windowStartNs = startNs
                runCatching { Os.lseek(descriptor.fileDescriptor, 0L, OsConstants.SEEK_SET) }

                FileOutputStream(descriptor.fileDescriptor).use { fos ->
                    while (written < totalBytes) {
                        ctx.ensureActive()
                        val toWrite = minOf(block.size.toLong(), totalBytes - written).toInt()
                        fos.write(block, 0, toWrite)
                        written += toWrite
                        windowBytes += toWrite
                        bytesSinceSync += toWrite

                        val shouldSync = flushWriteCache && bytesSinceSync >= SAF_FDATASYNC_STEP_BYTES
                        if (shouldSync) {
                            runCatching { Os.fdatasync(descriptor.fileDescriptor) }
                                .onFailure { runCatching { descriptor.fileDescriptor.sync() } }
                            bytesSinceSync = 0L
                        }

                        val nowNs = System.nanoTime()
                        if (shouldSync || (!flushWriteCache && (nowNs - windowStartNs >= SAMPLE_INTERVAL_NS || windowBytes >= sampleByteStep))) {
                            val elapsedNs = (nowNs - windowStartNs).coerceAtLeast(1L)
                            val instMBps = bytesPerNsToMBps(windowBytes, elapsedNs)
                            onTick(written, instMBps)
                            windowStartNs = nowNs
                            windowBytes = 0L
                        }
                    }
                    fos.flush()
                    if (flushWriteCache) {
                        runCatching { Os.fdatasync(descriptor.fileDescriptor) }
                            .onFailure { runCatching { descriptor.fileDescriptor.sync() } }
                    }
                }
                val evicted = StorageDirectIoHelper.tryEvictPageCache(descriptor.fileDescriptor)
                val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
                val avgMBps = bytesPerNsToMBps(written, totalNs)
                onTick(written, avgMBps)
                return WriteBenchmarkOutput(
                    avgMBps = avgMBps,
                    usedDirectIo = false,
                    evictedCache = evicted,
                    methodLabel = if (flushWriteCache) "SAF fdatasync${if (evicted) "+fadvise" else ""}" else "SAF buffered",
                )
            }
        } else {
            var written = 0L
            var windowBytes = 0L
            val startNs = System.nanoTime()
            var windowStartNs = startNs
            val out = resolver.openOutputStream(uri, "w")
                ?: throw IllegalStateException("Could not open output stream on USB drive.")
            out.use { stream ->
                while (written < totalBytes) {
                    ctx.ensureActive()
                    val toWrite = minOf(block.size.toLong(), totalBytes - written).toInt()
                    stream.write(block, 0, toWrite)
                    written += toWrite
                    windowBytes += toWrite

                    val nowNs = System.nanoTime()
                    if (nowNs - windowStartNs >= SAMPLE_INTERVAL_NS || windowBytes >= sampleByteStep) {
                        val elapsedNs = (nowNs - windowStartNs).coerceAtLeast(1L)
                        onTick(written, bytesPerNsToMBps(windowBytes, elapsedNs))
                        windowStartNs = nowNs
                        windowBytes = 0L
                    }
                }
                stream.flush()
            }
            val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
            val avgMBps = bytesPerNsToMBps(written, totalNs)
            onTick(written, avgMBps)
            return WriteBenchmarkOutput(
                avgMBps = avgMBps,
                usedDirectIo = false,
                evictedCache = false,
                methodLabel = "SAF stream",
            )
        }
    }

    private suspend fun tryDirectWriteOnFd(
        fd: FileDescriptor,
        totalBytes: Long,
        block: ByteArray,
        methodLabel: String,
        onTick: (written: Long, instMBps: Double) -> Unit,
    ): WriteBenchmarkOutput? {
        val ctx = currentCoroutineContext()
        val directBuf = StorageDirectIoHelper.allocatePageAlignedDirectBuffer(SEQ_BLOCK_BYTES)
        directBuf.clear()
        directBuf.put(block, 0, SEQ_BLOCK_BYTES)
        directBuf.flip()

        runCatching { Os.lseek(fd, 0L, OsConstants.SEEK_SET) }
        val startNs = System.nanoTime()
        val firstWritten = runCatching {
            var done = 0
            while (directBuf.hasRemaining()) {
                val n = Os.write(fd, directBuf)
                if (n <= 0) break
                done += n
            }
            done
        }.getOrNull() ?: return null

        if (firstWritten != SEQ_BLOCK_BYTES) return null

        val sampleByteStep = maxOf(SEQ_BLOCK_BYTES.toLong(), totalBytes / 24L)
        var written = firstWritten.toLong()
        var windowBytes = firstWritten.toLong()
        var windowStartNs = startNs

        while (written < totalBytes) {
            ctx.ensureActive()
            val toWrite = minOf(SEQ_BLOCK_BYTES.toLong(), totalBytes - written).toInt()
            directBuf.position(0)
            directBuf.limit(toWrite)
            var chunkWritten = 0
            while (directBuf.hasRemaining()) {
                val n = Os.write(fd, directBuf)
                if (n <= 0) break
                chunkWritten += n
            }
            if (chunkWritten <= 0) break
            written += chunkWritten
            windowBytes += chunkWritten

            val nowNs = System.nanoTime()
            if (nowNs - windowStartNs >= SAMPLE_INTERVAL_NS || windowBytes >= sampleByteStep) {
                val elapsedNs = (nowNs - windowStartNs).coerceAtLeast(1L)
                onTick(written, bytesPerNsToMBps(windowBytes, elapsedNs))
                windowStartNs = nowNs
                windowBytes = 0L
            }
        }

        runCatching { Os.fdatasync(fd) }
        val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
        val avgMBps = bytesPerNsToMBps(written, totalNs)
        onTick(written, avgMBps)
        return WriteBenchmarkOutput(
            avgMBps = avgMBps,
            usedDirectIo = true,
            evictedCache = true,
            methodLabel = methodLabel,
        )
    }

    private suspend fun measureSafSequentialRead(
        treeUri: Uri,
        tempUri: Uri,
        totalBytes: Long,
        writeWasUncached: Boolean,
        onTick: (phaseFraction: Float, readBytes: Long, totalPhaseBytes: Long, instMBps: Double, isCached: Boolean) -> Unit,
    ): ReadBenchmarkOutput {
        val ctx = currentCoroutineContext()
        val resolver = context.contentResolver
        var directFailureDiag: String? = null
        var resolvedTargetPath: String? = null
        var evictedCache = false

        // Strategy 1 & 2: Try O_DIRECT or posix_fadvise on the SAF ParcelFileDescriptor
        val pfd = runCatching { resolver.openFileDescriptor(tempUri, "r") }.getOrNull()
        if (pfd != null) {
            pfd.use { descriptor ->
                evictedCache = StorageDirectIoHelper.tryEvictPageCache(descriptor.fileDescriptor)
                val attempt = StorageDirectIoHelper.tryOpenDirectFromParcelFd(
                    pfd = descriptor,
                    openAccessMode = OsConstants.O_RDONLY,
                )
                directFailureDiag = attempt.failureReason
                resolvedTargetPath = attempt.resolvedPath

                val handle = attempt.handle
                if (handle != null) {
                    val directOut = try {
                        runDirectReadLoop(
                            fd = handle.fd,
                            totalBytes = totalBytes,
                            methodName = "SAF ${handle.method}",
                            onTick = { frac, bytesRead, totalPhaseBytes, instMBps ->
                                onTick(frac, bytesRead, totalPhaseBytes, instMBps, false)
                            },
                        )
                    } finally {
                        handle.closeQuietly()
                    }
                    if (directOut != null) return directOut
                }
            }
        }

        // Strategy 3: If Android blocked BOTH O_DIRECT & posix_fadvise on SAF (so our temp file is
        // guaranteed to sit 100% hot in RAM page cache!), read existing COLD files on this USB drive
        // so we measure genuine physical USB 3.0 hardware read speed instead of RAM memcpy!
        val tempFileIsUncached = writeWasUncached || evictedCache
        if (!tempFileIsUncached) {
            val coldTarget = totalBytes.coerceIn(MIN_COLD_READ_BYTES, MAX_COLD_READ_BYTES)
            val coldFiles = StorageDirectIoHelper.findColdSafFiles(
                context = context,
                treeUri = treeUri,
                targetTotalBytes = coldTarget,
            )
            val totalColdBytesAvailable = coldFiles.sumOf { it.sizeBytes }
            if (totalColdBytesAvailable >= MIN_COLD_READ_BYTES) {
                val coldOut = measureSafColdFilesRead(
                    coldFiles = coldFiles,
                    maxBytesToRead = minOf(coldTarget, totalColdBytesAvailable),
                    onTick = { frac, bytesRead, totalPhaseBytes, instMBps ->
                        onTick(frac, bytesRead, totalPhaseBytes, instMBps, false)
                    },
                )
                if (coldOut != null) return coldOut
            }
        }

        // Strategy 4: Standard SAF read on the temp file (honestly flagged if RAM-cached!)
        val buffer = ByteArray(SEQ_BLOCK_BYTES)
        val sampleByteStep = maxOf(SEQ_BLOCK_BYTES.toLong(), totalBytes / 24L)
        var totalRead = 0L
        var windowBytes = 0L
        val isCachedFallback = !tempFileIsUncached
        val startNs = System.nanoTime()
        var windowStartNs = startNs

        val readPfd = runCatching { resolver.openFileDescriptor(tempUri, "r") }.getOrNull()
        if (readPfd != null) {
            readPfd.use { descriptor ->
                FileInputStream(descriptor.fileDescriptor).use { fis ->
                    while (totalRead < totalBytes) {
                        ctx.ensureActive()
                        val read = fis.read(buffer)
                        if (read == -1) break
                        if (read == 0) continue
                        totalRead += read
                        windowBytes += read

                        val nowNs = System.nanoTime()
                        if (nowNs - windowStartNs >= SAMPLE_INTERVAL_NS || windowBytes >= sampleByteStep) {
                            val elapsedNs = (nowNs - windowStartNs).coerceAtLeast(1L)
                            val instMBps = bytesPerNsToMBps(windowBytes, elapsedNs)
                            val frac = (totalRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            onTick(frac, totalRead.coerceAtMost(totalBytes), totalBytes, instMBps, isCachedFallback)
                            windowStartNs = nowNs
                            windowBytes = 0L
                        }
                    }
                }
            }
        } else {
            val input = resolver.openInputStream(tempUri)
                ?: throw IllegalStateException("Could not open input stream on USB drive.")
            input.use { ins ->
                while (totalRead < totalBytes) {
                    ctx.ensureActive()
                    val read = ins.read(buffer)
                    if (read == -1) break
                    if (read == 0) continue
                    totalRead += read
                    windowBytes += read

                    val nowNs = System.nanoTime()
                    if (nowNs - windowStartNs >= SAMPLE_INTERVAL_NS || windowBytes >= sampleByteStep) {
                        val elapsedNs = (nowNs - windowStartNs).coerceAtLeast(1L)
                        val instMBps = bytesPerNsToMBps(windowBytes, elapsedNs)
                        val frac = (totalRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        onTick(frac, totalRead.coerceAtMost(totalBytes), totalBytes, instMBps, isCachedFallback)
                        windowStartNs = nowNs
                        windowBytes = 0L
                    }
                }
            }
        }

        if (totalRead <= 0L) {
            throw IllegalStateException("Sequential read returned 0 bytes from USB drive.")
        }
        val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
        val avgMBps = bytesPerNsToMBps(totalRead, totalNs)
        onTick(1f, totalRead.coerceAtMost(totalBytes), totalBytes, avgMBps, isCachedFallback)

        val diagSuffix = buildString {
            if (!resolvedTargetPath.isNullOrBlank()) append(" fd=$resolvedTargetPath")
            if (!directFailureDiag.isNullOrBlank()) append(" [$directFailureDiag]")
        }
        return ReadBenchmarkOutput(
            avgMBps = avgMBps,
            usedDirectIo = false,
            usedColdFiles = false,
            cacheAffected = isCachedFallback,
            passesCompleted = 1,
            methodLabel = when {
                evictedCache -> "SAF fadvise"
                writeWasUncached -> "SAF cold-after-ODirect"
                else -> "SAF buffered-cached$diagSuffix"
            },
        )
    }

    private suspend fun measureSafColdFilesRead(
        coldFiles: List<StorageDirectIoHelper.ColdSafFile>,
        maxBytesToRead: Long,
        onTick: (phaseFraction: Float, bytesRead: Long, totalPhaseBytes: Long, instMBps: Double) -> Unit,
    ): ReadBenchmarkOutput? {
        val ctx = currentCoroutineContext()
        val resolver = context.contentResolver
        val buffer = ByteArray(SEQ_BLOCK_BYTES)
        val sampleByteStep = maxOf(SEQ_BLOCK_BYTES.toLong(), maxBytesToRead / 24L)

        var totalRead = 0L
        var windowBytes = 0L
        var filesRead = 0
        val startNs = System.nanoTime()
        var windowStartNs = startNs

        for (coldFile in coldFiles) {
            if (totalRead >= maxBytesToRead) break
            ctx.ensureActive()
            StorageDirectIoHelper.markSafUriWarmed(coldFile.uri)
            val pfd = runCatching { resolver.openFileDescriptor(coldFile.uri, "r") }.getOrNull() ?: continue
            var readFromThisFile = 0L
            pfd.use { descriptor ->
                FileInputStream(descriptor.fileDescriptor).use { fis ->
                    while (totalRead < maxBytesToRead) {
                        ctx.ensureActive()
                        val maxChunk = minOf(buffer.size.toLong(), maxBytesToRead - totalRead).toInt()
                        val read = fis.read(buffer, 0, maxChunk)
                        if (read == -1) break
                        if (read == 0) continue
                        totalRead += read
                        readFromThisFile += read
                        windowBytes += read

                        val nowNs = System.nanoTime()
                        if (nowNs - windowStartNs >= SAMPLE_INTERVAL_NS || windowBytes >= sampleByteStep) {
                            val elapsedNs = (nowNs - windowStartNs).coerceAtLeast(1L)
                            val instMBps = bytesPerNsToMBps(windowBytes, elapsedNs)
                            val frac = (totalRead.toFloat() / maxBytesToRead.toFloat()).coerceIn(0f, 1f)
                            onTick(frac, totalRead, maxBytesToRead, instMBps)
                            windowStartNs = nowNs
                            windowBytes = 0L
                        }
                    }
                }
            }
            if (readFromThisFile > 0L) filesRead++
        }

        if (totalRead < MIN_COLD_READ_BYTES) return null
        val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
        val avgMBps = bytesPerNsToMBps(totalRead, totalNs)
        onTick(1f, totalRead, totalRead, avgMBps)
        return ReadBenchmarkOutput(
            avgMBps = avgMBps,
            usedDirectIo = false,
            usedColdFiles = true,
            cacheAffected = false,
            passesCompleted = 1,
            methodLabel = "SAF cold-file read ($filesRead file(s), ${formatFileSize(totalRead)})",
        )
    }

    // ---------------------------------------------------------------------------------------------
    // SAF Random 4K Write & Read (with periodic fdatasync & time-boxing)
    // ---------------------------------------------------------------------------------------------

    private suspend fun measureSafRandom4k(
        uri: Uri,
        fileSizeBytes: Long,
        opsCount: Int,
        writeBlock: ByteArray,
        flushWriteCache: Boolean,
        onWriteProgress: (Int, Double, Double) -> Unit,
        onReadProgress: (Int, Double, Double) -> Unit,
    ): Random4kMetrics {
        val ctx = currentCoroutineContext()
        val resolver = context.contentResolver
        val maxBlocks = (fileSizeBytes / RANDOM_BLOCK_BYTES).toInt().coerceAtLeast(1)

        // Random 4K Write via seekable FileChannel (with periodic fdatasync so writes hit flash)
        val writeStartNs = System.nanoTime()
        var writeLastTickNs = writeStartNs
        var writeWindowOps = 0
        var writeCompletedOps = 0
        val writeRng = Random(0x5A17_2026L)
        val writeBuf = ByteBuffer.wrap(writeBlock)

        resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
            FileOutputStream(pfd.fileDescriptor).channel.use { ch: FileChannel ->
                for (i in 1..opsCount) {
                    ctx.ensureActive()
                    val offset = writeRng.nextInt(maxBlocks).toLong() * RANDOM_BLOCK_BYTES
                    writeBuf.clear()
                    var writtenPos = offset
                    while (writeBuf.hasRemaining()) {
                        val n = ch.write(writeBuf, writtenPos)
                        if (n <= 0) break
                        writtenPos += n
                    }
                    writeCompletedOps = i
                    writeWindowOps++

                    if (flushWriteCache && (i % 8 == 0 || i == opsCount)) {
                        runCatching { Os.fdatasync(pfd.fileDescriptor) }
                            .onFailure { runCatching { ch.force(false) } }
                    }

                    val nowNs = System.nanoTime()
                    val timeBoxExceeded = i >= RANDOM_MIN_OPS && (nowNs - writeStartNs) >= RANDOM_MAX_DURATION_NS
                    if (nowNs - writeLastTickNs >= SAMPLE_INTERVAL_NS || i == opsCount || timeBoxExceeded) {
                        val elapsedNs = (nowNs - writeLastTickNs).coerceAtLeast(1L)
                        val instMBps = bytesPerNsToMBps(writeWindowOps.toLong() * RANDOM_BLOCK_BYTES, elapsedNs)
                        val instIops = writeWindowOps.toDouble() / (elapsedNs / 1_000_000_000.0)
                        onWriteProgress(if (timeBoxExceeded) opsCount else i, instMBps, instIops)
                        writeLastTickNs = nowNs
                        writeWindowOps = 0
                        if (timeBoxExceeded) break
                    }
                }
                if (flushWriteCache) {
                    runCatching { Os.fdatasync(pfd.fileDescriptor) }
                        .onFailure { runCatching { ch.force(false) } }
                }
            }
            StorageDirectIoHelper.tryEvictPageCache(pfd.fileDescriptor)
        } ?: error("SAF provider does not support seekable random write")

        val writeTotalNs = (System.nanoTime() - writeStartNs).coerceAtLeast(1L)
        val writeMBps = bytesPerNsToMBps(writeCompletedOps.toLong() * RANDOM_BLOCK_BYTES, writeTotalNs)
        val writeIops = writeCompletedOps.toDouble() / (writeTotalNs / 1_000_000_000.0)
        val writeLatMs = (writeTotalNs / 1_000_000.0) / writeCompletedOps.coerceAtLeast(1).toDouble()

        // Random 4K Read (tries O_DIRECT on delegated FD first, else seekable FileChannel)
        val readStartNs = System.nanoTime()
        var readLastTickNs = readStartNs
        var readWindowOps = 0
        var readCompletedOps = 0
        val readRng = Random(0x9C31_4096L)

        resolver.openFileDescriptor(uri, "r")?.use { pfd ->
            StorageDirectIoHelper.tryEvictPageCache(pfd.fileDescriptor)
            val directAttempt = StorageDirectIoHelper.tryOpenDirectFromParcelFd(pfd, OsConstants.O_RDONLY)
            val directHandle = directAttempt.handle
            var directSucceeded = false
            if (directHandle != null) {
                try {
                    val direct4k = StorageDirectIoHelper.allocatePageAlignedDirectBuffer(RANDOM_BLOCK_BYTES)
                    for (i in 1..opsCount) {
                        ctx.ensureActive()
                        val offset = readRng.nextInt(maxBlocks).toLong() * RANDOM_BLOCK_BYTES
                        direct4k.clear()
                        var readPos = offset
                        while (direct4k.hasRemaining()) {
                            val n = runCatching { Os.pread(directHandle.fd, direct4k, readPos) }.getOrNull() ?: -1
                            if (n <= 0) break
                            readPos += n
                        }
                        if (i == 1 && direct4k.position() == 0) break
                        directSucceeded = true
                        readCompletedOps = i
                        readWindowOps++

                        val nowNs = System.nanoTime()
                        val timeBoxExceeded = i >= RANDOM_MIN_OPS && (nowNs - readStartNs) >= RANDOM_MAX_DURATION_NS
                        if (nowNs - readLastTickNs >= SAMPLE_INTERVAL_NS || i == opsCount || timeBoxExceeded) {
                            val elapsedNs = (nowNs - readLastTickNs).coerceAtLeast(1L)
                            val instMBps = bytesPerNsToMBps(readWindowOps.toLong() * RANDOM_BLOCK_BYTES, elapsedNs)
                            val instIops = readWindowOps.toDouble() / (elapsedNs / 1_000_000_000.0)
                            onReadProgress(if (timeBoxExceeded) opsCount else i, instMBps, instIops)
                            readLastTickNs = nowNs
                            readWindowOps = 0
                            if (timeBoxExceeded) break
                        }
                    }
                } finally {
                    directHandle.closeQuietly()
                }
            }

            if (!directSucceeded) {
                readCompletedOps = 0
                readWindowOps = 0
                val fallbackRng = Random(0x9C31_4096L)
                val readBuf = ByteBuffer.allocate(RANDOM_BLOCK_BYTES)
                FileInputStream(pfd.fileDescriptor).channel.use { ch: FileChannel ->
                    for (i in 1..opsCount) {
                        ctx.ensureActive()
                        val offset = fallbackRng.nextInt(maxBlocks).toLong() * RANDOM_BLOCK_BYTES
                        readBuf.clear()
                        var readPos = offset
                        while (readBuf.hasRemaining()) {
                            val n = ch.read(readBuf, readPos)
                            if (n <= 0) break
                            readPos += n
                        }
                        readCompletedOps = i
                        readWindowOps++

                        val nowNs = System.nanoTime()
                        val timeBoxExceeded = i >= RANDOM_MIN_OPS && (nowNs - readStartNs) >= RANDOM_MAX_DURATION_NS
                        if (nowNs - readLastTickNs >= SAMPLE_INTERVAL_NS || i == opsCount || timeBoxExceeded) {
                            val elapsedNs = (nowNs - readLastTickNs).coerceAtLeast(1L)
                            val instMBps = bytesPerNsToMBps(readWindowOps.toLong() * RANDOM_BLOCK_BYTES, elapsedNs)
                            val instIops = readWindowOps.toDouble() / (elapsedNs / 1_000_000_000.0)
                            onReadProgress(if (timeBoxExceeded) opsCount else i, instMBps, instIops)
                            readLastTickNs = nowNs
                            readWindowOps = 0
                            if (timeBoxExceeded) break
                        }
                    }
                }
            }
        } ?: error("SAF provider does not support seekable random read")

        val readTotalNs = (System.nanoTime() - readStartNs).coerceAtLeast(1L)
        val readMBps = bytesPerNsToMBps(readCompletedOps.toLong() * RANDOM_BLOCK_BYTES, readTotalNs)
        val readIops = readCompletedOps.toDouble() / (readTotalNs / 1_000_000_000.0)
        val readLatMs = (readTotalNs / 1_000_000.0) / readCompletedOps.coerceAtLeast(1).toDouble()

        return Random4kMetrics(
            writeMBps = writeMBps,
            writeIops = writeIops,
            readMBps = readMBps,
            readIops = readIops,
            avgLatencyMs = (writeLatMs + readLatMs) / 2.0,
        )
    }

    // ---------------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------------

    private fun resolveWritablePosixDir(drive: StorageDrive): File? {
        if (drive.isInternal) {
            val appCache = context.cacheDir
            if (appCache != null && isDirectoryWritable(appCache)) {
                return appCache
            }
        }
        val rootPath = drive.rootPath
        if (!rootPath.isNullOrBlank()) {
            val rootDir = File(rootPath)
            if (isDirectoryWritable(rootDir)) {
                return rootDir
            }
        }
        // Also check app-private external cache dirs on removable volumes matching volumeUuid
        val uuid = drive.volumeUuid
        if (!uuid.isNullOrBlank()) {
            val extCaches = runCatching { context.externalCacheDirs.filterNotNull() }.getOrDefault(emptyList())
            val matching = extCaches.firstOrNull { dir ->
                dir.absolutePath.contains(uuid, ignoreCase = true) && isDirectoryWritable(dir)
            }
            if (matching != null) return matching
        }
        return null
    }

    private fun isDirectoryWritable(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        val probe = File(dir, ".folio_probe_${System.nanoTime()}.tmp")
        return runCatching {
            FileOutputStream(probe).use { it.write(1) }
            probe.delete()
            true
        }.getOrElse {
            runCatching { probe.delete() }
            false
        }
    }

    private fun computeEffectiveTestSize(
        availableBytes: Long,
        requestedBytes: Long,
        driveLabel: String,
    ): Long {
        val alignedRequested = ((requestedBytes / SEQ_BLOCK_BYTES).coerceAtLeast(16L)) * SEQ_BLOCK_BYTES
        if (availableBytes <= 0L) return alignedRequested
        val safeBudget = availableBytes - SAFETY_HEADROOM_BYTES
        if (safeBudget < MIN_TEST_BYTES) {
            throw IllegalStateException(
                "Not enough free space on \"$driveLabel\" (${formatFileSize(availableBytes)} free). At least ${formatFileSize(MIN_TEST_BYTES + SAFETY_HEADROOM_BYTES)} is needed."
            )
        }
        val capped = minOf(alignedRequested, safeBudget)
        return ((capped / SEQ_BLOCK_BYTES).coerceAtLeast(16L)) * SEQ_BLOCK_BYTES
    }

    private fun buildNonCompressibleBlock(sizeBytes: Int): ByteArray {
        val bytes = ByteArray(sizeBytes)
        var x = 0x2545F4914F6CDD1DL
        var i = 0
        while (i + 8 <= sizeBytes) {
            x = x xor (x ushr 12)
            x = x xor (x shl 25)
            x = x xor (x ushr 27)
            val v = x * 0x2545F4914F6CDD1DL
            bytes[i] = (v and 0xFF).toByte()
            bytes[i + 1] = ((v ushr 8) and 0xFF).toByte()
            bytes[i + 2] = ((v ushr 16) and 0xFF).toByte()
            bytes[i + 3] = ((v ushr 24) and 0xFF).toByte()
            bytes[i + 4] = ((v ushr 32) and 0xFF).toByte()
            bytes[i + 5] = ((v ushr 40) and 0xFF).toByte()
            bytes[i + 6] = ((v ushr 48) and 0xFF).toByte()
            bytes[i + 7] = ((v ushr 56) and 0xFF).toByte()
            i += 8
        }
        while (i < sizeBytes) {
            bytes[i] = ((i * 73) xor 0x5A).toByte()
            i++
        }
        return bytes
    }

    private fun bytesPerNsToMBps(bytes: Long, elapsedNs: Long): Double {
        if (bytes <= 0L || elapsedNs <= 0L) return 0.0
        val seconds = elapsedNs.toDouble() / 1_000_000_000.0
        val megabytes = bytes.toDouble() / (1024.0 * 1024.0)
        return megabytes / seconds
    }

    private fun buildResultNote(
        requestedBytes: Long,
        effectiveBytes: Long,
        flushWriteCache: Boolean,
        usedDirectIoRead: Boolean,
        usedColdFiles: Boolean,
        readCacheAffected: Boolean,
        readPasses: Int,
        isSaf: Boolean,
        usedRandomFallback: Boolean,
    ): String? {
        val parts = mutableListOf<String>()
        if (effectiveBytes < requestedBytes) {
            parts.add("Auto-scaled to ${formatFileSize(effectiveBytes)} to preserve free space")
        }
        when {
            usedDirectIoRead -> {
                if (readPasses > 1) {
                    parts.add("Direct I/O (O_DIRECT) uncached read · averaged over $readPasses passes")
                } else {
                    parts.add("Direct I/O (O_DIRECT) uncached read")
                }
            }
            usedColdFiles -> {
                parts.add("Uncached read measured directly from existing cold files on USB drive (bypasses Android SAF page cache)")
            }
            readCacheAffected -> {
                parts.add(
                    if (isSaf) {
                        "Android SAF blocked O_DIRECT on this empty USB mount — Read hit OS RAM cache; Sequential Write reflects real USB speed. Add a 20+ MB file on the drive for cold USB read testing."
                    } else {
                        "Direct I/O unavailable on this mount — Read hit OS RAM cache; Sequential Write reflects real flash speed."
                    }
                )
            }
        }
        if (isSaf && usedRandomFallback) {
            parts.add("USB SAF provider only supports streaming I/O; 4K random test skipped")
        }
        if (!flushWriteCache) {
            parts.add("Write cache flush off — write speed may include OS buffer")
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }
}
