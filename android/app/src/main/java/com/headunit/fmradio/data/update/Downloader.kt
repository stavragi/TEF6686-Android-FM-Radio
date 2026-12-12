package com.headunit.fmradio.data.update

import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

enum class DownloadFailure {
    /** No connection to GitHub (no internet, DNS, timeout). */
    NoConnection,

    /** GitHub answered with an error (file missing, rate limit...). */
    Server,

    /** The file isn't the one updates.json describes (size or SHA-256). */
    Corrupt,
}

class DownloadException(val failure: DownloadFailure, message: String) : IOException(message)

/** Plain HTTPS downloads. Blocking: call from a background thread. */
object Downloader {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000

    /** Reads a small text file such as updates.json. */
    fun fetchText(url: String, maxBytes: Int = 64 * 1024): String {
        val out = java.io.ByteArrayOutputStream()
        download(url, maxBytes.toLong(), out) { }
        return out.toString(Charsets.UTF_8.name())
    }

    /**
     * Downloads [release] into [out] and checks its size and SHA-256.
     * [onProgress] gets 0..1. Throws [DownloadException] when anything is off.
     */
    fun fetch(release: Release, out: OutputStream, onProgress: (Float) -> Unit) {
        val digest = MessageDigest.getInstance("SHA-256")
        val counted = object : OutputStream() {
            var count = 0L
            override fun write(b: Int) {
                digest.update(b.toByte())
                out.write(b)
                count++
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                digest.update(b, off, len)
                out.write(b, off, len)
                count += len
                onProgress((count.toFloat() / release.size).coerceAtMost(1f))
            }
        }
        download(release.url, release.size, counted) { }
        if (counted.count != release.size) {
            throw DownloadException(DownloadFailure.Corrupt, "size ${counted.count}, expected ${release.size}")
        }
        val sha = hex(digest.digest())
        if (sha != release.sha256) throw DownloadException(DownloadFailure.Corrupt, "SHA-256 mismatch")
    }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private fun download(url: String, maxBytes: Long, out: OutputStream, onChunk: (Long) -> Unit) {
        val conn = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "FmRadioApp")
                setRequestProperty("Cache-Control", "no-cache")
            }
        } catch (e: IOException) {
            throw DownloadException(DownloadFailure.NoConnection, e.message ?: "connection failed")
        }
        try {
            val code = try {
                conn.responseCode
            } catch (e: IOException) {
                throw DownloadException(DownloadFailure.NoConnection, e.message ?: "connection failed")
            }
            if (code != HttpURLConnection.HTTP_OK) throw DownloadException(DownloadFailure.Server, "HTTP $code")
            val length = conn.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
            if (length > maxBytes) throw DownloadException(DownloadFailure.Corrupt, "file too big ($length bytes)")
            try {
                conn.inputStream.use { input ->
                    val buffer = ByteArray(32 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > maxBytes) throw DownloadException(DownloadFailure.Corrupt, "file too big")
                        out.write(buffer, 0, n)
                        onChunk(total)
                    }
                }
            } catch (e: DownloadException) {
                throw e
            } catch (e: IOException) {
                throw DownloadException(DownloadFailure.NoConnection, e.message ?: "download interrupted")
            }
        } finally {
            conn.disconnect()
        }
    }
}
