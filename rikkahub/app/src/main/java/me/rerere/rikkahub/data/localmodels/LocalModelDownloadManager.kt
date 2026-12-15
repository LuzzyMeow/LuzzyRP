package me.rerere.rikkahub.data.localmodels

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * 本地模型下载管理：hf-mirror 优先，失败回退 HuggingFace，再回退 ModelScope 官方源；
 * 逐块写入并计算 SHA-256，只有 SHA-256 与 byteSize 双校验通过才落成正式文件。
 *
 * 错误分三类，只有“源读取失败”才允许回退到下一个源：
 * - [LocalSpaceException]：本地空间不足或无法核实，直接结束；
 * - [LocalStorageException]：本地文件创建/写入/落盘/指纹写入失败，直接结束；
 * - 其他异常：视为该源失败，尝试下一个源。
 *
 * rootDir 与两个本地能力（可用空间、写入流）可注入，便于在 JVM 单元测试里确定性地制造空间不足与写盘失败。
 *
 * 取消语义：阻塞的网络读取跑在 [runInterruptible] 里，协程取消会把中断打进正在读的线程，
 * 同时 cancel 该条目自己的活动 OkHttp Call（每条目一个，互不影响）；取消异常原样抛出，不进 Result。
 * 另外在 download() 里注册 Job 的 onCancelling 回调：协程一进入“正在取消”就 cancel 该 Call，
 * 不必先等中断打进阻塞读取线程；该回调句柄在 download() 的 finally 里释放。
 */
