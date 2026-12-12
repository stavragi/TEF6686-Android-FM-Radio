package com.headunit.fmradio.data

/**
 * One quality reading from the tuner (a status event from the XIAO).
 *
 * [noisePct] is the TEF6686's ultrasonic noise (USN) and [multipathPct] its
 * wideband AM (WAM), both in %: lower is cleaner. Noise rises on weak signals and
 * with interference; multipath rises when echoes from buildings or hills arrive
 * along with the direct signal. These and the rest are null when the firmware
 * doesn't send them.
 */
data class SignalReading(
    val levelDbuv: Float,
    val noisePct: Float? = null,
    val multipathPct: Float? = null,
    val offsetKhz: Float? = null,
    val bandwidthKhz: Float? = null,
) {
    companion object {
        /** Status updates come every 0.5 s, so the meter shows the average of the last 3 s. */
        const val AVERAGE_OF = 6

        /** Each value averaged over [readings]; null when there are none. */
        fun average(readings: List<SignalReading>): SignalReading? {
            if (readings.isEmpty()) return null
            return SignalReading(
                levelDbuv = readings.map { it.levelDbuv }.average().toFloat(),
                noisePct = readings.mapNotNull { it.noisePct }.averageOrNull(),
                multipathPct = readings.mapNotNull { it.multipathPct }.averageOrNull(),
                offsetKhz = readings.mapNotNull { it.offsetKhz }.averageOrNull(),
                bandwidthKhz = readings.mapNotNull { it.bandwidthKhz }.averageOrNull(),
            )
        }

        private fun List<Float>.averageOrNull(): Float? = if (isEmpty()) null else average().toFloat()
    }
}
