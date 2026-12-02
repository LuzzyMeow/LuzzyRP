package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.db.dao.MemoryConsolidationDAO
import me.rerere.rikkahub.data.db.entity.MemoryConsolidationEntity
import me.rerere.rikkahub.data.model.Conversation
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
        else settings.assistants.map { it.id.toString() }
    }

    override suspend fun findPending(memoryId: String): List<PendingMemoryConversation> =
        withContext(Dispatchers.IO) {
            val settings = settingsStore.awaitLoaded()
            val assistantId = Uuid.parse(memoryId)
            if (!settings.rpMemory.enabled) return@withContext emptyList()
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
            if (turns.isNotEmpty()) pending += conversation
        }
        if (pending.isEmpty()) return@withContext null

        val changed = mutableSetOf<String>()
        val advanced = mutableSetOf<Uuid>()
        pending.forEach { conversation ->
            val watermark = consolidationDao.getConsolidatedAt(conversation.id.toString())
            val created = manager.summarizeConversation(
                conversation = conversation,
                minUserEpochMillis = watermark?.takeUnless { fullReview },
            )
            created.forEach { changed += it.id }
            advanced += conversation.id
            advance(conversation)
        }
        MemoryConsolidationRun(
            memoryId = memoryId,
            finishedAt = System.currentTimeMillis(),
            fullReview = fullReview,
            changedPaths = changed.toList(),
            advancedConversations = advanced,
        )
    }

    private suspend fun pendingFor(
        conversation: Conversation,
        initializeWatermark: Boolean,
    ): PendingMemoryConversation? = withContext(Dispatchers.IO) {
        val settings = settingsStore.awaitLoaded()
        if (!settings.rpMemory.enabled) return@withContext null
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
        if (pending.isEmpty()) return@withContext null
        PendingMemoryConversation(
            conversationId = conversation.id,
            memoryId = conversation.assistantId.toString(),
            turns = pending.size,
            automatic = true,
        )
    }

    private suspend fun advance(conversation: Conversation) {
        val timestamp = conversation.currentMessages.lastOrNull()?.createdAt
            ?.toInstant(TimeZone.currentSystemDefault())
            ?.toEpochMilliseconds()
            ?: conversation.updateAt.toEpochMilli()
        consolidationDao.upsert(MemoryConsolidationEntity(conversation.id.toString(), timestamp))
    }
}
