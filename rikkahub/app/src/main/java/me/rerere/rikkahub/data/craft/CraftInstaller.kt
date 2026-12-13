package me.rerere.rikkahub.data.craft

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.rerere.workspace.RootfsInstallProgress
import me.rerere.workspace.RootfsInstaller
import okhttp3.OkHttpClient
import java.io.File
import java.security.MessageDigest

private const val TAG = "CraftInstaller"
private const val MIN_FREE_BYTES = 64L * 1024 * 1024

data class CraftInstallProgress(
    val appId: String,
    val stage: Stage,
    val bytesRead: Long = 0,
    val totalBytes: Long? = null,
    val extracted: Int = 0,
    val message: String? = null,
) {
    enum class Stage { DOWNLOADING, VERIFYING, EXTRACTING, SMOKE_TEST, DONE }
}

class CraftInstallException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class CraftBatchInstallResult(
    val installed: Int,
    val failed: Int,
    val lastError: String? = null,
)

internal data class CraftDiskEstimate(val requiredBytes: Long, val usedFallback: Boolean)

internal fun estimateInstallBytes(app: CraftApp, asset: CraftAsset): CraftDiskEstimate {
    val extracted = app.extractedBytes.takeIf { it > 0 }?.let { asset.size + it }
    return CraftDiskEstimate(
        requiredBytes = (extracted ?: (asset.size * 2.5).toLong()) + MIN_FREE_BYTES,
        usedFallback = extracted == null,
    )
}

