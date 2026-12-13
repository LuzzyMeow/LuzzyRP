package me.rerere.rikkahub.ui.pages.setting

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.rerere.rikkahub.data.ai.RpMemoryManager
import me.rerere.rikkahub.data.ai.MemoryConsolidationScheduler
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.withLockedMemoryMode
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.RpMemoryBackfillProgress
import me.rerere.rikkahub.data.model.RpMemoryEntry
import me.rerere.rikkahub.data.model.RpMemorySettings
import me.rerere.rikkahub.data.repository.ConversationRepository
import kotlin.uuid.Uuid

data class MemoryConversationOption(
    val id: String,
    val title: String,
    val assistantName: String,
    val updateAt: Long,
    val memoryCount: Int,
)

data class MemoryAssistantOption(
    val id: String,
    val name: String,
)

class MemorySettingsVM(
    private val settingsStore: SettingsStore,
    private val memoryManager: RpMemoryManager,
    private val conversationRepository: ConversationRepository,
    private val memoryConsolidationScheduler: MemoryConsolidationScheduler,
) : ViewModel() {
    val settings: StateFlow<Settings> = settingsStore.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.Lazily,
        settingsStore.settingsFlow.value,
    )

    val memories: StateFlow<List<RpMemoryEntry>> = memoryManager.observeAll().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList(),
    )

    val progress = MutableStateFlow(RpMemoryBackfillProgress())

    private var backfillJob: Job? = null

    private val conversationsById = MutableStateFlow<Map<String, Conversation>>(emptyMap())
    private val _conversationOptions = MutableStateFlow<List<MemoryConversationOption>>(emptyList())
    val conversationOptions: StateFlow<List<MemoryConversationOption>> = _conversationOptions
    val selectedConversationId = MutableStateFlow<String?>(null)
    val selectedAssistantId = MutableStateFlow<String?>(null)
    val assistantOptions: StateFlow<List<MemoryAssistantOption>> = settings
        .map { settings ->
            settings.assistants.map { assistant ->
                MemoryAssistantOption(
                    id = assistant.id.toString(),
                    name = assistant.name.ifBlank { "未命名角色" },
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val selectedConversation: StateFlow<Conversation?> = combine(
        selectedConversationId,
        conversationsById,
    ) { id, conversations ->
        id?.let(conversations::get)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            memories
                .map { list -> list.mapTo(HashSet()) { it.conversationId } }
                .distinctUntilChanged()
                .collect { refreshConversations() }
        }
        viewModelScope.launch {
            settings
                .map { it.assistantId }
                .distinctUntilChanged()
                .collect { assistantId ->
                    if (selectedAssistantId.value == null) {
                        selectedAssistantId.value = assistantId.toString()
                        refreshConversations()
                    }
                }
        }
    }

    fun selectAssistant(id: String) {
        if (selectedAssistantId.value == id) return
        selectedAssistantId.value = id
        selectedConversationId.value = null
        refreshConversations()
    }

    fun selectConversation(id: String) {
        selectedConversationId.value = id
        viewModelScope.launch {
            val conversation = runCatching { Uuid.parse(id) }.getOrNull()
                ?.let { conversationRepository.getConversationById(it) }
            if (conversation != null) {
                selectedAssistantId.value = conversation.assistantId.toString()
            }
            refreshConversations()
        }
    }

    fun refreshConversations() {
        viewModelScope.launch {
            val counts = memories.value.groupingBy { it.conversationId }.eachCount()
            val ids = counts.keys + listOfNotNull(selectedConversationId.value)
            val assistantId = selectedAssistantId.value
            val loaded = ids.mapNotNull { id ->
                runCatching { Uuid.parse(id) }.getOrNull()?.let { conversationRepository.getConversationById(it) }
            }.filter { conversation ->
                assistantId == null || conversation.assistantId.toString() == assistantId
            }.associateBy { it.id.toString() }
            conversationsById.value = loaded
            val options = loaded.values.map { conversation ->
                val assistantName = settings.value.assistants
                    .firstOrNull { it.id == conversation.assistantId }
                    ?.name
                    .orEmpty()
                MemoryConversationOption(
                    id = conversation.id.toString(),
                    title = conversation.title.ifBlank { assistantName.ifBlank { "新聊天" } },
                    assistantName = assistantName,
                    updateAt = conversation.updateAt.toEpochMilli(),
                    memoryCount = counts[conversation.id.toString()] ?: 0,
                )
            }.sortedByDescending { it.updateAt }
            _conversationOptions.value = options
            if (selectedConversationId.value !in loaded) {
                selectedConversationId.value = options.firstOrNull()?.id
            }
        }
    }

    fun updateMemorySettings(transform: (RpMemorySettings) -> RpMemorySettings) {
        viewModelScope.launch {
            settingsStore.update { settings -> settings.copy(rpMemory = transform(settings.rpMemory)) }
        }
    }

    fun updateAssistant(assistant: Assistant) {
        viewModelScope.launch {
            settingsStore.update { settings ->
                val previous = settings.assistants.firstOrNull { it.id == assistant.id }
                val next = previous?.withLockedMemoryMode(assistant) ?: assistant
                settings.copy(
                    assistants = settings.assistants.map {
                        if (it.id == next.id) next else it
                    }
                )
            }
        }
    }

    fun organizeNormalMemory() {
        val assistantId = selectedAssistantId.value ?: return
        viewModelScope.launch {
            memoryConsolidationScheduler.organize(assistantId)
        }
    }

    fun updateSettings(transform: (Settings) -> Settings) {
        viewModelScope.launch { settingsStore.update(transform) }
    }

    fun startBackfill() {
        if (backfillJob?.isActive == true) return
        val assistantId = selectedAssistantId.value?.let {
            runCatching { Uuid.parse(it) }.getOrNull()
        }
        backfillJob = viewModelScope.launch {
            try {
                memoryManager.backfillAll(assistantId) { progress.value = it }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                progress.value = RpMemoryBackfillProgress(
                    running = false,
                    message = error.message ?: error.toString(),
                )
            }
        }
    }

    fun stopBackfill() {
        backfillJob?.cancel()
        backfillJob = null
        progress.value = progress.value.copy(running = false, message = "补录已停止")
    }

    fun retryMemory(entry: RpMemoryEntry) {
        viewModelScope.launch {
            progress.value = RpMemoryBackfillProgress(running = true, message = "正在重新生成记忆")
            runCatching { memoryManager.retry(entry.id) }
                .onSuccess {
                    progress.value = RpMemoryBackfillProgress(message = "记忆已重新生成")
                }
                .onFailure {
                    progress.value = RpMemoryBackfillProgress(
                        message = it.message ?: it.toString(),
                    )
                }
        }
    }

    fun deleteMemory(entry: RpMemoryEntry) {
        viewModelScope.launch { memoryManager.delete(entry.id) }
    }

    fun clearAll() {
        val assistantId = selectedAssistantId.value?.let {
            runCatching { Uuid.parse(it) }.getOrNull()
        } ?: return
        viewModelScope.launch { memoryManager.clearAssistant(assistantId) }
    }
}
