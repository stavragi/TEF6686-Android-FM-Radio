package com.headunit.fmradio.ui

import android.net.Uri
import com.headunit.fmradio.data.Band
import com.headunit.fmradio.data.RadioActivity
import com.headunit.fmradio.data.firmware.FirmwareProblem
import com.headunit.fmradio.data.firmware.UpdateState
import com.headunit.fmradio.usb.LinkState

/**
 * Everything the screen shows. Composables only read this and call [RadioActions],
 * so the layout can change freely without touching USB or protocol code.
 */
data class RadioUiState(
    val link: LinkState = LinkState.NoDevice,
    val chipReady: Boolean = false,
    val chipMessage: String = "",
    val freqKhz: Int = 99_500,
    val band: Band = Band(),
    val stationName: String = "",
    val radioText: String = "",
    val stereo: Boolean = false,
    val hasRds: Boolean = false,
    val levelDbuv: Float? = null,
    val activity: RadioActivity = RadioActivity.Idle,
    val mute: Boolean = false,
    val mono: Boolean = false,
    val volumeDb: Int = 0,
    /** Always [LayoutConfig.PRESET_SLOTS] long; null means an empty slot. */
    val presets: List<PresetUi?> = List(LayoutConfig.PRESET_SLOTS) { null },
    val firmware: String = "",
    val chipVersion: String = "",
    val firmwareUpdate: FirmwareUi = FirmwareUi(),
) {
    val connected: Boolean get() = link is LinkState.Connected
    val ready: Boolean get() = connected && chipReady
}

/** What the firmware update dialog shows. */
data class FirmwareUi(
    /** Version running on the XIAO; empty when unknown. */
    val installed: String = "",
    val connected: Boolean = false,
    /** The XIAO is connected and its firmware can receive updates from the app. */
    val supported: Boolean = false,
    /** Version built into this app, or null when the app was built without firmware. */
    val bundledVersion: String? = null,
    /** The firmware built into the app is newer than the one on the XIAO. */
    val updateAvailable: Boolean = false,
    val fileName: String? = null,
    /** Set when the picked file passed the checks. */
    val fileVersion: String? = null,
    val fileSizeKb: Int = 0,
    val fileProblem: FirmwareProblem? = null,
    val update: UpdateState = UpdateState.Idle,
)

data class PresetUi(
    val slot: Int,
    val name: String,
    val frequencyText: String,
    val freqKhz: Int,
    val levelDbuv: Float?,
    val selected: Boolean,
)

/** What the user can do on the screen. Implemented by [RadioViewModel]. */
interface RadioActions {
    fun tune(khz: Int)
    fun step(up: Boolean)
    fun seek(up: Boolean)
    fun selectPreset(slot: Int)
    fun savePreset(slot: Int)
    fun clearPreset(slot: Int)
    fun scan()
    fun stopScan()
    fun setMute(on: Boolean)
    fun setMono(on: Boolean)
    fun setVolume(db: Int)
    fun reconnect()

    /** Reads and checks a firmware file the user picked. */
    fun checkFirmwareFile(uri: Uri)

    /** Installs the firmware built into the app ([fromApp]) or the picked file. */
    fun installFirmware(fromApp: Boolean)
    fun cancelFirmwareUpdate()

    /** The firmware dialog closed: forget the picked file and the last result. */
    fun closeFirmware()
}

/** Does nothing. Used by previews. */
object NoRadioActions : RadioActions {
    override fun tune(khz: Int) = Unit
    override fun step(up: Boolean) = Unit
    override fun seek(up: Boolean) = Unit
    override fun selectPreset(slot: Int) = Unit
    override fun savePreset(slot: Int) = Unit
    override fun clearPreset(slot: Int) = Unit
    override fun scan() = Unit
    override fun stopScan() = Unit
    override fun setMute(on: Boolean) = Unit
    override fun setMono(on: Boolean) = Unit
    override fun setVolume(db: Int) = Unit
    override fun reconnect() = Unit
    override fun checkFirmwareFile(uri: Uri) = Unit
    override fun installFirmware(fromApp: Boolean) = Unit
    override fun cancelFirmwareUpdate() = Unit
    override fun closeFirmware() = Unit
}
