package com.headunit.fmradio.protocol

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64
import kotlin.random.Random

class Base64TextTest {

    @Test
    fun matchesJavaBase64ForEveryPaddingCase() {
        val random = Random(1)
        for (size in listOf(0, 1, 2, 3, 4, 5, 100, 1535, 1536)) {
            val data = ByteArray(size + 10).also { random.nextBytes(it) }
            val expected = Base64.getEncoder().encodeToString(data.copyOfRange(5, 5 + size))
            assertEquals("size $size", expected, Base64Text.encode(data, 5, size))
        }
    }
}
