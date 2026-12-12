package com.headunit.fmradio.source

/** An app on the head unit, as its launcher icon opens it. */
data class AuxApp(
    val packageName: String,
    val activityName: String,
    val label: String,
)

/** An app offered in the "which app is AUX?" list. */
data class AuxChoice(val app: AuxApp, val looksLikeAux: Boolean)

/** Recognises the head unit's AUX app among the installed apps by its name. */
object AuxApps {
    /** The whole name is "AUX", "AUX IN", "Aux input"... */
    private val auxName = Regex("""^\s*aux(\s*[-_]?\s*(in|input|audio))?\s*$""", RegexOption.IGNORE_CASE)

    /** The name mentions AUX, AV IN or LINE IN somewhere. */
    private val auxWord = Regex("""\baux|\bav\s*[-_]?\s*in\b|\bline\s*[-_]?\s*in\b""", RegexOption.IGNORE_CASE)

    /** How much an app looks like the AUX app: 0 = not at all, 3 = surely. */
    fun score(app: AuxApp): Int = when {
        auxName.matches(app.label) -> 3
        auxWord.containsMatchIn(app.label) -> 2
        listOf(app.packageName, app.activityName).any { it.contains("aux", ignoreCase = true) || it.contains("avin", ignoreCase = true) } -> 1
        else -> 0
    }

    /** All apps, the ones that look like AUX first, then by name. */
    fun rank(apps: List<AuxApp>): List<AuxChoice> = apps
        .sortedWith(compareByDescending<AuxApp> { score(it) }.thenBy { it.label.lowercase() })
        .map { AuxChoice(it, score(it) > 0) }

    /** The AUX app when exactly one app looks most like it, otherwise null (the user picks). */
    fun bestGuess(apps: List<AuxApp>): AuxApp? {
        val top = apps.maxOfOrNull { score(it) } ?: return null
        if (top == 0) return null
        return apps.filter { score(it) == top }.singleOrNull()
    }
}
