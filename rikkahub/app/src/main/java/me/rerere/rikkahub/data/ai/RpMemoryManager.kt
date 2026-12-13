package me.rerere.rikkahub.data.ai

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.EmbeddingGenerationParams
import me.rerere.ai.provider.ModelType
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.common.android.Logging
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.firstAvailableChatModel
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.model.RpMemoryBackfillProgress
import me.rerere.rikkahub.data.model.RpMemoryEntry
import me.rerere.rikkahub.data.model.RpMemoryMode
import me.rerere.rikkahub.data.model.RpMemoryRecall
import me.rerere.rikkahub.data.model.RpMemoryRecallTrace
import me.rerere.rikkahub.data.model.RpMemoryStats
import me.rerere.rikkahub.data.model.RpMemoryTurn
import me.rerere.rikkahub.data.model.buildSummaryEmbeddingText
import me.rerere.rikkahub.data.model.cosineSimilarity
import me.rerere.rikkahub.data.model.dequantizeEmbedding
import me.rerere.rikkahub.data.model.invalidatedFromTurn
import me.rerere.rikkahub.data.model.quantizeEmbedding
import me.rerere.rikkahub.data.model.rankRpMemoryRecalls
import me.rerere.rikkahub.data.model.rpMemoryTurns
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.RpMemoryRepository
import me.rerere.rikkahub.data.repository.rpMemoryStats
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.uuid.Uuid

private const val TAG = "RpMemoryManager"
private const val EMBEDDING_BATCH_SIZE = 16

data class RpMemorySummaryResult(
    val entries: List<RpMemoryEntry>,
    val failedTurns: List<Int> = emptyList(),
    val embeddingError: String? = null,
    val secondaryError: String? = null,
)

internal fun RpMemorySummaryResult.canAdvanceWatermark(): Boolean =
    failedTurns.isEmpty() && embeddingError == null && secondaryError == null