class CraftInstaller internal constructor(
    private val store: CraftStore,
    private val httpClient: OkHttpClient,
    private val rootfsInstaller: RootfsInstaller,
    private val smokeRunner: suspend (CraftApp, File, String?) -> CraftProbeResult,
    private val downloader: CraftDownloader = OkHttpCraftDownloader(httpClient),
    private val invalidateCache: (String) -> Unit = {},
) {
    constructor(
        store: CraftStore,
        httpClient: OkHttpClient,
        rootfsInstaller: RootfsInstaller,
        smokeRunner: CraftSmokeRunner,
        invalidateCache: (String) -> Unit = {},
    ) : this(store, httpClient, rootfsInstaller, smokeRunner::run, invalidateCache = invalidateCache)

    private val _progress = MutableStateFlow<CraftInstallProgress?>(null)
    val progress: StateFlow<CraftInstallProgress?> = _progress.asStateFlow()
    private val installMutex = Mutex()

    suspend fun install(appId: String, workspaceId: String?) {
        installMutex.withLock {
            installLocked(appId, workspaceId)
        }
    }

    /** 逐个安装, 单个失败不影响后面的工具; 返回成功数量与最后一个错误。 */
    suspend fun installAll(appIds: List<String>, workspaceId: String?): CraftBatchInstallResult =
        installMutex.withLock {
            var installed = 0
            var lastError: String? = null
            for (id in appIds) {
                try {
                    installLocked(id, workspaceId)
                    installed++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    lastError = e.message ?: e.javaClass.simpleName
                }
            }
            CraftBatchInstallResult(installed = installed, failed = appIds.size - installed, lastError = lastError)
        }

    private suspend fun installLocked(appId: String, workspaceId: String?) {
        val app = store.manifest.value.apps.firstOrNull { it.id == appId }
            ?: throw CraftInstallException("清单里没有 $appId")
        val abi = store.abi()
        val sourceAsset = app.assetFor(abi)
            ?: throw CraftInstallException("${app.name} 没有 $abi 的安装包")
        val asset = sourceAsset.copy(mirrorUrls = app.effectiveMirrors(sourceAsset))
        requireDiskSpace(app, asset)

        val archive = File(store.downloadDir(), "${app.id}-${app.version}.tar.gz")
        val part = File(archive.parentFile, "${archive.name}.part")
        val staging = File(File(store.rootDir(), app.id), "${app.version}.staging")
        val target = store.appDir(app.id, app.version)
        val backup = File(File(store.rootDir(), app.id), "${app.version}.bak")
        var published = false
        var committed = false
        var succeeded = false
        try {
            staging.deleteRecursively()
            staging.mkdirs()
            _progress.value = CraftInstallProgress(
                app.id,
                CraftInstallProgress.Stage.DOWNLOADING,
                totalBytes = asset.size,
            )
            download(app, asset, part)
            if (archive.exists()) check(archive.delete()) { "无法替换旧安装包" }
            movePath(part, archive)
            verify(app, asset, archive)
            extract(app, staging, archive)
            File(staging, app.archiveEntry).setExecutable(true, false)
            target.parentFile?.mkdirs()
            if (target.exists()) {
                check(!backup.exists() || backup.deleteRecursively()) { "无法清理旧备份" }
                movePath(target, backup)
                published = true
            }
            published = true
            movePath(staging, target)
            val probe = smoke(app, target, workspaceId)
            check(probe.skipped || (probe.versionOk && probe.commandCount > 0)) {
                "${app.name} 探测失败: --version 或命令表无效"
            }
            store.update { state ->
                state.copy(
                    installed = state.installed + (
                        app.id to InstalledCraft(
                            version = app.version,
                            abi = abi,
                            installedAt = System.currentTimeMillis(),
                            sizeBytes = directorySize(target),
                            smokeSkipped = probe.skipped,
                            commandCount = probe.commandCount,
                            probe = if (probe.skipped) CraftProbeStatus.PENDING else CraftProbeStatus.PASSED,
                        )
                        )
                )
            }
            committed = true
            runCatching { backup.deleteRecursively() }
            runCatching { cleanupOldVersions(app.id, app.version) }
            runCatching { cleanupCache(app.id) }
            runCatching { invalidateCache(app.id) }
            _progress.value = CraftInstallProgress(app.id, CraftInstallProgress.Stage.DONE)
            succeeded = true
        } catch (e: CancellationException) {
            rollbackAfterFailure(e, staging, target, backup, published, committed)
            throw e
        } catch (e: CraftInstallException) {
            rollbackAfterFailure(e, staging, target, backup, published, committed)
            throw e
        } catch (e: Throwable) {
            rollbackAfterFailure(e, staging, target, backup, published, committed)
            runCatching { Log.e(TAG, "install ${app.id} failed", e) }
            throw CraftInstallException("${app.name} 安装失败: ${e.message}", e)
        } finally {
            if (!succeeded) part.delete()
            _progress.value = null
            if (succeeded) archive.delete()
        }
    }

    suspend fun uninstall(appId: String) {
        installMutex.withLock {
            withContext(Dispatchers.IO) {
                File(store.rootDir(), appId).deleteRecursively()
                cleanupCache(appId)
                store.downloadDir().listFiles()?.forEach { file ->
                    if (file.name.startsWith("$appId-")) file.delete()
                }
            }
            runCatching { invalidateCache(appId) }
            store.update { it.copy(installed = it.installed - appId) }
        }
    }

    private suspend fun rollbackAfterFailure(
        error: Throwable,
        staging: File,
        target: File,
        backup: File,
        published: Boolean,
        committed: Boolean,
    ) {
        withContext(NonCancellable) {
            runCatching { rollbackInstall(staging, target, backup, published, committed) }
                .onFailure { error.addSuppressed(it) }
        }
    }

    private fun requireDiskSpace(app: CraftApp, asset: CraftAsset) {
        val available = store.rootDir().usableSpace
        if (available <= 0) return
        val estimate = estimateInstallBytes(app, asset)
        if (estimate.usedFallback) runCatching { Log.w(TAG, "${app.id} 未提供 extractedBytes, 按归档 2.5 倍估算磁盘") }
        if (available < estimate.requiredBytes) {
            throw CraftInstallException(
                "磁盘空间不足: 需要 ${estimate.requiredBytes / 1024 / 1024} MB, 可用 ${available / 1024 / 1024} MB"
            )
        }
    }

    private suspend fun download(app: CraftApp, asset: CraftAsset, target: File) {
        downloader.download(asset, target) { bytesRead, totalBytes ->
            _progress.value = CraftInstallProgress(
                appId = app.id,
                stage = CraftInstallProgress.Stage.DOWNLOADING,
                bytesRead = bytesRead,
                totalBytes = totalBytes ?: asset.size,
            )
        }
    }

    private suspend fun verify(app: CraftApp, asset: CraftAsset, archive: File) = withContext(Dispatchers.IO) {
        _progress.value = CraftInstallProgress(
            app.id, CraftInstallProgress.Stage.VERIFYING, totalBytes = archive.length(),
        )
        val digest = MessageDigest.getInstance("SHA-256")
        archive.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actual.equals(asset.sha256, ignoreCase = true)) {
            throw CraftInstallException(
                "${app.name} 校验失败: 期望 ${asset.sha256.take(12)}… 实际 ${actual.take(12)}…"
            )
        }
    }

    private suspend fun extract(app: CraftApp, staging: File, archive: File) = withContext(Dispatchers.IO) {
        _progress.value = CraftInstallProgress(app.id, CraftInstallProgress.Stage.EXTRACTING)
        val keep = setOf("NOTICE", "ATTRIBUTION.md", "README.md", "LICENSE-MIT", "LICENSE-APACHE")
        rootfsInstaller.extractArchive(
            archive = archive,
            targetDir = staging,
            nameFilter = { raw ->
                val name = raw.removePrefix("./")
                val base = name.substringAfterLast('/')
                // 归档顶层带 <app>-<version>-<os>-<arch>/ 目录, 只按文件名比对, 不能按完整路径
                val entry = name == app.archiveEntry || base == app.archiveEntry.substringAfterLast('/')
                entry || base in keep || base.startsWith("OFL-")
            },
            onProgress = { progress ->
                if (progress.stage == me.rerere.workspace.RootfsInstallStage.EXTRACTING) {
                    reportExtract(app.id, progress)
                }
            },
        )
        flatten(staging)
        if (!File(staging, app.archiveEntry).isFile) {
            throw CraftInstallException("${app.name} 归档里没找到 ${app.archiveEntry}")
        }
    }

    private fun reportExtract(appId: String, progress: RootfsInstallProgress) {
        _progress.value = CraftInstallProgress(
            appId = appId,
            stage = CraftInstallProgress.Stage.EXTRACTING,
            extracted = progress.entriesExtracted,
            message = progress.currentEntry,
        )
    }

    private fun movePath(source: File, target: File) {
        if (source.renameTo(target)) return
        if (source.isDirectory) {
            source.copyRecursively(target, overwrite = true)
            check(source.deleteRecursively()) { "无法移动 ${source.name}" }
        } else {
            source.copyTo(target, overwrite = true)
            check(source.delete()) { "无法移动 ${source.name}" }
        }
    }

    private fun flatten(staging: File) {
        val children = staging.listFiles().orEmpty()
        if (children.size != 1 || !children[0].isDirectory) return
        val inner = children[0]
        val flattened = File(staging, ".flatten-${System.nanoTime()}")
        check(inner.renameTo(flattened)) { "无法整理归档目录" }
        flattened.listFiles().orEmpty().forEach { child ->
            val dest = File(staging, child.name)
            if (dest.exists()) dest.deleteRecursively()
            check(child.renameTo(dest)) { "无法移动 ${child.name}" }
        }
        flattened.deleteRecursively()
    }

    private fun rollbackInstall(
        staging: File,
        target: File,
        backup: File,
        published: Boolean,
        committed: Boolean,
    ) {
        staging.deleteRecursively()
        if (!published || committed) return
        target.deleteRecursively()
        if (backup.exists()) movePath(backup, target)
    }

    private suspend fun smoke(app: CraftApp, target: File, workspaceId: String?): CraftProbeResult {
        _progress.value = CraftInstallProgress(
            app.id, CraftInstallProgress.Stage.SMOKE_TEST, message = "验证 CLI 与命令表",
        )
        return smokeRunner(app, File(target, app.archiveEntry), workspaceId)
    }

    private fun cleanupOldVersions(appId: String, keepVersion: String) {
        val semanticVersion = Regex("^\\d+\\.\\d+\\.\\d+(?:-[0-9A-Za-z.-]+)?(?:\\+[0-9A-Za-z.-]+)?$")
        File(store.rootDir(), appId).listFiles()?.forEach { child ->
            if (child.isDirectory && child.name != keepVersion && semanticVersion.matches(child.name)) {
                child.deleteRecursively()
            }
        }
    }

    private fun cleanupCache(appId: String) {
        store.cacheDir().listFiles()
            ?.filter { it.name.startsWith("$appId-") && it.name.endsWith(".json") }
            ?.forEach { it.delete() }
    }

    private fun directorySize(dir: File): Long =
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
