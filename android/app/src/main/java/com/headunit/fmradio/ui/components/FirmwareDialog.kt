package com.headunit.fmradio.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.headunit.fmradio.R
import com.headunit.fmradio.data.firmware.FirmwareProblem
import com.headunit.fmradio.data.firmware.UpdateFailure
import com.headunit.fmradio.data.firmware.UpdateState
import com.headunit.fmradio.data.update.CheckState
import com.headunit.fmradio.data.update.FirmwareDownloadState
import com.headunit.fmradio.ui.FirmwareUi
import com.headunit.fmradio.ui.NoRadioActions
import com.headunit.fmradio.ui.PreviewData
import com.headunit.fmradio.ui.RadioActions
import com.headunit.fmradio.ui.theme.RadioTheme
import kotlin.math.roundToInt

/**
 * Firmware update for the XIAO: install the firmware built into the app, or
 * a .bin file from storage. Can't be closed while an update is running.
 */
@Composable
fun FirmwareDialog(
    state: FirmwareUi,
    actions: RadioActions,
    onDismiss: () -> Unit,
) {
    val colors = RadioTheme.colors
    val type = RadioTheme.typography
    val update = state.update
    val busy = update.busy
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) actions.checkFirmwareFile(uri)
    }
    val close = {
        if (!busy) {
            actions.closeFirmware()
            onDismiss()
        }
    }
    val installed = state.installed.ifEmpty { stringResource(R.string.fw_unknown) }

    AlertDialog(
        onDismissRequest = close,
        properties = DialogProperties(dismissOnBackPress = !busy, dismissOnClickOutside = !busy),
        containerColor = colors.panel,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textPrimary,
        title = { Text(stringResource(R.string.fw_title)) },
        confirmButton = {
            when {
                update is UpdateState.Sending ->
                    TextButton(onClick = actions::cancelFirmwareUpdate) { Text(stringResource(R.string.cancel)) }
                !busy -> TextButton(onClick = close) { Text(stringResource(R.string.close)) }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.fw_installed, installed), style = type.dialogBody)

                when (update) {
                    is UpdateState.Sending ->
                        Progress(update.fraction, stringResource(R.string.fw_sending, (update.fraction * 100).roundToInt()))
                    UpdateState.Installing -> Progress(null, stringResource(R.string.fw_installing))
                    UpdateState.Restarting -> Progress(null, stringResource(R.string.fw_restarting))
                    is UpdateState.Done ->
                        Text(stringResource(R.string.fw_done, update.version), style = type.dialogBody, color = colors.accent)
                    is UpdateState.Failed -> Text(failureText(update), style = type.dialogBody, color = colors.warning)
                    UpdateState.Idle -> Unit
                }

                if (!busy && update !is UpdateState.Done) {
                    Choices(state, actions, onChooseFile = {
                        // Coming back from the file picker shouldn't switch the head unit to AUX again.
                        actions.skipAuxOnNextReturn()
                        pickFile.launch(arrayOf("*/*"))
                    })
                }
            }
        },
    )
}

@Composable
private fun Choices(state: FirmwareUi, actions: RadioActions, onChooseFile: () -> Unit) {
    val colors = RadioTheme.colors
    val type = RadioTheme.typography

    if (!state.supported) {
        val reason = if (state.connected) R.string.fw_not_supported else R.string.fw_not_connected
        Text(stringResource(reason), style = type.label, color = colors.warning)
        return
    }

    state.bundledVersion?.let { version ->
        ChoiceRow(
            text = stringResource(R.string.fw_in_app, version),
            button = stringResource(if (version == state.installed) R.string.fw_reinstall else R.string.fw_install),
            highlight = state.updateAvailable,
            onClick = { actions.installFirmware(fromApp = true) },
        )
    }

    OnlineChoice(state, actions)

    OutlinedButton(onClick = onChooseFile, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.fw_choose_file))
    }

    val name = state.fileName
    val version = state.fileVersion
    if (name != null) {
        if (version == null) {
            Text(
                stringResource(R.string.fw_file_problem, name, problemText(state.fileProblem)),
                style = type.label,
                color = colors.warning,
            )
        } else {
            ChoiceRow(
                text = stringResource(R.string.fw_file, name, version, state.fileSizeKb),
                button = stringResource(if (version == state.installed) R.string.fw_reinstall else R.string.fw_install),
                highlight = false,
                onClick = { actions.installFirmware(fromApp = false) },
            )
        }
    }

    Text(stringResource(R.string.fw_note), style = type.label, color = colors.textSecondary)
}

