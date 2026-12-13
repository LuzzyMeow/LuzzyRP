package me.rerere.rikkahub.ui.pages.assistant

import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.data.model.OrphanedBindings
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.data.repository.RpMemoryRepository
import me.rerere.rikkahub.data.repository.memoryId
import me.rerere.rikkahub.service.ChatService

class AssistantVM(
    private val context: android.content.Context,
    private val settingsStore: SettingsStore,
    private val memoryRepository: MemoryRepository,
    private val rpMemoryRepository: RpMemoryRepository,
    private val chatService: ChatService,
    private val filesManager: FilesManager,
    private val appScope: AppScope,
) : ViewModel() {
    val settings: StateFlow<Settings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, Settings.dummy())

    val rpMemoryCounts = rpMemoryRepository.observeCountsByAssistant()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun updateSettings(fn: (Settings) -> Settings) {
        viewModelScope.launch {
            settingsStore.update(fn)
        }
    }

    fun addAssistant(assistant: Assistant) {
        viewModelScope.launch {
            settingsStore.update { it.copy(assistants = it.assistants.plus(assistant)) }
        }
    }

    fun removeAssistant(assistant: Assistant, deleteUiScripts: Boolean = false, deleteLorebooks: Boolean = false) {
        if (assistant.isBuiltIn) return
        // 助手从列表移除后用户无法再次触发清理，放到应用级作用域里，离开页面也要跑完
        appScope.launch {
            // 在同一次更新里按最新列表检查，连续删除时不会把最后一个助手也删掉
            var removed: Assistant? = null
            settingsStore.update { settings ->
                val target = settings.assistants.find { it.id == assistant.id }
                if (target == null || settings.assistants.size <= 1) return@update settings
                removed = target
                settings.copy(assistants = settings.assistants.filter { it.id != target.id })
            }
            // 只有真的删掉了才清理关联数据
            val target = removed ?: return@launch
            if (deleteUiScripts || deleteLorebooks) {
                deleteOrphanedBindings(
                    assistantId = target.id,
                    deleteUiScripts = deleteUiScripts,
                    deleteLorebooks = deleteLorebooks,
                )
            }
            cleanupAssistantFiles(target)
            memoryRepository.deleteFilesOfAssistant(target.id.toString())
            chatService.deleteConversationsOfAssistant(target.id)
        }
    }

    private suspend fun deleteOrphanedBindings(
        assistantId: kotlin.uuid.Uuid,
        deleteUiScripts: Boolean,
        deleteLorebooks: Boolean,
    ) {
        val settings = settingsStore.settingsFlow.value
        val target = settings.assistants.firstOrNull { it.id == assistantId } ?: return
        val others = settings.assistants.filterNot { it.id == assistantId }
        val scriptIds = if (deleteUiScripts) target.uiScriptIds - others.flatMap { it.uiScriptIds }.toSet() else emptySet()
        val lorebookIds = if (deleteLorebooks) target.lorebookIds - others.flatMap { it.lorebookIds }.toSet() else emptySet()
        if (scriptIds.isEmpty() && lorebookIds.isEmpty()) return
        settingsStore.update { current ->
            current.copy(
                uiScripts = current.uiScripts.filterNot { it.id in scriptIds },
                lorebooks = current.lorebooks.filterNot { it.id in lorebookIds },
            )
        }
        if (scriptIds.isNotEmpty()) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                scriptIds.forEach { scriptId ->
                    me.rerere.rikkahub.data.ai.uiscript.CharxAssetStore.invalidate(scriptId)
                    me.rerere.rikkahub.data.ai.uiscript.UiScriptFolders.scriptDir(context, scriptId)
                        .deleteRecursively()
                }
            }
        }
    }

    private fun cleanupAssistantFiles(assistant: Assistant) {
        val uris = buildList {
            (assistant.avatar as? Avatar.Image)?.let { add(it.url.toUri()) }
            assistant.background?.let { add(it.toUri()) }
        }

        if (uris.isNotEmpty()) {
            filesManager.deleteChatFiles(uris)
        }
    }

    fun copyAssistant(assistant: Assistant, copyMemories: Boolean = false) {
        viewModelScope.launch {
            val copiedAssistant = assistant.copy(
                id = kotlin.uuid.Uuid.random(),
                name = "${assistant.name} (Clone)",
                avatar = if (assistant.avatar is Avatar.Image) Avatar.Dummy else assistant.avatar,
                isBuiltIn = false,
                defaultEmbeddingPicked = false,
                builtInSkillsSeen = emptySet(),
                memoryModeChosen = true,
            )
            settingsStore.update { it.copy(assistants = it.assistants.plus(copiedAssistant)) }
            if (copyMemories) {
                memoryRepository.copyFiles(
                    fromAssistantId = assistant.id.toString(),
                    toAssistantId = copiedAssistant.id.toString(),
                )
            }
        }
    }

    fun getMemories(assistant: Assistant) = memoryRepository.getFilesFlow(assistant.memoryId)

    suspend fun selectForNewChat(assistant: Assistant) = settingsStore.selectAssistant(assistant.id)
}
