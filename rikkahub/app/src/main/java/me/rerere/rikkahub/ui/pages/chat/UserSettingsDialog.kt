package me.rerere.rikkahub.ui.pages.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.model.NarrativePerspective
import me.rerere.rikkahub.ui.components.ui.UIAvatar

@Composable
fun UserSettingsDialog(
    settings: DisplaySetting,
    onDismiss: () -> Unit,
    onSave: (DisplaySetting) -> Unit,
    firstSetup: Boolean = false,
) {
    var avatar by remember(settings) { mutableStateOf(settings.userAvatar) }
    var nickname by remember(settings) { mutableStateOf(settings.userNickname) }
    var perspective by remember(settings) { mutableStateOf(settings.userNarrativePerspective) }
    var preferences by remember(settings) { mutableStateOf(settings.userPreferences) }
    var details by remember(settings) { mutableStateOf(settings.userDescription) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (firstSetup) {
                        R.string.luzzy_user_settings_first_title
                    } else {
                        R.string.luzzy_user_settings_title
                    }
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (firstSetup) {
                    Text(
                        text = stringResource(R.string.luzzy_user_settings_first_desc),
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                UIAvatar(
                    name = nickname.ifBlank { "User" },
                    value = avatar,
                    onUpdate = { avatar = it },
                    modifier = Modifier.size(76.dp),
                )
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { nickname = it },
                    label = { Text(stringResource(R.string.luzzy_user_settings_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    NarrativePerspective.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = perspective == option,
                            onClick = { perspective = option },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = NarrativePerspective.entries.size,
                            ),
                        ) {
                            Text(
                                when (option) {
                                    NarrativePerspective.SECOND_PERSON -> stringResource(R.string.luzzy_user_settings_second_person)
                                    NarrativePerspective.THIRD_PERSON -> stringResource(R.string.luzzy_user_settings_third_person)
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = preferences,
                    onValueChange = { preferences = it },
                    label = { Text(stringResource(R.string.luzzy_user_settings_preferences)) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text(stringResource(R.string.luzzy_user_settings_details)) },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        settings.copy(
                            userAvatar = avatar,
                            userNickname = nickname,
                            userNarrativePerspective = perspective,
                            userPreferences = preferences,
                            userDescription = details,
                        )
                    )
                }
            ) {
                Text(stringResource(R.string.luzzy_user_settings_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.luzzy_user_settings_cancel))
            }
        },
    )
}
