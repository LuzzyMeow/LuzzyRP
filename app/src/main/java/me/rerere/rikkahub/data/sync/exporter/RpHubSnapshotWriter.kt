package me.rerere.rikkahub.data.sync.exporter

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.RpMemoryEntry
import me.rerere.rikkahub.data.model.RpMemoryMode
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.RpMemoryRepository
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/**
 * 生成 RP-Hub 可直接读取的交接快照，字段与 RpHubSnapshotReader 对齐。
 */
object RpHubSnapshotWriter {
    const val FORMAT = "luzzyrp-snapshot"
    const val FILE_NAME = "luzzyri_snapshot.json"
    private const val VERSION = 1

    suspend fun build(
        json: Json,
        settings: Settings,
        conversationRepository: ConversationRepository,
        memoryRepository: RpMemoryRepository,
    ): String {
        val conversationsByAssistant = mutableMapOf<String, MutableList<Conversation>>()
        conversationRepository.getAllConversationIds().forEach { id ->
            val uuid = runCatching { kotlin.uuid.Uuid.parse(id) }.getOrNull() ?: return@forEach
            val conversation = conversationRepository.getConversationById(uuid) ?: return@forEach
            conversationsByAssistant.getOrPut(conversation.assistantId.toString()) { mutableListOf() }
                .add(conversation)
        }
        val memoriesByConversation = memoryRepository.getAll()
            .groupBy { it.conversationId }
        return build(
            json = json,
            settings = settings,
            conversationsByAssistant = conversationsByAssistant,
            memoriesByConversation = memoriesByConversation,
        )
    }

