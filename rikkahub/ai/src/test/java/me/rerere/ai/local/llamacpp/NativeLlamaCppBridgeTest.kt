package me.rerere.ai.local.llamacpp

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeLlamaCppBridgeTest {
    @Test
    fun nativeErrorCodesMapToExistingErrorTypes() {
        listOf(1, 4, 5).forEach { code ->
            val error = nativeFailure(code, "load error $code").toLlamaCppError()
            assertTrue(error is LlamaCppError.ModelLoad)
            assertEquals("load error $code", error.message)
        }
        assertTrue(nativeFailure(2, "overflow").toLlamaCppError() is LlamaCppError.ContextOverflow)
        assertTrue(nativeFailure(6, "invalid").toLlamaCppError() is LlamaCppError.InvalidRequest)
        assertTrue(nativeFailure(999, "unknown").toLlamaCppError() is LlamaCppError.Backend)
    }

    @Test
    fun cancellationFlagIsIdempotentAndRejectsFurtherTokens() = runBlocking {
        var cancelled = 0
        val stream = NativeLlamaCppStream { cancelled++ }
        stream.cancel()
        stream.cancel()
        assertEquals(1, cancelled)
        assertFalse(stream.onToken("late".encodeToByteArray()))
    }

    @Test
    fun cancellationWakesSuspendedReader() = runBlocking {
        val stream = NativeLlamaCppStream {}
        val waiting = async { stream.nextToken() }
        yield()
        stream.cancel()
        try {
            waiting.await()
            throw AssertionError("Expected cancellation")
        } catch (_: CancellationException) {
            assertFalse(stream.onToken("late".encodeToByteArray()))
        }
    }

    @Test
    fun cancellationUnblocksProducerWithFullQueue() = runBlocking {
        val stream = NativeLlamaCppStream {}
        repeat(8) { assertTrue(stream.onToken("token".encodeToByteArray())) }
        val started = CompletableDeferred<Unit>()
        val producer = async(Dispatchers.IO) {
            started.complete(Unit)
            stream.onToken("blocked token".encodeToByteArray())
        }
        started.await()
        stream.cancel()
        assertFalse(withTimeout(5_000) { producer.await() })
    }

    @Test
    fun callbackRetainsTokenOrderAndFinishCount() = runBlocking {
        val stream = NativeLlamaCppStream {}
        assertTrue(stream.onToken("猫😀".encodeToByteArray()))
        stream.onFinished(1, 2, 0, "")
        stream.end()
        assertEquals("猫😀", stream.nextToken())
        assertNull(stream.nextToken())
        assertEquals(LlamaCppNativeFinish(1, 2), stream.finish())
    }

    @Test
    fun errorCallbackMapsItsCodeAndMessage() = runBlocking {
        val stream = NativeLlamaCppStream {}
        stream.onFinished(4, 0, 5, "context allocation failed")
        stream.end()
        try {
            stream.finish()
            throw AssertionError("Expected native failure")
        } catch (error: LlamaCppNativeException) {
            assertEquals(LlamaCppNativeErrorCode.CONTEXT_CREATE, error.errorCode)
            assertTrue(error.toLlamaCppError() is LlamaCppError.ModelLoad)
        }
    }

    @Test
    fun cancelledCallbackUsesCancellationFinishCode() = runBlocking {
        val stream = NativeLlamaCppStream {}
        stream.onFinished(3, 0, 0, "")
        stream.end()
        assertEquals(LlamaCppNativeFinishCode.CANCELLED.code, stream.finish().code)
    }

    @Test
    fun preformattedPromptCanDisableChatTemplate() {
        assertFalse(LlamaCppRequest("/m.gguf", "formatted", applyChatTemplate = false).toNativeParams().applyChatTemplate)
        assertTrue(LlamaCppRequest("/m.gguf", "hi").toNativeParams().applyChatTemplate)
    }
}
