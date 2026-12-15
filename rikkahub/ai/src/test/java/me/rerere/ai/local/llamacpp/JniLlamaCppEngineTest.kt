package me.rerere.ai.local.llamacpp

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertArrayEquals
import org.junit.Test

/**
 * 用 fake 桥在 JVM 上验证 Kotlin 侧契约：请求参数装配、token 顺序、结束原因、错误映射与取消通知。
 * 不加载 libllamacpp_jni，也不依赖 llama.cpp 源码。
 */
class JniLlamaCppEngineTest {
    @Test
    fun embeddingIsL2NormalizedAndReportsDimensionAndPooling() = runBlocking {
        val bridge = FakeLlamaCppBridge().apply {
            embedding = LlamaCppNativeEmbedding(floatArrayOf(3f, 4f), 2, LlamaCppPoolingType.MEAN.nativeCode)
        }
        val result = JniLlamaCppEngine(bridge).embed(LlamaCppEmbeddingRequest(" /m.gguf ", "中文"))
        assertEquals(2, result.dimension)
        assertEquals(LlamaCppPoolingType.MEAN, result.poolingType)
        assertTrue(result.normalized)
        assertArrayEquals(floatArrayOf(0.6f, 0.8f), result.vector, 1e-6f)
    }

    @Test
    fun embeddingRejectsNonePoolingAndMapsNativeErrors() = runBlocking {
        val none = FakeLlamaCppBridge().apply {
            embedding = LlamaCppNativeEmbedding(floatArrayOf(1f), 1, LlamaCppPoolingType.NONE.nativeCode)
        }
        val noneError = runCatching { JniLlamaCppEngine(none).embed(LlamaCppEmbeddingRequest("/m.gguf", "x")) }.exceptionOrNull()
        assertTrue(noneError is LlamaCppError.InvalidRequest)

        val missing = FakeLlamaCppBridge().apply {
            embeddingFailure = LlamaCppNativeException(LlamaCppNativeErrorCode.MODEL_NOT_FOUND, "missing")
        }
        val missingError = runCatching { JniLlamaCppEngine(missing).embed(LlamaCppEmbeddingRequest("/missing.gguf", "x")) }.exceptionOrNull()
        assertTrue(missingError is LlamaCppError.ModelLoad)
    }

    @Test
    fun embeddingRejectsBlankModelAndTextBeforeNative() = runBlocking {
        val bridge = FakeLlamaCppBridge()
        assertTrue(runCatching { JniLlamaCppEngine(bridge).embed(LlamaCppEmbeddingRequest(" ", "x")) }.exceptionOrNull() is LlamaCppError.InvalidRequest)
        assertTrue(runCatching { JniLlamaCppEngine(bridge).embed(LlamaCppEmbeddingRequest("/m.gguf", "")) }.exceptionOrNull() is LlamaCppError.InvalidRequest)
        assertEquals(0, bridge.embeddingCalls)
    }

    @Test
    fun requestParamsAreClampedAndNormalized() = runBlocking {
        val bridge = FakeLlamaCppBridge(tokens = emptyList())
        val engine = JniLlamaCppEngine(bridge)
        val request = LlamaCppRequest(
            modelPath = "  /models/qwen.gguf ",
            prompt = "hi  there\n",
            maxTokens = 0,
            temperature = 9f,
            topK = 999,
            topP = 1.4f,
            seed = 42,
            stopSequences = listOf("", "</s>", "</s>", "END"),
        )

        engine.generate(request).toList()

        val params = bridge.openedWith!!
        assertEquals("/models/qwen.gguf", params.modelPath)
        assertEquals("提示词原样传入", "hi  there\n", params.prompt)
        assertEquals("maxTokens 至少为 1", 1, params.nPredict)
        assertEquals("temperature 夹到 2", 2f, params.temperature, 1e-6f)
        assertEquals("topK 夹到 256", 256, params.topK)
        assertEquals("topP 夹到 1", 1f, params.topP, 1e-6f)
        assertEquals(42, params.seed)
        assertEquals("空/重复停止序列被丢弃", listOf("</s>", "END"), params.stopSequences)
    }

    @Test
    fun nonFiniteSamplingFallsBackToDefaults() = runBlocking {
        val bridge = FakeLlamaCppBridge(tokens = emptyList())
        JniLlamaCppEngine(bridge).generate(
            LlamaCppRequest("/m.gguf", "p", temperature = Float.NaN, topP = Float.POSITIVE_INFINITY),
        ).toList()

        val params = bridge.openedWith!!
        assertEquals(LlamaCppRequest.DEFAULT_TEMPERATURE, params.temperature, 1e-6f)
        assertEquals(LlamaCppRequest.DEFAULT_TOP_P, params.topP, 1e-6f)
    }

