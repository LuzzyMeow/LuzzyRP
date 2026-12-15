package me.rerere.ai.local.llamacpp

import kotlinx.coroutines.flow.Flow

/**
 * 本地 llama.cpp 推理的项目内部契约。
 *
 * 语义与远端 Provider 的流式一致：返回的 Flow 只在收集时开始生成，收集协程被取消即等价于取消本次生成，
 * 实现必须在取消时通知 native 侧（见 [JniLlamaCppEngine]）。事件顺序固定：
 * 若干 [LlamaCppEvent.Token] 之后，恰好一个终止事件（[LlamaCppEvent.Finished] 或 [LlamaCppEvent.Failed]）。
 */
interface LlamaCppEngine {
    fun generate(request: LlamaCppRequest): Flow<LlamaCppEvent>

    /** Returns one L2-normalized embedding. Implementations must use the model's resolved pooling metadata. */
    suspend fun embed(request: LlamaCppEmbeddingRequest): LlamaCppEmbeddingResult =
        throw LlamaCppError.Unavailable("llama.cpp native embeddings are disabled")
}

data class LlamaCppEmbeddingRequest(
    val modelPath: String,
    val text: String,
)

enum class LlamaCppPoolingType(val nativeCode: Int) {
    UNSPECIFIED(-1),
    NONE(0),
    MEAN(1),
    CLS(2),
    LAST(3),
    RANK(4),
    ;

    companion object {
        fun fromNativeCode(code: Int): LlamaCppPoolingType? = entries.firstOrNull { it.nativeCode == code }
    }
}

data class LlamaCppEmbeddingResult(
    val vector: FloatArray,
    val dimension: Int,
    val poolingType: LlamaCppPoolingType,
    val normalized: Boolean = true,
)

sealed interface LlamaCppEvent {
    /** 一个增量文本片段，顺序即生成顺序。 */
    data class Token(val text: String) : LlamaCppEvent

    /** 正常结束；之后不会再有任何事件。 */
    data class Finished(
        val reason: FinishReason,
        val generatedTokens: Int,
    ) : LlamaCppEvent

    /** 失败终止；之后不会再有任何事件。 */
    data class Failed(val error: LlamaCppError) : LlamaCppEvent
}

/** 正常结束的原因；取消不走这里，取消由收集协程的 CancellationException 表达。 */
enum class FinishReason {
    /** 模型输出了 EOS，生成自然结束。 */
    END_OF_TEXT,

    /** 达到请求里的 maxTokens 上限。 */
    MAX_TOKENS,

    /** 命中请求里给出的停止序列。 */
    STOP_SEQUENCE,
}
