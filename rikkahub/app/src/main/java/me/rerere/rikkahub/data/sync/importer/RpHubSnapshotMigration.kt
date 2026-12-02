package me.rerere.rikkahub.data.sync.importer

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.files.saveUploadFromBytes
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.InjectionPosition
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.PromptInjection
import me.rerere.rikkahub.data.model.RpMemoryEntry
import me.rerere.rikkahub.data.model.RpMemoryMode
import me.rerere.rikkahub.data.model.RpMemorySettings
import me.rerere.rikkahub.data.model.withRpCardDefaults
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.RpMemoryRepository
import me.rerere.rikkahub.utils.splitCotText
import java.time.Instant
import kotlin.uuid.Uuid

data class RpHubImportSummary(
    val characters: Int = 0,
    val lorebooks: Int = 0,
    val conversations: Int = 0,
    val memories: Int = 0,
    val providers: Int = 0,
    val skipped: Boolean = false,
)

object RpHubSnapshotMigration {
    private const val SOURCE = "LUZZYRP_SNAPSHOT"
    suspend fun migrate(
        context: Context,
        json: Json,
        openInput: () -> java.io.InputStream,
        fingerprint: String,
        current: Settings,
        assistantId: Uuid,
        conversationRepository: ConversationRepository,
        memoryRepository: RpMemoryRepository,
        filesManager: FilesManager,
        importDao: me.rerere.rikkahub.data.db.dao.ImportBatchDAO,
    ): Pair<Settings, RpHubImportSummary> = withContext(Dispatchers.IO) {
        if (importDao.find(SOURCE, fingerprint) != null) {
            return@withContext current to RpHubImportSummary(skipped = true)
        }
        val snapshot = openInput().use { input ->
            val root = json.parseToJsonElement(input.readBytes().decodeToString())
            require(RpHubSnapshotReader.matches(root)) { "not_a_luzzyrp_snapshot" }
            RpHubSnapshotReader.read(root)
        }
        val mergedSettings = mergeInto(current, snapshot) { character ->
            avatarFor(character.avatar, context, filesManager, character.name)
        }
        val mergedWithUser = snapshot.user?.let { user ->
            mergedSettings.copy(
                displaySetting = mergedSettings.displaySetting.copy(
                    userAvatar = if (user.avatar.isNotBlank()) {
                        avatarFor(user.avatar, context, filesManager, user.name)
                    } else {
                        mergedSettings.displaySetting.userAvatar
                    },
                ),
            )
        } ?: mergedSettings

        var addedConversations = 0
        var addedMemories = 0
        var addedAssistants = 0
        var addedLorebooks = 0
        var preferredAssistantId: Uuid? = null
        val newConversations = mutableListOf<Conversation>()
        val newMemories = mutableListOf<RpMemoryEntry>()

        snapshot.characters.forEach { character ->
            if (current.assistants.none { it.id == stableUuid("rp-hub-character:${character.sourceId}") }) {
                addedAssistants++
            }
            if (character.worldInfo.isNotEmpty() &&
                current.lorebooks.none { it.id == stableUuid("rp-hub-lorebook:${character.sourceId}") }
            ) {
                addedLorebooks++
            }
            val mappedId = stableUuid("rp-hub-character:${character.sourceId}")
            val lorebookId = stableUuid("rp-hub-lorebook:${character.sourceId}")

            character.chats.forEach { chat ->
                val conversationId = stableUuid("rp-hub-chat:${character.sourceId}:${chat.branchId}")
                val messageNodes = buildMessageNodes(chat.messages, json)
                if (messageNodes.isEmpty()) return@forEach
                if (preferredAssistantId == null) preferredAssistantId = mappedId
                if (conversationRepository.existsConversationById(conversationId)) return@forEach
                val conversation = Conversation(
                    id = conversationId,
                    assistantId = mappedId,
                    title = chat.name.ifBlank { character.name },
                    messageNodes = messageNodes,
                    createAt = Instant.ofEpochMilli(chat.createdAt.takeIf { it > 0 } ?: System.currentTimeMillis()),
                    updateAt = Instant.now(),
                    lorebookIds = if (character.worldInfo.isNotEmpty()) setOf(lorebookId) else emptySet(),
                )
                newConversations += conversation
                addedConversations++
                val entries = chat.memories.mapIndexedNotNull { index, memory ->
                    memory.toEntry(
                        assistantId = mappedId.toString(),
                        conversationId = conversationId.toString(),
                        sourceId = "${character.sourceId}:${chat.branchId}",
                        fallbackNo = index + 1,
                    )
                }
                newMemories += entries
                addedMemories += entries.size
            }
        }

        val merged = mergedSettings.copy(
            assistants = mergedWithUser.assistants,
            lorebooks = mergedWithUser.lorebooks,
            displaySetting = mergedWithUser.displaySetting,
            rpMemory = snapshot.memorySettings?.toSettings(current.rpMemory) ?: current.rpMemory,
            assistantId = preferredAssistantId
                ?: current.assistantId.takeIf { id -> current.assistants.any { it.id == id } }
                ?: mergedSettings.assistants.lastOrNull()?.id
                ?: current.assistantId,
        )
        newConversations.forEach { conversationRepository.insertConversation(it) }
        if (newMemories.isNotEmpty()) {
            memoryRepository.upsertAll(newMemories)
        }
        importDao.insert(
            me.rerere.rikkahub.data.db.entity.ImportBatchEntity(
                id = Uuid.random().toString(),
                source = SOURCE,
                fingerprint = fingerprint,
                importedAt = System.currentTimeMillis(),
                summary = "characters=$addedAssistants, lorebooks=$addedLorebooks, conversations=$addedConversations, memories=$addedMemories",
            )
        )
        merged to RpHubImportSummary(
            characters = addedAssistants,
            lorebooks = addedLorebooks,
            conversations = addedConversations,
            memories = addedMemories,
            providers = 0,
        )
    }

