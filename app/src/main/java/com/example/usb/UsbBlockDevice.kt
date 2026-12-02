package com.example.usb

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class UsbHardwareDeviceInfo(
    val deviceId: Int,
    val deviceName: String,
    val vendorName: String,
    val productName: String,
    val vendorId: Int,
    val productId: Int,
    val hasPermission: Boolean,
) {
    val displayName: String
        get() = listOf(vendorName, productName)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "USB Mass Storage" }
}

/**
 * Direct USB Mass Storage Bulk-Only Transport (BOT) + SCSI block device driver using Android's
 * official android.hardware.usb.UsbManager API (no root required).
 */
class UsbBlockDevice private constructor(
    private val connection: UsbDeviceConnection,
    private val usbInterface: UsbInterface,
    private val inEndpoint: UsbEndpoint,
    private val outEndpoint: UsbEndpoint,
    val deviceInfo: UsbHardwareDeviceInfo,
) : Closeable {

    private var tagCounter = 1
    var blockSize: Int = 512
        private set
    var totalBlocks: Long = 0L
        private set
    val totalBytes: Long get() = totalBlocks * blockSize.toLong()
    var scsiVendor: String = ""
        private set
    var scsiProduct: String = ""
        private set

    fun initialize(): UsbBlockDevice {
        // Test Unit Ready (retry a few times while freshly claimed drive wakes up)
        var ready = false
        for (attempt in 0 until 5) {
            try {
                testUnitReady()
                ready = true
                break
            } catch (_: Throwable) {
                runCatching { requestSense() }
                if (attempt == 2) runCatching { bulkOnlyReset() }
                Thread.sleep(150L)
            }
        }
        if (!ready) {
            // Some USB flash drives still respond to INQUIRY + READ CAPACITY even if TUR returned unit attention
            runCatching { requestSense() }
        }

        runCatching { inquiry() }
        readCapacity()
        require(totalBlocks > 0L && blockSize >= 512) {
            "Could not read valid block geometry from USB drive."
        }
        return this
    }

    fun readSectors(startLba: Long, sectorCount: Int): ByteArray {
        require(startLba >= 0L && sectorCount > 0)
        val result = ByteArray(sectorCount * blockSize)
        var offset = 0
        var lba = startLba
        var remaining = sectorCount

        while (remaining > 0) {
            val chunk = minOf(remaining, MAX_SECTORS_PER_TRANSFER)
            val chunkBytes = chunk * blockSize
            val cdb = ByteArray(10)
            cdb[0] = 0x28.toByte() // READ(10)
            putIntBE(cdb, 2, lba.toInt())
            putShortBE(cdb, 7, chunk)

            val buf = ByteArray(chunkBytes)
            executeScsiCommand(cdb, buf, isRead = true)
            System.arraycopy(buf, 0, result, offset, chunkBytes)
            offset += chunkBytes
            lba += chunk
            remaining -= chunk
        }
        return result
    }

    fun writeSectors(startLba: Long, data: ByteArray, dataOffset: Int = 0, byteLength: Int = data.size - dataOffset) {
        require(startLba >= 0L && byteLength >= 0 && byteLength % blockSize == 0) {
            "Write length ($byteLength) must be a multiple of block size ($blockSize)."
        }
        val totalSectors = byteLength / blockSize
        var srcOffset = dataOffset
        var lba = startLba
        var remaining = totalSectors

        while (remaining > 0) {
            val chunk = minOf(remaining, MAX_SECTORS_PER_TRANSFER)
            val chunkBytes = chunk * blockSize
            val cdb = ByteArray(10)
            cdb[0] = 0x2A.toByte() // WRITE(10)
            putIntBE(cdb, 2, lba.toInt())
            putShortBE(cdb, 7, chunk)

            val slice = if (srcOffset == 0 && chunkBytes == data.size) {
                data
            } else {
                data.copyOfRange(srcOffset, srcOffset + chunkBytes)
            }
            executeScsiCommand(cdb, slice, isRead = false)
            srcOffset += chunkBytes
            lba += chunk
            remaining -= chunk
        }
    }

    fun syncCache() {
        val cdb = ByteArray(10)
        cdb[0] = 0x35.toByte() // SYNCHRONIZE CACHE(10)
        runCatching { executeScsiCommand(cdb, null, isRead = true) }
    }

    private fun testUnitReady() {
        val cdb = ByteArray(6)
        cdb[0] = 0x00.toByte() // TEST UNIT READY
        executeScsiCommand(cdb, null, isRead = true)
    }

    private fun requestSense(): ByteArray {
        val cdb = ByteArray(6)
        cdb[0] = 0x03.toByte() // REQUEST SENSE
        cdb[4] = 18.toByte()
        val sense = ByteArray(18)
        executeScsiCommand(cdb, sense, isRead = true)
        return sense
    }

    private fun inquiry() {
        val cdb = ByteArray(6)
        cdb[0] = 0x12.toByte() // INQUIRY
        cdb[4] = 36.toByte()
        val resp = ByteArray(36)
        executeScsiCommand(cdb, resp, isRead = true)
        scsiVendor = String(resp, 8, 8, Charsets.US_ASCII).trim()
        scsiProduct = String(resp, 16, 16, Charsets.US_ASCII).trim()
    }

    private fun readCapacity() {
        val cdb10 = ByteArray(10)
        cdb10[0] = 0x25.toByte() // READ CAPACITY(10)
        val resp10 = ByteArray(8)
        executeScsiCommand(cdb10, resp10, isRead = true)
        val bb10 = ByteBuffer.wrap(resp10).order(ByteOrder.BIG_ENDIAN)
        val lastLbaUnsigned = bb10.int.toLong() and 0xFFFFFFFFL
        val blkSize = bb10.int

        if (lastLbaUnsigned == 0xFFFFFFFFL) {
            // >2 TB drive: use READ CAPACITY(16)
            val cdb16 = ByteArray(16)
            cdb16[0] = 0x9E.toByte()
            cdb16[1] = 0x10.toByte()
            putIntBE(cdb16, 10, 32)
            val resp16 = ByteArray(32)
            executeScsiCommand(cdb16, resp16, isRead = true)
            val bb16 = ByteBuffer.wrap(resp16).order(ByteOrder.BIG_ENDIAN)
            totalBlocks = bb16.long + 1L
            blockSize = bb16.int
        } else {
            totalBlocks = lastLbaUnsigned + 1L
            blockSize = blkSize
        }
    }

    private fun executeScsiCommand(cdb: ByteArray, dataBuffer: ByteArray?, isRead: Boolean) {
        val tag = tagCounter++
        val dataLen = dataBuffer?.size ?: 0

        // Build 31-byte Command Block Wrapper (CBW)
        val cbw = ByteBuffer.allocate(31).order(ByteOrder.LITTLE_ENDIAN)
        cbw.putInt(CBW_SIGNATURE)
        cbw.putInt(tag)
        cbw.putInt(dataLen)
        cbw.put(if (isRead && dataLen > 0) 0x80.toByte() else 0x00.toByte())
        cbw.put(0x00.toByte()) // LUN 0
        cbw.put(cdb.size.toByte())
        cbw.put(cdb)
        val cbwBytes = cbw.array()

        val cbwSent = connection.bulkTransfer(outEndpoint, cbwBytes, cbwBytes.size, TRANSFER_TIMEOUT_MS)
        if (cbwSent != cbwBytes.size) {
            throw IOException("USB CBW transfer failed (sent=$cbwSent)")
        }

        // Data stage (if any)
        if (dataBuffer != null && dataLen > 0) {
            val ep = if (isRead) inEndpoint else outEndpoint
            var transferred = 0
            while (transferred < dataLen) {
                val step = minOf(dataLen - transferred, 16384)
                val n = connection.bulkTransfer(ep, dataBuffer, transferred, step, TRANSFER_TIMEOUT_MS)
                if (n < 0) {
                    clearEndpointHalt(ep)
                    break
                }
                transferred += n
                if (n == 0) break
            }
        }

        // Status stage: read 13-byte Command Status Wrapper (CSW)
        val cswBytes = ByteArray(13)
        var cswRead = connection.bulkTransfer(inEndpoint, cswBytes, cswBytes.size, TRANSFER_TIMEOUT_MS)
        if (cswRead < 0) {
            clearEndpointHalt(inEndpoint)
            cswRead = connection.bulkTransfer(inEndpoint, cswBytes, cswBytes.size, TRANSFER_TIMEOUT_MS)
        }
        if (cswRead != 13) {
            throw IOException("USB CSW read failed (read=$cswRead)")
        }

        val csw = ByteBuffer.wrap(cswBytes).order(ByteOrder.LITTLE_ENDIAN)
        val sig = csw.int
        val respTag = csw.int
        csw.int // residue
        val status = csw.get().toInt() and 0xFF

        if (sig != CSW_SIGNATURE || respTag != tag) {
            throw IOException("Invalid USB CSW signature/tag (sig=0x${sig.toString(16)}, status=$status)")
        }
        if (status == 0x02) {
            runCatching { bulkOnlyReset() }
            throw IOException("USB Mass Storage phase error")
        }
        if (status != 0x00) {
            throw IOException("SCSI command 0x${(cdb[0].toInt() and 0xFF).toString(16)} failed (status=$status)")
        }
    }

    private fun bulkOnlyReset() {
        connection.controlTransfer(0x21, 0xFF, 0, usbInterface.id, null, 0, 2000)
        clearEndpointHalt(inEndpoint)
        clearEndpointHalt(outEndpoint)
    }

    private fun clearEndpointHalt(endpoint: UsbEndpoint) {
        connection.controlTransfer(0x02, 0x01, 0, endpoint.address, null, 0, 1500)
    }

    override fun close() {
        runCatching { syncCache() }
        runCatching { connection.releaseInterface(usbInterface) }
        runCatching { connection.close() }
    }

    companion object {
        private const val CBW_SIGNATURE = 0x43425355 // "USBC"
        private const val CSW_SIGNATURE = 0x53425355 // "USBS"
        private const val TRANSFER_TIMEOUT_MS = 10_000
        private const val MAX_SECTORS_PER_TRANSFER = 128 // 64 KB per SCSI command

        fun listMassStorageDevices(context: Context): List<UsbHardwareDeviceInfo> {
            val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return emptyList()
            val devices = runCatching { usbManager.deviceList?.values.orEmpty() }.getOrDefault(emptyList())
            return devices.mapNotNull { dev ->
                findMassStorageInterface(dev) ?: return@mapNotNull null
                UsbHardwareDeviceInfo(
                    deviceId = dev.deviceId,
                    deviceName = dev.deviceName,
                    vendorName = dev.manufacturerName.orEmpty().trim(),
                    productName = dev.productName.orEmpty().trim(),
                    vendorId = dev.vendorId,
                    productId = dev.productId,
                    hasPermission = usbManager.hasPermission(dev),
                )
            }
        }

        fun findDeviceById(context: Context, deviceId: Int): UsbDevice? {
            val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return null
            return usbManager.deviceList?.values?.firstOrNull { it.deviceId == deviceId }
        }

        fun open(context: Context, deviceId: Int): UsbBlockDevice {
            val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
                ?: throw IOException("USB Host service unavailable on this device.")
            val device = findDeviceById(context, deviceId)
                ?: throw IOException("USB drive disconnected. Reconnect it and try again.")
            if (!usbManager.hasPermission(device)) {
                throw SecurityException("USB Host permission not granted yet.")
            }
            val iface = findMassStorageInterface(device)
                ?: throw IOException("No USB Mass Storage Bulk-Only interface found on this device.")

            var inEp: UsbEndpoint? = null
            var outEp: UsbEndpoint? = null
            for (i in 0 until iface.endpointCount) {
                val ep = iface.getEndpoint(i)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    if (ep.direction == UsbConstants.USB_DIR_IN) inEp = ep else outEp = ep
                }
            }
            requireNotNull(inEp) { "Missing Bulk IN endpoint on USB drive." }
            requireNotNull(outEp) { "Missing Bulk OUT endpoint on USB drive." }

            val conn = usbManager.openDevice(device)
                ?: throw IOException("Could not open USB device connection.")
            if (!conn.claimInterface(iface, true)) {
                conn.close()
                throw IOException("Could not claim USB Mass Storage interface.")
            }

            val info = UsbHardwareDeviceInfo(
                deviceId = device.deviceId,
                deviceName = device.deviceName,
                vendorName = device.manufacturerName.orEmpty().trim(),
                productName = device.productName.orEmpty().trim(),
                vendorId = device.vendorId,
                productId = device.productId,
                hasPermission = true,
            )

            return try {
                UsbBlockDevice(conn, iface, inEp, outEp, info).initialize()
            } catch (t: Throwable) {
                runCatching { conn.releaseInterface(iface) }
                runCatching { conn.close() }
                throw t
            }
        }

        private fun findMassStorageInterface(device: UsbDevice): UsbInterface? {
            var fallback: UsbInterface? = null
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                if (iface.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE) {
                    // Prefer Subclass 0x06 (SCSI) + Protocol 0x50 (Bulk-Only Transport)
                    if (iface.interfaceSubclass == 0x06 && iface.interfaceProtocol == 0x50) {
                        return iface
                    }
                    if (fallback == null) fallback = iface
                }
            }
            return fallback
        }

        private fun putIntBE(buf: ByteArray, offset: Int, value: Int) {
            buf[offset] = (value ushr 24).toByte()
            buf[offset + 1] = (value ushr 16).toByte()
            buf[offset + 2] = (value ushr 8).toByte()
            buf[offset + 3] = value.toByte()
        }

        private fun putShortBE(buf: ByteArray, offset: Int, value: Int) {
            buf[offset] = (value ushr 8).toByte()
            buf[offset + 1] = value.toByte()
        }
    }
}
