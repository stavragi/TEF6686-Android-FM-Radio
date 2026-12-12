package com.headunit.fmradio.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuxAppsTest {
    private fun app(label: String, pkg: String = "com.example.${label.lowercase().filter(Char::isLetter)}") =
        AuxApp(pkg, "$pkg.MainActivity", label)

    @Test
    fun recognisesCommonAuxNames() {
        listOf("AUX", "Aux", "AUX IN", "Aux-in", "AUXIN", "Aux input").forEach {
            assertEquals(it, 3, AuxApps.score(app(it)))
        }
        listOf("AV IN", "AV-IN", "Line in", "Είσοδος AUX").forEach {
            assertEquals(it, 2, AuxApps.score(app(it)))
        }
        assertEquals(1, AuxApps.score(app("Input", pkg = "com.vendor.avin")))
        listOf("Music", "Navigation", "Bluetooth", "Video").forEach {
            assertEquals(it, 0, AuxApps.score(app(it)))
        }
    }

    @Test
    fun picksTheClearestMatchOrNothing() {
        val aux = app("AUX")
        val avIn = app("AV IN")
        assertEquals(aux, AuxApps.bestGuess(listOf(app("Music"), avIn, aux)))
        assertEquals(avIn, AuxApps.bestGuess(listOf(app("Music"), avIn)))
        // Two equally good matches: let the user choose.
        assertNull(AuxApps.bestGuess(listOf(app("AUX"), app("AUX IN", pkg = "com.other.aux"))))
        assertNull(AuxApps.bestGuess(listOf(app("Music"), app("Video"))))
    }

    @Test
    fun listsAuxLookingAppsFirst() {
        val ranked = AuxApps.rank(listOf(app("Music"), app("AV IN"), app("Bluetooth"), app("AUX")))
        assertEquals(listOf("AUX", "AV IN", "Bluetooth", "Music"), ranked.map { it.app.label })
        assertEquals(listOf(true, true, false, false), ranked.map { it.looksLikeAux })
    }
}
