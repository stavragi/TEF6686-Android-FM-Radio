package com.headunit.fmradio.data

import com.headunit.fmradio.usb.LinkState

data class Band(
    val minKhz: Int = 87_500,
    val maxKhz: Int = 108_000,
    val stepKhz: Int = 100,
)

enum class RadioActivity { Idle, Seeking, Scanning }

/** Everything the app knows about the radio, built from the XIAO's events. */
data class RadioState(
    val link: LinkState = LinkState.NoDevice,
    val chipReady: Boolean = false,
    val chipMessage: String = "",
    val firmware: String = "",
    /** Protocol version of the XIAO firmware; 2 or newer can be updated from the app. */
    val protocol: Int = 0,
    val chipVersion: String = "",
    val band: Band = Band(),
    val freqKhz: Int = 99_500,
    /** Latest readings on the tuned frequency, newest last, at most [SignalReading.AVERAGE_OF]. */
    val signalReadings: List<SignalReading> = emptyList(),
    val stereo: Boolean = false,
    val mute: Boolean = false,
    val mono: Boolean = false,
    /** Tuner sound processing; null when the firmware can't switch it. */
    val dsp: Boolean? = null,
    /** NXP patch setting (0 off, 1 on with firmware 0.3.2-0.3.4, 102 or 205); null when the firmware can't switch it. */
    val patchMode: Int? = null,
    /** The firmware can force patch 102 or 205. */
    val patchForcing: Boolean = false,
    val volumeDb: Int = 0,
    val pi: String = "",
    val ps: String = "",
    val radioText: String = "",
    val pty: Int = 0,
    val activity: RadioActivity = RadioActivity.Idle,
) {
    /** The signal averaged over the last few seconds; null right after tuning. */
    val signal: SignalReading? get() = SignalReading.average(signalReadings)
}

/** Short messages for the user, shown as pop-ups. */
sealed interface UserMessage {
    data object NotConnected : UserMessage

    data class Rejected(val reason: String) : UserMessage
}
