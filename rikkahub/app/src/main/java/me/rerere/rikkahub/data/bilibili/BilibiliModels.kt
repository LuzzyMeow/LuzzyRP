package me.rerere.rikkahub.data.bilibili

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.roundToLong

@Serializable
data class BilibiliVideoBundle(
    val video: BilibiliVideo,
    val subtitle: BilibiliSubtitle? = null,
    val subtitleTracks: List<BilibiliSubtitleTrack> = emptyList(),
    val subtitleState: BilibiliSubtitleState,
    val subtitleReason: String? = null,
    val comments: List<BilibiliComment> = emptyList(),
    val fetchedAt: String,
    val warnings: List<String> = emptyList(),
    val untrustedContent: Boolean = true,
)

@Serializable
data class BilibiliVideo(
    val bvid: String,
    val aid: Long,
    val cid: Long,
    val title: String,
    val description: String,
    val durationSeconds: Long,
    val ownerName: String,
    val ownerMid: Long,
    val viewCount: Long,
    val likeCount: Long,
    val replyCount: Long,
    val pageCount: Int,
    val pages: List<BilibiliVideoPage> = emptyList(),
    val canonicalUrl: String,
)

@Serializable
data class BilibiliVideoPage(
    val cid: Long,
    val page: Int,
    val title: String,
    val durationSeconds: Long,
)

@Serializable
data class BilibiliSubtitle(
    val language: String,
    val label: String,
    val type: String = "UNKNOWN",
    val text: String,
    val segments: List<BilibiliSubtitleSegment> = emptyList(),
    val srt: String = "",
    val vtt: String = "",
    val lineCount: Int,
    val truncated: Boolean,
    val exports: BilibiliSubtitleExports? = null,
)

@Serializable
data class BilibiliSubtitleTrack(
    val language: String,
    val label: String,
    val type: String,
    val aiType: Int? = null,
    val aiStatus: Int? = null,
    val locked: Boolean = false,
)

@Serializable
data class BilibiliSubtitleSegment(
    val startSeconds: Double,
    val endSeconds: Double,
    val content: String,
)

@Serializable
data class BilibiliSubtitleExports(
    val srtUri: String? = null,
    val vttUri: String? = null,
)

@Serializable
enum class BilibiliSubtitleState {
    @SerialName("AVAILABLE") AVAILABLE,
    @SerialName("NOT_REQUESTED") NOT_REQUESTED,
    @SerialName("LOGIN_REQUIRED") LOGIN_REQUIRED,
    @SerialName("NO_TRACK") NO_TRACK,
    @SerialName("READ_FAILED") READ_FAILED,
}

@Serializable
data class BilibiliComment(
    val id: String,
    val user: String,
    val like: Long,
    val message: String,
    val replyCount: Int,
    val replies: List<BilibiliReply>,
    val repliesTruncated: Boolean = false,
)

@Serializable
data class BilibiliReply(
    val id: String,
    val user: String,
    val like: Long,
    val message: String,
)

data class BilibiliLoginState(
    val loggedIn: Boolean,
    val userName: String? = null,
    val mid: Long? = null,
    val error: String? = null,
)

data class BilibiliCookieSnapshot(
    val requestCookie: String,
    val hasSession: Boolean,
)

internal fun List<BilibiliSubtitleSegment>.toSrt(): String =
    mapIndexed { index, segment ->
        buildString {
            append(index + 1)
            append('\n')
            append(segment.startSeconds.toTimestamp(','))
            append(" --> ")
            append(segment.endSeconds.toTimestamp(','))
            append('\n')
            append(segment.content)
            append("\n\n")
        }
    }.joinToString("")

internal fun List<BilibiliSubtitleSegment>.toVtt(): String {
    val segments = this
    return buildString {
        append("WEBVTT\n\n")
        segments.forEach { segment ->
            append(segment.startSeconds.toTimestamp('.'))
            append(" --> ")
            append(segment.endSeconds.toTimestamp('.'))
            append('\n')
            append(segment.content)
            append("\n\n")
        }
    }
}

private fun Double.toTimestamp(millisecondsSeparator: Char): String {
    val totalMilliseconds = (coerceAtLeast(0.0) * 1_000.0).roundToLong()
    val hours = totalMilliseconds / 3_600_000
    val minutes = (totalMilliseconds % 3_600_000) / 60_000
    val seconds = (totalMilliseconds % 60_000) / 1_000
    val milliseconds = totalMilliseconds % 1_000
    return String.format(
        Locale.ROOT,
        "%02d:%02d:%02d%c%03d",
        hours,
        minutes,
        seconds,
        millisecondsSeparator,
        milliseconds,
    )
}
