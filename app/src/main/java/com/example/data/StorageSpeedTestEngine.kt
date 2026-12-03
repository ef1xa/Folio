package com.example.data

import android.content.Context
import android.net.Uri
import android.os.Build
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
import java.util.Locale
import java.util.Random

/**
 * Real hardware I/O storage benchmark engine supporting:
 *  - Internal Storage (native F2FS/ext4 via app cache dir on the internal flash partition,
 *    bypassing Android FUSE so Linux O_DIRECT uncached flash reads work reliably)
 *  - POSIX-mounted removable drives (USB OTG flash drives, SD cards, external SSDs)
 *  - SAF-granted removable drives (via DocumentsContract + ParcelFileDescriptor / streams)
 *
 * All temporary benchmark files are strictly cleaned up in finally blocks, even on cancellation.
 */
class StorageSpeedTestEngine(private val context: Context) {

    companion object {
        private const val SEQ_BLOCK_BYTES = 1024 * 1024 // 1 MB sequential transfer block (4 KB aligned)
        private const val RANDOM_BLOCK_BYTES = 4 * 1024 // 4 KB random I/O block
        private const val RANDOM_OPS_POSIX = 512
        private const val RANDOM_OPS_SAF = 256
        private const val SAFETY_HEADROOM_BYTES = 64L * 1024L * 1024L // Keep at least 64 MB free
        private const val MIN_TEST_BYTES = 16L * 1024L * 1024L
        private const val SAMPLE_INTERVAL_NS = 35_000_000L // 35 ms smooth live telemetry cadence
        private const val MIN_DIRECT_READ_DURATION_NS = 900_000_000L // ~0.9s minimum window for accurate O_DIRECT read
        private const val MAX_DIRECT_READ_PASSES = 12

        // Linux kernel O_DIRECT bit is ABI-dependent:
        // ARM / ARM64: octal 0200000 = 0x10000; x86 / x86_64 / RISC-V: octal 0040000 = 0x4000
        private fun linuxODirectFlag(): Int {
            val abi = Build.SUPPORTED_ABIS.firstOrNull()?.lowercase(Locale.ROOT).orEmpty()
            return if (abi.startsWith("arm")) 0x10000 else 0x4000
        }
    }

