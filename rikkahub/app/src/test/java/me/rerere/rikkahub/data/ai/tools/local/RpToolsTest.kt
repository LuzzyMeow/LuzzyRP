package me.rerere.rikkahub.data.ai.tools.local

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RpToolsTest {
    @Test
    fun grepFindsMatchedTurnAndSpeaker() = runBlocking {
        val context = RpGrepContext()
        val tool = buildRpGrepTool(context)
        val messages = listOf(
            UIMessage(role = MessageRole.USER, parts = listOf(UIMessagePart.Text("我们去钟楼找那把钥匙"))),
            UIMessage(role = MessageRole.ASSISTANT, parts = listOf(UIMessagePart.Text("钟楼的门已经锁上了"))),
        )
        tool.systemPrompt(me.rerere.ai.provider.Model(), messages)

        val output = tool.execute(Json.parseToJsonElement("""{"query":"钟楼 钥匙"}"""))
        val payload = Json.parseToJsonElement((output.single() as UIMessagePart.Text).text).jsonObject

        assertEquals("ok", payload["status"]?.jsonPrimitive?.content)
        assertEquals(2, payload["results"]?.jsonArray?.size)
        val first = payload["results"]!!.jsonArray.first().jsonObject
        assertEquals("user", first["role"]?.jsonPrimitive?.content)
        assertEquals("用户", first["speaker"]?.jsonPrimitive?.content)
        assertEquals(1, first["turn"]?.jsonPrimitive?.content?.toInt())
    }

    @Test
    fun randomReturnsValueInsideInclusiveRange() = runBlocking {
        val tool = buildRpRandomTool()
        repeat(20) {
            val output = tool.execute(Json.parseToJsonElement("""{"min":3,"max":7}"""))
            val payload = Json.parseToJsonElement((output.single() as UIMessagePart.Text).text).jsonObject
            val value = payload["value"]!!.jsonPrimitive.content.toInt()
            assertTrue(value in 3..7)
        }
    }

    @Test
    fun randomRejectsMixingChoicesWithRange() = runBlocking {
        val tool = buildRpRandomTool()
        val result = runCatching {
            tool.execute(Json.parseToJsonElement("""{"choices":["a"],"min":1,"max":2}"""))
        }
        assertTrue(result.isFailure)
    }
}
