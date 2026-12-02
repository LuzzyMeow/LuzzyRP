package me.rerere.rikkahub.data.sync.importer

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.entity.ImportBatchEntity
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.RpMemoryEntry
import me.rerere.rikkahub.data.model.withRpCardDefaults
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.RpMemoryRepository
import me.rerere.rikkahub.utils.JsonInstant
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.util.zip.ZipFile
import kotlin.uuid.Uuid

data class MigrationSummary(
    val source: LocalImportSource,
    val providers: Int = 0,
    val assistants: Int = 0,
    val lorebooks: Int = 0,
    val conversations: Int = 0,
    val memories: Int = 0,
    val skipped: Boolean = false,
)

object LuzzyConfigMigration {
    suspend fun migrate(
        context: Context,
        source: LocalImportSource,
        openInput: () -> java.io.InputStream,
        fingerprint: String,
        current: Settings,
        conversationRepository: ConversationRepository,
        memoryRepository: RpMemoryRepository,
        database: AppDatabase,
    ): Pair<Settings, MigrationSummary> = withContext(Dispatchers.IO) {
        if (database.importBatchDao().find(source.name, fingerprint) != null) {
            return@withContext current to MigrationSummary(source = source, skipped = true)
        }
        val workDir = Files.createTempDirectory(context.cacheDir.toPath(), "luzzy-import-").toFile()
        try {
            val extracted = extract(openInput, workDir)
            val importedSettings = extracted.settingsJson?.let { raw ->
                JsonInstant.decodeFromString<Settings>(
                    me.rerere.rikkahub.data.datastore.migration.SettingsJsonMigrator.migrate(raw)
                )
            }
            val mergePlan = buildMergePlan(current, importedSettings, source)
            var conversations = 0
            var memories = 0
            val importedDb = extracted.databaseFile?.let { file ->
                runCatching {
                    val room = me.rerere.rikkahub.data.db.AppDatabaseFactory.create(context, file.absolutePath)
                    room
                }.getOrNull()
            }
            if (importedDb != null) {
                try {
                    val assistantMap = mergePlan.assistantIdMap
                    val insertedConversationIds = HashSet<String>()
                    val conversationEntities = importedDb.conversationDao().getAllOnce()
                    for (entity in conversationEntities) {
                        val originalAssistantId = runCatching { Uuid.parse(entity.assistantId) }.getOrNull()
                            ?: continue
                        val mappedAssistantId = assistantMap[originalAssistantId] ?: originalAssistantId
                        val originalConversationId = runCatching { Uuid.parse(entity.id) }.getOrNull()
                            ?: continue
                        if (conversationRepository.existsConversationById(originalConversationId)) continue
                        val nodes = importedDb.messageNodeDao().getNodesOfConversation(entity.id)
                        val messageNodes = nodes.mapNotNull { node ->
                            runCatching {
                                me.rerere.rikkahub.data.model.MessageNode(
                                    id = Uuid.parse(node.id),
                                    messages = JsonInstant.decodeFromString(node.messages),
                                    selectIndex = node.selectIndex,
                                )
                            }.getOrNull()
                        }
                        val sourceLorebookIds = runCatching {
                            JsonInstant.decodeFromString<Set<Uuid>>(entity.lorebookIds)
                        }.getOrDefault(emptySet())
                        val sourceInjectionIds = runCatching {
                            JsonInstant.decodeFromString<Set<Uuid>>(entity.modeInjectionIds)
                        }.getOrDefault(emptySet())
                        val mappedLorebookIds = sourceLorebookIds.mapTo(LinkedHashSet()) {
                            mergePlan.lorebookIdMap[it] ?: it
                        }
                        val conversation = Conversation(
                            id = originalConversationId,
                            assistantId = mappedAssistantId,
                            title = entity.title,
                            messageNodes = messageNodes,
                            isPinned = entity.isPinned,
                            createAt = Instant.ofEpochMilli(entity.createAt),
                            updateAt = Instant.ofEpochMilli(entity.updateAt),
                            customSystemPrompt = entity.customSystemPrompt.ifEmpty { null },
                            modeInjectionIds = sourceInjectionIds.mapTo(LinkedHashSet()) {
                                mergePlan.modeInjectionIdMap[it] ?: it
                            },
                            lorebookIds = mappedLorebookIds,
                        )
                        conversationRepository.insertConversation(conversation)
                        insertedConversationIds += originalConversationId.toString()
                        conversations++
                    }
                    val memoryEntities = importedDb.rpMemoryDao().getAll()
                    val existingIds = memoryRepository.getAll().mapTo(HashSet()) { it.id }
                    val importedMemories = memoryEntities
                        .mapNotNull { entity ->
                            runCatching { JsonInstant.decodeFromString<RpMemoryEntry>(entity.payload) }.getOrNull()
                        }
                        .let { selectImportedMemories(it, existingIds, insertedConversationIds, assistantMap) }
                    if (importedMemories.isNotEmpty()) {
                        memoryRepository.upsertAll(importedMemories)
                        memories = importedMemories.size
                    }
                } finally {
                    importedDb.close()
                }
            }
            database.importBatchDao().insert(
                ImportBatchEntity(
                    id = Uuid.random().toString(),
                    source = source.name,
                    fingerprint = fingerprint,
                    importedAt = System.currentTimeMillis(),
                    summary = "providers=${mergePlan.providerCount}, assistants=${mergePlan.assistantCount}, lorebooks=${mergePlan.lorebookCount}, conversations=$conversations, memories=$memories",
                )
            )
            mergePlan.settings to MigrationSummary(
                source = source,
                providers = mergePlan.providerCount,
                assistants = mergePlan.assistantCount,
                lorebooks = mergePlan.lorebookCount,
                conversations = conversations,
                memories = memories,
            )
        } finally {
            workDir.deleteRecursively()
        }
    }

