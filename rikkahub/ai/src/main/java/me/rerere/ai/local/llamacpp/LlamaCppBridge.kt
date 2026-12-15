package me.rerere.ai.local.llamacpp

/**
 * JNI 边界。测试可以注入 fake 调用相同的流式编排。
 *
 * 线程与取消约定：
 * - open/nextToken/finish 是挂起函数，收集协程取消时应在挂起点抛 CancellationException；
 * - cancel 幂等且可跨线程调用，让阻塞中的读取尽快返回（真实实现里对应 native 的 abort/取消）；
 * - close 幂等，由 finally 调用以释放 native 句柄。
 */
interface LlamaCppBridge {
    suspend fun open(params: LlamaCppNativeParams): Long

    /** Compute one pooled embedding without changing the chat-generation session contract. */
    suspend fun embed(params: LlamaCppEmbeddingParams): LlamaCppNativeEmbedding = unavailableEmbedding()

    /** 下一个增量文本；null 表示生成结束，随后由 [finish] 给出结束码。 */
    suspend fun nextToken(handle: Long): String?

    suspend fun finish(handle: Long): LlamaCppNativeFinish

    fun cancel(handle: Long)

    fun close(handle: Long)

    private suspend fun unavailableEmbedding(): Nothing =
        throw LlamaCppError.Unavailable("llama.cpp native embeddings are disabled")
}

data class LlamaCppEmbeddingParams(
    val modelPath: String,
    val text: String,
    val nCtx: Int = 2048,
    val nThreads: Int = 4,
)

data class LlamaCppNativeEmbedding(
    val vector: FloatArray,
    val dimension: Int,
    val poolingType: Int,
)

/** native 侧正常结束的原始码 + 计数，由 Kotlin 侧映射成 [FinishReason]。 */
data class LlamaCppNativeFinish(val code: Int, val generatedTokens: Int)

/** native 结束码契约。 */
enum class LlamaCppNativeFinishCode(val code: Int) {
    END_OF_TEXT(0),
    MAX_TOKENS(1),
    STOP_SEQUENCE(2),
    CANCELLED(3),
    ERROR(4),
    ;

    companion object {
        fun fromCode(code: Int): LlamaCppNativeFinishCode? = entries.firstOrNull { it.code == code }
    }
}

/** 显式禁用本地推理时使用的桥。 */
object UnavailableLlamaCppBridge : LlamaCppBridge {
    override suspend fun open(params: LlamaCppNativeParams): Long = unavailable()

    override suspend fun embed(params: LlamaCppEmbeddingParams): LlamaCppNativeEmbedding = unavailable()

    override suspend fun nextToken(handle: Long): String? = unavailable()

    override suspend fun finish(handle: Long): LlamaCppNativeFinish = unavailable()

    override fun cancel(handle: Long) {}

    override fun close(handle: Long) {}

    private fun unavailable(): Nothing =
        throw LlamaCppError.Unavailable("llama.cpp native generation is disabled")
}
