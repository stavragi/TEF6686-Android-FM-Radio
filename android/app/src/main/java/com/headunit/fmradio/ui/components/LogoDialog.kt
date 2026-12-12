package com.headunit.fmradio.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.headunit.fmradio.R
import com.headunit.fmradio.ui.LogoSearchUi
import com.headunit.fmradio.ui.PresetUi
import com.headunit.fmradio.ui.RadioActions
import com.headunit.fmradio.ui.theme.RadioTheme

/**
 * Logo of one preset: the logos found online (tap one to use it), an image
 * file from the head unit, or no logo. Searching starts when it opens.
 */
@Composable
fun LogoDialog(
    preset: PresetUi,
    search: LogoSearchUi,
    actions: RadioActions,
    onDismiss: () -> Unit,
) {
    val colors = RadioTheme.colors
    val type = RadioTheme.typography
    val slot = preset.slot
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { actions.useLogoFile(slot, it) }
    }
    LaunchedEffect(slot) { if (search.slot != slot) actions.findLogos(slot) }
    val close = {
        actions.closeLogos()
        onDismiss()
    }
    val mine = search.slot == slot
    var name by rememberSaveable(slot) { mutableStateOf(preset.name) }
    val searchTyped = { actions.findLogos(slot, name.ifBlank { null }) }

    AlertDialog(
        onDismissRequest = close,
        containerColor = colors.panel,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textPrimary,
        title = {
            Text(
                stringResource(
                    R.string.logo_title,
                    if (preset.name.isNotBlank()) "${preset.name} · ${preset.frequencyText}" else preset.frequencyText,
                ),
            )
        },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Type the station's name when the RDS name finds the wrong logos.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.logo_name_label)) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { searchTyped() }),
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = searchTyped, enabled = !(mine && search.searching)) {
                        Text(stringResource(R.string.logo_search))
                    }
                }
                when {
                    !mine || search.searching -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.logo_searching), style = type.dialogBody)
                    }
                    search.candidates.isEmpty() -> Text(
                        stringResource(R.string.logo_none_found),
                        style = type.dialogBody,
                        color = colors.warning,
                    )
                    else -> {
                        Text(stringResource(R.string.logo_pick), style = type.dialogBody, color = colors.textSecondary)
                        search.candidates.chunked(CANDIDATES_PER_ROW).forEachIndexed { row, chunk ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                chunk.forEachIndexed { col, candidate ->
                                    val index = row * CANDIDATES_PER_ROW + col
                                    Column(
                                        Modifier
                                            .width(CANDIDATE_SIZE)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                actions.useLogo(slot, index)
                                                close()
                                            }
                                            .padding(4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Box(
                                            Modifier
                                                .size(CANDIDATE_SIZE - 8.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(colors.background),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            StationLogo(candidate.path, Modifier.size(CANDIDATE_SIZE - 16.dp), candidate.stationName)
                                        }
                                        Text(
                                            candidate.source,
                                            style = type.label,
                                            color = colors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (mine && search.fileRejected) {
                    Text(stringResource(R.string.logo_file_rejected), style = type.dialogBody, color = colors.warning)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { pickFile.launch(arrayOf("image/*")) },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.logo_from_file)) }
                    if (preset.logoPath != null) {
                        OutlinedButton(
                            onClick = {
                                actions.removeLogo(slot)
                                close()
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.logo_remove)) }
                    }
                }
            }
        },
    )
}

private const val CANDIDATES_PER_ROW = 4
private val CANDIDATE_SIZE = 120.dp
