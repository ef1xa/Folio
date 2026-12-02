package com.example.data

import com.example.model.FileItem
import com.example.model.classifyFileType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

data class DuplicateFileGroup(
    val hash: String,
    val sizeBytes: Long,
    val files: List<FileItem>,
) {
    val reclaimableBytes: Long
        get() = if (files.size > 1) sizeBytes * (files.size - 1) else 0L
}

data class StorageCleanerProgress(
    val scannedFiles: Int = 0,
    val phase: String = "Scanning files…",
    val currentPath: String = "",
)

data class StorageCleanerReport(
    val rootPath: String,
    val rootLabel: String,
    val scannedFilesCount: Int,
    val duplicateGroups: List<DuplicateFileGroup>,
    val largeFiles: List<FileItem>,
    val emptyFolders: List<FileItem>,
    val scannedAtMillis: Long = System.currentTimeMillis(),
) {
    val totalDuplicateReclaimableBytes: Long
        get() = duplicateGroups.sumOf { it.reclaimableBytes }

    val totalLargeFilesBytes: Long
        get() = largeFiles.sumOf { it.sizeBytes }
}

object StorageCleaner {

    private const val LARGE_FILE_THRESHOLD_BYTES = 10L * 1024L * 1024L // 10 MB
    private const val FALLBACK_LARGE_FILE_THRESHOLD_BYTES = 1L * 1024L * 1024L // 1 MB
    private const val FAST_SAMPLE_BYTES = 8 * 1024
    private const val MAX_WALK_FILES = 35_000

    private val SKIPPED_DIR_NAMES = setOf(
        "Android",
        "System Volume Information",
        "LOST.DIR",
        "FolioTrash",
        ".folio_trash",
    )