    fun build(
        json: Json,
        settings: Settings,
        conversationsByAssistant: Map<String, List<Conversation>>,
        memoriesByConversation: Map<String, List<RpMemoryEntry>>,
    ): String {
        val lorebooks = settings.lorebooks.associateBy { it.id.toString() }
        val characters = settings.assistants.map { assistant ->
            val conversations = conversationsByAssistant[assistant.id.toString()].orEmpty()
                .sortedBy { it.createAt }
            buildCharacter(
                json = json,
                assistant = assistant,
                lorebooks = lorebooks,
                conversations = conversations,
                memoriesByConversation = memoriesByConversation,
            )
        }

        val root = buildJsonObject {
            put("format", FORMAT)
            put("version", VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("source", "luzzyri")
            put("characters", JsonArray(characters))
            put("providers", buildProviders(settings.providers))
            put("memorySettings", buildJsonObject {
                put("enabled", settings.rpMemory.enabled)
                put(
                    "mode",
                    if (settings.rpMemory.mode == RpMemoryMode.ENHANCED) "enhanced" else "classic"
                )
                put("summaryKeepFloors", settings.rpMemory.summaryKeepFloors)
                put("classicConcurrency", settings.rpMemory.classicConcurrency)
            })
            put("globalWorldInfo", JsonArray(emptyList()))
            put("user", buildUser(settings))
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    private fun buildCharacter(
        json: Json,
        assistant: Assistant,
        lorebooks: Map<String, Lorebook>,
        conversations: List<Conversation>,
        memoriesByConversation: Map<String, List<RpMemoryEntry>>,
    ): JsonObject {
        val lorebookIds = assistant.lorebookIds + conversations.flatMap { it.lorebookIds }
        val worldEntries = lorebookIds.distinct()
            .mapNotNull { lorebooks[it.toString()] }
            .flatMap { it.entries }
        val chats = conversations.map { conversation ->
            buildJsonObject {
                put("branchId", conversation.id.toString())
                put("name", conversation.title.ifBlank { assistant.name })
                put("parentId", "")
                put("createdAt", conversation.createAt.toEpochMilli())
                put("messages", buildMessages(conversation))
                put("memories", buildMemories(memoriesByConversation[conversation.id.toString()].orEmpty()))
            }
        }
        return buildJsonObject {
            put("uuid", assistant.id.toString())
            put("sourceId", assistant.id.toString())
            put("name", assistant.name)
            put("description", assistant.systemPrompt)
            put("personality", "")
            put("firstMessage", assistant.presetMessages.firstOrNull()?.toText().orEmpty())
            put("creatorNotes", "")
            put("avatar", avatarText(assistant.avatar))
            put("createdAt", System.currentTimeMillis())
            put("worldInfo", buildWorldEntries(worldEntries))
            put("chats", JsonArray(chats))
        }
    }

    private fun buildMessages(conversation: Conversation): JsonArray =
        buildJsonArray {
            conversation.messageNodes.forEach { node ->
                val message = node.messages.getOrNull(node.selectIndex) ?: return@forEach
                val content = message.toText().trim()
                val reasoning = message.reasoning
                if (content.isEmpty() && reasoning.isBlank()) return@forEach
                add(buildJsonObject {
                    put("id", message.id.toString())
                    put("role", message.role.name.lowercase())
                    put("content", content)
                    put("reasoning", reasoning)
                    put(
                        "createdAt",
                        message.createdAt.toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds()
                    )
                })
            }
        }

    private fun buildMemories(entries: List<RpMemoryEntry>): JsonArray =
        buildJsonArray {
            entries.sortedBy { it.turn }.forEach { entry ->
                add(buildJsonObject {
                    put("no", entry.memoryNo)
                    put("turn", entry.turn)
                    put("turnStart", entry.turnStart)
                    put("turnEnd", entry.turnEnd)
                    put("summary", entry.summary)
                    put("enabled", entry.enabled)
                    put("secondaryCompressed", entry.secondaryCompressed)
                    put("sourceUserIds", JsonArray(entry.sourceUserIds.map(::JsonPrimitive)))
                    put("sourceAssistantIds", JsonArray(entry.sourceAssistantIds.map(::JsonPrimitive)))
                    put("sourceMemoryIds", JsonArray(entry.sourceMemoryIds.map(::JsonPrimitive)))
                    put("sourceUserText", entry.sourceUserText)
                    put("sourceAssistantText", entry.sourceAssistantText)
                    put("embeddingQ", entry.embeddingQ)
                    put("embeddingScale", entry.embeddingScale)
                    put("embeddingDims", entry.embeddingDims)
                    put("createdAt", entry.createdAt)
                    put("timestamp", entry.createdAt)
                    put("updatedAt", entry.updatedAt)
                    put("sourceMemories", JsonArray(emptyList()))
                })
            }
        }

    private fun buildWorldEntries(entries: List<me.rerere.rikkahub.data.model.PromptInjection.RegexInjection>): JsonArray =
        buildJsonArray {
            entries.forEach { entry ->
                add(buildJsonObject {
                    put("comment", entry.name)
                    put("content", entry.content)
                    put("enabled", entry.enabled)
                    put("keys", JsonArray(entry.keywords.map(::JsonPrimitive)))
                    put("useRegex", entry.useRegex)
                    put("constant", entry.constantActive)
                    put("order", entry.priority)
                    put("depth", entry.injectDepth)
                    put("scanDepth", entry.scanDepth)
                })
            }
        }

    private fun buildProviders(providers: List<ProviderSetting>): JsonArray =
        buildJsonArray {
            providers.forEach { provider ->
                add(buildJsonObject {
                    put("id", provider.id.toString())
                    put("name", provider.name)
                    put(
                        "apiUrl",
                        (provider as? ProviderSetting.ApiKey)?.baseUrl.orEmpty()
                    )
                    put(
                        "apiKey",
                        (provider as? ProviderSetting.ApiKey)?.apiKey.orEmpty()
                    )
                    put("icon", "")
                })
            }
        }

    private fun buildUser(settings: Settings): JsonObject = buildJsonObject {
        val display = settings.displaySetting
        put("name", display.userNickname)
        put("description", display.userDescription)
        put("preferences", display.userPreferences)
        put("avatar", avatarText(display.userAvatar))
        put(
            "person",
            if (display.userNarrativePerspective == me.rerere.rikkahub.data.model.NarrativePerspective.SECOND_PERSON) {
                "second"
            } else {
                "third"
            }
        )
    }

    private fun avatarText(avatar: Avatar): String = when (avatar) {
        is Avatar.Image -> avatar.url
        is Avatar.Emoji -> avatar.content
        is Avatar.Dummy -> ""
    }

    private val UIMessage.reasoning: String
        get() = parts.filterIsInstance<UIMessagePart.Reasoning>()
            .joinToString("\n") { it.reasoning }
}
