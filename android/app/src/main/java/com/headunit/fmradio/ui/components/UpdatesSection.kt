package com.headunit.fmradio.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.headunit.fmradio.BuildConfig
import com.headunit.fmradio.R
import com.headunit.fmradio.data.update.AppInstallState
import com.headunit.fmradio.data.update.CheckState
import com.headunit.fmradio.data.update.DownloadFailure
import com.headunit.fmradio.ui.RadioActions
import com.headunit.fmradio.ui.UpdatesUi
import com.headunit.fmradio.ui.theme.RadioTheme
import kotlin.math.roundToInt

/** Radio options: newer app or radio firmware on GitHub, and installing them. */
@Composable
internal fun UpdatesSection(
    updates: UpdatesUi,
    connected: Boolean,
    actions: RadioActions,
    onGetFirmware: () -> Unit,
) {
    val colors = RadioTheme.colors
    val type = RadioTheme.typography

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.upd_section), style = type.label, color = colors.textSecondary)

        when (val check = updates.check) {
            CheckState.Idle, CheckState.Checking -> Text(stringResource(R.string.upd_checking), style = type.dialogBody)
            is CheckState.Failed -> {
                UpdateRow(
                    text = stringResource(R.string.upd_check_failed, failureText(check.failure)),
                    color = colors.warning,
                    button = stringResource(R.string.upd_retry),
                    onClick = { actions.checkForUpdates(true) },
                )
                Detail(check.detail)
            }
            is CheckState.Ready -> {
                AppRow(updates, actions)
                if (connected && updates.firmwareVersion != null) {
                    if (updates.firmwareAvailable) {
                        UpdateRow(
                            text = stringResource(R.string.upd_fw_available, updates.firmwareVersion),
                            color = colors.accent,
                            button = stringResource(R.string.upd_get),
                            onClick = onGetFirmware,
                        )
                    } else {
                        Text(
                            stringResource(R.string.upd_fw_current, updates.firmwareVersion),
                            style = type.dialogBody,
                        )
                    }
                }
                TextButton(onClick = { actions.checkForUpdates(true) }) { Text(stringResource(R.string.upd_check_again)) }
            }
        }
    }
}

@Composable
private fun AppRow(updates: UpdatesUi, actions: RadioActions) {
    val colors = RadioTheme.colors
    val type = RadioTheme.typography
    val latest = updates.appVersion

    when (val app = updates.app) {
        is AppInstallState.Downloading -> {
            Text(stringResource(R.string.upd_app_downloading, (app.fraction * 100).roundToInt()), style = type.dialogBody)
            LinearProgressIndicator(
                progress = { app.fraction },
                modifier = Modifier.fillMaxWidth(),
                color = colors.accent,
                trackColor = colors.button,
            )
        }
        AppInstallState.Installing -> Text(stringResource(R.string.upd_app_installing), style = type.dialogBody)
        AppInstallState.NeedsPermission -> UpdateRow(
            text = stringResource(R.string.upd_app_permission),
            color = colors.warning,
            button = stringResource(R.string.aux_allow),
            onClick = actions::allowAppInstalls,
        )
        is AppInstallState.Failed -> {
            UpdateRow(
            text = stringResource(
                R.string.upd_app_failed,
                app.failure?.let { failureText(it) } ?: app.detail,
            ),
            color = colors.warning,
            button = stringResource(R.string.upd_retry),
            onClick = actions::installAppUpdate,
            )
            Detail(app.detail)
        }
        AppInstallState.Idle -> when {
            latest == null -> Text(stringResource(R.string.upd_app_none), style = type.dialogBody)
            updates.appAvailable -> UpdateRow(
                text = stringResource(R.string.upd_app_available, latest, BuildConfig.VERSION_NAME),
                color = colors.accent,
                button = stringResource(R.string.upd_install),
                onClick = actions::installAppUpdate,
            )
            else -> Text(stringResource(R.string.upd_app_current, BuildConfig.VERSION_NAME), style = type.dialogBody)
        }
    }
}

/** The technical reason, small, so it can be reported. */
@Composable
internal fun Detail(detail: String) {
    if (detail.isNotBlank()) {
        Text(detail, style = RadioTheme.typography.label, color = RadioTheme.colors.textSecondary)
    }
}

@Composable
private fun UpdateRow(text: String, color: Color, button: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text, style = RadioTheme.typography.dialogBody, color = color, modifier = Modifier.weight(1f))
        Button(onClick = onClick) { Text(button) }
    }
}

@Composable
internal fun failureText(failure: DownloadFailure): String = stringResource(
    when (failure) {
        DownloadFailure.NoConnection -> R.string.upd_fail_connection
        DownloadFailure.Certificate -> R.string.upd_fail_certificate
        DownloadFailure.Server -> R.string.upd_fail_server
        DownloadFailure.Corrupt -> R.string.upd_fail_corrupt
    },
)
