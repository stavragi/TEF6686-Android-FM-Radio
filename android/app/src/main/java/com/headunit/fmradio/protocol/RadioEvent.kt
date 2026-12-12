package com.headunit.fmradio.protocol

import org.json.JSONException
import org.json.JSONObject

/** Events the XIAO sends to the app, one JSON object per line. See docs/usb-protocol.md. */
sealed interface RadioEvent {
    data class Chip(val ready: Boolean, val message: String) : RadioEvent

    data class Info(
        val firmware: String,
        val protocol: Int,
        val ready: Boolean,
        val chipHw: String,
        val chipSw: String,
        val minKhz: Int,
        val maxKhz: Int,
        val stepKhz: Int,
        val freqKhz: Int,
        val volumeDb: Int,
        val mute: Boolean,
        val mono: Boolean,
        /** Tuner sound processing; null when the firmware is older than 0.3.0. */
        val dsp: Boolean? = null,
        /** The NXP patch was loaded into the tuner chip. */
        val patch: Boolean = false,
        /** Patch setting: 0 off, 1 on (firmware 0.3.2-0.3.4), 102 or 205; null when the firmware is older than 0.3.2. */
        val patchMode: Int? = null,
        /** The firmware can force a patch version (0.3.5 and newer). */
        val patchForcing: Boolean = false,
        /** Version of the loaded patch (102 or 205), 0 when none or unknown. */
        val patchVersion: Int = 0,
    ) : RadioEvent

    data class Status(
        val freqKhz: Int,
        val levelDbuv: Float?,
        val stereo: Boolean,
        val mute: Boolean,
        val mono: Boolean,
        val volumeDb: Int,
        /** Ultrasonic noise (USN), %. */
        val noisePct: Float? = null,
        /** Wideband AM (WAM), a measure of multipath, %. */
        val multipathPct: Float? = null,
        val offsetKhz: Float? = null,
        val bandwidthKhz: Float? = null,
        val dsp: Boolean? = null,
    ) : RadioEvent

    data class Rds(
        val freqKhz: Int,
        val pi: String,
        val ps: String,
        val radioText: String,
        val pty: Int,
    ) : RadioEvent

    /** [state] is "start", "step" (now on [freqKhz] or freqKhz), "done", "cancelled" or "error". */
    data class Seek(val state: String, val freqKhz: Int?, val found: Boolean) : RadioEvent

    /** [state] is "start", "step" (now on [freqKhz] or freqKhz), "done", "cancelled" or "error". */
    data class Scan(val state: String, val count: Int, val freqKhz: Int? = null) : RadioEvent

    data class Station(val freqKhz: Int, val levelDbuv: Float) : RadioEvent

    /**
     * A command worked. Firmware updates add [next] (FWDATA: the byte offset the
     * XIAO expects next) and [chunk] (FWBEGIN: the largest chunk it accepts).
     */
    data class Ok(val command: String, val next: Int? = null, val chunk: Int? = null) : RadioEvent

    /** A command failed. [next] is set when a firmware update can continue from that offset. */
    data class Error(val command: String, val message: String, val next: Int? = null) : RadioEvent

    /** The XIAO has just started (power-up, reset or after a firmware update). */
    data class Boot(val firmware: String, val protocol: Int) : RadioEvent

    /** Firmware update news that isn't a reply: [state] is "aborted" or "confirmed". */
    data class Firmware(val state: String, val message: String) : RadioEvent

    data object Pong : RadioEvent
}

object RadioEventParser {
    /** Returns null for lines that aren't valid events, so firmware debug output is ignored. */
    fun parse(line: String): RadioEvent? {
        if (!line.startsWith("{")) return null
        val j = try {
            JSONObject(line)
        } catch (e: JSONException) {
            return null
        }
        return when (j.optString("t")) {
            "chip" -> RadioEvent.Chip(ready = j.optBoolean("ready"), message = j.optString("msg"))
            "info" -> RadioEvent.Info(
                firmware = j.optString("fw"),
                protocol = j.optInt("proto"),
                ready = j.optBoolean("ready"),
                chipHw = j.optString("hw"),
                chipSw = j.optString("sw"),
                minKhz = j.optInt("min", 87_500),
                maxKhz = j.optInt("max", 108_000),
                stepKhz = j.optInt("step", 100),
                freqKhz = j.optInt("freq"),
                volumeDb = j.optInt("vol"),
                mute = j.optBoolean("mute"),
                mono = j.optBoolean("mono"),
                dsp = j.optBooleanOrNull("dsp"),
                patch = j.optBoolean("patch"),
                patchMode = j.optIntOrNull("patch_mode") ?: j.optBooleanOrNull("patch_on")?.let { if (it) 1 else 0 },
                patchForcing = j.has("patch_mode"),
                patchVersion = j.optInt("patch_ver"),
            )
            "status" -> RadioEvent.Status(
                freqKhz = j.optInt("freq"),
                levelDbuv = j.optFloatOrNull("level"),
                stereo = j.optBoolean("stereo"),
                mute = j.optBoolean("mute"),
                mono = j.optBoolean("mono"),
                volumeDb = j.optInt("vol"),
                noisePct = j.optFloatOrNull("usn"),
                multipathPct = j.optFloatOrNull("wam"),
                offsetKhz = j.optFloatOrNull("offset"),
                bandwidthKhz = j.optFloatOrNull("bw"),
                dsp = j.optBooleanOrNull("dsp"),
            )
            "rds" -> RadioEvent.Rds(
                freqKhz = j.optInt("freq"),
                pi = j.optString("pi"),
                ps = j.optString("ps"),
                radioText = j.optString("rt"),
                pty = j.optInt("pty"),
            )
            "seek" -> RadioEvent.Seek(
                state = j.optString("state"),
                freqKhz = if (j.has("freq")) j.optInt("freq") else null,
                found = j.optBoolean("found"),
            )
            "scan" -> RadioEvent.Scan(
                state = j.optString("state"),
                count = j.optInt("count"),
                freqKhz = j.optIntOrNull("freq"),
            )
            "station" -> RadioEvent.Station(freqKhz = j.optInt("freq"), levelDbuv = j.optFloatOrNull("level") ?: 0f)
            "ok" -> RadioEvent.Ok(command = j.optString("cmd"), next = j.optIntOrNull("next"), chunk = j.optIntOrNull("chunk"))
            "err" -> RadioEvent.Error(command = j.optString("cmd"), message = j.optString("msg"), next = j.optIntOrNull("next"))
            "boot" -> RadioEvent.Boot(firmware = j.optString("fw"), protocol = j.optInt("proto"))
            "fw" -> RadioEvent.Firmware(state = j.optString("state"), message = j.optString("msg"))
            "pong" -> RadioEvent.Pong
            else -> null
        }
    }

    private fun JSONObject.optFloatOrNull(key: String): Float? =
        optDouble(key, Double.NaN).takeUnless { it.isNaN() }?.toFloat()

    private fun JSONObject.optIntOrNull(key: String): Int? = if (has(key)) optInt(key) else null

    private fun JSONObject.optBooleanOrNull(key: String): Boolean? = if (has(key)) optBoolean(key) else null
}
