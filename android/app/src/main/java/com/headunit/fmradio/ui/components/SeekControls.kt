package com.headunit.fmradio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.headunit.fmradio.R
import com.headunit.fmradio.ui.theme.RadioIcons
import com.headunit.fmradio.ui.theme.RadioTheme

/** Seek down, step down, step up, seek up. */
@Composable
fun SeekControls(
    onSeek: (up: Boolean) -> Unit,
    onStep: (up: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(RadioTheme.dimens.buttonGap),
    ) {
        PanelButton(RadioIcons.SeekDown, stringResource(R.string.seek_down), { onSeek(false) }, Modifier.weight(1f))
        PanelButton(RadioIcons.ChevronLeft, stringResource(R.string.step_down), { onStep(false) }, Modifier.weight(1f))
        PanelButton(RadioIcons.ChevronRight, stringResource(R.string.step_up), { onStep(true) }, Modifier.weight(1f))
        PanelButton(RadioIcons.SeekUp, stringResource(R.string.seek_up), { onSeek(true) }, Modifier.weight(1f))
    }
}

/** Large rounded icon button used in the station panel. */
@Composable
fun PanelButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = RadioTheme.colors
    val dimens = RadioTheme.dimens
    Box(
        modifier
            .height(dimens.buttonHeight)
            .clip(RoundedCornerShape(dimens.cornerRadius))
            .background(colors.button)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = colors.textPrimary, modifier = Modifier.size(dimens.buttonIconSize))
    }
}
