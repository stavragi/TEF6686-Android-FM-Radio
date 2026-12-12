package com.headunit.fmradio.data.logo

import android.util.Log
import com.headunit.fmradio.data.update.Downloader
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

/**
 * Station lists from the logo sources, each kept in [cacheDir] for a week so a
 * search costs a few small requests. Blocking: call from a background thread.
 *
 * - e-radio.gr and live24.gr: Greek (and Cypriot) station portals with good logos.
 * - Radio Browser (radio-browser.info): open worldwide directory, icon and website.
 * - Wikidata: logos from Wikimedia Commons, stated frequencies and websites.
 */
class LogoDirectory(private val cacheDir: File) {

    /**
     * Every station the sources list for [country] (ISO code such as "GR"); one
     * failing source is skipped. With [byName], Radio Browser is also searched
     * worldwide for that name (for a name the user typed).
     */
    fun stations(country: String, rdsName: String, byName: Boolean = false): List<DirectoryStation> {
        val cc = country.uppercase(Locale.ROOT)
        val all = mutableListOf<DirectoryStation>()
        if (cc == "GR" || cc == "CY") {
            all += safely("e-radio") { eRadio() }
            if (cc == "GR") all += safely("live24") { live24() }
        }
        all += safely("wikidata") { wikidata(cc) }
        all += safely("radio-browser") { radioBrowser(cc, rdsName) }
        if (byName && cc.isNotEmpty()) all += safely("radio-browser name") { radioBrowser("", rdsName, localCountry = cc) }
        return all
    }

    private fun eRadio(): List<DirectoryStation> =
        LogoText.parseERadioSitemap(cached("eradio.xml") { text("https://www.e-radio.gr/sitemap/radios.asp", LIST_MAX) })

    private fun live24(): List<DirectoryStation> = LIVE24_AREAS.flatMap { area ->
        safely("live24 area $area") {
            LogoText.parseLive24Area(cached("live24-$area.html") { text("https://live24.gr/radio.jsp?aid=$area", PAGE_MAX) })
        }
    }.distinctBy { it.pageUrl }