    @Test
    fun blankModelPathFailsAsInvalidRequestWithoutOpeningNative() = runBlocking {
        val bridge = FakeLlamaCppBridge()
        val events = JniLlamaCppEngine(bridge).generate(LlamaCppRequest("   ", "p")).toList()

        assertEquals(1, events.size)
        val failed = events.single() as LlamaCppEvent.Failed
        assertTrue(failed.error is LlamaCppError.InvalidRequest)
        assertNull("请求不合法时不得打开 native 句柄", bridge.openedWith)
        assertEquals(0, bridge.cancelCount)
        assertEquals(0, bridge.closeCount)
    }

    @Test
    fun tokensAreEmittedInGenerationOrderThenFinish() = runBlocking {
        val bridge = FakeLlamaCppBridge(tokens = listOf("Hel", "lo", " world"), generatedTokens = 3)
        val events = JniLlamaCppEngine(bridge).generate(LlamaCppRequest("/m.gguf", "p")).toList()

        assertEquals(
            listOf(
                LlamaCppEvent.Token("Hel"),
                LlamaCppEvent.Token("lo"),
                LlamaCppEvent.Token(" world"),
                LlamaCppEvent.Finished(FinishReason.END_OF_TEXT, 3),
            ),
            events,
        )
        assertEquals("正常结束也要 cancel + close 句柄", 1, bridge.cancelCount)
        assertEquals(1, bridge.closeCount)
    }

    @Test
    fun finishReasonsAreMappedFromNativeCodes() = runBlocking {
        val expected = mapOf(
            LlamaCppNativeFinishCode.END_OF_TEXT.code to FinishReason.END_OF_TEXT,
            LlamaCppNativeFinishCode.MAX_TOKENS.code to FinishReason.MAX_TOKENS,
            LlamaCppNativeFinishCode.STOP_SEQUENCE.code to FinishReason.STOP_SEQUENCE,
        )
        expected.forEach { (code, reason) ->
            val bridge = FakeLlamaCppBridge(tokens = listOf("x"), finishCode = code, generatedTokens = 1)
            val events = JniLlamaCppEngine(bridge).generate(LlamaCppRequest("/m.gguf", "p")).toList()

            assertEquals(LlamaCppEvent.Finished(reason, 1), events.last())
            assertEquals("只能有一个终止事件", 1, events.count { it is LlamaCppEvent.Finished })
        }
    }

    @Test
    fun unknownFinishCodeFailsAsProtocol() = runBlocking {
        val bridge = FakeLlamaCppBridge(tokens = listOf("x"), finishCode = 99)
        val events = JniLlamaCppEngine(bridge).generate(LlamaCppRequest("/m.gguf", "p")).toList()

        assertEquals(2, events.size)
        val failed = events.last() as LlamaCppEvent.Failed
        assertTrue(failed.error is LlamaCppError.Protocol)
        assertTrue(failed.error.message!!.contains("99"))
        assertFalse("未知结束码不得再报 Finished", events.any { it is LlamaCppEvent.Finished })
    }

    @Test
    fun openFailureMapsToModelLoad() = runBlocking {
        val failure = LlamaCppNativeException(LlamaCppNativeErrorCode.MODEL_LOAD, "gguf broken")
        val bridge = FakeLlamaCppBridge().apply { openFailure = failure }
        val events = JniLlamaCppEngine(bridge).generate(LlamaCppRequest("/m.gguf", "p")).toList()

        val failed = events.single() as LlamaCppEvent.Failed
        assertTrue(failed.error is LlamaCppError.ModelLoad)
        assertEquals(failure, failed.error.cause)
        assertEquals("open 失败时没有句柄可关", 0, bridge.closeCount)
    }

    @Test
    fun tokenFailuresAreMappedToContractErrors() = runBlocking {
        val cases = listOf(
            LlamaCppNativeException(LlamaCppNativeErrorCode.CONTEXT_OVERFLOW, "prompt too long")
                to LlamaCppError.ContextOverflow::class.java,
            LlamaCppNativeException(LlamaCppNativeErrorCode.BACKEND, "ggml abort")
                to LlamaCppError.Backend::class.java,
            java.io.IOException("native read failed")
                to LlamaCppError.Backend::class.java,
        )
        cases.forEach { (failure, expected) ->
            val bridge = FakeLlamaCppBridge(tokens = emptyList()).apply { tokenFailure = failure }
            val events = JniLlamaCppEngine(bridge).generate(LlamaCppRequest("/m.gguf", "p")).toList()

            val failed = events.single() as LlamaCppEvent.Failed
            assertTrue(
                "期望 $expected，实际 ${failed.error::class.java}",
                expected.isInstance(failed.error),
            )
            assertEquals(failure, failed.error.cause)
            assertEquals("失败路径也必须释放句柄", 1, bridge.closeCount)
        }
    }

