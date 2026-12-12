package com.headunit.fmradio.source

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What [AuxSwitcher] needs from Android. */
interface HeadUnit {
    /** Every app with a launcher icon, except this one. */
    fun launchableApps(): List<AuxApp>

    /** Opens [app] as its launcher icon would. False if it can't be opened. */
    fun openAuxApp(app: AuxApp): Boolean

    /** Brings the radio screen back to the front. */
    fun bringRadioBack()

    /**
     * Android lets the radio come back from the background: Android 9 or older,
     * or the user allowed it to "display over other apps".
     */
    fun canComeBackByItself(): Boolean

    /** The user allowed the radio to "display over other apps", so it can cover the AUX app's screen. */
    fun canDrawOverlays(): Boolean

    /**
     * Lays a still picture of the radio screen over everything, so the AUX app
     * opens out of sight. False if it can't (no permission, screen not ready).
     */
    suspend fun showCover(): Boolean

    /** Takes the picture away. Safe to call when there is none. */
    fun hideCover()

    /** Takes the head unit off AUX, the way an app that starts playing sound does. */
    fun leaveAux()

    /** Opens the "display over other apps" setting for this app. */
    fun openOverlaySettings()
}

/**
 * Switches the head unit's audio to its AUX input each time the radio comes to
 * the front, the way it's done by hand: open the head unit's own AUX app, give
 * it a moment to switch the input, then come back to the radio. When allowed to
 * "display over other apps", a still picture of the radio covers the screen
 * meanwhile, so the AUX app isn't seen.
 *
 * Call [radioShown] from the activity's onStart and [radioHidden] from its
 * onStop. Call everything on the main thread.
 */
