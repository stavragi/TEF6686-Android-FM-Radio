package com.headunit.fmradio.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class Preset(
    val freqKhz: Int,
    /** RDS station name when it was saved, or empty. */
    val name: String,
    /** RDS programme ID when it was saved, or empty. */
    val pi: String = "",
    /** Logo file name in filesDir/logos, or empty (see StationLogos). */
    val logo: String = "",
)

/**
 * Preset slots saved on the head unit. A slot is either a [Preset] or null.
 * [slotCount] comes from the layout, so changing the grid size keeps existing presets.
 */
class PresetStore(context: Context, private val slotCount: Int) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _presets = MutableStateFlow(load())
    val presets: StateFlow<List<Preset?>> = _presets.asStateFlow()

    fun save(slot: Int, preset: Preset) = update(slot, preset)

    fun clear(slot: Int) = update(slot, null)

    /** Sets the logo of the preset in [slot], if it still holds [freqKhz]. */
    fun setLogo(slot: Int, freqKhz: Int, logo: String) {
        val preset = _presets.value.getOrNull(slot) ?: return
        if (preset.freqKhz == freqKhz) update(slot, preset.copy(logo = logo))
    }

    /** Changes the name shown on a saved preset. An empty name shows the frequency instead. */
    fun rename(slot: Int, name: String) {
        val preset = _presets.value.getOrNull(slot) ?: return
        update(slot, preset.copy(name = name))
    }

    private fun update(slot: Int, preset: Preset?) {
        val list = _presets.value.toMutableList()
        if (slot !in list.indices) return
        list[slot] = preset
        _presets.value = list
        persist(list)
    }

    private fun load(): List<Preset?> {
        val stored = try {
            JSONArray(prefs.getString(KEY_SLOTS, null) ?: "[]")
        } catch (e: JSONException) {
            JSONArray()
        }
        return List(slotCount) { i ->
            val o = stored.optJSONObject(i) ?: return@List null
            Preset(o.optInt("freq"), o.optString("name"), o.optString("pi"), o.optString("logo")).takeIf { it.freqKhz > 0 }
        }
    }

    private fun persist(list: List<Preset?>) {
        val array = JSONArray()
        list.forEach { p ->
            array.put(
                p?.let { JSONObject().put("freq", it.freqKhz).put("name", it.name).put("pi", it.pi).put("logo", it.logo) }
                    ?: JSONObject.NULL,
            )
        }
        prefs.edit().putString(KEY_SLOTS, array.toString()).apply()
    }

    private companion object {
        const val PREFS_NAME = "presets"
        const val KEY_SLOTS = "slots"
    }
}