    internal data class Extracted(
        val settingsJson: String?,
        val databaseFile: File?,
    )

    internal fun extract(openInput: () -> java.io.InputStream, workDir: File): Extracted {
        openInput().use { stream ->
            val header = ByteArray(16)
            val read = stream.read(header)
            if (read >= 2 && header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()) {
                val zipFile = File(workDir, "import.zip")
                zipFile.outputStream().use { output ->
                    output.write(header, 0, read)
                    stream.copyTo(output)
                }
                ZipFile(zipFile).use { zip ->
                    var settings: String? = null
                    var database: File? = null
                    for (entry in zip.entries()) {
                        val name = entry.name.substringAfterLast('/')
                        when {
                            name == "settings.json" ->
                                settings = zip.getInputStream(entry).readBytes().decodeToString()
                            name == "rikka_hub.db" && database == null -> {
                                val target = File(workDir, "rikka_hub.db")
                                zip.getInputStream(entry).use { it.copyTo(target.outputStream()) }
                                database = target
                            }
                        }
                    }
                    return Extracted(settings, database)
                }
            }
            if (read == 16 && String(header, 0, 15, Charsets.US_ASCII) == "SQLite format 3") {
                val target = File(workDir, "import.db")
                target.outputStream().use { output ->
                    output.write(header)
                    stream.copyTo(output)
                }
                return Extracted(settingsJson = null, databaseFile = target)
            }
            val text = stream.readBytes().decodeToString()
            return Extracted(settingsJson = text, databaseFile = null)
        }
    }

    internal data class MergePlan(
        val settings: Settings,
        val providerCount: Int,
        val assistantCount: Int,
        val lorebookCount: Int,
        val assistantIdMap: Map<Uuid, Uuid>,
        val lorebookIdMap: Map<Uuid, Uuid> = emptyMap(),
        val modeInjectionIdMap: Map<Uuid, Uuid> = emptyMap(),
    )

