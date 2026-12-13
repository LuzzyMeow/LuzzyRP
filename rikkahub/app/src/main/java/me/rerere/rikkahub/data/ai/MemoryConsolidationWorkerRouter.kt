package me.rerere.rikkahub.data.ai

import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.model.AssistantMemoryMode
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.repository.memoryId
import kotlin.uuid.Uuid

/** 同一个调度器同时服务两套记忆：按角色当前选择的模式分派给 RP 或 RikkaHub 式记忆库。 */
class MemoryConsolidationWorkerRouter(
    private val settingsStore: SettingsStore,
    private val rpWorker: RpMemoryConsolidator,
    private val fileWorker: MemoryConsolidator,
) : MemoryConsolidationWorker {
    override suspend fun pendingOf(conversation: Conversation): PendingMemoryConversation? {
        val assistant = settingsStore.awaitLoaded().getAssistantById(conversation.assistantId)
            ?: return null
        return when (assistant.memoryMode) {
            AssistantMemoryMode.RP -> rpWorker.pendingOf(conversation)
            AssistantMemoryMode.NORMAL -> fileWorker.pendingOf(conversation)
        }
    }

    override suspend fun memoryIdsWithUpdates(): List<String> =
        (rpWorker.memoryIdsWithUpdates() + fileWorker.memoryIdsWithUpdates()).distinct()

    override suspend fun findPending(memoryId: String): List<PendingMemoryConversation> =
        when (modeOf(memoryId)) {
            AssistantMemoryMode.RP -> rpWorker.findPending(memoryId)
            AssistantMemoryMode.NORMAL -> fileWorker.findPending(memoryId)
            null -> emptyList()
        }

    override suspend fun markConsolidated(conversation: Conversation) {
        val assistant = settingsStore.awaitLoaded().getAssistantById(conversation.assistantId)
            ?: return
        when (assistant.memoryMode) {
            AssistantMemoryMode.RP -> rpWorker.markConsolidated(conversation)
            AssistantMemoryMode.NORMAL -> fileWorker.markConsolidated(conversation)
        }
    }

    override suspend fun consolidate(
        memoryId: String,
        conversationIds: Set<Uuid>,
        fullReview: Boolean,
    ): MemoryConsolidationRun? = when (modeOf(memoryId)) {
        AssistantMemoryMode.RP -> rpWorker.consolidate(memoryId, conversationIds, fullReview)
        AssistantMemoryMode.NORMAL -> fileWorker.consolidate(memoryId, conversationIds, fullReview)
        null -> null
    }

    private suspend fun modeOf(memoryId: String): AssistantMemoryMode? {
        val assistants = settingsStore.awaitLoaded().assistants
        if (assistants.any { it.memoryMode == AssistantMemoryMode.RP && it.id.toString() == memoryId }) {
            return AssistantMemoryMode.RP
        }
        if (assistants.any { it.memoryMode == AssistantMemoryMode.NORMAL && it.memoryId == memoryId }) {
            return AssistantMemoryMode.NORMAL
        }
        return null
    }
}