class RpMemoryManager(
    private val providerManager: ProviderManager,
    private val usageRecorder: UsageRecorder,
    private val repository: RpMemoryRepository,
    private val conversationRepository: ConversationRepository,
    private val settingsStore: SettingsStore,
) {
    private val conversationLocks = ConcurrentHashMap<String, Mutex>()

    fun observeAll(): Flow<List<RpMemoryEntry>> = repository.observeAll()

    suspend fun stats(): RpMemoryStats = repository.getAll().rpMemoryStats()

    suspend fun loadEntries(conversationId: String): List<RpMemoryEntry> =
        repository.getForConversation(conversationId)

    suspend fun pendingTurns(conversationId: Uuid, messages: List<UIMessage>): List<RpMemoryTurn> {
        val entries = repository.getForConversation(conversationId.toString())
            .filter { !it.secondaryCompressed }
        return messages.rpMemoryTurns().filter { turn ->
            turn.isFinished && entries.none { entry -> entry.matches(turn) }
        }
    }

    /** 已有总结但缺坐标的逐轮记忆数量；增强模式下用来发现需要补向量的历史数据 */
    suspend fun missingEmbeddings(conversationId: Uuid): Int {
        val settings = settingsStore.awaitLoaded()
        if (!settings.rpMemory.enabled || settings.rpMemory.mode != RpMemoryMode.ENHANCED) return 0
        val model = settings.findModelById(settings.rpMemory.embeddingModelId)
            ?.takeIf { it.type == ModelType.EMBEDDING } ?: return 0
        return repository.getForConversation(conversationId.toString()).count {
            it.enabled &&
                !it.secondaryCompressed &&
                it.sourceUserText.isNotBlank() &&
                (it.embeddingModelId != model.id.toString() || dequantizeEmbedding(it).isEmpty())
        }
    }

    suspend fun summarizeConversation(
        conversation: me.rerere.rikkahub.data.model.Conversation,
        minUserEpochMillis: Long? = null,
        onProgress: ((RpMemoryBackfillProgress) -> Unit)? = null,
    ): RpMemorySummaryResult = withContext(Dispatchers.IO) {
        conversationLocks.getOrPut(conversation.id.toString()) { Mutex() }.withLock {
            val settings = settingsStore.awaitLoaded()
            if (!settings.rpMemory.enabled) {
                return@withLock RpMemorySummaryResult(emptyList())
            }
            val conversationId = conversation.id.toString()
            val turns = conversation.currentMessages.rpMemoryTurns().filter { it.isFinished }
            val existing = repository.getForConversation(conversationId)
            val pending = turns.filter { turn ->
                existing.none { entry -> !entry.secondaryCompressed && entry.matches(turn) } &&
                    (minUserEpochMillis == null ||
                        turn.user.createdAt.toInstant(TimeZone.currentSystemDefault())
                            .toEpochMilliseconds() > minUserEpochMillis)
            }
            onProgress?.invoke(
                RpMemoryBackfillProgress(
                    running = true,
                    total = pending.size,
                    message = if (pending.isEmpty()) "记忆已是最新" else "正在生成逐轮总结",
                )
            )
            val failedTurns = mutableListOf<Int>()
            if (pending.isNotEmpty()) {
                val semaphore = Semaphore(settings.rpMemory.classicConcurrency)
                val nextMemoryNo = (existing.maxOfOrNull { it.memoryNo } ?: 0) + 1
                val results = coroutineScope {
                    pending.sortedBy { it.number }.mapIndexed { index, turn ->
                        async {
                            semaphore.withPermit {
                                turn.number to runCatching {
                                    summarizeTurn(
                                        conversation = conversation,
                                        allTurns = turns,
                                        turn = turn,
                                        settings = settings,
                                        memoryNo = nextMemoryNo + index,
                                    )
                                }.exceptionOrNull()
                            }
                        }
                    }.map { it.await() }
                }
                results.forEach { (turn, error) ->
                    if (error == null) return@forEach
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    failedTurns += turn
                    Log.e(TAG, "summarize turn $turn failed", error)
                    Logging.log(TAG, "summarize turn $turn failed: $error")
                }
            }
            var embeddingError: String? = null
            var secondaryError: String? = null
            if (settings.rpMemory.mode == RpMemoryMode.ENHANCED) {
                onProgress?.invoke(
                    RpMemoryBackfillProgress(
                        running = true,
                        total = pending.size,
                        completed = pending.size,
                        message = "正在生成增强向量",
                    )
                )
                runCatching { ensureEmbeddings(conversationId, settings) }
                    .onFailure {
                        embeddingError = it.message ?: it.javaClass.simpleName
                        Log.e(TAG, "embedding index failed for $conversationId", it)
                        Logging.log(TAG, "embedding index failed: $it")
                    }
            }
            onProgress?.invoke(
                RpMemoryBackfillProgress(
                    running = true,
                    total = pending.size,
                    completed = pending.size,
                    message = "正在检查二次压缩",
                )
            )
            runCatching { compressSecondary(conversation, turns, settings) }
                .onFailure {
                    secondaryError = it.message ?: it.javaClass.simpleName
                    Log.e(TAG, "secondary compression failed for $conversationId", it)
                    Logging.log(TAG, "secondary compression failed: $it")
                }
            RpMemorySummaryResult(
                entries = repository.getForConversation(conversationId),
                failedTurns = failedTurns,
                embeddingError = embeddingError,
                secondaryError = secondaryError,
            )
        }
    }

    suspend fun backfillAll(
        assistantId: Uuid? = null,
        onProgress: (RpMemoryBackfillProgress) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val settings = settingsStore.awaitLoaded()
        if (!settings.rpMemory.enabled) {
            onProgress(RpMemoryBackfillProgress(message = "记忆系统未启用"))
            return@withContext
        }
        val conversations = mutableListOf<me.rerere.rikkahub.data.model.Conversation>()
        for (id in conversationRepository.getAllConversationIds()) {
            conversationRepository.getConversationById(Uuid.parse(id))
                ?.takeIf { assistantId == null || it.assistantId == assistantId }
                ?.let(conversations::add)
        }
        var completed = 0
        var totalPending = 0
        onProgress(RpMemoryBackfillProgress(running = true, message = "正在扫描待补录对话"))
        val pendingByConversation = mutableListOf<Pair<me.rerere.rikkahub.data.model.Conversation, Int>>()
        for (conversation in conversations) {
            val pending = pendingTurns(conversation.id, conversation.currentMessages)
            // 总结齐全但缺向量的会话也要补，否则历史数据里的空洞永远修不掉
            val missingEmbeddings = missingEmbeddings(conversation.id)
            val work = pending.size + missingEmbeddings
            if (work > 0) pendingByConversation += conversation to work
        }
        totalPending = pendingByConversation.sumOf { it.second }
        onProgress(
            RpMemoryBackfillProgress(
                running = true,
                total = totalPending,
                message = if (totalPending == 0) "没有待补录记忆" else "开始补录 $totalPending 轮记忆",
            )
        )
        pendingByConversation.forEach { (conversation, count) ->
            // 已经有逐轮总结的会话也要跑一遍，否则历史数据里缺失的向量永远补不上
            val result = summarizeConversation(conversation)
            result.failedTurns.forEach { Log.e(TAG, "backfill turn $it failed in ${conversation.id}") }
            completed += count
            onProgress(
                RpMemoryBackfillProgress(
                    running = true,
                    completed = completed,
                    total = totalPending,
                    message = "已补录 $completed / $totalPending 轮",
                )
            )
        }
        onProgress(
            RpMemoryBackfillProgress(
                running = false,
                completed = completed,
                total = totalPending,
                message = "补录完成",
            )
        )
    }

    suspend fun recall(
        conversationId: String,
        query: String,
        settings: Settings,
        entries: List<RpMemoryEntry>? = null,
        activeMessageIds: Set<String>? = null,
    ): List<RpMemoryRecall> = recallWithTrace(
        conversationId = conversationId,
        query = query,
        settings = settings,
        entries = entries,
        activeMessageIds = activeMessageIds,
    )?.recalls.orEmpty()

    suspend fun recallWithTrace(
        conversationId: String,
        query: String,
        settings: Settings,
        entries: List<RpMemoryEntry>? = null,
        activeMessageIds: Set<String>? = null,
    ): RpMemoryRecallTrace? {
        if (settings.rpMemory.mode != RpMemoryMode.ENHANCED || query.isBlank()) return null
        val embeddingModel = settings.findModelById(settings.rpMemory.embeddingModelId)
            ?.takeIf { it.type == ModelType.EMBEDDING } ?: return null
        val available = entries ?: loadEntries(conversationId)
        val candidates = available.filter {
            it.conversationId == conversationId &&
            it.enabled &&
                !it.secondaryCompressed &&
                (activeMessageIds == null || it.sourceAssistantIds.any(activeMessageIds::contains)) &&
                it.embeddingModelId == embeddingModel.id.toString() &&
                it.embeddingQ != null &&
                dequantizeEmbedding(it).isNotEmpty()
        }
        if (candidates.isEmpty()) return null
        val startedAt = System.currentTimeMillis()
        return runCatching {
            val queryVector = requestEmbeddings(settings, embeddingModel.id, listOf(query)).single()
            val recalls = rankRpMemoryRecalls(
                candidates = candidates.map { entry ->
                    RpMemoryRecall(
                        entry = entry,
                        score = cosineSimilarity(queryVector.toFloatArray(), dequantizeEmbedding(entry)),
                    )
                },
                limit = RP_MEMORY_RECALL_LIMIT,
                minSimilarity = RP_MEMORY_RECALL_MIN_SIMILARITY,
            )
            RpMemoryRecallTrace(
                query = query,
                modelId = embeddingModel.id.toString(),
                modelName = embeddingModel.displayName,
                candidateCount = candidates.size,
                recalls = recalls,
                durationMs = System.currentTimeMillis() - startedAt,
            )
        }.getOrElse { error ->
            Logging.log(TAG, "enhanced recall failed: $error")
            RpMemoryRecallTrace(
                query = query,
                modelId = embeddingModel.id.toString(),
                modelName = embeddingModel.displayName,
                candidateCount = candidates.size,
                recalls = emptyList(),
                error = error.message ?: error.javaClass.simpleName,
                durationMs = System.currentTimeMillis() - startedAt,
            )
        }
    }

    fun compactMessages(
        messages: List<UIMessage>,
        settings: Settings,
        entries: List<RpMemoryEntry>,
    ): List<UIMessage> {
        if (!settings.rpMemory.enabled || entries.isEmpty()) return messages
        return compactRpMemoryMessages(
            messages = messages,
            keepFloors = settings.rpMemory.summaryKeepFloors,
            entries = entries,
        )
    }

    fun applyEnhancedRecall(messages: List<UIMessage>, recalls: List<RpMemoryRecall>): List<UIMessage> {
        if (recalls.isEmpty()) return messages
        val index = messages.indexOfLast { it.role == MessageRole.USER }
        if (index < 0) return messages
        val block = buildString {
            appendLine("<enhanced_memory_recall>")
            rpEnhancedMemoryRecallDescription.forEach { appendLine(it) }
            recalls.forEach { recall ->
                appendLine(
                    "  <memory_fragment id=\"M${xmlAttribute(recall.entry.memoryNo)}\" " +
                        "turn=\"${xmlAttribute(recall.entry.turn)}\" " +
                        "similarity=\"${"%.1f".format(recall.score * 100f)}%\">"
                )
                appendLine("    <user_input>${xmlText(recall.entry.sourceUserText)}</user_input>")
                appendLine("    <summary>${xmlText(recall.entry.summary)}</summary>")
                appendLine("  </memory_fragment>")
            }
            append("</enhanced_memory_recall>")
        }
        return messages.mapIndexed { messageIndex, message ->
            if (messageIndex == index) {
                message.copy(parts = message.parts + UIMessagePart.Text("\n\n$block"))
            } else {
                message
            }
        }
    }

    suspend fun retry(entryId: String) = withContext(Dispatchers.IO) {
        val entry = repository.getById(entryId) ?: return@withContext
        val conversation = conversationRepository.getConversationById(Uuid.parse(entry.conversationId))
            ?: return@withContext
        val settings = settingsStore.awaitLoaded()
        if (entry.secondaryCompressed) {
            val sources = entry.sourceMemoryIds.mapNotNull { repository.getById(it) }
                .sortedBy { it.turn }
            if (sources.isEmpty()) return@withContext
            val summary = requestSecondarySummary(conversation, sources, settings)
            repository.upsert(
                entry.copy(
                    summary = summary,
                    summaryModelId = settings.rpSummaryModelId(),
                    updatedAt = System.currentTimeMillis(),
                )
            )
            return@withContext
        }
        val turns = conversation.currentMessages.rpMemoryTurns()
        val turn = turns.firstOrNull { candidate ->
            candidate.assistants.any { it.id.toString() in entry.sourceAssistantIds }
        } ?: turns.firstOrNull { it.number == entry.turn } ?: return@withContext
        val summary = requestClassicSummary(conversation, turns, turn, settings)
        repository.upsert(
            entry.copy(
                turn = turn.number,
                summary = summary,
                sourceUserIds = listOf(turn.user.id.toString()),
                sourceAssistantIds = turn.assistants.map { it.id.toString() },
                sourceUserText = turn.userText,
                sourceAssistantText = turn.assistantText,
                summaryModelId = settings.rpSummaryModelId(),
                embeddingModelId = null,
                embeddingQ = null,
                embeddingScale = 0f,
                embeddingDims = 0,
                updatedAt = System.currentTimeMillis(),
            )
        )
        if (settings.rpMemory.mode == RpMemoryMode.ENHANCED) {
            runCatching { ensureEmbeddings(entry.conversationId, settings) }
        }
        removeDependentSecondary(entry)
        runCatching { compressSecondary(conversation, turns, settings) }
    }

    suspend fun delete(entryId: String) {
        val entry = repository.getById(entryId) ?: return
        removeDependentSecondary(entry)
        repository.delete(entryId)
    }

    suspend fun clearAll() = repository.clearAll()

    suspend fun clearAssistant(assistantId: Uuid) =
        repository.deleteForAssistant(assistantId.toString())

    suspend fun deleteFromTurn(conversationId: String, turn: Int) {
        if (turn <= 0) return
        repository.getForConversation(conversationId)
            .invalidatedFromTurn(turn)
            .forEach { repository.delete(it.id) }
    }

    private suspend fun removeDependentSecondary(entry: RpMemoryEntry) {
        if (entry.secondaryCompressed) return
        val conversationId = entry.conversationId
        repository.getForConversation(conversationId)
            .filter { it.secondaryCompressed && entry.id in it.sourceMemoryIds }
            .forEach { repository.delete(it.id) }
    }

    private suspend fun summarizeTurn(
        conversation: me.rerere.rikkahub.data.model.Conversation,
        allTurns: List<RpMemoryTurn>,
        turn: RpMemoryTurn,
        settings: Settings,
        memoryNo: Int,
    ) {
        val summary = requestClassicSummary(conversation, allTurns, turn, settings)
        val current = repository.getForConversation(conversation.id.toString())
        if (current.any { !it.secondaryCompressed && it.matches(turn) }) return
        val memory = RpMemoryEntry(
            assistantId = conversation.assistantId.toString(),
            conversationId = conversation.id.toString(),
            memoryNo = memoryNo,
            turn = turn.number,
            summary = summary,
            sourceUserIds = listOf(turn.user.id.toString()),
            sourceAssistantIds = turn.assistants.map { it.id.toString() },
            sourceUserText = turn.userText,
            sourceAssistantText = turn.assistantText,
            summaryModelId = settings.rpSummaryModelId(),
        )
        repository.upsert(memory)
    }

    private suspend fun requestClassicSummary(
        conversation: me.rerere.rikkahub.data.model.Conversation,
        allTurns: List<RpMemoryTurn>,
        target: RpMemoryTurn,
        settings: Settings,
    ): String {
        val assistant = settings.assistants.find { it.id == conversation.assistantId }
        val system = UIMessage.system(
            buildRpClassicSummarySystemPrompt(
                userName = settings.displaySetting.userNickname,
                characterName = assistant?.name.orEmpty(),
            )
        )
        val contextTurns = allTurns.filter { it.number in (target.number - 3)..target.number }
        val request = buildList {
            add(system)
            contextTurns.forEach { turn ->
                val marker = if (turn.number == target.number) {
                    "【最新对话：唯一总结目标｜第 ${turn.number} 轮】"
                } else {
                    "【历史背景：仅供理解，不得作为总结目标｜第 ${turn.number} 轮】"
                }
                add(UIMessage.user("$marker\n${turn.userText}"))
                add(UIMessage.assistant("$marker\n${turn.assistantText}"))
            }
            add(UIMessage.user(buildRpClassicSummaryFinalInstruction(target.number)))
        }
        return requestCompletion(conversation, settings, request)
    }

    private suspend fun requestSecondarySummary(
        conversation: me.rerere.rikkahub.data.model.Conversation,
        sources: List<RpMemoryEntry>,
        settings: Settings,
    ): String {
        val ordered = sources.sortedBy { it.turn }
        val assistant = settings.assistants.find { it.id == conversation.assistantId }
        val start = ordered.firstOrNull()?.turn ?: 1
        val end = ordered.lastOrNull()?.turn ?: start
        val request = listOf(
            UIMessage.system(
                buildRpClassicSecondarySummaryPrompt(
                    userName = settings.displaySetting.userNickname,
                    characterName = assistant?.name.orEmpty(),
                    startTurn = start,
                    endTurn = end,
                )
            ),
            UIMessage.user(ordered.joinToString("\n\n") { "【第 ${it.turn} 轮】\n${it.summary}" }),
        )
        return requestCompletion(conversation, settings, request)
    }

    private suspend fun requestCompletion(
        conversation: me.rerere.rikkahub.data.model.Conversation,
        settings: Settings,
        messages: List<UIMessage>,
    ): String {
        val model = settings.findModelById(settings.memoryModelId, settings.chatModelId)
            ?: settings.firstAvailableChatModel
            ?: error("请先选择记忆总结模型")
        val providerSetting = model.findProvider(settings.providers)
            ?: error("记忆总结模型没有可用的提供商")
        val provider = usageRecorder.wrap(
            providerManager.getProviderByType(providerSetting),
            UsageTag(
                source = UsageSource.MEMORY,
                assistantId = conversation.assistantId,
                conversationId = conversation.id,
            ),
        )
        val result = provider.generateText(
            providerSetting = providerSetting,
            messages = messages,
            params = backgroundTextGenerationParams(
                model = model,
                sessionId = Uuid.random(),
                reasoningLevel = settings.memoryModelReasoningLevel,
            ).copy(temperature = 0.2f, maxTokens = null),
        )
        val summary = result.message.toText()
            .replace(Regex("^```(?:text|markdown)?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*```$"), "")
            .replace(Regex("^(?:最新对话总结|总结)[:：]\\s*"), "")
            .trim()
            .replace(Regex("\\n{3,}"), "\n\n")
        if (summary.isBlank()) error("记忆总结模型没有返回有效内容")
        return summary
    }

    private suspend fun ensureEmbeddings(conversationId: String, settings: Settings) {
        val model = settings.findModelById(settings.rpMemory.embeddingModelId)
            ?.takeIf { it.type == ModelType.EMBEDDING } ?: return
        val sources = repository.getForConversation(conversationId)
            .filter {
                it.enabled &&
                    !it.secondaryCompressed &&
                    it.sourceUserText.isNotBlank() &&
                    (it.embeddingModelId != model.id.toString() ||
                        it.embeddingQ == null ||
                        dequantizeEmbedding(it).isEmpty())
            }
        sources.chunked(EMBEDDING_BATCH_SIZE).forEach { batch ->
            val vectors = requestEmbeddings(
                settings = settings,
                modelId = model.id,
                inputs = batch.map { buildSummaryEmbeddingText(it.sourceUserText, it.summary) },
            )
            val updates = batch.zip(vectors).mapNotNull { (entry, vector) ->
                val packed = quantizeEmbedding(vector) ?: return@mapNotNull null
                entry.copy(
                    embeddingModelId = model.id.toString(),
                    embeddingQ = packed.first,
                    embeddingScale = packed.second,
                    embeddingDims = packed.third,
                    updatedAt = System.currentTimeMillis(),
                )
            }
            repository.upsertAll(updates)
        }
    }

    private suspend fun requestEmbeddings(
        settings: Settings,
        modelId: Uuid,
        inputs: List<String>,
    ): List<List<Float>> {
        if (inputs.isEmpty()) return emptyList()
        val model = settings.findModelById(modelId)
            ?.takeIf { it.type == ModelType.EMBEDDING } ?: error("请先选择向量模型")
        val providerSetting = model.findProvider(settings.providers)
            ?: error("向量模型没有可用的提供商")
        val provider = providerManager.getProviderByType(providerSetting)
        val result = provider.generateEmbedding(
            providerSetting = providerSetting,
            params = EmbeddingGenerationParams(
                model = model,
                input = inputs,
                customHeaders = model.customHeaders,
                customBody = model.customBodies,
            ),
        )
        if (result.embeddings.size != inputs.size) error("向量接口返回的数据不完整")
        return result.embeddings
    }

    private suspend fun compressSecondary(
        conversation: me.rerere.rikkahub.data.model.Conversation,
        turns: List<RpMemoryTurn>,
        settings: Settings,
    ) {
        val totalTurns = turns.maxOfOrNull { it.number } ?: return
        val compressionLimit = max(0, totalTurns - RP_MEMORY_KEEP_TURNS)
        if (compressionLimit < RP_MEMORY_SECONDARY_GROUP_SIZE) return
        val entries = repository.getForConversation(conversation.id.toString())
        val activeAssistantIds = turns.flatMapTo(hashSetOf()) { turn ->
            turn.assistants.map { it.id.toString() }
        }
        val baseByTurn = entries.filter { entry ->
            !entry.secondaryCompressed && (
                entry.sourceAssistantIds.any(activeAssistantIds::contains) ||
                    (entry.sourceAssistantIds.isEmpty() && turns.any { it.number == entry.turn })
                )
        }.associateBy { it.turn }
        val covered = entries.filter { it.secondaryCompressed }
            .flatMapTo(hashSetOf()) { it.sourceMemoryIds }
        val groups = (1..compressionLimit).step(RP_MEMORY_SECONDARY_GROUP_SIZE)
            .mapNotNull { start ->
                val group = (start until start + RP_MEMORY_SECONDARY_GROUP_SIZE)
                    .mapNotNull { baseByTurn[it] }
                if (group.size != RP_MEMORY_SECONDARY_GROUP_SIZE) return@mapNotNull null
                if (group.any { it.id in covered }) return@mapNotNull null
                group
            }
        if (groups.isEmpty()) return
        val nextMemoryNo = (entries.maxOfOrNull { it.memoryNo } ?: 0) + 1
        val semaphore = Semaphore(settings.rpMemory.classicConcurrency)
        coroutineScope {
            groups.mapIndexed { index, group ->
                async {
                    semaphore.withPermit {
                        val summary = requestSecondarySummary(conversation, group, settings)
                        val memory = RpMemoryEntry(
                            assistantId = conversation.assistantId.toString(),
                            conversationId = conversation.id.toString(),
                            memoryNo = nextMemoryNo + index,
                            turn = group.last().turn,
                            turnStart = group.first().turn,
                            turnEnd = group.last().turn,
                            summary = summary,
                            secondaryCompressed = true,
                            sourceUserIds = group.flatMap { it.sourceUserIds }.distinct(),
                            sourceAssistantIds = group.flatMap { it.sourceAssistantIds }.distinct(),
                            sourceMemoryIds = group.map { it.id },
                            summaryModelId = settings.rpSummaryModelId(),
                        )
                        repository.upsert(memory)
                    }
                }
            }.forEach { it.await() }
        }
    }

    private fun RpMemoryEntry.matches(turn: RpMemoryTurn): Boolean {
        if (sourceAssistantIds.isNotEmpty() && turn.assistants.any { it.id.toString() in sourceAssistantIds }) {
            return true
        }
        return sourceAssistantIds.isEmpty() && this.turn == turn.number
    }
}

