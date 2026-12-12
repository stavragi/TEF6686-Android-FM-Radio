package com.headunit.fmradio.ui

import android.net.Uri
import com.headunit.fmradio.data.Band
import com.headunit.fmradio.data.RadioActivity
import com.headunit.fmradio.data.SignalReading
import com.headunit.fmradio.data.firmware.FirmwareProblem
import com.headunit.fmradio.data.firmware.UpdateState
import com.headunit.fmradio.data.update.AppInstallState
import com.headunit.fmradio.data.update.CheckState
import com.headunit.fmradio.data.update.FirmwareDownloadState
import com.headunit.fmradio.source.AuxApp
import com.headunit.fmradio.source.AuxChoice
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
    /** Averaged over the last few seconds; null right after tuning. */
    val signal: SignalReading? = null,
    val activity: RadioActivity = RadioActivity.Idle,
    val mute: Boolean = false,
    val mono: Boolean = false,
    /** Tuner sound processing; null hides the switch (firmware older than 0.3.0). */
    val dsp: Boolean? = null,
    /** NXP patch setting (0 off, 1 on with firmware 0.3.2-0.3.4, 102 or 205); null hides it (firmware older than 0.3.2). */
    val patchMode: Int? = null,
    /** Offer forcing patch 102 or 205 (firmware 0.3.5 and newer). */
    val patchForcing: Boolean = false,
    val volumeDb: Int = 0,
    /** Always [LayoutConfig.PRESET_SLOTS] long; null means an empty slot. */
    val presets: List<PresetUi?> = List(LayoutConfig.PRESET_SLOTS) { null },
    val firmware: String = "",
    val chipVersion: String = "",
    val firmwareUpdate: FirmwareUi = FirmwareUi(),
    val updates: UpdatesUi = UpdatesUi(),
    /** Logo of the station playing (its preset's), as a file path; null when none. */
    val logoPath: String? = null,
    /** The logo search for a preset's logo dialog. */
    val logoSearch: LogoSearchUi = LogoSearchUi(),
    val aux: AuxUi = AuxUi(),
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
    /** Newest firmware on GitHub; null until updates.json was read. */
    val onlineVersion: String? = null,
    /** The firmware on GitHub is newer than the one on the XIAO. */
    val onlineNewer: Boolean = false,
    val onlineCheck: CheckState = CheckState.Idle,
    val onlineDownload: FirmwareDownloadState = FirmwareDownloadState.Idle,
)

/** App and firmware updates from GitHub, shown in Radio options. */
data class UpdatesUi(
    val check: CheckState = CheckState.Idle,
    /** Newest app version on GitHub; null until updates.json was read. */
    val appVersion: String? = null,
    val appAvailable: Boolean = false,
    val app: AppInstallState = AppInstallState.Idle,
    /** Newest firmware on GitHub. */
    val firmwareVersion: String? = null,
    /** Newer than the firmware on the connected XIAO. */
    val firmwareAvailable: Boolean = false,
)

/** Switching the head unit to its AUX input (see AuxSwitcher). */
data class AuxUi(
    val autoSwitch: Boolean = false,
    /** Name of the head unit's AUX app, or null when none is chosen. */
    val appName: String? = null,
    /** No AUX app was found by itself: ask which one it is. */
    val askForApp: Boolean = false,
    /** Allowed to "display over other apps", so the AUX app opens out of sight. */
    val hidesAuxScreen: Boolean = false,
    /** Android stopped the radio from coming back from the AUX app, and that isn't fixed yet. */
    val blocked: Boolean = false,
    /** Explain [blocked] in a dialog. */
    val explainBlocked: Boolean = false,
    /** Apps for the "which app" list; null while loading. */
    val choices: List<AuxChoice>? = null,
)

data class PresetUi(
    val slot: Int,
    val name: String,
    val frequencyText: String,
    val freqKhz: Int,
    val selected: Boolean,
    /** Logo file path, or null. */
    val logoPath: String? = null,
)

/** One logo offered in the logo dialog. */
data class LogoCandidateUi(val path: String, val source: String, val stationName: String)

data class LogoSearchUi(
    /** The preset slot the search is for; -1 when none ran. */
    val slot: Int = -1,
    /** The name searched for. */
    val query: String = "",
    val searching: Boolean = false,
    val candidates: List<LogoCandidateUi> = emptyList(),
    val failed: Boolean = false,
    val fileRejected: Boolean = false,
    /** The generic logo (frequency badge) to offer, as a file path. */
    val badgePath: String? = null,
)

