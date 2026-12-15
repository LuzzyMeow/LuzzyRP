package me.rerere.rikkahub.data.bilibili

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BilibiliRepositoryTest {
    @Test
    fun `returns twenty roots and at most two replies per root`() = runBlocking {
        val http = FakeBilibiliHttp()
        val repository = repository(http, FakeCookieStore())

        val result = repository.loadVideo("BV1xx411c7mD")

        assertEquals(20, result.comments.size)
        assertTrue(result.comments.all { it.replies.size <= 2 })
        assertEquals(2, result.comments.first().replies.size)
        assertEquals(20, http.replyRequests)
    }

    @Test
    fun `prefers ai zh subtitle`() = runBlocking {
        val http = FakeBilibiliHttp(subtitleTracks = listOf("zh-Hans", "ai-zh"), subtitleNeedLogin = false)
        val repository = repository(http, FakeCookieStore("SESSDATA=session"))

        val result = repository.loadVideo("BV1xx411c7mD")

        assertEquals("ai-zh", result.subtitle?.language)
        assertEquals("第一句\n第二句", result.subtitle?.text)
        assertEquals(listOf("MANUAL", "AI"), result.subtitleTracks.map { it.type })
        assertTrue(
            result.subtitle?.srt.orEmpty().startsWith(
                "1\n00:00:01,200 --> 00:00:02,300\n第一句",
            )
        )
        assertTrue(
            result.subtitle?.srt.orEmpty().contains(
                "2\n00:00:02,300 --> 00:00:03,400\n第二句",
            )
        )
        assertTrue(result.subtitle?.vtt.orEmpty().startsWith("WEBVTT"))
        assertEquals(BilibiliSubtitleState.AVAILABLE, result.subtitleState)
    }

    @Test
    fun `reports login required when only anonymous cookies exist`() = runBlocking {
        val http = FakeBilibiliHttp(subtitleNeedLogin = true)
        val repository = repository(http, FakeCookieStore("buvid3=anonymous-only", hasSession = false))

        val result = repository.loadVideo("BV1xx411c7mD")

        assertEquals(BilibiliSubtitleState.LOGIN_REQUIRED, result.subtitleState)
        assertTrue(result.subtitleReason.orEmpty().contains("登录"))
    }

    @Test
    fun `anonymous empty tracks are login required even without explicit need login flag`() = runBlocking {
        val repository = repository(
            FakeBilibiliHttp(subtitleNeedLogin = false),
            FakeCookieStore("buvid3=anonymous-only", hasSession = false),
        )

        val result = repository.loadVideo("BV1xx411c7mD")

        assertEquals(BilibiliSubtitleState.LOGIN_REQUIRED, result.subtitleState)
        assertNull(result.subtitle)
    }

    @Test
    fun `logged in empty responses are confirmed no track`() = runBlocking {
        val repository = repository(
            FakeBilibiliHttp(subtitleNeedLogin = false),
            FakeCookieStore("SESSDATA=session"),
        )

        val result = repository.loadVideo("BV1xx411c7mD")

        assertEquals(BilibiliSubtitleState.NO_TRACK, result.subtitleState)
        assertTrue(result.subtitleReason.orEmpty().contains("视频无字幕"))
        assertTrue(result.subtitleReason.orEmpty().contains("未发现人工字幕或 AI 字幕轨道"))
    }

    @Test
    fun `does not request replies for roots without replies`() = runBlocking {
        val http = FakeBilibiliHttp(rootReplyCount = 0)
        val repository = repository(http, FakeCookieStore())

        val result = repository.loadVideo("BV1xx411c7mD", includeSubtitles = false)

        assertEquals(20, result.comments.size)
        assertTrue(result.comments.all { it.replies.isEmpty() })
        assertEquals(0, http.replyRequests)
        assertEquals(BilibiliSubtitleState.NOT_REQUESTED, result.subtitleState)
    }

    @Test
    fun `maps pages and keeps response bounded`() = runBlocking {
        val http = FakeBilibiliHttp()
        val repository = repository(http, FakeCookieStore())

        val result = repository.loadVideo("BV1xx411c7mD")

        assertEquals(2, result.video.pageCount)
        assertEquals(2, result.video.pages.size)
        assertEquals("第二P", result.video.pages[1].title)
    }

    @Test
    fun `rejects subtitle url outside approved hosts and reports read failed`() {
        val http = FakeBilibiliHttp(
            subtitleTracks = listOf("ai-zh"),
            subtitleUrl = "https://evil.example/subtitle.json",
        )
        val repository = repository(http, FakeCookieStore("SESSDATA=session"))

        val result = runBlocking { repository.loadVideo("BV1xx411c7mD") }

        assertEquals(BilibiliSubtitleState.READ_FAILED, result.subtitleState)
        assertTrue(result.subtitleReason.orEmpty().contains("字幕地址主机不受支持"))
    }

    @Test
    fun `nav account required is a normal logged out state`() = runBlocking {
        val repository = repository(
            FakeBilibiliHttp(navCode = -101),
            FakeCookieStore(hasSession = false),
        )

        val state = repository.loginState()

        assertFalse(state.loggedIn)
        assertNull(state.error)
    }

    private fun repository(
        http: BilibiliHttp,
        cookies: BilibiliCookieStore,
    ) = BilibiliRepository(
        http = http,
        wbi = BilibiliWbi(nowSeconds = { 1_700_000_000 }),
        cookies = cookies,
    )
}

