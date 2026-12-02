package com.example.usb

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.zip.CRC32

enum class PartitionScheme(val label: String, val subtitle: String) {
    MBR("MBR", "Universal compatibility (up to 2 TB, max 4 partitions)"),
    GPT("GPT", "Modern GUID partition table (>2 TB & robust backup header)"),
}

enum class UsbFilesystem(
    val label: String,
    val mbrTypeByte: Byte,
    val maxSingleFileHint: String,
) {
    FAT32("FAT32", 0x0C.toByte(), "Max 4 GB file · Universal (Android, TVs, cars, PC)"),
    EXFAT("exFAT", 0x07.toByte(), "No 4 GB limit · Best for Android OTG, Windows & macOS"),
    NTFS("NTFS", 0x07.toByte(), "No 4 GB limit · Best for Windows PCs & large media"),
}

enum class UsbFormatMode(val label: String, val description: String) {
    QUICK_FORMAT("Quick Format", "Writes new partition table and fresh filesystem metadata in seconds"),
    FULL_FORMAT("Full Format", "Zero-fills every sector across the partition before creating the filesystem (slower, thorough)"),
}

data class UsbPartitionInfo(
    val index: Int,
    val startLba: Long,
    val sectorCount: Long,
    val sizeBytes: Long,
    val typeCode: Int,
    val detectedFilesystem: String,
    val label: String,
)

data class UsbPartitionDraft(
    val id: String = UUID.randomUUID().toString().take(8),
    val label: String,
    val filesystem: UsbFilesystem,
    val sizeMegabytes: Long,
)

data class UsbDiskInspection(
    val hardware: UsbHardwareDeviceInfo,
    val scsiVendor: String,
    val scsiProduct: String,
    val blockSize: Int,
    val totalBlocks: Long,
    val totalBytes: Long,
    val detectedScheme: String,
    val partitions: List<UsbPartitionInfo>,
)

data class PlannedPartition(
    val index: Int,
    val startLba: Long,
    val sectorCount: Long,
    val label: String,
    val filesystem: UsbFilesystem,
)

/**
 * Pure-Kotlin MBR and GPT partition table reader & writer with 1 MiB (2048-sector) alignment
 * and compliant GPT CRC32 checksums.
 */
object PartitionTableManager {

    const val ALIGNMENT_SECTORS = 2048L // 1 MiB alignment for optimal flash wear-leveling
    private val MICROSOFT_BASIC_DATA_GUID = byteArrayOf(
        // EBD0A0A2-B9E5-4433-87C0-68B6B72699C7 in mixed-endian GPT GUID wire format
        0xA2.toByte(), 0xA0.toByte(), 0xD0.toByte(), 0xEB.toByte(),
        0xE5.toByte(), 0xB9.toByte(),
        0x33.toByte(), 0x44.toByte(),
        0x87.toByte(), 0xC0.toByte(),
        0x68.toByte(), 0xB6.toByte(), 0xB7.toByte(), 0x26.toByte(), 0x99.toByte(), 0xC7.toByte(),
    )

