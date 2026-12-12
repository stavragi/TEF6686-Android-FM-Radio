package com.headunit.fmradio.data.firmware

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class FirmwareImageTest {

    @Test
    fun acceptsFirmwareFromThisProject() {
        val bytes = TestFirmware.bytes(version = "0.3.0")
        val check = FirmwareImage.check(bytes)
        assertTrue(check is FirmwareCheck.Valid)
        val image = (check as FirmwareCheck.Valid).image
        assertEquals("0.3.0", image.version)
        assertEquals(FirmwareImage.BOARD, image.board)
        assertEquals(2, image.protocol)
        val md5 = MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        assertEquals(md5, image.md5)
    }

    @Test
    fun rejectsFilesThatArentThisFirmware() {
        assertProblem(FirmwareProblem.NotFirmware, ByteArray(100))
        assertProblem(FirmwareProblem.NotFirmware, TestFirmware.bytes().also { it[0] = 0 })
        assertProblem(FirmwareProblem.WrongChip, TestFirmware.bytes(chipId = 5))
        assertProblem(FirmwareProblem.NotAppImage, TestFirmware.bytes(appDesc = false))
        assertProblem(FirmwareProblem.NotThisProject, TestFirmware.bytes(tag = false))
        assertProblem(FirmwareProblem.WrongBoard, TestFirmware.bytes(board = "esp32dev"))
        assertProblem(FirmwareProblem.TooBig, TestFirmware.bytes(size = FirmwareImage.MAX_SIZE + 1))
    }

    @Test
    fun comparesVersionsNumberByNumber() {
        assertTrue(FirmwareImage.compareVersions("0.10.0", "0.9.9") > 0)
        assertTrue(FirmwareImage.compareVersions("0.2.0", "0.3.0") < 0)
        assertEquals(0, FirmwareImage.compareVersions("1.2", "1.2.0"))
    }

    private fun assertProblem(expected: FirmwareProblem, bytes: ByteArray) {
        assertEquals(FirmwareCheck.Invalid(expected), FirmwareImage.check(bytes))
    }
}
