package me.rerere.rikkahub.data.bilibili

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.rikkahub.data.ai.tools.local.buildBilibiliVideoTool
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

@RunWith(AndroidJUnit4::class)
class BilibiliLiveSmokeTest {
    @Test
    fun realVideoToolReturnsSubtitleTextOrExplicitReason() = runBlocking {
        val source = GlobalContext.get().get<BilibiliDataSource>()
        val tool = buildBilibiliVideoTool(source)
        val output = tool.execute(buildJsonObject {
            put("url", "https://www.bilibili.com/video/BV1GJ411x7h7")
            put("include_subtitles", true)
            put("include_comments", false)
            put("subtitle_format", "none")
        })
        val result = Json.parseToJsonElement((output.first() as me.rerere.ai.ui.UIMessagePart.Text).text)
        val payload = result.jsonObject
        val serialized = payload.toString()
        Log.i("BilibiliLiveSmoke", serialized)
        assertTrue(serialized.contains("BV1GJ411x7h7"))
        val subtitle = payload["subtitle"]?.jsonObject?.get("text")?.jsonPrimitive?.content
        val state = payload["subtitleState"]?.jsonPrimitive?.content
        val reason = payload["subtitleReason"]?.jsonPrimitive?.content.orEmpty()
        if (source.loginState().loggedIn) {
            assertTrue(!subtitle.isNullOrBlank() || reason.isNotBlank())
        } else {
            assertTrue(state == "LOGIN_REQUIRED")
            assertTrue(reason.contains("登录"))
        }
    }
}