private fun UIMessage.withText(text: String): UIMessage =
    copy(parts = listOf(UIMessagePart.Text(text)))

internal fun compactRpMemoryMessages(
    messages: List<UIMessage>,
    keepFloors: Int,
    entries: List<RpMemoryEntry>,
): List<UIMessage> {
    val candidateCount = max(0, messages.size - keepFloors)
    if (candidateCount <= 0 || entries.isEmpty()) return messages
    val baseEntries = entries.filter { it.enabled && !it.secondaryCompressed }
    val secondaryEntries = entries.filter { it.enabled && it.secondaryCompressed }
    val baseByAssistantId = buildMap {
        baseEntries.forEach { entry ->
            entry.sourceAssistantIds.forEach { put(it, entry) }
        }
    }
    val secondaryByAssistantId = buildMap {
        secondaryEntries.forEach { entry ->
            entry.sourceAssistantIds.forEach { put(it, entry) }
        }
    }
    val messageIndex = messages.mapIndexed { index, message -> message.id to index }.toMap()
    val replacements = mutableMapOf<Int, UIMessage>()
    val removed = mutableSetOf<Int>()
    val turns = messages.rpMemoryTurns()
    val handledSecondary = mutableSetOf<String>()

    turns.forEach { turn ->
        if (turn.endIndex >= candidateCount) return@forEach
        val secondary = turn.assistants
            .firstNotNullOfOrNull { secondaryByAssistantId[it.id.toString()] }
        if (secondary != null && handledSecondary.add(secondary.id)) {
            val groupTurns = turns.filter { candidate ->
                candidate.endIndex < candidateCount && candidate.assistants.any {
                    secondaryByAssistantId[it.id.toString()]?.id == secondary.id
                }
            }
            val retained = groupTurns.lastOrNull() ?: turn
            groupTurns.forEach { candidate ->
                if (candidate === retained) {
                    candidate.assistants.drop(1).forEach { assistant ->
                        messageIndex[assistant.id]?.let(removed::add)
                    }
                } else {
                    removed += candidate.startIndex..candidate.endIndex
                }
            }
            replacements[retained.startIndex] = retained.user.withText(
                "总结记忆 第 ${secondary.turnStart}-${secondary.turnEnd} 轮"
            )
            val assistant = retained.assistants.firstOrNull()
            val assistantIndex = assistant?.let { messageIndex[it.id] }
            if (assistant != null && assistantIndex != null) {
                replacements[assistantIndex] =
                    assistant.withText("[M${secondary.memoryNo}]\n${secondary.summary}")
            }
            return@forEach
        }
        if (secondary != null) return@forEach
        val memory = turn.assistants
            .firstNotNullOfOrNull { baseByAssistantId[it.id.toString()] }
            ?: baseEntries.firstOrNull {
                it.sourceAssistantIds.isEmpty() && it.turn == turn.number
            }
            ?: return@forEach
        val assistant = turn.assistants.firstOrNull() ?: return@forEach
        turn.assistants.drop(1).forEach { extra ->
            messageIndex[extra.id]?.let(removed::add)
        }
        messageIndex[assistant.id]?.let { index ->
            replacements[index] = assistant.withText("[M${memory.memoryNo}]\n${memory.summary}")
        }
    }

    return messages.mapIndexedNotNull { index, message ->
        if (index in removed) null else replacements[index] ?: message
    }
}

private fun Settings.rpSummaryModelId(): String? =
    (findModelById(memoryModelId, chatModelId) ?: firstAvailableChatModel)?.id?.toString()

private fun xmlAttribute(value: Any?): String = value.toString()
    .replace("&", "&amp;")
    .replace("\"", "&quot;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")

private fun xmlText(value: Any?): String = value.toString()
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
