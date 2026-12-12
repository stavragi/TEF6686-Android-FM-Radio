package com.headunit.fmradio.ui.components

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.headunit.fmradio.R
import com.headunit.fmradio.ui.LayoutConfig
import com.headunit.fmradio.ui.RadioUiState
import com.headunit.fmradio.usb.LinkState
import com.headunit.fmradio.ui.theme.RadioIcons
import com.headunit.fmradio.ui.theme.RadioTheme
import kotlinx.coroutines.delay
import java.util.Date

/**
 * Top strip: left side is left empty on purpose, reception info or connection
 * problems in the middle, clock and options button on the right.
 */
@Composable
fun StatusBar(
    state: RadioUiState,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = RadioTheme.colors
    val dimens = RadioTheme.dimens
    val type = RadioTheme.typography
    val (text, isProblem) = statusText(state)

    Row(
        modifier
            .fillMaxWidth()
            .height(dimens.statusBarHeight)
            .padding(horizontal = dimens.screenPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.weight(1f))
        Text(
            text = text,
            style = type.statusBar,
            color = if (isProblem) colors.warning else colors.textSecondary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(2f),
        )
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (LayoutConfig.SHOW_CLOCK) Clock()
            val moreLabel = stringResource(R.string.more)
            Box(
                Modifier
                    .size(dimens.statusBarHeight)
                    .clickable(onClickLabel = moreLabel, role = Role.Button, onClick = onMoreClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(RadioIcons.More, contentDescription = moreLabel, tint = colors.textSecondary)
            }
        }
    }
}

/** Returns the middle text and whether it describes a problem. */
@Composable
private fun statusText(state: RadioUiState): Pair<String, Boolean> {
    val link = state.link
    return when {
        link is LinkState.NoDevice -> stringResource(R.string.status_no_device) to true
        link is LinkState.WaitingForPermission -> stringResource(R.string.status_waiting_permission) to true
        link is LinkState.PermissionDenied -> stringResource(R.string.status_permission_denied) to true
        link is LinkState.Failed -> stringResource(R.string.status_usb_error, link.reason) to true
        !state.chipReady -> stringResource(R.string.status_chip_not_ready) to true
        else -> listOfNotNull(
            stringResource(if (state.stereo) R.string.stereo else R.string.mono),
            if (state.hasRds) stringResource(R.string.rds) else null,
            if (state.mute) stringResource(R.string.muted) else null,
        ).joinToString(" · ") to false
    }
}

@Composable
private fun Clock() {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(CLOCK_REFRESH_MS)
        }
    }
    Text(
        text = DateFormat.getTimeFormat(context).format(Date(now)),
        style = RadioTheme.typography.statusBar,
        color = RadioTheme.colors.textSecondary,
    )
}

private const val CLOCK_REFRESH_MS = 5_000L
