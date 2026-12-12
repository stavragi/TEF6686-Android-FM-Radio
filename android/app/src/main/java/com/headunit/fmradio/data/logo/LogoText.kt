package com.headunit.fmradio.data.logo

import java.text.Normalizer

/** Where a logo candidate came from. [label] is shown under the logo when choosing. */
enum class LogoSource(val label: String) {
    ERadio("e-radio.gr"),
    Live24("live24.gr"),
    Wikidata("Wikidata"),
    RadioBrowser("Radio Browser"),
    Website("Station website"),
    File("File"),
}

/** One station as a directory lists it. */
data class DirectoryStation(
    val source: LogoSource,
    val name: String,
    /** Frequencies the directory states (kHz); empty when only the name may hold one. */
    val freqKhz: List<Int> = emptyList(),
    /** A direct link to the logo image, when the list has one. */
    val logoUrl: String? = null,
    /** A page that holds the logo (e-radio.gr, live24.gr), read only for good matches. */
    val pageUrl: String? = null,
    /** The station's own website, for its icons. */
    val homepage: String? = null,
    /** Higher is more listened to (Radio Browser clicks); only orders equal matches. */
    val popularity: Int = 0,
    /** Listed for the head unit's country (false for worldwide name-search results). */
    val local: Boolean = true,
)

/**
 * Matching RDS station names and frequencies against directory entries.
 * Pure Kotlin, so it is unit-tested.
 */
object LogoText {
    private val greek = mapOf(
        'α' to "a", 'β' to "v", 'γ' to "g", 'δ' to "d", 'ε' to "e", 'ζ' to "z", 'η' to "i", 'θ' to "th",
        'ι' to "i", 'κ' to "k", 'λ' to "l", 'μ' to "m", 'ν' to "n", 'ξ' to "x", 'ο' to "o", 'π' to "p",
        'ρ' to "r", 'σ' to "s", 'ς' to "s", 'τ' to "t", 'υ' to "y", 'φ' to "f", 'χ' to "ch", 'ψ' to "ps",
        'ω' to "o",
    )

    /** Words that say nothing about which station it is. */
    private val genericWords = setOf("fm", "radio", "radiofonos", "the", "live", "online", "web", "stereo", "hellas")

    /** Lower-case Latin letters and digits, single spaces; Greek transliterated, accents dropped. */
    fun normalize(text: String): String {
        val plain = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(MARKS, "")
        val out = StringBuilder(plain.length)
        for (c in plain) {
            val latin = greek[c]
            when {
                latin != null -> out.append(latin)
                c in 'a'..'z' || c in '0'..'9' -> out.append(c)
                else -> out.append(' ')
            }
        }
        return out.toString().trim().replace(SPACES, " ")
    }

    /**
     * Matches the frequency written in a name: 94.9 as "94.9", "94,9" or "949"
     * (also "94.90"); 102.0 also as plain "102". Not as part of another number.
     */
    fun frequencyRegex(freqKhz: Int): Regex {
        val mhz = freqKhz / 1000
        val fraction = freqKhz % 1000
        val decimals = when {
            fraction == 0 -> "(?:[.,]?0)?"
            fraction % 100 == 0 -> "[.,]?${fraction / 100}0?"
            else -> "[.,]?%02d".format(fraction / 10)
        }
        return Regex("(?<![0-9.,])$mhz$decimals(?![0-9]|[.,][0-9])")
    }

    /** Words of an RDS name worth looking for, e.g. "RYTHMOS" -> ["rythmos"]. */
    fun keyWords(rdsName: String): List<String> =
        normalize(rdsName).split(' ').filter { it.length >= 3 && it !in genericWords && !it.all(Char::isDigit) }

    /**
     * How well [station] fits: 3 for the frequency, 4 for the name, 0 for no match.
     * A directory's own frequency list wins over a number in its name.
     */
    fun score(station: DirectoryStation, rdsName: String, freqKhz: Int): Int {
        val freqMatch = if (station.freqKhz.isNotEmpty()) {
            station.freqKhz.any { kotlin.math.abs(it - freqKhz) <= 50 }
        } else {
            frequencyRegex(freqKhz).containsMatchIn(station.name.lowercase())
        }
        val name = normalize(station.name)
        val words = name.split(' ').toSet()
        val keys = keyWords(rdsName)
        val compactKey = keys.joinToString("")
        val nameMatch = keys.any { it in words } ||
            (compactKey.length >= 4 && compactKey in name.replace(" ", ""))
        return (if (freqMatch) 3 else 0) + (if (nameMatch) 4 else 0)
    }

    /** Directory entries that match the frequency or the name (only the name when [nameRequired]), best first. */
    fun rank(
        stations: List<DirectoryStation>,
        rdsName: String,
        freqKhz: Int,
        nameRequired: Boolean = false,
    ): List<DirectoryStation> {
        // A typed name must match; the frequency then only orders the results.
        val minimum = if (nameRequired) 4 else 1
        val scored = stations.map { it to score(it, rdsName, freqKhz) }.filter { it.second >= minimum }
        return scored
            .sortedWith(
                compareByDescending<Pair<DirectoryStation, Int>> { it.second }
                    .thenByDescending { it.first.local }
                    .thenBy { it.first.source.ordinal }
                    .thenByDescending { it.first.popularity },
            )
            .map { it.first }
    }

