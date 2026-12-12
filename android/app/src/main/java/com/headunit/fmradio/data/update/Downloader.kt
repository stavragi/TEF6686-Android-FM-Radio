package com.headunit.fmradio.data.update

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory

enum class DownloadFailure {
    /** No connection to GitHub (no internet, DNS, timeout). */
    NoConnection,

    /** The secure connection failed: the head unit doesn't trust GitHub's certificate, or its clock is wrong. */
    Certificate,

    /** GitHub answered with an error (file missing, rate limit...). */
    Server,

    /** The file isn't the one updates.json describes (size or SHA-256). */
    Corrupt,
}

/** [message] says what went wrong in technical words, for the error text. */
class DownloadException(val failure: DownloadFailure, message: String) : IOException(message)

/** Plain HTTPS downloads. Blocking: call from a background thread. */
object Downloader {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000

    /**
     * Trusts only the certificates given to [useExtraRoots] (Let's Encrypt's
     * ISRG Root X1, which GitHub's file server chains to). Android before 7.1.1
     * doesn't have that root, so when the normal connection fails on the
     * certificate, the download is tried again with this.
     */
    @Volatile
    private var extraTrust: SSLSocketFactory? = null

    /** Adds root certificates (DER or PEM streams) for the retry described at [extraTrust]. */
    fun useExtraRoots(roots: List<InputStream>) {
        val factory = CertificateFactory.getInstance("X.509")
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
        roots.forEachIndexed { i, input -> input.use { store.setCertificateEntry("root$i", factory.generateCertificate(it)) } }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(store) }
        val context = SSLContext.getInstance("TLS").apply { init(null, tmf.trustManagers, null) }
        extraTrust = context.socketFactory
    }

    /** Reads a whole response into memory (station lists, web pages, logo images). */
    fun fetchBytes(url: String, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        download(url, maxBytes.toLong(), out) { _, _ -> }
        return out.toByteArray()
    }

    /** Reads a small text file such as updates.json. */
    fun fetchText(url: String, maxBytes: Int = 64 * 1024): String {
        val out = ByteArrayOutputStream()
        download(url, maxBytes.toLong(), out) { _, _ -> }
        return out.toString(Charsets.UTF_8.name())
    }

    /**
     * Downloads [release] into [out] and checks its size and SHA-256.
     * [onProgress] gets 0..1. Throws [DownloadException] when anything is off.
     */
    fun fetch(release: Release, out: OutputStream, onProgress: (Float) -> Unit) {
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        download(release.url, release.size, out) { chunk, n ->
            digest.update(chunk, 0, n)
            count += n
            onProgress((count.toFloat() / release.size).coerceAtMost(1f))
        }
        if (count != release.size) {
            throw DownloadException(DownloadFailure.Corrupt, "size $count, expected ${release.size}")
        }
        if (hex(digest.digest()) != release.sha256) throw DownloadException(DownloadFailure.Corrupt, "SHA-256 mismatch")
    }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private fun download(url: String, maxBytes: Long, out: OutputStream, onChunk: (ByteArray, Int) -> Unit) {
        try {
            attempt(url, maxBytes, out, onChunk, null)
        } catch (e: DownloadException) {
            val fallback = extraTrust
            // Nothing was written yet when the handshake fails, so a retry is safe.
            if (e.failure != DownloadFailure.Certificate || fallback == null) throw e
            attempt(url, maxBytes, out, onChunk, fallback)
        }
    }

    private fun attempt(
        url: String,
        maxBytes: Long,
        out: OutputStream,
        onChunk: (ByteArray, Int) -> Unit,
        trust: SSLSocketFactory?,
    ) {
        val conn = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "FmRadioApp")
                if (trust != null && this is HttpsURLConnection) sslSocketFactory = trust
            }
        } catch (e: IOException) {
            throw failure(e)
        }
        try {
            val code = try {
                conn.responseCode
            } catch (e: IOException) {
                throw failure(e)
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
                        onChunk(buffer, n)
                    }
                }
            } catch (e: DownloadException) {
                throw e
            } catch (e: IOException) {
                throw DownloadException(DownloadFailure.NoConnection, describe(e))
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun failure(e: IOException): DownloadException = DownloadException(
        if (e is SSLException) DownloadFailure.Certificate else DownloadFailure.NoConnection,
        describe(e),
    )

    /** "SSLHandshakeException: Trust anchor for certification path not found." and the like. */
    private fun describe(e: Throwable): String {
        val root = generateSequence(e) { it.cause }.last()
        val text = "${e.javaClass.simpleName}: ${e.message.orEmpty()}"
        return if (root === e) text else "$text (${root.javaClass.simpleName})"
    }
}
