package com.headunit.fmradio.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

class ReleaseTest {
    private val sha = "a".repeat(64)
    private val ok = Release("0.5.0", "https://raw.githubusercontent.com/x/y/abc/apk/a.apk", sha, 1000, code = 9)

    @Test
    fun acceptsAGoodRelease() {
        assertTrue(ok.isValid(maxSize = 2000))
    }

    @Test
    fun rejectsPlainHttp() {
        assertFalse(ok.copy(url = "http://example.com/a.apk").isValid(2000))
    }

    @Test
    fun rejectsShortOrUppercaseSha() {
        assertFalse(ok.copy(sha256 = "abc").isValid(2000))
        assertFalse(ok.copy(sha256 = "A".repeat(64)).isValid(2000))
    }

    @Test
    fun rejectsBadSizes() {
        assertFalse(ok.copy(size = 0).isValid(2000))
        assertFalse(ok.copy(size = 3000).isValid(2000))
    }

    @Test
    fun rejectsEmptyVersion() {
        assertFalse(ok.copy(version = " ").isValid(2000))
    }

    @Test
    fun hexMatchesSha256() {
        val digest = MessageDigest.getInstance("SHA-256").digest("abc".toByteArray())
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Downloader.hex(digest))
    }

    @Test
    fun noConnectionIsReported() {
        val bad = ok.copy(url = "https://nonexistent.invalid/a.apk")
        val failure = try {
            Downloader.fetch(bad, ByteArrayOutputStream()) { }
            null
        } catch (e: DownloadException) {
            e.failure
        }
        assertEquals(DownloadFailure.NoConnection, failure)
    }
}
