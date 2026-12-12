package com.headunit.fmradio.data.logo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogoTextTest {
    @Test
    fun normalizeTransliteratesGreek() {
        assertEquals("rythmos 94 9", LogoText.normalize("Ρυθμός 94,9"))
        assertEquals("sfera 102 2", LogoText.normalize("SFERA-102.2"))
    }

    @Test
    fun frequencyWrittenInNames() {
        val f = LogoText.frequencyRegex(94_900)
        listOf("rythmos 94.9", "ρυθμός 94,9", "rythmos-949-athens", "radio 94.90").forEach {
            assertTrue(it, f.containsMatchIn(it))
        }
        listOf("rythmos 94.6", "1949 fm", "94.95", "194.9").forEach { assertFalse(it, f.containsMatchIn(it)) }
        val round = LogoText.frequencyRegex(102_000)
        assertTrue(round.containsMatchIn("102 fm"))
        assertTrue(round.containsMatchIn("radio 102.0"))
        assertFalse(round.containsMatchIn("sfera 102.2"))
    }

    @Test
    fun rankPrefersNameAndFrequency() {
        val stations = listOf(
            DirectoryStation(LogoSource.RadioBrowser, "Rythmos 94.6"),
            DirectoryStation(LogoSource.RadioBrowser, "Gemini 949"),
            DirectoryStation(LogoSource.ERadio, "Rythmos 949 Athens"),
            DirectoryStation(LogoSource.RadioBrowser, "Sfera 102.2"),
        )
        val ranked = LogoText.rank(stations, "RYTHMOS", 94_900).map { it.name }
        assertEquals(listOf("Rythmos 949 Athens", "Rythmos 94.6", "Gemini 949"), ranked)
    }

    @Test
    fun typedNameMustMatchAndLocalComesFirst() {
        val stations = listOf(
            DirectoryStation(LogoSource.RadioBrowser, "Alpha 88.6"),
            DirectoryStation(LogoSource.RadioBrowser, "Hallo Kids Radio", local = false),
            DirectoryStation(LogoSource.RadioBrowser, "Kids Radio"),
        )
        val ranked = LogoText.rank(stations, "Kids Radio", 88_600, nameRequired = true).map { it.name }
        assertEquals(listOf("Kids Radio", "Hallo Kids Radio"), ranked)
    }

    @Test
    fun statedFrequencyBeatsNumberInName() {
        val station = DirectoryStation(LogoSource.Wikidata, "102 FM", freqKhz = listOf(100_900))
        assertEquals(0, LogoText.score(station, "", 102_000))
        assertEquals(3, LogoText.score(station, "", 100_900))
    }

    @Test
    fun eRadioSitemap() {
        val xml = """
            <url><loc>https://www.e-radio.gr/Rythmos-949-Athens-i215/live</loc></url>
            <url><loc>https://www.e-radio.gr/1055-xtreme-Internet-Radio-i1266/live</loc></url>
        """
        val stations = LogoText.parseERadioSitemap(xml)
        assertEquals(1, stations.size)
        assertEquals("Rythmos 949 Athens", stations[0].name)
        assertEquals("https://www.e-radio.gr/Rythmos-949-Athens-i215/live", stations[0].pageUrl)
    }

    @Test
    fun eRadioLogo() {
        val html = """<link rel="preload" as="image" href="https://cdn.e-radio.gr/logos/gr/500/rythmos2022.png">
            "logo": "https://cdn.e-radio.gr/logos/gr/500/rythmos2022.png","""
        assertEquals("https://cdn.e-radio.gr/logos/gr/500/rythmos2022.png", LogoText.eRadioLogo(html))
        assertNull(LogoText.eRadioLogo("<html></html>"))
    }

    @Test
    fun live24AreaAndLogo() {
        val area = """
            <li class="stationblock loadbackground ada91ebc.png">
                <a class="name" href="/radio/kissfm.jsp" target="_blank">929 Kiss&nbsp;92.9</a>
                <a class="button sprite info" href="/stationinfo.jsp?sid=1300">Radio info</a>
            </li>"""
        val stations = LogoText.parseLive24Area(area)
        assertEquals("929 Kiss 92.9", stations.single().name)
        assertEquals("https://live24.gr/stationinfo.jsp?sid=1300", stations.single().pageUrl)
        val info = """url(https://resources.live24.gr/resources/images/stations/mini-0f50deaf-eb59.png)
            <img src="https://resources.live24.gr/resources/images/stations/95ca20a5-1400-4c80.png">"""
        assertEquals("https://resources.live24.gr/resources/images/stations/95ca20a5-1400-4c80.png", LogoText.live24Logo(info))
    }

    @Test
    fun websiteIconsBestFirst() {
        val html = """
            <link rel="icon" href="/small.png" sizes="32x32" />
            <link rel="icon" href="https://sfera.gr/big.webp" sizes="192x192" />
            <meta property="og:image" content="/banner.jpg" />
            <meta property="og:image:width" content="1200" />
            <link rel="apple-touch-icon" href="/touch.png" />"""
        assertEquals(
            listOf(
                "https://sfera.gr/touch.png",
                "https://sfera.gr/big.webp",
                "https://sfera.gr/small.png",
                "https://sfera.gr/banner.jpg",
            ),
            LogoText.websiteIcons(html, "https://sfera.gr/"),
        )
    }
}