    fun inspectDisk(device: UsbBlockDevice): UsbDiskInspection {
        val mbr = device.readSectors(0L, 1)
        val hasBootSig = (mbr[510].toInt() and 0xFF) == 0x55 && (mbr[511].toInt() and 0xFF) == 0xAA

        val partitions = mutableListOf<UsbPartitionInfo>()
        var scheme = "Unpartitioned / Raw"

        if (hasBootSig) {
            val isProtectiveGpt = (0 until 4).any { i ->
                val type = mbr[446 + i * 16 + 4].toInt() and 0xFF
                type == 0xEE
            }

            if (isProtectiveGpt && device.totalBlocks > 34L) {
                val gptHeader = device.readSectors(1L, 1)
                val sig = String(gptHeader, 0, 8, Charsets.US_ASCII)
                if (sig == "EFI PART") {
                    scheme = "GPT"
                    val hdr = ByteBuffer.wrap(gptHeader).order(ByteOrder.LITTLE_ENDIAN)
                    val entriesStartLba = hdr.getLong(72)
                    val entryCount = hdr.getInt(80).coerceIn(0, 128)
                    val entrySize = hdr.getInt(84).coerceIn(128, 512)
                    val totalEntryBytes = entryCount * entrySize
                    val sectorsToRead = ((totalEntryBytes + device.blockSize - 1) / device.blockSize).coerceAtMost(32)
                    if (sectorsToRead > 0 && entriesStartLba + sectorsToRead < device.totalBlocks) {
                        val table = device.readSectors(entriesStartLba, sectorsToRead)
                        var partIdx = 1
                        for (i in 0 until entryCount) {
                            val off = i * entrySize
                            if (off + 128 > table.size) break
                            val allZeroType = (0 until 16).all { table[off + it] == 0.toByte() }
                            if (allZeroType) continue
                            val eb = ByteBuffer.wrap(table, off, entrySize).order(ByteOrder.LITTLE_ENDIAN)
                            val firstLba = eb.getLong(off + 32)
                            val lastLba = eb.getLong(off + 40)
                            if (firstLba <= 0L || lastLba < firstLba || lastLba >= device.totalBlocks) continue
                            val count = (lastLba - firstLba) + 1L
                            val (fs, volLabel) = detectFilesystemOnLba(device, firstLba)
                            val gptName = readUtf16LeString(table, off + 56, 72)
                            partitions.add(
                                UsbPartitionInfo(
                                    index = partIdx++,
                                    startLba = firstLba,
                                    sectorCount = count,
                                    sizeBytes = count * device.blockSize.toLong(),
                                    typeCode = 0xEE,
                                    detectedFilesystem = fs,
                                    label = volLabel.ifBlank { gptName.ifBlank { "Partition ${partIdx - 1}" } },
                                )
                            )
                        }
                    }
                }
            }

            if (scheme != "GPT") {
                val bb = ByteBuffer.wrap(mbr).order(ByteOrder.LITTLE_ENDIAN)
                var foundMbrEntry = false
                for (i in 0 until 4) {
                    val off = 446 + i * 16
                    val type = mbr[off + 4].toInt() and 0xFF
                    val startLba = bb.getInt(off + 8).toLong() and 0xFFFFFFFFL
                    val count = bb.getInt(off + 12).toLong() and 0xFFFFFFFFL
                    if (type == 0 || count == 0L || startLba >= device.totalBlocks) continue
                    foundMbrEntry = true
                    val (fs, volLabel) = detectFilesystemOnLba(device, startLba)
                    val fsName = if (fs == "Unknown") mbrTypeLabel(type) else fs
                    partitions.add(
                        UsbPartitionInfo(
                            index = i + 1,
                            startLba = startLba,
                            sectorCount = count,
                            sizeBytes = count * device.blockSize.toLong(),
                            typeCode = type,
                            detectedFilesystem = fsName,
                            label = volLabel.ifBlank { "Partition ${i + 1}" },
                        )
                    )
                }
                if (foundMbrEntry) {
                    scheme = "MBR"
                } else {
                    // Could be a superfloppy (no partition table, filesystem directly at LBA 0)
                    val (fs, volLabel) = detectFilesystemFromSector(mbr)
                    if (fs != "Unknown") {
                        scheme = "Superfloppy (No Partition Table)"
                        partitions.add(
                            UsbPartitionInfo(
                                index = 1,
                                startLba = 0L,
                                sectorCount = device.totalBlocks,
                                sizeBytes = device.totalBytes,
                                typeCode = 0,
                                detectedFilesystem = fs,
                                label = volLabel.ifBlank { "USB Volume" },
                            )
                        )
                    }
                }
            }
        }

        return UsbDiskInspection(
            hardware = device.deviceInfo,
            scsiVendor = device.scsiVendor,
            scsiProduct = device.scsiProduct,
            blockSize = device.blockSize,
            totalBlocks = device.totalBlocks,
            totalBytes = device.totalBytes,
            detectedScheme = scheme,
            partitions = partitions,
        )
    }

