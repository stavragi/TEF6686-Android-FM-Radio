package com.headunit.fmradio.usb

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import java.io.IOException

/**
 * Minimal USB CDC-ACM ("virtual COM port") driver on top of the Android USB host API.
 *
 * It covers what the XIAO ESP32-S3's built-in USB serial port needs, so the app
 * doesn't depend on a third-party USB library.
 */
class CdcAcmPort private constructor(
    private val connection: UsbDeviceConnection,
    private val controlInterface: UsbInterface?,
    private val dataInterface: UsbInterface,
    private val inEndpoint: UsbEndpoint,
    private val outEndpoint: UsbEndpoint,
) {
    @Volatile
    private var closed = false

    /**
     * Waits up to [timeoutMs] for data. Returns the number of bytes read, or a
     * negative number when nothing arrived.
     */
    fun read(buffer: ByteArray, timeoutMs: Int): Int {
        if (closed) throw IOException("Port closed")
        return connection.bulkTransfer(inEndpoint, buffer, buffer.size, timeoutMs)
    }

    fun write(data: ByteArray, timeoutMs: Int = WRITE_TIMEOUT_MS) {
        var offset = 0
        while (offset < data.size) {
            if (closed) throw IOException("Port closed")
            val length = minOf(data.size - offset, MAX_TRANSFER_SIZE)
            val sent = connection.bulkTransfer(outEndpoint, data, offset, length, timeoutMs)
            if (sent <= 0) throw IOException("USB write failed")
            offset += sent
        }
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { connection.releaseInterface(dataInterface) }
        controlInterface?.let { runCatching { connection.releaseInterface(it) } }
        connection.close()
    }

    private fun configure() {
        val index = controlInterface?.id ?: 0
        // 115200 baud, 1 stop bit, no parity, 8 data bits. The ESP32-S3 ignores
        // the baud rate, but sending it keeps strict CDC devices happy.
        val lineCoding = byteArrayOf(0x00, 0xC2.toByte(), 0x01, 0x00, 0x00, 0x00, 0x08)
        connection.controlTransfer(
            REQUEST_TYPE_CLASS_OUT, SET_LINE_CODING, 0, index,
            lineCoding, lineCoding.size, CONTROL_TIMEOUT_MS,
        )
        // DTR on, RTS off. Other combinations can reset the ESP32-S3 or start its bootloader.
        connection.controlTransfer(
            REQUEST_TYPE_CLASS_OUT, SET_CONTROL_LINE_STATE, LINE_STATE_DTR, index,
            null, 0, CONTROL_TIMEOUT_MS,
        )
    }

    companion object {
        private const val REQUEST_TYPE_CLASS_OUT = 0x21
        private const val SET_LINE_CODING = 0x20
        private const val SET_CONTROL_LINE_STATE = 0x22
        private const val LINE_STATE_DTR = 0x01
        private const val CONTROL_TIMEOUT_MS = 500
        private const val WRITE_TIMEOUT_MS = 500

        // Largest bulk transfer older Android versions accept in one call.
        private const val MAX_TRANSFER_SIZE = 16 * 1024

        fun open(manager: UsbManager, device: UsbDevice): CdcAcmPort {
            var control: UsbInterface? = null
            var data: UsbInterface? = null
            for (i in 0 until device.interfaceCount) {
                val intf = device.getInterface(i)
                when (intf.interfaceClass) {
                    UsbConstants.USB_CLASS_COMM -> if (control == null) control = intf
                    UsbConstants.USB_CLASS_CDC_DATA -> if (data == null) data = intf
                }
            }
            val dataIntf = data ?: throw IOException("No serial data interface found")

            var inEp: UsbEndpoint? = null
            var outEp: UsbEndpoint? = null
            for (i in 0 until dataIntf.endpointCount) {
                val ep = dataIntf.getEndpoint(i)
                if (ep.type != UsbConstants.USB_ENDPOINT_XFER_BULK) continue
                if (ep.direction == UsbConstants.USB_DIR_IN) inEp = ep else outEp = ep
            }
            val bulkIn = inEp ?: throw IOException("No serial input endpoint found")
            val bulkOut = outEp ?: throw IOException("No serial output endpoint found")

            val connection = manager.openDevice(device) ?: throw IOException("Can't open the USB device")
            val controlIntf = control
            if (controlIntf != null && !connection.claimInterface(controlIntf, true)) {
                connection.close()
                throw IOException("Can't claim the USB control interface")
            }
            if (!connection.claimInterface(dataIntf, true)) {
                connection.close()
                throw IOException("Can't claim the USB data interface")
            }

            return CdcAcmPort(connection, controlIntf, dataIntf, bulkIn, bulkOut).also { it.configure() }
        }
    }
}
