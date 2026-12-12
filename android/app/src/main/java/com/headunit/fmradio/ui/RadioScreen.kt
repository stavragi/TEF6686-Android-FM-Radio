package com.headunit.fmradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.headunit.fmradio.ui.components.AuxAppDialog
import com.headunit.fmradio.ui.components.AuxBlockedDialog
import com.headunit.fmradio.ui.components.FirmwareDialog
import com.headunit.fmradio.ui.components.LogoDialog
import com.headunit.fmradio.ui.components.MoreDialog
import com.headunit.fmradio.ui.components.NowPlayingPanel
import com.headunit.fmradio.ui.components.PresetDialog
import com.headunit.fmradio.ui.components.PresetGrid
import com.headunit.fmradio.ui.theme.RadioTheme

/**
 * The whole screen:
 *
 *   ┌─────────────────────────┬──────────────────────────┐
 *   │ station panel           │ preset grid              │
 *   │ (options gear, band,    │ (LayoutConfig columns    │
 *   │  frequency, RDS,        │                          │
 *   │  ruler, seek buttons)   │  × rows)                 │
 *   └─────────────────────────┴──────────────────────────┘
 *
 * To rearrange the screen, edit this function only. Each block is its own
 * composable in ui/components/.
 */
@Composable
fun RadioScreen(
    state: RadioUiState,
    actions: RadioActions,
    modifier: Modifier = Modifier,
) {
    val colors = RadioTheme.colors
    val dimens = RadioTheme.dimens
    var showMore by remember { mutableStateOf(false) }
    // Saveable: the file picker can make Android recreate the screen.
    var showFirmware by rememberSaveable { mutableStateOf(false) }
    var showAuxChooser by rememberSaveable { mutableStateOf(false) }
    var presetMenuSlot by remember { mutableStateOf<Int?>(null) }
    var logoSlot by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Row(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(dimens.screenPadding),
            horizontalArrangement = Arrangement.spacedBy(dimens.sectionGap),
        ) {
            NowPlayingPanel(
                state = state,
                actions = actions,
                onSettingsClick = { showMore = true },
                modifier = Modifier
                    .weight(LayoutConfig.NOW_PLAYING_WEIGHT)
                    .fillMaxHeight(),
            )
            PresetGrid(
                presets = state.presets,
                onClick = { slot ->
                    if (state.presets.getOrNull(slot) == null) actions.savePreset(slot) else actions.selectPreset(slot)
                },
                onLongClick = { slot -> presetMenuSlot = slot },
                modifier = Modifier
                    .weight(LayoutConfig.PRESET_GRID_WEIGHT)
                    .fillMaxHeight(),
            )
        }
    }

    if (showMore) {
        MoreDialog(
            state = state,
            actions = actions,
            onFirmwareClick = {
                showMore = false
                showFirmware = true
            },
            onAuxAppClick = {
                showMore = false
                showAuxChooser = true
            },
            onDismiss = { showMore = false },
        )
    }

    // Also shown by itself the first time, when no AUX app was recognised.
    if (showAuxChooser || state.aux.askForApp) {
        AuxAppDialog(state = state.aux, actions = actions, onDismiss = { showAuxChooser = false })
    } else if (state.aux.explainBlocked) {
        AuxBlockedDialog(actions = actions)
    }

    // Also shown while an update runs, e.g. after the screen was recreated.
    if (showFirmware || state.firmwareUpdate.update.busy) {
        FirmwareDialog(
            state = state.firmwareUpdate,
            actions = actions,
            onDismiss = { showFirmware = false },
        )
    }

    presetMenuSlot?.let { slot ->
        PresetDialog(
            preset = state.presets.getOrNull(slot),
            onSave = {
                actions.savePreset(slot)
                presetMenuSlot = null
            },
            onRename = { name ->
                actions.renamePreset(slot, name)
                presetMenuSlot = null
            },
            onClear = {
                actions.clearPreset(slot)
                presetMenuSlot = null
            },
            onLogo = {
                presetMenuSlot = null
                logoSlot = slot
            },
            onDismiss = { presetMenuSlot = null },
        )
    }

    logoSlot?.let { slot ->
        val preset = state.presets.getOrNull(slot)
        if (preset == null) {
            logoSlot = null
        } else {
            LogoDialog(preset = preset, search = state.logoSearch, actions = actions, onDismiss = { logoSlot = null })
        }
    }
}

@Preview(name = "Head unit 1024×600", widthDp = 1024, heightDp = 600)
@Composable
private fun RadioScreenPreview() {
    RadioTheme {
        RadioScreen(state = PreviewData.playing, actions = NoRadioActions)
    }
}

@Preview(name = "Head unit 1280×720", widthDp = 1280, heightDp = 720)
@Composable
private fun RadioScreenWidePreview() {
    RadioTheme {
        RadioScreen(state = PreviewData.playing, actions = NoRadioActions)
    }
}

@Preview(name = "Not connected", widthDp = 1024, heightDp = 600)
@Composable
private fun RadioScreenDisconnectedPreview() {
    RadioTheme {
        RadioScreen(state = PreviewData.disconnected, actions = NoRadioActions)
    }
}
