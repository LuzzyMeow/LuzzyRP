package me.rerere.rikkahub.data.sync.importer

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class RpHubSnapshot(
    val characters: List<RpHubCharacter>,
    val providers: List<RpHubProvider>,
    val globalWorldInfo: List<RpHubWorldEntry>,
    val user: RpHubUser?,
    val memorySettings: RpHubMemorySettings?,
)

data class RpHubCharacter(
    val uuid: String,
    val sourceId: String,
    val name: String,
    val description: String,
    val personality: String,
    val firstMessage: String,
    val creatorNotes: String,
    val avatar: String,
    val createdAt: Long,
    val worldInfo: List<RpHubWorldEntry>,
    val chats: List<RpHubChat>,
)

data class RpHubChat(
    val branchId: String,
    val name: String,
    val parentId: String,
    val createdAt: Long,
    val messages: List<RpHubMessage>,
    val memories: List<RpHubMemory>,
)

data class RpHubMessage(
    val id: String,
    val role: String,
    val content: String,
    val reasoning: String,
    val createdAt: Long,
)

data class RpHubMemory(
    val no: Int?,
    val turn: Int,
    val turnStart: Int,
    val turnEnd: Int,
    val summary: String,
    val enabled: Boolean,
    val secondaryCompressed: Boolean,
    val sourceUserIds: List<String>,
    val sourceAssistantIds: List<String>,
    val sourceMemoryIds: List<String>,
    val sourceUserText: String,
    val sourceAssistantText: String,
    val embeddingQ: String?,
    val embeddingScale: Float,
    val embeddingDims: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val sourceMemories: List<RpHubMemory>,
)

data class RpHubWorldEntry(
    val comment: String,
    val content: String,
    val enabled: Boolean,
    val keys: List<String>,
    val useRegex: Boolean,
    val constant: Boolean,
    val order: Int,
    val depth: Int,
    val scanDepth: Int?,
)

data class RpHubProvider(
    val id: String,
    val name: String,
    val apiUrl: String,
    val apiKey: String,
    val icon: String,
)

data class RpHubUser(
    val name: String,
    val description: String,
    val preferences: String,
    val avatar: String,
    val person: String,
)

data class RpHubMemorySettings(
    val enabled: Boolean,
    val enhanced: Boolean,
    val summaryKeepFloors: Int,
    val classicConcurrency: Int,
)

object RpHubSnapshotReader {
    private const val FORMAT = "luzzyrp-snapshot"

    fun matches(root: JsonElement): Boolean {
        val obj = root as? JsonObject ?: return false
        return obj.string("format") == FORMAT
    }

    fun read(root: JsonElement): RpHubSnapshot {
        val obj = root.jsonObject
        val characters = obj.array("characters").mapNotNull { element ->
            runCatching { readCharacter(element.jsonObject) }.getOrNull()
        }
        val providers = obj.array("providers").mapNotNull { element ->
            runCatching { readProvider(element.jsonObject) }.getOrNull()
        }
        return RpHubSnapshot(
            characters = characters,
            providers = providers,
            globalWorldInfo = readWorldEntries(obj.array("globalWorldInfo")),
            user = obj["user"]?.let { runCatching { readUser(it.jsonObject) }.getOrNull() },
            memorySettings = obj["memorySettings"]?.let {
                runCatching { readMemorySettings(it.jsonObject) }.getOrNull()
            },
        )
    }

    private fun readMemorySettings(obj: JsonObject) = RpHubMemorySettings(
        enabled = obj.boolean("enabled", false),
        enhanced = obj.string("mode") == "enhanced",
        summaryKeepFloors = obj.int("summaryKeepFloors").takeIf { it > 0 } ?: 20,
        classicConcurrency = obj.int("classicConcurrency").takeIf { it > 0 } ?: 5,
    )

    private fun readCharacter(obj: JsonObject): RpHubCharacter {
        val uuid = obj.string("uuid")
        require(uuid.isNotBlank()) { "character_missing_uuid" }
        return RpHubCharacter(
            uuid = uuid,
            sourceId = obj.string("sourceId").ifBlank { uuid },
            name = obj.string("name"),
            description = obj.string("description"),
            personality = obj.string("personality"),
            firstMessage = obj.string("firstMessage"),
            creatorNotes = obj.string("creatorNotes"),
            avatar = obj.string("avatar"),
            createdAt = obj.long("createdAt"),
            worldInfo = readWorldEntries(obj.array("worldInfo")),
            chats = obj.array("chats").mapNotNull { element ->
                runCatching { readChat(element.jsonObject) }.getOrNull()
            },
        )
    }

