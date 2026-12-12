package com.headunit.fmradio.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.headunit.fmradio.data.firmware.UpdateLink
import com.headunit.fmradio.protocol.RadioCommand
import com.headunit.fmradio.protocol.RadioEvent
import com.headunit.fmradio.protocol.RadioEventParser
import com.headunit.fmradio.usb.LinkState
import com.headunit.fmradio.usb.UsbRadioLink
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Talks to the XIAO and keeps [state] up to date. The UI never touches USB or
 * the protocol directly; it only reads [state] and calls these functions.
 * Call the command functions on the main thread.
 */
class RadioRepository(context: Context) : UpdateLink {

    private val _state = MutableStateFlow(RadioState())
    val state: StateFlow<RadioState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<UserMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<UserMessage> = _messages.asSharedFlow()

    private val _events = MutableSharedFlow<RadioEvent>(extraBufferCapacity = 64)

    /** Every event from the XIAO, for the firmware updater. */
    override val events: SharedFlow<RadioEvent> = _events.asSharedFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val link = UsbRadioLink(context, onState = ::onLinkState, onLine = ::onLine)

    fun connect() = link.connect()

    /** Sends a command without any pop-up when not connected. */
    override fun sendCommand(command: RadioCommand): Boolean = link.send(command.line)

    fun tune(khz: Int) {
        val band = _state.value.band
        val target = khz.coerceIn(band.minKhz, band.maxKhz)
        if (send(RadioCommand.Tune(target))) {
            // Show the new frequency straight away; the XIAO confirms it shortly after.
            _state.update { it.copy(freqKhz = target, pi = "", ps = "", radioText = "", signalReadings = emptyList()) }
        }
    }

    fun step(up: Boolean) {
        send(RadioCommand.Step(up))
    }

    fun seek(up: Boolean) {
        send(RadioCommand.Seek(up))
    }

    fun scan() {
        send(RadioCommand.Scan)
    }

    fun stop() {
        send(RadioCommand.Stop)
    }

    fun setMute(on: Boolean) {
        if (send(RadioCommand.Mute(on))) _state.update { it.copy(mute = on) }
    }

    fun setMono(on: Boolean) {
        if (send(RadioCommand.Mono(on))) _state.update { it.copy(mono = on) }
    }

    fun setSoundProcessing(on: Boolean) {
        if (send(RadioCommand.SoundProcessing(on))) _state.update { it.copy(dsp = on) }
    }

    /** The XIAO restarts the chip, then INFO tells whether the patch loaded. */
    fun setPatch(mode: Int) {
        if (send(RadioCommand.Patch(mode))) {
            _state.update { it.copy(patchMode = mode) }
            link.send(RadioCommand.Info.line)
        }
    }

    fun setVolume(db: Int) {
        if (send(RadioCommand.Volume(db))) _state.update { it.copy(volumeDb = db) }
    }

    private fun send(command: RadioCommand): Boolean {
        val queued = link.send(command.line)
        if (!queued) _messages.tryEmit(UserMessage.NotConnected)
        return queued
    }

    private fun onLinkState(link: LinkState) {
        val connected = link is LinkState.Connected
        _state.update { it.copy(link = link, chipReady = it.chipReady && connected) }
        if (connected) {
            this.link.send(RadioCommand.Info.line)
            this.link.send(RadioCommand.Status.line)
        }
    }

    /** Runs on the USB reader thread. */
    private fun onLine(line: String) {
        val e = RadioEventParser.parse(line) ?: return
        _events.tryEmit(e)
        when (e) {
            is RadioEvent.Chip -> _state.update { it.copy(chipReady = e.ready, chipMessage = e.message) }

            is RadioEvent.Info -> _state.update {
                it.copy(
                    chipReady = e.ready,
                    firmware = e.firmware,
                    protocol = e.protocol,
                    chipVersion = "${e.chipHw}/${e.chipSw}" + when {
                        e.patchVersion > 0 -> " · NXP patch ${e.patchVersion}"
                        e.patch -> " · NXP patch"
                        else -> ""
                    },
                    band = Band(e.minKhz, e.maxKhz, e.stepKhz),
                    freqKhz = if (e.freqKhz > 0) e.freqKhz else it.freqKhz,
                    volumeDb = e.volumeDb,
                    mute = e.mute,
                    mono = e.mono,
                    dsp = e.dsp,
                    patchMode = e.patchMode,
                    patchForcing = e.patchForcing,
                )
            }

            is RadioEvent.Status -> _state.update { s ->
                // Average only readings from this frequency: start over after a tune.
                val earlier = if (e.freqKhz == s.freqKhz) s.signalReadings else emptyList()
                val reading = e.levelDbuv?.let {
                    SignalReading(it, e.noisePct, e.multipathPct, e.offsetKhz, e.bandwidthKhz)
                }
                s.copy(
                    chipReady = true,
                    freqKhz = e.freqKhz,
                    signalReadings = if (reading == null) earlier else (earlier + reading).takeLast(SignalReading.AVERAGE_OF),
                    stereo = e.stereo,
                    mute = e.mute,
                    mono = e.mono,
                    dsp = e.dsp ?: s.dsp,
                    volumeDb = e.volumeDb,
                )
            }

            is RadioEvent.Rds -> _state.update {
                it.copy(pi = e.pi, ps = e.ps, radioText = e.radioText, pty = e.pty)
            }

            is RadioEvent.Seek -> _state.update { s ->
                if (e.state == "start") {
                    s.copy(activity = RadioActivity.Seeking, pi = "", ps = "", radioText = "", signalReadings = emptyList())
                } else if (e.state == "step") {
                    s.copy(freqKhz = e.freqKhz ?: s.freqKhz)
                } else {
                    s.copy(activity = RadioActivity.Idle, freqKhz = e.freqKhz ?: s.freqKhz)
                }
            }

            is RadioEvent.Scan -> _state.update { s ->
                if (e.state == "start") {
                    s.copy(activity = RadioActivity.Scanning)
                } else if (e.state == "step") {
                    s.copy(freqKhz = e.freqKhz ?: s.freqKhz)
                } else {
                    s.copy(activity = RadioActivity.Idle)
                }
            }

            is RadioEvent.Boot -> {
                // The XIAO restarted without USB reconnecting (e.g. after a firmware update):
                // ask for everything again.
                _state.update { it.copy(firmware = e.firmware, protocol = e.protocol, chipReady = false) }
                mainHandler.post {
                    link.send(RadioCommand.Info.line)
                    link.send(RadioCommand.Status.line)
                }
            }

            // Firmware update replies are handled by the updater.
            is RadioEvent.Error -> if (e.command != "STOP" && !e.command.startsWith("FW")) {
                _messages.tryEmit(UserMessage.Rejected(e.message))
            }

            // Stations found by a scan aren't kept: the preset tiles show no signal.
            is RadioEvent.Station, is RadioEvent.Ok, is RadioEvent.Firmware, RadioEvent.Pong -> Unit
        }
    }
}
