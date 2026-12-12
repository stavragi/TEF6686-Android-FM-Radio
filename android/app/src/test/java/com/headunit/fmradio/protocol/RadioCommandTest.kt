package com.headunit.fmradio.protocol

import org.junit.Assert.assertEquals
import org.junit.Test

class RadioCommandTest {
    @Test
    fun soundProcessingLines() {
        assertEquals("DSP 1", RadioCommand.SoundProcessing(true).line)
        assertEquals("DSP 0", RadioCommand.SoundProcessing(false).line)
    }

    @Test
    fun patchLines() {
        assertEquals("PATCH 0", RadioCommand.Patch(0).line)
        assertEquals("PATCH 1", RadioCommand.Patch(1).line)
        assertEquals("PATCH 205", RadioCommand.Patch(205).line)
    }
}