    internal fun buildMergePlan(
        current: Settings,
        imported: Settings?,
        source: LocalImportSource,
    ): MergePlan {
        if (imported == null) {
            return MergePlan(current, 0, 0, 0, emptyMap())
        }
        val providers = mergeImportedProviders(current.providers, imported.providers)

        val lorebookIdMap = HashMap<Uuid, Uuid>()
        val lorebooks = current.lorebooks.toMutableList()
        imported.lorebooks.forEach { lorebook ->
            val existing = lorebooks.firstOrNull { it.id == lorebook.id }
            when {
                existing == null -> lorebooks += lorebook
                existing == lorebook -> Unit
                else -> {
                    val newId = Uuid.random()
                    lorebookIdMap[lorebook.id] = newId
                    lorebooks += lorebook.copy(id = newId)
                }
            }
        }

        val modeInjectionIdMap = HashMap<Uuid, Uuid>()
        val modeInjections = current.modeInjections.toMutableList()
        imported.modeInjections.forEach { injection ->
            val existing = modeInjections.firstOrNull { it.id == injection.id }
            when {
                existing == null -> modeInjections += injection
                existing == injection -> Unit
                else -> {
                    val newId = Uuid.random()
                    modeInjectionIdMap[injection.id] = newId
                    modeInjections += injection.copy(id = newId)
                }
            }
        }

        val assistantIdMap = HashMap<Uuid, Uuid>()
        val assistants = current.assistants.toMutableList()
        imported.assistants.forEach { assistant ->
            val remapped = assistant.copy(
                lorebookIds = assistant.lorebookIds.mapTo(LinkedHashSet()) {
                    lorebookIdMap[it] ?: it
                },
                modeInjectionIds = assistant.modeInjectionIds.mapTo(LinkedHashSet()) {
                    modeInjectionIdMap[it] ?: it
                },
                chatModelId = null,
                workspaceId = null,
            ).withRpCardDefaults()
            val existing = assistants.firstOrNull { it.id == assistant.id }
            when {
                existing == null -> assistants += remapped
                existing == remapped -> Unit
                else -> {
                    val newId = Uuid.random()
                    assistantIdMap[assistant.id] = newId
                    assistants += remapped.copy(id = newId)
                }
            }
        }

        val mcpServers = mergeUnique(current.mcpServers, imported.mcpServers) { it.id }
        val tags = mergeUnique(current.assistantTags, imported.assistantTags) { it.id }
        val quickMessages = mergeUnique(current.quickMessages, imported.quickMessages) { it.id }
        val searchServices = mergeUnique(current.searchServices, imported.searchServices) { it.id }

        val merged = current.copy(
            providers = providers,
            assistants = assistants,
            assistantTags = tags,
            searchServices = searchServices,
            mcpServers = mcpServers,
            modeInjections = modeInjections,
            lorebooks = lorebooks,
            quickMessages = quickMessages,
        )
        return MergePlan(
            settings = merged,
            providerCount = providers.size - current.providers.size,
            assistantCount = assistants.size - current.assistants.size,
            lorebookCount = lorebooks.size - current.lorebooks.size,
            assistantIdMap = assistantIdMap,
            lorebookIdMap = lorebookIdMap,
            modeInjectionIdMap = modeInjectionIdMap,
        )
    }

    private fun <T> mergeUnique(
        current: List<T>,
        imported: List<T>,
        id: (T) -> Uuid,
    ): List<T> {
        val result = current.toMutableList()
        imported.forEach { item ->
            if (result.none { id(it) == id(item) }) result += item
        }
        return result
    }

    private fun String.remapAssistantId(assistantMap: Map<Uuid, Uuid>): String {
        if (assistantMap.isEmpty()) return this
        val parsed = runCatching { Uuid.parse(this) }.getOrNull() ?: return this
        return assistantMap[parsed]?.toString() ?: this
    }

    internal fun selectImportedMemories(
        entries: List<RpMemoryEntry>,
        existingIds: Set<String>,
        insertedConversationIds: Set<String>,
        assistantIdMap: Map<Uuid, Uuid>,
    ): List<RpMemoryEntry> = entries.mapNotNull { entry ->
        if (entry.id in existingIds) return@mapNotNull null
        // 会话 ID 已存在于本机时不会导入该会话，其记忆也不能挂到本机旧会话上。
        if (entry.conversationId !in insertedConversationIds) return@mapNotNull null
        entry.copy(assistantId = entry.assistantId.remapAssistantId(assistantIdMap))
    }

}
