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
 * - FAT32, exFAT, and NTFS filesystems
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
                UsbFilesystem.NTFS -> formatNtfs(device, part) { stageDetail ->
                    onProgress(
                        UsbFormatProgress(
                            stageTitle = "Formatting Partition $partNum/$totalPartitions (NTFS)",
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
    // NTFS 3.1 FORMATTER (Full mkntfs / Linux ntfs3 / Android vold / Windows chkdsk parity)
    // ============================================================================================

    private suspend fun formatNtfs(
        device: UsbBlockDevice,
        part: PlannedPartition,
        onStage: (String) -> Unit,
    ) {
        val bps = device.blockSize
        val clusterSize = 4096
        val spc = (clusterSize / bps).coerceAtLeast(1)
        val usableSectors = (part.sectorCount - 1L).coerceAtLeast(1024L) // Last sector holds Backup VBR
        val totalClusters = usableSectors / spc

        // Non-overlapping, contiguous cluster layout
        val bootClusters = 2L // Clusters 0..1 ($Boot = 8 KB)
        val mftStartCluster = 4L
        val mftRecordCount = 24 // Records 0..15 system reserved + 16..23 clean free records
        val mftRecordSize = 1024
        val mftClusters = ((mftRecordCount * mftRecordSize) / clusterSize).toLong() // 6 clusters (4..9)

        // $Bitmap size rounded up to 8-byte (64-bit) boundary with trailing out-of-range bits set to 1
        val bitmapBytes = (((totalClusters + 63L) / 64L) * 8L).coerceAtLeast(8L)
        val bitmapClusters = ((bitmapBytes + clusterSize - 1L) / clusterSize).coerceAtLeast(1L)
        val bitmapStartCluster = mftStartCluster + mftClusters

        val upCaseTable = buildFullUpCaseTable()
        val upCaseClusters = (upCaseTable.size / clusterSize).toLong() // 32 clusters
        val upCaseStartCluster = bitmapStartCluster + bitmapClusters

        val attrDefData = buildNtfsAttrDefTable()
        val attrDefClusters = ((attrDefData.size + clusterSize - 1) / clusterSize).toLong()
        val attrDefStartCluster = upCaseStartCluster + upCaseClusters

        // Root directory $INDEX_ALLOCATION (1 cluster = 4096-byte INDX block containing all 12 system files)
        val rootIndexStartCluster = attrDefStartCluster + attrDefClusters
        val rootIndexClusters = 1L

        // $Secure:$SDS stream (256 KB primary + 4 KB mirror = 65 clusters, standard NTFS 3.1 layout)
        val sdsStartCluster = rootIndexStartCluster + rootIndexClusters
        val sdsClusters = 65L // 0x41000 bytes (mirror starts at 0x40000)

        val logFileClusters = minOf(512L, (totalClusters / 16L).coerceAtLeast(64L))
        val logFileStartCluster = sdsStartCluster + sdsClusters

        val mftMirrStartCluster = (totalClusters / 2L).coerceAtLeast(logFileStartCluster + logFileClusters + 4L)
        val mftMirrClusters = 1L // 4 MFT records x 1024 bytes = 4096 bytes

        // 1. NTFS VBR (Sector 0) + Backup VBR (Last sector of partition)
        onStage("Writing NTFS boot & backup sectors…")
        val bootArea = ByteArray((bootClusters * clusterSize).toInt())
        val vbr = ByteBuffer.wrap(bootArea, 0, bps).order(ByteOrder.LITTLE_ENDIAN)
        bootArea[0] = 0xEB.toByte()
        bootArea[1] = 0x52.toByte()
        bootArea[2] = 0x90.toByte()
        "NTFS    ".toByteArray(Charsets.US_ASCII).copyInto(bootArea, 3)
        vbr.putShort(11, bps.toShort())
        bootArea[13] = spc.toByte()
        bootArea[21] = 0xF8.toByte()
        vbr.putShort(24, 63)
        vbr.putShort(26, 255)
        vbr.putInt(28, part.startLba.toInt())
        vbr.putInt(36, 0x00800080)
        vbr.putLong(40, usableSectors)
        vbr.putLong(48, mftStartCluster)
        vbr.putLong(56, mftMirrStartCluster)
        bootArea[64] = 0xF6.toByte() // -10 => 2^10 = 1024 bytes per MFT record
        bootArea[68] = 1.toByte() // 1 cluster (4096 bytes) per Index Block
        vbr.putLong(72, Random().nextLong())
        bootArea[510] = 0x55.toByte()
        bootArea[511] = 0xAA.toByte()

        device.writeSectors(part.startLba, bootArea)
        device.writeSectors(part.startLba + part.sectorCount - 1L, bootArea.copyOfRange(0, bps))

        // 2. Write $Bitmap marking all allocated metadata clusters + trailing out-of-range bits
        onStage("Writing NTFS volume bitmap…")
        val bitmapLba = part.startLba + bitmapStartCluster * spc
        val bitmapTotalSectors = bitmapClusters * spc
        zeroSectorRange(device, bitmapLba, bitmapTotalSectors)

        val lowMetaEnd = (logFileStartCluster + logFileClusters).toInt()
        val lowBitmapByteLen = (lowMetaEnd + 7) / 8
        val lowBitmapSectors = ((lowBitmapByteLen + bps - 1) / bps).coerceAtLeast(1)
        val lowBitmapBuf = ByteArray(lowBitmapSectors * bps)
        fun setBitmapBit(buf: ByteArray, cluster: Long) {
            val byteIdx = (cluster / 8L).toInt()
            val bitIdx = (cluster % 8L).toInt()
            if (byteIdx in buf.indices) {
                buf[byteIdx] = (buf[byteIdx].toInt() or (1 shl bitIdx)).toByte()
            }
        }
        for (c in 0L until bootClusters) setBitmapBit(lowBitmapBuf, c)
        for (c in mftStartCluster until (logFileStartCluster + logFileClusters)) setBitmapBit(lowBitmapBuf, c)
        device.writeSectors(bitmapLba, lowBitmapBuf)

        // Mark $MFTMirr cluster in $Bitmap
        val mirrByteOffset = mftMirrStartCluster / 8L
        val mirrSectorIdx = mirrByteOffset / bps
        val mirrSecBuf = if (mirrSectorIdx < lowBitmapSectors) {
            lowBitmapBuf.copyOfRange((mirrSectorIdx * bps).toInt(), ((mirrSectorIdx + 1) * bps).toInt())
        } else {
            ByteArray(bps)
        }
        val localByte = (mirrByteOffset % bps).toInt()
        val localBit = (mftMirrStartCluster % 8L).toInt()
        mirrSecBuf[localByte] = (mirrSecBuf[localByte].toInt() or (1 shl localBit)).toByte()
        device.writeSectors(bitmapLba + mirrSectorIdx, mirrSecBuf)

        // Set trailing padding bits beyond totalClusters-1 to 1 in the last $Bitmap sector
        val totalBitmapBits = bitmapBytes * 8L
        if (totalBitmapBits > totalClusters) {
            val tailStartByte = totalClusters / 8L
            val tailEndByte = bitmapBytes - 1L
            val firstTailSec = tailStartByte / bps
            val lastTailSec = tailEndByte / bps
            for (secIdx in firstTailSec..lastTailSec) {
                val secBuf = if (secIdx == mirrSectorIdx) {
                    mirrSecBuf.copyOf()
                } else if (secIdx < lowBitmapSectors) {
                    lowBitmapBuf.copyOfRange((secIdx * bps).toInt(), ((secIdx + 1) * bps).toInt())
                } else {
                    ByteArray(bps)
                }
                val secFirstBit = secIdx * bps * 8L
                val secLastBit = secFirstBit + (bps * 8L) - 1L
                val fillFrom = maxOf(totalClusters, secFirstBit)
                val fillTo = minOf(totalBitmapBits - 1L, secLastBit)
                for (bit in fillFrom..fillTo) {
                    val relBit = (bit - secFirstBit).toInt()
                    secBuf[relBit / 8] = (secBuf[relBit / 8].toInt() or (1 shl (relBit % 8))).toByte()
                }
                device.writeSectors(bitmapLba + secIdx, secBuf)
            }
        }

        // 3. Write $UpCase table
        onStage("Writing NTFS Unicode up-case table…")
        device.writeSectors(part.startLba + upCaseStartCluster * spc, upCaseTable)

        // 4. Write $AttrDef table
        val attrDefPadded = ByteArray((attrDefClusters * clusterSize).toInt())
        System.arraycopy(attrDefData, 0, attrDefPadded, 0, attrDefData.size)
        device.writeSectors(part.startLba + attrDefStartCluster * spc, attrDefPadded)

        // 5. Build & write $Secure:$SDS (256 KB primary + mirrored security descriptor 0x100)
        onStage("Writing NTFS security descriptors (\$Secure)…")
        val defaultSd = buildDefaultNtfsSecurityDescriptor()
        val defaultSdHash = computeNtfsSecurityHash(defaultSd)
        val defaultSdEntryLen = 20 + defaultSd.size // 20-byte SDS header + SD bytes
        val sdsMirrorOffset = 0x40000 // 256 KB official NTFS $SDS mirror offset
        val sdsLogicalSize = sdsMirrorOffset.toLong() + ((defaultSdEntryLen + 15) / 16) * 16L

        val sdsPrimaryBlock = ByteArray(clusterSize)
        writeSdsEntry(sdsPrimaryBlock, 0, defaultSdHash, 0x100, 0L, defaultSd)
        val sdsLba = part.startLba + sdsStartCluster * spc
        zeroSectorRange(device, sdsLba, sdsClusters * spc)
        device.writeSectors(sdsLba, sdsPrimaryBlock)
        // Mirror copy at offset 0x40000 (cluster 64 of $SDS)
        device.writeSectors(sdsLba + 64L * spc, sdsPrimaryBlock)

        // 6. Initialize $LogFile filled with 0xFF (clean uninitialized NTFS journal marker)
        onStage("Initializing NTFS journal (\$LogFile)…")
        val ffChunk = ByteArray(ZERO_CHUNK_SECTORS * bps) { 0xFF.toByte() }
        var logLba = part.startLba + logFileStartCluster * spc
        var logRem = logFileClusters * spc
        while (logRem > 0L) {
            currentCoroutineContext().ensureActive()
            val n = minOf(logRem, ZERO_CHUNK_SECTORS.toLong()).toInt()
            device.writeSectors(logLba, ffChunk, 0, n * bps)
            logLba += n
            logRem -= n
        }

        val nowNtfs = unixMillisToNtfsTime(System.currentTimeMillis())

        // 7. Write Root Directory "." $INDEX_ALLOCATION (INDX block with all 12 system files in sorted order)
        onStage("Building NTFS root directory index…")
        val rootIndexEntries = listOf(
            NtfsIndexFileRef(4L, 4, "\$AttrDef", attrDefClusters * clusterSize, attrDefData.size.toLong(), 0x00000006),
            NtfsIndexFileRef(8L, 8, "\$BadClus", 0L, 0L, 0x00000006),
            NtfsIndexFileRef(6L, 6, "\$Bitmap", bitmapClusters * clusterSize, bitmapBytes, 0x00000006),
            NtfsIndexFileRef(7L, 7, "\$Boot", bootClusters * clusterSize, bootClusters * clusterSize, 0x00000006),
            NtfsIndexFileRef(11L, 11, "\$Extend", 0L, 0L, 0x10000006),
            NtfsIndexFileRef(2L, 2, "\$LogFile", logFileClusters * clusterSize, logFileClusters * clusterSize, 0x00000006),
            NtfsIndexFileRef(0L, 1, "\$MFT", mftClusters * clusterSize, mftRecordCount.toLong() * mftRecordSize, 0x00000006),
            NtfsIndexFileRef(1L, 1, "\$MFTMirr", mftMirrClusters * clusterSize, mftMirrClusters * clusterSize, 0x00000006),
            NtfsIndexFileRef(9L, 9, "\$Secure", 0L, 0L, 0x00000006),
            NtfsIndexFileRef(10L, 10, "\$UpCase", upCaseClusters * clusterSize, upCaseTable.size.toLong(), 0x00000006),
            NtfsIndexFileRef(3L, 3, "\$Volume", 0L, 0L, 0x00000006),
            NtfsIndexFileRef(5L, 5, ".", 0L, 0L, 0x10000006),
        )
        val rootIndxBlock = buildNtfsRootIndxBlock(rootIndexEntries, nowNtfs, clusterSize)
        device.writeSectors(part.startLba + rootIndexStartCluster * spc, rootIndxBlock)

        // 8. Build all 24 $MFT records & write $MFT + $MFTMirr
        onStage("Building NTFS Master File Table (\$MFT)…")
        val mftBytes = ByteArray(mftRecordCount * mftRecordSize)

        val mftBitmapPayload = ByteArray(8)
        mftBitmapPayload[0] = 0xFF.toByte()
        mftBitmapPayload[1] = 0xFF.toByte() // System records 0..15 reserved, 16..23 free

        val rootBitmapPayload = ByteArray(8).apply { this[0] = 0x01 }

        val systemRecords = listOf(
            // 0: $MFT
            buildNtfsMftRecord(
                recordNumber = 0,
                sequenceNumber = 1,
                flags = 0x0001,
                name = "\$MFT",
                ntfsTime = nowNtfs,
                fnAllocSize = mftClusters * clusterSize,
                fnDataSize = mftRecordCount.toLong() * mftRecordSize,
                extraAttrs = listOf(
                    buildNtfsNonResidentAttr(0x80, mftStartCluster, mftClusters, mftRecordCount.toLong() * mftRecordSize, clusterSize),
                    buildNtfsResidentAttr(0xB0, mftBitmapPayload),
                ),
            ),
            // 1: $MFTMirr
            buildNtfsMftRecord(
                recordNumber = 1,
                sequenceNumber = 1,
                flags = 0x0001,
                name = "\$MFTMirr",
                ntfsTime = nowNtfs,
                fnAllocSize = mftMirrClusters * clusterSize,
                fnDataSize = mftMirrClusters * clusterSize,
                extraAttrs = listOf(
                    buildNtfsNonResidentAttr(0x80, mftMirrStartCluster, mftMirrClusters, mftMirrClusters * clusterSize, clusterSize),
                ),
            ),
            // 2: $LogFile
            buildNtfsMftRecord(
                recordNumber = 2,
                sequenceNumber = 2,
                flags = 0x0001,
                name = "\$LogFile",
                ntfsTime = nowNtfs,
                fnAllocSize = logFileClusters * clusterSize,
                fnDataSize = logFileClusters * clusterSize,
                extraAttrs = listOf(
                    buildNtfsNonResidentAttr(0x80, logFileStartCluster, logFileClusters, logFileClusters * clusterSize, clusterSize),
                ),
            ),
            // 3: $Volume
            buildNtfsMftRecord(
                recordNumber = 3,
                sequenceNumber = 3,
                flags = 0x0001,
                name = "\$Volume",
                ntfsTime = nowNtfs,
                extraAttrs = listOf(
                    buildNtfsResidentAttr(0x60, encodeUtf16Le(part.label.trim().take(32))),
                    buildNtfsResidentAttr(
                        0x70,
                        ByteArray(12).apply {
                            this[8] = 3 // Major version 3
                            this[9] = 1 // Minor version 1 (NTFS 3.1)
                        },
                    ),
                ),
            ),
            // 4: $AttrDef
            buildNtfsMftRecord(
                recordNumber = 4,
                sequenceNumber = 4,
                flags = 0x0001,
                name = "\$AttrDef",
                ntfsTime = nowNtfs,
                fnAllocSize = attrDefClusters * clusterSize,
                fnDataSize = attrDefData.size.toLong(),
                extraAttrs = listOf(
                    buildNtfsNonResidentAttr(0x80, attrDefStartCluster, attrDefClusters, attrDefData.size.toLong(), clusterSize),
                ),
            ),
            // 5: . (Root directory — large index pointing to rootIndexStartCluster INDX block)
            buildNtfsMftRecord(
                recordNumber = 5,
                sequenceNumber = 5,
                flags = 0x0003, // InUse + Directory
                name = ".",
                ntfsTime = nowNtfs,
                fileAttributes = 0x10000006, // Directory + Hidden + System
                extraAttrs = listOf(
                    buildNtfsLargeIndexRootAttr(
                        indexName = "\$I30",
                        indexedAttrType = 0x30,
                        collationRule = 1,
                        clusterSize = clusterSize,
                    ),
                    buildNtfsNonResidentAttr(
                        typeCode = 0xA0, // $INDEX_ALLOCATION
                        startCluster = rootIndexStartCluster,
                        clusterCount = rootIndexClusters,
                        realSizeBytes = rootIndexClusters * clusterSize,
                        clusterSize = clusterSize,
                        name = "\$I30",
                    ),
                    buildNtfsResidentAttr(0xB0, rootBitmapPayload, name = "\$I30"),
                ),
            ),
            // 6: $Bitmap
            buildNtfsMftRecord(
                recordNumber = 6,
                sequenceNumber = 6,
                flags = 0x0001,
                name = "\$Bitmap",
                ntfsTime = nowNtfs,
                fnAllocSize = bitmapClusters * clusterSize,
                fnDataSize = bitmapBytes,
                extraAttrs = listOf(
                    buildNtfsNonResidentAttr(0x80, bitmapStartCluster, bitmapClusters, bitmapBytes, clusterSize),
                ),
            ),
            // 7: $Boot
            buildNtfsMftRecord(
                recordNumber = 7,
                sequenceNumber = 7,
                flags = 0x0001,
                name = "\$Boot",
                ntfsTime = nowNtfs,
                fnAllocSize = bootClusters * clusterSize,
                fnDataSize = bootClusters * clusterSize,
                extraAttrs = listOf(
                    buildNtfsNonResidentAttr(0x80, 0L, bootClusters, bootClusters * clusterSize, clusterSize),
                ),
            ),
            // 8: $BadClus (unnamed $DATA + non-resident "$Bad" $DATA with flags=0x0000 and 64-byte header)
            buildNtfsMftRecord(
                recordNumber = 8,
                sequenceNumber = 8,
                flags = 0x0001,
                name = "\$BadClus",
                ntfsTime = nowNtfs,
                extraAttrs = listOf(
                    buildNtfsResidentAttr(0x80, ByteArray(0)),
                    buildNtfsBadClusDataAttr(
                        name = "\$Bad",
                        totalClusters = totalClusters,
                        clusterSize = clusterSize,
                    ),
                ),
            ),
            // 9: $Secure ($SDS mirror stream + populated $SDH & $SII indexes for security_id 0x100)
            buildNtfsMftRecord(
                recordNumber = 9,
                sequenceNumber = 9,
                flags = 0x0001,
                name = "\$Secure",
                ntfsTime = nowNtfs,
                extraAttrs = listOf(
                    buildNtfsNonResidentAttr(
                        typeCode = 0x80,
                        startCluster = sdsStartCluster,
                        clusterCount = sdsClusters,
                        realSizeBytes = sdsLogicalSize,
                        clusterSize = clusterSize,
                        name = "\$SDS",
                    ),
                    buildNtfsSdhIndexRootAttr(
                        hash = defaultSdHash,
                        securityId = 0x100,
                        sdsOffset = 0L,
                        entryLength = defaultSdEntryLen,
                        clusterSize = clusterSize,
                    ),
                    buildNtfsSiiIndexRootAttr(
                        hash = defaultSdHash,
                        securityId = 0x100,
                        sdsOffset = 0L,
                        entryLength = defaultSdEntryLen,
                        clusterSize = clusterSize,
                    ),
                ),
            ),
            // 10: $UpCase
            buildNtfsMftRecord(
                recordNumber = 10,
                sequenceNumber = 10,
                flags = 0x0001,
                name = "\$UpCase",
                ntfsTime = nowNtfs,
                fnAllocSize = upCaseClusters * clusterSize,
                fnDataSize = upCaseTable.size.toLong(),
                extraAttrs = listOf(
                    buildNtfsNonResidentAttr(0x80, upCaseStartCluster, upCaseClusters, upCaseTable.size.toLong(), clusterSize),
                ),
            ),
            // 11: $Extend
            buildNtfsMftRecord(
                recordNumber = 11,
                sequenceNumber = 11,
                flags = 0x0003,
                name = "\$Extend",
                ntfsTime = nowNtfs,
                fileAttributes = 0x10000006,
                extraAttrs = listOf(
                    buildNtfsEmptyIndexRootAttr(
                        indexName = "\$I30",
                        indexedAttrType = 0x30,
                        collationRule = 1,
                        clusterSize = clusterSize,
                    ),
                ),
            ),
        )

        systemRecords.forEachIndexed { idx, rec ->
            System.arraycopy(rec, 0, mftBytes, idx * mftRecordSize, mftRecordSize)
        }
        // Populate records 12..15 (reserved) and 16..23 (free) with valid FILE headers & USA fixups
        for (recNum in systemRecords.size until mftRecordCount) {
            val stub = buildNtfsEmptyMftRecord(
                recordNumber = recNum,
                inUse = recNum < 16,
            )
            System.arraycopy(stub, 0, mftBytes, recNum * mftRecordSize, mftRecordSize)
        }

        // Write $MFT at mftStartCluster and $MFTMirr (first 4 records = 4096 bytes) at mftMirrStartCluster
        device.writeSectors(part.startLba + mftStartCluster * spc, mftBytes)
        device.writeSectors(part.startLba + mftMirrStartCluster * spc, mftBytes.copyOfRange(0, 4 * mftRecordSize))
    }

    private data class NtfsIndexFileRef(
        val mftRecord: Long,
        val seqNum: Int,
        val name: String,
        val allocSize: Long,
        val dataSize: Long,
        val fileAttrs: Int,
    )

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

    private fun unixMillisToNtfsTime(millis: Long): Long {
        return (millis + 11_644_473_600_000L) * 10_000L
    }

    private fun encodeUtf16Le(text: String): ByteArray {
        val out = ByteArray(text.length * 2)
        text.forEachIndexed { idx, c ->
            out[idx * 2] = (c.code and 0xFF).toByte()
            out[idx * 2 + 1] = ((c.code ushr 8) and 0xFF).toByte()
        }
        return out
    }

    /**
     * Standard self-relative Windows Security Descriptor (80 bytes):
     * Owner = BUILTIN\Administrators (S-1-5-32-544), Group = SYSTEM (S-1-5-18),
     * DACL = Everyone (S-1-1-0) Full Control (0x001F01FF).
     */
    private fun buildDefaultNtfsSecurityDescriptor(): ByteArray {
        // 20-byte header + 28-byte DACL (8 hdr + 20 ACE) + 16-byte Owner SID + 12-byte Group SID = 76 bytes (pad to 80)
        val sd = ByteArray(80)
        val bb = ByteBuffer.wrap(sd).order(ByteOrder.LITTLE_ENDIAN)
        sd[0] = 1 // Revision 1
        sd[1] = 0
        bb.putShort(2, 0x8004.toShort()) // SE_SELF_RELATIVE | SE_DACL_PRESENT
        bb.putInt(4, 48) // OffsetOwner
        bb.putInt(8, 64) // OffsetGroup
        bb.putInt(12, 0) // OffsetSacl
        bb.putInt(16, 20) // OffsetDacl

        // DACL at offset 20 (28 bytes)
        sd[20] = 2 // ACL_REVISION
        bb.putShort(22, 28) // AclSize
        bb.putShort(24, 1) // AceCount = 1
        // ACCESS_ALLOWED_ACE at offset 28 (20 bytes): Everyone (S-1-1-0) Full Control
        sd[28] = 0 // ACCESS_ALLOWED_ACE_TYPE
        sd[29] = 0x03 // OBJECT_INHERIT_ACE | CONTAINER_INHERIT_ACE
        bb.putShort(30, 20) // AceSize
        bb.putInt(32, 0x001F01FF) // Full Access mask
        // SID S-1-1-0 (12 bytes at offset 36)
        sd[36] = 1 // Revision
        sd[37] = 1 // SubAuthorityCount
        sd[43] = 1 // World Authority (1)
        bb.putInt(44, 0) // SubAuthority 0

        // Owner SID S-1-5-32-544 (16 bytes at offset 48)
        sd[48] = 1
        sd[49] = 2
        sd[55] = 5 // NT Authority (5)
        bb.putInt(56, 32)
        bb.putInt(60, 544)

        // Group SID S-1-5-18 (12 bytes at offset 64)
        sd[64] = 1
        sd[65] = 1
        sd[71] = 5 // NT Authority (5)
        bb.putInt(72, 18)
        return sd
    }

    private fun computeNtfsSecurityHash(sd: ByteArray): Int {
        val bb = ByteBuffer.wrap(sd).order(ByteOrder.LITTLE_ENDIAN)
        var hash = 0
        var i = 0
        while (i + 4 <= sd.size) {
            hash = ((hash shl 3) or (hash ushr 29)) + bb.getInt(i)
            i += 4
        }
        return hash
    }

    private fun writeSdsEntry(
        buf: ByteArray,
        offset: Int,
        hash: Int,
        securityId: Int,
        sdsOffset: Long,
        sd: ByteArray,
    ) {
        val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(offset, hash)
        bb.putInt(offset + 4, securityId)
        bb.putLong(offset + 8, sdsOffset)
        bb.putInt(offset + 16, 20 + sd.size)
        System.arraycopy(sd, 0, buf, offset + 20, sd.size)
    }

    private fun buildNtfsFileNamePayload(
        name: String,
        ntfsTime: Long,
        allocSize: Long,
        dataSize: Long,
        fileAttributes: Int,
    ): ByteArray {
        val nameUtf16 = encodeUtf16Le(name)
        val fnPayload = ByteArray(66 + nameUtf16.size)
        val fnb = ByteBuffer.wrap(fnPayload).order(ByteOrder.LITTLE_ENDIAN)
        fnb.putLong(0, (5L shl 48) or 5L) // Parent = Root "." (record 5, seq 5)
        fnb.putLong(8, ntfsTime)
        fnb.putLong(16, ntfsTime)
        fnb.putLong(24, ntfsTime)
        fnb.putLong(32, ntfsTime)
        fnb.putLong(40, allocSize)
        fnb.putLong(48, dataSize)
        fnb.putInt(56, fileAttributes)
        fnPayload[64] = name.length.toByte()
        fnPayload[65] = 3.toByte() // Win32 & DOS namespace
        System.arraycopy(nameUtf16, 0, fnPayload, 66, nameUtf16.size)
        return fnPayload
    }

    private fun buildNtfsRootIndxBlock(
        entries: List<NtfsIndexFileRef>,
        ntfsTime: Long,
        clusterSize: Int,
    ): ByteArray {
        val block = ByteArray(clusterSize)
        val bb = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN)

        // INDX header (24 bytes) + INDEX_HDR (16 bytes) = 40 bytes; USA at 40..57 (18 bytes) -> entries at 64
        "INDX".toByteArray(Charsets.US_ASCII).copyInto(block, 0)
        bb.putShort(4, 40) // usa_off
        bb.putShort(6, 9) // usa_cnt = 1 USN + 8 sector fixups (4096/512)
        bb.putLong(8, 0L) // LSN
        bb.putLong(16, 0L) // VCN = 0

        val indexHdrOff = 24
        val firstEntryAbsOff = 64
        var cursor = firstEntryAbsOff

        for (ref in entries) {
            val fnKey = buildNtfsFileNamePayload(ref.name, ntfsTime, ref.allocSize, ref.dataSize, ref.fileAttrs)
            val entryLen = ((16 + fnKey.size + 7) / 8) * 8
            if (cursor + entryLen + 16 > clusterSize - 8) break
            val mftRef = (ref.seqNum.toLong() shl 48) or ref.mftRecord
            bb.putLong(cursor, mftRef)
            bb.putShort(cursor + 8, entryLen.toShort())
            bb.putShort(cursor + 10, fnKey.size.toShort())
            bb.putInt(cursor + 12, 0) // Leaf entry
            System.arraycopy(fnKey, 0, block, cursor + 16, fnKey.size)
            cursor += entryLen
        }

        // End-of-Index entry (16 bytes)
        bb.putShort(cursor + 8, 16)
        bb.putShort(cursor + 10, 0)
        bb.putInt(cursor + 12, 2) // INDEX_ENTRY_END
        cursor += 16

        // Fill INDEX_HDR at offset 24
        bb.putInt(indexHdrOff, firstEntryAbsOff - indexHdrOff) // de_off = 40
        bb.putInt(indexHdrOff + 4, cursor - indexHdrOff) // used_size
        bb.putInt(indexHdrOff + 8, clusterSize - indexHdrOff) // allocated_size = 4072
        block[indexHdrOff + 12] = 0 // Leaf node

        // Apply multi-sector USA fixups across all 8 sectors (512B each)
        val usn: Short = 1
        bb.putShort(40, usn)
        for (sec in 0 until (clusterSize / 512)) {
            val tailOff = (sec + 1) * 512 - 2
            bb.putShort(42 + sec * 2, bb.getShort(tailOff))
            bb.putShort(tailOff, usn)
        }
        return block
    }

    private fun buildNtfsEmptyMftRecord(recordNumber: Int, inUse: Boolean): ByteArray {
        val record = ByteArray(1024)
        val bb = ByteBuffer.wrap(record).order(ByteOrder.LITTLE_ENDIAN)
        "FILE".toByteArray(Charsets.US_ASCII).copyInto(record, 0)
        bb.putShort(4, 48)
        bb.putShort(6, 3)
        bb.putShort(16, 1)
        bb.putShort(18, if (inUse) 1 else 0)
        bb.putShort(20, 56)
        bb.putShort(22, if (inUse) 1 else 0)
        bb.putInt(24, 64)
        bb.putInt(28, 1024)
        bb.putInt(44, recordNumber)
        bb.putInt(56, -1) // End of attributes
        val usn: Short = 1
        bb.putShort(48, usn)
        bb.putShort(50, bb.getShort(510))
        bb.putShort(52, bb.getShort(1022))
        bb.putShort(510, usn)
        bb.putShort(1022, usn)
        return record
    }

    private fun buildNtfsMftRecord(
        recordNumber: Int,
        sequenceNumber: Int,
        flags: Int,
        name: String,
        ntfsTime: Long,
        fileAttributes: Int = 0x00000006, // Hidden + System
        fnAllocSize: Long = 0L,
        fnDataSize: Long = 0L,
        extraAttrs: List<ByteArray>,
    ): ByteArray {
        val record = ByteArray(1024)
        val bb = ByteBuffer.wrap(record).order(ByteOrder.LITTLE_ENDIAN)

        // FILE record header (48 bytes + 8-byte USA = 56 bytes)
        "FILE".toByteArray(Charsets.US_ASCII).copyInto(record, 0)
        bb.putShort(4, 48) // Update sequence array offset
        bb.putShort(6, 3) // Update sequence size (1 USN + 2 sector fixups)
        bb.putLong(8, 0L) // $LogFile sequence number
        bb.putShort(16, sequenceNumber.toShort())
        bb.putShort(18, 1) // Hard link count
        bb.putShort(20, 56) // First attribute offset (8-byte aligned)
        bb.putShort(22, flags.toShort())
        bb.putInt(28, 1024) // Allocated size of FILE record
        bb.putLong(32, 0L) // Base record reference
        bb.putInt(44, recordNumber) // Record number (NTFS 3.1)

        // NTFS 3.1 Standard Information attribute (0x10, 72 bytes with security_id = 0x100)
        val stdInfoPayload = ByteArray(72)
        val sib = ByteBuffer.wrap(stdInfoPayload).order(ByteOrder.LITTLE_ENDIAN)
        sib.putLong(0, ntfsTime)
        sib.putLong(8, ntfsTime)
        sib.putLong(16, ntfsTime)
        sib.putLong(24, ntfsTime)
        sib.putInt(32, fileAttributes)
        sib.putInt(52, 0x100) // security_id referencing $Secure entry 0x100
        val stdInfoAttr = buildNtfsResidentAttr(0x10, stdInfoPayload)

        // File Name attribute (0x30)
        val fnPayload = buildNtfsFileNamePayload(name, ntfsTime, fnAllocSize, fnDataSize, fileAttributes)
        val fnAttr = buildNtfsResidentAttr(0x30, fnPayload, residentFlags = 0x01)

        var cursor = 56
        var nextAttrId = 0
        val allAttrs = listOf(stdInfoAttr, fnAttr) + extraAttrs
        for (attr in allAttrs) {
            if (cursor + attr.size + 8 > 1020) break
            System.arraycopy(attr, 0, record, cursor, attr.size)
            record[cursor + 14] = (nextAttrId and 0xFF).toByte()
            record[cursor + 15] = ((nextAttrId ushr 8) and 0xFF).toByte()
            nextAttrId++
            cursor += attr.size
        }
        // End-of-attributes marker (0xFFFFFFFF)
        bb.putInt(cursor, -1)
        cursor += 8
        bb.putInt(24, cursor) // Real used size of FILE record
        bb.putShort(40, nextAttrId.toShort()) // Next attribute ID

        // Apply NTFS multi-sector Update Sequence Array (USA) fixup
        val usn: Short = 1
        bb.putShort(48, usn)
        bb.putShort(50, bb.getShort(510))
        bb.putShort(52, bb.getShort(1022))
        bb.putShort(510, usn)
        bb.putShort(1022, usn)
        return record
    }

    private fun buildNtfsResidentAttr(
        typeCode: Int,
        payload: ByteArray,
        name: String? = null,
        residentFlags: Byte = 0,
    ): ByteArray {
        val nameBytes = name?.let { encodeUtf16Le(it) } ?: ByteArray(0)
        val valueOffset = ((24 + nameBytes.size + 7) / 8) * 8
        val totalLen = ((valueOffset + payload.size + 7) / 8) * 8
        val attr = ByteArray(totalLen)
        val bb = ByteBuffer.wrap(attr).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(0, typeCode)
        bb.putInt(4, totalLen)
        attr[8] = 0 // Resident
        attr[9] = (name?.length ?: 0).toByte()
        bb.putShort(10, 24)
        bb.putShort(12, 0)
        bb.putInt(16, payload.size)
        bb.putShort(20, valueOffset.toShort())
        attr[22] = residentFlags
        if (nameBytes.isNotEmpty()) {
            System.arraycopy(nameBytes, 0, attr, 24, nameBytes.size)
        }
        System.arraycopy(payload, 0, attr, valueOffset, payload.size)
        return attr
    }

    private fun buildNtfsNonResidentAttr(
        typeCode: Int,
        startCluster: Long,
        clusterCount: Long,
        realSizeBytes: Long,
        clusterSize: Int,
        name: String? = null,
    ): ByteArray {
        val nameBytes = name?.let { encodeUtf16Le(it) } ?: ByteArray(0)
        val runOffset = ((64 + nameBytes.size + 7) / 8) * 8
        val runBytes = encodeNtfsDataRun(clusterCount, startCluster)
        val totalLen = ((runOffset + runBytes.size + 7) / 8) * 8
        val attr = ByteArray(totalLen)
        val bb = ByteBuffer.wrap(attr).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(0, typeCode)
        bb.putInt(4, totalLen)
        attr[8] = 1 // Non-resident
        attr[9] = (name?.length ?: 0).toByte()
        bb.putShort(10, 64)
        bb.putLong(16, 0L) // Starting VCN
        bb.putLong(24, (clusterCount - 1L).coerceAtLeast(0L)) // Last VCN
        bb.putShort(32, runOffset.toShort()) // Data runs offset
        val allocSize = clusterCount * clusterSize.toLong()
        bb.putLong(40, allocSize)
        bb.putLong(48, realSizeBytes)
        bb.putLong(56, realSizeBytes)
        if (nameBytes.isNotEmpty()) {
            System.arraycopy(nameBytes, 0, attr, 64, nameBytes.size)
        }
        System.arraycopy(runBytes, 0, attr, runOffset, runBytes.size)
        return attr
    }

    private fun buildNtfsBadClusDataAttr(
        name: String,
        totalClusters: Long,
        clusterSize: Int,
    ): ByteArray {
        val nameBytes = encodeUtf16Le(name)
        val runOffset = ((64 + nameBytes.size + 7) / 8) * 8
        val lenBytes = encodeSignedMinimalLE(totalClusters)
        // Sparse run (offset_size = 0) with standard 64-byte header (flags = 0x0000, matching mkntfs)
        val runBytes = ByteArray(1 + lenBytes.size + 1)
        runBytes[0] = (lenBytes.size and 0x0F).toByte()
        System.arraycopy(lenBytes, 0, runBytes, 1, lenBytes.size)
        runBytes[runBytes.lastIndex] = 0

        val totalLen = ((runOffset + runBytes.size + 7) / 8) * 8
        val attr = ByteArray(totalLen)
        val bb = ByteBuffer.wrap(attr).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(0, 0x80) // $DATA
        bb.putInt(4, totalLen)
        attr[8] = 1 // Non-resident
        attr[9] = name.length.toByte()
        bb.putShort(10, 64)
        bb.putShort(12, 0) // flags = 0 (64-byte header!)
        bb.putLong(16, 0L)
        bb.putLong(24, (totalClusters - 1L).coerceAtLeast(0L))
        bb.putShort(32, runOffset.toShort())
        bb.putLong(40, 0L) // Allocated size = 0
        bb.putLong(48, totalClusters * clusterSize.toLong()) // Logical size
        bb.putLong(56, 0L) // Initialized size
        System.arraycopy(nameBytes, 0, attr, 64, nameBytes.size)
        System.arraycopy(runBytes, 0, attr, runOffset, runBytes.size)
        return attr
    }

    private fun encodeNtfsDataRun(lengthClusters: Long, lcnOffset: Long): ByteArray {
        val lenBytes = encodeSignedMinimalLE(lengthClusters)
        val offBytes = encodeSignedMinimalLE(lcnOffset)
        val out = ByteArray(1 + lenBytes.size + offBytes.size + 1)
        out[0] = ((offBytes.size shl 4) or lenBytes.size).toByte()
        System.arraycopy(lenBytes, 0, out, 1, lenBytes.size)
        System.arraycopy(offBytes, 0, out, 1 + lenBytes.size, offBytes.size)
        out[out.lastIndex] = 0 // Terminator
        return out
    }

    private fun encodeSignedMinimalLE(value: Long): ByteArray {
        val bytes = mutableListOf<Byte>()
        var v = value
        do {
            bytes.add((v and 0xFF).toByte())
            v = v shr 8
        } while (v != 0L && v != -1L)
        if (value >= 0L && (bytes.last().toInt() and 0x80) != 0) {
            bytes.add(0x00)
        }
        return bytes.toByteArray()
    }

    private fun buildNtfsEmptyIndexRootAttr(
        indexName: String,
        indexedAttrType: Int,
        collationRule: Int,
        clusterSize: Int,
    ): ByteArray {
        val payload = ByteArray(48)
        val bb = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(0, indexedAttrType)
        bb.putInt(4, collationRule)
        bb.putInt(8, clusterSize)
        payload[12] = 1
        bb.putInt(16, 16)
        bb.putInt(20, 32)
        bb.putInt(24, 32)
        payload[28] = 0
        bb.putShort(32 + 8, 16)
        bb.putShort(32 + 10, 0)
        bb.putInt(32 + 12, 2) // INDEX_ENTRY_END
        return buildNtfsResidentAttr(0x90, payload, name = indexName)
    }

    private fun buildNtfsLargeIndexRootAttr(
        indexName: String,
        indexedAttrType: Int,
        collationRule: Int,
        clusterSize: Int,
    ): ByteArray {
        // Points to VCN 0 in $INDEX_ALLOCATION
        val payload = ByteArray(56)
        val bb = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(0, indexedAttrType)
        bb.putInt(4, collationRule)
        bb.putInt(8, clusterSize)
        payload[12] = 1
        bb.putInt(16, 16) // de_off
        bb.putInt(20, 40) // used_size (16 hdr + 24 node-end entry)
        bb.putInt(24, 40) // alloc_size
        payload[28] = 1 // INDEX_LARGE (has $INDEX_ALLOCATION)
        // End-of-index entry with sub-node VCN = 0 (24 bytes at offset 32)
        bb.putShort(32 + 8, 24) // entry len = 24
        bb.putShort(32 + 10, 0) // key len = 0
        bb.putInt(32 + 12, 3) // INDEX_ENTRY_NODE (1) | INDEX_ENTRY_END (2)
        bb.putLong(32 + 16, 0L) // Sub-node VCN = 0
        return buildNtfsResidentAttr(0x90, payload, name = indexName)
    }

    private fun buildNtfsSdhIndexRootAttr(
        hash: Int,
        securityId: Int,
        sdsOffset: Long,
        entryLength: Int,
        clusterSize: Int,
    ): ByteArray {
        // 16 IndexRootHdr + 16 IndexNodeHdr + 48 SDH entry + 16 End entry = 96 bytes
        val payload = ByteArray(96)
        val bb = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(0, 0)
        bb.putInt(4, 0x11) // COLLATION_SECURITY_HASH
        bb.putInt(8, clusterSize)
        payload[12] = 1
        bb.putInt(16, 16) // de_off
        bb.putInt(20, 80) // used_size (16 + 48 + 16)
        bb.putInt(24, 80) // alloc_size
        payload[28] = 0 // Small index

        // Entry 0 at offset 32 (48 bytes): 16 hdr + 8 key (hash, id) + 24 data (hash, id, off, len, "II\0\0")
        bb.putShort(32, 24) // data_off = 16 + 8
        bb.putShort(32 + 2, 20) // data_len = 20 (SDS_HEADER)
        bb.putShort(32 + 8, 48) // entry_len
        bb.putShort(32 + 10, 8) // key_len
        bb.putInt(32 + 12, 0) // flags
        // Key at offset 48 (8 bytes)
        bb.putInt(48, hash)
        bb.putInt(52, securityId)
        // Data at offset 56 (24 bytes)
        bb.putInt(56, hash)
        bb.putInt(60, securityId)
        bb.putLong(64, sdsOffset)
        bb.putInt(72, entryLength)
        payload[76] = 'I'.code.toByte()
        payload[77] = 'I'.code.toByte()

        // End-of-Index entry at offset 80 (16 bytes)
        bb.putShort(80 + 8, 16)
        bb.putShort(80 + 10, 0)
        bb.putInt(80 + 12, 2)
        return buildNtfsResidentAttr(0x90, payload, name = "\$SDH")
    }

    private fun buildNtfsSiiIndexRootAttr(
        hash: Int,
        securityId: Int,
        sdsOffset: Long,
        entryLength: Int,
        clusterSize: Int,
    ): ByteArray {
        // 16 IndexRootHdr + 16 IndexNodeHdr + 40 SII entry + 16 End entry = 88 bytes
        val payload = ByteArray(88)
        val bb = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(0, 0)
        bb.putInt(4, 0x10) // COLLATION_ULONG
        bb.putInt(8, clusterSize)
        payload[12] = 1
        bb.putInt(16, 16) // de_off
        bb.putInt(20, 72) // used_size (16 + 40 + 16)
        bb.putInt(24, 72) // alloc_size
        payload[28] = 0 // Small index

        // Entry 0 at offset 32 (40 bytes): 16 hdr + 4 key (id) + 20 data (hash, id, off, len)
        bb.putShort(32, 20) // data_off = 16 + 4
        bb.putShort(32 + 2, 20) // data_len = 20
        bb.putShort(32 + 8, 40) // entry_len
        bb.putShort(32 + 10, 4) // key_len
        bb.putInt(32 + 12, 0)
        // Key at offset 48 (4 bytes)
        bb.putInt(48, securityId)
        // Data at offset 52 (20 bytes)
        bb.putInt(52, hash)
        bb.putInt(56, securityId)
        bb.putLong(60, sdsOffset)
        bb.putInt(68, entryLength)

        // End-of-Index entry at offset 72 (16 bytes)
        bb.putShort(72 + 8, 16)
        bb.putShort(72 + 10, 0)
        bb.putInt(72 + 12, 2)
        return buildNtfsResidentAttr(0x90, payload, name = "\$SII")
    }

    private fun buildNtfsAttrDefTable(): ByteArray {
        data class Def(val name: String, val type: Int, val flags: Int, val minSize: Long, val maxSize: Long)
        val defs = listOf(
            Def("\$STANDARD_INFORMATION", 0x10, 0x40, 48, 72),
            Def("\$ATTRIBUTE_LIST", 0x20, 0x80, 0, -1),
            Def("\$FILE_NAME", 0x30, 0x42, 68, 578),
            Def("\$OBJECT_ID", 0x40, 0x40, 0, 256),
            Def("\$SECURITY_DESCRIPTOR", 0x50, 0x80, 0, -1),
            Def("\$VOLUME_NAME", 0x60, 0x40, 2, 256),
            Def("\$VOLUME_INFORMATION", 0x70, 0x40, 12, 12),
            Def("\$DATA", 0x80, 0x00, 0, -1),
            Def("\$INDEX_ROOT", 0x90, 0x40, 0, -1),
            Def("\$INDEX_ALLOCATION", 0xA0, 0x80, 0, -1),
            Def("\$BITMAP", 0xB0, 0x80, 0, -1),
            Def("\$REPARSE_POINT", 0xC0, 0x80, 0, 16384),
            Def("\$EA_INFORMATION", 0xD0, 0x40, 8, 8),
            Def("\$EA", 0xE0, 0x00, 0, 65536),
            Def("\$PROPERTY_SET", 0xF0, 0x00, 0, -1),
            Def("\$LOGGED_UTILITY_STREAM", 0x100, 0x80, 0, 65536),
        )
        val entrySize = 160
        val table = ByteArray((defs.size + 1) * entrySize)
        val bb = ByteBuffer.wrap(table).order(ByteOrder.LITTLE_ENDIAN)
        defs.forEachIndexed { idx, d ->
            val off = idx * entrySize
            val utf16 = encodeUtf16Le(d.name)
            System.arraycopy(utf16, 0, table, off, minOf(utf16.size, 128))
            bb.putInt(off + 128, d.type)
            bb.putInt(off + 140, d.flags)
            bb.putLong(off + 144, d.minSize)
            bb.putLong(off + 152, d.maxSize)
        }
        return table
    }
}
