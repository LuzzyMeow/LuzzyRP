package me.rerere.rikkahub.data.ai.tools

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class AgentWorkToolsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun stateFile(conversationId: String): File {
        val name = MessageDigest.getInstance("SHA-256")
            .digest(conversationId.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(context.filesDir, "agent-work/$name.json")
    }

    private fun deleteState(conversationId: String) {
        val file = stateFile(conversationId)
        file.delete()
        File(file.path + ".bak").delete()
    }

    @Test
    fun workStateIsDurableAndPerConversation() = runBlocking {
        val conversationA = "test-conversation-a"
        val conversationB = "test-conversation-b"
        deleteState(conversationA)
        deleteState(conversationB)
        try {
            val store = AgentWorkStore(context)
            val tools = createAgentWorkTools(store, conversationA)

            suspend fun call(name: String, input: JsonObject = buildJsonObject {}): String {
                val tool = tools.first { it.name == name }
                return (tool.execute(input).single() as UIMessagePart.Text).text
            }

            call("todo_add", buildJsonObject { put("text", "first task") })
            call("todo_add", buildJsonObject { put("text", "second task") })
            val todos = Json.parseToJsonElement(call("todo_list")).jsonArray
            assertEquals(2, todos.size)
            val firstId = todos[0].jsonObject["id"]!!.jsonPrimitive.content
            val secondId = todos[1].jsonObject["id"]!!.jsonPrimitive.content

            call("todo_update", buildJsonObject { put("id", firstId); put("status", "completed") })
            val updated = Json.parseToJsonElement(call("todo_list")).jsonArray
            assertEquals("completed", updated[0].jsonObject["status"]!!.jsonPrimitive.content)

            call("goal_set", buildJsonObject { put("goal", "ship the build") })
            assertTrue(call("goal_get").contains("ship the build"))
            call("goal_status", buildJsonObject { put("status", "completed") })
            assertTrue(call("goal_get").contains("[completed]"))

            call(
                "plan_set",
                buildJsonObject {
                    putJsonArray("steps") {
                        add(JsonPrimitive("build"))
                        add(JsonPrimitive("install"))
                    }
                },
            )
            call("plan_step_update", buildJsonObject { put("index", 0); put("status", "completed") })
            val plan = Json.parseToJsonElement(call("plan_get")).jsonArray
            assertEquals("completed", plan[0].jsonObject["status"]!!.jsonPrimitive.content)
            assertEquals("pending", plan[1].jsonObject["status"]!!.jsonPrimitive.content)

            call("todo_delete", buildJsonObject { put("id", secondId) })
            assertEquals(1, Json.parseToJsonElement(call("todo_list")).jsonArray.size)

            val otherConversation = createAgentWorkTools(store, conversationB)
            val otherList = otherConversation.first { it.name == "todo_list" }.execute(buildJsonObject {})
            assertEquals("[]", (otherList.single() as UIMessagePart.Text).text)

            val reopened = AgentWorkStore(context).read(conversationA)
            assertEquals(1, reopened.todos.size)
            assertEquals("completed", reopened.todos.single().status)
            assertEquals("completed", reopened.goalStatus)
            assertEquals(2, reopened.plan.size)
        } finally {
            deleteState(conversationA)
            deleteState(conversationB)
        }
    }
}
