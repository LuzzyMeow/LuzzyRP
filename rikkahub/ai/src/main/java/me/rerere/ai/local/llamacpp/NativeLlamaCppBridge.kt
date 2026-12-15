package me.rerere.ai.local.llamacpp

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

internal object NativeLlamaCppBridge : LlamaCppBridge {
    private const val CONTEXT_SIZE = 4096
    private val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
    private val workers = CoroutineScope(Dispatchers.IO)
    private val sessions = ConcurrentHashMap<Long, NativeLlamaCppStream>()

    override suspend fun open(params: LlamaCppNativeParams): Long {
        var handle = 0L
        try {
            // Keep the result outside withContext so prompt coroutine cancellation cannot lose a loaded handle.
            withContext(Dispatchers.IO) {
                handle = LlamaCppNative.nativeLoadModel(params.modelPath.encodeToByteArray(), CONTEXT_SIZE, threads, 0)
            }
            val id = handle
            val stream = NativeLlamaCppStream { LlamaCppNative.nativeCancel(id) }
            sessions[id] = stream
            workers.launch {
                try {
                    LlamaCppNative.nativeGenerate(
                        id, params.prompt.encodeToByteArray(), params.applyChatTemplate,
                        params.nPredict, params.temperature, params.topK, params.topP, params.seed,
                        params.stopSequences.map { it.encodeToByteArray() }.toTypedArray(), stream,
                        params.chatMessages.map { it.role.encodeToByteArray() }.toTypedArray(),
                        params.chatMessages.map { it.content.encodeToByteArray() }.toTypedArray(),
                    )
                } catch (error: Throwable) {
                    stream.fail(error)
                } finally {
                    try {
                        LlamaCppNative.nativeFreeModel(id)
                    } finally {
                        stream.end()
                    }
                }
            }
            return id
        } catch (error: Throwable) {
            if (handle != 0L) {
                sessions.remove(handle)
                withContext(NonCancellable + Dispatchers.IO) { LlamaCppNative.nativeFreeModel(handle) }
            }
            throw error
        }
    }

    override suspend fun embed(params: LlamaCppEmbeddingParams): LlamaCppNativeEmbedding =
        withContext(Dispatchers.IO) {
            val result = LlamaCppNative.nativeEmbed(
                params.modelPath.encodeToByteArray(),
                params.text.encodeToByteArray(),
                params.nCtx,
                params.nThreads,
            )
            LlamaCppNativeEmbedding(result.vector, result.dimension, result.poolingType)
        }

    override suspend fun nextToken(handle: Long): String? = session(handle).nextToken()

    override suspend fun finish(handle: Long): LlamaCppNativeFinish = session(handle).finish()

    override fun cancel(handle: Long) {
        sessions[handle]?.cancel()
    }

    override fun close(handle: Long) {
        sessions.remove(handle)?.cancel()
    }

    private fun session(handle: Long) = sessions[handle] ?: throw LlamaCppError.Protocol("unknown JNI handle")
}

internal class NativeLlamaCppStream(private val cancelNative: () -> Unit) : LlamaCppNative.Callback {
    private val cancelled = AtomicBoolean(false)
    private val tokens = Channel<String>(capacity = 8)
    private val terminal = CompletableDeferred<Result<LlamaCppNativeFinish>>()

    override fun onToken(utf8: ByteArray): Boolean =
        !cancelled.get() && tokens.trySendBlocking(utf8.decodeToString()).isSuccess

    override fun onFinished(reason: Int, generatedTokens: Int, errorCode: Int, message: String?) {
        if (reason == LlamaCppNativeFinishCode.ERROR.code) {
            fail(nativeFailure(errorCode, message))
        } else {
            terminal.complete(Result.success(LlamaCppNativeFinish(reason, generatedTokens)))
        }
    }

    fun fail(error: Throwable) {
        terminal.complete(Result.failure(error))
    }

    fun end() {
        fail(LlamaCppError.Protocol("JNI generation returned without a finish callback"))
        tokens.close()
    }

    fun cancel() {
        if (cancelled.compareAndSet(false, true)) {
            try {
                cancelNative()
            } finally {
                // Wake the native worker even when it's blocked delivering a token to a slow collector.
                tokens.cancel()
            }
        }
    }

    suspend fun nextToken(): String? = tokens.receiveCatching().let { result ->
        result.exceptionOrNull()?.let { throw it }
        result.getOrNull()
    }

    suspend fun finish(): LlamaCppNativeFinish = terminal.await().getOrThrow()
}
