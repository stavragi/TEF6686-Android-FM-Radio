package com.headunit.fmradio.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.Role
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
import com.headunit.fmradio.ui.theme.RadioIcons
import com.headunit.fmradio.ui.theme.RadioTheme
import com.headunit.fmradio.usb.LinkState
import kotlin.math.roundToInt

/**
 * Left-hand panel: options button, station logo, band (stereo, RDS) or connection problem, signal, frequency, station name, RadioText,
 * tuning ruler and the seek/step buttons.
 */
@Composable
fun NowPlayingPanel(
    state: RadioUiState,
    actions: RadioActions,
    onSettingsClick: () -> Unit,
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
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                val settingsLabel = stringResource(R.string.more)
                Box(
                    Modifier
                        .size(dimens.settingsButtonSize)
                        .clip(RoundedCornerShape(dimens.cornerRadius))
                        .clickable(onClickLabel = settingsLabel, role = Role.Button, onClick = onSettingsClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        RadioIcons.Settings,
                        contentDescription = settingsLabel,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(dimens.settingsIconSize),
                    )
                }
                val (label, isProblem) = bandLabel(state)
                Text(
                    label,
                    style = type.label,
                    color = if (isProblem) colors.warning else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SignalBars(state.signal, barWidth = dimens.panelSignalBarWidth, height = dimens.panelSignalHeight)
                val level = state.signal?.levelDbuv
                if (level != null) {
                    Text(stringResource(R.string.level_dbuv, level.roundToInt()), style = type.label, color = colors.textSecondary)
                }
            }
        }

        Spacer(Modifier.height(dimens.frequencyTopGap))

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // The playing station's logo (from its preset) left of the frequency.
            if (state.logoPath != null && previewKhz == null) {
                StationLogo(
                    state.logoPath,
                    Modifier
                        .size(dimens.panelLogoSize)
                        .padding(end = 12.dp),
                )
            }
            FitText(
                text = Format.mhz(previewKhz ?: state.freqKhz),
                style = type.frequency,
                color = when {
                    previewKhz != null -> colors.accent
                    state.ready -> colors.textPrimary
                    else -> colors.textSecondary
                },
                modifier = Modifier.weight(1f),
            )
        }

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

/** "FM · Stereo · RDS" (and Muted), or a connection problem; the flag says it's a problem. */
@Composable
private fun bandLabel(state: RadioUiState): Pair<String, Boolean> {
    val link = state.link
    return when {
        link is LinkState.NoDevice -> stringResource(R.string.status_no_device) to true
        link is LinkState.WaitingForPermission -> stringResource(R.string.status_waiting_permission) to true
        link is LinkState.PermissionDenied -> stringResource(R.string.status_permission_denied) to true
        link is LinkState.Failed -> stringResource(R.string.status_usb_error, link.reason) to true
        !state.chipReady -> stringResource(R.string.status_chip_not_ready) to true
        else -> listOfNotNull(
            stringResource(R.string.band_fm),
            if (state.ready) stringResource(if (state.stereo) R.string.stereo else R.string.mono) else null,
            if (state.ready && state.hasRds) stringResource(R.string.rds) else null,
            if (state.mute) stringResource(R.string.muted) else null,
        ).joinToString(" · ") to false
    }
}
