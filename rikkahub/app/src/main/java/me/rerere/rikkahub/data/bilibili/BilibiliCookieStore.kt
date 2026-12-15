package me.rerere.rikkahub.data.bilibili

import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal interface BilibiliCookieStore {
    suspend fun cookieHeader(): String
    suspend fun snapshot(): BilibiliCookieSnapshot
    suspend fun flush()
    suspend fun clearAuthCookies()
}

internal class AndroidBilibiliCookieStore(
    private val manager: CookieManager = CookieManager.getInstance(),
) : BilibiliCookieStore {
    override suspend fun cookieHeader(): String = snapshot().requestCookie

    override suspend fun snapshot(): BilibiliCookieSnapshot = withContext(Dispatchers.IO) {
        val raw = listOf(
            manager.getCookie("https://api.bilibili.com").orEmpty(),
            manager.getCookie("https://www.bilibili.com").orEmpty(),
            manager.getCookie("https://passport.bilibili.com").orEmpty(),
        ).filter(String::isNotBlank).joinToString("; ")
        BilibiliCookieSnapshot(
            requestCookie = minimalBilibiliCookies(raw),
            hasSession = hasSessData(raw),
        )
    }

    override suspend fun flush() = withContext(Dispatchers.IO) {
        manager.flush()
    }

    override suspend fun clearAuthCookies() = withContext(Dispatchers.IO) {
        AUTH_COOKIE_NAMES.forEach { name ->
            BILIBILI_COOKIE_DOMAINS.forEach { domain ->
                manager.setCookie(
                    "https://$domain",
                    "$name=; Max-Age=0; Path=/; Domain=.bilibili.com",
                )
            }
        }
        manager.flush()
    }
}

internal fun minimalBilibiliCookies(rawCookie: String): String {
    val selected = linkedMapOf<String, String>()
    rawCookie.split(';')
        .map(String::trim)
        .filter(String::isNotBlank)
        .forEach { pair ->
            val name = pair.substringBefore('=')
            if (name in READ_ONLY_COOKIE_NAMES && pair.substringAfter('=', "").isNotBlank()) {
                selected.putIfAbsent(name, pair)
            }
        }
    return selected.values.joinToString("; ")
}

internal fun hasSessData(cookie: String): Boolean =
    cookie.split(';').any { part ->
        val pair = part.trim()
        pair.startsWith("SESSDATA=") && pair.substringAfter('=', "").isNotBlank()
    }

private val READ_ONLY_COOKIE_NAMES = setOf(
    "SESSDATA",
    "DedeUserID",
    "DedeUserID__ckMd5",
    "buvid3",
    "buvid4",
    "b_nut",
    "buvid_fp",
    "_uuid",
    "b_lsid",
)

private val AUTH_COOKIE_NAMES = setOf(
    "SESSDATA",
    "bili_jct",
    "DedeUserID",
    "DedeUserID__ckMd5",
    "sid",
)

private val BILIBILI_COOKIE_DOMAINS = listOf(
    "www.bilibili.com",
    "api.bilibili.com",
)