class AuxSwitcher(
    private val scope: CoroutineScope,
    private val headUnit: HeadUnit,
    private val store: AuxSettingsStore,
    private val timing: Timing = Timing(),
    /** True while leaving the radio would get in the way, e.g. the USB permission dialog is up. */
    private val holdOff: () -> Boolean = { false },
) {
    data class Timing(
        /** Wait after the radio appears, so its screen is drawn before the AUX app opens. */
        val startDelayMs: Long = 300,
        /** How long the AUX app stays in front, to switch the input. Raise it if AUX doesn't always switch. */
        val settleMs: Long = 800,
        /** Stop waiting if the AUX app hasn't covered the radio by then. */
        val openTimeoutMs: Long = 4_000,
        /** If the radio isn't back by then, Android blocked it. */
        val returnTimeoutMs: Long = 2_500,
        /** Keep the picture up this long after the radio is back, until it has drawn itself. */
        val coverHoldMs: Long = 250,
        /** While [holdOff] is true: check this often, for at most [holdOffMaxMs]. */
        val holdOffPollMs: Long = 500,
        val holdOffMaxMs: Long = 20_000,
    )

    private enum class Phase {
        Idle,

        /** The radio just appeared; the AUX app opens after [Timing.startDelayMs]. */
        Waiting,

        /** The AUX app was asked to open and hasn't covered the radio yet. */
        Opening,

        /** The AUX app is in front, switching the input. */
        Away,

        /** The radio was asked to come back. */
        Returning,
    }

    private val _settings = MutableStateFlow(store.load())
    val settings: StateFlow<AuxSettings> = _settings.asStateFlow()

    private val _overlayAllowed = MutableStateFlow(headUnit.canDrawOverlays())

    /** The radio may "display over other apps", so the AUX app is switched out of sight. */
    val overlayAllowed: StateFlow<Boolean> = _overlayAllowed.asStateFlow()

    private var phase = Phase.Idle
    private var job: Job? = null
    private var uncoverJob: Job? = null
    private var skipNextShow = false

    init {
        val s = _settings.value
        if (s.app == null && !s.appAsked) {
            AuxApps.bestGuess(headUnit.launchableApps())?.let { found ->
                update { it.copy(app = found, appAsked = true) }
            }
        }
    }

    /** The radio screen came to the front. */
    fun radioShown() {
        // May have changed in Settings while the radio was away.
        _overlayAllowed.value = headUnit.canDrawOverlays()
        when (phase) {
            Phase.Returning -> {
                // Back from the AUX app: the round trip worked.
                stop()
                uncover(timing.coverHoldMs)
                if (_settings.value.returnBlocked) {
                    update { it.copy(returnBlocked = false, blockedWithOverlay = false, explainBlocked = false) }
                }
                return
            }
            // The user came back before the radio did.
            Phase.Opening, Phase.Away -> {
                stop()
                uncover(timing.coverHoldMs)
                return
            }
            Phase.Waiting -> return
            Phase.Idle -> Unit
        }
        if (skipNextShow) {
            skipNextShow = false
            return
        }
        val s = _settings.value
        if (!s.autoSwitch || s.app == null) return
        if (s.returnBlocked && !mayTryAgain(s)) return
        startTrip(timing.startDelayMs)
    }

    /** The radio screen left the front. [changingConfigurations]: it's only being recreated. */
    fun radioHidden(changingConfigurations: Boolean) {
        if (changingConfigurations) {
            skipNextShow = true
            return
        }
        when (phase) {
            // The user left before the AUX app opened.
            Phase.Waiting -> {
                stop()
                uncover(0)
            }
            Phase.Opening -> {
                job?.cancel()
                phase = Phase.Away
                job = scope.launch {
                    delay(timing.settleMs)
                    comeBack()
                }
            }
            else -> Unit
        }
    }

    /**
     * The radio was closed (Back, or swiped away in Recents): take the head unit
     * off AUX so the radio stops playing. Opening the AUX app by hand brings it back.
     * Does nothing when the automatic switch is off.
     */
    fun radioClosed() {
        stop()
        uncoverJob?.cancel()
        headUnit.hideCover()
        skipNextShow = false
        val s = _settings.value
        if (s.autoSwitch && s.app != null) headUnit.leaveAux()
    }

    /** Switch to AUX now, even if coming back was blocked before. */
    fun switchNow() {
        if (phase == Phase.Idle && _settings.value.app != null) startTrip(0)
    }

    /** The next time the radio appears, don't switch: it's coming back from a screen of its own (file picker). */
    fun skipNextReturn() {
        skipNextShow = true
    }

    fun setAutoSwitch(on: Boolean) = update { it.copy(autoSwitch = on) }

    /** The user picked the AUX app, or none. A newly picked app is tried right away. */
    fun chooseApp(app: AuxApp?) {
        val changed = app != _settings.value.app
        update {
            it.copy(app = app, appAsked = true, returnBlocked = false, blockedWithOverlay = false, explainBlocked = false)
        }
        if (changed && app != null) switchNow()
    }

    /** The user closed the "which app" question without answering. */
    fun chooserClosed() = update { it.copy(appAsked = true) }

    fun dismissExplanation() = update { it.copy(explainBlocked = false) }

    fun openOverlaySettings() {
        dismissExplanation()
        headUnit.openOverlaySettings()
    }

    /** Apps for the "which app" list, the ones that look like AUX first. Safe to call off the main thread. */
    fun choices(): List<AuxChoice> = AuxApps.rank(headUnit.launchableApps())

    private fun mayTryAgain(s: AuxSettings): Boolean = !s.blockedWithOverlay && headUnit.canComeBackByItself()

    private fun startTrip(delayMs: Long) {
        job?.cancel()
        phase = Phase.Waiting
        job = scope.launch {
            delay(delayMs)
            var waited = 0L
            while (holdOff() && waited < timing.holdOffMaxMs) {
                delay(timing.holdOffPollMs)
                waited += timing.holdOffPollMs
            }
            val app = _settings.value.app
            if (holdOff() || app == null) {
                phase = Phase.Idle
                return@launch
            }
            cover()
            if (!headUnit.openAuxApp(app)) {
                phase = Phase.Idle
                uncover(0)
                return@launch
            }
            phase = Phase.Opening
            delay(timing.openTimeoutMs)
            // The AUX app never covered the radio (maybe it only shows a small window).
            phase = Phase.Idle
            uncover(0)
        }
    }

    private suspend fun comeBack() {
        phase = Phase.Returning
        headUnit.bringRadioBack()
        delay(timing.returnTimeoutMs)
        phase = Phase.Idle
        uncover(0)
        val withOverlay = headUnit.canComeBackByItself()
        update { it.copy(returnBlocked = true, blockedWithOverlay = withOverlay, explainBlocked = true) }
    }

    private suspend fun cover() {
        uncoverJob?.cancel()
        if (headUnit.canDrawOverlays()) headUnit.showCover()
    }

    /** Takes the picture of the radio away after [afterMs]. */
    private fun uncover(afterMs: Long) {
        uncoverJob?.cancel()
        uncoverJob = scope.launch {
            delay(afterMs)
            headUnit.hideCover()
        }
    }

    private fun stop() {
        job?.cancel()
        job = null
        phase = Phase.Idle
    }

    private fun update(change: (AuxSettings) -> AuxSettings) {
        val next = change(_settings.value)
        if (next != _settings.value) {
            _settings.value = next
            store.save(next)
        }
    }
}
