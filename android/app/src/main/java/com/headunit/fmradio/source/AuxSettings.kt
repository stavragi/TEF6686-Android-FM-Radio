package com.headunit.fmradio.source

import android.content.Context

data class AuxSettings(
    /** Switch the head unit to AUX each time the radio comes to the front. */
    val autoSwitch: Boolean = true,
    /** The head unit's AUX app, or null when none is chosen. */
    val app: AuxApp? = null,
    /** The AUX app was found by itself, or the user has answered the "which app" question. */
    val appAsked: Boolean = false,
    /** Android didn't let the radio come back from the AUX app by itself. */
    val returnBlocked: Boolean = false,
    /** [returnBlocked] happened even though the radio was allowed to "display over other apps". */
    val blockedWithOverlay: Boolean = false,
    /** Explain [returnBlocked] the next time the radio is on screen. */
    val explainBlocked: Boolean = false,
)

interface AuxSettingsStore {
    fun load(): AuxSettings
    fun save(settings: AuxSettings)
}

/** Keeps [AuxSettings] on the head unit. */
class PrefsAuxSettingsStore(context: Context) : AuxSettingsStore {
    private val prefs = context.applicationContext.getSharedPreferences("aux", Context.MODE_PRIVATE)

    override fun load(): AuxSettings {
        val pkg = prefs.getString("package", null)
        val activity = prefs.getString("activity", null)
        return AuxSettings(
            autoSwitch = prefs.getBoolean("auto_switch", true),
            app = if (pkg != null && activity != null) AuxApp(pkg, activity, prefs.getString("label", null) ?: pkg) else null,
            appAsked = prefs.getBoolean("app_asked", false),
            returnBlocked = prefs.getBoolean("return_blocked", false),
            blockedWithOverlay = prefs.getBoolean("blocked_with_overlay", false),
            explainBlocked = prefs.getBoolean("explain_blocked", false),
        )
    }

    override fun save(settings: AuxSettings) {
        prefs.edit()
            .putBoolean("auto_switch", settings.autoSwitch)
            .putString("package", settings.app?.packageName)
            .putString("activity", settings.app?.activityName)
            .putString("label", settings.app?.label)
            .putBoolean("app_asked", settings.appAsked)
            .putBoolean("return_blocked", settings.returnBlocked)
            .putBoolean("blocked_with_overlay", settings.blockedWithOverlay)
            .putBoolean("explain_blocked", settings.explainBlocked)
            .apply()
    }
}
