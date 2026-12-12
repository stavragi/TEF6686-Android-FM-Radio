package com.headunit.fmradio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.headunit.fmradio.R
import com.headunit.fmradio.data.RadioActivity
import com.headunit.fmradio.ui.Format
import com.headunit.fmradio.ui.RadioActions
import com.headunit.fmradio.ui.RadioUiState
import com.headunit.fmradio.ui.theme.RadioTheme
import kotlin.math.roundToInt

/**
 * Left-hand panel: band and signal, frequency, station name, RadioText,
 * tuning ruler and the seek/step buttons.
 */
@Composable
fun NowPlayingPanel(
    state: RadioUiState,
    actions: RadioActions,
    modifier: Modifier = Modifier,
) {
    val colors = RadioTheme.colors
    val dimens = RadioTheme.dimens
    val type = RadioTheme.typography
    var previewKhz by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier
            .clip(RoundedCornerShape(dimens.cornerRadius))
            .background(colors.panel)
            .padding(dimens.panelPadding),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(bandLabel(state), style = type.label, color = colors.textSecondary)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SignalBars(state.signal, barWidth = dimens.panelSignalBarWidth, height = dimens.panelSignalHeight)
                val level = state.signal?.levelDbuv
                if (level != null) {
                    Text(stringResource(R.string.level_dbuv, level.roundToInt()), style = type.label, color = colors.textSecondary)
                }
            }
        }

        Spacer(Modifier.height(dimens.frequencyTopGap))

        FitText(
            text = Format.mhz(previewKhz ?: state.freqKhz),
            style = type.frequency,
            color = when {
                previewKhz != null -> colors.accent
                state.ready -> colors.textPrimary
                else -> colors.textSecondary
            },
            modifier = Modifier.fillMaxWidth(),
        )

        Text(
            text = state.stationName,
            style = type.stationName,
            color = colors.stationName,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

        Text(
            text = when (state.activity) {
                RadioActivity.Seeking -> stringResource(R.string.seeking)
                RadioActivity.Scanning -> stringResource(R.string.scanning)
                RadioActivity.Idle -> state.radioText
            },
            style = type.radioText,
            color = colors.radioText,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = 8.dp),
        )

        TuningRuler(
            freqKhz = state.freqKhz,
            band = state.band,
            onTune = actions::tune,
            onPreview = { previewKhz = it },
            modifier = Modifier
                .fillMaxWidth()
                .height(dimens.rulerHeight),
        )

        Spacer(Modifier.height(dimens.rulerToButtonsGap))

        SeekControls(onSeek = actions::seek, onStep = actions::step)
    }
}

/** One centred line that shrinks to fit the width instead of being cut off. */
@Composable
private fun FitText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val maxWidth = constraints.maxWidth
        val fitted = remember(text, style, maxWidth) {
            val width = measurer.measure(text, style, maxLines = 1, softWrap = false).size.width
            if (!constraints.hasBoundedWidth || width <= maxWidth || width == 0) {
                style
            } else {
                val scale = maxWidth.toFloat() / width
                style.copy(
                    fontSize = style.fontSize * scale,
                    lineHeight = if (style.lineHeight.isSpecified) style.lineHeight * scale else style.lineHeight,
                )
            }
        }
        Text(text, style = fitted, color = color, maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
    }
}

@Composable
private fun bandLabel(state: RadioUiState): String {
    val band = stringResource(R.string.band_fm)
    if (!state.ready) return band
    val mode = stringResource(if (state.stereo) R.string.stereo else R.string.mono)
    return "$band · $mode"
}
