package com.headunit.fmradio.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.headunit.fmradio.R
import com.headunit.fmradio.ui.LayoutConfig
import com.headunit.fmradio.ui.PresetUi
import com.headunit.fmradio.ui.theme.RadioIcons
import com.headunit.fmradio.ui.theme.RadioTheme

/**
 * Grid of preset tiles. Size comes from LayoutConfig.PRESET_COLUMNS × PRESET_ROWS.
 * Tap a station to tune, tap an empty tile to save the current station,
 * long-press any tile for more options.
 */
@Composable
fun PresetGrid(
    presets: List<PresetUi?>,
    onClick: (slot: Int) -> Unit,
    onLongClick: (slot: Int) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = LayoutConfig.PRESET_COLUMNS,
    rows: Int = LayoutConfig.PRESET_ROWS,
) {
    val gap = RadioTheme.dimens.tileGap
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        repeat(rows) { row ->
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                repeat(columns) { column ->
                    val slot = row * columns + column
                    PresetTile(
                        preset = presets.getOrNull(slot),
                        onClick = { onClick(slot) },
                        onLongClick = { onLongClick(slot) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PresetTile(
    preset: PresetUi?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = RadioTheme.colors
    val dimens = RadioTheme.dimens
    val type = RadioTheme.typography
    val shape = RoundedCornerShape(dimens.cornerRadius)
    val selected = preset?.selected == true

    Box(
        modifier
            .clip(shape)
            .background(if (selected) colors.selectedTile else colors.panel)
            .then(if (selected) Modifier.border(dimens.selectedBorder, colors.accent, shape) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
    ) {
        if (preset == null) {
            Icon(
                RadioIcons.Add,
                contentDescription = stringResource(R.string.preset_add),
                tint = colors.textSecondary,
                modifier = Modifier.size(dimens.buttonIconSize),
            )
        } else if (preset.logoPath != null) {
            // Logo on top, then name and frequency in small type.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(dimens.tilePadding),
            ) {
                StationLogo(
                    preset.logoPath,
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                Text(
                    text = if (preset.name.isNotBlank()) "${preset.name} · ${preset.frequencyText}" else preset.frequencyText,
                    style = type.presetFrequency,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = dimens.tilePadding),
            ) {
                val hasName = preset.name.isNotBlank()
                Text(
                    text = if (hasName) preset.name else preset.frequencyText,
                    style = type.presetName,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                if (hasName) {
                    Text(preset.frequencyText, style = type.presetFrequency, color = colors.textSecondary)
                }
            }
        }
    }
}
