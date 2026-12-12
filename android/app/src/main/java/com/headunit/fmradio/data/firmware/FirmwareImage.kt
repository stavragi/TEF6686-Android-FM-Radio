package com.headunit.fmradio.data.firmware

import java.security.MessageDigest

/** A XIAO firmware file that passed [check] and can be sent to the radio. */
class FirmwareImage private constructor(
    val bytes: ByteArray,
    val version: String,
    val board: String,
    val protocol: Int,
    /** MD5 of the whole file, 32 lowercase hex characters. */
    val md5: String,
) {
    val size: Int get() = bytes.size

    companion object {
        const val BOARD = "xiao_esp32s3"

        /** Size of one firmware slot on the XIAO (Arduino's default 8 MB partition table). */
        const val MAX_SIZE = 0x330000

        private const val MIN_SIZE = 4096
        private const val IMAGE_MAGIC = 0xE9
        private const val CHIP_ID_OFFSET = 12
        private const val CHIP_ID_ESP32_S3 = 9
        private const val APP_DESC_OFFSET = 32
        private const val APP_DESC_MAGIC = 0xABCD5432.toInt()

        /** Written into the firmware by fwupdate.cpp: "FMBRIDGE-FW;board=...;version=...;proto=...;" */
        private val TAG = "FMBRIDGE-FW;".toByteArray(Charsets.US_ASCII)
        private const val TAG_MAX_LENGTH = 200

        /** Checks that [bytes] is firmware from this project for the XIAO ESP32-S3. */
        fun check(bytes: ByteArray): FirmwareCheck {
            if (bytes.size < MIN_SIZE) return FirmwareCheck.Invalid(FirmwareProblem.NotFirmware)
            if (bytes.size > MAX_SIZE) return FirmwareCheck.Invalid(FirmwareProblem.TooBig)
            if (bytes[0].toInt() and 0xFF != IMAGE_MAGIC) return FirmwareCheck.Invalid(FirmwareProblem.NotFirmware)
            if (u16(bytes, CHIP_ID_OFFSET) != CHIP_ID_ESP32_S3) return FirmwareCheck.Invalid(FirmwareProblem.WrongChip)
            // The "merged" file starts with the bootloader instead of the app.
            if (u32(bytes, APP_DESC_OFFSET) != APP_DESC_MAGIC) return FirmwareCheck.Invalid(FirmwareProblem.NotAppImage)

            val tag = readTag(bytes) ?: return FirmwareCheck.Invalid(FirmwareProblem.NotThisProject)
            val version = tag["version"].orEmpty()
            if (version.isEmpty()) return FirmwareCheck.Invalid(FirmwareProblem.NotThisProject)
            val board = tag["board"].orEmpty()
            if (board != BOARD) return FirmwareCheck.Invalid(FirmwareProblem.WrongBoard)

            val image = FirmwareImage(
                bytes = bytes,
                version = version,
                board = board,
                protocol = tag["proto"]?.toIntOrNull() ?: 0,
                md5 = md5Hex(bytes),
            )
            return FirmwareCheck.Valid(image)
        }

        /** Compares "0.10.2" style versions number by number. Negative when [a] is older. */
        fun compareVersions(a: String, b: String): Int {
            val pa = a.split('.', '-')
            val pb = b.split('.', '-')
            for (i in 0 until maxOf(pa.size, pb.size)) {
                val x = pa.getOrElse(i) { "0" }
                val y = pb.getOrElse(i) { "0" }
                val nx = x.toIntOrNull()
                val ny = y.toIntOrNull()
                val c = if (nx != null && ny != null) nx.compareTo(ny) else x.compareTo(y)
                if (c != 0) return c
            }
            return 0
        }

        private fun readTag(bytes: ByteArray): Map<String, String>? {
            val start = indexOf(bytes, TAG)
            if (start < 0) return null
            val text = StringBuilder()
            var i = start + TAG.size
            while (i < bytes.size && bytes[i] != 0.toByte() && text.length < TAG_MAX_LENGTH) {
                text.append((bytes[i].toInt() and 0xFF).toChar())
                i++
            }
            return text.split(';')
                .mapNotNull { part -> part.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }
                .toMap()
        }

        private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
            outer@ for (i in 0..haystack.size - needle.size) {
                for (j in needle.indices) {
                    if (haystack[i + j] != needle[j]) continue@outer
                }
                return i
            }
            return -1
        }

        private fun u16(b: ByteArray, at: Int): Int = (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)

        private fun u32(b: ByteArray, at: Int): Int = u16(b, at) or (u16(b, at + 2) shl 16)

        private fun md5Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }
}

sealed interface FirmwareCheck {
    data class Valid(val image: FirmwareImage) : FirmwareCheck

    data class Invalid(val problem: FirmwareProblem) : FirmwareCheck
}

/** Why a file can't be installed. The UI turns these into text (strings.xml, fw_problem_*). */
enum class FirmwareProblem {
    Unreadable,
    NotFirmware,
    TooBig,
    WrongChip,
    NotAppImage,
    NotThisProject,
    WrongBoard,
}
