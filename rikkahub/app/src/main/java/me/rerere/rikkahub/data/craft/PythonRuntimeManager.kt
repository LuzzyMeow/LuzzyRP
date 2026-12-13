package me.rerere.rikkahub.data.craft

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File

sealed interface PythonRuntimeState {
    data object NotInstalled : PythonRuntimeState
    data class Installing(val progress: Float?, val message: String) : PythonRuntimeState
    data class Installed(val version: String, val sizeBytes: Long) : PythonRuntimeState
    data class Failed(val reason: String) : PythonRuntimeState
}

class PythonRuntimeManager(
    private val context: Context,
    okHttpClient: OkHttpClient,
) {
    private val downloader: CraftDownloader = OkHttpCraftDownloader(okHttpClient)
    private val mutex = Mutex()
    private val installDir = File(context.filesDir, "python")
    private val markerFile = File(installDir, ".version")

    private val _state = MutableStateFlow<PythonRuntimeState>(readInitialState())
    val state: StateFlow<PythonRuntimeState> = _state.asStateFlow()

    private fun readInitialState(): PythonRuntimeState {
        val bin = File(installDir, "bin/python3")
        if (!bin.isFile) return PythonRuntimeState.NotInstalled
        val ver = runCatching { markerFile.readText().trim() }.getOrNull().orEmpty().ifBlank { PYTHON_VERSION }
        val size = dirSize(installDir)
        return PythonRuntimeState.Installed(ver, size)
    }

    fun isInstalled(): Boolean = File(installDir, "bin/python3").isFile

    suspend fun install(): Result<Unit> = mutex.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                val arch = abiArch()
                val url = downloadUrlForArch(arch)
                val cacheDir = File(context.cacheDir, "python-runtime").apply { mkdirs() }
                val archive = File(cacheDir, "python-$PYTHON_VERSION.tar.gz")
                _state.value = PythonRuntimeState.Installing(0f, "正在下载 Python $PYTHON_VERSION…")
                downloader.download(
                    asset = CraftAsset(
                        url = url,
                        sha256 = SHA256_BY_ARCH.getValue(arch),
                        size = 0L,
                    ),
                    target = archive,
                    onProgress = { read, total ->
                        val p = if (total != null && total > 0L) (read.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                        _state.value = PythonRuntimeState.Installing(p, "正在下载 Python $PYTHON_VERSION…")
                    },
                )
                _state.value = PythonRuntimeState.Installing(null, "正在解压 Python $PYTHON_VERSION…")
                val staging = File(context.filesDir, "python.staging")
                staging.deleteRecursively()
                staging.mkdirs()
                extractTarGz(archive, staging)
                archive.delete()

                val binDir = File(staging, "bin")
                check(File(binDir, "python3").isFile) { "解压后未找到 bin/python3" }
                binDir.listFiles()?.forEach { it.setExecutable(true, false) }
                File(staging, ".version").writeText(PYTHON_VERSION)

                val backup = File(context.filesDir, "python.backup")
                backup.deleteRecursively()
                if (installDir.exists()) {
                    installDir.renameTo(backup)
                }
                if (!staging.renameTo(installDir)) {
                    if (backup.exists()) backup.renameTo(installDir)
                    error("无法切换到新 Python 目录")
                }
                backup.deleteRecursively()
                _state.value = PythonRuntimeState.Installed(PYTHON_VERSION, dirSize(installDir))
            }.onFailure { err ->
                _state.value = PythonRuntimeState.Failed(err.message ?: "Python 安装失败")
            }
        }
    }

    suspend fun uninstall() = mutex.withLock {
        withContext(Dispatchers.IO) {
            installDir.deleteRecursively()
            installDir.mkdirs()
            _state.value = PythonRuntimeState.NotInstalled
        }
    }

    private fun extractTarGz(archive: File, targetDir: File) {
        // Android 自带的 toybox tar 不支持 --strip-components，先完整解压再去掉唯一的顶层目录
        val process = ProcessBuilder(
            "tar", "-xzf", archive.absolutePath, "-C", targetDir.absolutePath
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        val code = process.waitFor()
        check(code == 0) { "解压 Python 失败 (exit=$code): ${output.take(300)}" }
        flattenSingleDir(targetDir)
    }

    private fun flattenSingleDir(dir: File) {
        val children = dir.listFiles().orEmpty()
        if (children.size != 1 || !children[0].isDirectory) return
        val inner = children[0]
        val temp = File(dir, ".flatten-${System.nanoTime()}")
        if (!inner.renameTo(temp)) return
        temp.listFiles().orEmpty().forEach { child ->
            val dest = File(dir, child.name)
            if (dest.exists()) dest.deleteRecursively()
            child.renameTo(dest)
        }
        temp.deleteRecursively()
    }

    private fun abiArch(): String {
        val abis = Build.SUPPORTED_ABIS.orEmpty()
        return when {
            abis.any { it.contains("arm64") } -> "aarch64"
            abis.any { it.contains("x86_64") } -> "x86_64"
            else -> "aarch64"
        }
    }

    private fun downloadUrlForArch(arch: String): String =
        "https://github.com/astral-sh/python-build-standalone/releases/download/$RELEASE_TAG/cpython-$PYTHON_VERSION+$RELEASE_TAG-$arch-unknown-linux-gnu-install_only_stripped.tar.gz"

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    companion object {
        const val PYTHON_VERSION = "3.12.9"
        // 安装包约 17 MB，用于「一键下载全部」在未安装时预估体积
        const val APPROX_DOWNLOAD_BYTES = 18L * 1024 * 1024
        private const val RELEASE_TAG = "20250317"
        private val SHA256_BY_ARCH = mapOf(
            "aarch64" to "0354f70e7d3e2d0c36308edc1815c563d9bae1a3221830f7e222f6bb0a7e1a3a",
            "x86_64" to "a36bc60c38fe146e908e2e71fc21266c8558b24a9407226b1d887212839437ef",
        )
    }
}
