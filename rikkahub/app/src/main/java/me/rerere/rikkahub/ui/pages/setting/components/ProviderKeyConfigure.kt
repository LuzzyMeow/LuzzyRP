package me.rerere.rikkahub.ui.pages.setting.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.ai.provider.ProviderKeyEntry
import me.rerere.ai.provider.ProviderKeyRuntime
import me.rerere.ai.provider.ProviderKeyUsage
import me.rerere.ai.provider.ProviderProtocol
import me.rerere.ai.provider.ProviderSetting
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.DragDropHorizontal
import me.rerere.hugeicons.stroke.Refresh03
import me.rerere.hugeicons.stroke.View
import me.rerere.hugeicons.stroke.ViewOff
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.ui.longPressReorder
import org.koin.compose.koinInject
import sh.calvin.reorderable.ReorderableColumn
import sh.calvin.reorderable.ReorderableItem
import java.util.Locale
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import kotlin.uuid.Uuid

@Composable
fun ProviderKeyEntriesEditor(
    provider: ProviderSetting.OpenAI,
    onEdit: (ProviderSetting.OpenAI) -> Unit,
    protocols: List<ProviderProtocol> = ProviderProtocol.entries,
    modifier: Modifier = Modifier,
) {
    val runtime: ProviderKeyRuntime = koinInject()
    val usage by runtime.usage.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    fun editEntries(transform: (List<ProviderKeyEntry>) -> List<ProviderKeyEntry>) {
        onEdit(provider.copy(keyEntries = transform(provider.keyEntries)))
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = stringResource(R.string.provider_multi_key_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(R.string.provider_multi_key_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (provider.keyEntries.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            ) {
                Text(
                    text = stringResource(R.string.provider_key_empty),
                    modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            ReorderableColumn(
                list = provider.keyEntries,
                onSettle = { fromIndex, toIndex ->
                    editEntries { entries ->
                        entries.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
                    }
                },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { index, entry, isDragging ->
                key(entry.id) {
                    ReorderableItem(modifier = Modifier.fillMaxWidth()) {
                        val used = usage[runtimeKey(provider.id, entry.id)] ?: ProviderKeyUsage()
                        ProviderKeyCard(
                            index = index,
                            entry = entry,
                            usage = used,
                            protocols = protocols,
                            dragModifier = longPressReorder(isDragging = isDragging),
                            onEdit = { next ->
                                editEntries { entries ->
                                    entries.map { if (it.id == entry.id) next else it }
                                }
                            },
                            onDelete = {
                                editEntries { entries -> entries.filterNot { it.id == entry.id } }
                            },
                            onResetUsage = {
                                scope.launch { runtime.reset(provider.id, entry.id) }
                            },
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            if (provider.keyEntries.isEmpty() && provider.apiKey.isNotBlank()) {
                TextButton(
                    onClick = {
                        val imported = provider.apiKey
                            .split(Regex("[\\s,]+"))
                            .map(String::trim)
                            .filter(String::isNotBlank)
                            .distinct()
                            .map { ProviderKeyEntry(key = it) }
                        onEdit(provider.copy(keyEntries = imported, apiKey = ""))
                    }
                ) {
                    Text(stringResource(R.string.provider_key_import_legacy))
                }
            }
            OutlinedButton(
                onClick = {
                    editEntries { entries -> entries + ProviderKeyEntry() }
                }
            ) {
                Icon(HugeIcons.Add01, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.provider_key_add))
            }
        }

        if (provider.keyEntries.isEmpty() && provider.apiKey.isNotBlank()) {
            Text(
                text = stringResource(R.string.provider_key_legacy_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProviderKeyCard(
    index: Int,
    entry: ProviderKeyEntry,
    usage: ProviderKeyUsage,
    protocols: List<ProviderProtocol>,
    dragModifier: Modifier,
    onEdit: (ProviderKeyEntry) -> Unit,
    onDelete: () -> Unit,
    onResetUsage: () -> Unit,
) {
    var keyVisible by remember(entry.id) { mutableStateOf(false) }
    var protocolExpanded by remember(entry.id) { mutableStateOf(false) }
    var spendText by remember(entry.id) {
        mutableStateOf(entry.spendLimit.takeIf { it > 0.0 }?.toString().orEmpty())
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            1.dp,
            if (entry.enabled) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Text(
                        text = (index + 1).toString(),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                Box(
                    modifier = dragModifier.size(36.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        HugeIcons.DragDropHorizontal,
                        contentDescription = stringResource(R.string.provider_multi_key_desc),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = protocolLabel(entry.protocol),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.provider_key_enabled),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Switch(
                    checked = entry.enabled,
                    onCheckedChange = { onEdit(entry.copy(enabled = it)) },
                )
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(
                        HugeIcons.Delete01,
                        contentDescription = stringResource(R.string.provider_key_delete),
                        modifier = Modifier.size(17.dp),
                    )
                }
            }

            OutlinedTextField(
                value = entry.key,
                onValueChange = { onEdit(entry.copy(key = it.trim())) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.provider_key_value)) },
                singleLine = true,
                visualTransformation = if (keyVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = { keyVisible = !keyVisible }) {
                        Icon(
                            if (keyVisible) HugeIcons.ViewOff else HugeIcons.View,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.provider_key_protocol),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box {
                    OutlinedButton(onClick = { protocolExpanded = true }) {
                        Text(protocolLabel(entry.protocol))
                    }
                    DropdownMenu(
                        expanded = protocolExpanded,
                        onDismissRequest = { protocolExpanded = false },
                    ) {
                        protocols.forEach { protocol ->
                            DropdownMenuItem(
                                text = { Text(protocolLabel(protocol)) },
                                onClick = {
                                    protocolExpanded = false
                                    onEdit(entry.copy(protocol = protocol))
                                },
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = entry.maxConcurrency.takeIf { it > 0 }?.toString().orEmpty(),
                    onValueChange = { value ->
                        onEdit(
                            entry.copy(
                                maxConcurrency = value.filter(Char::isDigit).toIntOrNull() ?: 0
                            )
                        )
                    },
                    modifier = Modifier.weight(1f),
                    label = { Text(stringResource(R.string.provider_key_concurrency)) },
                    placeholder = { Text("0") },
                    supportingText = { Text(stringResource(R.string.provider_key_concurrency_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    value = spendText,
                    onValueChange = { value ->
                        val normalized = value.filter { it.isDigit() || it == '.' }.take(12)
                        spendText = normalized
                        onEdit(entry.copy(spendLimit = normalized.toDoubleOrNull() ?: 0.0))
                    },
                    modifier = Modifier.weight(1f),
                    label = { Text(stringResource(R.string.provider_key_spend_limit)) },
                    placeholder = { Text("0") },
                    supportingText = { Text(stringResource(R.string.provider_key_spend_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }

            if (usage.requests > 0 || entry.spendLimit > 0.0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                R.string.provider_key_spent,
                                String.format(Locale.US, "%.4f", usage.spentUsd),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Text(
                            text = stringResource(
                                R.string.provider_key_usage,
                                usage.requests,
                                usage.promptTokens + usage.completionTokens,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onResetUsage) {
                        Icon(HugeIcons.Refresh03, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.provider_key_reset_usage))
                    }
                }
            }
        }
    }
}

@Composable
private fun protocolLabel(protocol: ProviderProtocol): String = stringResource(
    when (protocol) {
        ProviderProtocol.OPENAI_CHAT -> R.string.provider_protocol_openai_chat
        ProviderProtocol.OPENAI_RESPONSES -> R.string.provider_protocol_openai_responses
        ProviderProtocol.ANTHROPIC -> R.string.provider_protocol_anthropic
        ProviderProtocol.GEMINI -> R.string.provider_protocol_gemini
    }
)

private fun runtimeKey(providerId: Uuid, keyId: Uuid): String = "$providerId/$keyId"
