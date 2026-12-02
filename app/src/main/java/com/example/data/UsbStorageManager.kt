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
import android.provider.Settings
import com.example.model.StorageDrive
import java.io.File

class UsbStorageManager(private val context: Context) {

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
        val seenUuids = mutableSetOf<String>()
        val removableDrives = mutableListOf<StorageDrive>()

        // Pre-collect real mounted external roots via getExternalFilesDirs(null).
        // On Android 10-15 this reliably resolves /storage/<UUID> for mounted USB OTG & SD cards
        // even on OEM builds where StorageVolume.directory can be null or delayed.
        val externalRootsByPath = collectExternalMountRoots(internalCanonical)

        // 2. Removable External Volumes (USB OTG flash drives, SD cards) via StorageManager
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val volumes = runCatching { storageManager?.storageVolumes.orEmpty() }.getOrDefault(emptyList())

        for (volume in volumes) {
            if (volume.isPrimary || volume.isEmulated || !volume.isRemovable) continue

            // Skip physically removed / disconnected ghost volume entries Android sometimes retains
            val state = volume.state
            if (state == Environment.MEDIA_REMOVED ||
                state == Environment.MEDIA_BAD_REMOVAL ||
                state == Environment.MEDIA_EJECTING
            ) {
                continue
            }

            val uuid = volume.uuid?.takeIf { it.isNotBlank() }
            if (uuid != null && !seenUuids.add(uuid.lowercase())) {
                continue
            }

            val resolvedDir = resolveVolumeDirectory(volume, externalRootsByPath)
            val canonical = resolvedDir?.let { canonicalPathOf(it) }
            if (canonical != null && !seenPaths.add(canonical)) {
                continue
            }

            val isStateMounted = state == Environment.MEDIA_MOUNTED ||
                state == Environment.MEDIA_MOUNTED_READ_ONLY
            val dirAccessible = resolvedDir != null &&
                (resolvedDir.exists() || resolvedDir.canRead() || resolvedDir.listFiles() != null)
            val mounted = (isStateMounted || canonical in externalRootsByPath) && dirAccessible && canonical != null

            val (total, free) = if (mounted && canonical != null) queryStatFs(canonical) else (0L to 0L)
            val description = runCatching { volume.getDescription(context) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: uuid
                ?: "USB Drive"

            removableDrives.add(
                StorageDrive(
                    id = uuid ?: "vol_${canonical ?: description.lowercase()}",
                    label = description,
                    rootPath = if (mounted) canonical else null,
                    isInternal = false,
                    isRemovable = true,
                    isMounted = mounted,
                    totalBytes = total,
                    freeBytes = free,
                    stateLabel = if (mounted) {
                        if (state == Environment.MEDIA_MOUNTED_READ_ONLY) "Read-only" else "Mounted"
                    } else {
                        formatVolumeState(state)
                    },
                )
            )
        }

        // 3. Catch any mounted external root discovered by getExternalFilesDirs that wasn't in StorageVolumes
        for ((rootPath, rootFile) in externalRootsByPath) {
            if (!seenPaths.add(rootPath)) continue
            val folderName = rootFile.name.takeIf { it.isNotBlank() } ?: "USB Drive"
            val (total, free) = queryStatFs(rootPath)
            removableDrives.add(
                StorageDrive(
                    id = "ext_${folderName.lowercase()}",
                    label = "USB Drive ($folderName)",
                    rootPath = rootPath,
                    isInternal = false,
                    isRemovable = true,
                    isMounted = true,
                    totalBytes = total,
                    freeBytes = free,
                    stateLabel = "Mounted",
                )
            )
        }

        // 4. Deduplicate removable drives: if we have mounted removable volume(s), drop unmounted/pathless
        //    stub entries (e.g., auxiliary EFI/system partitions or transitional unmounted descriptors)
        //    so a single physical USB drive NEVER shows up as two tabs.
        val mountedRemovable = removableDrives.filter { it.isMounted && !it.rootPath.isNullOrBlank() }
        if (mountedRemovable.isNotEmpty()) {
            drives.addAll(mountedRemovable)
        } else if (removableDrives.isNotEmpty()) {
            // Keep at most one entry per unique label when still mounting / unmountable
            drives.addAll(removableDrives.distinctBy { it.label.lowercase() })
        } else {
            // 5. Fallback ONLY when Android's StorageManager & ExternalFilesDirs report zero removable drives:
            //    check UsbManager hardware list so unmounted USB mass storage sticks still appear in Storage tab.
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

    private fun collectExternalMountRoots(internalCanonical: String): LinkedHashMap<String, File> {
        val roots = LinkedHashMap<String, File>()
        val appDirs = runCatching { context.getExternalFilesDirs(null) }.getOrNull().orEmpty()
        for (appDir in appDirs) {
            if (appDir == null) continue
            val fullPath = canonicalPathOf(appDir)
            val markerIndex = fullPath.indexOf("/Android/data")
            val rootPath = if (markerIndex > 0) fullPath.substring(0, markerIndex) else continue
            val rootFile = File(rootPath)
            val rootCanonical = canonicalPathOf(rootFile)
            if (rootCanonical == internalCanonical || rootCanonical.startsWith("/storage/emulated")) continue
            if (rootFile.exists() || rootFile.canRead() || rootFile.listFiles() != null) {
                roots[rootCanonical] = rootFile
            }
        }
        return roots
    }

    private fun resolveVolumeDirectory(
        volume: StorageVolume,
        externalRootsByPath: Map<String, File>,
    ): File? {
        // 1. Official Android 11+ (API 30+) StorageVolume.directory
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            volume.directory?.let { dir ->
                if (dir.exists() || dir.canRead() || dir.listFiles() != null) return dir
            }
        }

        // 2. Match against getExternalFilesDirs(null) roots by UUID
        val uuid = volume.uuid
        if (!uuid.isNullOrBlank()) {
            externalRootsByPath.entries.firstOrNull { (path, file) ->
                file.name.equals(uuid, ignoreCase = true) || path.endsWith("/$uuid", ignoreCase = true)
            }?.value?.let { return it }

            // 3. Direct standard Android mount paths for UUID
            val candidates = listOf(
                File("/storage/$uuid"),
                File("/mnt/media_rw/$uuid"),
            )
            candidates.firstOrNull { it.exists() || it.canRead() || it.listFiles() != null }?.let { return it }
        }

        // 4. Safe reflection fallback for pre-API 30 / OEM StorageVolume implementations
        runCatching {
            val method = volume.javaClass.getMethod("getPathFile")
            (method.invoke(volume) as? File)?.takeIf { it.exists() || it.canRead() }
        }.getOrNull()?.let { return it }

        // 5. If API 30+ directory was non-null even if exists() was transiently false, return it when mounted
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            volume.directory?.let { return it }
        }

        return null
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
        Environment.MEDIA_UNMOUNTABLE -> "Unsupported filesystem"
        Environment.MEDIA_REMOVED -> "Removed"
        Environment.MEDIA_EJECTING -> "Ejecting…"
        else -> state.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
}