/** Firmware from GitHub: check, download (it then shows as the picked file), or say why not. */
@Composable
private fun OnlineChoice(state: FirmwareUi, actions: RadioActions) {
    val colors = RadioTheme.colors
    val type = RadioTheme.typography
    when (val download = state.onlineDownload) {
        is FirmwareDownloadState.Downloading -> {
            Text(stringResource(R.string.fw_online_downloading, (download.fraction * 100).roundToInt()), style = type.dialogBody)
            LinearProgressIndicator(
                progress = { download.fraction },
                modifier = Modifier.fillMaxWidth(),
                color = colors.accent,
                trackColor = colors.button,
            )
            return
        }
        is FirmwareDownloadState.Failed -> {
            Text(
            stringResource(
                R.string.fw_online_failed,
                download.failure?.let { failureText(it) } ?: stringResource(R.string.upd_fail_corrupt),
            ),
            style = type.label,
            color = colors.warning,
            )
            Detail(download.detail)
        }
        FirmwareDownloadState.Ready -> return // shown below as the picked file
        FirmwareDownloadState.Idle -> Unit
    }
    val version = state.onlineVersion
    when {
        version != null -> ChoiceRow(
            text = stringResource(R.string.fw_online, version),
            button = stringResource(R.string.fw_online_download),
            highlight = state.onlineNewer,
            onClick = actions::downloadFirmwareUpdate,
        )
        state.onlineCheck is CheckState.Checking -> Text(stringResource(R.string.upd_checking), style = type.label)
        state.onlineCheck is CheckState.Failed -> {
            val failed = state.onlineCheck as CheckState.Failed
            Text(
                stringResource(R.string.upd_check_failed, failureText(failed.failure)),
                style = type.label,
                color = colors.warning,
            )
            Detail(failed.detail)
            OutlinedButton(onClick = { actions.checkForUpdates(true) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.upd_retry))
            }
        }
        else -> OutlinedButton(onClick = { actions.checkForUpdates(true) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.fw_online_check))
        }
    }
}

@Composable
private fun ChoiceRow(text: String, button: String, highlight: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text,
            style = RadioTheme.typography.dialogBody,
            color = if (highlight) RadioTheme.colors.accent else Color.Unspecified,
            modifier = Modifier.weight(1f),
        )
        Button(onClick = onClick) { Text(button) }
    }
}

/** [fraction] null shows a moving bar (step with no known length). */
@Composable
private fun Progress(fraction: Float?, label: String) {
    val colors = RadioTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = RadioTheme.typography.dialogBody)
        if (fraction == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.accent, trackColor = colors.button)
        } else {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
                color = colors.accent,
                trackColor = colors.button,
            )
        }
        Text(stringResource(R.string.fw_keep_plugged), style = RadioTheme.typography.label, color = colors.textSecondary)
    }
}

@Composable
private fun problemText(problem: FirmwareProblem?): String = stringResource(
    when (problem) {
        null, FirmwareProblem.Unreadable -> R.string.fw_problem_unreadable
        FirmwareProblem.NotFirmware -> R.string.fw_problem_not_firmware
        FirmwareProblem.TooBig -> R.string.fw_problem_too_big
        FirmwareProblem.WrongChip -> R.string.fw_problem_wrong_chip
        FirmwareProblem.NotAppImage -> R.string.fw_problem_not_app
        FirmwareProblem.NotThisProject -> R.string.fw_problem_not_this_project
        FirmwareProblem.WrongBoard -> R.string.fw_problem_wrong_board
    },
)

@Composable
private fun failureText(failed: UpdateState.Failed): String = when (failed.failure) {
    UpdateFailure.NotConnected -> stringResource(R.string.fw_failed_not_connected)
    UpdateFailure.Rejected -> stringResource(R.string.fw_failed_rejected, failed.detail)
    UpdateFailure.NoReply -> stringResource(R.string.fw_failed_no_reply)
    UpdateFailure.Cancelled -> stringResource(R.string.fw_failed_cancelled)
    UpdateFailure.RolledBack -> stringResource(R.string.fw_failed_rolled_back, failed.detail)
    UpdateFailure.DidNotRestart -> stringResource(R.string.fw_failed_no_restart)
}

@Preview(name = "Firmware: choose", widthDp = 1024, heightDp = 600)
@Composable
private fun FirmwareDialogPreview() {
    PreviewData.WithActivityResults {
        RadioTheme { FirmwareDialog(PreviewData.firmwareChoose, NoRadioActions, onDismiss = {}) }
    }
}

@Preview(name = "Firmware: sending", widthDp = 1024, heightDp = 600)
@Composable
private fun FirmwareDialogSendingPreview() {
    PreviewData.WithActivityResults {
        RadioTheme { FirmwareDialog(PreviewData.firmwareSending, NoRadioActions, onDismiss = {}) }
    }
}

@Preview(name = "Firmware: rolled back", widthDp = 1024, heightDp = 600)
@Composable
private fun FirmwareDialogFailedPreview() {
    PreviewData.WithActivityResults {
        RadioTheme { FirmwareDialog(PreviewData.firmwareRolledBack, NoRadioActions, onDismiss = {}) }
    }
}