    /** [localCountry] marks name-search results from other countries as not [DirectoryStation.local]. */
    private fun radioBrowser(country: String, rdsName: String, localCountry: String = ""): List<DirectoryStation> {
        // With a country, its whole list (a couple of MB, cached); without, a name search.
        val query = if (country.isNotEmpty()) {
            "countrycode=$country&hidebroken=true&limit=10000"
        } else {
            val name = LogoText.keyWords(rdsName).joinToString(" ").ifEmpty { return emptyList() }
            "name=${URLEncoder.encode(name, "UTF-8")}&hidebroken=true&limit=500"
        }
        val file = if (country.isNotEmpty()) "radiobrowser-$country.json" else null
        val json = if (file != null) cached(file) { radioBrowserText(query) } else radioBrowserText(query)
        val array = JSONArray(json)
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val favicon = o.optString("favicon").trim().takeIf { it.startsWith("http") }
            DirectoryStation(
                source = LogoSource.RadioBrowser,
                name = o.optString("name").trim(),
                logoUrl = favicon,
                homepage = o.optString("homepage").trim().takeIf { it.startsWith("http") },
                popularity = o.optInt("clickcount"),
                local = localCountry.isEmpty() || o.optString("countrycode").equals(localCountry, ignoreCase = true),
            ).takeIf { it.name.isNotEmpty() }
        }
    }

    private fun radioBrowserText(query: String): String {
        var last: IOException? = null
        for (host in RADIO_BROWSER_HOSTS) {
            try {
                return text("https://$host/json/stations/search?$query", LIST_MAX)
            } catch (e: IOException) {
                last = e
            }
        }
        throw last ?: IOException("no Radio Browser server")
    }

    private fun wikidata(country: String): List<DirectoryStation> {
        if (country.isEmpty()) return emptyList()
        val sparql = """
            SELECT ?s ?sLabel ?logo ?freq ?site WHERE {
              ?c wdt:P297 "$country". ?s wdt:P17 ?c; wdt:P31/wdt:P279* wd:Q14350; wdt:P154 ?logo.
              OPTIONAL { ?s wdt:P2144 ?freq } OPTIONAL { ?s wdt:P856 ?site }
              SERVICE wikibase:label { bd:serviceParam wikibase:language "en,mul,${Locale.getDefault().language}". }
            }
        """.trimIndent()
        val url = "https://query.wikidata.org/sparql?format=json&query=" + URLEncoder.encode(sparql, "UTF-8")
        val json = cached("wikidata-$country.json") { text(url, LIST_MAX) }
        val rows = JSONObject(json).getJSONObject("results").getJSONArray("bindings")
        data class Row(val name: String, val logo: String, val freq: Int?, val site: String?)
        val list = (0 until rows.length()).mapNotNull { i ->
            val r = rows.getJSONObject(i)
            fun v(key: String) = r.optJSONObject(key)?.optString("value")?.takeIf { it.isNotEmpty() }
            val id = v("s") ?: return@mapNotNull null
            id to Row(v("sLabel").orEmpty(), v("logo") ?: return@mapNotNull null, v("freq")?.let(::wikidataKhz), v("site"))
        }
        return list.groupBy({ it.first }, { it.second }).values.map { rows ->
            val first = rows.first()
            DirectoryStation(
                source = LogoSource.Wikidata,
                name = first.name,
                freqKhz = rows.mapNotNull { it.freq }.distinct(),
                logoUrl = commonsThumbnail(first.logo),
                homepage = rows.firstNotNullOfOrNull { it.site },
            )
        }.filter { it.name.isNotEmpty() }
    }

    /** Wikidata frequencies come in MHz, kHz or Hz; only FM band values are kept. */
    private fun wikidataKhz(value: String): Int? {
        val v = value.toDoubleOrNull() ?: return null
        val khz = when {
            v in 87.0..108.5 -> v * 1000
            v in 87_000.0..108_500.0 -> v
            v in 87_000_000.0..108_500_000.0 -> v / 1000
            else -> return null
        }
        return Math.round(khz).toInt()
    }

    /** A Commons file link as a 256 px PNG thumbnail (also turns SVG logos into PNG). */
    private fun commonsThumbnail(url: String): String =
        url.replaceFirst("http://", "https://") + "?width=256"

    private fun text(url: String, max: Int): String = String(Downloader.fetchBytes(url, max), Charsets.UTF_8)

    /** [load]'s result, from the cache file when it is less than a week old. A stale copy beats nothing. */
    private fun cached(name: String, load: () -> String): String {
        val file = File(cacheDir, name)
        val age = System.currentTimeMillis() - file.lastModified()
        if (file.isFile && age in 0 until CACHE_MS) return file.readText()
        return try {
            load().also {
                cacheDir.mkdirs()
                file.writeText(it)
            }
        } catch (e: IOException) {
            if (file.isFile) file.readText() else throw e
        }
    }

    private fun safely(what: String, block: () -> List<DirectoryStation>): List<DirectoryStation> = try {
        block()
    } catch (e: Exception) {
        // org.json and network errors: that source just adds nothing this time.
        Log.w(TAG, "$what: ${e.message}")
        emptyList()
    }

    private companion object {
        const val TAG = "LogoDirectory"
        const val CACHE_MS = 7L * 24 * 60 * 60 * 1000
        const val LIST_MAX = 8 * 1024 * 1024
        const val PAGE_MAX = 2 * 1024 * 1024
        val RADIO_BROWSER_HOSTS = listOf("de1.api.radio-browser.info", "fi1.api.radio-browser.info", "de2.api.radio-browser.info")

        /** live24.gr area pages (Athens, Thessaloniki, the regions...), from its menu. */
        val LIVE24_AREAS = listOf(1, 2, 4, 5, 6, 7, 9, 10, 11, 84, 94, 99)
    }
}
