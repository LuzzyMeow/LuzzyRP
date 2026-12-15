package me.rerere.rikkahub.data.model

import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.computeRpMemoryCompression
import me.rerere.rikkahub.data.ai.RP_MEMORY_RECALL_LIMIT
import me.rerere.rikkahub.data.ai.compactRpMemoryMessages
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class RpMemoryTest {
    @Test
    fun groupsTurnsAndSkipsUnfinishedLastTurn() {
        val messages = listOf(
            UIMessage.user("u1"),
            UIMessage.assistant("a1"),
            UIMessage.user("u2"),
            UIMessage.assistant("a2"),
            UIMessage.user("u3"),
        )

        val turns = messages.rpMemoryTurns()

        assertEquals(3, turns.size)
        assertTrue(turns[0].isFinished)
        assertTrue(turns[1].isFinished)
        assertEquals(false, turns[2].isFinished)
    }

    @Test
    fun quantizedEmbeddingKeepsDirection() {
        val source = listOf(0.25f, -1f, 0.5f, 0.125f)
        val packed = quantizeEmbedding(source)!!
        val entry = RpMemoryEntry(
            assistantId = "a",
            conversationId = "c",
            memoryNo = 1,
            turn = 1,
            summary = "s",
            embeddingQ = packed.first,
            embeddingScale = packed.second,
            embeddingDims = packed.third,
        )

        val similarity = cosineSimilarity(source.toFloatArray(), dequantizeEmbedding(entry))

        assertTrue(similarity > 0.99f)
    }

    @Test
    fun rejectsInvalidEmbeddingValues() {
        assertNull(quantizeEmbedding(listOf(Float.NaN, 1f)))
        assertNull(quantizeEmbedding(listOf(Float.POSITIVE_INFINITY, 1f)))

        val entry = RpMemoryEntry(
            assistantId = "a",
            conversationId = "c",
            memoryNo = 1,
            turn = 1,
            summary = "s",
            embeddingQ = "AQI=",
            embeddingScale = Float.NaN,
            embeddingDims = 2,
        )

        assertTrue(dequantizeEmbedding(entry).isEmpty())
        assertTrue(dequantizeEmbedding(entry.copy(embeddingScale = -1f)).isEmpty())
        assertTrue(dequantizeEmbedding(entry.copy(embeddingScale = 1f, embeddingDims = 3)).isEmpty())
    }

    @Test
    fun replacesOldAssistantReplyWithSummary() {
        val user1 = UIMessage.user("u1")
        val assistant1 = UIMessage.assistant("a1")
        val user2 = UIMessage.user("u2")
        val assistant2 = UIMessage.assistant("a2")
        val messages = listOf(user1, assistant1, user2, assistant2)
        val memory = RpMemoryEntry(
            assistantId = "assistant",
            conversationId = "conversation",
            memoryNo = 7,
            turn = 1,
            summary = "summary one",
            sourceUserIds = listOf(user1.id.toString()),
            sourceAssistantIds = listOf(assistant1.id.toString()),
        )

        val compacted = compactRpMemoryMessages(messages, keepFloors = 2, entries = listOf(memory))

        assertEquals(4, compacted.size)
        assertEquals("[M7]\nsummary one", compacted[1].toText())
        assertEquals("u2", compacted[2].toText())
    }

    @Test
    fun doesNotApplyAnotherBranchesMemoryByTurn() {
        val user1 = UIMessage.user("u1")
        val currentAssistant = UIMessage.assistant("new branch")
        val messages = listOf(user1, currentAssistant)
        val otherBranchMemory = RpMemoryEntry(
            assistantId = "assistant",
            conversationId = "conversation",
            memoryNo = 7,
            turn = 1,
            summary = "old branch",
            sourceAssistantIds = listOf("another-assistant"),
        )

        val compacted = compactRpMemoryMessages(
            messages,
            keepFloors = 0,
            entries = listOf(otherBranchMemory),
        )

        assertEquals(listOf("u1", "new branch"), compacted.map { it.toText() })
    }

    @Test
    fun collapsesSecondaryCompressedTurns() {
        val turns = (1..5).flatMap { index ->
            listOf(
                UIMessage.user("u$index"),
                UIMessage.assistant("a$index"),
            )
        }
        val secondary = RpMemoryEntry(
            assistantId = "assistant",
            conversationId = "conversation",
            memoryNo = 9,
            turn = 5,
            turnStart = 1,
            turnEnd = 5,
            summary = "merged summary",
            secondaryCompressed = true,
            sourceAssistantIds = turns.filterIndexed { index, _ -> index % 2 == 1 }
                .map { it.id.toString() },
            sourceMemoryIds = List(5) { "source-$it" },
        )

        val compacted = compactRpMemoryMessages(turns, keepFloors = 0, entries = listOf(secondary))

        assertEquals(2, compacted.size)
        assertEquals("总结记忆 第 1-5 轮", compacted[0].toText())
        assertEquals("[M9]\nmerged summary", compacted[1].toText())
    }

    @Test
    fun predictsCompressionForCurrentConversation() {
        val user1 = UIMessage.user("u".repeat(10))
        val assistant1 = UIMessage.assistant("a".repeat(100))
        val user2 = UIMessage.user("v".repeat(10))
        val assistant2 = UIMessage.assistant("b".repeat(100))
        val messages = listOf(user1, assistant1, user2, assistant2)
        val memory = RpMemoryEntry(
            assistantId = "assistant",
            conversationId = "conversation",
            memoryNo = 7,
            turn = 1,
            summary = "s".repeat(20),
            sourceUserIds = listOf(user1.id.toString()),
            sourceAssistantIds = listOf(assistant1.id.toString()),
        )

        val stats = computeRpMemoryCompression(
            messages = messages,
            entries = listOf(memory),
            keepFloors = 2,
        )

        assertEquals(220, stats.originalChars)
        assertEquals(10 + "[M7]\n".length + 20 + 10 + 100, stats.compressedChars)
        assertEquals(34, stats.compressionRate)
        assertEquals(110, stats.originalTokens)
    }

    @Test
    fun compressionRateIsNullBeforeKeepFloorsAreExceeded() {
        val stats = computeRpMemoryCompression(
            messages = listOf(UIMessage.user("u"), UIMessage.assistant("a")),
            entries = emptyList(),
            keepFloors = 20,
        )

        assertEquals(null, stats.compressionRate)
        assertEquals(2, stats.originalChars)
    }

    @Test
    fun normalizesMemoryRanges() {
        assertEquals(20, RpMemorySettings(summaryKeepFloors = 19).normalized().summaryKeepFloors)
        assertEquals(10, RpMemorySettings(summaryKeepFloors = 1).normalized().summaryKeepFloors)
        assertEquals(10, RpMemorySettings(classicConcurrency = 99).normalized().classicConcurrency)
    }

    @Test
    fun invalidatesMemoriesFromChangedTurn() {
        val before = RpMemoryEntry(
            id = "before",
            assistantId = "assistant",
            conversationId = "conversation",
            memoryNo = 1,
            turn = 1,
            summary = "before",
        )
        val changed = RpMemoryEntry(
            id = "changed",
            assistantId = "assistant",
            conversationId = "conversation",
            memoryNo = 2,
            turn = 2,
            summary = "changed",
        )
        val later = RpMemoryEntry(
            id = "later",
            assistantId = "assistant",
            conversationId = "conversation",
            memoryNo = 3,
            turn = 3,
            summary = "later",
        )
        val secondary = RpMemoryEntry(
            id = "secondary",
            assistantId = "assistant",
            conversationId = "conversation",
            memoryNo = 4,
            turn = 6,
            turnStart = 1,
            turnEnd = 6,
            summary = "secondary",
            secondaryCompressed = true,
            sourceMemoryIds = listOf(before.id, changed.id, later.id),
        )

        val invalidated = listOf(before, changed, later, secondary)
            .invalidatedFromTurn(2)
            .mapTo(hashSetOf()) { it.id }

        assertEquals(setOf(changed.id, later.id, secondary.id), invalidated)
    }

    @Test
    fun stripsCitationMarkersFromMemorySourceText() {
        val message = UIMessage.assistant("她兑现了约定。[M12] 之后［M3］离开。")

        assertEquals("她兑现了约定。 之后离开。", message.toText().stripRpMemoryCitations())
    }

    @Test
    fun uiOnlyMemoryEmbeddingIsRemovedBeforeARequest() {
        val trace = RpMemoryRecallTrace(
            query = "约定",
            modelId = "embedding",
            modelName = "test embedding",
            candidateCount = 2,
            recalls = emptyList(),
        )
        val message = UIMessage.assistant("回答").copy(
            parts = listOf(trace.toUiToolPart(), UIMessagePart.Text("回答"))
        )

        val clean = message.withoutUiOnlyMemoryEmbedding()

        assertEquals(1, clean.parts.size)
        assertEquals("回答", clean.toText())
    }

    @Test
    fun recallTraceBecomesADetailRichMemoryEmbeddingTool() {
        val entry = RpMemoryEntry(
            assistantId = "assistant",
            conversationId = "conversation",
            memoryNo = 12,
            turn = 12,
            summary = "她记得那晚的约定。",
            sourceUserText = "别忘了约定。",
            sourceAssistantText = "我记得。",
        )
        val trace = RpMemoryRecallTrace(
            query = "约定",
            modelId = "embedding-id",
            modelName = "embedding-model",
            candidateCount = 3,
            recalls = listOf(RpMemoryRecall(entry, 0.812f)),
            durationMs = 42,
        )

        val tool = trace.toUiToolPart()
        val output = JsonInstant.parseToJsonElement(
            tool.output.filterIsInstance<UIMessagePart.Text>().single().text
        ).jsonObject

        assertEquals(RP_MEMORY_EMBEDDING_TOOL_NAME, tool.toolName)
        assertTrue(tool.isExecuted)
        assertEquals(1, output["recalled"]!!.jsonPrimitive.content.toInt())
        val result = output["results"]!!.jsonArray.single().jsonObject
        assertFalse(result["source_user"] == null)
        assertFalse(result["source_assistant"] == null)
    }

    @Test
    fun ranksRecallsBySimilarityAndDropsWeakMatches() {
        val entries = (1..12).map { index ->
            RpMemoryEntry(
                assistantId = "a$index",
                conversationId = "c",
                memoryNo = index,
                turn = index,
                summary = "s$index",
            )
        }
        val scores = listOf(0.95f, 0.91f, 0.87f, 0.83f, 0.79f, 0.75f, 0.71f, 0.67f, 0.63f, 0.59f, 0.55f, 0.51f)
        val candidates = entries.zip(scores) { entry, score -> RpMemoryRecall(entry, score) }

        val ranked = rankRpMemoryRecalls(
            candidates = candidates,
            limit = RP_MEMORY_RECALL_LIMIT,
            minSimilarity = 0.6f,
        )

        assertEquals(listOf(0.95f, 0.91f, 0.87f, 0.83f, 0.79f, 0.75f, 0.71f, 0.67f, 0.63f), ranked.map { it.score })
        assertTrue(ranked.all { it.score >= 0.6f })
        assertEquals(9, ranked.size)
    }

    @Test
    fun keepsOnlyTopTenWhenEveryCandidateQualifies() {
        val candidates = (1..15).map { index ->
            RpMemoryRecall(
                entry = RpMemoryEntry(
                    assistantId = "a$index",
                    conversationId = "c",
                    memoryNo = index,
                    turn = index,
                    summary = "s$index",
                ),
                score = 0.9f + index / 1000f,
            )
        }

        val ranked = rankRpMemoryRecalls(candidates, RP_MEMORY_RECALL_LIMIT, 0.6f)

        assertEquals(RP_MEMORY_RECALL_LIMIT, ranked.size)
        assertEquals(ranked.map { it.score }.sortedDescending(), ranked.map { it.score })
    }
}
