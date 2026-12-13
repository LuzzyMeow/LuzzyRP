package me.rerere.rikkahub.data.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.rikkahub.data.model.MemoryFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryFileRecallTest {
    private val file = MemoryFile(
        path = "/topics/food.md",
        content = """
            ---
            title: 饮食
            description: 用户常提的吃食
            ---
            - [stated] 喜欢乌龙茶
        """.trimIndent(),
        updatedAt = 0,
    )

    @Test
    fun exposesFileResultsToTheRecallNode() {
        val part = MemoryFileRecallTrace(
            query = "今晚喝什么",
            modelId = "model-1",
            modelName = "向量模型",
            candidateCount = 3,
            recalls = listOf(MemoryFileRecall(file, 0.83f)),
        ).toUiToolPart()

        assertTrue(part.metadata.toString().contains("ui_only"))
        val input = Json.parseToJsonElement(part.input).jsonObject
        assertEquals("files", input["mode"]?.jsonPrimitive?.content)
        val output = Json.parseToJsonElement(
            (part.output.single() as me.rerere.ai.ui.UIMessagePart.Text).text
        ).jsonObject
        val first = output["results"]!!.jsonArray.single().jsonObject
        assertEquals("/topics/food.md", first["path"]?.jsonPrimitive?.content)
        assertEquals("饮食", first["title"]?.jsonPrimitive?.content)
        assertEquals("- 喜欢乌龙茶", first["summary"]?.jsonPrimitive?.content)
    }

    @Test
    fun productionRecallThresholdMatchesTheMemoryPolicy() {
        assertEquals(0.6f, MEMORY_FILE_RECALL_MIN_SIMILARITY)
    }

    @Test
    fun ranksFileRecallsBySimilarityAndDropsWeakMatches() {
        val other = file.copy(path = "/topics/drink.md")
        val ranked = rankMemoryFileRecalls(
            candidates = listOf(
                MemoryFileRecall(file, 0.62f),
                MemoryFileRecall(other, 0.91f),
                MemoryFileRecall(file.copy(path = "/topics/none.md"), 0.59f),
            ),
            limit = 5,
            minSimilarity = 0.6f,
        )

        assertEquals(listOf("/topics/drink.md", "/topics/food.md"), ranked.map { it.file.path })
    }
}
