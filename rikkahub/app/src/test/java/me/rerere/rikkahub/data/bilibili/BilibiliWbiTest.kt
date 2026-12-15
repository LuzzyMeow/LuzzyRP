package me.rerere.rikkahub.data.bilibili

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class BilibiliWbiTest {
    @Test
    fun `signs params with known mixin key`() = runBlocking {
        val http = object : BilibiliHttp {
            override suspend fun getJson(
                url: String,
                params: Map<String, String>,
                cookie: String,
            ): JsonObject = buildJsonObject {
                put("code", 0)
                putJsonObject("data") {
                    putJsonObject("wbi_img") {
                        put(
                            "img_url",
                            "https://i0.hdslb.com/bfs/wbi/7cd084941338484aae1ad9425b84077c.png",
                        )
                        put(
                            "sub_url",
                            "https://i0.hdslb.com/bfs/wbi/4932caff0ff746eab6f01bf08b70ac45.png",
                        )
                    }
                }
            }

            override suspend fun getText(url: String, cookie: String): String =
                error("not used")
        }
        val wbi = BilibiliWbi(nowSeconds = { 1_700_000_000 })
        val result = wbi.sign(
            http = http,
            cookie = "",
            params = mapOf("bvid" to "BV1xx411c7mD"),
        )
        assertEquals("1700000000", result["wts"])
        assertEquals("a6c559afe0db97d811712e2602ea9774", result["w_rid"])
    }
}
