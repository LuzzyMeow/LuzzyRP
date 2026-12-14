package me.rerere.rikkahub.ui.pages.assistant.detail

import android.text.format.DateUtils
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.Brain02
import me.rerere.hugeicons.stroke.Delete01
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.ai.MemoryConsolidationStatus
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantMemoryMode
import me.rerere.rikkahub.data.model.MemoryFile
import me.rerere.rikkahub.data.model.groupByDirectory
import me.rerere.rikkahub.data.model.memoryTitleOf
import me.rerere.rikkahub.ui.components.ai.ExtensionEmptyState
import me.rerere.rikkahub.ui.components.ai.ModelField
import me.rerere.rikkahub.ui.components.ai.ModelListSheet
import me.rerere.rikkahub.ui.components.ai.ModelListState
import me.rerere.rikkahub.ui.components.ai.rememberModelListState
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.ItemAction
import me.rerere.rikkahub.ui.components.ui.ItemActionMenu
import me.rerere.rikkahub.ui.components.ui.switchItem
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.pages.memory.resultText
import me.rerere.rikkahub.ui.pages.setting.MemorySettingsVM
import me.rerere.rikkahub.ui.pages.setting.RpMemoryContent
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.ui.components.RikkaConfirmDialog
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import me.rerere.ai.provider.ModelType

