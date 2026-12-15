package me.rerere.rikkahub.di

import com.google.firebase.Firebase
import com.google.firebase.analytics.analytics
import com.google.firebase.crashlytics.crashlytics
import kotlinx.serialization.json.Json
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.ai.ChatRequestFactory
import me.rerere.rikkahub.data.ai.MemoryFileEmbeddingManager
import me.rerere.rikkahub.data.ai.tools.ChatToolFactory
import me.rerere.rikkahub.data.ai.tools.AgentWorkStore
import me.rerere.rikkahub.data.ai.rtk.RtkStatsStore
import me.rerere.rikkahub.data.ai.compaction.CompactionStatsStore
import me.rerere.rikkahub.data.ai.tools.local.LocalTools
import me.rerere.rikkahub.data.bilibili.AndroidBilibiliCookieStore
import me.rerere.rikkahub.data.bilibili.BilibiliCookieStore
import me.rerere.rikkahub.data.bilibili.BilibiliDataSource
import me.rerere.rikkahub.data.bilibili.BilibiliHttp
import me.rerere.rikkahub.data.bilibili.BilibiliRepository
import me.rerere.rikkahub.data.bilibili.BilibiliWbi
import me.rerere.rikkahub.data.bilibili.OkHttpBilibiliHttp
import me.rerere.rikkahub.data.event.AppEventBus
import me.rerere.rikkahub.phoneuse.PhoneUseManager
import me.rerere.rikkahub.service.BackgroundShellManager
import me.rerere.rikkahub.service.ChatFloatingTracker
import me.rerere.rikkahub.service.ChatNotificationManager
import me.rerere.rikkahub.service.ChatService
import me.rerere.rikkahub.service.DefaultAssistantInitializer
import me.rerere.rikkahub.service.MediaCreationService
import me.rerere.rikkahub.ui.floating.ChatFloatingWindows
import me.rerere.rikkahub.ui.pages.extensions.workspace.WorkspaceTerminalSessionManager
import me.rerere.rikkahub.utils.EmojiData
import me.rerere.rikkahub.utils.EmojiUtils
import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.rikkahub.utils.SoundEffectPlayer
import me.rerere.rikkahub.utils.UpdateChecker
import me.rerere.rikkahub.web.WebServerManager
import me.rerere.tts.provider.TTSManager
import org.koin.dsl.module

val appModule = module {
    single<Json> { JsonInstant }

    single {
        AppEventBus()
    }

    single {
        PhoneUseManager()
    }

    single<BilibiliCookieStore> { AndroidBilibiliCookieStore() }

    single { BilibiliWbi() }

    single<BilibiliHttp> { OkHttpBilibiliHttp(get()) }

    single<BilibiliDataSource> { BilibiliRepository(get(), get(), get()) }

    single {
        LocalTools(get(), get(), get(), get(), get(), get(), get())
    }

    single {
        UpdateChecker(
            client = get(),
            appScope = get(),
        )
    }

    single {
        AppScope()
    }

    single<EmojiData> {
        EmojiUtils.loadEmoji(get())
    }

    single {
        TTSManager(get())
    }

    single {
        Firebase.crashlytics
    }

    single {
        Firebase.analytics
    }

    single {
        SoundEffectPlayer(get())
    }

    single {
        WorkspaceTerminalSessionManager(get(), get(), get(), get())
    }

    // 生成通知与业务解耦：ChatService 只发事件，通知由这里消费；
    // createdAtStart 保证进程启动即订阅，否则后台生成的事件会因无订阅者而丢失
    single(createdAtStart = true) {
        ChatNotificationManager(
            context = get(),
            appScope = get(),
            eventBus = get(),
            settingsStore = get(),
        )
    }

    // ChatService 只在后台才用到，延迟创建
    single {
        ChatFloatingTracker(
            appScope = get(),
            lazyChatService = lazy { get() },
            settingsStore = get(),
        )
    }

    // 同上，进程启动即开始监听前后台切换
    single(createdAtStart = true) {
        ChatFloatingWindows(
            context = get(),
            appScope = get(),
            tracker = get(),
            phoneUseManager = get(),
            lazyChatService = lazy { get() },
        )
    }

    single {
        RtkStatsStore(get())
    }

    single {
        CompactionStatsStore(get())
    }

    single {
        AgentWorkStore(get())
    }

    single {
        me.rerere.rikkahub.data.ai.MemoryModeMigration(settingsStore = get(), memoryDao = get())
    }

    single {
        ChatToolFactory(
            context = get(),
            conversationRepository = get(),
            localTools = get(),
            mcpManager = get(),
            skillManager = get(),
            workspaceRepository = get(),
            backgroundShellManager = get(),
            memoryRepository = get(),
            rtkStats = get(),
            craftStore = get(),
            craftRunner = get(),
            craftCatalog = get(),
            agentWorkStore = get(),
        )
    }

    single {
        BackgroundShellManager(
            context = get(),
            workspaceRepository = get(),
        )
    }

    single {
        DefaultAssistantInitializer(
            context = get(),
            settingsStore = get(),
            workspaceRepository = get(),
            skillManager = get(),
        )
    }

    single {
        ChatRequestFactory(
            context = get(),
            providerManager = get(),
            usageRecorder = get(),
            chatToolFactory = get(),
            memoryManager = get(),
            memoryRepository = get(),
            memoryFileEmbeddingManager = get(),
            templateTransformer = get(),
            workspaceRepository = get(),
            compactionStats = get(),
        )
    }

    single {
        MemoryFileEmbeddingManager(
            providerManager = get(),
            repository = get(),
        )
    }

    single {
        ChatService(
            context = get(),
            appScope = get(),
            appEventBus = get(),
            settingsStore = get(),
            conversationRepo = get(),
            requestFactory = get(),
            memoryConsolidationScheduler = get(),
            rpMemoryManager = get(),
            rpMemoryRepository = get(),
            memoryRepository = get(),
            translationHandler = get(),
            metaGenerator = get(),
            mcpManager = get(),
            filesManager = get(),
            folderRepository = get(),
            backgroundShellManager = get(),
            compactionStats = get(),
        )
    }

    single {
        MediaCreationService(
            context = get(),
            appScope = get(),
            settingsStore = get(),
            repository = get(),
            manager = get(),
            remoteFileStore = get(),
            okHttpClient = get(),
        )
    }

    single {
        WebServerManager(
            context = get(),
            appScope = get(),
            chatService = get(),
            conversationRepo = get(),
            folderRepo = get(),
            settingsStore = get(),
            filesManager = get()
        )
    }
}
