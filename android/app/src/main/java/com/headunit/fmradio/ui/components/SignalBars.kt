package com.headunit.fmradio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.headunit.fmradio.R
import com.headunit.fmradio.data.SignalReading
import com.headunit.fmradio.ui.LayoutConfig
import com.headunit.fmradio.ui.theme.RadioTheme

/** What keeps the meter from full bars. */
enum class SignalLimit { Level, Multipath, Noise }

val SIGNAL_BARS: Int get() = LayoutConfig.SIGNAL_LEVEL_DBUV.size

/**
 * Lit bars for a reading: the bars its level earns, held back by noise and multipath
 * (thresholds in LayoutConfig). 0 without a reading.
 */
fun signalBarCount(signal: SignalReading?): Int {
    if (signal == null) return 0
    return minOf(levelBars(signal), multipathBars(signal), noiseBars(signal))
}

/** Which value holds the bars back, or null at full bars or without a reading. */
fun signalLimit(signal: SignalReading?): SignalLimit? {
    if (signal == null) return null
    val bars = signalBarCount(signal)
    return when (bars) {
        SIGNAL_BARS -> null
        // A weak signal is the cause when it ties, since it also raises noise.
        levelBars(signal) -> SignalLimit.Level
        multipathBars(signal) -> SignalLimit.Multipath
        else -> SignalLimit.Noise
    }
}

private fun levelBars(s: SignalReading): Int = LayoutConfig.SIGNAL_LEVEL_DBUV.count { s.levelDbuv >= it }

private fun multipathBars(s: SignalReading): Int =
    s.multipathPct?.let { m -> LayoutConfig.SIGNAL_MAX_MULTIPATH_PCT.count { m <= it } } ?: SIGNAL_BARS

private fun noiseBars(s: SignalReading): Int =
    s.noisePct?.let { n -> LayoutConfig.SIGNAL_MAX_NOISE_PCT.count { n <= it } } ?: SIGNAL_BARS

/** Rising bars, like a phone's signal meter. All bars are dim when [signal] is null. */
@Composable
fun SignalBars(
    signal: SignalReading?,
    barWidth: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = RadioTheme.colors
    val gap = RadioTheme.dimens.signalBarGap
    val total = SIGNAL_BARS
    val lit = signalBarCount(signal)
    val description = stringResource(R.string.signal_bars, lit, total)

    Canvas(
        modifier
            .size(width = barWidth * total + gap * (total - 1), height = height)
            .semantics { contentDescription = description },
    ) {
        val w = barWidth.toPx()
        val g = gap.toPx()
        for (i in 0 until total) {
            val h = size.height * (i + 1) / total
            drawRect(
                color = if (i < lit) colors.accent else colors.signalOff,
                topLeft = Offset(i * (w + g), size.height - h),
                size = Size(w, h),
            )
        }
    }
}
