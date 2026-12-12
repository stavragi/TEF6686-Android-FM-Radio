package com.headunit.fmradio.data.firmware

/** Builds small fake firmware files with the same header and tag as real XIAO firmware. */
object TestFirmware {
    fun bytes(
        version: String = "0.3.0",
        board: String = FirmwareImage.BOARD,
        size: Int = 10_000,
        chipId: Int = 9,
        appDesc: Boolean = true,
        tag: Boolean = true,
    ): ByteArray {
        val b = ByteArray(size) { (it * 31 + 7).toByte() }
        b[0] = 0xE9.toByte()
        b[12] = chipId.toByte()
        b[13] = 0
        if (appDesc) {
            byteArrayOf(0x32, 0x54, 0xCD.toByte(), 0xAB.toByte()).copyInto(b, 32)
        } else {
            b[32] = 0x50 // bootloader description, as in the "merged" file
        }
        if (tag) {
            val text = "FMBRIDGE-FW;board=$board;version=$version;proto=2;".toByteArray(Charsets.US_ASCII)
            (text + 0).copyInto(b, 1000)
        }
        return b
    }

    fun image(version: String = "0.3.0", size: Int = 10_000): FirmwareImage =
        (FirmwareImage.check(bytes(version = version, size = size)) as FirmwareCheck.Valid).image
}
