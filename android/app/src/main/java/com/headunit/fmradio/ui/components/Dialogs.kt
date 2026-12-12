package com.headunit.fmradio.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.headunit.fmradio.R
import com.headunit.fmradio.data.RadioActivity
import com.headunit.fmradio.ui.AuxUi
import com.headunit.fmradio.ui.LayoutConfig
import com.headunit.fmradio.ui.PresetUi
import com.headunit.fmradio.ui.RadioActions
import com.headunit.fmradio.ui.RadioUiState
import com.headunit.fmradio.ui.theme.RadioTheme
import kotlin.math.roundToInt

/** Options that don't fit on the main screen: scan, mute, mono, tuner level, AUX input, firmware, device info. */
@Composable
fun MoreDialog(
    state: RadioUiState,
    actions: RadioActions,
    onFirmwareClick: () -> Unit,
    onAuxAppClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = RadioTheme.colors
    val type = RadioTheme.typography

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textPrimary,
        title = { Text(stringResource(R.string.more_title)) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (!state.connected) {
                    OutlinedButton(onClick = actions::reconnect, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.reconnect))
                    }
                }

                if (state.activity == RadioActivity.Scanning) {
                    OutlinedButton(onClick = actions::stopScan, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.stop_scan))
                    }
                } else {
                    OutlinedButton(onClick = actions::scan, enabled = state.ready, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.scan_band))
                    }
                }

                SettingSwitch(stringResource(R.string.mute), state.mute, state.ready, actions::setMute)
                SettingSwitch(stringResource(R.string.forced_mono), state.mono, state.ready, actions::setMono)

                var level by remember(state.volumeDb) { mutableFloatStateOf(state.volumeDb.toFloat()) }
                Column {
                    Text(stringResource(R.string.tuner_level, level.roundToInt()), style = type.dialogBody)
                    Slider(
                        value = level,
                        onValueChange = { level = it },
                        onValueChangeFinished = { actions.setVolume(level.roundToInt()) },
                        valueRange = LayoutConfig.VOLUME_MIN_DB.toFloat()..LayoutConfig.VOLUME_MAX_DB.toFloat(),
                        steps = LayoutConfig.VOLUME_MAX_DB - LayoutConfig.VOLUME_MIN_DB - 1,
                        enabled = state.ready,
                    )
                }

                AuxSection(
                    aux = state.aux,
                    actions = actions,
                    onAuxAppClick = onAuxAppClick,
                    onSwitchNow = {
                        onDismiss()
                        actions.switchToAuxNow()
                    },
                )

                if (state.connected) {
                    val fw = state.firmwareUpdate
                    OutlinedButton(onClick = onFirmwareClick, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            if (fw.updateAvailable) {
                                stringResource(R.string.fw_open_available, fw.bundledVersion.orEmpty())
                            } else {
                                stringResource(R.string.fw_open)
                            },
                        )
                    }
                }

                if (state.firmware.isNotEmpty()) {
                    Text(
                        stringResource(R.string.device_info, state.firmware, state.chipVersion),
                        style = type.label,
                        color = colors.textSecondary,
                    )
                }
                if (state.chipMessage.isNotEmpty()) {
                    Text(state.chipMessage, style = type.label, color = colors.warning)
                }
            }
        },
    )
}

/** Head unit audio input: switch to AUX by itself, which app does it, switch now. */
@Composable
private fun AuxSection(
    aux: AuxUi,
    actions: RadioActions,
    onAuxAppClick: () -> Unit,
    onSwitchNow: () -> Unit,
) {
    val colors = RadioTheme.colors
    val type = RadioTheme.typography
    val hasApp = aux.appName != null

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.aux_section), style = type.label, color = colors.textSecondary)
        SettingSwitch(stringResource(R.string.aux_auto_switch), aux.autoSwitch, hasApp, actions::setAuxAutoSwitch)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (hasApp) stringResource(R.string.aux_app, aux.appName.orEmpty()) else stringResource(R.string.aux_app_none),
                style = type.dialogBody,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onAuxAppClick) {
                Text(stringResource(if (hasApp) R.string.aux_change else R.string.aux_choose))
            }
        }
        OutlinedButton(onClick = onSwitchNow, enabled = hasApp, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.aux_switch_now))
        }
        if (aux.blocked) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.aux_blocked_short),
                    style = type.label,
                    color = colors.warning,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = actions::allowComingBack) { Text(stringResource(R.string.aux_allow)) }
            }
        }
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = RadioTheme.typography.dialogBody, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/** Long-press menu for a preset tile. */
@Composable
fun PresetDialog(
    preset: PresetUi?,
    onSave: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = RadioTheme.colors
    val title = when {
        preset == null -> stringResource(R.string.preset_empty)
        preset.name.isNotBlank() -> "${preset.name} · ${preset.frequencyText}"
        else -> preset.frequencyText
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textPrimary,
        title = { Text(title) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.preset_save_here))
                }
                if (preset != null) {
                    OutlinedButton(onClick = onClear, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.preset_clear))
                    }
                }
            }
        },
    )
}
