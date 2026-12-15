package me.rerere.ai.provider

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

/**
 * 内置聚合站点的接口协议。同一个站点可以同时提供多种协议，密钥按各自协议发请求。
 */
@Serializable
enum class ProviderProtocol {
    @SerialName("openai_chat")
    OPENAI_CHAT,

    @SerialName("openai_responses")
    OPENAI_RESPONSES,

    @SerialName("anthropic")
    ANTHROPIC,

    @SerialName("gemini")
    GEMINI,
}

/**
 * 一个可单独配置、参与顺序轮换的 API Key。
 *
 * [maxConcurrency] 为 0 表示不限制；[spendLimit] 为 0 表示不限制。
 * 消费金额由本地根据站点公开的模型倍率估算，只用于本机停用密钥，不会回写到站点。
 */
@Serializable
data class ProviderKeyEntry(
    val id: Uuid = Uuid.random(),
    val key: String = "",
    val protocol: ProviderProtocol = ProviderProtocol.OPENAI_CHAT,
    val maxConcurrency: Int = 0,
    val spendLimit: Double = 0.0,
    val enabled: Boolean = true,
)