class LocalModelDownloadManager(
    private val rootDir: File,
    private val client: OkHttpClient,
    private val minFreeSpaceBytes: Long = DEFAULT_MIN_FREE_SPACE_BYTES,
    private val freeSpaceProvider: (File) -> Long = { it.usableSpace },
    private val openPartStream: (File) -> OutputStream = { FileOutputStream(it) },
    /** 测试专用钩子：活动 Call 注册进 [activeCalls] 之后立即回调；生产构造不传，保持空实现。 */
    private val onCallRegistered: (Call) -> Unit = {},
) {
    constructor(context: Context, client: OkHttpClient) : this(context.filesDir, client)

    data class DownloadState(
        val downloading: Boolean = false,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = 0L,
        val error: String? = null,
    )

    /** 本地磁盘空间不满足要求；与“源失败”区分开，命中后不再回退下一个源。 */
    class LocalSpaceException(message: String) : IllegalStateException(message)

    /** 本地文件创建、写入或落盘失败；同样不得被当成“源失败”去回退。 */
    class LocalStorageException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

    private val _states = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val states: StateFlow<Map<String, DownloadState>> = _states.asStateFlow()

    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val entryLocks = ConcurrentHashMap<String, Mutex>()

    fun dirOf(entry: LocalModelEntry): File = File(rootDir, "local_models/${entry.id}")
    fun fileOf(entry: LocalModelEntry): File = File(dirOf(entry), entry.fileName)

    /** 已安装表示“文件在、长度对、且带有校验通过的指纹记录”，不接受仅长度相符的残留文件。 */
    fun isInstalled(entry: LocalModelEntry): Boolean {
        if (!entry.verified) return false
        val f = fileOf(entry)
        if (!f.isFile || f.length() != entry.byteSize) return false
        val marker = verifiedMarkerOf(entry)
        if (!marker.isFile) return false
        return marker.readText().trim().equals(entry.sha256, ignoreCase = true)
    }

    /**
     * 认领升级前就已存在的文件：没有指纹但内容与声明 SHA-256 一致时补写指纹，使其不必重新下载。
     * 内容不一致时保持未安装状态（文件仍在，用户可下载或删除）。
     */
    suspend fun verifyExistingFile(entry: LocalModelEntry): Boolean = withContext(Dispatchers.IO) {
        if (!entry.verified) return@withContext false
        if (isInstalled(entry)) return@withContext true
        val f = fileOf(entry)
        if (!f.isFile || f.length() != entry.byteSize) return@withContext false
        val digest = MessageDigest.getInstance("SHA-256")
        val readOk = runCatching {
            f.inputStream().use { input ->
                val buf = ByteArray(BUFFER_BYTES)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
        }.isSuccess
        if (!readOk) return@withContext false
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actual.equals(entry.sha256, ignoreCase = true)) return@withContext false
        runCatching { verifiedMarkerOf(entry).writeText(actual) }.isSuccess
    }

    fun delete(entry: LocalModelEntry): Boolean {
        activeCalls.remove(entry.id)?.cancel()
        val ok = fileOf(entry).delete()
        dirOf(entry).listFiles()?.forEach { it.delete() }
        _states.update { it - entry.id }
        return ok
    }

    // onCancelling 重载目前仍是 kotlinx.coroutines 的内部 API（1.11.0），这里是它唯一需要的用法：
    // 在“正在取消”而非“已完成”时触发，才能立刻 cancel 阻塞中的 Call。
    @OptIn(InternalCoroutinesApi::class)
    suspend fun download(entry: LocalModelEntry): Result<Unit> {
        val job = currentCoroutineContext()[Job]
        val lock = entryLocks.getOrPut(entry.id) { Mutex() }
        if (!lock.tryLock()) {
            return Result.failure(IllegalStateException("Download already running for ${entry.id}"))
        }
        // 取消即刻回调：协程一进入 cancelling 就 cancel 该条目自己的活动 Call（每条目一个，互不影响），
        // 不等 runInterruptible 的中断先落地到阻塞读取线程。句柄必须在 finally 释放，避免泄漏。
        val cancelHandle = job?.invokeOnCompletion(onCancelling = true, invokeImmediately = true) {
            activeCalls[entry.id]?.cancel()
        }
        try {
            withContext(Dispatchers.IO) {
                // 阻塞的 socket 读取放进 runInterruptible：协程取消会中断线程，读取立即抛错。
                runInterruptible { downloadBlocking(entry, job) }
            }
            return Result.success(Unit)
        } catch (cancel: CancellationException) {
            activeCalls.remove(entry.id)?.cancel()
            cleanupPart(entry)
            _states.update { it - entry.id }
            throw cancel
        } catch (error: Throwable) {
            activeCalls.remove(entry.id)
            cleanupPart(entry)
            _states.update {
                it + (entry.id to DownloadState(
                    downloading = false,
                    error = error.message ?: error::class.java.simpleName,
                ))
            }
            return Result.failure(error)
        } finally {
            cancelHandle?.dispose()
            lock.unlock()
        }
    }

    private fun downloadBlocking(entry: LocalModelEntry, job: Job?) {
        require(entry.verified) { "Unverified local model: ${entry.id}" }
        if (isInstalled(entry)) return
        val dir = dirOf(entry).apply { mkdirs() }
        val part = File(dir, "${entry.fileName}.part")
        val urls = listOfNotNull(entry.hfMirrorUrl(), entry.huggingFaceUrl(), entry.modelScopeUrl())
        require(urls.isNotEmpty()) { "No verified source for local model: ${entry.id}" }
        // 空间检查在源循环之外：空间不够时不应逐个源重试，也不该被“源失败”覆盖。
        requireFreeSpace(dir, entry.byteSize)
        var lastError: Throwable? = null
        for (url in urls) {
            try {
                part.delete()
                downloadFrom(entry, url, part, job)
                return
            } catch (space: LocalSpaceException) {
                throw space
            } catch (storage: LocalStorageException) {
                throw storage
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                lastError = error
                part.delete()
                // 取消失败（例如线程被中断）时不再回退下一个源，直接交给外层按取消处理。
                job?.ensureActive()
            }
        }
        throw lastError ?: IllegalStateException("Download failed")
    }

    private fun downloadFrom(entry: LocalModelEntry, url: String, part: File, job: Job?) {
        _states.update { it + (entry.id to DownloadState(downloading = true, totalBytes = entry.byteSize)) }
        val request = Request.Builder().url(url).header("User-Agent", "LuzzyRi").build()
        val call = client.newCall(request)
        activeCalls[entry.id] = call
        try {
            // 注册完成后再检查取消：协程若已在这个窗口被取消，就直接按取消退出，不再向网络层发请求；
            // 已注册的 Call 仍由下面的 finally 移除并 cancel。
            onCallRegistered(call)
            job?.ensureActive()
            call.execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                val digest = MessageDigest.getInstance("SHA-256")
                var total = 0L
                var reported = 0L
                var sinceSpaceCheck = 0L
                val out = openStream(part)
                try {
                    response.body.byteStream().use { input ->
                        val buf = ByteArray(BUFFER_BYTES)
                        while (true) {
                            job?.ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > entry.byteSize) error("Response exceeds declared size: $total > ${entry.byteSize}")
                            writeChunk(out, buf, n, part)
                            digest.update(buf, 0, n)
                            sinceSpaceCheck += n
                            if (sinceSpaceCheck >= SPACE_CHECK_INTERVAL_BYTES) {
                                sinceSpaceCheck = 0
                                requireFreeSpace(part.parentFile ?: part, entry.byteSize - total)
                            }
                            if (total - reported >= PROGRESS_INTERVAL_BYTES) {
                                reported = total
                                _states.update {
                                    it + (entry.id to DownloadState(
                                        downloading = true,
                                        downloadedBytes = total,
                                        totalBytes = entry.byteSize,
                                    ))
                                }
                            }
                        }
                    }
                } catch (failure: Throwable) {
                    runCatching { out.close() }
                    throw failure
                }
                closeStream(out, part)
                job?.ensureActive()
                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualSha.equals(entry.sha256, ignoreCase = true)) error("SHA-256 mismatch: $actualSha")
                if (total != entry.byteSize) error("Size mismatch: $total != ${entry.byteSize}")
                promote(entry, part, actualSha)
                _states.update {
                    it + (entry.id to DownloadState(
                        downloading = false,
                        downloadedBytes = total,
                        totalBytes = entry.byteSize,
                    ))
                }
            }
        } finally {
            activeCalls.remove(entry.id, call)
            // 协程已取消时主动 cancel 正在进行的 Call，保证阻塞在网络层的请求真正停下来。
            if (job?.isCancelled == true) call.cancel()
        }
    }

    private fun openStream(part: File): OutputStream =
        try {
            openPartStream(part)
        } catch (io: IOException) {
            throw LocalStorageException("Cannot open ${part.name}: ${io.message}", io)
        }

    private fun writeChunk(stream: OutputStream, buf: ByteArray, length: Int, part: File) {
        try {
            stream.write(buf, 0, length)
        } catch (io: IOException) {
            throw LocalStorageException("Cannot write ${part.name}: ${io.message}", io)
        }
    }

    /** 显式关闭 .part 流：close 询 IOException 也属于本地存储失败，不得被当成源失败去回退。 */
    private fun closeStream(stream: OutputStream, part: File) {
        try {
            stream.close()
        } catch (io: IOException) {
            throw LocalStorageException("Cannot close ${part.name}: ${io.message}", io)
        }
    }

    /** 把 .part 晋升为正式文件并写入校验指纹；任何本地失败都不触发源回退。 */
    private fun promote(entry: LocalModelEntry, part: File, actualSha: String) {
        val target = fileOf(entry)
        try {
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
        } catch (io: IOException) {
            throw LocalStorageException("Cannot install ${target.name}: ${io.message}", io)
        }
        try {
            verifiedMarkerOf(entry).writeText(actualSha)
        } catch (io: IOException) {
            throw LocalStorageException("Cannot record verification for ${entry.id}: ${io.message}", io)
        }
    }

    private fun verifiedMarkerOf(entry: LocalModelEntry): File =
        File(dirOf(entry), "${entry.fileName}.verified")

    private fun cleanupPart(entry: LocalModelEntry) {
        File(dirOf(entry), "${entry.fileName}.part").delete()
    }

    /**
     * 空间不足（含无法得知可用空间的 0）都以 [LocalSpaceException] 结束，不开始写入；
     * 该异常不会被当成“这个源失败”，因此不会回退到下一个源。
     */
    private fun requireFreeSpace(dir: File, neededBytes: Long) {
        val usable = freeSpaceProvider(dir)
        if (usable <= 0L) {
            throw LocalSpaceException("Cannot verify free space for ${dir.absolutePath}")
        }
        val required = neededBytes.coerceAtLeast(0L) + minFreeSpaceBytes
        if (usable < required) {
            throw LocalSpaceException("Not enough free space: $usable bytes available, $required bytes required")
        }
    }

    companion object {
        /** 下载期间保留的最小空闲余量，避免把设备写满。 */
        const val DEFAULT_MIN_FREE_SPACE_BYTES: Long = 64L * 1024 * 1024
        private const val BUFFER_BYTES = 64 * 1024
        private const val SPACE_CHECK_INTERVAL_BYTES = 16L * 1024 * 1024
        private const val PROGRESS_INTERVAL_BYTES = 1024L * 1024
    }
}
