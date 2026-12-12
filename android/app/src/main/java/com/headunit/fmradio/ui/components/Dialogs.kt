package com.headunit.fmradio.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import android.os.Build
import com.headunit.fmradio.BuildConfig
import com.headunit.fmradio.R
import com.headunit.fmradio.data.RadioActivity
import com.headunit.fmradio.data.SignalReading
import com.headunit.fmradio.ui.AuxUi
import com.headunit.fmradio.ui.LayoutConfig
import com.headunit.fmradio.ui.RadioActions
import com.headunit.fmradio.ui.RadioUiState
import com.headunit.fmradio.ui.theme.RadioTheme
import kotlin.math.roundToInt

/** Options that don't fit on the main screen: scan, mute, mono, signal details, tuner level, AUX input, firmware, versions. */
@Composable
fun MoreDialog(
    state: RadioUiState,
    actions: RadioActions,
    onFirmwareClick: () -> Unit,
    onAuxAppClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Look for updates on GitHub each time Radio options open (at most every 10 minutes).
    LaunchedEffect(Unit) { actions.checkForUpdates(false) }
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
                state.dsp?.let { dsp ->
                    SettingSwitch(stringResource(R.string.sound_processing), dsp, state.ready, actions::setSoundProcessing)
                }
                state.patchMode?.let { mode ->
                    PatchChoice(mode, state.patchForcing, state.connected, actions::setPatch)
                }

                if (state.ready) SignalSection(state.signal)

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

                UpdatesSection(
                    updates = state.updates,
                    connected = state.firmwareUpdate.supported,
                    actions = actions,
                    onGetFirmware = {
                        actions.downloadFirmwareUpdate()
                        onFirmwareClick()
                    },
                )

                Text(
                    stringResource(R.string.app_version_android, BuildConfig.VERSION_NAME, Build.VERSION.RELEASE),
                    style = type.label,
                    color = colors.textSecondary,
                )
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

/** Live signal values behind the bars, to judge reception and antenna changes. */
@Composable
private fun SignalSection(signal: SignalReading?) {
    val colors = RadioTheme.colors
    val type = RadioTheme.typography

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.signal_section), style = type.label, color = colors.textSecondary)
        val noise = signal?.noisePct
        val multipath = signal?.multipathPct
        Text(
            when {
                signal == null -> stringResource(R.string.signal_none)
                noise == null || multipath == null -> stringResource(R.string.signal_level_only, signal.levelDbuv.roundToInt())
                else -> stringResource(
                    R.string.signal_values,
                    signal.levelDbuv.roundToInt(),
                    noise.roundToInt(),
                    multipath.roundToInt(),
                )
            },
            style = type.dialogBody,
        )
        val offset = signal?.offsetKhz
        val bandwidth = signal?.bandwidthKhz
        if (offset != null && bandwidth != null) {
            // A station far from 0 kHz offset means the tuner sits beside it (wrong clock or tuning).
            Text(
                stringResource(R.string.signal_tuning, offset, bandwidth.roundToInt()),
                style = type.label,
                color = colors.textSecondary,
            )
        }
        if (signal != null) {
            val limit = signalLimit(signal)
            Text(
                stringResource(
                    when (limit) {
                        null -> R.string.signal_clean
                        SignalLimit.Level -> R.string.signal_limit_level
                        SignalLimit.Multipath -> R.string.signal_limit_multipath
                        SignalLimit.Noise -> R.string.signal_limit_noise
                    },
                ),
                style = type.label,
                color = if (limit == null) colors.accent else colors.warning,
            )
        }
        Text(stringResource(R.string.signal_hint), style = type.label, color = colors.textSecondary)
    }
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
        val hint = when {
            aux.blocked -> stringResource(R.string.aux_blocked_short)
            hasApp && !aux.hidesAuxScreen -> stringResource(R.string.aux_hide_hint)
            else -> null
        }
        if (hint != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    hint,
                    style = type.label,
                    color = if (aux.blocked) colors.warning else colors.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = actions::allowComingBack) { Text(stringResource(R.string.aux_allow)) }
            }
        }
    }
}

/** NXP patch: off, automatic, and (firmware 0.3.5+) forcing 102 or 205 to test which suits the chip. */
@Composable
private fun PatchChoice(mode: Int, forcing: Boolean, enabled: Boolean, onChoose: (Int) -> Unit) {
    val modes = if (forcing) listOf(0, 1, 102, 205) else listOf(0, 1)
    Column {
        Text(stringResource(R.string.nxp_patch), style = RadioTheme.typography.dialogBody)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            modes.forEach { m ->
                FilterChip(
                    selected = m == mode,
                    onClick = { if (m != mode) onChoose(m) },
                    enabled = enabled,
                    label = {
                        Text(
                            when (m) {
                                0 -> stringResource(R.string.patch_off)
                                1 -> stringResource(R.string.patch_auto)
                                else -> m.toString()
                            },
                        )
                    },
                )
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