    private fun buildSystemPrompt(character: RpHubCharacter): String = buildString {
        appendLine("You are ${character.name}.")
        if (character.description.isNotBlank()) {
            appendLine()
            appendLine(character.description)
        }
        if (character.personality.isNotBlank()) {
            appendLine()
            appendLine("Personality:")
            appendLine(character.personality)
        }
        if (character.creatorNotes.isNotBlank()) {
            appendLine()
            appendLine("Creator notes:")
            appendLine(character.creatorNotes)
        }
    }.trim()

    internal suspend fun mergeInto(
        current: Settings,
        snapshot: RpHubSnapshot,
        avatarFor: suspend (RpHubCharacter) -> Avatar = { Avatar.Dummy },
    ): Settings {
        val existingLorebookNames = current.lorebooks.map { it.name }.toMutableSet()
        val newLorebooks = mutableListOf<Lorebook>()
        val newAssistants = mutableListOf<Assistant>()
        val updatedAssistants = mutableMapOf<Uuid, Assistant>()
        val updatedLorebooks = mutableMapOf<Uuid, Lorebook>()
        snapshot.characters.forEach { character ->
            val lorebookId = stableUuid("rp-hub-lorebook:${character.sourceId}")
            val lorebook = character.worldInfo.takeIf { it.isNotEmpty() }?.let { entries ->
                val existing = current.lorebooks.firstOrNull { it.id == lorebookId }
                    ?: newLorebooks.firstOrNull { it.id == lorebookId }
                    ?: updatedLorebooks[lorebookId]
                val built = Lorebook(
                    id = lorebookId,
                    name = existing?.name ?: run {
                        val baseName = character.name.ifBlank { "LuzzyRP 世界书" }
                        if (existingLorebookNames.add(baseName)) {
                            baseName
                        } else {
                            "$baseName（LuzzyRP）".also { existingLorebookNames.add(it) }
                        }
                    },
                    description = character.creatorNotes,
                    enabled = true,
                    entries = entries.map { entry ->
                        PromptInjection.RegexInjection(
                            id = stableUuid("rp-hub-entry:${character.sourceId}:${entry.order}:${entry.comment}:${entry.content.hashCode()}"),
                            name = entry.comment.ifBlank { character.name },
                            enabled = entry.enabled,
                            priority = entry.order,
                            position = InjectionPosition.AT_DEPTH,
                            content = entry.content,
                            injectDepth = entry.depth,
                            role = MessageRole.USER,
                            keywords = entry.keys,
                            useRegex = entry.useRegex,
                            scanDepth = entry.scanDepth ?: 4,
                            constantActive = entry.constant,
                        )
                    },
                )
                if (existing == null) {
                    newLorebooks += built
                } else if (existing != built) {
                    val index = newLorebooks.indexOfFirst { it.id == lorebookId }
                    if (index >= 0) {
                        newLorebooks[index] = built
                    } else {
                        updatedLorebooks[lorebookId] = built
                    }
                }
                built
            }
            val id = stableUuid("rp-hub-character:${character.sourceId}")
            val stored = current.assistants.firstOrNull { it.id == id }
            val desiredLorebookIds = lorebook?.let { setOf(it.id) } ?: emptySet()
            val avatar = avatarFor(character)
            val avatarUrl = (avatar as? Avatar.Image)?.url
            if (stored == null) {
                newAssistants += Assistant(
                    id = id,
                    name = character.name.ifBlank { "LuzzyRP 角色" },
                    avatar = avatar,
                    useAssistantAvatar = true,
                    background = avatarUrl,
                    systemPrompt = buildSystemPrompt(character),
                    presetMessages = buildPresetMessages(character),
                    lorebookIds = desiredLorebookIds,
                    enableMemory = true,
                    useGlobalMemory = false,
                ).withRpCardDefaults()
            } else {
                val updatedAvatar = avatar.takeIf { character.avatar.isNotBlank() } ?: stored.avatar
                val updated = stored.withRpCardDefaults(clearUserFeatures = false).copy(
                    name = character.name.ifBlank { stored.name },
                    avatar = updatedAvatar,
                    useAssistantAvatar = true,
                    background = stored.background ?: (updatedAvatar as? Avatar.Image)?.url,
                    systemPrompt = buildSystemPrompt(character),
                    presetMessages = buildPresetMessages(character),
                    lorebookIds = desiredLorebookIds,
                )
                if (updated != stored) {
                    updatedAssistants[stored.id] = updated
                }
            }
        }
        return current.copy(
            assistants = current.assistants.map { updatedAssistants[it.id] ?: it } + newAssistants,
            lorebooks = current.lorebooks.map { updatedLorebooks[it.id] ?: it } + newLorebooks,
            displaySetting = snapshot.user?.let { user ->
                current.displaySetting.copy(
                    userNickname = user.name.ifBlank { current.displaySetting.userNickname },
                    userDescription = user.description.ifBlank { current.displaySetting.userDescription },
                    userPreferences = user.preferences.ifBlank { current.displaySetting.userPreferences },
                    userAvatar = current.displaySetting.userAvatar,
                    userNarrativePerspective = when (user.person) {
                        "second" -> me.rerere.rikkahub.data.model.NarrativePerspective.SECOND_PERSON
                        "third" -> me.rerere.rikkahub.data.model.NarrativePerspective.THIRD_PERSON
                        else -> current.displaySetting.userNarrativePerspective
                    },
                )
            } ?: current.displaySetting,
        )
    }

