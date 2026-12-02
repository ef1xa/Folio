package com.example.data

import com.example.model.ArchiveCompressionLevel
import com.example.model.ArchiveEntryInfo
import com.example.model.ArchiveFormat
import com.example.model.ConflictResolution
import com.example.model.TransferConflict
import com.example.model.TransferProgressState
import com.example.model.TransferResultSummary
import com.github.junrar.Archive
import com.github.junrar.rarfile.FileHeader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

object ArchiveManager {

    private val RAR5_SIGNATURE = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00)

    suspend fun listEntries(archiveFile: File): Result<List<ArchiveEntryInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            require(archiveFile.exists() && archiveFile.isFile) { "Archive file not found." }
            when (archiveFile.extension.lowercase(Locale.ROOT)) {
                "zip" -> listZipEntries(archiveFile)
                "7z" -> listSevenZEntries(archiveFile)
                "rar" -> listRarEntries(archiveFile)
                else -> error("Unsupported archive format: .${archiveFile.extension}")
            }
        }
    }

    suspend fun packFiles(
        sources: List<File>,
        outputFile: File,
        format: ArchiveFormat,
        compressionLevel: ArchiveCompressionLevel,
        onProgress: (TransferProgressState) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val tempArchive = File(
            outputFile.parentFile ?: error("Invalid output directory."),
            ".folio_pack_${UUID.randomUUID().toString().take(8)}_${outputFile.name}",
        )
        try {
            require(sources.isNotEmpty()) { "Select at least one file or folder to pack." }

            val opLabel = "Packing ${format.extension.uppercase(Locale.ROOT)}"
            val destLabel = outputFile.name

            onProgress(
                TransferProgressState(
                    operationLabel = opLabel,
                    destinationName = destLabel,
                    currentFileName = "Scanning files…",
                    completedFiles = 0,
                    totalFiles = sources.size,
                    bytesTransferred = 0L,
                    totalBytes = 0L,
                    speedBytesPerSec = 0L,
                    isPreparing = true,
                )
            )

            // Collect flattened relative entries: (sourceFile, archiveRelativePath)
            val entriesToPack = mutableListOf<Pair<File, String>>()
            var totalBytes = 0L

            fun collect(node: File, prefix: String) {
                ensureActive()
                val relPath = if (prefix.isEmpty()) node.name else "$prefix/${node.name}"
                if (node.isDirectory) {
                    val children = node.listFiles()
                    if (children.isNullOrEmpty()) {
                        entriesToPack.add(node to "$relPath/")
                    } else {
                        children.sortedBy { it.name.lowercase(Locale.ROOT) }.forEach { child ->
                            collect(child, relPath)
                        }
                    }
                } else {
                    entriesToPack.add(node to relPath)
                    totalBytes += node.length().coerceAtLeast(0L)
                }
            }

            for (src in sources) {
                if (src.exists()) collect(src, "")
            }
            require(entriesToPack.isNotEmpty()) { "No readable files found to pack." }

            val tracker = ProgressTracker(
                operationLabel = opLabel,
                destinationName = destLabel,
                totalFiles = entriesToPack.size,
                totalBytes = totalBytes,
                onProgress = onProgress,
            )

            when (format) {
                ArchiveFormat.ZIP -> packToZip(entriesToPack, tempArchive, compressionLevel, tracker) {
                    ensureActive()
                }
                ArchiveFormat.SEVEN_Z -> packToSevenZ(entriesToPack, tempArchive, compressionLevel, tracker) {
                    ensureActive()
                }
            }

            if (outputFile.exists()) outputFile.delete()
            if (!tempArchive.renameTo(outputFile)) {
                tempArchive.copyTo(outputFile, overwrite = true)
                tempArchive.delete()
            }

            Result.success(outputFile)
        } catch (ce: CancellationException) {
            runCatching { tempArchive.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { tempArchive.delete() }
            Result.failure(t)
        }
    }

    suspend fun extractArchive(
        archiveFile: File,
        destDir: File,
        onProgress: (TransferProgressState) -> Unit,
        onConflict: suspend (TransferConflict) -> ConflictResolution,
    ): Result<TransferResultSummary> = withContext(Dispatchers.IO) {
        try {
            require(archiveFile.exists() && archiveFile.isFile) { "Archive file not found." }
            if (!destDir.exists()) check(destDir.mkdirs()) { "Could not create extraction folder." }
            val destCanonicalRoot = destDir.canonicalPath

            val opLabel = "Extracting ${archiveFile.extension.uppercase(Locale.ROOT)}"
            onProgress(
                TransferProgressState(
                    operationLabel = opLabel,
                    destinationName = destDir.name,
                    currentFileName = "Reading archive…",
                    completedFiles = 0,
                    totalFiles = 0,
                    bytesTransferred = 0L,
                    totalBytes = 0L,
                    speedBytesPerSec = 0L,
                    isPreparing = true,
                )
            )

            when (archiveFile.extension.lowercase(Locale.ROOT)) {
                "zip" -> extractZip(archiveFile, destDir, destCanonicalRoot, opLabel, onProgress, onConflict)
                "7z" -> extractSevenZ(archiveFile, destDir, destCanonicalRoot, opLabel, onProgress, onConflict)
                "rar" -> extractRar(archiveFile, destDir, destCanonicalRoot, opLabel, onProgress, onConflict)
                else -> error("Unsupported archive format: .${archiveFile.extension}")
            }
        } catch (ce: CancellationException) {
            Result.success(
                TransferResultSummary(
                    completedCount = 0,
                    skippedCount = 0,
                    replacedCount = 0,
                    movedAbsolutePairs = emptyList(),
                    totalBytesTransferred = 0L,
                    cancelled = true,
                )
            )
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun listZipEntries(file: File): List<ArchiveEntryInfo> {
        ZipFile(file).use { zip ->
            val list = mutableListOf<ArchiveEntryInfo>()
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                list.add(
                    ArchiveEntryInfo(
                        name = e.name.trimEnd('/'),
                        isDirectory = e.isDirectory,
                        uncompressedBytes = e.size.coerceAtLeast(0L),
                        compressedBytes = e.compressedSize.coerceAtLeast(0L),
                        lastModified = e.time.coerceAtLeast(0L),
                    )
                )
            }
            return list.sortedWith(compareByDescending<ArchiveEntryInfo> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
        }
    }

    private fun listSevenZEntries(file: File): List<ArchiveEntryInfo> {
        SevenZFile(file).use { sevenZ ->
            val list = mutableListOf<ArchiveEntryInfo>()
            for (entry in sevenZ.entries) {
                val name = entry.name?.trimEnd('/') ?: continue
                list.add(
                    ArchiveEntryInfo(
                        name = name,
                        isDirectory = entry.isDirectory,
                        uncompressedBytes = entry.size.coerceAtLeast(0L),
                        compressedBytes = 0L,
                        lastModified = if (entry.hasLastModifiedDate) entry.lastModifiedDate.time else 0L,
                    )
                )
            }
            return list.sortedWith(compareByDescending<ArchiveEntryInfo> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
        }
    }

    private fun listRarEntries(file: File): List<ArchiveEntryInfo> {
        checkNotRar5(file)
        Archive(file).use { archive ->
            if (archive.isEncrypted) {
                error("Password-protected RAR archives are not supported for preview.")
            }
            val list = mutableListOf<ArchiveEntryInfo>()
            for (header in archive.fileHeaders) {
                val rawName = header.fileName.replace('\\', '/').trimEnd('/')
                if (rawName.isBlank()) continue
                list.add(
                    ArchiveEntryInfo(
                        name = rawName,
                        isDirectory = header.isDirectory,
                        uncompressedBytes = header.fullUnpackSize.coerceAtLeast(0L),
                        compressedBytes = header.fullPackSize.coerceAtLeast(0L),
                        lastModified = header.mTime?.time ?: 0L,
                    )
                )
            }
            return list.sortedWith(compareByDescending<ArchiveEntryInfo> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
        }
    }

    private fun packToZip(
        entries: List<Pair<File, String>>,
        outputZip: File,
        level: ArchiveCompressionLevel,
        tracker: ProgressTracker,
        checkActive: () -> Unit,
    ) {
        val deflateLevel = when (level) {
            ArchiveCompressionLevel.STORE -> Deflater.NO_COMPRESSION
            ArchiveCompressionLevel.NORMAL -> Deflater.DEFAULT_COMPRESSION
            ArchiveCompressionLevel.BEST -> Deflater.BEST_COMPRESSION
        }
        val buffer = ByteArray(128 * 1024)
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputZip))).use { zos ->
            zos.setLevel(deflateLevel)
            for ((file, relPath) in entries) {
                checkActive()
                if (file.isDirectory) {
                    val dirName = if (relPath.endsWith("/")) relPath else "$relPath/"
                    zos.putNextEntry(ZipEntry(dirName))
                    zos.closeEntry()
                } else {
                    val entry = ZipEntry(relPath).apply {
                        time = file.lastModified()
                    }
                    zos.putNextEntry(entry)
                    FileInputStream(file).use { input ->
                        while (true) {
                            checkActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            zos.write(buffer, 0, read)
                            tracker.addBytes(read.toLong(), file.name)
                        }
                    }
                    zos.closeEntry()
                }
                tracker.markFileCompleted(file.name)
            }
        }
    }

    private fun packToSevenZ(
        entries: List<Pair<File, String>>,
        output7z: File,
        level: ArchiveCompressionLevel,
        tracker: ProgressTracker,
        checkActive: () -> Unit,
    ) {
        val method = when (level) {
            ArchiveCompressionLevel.STORE -> SevenZMethod.COPY
            ArchiveCompressionLevel.NORMAL -> SevenZMethod.DEFLATE
            ArchiveCompressionLevel.BEST -> SevenZMethod.LZMA2
        }
        val buffer = ByteArray(128 * 1024)
        SevenZOutputFile(output7z).use { sevenZOut ->
            sevenZOut.setContentCompression(method)
            for ((file, relPath) in entries) {
                checkActive()
                val cleanPath = relPath.trimEnd('/')
                val entry = sevenZOut.createArchiveEntry(file, cleanPath)
                sevenZOut.putArchiveEntry(entry)
                if (!file.isDirectory) {
                    FileInputStream(file).use { input ->
                        while (true) {
                            checkActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            sevenZOut.write(buffer, 0, read)
                            tracker.addBytes(read.toLong(), file.name)
                        }
                    }
                }
                sevenZOut.closeArchiveEntry()
                tracker.markFileCompleted(file.name)
            }
            sevenZOut.finish()
        }
    }

    private suspend fun extractZip(
        archiveFile: File,
        destDir: File,
        destCanonicalRoot: String,
        opLabel: String,
        onProgress: (TransferProgressState) -> Unit,
        onConflict: suspend (TransferConflict) -> ConflictResolution,
    ): Result<TransferResultSummary> = withContext(Dispatchers.IO) {
        ZipFile(archiveFile).use { zip ->
            val allEntries = mutableListOf<ZipEntry>()
            val enumeration = zip.entries()
            var totalBytes = 0L
            while (enumeration.hasMoreElements()) {
                val e = enumeration.nextElement()
                allEntries.add(e)
                if (!e.isDirectory) totalBytes += e.size.coerceAtLeast(0L)
            }

            val tracker = ProgressTracker(
                operationLabel = opLabel,
                destinationName = destDir.name,
                totalFiles = allEntries.size.coerceAtLeast(1),
                totalBytes = totalBytes,
                onProgress = onProgress,
            )
            val conflictHelper = ConflictResolverHelper(tracker, onConflict)
            val buffer = ByteArray(128 * 1024)
            var skipped = 0
            var replaced = 0

            for (entry in allEntries) {
                ensureActive()
                val safeTarget = resolveSafeExtractFile(destDir, destCanonicalRoot, entry.name)
                if (entry.isDirectory) {
                    safeTarget.mkdirs()
                    tracker.markFileCompleted(safeTarget.name)
                    continue
                }
                safeTarget.parentFile?.mkdirs()

                var wasReplaced = false
                if (safeTarget.exists()) {
                    val replace = conflictHelper.shouldReplace(
                        entryName = safeTarget.name,
                        destFile = safeTarget,
                        sourceSize = entry.size.coerceAtLeast(0L),
                        sourceModified = entry.time.coerceAtLeast(0L),
                    )
                    if (!replace) {
                        skipped++
                        tracker.addBytes(entry.size.coerceAtLeast(0L), safeTarget.name)
                        tracker.markFileCompleted(safeTarget.name)
                        continue
                    }
                    wasReplaced = true
                }

                val tempOut = File(safeTarget.parentFile ?: destDir, ".folio_ext_${UUID.randomUUID().toString().take(8)}")
                try {
                    zip.getInputStream(entry).use { input ->
                        BufferedOutputStream(FileOutputStream(tempOut)).use { output ->
                            while (true) {
                                ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                tracker.addBytes(read.toLong(), safeTarget.name)
                            }
                        }
                    }
                    if (safeTarget.exists()) {
                        if (safeTarget.isDirectory) safeTarget.deleteRecursively() else safeTarget.delete()
                    }
                    if (!tempOut.renameTo(safeTarget)) {
                        tempOut.copyTo(safeTarget, overwrite = true)
                        tempOut.delete()
                    }
                    if (entry.time > 0L) runCatching { safeTarget.setLastModified(entry.time) }
                } catch (t: Throwable) {
                    runCatching { tempOut.delete() }
                    throw t
                }

                if (wasReplaced) replaced++
                tracker.markFileCompleted(safeTarget.name)
            }

            Result.success(
                TransferResultSummary(
                    completedCount = (tracker.completedFiles - skipped).coerceAtLeast(0),
                    skippedCount = skipped,
                    replacedCount = replaced,
                    movedAbsolutePairs = emptyList(),
                    totalBytesTransferred = tracker.bytesTransferred,
                )
            )
        }
    }

    private suspend fun extractSevenZ(
        archiveFile: File,
        destDir: File,
        destCanonicalRoot: String,
        opLabel: String,
        onProgress: (TransferProgressState) -> Unit,
        onConflict: suspend (TransferConflict) -> ConflictResolution,
    ): Result<TransferResultSummary> = withContext(Dispatchers.IO) {
        SevenZFile(archiveFile).use { sevenZ ->
            val headers = sevenZ.entries.toList()
            val totalFiles = headers.size.coerceAtLeast(1)
            val totalBytes = headers.filterNot { it.isDirectory }.sumOf { it.size.coerceAtLeast(0L) }

            val tracker = ProgressTracker(
                operationLabel = opLabel,
                destinationName = destDir.name,
                totalFiles = totalFiles,
                totalBytes = totalBytes,
                onProgress = onProgress,
            )
            val conflictHelper = ConflictResolverHelper(tracker, onConflict)
            val buffer = ByteArray(128 * 1024)
            var skipped = 0
            var replaced = 0

            while (true) {
                ensureActive()
                val entry = sevenZ.nextEntry ?: break
                val entryName = entry.name ?: continue
                val safeTarget = resolveSafeExtractFile(destDir, destCanonicalRoot, entryName)
                if (entry.isDirectory) {
                    safeTarget.mkdirs()
                    tracker.markFileCompleted(safeTarget.name)
                    continue
                }
                safeTarget.parentFile?.mkdirs()

                val entrySize = entry.size.coerceAtLeast(0L)
                val entryTime = if (entry.hasLastModifiedDate) entry.lastModifiedDate.time else 0L
                var wasReplaced = false

                if (safeTarget.exists()) {
                    val replace = conflictHelper.shouldReplace(
                        entryName = safeTarget.name,
                        destFile = safeTarget,
                        sourceSize = entrySize,
                        sourceModified = entryTime,
                    )
                    if (!replace) {
                        // Drain skipped entry stream so solid 7z blocks stay synchronized
                        var remaining = entrySize
                        while (remaining > 0L) {
                            ensureActive()
                            val n = sevenZ.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                            if (n <= 0) break
                            remaining -= n
                        }
                        skipped++
                        tracker.addBytes(entrySize, safeTarget.name)
                        tracker.markFileCompleted(safeTarget.name)
                        continue
                    }
                    wasReplaced = true
                }

                val tempOut = File(safeTarget.parentFile ?: destDir, ".folio_ext_${UUID.randomUUID().toString().take(8)}")
                try {
                    BufferedOutputStream(FileOutputStream(tempOut)).use { output ->
                        while (true) {
                            ensureActive()
                            val read = sevenZ.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            tracker.addBytes(read.toLong(), safeTarget.name)
                        }
                    }
                    if (safeTarget.exists()) {
                        if (safeTarget.isDirectory) safeTarget.deleteRecursively() else safeTarget.delete()
                    }
                    if (!tempOut.renameTo(safeTarget)) {
                        tempOut.copyTo(safeTarget, overwrite = true)
                        tempOut.delete()
                    }
                    if (entryTime > 0L) runCatching { safeTarget.setLastModified(entryTime) }
                } catch (t: Throwable) {
                    runCatching { tempOut.delete() }
                    throw t
                }

                if (wasReplaced) replaced++
                tracker.markFileCompleted(safeTarget.name)
            }

            Result.success(
                TransferResultSummary(
                    completedCount = (tracker.completedFiles - skipped).coerceAtLeast(0),
                    skippedCount = skipped,
                    replacedCount = replaced,
                    movedAbsolutePairs = emptyList(),
                    totalBytesTransferred = tracker.bytesTransferred,
                )
            )
        }
    }

    private suspend fun extractRar(
        archiveFile: File,
        destDir: File,
        destCanonicalRoot: String,
        opLabel: String,
        onProgress: (TransferProgressState) -> Unit,
        onConflict: suspend (TransferConflict) -> ConflictResolution,
    ): Result<TransferResultSummary> = withContext(Dispatchers.IO) {
        checkNotRar5(archiveFile)
        Archive(archiveFile).use { archive ->
            if (archive.isEncrypted) {
                error("Password-protected RAR archives cannot be extracted.")
            }
            val headers: List<FileHeader> = archive.fileHeaders
            val totalFiles = headers.size.coerceAtLeast(1)
            val totalBytes = headers.filterNot { it.isDirectory }.sumOf { it.fullUnpackSize.coerceAtLeast(0L) }

            val tracker = ProgressTracker(
                operationLabel = opLabel,
                destinationName = destDir.name,
                totalFiles = totalFiles,
                totalBytes = totalBytes,
                onProgress = onProgress,
            )
            val conflictHelper = ConflictResolverHelper(tracker, onConflict)
            var skipped = 0
            var replaced = 0

            for (header in headers) {
                ensureActive()
                val normalized = header.fileName.replace('\\', '/')
                if (normalized.isBlank()) continue
                val safeTarget = resolveSafeExtractFile(destDir, destCanonicalRoot, normalized)
                if (header.isDirectory) {
                    safeTarget.mkdirs()
                    tracker.markFileCompleted(safeTarget.name)
                    continue
                }
                safeTarget.parentFile?.mkdirs()

                val entrySize = header.fullUnpackSize.coerceAtLeast(0L)
                val entryTime = header.mTime?.time ?: 0L
                var wasReplaced = false

                if (safeTarget.exists()) {
                    val replace = conflictHelper.shouldReplace(
                        entryName = safeTarget.name,
                        destFile = safeTarget,
                        sourceSize = entrySize,
                        sourceModified = entryTime,
                    )
                    if (!replace) {
                        skipped++
                        tracker.addBytes(entrySize, safeTarget.name)
                        tracker.markFileCompleted(safeTarget.name)
                        continue
                    }
                    wasReplaced = true
                }

                val tempOut = File(safeTarget.parentFile ?: destDir, ".folio_ext_${UUID.randomUUID().toString().take(8)}")
                try {
                    BufferedOutputStream(FileOutputStream(tempOut)).use { rawOut ->
                        val countingOut = object : OutputStream() {
                            override fun write(b: Int) {
                                rawOut.write(b)
                                tracker.addBytes(1L, safeTarget.name)
                            }
                            override fun write(b: ByteArray, off: Int, len: Int) {
                                rawOut.write(b, off, len)
                                tracker.addBytes(len.toLong(), safeTarget.name)
                            }
                            override fun flush() = rawOut.flush()
                        }
                        archive.extractFile(header, countingOut)
                        countingOut.flush()
                    }
                    if (safeTarget.exists()) {
                        if (safeTarget.isDirectory) safeTarget.deleteRecursively() else safeTarget.delete()
                    }
                    if (!tempOut.renameTo(safeTarget)) {
                        tempOut.copyTo(safeTarget, overwrite = true)
                        tempOut.delete()
                    }
                    if (entryTime > 0L) runCatching { safeTarget.setLastModified(entryTime) }
                } catch (t: Throwable) {
                    runCatching { tempOut.delete() }
                    throw t
                }

                if (wasReplaced) replaced++
                tracker.markFileCompleted(safeTarget.name)
            }

            Result.success(
                TransferResultSummary(
                    completedCount = (tracker.completedFiles - skipped).coerceAtLeast(0),
                    skippedCount = skipped,
                    replacedCount = replaced,
                    movedAbsolutePairs = emptyList(),
                    totalBytesTransferred = tracker.bytesTransferred,
                )
            )
        }
    }

    private fun checkNotRar5(file: File) {
        val header = ByteArray(8)
        val read = runCatching {
            FileInputStream(file).use { it.read(header) }
        }.getOrDefault(0)
        if (read == 8 && header.contentEquals(RAR5_SIGNATURE)) {
            error("This file uses the proprietary RAR5 format. Folio supports RAR4 extraction as well as full ZIP and 7-Zip (.7z) pack & extract.")
        }
    }

    private fun resolveSafeExtractFile(destDir: File, destCanonicalRoot: String, rawEntryName: String): File {
        val clean = rawEntryName.replace('\\', '/').trimStart('/')
        val candidate = File(destDir, clean).canonicalFile
        val rootPrefix = if (destCanonicalRoot.endsWith(File.separator)) destCanonicalRoot else "$destCanonicalRoot${File.separator}"
        require(candidate.path == destCanonicalRoot || candidate.path.startsWith(rootPrefix)) {
            "Blocked unsafe archive path: $rawEntryName"
        }
        return candidate
    }

    private class ProgressTracker(
        private val operationLabel: String,
        private val destinationName: String,
        private val totalFiles: Int,
        private val totalBytes: Long,
        private val onProgress: (TransferProgressState) -> Unit,
    ) {
        var completedFiles: Int = 0
            private set
        var bytesTransferred: Long = 0L
            private set

        private var activeElapsedMs = 0L
        private var segmentStartMs = System.currentTimeMillis()
        private var windowStartMs = segmentStartMs
        private var windowBytes = 0L
        private var smoothedSpeed = 0L
        private var lastEmitMs = 0L

        fun pauseClock() {
            val now = System.currentTimeMillis()
            activeElapsedMs += (now - segmentStartMs).coerceAtLeast(0L)
        }

        fun resumeClock() {
            segmentStartMs = System.currentTimeMillis()
            windowStartMs = segmentStartMs
            windowBytes = 0L
        }

        fun addBytes(delta: Long, fileName: String) {
            bytesTransferred += delta
            windowBytes += delta
            emit(fileName, force = false)
        }

        fun markFileCompleted(fileName: String) {
            completedFiles++
            emit(fileName, force = true)
        }

        private fun currentSpeed(nowMs: Long): Long {
            val windowElapsed = nowMs - windowStartMs
            if (windowElapsed >= 250L) {
                val instant = (windowBytes * 1000L) / windowElapsed.coerceAtLeast(1L)
                smoothedSpeed = if (smoothedSpeed == 0L) instant else ((smoothedSpeed * 6 + instant * 4) / 10)
                windowStartMs = nowMs
                windowBytes = 0L
            }
            if (smoothedSpeed > 0L) return smoothedSpeed
            val totalElapsed = activeElapsedMs + (nowMs - segmentStartMs)
            return if (totalElapsed > 0L) (bytesTransferred * 1000L) / totalElapsed else 0L
        }

        private fun emit(fileName: String, force: Boolean) {
            val now = System.currentTimeMillis()
            if (!force && now - lastEmitMs < 65L) return
            lastEmitMs = now
            onProgress(
                TransferProgressState(
                    operationLabel = operationLabel,
                    destinationName = destinationName,
                    currentFileName = fileName,
                    completedFiles = completedFiles,
                    totalFiles = totalFiles,
                    bytesTransferred = bytesTransferred,
                    totalBytes = totalBytes,
                    speedBytesPerSec = currentSpeed(now),
                    isPreparing = false,
                )
            )
        }
    }

    private class ConflictResolverHelper(
        private val tracker: ProgressTracker,
        private val onConflict: suspend (TransferConflict) -> ConflictResolution,
    ) {
        private var sticky: ConflictResolution? = null

        suspend fun shouldReplace(
            entryName: String,
            destFile: File,
            sourceSize: Long,
            sourceModified: Long,
        ): Boolean {
            when (sticky) {
                ConflictResolution.SKIP_ALL -> return false
                ConflictResolution.REPLACE_ALL -> return true
                else -> Unit
            }
            tracker.pauseClock()
            val choice = onConflict(
                TransferConflict(
                    fileName = entryName,
                    sourcePath = entryName,
                    destPath = destFile.canonicalPath,
                    sourceSizeBytes = sourceSize,
                    destSizeBytes = if (destFile.isDirectory) 0L else destFile.length(),
                    sourceLastModified = sourceModified,
                    destLastModified = destFile.lastModified(),
                    isDirectory = destFile.isDirectory,
                )
            )
            tracker.resumeClock()
            return when (choice) {
                ConflictResolution.SKIP -> false
                ConflictResolution.SKIP_ALL -> {
                    sticky = ConflictResolution.SKIP_ALL
                    false
                }
                ConflictResolution.REPLACE -> true
                ConflictResolution.REPLACE_ALL -> {
                    sticky = ConflictResolution.REPLACE_ALL
                    true
                }
            }
        }
    }
}