    @Test
    fun cancellationStopsStreamingAndNotifiesNativeSide() = runBlocking {
        val bridge = FakeLlamaCppBridge(tokens = listOf("one", "two", "three"), blockAfterToken = 1)
        val engine = JniLlamaCppEngine(bridge)
        val received = mutableListOf<String>()

        // LAZY 无关：先起收集协程，等 fake 停在第二个 token 上，再取消，时序完全确定。
        val job = launch {
            engine.generate(LlamaCppRequest("/m.gguf", "p")).collect { event ->
                if (event is LlamaCppEvent.Token) received += event.text
            }
        }
        bridge.reachedBlock.await()
        job.cancelAndJoin()

        assertTrue(job.isCancelled)
        assertEquals("取消后不再有新 token", listOf("one"), received)
        assertEquals("取消必须通知 native 侧", 1, bridge.cancelCount)
        assertEquals(1, bridge.closeCount)
    }

    @Test
    fun earlyCollectorStopCancelsNativeSide() = runBlocking {
        val bridge = FakeLlamaCppBridge(tokens = listOf("a", "b", "c", "d"))
        val events = JniLlamaCppEngine(bridge).generate(LlamaCppRequest("/m.gguf", "p")).take(2).toList()

        assertEquals(listOf(LlamaCppEvent.Token("a"), LlamaCppEvent.Token("b")), events)
        assertEquals("只消费到第二个 token", listOf("a", "b"), bridge.emittedTokens)
        assertEquals("提前停止必须通知 native 侧", 1, bridge.cancelCount)
        assertEquals(1, bridge.closeCount)
    }

    @Test
    fun defaultBridgeReportsUnavailableWithoutTouchingJni() = runBlocking {
        val events = JniLlamaCppEngine().generate(LlamaCppRequest("/m.gguf", "p")).toList()

        val failed = events.single() as LlamaCppEvent.Failed
        assertTrue(failed.error is LlamaCppError.Unavailable)
    }
}

/**
 * 假后端：按脚本吐 token、按脚本给出结束码/错误，并记录 native 侧被调用的 cancel/close。
 * [blockAfterToken] >= 0 时，在第 N 个 token 之后挂起，只可能被取消唤醒 —— 用于确定性取消测试。
 */
private class FakeLlamaCppBridge(
    private val tokens: List<String> = listOf("a", "b", "c"),
    private val finishCode: Int = LlamaCppNativeFinishCode.END_OF_TEXT.code,
    private val generatedTokens: Int = tokens.size,
    private val blockAfterToken: Int = -1,
) : LlamaCppBridge {
    var embedding: LlamaCppNativeEmbedding? = null
    var embeddingFailure: Throwable? = null
    var embeddingCalls = 0
    var openedWith: LlamaCppNativeParams? = null
    var openFailure: Throwable? = null
    var tokenFailure: Throwable? = null
    var cancelCount = 0
        private set
    var closeCount = 0
        private set
    val emittedTokens = mutableListOf<String>()
    val reachedBlock = CompletableDeferred<Unit>()
    private val release = CompletableDeferred<Unit>()
    private var index = 0

    override suspend fun open(params: LlamaCppNativeParams): Long {
        openFailure?.let { throw it }
        openedWith = params
        return HANDLE
    }

    override suspend fun embed(params: LlamaCppEmbeddingParams): LlamaCppNativeEmbedding {
        embeddingCalls++
        embeddingFailure?.let { throw it }
        return embedding ?: LlamaCppNativeEmbedding(floatArrayOf(1f), 1, LlamaCppPoolingType.MEAN.nativeCode)
    }

    override suspend fun nextToken(handle: Long): String? {
        tokenFailure?.let { throw it }
        if (blockAfterToken >= 0 && index == blockAfterToken) {
            reachedBlock.complete(Unit)
            release.await()
        }
        if (index >= tokens.size) return null
        return tokens[index++].also { emittedTokens += it }
    }

    override suspend fun finish(handle: Long): LlamaCppNativeFinish =
        LlamaCppNativeFinish(finishCode, generatedTokens)

    override fun cancel(handle: Long) {
        cancelCount += 1
    }

    override fun close(handle: Long) {
        closeCount += 1
    }

    companion object {
        const val HANDLE = 7L
    }
}
