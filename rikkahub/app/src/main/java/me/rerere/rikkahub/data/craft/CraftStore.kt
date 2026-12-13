package me.rerere.rikkahub.data.craft

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import me.rerere.rikkahub.utils.JsonInstant
import java.io.File

@Serializable
data class CraftState(
    val installed: Map<String, InstalledCraft> = emptyMap(),
    val lastCheckAt: Long = 0L,
    val remoteEtag: String? = null,
) {
    fun versionOf(appId: String): String? = installed[appId]?.version

    fun isInstalled(appId: String): Boolean = installed.containsKey(appId)
}

@Serializable
data class InstalledCraft(
    val version: String,
    val abi: String,
    val installedAt: Long,
    val sizeBytes: Long,
    val smokeSkipped: Boolean = false,
    val commandCount: Int = 0,
    val probe: CraftProbeStatus = CraftProbeStatus.PENDING,
)

@Serializable
enum class CraftProbeStatus { PENDING, PASSED, FAILED }

class CraftManifestStateFlow private constructor(
    private val delegate: StateFlow<CraftManifest>,
) : StateFlow<CraftManifest> by delegate {
    val apps: List<CraftApp> get() = value.apps

    companion object {
        fun from(flow: StateFlow<CraftManifest>): CraftManifestStateFlow = CraftManifestStateFlow(flow)
    }
}

class CraftStore private constructor(
    private val root: File,
    private val manifestLoader: () -> CraftManifest,
    private val providedAbi: String?,
    private val validateManifest: Boolean,
) {
    constructor(context: Context) : this(File(context.filesDir, DIR_NAME), { loadManifest(context) }, null, true)

    internal constructor(root: File, manifest: CraftManifest, abi: String) : this(root, { manifest }, abi, false)

    private val stateFile = File(root, STATE_FILE)
    private val mutex = Mutex()

    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<CraftState> = _state.asStateFlow()

    private val _manifest = MutableStateFlow(loadManifest())
    val manifest: CraftManifestStateFlow = CraftManifestStateFlow.from(_manifest.asStateFlow())

    fun appDir(appId: String, version: String): File = File(File(root, appId), version)

    fun cliFile(appId: String, version: String): File? {
        val app = manifest.value.apps.firstOrNull { it.id == appId } ?: return null
        return File(appDir(appId, version), app.archiveEntry)
    }

    fun cacheDir(): File = File(root, CACHE_DIR).apply { mkdirs() }

    fun downloadDir(): File = File(root, DOWNLOAD_DIR).apply { mkdirs() }

    fun rootDir(): File = root.apply { mkdirs() }

    internal fun remoteManifestFile(): File = File(rootDir(), REMOTE_MANIFEST_FILE)

    fun abi(): String = providedAbi ?: android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"

    fun installedApp(appId: String): CraftApp? {
        val installed = _state.value.installed[appId] ?: return null
        val app = manifest.value.apps.firstOrNull { it.id == appId } ?: return null
        return app.copy(version = installed.version)
    }

    fun updateAvailable(app: CraftApp): String? {
        val installed = _state.value.versionOf(app.id) ?: return null
        return app.version.takeIf { compareCraftVersions(it, installed) > 0 }
    }

    suspend fun update(transform: (CraftState) -> CraftState): CraftState = mutex.withLock {
        val next = transform(_state.value)
        withContext(NonCancellable + Dispatchers.IO) {
            writeAtomic(stateFile, JsonInstant.encodeToString(next))
        }
        _state.value = next
        next
    }

    internal suspend fun applyRemoteManifest(remote: CraftManifest): CraftManifest {
        remote.validate()
        val merged = mergeCraftManifests(manifest.value, remote)
        withContext(NonCancellable + Dispatchers.IO) {
            writeAtomic(remoteManifestFile(), JsonInstant.encodeToString(remote))
            writeAtomic(File(rootDir(), MANIFEST_FILE), JsonInstant.encodeToString(merged))
        }
        _manifest.value = merged
        return merged
    }

    private fun loadState(): CraftState {
        if (!stateFile.isFile) return CraftState()
        return runCatching {
            JsonInstant.decodeFromString<CraftState>(stateFile.readText())
        }.getOrElse { CraftState() }
    }

    private fun loadManifest(): CraftManifest {
        val builtIn = runCatching {
            manifestLoader().also { if (validateManifest) it.validate() }
        }.getOrElse { CraftManifest() }
        val remote = runCatching {
            remoteManifestFile().takeIf { it.isFile }?.let {
                JsonInstant.decodeFromString<CraftManifest>(it.readText()).also { manifest -> manifest.validate() }
            }
        }.getOrNull()
        val merged = remote?.let { mergeCraftManifests(builtIn, it) } ?: builtIn
        runCatching { writeAtomic(File(rootDir(), MANIFEST_FILE), JsonInstant.encodeToString(merged)) }
        return merged
    }

    private fun writeAtomic(file: File, text: String) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(text)
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
    }

    private companion object {
        fun loadManifest(context: Context): CraftManifest = runCatching {
            context.assets.open("craft/$MANIFEST_FILE").bufferedReader().use { it.readText() }
                .let { JsonInstant.decodeFromString<CraftManifest>(it) }
        }.getOrElse { CraftManifest() }

        const val DIR_NAME = "craft"
        const val MANIFEST_FILE = "manifest.json"
        const val REMOTE_MANIFEST_FILE = "manifest.remote.json"
        const val STATE_FILE = "state.json"
        const val CACHE_DIR = "cache"
        const val DOWNLOAD_DIR = ".download"
    }
}

internal fun mergeCraftManifests(builtIn: CraftManifest, remote: CraftManifest): CraftManifest {
    val merged = builtIn.apps.associateBy { it.id }.toMutableMap()
    remote.apps.forEach { app ->
        val current = merged[app.id]
        if (current == null || compareCraftVersions(app.version, current.version) > 0) merged[app.id] = app
    }
    return CraftManifest(schemaVersion = 1, generatedAt = remote.generatedAt, apps = CraftApps.all.mapNotNull(merged::get))
}

internal fun compareCraftVersions(left: String, right: String): Int {
    val leftParts = versionParts(left)
    val rightParts = versionParts(right)
    val count = maxOf(leftParts.first.size, rightParts.first.size)
    for (index in 0 until count) {
        val a = leftParts.first.getOrNull(index)?.toIntOrNull() ?: 0
        val b = rightParts.first.getOrNull(index)?.toIntOrNull() ?: 0
        if (a != b) return a.compareTo(b)
    }
    val leftPre = leftParts.second
    val rightPre = rightParts.second
    if (leftPre == null && rightPre != null) return 1
    if (leftPre != null && rightPre == null) return -1
    return leftPre.orEmpty().compareTo(rightPre.orEmpty(), ignoreCase = true)
}

private fun versionParts(version: String): Pair<List<String>, String?> {
    val value = version.substringBefore('+')
    val prerelease = value.substringAfter('-', "").takeIf { it.isNotEmpty() }
    val core = value.substringBefore('-')
    return core.split('.') to prerelease
}
