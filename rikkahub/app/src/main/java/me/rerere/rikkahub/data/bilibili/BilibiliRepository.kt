package me.rerere.rikkahub.data.bilibili

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.Instant

interface BilibiliDataSource {
    suspend fun loadVideo(
        url: String,
        includeSubtitles: Boolean = true,
        includeComments: Boolean = true,
    ): BilibiliVideoBundle

    suspend fun loginState(): BilibiliLoginState
    suspend fun flushCookies()
    suspend fun logout()
}

internal class BilibiliRepository(
    private val http: BilibiliHttp,
    private val wbi: BilibiliWbi,
    private val cookies: BilibiliCookieStore,
    private val now: () -> Instant = { Instant.now() },
) : BilibiliDataSource {
    override suspend fun loadVideo(
        url: String,
        includeSubtitles: Boolean,
        includeComments: Boolean,
    ): BilibiliVideoBundle {
        val target = parseBilibiliTarget(url)
        val cookie = cookies.snapshot()
        val view = getView(target, cookie.requestCookie)
        val video = view.toVideo()
        val comments = if (includeComments) {
            loadComments(video.aid, cookie.requestCookie)
        } else {
            emptyList()
        }
        val subtitle = if (includeSubtitles) {
            loadSubtitle(video, cookie)
        } else {
            SubtitleResult(BilibiliSubtitleState.NOT_REQUESTED, null)
        }
        return BilibiliVideoBundle(
            video = video,
            subtitle = subtitle.subtitle,
            subtitleTracks = subtitle.tracks,
            subtitleState = subtitle.state,
            subtitleReason = subtitle.reason,
            comments = comments,
            fetchedAt = now().toString(),
        )
    }

    override suspend fun loginState(): BilibiliLoginState {
        val body = runCatching {
            http.getJson(
                NAV_URL,
                cookie = cookies.cookieHeader(),
            )
        }.getOrElse { return BilibiliLoginState(false, error = safeErrorMessage(it)) }
        if (body["code"]?.jsonPrimitive?.intOrNull == BILI_ACCOUNT_NOT_LOGGED_IN) {
            return BilibiliLoginState(false)
        }
        body.requireOk()
        val data = body["data"]?.jsonObject
        return BilibiliLoginState(
            loggedIn = data?.get("isLogin")?.jsonPrimitive?.contentOrNull == "true",
            userName = data?.get("uname")?.jsonPrimitive?.contentOrNull,
            mid = data?.get("mid")?.jsonPrimitive?.longOrNull,
        )
    }

    override suspend fun flushCookies() = cookies.flush()

    override suspend fun logout() = cookies.clearAuthCookies()

    private suspend fun getView(target: BilibiliTarget, cookie: String): JsonObject {
        val params = if (target.bvid != null) {
            mapOf("bvid" to target.bvid)
        } else {
            mapOf("aid" to requireNotNull(target.aid).toString())
        }
        val body = http.getJson(
            "https://api.bilibili.com/x/web-interface/wbi/view",
            wbi.sign(http, cookie, params),
            cookie,
        )
        body.requireOk()
        return body["data"]?.jsonObject ?: error("B站视频数据为空")
    }

    private suspend fun loadComments(aid: Long, cookie: String): List<BilibiliComment> {
        val params = mapOf(
            "type" to "1",
            "oid" to aid.toString(),
            "mode" to "3",
            "ps" to "20",
            "pn" to "1",
            "plat" to "1",
            "web_location" to "1315875",
        )
        val body = http.getJson(
            "https://api.bilibili.com/x/v2/reply/wbi/main",
            wbi.sign(http, cookie, params),
            cookie,
        )
        body.requireOk()
        val data = body["data"]?.jsonObject ?: return emptyList()
        val roots = (data.array("top_replies") + data.array("replies"))
            .distinctBy { it.string("rpid_str") ?: it.long("rpid").toString() }
            .take(MAX_ROOT_COMMENTS)
        return roots.map { root ->
            val rootId = root.string("rpid_str") ?: root.long("rpid").toString()
            val replyCount = root.long("rcount").toInt().coerceAtLeast(0)
            val replies = if (replyCount > 0) {
                loadReplies(aid, rootId, cookie)
            } else {
                emptyList()
            }
            root.toComment(rootId, replyCount, replies)
        }
    }

    private suspend fun loadReplies(
        aid: Long,
        rootId: String,
        cookie: String,
    ): List<BilibiliReply> {
        val body = http.getJson(
            "https://api.bilibili.com/x/v2/reply/reply",
            mapOf(
                "type" to "1",
                "oid" to aid.toString(),
                "root" to rootId,
                "ps" to "2",
                "pn" to "1",
            ),
            cookie,
        )
        body.requireOk()
        return body["data"]?.jsonObject?.array("replies").orEmpty()
            .take(MAX_REPLIES_PER_ROOT)
            .map { reply ->
                BilibiliReply(
                    id = reply.string("rpid_str") ?: reply.long("rpid").toString(),
                    user = reply["member"]?.jsonObject?.string("uname").orEmpty().limitText(),
                    like = reply.long("like"),
                    message = reply["content"]?.jsonObject?.string("message").orEmpty().limitText(),
                )
            }
    }

    private data class SubtitleResult(
        val state: BilibiliSubtitleState,
        val subtitle: BilibiliSubtitle?,
        val tracks: List<BilibiliSubtitleTrack> = emptyList(),
        val reason: String? = null,
    )

    private suspend fun loadSubtitle(
        video: BilibiliVideo,
        cookie: BilibiliCookieSnapshot,
    ): SubtitleResult {
        val params = mapOf("bvid" to video.bvid, "cid" to video.cid.toString())
        val failures = mutableListOf<String>()
        val attempts = buildList {
            runCatching {
                wbi.sign(http, cookie.requestCookie, params)
            }.onSuccess { signedParams ->
                add(
                    SubtitleRequest(
                        url = "https://api.bilibili.com/x/player/wbi/v2",
                        params = signedParams,
                    )
                )
            }.onFailure { error ->
                failures += "player/wbi/v2 签名：${safeErrorMessage(error)}"
            }
            add(
                SubtitleRequest(
                    url = "https://api.bilibili.com/x/player/v2",
                    params = params,
                )
            )
        }
        var confirmedEmptyResponse = false
        var lastNeedLogin = false

        for (request in attempts) {
            val body = runCatching {
                http.getJson(request.url, request.params, cookie.requestCookie)
            }.getOrElse { error ->
                failures += "${request.url.substringAfterLast('/')}：${safeErrorMessage(error)}"
                continue
            }
            val ok = runCatching { body.requireOk() }.getOrElse { error ->
                failures += "${request.url.substringAfterLast('/')}：${safeErrorMessage(error)}"
                continue
            }
            if (ok == Unit) {
                val subtitleData = body["data"]?.jsonObject?.get("subtitle")?.jsonObject
                val rawTracks = subtitleData?.array("subtitles").orEmpty()
                lastNeedLogin = subtitleData?.get("need_login_subtitle")
                    ?.jsonPrimitive?.booleanOrNull == true
                val tracks = rawTracks.mapNotNull { it.toSubtitleTrack() }
                if (rawTracks.isNotEmpty()) {
                    return loadSubtitleContent(
                        tracks = rawTracks,
                        trackMetadata = tracks,
                        cookie = cookie,
                    )
                }
                confirmedEmptyResponse = true
            }
        }

        if (!cookie.hasSession) {
            return SubtitleResult(
                state = BilibiliSubtitleState.LOGIN_REQUIRED,
                subtitle = null,
                reason = if (lastNeedLogin) {
                    "B 站要求登录后才能读取该视频字幕轨道的详细信息"
                } else {
                    "当前未登录 B 站，未登录请求通常不会返回字幕轨道"
                },
            )
        }
        if (confirmedEmptyResponse && failures.isEmpty()) {
            return SubtitleResult(
                state = BilibiliSubtitleState.NO_TRACK,
                subtitle = null,
                reason = "播放器接口确认视频无字幕（未发现人工字幕或 AI 字幕轨道）",
            )
        }
        return SubtitleResult(
            state = BilibiliSubtitleState.READ_FAILED,
            subtitle = null,
            reason = buildString {
                append("无法确认字幕轨道，B 站播放器接口读取失败")
                if (failures.isNotEmpty()) {
                    append("：")
                    append(failures.distinct().joinToString("；"))
                }
            },
        )
    }

    private suspend fun loadSubtitleContent(
        tracks: List<JsonObject>,
        trackMetadata: List<BilibiliSubtitleTrack>,
        cookie: BilibiliCookieSnapshot,
    ): SubtitleResult {
        val track = tracks.firstOrNull { it.string("lan") == "ai-zh" }
            ?: tracks.firstOrNull { it.string("lan").orEmpty().startsWith("ai") }
            ?: tracks.first()
        val metadata = track.toSubtitleTrack()
        return runCatching {
            val subtitleUrl = track.string("subtitle_url").orEmpty().toHttpsSubtitleUrl()
            val raw = http.getText(subtitleUrl, cookie.requestCookie)
            val segments = Json.parseToJsonElement(raw)
                .jsonObject["body"]?.jsonArray.orEmpty()
                .mapNotNull { line ->
                    val item = line as? JsonObject ?: return@mapNotNull null
                    val content = item.string("content").orEmpty().trim()
                    if (content.isBlank()) return@mapNotNull null
                    BilibiliSubtitleSegment(
                        startSeconds = item.double("from"),
                        endSeconds = item.double("to"),
                        content = content,
                    )
                }
            require(segments.isNotEmpty()) { "字幕内容为空" }
            val fullText = segments.joinToString("\n") { it.content }
            SubtitleResult(
                state = BilibiliSubtitleState.AVAILABLE,
                subtitle = BilibiliSubtitle(
                    language = metadata.language,
                    label = metadata.label,
                    type = metadata.type,
                    text = fullText.take(MAX_SUBTITLE_CHARS),
                    segments = segments,
                    srt = segments.toSrt(),
                    vtt = segments.toVtt(),
                    lineCount = segments.size,
                    truncated = fullText.length > MAX_SUBTITLE_CHARS,
                ),
                tracks = trackMetadata,
                reason = buildString {
                    append("已读取")
                    append(metadata.type)
                    append("字幕")
                    metadata.label.takeIf(String::isNotBlank)?.let {
                        append("（")
                        append(it)
                        append("）")
                    }
                    append("，并可导出 SRT 或 VTT")
                },
            )
        }.getOrElse { error ->
            SubtitleResult(
                state = BilibiliSubtitleState.READ_FAILED,
                subtitle = null,
                tracks = trackMetadata,
                reason = "已发现 ${tracks.size} 条字幕轨道，但下载字幕内容失败：${safeErrorMessage(error)}",
            )
        }
    }
}

