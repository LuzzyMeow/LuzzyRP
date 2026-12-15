package me.rerere.rikkahub.data.ai.tools

import android.content.Context
import android.util.AtomicFile
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import java.io.File
import java.security.MessageDigest
import java.util.UUID

private val agentWorkJson = Json { encodeDefaults = true }

/** Durable per-conversation agent work state, independent of chat history compaction. */
class AgentWorkStore(context: Context) {
    private val root = File(context.filesDir, "agent-work").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val revision = MutableStateFlow(0L)

    fun observe(conversationId: String): Flow<AgentWorkState> =
        revision.map { read(conversationId) }
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)

    @Synchronized
    fun read(conversationId: String): AgentWorkState = runCatching {
        atomicFile(conversationId).takeIf { it.baseFile.exists() }?.openRead()?.bufferedReader()?.use {
            json.decodeFromString<AgentWorkState>(it.readText())
        }
    }.getOrNull() ?: AgentWorkState()

    @Synchronized
    fun update(conversationId: String, transform: (AgentWorkState) -> AgentWorkState): AgentWorkState {
        val next = transform(read(conversationId)).copy(updatedAt = System.currentTimeMillis())
        val file = atomicFile(conversationId)
        val stream = file.startWrite()
        try {
            stream.write(json.encodeToString(next).toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (error: Throwable) {
            file.failWrite(stream)
            throw error
        }
        revision.value += 1
        return next
    }

    private fun atomicFile(id: String) = AtomicFile(File(
        root,
        MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) } + ".json",
    ))
}

@Serializable
data class AgentWorkState(
    val goal: String? = null,
    val goalStatus: String = "active",
    val todos: List<AgentTodo> = emptyList(),
    val plan: List<AgentPlanStep> = emptyList(),
    val updatedAt: Long = 0,
)

@Serializable
data class AgentTodo(val id: String, val text: String, val status: String = "pending")

@Serializable
data class AgentPlanStep(val text: String, val status: String = "pending")

fun createAgentWorkTools(store: AgentWorkStore, conversationId: String): List<Tool> {
    fun schema(vararg fields: Pair<String, String>) = InputSchema.Obj(
        properties = buildJsonObject { fields.forEach { (name, type) ->
            put(name, buildJsonObject {
                put("type", type)
                if (type == "array") put("items", buildJsonObject { put("type", "string") })
            })
        } },
        required = fields.map { it.first }.takeIf { it.isNotEmpty() },
    )
    fun arg(input: kotlinx.serialization.json.JsonElement, name: String) =
        input.jsonObject[name]?.jsonPrimitive?.content ?: error("Missing required field: $name")
    fun tool(name: String, description: String, inputSchema: InputSchema, run: (kotlinx.serialization.json.JsonElement) -> String) = Tool(
        name = name, description = description, parameters = { inputSchema }, execute = { input -> listOf(UIMessagePart.Text(run(input))) },
    )
    return listOf(
        tool("todo_list", "List tasks in this conversation.", schema()) { agentWorkJson.encodeToString(store.read(conversationId).todos) },
        tool("todo_add", "Add a task to this conversation.", schema("text" to "string")) { input ->
            val text = arg(input, "text").trim().take(500).also { require(it.isNotEmpty()) }
            agentWorkJson.encodeToString(store.update(conversationId) { it.copy(todos = it.todos + AgentTodo(UUID.randomUUID().toString(), text)) }.todos)
        },
        tool("todo_update", "Set task status to pending, in_progress, or completed.", schema("id" to "string", "status" to "string")) { input ->
            val id = arg(input, "id"); val status = arg(input, "status").also { require(it in setOf("pending", "in_progress", "completed")) }
            agentWorkJson.encodeToString(store.update(conversationId) { state ->
                require(state.todos.any { it.id == id }) { "Task not found: $id" }
                state.copy(todos = state.todos.map { if (it.id == id) it.copy(status = status) else it })
            }.todos)
        },
        tool("todo_delete", "Delete a task by ID.", schema("id" to "string")) { input ->
            val id = arg(input, "id")
            agentWorkJson.encodeToString(store.update(conversationId) { state ->
                require(state.todos.any { it.id == id }) { "Task not found: $id" }
                state.copy(todos = state.todos.filterNot { it.id == id })
            }.todos)
        },
        tool("goal_get", "Read the conversation goal and its status.", schema()) {
            val state = store.read(conversationId)
            if (state.goal == null) "No goal set." else "${state.goal} [${state.goalStatus}]"
        },
        tool("goal_set", "Set the conversation goal, or clear it with an empty string.", schema("goal" to "string")) { input ->
            val goal = arg(input, "goal").trim().take(2000).ifEmpty { null }
            store.update(conversationId) { it.copy(goal = goal, goalStatus = "active") }.goal ?: "Goal cleared."
        },
        tool("goal_status", "Set the current goal status to active, paused, or completed.", schema("status" to "string")) { input ->
            val status = arg(input, "status").also { require(it in setOf("active", "paused", "completed")) }
            store.update(conversationId) { state -> require(state.goal != null) { "No goal is set" }; state.copy(goalStatus = status) }
            status
        },
        tool("plan_get", "Read the ordered execution plan.", schema()) { agentWorkJson.encodeToString(store.read(conversationId).plan) },
        tool("plan_set", "Replace the ordered plan with an array of step strings.", schema("steps" to "array")) { input ->
            val steps = (input.jsonObject["steps"] as? JsonArray)?.map { it.jsonPrimitive.content.trim().take(500) }
                ?.filter { it.isNotEmpty() }?.take(50)?.map(::AgentPlanStep) ?: error("steps must be an array of strings")
            agentWorkJson.encodeToString(store.update(conversationId) { it.copy(plan = steps) }.plan)
        },
        tool("plan_step_update", "Set one plan step status to pending, in_progress, or completed. Index is zero-based.", schema("index" to "integer", "status" to "string")) { input ->
            val index = input.jsonObject["index"]?.jsonPrimitive?.content?.toIntOrNull()
                ?: error("Missing or invalid required field: index")
            val status = arg(input, "status").also { require(it in setOf("pending", "in_progress", "completed")) }
            val steps = store.update(conversationId) { state ->
                require(index in state.plan.indices) { "Plan step index out of range: $index" }
                state.copy(plan = state.plan.mapIndexed { i, step -> if (i == index) step.copy(status = status) else step })
            }.plan
            agentWorkJson.encodeToString(steps)
        },
    )
}