    private fun buildPresetMessages(character: RpHubCharacter): List<UIMessage> {
        if (character.firstMessage.isBlank()) return emptyList()
        return listOf(
            UIMessage(
                role = MessageRole.ASSISTANT,
                parts = listOf(UIMessagePart.Text(character.firstMessage)),
            )
        )
    }

    private fun buildMessageNodes(messages: List<RpHubMessage>, json: Json): List<MessageNode> =
        messages.mapNotNull { message ->
            val role = when (message.role) {
                "user" -> MessageRole.USER
                "assistant" -> MessageRole.ASSISTANT
                "system" -> MessageRole.SYSTEM
                else -> return@mapNotNull null
            }
            val (visibleContent, parsedReasoning) = splitCotForImport(message.content)
            val content = visibleContent.trim()
            val reasoning = message.reasoning.trim().ifBlank { parsedReasoning }
            if (content.isEmpty() && reasoning.isBlank()) return@mapNotNull null
            val createdAt = message.createdAt
                .takeIf { it > 0 }
                ?.let { kotlin.time.Instant.fromEpochMilliseconds(it) }
                ?: kotlin.time.Clock.System.now()
            val createdAtLocal = createdAt.toLocalDateTime(TimeZone.currentSystemDefault())
            val parts = buildList {
                if (reasoning.isNotBlank()) {
                    add(
                        UIMessagePart.Reasoning(
                            reasoning = reasoning,
                            createdAt = createdAt,
                            finishedAt = createdAt,
                        )
                    )
                }
                if (content.isNotEmpty()) add(UIMessagePart.Text(content))
            }
            MessageNode(
                id = message.id.toUuidOrRandom(),
                messages = listOf(
                    UIMessage(
                        id = message.id.toUuidOrRandom(),
                        role = role,
                        parts = parts,
                        createdAt = createdAtLocal,
                    )
                ),
                selectIndex = 0,
            )
        }

    internal fun splitCotForImport(text: String): Pair<String, String> {
        val result = splitCotText(text)
        return result.main to result.cot
    }

