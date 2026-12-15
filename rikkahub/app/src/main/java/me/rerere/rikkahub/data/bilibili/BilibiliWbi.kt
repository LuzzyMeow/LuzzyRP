package me.rerere.rikkahub.data.bilibili

import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

internal class BilibiliWbi(
    private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    private data class Keys(val imgKey: String, val subKey: String, val fetchedAtMillis: Long)

    @Volatile
    private var cached: Keys? = null

    suspend fun sign(
        http: BilibiliHttp,
        cookie: String,
        params: Map<String, String>,
    ): Map<String, String> {
        val keys = keys(http, cookie)
        val signedParams = params + ("wts" to nowSeconds().toString())
        val query = signedParams.toSortedMap().entries.joinToString("&") { (key, value) ->
            "${encode(key)}=${encode(value.filterNot { it in "!'()*" })}"
        }
        return signedParams + ("w_rid" to md5(query + mixinKey(keys.imgKey, keys.subKey)))
    }

    private suspend fun keys(http: BilibiliHttp, cookie: String): Keys {
        val now = System.currentTimeMillis()
        cached?.takeIf { now - it.fetchedAtMillis < WBI_KEY_CACHE_MILLIS }?.let { return it }
        val body = http.getJson(NAV_URL, cookie = cookie)
        val wbi = body["data"]?.jsonObject?.get("wbi_img")?.jsonObject
            ?: error("B站 WBI 密钥缺失")
        val imgKey = wbi["img_url"]?.jsonPrimitive?.content
            ?.substringAfterLast('/')?.substringBefore('.')
            ?: error("B站 WBI img_key 缺失")
        val subKey = wbi["sub_url"]?.jsonPrimitive?.content
            ?.substringAfterLast('/')?.substringBefore('.')
            ?: error("B站 WBI sub_key 缺失")
        return Keys(imgKey, subKey, now).also { cached = it }
    }

    private fun mixinKey(imgKey: String, subKey: String): String {
        val raw = imgKey + subKey
        require(raw.length >= 64 && MIXIN_TAB.all { it in raw.indices }) {
            "B站 WBI 密钥格式无效"
        }
        return MIXIN_TAB.map { raw[it] }.joinToString("").take(32)
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8)
            .replace("+", "%20")
            .replace("%7E", "~")

    private fun md5(value: String): String =
        MessageDigest.getInstance("MD5")
            .digest(value.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val NAV_URL = "https://api.bilibili.com/x/web-interface/nav"
        const val WBI_KEY_CACHE_MILLIS = 3_600_000L
        val MIXIN_TAB = intArrayOf(
            46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
            27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
            37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
            22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52,
        )
    }
}