    suspend fun scan(
        rootDir: File,
        rootLabel: String,
        showHiddenFiles: Boolean,
        onProgress: (StorageCleanerProgress) -> Unit,
    ): StorageCleanerReport = withContext(Dispatchers.IO) {
        val rootCanonical = runCatching { rootDir.canonicalPath }.getOrDefault(rootDir.absolutePath)
        val bySize = HashMap<Long, MutableList<File>>()
        val allSizedFiles = mutableListOf<File>()
        val emptyDirs = mutableListOf<File>()
        var scannedCount = 0
        var lastReportMs = 0L

        fun relativePathOf(file: File): String {
            val full = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            return when {
                full == rootCanonical -> ""
                full.startsWith("$rootCanonical/") -> full.removePrefix("$rootCanonical/")
                else -> full
            }
        }

        fun toItem(file: File): FileItem {
            val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            val isDir = file.isDirectory
            return FileItem(
                path = canonical,
                relativePath = relativePathOf(file),
                name = file.name,
                isDirectory = isDir,
                sizeBytes = if (isDir) 0L else file.length().coerceAtLeast(0L),
                lastModified = file.lastModified(),
                type = classifyFileType(file),
                childCount = 0,
            )
        }

        fun walk(dir: File, depth: Int) {
            ensureActive()
            if (depth > 14 || scannedCount >= MAX_WALK_FILES) return
            val children = dir.listFiles() ?: return
            if (children.isEmpty() && depth > 0) {
                emptyDirs.add(dir)
                return
            }
            for (child in children) {
                ensureActive()
                val name = child.name
                if (name in SKIPPED_DIR_NAMES) continue
                if (!showHiddenFiles && name.startsWith(".")) continue
                if (child.isDirectory) {
                    walk(child, depth + 1)
                } else if (child.isFile) {
                    scannedCount++
                    val len = child.length().coerceAtLeast(0L)
                    if (len > 0L) {
                        bySize.getOrPut(len) { mutableListOf() }.add(child)
                        if (len >= FALLBACK_LARGE_FILE_THRESHOLD_BYTES) {
                            allSizedFiles.add(child)
                        }
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastReportMs >= 120L) {
                        lastReportMs = now
                        onProgress(
                            StorageCleanerProgress(
                                scannedFiles = scannedCount,
                                phase = "Scanning folders ($scannedCount files)…",
                                currentPath = relativePathOf(child),
                            )
                        )
                    }
                }
            }
        }

        onProgress(StorageCleanerProgress(0, "Scanning $rootLabel…", ""))
        walk(rootDir, 0)

        // Phase 2: Fast head+tail fingerprint followed by full SHA-256 verification on same-size candidates
        val sizeCandidates = bySize.entries.filter { it.value.size >= 2 }
        val duplicateGroups = mutableListOf<DuplicateFileGroup>()
        var hashedCount = 0
        val totalCandidateFiles = sizeCandidates.sumOf { it.value.size }

        for ((size, filesWithSize) in sizeCandidates) {
            ensureActive()
            val quickBuckets = HashMap<String, MutableList<File>>()
            for (file in filesWithSize) {
                ensureActive()
                val quickKey = computeFastFingerprint(file, size) ?: continue
                quickBuckets.getOrPut(quickKey) { mutableListOf() }.add(file)
            }
            for (quickGroup in quickBuckets.values) {
                if (quickGroup.size < 2) continue
                val fullBuckets = HashMap<String, MutableList<File>>()
                for (file in quickGroup) {
                    ensureActive()
                    hashedCount++
                    val now = System.currentTimeMillis()
                    if (now - lastReportMs >= 100L) {
                        lastReportMs = now
                        onProgress(
                            StorageCleanerProgress(
                                scannedFiles = scannedCount,
                                phase = "Comparing duplicates ($hashedCount / ${totalCandidateFiles.coerceAtLeast(hashedCount)})…",
                                currentPath = file.name,
                            )
                        )
                    }
                    val fullHash = computeFullSha256(file) ?: continue
                    fullBuckets.getOrPut(fullHash) { mutableListOf() }.add(file)
                }
                for ((hash, exactMatches) in fullBuckets) {
                    if (exactMatches.size >= 2) {
                        val sortedItems = exactMatches
                            .sortedBy { it.lastModified() }
                            .map { toItem(it) }
                        duplicateGroups.add(
                            DuplicateFileGroup(
                                hash = hash,
                                sizeBytes = size,
                                files = sortedItems,
                            )
                        )
                    }
                }
            }
        }

        val sortedDuplicates = duplicateGroups.sortedByDescending { it.reclaimableBytes }

        val largeAbovePrimary = allSizedFiles.filter { it.length() >= LARGE_FILE_THRESHOLD_BYTES }
        val largeFiles = (if (largeAbovePrimary.isNotEmpty()) largeAbovePrimary else allSizedFiles)
            .sortedByDescending { it.length() }
            .take(80)
            .map { toItem(it) }

        val emptyFolderItems = emptyDirs
            .sortedBy { it.absolutePath.lowercase() }
            .take(150)
            .map { toItem(it) }

        StorageCleanerReport(
            rootPath = rootCanonical,
            rootLabel = rootLabel,
            scannedFilesCount = scannedCount,
            duplicateGroups = sortedDuplicates,
            largeFiles = largeFiles,
            emptyFolders = emptyFolderItems,
        )
    }

    private fun computeFastFingerprint(file: File, size: Long): String? = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        if (size <= FAST_SAMPLE_BYTES * 2L) {
            FileInputStream(file).use { input ->
                val buf = ByteArray(FAST_SAMPLE_BYTES)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
        } else {
            RandomAccessFile(file, "r").use { raf ->
                val buf = ByteArray(FAST_SAMPLE_BYTES)
                val headRead = raf.read(buf)
                if (headRead > 0) md.update(buf, 0, headRead)
                raf.seek((size - FAST_SAMPLE_BYTES).coerceAtLeast(0L))
                val tailRead = raf.read(buf)
                if (tailRead > 0) md.update(buf, 0, tailRead)
            }
        }
        md.digest().toHexString()
    }.getOrNull()

    private suspend fun computeFullSha256(file: File): String? = withContext(Dispatchers.IO) {
        runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(128 * 1024)
                while (true) {
                    ensureActive()
                    val read = input.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            md.digest().toHexString()
        }.getOrNull()
    }

    private fun ByteArray.toHexString(): String {
        val chars = CharArray(size * 2)
        val hex = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }
}
