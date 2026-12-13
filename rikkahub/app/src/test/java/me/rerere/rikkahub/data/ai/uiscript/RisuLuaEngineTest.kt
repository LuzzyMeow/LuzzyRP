package me.rerere.rikkahub.data.ai.uiscript

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RisuLuaEngineTest {

    private class MemoryHost : RisuLuaHost {
        val vars = mutableMapOf<String, String>()
        val alerts = mutableListOf<Pair<String, String>>()
        var displayReloads = 0
        var chatReloads = 0

        override fun getChatVar(triggerId: String, key: String): String? = vars[key]

        override fun setChatVar(triggerId: String, key: String, value: String) {
            vars[key] = value
        }

        override fun getChatRow(triggerId: String, index: Int): RisuLuaChatRow? = when (index) {
            0 -> RisuLuaChatRow("user", "hello")
            1 -> RisuLuaChatRow("char", "hi")
            else -> null
        }

        override fun getChatLength(triggerId: String): Int = 2

        override fun reloadDisplay(triggerId: String) {
            displayReloads++
        }

        override fun reloadChat(triggerId: String, index: Int) {
            chatReloads++
        }

        override fun alert(kind: String, message: String): Boolean {
            alerts += kind to message
            return kind == "confirm"
        }

        @Volatile
        var llmDelayMs = 0L

        override suspend fun requestLlm(triggerId: String, prompt: String): String {
            if (llmDelayMs > 0) kotlinx.coroutines.delay(llmDelayMs)
            return "llm:" + prompt
        }
    }

    private fun <T> withEngine(block: (RisuLuaEngine, MemoryHost) -> T): T {
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val host = MemoryHost()
        val engine = RisuLuaEngine(scope, host)
        try {
            assertNull("lua natives failed to load: " + engine.lastError, engine.lastError)
            return block(engine, host)
        } finally {
            engine.close()
            scope.cancel()
        }
    }

    @Test
    fun startAndEditListener() = withEngine { engine, host ->
        runBlocking {
            engine.load(
                """
                function onStart(id)
                    setChatVar(id, "k", "v")
                    reloadDisplay(id)
                end
                listenEdit("editDisplay", function(id, data) return "<b>" .. data .. "</b>" end)
                """.trimIndent()
            )
            assertNull(engine.lastError)
            engine.start("chat-1")
            assertEquals("v", host.vars["k"])
            assertEquals(1, host.displayReloads)
            assertEquals("<b>hi</b>", engine.runEdit("editDisplay", "chat-1", "hi", 0))
            assertEquals("plain", engine.runEdit("editInput", "chat-1", "plain", 0))
        }
    }

    @Test
    fun listenerReceivesMetaIndex() = withEngine { engine, _ ->
        runBlocking {
            engine.load(
                """
                listenEdit("editDisplay", function(id, data, meta)
                    if type(meta) == "table" and meta.index ~= nil then
                        return data .. ":" .. tostring(meta.index)
                    end
                    return data .. ":none"
                end)
                """.trimIndent()
            )
            assertEquals("x:3", engine.runEdit("editDisplay", "c", "x", 3))
            assertEquals("x:none", engine.runEdit("editDisplay", "c", "x", null))
        }
    }

    @Test
    fun hostChatAccess() = withEngine { engine, _ ->
        runBlocking {
            engine.load(
                """
                listenEdit("editDisplay", function(id, data)
                    local length = getChatLength(id)
                    local row = getChat(id, length - 1)
                    return data .. "|" .. tostring(length) .. "|" .. tostring(row.role) .. "|" .. tostring(row.data)
                end)
                """.trimIndent()
            )
            assertEquals("x|2|char|hi", engine.runEdit("editDisplay", "c", "x", 1))
        }
    }

    @Test
    fun listenersChainAndNilKeepsValue() = withEngine { engine, _ ->
        runBlocking {
            engine.load(
                """
                listenEdit("editDisplay", function(id, data) return data .. "-a" end)
                listenEdit("editDisplay", function(id, data) return nil end)
                listenEdit("editDisplay", function(id, data) return data .. "-c" end)
                """.trimIndent()
            )
            assertEquals("x-a-c", engine.runEdit("editDisplay", "c", "x", 0))
        }
    }

    @Test
    fun jsonRoundTrip() = withEngine { engine, host ->
        runBlocking {
            engine.load(
                """
                function onStart(id)
                    local t = json.decode('{"a":1,"b":"x","list":[1,2,3]}')
                    setChatVar(id, "ok", tostring(t.a == 1 and t.b == "x" and #t.list == 3 and t.list[2] == 2))
                    setChatVar(id, "encoded", json.encode(t))
                    local nested = json.decode(json.encode({k = {v = "q"}, arr = {"p"}}))
                    setChatVar(id, "nested", tostring(nested.k.v == "q" and #nested.arr == 1 and nested.arr[1] == "p"))
                end
                """.trimIndent()
            )
            assertNull(engine.lastError)
            engine.start("chat-1")
            assertEquals("true", host.vars["ok"])
            assertEquals("""{"a":1,"b":"x","list":[1,2,3]}""", host.vars["encoded"])
            assertEquals("true", host.vars["nested"])
        }
    }

    // 卡片惯用 onButtonClick = async(function(id, code) ... end)，async 的返回值必须能被直接调用
    @Test
    fun asyncWrappedLifecycleIsCallable() = withEngine { engine, host ->
        runBlocking {
            engine.load(
                """
                onButtonClick = async(function(id, code) setChatVar(id, "clicked", code) end)
                listenEdit("editDisplay", function(id, data) return data end)
                """.trimIndent()
            )
            assertNull(engine.lastError)
            engine.runButtonClick("chat-1", "vigil_lang_kr")
            assertEquals("vigil_lang_kr", host.vars["clicked"])
        }
    }

    @Test
    fun asyncFormStillSupportsAwait() = withEngine { engine, host ->
        runBlocking {
            engine.load(
                """
                function onStart(id)
                    local reply = async(function() return axLLM(id, "hi"):await() end):await()
                    setChatVar(id, "reply", reply)
                end
                """.trimIndent()
            )
            assertNull(engine.lastError)
            engine.start("chat-1")
            assertEquals("llm:hi", host.vars["reply"])
        }
    }

    @Test
    fun syntaxErrorIsCaptured() = withEngine { engine, _ ->
        runBlocking {
            engine.load("function onStart( end")
            assertNotNull(engine.lastError)
            engine.load("function onStart() end")
            assertNull(engine.lastError)
        }
    }

    @Test
    fun awaitSuspendingHostCalls() = withEngine { engine, host ->
        runBlocking {
            engine.load(
                """
                function onStart(id)
                    local ok = alertConfirm(id, "sure?"):await()
                    setChatVar(id, "confirm", tostring(ok))
                    local reply = axLLM(id, "hi"):await()
                    setChatVar(id, "llm", reply)
                end
                """.trimIndent()
            )
            assertNull(engine.lastError)
            engine.start("chat-1")
            assertEquals("true", host.vars["confirm"])
            assertEquals("llm:hi", host.vars["llm"])
            assertTrue(host.alerts.contains("confirm" to "sure?"))
        }
    }

    @Test
    fun lifecycleAndButtonClick() = withEngine { engine, host ->
        runBlocking {
            engine.load(
                """
                function onButtonClick(id, code) setChatVar(id, "clicked", code) end
                """.trimIndent()
            )
            engine.runButtonClick("chat-1", "btn-1")
            assertEquals("btn-1", host.vars["clicked"])
        }
    }

    @Test
    fun sparseLuaTableEncodesAsArray() = withEngine { engine, host ->
        runBlocking {
            engine.load(
                """
                function onStart(id)
                    setChatVar(id, "sparse", json.encode({ [1] = "a", [3] = "c" }))
                    setChatVar(id, "dense", json.encode({ [1] = "a", [2] = "b" }))
                    setChatVar(id, "map", json.encode({ x = 1 }))
                end
                """.trimIndent()
            )
            assertNull(engine.lastError)
            engine.start("chat-1")
            assertEquals("[\"a\",null,\"c\"]", host.vars["sparse"])
            assertEquals("[\"a\",\"b\"]", host.vars["dense"])
            assertEquals("{\"x\":1}", host.vars["map"])
        }
    }

    @Test
    fun asyncReturnsRealThenable() = withEngine { engine, host ->
        runBlocking {
            engine.load(
                """
                function onStart(id)
                    local nested = async(function() return axLLM(id, "nested"):await() end):await()
                    setChatVar(id, "nested", tostring(nested))
                    local plain = async(function() return "plain" end):await()
                    setChatVar(id, "plain", tostring(plain))
                end
                """.trimIndent()
            )
            assertNull(engine.lastError)
            engine.start("chat-1")
            assertEquals("llm:nested", host.vars["nested"])
            assertEquals("plain", host.vars["plain"])
        }
    }

    @Test
    fun awaitsDuringNetworkCallDoNotCorruptEngine() = withEngine { engine, host ->
        host.llmDelayMs = 60
        runBlocking {
            engine.load(
                """
                listenEdit("editDisplay", function(id, data) return axLLM(id, "slow"):await() .. ":" .. data end)
                """.trimIndent()
            )
            val worker = CoroutineScope(Dispatchers.Default)
            val edit = worker.async { engine.runEdit("editDisplay", "c", "x", 0) }
            Thread.sleep(20)
            engine.start("c")
            assertEquals("llm:slow:x", edit.await())
        }
    }

    @Test
    fun closeDuringEditDoesNotCrashOrLoseListeners() = withEngine { engine, host ->
        host.llmDelayMs = 80
        runBlocking {
            engine.load(
                """
                listenEdit("editDisplay", function(id, data) return axLLM(id, "p"):await() .. data end)
                """.trimIndent()
            )
            val worker = CoroutineScope(Dispatchers.Default)
            val inFlight = worker.async { runCatching { engine.runEdit("editDisplay", "c", "x", 0) } }
            Thread.sleep(20)
            val closeError = runCatching { engine.close() }.exceptionOrNull()
            assertNull("close() must not throw", closeError)
            val result = inFlight.await()
            assertNull("in-flight edit must not throw", result.exceptionOrNull())
            assertEquals("x", engine.runEdit("editDisplay", "c", "x", 0))
            assertTrue(host.vars.isEmpty())
        }
    }

    @Test
    fun concurrentLoadAndEditDoNotThrow() = withEngine { engine, host ->
        runBlocking {
            engine.load(
                """
                listenEdit("editDisplay", function(id, data) return data .. "-" .. tostring(#data) end)
                """.trimIndent()
            )
            val errors = java.util.Collections.synchronizedList(mutableListOf<Throwable>())
            val threads = (0 until 4).map { worker ->
                Thread {
                    runCatching {
                        runBlocking {
                            repeat(20) { step ->
                                engine.load(
                                    """
                                    listenEdit("editDisplay", function(id, data) return data .. "-" .. tostring(#data) end)
                                    """.trimIndent()
                                )
                                engine.runEdit("editDisplay", "c", "w" + worker + "-" + step, 0)
                            }
                        }
                    }.onFailure { errors += it }
                }
            }
            threads.forEach { it.start() }
            threads.forEach { it.join() }
            assertTrue("concurrent load/edit failures: " + errors, errors.isEmpty())
            assertEquals("ok-2", engine.runEdit("editDisplay", "c", "ok", 0))
        }
    }
}

