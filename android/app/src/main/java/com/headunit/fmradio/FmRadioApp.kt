package com.headunit.fmradio

import android.app.Application
import com.headunit.fmradio.data.PresetStore
import com.headunit.fmradio.data.RadioRepository
import com.headunit.fmradio.data.firmware.FirmwareManager
import com.headunit.fmradio.data.logo.StationLogos
import com.headunit.fmradio.data.update.UpdateManager
import com.headunit.fmradio.source.AndroidHeadUnit
import com.headunit.fmradio.source.AuxSwitcher
import com.headunit.fmradio.source.PrefsAuxSettingsStore
import com.headunit.fmradio.ui.LayoutConfig
import com.headunit.fmradio.usb.LinkState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Holds app-wide objects, so the USB connection and a running firmware update survive screen changes. */
class FmRadioApp : Application() {
    val repository: RadioRepository by lazy { RadioRepository(this) }
    val presets: PresetStore by lazy { PresetStore(this, LayoutConfig.PRESET_SLOTS) }
    val logos: StationLogos by lazy { StationLogos(this, presets) }
    val firmware: FirmwareManager by lazy { FirmwareManager(this, repository) }
    val updates: UpdateManager by lazy { UpdateManager(this, firmware) }
    val aux: AuxSwitcher by lazy {
        AuxSwitcher(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            headUnit = AndroidHeadUnit(this),
            store = PrefsAuxSettingsStore(this),
            // Don't cover the "allow USB access" dialog with the AUX app.
            holdOff = { repository.state.value.link is LinkState.WaitingForPermission },
        )
    }
}