/** What the user can do on the screen. Implemented by [RadioViewModel]. */
interface RadioActions {
    fun tune(khz: Int)
    fun step(up: Boolean)
    fun seek(up: Boolean)
    fun selectPreset(slot: Int)
    fun savePreset(slot: Int)
    fun clearPreset(slot: Int)

    /** Changes the name on a saved preset; empty shows the frequency. */
    fun renamePreset(slot: Int, name: String)
    fun scan()
    fun stopScan()
    fun setMute(on: Boolean)
    fun setMono(on: Boolean)
    fun setSoundProcessing(on: Boolean)
    fun setPatch(mode: Int)
    fun setVolume(db: Int)
    fun reconnect()

    /** Reads and checks a firmware file the user picked. */
    fun checkFirmwareFile(uri: Uri)

    /** Installs the firmware built into the app ([fromApp]) or the picked file. */
    fun installFirmware(fromApp: Boolean)
    fun cancelFirmwareUpdate()

    /** The firmware dialog closed: forget the picked file and the last result. */
    fun closeFirmware()

    /** Switch the head unit to AUX each time the radio comes to the front. */
    fun setAuxAutoSwitch(on: Boolean)

    /** Fills [AuxUi.choices]. */
    fun loadAuxApps()

    /** The user picked the head unit's AUX app, or none. */
    fun chooseAuxApp(app: AuxApp?)

    /** The "which app" list closed without a choice. */
    fun auxChooserClosed()
    fun switchToAuxNow()

    /** Opens Android's "display over other apps" setting, so the radio can come back from the AUX app. */
    fun allowComingBack()
    fun dismissAuxExplanation()

    /** Call before opening a screen of the app's own (file picker), so coming back doesn't switch to AUX again. */
    fun skipAuxOnNextReturn()

    /** Reads updates.json on GitHub; [force] ignores a recent result. */
    fun checkForUpdates(force: Boolean)

    /** Downloads the newer app and starts Android's installer. */
    fun installAppUpdate()

    /** Opens Android's "Install unknown apps" page for this app. */
    fun allowAppInstalls()

    /** Downloads the firmware from GitHub into the firmware dialog. */
    fun downloadFirmwareUpdate()

    /** Looks for logos for the preset in [slot] (all sources), by its name or by [typedName]. */
    fun findLogos(slot: Int, typedName: String? = null)
    /** Uses candidate [index] of the last search. */
    fun useLogo(slot: Int, index: Int)
    fun useLogoFile(slot: Int, uri: Uri)
    /** Uses the generic logo, a badge with the preset's frequency. */
    fun useBadgeLogo(slot: Int)
    fun removeLogo(slot: Int)
    fun closeLogos()
}

/** Does nothing. Used by previews. */
object NoRadioActions : RadioActions {
    override fun tune(khz: Int) = Unit
    override fun step(up: Boolean) = Unit
    override fun seek(up: Boolean) = Unit
    override fun selectPreset(slot: Int) = Unit
    override fun savePreset(slot: Int) = Unit
    override fun clearPreset(slot: Int) = Unit
    override fun renamePreset(slot: Int, name: String) = Unit
    override fun scan() = Unit
    override fun stopScan() = Unit
    override fun setMute(on: Boolean) = Unit
    override fun setMono(on: Boolean) = Unit
    override fun setSoundProcessing(on: Boolean) = Unit
    override fun setPatch(mode: Int) = Unit
    override fun setVolume(db: Int) = Unit
    override fun reconnect() = Unit
    override fun checkFirmwareFile(uri: Uri) = Unit
    override fun installFirmware(fromApp: Boolean) = Unit
    override fun cancelFirmwareUpdate() = Unit
    override fun closeFirmware() = Unit
    override fun setAuxAutoSwitch(on: Boolean) = Unit
    override fun loadAuxApps() = Unit
    override fun chooseAuxApp(app: AuxApp?) = Unit
    override fun auxChooserClosed() = Unit
    override fun switchToAuxNow() = Unit
    override fun allowComingBack() = Unit
    override fun dismissAuxExplanation() = Unit
    override fun skipAuxOnNextReturn() = Unit
    override fun checkForUpdates(force: Boolean) = Unit
    override fun installAppUpdate() = Unit
    override fun allowAppInstalls() = Unit
    override fun downloadFirmwareUpdate() = Unit
    override fun findLogos(slot: Int, typedName: String?) = Unit
    override fun useLogo(slot: Int, index: Int) = Unit
    override fun useLogoFile(slot: Int, uri: Uri) = Unit
    override fun useBadgeLogo(slot: Int) = Unit
    override fun removeLogo(slot: Int) = Unit
    override fun closeLogos() = Unit
}
