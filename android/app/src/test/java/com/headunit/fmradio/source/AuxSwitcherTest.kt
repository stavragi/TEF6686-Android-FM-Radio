package com.headunit.fmradio.source

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuxSwitcherTest {
    private val auxApp = AuxApp("com.headunit.av", "com.headunit.av.AuxActivity", "AUX")
    private val t = AuxSwitcher.Timing()

    /** The head unit: counts what the radio asks of it. */
    private class FakeHeadUnit(
        var apps: List<AuxApp> = emptyList(),
        var overlayAllowed: Boolean = false,
    ) : HeadUnit {
        var opened = 0
        var broughtBack = 0
        var overlaySettingsOpened = 0
        override fun launchableApps() = apps
        override fun openAuxApp(app: AuxApp): Boolean {
            opened++
            return true
        }
        override fun bringRadioBack() {
            broughtBack++
        }
        override fun canComeBackByItself() = overlayAllowed
        override fun openOverlaySettings() {
            overlaySettingsOpened++
        }
    }

    private class MemoryStore(var saved: AuxSettings) : AuxSettingsStore {
        override fun load() = saved
        override fun save(settings: AuxSettings) {
            saved = settings
        }
    }

    private fun TestScope.switcher(
        head: FakeHeadUnit,
        settings: AuxSettings = AuxSettings(app = auxApp, appAsked = true),
        holdOff: () -> Boolean = { false },
    ) = AuxSwitcher(backgroundScope, head, MemoryStore(settings), t, holdOff)

    /** The radio opens, the AUX app covers it, the radio comes back. */
    private fun TestScope.roundTrip(aux: AuxSwitcher) {
        aux.radioShown()
        advanceTimeBy(t.startDelayMs + 1)
        aux.radioHidden(changingConfigurations = false)
        advanceTimeBy(t.settleMs + 1)
    }

    @Test
    fun opensTheAuxAppThenComesBack() = runTest {
        val head = FakeHeadUnit()
        val aux = switcher(head)
        roundTrip(aux)
        assertEquals(1, head.opened)
        assertEquals(1, head.broughtBack)

        aux.radioShown() // back on the radio: no second trip
        advanceTimeBy(10_000)
        assertEquals(1, head.opened)
        assertFalse(aux.settings.value.returnBlocked)
    }

    @Test
    fun switchesAgainAfterAnotherApp() = runTest {
        val head = FakeHeadUnit()
        val aux = switcher(head)
        roundTrip(aux)
        aux.radioShown()
        runCurrent()

        aux.radioHidden(changingConfigurations = false) // the user opens another app
        advanceTimeBy(60_000)
        roundTrip(aux) // and comes back to the radio
        assertEquals(2, head.opened)
    }

    @Test
    fun doesNothingWhenTurnedOffOrWithoutAnApp() = runTest {
        val head = FakeHeadUnit()
        switcher(head, AuxSettings(autoSwitch = false, app = auxApp, appAsked = true)).radioShown()
        switcher(head, AuxSettings(app = null, appAsked = true)).radioShown()
        advanceTimeBy(10_000)
        assertEquals(0, head.opened)
    }

    @Test
    fun staysWhenTheUserLeavesBeforeTheAuxAppOpens() = runTest {
        val head = FakeHeadUnit()
        val aux = switcher(head)
        aux.radioShown()
        advanceTimeBy(t.startDelayMs / 2)
        aux.radioHidden(changingConfigurations = false)
        advanceTimeBy(10_000)
        assertEquals(0, head.opened)
    }

    @Test
    fun doesNotSwitchAfterTheFilePickerOrARecreatedScreen() = runTest {
        val head = FakeHeadUnit()
        val aux = switcher(head)

        aux.skipNextReturn()
        aux.radioShown()
        advanceTimeBy(10_000)

        aux.radioHidden(changingConfigurations = true)
        aux.radioShown()
        advanceTimeBy(10_000)
        assertEquals(0, head.opened)
    }

    @Test
    fun waitsForTheUsbPermissionDialog() = runTest {
        val head = FakeHeadUnit()
        var dialogUp = true
        val aux = switcher(head, holdOff = { dialogUp })
        aux.radioShown()
        advanceTimeBy(5_000)
        assertEquals(0, head.opened)

        dialogUp = false
        advanceTimeBy(t.holdOffPollMs + 1)
        assertEquals(1, head.opened)
    }

    @Test
    fun reportsWhenAndroidBlocksTheWayBack() = runTest {
        val head = FakeHeadUnit(overlayAllowed = false)
        val aux = switcher(head)
        roundTrip(aux) // the radio is asked to come back but never does
        advanceTimeBy(t.returnTimeoutMs + 1)
        val s = aux.settings.value
        assertTrue(s.returnBlocked)
        assertTrue(s.explainBlocked)

        // The user comes back by hand: don't send them to the AUX app again.
        aux.radioShown()
        advanceTimeBy(10_000)
        assertEquals(1, head.opened)

        aux.openOverlaySettings()
        assertEquals(1, head.overlaySettingsOpened)
        assertFalse(aux.settings.value.explainBlocked)
    }

    @Test
    fun triesAgainOnceTheRadioMayComeBack() = runTest {
        val head = FakeHeadUnit(overlayAllowed = false)
        val aux = switcher(head)
        roundTrip(aux)
        advanceTimeBy(t.returnTimeoutMs + 1)
        aux.radioHidden(changingConfigurations = false) // off to Settings

        head.overlayAllowed = true // "display over other apps" allowed
        roundTrip(aux)
        aux.radioShown()
        runCurrent()
        assertEquals(2, head.opened)
        assertFalse(aux.settings.value.returnBlocked)
    }

    @Test
    fun findsTheAuxAppByItself() = runTest {
        val head = FakeHeadUnit(
            apps = listOf(
                AuxApp("com.android.music", "com.android.music.Main", "Music"),
                auxApp,
                AuxApp("com.android.settings", "com.android.settings.Settings", "Settings"),
            ),
        )
        val aux = switcher(head, AuxSettings())
        assertEquals(auxApp, aux.settings.value.app)
        assertTrue(aux.settings.value.appAsked)
    }

    @Test
    fun asksWhenNoAppLooksLikeAux() = runTest {
        val head = FakeHeadUnit(apps = listOf(AuxApp("com.android.music", "com.android.music.Main", "Music")))
        val aux = switcher(head, AuxSettings())
        assertNull(aux.settings.value.app)
        assertFalse(aux.settings.value.appAsked)
    }

    @Test
    fun triesANewlyPickedAppRightAway() = runTest {
        val head = FakeHeadUnit()
        val aux = switcher(head, AuxSettings())
        aux.chooseApp(auxApp)
        runCurrent()
        assertEquals(1, head.opened)
    }
}
