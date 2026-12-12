package com.headunit.fmradio.protocol

import org.junit.Assert.assertEquals
import org.junit.Test

class RadioCommandTest {
    @Test
    fun soundProcessingLines() {
        assertEquals("DSP 1", RadioCommand.SoundProcessing(true).line)
        assertEquals("DSP 0", RadioCommand.SoundProcessing(false).line)
    }
}