@Composable
fun AssistantMemoryPage(id: String) {
    val vm: AssistantDetailVM = koinViewModel(
        parameters = {
            parametersOf(id)
        }
    )
    val rpVm: MemorySettingsVM = koinViewModel()
    val assistant by vm.assistant.collectAsStateWithLifecycle()
    val memories by vm.memories.collectAsStateWithLifecycle()
    val consolidation by vm.memoryConsolidation.collectAsStateWithLifecycle()
    val settings = LocalSettings.current
    val embeddingModel = rememberModelListState(
        modelId = assistant.memoryEmbeddingModelId,
        providers = settings.providers,
        type = ModelType.EMBEDDING,
    )
    val navController = LocalNavController.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    LaunchedEffect(id) {
        rpVm.selectAssistant(id)
    }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(stringResource(R.string.assistant_page_tab_memory))
                },
                navigationIcon = {
                    BackButton()
                },
                actions = {
                    if (assistant.memoryMode == AssistantMemoryMode.NORMAL) {
                        IconButton(onClick = { navController.navigate(Screen.MemoryFile(vm.memoryId, null)) }) {
                            Icon(HugeIcons.Add01, contentDescription = stringResource(R.string.add))
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                CardGroup {
                    item(
                        headlineContent = { Text(stringResource(R.string.luzzy_memory_mode)) },
                        supportingContent = {
                            Text(
                                stringResource(
                                    if (assistant.isBuiltIn) {
                                        R.string.luzzy_memory_builtin_fixed
                                    } else {
                                        R.string.luzzy_memory_mode_locked
                                    }
                                )
                            )
                        },
                        trailingContent = {
                            Text(
                                text = stringResource(
                                    when (assistant.memoryMode) {
                                        AssistantMemoryMode.RP -> R.string.luzzy_memory_mode_rp
                                        AssistantMemoryMode.NORMAL -> R.string.luzzy_memory_mode_normal
                                    }
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        },
                    )
                }
            }

            when (assistant.memoryMode) {
                AssistantMemoryMode.RP -> RpMemoryContent(
                    vm = rpVm,
                    modifier = Modifier.fillMaxSize(),
                    footer = {
                        item {
                            TimeReminderCard(
                                assistant = assistant,
                                editable = !assistant.isBuiltIn,
                                onUpdateAssistant = { vm.update(it) },
                            )
                        }
                    },
                )

                AssistantMemoryMode.NORMAL -> NormalMemoryTab(
                    assistant = assistant,
                    memories = memories,
                    consolidation = consolidation.takeIf { assistant.enableMemory },
                    embeddingModel = embeddingModel,
                    editable = !assistant.isBuiltIn,
                    onUpdateAssistant = { vm.update(it) },
                    onOrganizeMemory = { vm.organizeMemory() },
                    onOpenMemory = { path -> navController.navigate(Screen.MemoryFile(vm.memoryId, path)) },
                    onDeleteMemory = { vm.deleteMemory(it) },
                )
            }
        }
    }
}

@Composable
private fun NormalMemoryTab(
    assistant: Assistant,
    memories: List<MemoryFile>,
    consolidation: MemoryConsolidationStatus?,
    embeddingModel: ModelListState,
    editable: Boolean,
    onUpdateAssistant: (Assistant) -> Unit,
    onOrganizeMemory: () -> Unit,
    onOpenMemory: (path: String) -> Unit,
    onDeleteMemory: (MemoryFile) -> Unit,
) {
    var pendingDeleteMemory by remember { mutableStateOf<MemoryFile?>(null) }
    val memoryGroups = remember(memories) { memories.groupByDirectory() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            CardGroup {
                switchItem(
                    checked = assistant.enableMemory,
                    enabled = editable,
                    onCheckedChange = { onUpdateAssistant(assistant.copy(enableMemory = it)) },
                    supportingContent = { Text(stringResource(R.string.assistant_page_memory_desc)) },
                    headlineContent = { Text(stringResource(R.string.assistant_page_memory)) },
                )
                switchItem(
                    checked = assistant.autoConsolidateMemory,
                    enabled = editable && assistant.enableMemory,
                    onCheckedChange = { onUpdateAssistant(assistant.copy(autoConsolidateMemory = it)) },
                    supportingContent = { Text(stringResource(R.string.assistant_page_memory_auto_dream_desc)) },
                    headlineContent = { Text(stringResource(R.string.assistant_page_memory_auto_dream)) },
                )
                switchItem(
                    checked = assistant.enableRecentChatsReference,
                    enabled = editable,
                    onCheckedChange = { onUpdateAssistant(assistant.copy(enableRecentChatsReference = it)) },
                    supportingContent = { Text(stringResource(R.string.assistant_page_recent_chats_desc)) },
                    headlineContent = { Text(stringResource(R.string.assistant_page_recent_chats)) },
                )
            }
        }

        if (assistant.enableMemory) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                CardGroup {
                    formItem(
                        headlineContent = { Text(stringResource(R.string.luzzy_memory_normal_embedding)) },
                        supportingContent = { Text(stringResource(R.string.luzzy_memory_normal_embedding_desc)) },
                    ) {
                        ModelField(
                            model = embeddingModel.currentModel,
                            onClick = { embeddingModel.open() },
                        )
                        if (assistant.memoryEmbeddingModelId != null) {
                            TextButton(
                                onClick = {
                                    onUpdateAssistant(assistant.copy(memoryEmbeddingModelId = null))
                                },
                            ) {
                                Text(stringResource(R.string.luzzy_memory_normal_embedding_off))
                            }
                        }
                    }
                }
            }
        }

        if (consolidation != null) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                MemoryConsolidationSection(
                    status = consolidation,
                    onOrganize = onOrganizeMemory,
                )
            }
        }

        if (memoryGroups.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().height(320.dp)) {
                ExtensionEmptyState(
                    message = stringResource(R.string.assistant_page_memory_empty),
                    description = stringResource(
                        if (assistant.enableMemory) {
                            R.string.assistant_page_memory_empty_hint
                        } else {
                            R.string.assistant_page_memory_empty_disabled_hint
                        }
                    ),
                    icon = HugeIcons.Brain02,
                )
            }
        } else {
            memoryGroups.fastForEach { (directory, files) ->
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    CardGroup(
                        title = { Text(memorySectionTitle(directory)) },
                    ) {
                        files.fastForEach { memory ->
                            item(
                                onClick = { onOpenMemory(memory.path) },
                                trailingContent = {
                                    ItemActionMenu(
                                        actions = listOf(
                                            ItemAction(
                                                text = stringResource(R.string.delete),
                                                icon = HugeIcons.Delete01,
                                                destructive = true,
                                                onClick = { pendingDeleteMemory = memory },
                                            ),
                                        )
                                    )
                                },
                                headlineContent = {
                                    Text(
                                        text = memory.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                supportingContent = {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        if (memory.description.isNotEmpty()) {
                                            Text(
                                                text = memory.description,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        val entries = remember(memory.content) {
                                            memory.entryPreviews()
                                        }
                                        entries.fastForEach { entry ->
                                            Text(
                                                text = "· $entry",
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Text(
                                            text = stringResource(
                                                R.string.assistant_page_memory_updated_at,
                                                relativeTimeOf(memory.updatedAt),
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.outline,
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        TimeReminderCard(
            assistant = assistant,
            editable = editable,
            onUpdateAssistant = onUpdateAssistant,
        )
    }

    ModelListSheet(embeddingModel) { model ->
        onUpdateAssistant(assistant.copy(memoryEmbeddingModelId = model.id))
    }

    RikkaConfirmDialog(
        show = pendingDeleteMemory != null,
        title = stringResource(R.string.confirm_delete),
        confirmText = stringResource(R.string.confirm),
        dismissText = stringResource(R.string.cancel),
        onConfirm = {
            pendingDeleteMemory?.let(onDeleteMemory)
            pendingDeleteMemory = null
        },
        onDismiss = { pendingDeleteMemory = null },
        text = {
            Text(
                text = pendingDeleteMemory?.path.orEmpty(),
                maxLines = 8,
                overflow = TextOverflow.Ellipsis
            )
        }
    )
}

@Composable
private fun TimeReminderCard(
    assistant: Assistant,
    editable: Boolean,
    onUpdateAssistant: (Assistant) -> Unit,
) {
    var showIntervalDialog by remember(assistant.id) { mutableStateOf(false) }
    var intervalInput by remember(assistant.id) { mutableStateOf("") }

    if (showIntervalDialog) {
        val interval = intervalInput.toIntOrNull()?.takeIf { it > 0 }
        AlertDialog(
            onDismissRequest = { showIntervalDialog = false },
            title = { Text(stringResource(R.string.assistant_page_time_reminder_interval)) },
            text = {
                TextField(
                    value = intervalInput,
                    onValueChange = { intervalInput = it },
                    label = { Text(stringResource(R.string.assistant_page_time_reminder_interval_label)) },
                    supportingText = { Text(stringResource(R.string.assistant_page_time_reminder_interval_hint)) },
                    isError = interval == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = interval != null,
                    onClick = {
                        interval?.let {
                            onUpdateAssistant(assistant.copy(timeReminderIntervalMinutes = it))
                        }
                        showIntervalDialog = false
                    },
                ) {
                    Text(stringResource(R.string.assistant_page_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showIntervalDialog = false }) {
                    Text(stringResource(R.string.assistant_page_cancel))
                }
            },
        )
    }

    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        CardGroup {
            switchItem(
                checked = assistant.enableTimeReminder,
                enabled = editable,
                onCheckedChange = { onUpdateAssistant(assistant.copy(enableTimeReminder = it)) },
                supportingContent = { Text(stringResource(R.string.assistant_page_time_reminder_desc)) },
                headlineContent = { Text(stringResource(R.string.assistant_page_time_reminder)) },
            )
            if (assistant.enableTimeReminder) {
                item(
                    headlineContent = { Text(stringResource(R.string.assistant_page_time_reminder_interval)) },
                    supportingContent = { Text(stringResource(R.string.assistant_page_time_reminder_interval_desc)) },
                    trailingContent = {
                        Text(
                            text = stringResource(
                                R.string.assistant_page_time_reminder_interval_value,
                                assistant.timeReminderIntervalMinutes
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    onClick = if (editable) {
                        {
                            intervalInput = assistant.timeReminderIntervalMinutes.toString()
                            showIntervalDialog = true
                        }
                    } else null,
                )
            }
        }
    }
}

/** 普通记忆文件正文里的可见条目，最多取 [limit] 条 */
private fun MemoryFile.entryPreviews(limit: Int = 3): List<String> =
    displayBody.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .map { it.replace(MEMORY_ENTRY_MARKER_REGEX, "").trim() }
        .filter { it.isNotEmpty() }
        .take(limit)
        .toList()

private val MEMORY_ENTRY_MARKER_REGEX = Regex("""^(?:[-*+]|\d+[.)])\s+""")

/** 后台整理的状态和手动入口 */
@Composable
private fun MemoryConsolidationSection(
    status: MemoryConsolidationStatus,
    onOrganize: () -> Unit,
) {
    val lastRun = status.lastRun
    CardGroup {
        item(
            headlineContent = { Text(stringResource(R.string.memory_dream_title)) },
            supportingContent = { Text(memoryConsolidationSummary(status)) },
            trailingContent = {
                if (status.running) {
                    ContainedLoadingIndicator(modifier = Modifier.size(32.dp))
                } else {
                    FilledTonalButton(onClick = onOrganize) {
                        Text(
                            stringResource(
                                if (lastRun?.error != null) {
                                    R.string.assistant_page_memory_dream_retry
                                } else {
                                    R.string.assistant_page_memory_dream_now
                                }
                            )
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun memoryConsolidationSummary(status: MemoryConsolidationStatus): String {
    val lastRun = status.lastRun
    return when {
        status.running -> stringResource(R.string.memory_dreaming)
        lastRun?.error != null -> lastRun.resultText()
        else -> listOfNotNull(
            status.pendingTurns.takeIf { it > 0 }?.let {
                stringResource(R.string.assistant_page_memory_dream_pending, it)
            },
            lastRun?.let { "${relativeTimeOf(it.finishedAt)}: ${it.resultText()} (${durationTextOf(it.duration)})" },
        ).joinToString("\n").ifEmpty { stringResource(R.string.assistant_page_memory_dream_hint) }
    }
}

// 按整秒显示成 "42s"、"1m 5s"
private fun durationTextOf(duration: Duration): String = duration.inWholeSeconds.coerceAtLeast(1).seconds.toString()

// 根目录下是 profile 和 preferences，都是关于用户本人的；记忆格式约定的几个目录有译名，其余的从目录名推
@Composable
private fun memorySectionTitle(directory: String): String = when (directory) {
    "/" -> stringResource(R.string.assistant_page_memory_section_you)
    "/topics" -> stringResource(R.string.assistant_page_memory_section_topics)
    "/areas" -> stringResource(R.string.assistant_page_memory_section_areas)
    "/people" -> stringResource(R.string.assistant_page_memory_section_people)
    else -> memoryTitleOf(directory.removePrefix("/"))
}

// 一周内显示"41 分钟前"这样的相对时间，更早的显示日期
private fun relativeTimeOf(time: Long): String = DateUtils.getRelativeTimeSpanString(
    time,
    System.currentTimeMillis(),
    DateUtils.MINUTE_IN_MILLIS,
    DateUtils.FORMAT_ABBREV_MONTH,
).toString()
