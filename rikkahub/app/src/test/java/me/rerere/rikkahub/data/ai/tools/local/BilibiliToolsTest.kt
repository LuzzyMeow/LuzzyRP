package me.rerere.rikkahub.data.ai.tools.local

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.ui.UIMessagePart.Document
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.bilibili.BilibiliDataSource
import me.rerere.rikkahub.data.bilibili.BilibiliLoginState
import me.rerere.rikkahub.data.bilibili.BilibiliSubtitle
import me.rerere.rikkahub.data.bilibili.BilibiliSubtitleState
import me.rerere.rikkahub.data.bilibili.BilibiliVideo
import me.rerere.rikkahub.data.bilibili.BilibiliVideoBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BilibiliToolsTest {
    @Test
    fun `bilibili tool requires url`() {
        val tool = buildBilibiliVideoTool(FakeBilibiliDataSource())
        val schema = tool.parameters() as InputSchema.Obj
        assertEquals(listOf("url"), schema.required)
    }

    @Test
    fun `bilibili option is opt in`() {
        assertFalse(LocalToolOption.BilibiliVideo in ALL_LOCAL_TOOL_OPTIONS)
    }

    @Test
    fun `large tool result remains valid JSON`() = runBlocking {
        val bundle = FakeBilibiliDataSource().bundle().copy(
            subtitle = BilibiliSubtitle(
                language = "ai-zh",
                label = "中文",
                text = "长".repeat(40_000),
                lineCount = 40_000,
                truncated = false,
            ),
            subtitleState = BilibiliSubtitleState.AVAILABLE,
        )
        val tool = buildBilibiliVideoTool(FakeBilibiliDataSource(bundle))
        val output = tool.execute(buildJsonObject { put("url", "BV1xx411c7mD") })
            .filterIsInstance<UIMessagePart.Text>()
            .single()
            .text

        assertTrue(output.length > 32_000)
        Json.parseToJsonElement(output).jsonObject
        Unit
    }

    @Test
    fun `exports available subtitle as srt and vtt attachments`() = runBlocking {
        val bundle = FakeBilibiliDataSource().bundle().copy(
            subtitle = BilibiliSubtitle(
                language = "ai-zh",
                label = "中文",
                type = "AI",
                text = "第一句",
                srt = "1\n00:00:01,000 --> 00:00:02,000\n第一句\n",
                vtt = "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\n第一句\n",
                lineCount = 1,
                truncated = false,
            ),
            subtitleState = BilibiliSubtitleState.AVAILABLE,
        )
        val saved = mutableListOf<String>()
        val tool = buildBilibiliVideoTool(FakeBilibiliDataSource(bundle)) { name, _, _ ->
            saved += name
            "content://subtitle/$name"
        }

        val parts = tool.execute(
            buildJsonObject {
                put("url", "BV1xx411c7mD")
                put("subtitle_format", "all")
            }
        )

        assertEquals(
            listOf("BV1xx411c7mD-ai-zh.srt", "BV1xx411c7mD-ai-zh.vtt"),
            saved,
        )
        assertEquals(2, parts.filterIsInstance<Document>().size)
        val json = parts.filterIsInstance<UIMessagePart.Text>().single().text
        assertTrue(json.contains("content://subtitle/BV1xx411c7mD-ai-zh.srt"))
        assertTrue(json.contains("content://subtitle/BV1xx411c7mD-ai-zh.vtt"))
    }
}

private class FakeBilibiliDataSource(
    private val bundle: BilibiliVideoBundle? = null,
) : BilibiliDataSource {
    override suspend fun loadVideo(
        url: String,
        includeSubtitles: Boolean,
        includeComments: Boolean,
    ): BilibiliVideoBundle = bundle ?: this.bundle()

    fun bundle(): BilibiliVideoBundle = BilibiliVideoBundle(
        video = BilibiliVideo(
            bvid = "BV1xx411c7mD",
            aid = 170001,
            cid = 279786,
            title = "测试视频",
            description = "测试简介",
            durationSeconds = 123,
            ownerName = "测试UP",
            ownerMid = 42,
            viewCount = 1000,
            likeCount = 100,
            replyCount = 20,
            pageCount = 1,
            canonicalUrl = "https://www.bilibili.com/video/BV1xx411c7mD",
        ),
        subtitleState = BilibiliSubtitleState.NOT_REQUESTED,
        fetchedAt = "2026-12-14T12:00:00Z",
    )

    override suspend fun loginState(): BilibiliLoginState = BilibiliLoginState(false)
    override suspend fun flushCookies() = Unit
    override suspend fun logout() = Unit
}
