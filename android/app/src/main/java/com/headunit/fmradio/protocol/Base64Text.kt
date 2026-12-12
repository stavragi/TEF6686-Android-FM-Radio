package com.headunit.fmradio.protocol

/**
 * Standard base64 (RFC 4648, with padding), used for FWDATA chunks.
 * Written out here so it behaves the same on every Android version and in unit tests.
 */
object Base64Text {
    private val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray()

    fun encode(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): String {
        require(offset >= 0 && length >= 0 && offset + length <= data.size) { "range outside the array" }
        val out = StringBuilder((length + 2) / 3 * 4)
        val end = offset + length
        var i = offset
        while (i + 3 <= end) {
            val n = (byteAt(data, i) shl 16) or (byteAt(data, i + 1) shl 8) or byteAt(data, i + 2)
            out.append(ALPHABET[n shr 18 and 63])
            out.append(ALPHABET[n shr 12 and 63])
            out.append(ALPHABET[n shr 6 and 63])
            out.append(ALPHABET[n and 63])
            i += 3
        }
        when (end - i) {
            1 -> {
                val n = byteAt(data, i) shl 16
                out.append(ALPHABET[n shr 18 and 63])
                out.append(ALPHABET[n shr 12 and 63])
                out.append("==")
            }
            2 -> {
                val n = (byteAt(data, i) shl 16) or (byteAt(data, i + 1) shl 8)
                out.append(ALPHABET[n shr 18 and 63])
                out.append(ALPHABET[n shr 12 and 63])
                out.append(ALPHABET[n shr 6 and 63])
                out.append('=')
            }
        }
        return out.toString()
    }

    private fun byteAt(data: ByteArray, index: Int): Int = data[index].toInt() and 0xFF
}
