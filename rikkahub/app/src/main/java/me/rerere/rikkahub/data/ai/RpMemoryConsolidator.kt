package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.db.dao.MemoryConsolidationDAO
import me.rerere.rikkahub.data.db.entity.MemoryConsolidationEntity
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.AssistantMemoryMode
import me.rerere.rikkahub.data.model.rpMemoryTurns
import me.rerere.rikkahub.data.repository.ConversationRepository
import kotlin.uuid.Uuid

class RpMemoryConsolidator(
    private val settingsStore: SettingsStore,
    private val conversationRepository: ConversationRepository,
    private val manager: RpMemoryManager,
    private val consolidationDao: MemoryConsolidationDAO,
) : MemoryConsolidationWorker {
    override suspend fun pendingOf(conversation: Conversation): PendingMemoryConversation? =
        pendingFor(conversation, initializeWatermark = true)

    override suspend fun memoryIdsWithUpdates(): List<String> = withContext(Dispatchers.IO) {
        val settings = settingsStore.awaitLoaded()
        if (!settings.rpMemory.enabled) emptyList()
        else settings.assistants
            .filter { it.memoryMode == AssistantMemoryMode.RP }
            .map { it.id.toString() }
    }

    override suspend fun findPending(memoryId: String): List<PendingMemoryConversation> =
        withContext(Dispatchers.IO) {
            val settings = settingsStore.awaitLoaded()
            val assistantId = Uuid.parse(memoryId)
            if (!settings.rpMemory.enabled) return@withContext emptyList()
            val assistant = settings.getAssistantById(assistantId)
                ?: return@withContext emptyList()
            if (assistant.memoryMode != AssistantMemoryMode.RP) return@withContext emptyList()
            val pending = mutableListOf<PendingMemoryConversation>()
            for (id in conversationRepository.getAllConversationIds()) {
                val conversation = conversationRepository.getConversationById(Uuid.parse(id)) ?: continue
                if (conversation.assistantId != assistantId) continue
                pendingFor(conversation, initializeWatermark = false)?.let(pending::add)
            }
            pending
        }

    override suspend fun markConsolidated(conversation: Conversation) {
        advance(conversation)
    }

    override suspend fun consolidate(
        memoryId: String,
        conversationIds: Set<Uuid>,
        fullReview: Boolean,
    ): MemoryConsolidationRun? = withContext(Dispatchers.IO) {
        val settings = settingsStore.awaitLoaded()
        if (!settings.rpMemory.enabled) return@withContext null
        val assistantId = Uuid.parse(memoryId)
        val assistant = settings.getAssistantById(assistantId) ?: return@withContext null
        if (assistant.memoryMode != AssistantMemoryMode.RP) return@withContext null
        val conversations = if (fullReview) {
            val all = mutableListOf<Conversation>()
            for (id in conversationRepository.getAllConversationIds()) {
                val conversation = conversationRepository.getConversationById(Uuid.parse(id)) ?: continue
                if (conversation.assistantId == assistantId) all += conversation
            }
            all
        } else {
            val selected = mutableListOf<Conversation>()
            for (id in conversationIds) {
                val conversation = conversationRepository.getConversationById(id) ?: continue
                if (conversation.assistantId == assistantId) selected += conversation
            }
            selected
        }
        val pending = mutableListOf<Conversation>()
        for (conversation in conversations) {
            val turns = manager.pendingTurns(conversation.id, conversation.currentMessages)
            // 总结齐全但缺向量的历史数据也算待整理，否则开启增强模式后旧记忆永远不会补坐标
            if (turns.isNotEmpty() || manager.missingEmbeddings(conversation.id) > 0) {
                pending += conversation
            }
        }
        if (pending.isEmpty()) return@withContext null

        val changed = mutableSetOf<String>()
        val advanced = mutableSetOf<Uuid>()
        val failures = mutableListOf<String>()
        pending.forEach { conversation ->
            val watermark = consolidationDao.getConsolidatedAt(conversation.id.toString())
            val result = manager.summarizeConversation(
                conversation = conversation,
                minUserEpochMillis = watermark?.takeUnless { fullReview },
            )
            result.entries.forEach { changed += it.id }
            // 有轮次没总结成功时不推进水位，下一轮会把它们连同新轮次一起重试
            if (result.canAdvanceWatermark()) {
                advanced += conversation.id
                advance(conversation)
            } else {
                if (result.failedTurns.isNotEmpty()) {
                    failures += "第 ${result.failedTurns.sorted().joinToString("、")} 轮总结失败"
                }
                result.embeddingError?.let { failures += "向量生成失败：$it" }
            }
        }
        MemoryConsolidationRun(
            memoryId = memoryId,
            finishedAt = System.currentTimeMillis(),
            fullReview = fullReview,
            changedPaths = changed.toList(),
            advancedConversations = advanced,
            // 上报成失败，调度器就不会每隔两分钟重试一次；下一轮对话结束会重新尝试
            error = failures.takeIf { it.isNotEmpty() }?.joinToString("；"),
        )
    }

    private suspend fun pendingFor(
        conversation: Conversation,
        initializeWatermark: Boolean,
    ): PendingMemoryConversation? = withContext(Dispatchers.IO) {
        val settings = settingsStore.awaitLoaded()
        if (!settings.rpMemory.enabled) return@withContext null
        val assistant = settings.getAssistantById(conversation.assistantId)
            ?: return@withContext null
        if (assistant.memoryMode != AssistantMemoryMode.RP) return@withContext null
        val finished = conversation.currentMessages
            .rpMemoryTurns()
            .filter { it.isFinished }
        if (finished.isEmpty()) return@withContext null
        val storedWatermark = consolidationDao.getConsolidatedAt(conversation.id.toString())
        val watermark = storedWatermark ?: if (initializeWatermark) {
            val baseline = finished.last().user.createdAt
                .toInstant(TimeZone.currentSystemDefault())
                .toEpochMilliseconds() - 1
            consolidationDao.upsert(
                MemoryConsolidationEntity(conversation.id.toString(), baseline)
            )
            baseline
        } else {
            return@withContext null
        }
        val pending = manager.pendingTurns(conversation.id, conversation.currentMessages)
            .filter {
                it.user.createdAt.toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds() > watermark
            }
        if (pending.isEmpty()) {
            // 没有新轮次但历史记忆缺向量时也要报出来，让整理流程顺手补上
            if (manager.missingEmbeddings(conversation.id) == 0) return@withContext null
            return@withContext PendingMemoryConversation(
                conversationId = conversation.id,
                memoryId = conversation.assistantId.toString(),
                turns = 1,
                automatic = true,
            )
        }
        PendingMemoryConversation(
            conversationId = conversation.id,
            memoryId = conversation.assistantId.toString(),
            turns = pending.size,
            automatic = true,
        )
    }

    private suspend fun advance(conversation: Conversation) {
        // 只能用已完成轮次推进：整理要跑几十秒，期间用户可能刚发出下一条还没回复的消息，
        // 用最后一条消息会把这一轮直接跳过，之后永远不再总结
        val timestamp = conversation.currentMessages
            .rpMemoryTurns()
            .filter { it.isFinished }
            .maxOfOrNull {
                it.user.createdAt.toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds()
            }
            ?: conversation.updateAt.toEpochMilli()
        val stored = consolidationDao.getConsolidatedAt(conversation.id.toString())
        if (stored != null && stored > timestamp) return
        consolidationDao.upsert(MemoryConsolidationEntity(conversation.id.toString(), timestamp))
    }
}