    private data class ReadBenchmarkOutput(
        val avgMBps: Double,
        val usedDirectIo: Boolean,
        val passesCompleted: Int,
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

        // Prepare non-compressible pseudo-random 1 MB buffer so flash controller compression doesn't skew results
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
            // 1. Sequential Write (1 MB non-compressible blocks + optional fsync)
            val seqWriteMBps = measurePosixSequentialWrite(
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
            if (seqWriteMBps > peakMBps) peakMBps = seqWriteMBps

            // 2. Sequential Read (uses Linux O_DIRECT to bypass OS RAM page cache whenever supported)
            val seqReadOut = measurePosixSequentialRead(
                file = tempFile,
                totalBytes = effectiveBytes,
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
            val seqReadMBps = seqReadOut.avgMBps
            if (seqReadMBps > peakMBps) peakMBps = seqReadMBps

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

            val note = buildResultNote(
                requestedBytes = requestedBytes,
                effectiveBytes = effectiveBytes,
                flushWriteCache = flushWriteCache,
                usedDirectIoRead = seqReadOut.usedDirectIo,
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
                seqWriteMBps = seqWriteMBps,
                seqReadMBps = seqReadMBps,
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
            // 1. Sequential Write via ParcelFileDescriptor (supports fd.sync()) with OutputStream fallback
            val seqWriteMBps = measureSafSequentialWrite(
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
            if (seqWriteMBps > peakMBps) peakMBps = seqWriteMBps

            // 2. Sequential Read
            val seqReadMBps = measureSafSequentialRead(
                uri = createdUri,
                totalBytes = effectiveBytes,
            ) { readBytes, instMBps ->
                if (instMBps > peakMBps) peakMBps = instMBps
                val p = (readBytes.toFloat() / effectiveBytes.toFloat()).coerceIn(0f, 1f)
                emit(
                    SpeedTestPhase.SEQ_READ,
                    p,
                    0.04f + phaseWeightSeqWrite + p * phaseWeightSeqRead,
                    instMBps,
                    peakMBps,
                    0.0,
                    readBytes,
                    effectiveBytes,
                    true,
                )
            }
            if (seqReadMBps > peakMBps) peakMBps = seqReadMBps

            // 3 & 4. Random 4K Write & Read via seekable FileChannel if supported by the USB SAF provider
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

            val note = buildResultNote(
                requestedBytes = requestedBytes,
                effectiveBytes = effectiveBytes,
                flushWriteCache = flushWriteCache,
                usedDirectIoRead = false,
                readPasses = 1,
                isSaf = true,
                usedRandomFallback = usedRandomFallback,
            )

            return StorageSpeedTestResult(
                driveId = drive.id,
                driveLabel = drive.label,
                isInternal = false,
                accessModeLabel = "USB SAF",
                testSizeBytes = effectiveBytes,
                flushWriteCache = flushWriteCache,
                usedDirectIoRead = false,
                seqWriteMBps = seqWriteMBps,
                seqReadMBps = seqReadMBps,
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

    private suspend fun measurePosixSequentialWrite(
        file: File,
        totalBytes: Long,
        block: ByteArray,
        flushWriteCache: Boolean,
        onTick: (written: Long, instMBps: Double) -> Unit,
    ): Double {
        val ctx = currentCoroutineContext()
        val sampleByteStep = maxOf(SEQ_BLOCK_BYTES.toLong(), totalBytes / 24L)
        var written = 0L
        var windowBytes = 0L
        val startNs = System.nanoTime()
        var windowStartNs = startNs

        FileOutputStream(file).use { fos ->
            while (written < totalBytes) {
                ctx.ensureActive()
                val toWrite = minOf(block.size.toLong(), totalBytes - written).toInt()
                fos.write(block, 0, toWrite)
                written += toWrite
                windowBytes += toWrite

                val nowNs = System.nanoTime()
                if (nowNs - windowStartNs >= SAMPLE_INTERVAL_NS || windowBytes >= sampleByteStep) {
                    val elapsedNs = (nowNs - windowStartNs).coerceAtLeast(1L)
                    val instMBps = bytesPerNsToMBps(windowBytes, elapsedNs)
                    onTick(written, instMBps)
                    windowStartNs = nowNs
                    windowBytes = 0L
                }
            }
            fos.flush()
            if (flushWriteCache) {
                runCatching { fos.fd.sync() }
            }
        }
        val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
        val avgMBps = bytesPerNsToMBps(written, totalNs)
        onTick(written, avgMBps)
        return avgMBps
    }

    /**
     * Measures Sequential Read accurately:
     *  1. First attempts Linux O_DIRECT with a 4 KB-aligned direct ByteBuffer via android.system.Os,
     *     completely bypassing the kernel RAM page cache so reads reflect genuine flash/USB throughput.
     *     If pass 1 finishes in < 0.9s (e.g. small test file on fast UFS 4.0), runs additional
     *     back-to-back uncached O_DIRECT passes so measurements stabilize and gauge/chart animate cleanly.
     *  2. Falls back transparently to buffered FileInputStream if the filesystem/FUSE rejects O_DIRECT.
     */
    private suspend fun measurePosixSequentialRead(
        file: File,
        totalBytes: Long,
        onTick: (phaseFraction: Float, bytesRead: Long, totalPhaseBytes: Long, instMBps: Double) -> Unit,
    ): ReadBenchmarkOutput {
        val directResult = tryDirectPosixSequentialRead(file, totalBytes, onTick)
        if (directResult != null) return directResult

        // Fallback: standard POSIX buffered sequential read
        val ctx = currentCoroutineContext()
        val buffer = ByteArray(SEQ_BLOCK_BYTES)
        val sampleByteStep = maxOf(SEQ_BLOCK_BYTES.toLong(), totalBytes / 24L)
        var totalRead = 0L
        var windowBytes = 0L
        val startNs = System.nanoTime()
        var windowStartNs = startNs

        FileInputStream(file).use { fis ->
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
        return ReadBenchmarkOutput(avgMBps = avgMBps, usedDirectIo = false, passesCompleted = 1)
    }

    private suspend fun tryDirectPosixSequentialRead(
        file: File,
        totalBytes: Long,
        onTick: (phaseFraction: Float, bytesRead: Long, totalPhaseBytes: Long, instMBps: Double) -> Unit,
    ): ReadBenchmarkOutput? {
        val ctx = currentCoroutineContext()
        val directFlag = linuxODirectFlag()
        val fd: FileDescriptor = runCatching {
            Os.open(file.absolutePath, OsConstants.O_RDONLY or directFlag, 0)
        }.getOrNull() ?: return null

        val directBuf = ByteBuffer.allocateDirect(SEQ_BLOCK_BYTES)
        // Probe first aligned 1 MB block to confirm kernel & filesystem accept O_DIRECT on this mount + buffer alignment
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
        }.getOrElse {
            runCatching { Os.close(fd) }
            return null
        }

        if (firstBlockRead <= 0) {
            runCatching { Os.close(fd) }
            return null
        }

        try {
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

                // Rewind for another uncached O_DIRECT pass so fast UFS 4.0 drives accumulate a stable measurement window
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
                passesCompleted = passes,
            )
        } finally {
            runCatching { Os.close(fd) }
        }
    }

    private suspend fun measurePosixRandom4kWrite(
        file: File,
        fileSizeBytes: Long,
        opsCount: Int,
        block: ByteArray,
        flushWriteCache: Boolean,
        onTick: (doneOps: Int, instMBps: Double, instIops: Double) -> Unit,
    ): Triple<Double, Double, Double> {
        val ctx = currentCoroutineContext()
        val maxBlocks = (fileSizeBytes / RANDOM_BLOCK_BYTES).toInt().coerceAtLeast(1)
        val rng = Random(0x5A17_2026L)
        val startNs = System.nanoTime()
        var lastTickNs = startNs
        var windowOps = 0

        RandomAccessFile(file, "rw").use { raf ->
            for (i in 1..opsCount) {
                ctx.ensureActive()
                val offset = rng.nextInt(maxBlocks).toLong() * RANDOM_BLOCK_BYTES
                raf.seek(offset)
                raf.write(block, 0, RANDOM_BLOCK_BYTES)
                windowOps++

                val nowNs = System.nanoTime()
                if (nowNs - lastTickNs >= SAMPLE_INTERVAL_NS || i == opsCount) {
                    val elapsedNs = (nowNs - lastTickNs).coerceAtLeast(1L)
                    val instBytes = windowOps.toLong() * RANDOM_BLOCK_BYTES
                    val instMBps = bytesPerNsToMBps(instBytes, elapsedNs)
                    val instIops = windowOps.toDouble() / (elapsedNs / 1_000_000_000.0)
                    onTick(i, instMBps, instIops)
                    lastTickNs = nowNs
                    windowOps = 0
                }
            }
            if (flushWriteCache) {
                runCatching { raf.fd.sync() }
            }
        }

        val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
        val totalBytes = opsCount.toLong() * RANDOM_BLOCK_BYTES
        val avgMBps = bytesPerNsToMBps(totalBytes, totalNs)
        val iops = opsCount.toDouble() / (totalNs / 1_000_000_000.0)
        val avgLatMs = (totalNs / 1_000_000.0) / opsCount.toDouble()
        return Triple(avgMBps, iops, avgLatMs)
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

        RandomAccessFile(file, "r").use { raf ->
            for (i in 1..opsCount) {
                ctx.ensureActive()
                val offset = rng.nextInt(maxBlocks).toLong() * RANDOM_BLOCK_BYTES
                raf.seek(offset)
                raf.readFully(buffer)
                windowOps++

                val nowNs = System.nanoTime()
                if (nowNs - lastTickNs >= SAMPLE_INTERVAL_NS || i == opsCount) {
                    val elapsedNs = (nowNs - lastTickNs).coerceAtLeast(1L)
                    val instBytes = windowOps.toLong() * RANDOM_BLOCK_BYTES
                    val instMBps = bytesPerNsToMBps(instBytes, elapsedNs)
                    val instIops = windowOps.toDouble() / (elapsedNs / 1_000_000_000.0)
                    onTick(i, instMBps, instIops)
                    lastTickNs = nowNs
                    windowOps = 0
                }
            }
        }

        val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
        val totalBytes = opsCount.toLong() * RANDOM_BLOCK_BYTES
        val avgMBps = bytesPerNsToMBps(totalBytes, totalNs)
        val iops = opsCount.toDouble() / (totalNs / 1_000_000_000.0)
        val avgLatMs = (totalNs / 1_000_000.0) / opsCount.toDouble()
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
            Os.open(file.absolutePath, OsConstants.O_RDONLY or linuxODirectFlag(), 0)
        }.getOrNull() ?: return null

        // Allocate a page-aligned 1 MB direct buffer and slice the first 4 KB so alignment is preserved
        val baseDirect = ByteBuffer.allocateDirect(SEQ_BLOCK_BYTES)
        baseDirect.position(0)
        baseDirect.limit(RANDOM_BLOCK_BYTES)
        val slice4k = baseDirect.slice()

        val maxBlocks = (fileSizeBytes / RANDOM_BLOCK_BYTES).toInt().coerceAtLeast(1)
        val rng = Random(0x9C31_4096L)

        try {
            val startNs = System.nanoTime()
            var lastTickNs = startNs
            var windowOps = 0

            for (i in 1..opsCount) {
                ctx.ensureActive()
                val offset = rng.nextInt(maxBlocks).toLong() * RANDOM_BLOCK_BYTES
                slice4k.clear()
                var readPos = offset
                while (slice4k.hasRemaining()) {
                    val n = runCatching { Os.pread(fd, slice4k, readPos) }.getOrElse {
                        if (i == 1) return null else throw it
                    }
                    if (n <= 0) break
                    readPos += n
                }
                windowOps++

                val nowNs = System.nanoTime()
                if (nowNs - lastTickNs >= SAMPLE_INTERVAL_NS || i == opsCount) {
                    val elapsedNs = (nowNs - lastTickNs).coerceAtLeast(1L)
                    val instBytes = windowOps.toLong() * RANDOM_BLOCK_BYTES
                    val instMBps = bytesPerNsToMBps(instBytes, elapsedNs)
                    val instIops = windowOps.toDouble() / (elapsedNs / 1_000_000_000.0)
                    onTick(i, instMBps, instIops)
                    lastTickNs = nowNs
                    windowOps = 0
                }
            }

            val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
            val totalBytes = opsCount.toLong() * RANDOM_BLOCK_BYTES
            val avgMBps = bytesPerNsToMBps(totalBytes, totalNs)
            val iops = opsCount.toDouble() / (totalNs / 1_000_000_000.0)
            val avgLatMs = (totalNs / 1_000_000.0) / opsCount.toDouble()
            return Triple(avgMBps, iops, avgLatMs)
        } finally {
            runCatching { Os.close(fd) }
        }
    }

    private suspend fun measureSafSequentialWrite(
        uri: Uri,
        totalBytes: Long,
        block: ByteArray,
        flushWriteCache: Boolean,
        onTick: (written: Long, instMBps: Double) -> Unit,
    ): Double {
        val ctx = currentCoroutineContext()
        val resolver = context.contentResolver
        val sampleByteStep = maxOf(SEQ_BLOCK_BYTES.toLong(), totalBytes / 24L)
        var written = 0L
        var windowBytes = 0L
        val startNs = System.nanoTime()
        var windowStartNs = startNs

        val pfd: ParcelFileDescriptor? = runCatching { resolver.openFileDescriptor(uri, "wt") }.getOrNull()
            ?: runCatching { resolver.openFileDescriptor(uri, "w") }.getOrNull()
        if (pfd != null) {
            pfd.use { descriptor ->
                FileOutputStream(descriptor.fileDescriptor).use { fos ->
                    while (written < totalBytes) {
                        ctx.ensureActive()
                        val toWrite = minOf(block.size.toLong(), totalBytes - written).toInt()
                        fos.write(block, 0, toWrite)
                        written += toWrite
                        windowBytes += toWrite

                        val nowNs = System.nanoTime()
                        if (nowNs - windowStartNs >= SAMPLE_INTERVAL_NS || windowBytes >= sampleByteStep) {
                            val elapsedNs = (nowNs - windowStartNs).coerceAtLeast(1L)
                            val instMBps = bytesPerNsToMBps(windowBytes, elapsedNs)
                            onTick(written, instMBps)
                            windowStartNs = nowNs
                            windowBytes = 0L
                        }
                    }
                    fos.flush()
                    if (flushWriteCache) {
                        runCatching { descriptor.fileDescriptor.sync() }
                    }
                }
            }
        } else {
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
                        val instMBps = bytesPerNsToMBps(windowBytes, elapsedNs)
                        onTick(written, instMBps)
                        windowStartNs = nowNs
                        windowBytes = 0L
                    }
                }
                stream.flush()
            }
        }

        val totalNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
        val avgMBps = bytesPerNsToMBps(written, totalNs)
        onTick(written, avgMBps)
        return avgMBps
    }

    private suspend fun measureSafSequentialRead(
        uri: Uri,
        totalBytes: Long,
        onTick: (readBytes: Long, instMBps: Double) -> Unit,
    ): Double {
        val ctx = currentCoroutineContext()
        val resolver = context.contentResolver
        val buffer = ByteArray(SEQ_BLOCK_BYTES)
        val sampleByteStep = maxOf(SEQ_BLOCK_BYTES.toLong(), totalBytes / 24L)
        var totalRead = 0L
        var windowBytes = 0L
        val startNs = System.nanoTime()
        var windowStartNs = startNs

        val pfd = runCatching { resolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (pfd != null) {
            pfd.use { descriptor ->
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
                            onTick(totalRead.coerceAtMost(totalBytes), instMBps)
                            windowStartNs = nowNs
                            windowBytes = 0L
                        }
                    }
                }
            }
        } else {
            val input = resolver.openInputStream(uri)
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
                        onTick(totalRead.coerceAtMost(totalBytes), instMBps)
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
        onTick(totalRead.coerceAtMost(totalBytes), avgMBps)
        return avgMBps
    }

