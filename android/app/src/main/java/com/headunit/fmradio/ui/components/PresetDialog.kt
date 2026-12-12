package com.headunit.fmradio.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.headunit.fmradio.R
import com.headunit.fmradio.ui.LayoutConfig
import com.headunit.fmradio.ui.PresetUi
import com.headunit.fmradio.ui.theme.RadioTheme

/** Long-press menu for a preset tile: save the current station here, rename it, change its logo, or clear it. */
@Composable
fun PresetDialog(
    preset: PresetUi?,
    onSave: () -> Unit,
    onRename: (name: String) -> Unit,
    onClear: () -> Unit,
    onLogo: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = RadioTheme.colors
    var renaming by rememberSaveable(preset?.slot) { mutableStateOf(false) }
    var name by rememberSaveable(preset?.slot) { mutableStateOf(preset?.name.orEmpty()) }
    val title = when {
        preset == null -> stringResource(R.string.preset_empty)
        renaming -> stringResource(R.string.preset_rename_title, preset.frequencyText)
        preset.name.isNotBlank() -> "${preset.name} · ${preset.frequencyText}"
        else -> preset.frequencyText
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textPrimary,
        title = { Text(title) },
        confirmButton = {
            if (renaming) {
                Button(onClick = { onRename(name) }) { Text(stringResource(R.string.save)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
        dismissButton = if (renaming) {
            { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
        } else {
            null
        },
        text = {
            if (renaming && preset != null) {
                NameField(name, onChange = { name = it }, onDone = { onRename(name) })
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.preset_save_here))
                    }
                    if (preset != null) {
                        OutlinedButton(onClick = { renaming = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.preset_rename))
                        }
                        OutlinedButton(onClick = onLogo, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.preset_logo))
                        }
                        OutlinedButton(onClick = onClear, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.preset_clear))
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun NameField(name: String, onChange: (String) -> Unit, onDone: () -> Unit) {
    val focus = remember { FocusRequester() }
    OutlinedTextField(
        value = name,
        onValueChange = { if (it.length <= LayoutConfig.PRESET_NAME_MAX_LENGTH) onChange(it) },
        singleLine = true,
        label = { Text(stringResource(R.string.preset_name_label)) },
        supportingText = { Text(stringResource(R.string.preset_name_hint)) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focus),
    )
    // Opens the keyboard straight away.
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Preview(name = "Preset menu", widthDp = 1024, heightDp = 600)
@Composable
private fun PresetDialogPreview() {
    RadioTheme {
        PresetDialog(
            preset = PresetUi(0, "City FM", "101.8", 101_800, selected = true),
            onSave = {},
            onRename = {},
            onClear = {},
            onLogo = {},
            onDismiss = {},
        )
    }
}
