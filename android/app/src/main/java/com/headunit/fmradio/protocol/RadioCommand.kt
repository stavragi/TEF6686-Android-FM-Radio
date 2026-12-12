package com.headunit.fmradio.protocol

/** Commands the app sends to the XIAO. See docs/usb-protocol.md. */
sealed interface RadioCommand {
    val line: String

    data object Info : RadioCommand {
        override val line: String = "INFO"
    }

    data object Status : RadioCommand {
        override val line: String = "STATUS"
    }

    data object Scan : RadioCommand {
        override val line: String = "SCAN"
    }

    data object Stop : RadioCommand {
        override val line: String = "STOP"
    }

    data class Tune(val khz: Int) : RadioCommand {
        override val line: String get() = "TUNE $khz"
    }

    data class Step(val up: Boolean) : RadioCommand {
        override val line: String get() = if (up) "STEP +" else "STEP -"
    }

    data class Seek(val up: Boolean) : RadioCommand {
        override val line: String get() = if (up) "SEEK +" else "SEEK -"
    }

    data class Volume(val db: Int) : RadioCommand {
        override val line: String get() = "VOL $db"
    }

    data class Mute(val on: Boolean) : RadioCommand {
        override val line: String get() = "MUTE ${if (on) 1 else 0}"
    }

    data class Mono(val on: Boolean) : RadioCommand {
        override val line: String get() = "MONO ${if (on) 1 else 0}"
    }

    /** Tuner sound processing (noise blanker, soft mute, high cut...) on or off. Firmware 0.3.0 and newer. */
    data class SoundProcessing(val on: Boolean) : RadioCommand {
        override val line: String get() = "DSP ${if (on) 1 else 0}"
    }

    /**
     * NXP patch setting (saved); the XIAO restarts the chip. 0 off, 1 automatic (0.3.2 and newer),
     * 102 or 205 forced (0.3.5 and newer).
     */
    data class Patch(val mode: Int) : RadioCommand {
        override val line: String get() = "PATCH $mode"
    }

    /** Starts a firmware update: file size in bytes and MD5 of the whole file (32 hex characters). */
    data class FwBegin(val size: Int, val md5: String) : RadioCommand {
        override val line: String get() = "FWBEGIN $size $md5"
    }

    /** One chunk of the firmware file, base64 encoded, starting at byte [offset]. */
    data class FwData(val offset: Int, val base64: String) : RadioCommand {
        override val line: String get() = "FWDATA $offset $base64"
    }

    /** All chunks sent: the XIAO checks the file, switches to it and restarts. */
    data object FwEnd : RadioCommand {
        override val line: String = "FWEND"
    }

    data object FwAbort : RadioCommand {
        override val line: String = "FWABORT"
    }
}