    /**
     * Converts user partition drafts into aligned, non-overlapping LBA ranges.
     */
    fun planPartitions(
        totalBlocks: Long,
        blockSize: Int,
        scheme: PartitionScheme,
        drafts: List<UsbPartitionDraft>,
    ): List<PlannedPartition> {
        require(drafts.isNotEmpty()) { "Add at least one partition to format." }
        if (scheme == PartitionScheme.MBR) {
            require(drafts.size <= 4) { "MBR supports up to 4 primary partitions." }
        } else {
            require(drafts.size <= 8) { "Up to 8 partitions are supported in one layout." }
        }

        val lastUsableLba = if (scheme == PartitionScheme.GPT) {
            totalBlocks - 34L // Reserve 33 sectors for backup GPT table + header
        } else {
            minOf(totalBlocks - 1L, 0xFFFFFFFFL - 1L)
        }
        require(lastUsableLba > ALIGNMENT_SECTORS + 8192L) {
            "USB drive capacity is too small to partition."
        }

        val sectorsPerMb = (1024L * 1024L) / blockSize.toLong()
        val minPartitionSectors = 32L * sectorsPerMb // 32 MiB minimum (required for valid FAT32 cluster count)

        val planned = mutableListOf<PlannedPartition>()
        var cursorLba = ALIGNMENT_SECTORS

        drafts.forEachIndexed { idx, draft ->
            val remainingSectors = lastUsableLba - cursorLba + 1L
            require(remainingSectors >= minPartitionSectors) {
                "Not enough remaining space on USB drive for partition ${idx + 1}."
            }
            val isLast = idx == drafts.lastIndex
            val requestedSectors = (draft.sizeMegabytes * sectorsPerMb)
                .coerceAtLeast(minPartitionSectors)
                // Round to 1 MiB alignment
                .let { ((it + ALIGNMENT_SECTORS - 1L) / ALIGNMENT_SECTORS) * ALIGNMENT_SECTORS }

            val reservedForLater = (drafts.size - 1 - idx) * minPartitionSectors
            val maxAllowedHere = (remainingSectors - reservedForLater).coerceAtLeast(minPartitionSectors)
            val finalSectors = if (isLast && requestedSectors >= maxAllowedHere - ALIGNMENT_SECTORS) {
                remainingSectors
            } else {
                minOf(requestedSectors, maxAllowedHere)
            }

            planned.add(
                PlannedPartition(
                    index = idx + 1,
                    startLba = cursorLba,
                    sectorCount = finalSectors,
                    label = draft.label.trim().ifBlank { "USB_${idx + 1}" },
                    filesystem = draft.filesystem,
                )
            )
            cursorLba += finalSectors
        }
        return planned
    }

    fun writePartitionTable(
        device: UsbBlockDevice,
        scheme: PartitionScheme,
        partitions: List<PlannedPartition>,
    ) {
        when (scheme) {
            PartitionScheme.MBR -> writeMbrTable(device, partitions)
            PartitionScheme.GPT -> writeGptTable(device, partitions)
        }
    }

    private fun writeMbrTable(device: UsbBlockDevice, partitions: List<PlannedPartition>) {
        // Clear first 34 sectors so any stale GPT header from a previous format is wiped cleanly
        device.writeSectors(0L, ByteArray(34 * device.blockSize))

        val mbr = ByteArray(device.blockSize)
        val bb = ByteBuffer.wrap(mbr).order(ByteOrder.LITTLE_ENDIAN)
        // Random 32-bit disk signature at 0x1B8
        bb.putInt(440, (System.currentTimeMillis() xor 0x5A3C91F7L).toInt())

        partitions.take(4).forEachIndexed { idx, part ->
            val off = 446 + idx * 16
            mbr[off] = 0x00 // Non-bootable data partition
            // Standard LBA-mode CHS sentinel values
            mbr[off + 1] = 0xFE.toByte()
            mbr[off + 2] = 0xFF.toByte()
            mbr[off + 3] = 0xFF.toByte()
            mbr[off + 4] = part.filesystem.mbrTypeByte
            mbr[off + 5] = 0xFE.toByte()
            mbr[off + 6] = 0xFF.toByte()
            mbr[off + 7] = 0xFF.toByte()
            bb.putInt(off + 8, part.startLba.toInt())
            bb.putInt(off + 12, part.sectorCount.toInt())
        }

        mbr[510] = 0x55.toByte()
        mbr[511] = 0xAA.toByte()
        device.writeSectors(0L, mbr)
    }

