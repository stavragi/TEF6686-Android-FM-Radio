package com.headunit.fmradio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
                SignalBars(state.levelDbuv, barWidth = dimens.panelSignalBarWidth, height = dimens.panelSignalHeight)
                val level = state.levelDbuv
                if (level != null) {
                    Text(stringResource(R.string.level_dbuv, level.roundToInt()), style = type.label, color = colors.textSecondary)
                }
            }
        }

        Text(
            text = Format.mhz(previewKhz ?: state.freqKhz),
            style = type.frequency,
            color = when {
                previewKhz != null -> colors.accent
                state.ready -> colors.textPrimary
                else -> colors.textSecondary
            },
            maxLines = 1,
        )

        Text(
            text = state.stationName,
            style = type.stationName,
            color = colors.stationName,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = 4.dp),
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

@Composable
private fun bandLabel(state: RadioUiState): String {
    val band = stringResource(R.string.band_fm)
    if (!state.ready) return band
    val mode = stringResource(if (state.stereo) R.string.stereo else R.string.mono)
    return "$band · $mode"
}
