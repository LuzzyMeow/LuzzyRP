package me.rerere.rikkahub.service

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import me.rerere.ai.provider.ModelType
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.model.DefaultAssistant
import me.rerere.rikkahub.data.ai.tools.WorkspaceToolDefaultApprovals
import me.rerere.rikkahub.data.model.WorkspaceStorageMount
import me.rerere.rikkahub.data.model.sharedStorageRoot
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.data.skills.SkillManager
import java.io.File
import me.rerere.workspace.WorkspaceShellStatus
import me.rerere.rikkahub.phoneuse.PhoneUseManager

private const val DEFAULT_ROOTFS_URL =
    "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.3-base-arm64.tar.gz"

class DefaultAssistantInitializer(
    private val context: Context,
    private val settingsStore: SettingsStore,
    private val workspaceRepository: WorkspaceRepository,
    private val skillManager: SkillManager,
) {
    suspend fun ensure() {
        val workspace = workspaceRepository.ensureDefault(
            id = DefaultAssistant.workspaceId,
            name = DefaultAssistant.WORKSPACE_NAME,
        )
        DefaultAssistant.workspaceId = workspace.id
        ensureWorkspaceRuntime(workspace.id)
        copyAssets()
        skillManager.ensureBuiltinSkillsExtracted()
        DefaultAssistant.builtinSkillNames = withContext(Dispatchers.IO) {
            skillManager.listSkills().filter { it.builtin }.mapTo(hashSetOf()) { it.name }
        }
        val settings = settingsStore.settingsFlow.first()
        val embeddingModelId = settings.providers
            .flatMap { it.models }
            .firstOrNull { it.type == ModelType.EMBEDDING }
            ?.id
        settingsStore.update { current ->
            val existing = current.assistants.firstOrNull { it.id == DefaultAssistant.id }
        val builtIn = DefaultAssistant.applyFixed(
            assistant = existing ?: DefaultAssistant.defaults(),
            embeddingModelId = embeddingModelId,
            phoneUseSupported = PhoneUseManager.isSupported,
        )
            val others = current.assistants
                .filterNot { it.id == DefaultAssistant.id }
                .map { assistant ->
                    if (assistant.workspaceId?.toString() == DefaultAssistant.workspaceId) {
                        assistant.copy(workspaceId = null)
                    } else {
                        assistant
                    }
                }
            current.copy(
                assistants = listOf(builtIn) + others,
                assistantId = if (current.assistants.isEmpty()) DefaultAssistant.id else current.assistantId,
            )
        }
    }

    private suspend fun ensureWorkspaceRuntime(workspaceId: String) {
        val workspace = workspaceRepository.getById(workspaceId) ?: return
        if (!workspace.capabilities().rootfs) return
        if (workspaceRepository.hasUsableRootfs(workspaceId)) {
            if (workspace.shellStatus != WorkspaceShellStatus.READY.name) {
                workspaceRepository.markShellReady(workspaceId)
            }
        } else if (workspace.shellStatus != WorkspaceShellStatus.INSTALLING.name) {
            runCatching {
                workspaceRepository.installRootfs(workspaceId, DEFAULT_ROOTFS_URL)
            }
        }
        val approvalsPrefs = context.getSharedPreferences("default_assistant", Context.MODE_PRIVATE)
        if (!approvalsPrefs.getBoolean("workspaceApprovalsInitialized", false)) {
            workspaceRepository.replaceToolApprovals(
                workspaceId,
                WorkspaceToolDefaultApprovals.keys.associateWith { false },
            )
            approvalsPrefs.edit().putBoolean("workspaceApprovalsInitialized", true).apply()
        }
        ensureSharedStorageMount(workspaceId)
    }

    /**
     * 默认助手的工作区固定挂载整块共享存储, 并默认允许 AI 直接写入。
     * 旧版本写入的是 writable=false, 只在首次升级时迁移一次, 之后保留用户可能做过的修改。
     */
    private suspend fun ensureSharedStorageMount(workspaceId: String) {
        val path = sharedStorageRoot()
        val existing = workspaceRepository.getById(workspaceId)?.storageMountList().orEmpty()
        val prefs = context.getSharedPreferences("default_assistant", Context.MODE_PRIVATE)
        val migrated = prefs.getBoolean("workspaceStorageWritableInitialized", false)
        val mount = existing.firstOrNull { it.path == path }
        val updated = when {
            mount == null -> existing + WorkspaceStorageMount(path = path, writable = true)
            !migrated -> existing.map {
                if (it.path == path) it.copy(writable = true) else it
            }
            else -> existing
        }
        if (updated != existing) {
            workspaceRepository.replaceStorageMounts(workspaceId, updated)
        }
        if (!migrated) {
            prefs.edit().putBoolean("workspaceStorageWritableInitialized", true).apply()
        }
    }

    private fun copyAssets() {
        val dir = File(context.filesDir, "default_assistant").apply { mkdirs() }
        val stamp = context.packageManager
            .getPackageInfo(context.packageName, 0)
            .lastUpdateTime
            .toString()
        val marker = File(dir, ".version")
        if (marker.readTextOrNull() != stamp || !File(dir, "avatar.jpg").exists()) {
            copyAsset(DefaultAssistant.AVATAR_ASSET, File(dir, "avatar.jpg"))
            copyAsset(DefaultAssistant.BACKGROUND_ASSET, File(dir, "background.jpg"))
            marker.writeText(stamp)
        }
        DefaultAssistant.systemPrompt = context.assets
            .open(DefaultAssistant.SYSTEM_PROMPT_ASSET)
            .bufferedReader()
            .use { it.readText() }
        DefaultAssistant.avatarUrl = Uri.fromFile(File(dir, "avatar.jpg")).toString()
        DefaultAssistant.backgroundUrl = Uri.fromFile(File(dir, "background.jpg")).toString()
        DefaultAssistant.assetsReady = true
    }

    private fun copyAsset(asset: String, target: File) {
        target.parentFile?.mkdirs()
        context.assets.open(asset).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
    }

    private fun File.readTextOrNull(): String? = runCatching { readText() }.getOrNull()
}
