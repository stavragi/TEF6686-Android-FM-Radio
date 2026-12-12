package com.headunit.fmradio.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Finds the XIAO on USB, asks for permission, keeps the serial port open and
 * splits incoming bytes into lines.
 *
 * Call the public functions on the main thread. [onState] is called on the
 * main thread; [onLine] is called on a background thread.
 */
class UsbRadioLink(
    context: Context,
    private val onState: (LinkState) -> Unit,
    private val onLine: (String) -> Unit,
) {
    private val appContext = context.applicationContext
    private val usbManager = appContext.getSystemService(Context.USB_SERVICE) as UsbManager
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val outbox = Channel<String>(capacity = OUTBOX_SIZE)

    private var port: CdcAcmPort? = null
    private var deviceName: String? = null
    private var readerJob: Job? = null
    private var writerJob: Job? = null
    private var permissionRequested = false

    var state: LinkState = LinkState.NoDevice
        private set(value) {
            field = value
            onState(value)
        }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    permissionRequested = false
                    if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                        connect()
                    } else {
                        state = LinkState.PermissionDenied
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> connect()
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    if (device == null || device.deviceName == deviceName) close(LinkState.NoDevice)
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /** Connects to the XIAO if it is plugged in. Safe to call repeatedly. */
    fun connect() {
        if (port != null) return

        val device = usbManager.deviceList.values.firstOrNull { UsbIds.matches(it.vendorId, it.productId) }
        if (device == null) {
            state = LinkState.NoDevice
            return
        }

        if (!usbManager.hasPermission(device)) {
            if (!permissionRequested) {
                permissionRequested = true
                requestPermission(device)
            }
            state = LinkState.WaitingForPermission
            return
        }

        val opened = try {
            CdcAcmPort.open(usbManager, device)
        } catch (e: IOException) {
            state = LinkState.Failed(e.message ?: "can't open the port")
            return
        }

        port = opened
        deviceName = device.deviceName
        while (outbox.tryReceive().isSuccess) {
            // Drop commands queued while disconnected.
        }
        readerJob = io.launch { readLoop(opened) }
        writerJob = io.launch { writeLoop(opened) }
        state = LinkState.Connected(device.productName ?: device.deviceName)
    }

    /** Queues one command line. Returns false when not connected. */
    fun send(line: String): Boolean = port != null && outbox.trySend(line).isSuccess

    private fun close(newState: LinkState) {
        readerJob?.cancel()
        writerJob?.cancel()
        readerJob = null
        writerJob = null
        port?.close()
        port = null
        deviceName = null
        state = newState
    }

    private fun failFromBackground(reason: String) {
        mainHandler.post { if (port != null) close(LinkState.Failed(reason)) }
    }

    private fun CoroutineScope.readLoop(p: CdcAcmPort) {
        val buffer = ByteArray(READ_BUFFER_SIZE)
        val line = StringBuilder()
        while (isActive) {
            val started = SystemClock.elapsedRealtime()
            val n = try {
                p.read(buffer, READ_TIMEOUT_MS)
            } catch (e: IOException) {
                break
            }
            if (n < 0 && SystemClock.elapsedRealtime() - started < READ_TIMEOUT_MS / 4) {
                // The transfer failed straight away (device going away): don't spin.
                Thread.sleep(ERROR_BACKOFF_MS)
            }
            for (i in 0 until n) {
                when (val c = (buffer[i].toInt() and 0xFF).toChar()) {
                    '\n' -> if (line.isNotEmpty()) {
                        onLine(line.toString())
                        line.setLength(0)
                    }
                    '\r' -> Unit
                    else -> if (line.length < MAX_LINE_LENGTH) line.append(c)
                }
            }
        }
    }

    private suspend fun writeLoop(p: CdcAcmPort) {
        for (line in outbox) {
            try {
                p.write((line + "\n").toByteArray(Charsets.US_ASCII))
            } catch (e: IOException) {
                failFromBackground(e.message ?: "write failed")
                return
            }
        }
    }

    private fun requestPermission(device: UsbDevice) {
        val intent = Intent(ACTION_USB_PERMISSION).setPackage(appContext.packageName)
        // The system adds extras to this intent, so it must be mutable on Android 12+.
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val pending = PendingIntent.getBroadcast(appContext, 0, intent, flags)
        usbManager.requestPermission(device, pending)
    }

    private companion object {
        const val ACTION_USB_PERMISSION = "com.headunit.fmradio.USB_PERMISSION"
        const val READ_BUFFER_SIZE = 512
        const val READ_TIMEOUT_MS = 200
        const val ERROR_BACKOFF_MS = 50L
        const val MAX_LINE_LENGTH = 1024
        const val OUTBOX_SIZE = 64
    }
}