private data class SubtitleRequest(
    val url: String,
    val params: Map<String, String>,
)

private fun String.toHttpsSubtitleUrl(): String {
    val normalized = when {
        startsWith("//") -> "https:$this"
        startsWith("http:") -> replaceFirst("http:", "https:")
        else -> this
    }
    val url = normalized.toHttpUrlOrNull() ?: error("B站字幕地址无效")
    require(url.isHttps && isAllowedSubtitleHost(url.host)) {
        "B站字幕地址主机不受支持"
    }
    return url.toString()
}

internal fun isAllowedSubtitleHost(host: String): Boolean =
    host == "aisubtitle.hdslb.com" ||
        host.endsWith(".hdslb.com") ||
        host == "bilibili.com" ||
        host.endsWith(".bilibili.com")

private fun JsonObject.requireOk() {
    val code = this["code"]?.jsonPrimitive?.intOrNull ?: -1
    if (code == -352 || code == -412) {
        error("触发B站风控（code $code），请稍后重试")
    }
    if (code != 0) {
        error("B站接口失败：code=$code message=${this["message"]?.jsonPrimitive?.contentOrNull.orEmpty()}")
    }
}

private fun JsonObject.array(key: String): List<JsonObject> =
    (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

private fun JsonObject.string(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull

private fun JsonObject.long(key: String): Long =
    this[key]?.jsonPrimitive?.longOrNull ?: 0L

private fun JsonObject.double(key: String): Double =
    this[key]?.jsonPrimitive?.doubleOrNull ?: 0.0

private fun JsonObject.toSubtitleTrack(): BilibiliSubtitleTrack {
    val language = string("lan").orEmpty()
    val label = string("lan_doc").orEmpty()
    val aiType = this["ai_type"]?.jsonPrimitive?.intOrNull
    val aiStatus = this["ai_status"]?.jsonPrimitive?.intOrNull
    val isAi = language.startsWith("ai", ignoreCase = true) || (aiType ?: 0) > 0
    return BilibiliSubtitleTrack(
        language = language,
        label = label,
        type = if (isAi) "AI" else "MANUAL",
        aiType = aiType,
        aiStatus = aiStatus,
        locked = this["is_lock"]?.jsonPrimitive?.booleanOrNull == true,
    )
}

private fun JsonObject.toVideo(): BilibiliVideo {
    val owner = this["owner"]?.jsonObject
    val stat = this["stat"]?.jsonObject
    val pages = array("pages").map { page ->
        BilibiliVideoPage(
            cid = page.long("cid"),
            page = page.long("page").toInt().coerceAtLeast(1),
            title = page.string("part").orEmpty().limitText(),
            durationSeconds = page.long("duration"),
        )
    }
    val bvid = string("bvid").orEmpty()
    return BilibiliVideo(
        bvid = bvid,
        aid = long("aid"),
        cid = long("cid"),
        title = string("title").orEmpty().limitText(),
        description = string("desc").orEmpty().limitText(MAX_DESCRIPTION_CHARS),
        durationSeconds = long("duration"),
        ownerName = owner?.string("name").orEmpty().limitText(),
        ownerMid = owner?.long("mid") ?: 0L,
        viewCount = stat?.long("view") ?: 0L,
        likeCount = stat?.long("like") ?: 0L,
        replyCount = stat?.long("reply") ?: 0L,
        pageCount = pages.size.coerceAtLeast(1),
        pages = pages.take(MAX_VIDEO_PAGES),
        canonicalUrl = "https://www.bilibili.com/video/$bvid",
    )
}

private fun JsonObject.toComment(
    rootId: String,
    replyCount: Int,
    replies: List<BilibiliReply>,
): BilibiliComment = BilibiliComment(
    id = rootId,
    user = this["member"]?.jsonObject?.string("uname").orEmpty().limitText(),
    like = long("like"),
    message = this["content"]?.jsonObject?.string("message").orEmpty().limitText(),
    replyCount = replyCount,
    replies = replies,
    repliesTruncated = replyCount > replies.size,
)

private fun String.limitText(maxChars: Int = MAX_COMMENT_CHARS): String =
    if (length <= maxChars) this else take(maxChars) + "…[truncated]"

private fun safeErrorMessage(error: Throwable): String =
    error.message.orEmpty()
        .replace(Regex("Cookie:[^\\r\\n]*", RegexOption.IGNORE_CASE), "[redacted]")
        .ifBlank { error.javaClass.simpleName }

private const val NAV_URL = "https://api.bilibili.com/x/web-interface/nav"
private const val BILI_ACCOUNT_NOT_LOGGED_IN = -101
private const val MAX_ROOT_COMMENTS = 20
private const val MAX_REPLIES_PER_ROOT = 2
private const val MAX_COMMENT_CHARS = 4_000
private const val MAX_DESCRIPTION_CHARS = 8_000
private const val MAX_VIDEO_PAGES = 50
private const val MAX_SUBTITLE_CHARS = 24_000
