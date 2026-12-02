package com.example.usb

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random

data class UsbFormatProgress(
    val stageTitle: String,
    val detail: String,
    val bytesProcessed: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val currentPartitionIndex: Int,
    val totalPartitions: Int,
    val isIndeterminate: Boolean = false,
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesProcessed.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Pure-Kotlin block-level USB formatter supporting:
 * - FAT32 and exFAT filesystems
 * - MBR and GPT partition tables
 * - Quick Format (fast metadata wipe + fresh filesystem creation)
 * - Full Format (complete sequential zero-fill across every sector + fresh filesystem creation)
 */
object FilesystemFormatter {

    private const val ZERO_CHUNK_SECTORS = 128 // 64 KB per SCSI WRITE(10)

    suspend fun formatDisk(
        device: UsbBlockDevice,
        scheme: PartitionScheme,
        partitions: List<PlannedPartition>,
        mode: UsbFormatMode,
        onProgress: (UsbFormatProgress) -> Unit,
    ) {
        val blockSize = device.blockSize
        val totalPartitions = partitions.size
        val totalPartitionBytes = partitions.sumOf { it.sectorCount * blockSize.toLong() }

        // Step 1: Full zero-fill OR quick superblock wipe
        if (mode == UsbFormatMode.FULL_FORMAT) {
            fullZeroFillPartitions(device, partitions, totalPartitionBytes, onProgress)
        } else {
            quickWipeMetadata(device, partitions, onProgress)
        }

        currentCoroutineContext().ensureActive()

        // Step 2: Write MBR or GPT partition table
        onProgress(
            UsbFormatProgress(
                stageTitle = "Writing ${scheme.label} Partition Table",
                detail = "${partitions.size} partition(s) aligned to 1 MiB boundaries",
                bytesProcessed = if (mode == UsbFormatMode.FULL_FORMAT) totalPartitionBytes else 0L,
                totalBytes = if (mode == UsbFormatMode.FULL_FORMAT) totalPartitionBytes else 100L,
                speedBytesPerSec = 0L,
                currentPartitionIndex = 0,
                totalPartitions = totalPartitions,
                isIndeterminate = mode == UsbFormatMode.QUICK_FORMAT,
            )
        )
        PartitionTableManager.writePartitionTable(device, scheme, partitions)

        // Step 3: Format each partition with its selected filesystem
        partitions.forEachIndexed { idx, part ->
            currentCoroutineContext().ensureActive()
            val partNum = idx + 1
            onProgress(
                UsbFormatProgress(
                    stageTitle = "Formatting Partition $partNum/${totalPartitions} (${part.filesystem.label})",
                    detail = "Writing ${part.filesystem.label} structures for \"${part.label}\"…",
                    bytesProcessed = if (mode == UsbFormatMode.FULL_FORMAT) totalPartitionBytes else (idx * 100L / totalPartitions),
                    totalBytes = if (mode == UsbFormatMode.FULL_FORMAT) totalPartitionBytes else 100L,
                    speedBytesPerSec = 0L,
                    currentPartitionIndex = partNum,
                    totalPartitions = totalPartitions,
                    isIndeterminate = true,
                )
            )

            when (part.filesystem) {
                UsbFilesystem.FAT32 -> formatFat32(device, part) { stageDetail ->
                    onProgress(
                        UsbFormatProgress(
                            stageTitle = "Formatting Partition $partNum/$totalPartitions (FAT32)",
                            detail = stageDetail,
                            bytesProcessed = if (mode == UsbFormatMode.FULL_FORMAT) totalPartitionBytes else (idx * 100L / totalPartitions),
                            totalBytes = if (mode == UsbFormatMode.FULL_FORMAT) totalPartitionBytes else 100L,
                            speedBytesPerSec = 0L,
                            currentPartitionIndex = partNum,
                            totalPartitions = totalPartitions,
                            isIndeterminate = true,
                        )
                    )
                }
                UsbFilesystem.EXFAT -> formatExFat(device, part) { stageDetail ->
                    onProgress(
                        UsbFormatProgress(
                            stageTitle = "Formatting Partition $partNum/$totalPartitions (exFAT)",
                            detail = stageDetail,
                            bytesProcessed = if (mode == UsbFormatMode.FULL_FORMAT) totalPartitionBytes else (idx * 100L / totalPartitions),
                            totalBytes = if (mode == UsbFormatMode.FULL_FORMAT) totalPartitionBytes else 100L,
                            speedBytesPerSec = 0L,
                            currentPartitionIndex = partNum,
                            totalPartitions = totalPartitions,
                            isIndeterminate = true,
                        )
                    )
                }
            }
        }

        // Step 4: Flush drive write cache
        onProgress(
            UsbFormatProgress(
                stageTitle = "Flushing USB Write Cache",
                detail = "Synchronizing blocks to flash memory…",
                bytesProcessed = if (mode == UsbFormatMode.FULL_FORMAT) totalPartitionBytes else 100L,
                totalBytes = if (mode == UsbFormatMode.FULL_FORMAT) totalPartitionBytes else 100L,
                speedBytesPerSec = 0L,
                currentPartitionIndex = totalPartitions,
                totalPartitions = totalPartitions,
                isIndeterminate = true,
            )
        )
        device.syncCache()
    }

    private suspend fun quickWipeMetadata(
        device: UsbBlockDevice,
        partitions: List<PlannedPartition>,
        onProgress: (UsbFormatProgress) -> Unit,
    ) {
        val blockSize = device.blockSize
        val wipeChunk = ByteArray(ZERO_CHUNK_SECTORS * blockSize)
        onProgress(
            UsbFormatProgress(
                stageTitle = "Quick Erase — Clearing Old Headers",
                detail = "Wiping existing partition & filesystem signatures…",
                bytesProcessed = 0L,
                totalBytes = 100L,
                speedBytesPerSec = 0L,
                currentPartitionIndex = 0,
                totalPartitions = partitions.size,
                isIndeterminate = true,
            )
        )
        // Wipe backup GPT region at end of disk if present
        if (device.totalBlocks > 64L) {
            val tailSectors = 34
            device.writeSectors(device.totalBlocks - tailSectors, ByteArray(tailSectors * blockSize))
        }
        // Wipe first 2 MiB and last 64 KB of each planned partition so old superblocks never confuse mount tools
        partitions.forEach { part ->
            currentCoroutineContext().ensureActive()
            val headToWipe = minOf(part.sectorCount, 4096L)
            var lba = part.startLba
            var rem = headToWipe
            while (rem > 0L) {
                currentCoroutineContext().ensureActive()
                val chunk = minOf(rem, ZERO_CHUNK_SECTORS.toLong()).toInt()
                device.writeSectors(lba, wipeChunk, 0, chunk * blockSize)
                lba += chunk
                rem -= chunk
            }
            val tailCount = minOf(part.sectorCount, ZERO_CHUNK_SECTORS.toLong()).toInt()
            val tailStart = part.startLba + part.sectorCount - tailCount
            if (tailStart > part.startLba) {
                device.writeSectors(tailStart, wipeChunk, 0, tailCount * blockSize)
            }
        }
    }

    private suspend fun fullZeroFillPartitions(
        device: UsbBlockDevice,
        partitions: List<PlannedPartition>,
        totalBytes: Long,
        onProgress: (UsbFormatProgress) -> Unit,
    ) {
        val blockSize = device.blockSize
        val zeroBuffer = ByteArray(ZERO_CHUNK_SECTORS * blockSize)
        val startedMs = System.currentTimeMillis()
        var lastEmitMs = 0L
        var bytesWritten = 0L

        partitions.forEachIndexed { idx, part ->
            var lba = part.startLba
            var remaining = part.sectorCount
            while (remaining > 0L) {
                currentCoroutineContext().ensureActive()
                val sectorsNow = minOf(remaining, ZERO_CHUNK_SECTORS.toLong()).toInt()
                val bytesNow = sectorsNow * blockSize
                device.writeSectors(lba, zeroBuffer, 0, bytesNow)
                lba += sectorsNow
                remaining -= sectorsNow
                bytesWritten += bytesNow

                val now = System.currentTimeMillis()
                if (now - lastEmitMs >= 180L || remaining == 0L) {
                    lastEmitMs = now
                    val elapsedSec = ((now - startedMs).coerceAtLeast(1L)) / 1000.0
                    val speed = (bytesWritten / elapsedSec).toLong()
                    onProgress(
                        UsbFormatProgress(
                            stageTitle = "Full Format — Zero-Filling Partition ${idx + 1}/${partitions.size}",
                            detail = "Overwriting every sector of \"${part.label}\" with zeros…",
                            bytesProcessed = bytesWritten,
                            totalBytes = totalBytes,
                            speedBytesPerSec = speed,
                            currentPartitionIndex = idx + 1,
                            totalPartitions = partitions.size,
                            isIndeterminate = false,
                        )
                    )
                }
            }
        }
    }

    // ============================================================================================
    // FAT32 FORMATTER (Microsoft FAT32 File System Specification)
    // ============================================================================================

    private suspend fun formatFat32(
        device: UsbBlockDevice,
        part: PlannedPartition,
        onStage: (String) -> Unit,
    ) {
        val bps = device.blockSize
        val totalSectors = part.sectorCount
        val totalBytes = totalSectors * bps.toLong()
        val reservedSectors = 32
        val numFats = 2

        // Choose Microsoft-recommended cluster size while guaranteeing >= 65525 clusters for FAT32
        val preferredSpc = when {
            totalBytes <= 260L * 1024L * 1024L -> 1
            totalBytes <= 8L * 1024L * 1024L * 1024L -> 8
            totalBytes <= 16L * 1024L * 1024L * 1024L -> 16
            totalBytes <= 32L * 1024L * 1024L * 1024L -> 32
            else -> 64
        }
        var spc = preferredSpc
        var fatSizeSectors: Long
        var totalClusters: Long
        while (true) {
            val tmp1 = totalSectors - reservedSectors
            val tmp2 = (256L * spc + numFats) / 2L
            fatSizeSectors = (tmp1 + tmp2 - 1L) / tmp2
            val dataSectors = totalSectors - reservedSectors - (numFats * fatSizeSectors)
            totalClusters = dataSectors / spc
            if (totalClusters >= 65525L || spc <= 1) break
            spc /= 2
        }

        val volumeId = Random().nextInt()
        val cleanLabel = sanitizeFatLabel(part.label)

        // 1. Build VBR (Sector 0) & Backup VBR (Sector 6)
        val vbr = ByteArray(bps)
        val bb = ByteBuffer.wrap(vbr).order(ByteOrder.LITTLE_ENDIAN)
        vbr[0] = 0xEB.toByte()
        vbr[1] = 0x58.toByte()
        vbr[2] = 0x90.toByte()
        "MSWIN4.1".toByteArray(Charsets.US_ASCII).copyInto(vbr, 3)
        bb.putShort(11, bps.toShort())
        vbr[13] = spc.toByte()
        bb.putShort(14, reservedSectors.toShort())
        vbr[16] = numFats.toByte()
        bb.putShort(17, 0)
        bb.putShort(19, 0)
        vbr[21] = 0xF8.toByte()
        bb.putShort(22, 0)
        bb.putShort(24, 63)
        bb.putShort(26, 255)
        bb.putInt(28, part.startLba.toInt())
        bb.putInt(32, totalSectors.toInt())
        bb.putInt(36, fatSizeSectors.toInt())
        bb.putShort(40, 0)
        bb.putShort(42, 0)
        bb.putInt(44, 2) // Root cluster = 2
        bb.putShort(48, 1) // FSInfo sector = 1
        bb.putShort(50, 6) // Backup boot sector = 6
        vbr[64] = 0x80.toByte()
        vbr[66] = 0x29.toByte()
        bb.putInt(67, volumeId)
        cleanLabel.toByteArray(Charsets.US_ASCII).copyInto(vbr, 71)
        "FAT32   ".toByteArray(Charsets.US_ASCII).copyInto(vbr, 82)
        vbr[510] = 0x55.toByte()
        vbr[511] = 0xAA.toByte()

        // 2. Build FSInfo (Sector 1 & Backup Sector 7)
        val fsInfo = ByteArray(bps)
        val fb = ByteBuffer.wrap(fsInfo).order(ByteOrder.LITTLE_ENDIAN)
        fb.putInt(0, 0x41615252) // RRaA
        fb.putInt(484, 0x61417272) // rrAa
        fb.putInt(488, (totalClusters - 1L).coerceAtLeast(0L).toInt())
        fb.putInt(492, 3) // Next free cluster hint
        fsInfo[510] = 0x55.toByte()
        fsInfo[511] = 0xAA.toByte()

        // Write Reserved region (clear 32 sectors, then write VBR/FSInfo + backups)
        onStage("Writing FAT32 boot & FSInfo sectors…")
        device.writeSectors(part.startLba, ByteArray(reservedSectors * bps))
        device.writeSectors(part.startLba, vbr)
        device.writeSectors(part.startLba + 1L, fsInfo)
        device.writeSectors(part.startLba + 6L, vbr)
        device.writeSectors(part.startLba + 7L, fsInfo)

        // 3. Zero FAT1 + FAT2
        val fat1Lba = part.startLba + reservedSectors
        val fat2Lba = fat1Lba + fatSizeSectors
        val totalFatSectors = fatSizeSectors * numFats
        onStage("Initializing FAT32 allocation tables…")
        zeroSectorRange(device, fat1Lba, totalFatSectors)

        // Write initial FAT sector (entries 0, 1, 2) to both FAT1 & FAT2
        val fatInit = ByteArray(bps)
        val fib = ByteBuffer.wrap(fatInit).order(ByteOrder.LITTLE_ENDIAN)
        fib.putInt(0, 0x0FFFFFF8) // Media byte
        fib.putInt(4, 0x0FFFFFFF) // End-of-chain marker
        fib.putInt(8, 0x0FFFFFFF) // Cluster 2 = Root directory (EOC)
        device.writeSectors(fat1Lba, fatInit)
        device.writeSectors(fat2Lba, fatInit)

        // 4. Write Root Directory cluster (Cluster 2) with Volume Label entry
        onStage("Creating FAT32 root directory…")
        val dataStartLba = fat1Lba + totalFatSectors
        val rootCluster = ByteArray(spc * bps)
        if (cleanLabel.isNotBlank()) {
            cleanLabel.toByteArray(Charsets.US_ASCII).copyInto(rootCluster, 0)
            rootCluster[11] = 0x08.toByte() // ATTR_VOLUME_ID
        }
        device.writeSectors(dataStartLba, rootCluster)
    }

    // ============================================================================================
    // exFAT FORMATTER (Microsoft exFAT Specification Rev 1.00)
    // ============================================================================================

    private suspend fun formatExFat(
        device: UsbBlockDevice,
        part: PlannedPartition,
        onStage: (String) -> Unit,
    ) {
        val bps = device.blockSize
        val bpsShift = Integer.numberOfTrailingZeros(bps)
        val totalSectors = part.sectorCount
        val totalBytes = totalSectors * bps.toLong()

        // Standard exFAT cluster sizes
        val spcShift = when {
            totalBytes <= 256L * 1024L * 1024L -> 3 // 4 KB
            totalBytes <= 32L * 1024L * 1024L * 1024L -> 6 // 32 KB
            else -> 8 // 128 KB
        }
        val spc = 1 shl spcShift
        val clusterSize = bps * spc

        val fatOffset = 128L // Safely after Main (0..11) + Backup (12..23) boot regions
        var estClusters = (totalSectors - fatOffset) / spc
        var fatLength = (((estClusters + 2L) * 4L + bps - 1L) / bps).coerceAtLeast(1L)
        val clusterHeapOffset = alignUp(fatOffset + fatLength, spc.toLong())
        val clusterCount = ((totalSectors - clusterHeapOffset) / spc).coerceAtLeast(16L)
        fatLength = (((clusterCount + 2L) * 4L + bps - 1L) / bps).coerceAtLeast(1L)

        // Allocation Bitmap at cluster 2
        val bitmapBytes = (clusterCount + 7L) / 8L
        val bitmapClusters = ((bitmapBytes + clusterSize - 1L) / clusterSize).coerceAtLeast(1L).toInt()
        val bitmapFirstCluster = 2

        // Full uncompressed 128 KB BMP Up-Case Table immediately following bitmap
        val upCaseTable = buildFullUpCaseTable()
        val upCaseChecksum = computeExFatTableChecksum(upCaseTable)
        val upCaseClusters = ((upCaseTable.size.toLong() + clusterSize - 1L) / clusterSize).toInt()
        val upCaseFirstCluster = bitmapFirstCluster + bitmapClusters

        // Root directory cluster immediately following up-case table
        val rootDirFirstCluster = upCaseFirstCluster + upCaseClusters
        val totalPreallocatedClusters = bitmapClusters + upCaseClusters + 1

        // 1. Build Main Boot Region (12 sectors: 0..11)
        onStage("Writing exFAT boot & checksum regions…")
        val bootRegion = ByteArray(12 * bps)
        val vbr = ByteBuffer.wrap(bootRegion, 0, bps).order(ByteOrder.LITTLE_ENDIAN)
        bootRegion[0] = 0xEB.toByte()
        bootRegion[1] = 0x76.toByte()
        bootRegion[2] = 0x90.toByte()
        "EXFAT   ".toByteArray(Charsets.US_ASCII).copyInto(bootRegion, 3)
        // Offsets 11..63 must be zero
        vbr.putLong(64, part.startLba)
        vbr.putLong(72, totalSectors)
        vbr.putInt(80, fatOffset.toInt())
        vbr.putInt(84, fatLength.toInt())
        vbr.putInt(88, clusterHeapOffset.toInt())
        vbr.putInt(92, clusterCount.toInt())
        vbr.putInt(96, rootDirFirstCluster)
        vbr.putInt(100, Random().nextInt())
        vbr.putShort(104, 0x0100) // Revision 1.00
        vbr.putShort(106, 0x0000) // VolumeFlags
        bootRegion[108] = bpsShift.toByte()
        bootRegion[109] = spcShift.toByte()
        bootRegion[110] = 1.toByte() // NumberOfFats = 1
        bootRegion[111] = 0x80.toByte() // DriveSelect
        bootRegion[112] = 0.toByte() // PercentInUse
        bootRegion[510] = 0x55.toByte()
        bootRegion[511] = 0xAA.toByte()

        // Extended boot sectors (1..8) each end with 0x55 0xAA
        for (sec in 1..8) {
            val base = sec * bps
            bootRegion[base + bps - 2] = 0x55.toByte()
            bootRegion[base + bps - 1] = 0xAA.toByte()
        }
        // Sectors 9 (OEM) and 10 (Reserved) remain zero

        // Sector 11: Official exFAT Boot Checksum over sectors 0..10 (skipping 106, 107, 112)
        val bootChecksum = computeExFatBootChecksum(bootRegion, 11 * bps)
        val csBuf = ByteBuffer.wrap(bootRegion, 11 * bps, bps).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until (bps / 4)) {
            csBuf.putInt(11 * bps + i * 4, bootChecksum)
        }

        // Write Main Boot Region (0..11) and Backup Boot Region (12..23)
        device.writeSectors(part.startLba, bootRegion)
        device.writeSectors(part.startLba + 12L, bootRegion)

        // 2. Write FAT table
        onStage("Writing exFAT allocation table…")
        val fatLba = part.startLba + fatOffset
        zeroSectorRange(device, fatLba, fatLength)

        val fatEntriesNeeded = rootDirFirstCluster + 1
        val fatInitSectors = ((fatEntriesNeeded * 4 + bps - 1) / bps).coerceAtLeast(1)
        val fatInit = ByteArray(fatInitSectors * bps)
        val fbb = ByteBuffer.wrap(fatInit).order(ByteOrder.LITTLE_ENDIAN)
        fbb.putInt(0, 0xFFFFFFF8.toInt())
        fbb.putInt(4, 0xFFFFFFFF.toInt())

        // Allocation bitmap chain
        for (c in bitmapFirstCluster until bitmapFirstCluster + bitmapClusters) {
            val next = if (c == bitmapFirstCluster + bitmapClusters - 1) 0xFFFFFFFF.toInt() else c + 1
            fbb.putInt(c * 4, next)
        }
        // Up-case table chain
        for (c in upCaseFirstCluster until upCaseFirstCluster + upCaseClusters) {
            val next = if (c == upCaseFirstCluster + upCaseClusters - 1) 0xFFFFFFFF.toInt() else c + 1
            fbb.putInt(c * 4, next)
        }
        // Root directory single cluster
        fbb.putInt(rootDirFirstCluster * 4, 0xFFFFFFFF.toInt())
        device.writeSectors(fatLba, fatInit)

        // 3. Write Allocation Bitmap at cluster 2
        onStage("Writing exFAT cluster bitmap…")
        val bitmapLba = part.startLba + clusterHeapOffset
        val bitmapTotalSectors = bitmapClusters.toLong() * spc
        zeroSectorRange(device, bitmapLba, bitmapTotalSectors)

        val bitmapHeadBytes = ((totalPreallocatedClusters + 7) / 8)
        val bitmapHeadSectors = ((bitmapHeadBytes + bps - 1) / bps).coerceAtLeast(1)
        val bitmapHead = ByteArray(bitmapHeadSectors * bps)
        for (bit in 0 until totalPreallocatedClusters) {
            bitmapHead[bit / 8] = (bitmapHead[bit / 8].toInt() or (1 shl (bit % 8))).toByte()
        }
        device.writeSectors(bitmapLba, bitmapHead)

        // 4. Write Up-Case Table
        onStage("Writing exFAT Unicode up-case table…")
        val upCaseLba = part.startLba + clusterHeapOffset + (upCaseFirstCluster - 2L) * spc
        val upCasePadded = ByteArray(upCaseClusters * clusterSize)
        System.arraycopy(upCaseTable, 0, upCasePadded, 0, upCaseTable.size)
        device.writeSectors(upCaseLba, upCasePadded)

        // 5. Write Root Directory (Volume Label + Allocation Bitmap + Up-Case Table entries)
        onStage("Creating exFAT root directory…")
        val rootDir = ByteArray(clusterSize)
        val rbb = ByteBuffer.wrap(rootDir).order(ByteOrder.LITTLE_ENDIAN)

        // Entry 0 (0..31): Volume Label (0x83 if non-empty, 0x03 if empty)
        val cleanLabel = part.label.trim().take(11)
        if (cleanLabel.isNotEmpty()) {
            rootDir[0] = 0x83.toByte()
            rootDir[1] = cleanLabel.length.toByte()
            cleanLabel.forEachIndexed { idx, ch ->
                val code = ch.code
                rootDir[2 + idx * 2] = (code and 0xFF).toByte()
                rootDir[2 + idx * 2 + 1] = ((code ushr 8) and 0xFF).toByte()
            }
        } else {
            rootDir[0] = 0x03.toByte()
        }

        // Entry 1 (32..63): Allocation Bitmap (0x81)
        rootDir[32] = 0x81.toByte()
        rootDir[33] = 0x00 // First allocation bitmap
        rbb.putInt(32 + 20, bitmapFirstCluster)
        rbb.putLong(32 + 24, bitmapBytes)

        // Entry 2 (64..95): Up-Case Table (0x82)
        rootDir[64] = 0x82.toByte()
        rbb.putInt(64 + 4, upCaseChecksum)
        rbb.putInt(64 + 20, upCaseFirstCluster)
        rbb.putLong(64 + 24, upCaseTable.size.toLong())

        val rootDirLba = part.startLba + clusterHeapOffset + (rootDirFirstCluster - 2L) * spc
        device.writeSectors(rootDirLba, rootDir)
    }

    // ============================================================================================
    // Helpers
    // ============================================================================================

    private suspend fun zeroSectorRange(device: UsbBlockDevice, startLba: Long, sectorCount: Long) {
        val bps = device.blockSize
        val zeroBuf = ByteArray(ZERO_CHUNK_SECTORS * bps)
        var lba = startLba
        var rem = sectorCount
        while (rem > 0L) {
            currentCoroutineContext().ensureActive()
            val n = minOf(rem, ZERO_CHUNK_SECTORS.toLong()).toInt()
            device.writeSectors(lba, zeroBuf, 0, n * bps)
            lba += n
            rem -= n
        }
    }

    private fun alignUp(value: Long, alignment: Long): Long {
        val mod = value % alignment
        return if (mod == 0L) value else value + (alignment - mod)
    }

    private fun sanitizeFatLabel(raw: String): String {
        val cleaned = raw.uppercase()
            .filter { it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' || it == ' ' }
            .trim()
            .take(11)
            .ifBlank { "FOLIO USB" }
        return cleaned.padEnd(11, ' ')
    }

    private fun buildFullUpCaseTable(): ByteArray {
        val table = ByteArray(65536 * 2)
        for (cp in 0 until 65536) {
            val upper = if (cp in 'a'.code..'z'.code) {
                cp - 32
            } else {
                val c = cp.toChar()
                val u = c.uppercaseChar()
                if (u.code in 0..65535) u.code else cp
            }
            table[cp * 2] = (upper and 0xFF).toByte()
            table[cp * 2 + 1] = ((upper ushr 8) and 0xFF).toByte()
        }
        return table
    }

    private fun computeExFatBootChecksum(bootRegion: ByteArray, lengthBytes: Int): Int {
        var checksum = 0
        for (i in 0 until lengthBytes) {
            if (i == 106 || i == 107 || i == 112) continue
            checksum = ((checksum and 1) shl 31) or (checksum ushr 1)
            checksum += (bootRegion[i].toInt() and 0xFF)
        }
        return checksum
    }

    private fun computeExFatTableChecksum(data: ByteArray): Int {
        var checksum = 0
        for (b in data) {
            checksum = ((checksum and 1) shl 31) or (checksum ushr 1)
            checksum += (b.toInt() and 0xFF)
        }
        return checksum
    }
}
