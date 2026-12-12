package com.headunit.fmradio.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.headunit.fmradio.FmRadioApp
import com.headunit.fmradio.data.Preset
import com.headunit.fmradio.data.PresetStore
import com.headunit.fmradio.data.RadioRepository
import com.headunit.fmradio.data.RadioState
import com.headunit.fmradio.data.UserMessage
import com.headunit.fmradio.data.firmware.FirmwareImage
import com.headunit.fmradio.data.firmware.FirmwareManager
import com.headunit.fmradio.data.firmware.FirmwareState
import com.headunit.fmradio.data.logo.LogoSearchState
import com.headunit.fmradio.data.logo.StationLogos
import com.headunit.fmradio.data.update.UpdateManager
import com.headunit.fmradio.data.update.UpdatesState
import com.headunit.fmradio.source.AuxApp
import com.headunit.fmradio.source.AuxChoice
import com.headunit.fmradio.source.AuxSettings
import com.headunit.fmradio.source.AuxSwitcher
import com.headunit.fmradio.usb.LinkState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class RadioViewModel(
    private val repository: RadioRepository,
    private val presetStore: PresetStore,
    private val firmware: FirmwareManager,
    private val aux: AuxSwitcher,
    private val updates: UpdateManager,
    private val logos: StationLogos,
) : ViewModel(), RadioActions {

    private val auxChoices = MutableStateFlow<List<AuxChoice>?>(null)
    private val auxUi = combine(aux.settings, aux.overlayAllowed, auxChoices, ::toAuxUi)

    val uiState: StateFlow<RadioUiState> =
        combine(repository.state, presetStore.presets, firmware.state, auxUi, combine(updates.state, logos.search, ::Pair)) {
            radio, presets, fw, aux, (upd, logo) -> toUiState(radio, presets, fw, aux, upd, logo, logos::file)
        }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = toUiState(
                    repository.state.value,
                    presetStore.presets.value,
                    firmware.state.value,
                    toAuxUi(aux.settings.value, aux.overlayAllowed.value, auxChoices.value),
                    updates.state.value,
                    logos.search.value,
                    logos::file,
                ),
            )

    val messages: SharedFlow<UserMessage> = repository.messages

    override fun tune(khz: Int) = repository.tune(khz)

    override fun step(up: Boolean) = repository.step(up)

    override fun seek(up: Boolean) = repository.seek(up)

    override fun selectPreset(slot: Int) {
        presetStore.presets.value.getOrNull(slot)?.let { repository.tune(it.freqKhz) }
    }

    override fun savePreset(slot: Int) {
        val radio = repository.state.value
        val old = presetStore.presets.value.getOrNull(slot)
        // Saving the same station again keeps its logo (and doesn't search again).
        val keepLogo = old?.takeIf { it.freqKhz == radio.freqKhz && it.logo.isNotEmpty() }?.logo.orEmpty()
        val preset = Preset(freqKhz = radio.freqKhz, name = radio.ps.trim(), pi = radio.pi, logo = keepLogo)
        presetStore.save(slot, preset)
        if (keepLogo.isEmpty()) logos.autoFind(slot, preset)
    }

    override fun clearPreset(slot: Int) = presetStore.clear(slot)

    override fun renamePreset(slot: Int, name: String) =
        presetStore.rename(slot, name.trim().take(LayoutConfig.PRESET_NAME_MAX_LENGTH))

    override fun scan() = repository.scan()

    override fun stopScan() = repository.stop()

    override fun setMute(on: Boolean) = repository.setMute(on)

    override fun setMono(on: Boolean) = repository.setMono(on)

    override fun setSoundProcessing(on: Boolean) = repository.setSoundProcessing(on)

    override fun setPatch(mode: Int) = repository.setPatch(mode)

    override fun setVolume(db: Int) = repository.setVolume(db)

    override fun reconnect() = repository.connect()

    override fun checkFirmwareFile(uri: Uri) = firmware.checkFile(uri)

    override fun installFirmware(fromApp: Boolean) = firmware.install(fromApp)

    override fun cancelFirmwareUpdate() = firmware.cancel()

    override fun closeFirmware() {
        firmware.dismiss()
        updates.firmwareDialogClosed()
    }

    override fun setAuxAutoSwitch(on: Boolean) = aux.setAutoSwitch(on)

    override fun loadAuxApps() {
        viewModelScope.launch {
            auxChoices.value = withContext(Dispatchers.IO) { aux.choices() }
        }
    }

    override fun chooseAuxApp(app: AuxApp?) = aux.chooseApp(app)

    override fun auxChooserClosed() = aux.chooserClosed()

    override fun switchToAuxNow() = aux.switchNow()

    override fun allowComingBack() = aux.openOverlaySettings()

    override fun dismissAuxExplanation() = aux.dismissExplanation()

    override fun skipAuxOnNextReturn() = aux.skipNextReturn()

    override fun checkForUpdates(force: Boolean) = updates.check(force)

    override fun installAppUpdate() {
        // Android's confirm screen covers the radio; coming back shouldn't switch to AUX.
        aux.skipNextReturn()
        updates.installApp()
    }

    override fun allowAppInstalls() {
        aux.skipNextReturn()
        updates.openInstallPermission()
    }

    override fun downloadFirmwareUpdate() = updates.downloadFirmware()

    override fun findLogos(slot: Int, typedName: String?) = logos.find(slot, typedName)

    override fun useLogo(slot: Int, index: Int) {
        logos.search.value.candidates.getOrNull(index)?.let { logos.use(slot, it) }
    }

    override fun useLogoFile(slot: Int, uri: Uri) = logos.useFile(slot, uri)

    override fun useBadgeLogo(slot: Int) = logos.useBadge(slot)

    override fun removeLogo(slot: Int) = logos.remove(slot)

    override fun closeLogos() = logos.closeSearch()

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as FmRadioApp
                RadioViewModel(app.repository, app.presets, app.firmware, app.aux, app.updates, app.logos)
            }
        }
    }
}

