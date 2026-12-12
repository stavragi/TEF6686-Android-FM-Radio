package com.headunit.fmradio.data.logo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.telephony.TelephonyManager
import com.headunit.fmradio.data.Preset
import com.headunit.fmradio.data.PresetStore
import com.headunit.fmradio.data.update.Downloader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/** A logo found for a preset, already downloaded and checked. */
data class LogoCandidate(val file: File, val source: LogoSource, val stationName: String)

/** The logo search behind the preset's logo dialog. */
data class LogoSearchState(
    val slot: Int = -1,
    val searching: Boolean = false,
    val candidates: List<LogoCandidate> = emptyList(),
    /** The name searched for: the preset's, or one the user typed. */
    val query: String = "",
    /** Set when the search ended without candidates. */
    val failed: Boolean = false,
    /** The frequency badge for this preset, ready to preview and use. */
    val badge: File? = null,
    /** The picked file wasn't an image the app can read (or was smaller than 48 px). */
    val fileRejected: Boolean = false,
)

/**
 * Station logos for presets. Saving a preset looks for a logo on its own and
 * keeps the best one; the preset's long-press menu shows all candidates, takes
 * an image file, or removes the logo. Logos are stored as PNG files in
 * filesDir/logos, named in [Preset.logo].
 */
class StationLogos(private val context: Context, private val presets: PresetStore) {

    private val scope = CoroutineScope(Dispatchers.Main.immediate + Job())
    private val directory = LogoDirectory(File(context.cacheDir, "logo-lists"))
    private val logoDir = File(context.filesDir, "logos")
    private val candidateDir = File(context.cacheDir, "logo-candidates")

    private val _search = MutableStateFlow(LogoSearchState())
    val search: StateFlow<LogoSearchState> = _search.asStateFlow()
    private var searchJob: Job? = null

    init {
        scope.launch(Dispatchers.IO) { removeUnused() }
    }

    /** The stored logo file, or null. */
    fun file(logo: String): File? = logo.takeIf { it.isNotEmpty() }?.let { File(logoDir, it) }?.takeIf { it.isFile }

    /**
     * After saving a preset: quietly looks for a logo and keeps the best. When
     * none is found (or there is no internet), the frequency badge is used.
     */
    fun autoFind(slot: Int, preset: Preset) {
        scope.launch {
            val image = withContext(Dispatchers.IO) {
                findCandidates(preset, stopAtFirst = true).firstOrNull()?.file ?: badgeFile(preset.freqKhz)
            } ?: return@launch
            store(slot, preset.freqKhz, image)
        }
    }

    /**
     * Fills [search] with every logo found for the preset in [slot]: by the
     * preset's name and frequency, or by [typedName] when the user typed one.
     */
    fun find(slot: Int, typedName: String? = null) {
        val preset = presets.presets.value.getOrNull(slot) ?: return
        val typed = typedName?.trim()?.takeIf { it.isNotEmpty() }
        val query = typed ?: preset.name
        searchJob?.cancel()
        _search.value = LogoSearchState(slot = slot, query = query, searching = true)
        searchJob = scope.launch {
            val badge = withContext(Dispatchers.IO) { badgeFile(preset.freqKhz) }
            _search.value = _search.value.copy(badge = badge)
            val found = withContext(Dispatchers.IO) {
                findCandidates(preset.copy(name = query), stopAtFirst = false, typed = typed != null)
            }
            _search.value = LogoSearchState(slot = slot, query = query, candidates = found, failed = found.isEmpty(), badge = badge)
        }
    }

    fun use(slot: Int, candidate: LogoCandidate) {
        val preset = presets.presets.value.getOrNull(slot) ?: return
        scope.launch { store(slot, preset.freqKhz, candidate.file) }
    }

