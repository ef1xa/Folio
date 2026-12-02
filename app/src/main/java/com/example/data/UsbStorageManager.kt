package com.example.data

import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import android.provider.Settings
import com.example.model.StorageDrive
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet

class UsbStorageManager(private val context: Context) {

    private val safUsbRepository = SafUsbRepository(context)
    private val observedMountPaths = CopyOnWriteArraySet<String>()
    private val eventLog = ArrayDeque<String>()

    @Synchronized
    fun logEvent(message: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        if (eventLog.size >= 50) eventLog.removeFirst()
        eventLog.addLast("[$ts] $message")
    }

    @Synchronized
    private fun snapshotEventLog(): List<String> = eventLog.toList()

    fun registerObservedMountPath(rawPath: String?) {
        if (rawPath.isNullOrBlank()) return
        val normalized = if (rawPath.startsWith("/mnt/media_rw/")) {
            val id = rawPath.removePrefix("/mnt/media_rw/").substringBefore('/')
            val fuse = File("/storage/$id")
            if (isListableDirectory(fuse)) fuse.absolutePath else rawPath
        } else {
            rawPath
        }
        observedMountPaths.add(normalized)
    }

    fun unregisterObservedMountPath(rawPath: String?) {
        if (rawPath.isNullOrBlank()) return
        val name = File(rawPath).name
        observedMountPaths.removeIf { path ->
            path == rawPath || (name.isNotBlank() && File(path).name.equals(name, ignoreCase = true))
        }
    }