    /** e-radio.gr sitemap entry "https://www.e-radio.gr/Rythmos-949-Athens-i215/live" -> "Rythmos 949 Athens". */
    fun eRadioName(url: String): String? {
        val slug = Regex("e-radio\\.gr/([^/?#]+)-i\\d+(?:/|$)").find(url)?.groupValues?.get(1) ?: return null
        return slug.replace('-', ' ').trim().takeIf { it.isNotEmpty() }
    }

    /** All e-radio.gr station pages in its radios sitemap, skipping internet-only stations. */
    fun parseERadioSitemap(xml: String): List<DirectoryStation> =
        LOC.findAll(xml).mapNotNull { m ->
            val url = m.groupValues[1].trim()
            val name = eRadioName(url) ?: return@mapNotNull null
            if ("internet radio" in name.lowercase()) return@mapNotNull null
            DirectoryStation(LogoSource.ERadio, name, pageUrl = url)
        }.distinctBy { it.pageUrl }.toList()

    /** The station's own logo on its e-radio.gr page (500 px). */
    fun eRadioLogo(html: String): String? =
        ERADIO_LOGO.find(html)?.groupValues?.get(1) ?: ERADIO_PRELOAD.find(html)?.groupValues?.get(1)

    /** Stations on a live24.gr area page: name and info page. */
    fun parseLive24Area(html: String): List<DirectoryStation> =
        html.split("<li class=\"stationblock").drop(1).mapNotNull { block ->
            val name = LIVE24_NAME.find(block)?.groupValues?.get(1)?.let(::decodeHtml)?.trim()
            val sid = LIVE24_SID.find(block)?.groupValues?.get(1)
            if (name.isNullOrEmpty() || sid == null) return@mapNotNull null
            DirectoryStation(LogoSource.Live24, name, pageUrl = "https://live24.gr/stationinfo.jsp?sid=$sid")
        }

    /** The station's full-size logo on its live24.gr info page (the small "mini-" ones are other stations). */
    fun live24Logo(html: String): String? = LIVE24_LOGO.find(html)?.value?.let {
        if (it.startsWith("//")) "https:$it" else it.replaceFirst("http://", "https://")
    }

    /**
     * Icons a station website declares, best first: apple-touch-icon, then the
     * largest "icon", then og:image. Relative links are resolved against [pageUrl].
     */
    fun websiteIcons(html: String, pageUrl: String): List<String> {
        val touch = mutableListOf<String>()
        val icons = mutableListOf<Pair<Int, String>>()
        val og = mutableListOf<String>()
        for (tag in TAG.findAll(html).map { it.value }) {
            val lower = tag.lowercase()
            if (lower.startsWith("<link")) {
                val rel = attr(tag, "rel")?.lowercase() ?: continue
                val href = attr(tag, "href") ?: continue
                when {
                    "apple-touch-icon" in rel -> touch += href
                    rel.split(' ').contains("icon") -> {
                        val size = attr(tag, "sizes")?.substringBefore('x')?.toIntOrNull() ?: 0
                        icons += size to href
                    }
                }
            } else if ("og:image" in lower && "og:image:" !in lower) {
                attr(tag, "content")?.let { og += it }
            }
        }
        val ordered = touch + icons.sortedByDescending { it.first }.map { it.second } + og
        return ordered.mapNotNull { resolve(pageUrl, decodeHtml(it)) }.distinct()
    }

    private fun attr(tag: String, name: String): String? =
        Regex("\\s$name\\s*=\\s*(\"([^\"]*)\"|'([^']*)')", RegexOption.IGNORE_CASE).find(tag)?.let { m ->
            m.groupValues[2].ifEmpty { m.groupValues[3] }
        }

    private fun resolve(base: String, href: String): String? = try {
        java.net.URL(java.net.URL(base), href.trim()).toString()
    } catch (e: java.net.MalformedURLException) {
        null
    }

    private fun decodeHtml(text: String): String = text
        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")

    private val MARKS = Regex("\\p{Mn}+")
    private val SPACES = Regex("\\s+")
    private val LOC = Regex("<loc>([^<]+)</loc>")
    private val ERADIO_LOGO = Regex("\"logo\"\\s*:\\s*\"(https://cdn\\.e-radio\\.gr/logos/[^\"]+)\"")
    private val ERADIO_PRELOAD = Regex("<link[^>]+as=\"image\"[^>]+href=\"(https://cdn\\.e-radio\\.gr/logos/[^\"]+)\"")
    private val LIVE24_NAME = Regex("class=\"name\"[^>]*>([^<]*)<")
    private val LIVE24_SID = Regex("stationinfo\\.jsp\\?sid=(\\d+)")
    private val LIVE24_LOGO =
        Regex("(?:https?:)?//resources\\.live24\\.gr/resources/images/stations/(?!mini-)[0-9a-fA-F-]+\\.(?:png|jpe?g|gif|webp)")
    private val TAG = Regex("<(?:link|meta)\\b[^>]*>", RegexOption.IGNORE_CASE)
}
