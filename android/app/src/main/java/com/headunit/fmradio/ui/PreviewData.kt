package com.headunit.fmradio.ui

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.app.ActivityOptionsCompat
import com.headunit.fmradio.data.SignalReading
import com.headunit.fmradio.data.firmware.FirmwareProblem
import com.headunit.fmradio.data.firmware.UpdateFailure
import com.headunit.fmradio.data.firmware.UpdateState
import com.headunit.fmradio.source.AuxApp
import com.headunit.fmradio.source.AuxChoice
import com.headunit.fmradio.usb.LinkState

/** Sample screen states for Android Studio previews, so the layout can be tuned without hardware. */
object PreviewData {
    private val samplePresets: List<PresetUi?> = listOf(
        PresetUi(0, "City FM", "101.8", 101_800, selected = true),
        PresetUi(1, "Rock 104", "104.4", 104_400, selected = false),
        PresetUi(2, "News 98", "98.4", 98_400, selected = false),
        PresetUi(3, "Jazz FM", "102.9", 102_900, selected = false),
        PresetUi(4, "Sport 94", "94.6", 94_600, selected = false),
        PresetUi(5, "Classic", "91.2", 91_200, selected = false),
        PresetUi(6, "", "89.0", 89_000, selected = false),
        PresetUi(7, "Dance", "106.2", 106_200, selected = false),
    ).let { it + List(LayoutConfig.PRESET_SLOTS - it.size) { null } }

    /** Firmware dialog: an update is built into the app, and the user picked the wrong file. */
    val firmwareChoose = FirmwareUi(
        installed = "0.2.0",
        connected = true,
        supported = true,
        bundledVersion = "0.3.0",
        updateAvailable = true,
        fileName = "xiao_fm_bridge.ino.merged.bin",
        fileProblem = FirmwareProblem.NotAppImage,
    )

    val firmwareSending = firmwareChoose.copy(update = UpdateState.Sending(sentBytes = 151_000, totalBytes = 336_144))

    val firmwareRolledBack = firmwareChoose.copy(update = UpdateState.Failed(UpdateFailure.RolledBack, "0.2.0"))

    /** AUX app chooser on a head unit where nothing was recognised by itself. */
    val auxChoosing = AuxUi(
        askForApp = true,
        choices = listOf(
            AuxChoice(AuxApp("com.example.av", "com.example.av.AvInActivity", "AV IN"), looksLikeAux = true),
            AuxChoice(AuxApp("com.example.media", "com.example.media.Main", "Music"), looksLikeAux = false),
            AuxChoice(AuxApp("com.example.video", "com.example.video.Main", "Video"), looksLikeAux = false),
        ),
    )

    val playing = RadioUiState(
        link = LinkState.Connected("XIAO ESP32-S3"),
        chipReady = true,
        freqKhz = 101_800,
        stationName = "City FM",
        radioText = "Artist name - song title",
        stereo = true,
        hasRds = true,
        // Strong but echoing: 3 bars, held back by multipath.
        signal = SignalReading(levelDbuv = 58f, noisePct = 6f, multipathPct = 14f, offsetKhz = 0.4f, bandwidthKhz = 236f),
        presets = samplePresets,
        firmware = "0.2.0",
        chipVersion = "0102/0205",
        firmwareUpdate = firmwareChoose.copy(fileName = null, fileProblem = null),
        aux = AuxUi(autoSwitch = true, appName = "AUX"),
    )

    val disconnected = RadioUiState(
        link = LinkState.NoDevice,
        presets = samplePresets.map { it?.copy(selected = false) },
    )

    /** Lets previews of screens that open a file picker render without an Activity. */
    @Composable
    fun WithActivityResults(content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides NoActivityResults, content = content)
    }

    private object NoActivityResults : ActivityResultRegistryOwner {
        override val activityResultRegistry: ActivityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) = Unit
        }
    }
}