    /** Uses an image the user picked; [LogoSearchState.fileRejected] tells when it isn't usable. */
    fun useFile(slot: Int, uri: Uri) {
        val preset = presets.presets.value.getOrNull(slot) ?: return
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?.let { prepare(it, File(candidateDir, "picked.png")) }
                } catch (e: IOException) {
                    null
                } catch (e: SecurityException) {
                    null
                }
            }
            if (file != null) store(slot, preset.freqKhz, file)
            _search.value = _search.value.copy(slot = slot, fileRejected = file == null)
        }
    }

    fun remove(slot: Int) {
        val preset = presets.presets.value.getOrNull(slot) ?: return
        presets.setLogo(slot, preset.freqKhz, "")
        scope.launch(Dispatchers.IO) { removeUnused() }
    }

    /** Uses the generic logo: the preset's frequency in a ring. */
    fun useBadge(slot: Int) {
        val preset = presets.presets.value.getOrNull(slot) ?: return
        scope.launch {
            val file = withContext(Dispatchers.IO) { badgeFile(preset.freqKhz) }
            if (file != null) store(slot, preset.freqKhz, file)
        }
    }

    /** The frequency badge as a PNG (made once per frequency). */
    private fun badgeFile(freqKhz: Int): File? {
        val file = File(candidateDir, "badge-$freqKhz.png")
        if (file.isFile) return file
        return try {
            candidateDir.mkdirs()
            file.outputStream().use { drawBadge(freqKhz).compress(Bitmap.CompressFormat.PNG, 100, it) }
            file
        } catch (e: IOException) {
            null
        }
    }

    /** Generic logo: a teal ring (the app's accent) with the frequency and "FM" inside, on transparent. */
    private fun drawBadge(freqKhz: Int): Bitmap {
        val size = LOGO_SIZE.toFloat()
        val bitmap = Bitmap.createBitmap(LOGO_SIZE, LOGO_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = size * 0.045f
            color = BADGE_RING
        }
        canvas.drawCircle(size / 2, size / 2, size / 2 - ring.strokeWidth, ring)
        val mhz = if (freqKhz % 100 == 0) {
            String.format(Locale.US, "%.1f", freqKhz / 1000.0)
        } else {
            String.format(Locale.US, "%.2f", freqKhz / 1000.0)
        }
        val number = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BADGE_TEXT
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = size * 0.3f
        }
        // Shrink long frequencies (100.35) to fit inside the ring.
        val maxWidth = size * 0.68f
        val width = number.measureText(mhz)
        if (width > maxWidth) number.textSize *= maxWidth / width
        canvas.drawText(mhz, size / 2, size * 0.55f, number)
        val fm = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BADGE_LABEL
            textAlign = Paint.Align.CENTER
            textSize = size * 0.12f
        }
        canvas.drawText("FM", size / 2, size * 0.72f, fm)
        return bitmap
    }

    fun closeSearch() {
        searchJob?.cancel()
        _search.value = LogoSearchState()
    }

    /** Copies a checked image into the logo folder and links it to the preset (if it is still there). */
    private suspend fun store(slot: Int, freqKhz: Int, image: File) {
        val name = "${UUID.randomUUID()}.png"
        val copied = withContext(Dispatchers.IO) {
            try {
                logoDir.mkdirs()
                image.copyTo(File(logoDir, name), overwrite = true)
                true
            } catch (e: IOException) {
                false
            }
        }
        if (copied) presets.setLogo(slot, freqKhz, name)
        withContext(Dispatchers.IO) { removeUnused() }
    }

    /** Deletes logo files no preset uses any more. */
    private fun removeUnused() {
        val used = presets.presets.value.mapNotNull { it?.logo?.takeIf(String::isNotEmpty) }.toSet()
        logoDir.listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
    }

    /**
     * Searches all sources. Each matching entry gives image links (direct, from
     * its page, or its website's icons); every link is downloaded and checked.
     */
    private fun findCandidates(preset: Preset, stopAtFirst: Boolean, typed: Boolean = false): List<LogoCandidate> {
        val stations = directory.stations(country(), preset.name, byName = typed)
        val ranked = LogoText.rank(stations, preset.name, preset.freqKhz, nameRequired = typed).take(MAX_MATCHES)
        val seen = mutableSetOf<String>()
        val found = mutableListOf<LogoCandidate>()
        candidateDir.mkdirs()
        for (station in ranked) {
            for ((url, source) in imageLinks(station)) {
                if (!seen.add(url)) continue
                val file = download(url) ?: continue
                found += LogoCandidate(file, source, station.name)
                if (stopAtFirst || found.size >= MAX_CANDIDATES) return found
            }
        }
        return found
    }

    private fun imageLinks(station: DirectoryStation): List<Pair<String, LogoSource>> {
        val links = mutableListOf<Pair<String, LogoSource>>()
        station.logoUrl?.let { links += it to station.source }
        station.pageUrl?.let { page ->
            val html = page(page) ?: return@let
            val logo = when (station.source) {
                LogoSource.ERadio -> LogoText.eRadioLogo(html)
                LogoSource.Live24 -> LogoText.live24Logo(html)
                else -> null
            }
            logo?.let { links += it to station.source }
        }
        station.homepage?.let { site ->
            page(site)?.let { html -> LogoText.websiteIcons(html, site).take(2).forEach { links += it to LogoSource.Website } }
        }
        return links
    }

    private fun page(url: String): String? = try {
        String(Downloader.fetchBytes(https(url), PAGE_MAX), Charsets.UTF_8)
    } catch (e: IOException) {
        null
    }

    /** Downloads and checks one image; the candidate file is named after the link, so repeats are cheap. */
    private fun download(url: String): File? {
        val target = File(candidateDir, sha1(url) + ".png")
        if (target.isFile) return target
        // Generated letters and "no logo" placeholders aren't logos.
        if ("ui-avatars.com" in url || "nologo" in url.lowercase()) return null
        return try {
            prepare(Downloader.fetchBytes(https(url), IMAGE_MAX), target)
        } catch (e: IOException) {
            null
        }
    }

    /**
     * Decodes an image (PNG, JPEG, WebP, GIF, ICO), refuses tiny icons, scales
     * it to at most [LOGO_SIZE] px and saves it as PNG. Dark logos with a see-
     * through background get a white one, or they vanish on the dark screen.
     */
    private fun prepare(bytes: ByteArray, target: File): File? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth < MIN_SIZE || bounds.outHeight < MIN_SIZE) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= LOGO_SIZE && bounds.outHeight / (sample * 2) >= LOGO_SIZE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val scale = minOf(1f, LOGO_SIZE.toFloat() / maxOf(decoded.width, decoded.height))
        val sized = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true)
        } else {
            decoded
        }
        val result = if (sized.hasAlpha() && isDark(sized)) onWhite(sized) else sized
        return try {
            target.parentFile?.mkdirs()
            target.outputStream().use { result.compress(Bitmap.CompressFormat.PNG, 100, it) }
            target
        } catch (e: IOException) {
            null
        }
    }

    /** Average brightness of the visible pixels is low. */
    private fun isDark(bitmap: Bitmap): Boolean {
        var sum = 0.0
        var count = 0
        val step = maxOf(1, bitmap.width * bitmap.height / 4096)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        var i = 0
        while (i < pixels.size) {
            val p = pixels[i]
            if (Color.alpha(p) > 128) {
                sum += (0.299 * Color.red(p) + 0.587 * Color.green(p) + 0.114 * Color.blue(p)) / 255
                count++
            }
            i += step
        }
        return count > 0 && sum / count < 0.35
    }

    private fun onWhite(bitmap: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.WHITE)
            drawBitmap(bitmap, 0f, 0f, null)
        }
        return out
    }

    /**
     * The country to search in: SIM, mobile network, then the time zone's
     * country (head units set it from GPS), then the language setting.
     */
    private fun country(): String {
        val phone = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val fromPhone = listOfNotNull(phone?.simCountryIso, phone?.networkCountryIso).firstOrNull { it.length == 2 }
        if (fromPhone != null) return fromPhone.uppercase(Locale.ROOT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val region = android.icu.util.TimeZone.getRegion(TimeZone.getDefault().id)
            if (region.length == 2 && region != "001") return region
        }
        return Locale.getDefault().country
    }

    private fun https(url: String) = url.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")

    private fun sha1(text: String): String =
        Downloader.hex(MessageDigest.getInstance("SHA-1").digest(text.toByteArray())).take(20)

    private companion object {
        const val MAX_MATCHES = 8
        const val MAX_CANDIDATES = 8
        const val PAGE_MAX = 2 * 1024 * 1024
        const val IMAGE_MAX = 4 * 1024 * 1024
        const val MIN_SIZE = 48
        const val LOGO_SIZE = 256
        const val BADGE_RING = 0xFF5DCAA5.toInt()
        const val BADGE_TEXT = 0xFFECEAE4.toInt()
        const val BADGE_LABEL = 0xFF9A988F.toInt()
    }
}
