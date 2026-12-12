package com.headunit.fmradio.data.update

import org.json.JSONException
import org.json.JSONObject

/**
 * One downloadable file listed in updates.json on GitHub.
 * [code] is the app's versionCode (0 for firmware).
 */
data class Release(
    val version: String,
    val url: String,
    val sha256: String,
    val size: Long,
    val code: Int = 0,
) {
    /** Only https downloads with a full SHA-256 and a sane size are used. */
    fun isValid(maxSize: Long): Boolean =
        version.isNotBlank() &&
            url.startsWith("https://") &&
            SHA256_HEX.matches(sha256) &&
            size in 1..maxSize

    private companion object {
        val SHA256_HEX = Regex("[0-9a-f]{64}")
    }
}

/** What updates.json lists. Either part is null when it's missing or not valid. */
data class UpdateManifest(val app: Release?, val firmware: Release?)

object UpdateManifestParser {
    /** Largest APK the app will download. */
    const val MAX_APK_SIZE = 64L * 1024 * 1024

    /** Largest firmware file (one firmware slot on the XIAO). */
    const val MAX_FIRMWARE_SIZE = 0x330000L

    /** Returns null when [text] isn't a manifest at all. */
    fun parse(text: String): UpdateManifest? {
        val root = try {
            JSONObject(text)
        } catch (e: JSONException) {
            return null
        }
        return UpdateManifest(
            app = root.optJSONObject("app")?.toRelease()?.takeIf { it.code > 0 && it.isValid(MAX_APK_SIZE) },
            firmware = root.optJSONObject("firmware")?.toRelease()?.takeIf { it.isValid(MAX_FIRMWARE_SIZE) },
        )
    }

    private fun JSONObject.toRelease() = Release(
        version = optString("version"),
        url = optString("url"),
        sha256 = optString("sha256").lowercase(),
        size = optLong("size"),
        code = optInt("code"),
    )
}