    private fun writeGptTable(device: UsbBlockDevice, partitions: List<PlannedPartition>) {
        val blockSize = device.blockSize
        val totalBlocks = device.totalBlocks
        val lastLba = totalBlocks - 1L
        val backupEntriesStartLba = totalBlocks - 33L
        val firstUsableLba = 34L
        val lastUsableLba = totalBlocks - 34L

        // 1. Protective MBR at LBA 0
        val pmbr = ByteArray(blockSize)
        val pbb = ByteBuffer.wrap(pmbr).order(ByteOrder.LITTLE_ENDIAN)
        val off = 446
        pmbr[off + 1] = 0x00
        pmbr[off + 2] = 0x02
        pmbr[off + 3] = 0x00
        pmbr[off + 4] = 0xEE.toByte() // GPT Protective MBR
        pmbr[off + 5] = 0xFF.toByte()
        pmbr[off + 6] = 0xFF.toByte()
        pmbr[off + 7] = 0xFF.toByte()
        pbb.putInt(off + 8, 1)
        pbb.putInt(off + 12, minOf(totalBlocks - 1L, 0xFFFFFFFFL).toInt())
        pmbr[510] = 0x55.toByte()
        pmbr[511] = 0xAA.toByte()
        device.writeSectors(0L, pmbr)

        // 2. Partition Entry Array (128 entries x 128 bytes = 16384 bytes = 32 sectors)
        val entryArray = ByteArray(128 * 128)
        val ebb = ByteBuffer.wrap(entryArray).order(ByteOrder.LITTLE_ENDIAN)
        partitions.forEachIndexed { idx, part ->
            val eOff = idx * 128
            System.arraycopy(MICROSOFT_BASIC_DATA_GUID, 0, entryArray, eOff, 16)
            val partGuid = randomGuidBytes()
            System.arraycopy(partGuid, 0, entryArray, eOff + 16, 16)
            ebb.putLong(eOff + 32, part.startLba)
            ebb.putLong(eOff + 40, part.startLba + part.sectorCount - 1L)
            ebb.putLong(eOff + 48, 0L) // Attributes
            writeUtf16LeString(entryArray, eOff + 56, 36, part.label)
        }
        val entriesCrc = crc32(entryArray)

        val diskGuid = randomGuidBytes()

        // 3. Primary GPT Header at LBA 1
        val primaryHdr = buildGptHeader(
            blockSize = blockSize,
            currentLba = 1L,
            backupLba = lastLba,
            firstUsableLba = firstUsableLba,
            lastUsableLba = lastUsableLba,
            diskGuid = diskGuid,
            entriesStartLba = 2L,
            entriesCrc = entriesCrc,
        )
        device.writeSectors(1L, primaryHdr)
        device.writeSectors(2L, entryArray)

        // 4. Backup Partition Array & Backup GPT Header at end of disk
        val backupHdr = buildGptHeader(
            blockSize = blockSize,
            currentLba = lastLba,
            backupLba = 1L,
            firstUsableLba = firstUsableLba,
            lastUsableLba = lastUsableLba,
            diskGuid = diskGuid,
            entriesStartLba = backupEntriesStartLba,
            entriesCrc = entriesCrc,
        )
        device.writeSectors(backupEntriesStartLba, entryArray)
        device.writeSectors(lastLba, backupHdr)
    }

