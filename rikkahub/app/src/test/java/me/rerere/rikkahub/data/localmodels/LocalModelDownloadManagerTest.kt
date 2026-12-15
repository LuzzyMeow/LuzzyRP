package me.rerere.rikkahub.data.localmodels

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.buffer
import okio.source
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * 下载管理器用假 OkHttp 拦截器覆盖：成功、哈希失败、大小失败、过量响应、空间不足、首源失败回退、
 * 三源优先级、三源失败、没有 ModelScope 源时的双源回退、取消清理与取消传播、并发取消互不影响。
 * 全部在 JVM 上执行，不需要设备与真实网络。
 */
class LocalModelDownloadManagerTest {
    @get:Rule
    val temp = TemporaryFolder()

    @get:Rule
    val timeout: Timeout = Timeout.seconds(60)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val requested = mutableListOf<String>()

    @After
    fun tearDown() {
        runBlocking { scope.coroutineContext[Job]?.cancelAndJoin() }
    }

    private fun managerWith(
        minFreeSpaceBytes: Long = 0L,
        freeSpaceProvider: ((java.io.File) -> Long)? = null,
        openPartStream: ((java.io.File) -> java.io.OutputStream)? = null,
        responder: (String) -> Response,
    ): LocalModelDownloadManager {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                synchronized(requested) { requested += url }
                responder(url)
            }
            .build()
        // 默认把最小空闲余量设为 0，避免把机器剩余空间变成断言前提。
        val space = freeSpaceProvider ?: { dir: java.io.File -> dir.usableSpace }
        val opener = openPartStream ?: { file: java.io.File -> java.io.FileOutputStream(file) as java.io.OutputStream }
        return LocalModelDownloadManager(
            rootDir = temp.root,
            client = client,
            minFreeSpaceBytes = minFreeSpaceBytes,
            freeSpaceProvider = space,
            openPartStream = opener,
        )
    }

    private fun response(request: String, code: Int = 200, payload: ByteArray = ByteArray(0)): Response =
        Response.Builder()
            .request(Request.Builder().url(request).build())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "Error")
            .body(payload.toResponseBody("application/octet-stream".toMediaType()))
            .build()

    private fun slowResponse(request: String, payload: ByteArray, delayPerByteMs: Long): Response {
        val stream = object : InputStream() {
            private var offset = 0
            override fun read(): Int {
                if (offset >= payload.size) return -1
                Thread.sleep(delayPerByteMs)
                return payload[offset++].toInt() and 0xFF
            }
        }
        val body = object : ResponseBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength() = payload.size.toLong()
            override fun source() = stream.source().buffer()
        }
        return Response.Builder()
            .request(Request.Builder().url(request).build())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body)
            .build()
    }

    /**
     * 响应体的第一次读取先减 [firstRead]，然后阻塞在 [gate] 上：
     * gate 不释放时这个 Call 就一直停在读取里，测试因此不需要用 delay 猜“请求是否还在进行”。
     */
    private fun gatedResponse(
        request: String,
        payload: ByteArray,
        gate: CountDownLatch,
        firstRead: CountDownLatch,
    ): Response {
        val stream = object : InputStream() {
            private var offset = 0
            private var entered = false
            override fun read(): Int {
                if (!entered) {
                    entered = true
                    firstRead.countDown()
                }
                gate.await()
                if (offset >= payload.size) return -1
                return payload[offset++].toInt() and 0xFF
            }
        }
        val body = object : ResponseBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength() = payload.size.toLong()
            override fun source() = stream.source().buffer()
        }
        return Response.Builder()
            .request(Request.Builder().url(request).build())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body)
            .build()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun entry(
        id: String,
        bytes: ByteArray,
        sha: String = sha256(bytes),
        declaredSize: Long = bytes.size.toLong(),
        modelScopeRepository: String? = "Qwen/Qwen3-0.6B-GGUF",
    ) = LocalModelEntry(
        id = id,
        displayName = "Test $id",
        description = "",
        repository = "Qwen/Qwen3-0.6B-GGUF",
        revision = "23749fefcc72300e3a2ad315e1317431b06b590a",
        fileName = "$id.gguf",
        sha256 = sha,
        byteSize = declaredSize,
        license = "apache-2.0",
        languages = listOf("en"),
        tags = listOf(),
        verified = true,
        modelScopeRepository = modelScopeRepository,
    )

    @Test
    fun downloadsFileFromMirrorAndSkipsFallback() = runBlocking {
        val payload = "hello local model".toByteArray()
        val target = entry("ok", payload)
        val manager = managerWith { url -> response(url, 200, payload) }

        val result = manager.download(target)

        assertTrue(result.isSuccess)
        assertTrue(manager.isInstalled(target))
        assertEquals(payload.toList(), manager.fileOf(target).readBytes().toList())
        assertEquals(1, requested.size)
        assertTrue(requested.single().startsWith("https://hf-mirror.com/"))
        assertNull(manager.states.value[target.id]?.error)
    }

    @Test
    fun downloadsFileInRepositorySubdirectory() = runBlocking {
        val payload = "nested local model".toByteArray()
        val target = entry("nested", payload).copy(fileName = "MTP/nested.gguf")
        val manager = managerWith { url -> response(url, 200, payload) }

        val result = manager.download(target)

        assertTrue(result.isSuccess)
        assertTrue(manager.isInstalled(target))
        assertEquals(payload.toList(), manager.fileOf(target).readBytes().toList())
        assertTrue(manager.fileOf(target).parentFile?.isDirectory == true)
    }

    @Test
    fun shaMismatchFailsWithoutLeavingFiles() = runBlocking {
        val payload = "tampered".toByteArray()
        val target = entry("badsha", payload, sha = "0".repeat(64))
        val manager = managerWith { url -> response(url, 200, payload) }

        val result = manager.download(target)

        assertTrue(result.isFailure)
        assertFalse(manager.isInstalled(target))
        assertFalse(manager.fileOf(target).exists())
        assertFalse(partFile(manager, target).exists())
        assertTrue(manager.states.value.getValue(target.id).error!!.contains("SHA-256 mismatch"))
    }

    @Test
    fun sizeMismatchFailsEvenWhenShaMatches() = runBlocking {
        // SHA 对得上（服务的字节就是这个哈希），只有声明 byteSize 与实收不一致时才触发大小校验。
        val served = "12345".toByteArray()
        val target = entry("badsize", served, declaredSize = 10L)
        val manager = managerWith { url -> response(url, 200, served) }

        val result = manager.download(target)

        assertTrue(result.isFailure)
        assertFalse(manager.fileOf(target).exists())
        assertFalse(partFile(manager, target).exists())
        assertTrue(manager.states.value.getValue(target.id).error!!.contains("Size mismatch"))
    }

    @Test
    fun notEnoughFreeSpaceFailsBeforeAnyRequest() = runBlocking {
        val payload = "small".toByteArray()
        val target = entry("nospace", payload)
        val manager = managerWith(minFreeSpaceBytes = Long.MAX_VALUE / 2) { url -> response(url, 200, payload) }

        val result = manager.download(target)

        assertTrue(result.isFailure)
        assertTrue(requested.isEmpty())
        assertFalse(manager.fileOf(target).exists())
        assertTrue(manager.states.value.getValue(target.id).error!!.contains("Not enough free space"))
    }

    @Test
    fun fallsBackFromMirrorToHuggingFace() = runBlocking {
        val payload = "fallback works".toByteArray()
        val target = entry("fallback", payload)
        val manager = managerWith { url ->
            if (url.startsWith("https://hf-mirror.com/")) response(url, 503, ByteArray(0)) else response(url, 200, payload)
        }

        val result = manager.download(target)

        assertTrue(result.isSuccess)
        assertTrue(manager.isInstalled(target))
        assertEquals(2, requested.size)
        assertTrue(requested[0].startsWith("https://hf-mirror.com/"))
        assertTrue(requested[1].startsWith("https://huggingface.co/"))
    }

    @Test
    fun fallsBackToModelScopeAfterMirrorAndHuggingFaceFail() = runBlocking {
        val payload = "fallback works".toByteArray()
        val target = entry("fallback-modelscope", payload)
        val manager = managerWith { url ->
            if (url.startsWith("https://modelscope.cn/")) response(url, 200, payload) else response(url, 503, ByteArray(0))
        }

        val result = manager.download(target)

        assertTrue(result.isSuccess)
        assertEquals(3, requested.size)
        assertTrue(requested[0].startsWith("https://hf-mirror.com/"))
        assertTrue(requested[1].startsWith("https://huggingface.co/"))
        assertTrue(requested[2].startsWith("https://modelscope.cn/"))
    }

    @Test
    fun bothSourcesFailingReportsLastError() = runBlocking {
        val payload = "nope".toByteArray()
        val target = entry("bothfail", payload)
        val manager = managerWith { url -> response(url, 500, ByteArray(0)) }

        val result = manager.download(target)

        assertTrue(result.isFailure)
        assertEquals(3, requested.size)
        assertFalse(manager.fileOf(target).exists())
        assertTrue(manager.states.value.getValue(target.id).error!!.contains("500"))
    }

    @Test
    fun noModelScopeSourceMeansNoFallbackAttempt() = runBlocking {
        val payload = "single source".toByteArray()
        val target = entry("single", payload, modelScopeRepository = null)
        val manager = managerWith { url -> response(url, 503, ByteArray(0)) }

        val result = manager.download(target)

        assertTrue(result.isFailure)
        assertEquals(2, requested.size)
        assertTrue(manager.states.value.getValue(target.id).error!!.contains("503"))
    }

    @Test
    fun responseLargerThanDeclaredSizeIsRejected() = runBlocking {
        val declared = "1234".toByteArray()
        val served = "123456789".toByteArray()
        val target = entry("oversize", declared)
        val manager = managerWith { url -> response(url, 200, served) }

        val result = manager.download(target)

        assertTrue(result.isFailure)
        assertFalse(manager.fileOf(target).exists())
        assertFalse(partFile(manager, target).exists())
        assertTrue(manager.states.value.getValue(target.id).error!!.contains("exceeds declared size"))
    }

    @Test
    fun cancellationStopsDownloadAndLeavesNoPartFile() = runBlocking {
        val payload = ByteArray(256 * 1024) { 1 }
        val target = entry("cancel", payload)
        val manager = managerWith { url -> slowResponse(url, payload, delayPerByteMs = 2) }

        val job = scope.launch { manager.download(target) }
        delay(40)
        job.cancelAndJoin()

        assertTrue(job.isCancelled)
        assertFalse(manager.isInstalled(target))
        assertFalse(partFile(manager, target).exists())
        assertNull(manager.states.value[target.id])
    }

    @Test
    fun cancellingOneDownloadDoesNotAffectAnother() = runBlocking {
        val slowPayload = ByteArray(64 * 1024) { 2 }
        val fastPayload = ByteArray(64 * 1024) { 6 }
        val slow = entry("slowone", slowPayload)
        val fast = entry("fastone", fastPayload)
        // started：两个请求都已进入 execute（假拦截器被调用）；bodiesStarted：两个响应体都已开始读。
        val started = CountDownLatch(2)
        val bodiesStarted = CountDownLatch(2)
        // 慢任务的闸门测试永不释放：它只因取消（中断读取线程）退出；快任务的闸门在取消慢任务之后
        // 才释放，保证“发出取消的那一刻两个 Call 都在活动状态”，不依赖任何 delay 时序猜测。
        val slowGate = CountDownLatch(1)
        val fastGate = CountDownLatch(1)
        val calls = ConcurrentHashMap<String, Call>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                synchronized(requested) { requested += url }
                started.countDown()
                if (url.endsWith("slowone.gguf")) {
                    calls["slow"] = chain.call()
                    gatedResponse(url, slowPayload, slowGate, bodiesStarted)
                } else {
                    calls["fast"] = chain.call()
                    gatedResponse(url, fastPayload, fastGate, bodiesStarted)
                }
            }
            .build()
        val manager = LocalModelDownloadManager(temp.root, client, minFreeSpaceBytes = 0L)

        val slowJob = scope.launch { manager.download(slow) }
        val fastJob = scope.launch { manager.download(fast) }

        assertTrue("两个下载都必须真正 execute 起来", started.await(5, TimeUnit.SECONDS))
        assertTrue("两个响应体都必须进入阻塞读取", bodiesStarted.await(5, TimeUnit.SECONDS))
        val slowCall = calls.getValue("slow")
        val fastCall = calls.getValue("fast")
        assertFalse("取消之前慢任务的 Call 不应已取消", slowCall.isCanceled())
        assertFalse("取消之前快任务的 Call 不应已取消", fastCall.isCanceled())

        slowJob.cancelAndJoin()

        assertTrue("慢任务必须被取消", slowJob.isCancelled)
        assertTrue("慢任务自己的 Call 必须被 cancel", slowCall.isCanceled())
        assertFalse("快任务的 Call 不得被连带取消", fastCall.isCanceled())
        assertFalse("被取消的下载不留下 .part", partFile(manager, slow).exists())

        fastGate.countDown()
        fastJob.join()

        assertTrue("快任务必须照常完成", fastJob.isCompleted)
        assertFalse("快任务不得被取消", fastJob.isCancelled)
        assertTrue("快任务照常安装完成", manager.isInstalled(fast))
        assertFalse(partFile(manager, fast).exists())
    }

    @Test
    fun onCancelRightAfterCallRegistrationSkipsExecute() = runBlocking {
        val payload = "cancel right after registration".toByteArray()
        val target = entry("cancelatregister", payload)
        val registered = AtomicReference<Call?>(null)
        val holder = AtomicReference<Job?>(null)
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                synchronized(requested) { requested += url }
                response(url, 200, payload)
            }
            .build()
        val manager = LocalModelDownloadManager(
            rootDir = temp.root,
            client = client,
            minFreeSpaceBytes = 0L,
            onCallRegistered = { call ->
                registered.set(call)
                // 取消正好落在“Call 已注册、execute 之前”的窗口里：不得向网络层发请求。
                holder.get()?.cancel()
            },
        )

        // LAZY 起 job：先拿到句柄再 start，钩子里的 cancel 不可能先于句柄赋值，无需 delay。
        val job = scope.launch(start = CoroutineStart.LAZY) { manager.download(target) }
        holder.set(job)
        job.start()
        job.join()

        assertTrue("下载协程必须被取消", job.isCancelled)
        assertTrue("注册后立刻取消不得发出任何请求", requested.isEmpty())
        assertFalse(manager.fileOf(target).exists())
        assertFalse("被取消的下载不留下 .part", partFile(manager, target).exists())
        assertNull("状态表不得残留 downloading=true", manager.states.value[target.id])
        assertTrue("已注册但未 execute 的 Call 必须被 cancel", registered.get()!!.isCanceled())
    }

    @Test
    fun installedRequiresVerifiedMarker() = runBlocking {
        val payload = "abc".toByteArray()
        val target = entry("marker", payload)
        val manager = managerWith { url -> response(url, 200, payload) }
        // 尺寸相符但没有校验指纹的残留文件不得算作已安装。
        manager.dirOf(target).mkdirs()
        manager.fileOf(target).writeBytes(payload)
        assertFalse(manager.isInstalled(target))

        val result = manager.download(target)

        assertTrue(result.isSuccess)
        assertTrue(manager.isInstalled(target))
    }

    @Test
    fun duplicateConcurrentDownloadIsRejected() = runBlocking {
        val payload = ByteArray(256 * 1024) { 3 }
        val target = entry("dup", payload)
        val manager = managerWith { url -> slowResponse(url, payload, delayPerByteMs = 2) }

        val first = scope.launch { manager.download(target) }
        delay(40)
        val second = manager.download(target)
        first.cancelAndJoin()

        assertTrue(second.isFailure)
        assertTrue(second.exceptionOrNull()!!.message!!.contains("already running"))
    }

    @Test
    fun cancellationCancelsTheActiveOkHttpCall() = runBlocking {
        val payload = ByteArray(256 * 1024) { 4 }
        val target = entry("cancelcall", payload)
        var activeCall: okhttp3.Call? = null
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                synchronized(requested) { requested += url }
                activeCall = chain.call()
                slowResponse(url, payload, delayPerByteMs = 2)
            }
            .build()
        val manager = LocalModelDownloadManager(temp.root, client, minFreeSpaceBytes = 0L)

        val job = scope.launch { manager.download(target) }
        delay(40)
        job.cancelAndJoin()

        assertTrue(job.isCancelled)
        assertTrue("正在进行的 OkHttp Call 必须被取消", activeCall!!.isCanceled())
        assertFalse(partFile(manager, target).exists())
    }

    @Test
    fun spaceShortageDuringTransferStopsWithoutFallingBack() = runBlocking {
        val payload = ByteArray(17 * 1024 * 1024) { 5 }
        val target = entry("midspace", payload)
        var spaceChecks = 0
        val manager = managerWith(freeSpaceProvider = { _ ->
            spaceChecks += 1
            if (spaceChecks == 1) Long.MAX_VALUE / 2 else 1L
        }) { url -> response(url, 200, payload) }

        val result = manager.download(target)

        assertTrue(result.isFailure)
        assertTrue(manager.states.value.getValue(target.id).error!!.contains("Not enough free space"))
        assertEquals("空间不足不应当回退到第二个源", 1, requested.size)
        assertFalse(manager.fileOf(target).exists())
        assertFalse(partFile(manager, target).exists())
    }

    @Test
    fun localWriteFailureDoesNotFallBackToSecondSource() = runBlocking {
        val payload = "write fails".toByteArray()
        val target = entry("writefail", payload)
        val manager = managerWith(openPartStream = { throw java.io.IOException("disk full") }) { url ->
            response(url, 200, payload)
        }

        val result = manager.download(target)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is LocalModelDownloadManager.LocalStorageException)
        assertEquals(1, requested.size)
        assertFalse(manager.fileOf(target).exists())
    }

    @Test
    fun closeFailureIsTreatedAsStorageError() = runBlocking {
        val payload = "close".toByteArray()
        val target = entry("closefail", payload)
        val manager = managerWith(openPartStream = { file ->
            object : java.io.FileOutputStream(file) {
                override fun close() {
                    // 先真正释放底层句柄再报错：模拟“落盘关闭失败”，
                    // 否则 Windows 上 .part 句柄仍打开，清理断言会失败而不是证明 Storage 错误。
                    super.close()
                    throw java.io.IOException("close failed")
                }
            }
        }) { url -> response(url, 200, payload) }

        val result = manager.download(target)

        assertTrue(result.exceptionOrNull() is LocalModelDownloadManager.LocalStorageException)
        assertEquals(1, requested.size)
        assertFalse(manager.fileOf(target).exists())
        assertFalse(partFile(manager, target).exists())
    }

    @Test
    fun legacyFileIsAdoptedWhenHashMatchesAndLeftAloneWhenNot() = runBlocking {
        val good = "good".toByteArray()
        val target = entry("legacy", good)
        val manager = managerWith { url -> response(url, 200, good) }
        manager.dirOf(target).mkdirs()
        manager.fileOf(target).writeBytes(good)
        assertFalse("无指纹不算已安装", manager.isInstalled(target))

        assertTrue(manager.verifyExistingFile(target))
        assertTrue(manager.isInstalled(target))

        val stale = entry("legacybad", good)
        manager.dirOf(stale).mkdirs()
        manager.fileOf(stale).writeBytes("nope".toByteArray())
        assertFalse(manager.verifyExistingFile(stale))
        assertFalse(manager.isInstalled(stale))
        assertTrue("不删除旧文件，用户仍可下载或删除", manager.fileOf(stale).exists())
    }

    private fun partFile(manager: LocalModelDownloadManager, entry: LocalModelEntry) =
        java.io.File(manager.dirOf(entry), "${entry.fileName}.part")
}
