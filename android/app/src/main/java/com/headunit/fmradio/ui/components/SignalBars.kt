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
import com.headunit.fmradio.ui.LayoutConfig
import com.headunit.fmradio.ui.theme.RadioTheme

/** Number of lit bars for a signal level, using LayoutConfig.SIGNAL_THRESHOLDS_DBUV. */
fun signalBarCount(levelDbuv: Float?): Int =
    if (levelDbuv == null) 0 else LayoutConfig.SIGNAL_THRESHOLDS_DBUV.count { levelDbuv >= it }

/** Rising bars, like a phone's signal meter. All bars are dim when [levelDbuv] is null. */
@Composable
fun SignalBars(
    levelDbuv: Float?,
    barWidth: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = RadioTheme.colors
    val gap = RadioTheme.dimens.signalBarGap
    val total = LayoutConfig.SIGNAL_THRESHOLDS_DBUV.size
    val lit = signalBarCount(levelDbuv)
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