    fun listStorageDrives(): List<StorageDrive> {
        val drives = mutableListOf<StorageDrive>()

        // 1. Primary Internal Storage
        val internalRoot = Environment.getExternalStorageDirectory()
        val internalCanonical = canonicalPathOf(internalRoot)
        val (internalTotal, internalFree) = queryStatFs(internalCanonical)
        drives.add(
            StorageDrive(
                id = "internal_primary",
                label = "Internal Storage",
                rootPath = internalCanonical,
                isInternal = true,
                isRemovable = false,
                isMounted = true,
                totalBytes = internalTotal,
                freeBytes = internalFree,
                stateLabel = "Mounted",
            )
        )

        val seenPaths = mutableSetOf(internalCanonical)
        val seenVolumeNames = mutableSetOf<String>()
        val seenUuids = mutableSetOf<String>()
        val removableDrives = mutableListOf<StorageDrive>()

        // Pre-collect real mounted external roots via getExternalFilesDirs, /storage scan, and /proc/self/mounts.
        // Prefers FUSE /storage/<UUID> paths which apps with MANAGE_EXTERNAL_STORAGE can read & write directly.
        val externalRootsByPath = collectExternalMountRoots(internalCanonical)

        // 2. Removable External Volumes (USB OTG flash drives, SD cards) via StorageManager
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val volumes = runCatching { storageManager?.storageVolumes.orEmpty() }.getOrDefault(emptyList())

        for (volume in volumes) {
            if (volume.isPrimary || volume.isEmulated) continue

            // Skip physically removed / disconnected ghost volume entries Android sometimes retains
            val state = volume.state
            if (state == Environment.MEDIA_REMOVED ||
                state == Environment.MEDIA_BAD_REMOVAL ||
                state == Environment.MEDIA_EJECTING
            ) {
                continue
            }

            val uuid = volume.uuid?.takeIf { it.isNotBlank() }
            if (uuid != null && !seenUuids.add(uuid.lowercase(Locale.ROOT))) {
                continue
            }

            val isStateMounted = state == Environment.MEDIA_MOUNTED ||
                state == Environment.MEDIA_MOUNTED_READ_ONLY

            val resolvedDir = resolveVolumeDirectory(volume, externalRootsByPath, isStateMounted)
            val canonical = resolvedDir?.let { canonicalPathOf(it) }
            val volNameKey = resolvedDir?.name?.lowercase(Locale.ROOT)
            if (canonical != null && !seenPaths.add(canonical)) {
                continue
            }
            if (volNameKey != null && volNameKey.isNotBlank()) {
                seenVolumeNames.add(volNameKey)
            }

            val dirAccessible = isListableDirectory(resolvedDir)
            val posixMounted = (isStateMounted || canonical in externalRootsByPath) && dirAccessible && canonical != null
            val persistedSafUri = if (!posixMounted && isStateMounted) {
                safUsbRepository.findPersistedTreeUriForUuid(uuid)
            } else {
                null
            }
            val effectiveMounted = posixMounted || persistedSafUri != null || isStateMounted

            val (total, free) = when {
                posixMounted && canonical != null -> queryStatFs(canonical)
                persistedSafUri != null -> safUsbRepository.queryDriveSpace(persistedSafUri)
                else -> 0L to 0L
            }
            val description = runCatching { volume.getDescription(context) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: uuid
                ?: resolvedDir?.name?.takeIf { it.isNotBlank() }
                ?: "USB Drive"

            val resolvedStateLabel = when {
                posixMounted -> if (state == Environment.MEDIA_MOUNTED_READ_ONLY) "Read-only" else "Mounted"
                persistedSafUri != null -> if (state == Environment.MEDIA_MOUNTED_READ_ONLY) "Read-only" else "Mounted"
                isStateMounted -> "Tap to unlock"
                else -> formatVolumeState(state)
            }

            removableDrives.add(
                StorageDrive(
                    id = uuid ?: "vol_${canonical ?: description.lowercase(Locale.ROOT)}",
                    label = description,
                    rootPath = if (posixMounted) canonical else null,
                    isInternal = false,
                    isRemovable = true,
                    isMounted = effectiveMounted,
                    totalBytes = total,
                    freeBytes = free,
                    stateLabel = resolvedStateLabel,
                    safTreeUri = persistedSafUri?.toString(),
                    volumeUuid = uuid,
                )
            )
        }

        // 3. Catch any mounted external root discovered by /storage scan, getExternalFilesDirs, or /proc/mounts
        //    that wasn't already covered by StorageManager volumes
        for ((rootPath, rootFile) in externalRootsByPath) {
            val volNameKey = rootFile.name.lowercase(Locale.ROOT)
            if (rootPath in seenPaths || (volNameKey.isNotBlank() && volNameKey in seenVolumeNames)) continue
            seenPaths.add(rootPath)
            if (volNameKey.isNotBlank()) seenVolumeNames.add(volNameKey)

            val folderName = rootFile.name.takeIf { it.isNotBlank() } ?: "USB Drive"
            val (total, free) = queryStatFs(rootPath)
            removableDrives.add(
                StorageDrive(
                    id = "ext_${folderName.lowercase(Locale.ROOT)}",
                    label = "USB Drive ($folderName)",
                    rootPath = rootPath,
                    isInternal = false,
                    isRemovable = true,
                    isMounted = true,
                    totalBytes = total,
                    freeBytes = free,
                    stateLabel = "Mounted",
                    volumeUuid = folderName,
                )
            )
        }

        // 4. Deduplicate removable drives: prefer directly accessible (POSIX or SAF-granted) drives first;
        //    otherwise keep mounted volumes awaiting one-time SAF unlock so a physical USB drive never duplicates.
        val accessibleRemovable = removableDrives.filter { it.isMounted && it.isDirectlyAccessible }
        val mountedAnyRemovable = removableDrives.filter { it.isMounted }
        if (accessibleRemovable.isNotEmpty()) {
            drives.addAll(accessibleRemovable)
        } else if (mountedAnyRemovable.isNotEmpty()) {
            drives.addAll(mountedAnyRemovable.distinctBy { it.id.lowercase(Locale.ROOT) })
        } else if (removableDrives.isNotEmpty()) {
            drives.addAll(removableDrives.distinctBy { it.label.lowercase(Locale.ROOT) })
        } else {
            // 5. Fallback ONLY when Android's StorageManager & mount scans report zero removable drives:
            //    check UsbManager hardware list so connecting USB mass storage devices still appear cleanly.
            val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
            val usbDevices = runCatching { usbManager?.deviceList?.values.orEmpty() }.getOrDefault(emptyList())
            val seenUsbKeys = mutableSetOf<String>()
            usbDevices.forEach { device ->
                var isMassStorage = device.deviceClass == UsbConstants.USB_CLASS_MASS_STORAGE
                if (!isMassStorage) {
                    for (i in 0 until device.interfaceCount) {
                        if (device.getInterface(i).interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE) {
                            isMassStorage = true
                            break
                        }
                    }
                }
                if (isMassStorage) {
                    val key = "${device.vendorId}:${device.productId}:${device.deviceName}"
                    if (!seenUsbKeys.add(key)) return@forEach
                    val label = device.productName?.takeIf { it.isNotBlank() }
                        ?: device.manufacturerName?.takeIf { it.isNotBlank() }?.let { "$it USB Drive" }
                        ?: "USB Storage"
                    drives.add(
                        StorageDrive(
                            id = "usb_hw_${device.deviceId}",
                            label = label,
                            rootPath = null,
                            isInternal = false,
                            isRemovable = true,
                            isMounted = false,
                            totalBytes = 0L,
                            freeBytes = 0L,
                            stateLabel = "Mounting…",
                        )
                    )
                }
            }
        }

        return drives
    }

    fun buildSystemStorageSettingsIntent(): Intent {
        return Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Builds Android's official one-time folder-permission intent targeting the exact USB volume
     * (via StorageVolume.createOpenDocumentTreeIntent on API 29+) so the user simply taps
     * "Use this folder" -> "Allow" to unlock full read/write access inside Folio.
     */
    fun buildOpenVolumeTreeIntent(volumeUuid: String?): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            val volumes = runCatching { sm?.storageVolumes.orEmpty() }.getOrDefault(emptyList())
            val targetVol = volumes.firstOrNull { vol ->
                !vol.isPrimary && !vol.isEmulated &&
                    !volumeUuid.isNullOrBlank() &&
                    vol.uuid.equals(volumeUuid, ignoreCase = true)
            } ?: volumes.firstOrNull { !it.isPrimary && !it.isEmulated && it.state == Environment.MEDIA_MOUNTED }

            if (targetVol != null) {
                runCatching { targetVol.createOpenDocumentTreeIntent() }.getOrNull()?.let { intent ->
                    intent.addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                    )
                    return intent
                }
            }
        }
        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            if (!volumeUuid.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val initial = DocumentsContract.buildRootUri("com.android.externalstorage.documents", volumeUuid)
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, initial)
            }
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
        }
    }

    fun buildDiagnosticReport(): String = buildString {
        val allFilesGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            Environment.getExternalStorageDirectory().canRead()
        }
        appendLine("=== Folio USB Diagnostic Log ===")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
        appendLine("AllFilesAccess: $allFilesGranted")
        appendLine("InternalRoot: ${canonicalPathOf(Environment.getExternalStorageDirectory())}")
        appendLine()

        appendLine("-- StorageManager.storageVolumes --")
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val vols = runCatching { sm?.storageVolumes.orEmpty() }.getOrDefault(emptyList())
        if (vols.isEmpty()) {
            appendLine("(none)")
        } else {
            vols.forEachIndexed { idx, v ->
                val desc = runCatching { v.getDescription(context) }.getOrNull()
                val dir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) v.directory else null
                val reflDir = runCatching { v.javaClass.getMethod("getPathFile").invoke(v) as? File }.getOrNull()
                val listCount = dir?.let { runCatching { it.listFiles()?.size }.getOrNull() }
                appendLine("[$idx] desc=$desc primary=${v.isPrimary} emulated=${v.isEmovableSafe()} removable=${v.isRemovable} state=${v.state} uuid=${v.uuid}")
                appendLine("    dir=${dir?.absolutePath} exists=${dir?.exists()} canRead=${dir?.canRead()} listCount=$listCount refl=${reflDir?.absolutePath}")
            }
        }
        appendLine()

        appendLine("-- /storage/* scan --")
        val storageChildren = runCatching { File("/storage").listFiles() }.getOrNull()
        if (storageChildren == null) {
            appendLine("/storage.listFiles() = null")
        } else if (storageChildren.isEmpty()) {
            appendLine("(empty)")
        } else {
            storageChildren.forEach { child ->
                val count = runCatching { child.listFiles()?.size }.getOrNull()
                appendLine("  ${child.absolutePath} dir=${child.isDirectory} read=${child.canRead()} items=$count")
            }
        }
        appendLine()

        appendLine("-- getExternalFilesDirs(null) --")
        val extDirs = runCatching { context.getExternalFilesDirs(null) }.getOrNull().orEmpty()
        extDirs.forEachIndexed { i, f -> appendLine("  [$i] ${f?.absolutePath}") }
        appendLine()

        appendLine("-- /proc/self/mounts (USB/storage matches) --")
        val mountFile = File("/proc/self/mounts").takeIf { it.canRead() }
            ?: File("/proc/mounts").takeIf { it.canRead() }
        if (mountFile == null) {
            appendLine("(unreadable)")
        } else {
            var count = 0
            runCatching {
                mountFile.forEachLine { line ->
                    val parts = line.split(' ')
                    if (parts.size >= 3) {
                        val mp = parts[1]
                        if (mp.startsWith("/storage/") || mp.startsWith("/mnt/media_rw") ||
                            mp.startsWith("/mnt/usb") || mp.startsWith("/mnt/udisk") || mp.startsWith("/mnt/otg")
                        ) {
                            appendLine("  $mp (${parts[2]})")
                            count++
                        }
                    }
                }
            }
            if (count == 0) appendLine("(no matching mount entries)")
        }
        appendLine()

        appendLine("-- Kernel Storage Filesystems (/proc/filesystems) --")
        val fsFile = File("/proc/filesystems").takeIf { it.canRead() }
        if (fsFile == null) {
            appendLine("(unreadable)")
        } else {
            val supported = runCatching {
                fsFile.readLines()
                    .map { it.trim().substringAfterLast('\t').substringAfterLast(' ') }
                    .filter {
                        it.contains("fat", ignoreCase = true) ||
                            it.contains("ntfs", ignoreCase = true) ||
                            it.contains("fuse", ignoreCase = true) ||
                            it.contains("ext", ignoreCase = true)
                    }
                    .distinct()
            }.getOrDefault(emptyList())
            appendLine(if (supported.isEmpty()) "(none matched)" else "  ${supported.joinToString(", ")}")
        }
        appendLine()

        appendLine("-- UsbManager.deviceList --")
        val usbMgr = context.getSystemService(Context.USB_SERVICE) as? UsbManager
        val devs = runCatching { usbMgr?.deviceList?.values.orEmpty() }.getOrDefault(emptyList())
        if (devs.isEmpty()) {
            appendLine("(none)")
        } else {
            devs.forEach { d ->
                val ifaceClasses = (0 until d.interfaceCount).map { d.getInterface(it).interfaceClass }
                appendLine("  id=${d.deviceId} name=${d.productName} mfg=${d.manufacturerName} vid=${d.vendorId} pid=${d.productId} cls=${d.deviceClass} ifaces=$ifaceClasses")
            }
        }
        appendLine()

        appendLine("-- Resolved Folio Drives --")
        val resolved = listStorageDrives()
        resolved.forEach { d ->
            appendLine("  id=${d.id} label=\"${d.label}\" removable=${d.isRemovable} mounted=${d.isMounted} state=${d.stateLabel} path=${d.rootPath} saf=${d.safTreeUri} total=${d.totalBytes}")
        }
        appendLine()

        appendLine("-- Persisted SAF Grants --")
        val safPerms = runCatching { context.contentResolver.persistedUriPermissions }.getOrDefault(emptyList())
        if (safPerms.isEmpty()) appendLine("(none)") else safPerms.forEach { p ->
            appendLine("  ${p.uri} read=${p.isReadPermission} write=${p.isWritePermission}")
        }
        appendLine()

        appendLine("-- Observed Mount Paths --")
        if (observedMountPaths.isEmpty()) appendLine("(none)") else observedMountPaths.forEach { appendLine("  $it") }
        appendLine()

        appendLine("-- Recent USB Events --")
        val events = snapshotEventLog()
        if (events.isEmpty()) appendLine("(no events recorded yet)") else events.forEach { appendLine("  $it") }
    }

    private fun StorageVolume.isEmovableSafe(): Boolean = isEmulated

    private fun collectExternalMountRoots(internalCanonical: String): LinkedHashMap<String, File> {
        val roots = LinkedHashMap<String, File>()
        val seenNames = mutableSetOf<String>()

        fun tryAddRoot(candidate: File) {
            val canonical = canonicalPathOf(candidate)
            if (isInternalOrSystemStoragePath(canonical, internalCanonical)) return
            if (!isListableDirectory(candidate)) return
            val nameKey = candidate.name.lowercase(Locale.ROOT)
            if (nameKey.isNotBlank() && nameKey in seenNames) return
            roots[canonical] = candidate
            if (nameKey.isNotBlank()) seenNames.add(nameKey)
        }

        // Source 0: Any mount paths explicitly observed via ACTION_MEDIA_MOUNTED or folder VIEW intents
        val staleObserved = mutableListOf<String>()
        for (raw in observedMountPaths) {
            val f = File(raw)
            if (isListableDirectory(f)) {
                tryAddRoot(f)
            } else if (!f.exists()) {
                staleObserved.add(raw)
            }
        }
        if (staleObserved.isNotEmpty()) observedMountPaths.removeAll(staleObserved.toSet())

        // Source A: Direct /storage/* FUSE mount directories (most reliable with MANAGE_EXTERNAL_STORAGE)
        runCatching { File("/storage").listFiles() }.getOrNull()?.forEach { child ->
            if (child.isDirectory && !child.name.startsWith(".")) {
                tryAddRoot(child)
            }
        }

        // Source B: Context.getExternalFilesDirs(null) external volume roots
        val appDirs = runCatching { context.getExternalFilesDirs(null) }.getOrNull().orEmpty()
        for (appDir in appDirs) {
            if (appDir == null) continue
            val fullPath = canonicalPathOf(appDir)
            val markerIndex = fullPath.indexOf("/Android/data")
            val rootPath = if (markerIndex > 0) fullPath.substring(0, markerIndex) else continue
            tryAddRoot(File(rootPath))
        }

        // Source C: /proc/self/mounts (catches OEM USB OTG mount paths such as /mnt/usb_storage/*)
        val mountFile = File("/proc/self/mounts").takeIf { it.canRead() }
            ?: File("/proc/mounts").takeIf { it.canRead() }
        if (mountFile != null) {
            runCatching {
                mountFile.forEachLine { line ->
                    val parts = line.split(' ')
                    if (parts.size < 3) return@forEachLine
                    val mountPoint = parts[1].replace("\\040", " ")
                    when {
                        mountPoint.startsWith("/storage/") -> {
                            tryAddRoot(File(mountPoint))
                        }
                        mountPoint.startsWith("/mnt/media_rw/") -> {
                            val id = mountPoint.removePrefix("/mnt/media_rw/").substringBefore('/')
                            if (id.isNotBlank()) {
                                val fuseOverlay = File("/storage/$id")
                                if (isListableDirectory(fuseOverlay)) {
                                    tryAddRoot(fuseOverlay)
                                } else {
                                    tryAddRoot(File(mountPoint))
                                }
                            }
                        }
                        mountPoint.startsWith("/mnt/usb") ||
                            mountPoint.startsWith("/mnt/udisk") ||
                            mountPoint.startsWith("/mnt/otg") -> {
                            tryAddRoot(File(mountPoint))
                        }
                    }
                }
            }
        }

        return roots
    }

    private fun resolveVolumeDirectory(
        volume: StorageVolume,
        externalRootsByPath: Map<String, File>,
        isStateMounted: Boolean,
    ): File? {
        val candidates = mutableListOf<File>()
        val uuid = volume.uuid?.takeIf { it.isNotBlank() }

        // 1. Prefer FUSE /storage/<UUID> first — apps with MANAGE_EXTERNAL_STORAGE have full read/write here
        if (uuid != null) {
            candidates.add(File("/storage/$uuid"))
            externalRootsByPath.entries.firstOrNull { (path, file) ->
                file.name.equals(uuid, ignoreCase = true) || path.endsWith("/$uuid", ignoreCase = true)
            }?.value?.let { candidates.add(it) }
        }

        // 2. Official Android 11+ (API 30+) StorageVolume.directory
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            volume.directory?.let { dir ->
                val rawPath = dir.absolutePath
                if (rawPath.startsWith("/mnt/media_rw/") && dir.name.isNotBlank()) {
                    candidates.add(File("/storage/${dir.name}"))
                }
                candidates.add(dir)
            }
        }

        // 3. Safe reflection fallback for pre-API 30 / OEM StorageVolume implementations
        runCatching {
            val method = volume.javaClass.getMethod("getPathFile")
            method.invoke(volume) as? File
        }.getOrNull()?.let { dir ->
            if (dir.absolutePath.startsWith("/mnt/media_rw/") && dir.name.isNotBlank()) {
                candidates.add(File("/storage/${dir.name}"))
            }
            candidates.add(dir)
        }

        // 4. Direct /mnt/media_rw/<UUID> fallback
        if (uuid != null) {
            candidates.add(File("/mnt/media_rw/$uuid"))
        }

        // 5. If only one external mount root exists and volume has no path/uuid match yet, link it
        if (externalRootsByPath.size == 1) {
            candidates.add(externalRootsByPath.values.first())
        }

        // Prefer a candidate whose directory entries are actively listable
        candidates.firstOrNull { isStrictlyListable(it) }?.let { return it }
        candidates.firstOrNull { isListableDirectory(it) }?.let { return it }
        if (isStateMounted) {
            candidates.firstOrNull { it.exists() && it.isDirectory }?.let { return it }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                volume.directory?.let { return it }
            }
        }

        return null
    }

    private fun isStrictlyListable(dir: File?): Boolean {
        if (dir == null) return false
        return runCatching { dir.exists() && dir.isDirectory && dir.listFiles() != null }.getOrDefault(false)
    }

    private fun isListableDirectory(dir: File?): Boolean {
        if (dir == null) return false
        return runCatching {
            dir.exists() && dir.isDirectory && (dir.listFiles() != null || dir.canRead())
        }.getOrDefault(false)
    }

    private fun isInternalOrSystemStoragePath(canonical: String, internalCanonical: String): Boolean {
        if (canonical == internalCanonical) return true
        val lower = canonical.lowercase(Locale.ROOT)
        return lower == "/storage" ||
            lower == "/storage/emulated" ||
            lower.startsWith("/storage/emulated/") ||
            lower == "/storage/self" ||
            lower.startsWith("/storage/self/") ||
            lower.startsWith("/storage/enc_emulated") ||
            lower.startsWith("/storage/knox-emulated")
    }

    private fun canonicalPathOf(file: File): String {
        return runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
    }

    private fun queryStatFs(path: String): Pair<Long, Long> {
        return runCatching {
            val stat = StatFs(path)
            stat.totalBytes to stat.availableBytes
        }.getOrDefault(0L to 0L)
    }

    private fun formatVolumeState(state: String): String = when (state) {
        Environment.MEDIA_MOUNTED -> "Mounted"
        Environment.MEDIA_MOUNTED_READ_ONLY -> "Read-only"
        Environment.MEDIA_UNMOUNTED -> "Unmounted"
        Environment.MEDIA_CHECKING -> "Checking…"
        Environment.MEDIA_UNMOUNTABLE -> "Not mounted"
        Environment.MEDIA_REMOVED -> "Removed"
        Environment.MEDIA_EJECTING -> "Ejecting…"
        else -> state.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
}
