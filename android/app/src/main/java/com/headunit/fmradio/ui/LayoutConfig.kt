package com.headunit.fmradio.ui

/**
 * Layout settings in one place. Colours, sizes and fonts are in ui/theme/Theme.kt.
 */
object LayoutConfig {
    // Preset grid on the right.
    const val PRESET_COLUMNS = 4
    const val PRESET_ROWS = 3
    const val PRESET_SLOTS = PRESET_COLUMNS * PRESET_ROWS

    // Longest name you can type for a preset. Longer names are cut short with "…" on the tile.
    const val PRESET_NAME_MAX_LENGTH = 20

    // Width split between the station panel (left) and the preset grid (right).
    const val NOW_PLAYING_WEIGHT = 2f
    const val PRESET_GRID_WEIGHT = 3f

    // Signal meter. Bars come from the level, but noise and multipath can hold them
    // back, so a strong station that sounds bad doesn't show full bars. Each list has
    // one value per bar, from the first bar to the last; the values are averaged over
    // the last 3 seconds. Radio options shows the live values to tune these by.

    /** Level (dBµV) needed for each bar. */
    val SIGNAL_LEVEL_DBUV = floatArrayOf(20f, 30f, 40f, 50f, 60f)

    /** Most noise (TEF6686 USN, %) each bar allows. */
    val SIGNAL_MAX_NOISE_PCT = floatArrayOf(30f, 20f, 15f, 10f, 5f)

    /** Most multipath (TEF6686 WAM, %) each bar allows. */
    val SIGNAL_MAX_MULTIPATH_PCT = floatArrayOf(30f, 20f, 15f, 10f, 5f)

    // Tuning ruler: a tick every 1 MHz, a label every N MHz.
    const val RULER_LABEL_EVERY_MHZ = 4

    // Status bar.
    const val SHOW_CLOCK = true

    // Tuner output level slider in the options dialog (dB).
    const val VOLUME_MIN_DB = -30
    const val VOLUME_MAX_DB = 12
}