    private fun RpHubMemory.toEntry(
        assistantId: String,
        conversationId: String,
        sourceId: String,
        fallbackNo: Int,
    ): RpMemoryEntry? {
        val summaryText = summary.trim()
        if (summaryText.isEmpty()) return null
        return RpMemoryEntry(
            id = stableUuid("rp-hub-memory:$sourceId:${no ?: fallbackNo}:${turnStart}:${turnEnd}:${summaryText.hashCode()}").toString(),
            assistantId = assistantId,
            conversationId = conversationId,
            memoryNo = no ?: fallbackNo,
            turn = turn,
            turnStart = turnStart,
            turnEnd = turnEnd,
            summary = summaryText,
            enabled = enabled,
            secondaryCompressed = secondaryCompressed,
            sourceUserIds = sourceUserIds,
            sourceAssistantIds = sourceAssistantIds,
            sourceMemoryIds = sourceMemoryIds,
            sourceUserText = sourceUserText,
            sourceAssistantText = sourceAssistantText,
            embeddingQ = embeddingQ,
            embeddingScale = embeddingScale,
            embeddingDims = embeddingDims,
            createdAt = createdAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
            updatedAt = updatedAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
        )
    }

    private fun RpHubProvider.toProvider(): ProviderSetting? {
        if (apiUrl.isBlank()) return null
        val baseUrl = apiUrl.trim().trimEnd('/')
        val id = stableUuid("rp-hub-provider:$id")
        val displayName = name.ifBlank { "LuzzyRP" }
        val iconHint = icon.lowercase()
        return when {
            baseUrl.contains("anthropic.com", ignoreCase = true) ||
                iconHint.contains("claude") || iconHint.contains("anthropic") -> ProviderSetting.Claude(
                id = id,
                name = displayName,
                baseUrl = baseUrl,
                apiKey = apiKey,
                models = emptyList(),
                builtIn = false,
            )

            baseUrl.contains("generativelanguage.googleapis.com", ignoreCase = true) ||
                baseUrl.contains("aiplatform.googleapis.com", ignoreCase = true) ||
                iconHint.contains("gemini") || iconHint.contains("google") -> ProviderSetting.Google(
                id = id,
                name = displayName,
                baseUrl = baseUrl,
                apiKey = apiKey,
                models = emptyList(),
                builtIn = false,
            )

            else -> ProviderSetting.OpenAI(
                id = id,
                name = displayName,
                baseUrl = baseUrl,
                apiKey = apiKey,
                models = emptyList(),
                builtIn = false,
                useResponseApi = baseUrl.contains("/v1/responses", ignoreCase = true),
            )
        }
    }

    private fun RpHubMemorySettings.toSettings(current: RpMemorySettings) = current.copy(
        enabled = enabled,
        mode = if (enhanced) RpMemoryMode.ENHANCED else RpMemoryMode.CLASSIC,
        summaryKeepFloors = summaryKeepFloors.coerceIn(10, 50),
        classicConcurrency = classicConcurrency.coerceIn(1, 10),
    )

    private suspend fun avatarFor(
        raw: String,
        context: Context,
        filesManager: FilesManager,
        name: String,
    ): Avatar {
        if (raw.isBlank()) return Avatar.Dummy
        if (!raw.startsWith("data:image/")) {
            return Avatar.Image(raw)
        }
        val comma = raw.indexOf(',')
        if (comma <= 0) return Avatar.Dummy
        val bytes = runCatching { Base64.decode(raw.substring(comma + 1), Base64.DEFAULT) }.getOrNull()
            ?: return Avatar.Dummy
        val mime = raw.substringAfter("data:").substringBefore(';').ifBlank { "image/png" }
        val extension = when {
            mime.contains("jpeg") -> "jpg"
            mime.contains("webp") -> "webp"
            mime.contains("gif") -> "gif"
            else -> "png"
        }
        val entity = runCatching {
            filesManager.saveUploadFromBytes(
                bytes = bytes,
                displayName = "${name.ifBlank { "luzzyrp" }}.$extension",
                mimeType = mime,
            )
        }.getOrNull() ?: return Avatar.Dummy
        return Avatar.Image(filesManager.getFile(entity).toURI().toString())
    }

    private fun stableUuid(seed: String): Uuid {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        val hex = digest.take(16).joinToString("") { "%02x".format(it) }
        return Uuid.parse(
            "%s-%s-%s-%s-%s".format(
                hex.substring(0, 8),
                hex.substring(8, 12),
                hex.substring(12, 16),
                hex.substring(16, 20),
                hex.substring(20, 32),
            )
        )
    }

    private fun String.toUuidOrRandom(): Uuid = runCatching { Uuid.parse(this) }.getOrElse { Uuid.random() }
}