private class FakeCookieStore(
    private var cookie: String = "",
    val hasSession: Boolean = cookie.isNotBlank(),
) : BilibiliCookieStore {
    override suspend fun cookieHeader(): String = cookie

    override suspend fun snapshot(): BilibiliCookieSnapshot =
        BilibiliCookieSnapshot(minimalBilibiliCookies(cookie), hasSession)

    override suspend fun flush() = Unit

    override suspend fun clearAuthCookies() {
        cookie = ""
    }
}

private class FakeBilibiliHttp(
    private val navCode: Int = 0,
    private val subtitleNeedLogin: Boolean = false,
    private val subtitleTracks: List<String> = emptyList(),
    private val subtitleUrl: String = "https://aisubtitle.hdslb.com/subtitle.json",
    private val rootReplyCount: Int = 2,
) : BilibiliHttp {
    var replyRequests: Int = 0
        private set

    private val roots = buildString {
        append('[')
        (1L..20L).forEachIndexed { index, id ->
            if (index > 0) append(',')
            append(
                """
                {
                  "rpid": $id,
                  "rpid_str": "$id",
                  "like": $id,
                  "rcount": $rootReplyCount,
                  "member": {"uname": "root-user-$id"},
                  "content": {"message": "root-message-$id"}
                }
                """.trimIndent(),
            )
        }
        append(']')
    }

    override suspend fun getJson(
        url: String,
        params: Map<String, String>,
        cookie: String,
    ): JsonObject {
        val body = when {
            url.endsWith("/nav") -> navBody()
            url.contains("/x/web-interface/wbi/view") -> viewBody()
            url.contains("/x/player/wbi/v2") || url.contains("/x/player/v2") -> subtitleBody()
            url.contains("/x/v2/reply/wbi/main") -> commentsBody()
            url.contains("/x/v2/reply/reply") -> repliesBody(params)
            else -> error("unexpected URL: $url")
        }
        return Json.parseToJsonElement(body).jsonObject as JsonObject
    }

    override suspend fun getText(url: String, cookie: String): String =
        """{"body":[{"from":1.2,"to":2.3,"content":"第一句"},{"from":2.3,"to":3.4,"content":"第二句"}]}"""

    private fun navBody(): String =
        """
        {
          "code": $navCode,
          "data": {
            "isLogin": ${navCode == 0},
            "uname": "${if (navCode == 0) "tester" else ""}",
            "mid": ${if (navCode == 0) 1 else 0},
            "wbi_img": {
              "img_url": "https://i0.hdslb.com/bfs/wbi/7cd084941338484aae1ad9425b84077c.png",
              "sub_url": "https://i0.hdslb.com/bfs/wbi/4932caff0ff746eab6f01bf08b70ac45.png"
            }
          }
        }
        """.trimIndent()

    private fun viewBody(): String =
        """
        {
          "code": 0,
          "data": {
            "bvid": "BV1xx411c7mD",
            "aid": 170001,
            "cid": 279786,
            "title": "测试视频",
            "desc": "测试简介",
            "duration": 123,
            "owner": {"name": "测试UP", "mid": 42},
            "stat": {"view": 1000, "like": 100, "reply": 20},
            "pages": [
              {"cid": 279786, "page": 1, "part": "第一P", "duration": 60},
              {"cid": 279787, "page": 2, "part": "第二P", "duration": 63}
            ]
          }
        }
        """.trimIndent()

    private fun subtitleBody(): String {
        val tracks = subtitleTracks.joinToString(",") { language ->
            """
            {
              "lan": "$language",
              "lan_doc": "字幕 $language",
              "subtitle_url": "$subtitleUrl"
            }
            """.trimIndent()
        }
        return """
            {
              "code": 0,
              "data": {
                "subtitle": {
                  "need_login_subtitle": $subtitleNeedLogin,
                  "subtitles": [$tracks]
                }
              }
            }
        """.trimIndent()
    }

    private fun commentsBody(): String =
        """{"code":0,"data":{"top_replies":[],"replies":$roots}}"""

    private fun repliesBody(params: Map<String, String>): String {
        replyRequests += 1
        val root = params["root"] ?: error("root is required")
        return """
            {
              "code": 0,
              "data": {
                "replies": [
                  {"rpid_str":"${root}1","like":2,"member":{"uname":"reply-a"},"content":{"message":"二级A"}},
                  {"rpid_str":"${root}2","like":1,"member":{"uname":"reply-b"},"content":{"message":"二级B"}},
                  {"rpid_str":"${root}3","like":0,"member":{"uname":"reply-c"},"content":{"message":"不应返回"}}
                ]
              }
            }
        """.trimIndent()
    }
}
