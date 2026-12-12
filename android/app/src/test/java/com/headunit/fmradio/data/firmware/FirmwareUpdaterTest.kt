package com.headunit.fmradio.data.firmware

import com.headunit.fmradio.protocol.RadioCommand
import com.headunit.fmradio.protocol.RadioEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Base64

@OptIn(ExperimentalCoroutinesApi::class)
class FirmwareUpdaterTest {
    private val image = TestFirmware.image(version = "0.3.0", size = 10_000)

    @Test
    fun installsAndReportsTheNewVersion() = runTest {
        val xiao = FakeXiao(running = "0.2.0")
        val result = FirmwareUpdater(xiao).install(image, "0.2.0")
        assertEquals(UpdateState.Done("0.3.0"), result)
        assertArrayEquals(image.bytes, xiao.flash())
    }

    @Test
    fun sendsAChunkAgainWhenItsReplyIsLost() = runTest {
        val xiao = FakeXiao(running = "0.2.0").apply { loseReplyOnceAt += 1536 }
        val result = FirmwareUpdater(xiao).install(image, "0.2.0")
        assertEquals(UpdateState.Done("0.3.0"), result)
        assertArrayEquals(image.bytes, xiao.flash())
        val chunks = (image.size + 1535) / 1536
        assertEquals(chunks + 1, xiao.dataCommands)
    }

    @Test
    fun reportsARollback() = runTest {
        val xiao = FakeXiao(running = "0.2.0").apply { newFirmwareWorks = false }
        val result = FirmwareUpdater(xiao).install(image, "0.2.0")
        assertEquals(UpdateState.Failed(UpdateFailure.RolledBack, "0.2.0"), result)
    }

    @Test
    fun keepsTheOldFirmwareWhenTheFileArrivesDamaged() = runTest {
        val xiao = FakeXiao(running = "0.2.0").apply { corruptByteAt = 5_000 }
        val result = FirmwareUpdater(xiao).install(image, "0.2.0")
        assertEquals(UpdateFailure.Rejected, (result as UpdateState.Failed).failure)
        assertEquals("0.2.0", xiao.running)
    }

    @Test
    fun failsWhenNotConnected() = runTest {
        val xiao = FakeXiao(running = "0.2.0").apply { connected = false }
        val result = FirmwareUpdater(xiao).install(image, "0.2.0")
        assertEquals(UpdateState.Failed(UpdateFailure.NotConnected), result)
    }

    @Test
    fun reportsAXiaoThatDoesNotComeBack() = runTest {
        val xiao = FakeXiao(running = "0.2.0").apply { comesBack = false }
        val result = FirmwareUpdater(xiao).install(image, "0.2.0")
        assertEquals(UpdateState.Failed(UpdateFailure.DidNotRestart), result)
    }

    @Test
    fun cancelTellsTheXiaoToAbort() = runTest {
        val xiao = FakeXiao(running = "0.2.0").apply { silentAt = 3072 }
        val updater = FirmwareUpdater(xiao)
        val job = launch { updater.install(image, "0.2.0") }
        runCurrent()
        assertEquals(UpdateState.Sending(3072, image.size), updater.state.value)

        job.cancel()
        job.join()
        assertTrue(xiao.aborted)
        assertEquals(UpdateState.Failed(UpdateFailure.Cancelled), updater.state.value)
    }
}

/** Behaves like the XIAO firmware's fwupdate.cpp, with switches to simulate problems. */
private class FakeXiao(var running: String, private val newVersion: String = "0.3.0") : UpdateLink {
    private val _events = MutableSharedFlow<RadioEvent>(extraBufferCapacity = 64)
    override val events: SharedFlow<RadioEvent> = _events

    var connected = true
    var newFirmwareWorks = true
    var comesBack = true
    var corruptByteAt = -1
    var silentAt = -1
    val loseReplyOnceAt = mutableSetOf<Int>()
    var aborted = false
    var dataCommands = 0

    private val flash = ByteArrayOutputStream()
    private var size = 0
    private var md5 = ""
    private var restarted = false

    fun flash(): ByteArray = flash.toByteArray()

    override fun sendCommand(command: RadioCommand): Boolean {
        if (!connected) return false
        when (command) {
            is RadioCommand.FwBegin -> {
                size = command.size
                md5 = command.md5
                flash.reset()
                reply(RadioEvent.Ok("FWBEGIN", chunk = 1536))
            }
            is RadioCommand.FwData -> {
                dataCommands++
                val received = flash.size()
                when {
                    command.offset == silentAt -> Unit
                    command.offset < received -> reply(RadioEvent.Ok("FWDATA", next = received))
                    command.offset > received -> reply(RadioEvent.Error("FWDATA", "offset mismatch", next = received))
                    else -> {
                        val bytes = Base64.getDecoder().decode(command.base64)
                        val at = corruptByteAt - command.offset
                        if (at in bytes.indices) bytes[at] = (bytes[at].toInt() xor 1).toByte()
                        flash.write(bytes)
                        if (!loseReplyOnceAt.remove(command.offset)) reply(RadioEvent.Ok("FWDATA", next = flash.size()))
                    }
                }
            }
            RadioCommand.FwEnd -> {
                if (flash.size() == size && md5Hex(flash.toByteArray()) == md5) {
                    reply(RadioEvent.Ok("FWEND"))
                    if (newFirmwareWorks) running = newVersion
                    restarted = true
                } else {
                    reply(RadioEvent.Error("FWEND", "MD5 mismatch"))
                }
            }
            RadioCommand.FwAbort -> aborted = true
            RadioCommand.Info -> if (comesBack || !restarted) reply(info(running))
            else -> Unit
        }
        return true
    }

    private fun reply(event: RadioEvent) {
        check(_events.tryEmit(event)) { "event buffer full" }
    }

    private fun info(version: String) = RadioEvent.Info(
        firmware = version, protocol = 2, ready = true, chipHw = "", chipSw = "",
        minKhz = 87_500, maxKhz = 108_000, stepKhz = 100, freqKhz = 99_500,
        volumeDb = 0, mute = false, mono = false,
    )

    private fun md5Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}
