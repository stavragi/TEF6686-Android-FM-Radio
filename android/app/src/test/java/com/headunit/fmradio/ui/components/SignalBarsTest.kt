package com.headunit.fmradio.ui.components

import com.headunit.fmradio.data.SignalReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SignalBarsTest {
    private fun reading(level: Float, noise: Float?, multipath: Float?) =
        SignalReading(levelDbuv = level, noisePct = noise, multipathPct = multipath)

    @Test
    fun noReadingShowsNoBars() {
        assertEquals(0, signalBarCount(null))
        assertNull(signalLimit(null))
    }

    @Test
    fun strongAndCleanShowsFullBars() {
        val s = reading(65f, 2f, 3f)
        assertEquals(5, signalBarCount(s))
        assertNull(signalLimit(s))
    }

    @Test
    fun echoesHoldBackAStrongStation() {
        val s = reading(65f, 3f, 18f)
        assertEquals(2, signalBarCount(s))
        assertEquals(SignalLimit.Multipath, signalLimit(s))
    }

    @Test
    fun noiseHoldsBackAStrongStation() {
        val s = reading(62f, 22f, 3f)
        assertEquals(1, signalBarCount(s))
        assertEquals(SignalLimit.Noise, signalLimit(s))
    }

    @Test
    fun weakButCleanIsLimitedByLevel() {
        val s = reading(33f, 4f, 2f)
        assertEquals(2, signalBarCount(s))
        assertEquals(SignalLimit.Level, signalLimit(s))
    }

    @Test
    fun aWeakSignalIsBlamedWhenNoiseTies() {
        val s = reading(35f, 18f, 2f)
        assertEquals(2, signalBarCount(s))
        assertEquals(SignalLimit.Level, signalLimit(s))
    }

    @Test
    fun levelAloneWhenTheFirmwareSendsNoQuality() {
        val s = reading(45f, null, null)
        assertEquals(3, signalBarCount(s))
        assertEquals(SignalLimit.Level, signalLimit(s))
    }

    @Test
    fun veryNoisyShowsNoBars() {
        assertEquals(0, signalBarCount(reading(70f, 45f, 2f)))
    }
}
