package me.rerere.rikkahub.data.ai.uiscript

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import party.iroiro.luajava.JFunction
import party.iroiro.luajava.Lua
import party.iroiro.luajava.LuaException
import party.iroiro.luajava.lua54.Lua54

/** 一行聊天记录，role 为 "user" 或 "char"。 */
data class RisuLuaChatRow(val role: String, val data: String)

/** RisuAI 的 Lua 宿主接口，签名与 RisuAI 文档一致（第一个参数始终是 triggerId）。 */
interface RisuLuaHost {
    fun getChatVar(triggerId: String, key: String): String?
    fun setChatVar(triggerId: String, key: String, value: String)
    fun getChatRow(triggerId: String, index: Int): RisuLuaChatRow?
    fun getChatLength(triggerId: String): Int
    fun reloadDisplay(triggerId: String)
    fun reloadChat(triggerId: String, index: Int)
    fun alert(kind: String, message: String): Boolean
    suspend fun requestLlm(triggerId: String, prompt: String): String
}

private class ListenerRef(val id: Int)

class RisuLuaEngine(
    private val scope: CoroutineScope,
    private val host: RisuLuaHost,
) {
    var lastError: String? = null
        private set

    private val lua: Lua? = try {
        Lua54().also { it.openLibraries() }
    } catch (t: Throwable) {
        lastError = t.toString()
        null
    }

    // Lua state 不可重入：所有访问串行化到单线程，避免持锁期间被网络等待拖住整个引擎
    private val luaDispatcher = Dispatchers.IO.limitedParallelism(1)
    // load() 在 Default 线程 clear，runEdit 在另一线程遍历，必须是并发容器
    private val editListeners = ConcurrentHashMap<String, CopyOnWriteArrayList<ListenerRef>>()
    @Volatile
    private var closed = false

    init {
        lua?.let(::bindHostFunctions)
    }

    suspend fun load(code: String) {
        withLua { l ->
            clearListeners(l)
            val top = l.getTop()
            try {
                l.run(code)
                lastError = null
            } catch (e: LuaException) {
                lastError = e.toString()
            } catch (t: Throwable) {
                lastError = t.toString()
            } finally {
                l.setTop(top)
            }
        }
    }

    suspend fun start(triggerId: String) {
        withLua { l -> callGlobal(l, "onStart", listOf(triggerId), 0) }
    }

    /** 依次调用 listenEdit(type) 注册的回调，返回改写后的文本。 */
    suspend fun runEdit(type: String, triggerId: String, data: String, metaIndex: Int?): String =
        withLua { l -> runListeners(l, type, triggerId, data, metaIndex) } ?: data

    suspend fun runButtonClick(triggerId: String, code: String) {
        withLua { l -> callGlobal(l, "onButtonClick", listOf(triggerId, code), 0) }
    }

    fun close() {
        if (closed) return
        closed = true
        val l = lua ?: return
        // 必须排在 Lua 线程上执行：withLua 正在跑 Lua 时释放原生 state 会崩
        runBlocking {
            withContext(luaDispatcher) {
                clearListeners(l)
                runCatching { l.close() }
            }
        }
    }

    private suspend fun <T> withLua(block: (Lua) -> T): T? {
        val l = lua ?: return null
        if (closed) return null
        return withContext(luaDispatcher) {
            if (closed) null else block(l)
        }
    }

    private fun bindHostFunctions(l: Lua) {
        bind(l, "getChatVar") { ll ->
            val triggerId = argString(ll, 1) ?: ""
            val key = argString(ll, 2) ?: ""
            val value = runCatching { host.getChatVar(triggerId, key) }.getOrNull()
            if (value == null) ll.pushNil() else ll.push(value)
            1
        }
        bind(l, "setChatVar") { ll ->
            val triggerId = argString(ll, 1) ?: ""
            val key = argString(ll, 2) ?: ""
            val value = argString(ll, 3) ?: ""
            runCatching { host.setChatVar(triggerId, key, value) }
            0
        }
        bind(l, "getChat") { ll ->
            val triggerId = argString(ll, 1) ?: ""
            val index = argInt(ll, 2)
            val row = if (index == null) null else runCatching { host.getChatRow(triggerId, index) }.getOrNull()
            if (row == null) {
                ll.pushNil()
            } else {
                ll.newTable()
                ll.push(row.role)
                ll.setField(-2, "role")
                ll.push(row.data)
                ll.setField(-2, "data")
            }
            1
        }
        bind(l, "getChatLength") { ll ->
            val triggerId = argString(ll, 1) ?: ""
            ll.push(runCatching { host.getChatLength(triggerId) }.getOrDefault(0).toLong())
            1
        }
        bind(l, "reloadDisplay") { ll ->
            val triggerId = argString(ll, 1) ?: ""
            runCatching { host.reloadDisplay(triggerId) }
            0
        }
        bind(l, "reloadChat") { ll ->
            val triggerId = argString(ll, 1) ?: ""
            argInt(ll, 2)?.let { index -> runCatching { host.reloadChat(triggerId, index) } }
            0
        }
        bind(l, "alertError") { ll ->
            runCatching { host.alert("error", argString(ll, 2) ?: argString(ll, 1) ?: "") }
            0
        }
        bind(l, "alertNormal") { ll ->
            runCatching { host.alert("normal", argString(ll, 2) ?: argString(ll, 1) ?: "") }
            0
        }
        bind(l, "alertConfirm") { ll ->
            val message = argString(ll, 2) ?: argString(ll, 1) ?: ""
            val deferred = scope.async(Dispatchers.IO) {
                runCatching { host.alert("confirm", message) }.getOrDefault(false)
            }
            ll.newTable()
            ll.push(JFunction { inner ->
                val answer = await(deferred)
                if (answer == null) inner.pushNil() else inner.push(answer)
                1
            })
            ll.setField(-2, "await")
            1
        }
        bind(l, "axLLM") { ll ->
            val triggerId = argString(ll, 1) ?: ""
            val prompt = argString(ll, 2) ?: ""
            val deferred = scope.async(Dispatchers.IO) {
                runCatching { host.requestLlm(triggerId, prompt) }.getOrDefault("")
            }
            ll.newTable()
            ll.push(JFunction { inner ->
                val answer = await(deferred)
                if (answer == null) inner.pushNil() else inner.push(answer)
                1
            })
            ll.setField(-2, "await")
            1
        }
        bind(l, "listenEdit") { ll ->
            val type = argString(ll, 1)
            if (type != null && ll.isFunction(2)) {
                ll.pushValue(2)
                editListeners.getOrPut(type) { CopyOnWriteArrayList() }.add(ListenerRef(ll.ref()))
            }
            0
        }
        bindJson(l)
        installAsync(l)
    }

    private fun bind(l: Lua, name: String, body: (Lua) -> Int) {
        l.push(JFunction { ll -> body(ll) })
        l.setGlobal(name)
    }

    /**
     * 角色卡有两种写法：`onButtonClick = async(function(...) end)` 直接把返回值当函数调用，
     * 以及 `async(fn):await()`。因此 async 的返回值必须既能被调用、又带 await 方法。
     */
    private fun installAsync(l: Lua) {
        val code = """
            local function __luaAwait(v)
              local guard = 0
              while type(v) == "table" and type(v.await) == "function" and guard < 8 do
                v = v.await(v)
                guard = guard + 1
              end
              return v
            end
            function async(fn)
              return setmetatable({}, {
                -- onButtonClick = async(function(id, code) ... end)：调用即执行，并把返回值里的 thenable 解开
                __call = function(self, ...)
                  if type(fn) ~= "function" then return nil end
                  return __luaAwait(fn(...))
                end,
                -- async(function() ... end):await()
                __index = function(self, key)
                  if key == "await" then
                    return function(_)
                      if type(fn) ~= "function" then return nil end
                      return __luaAwait(fn())
                    end
                  end
                  return nil
                end
              })
            end
        """.trimIndent()
        runCatching { l.run(code) }.onFailure { lastError = it.toString() }
    }

    private fun bindJson(l: Lua) {
        l.newTable()
        l.push(JFunction { ll ->
            val value = if (ll.getTop() >= 1) ll.toObject(1) else null
            val text = runCatching { RisuLuaJson.encode(value) }.getOrNull()
            if (text == null) ll.pushNil() else ll.push(text)
            1
        })
        l.setField(-2, "encode")
        l.push(JFunction { ll ->
            val text = argString(ll, 1)
            val decoded = text?.let { runCatching { RisuLuaJson.decode(it) }.getOrNull() }
            pushValue(ll, decoded)
            1
        })
        l.setField(-2, "decode")
        l.setGlobal("json")
    }

    private fun <T> await(deferred: kotlinx.coroutines.Deferred<T>): T? = try {
        runBlocking { deferred.await() }
    } catch (t: Throwable) {
        null
    }

    private fun pushValue(l: Lua, value: Any?) {
        when (value) {
            null -> l.pushNil()
            is Boolean -> l.push(value)
            is String -> l.push(value)
            is Int -> l.push(value.toLong())
            is Long -> l.push(value)
            is Number -> l.push(value.toDouble())
            is Map<*, *> -> {
                l.newTable()
                for ((key, item) in value) {
                    pushValue(l, item)
                    l.setField(-2, key?.toString() ?: "null")
                }
            }
            is Collection<*> -> {
                l.createTable(value.size, 0)
                value.forEachIndexed { index, item ->
                    pushValue(l, item)
                    l.rawSetI(-2, index + 1)
                }
            }
            else -> l.push(value.toString())
        }
    }

    private fun runListeners(l: Lua, type: String, triggerId: String, data: String, metaIndex: Int?): String? {
        val refs = editListeners[type]?.toList() ?: return null
        var current = data
        var changed = false
        for (ref in refs) {
            val result = callListener(l, ref, triggerId, current, metaIndex) ?: continue
            current = result
            changed = true
        }
        return if (changed) current else null
    }

    private fun callListener(l: Lua, ref: ListenerRef, triggerId: String, data: String, metaIndex: Int?): String? {
        val top = l.getTop()
        return try {
            l.refGet(ref.id)
            l.push(triggerId)
            l.push(data)
            l.newTable()
            if (metaIndex != null) {
                l.push(metaIndex.toLong())
                l.setField(-2, "index")
            }
            l.pCall(3, 1)
            if (l.isNil(-1)) null else l.toString(-1)
        } catch (t: Throwable) {
            lastError = t.toString()
            null
        } finally {
            l.setTop(top)
        }
    }

    /** 卡片把生命周期写成 async(fn)，返回值是带 __call 的 table，必须按可调用对象处理。 */
    private fun isCallable(l: Lua, index: Int): Boolean {
        if (l.isFunction(index)) return true
        if (l.type(index) != Lua.LuaType.TABLE) return false
        // 没有 __call 时 getMetaField 不往栈上压值，只有非 0 才需要弹
        val hasCall = l.getMetaField(index, "__call") != 0
        if (hasCall) l.pop(1)
        return hasCall
    }

    private fun callGlobal(l: Lua, name: String, args: List<String>, resultCount: Int): String? {
        val top = l.getTop()
        return try {
            l.getGlobal(name)
            if (!isCallable(l, l.getTop())) {
                null
            } else {
                for (arg in args) l.push(arg)
                l.pCall(args.size, resultCount)
                if (resultCount > 0 && !l.isNil(-1)) l.toString(-1) else null
            }
        } catch (t: Throwable) {
            lastError = t.toString()
            null
        } finally {
            l.setTop(top)
        }
    }

    private fun clearListeners(l: Lua) {
        for (refs in editListeners.values) {
            for (ref in refs) runCatching { l.unref(ref.id) }
        }
        editListeners.clear()
    }

    private fun argString(l: Lua, index: Int): String? {
        l.toString(index)?.let { return it }
        if (l.isNumber(index)) {
            val d = l.toNumber(index)
            return if (d == Math.floor(d) && Math.abs(d) < 1e15) d.toLong().toString() else d.toString()
        }
        if (l.isBoolean(index)) return l.toBoolean(index).toString()
        return null
    }

    private fun argInt(l: Lua, index: Int): Int? {
        if (l.isNumber(index)) return l.toNumber(index).toInt()
        return l.toString(index)?.toIntOrNull()
    }
}