    private fun buildGptHeader(
        blockSize: Int,
        currentLba: Long,
        backupLba: Long,
        firstUsableLba: Long,
        lastUsableLba: Long,
        diskGuid: ByteArray,
        entriesStartLba: Long,
        entriesCrc: Int,
    ): ByteArray {
        val hdr = ByteArray(blockSize)
        val bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
        "EFI PART".toByteArray(Charsets.US_ASCII).copyInto(hdr, 0)
        bb.putInt(8, 0x00010000) // Revision 1.0
        bb.putInt(12, 92) // Header size
        bb.putInt(16, 0) // CRC32 placeholder
        bb.putInt(20, 0) // Reserved
        bb.putLong(24, currentLba)
        bb.putLong(32, backupLba)
        bb.putLong(40, firstUsableLba)
        bb.putLong(48, lastUsableLba)
        System.arraycopy(diskGuid, 0, hdr, 56, 16)
        bb.putLong(72, entriesStartLba)
        bb.putInt(80, 128) // Number of entries
        bb.putInt(84, 128) // Size of each entry
        bb.putInt(88, entriesCrc)
        val headerCrc = crc32(hdr, 0, 92)
        bb.putInt(16, headerCrc)
        return hdr
    }

    private fun detectFilesystemOnLba(device: UsbBlockDevice, startLba: Long): Pair<String, String> {
        return runCatching {
            val vbr = device.readSectors(startLba, 1)
            detectFilesystemFromSector(vbr)
        }.getOrDefault("Unknown" to "")
    }

    private fun detectFilesystemFromSector(vbr: ByteArray): Pair<String, String> {
        if (vbr.size < 512) return "Unknown" to ""
        val oem = String(vbr, 3, 8, Charsets.US_ASCII)
        if (oem.startsWith("EXFAT")) return "exFAT" to ""
        if (oem.startsWith("NTFS")) return "NTFS" to ""
        val fat32Tag = String(vbr, 82, 8, Charsets.US_ASCII)
        if (fat32Tag.startsWith("FAT32")) {
            val label = String(vbr, 71, 11, Charsets.US_ASCII).trim()
                .takeIf { it != "NO NAME" }.orEmpty()
            return "FAT32" to label
        }
        val fat16Tag = String(vbr, 54, 8, Charsets.US_ASCII)
        if (fat16Tag.startsWith("FAT")) {
            val label = String(vbr, 43, 11, Charsets.US_ASCII).trim()
                .takeIf { it != "NO NAME" }.orEmpty()
            return "FAT16" to label
        }
        return "Unknown" to ""
    }

    private fun mbrTypeLabel(type: Int): String = when (type) {
        0x07 -> "exFAT / NTFS"
        0x0B, 0x0C -> "FAT32"
        0x04, 0x06, 0x0E -> "FAT16"
        0x83 -> "Linux ext"
        0xEF -> "EFI System"
        else -> "Type 0x${type.toString(16).uppercase()}"
    }

    private fun crc32(data: ByteArray, offset: Int = 0, len: Int = data.size): Int {
        val crc = CRC32()
        crc.update(data, offset, len)
        return crc.value.toInt()
    }

    private fun randomGuidBytes(): ByteArray {
        val u = UUID.randomUUID()
        val bb = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        bb.putLong(u.mostSignificantBits)
        bb.putLong(u.leastSignificantBits)
        return bb.array()
    }

    private fun readUtf16LeString(buf: ByteArray, offset: Int, maxBytes: Int): String {
        val sb = StringBuilder()
        var i = 0
        while (i + 1 < maxBytes && offset + i + 1 < buf.size) {
            val ch = ((buf[offset + i].toInt() and 0xFF) or ((buf[offset + i + 1].toInt() and 0xFF) shl 8))
            if (ch == 0) break
            sb.append(ch.toChar())
            i += 2
        }
        return sb.toString().trim()
    }

    private fun writeUtf16LeString(buf: ByteArray, offset: Int, maxChars: Int, value: String) {
        val chars = value.take(maxChars)
        chars.forEachIndexed { idx, c ->
            val code = c.code
            buf[offset + idx * 2] = (code and 0xFF).toByte()
            buf[offset + idx * 2 + 1] = ((code ushr 8) and 0xFF).toByte()
        }
    }
}
