package me.rerere.ai.local.llamacpp

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * 契约编排：装配参数 → open → 逐 token 输出 → 结束/失败映射；取消或提前结束都在 finally 通知 native 侧。
 */
class JniLlamaCppEngine(
    private val bridge: LlamaCppBridge = NativeLlamaCppBridge,
) : LlamaCppEngine {
    override suspend fun embed(request: LlamaCppEmbeddingRequest): LlamaCppEmbeddingResult {
        val modelPath = request.modelPath.trim()
        if (modelPath.isEmpty()) throw LlamaCppError.InvalidRequest("modelPath must not be blank")
        if (request.text.isEmpty()) throw LlamaCppError.InvalidRequest("embedding text must not be empty")
        val native = try {
            bridge.embed(LlamaCppEmbeddingParams(modelPath = modelPath, text = request.text))
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Throwable) {
            throw error.toLlamaCppError()
        }
        val pooling = LlamaCppPoolingType.fromNativeCode(native.poolingType)
            ?: throw LlamaCppError.Backend("Unknown llama.cpp pooling type: ${native.poolingType}")
        if (pooling == LlamaCppPoolingType.NONE) {
            throw LlamaCppError.InvalidRequest("Embedding model metadata resolved pooling type NONE")
        }
        if (native.dimension <= 0 || native.vector.size != native.dimension) {
            throw LlamaCppError.Backend("Embedding dimension mismatch: ${native.dimension} / ${native.vector.size}")
        }
        val norm = kotlin.math.sqrt(native.vector.fold(0.0) { sum, value -> sum + value.toDouble() * value })
        if (!norm.isFinite() || norm <= 0.0) throw LlamaCppError.Backend("Embedding vector has no finite norm")
        val vector = FloatArray(native.dimension) { index -> (native.vector[index] / norm).toFloat() }
        return LlamaCppEmbeddingResult(vector, native.dimension, pooling)
    }

    override fun generate(request: LlamaCppRequest): Flow<LlamaCppEvent> = flow {
        val params = try {
            request.toNativeParams()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Throwable) {
            emit(LlamaCppEvent.Failed(error.toLlamaCppError()))
            return@flow
        }

        val handle = try {
            bridge.open(params)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Throwable) {
            emit(LlamaCppEvent.Failed(error.toLlamaCppError()))
            return@flow
        }

        // 从这里开始一定拿得到句柄：无论正常结束、失败还是收集方取消，都必须 cancel + close。
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val token = try {
                    bridge.nextToken(handle)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Throwable) {
                    emit(LlamaCppEvent.Failed(error.toLlamaCppError()))
                    return@flow
                }
                if (token == null) break
                emit(LlamaCppEvent.Token(token))
            }

            val finish = try {
                bridge.finish(handle)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                emit(LlamaCppEvent.Failed(error.toLlamaCppError()))
                return@flow
            }
            when (LlamaCppNativeFinishCode.fromCode(finish.code)) {
                LlamaCppNativeFinishCode.END_OF_TEXT -> emit(LlamaCppEvent.Finished(FinishReason.END_OF_TEXT, finish.generatedTokens))
                LlamaCppNativeFinishCode.MAX_TOKENS -> emit(LlamaCppEvent.Finished(FinishReason.MAX_TOKENS, finish.generatedTokens))
                LlamaCppNativeFinishCode.STOP_SEQUENCE -> emit(LlamaCppEvent.Finished(FinishReason.STOP_SEQUENCE, finish.generatedTokens))
                LlamaCppNativeFinishCode.CANCELLED -> throw CancellationException("llama.cpp generation cancelled")
                LlamaCppNativeFinishCode.ERROR -> emit(LlamaCppEvent.Failed(LlamaCppError.Protocol("native finish error without details")))
                null -> emit(LlamaCppEvent.Failed(LlamaCppError.Protocol("unknown native finish code: ${finish.code}")))
            }
        } finally {
            bridge.cancel(handle)
            bridge.close(handle)
        }
    }
}
