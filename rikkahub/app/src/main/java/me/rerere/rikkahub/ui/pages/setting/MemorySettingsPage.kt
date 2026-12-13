package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.ai.provider.ModelType
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantMemoryMode
import me.rerere.rikkahub.ui.components.ai.ModelField
import me.rerere.rikkahub.ui.components.ai.ModelListSheet
import me.rerere.rikkahub.ui.components.ai.rememberModelListState
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.switchItem
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.ui.components.Select
import org.koin.androidx.compose.koinViewModel

@Composable
fun MemorySettingsPage(
    initialConversationId: String? = null,
    initialAssistantId: String? = null,
    vm: MemorySettingsVM = koinViewModel(),
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val assistantOptions by vm.assistantOptions.collectAsStateWithLifecycle()
    val selectedAssistantId by vm.selectedAssistantId.collectAsStateWithLifecycle()
    val currentAssistant = remember(settings.assistants, selectedAssistantId) {
        settings.assistants.firstOrNull { it.id.toString() == selectedAssistantId }
    }
    val normalMode = currentAssistant?.memoryMode == AssistantMemoryMode.NORMAL
    val locked = currentAssistant?.isBuiltIn == true
    LaunchedEffect(initialAssistantId) {
        initialAssistantId?.takeIf { it.isNotBlank() }?.let(vm::selectAssistant)
    }
    val normalEmbeddingModel = rememberModelListState(
        modelId = currentAssistant?.memoryEmbeddingModelId,
        providers = settings.providers,
        type = ModelType.EMBEDDING,
    )
    val navController = LocalNavController.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val header: LazyListScope.() -> Unit = {
        item {
            AssistantPickerCard(
                options = assistantOptions,
                selectedAssistantId = selectedAssistantId,
                onSelect = vm::selectAssistant,
            )
        }
        item {
            MemoryModeCard(
                assistant = currentAssistant,
                enabled = !locked,
                onSelect = { mode -> currentAssistant?.let { vm.updateAssistant(it.copy(memoryMode = mode)) } },
            )
        }
    }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.luzzy_memory_title)) },
                navigationIcon = { BackButton() },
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
        if (normalMode) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = innerPadding,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                header()

                if (currentAssistant != null) {
                    item {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            CardGroup {
                                switchItem(
                                    checked = currentAssistant.enableMemory,
                                    enabled = !locked,
                                    onCheckedChange = { enabled ->
                                        vm.updateAssistant(currentAssistant.copy(enableMemory = enabled))
                                    },
                                    supportingContent = { Text(stringResource(R.string.assistant_page_memory_desc)) },
                                    headlineContent = { Text(stringResource(R.string.assistant_page_memory)) },
                                )
                                switchItem(
                                    checked = currentAssistant.autoConsolidateMemory,
                                    enabled = !locked && currentAssistant.enableMemory,
                                    onCheckedChange = { enabled ->
                                        vm.updateAssistant(currentAssistant.copy(autoConsolidateMemory = enabled))
                                    },
                                    supportingContent = { Text(stringResource(R.string.assistant_page_memory_auto_dream_desc)) },
                                    headlineContent = { Text(stringResource(R.string.assistant_page_memory_auto_dream)) },
                                )
                            }
                        }
                    }
                    item {
                        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                            CardGroup {
                                formItem(
                                    headlineContent = { Text(stringResource(R.string.luzzy_memory_normal_embedding)) },
                                    supportingContent = { Text(stringResource(R.string.luzzy_memory_normal_embedding_desc)) },
                                ) {
                                    ModelField(
                                        model = normalEmbeddingModel.currentModel,
                                        onClick = { normalEmbeddingModel.open() },
                                    )
                                    if (currentAssistant.memoryEmbeddingModelId != null) {
                                        TextButton(
                                            onClick = {
                                                vm.updateAssistant(currentAssistant.copy(memoryEmbeddingModelId = null))
                                            },
                                            modifier = Modifier.align(Alignment.End),
                                        ) {
                                            Text(stringResource(R.string.luzzy_memory_normal_embedding_off))
                                        }
                                    }
                                }
                                item(
                                    headlineContent = { Text(stringResource(R.string.luzzy_memory_normal_files)) },
                                    supportingContent = { Text(stringResource(R.string.luzzy_memory_normal_files_desc)) },
                                    onClick = {
                                        navController.navigate(Screen.MemoryFile(currentAssistant.id.toString(), null))
                                    },
                                )
                            }
                        }
                    }
                    item {
                        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                            CardGroup {
                                item(
                                    headlineContent = { Text(stringResource(R.string.memory_dream_title)) },
                                    supportingContent = { Text(stringResource(R.string.assistant_page_memory_auto_dream_desc)) },
                                    onClick = { vm.organizeNormalMemory() },
                                )
                            }
                        }
                    }
                }
            }
        } else {
            RpMemoryContent(
                vm = vm,
                modifier = Modifier.padding(innerPadding),
                initialConversationId = initialConversationId,
                header = header,
            )
        }
    }

    ModelListSheet(normalEmbeddingModel) { model ->
        currentAssistant?.let { vm.updateAssistant(it.copy(memoryEmbeddingModelId = model.id)) }
    }
}

@Composable
private fun AssistantPickerCard(
    options: List<MemoryAssistantOption>,
    selectedAssistantId: String?,
    onSelect: (String) -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        CardGroup {
            formItem(
                headlineContent = { Text(stringResource(R.string.luzzy_memory_assistant)) },
                supportingContent = { Text(stringResource(R.string.luzzy_memory_assistant_desc)) },
            ) {
                val current = options.firstOrNull { it.id == selectedAssistantId }
                    ?: options.firstOrNull()
                if (current != null) {
                    Select(
                        options = options,
                        selectedOption = current,
                        onOptionSelected = { option -> onSelect(option.id) },
                        optionToString = { it.name },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun MemoryModeCard(
    assistant: Assistant?,
    enabled: Boolean,
    onSelect: (AssistantMemoryMode) -> Unit,
) {
    if (assistant == null) return
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        CardGroup {
            item(
                headlineContent = { Text(stringResource(R.string.luzzy_memory_mode)) },
                supportingContent = {
                    Text(stringResource(R.string.luzzy_memory_mode_locked))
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
}
