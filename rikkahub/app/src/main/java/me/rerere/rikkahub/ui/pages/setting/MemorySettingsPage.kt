package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.ai.provider.ModelType
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Brain02
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.Refresh01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.computeRpMemoryCompression
import me.rerere.rikkahub.data.model.RpMemoryEntry
import me.rerere.rikkahub.data.model.RpMemoryMode
import me.rerere.rikkahub.data.repository.rpMemoryStats
import me.rerere.rikkahub.ui.components.ai.ModelField
import me.rerere.rikkahub.ui.components.ai.ModelListSheet
import me.rerere.rikkahub.ui.components.ai.rememberModelListState
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.CardGroupValue
import me.rerere.ui.components.Select
import me.rerere.rikkahub.ui.components.ui.switchItem
import me.rerere.rikkahub.ui.theme.CustomColors
import org.koin.androidx.compose.koinViewModel
import kotlin.math.roundToInt

@Composable
fun MemorySettingsPage(
    initialConversationId: String? = null,
    vm: MemorySettingsVM = koinViewModel(),
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val memories by vm.memories.collectAsStateWithLifecycle()
    val conversationOptions by vm.conversationOptions.collectAsStateWithLifecycle()
    val selectedConversation by vm.selectedConversation.collectAsStateWithLifecycle()
    val selectedConversationId by vm.selectedConversationId.collectAsStateWithLifecycle()
    val currentConversationTitle = selectedConversation?.title?.takeIf { it.isNotBlank() }
    val context = LocalContext.current
    val progress by vm.progress.collectAsStateWithLifecycle()
    LaunchedEffect(initialConversationId) {
        initialConversationId?.let(vm::selectConversation)
    }
    val selectedMemories = remember(memories, selectedConversation) {
        selectedConversation?.let { conversation ->
            memories.filter { it.conversationId == conversation.id.toString() }
        }.orEmpty()
    }
    val stats = remember(selectedMemories) { selectedMemories.rpMemoryStats() }
    val messageById = remember(selectedConversation) {
        selectedConversation?.currentMessages
            ?.associateBy { it.id.toString() }
            .orEmpty()
    }
    val compression = remember(selectedConversation, selectedMemories, settings.rpMemory.summaryKeepFloors) {
        selectedConversation?.let { conversation ->
            computeRpMemoryCompression(
                messages = conversation.currentMessages,
                entries = selectedMemories,
                keepFloors = settings.rpMemory.summaryKeepFloors,
            )
        }
    }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var confirmClear by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<RpMemoryEntry?>(null) }

    val summaryModel = rememberModelListState(
        modelId = settings.memoryModelId ?: settings.chatModelId,
        providers = settings.providers,
        type = ModelType.CHAT,
    )
    val embeddingModel = rememberModelListState(
        modelId = settings.rpMemory.embeddingModelId,
        providers = settings.providers,
        type = ModelType.EMBEDDING,
    )

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.luzzy_memory_clear_confirm_title)) },
            text = { Text(stringResource(R.string.luzzy_memory_clear_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.clearAll()
                        confirmClear = false
                    }
                ) {
                    Text(stringResource(R.string.luzzy_memory_clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(stringResource(R.string.luzzy_memory_cancel))
                }
            },
        )
    }

    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.luzzy_memory_delete_title)) },
            text = { Text(stringResource(R.string.luzzy_memory_delete_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteMemory(entry)
                        pendingDelete = null
                    }
                ) {
                    Text(stringResource(R.string.luzzy_memory_confirm_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.luzzy_memory_cancel))
                }
            },
        )
    }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.luzzy_memory_title)) },
                navigationIcon = { BackButton() },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors,
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = CustomColors.topBarColors.containerColor,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = innerPadding,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    CardGroup {
                        switchItem(
                            checked = settings.rpMemory.enabled,
                            onCheckedChange = { enabled ->
                                vm.updateMemorySettings { it.copy(enabled = enabled) }
                            },
                            supportingContent = { Text(stringResource(R.string.luzzy_memory_enable_desc)) },
                            headlineContent = { Text(stringResource(R.string.luzzy_memory_enable)) },
                        )
                        if (settings.rpMemory.enabled) {
                            formItem(
                                headlineContent = { Text(stringResource(R.string.luzzy_memory_mode)) },
                            ) {
                                Select(
                                    options = RpMemoryMode.entries,
                                    selectedOption = settings.rpMemory.mode,
                                    onOptionSelected = { mode ->
                                        vm.updateMemorySettings { it.copy(mode = mode) }
                                    },
                                    optionToString = { mode ->
                                        when (mode) {
                                            RpMemoryMode.CLASSIC -> stringResource(R.string.luzzy_memory_mode_classic)
                                            RpMemoryMode.ENHANCED -> stringResource(R.string.luzzy_memory_mode_enhanced)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }

            if (settings.rpMemory.enabled) {
                if (initialConversationId != null) {
                    item {
                        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                            CardGroup(title = { Text(stringResource(R.string.luzzy_memory_current_conversation)) }) {
                                formItem(
                                    headlineContent = {
                                        Text(
                                            currentConversationTitle
                                                ?: stringResource(R.string.luzzy_memory_current_conversation)
                                        )
                                    },
                                    supportingContent = {
                                        Text(
                                            stringResource(
                                                R.string.luzzy_memory_current_count,
                                                selectedMemories.size,
                                            )
                                        )
                                    },
                                ) {
                                    if (selectedConversation == null) {
                                        Text(stringResource(R.string.luzzy_memory_current_empty))
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        CardGroup {
                            formItem(
                                headlineContent = { Text(stringResource(R.string.luzzy_memory_summary_model)) },
                                supportingContent = { Text(stringResource(R.string.luzzy_memory_summary_model_desc)) },
                            ) {
                                ModelField(
                                    model = summaryModel.currentModel,
                                    onClick = { summaryModel.open() },
                                )
                                if (settings.memoryModelId != null) {
                                    TextButton(
                                        onClick = {
                                            vm.updateSettings { it.copy(memoryModelId = null) }
                                        },
                                        modifier = Modifier.align(Alignment.End),
                                    ) {
                                        Text(stringResource(R.string.luzzy_memory_follow_chat_model))
                                    }
                                }
                            }
                            if (settings.rpMemory.mode == RpMemoryMode.ENHANCED) {
                                formItem(
                                    headlineContent = { Text(stringResource(R.string.luzzy_memory_embedding_model)) },
                                    supportingContent = { Text(stringResource(R.string.luzzy_memory_embedding_model_desc)) },
                                ) {
                                    ModelField(
                                        model = embeddingModel.currentModel,
                                        onClick = { embeddingModel.open() },
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    MemoryRangeCard(
                        keepFloors = settings.rpMemory.summaryKeepFloors,
                        concurrency = settings.rpMemory.classicConcurrency,
                        onKeepFloors = { value -> vm.updateMemorySettings { it.copy(summaryKeepFloors = value) } },
                        onConcurrency = { value -> vm.updateMemorySettings { it.copy(classicConcurrency = value) } },
                    )
                }

                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        CardGroup {
                            formItem(
                                headlineContent = { Text(stringResource(R.string.luzzy_memory_backfill)) },
                                supportingContent = { Text(stringResource(R.string.luzzy_memory_backfill_desc)) },
                                trailingContent = {
                                    if (progress.running) {
                                        OutlinedButton(onClick = vm::stopBackfill) {
                                            Text(stringResource(R.string.luzzy_memory_stop))
                                        }
                                    } else {
                                        FilledTonalButton(onClick = vm::startBackfill) {
                                            Text(stringResource(R.string.luzzy_memory_backfill))
                                        }
                                    }
                                },
                            ) {
                                if (progress.running || progress.message.isNotBlank()) {
                                    val fraction = if (progress.total > 0) {
                                        progress.completed.toFloat() / progress.total
                                    } else {
                                        null
                                    }
                                    if (fraction != null) {
                                        LinearProgressIndicator(
                                            progress = { fraction.coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    } else if (progress.running) {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    }
                                    Text(
                                        text = progress.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            item(
                                headlineContent = { Text(stringResource(R.string.luzzy_memory_clear)) },
                                onClick = { confirmClear = true },
                            )
                        }
                    }
                }

                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        CardGroup(title = { Text(stringResource(R.string.luzzy_memory_stats)) }) {
                            formItem {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    StatCell(stringResource(R.string.luzzy_memory_stats_total), stats.total)
                                    StatCell(stringResource(R.string.luzzy_memory_stats_base), stats.base)
                                    StatCell(stringResource(R.string.luzzy_memory_stats_secondary), stats.secondary)
                                    StatCell(stringResource(R.string.luzzy_memory_stats_embedded), stats.embedded)
                                }
                            }
                        }
                    }
                }

                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        CardGroup(title = { Text(stringResource(R.string.luzzy_memory_prediction_title)) }) {
                            if (conversationOptions.isEmpty()) {
                                formItem(
                                    supportingContent = {
                                        Text(stringResource(R.string.luzzy_memory_no_conversation))
                                    },
                                ) {
                                    Text(stringResource(R.string.luzzy_memory_empty))
                                }
                            } else {
                                formItem(
                                    headlineContent = { Text(stringResource(R.string.luzzy_memory_conversation)) },
                                ) {
                                    Select(
                                        options = conversationOptions,
                                        selectedOption = conversationOptions.firstOrNull {
                                            it.id == selectedConversationId
                                        },
                                        onOptionSelected = { option ->
                                            option?.let { vm.selectConversation(it.id) }
                                        },
                                        optionToString = { option ->
                                            option?.let {
                                                buildString {
                                                    if (it.assistantName.isNotBlank()) {
                                                        append(it.assistantName).append(" · ")
                                                    }
                                                    append(it.title)
                                                    append(" (").append(it.memoryCount).append(")")
                                                    if (it.pendingTurns > 0) {
                                                        append(" · ")
                                                        append(
                                                            context.getString(
                                                                R.string.luzzy_memory_pending_turns,
                                                                it.pendingTurns,
                                                            )
                                                        )
                                                    }
                                                }
                                            }.orEmpty()
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                if ((conversationOptions.firstOrNull { it.id == selectedConversationId }?.pendingTurns ?: 0) > 0) {
                                    formItem(
                                        supportingContent = {
                                            Text(stringResource(R.string.luzzy_memory_pending_hint))
                                        },
                                    ) {
                                        Text(
                                            stringResource(
                                                R.string.luzzy_memory_pending_turns,
                                                conversationOptions.firstOrNull {
                                                    it.id == selectedConversationId
                                                }?.pendingTurns ?: 0,
                                            )
                                        )
                                    }
                                }
                                if (compression != null) {
                                    formItem(
                                        supportingContent = {
                                            Text(stringResource(R.string.luzzy_memory_prediction_desc))
                                        },
                                    ) {
                                        Text(
                                            stringResource(
                                                R.string.luzzy_memory_compression_value,
                                                compression.originalChars,
                                                compression.compressedChars,
                                            ),
                                            style = MaterialTheme.typography.bodyLarge,
                                        )
                                        Text(
                                            stringResource(
                                                R.string.luzzy_memory_compression_token,
                                                compression.originalTokens,
                                                compression.compressedTokens,
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        LinearProgressIndicator(
                                            progress = {
                                                if (compression.originalChars > 0) {
                                                    (compression.compressedChars.toFloat() /
                                                        compression.originalChars).coerceIn(0f, 1f)
                                                } else {
                                                    0f
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Text(
                                            text = compression.compressionRate?.let { rate ->
                                                stringResource(R.string.luzzy_memory_rate, rate)
                                            } ?: stringResource(R.string.luzzy_memory_rate_none),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            stringResource(
                                                R.string.luzzy_memory_keep_note,
                                                compression.keepFloors,
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        CardGroup(title = { Text(stringResource(R.string.luzzy_memory_recent)) }) {
                            val timelineMemories = selectedMemories.sortedByDescending { it.turnEnd }
                            if (timelineMemories.isEmpty()) {
                                item(headlineContent = { Text(stringResource(R.string.luzzy_memory_empty)) })
                            } else {
                                timelineMemories.take(100).forEach { entry ->
                                    val assistantName = settings.assistants
                                        .firstOrNull { it.id.toString() == entry.assistantId }
                                        ?.name
                                        .orEmpty()
                                        .ifBlank { entry.assistantId.take(8) }
                                    val userChars = entry.sourceUserIds
                                        .mapNotNull { id -> messageById[id]?.toText()?.length }
                                        .takeIf { it.isNotEmpty() }
                                        ?.sum()
                                        ?: entry.sourceUserText.length
                                    val assistantChars = entry.sourceAssistantIds
                                        .mapNotNull { id -> messageById[id]?.toText()?.length }
                                        .takeIf { it.isNotEmpty() }
                                        ?.sum()
                                        ?: entry.sourceAssistantText.length
                                    val originalChars = userChars + assistantChars
                                    val compressedChars = if (entry.secondaryCompressed) {
                                        "[M${entry.memoryNo}]\n".length + entry.summary.length
                                    } else {
                                        userChars + entry.summary.length
                                    }
                                    item(
                                        overlineContent = {
                                            Text(
                                                "$assistantName · " + stringResource(
                                                    R.string.luzzy_memory_turn,
                                                    entry.turnStart,
                                                    entry.turnEnd,
                                                )
                                            )
                                        },
                                        headlineContent = {
                                            Text(
                                                text = entry.summary,
                                                maxLines = 3,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        supportingContent = {
                                            val charLabel = if (originalChars > 0) {
                                                stringResource(
                                                    R.string.luzzy_memory_chars_arrow,
                                                    originalChars,
                                                    compressedChars,
                                                )
                                            } else {
                                                null
                                            }
                                            Text(
                                                buildList {
                                                    add("M${entry.memoryNo}")
                                                    charLabel?.let(::add)
                                                    if (entry.secondaryCompressed) {
                                                        add(stringResource(R.string.luzzy_memory_secondary))
                                                    }
                                                    add(
                                                        stringResource(
                                                            if (entry.embeddingQ != null) {
                                                                R.string.luzzy_memory_embedded
                                                            } else {
                                                                R.string.luzzy_memory_not_embedded
                                                            }
                                                        )
                                                    )
                                                }.joinToString(" · ")
                                            )
                                        },
                                        trailingContent = {
                                            Row {
                                                IconButton(onClick = { vm.retryMemory(entry) }) {
                                                    Icon(
                                                        HugeIcons.Refresh01,
                                                        contentDescription = stringResource(R.string.luzzy_memory_retry),
                                                    )
                                                }
                                                IconButton(onClick = { pendingDelete = entry }) {
                                                    Icon(
                                                        HugeIcons.Delete01,
                                                        contentDescription = stringResource(R.string.luzzy_memory_delete),
                                                    )
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    ModelListSheet(summaryModel) { model ->
        vm.updateSettings { it.copy(memoryModelId = model.id) }
    }
    ModelListSheet(embeddingModel) { model ->
        vm.updateMemorySettings { it.copy(embeddingModelId = model.id) }
    }
}

@Composable
private fun MemoryRangeCard(
    keepFloors: Int,
    concurrency: Int,
    onKeepFloors: (Int) -> Unit,
    onConcurrency: (Int) -> Unit,
) {
    var floors by remember(keepFloors) { mutableFloatStateOf(keepFloors.toFloat()) }
    var jobs by remember(concurrency) { mutableFloatStateOf(concurrency.toFloat()) }

    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        CardGroup {
            formItem(
                headlineContent = { Text(stringResource(R.string.luzzy_memory_keep_floors)) },
                supportingContent = { Text(stringResource(R.string.luzzy_memory_keep_floors_desc)) },
                trailingContent = {
                    CardGroupValue(
                        text = stringResource(R.string.luzzy_memory_floors_value, floors.roundToInt())
                    )
                },
            ) {
                Slider(
                    value = floors,
                    onValueChange = { floors = it },
                    onValueChangeFinished = { onKeepFloors(floors.roundToInt()) },
                    valueRange = 10f..50f,
                    steps = 19,
                )
            }
            formItem(
                headlineContent = { Text(stringResource(R.string.luzzy_memory_concurrency)) },
                supportingContent = { Text(stringResource(R.string.luzzy_memory_concurrency_desc)) },
                trailingContent = {
                    CardGroupValue(
                        text = stringResource(R.string.luzzy_memory_concurrency_value, jobs.roundToInt())
                    )
                },
            ) {
                Slider(
                    value = jobs,
                    onValueChange = { jobs = it },
                    onValueChangeFinished = { onConcurrency(jobs.roundToInt()) },
                    valueRange = 1f..10f,
                    steps = 8,
                )
            }
        }
    }
}

@Composable
private fun StatCell(label: String, value: Int) {
    Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
