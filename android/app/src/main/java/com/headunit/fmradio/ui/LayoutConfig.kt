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

    // Signal meter: one bar lights up for each threshold (dBµV) the signal reaches.
    val SIGNAL_THRESHOLDS_DBUV = floatArrayOf(15f, 25f, 35f, 45f, 55f)

    // Tuning ruler: a tick every 1 MHz, a label every N MHz.
    const val RULER_LABEL_EVERY_MHZ = 4

    // Status bar.
    const val SHOW_CLOCK = true

    // Tuner output level slider in the options dialog (dB).
    const val VOLUME_MIN_DB = -30
    const val VOLUME_MAX_DB = 12
}