    private data class Random4kMetrics(
        val writeMBps: Double,
        val writeIops: Double,
        val readMBps: Double,
        val readIops: Double,
        val avgLatencyMs: Double,
    )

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

        // Random 4K Write via seekable FileChannel
        val writeStartNs = System.nanoTime()
        var writeLastTickNs = writeStartNs
        var writeWindowOps = 0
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
                    writeWindowOps++

                    val nowNs = System.nanoTime()
                    if (nowNs - writeLastTickNs >= SAMPLE_INTERVAL_NS || i == opsCount) {
                        val elapsedNs = (nowNs - writeLastTickNs).coerceAtLeast(1L)
                        val instMBps = bytesPerNsToMBps(writeWindowOps.toLong() * RANDOM_BLOCK_BYTES, elapsedNs)
                        val instIops = writeWindowOps.toDouble() / (elapsedNs / 1_000_000_000.0)
                        onWriteProgress(i, instMBps, instIops)
                        writeLastTickNs = nowNs
                        writeWindowOps = 0
                    }
                }
                if (flushWriteCache) {
                    runCatching { ch.force(false) }
                }
            }
        } ?: error("SAF provider does not support seekable random write")

        val writeTotalNs = (System.nanoTime() - writeStartNs).coerceAtLeast(1L)
        val writeMBps = bytesPerNsToMBps(opsCount.toLong() * RANDOM_BLOCK_BYTES, writeTotalNs)
        val writeIops = opsCount.toDouble() / (writeTotalNs / 1_000_000_000.0)
        val writeLatMs = (writeTotalNs / 1_000_000.0) / opsCount.toDouble()

        // Random 4K Read via seekable FileChannel
        val readStartNs = System.nanoTime()
        var readLastTickNs = readStartNs
        var readWindowOps = 0
        val readRng = Random(0x9C31_4096L)
        val readBuf = ByteBuffer.allocate(RANDOM_BLOCK_BYTES)

        resolver.openFileDescriptor(uri, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).channel.use { ch: FileChannel ->
                for (i in 1..opsCount) {
                    ctx.ensureActive()
                    val offset = readRng.nextInt(maxBlocks).toLong() * RANDOM_BLOCK_BYTES
                    readBuf.clear()
                    var readPos = offset
                    while (readBuf.hasRemaining()) {
                        val n = ch.read(readBuf, readPos)
                        if (n <= 0) break
                        readPos += n
                    }
                    readWindowOps++

                    val nowNs = System.nanoTime()
                    if (nowNs - readLastTickNs >= SAMPLE_INTERVAL_NS || i == opsCount) {
                        val elapsedNs = (nowNs - readLastTickNs).coerceAtLeast(1L)
                        val instMBps = bytesPerNsToMBps(readWindowOps.toLong() * RANDOM_BLOCK_BYTES, elapsedNs)
                        val instIops = readWindowOps.toDouble() / (elapsedNs / 1_000_000_000.0)
                        onReadProgress(i, instMBps, instIops)
                        readLastTickNs = nowNs
                        readWindowOps = 0
                    }
                }
            }
        } ?: error("SAF provider does not support seekable random read")

        val readTotalNs = (System.nanoTime() - readStartNs).coerceAtLeast(1L)
        val readMBps = bytesPerNsToMBps(opsCount.toLong() * RANDOM_BLOCK_BYTES, readTotalNs)
        val readIops = opsCount.toDouble() / (readTotalNs / 1_000_000_000.0)
        val readLatMs = (readTotalNs / 1_000_000.0) / opsCount.toDouble()

        return Random4kMetrics(
            writeMBps = writeMBps,
            writeIops = writeIops,
            readMBps = readMBps,
            readIops = readIops,
            avgLatencyMs = (writeLatMs + readLatMs) / 2.0,
        )
    }

    private fun resolveWritablePosixDir(drive: StorageDrive): File? {
        // For Internal Storage, prefer app-private cacheDir on native F2FS/ext4 (/data partition) rather than
        // /storage/emulated/0 (FUSE), because FUSE blocks O_DIRECT and distorts raw flash read/write speeds.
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
        // Fast xorshift64* PRNG so 1 MB buffer builds in <3 ms without compression artifacts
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
        readPasses: Int,
        isSaf: Boolean,
        usedRandomFallback: Boolean,
    ): String? {
        val parts = mutableListOf<String>()
        if (effectiveBytes < requestedBytes) {
            parts.add("Auto-scaled to ${formatFileSize(effectiveBytes)} to preserve free space")
        }
        if (usedDirectIoRead) {
            if (readPasses > 1) {
                parts.add("Direct I/O (O_DIRECT) uncached read · averaged over $readPasses passes")
            } else {
                parts.add("Direct I/O (O_DIRECT) uncached read")
            }
        } else {
            parts.add("Direct I/O unavailable on this mount — read may include OS cache; use 1 GB+ for sustained uncached reads")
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
