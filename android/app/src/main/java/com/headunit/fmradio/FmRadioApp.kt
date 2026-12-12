package com.headunit.fmradio

import android.app.Application
import com.headunit.fmradio.data.PresetStore
import com.headunit.fmradio.data.RadioRepository
import com.headunit.fmradio.data.firmware.FirmwareManager
import com.headunit.fmradio.ui.LayoutConfig

/** Holds app-wide objects, so the USB connection and a running firmware update survive screen changes. */
class FmRadioApp : Application() {
    val repository: RadioRepository by lazy { RadioRepository(this) }
    val presets: PresetStore by lazy { PresetStore(this, LayoutConfig.PRESET_SLOTS) }
    val firmware: FirmwareManager by lazy { FirmwareManager(this, repository) }
}
