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
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.RpMemoryBackfillProgress
import me.rerere.rikkahub.data.model.RpMemoryEntry
import me.rerere.rikkahub.data.model.RpMemorySettings
import me.rerere.rikkahub.data.model.rpMemoryTurns
import me.rerere.rikkahub.data.repository.ConversationRepository
import kotlin.uuid.Uuid

data class MemoryConversationOption(
    val id: String,
    val title: String,
    val assistantName: String,
    val updateAt: Long,
    val memoryCount: Int,
    val pendingTurns: Int = 0,
)

class MemorySettingsVM(
    private val settingsStore: SettingsStore,
    private val memoryManager: RpMemoryManager,
    private val conversationRepository: ConversationRepository,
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
    }

    fun selectConversation(id: String) {
        selectedConversationId.value = id
        refreshConversations()
    }

    fun refreshConversations() {
        viewModelScope.launch {
            val counts = memories.value.groupingBy { it.conversationId }.eachCount()
            val knownIds = counts.keys + listOfNotNull(selectedConversationId.value)
            val loaded = knownIds.mapNotNull { id ->
                runCatching { Uuid.parse(id) }.getOrNull()?.let { conversationRepository.getConversationById(it) }
            }.associateBy { it.id.toString() }
            // 当前角色的会话即使还没有记忆也要能选中，否则新会话永远显示成 0 条
            val recent = runCatching {
                conversationRepository.getRecentConversations(
                    assistantId = settings.value.getCurrentAssistant().id,
                    limit = RECENT_CONVERSATION_LIMIT,
                )
            }.getOrDefault(emptyList())
            val all = loaded + recent.associateBy { it.id.toString() }
            conversationsById.value = all
            val baseCounts = memories.value.filter { !it.secondaryCompressed }
                .groupingBy { it.conversationId }
                .eachCount()
            val options = all.values.map { conversation ->
                val assistantName = settings.value.assistants
                    .firstOrNull { it.id == conversation.assistantId }
                    ?.name
                    .orEmpty()
                val id = conversation.id.toString()
                val memoryCount = counts[id] ?: 0
                val finishedTurns = conversation.currentMessages.rpMemoryTurns().count { it.isFinished }
                MemoryConversationOption(
                    id = id,
                    title = conversation.title.ifBlank { assistantName.ifBlank { "新聊天" } },
                    assistantName = assistantName,
                    updateAt = conversation.updateAt.toEpochMilli(),
                    memoryCount = memoryCount,
                    pendingTurns = (finishedTurns - (baseCounts[id] ?: 0)).coerceAtLeast(0),
                )
            }.sortedByDescending { it.updateAt }
            _conversationOptions.value = options
            if (selectedConversationId.value !in all) {
                selectedConversationId.value = options.firstOrNull()?.id
            }
        }
    }

    private companion object {
        const val RECENT_CONVERSATION_LIMIT = 20
    }

    fun updateMemorySettings(transform: (RpMemorySettings) -> RpMemorySettings) {
        viewModelScope.launch {
            settingsStore.update { settings -> settings.copy(rpMemory = transform(settings.rpMemory)) }
        }
    }

    fun updateSettings(transform: (Settings) -> Settings) {
        viewModelScope.launch { settingsStore.update(transform) }
    }

    fun startBackfill() {
        if (backfillJob?.isActive == true) return
        backfillJob = viewModelScope.launch {
            try {
                memoryManager.backfillAll { progress.value = it }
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
        viewModelScope.launch { memoryManager.clearAll() }
    }
}
