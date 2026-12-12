package com.headunit.fmradio.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SignalReadingTest {
    @Test
    fun nothingToAverage() {
        assertNull(SignalReading.average(emptyList()))
    }

    @Test
    fun averagesEachValue() {
        val avg = SignalReading.average(
            listOf(
                SignalReading(50f, noisePct = 4f, multipathPct = 10f, offsetKhz = -1f, bandwidthKhz = 200f),
                SignalReading(60f, noisePct = 8f, multipathPct = 30f, offsetKhz = 1f, bandwidthKhz = 300f),
            ),
        )!!
        assertEquals(55f, avg.levelDbuv, 0.01f)
        assertEquals(6f, avg.noisePct!!, 0.01f)
        assertEquals(20f, avg.multipathPct!!, 0.01f)
        assertEquals(0f, avg.offsetKhz!!, 0.01f)
        assertEquals(250f, avg.bandwidthKhz!!, 0.01f)
    }

    @Test
    fun missingValuesAreLeftOut() {
        val avg = SignalReading.average(
            listOf(SignalReading(40f, noisePct = 10f), SignalReading(50f)),
        )!!
        assertEquals(45f, avg.levelDbuv, 0.01f)
        assertEquals(10f, avg.noisePct!!, 0.01f)
        assertNull(avg.multipathPct)
    }

    @Test
    fun theRadioStateAveragesItsReadings() {
        val state = RadioState(signalReadings = listOf(SignalReading(30f), SignalReading(40f)))
        assertEquals(35f, state.signal!!.levelDbuv, 0.01f)
        assertNull(RadioState().signal)
    }
}