    private fun readChat(obj: JsonObject): RpHubChat = RpHubChat(
        branchId = obj.string("branchId").ifBlank { "main" },
        name = obj.string("name"),
        parentId = obj.string("parentId"),
        createdAt = obj.long("createdAt"),
        messages = obj.array("messages").mapNotNull { element ->
            runCatching { readMessage(element.jsonObject) }.getOrNull()
        },
        memories = obj.array("memories").mapNotNull { element ->
            runCatching { readMemory(element.jsonObject) }.getOrNull()
        },
    )

    private fun readMessage(obj: JsonObject): RpHubMessage {
        val role = obj.string("role")
        require(role == "user" || role == "assistant" || role == "system") { "unsupported_role" }
        return RpHubMessage(
            id = obj.string("id"),
            role = role,
            content = obj.string("content"),
            reasoning = obj.string("reasoning"),
            createdAt = obj.long("createdAt"),
        )
    }

    private fun readMemory(obj: JsonObject): RpHubMemory {
        val turn = obj.int("turn").coerceAtLeast(1)
        return RpHubMemory(
            no = obj["no"]?.jsonPrimitive?.intOrNull,
            turn = turn,
            turnStart = obj.int("turnStart").takeIf { it > 0 } ?: turn,
            turnEnd = obj.int("turnEnd").takeIf { it > 0 } ?: turn,
            summary = obj.string("summary"),
            enabled = obj.boolean("enabled", true),
            secondaryCompressed = obj.boolean("secondaryCompressed", false),
            sourceUserIds = obj.stringList("sourceUserIds"),
            sourceAssistantIds = obj.stringList("sourceAssistantIds"),
            sourceMemoryIds = obj.stringList("sourceMemoryIds"),
            sourceUserText = obj.string("sourceUserText"),
            sourceAssistantText = obj.string("sourceAssistantText"),
            embeddingQ = obj.string("embeddingQ").takeIf { it.isNotBlank() },
            embeddingScale = obj.float("embeddingScale"),
            embeddingDims = obj.int("embeddingDims"),
            createdAt = obj.long("timestamp").takeIf { it > 0 } ?: obj.long("createdAt"),
            updatedAt = obj.long("updatedAt"),
            sourceMemories = obj.array("sourceMemories").mapNotNull { element ->
                runCatching { readMemory(element.jsonObject) }.getOrNull()
            },
        )
    }

    private fun readWorldEntries(items: List<JsonElement>): List<RpHubWorldEntry> =
        items.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val content = obj.string("content").trim()
            if (content.isEmpty()) return@mapNotNull null
            RpHubWorldEntry(
                comment = obj.string("comment"),
                content = content,
                enabled = obj.boolean("enabled", true),
                keys = obj.stringList("keys"),
                useRegex = obj.boolean("useRegex", false),
                constant = obj.boolean("constant", false),
                order = obj.int("order"),
                depth = obj.int("depth").takeIf { it > 0 } ?: 4,
                scanDepth = obj["scanDepth"]?.jsonPrimitive?.intOrNull,
            )
        }

    private fun readProvider(obj: JsonObject) = RpHubProvider(
        id = obj.string("id"),
        name = obj.string("name"),
        apiUrl = obj.string("apiUrl"),
        apiKey = obj.string("apiKey"),
        icon = obj.string("icon"),
    )

    private fun readUser(obj: JsonObject) = RpHubUser(
        name = obj.string("name"),
        description = obj.string("description"),
        preferences = obj.string("preferences"),
        avatar = obj.string("avatar"),
        person = obj.string("person"),
    )

    private fun JsonObject.string(key: String): String =
        this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

    private fun JsonObject.int(key: String): Int =
        this[key]?.jsonPrimitive?.intOrNull ?: 0

    private fun JsonObject.long(key: String): Long =
        this[key]?.jsonPrimitive?.longOrNull ?: 0L

    private fun JsonObject.float(key: String): Float =
        this[key]?.jsonPrimitive?.contentOrNull?.toFloatOrNull() ?: 0f

    private fun JsonObject.boolean(key: String, fallback: Boolean): Boolean =
        this[key]?.jsonPrimitive?.booleanOrNull ?: fallback

    private fun JsonObject.array(key: String): List<JsonElement> =
        (this[key] as? JsonArray)?.toList() ?: emptyList()

    private fun JsonObject.stringList(key: String): List<String> =
        array(key).mapNotNull { it.jsonPrimitive.contentOrNull }.filter { it.isNotBlank() }
}
