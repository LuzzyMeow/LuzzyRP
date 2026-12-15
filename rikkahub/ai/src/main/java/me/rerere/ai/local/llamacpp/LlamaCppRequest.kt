package me.rerere.ai.local.llamacpp

data class LlamaCppChatMessage(val role: String, val content: String)

/**
 * 一次本地生成的请求。默认将提示词作为单条 user 消息应用 GGUF 内置模板。
 * 调用方已渲染好提示词时可把 [applyChatTemplate] 设为 false。
 */
data class LlamaCppRequest(
    val modelPath: String,
    val prompt: String,
    val maxTokens: Int = DEFAULT_MAX_TOKENS,
    val temperature: Float = DEFAULT_TEMPERATURE,
    val topK: Int = DEFAULT_TOP_K,
    val topP: Float = DEFAULT_TOP_P,
    val seed: Int = DEFAULT_SEED,
    val stopSequences: List<String> = emptyList(),
    val applyChatTemplate: Boolean = true,
    val chatMessages: List<LlamaCppChatMessage> = emptyList(),
) {
    companion object {
        const val DEFAULT_MAX_TOKENS: Int = 4096
        const val DEFAULT_TEMPERATURE: Float = 0.8f
        const val DEFAULT_TOP_K: Int = 40
        const val DEFAULT_TOP_P: Float = 0.95f

        /** llama.cpp 约定：-1 表示随机种子。 */
        const val DEFAULT_SEED: Int = -1
        const val MAX_TEMPERATURE: Float = 2f
        const val MAX_TOP_K: Int = 256
    }
}

/**
 * 面向 JNI 的扁平参数：字段名与类型就是 native 侧读到的契约，不在这里做二次加工。
 * 由 [toNativeParams] 从 [LlamaCppRequest] 装配；非法请求以 IllegalArgumentException 表达，
 * 由 [JniLlamaCppEngine] 映射成 [LlamaCppEvent.Failed]。
 */
data class LlamaCppNativeParams(
    val modelPath: String,
    val prompt: String,
    val nPredict: Int,
    val temperature: Float,
    val topK: Int,
    val topP: Float,
    val seed: Int,
    val stopSequences: List<String>,
    val applyChatTemplate: Boolean = true,
    val chatMessages: List<LlamaCppChatMessage> = emptyList(),
)

/**
 * 装配规则（契约的一部分，改动会破坏 native 侧假设）：
 * - modelPath 去首尾空白后不得为空；
 * - prompt 原样传入（保留其中的空白与换行）;
 * - maxTokens 至少为 1，temperature 夹到 0..2，topK 夹到 1..256，topP 夹到 0..1；
 * - 非有限（NaN/Inf）的 temperature/topP 回落到默认值，避免把坏值传进 native；
 * - 空字符串停止序列被丢弃，重复项按首次出现去重。
 */
fun LlamaCppRequest.toNativeParams(): LlamaCppNativeParams {
    val trimmedModelPath = modelPath.trim()
    require(trimmedModelPath.isNotEmpty()) { "modelPath must not be blank" }
    require(chatMessages.isEmpty() || applyChatTemplate) { "chatMessages requires chat template rendering" }
    require(chatMessages.all { it.role in setOf("system", "user", "assistant") }) { "unsupported chat role" }
    return LlamaCppNativeParams(
        modelPath = trimmedModelPath,
        prompt = prompt,
        nPredict = maxTokens.coerceAtLeast(1),
        temperature = temperature
            .finiteOr(LlamaCppRequest.DEFAULT_TEMPERATURE)
            .coerceIn(0f, LlamaCppRequest.MAX_TEMPERATURE),
        topK = topK.coerceIn(1, LlamaCppRequest.MAX_TOP_K),
        topP = topP.finiteOr(LlamaCppRequest.DEFAULT_TOP_P).coerceIn(0f, 1f),
        seed = seed,
        stopSequences = stopSequences.filter { it.isNotEmpty() }.distinct(),
        applyChatTemplate = applyChatTemplate,
        chatMessages = chatMessages.toList(),
    )
}

private fun Float.finiteOr(fallback: Float): Float = if (isFinite()) this else fallback