/** First protocol version that accepts firmware updates (FWBEGIN...). */
private const val PROTOCOL_FIRMWARE_UPDATE = 2

private fun toAuxUi(aux: AuxSettings, overlayAllowed: Boolean, choices: List<AuxChoice>?) = AuxUi(
    autoSwitch = aux.autoSwitch && aux.app != null,
    appName = aux.app?.label,
    askForApp = aux.app == null && !aux.appAsked,
    hidesAuxScreen = overlayAllowed,
    blocked = aux.returnBlocked,
    explainBlocked = aux.explainBlocked,
    choices = choices,
)

private fun toUiState(
    radio: RadioState,
    presets: List<Preset?>,
    fw: FirmwareState,
    aux: AuxUi,
    upd: UpdatesState,
    logo: LogoSearchState,
    logoFile: (String) -> File?,
): RadioUiState = RadioUiState(
    link = radio.link,
    chipReady = radio.chipReady,
    chipMessage = radio.chipMessage,
    freqKhz = radio.freqKhz,
    band = radio.band,
    stationName = radio.ps.trim(),
    radioText = radio.radioText.trim(),
    stereo = radio.stereo,
    hasRds = radio.pi.isNotEmpty() || radio.ps.isNotBlank(),
    signal = radio.signal,
    activity = radio.activity,
    mute = radio.mute,
    mono = radio.mono,
    dsp = radio.dsp,
    patchMode = radio.patchMode,
    patchForcing = radio.patchForcing,
    volumeDb = radio.volumeDb,
    presets = presets.mapIndexed { slot, preset ->
        preset?.let {
            PresetUi(
                slot = slot,
                name = it.name,
                frequencyText = Format.mhz(it.freqKhz),
                freqKhz = it.freqKhz,
                selected = it.freqKhz == radio.freqKhz,
                logoPath = logoFile(it.logo)?.path,
            )
        }
    },
    firmware = radio.firmware,
    chipVersion = radio.chipVersion,
    firmwareUpdate = toFirmwareUi(radio, fw, upd),
    aux = aux,
    updates = toUpdatesUi(radio, upd),
    logoPath = presets.firstOrNull { it != null && it.freqKhz == radio.freqKhz && it.logo.isNotEmpty() }
        ?.let { logoFile(it.logo)?.path },
    logoSearch = LogoSearchUi(
        slot = logo.slot,
        query = logo.query,
        searching = logo.searching,
        candidates = logo.candidates.map { LogoCandidateUi(it.file.path, it.source.label, it.stationName) },
        failed = logo.failed,
        fileRejected = logo.fileRejected,
        badgePath = logo.badge?.path,
    ),
)

private fun toFirmwareUi(radio: RadioState, fw: FirmwareState, upd: UpdatesState): FirmwareUi {
    val connected = radio.link is LinkState.Connected
    val supported = connected && radio.protocol >= PROTOCOL_FIRMWARE_UPDATE
    val bundled = fw.bundled?.version
    return FirmwareUi(
        installed = radio.firmware,
        connected = connected,
        supported = supported,
        bundledVersion = bundled,
        updateAvailable = supported && bundled != null && radio.firmware.isNotEmpty() &&
            FirmwareImage.compareVersions(bundled, radio.firmware) > 0,
        fileName = fw.fileName,
        fileVersion = fw.file?.version,
        fileSizeKb = (fw.file?.size ?: 0) / 1024,
        fileProblem = fw.fileProblem,
        update = fw.update,
        onlineVersion = upd.manifest?.firmware?.version,
        onlineNewer = firmwareNewer(radio, upd),
        onlineCheck = upd.check,
        onlineDownload = upd.firmware,
    )
}

private fun firmwareNewer(radio: RadioState, upd: UpdatesState): Boolean {
    val online = upd.manifest?.firmware?.version ?: return false
    return radio.firmware.isNotEmpty() && FirmwareImage.compareVersions(online, radio.firmware) > 0
}

private fun toUpdatesUi(radio: RadioState, upd: UpdatesState) = UpdatesUi(
    check = upd.check,
    appVersion = upd.manifest?.app?.version,
    appAvailable = upd.appAvailable,
    app = upd.app,
    firmwareVersion = upd.manifest?.firmware?.version,
    firmwareAvailable = firmwareNewer(radio, upd),
)
