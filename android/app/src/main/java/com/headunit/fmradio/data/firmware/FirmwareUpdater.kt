package com.headunit.fmradio.data.firmware

import com.headunit.fmradio.protocol.Base64Text
import com.headunit.fmradio.protocol.RadioCommand
import com.headunit.fmradio.protocol.RadioEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What the updater needs from the USB link. [com.headunit.fmradio.data.RadioRepository] implements it. */
interface UpdateLink {
    /** Every event from the XIAO. */
    val events: SharedFlow<RadioEvent>

    /** Queues a command. Returns false when the XIAO isn't connected. */
    fun sendCommand(command: RadioCommand): Boolean
}

sealed interface UpdateState {
    data object Idle : UpdateState

    data class Sending(val sentBytes: Int, val totalBytes: Int) : UpdateState {
        val fraction: Float get() = if (totalBytes == 0) 0f else sentBytes.toFloat() / totalBytes
    }

    /** All data sent; the XIAO checks the file and switches to it. */
    data object Installing : UpdateState

    /** Waiting for the XIAO to restart and report its new version. */
    data object Restarting : UpdateState

    data class Done(val version: String) : UpdateState

    /** [detail] is the XIAO's message (Rejected) or the version it went back to (RolledBack). */
    data class Failed(val failure: UpdateFailure, val detail: String = "") : UpdateState

    val busy: Boolean get() = this is Sending || this is Installing || this is Restarting
}

/** The UI turns these into text (strings.xml, fw_failed_*). */
enum class UpdateFailure { NotConnected, Rejected, NoReply, Cancelled, RolledBack, DidNotRestart }

/**
 * Sends a firmware file to the XIAO over the radio's USB link:
 * FWBEGIN, one FWDATA per chunk (each one confirmed before the next), FWEND,
 * then waits for the XIAO to restart and report the new version.
 * See docs/usb-protocol.md.
 */
class FirmwareUpdater(
    private val link: UpdateLink,
    private val timing: Timing = Timing(),
) {
    data class Timing(
        val beginTimeoutMs: Long = 10_000,
        val chunkTimeoutMs: Long = 5_000,
        val endTimeoutMs: Long = 20_000,
        /** The XIAO restarts about half a second after FWEND. */
        val restartGraceMs: Long = 2_000,
        val infoIntervalMs: Long = 2_000,
        val restartTimeoutMs: Long = 40_000,
        /** Times one chunk is sent again before giving up. */
        val maxRetries: Int = 3,
    )

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Installs [image]. [previousVersion] is what the XIAO runs now, to spot a rollback. */
    suspend fun install(image: FirmwareImage, previousVersion: String): UpdateState {
        val result = try {
            run(image, previousVersion)
        } catch (e: LinkDown) {
            UpdateState.Failed(UpdateFailure.NotConnected)
        } catch (e: CancellationException) {
            if (_state.value is UpdateState.Sending) link.sendCommand(RadioCommand.FwAbort)
            _state.value = UpdateState.Failed(UpdateFailure.Cancelled)
            throw e
        }
        _state.value = result
        return result
    }

    /** Clears a finished result. Does nothing while an update is running. */
    fun reset() {
        if (!_state.value.busy) _state.value = UpdateState.Idle
    }

    private suspend fun run(image: FirmwareImage, previousVersion: String): UpdateState {
        val total = image.size
        _state.value = UpdateState.Sending(0, total)

        val begin = request(RadioCommand.FwBegin(total, image.md5), timing.beginTimeoutMs) { it.isReplyTo("FWBEGIN") }
            ?: return UpdateState.Failed(UpdateFailure.NoReply)
        if (begin is RadioEvent.Error) return UpdateState.Failed(UpdateFailure.Rejected, begin.message)
        val chunk = ((begin as RadioEvent.Ok).chunk ?: DEFAULT_CHUNK).coerceIn(MIN_CHUNK, MAX_CHUNK)

        var offset = 0
        var retries = 0
        while (offset < total) {
            val length = minOf(chunk, total - offset)
            val sentAt = offset
            val command = RadioCommand.FwData(offset, Base64Text.encode(image.bytes, offset, length))
            // A late reply to an earlier copy of a chunk (next <= offset) is ignored.
            val reply = request(command, timing.chunkTimeoutMs) {
                (it is RadioEvent.Ok && it.command == "FWDATA" && (it.next ?: 0) > sentAt) ||
                    (it is RadioEvent.Error && it.command == "FWDATA")
            }
            when {
                reply is RadioEvent.Ok -> {
                    offset = reply.next!!.coerceAtMost(total)
                    retries = 0
                }
                reply is RadioEvent.Error && reply.next == null ->
                    return UpdateState.Failed(UpdateFailure.Rejected, reply.message)
                else -> {
                    // No reply, or the XIAO says where to continue: send from there again.
                    if (reply is RadioEvent.Error) offset = reply.next!!.coerceIn(0, total)
                    if (++retries > timing.maxRetries) {
                        link.sendCommand(RadioCommand.FwAbort)
                        return if (reply is RadioEvent.Error) {
                            UpdateState.Failed(UpdateFailure.Rejected, reply.message)
                        } else {
                            UpdateState.Failed(UpdateFailure.NoReply)
                        }
                    }
                }
            }
            _state.value = UpdateState.Sending(offset, total)
        }

        _state.value = UpdateState.Installing
        val end = request(RadioCommand.FwEnd, timing.endTimeoutMs) { it.isReplyTo("FWEND") }
            ?: return UpdateState.Failed(UpdateFailure.NoReply)
        if (end is RadioEvent.Error) return UpdateState.Failed(UpdateFailure.Rejected, end.message)

        _state.value = UpdateState.Restarting
        val running = waitForRestart() ?: return UpdateState.Failed(UpdateFailure.DidNotRestart)
        return when (running) {
            image.version -> UpdateState.Done(running)
            else -> UpdateState.Failed(UpdateFailure.RolledBack, running.ifEmpty { previousVersion })
        }
    }

    /** Returns the firmware version the XIAO reports after restarting, or null if it doesn't answer. */
    private suspend fun waitForRestart(): String? {
        delay(timing.restartGraceMs)
        return withTimeoutOrNull(timing.restartTimeoutMs) {
            coroutineScope {
                // USB may drop and come back while the XIAO restarts; INFO is only sent while connected.
                val poller = launch {
                    while (true) {
                        link.sendCommand(RadioCommand.Info)
                        delay(timing.infoIntervalMs)
                    }
                }
                val version = link.events.mapNotNull { (it as? RadioEvent.Info)?.firmware }.first()
                poller.cancel()
                version
            }
        }
    }

    /** Sends [command] and waits for the first event that [accept]s. Null on timeout. */
    private suspend fun request(
        command: RadioCommand,
        timeoutMs: Long,
        accept: (RadioEvent) -> Boolean,
    ): RadioEvent? = coroutineScope {
        // Start listening before sending, so a fast reply can't be missed.
        val reply = async(start = CoroutineStart.UNDISPATCHED) { link.events.first(accept) }
        if (!link.sendCommand(command)) {
            reply.cancel()
            throw LinkDown()
        }
        withTimeoutOrNull(timeoutMs) { reply.await() }.also { reply.cancel() }
    }

    private fun RadioEvent.isReplyTo(command: String): Boolean =
        (this is RadioEvent.Ok && this.command == command) || (this is RadioEvent.Error && this.command == command)

    private class LinkDown : Exception()

    private companion object {
        const val DEFAULT_CHUNK = 1536
        const val MIN_CHUNK = 64
        const val MAX_CHUNK = 16 * 1024
    }
}
