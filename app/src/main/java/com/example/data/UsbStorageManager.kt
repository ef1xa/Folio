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
        val internalCanonical = runCatching { internalRoot.canonicalPath }.getOrDefault(internalRoot.absolutePath)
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

        // 2. Removable External Volumes (USB OTG flash drives, SD cards) via StorageManager
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val volumes = runCatching { storageManager?.storageVolumes.orEmpty() }.getOrDefault(emptyList())
        val seenPaths = mutableSetOf(internalCanonical)

        for (volume in volumes) {
            if (volume.isPrimary) continue
            val dir = resolveVolumeDirectory(volume)
            val path = dir?.let { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }
            if (path != null && !seenPaths.add(path)) continue

            val mounted = volume.state == Environment.MEDIA_MOUNTED ||
                volume.state == Environment.MEDIA_MOUNTED_READ_ONLY
            val (total, free) = if (mounted && path != null) queryStatFs(path) else (0L to 0L)
            val description = runCatching { volume.getDescription(context) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: "USB Drive"

            drives.add(
                StorageDrive(
                    id = volume.uuid ?: "vol_${path ?: description}",
                    label = description,
                    rootPath = if (mounted) path else null,
                    isInternal = false,
                    isRemovable = true,
                    isMounted = mounted && path != null && File(path).exists(),
                    totalBytes = total,
                    freeBytes = free,
                    stateLabel = formatVolumeState(volume.state),
                )
            )
        }

        // 3. Fallback detection for connected USB Mass Storage hardware devices not yet mounted by Android
        val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
        val usbDevices = runCatching { usbManager?.deviceList?.values.orEmpty() }.getOrDefault(emptyList())
        val hasMountedRemovable = drives.any { it.isRemovable && it.isMounted }
        if (!hasMountedRemovable) {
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
                    val label = device.productName?.takeIf { it.isNotBlank() }
                        ?: device.manufacturerName?.takeIf { it.isNotBlank() }?.let { "$it USB Drive" }
                        ?: "USB Storage (${device.deviceId})"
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
                            stateLabel = "Connected · Tap Format / Storage Settings",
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

    private fun resolveVolumeDirectory(volume: StorageVolume): File? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            volume.directory?.let { return it }
        }
        // Fallback for API 24-29 using standard /storage/<uuid> path
        val uuid = volume.uuid
        if (!uuid.isNullOrBlank()) {
            val candidate = File("/storage/$uuid")
            if (candidate.exists()) return candidate
        }
        return null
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
        Environment.MEDIA_UNMOUNTABLE -> "Needs Formatting"
        Environment.MEDIA_REMOVED -> "Removed"
        Environment.MEDIA_EJECTING -> "Ejecting…"
        else -> state.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
}
