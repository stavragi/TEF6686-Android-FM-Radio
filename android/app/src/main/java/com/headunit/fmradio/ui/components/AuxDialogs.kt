package com.headunit.fmradio.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.headunit.fmradio.R
import com.headunit.fmradio.source.AuxApp
import com.headunit.fmradio.ui.AuxUi
import com.headunit.fmradio.ui.NoRadioActions
import com.headunit.fmradio.ui.PreviewData
import com.headunit.fmradio.ui.RadioActions
import com.headunit.fmradio.ui.theme.RadioTheme

/** "Which app switches to AUX?": every app on the head unit, the ones that look like AUX first. */
@Composable
fun AuxAppDialog(
    state: AuxUi,
    actions: RadioActions,
    onDismiss: () -> Unit,
) {
    val colors = RadioTheme.colors
    val type = RadioTheme.typography
    LaunchedEffect(Unit) { actions.loadAuxApps() }

    val pick = { app: AuxApp? ->
        actions.chooseAuxApp(app)
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = {
            actions.auxChooserClosed()
            onDismiss()
        },
        containerColor = colors.panel,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textPrimary,
        title = { Text(stringResource(R.string.aux_chooser_title)) },
        confirmButton = {
            TextButton(onClick = {
                actions.auxChooserClosed()
                onDismiss()
            }) { Text(stringResource(R.string.cancel)) }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.aux_chooser_text), style = type.label, color = colors.textSecondary)
                val choices = state.choices
                if (choices == null) {
                    Text(stringResource(R.string.aux_chooser_loading), style = type.dialogBody)
                } else {
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        item { AppRow(stringResource(R.string.aux_chooser_none), null, selected = state.appName == null) { pick(null) } }
                        items(choices, key = { "${it.app.packageName}/${it.app.activityName}" }) { choice ->
                            AppRow(
                                label = choice.app.label,
                                note = if (choice.looksLikeAux) stringResource(R.string.aux_chooser_looks_like) else null,
                                selected = choice.app.label == state.appName,
                            ) { pick(choice.app) }
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun AppRow(label: String, note: String?, selected: Boolean, onClick: () -> Unit) {
    val colors = RadioTheme.colors
    val type = RadioTheme.typography
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Box(Modifier.padding(vertical = 12.dp, horizontal = 4.dp)) {
            Column {
                Text(label, style = type.dialogBody, color = if (selected) colors.accent else colors.textPrimary)
                if (note != null) Text(note, style = type.label, color = colors.accent)
            }
        }
        HorizontalDivider(color = colors.button)
    }
}

/** Shown after Android stopped the radio from coming back from the AUX app. */
@Composable
fun AuxBlockedDialog(actions: RadioActions) {
    val colors = RadioTheme.colors
    AlertDialog(
        onDismissRequest = actions::dismissAuxExplanation,
        containerColor = colors.panel,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textPrimary,
        title = { Text(stringResource(R.string.aux_blocked_title)) },
        text = { Text(stringResource(R.string.aux_blocked_text), style = RadioTheme.typography.dialogBody) },
        confirmButton = { Button(onClick = actions::allowComingBack) { Text(stringResource(R.string.aux_blocked_settings)) } },
        dismissButton = { TextButton(onClick = actions::dismissAuxExplanation) { Text(stringResource(R.string.not_now)) } },
    )
}

@Preview(name = "AUX: choose app", widthDp = 1024, heightDp = 600)
@Composable
private fun AuxAppDialogPreview() {
    RadioTheme { AuxAppDialog(PreviewData.auxChoosing, NoRadioActions, onDismiss = {}) }
}

@Preview(name = "AUX: blocked", widthDp = 1024, heightDp = 600)
@Composable
private fun AuxBlockedDialogPreview() {
    RadioTheme { AuxBlockedDialog(NoRadioActions) }
}
