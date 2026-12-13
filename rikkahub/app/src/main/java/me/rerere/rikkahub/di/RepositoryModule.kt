package me.rerere.rikkahub.di

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.craft.CraftCatalog
import me.rerere.rikkahub.data.craft.CraftInstaller
import me.rerere.rikkahub.data.craft.CraftRunner
import me.rerere.rikkahub.data.craft.CraftSmokeRunner
import me.rerere.rikkahub.data.craft.CraftStore
import me.rerere.rikkahub.data.craft.CraftUpdateChecker
import me.rerere.rikkahub.data.craft.CraftWorkspaceCleanup
import me.rerere.rikkahub.data.craft.PythonRuntimeManager
import me.rerere.rikkahub.data.files.FileFolders
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.FavoriteRepository
import me.rerere.rikkahub.data.repository.FilesRepository
import me.rerere.rikkahub.data.repository.FolderRepository
import me.rerere.rikkahub.data.repository.GenMediaRepository
import me.rerere.rikkahub.data.repository.MediaCreationRepository
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.data.repository.MemoryEmbeddingRepository
import me.rerere.rikkahub.data.repository.MemoryFactSourceRepository
import me.rerere.rikkahub.data.repository.TranslationHistoryRepository
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.data.skills.SkillManager
import me.rerere.rikkahub.data.sync.importer.DeepSeekMigrator
import me.rerere.workspace.ProotShellRunner
import me.rerere.workspace.RootfsInstaller
import me.rerere.workspace.WorkspaceBindMount
import me.rerere.workspace.WorkspaceManager
import me.rerere.workspace.ssh.SshConnectionPool
import org.koin.dsl.module
import org.koin.dsl.onClose
import java.io.File

val repositoryModule = module {
    single {
        ConversationRepository(get(), get(), get(), get(), get(), get())
    }

    single {
        FolderRepository(get(), get())
    }

    single {
        MemoryEmbeddingRepository(get())
    }

    single {
        MemoryFactSourceRepository(get())
    }

    single {
        MemoryRepository(get(), get(), get())
    }

    single {
        TranslationHistoryRepository(get())
    }

    single {
        GenMediaRepository(get())
    }

    single {
        MediaCreationRepository(context = get(), database = get(), dao = get(), json = get())
    }

    single {
        FilesRepository(get())
    }

    single {
        FavoriteRepository(get())
    }

    single {
        val context: Context = get()
        WorkspaceManager(
            baseDir = File(context.filesDir, "workspaces"),
            shellRunner = ProotShellRunner(
                nativeLibraryDir = File(context.applicationInfo.nativeLibraryDir),
            ),
            // 同一份挂载表同时用于 PRoot 的 -b 参数 (命令执行与终端)、文件工具的路径解析和写入审批, 避免多处漂移
            bindMounts = listOf(
                WorkspaceBindMount(
                    source = File(context.filesDir, FileFolders.SKILLS).apply { mkdirs() },
                    target = "/skills",
                    writable = true,
                ),
                WorkspaceBindMount(
                    source = File(context.filesDir, FileFolders.BUILTIN_SKILLS).apply { mkdirs() },
                    target = "/builtin_skills",
                ),
                WorkspaceBindMount(
                    source = File(context.filesDir, FileFolders.TOOL_OUTPUTS).apply { mkdirs() },
                    target = "/tool_outputs",
                ),
                WorkspaceBindMount(
                    source = File(context.filesDir, FileFolders.UPLOAD).apply { mkdirs() },
                    target = "/upload",
                ),
                // Craft CLI 全局共享一份, Rootfs 内只读; 安装与升级由宿主机侧负责
                WorkspaceBindMount(
                    source = File(context.filesDir, FileFolders.CRAFT).apply { mkdirs() },
                    target = "/craft",
                ),
                // 按需安装的 Python 运行时全局共享一份, Rootfs 内只读挂载至 /python
                WorkspaceBindMount(
                    source = File(context.filesDir, "python").apply { mkdirs() },
                    target = "/python",
                ),
                // 可写用户/模型自定义字体目录, 挂载至 /usr/local/share/fonts 供自由安装字体与排版
                WorkspaceBindMount(
                    source = File(context.filesDir, "fonts").apply { mkdirs() },
                    target = "/usr/local/share/fonts",
                    writable = true,
                ),
            ) + listOfNotNull(
                // 挂载 Android 系统字体目录(含中文字体), 供 Craft PDF/图片渲染与 Python 绘图自动发现
                File("/system/fonts").takeIf { it.isDirectory }?.let { fontsDir ->
                    WorkspaceBindMount(
                        source = fontsDir,
                        target = "/usr/share/fonts/android",
                    )
                },
                File("/system/fonts").takeIf { it.isDirectory }?.let { fontsDir ->
                    WorkspaceBindMount(
                        source = fontsDir,
                        target = "/system/fonts",
                    )
                },
            ),
        )
    }

    single {
        RootfsInstaller(get())
    }

    single {
        CraftStore(get())
    }

    single {
        PythonRuntimeManager(get(), get())
    }

    single {
        CraftRunner(get())
    }

    single {
        CraftCatalog(get(), get())
    }

    single {
        CraftSmokeRunner(get())
    }

    single {
        CraftUpdateChecker(get(), get())
    }

    single(createdAtStart = true) {
        CraftWorkspaceCleanup(get(), get()).also { cleaner ->
            get<AppScope>().launch(Dispatchers.IO) {
                runCatching { cleaner.cleanupAll() }
            }
        }
    }

    single {
        CraftInstaller(
            store = get<CraftStore>(),
            httpClient = get(),
            rootfsInstaller = get<RootfsInstaller>(),
            smokeRunner = get<CraftSmokeRunner>(),
            invalidateCache = get<CraftCatalog>()::invalidate,
        )
    }

    single {
        SshConnectionPool()
    } onClose { it?.close() }

    single {
        WorkspaceRepository(get(), get(), get(), get(), get())
    }

    single {
        FilesManager(get(), get(), get())
    }

    single {
        SkillManager(get(), get())
    }

    single {
        DeepSeekMigrator(get(), get(), get(), get())
    }
}
