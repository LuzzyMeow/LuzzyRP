package me.rerere.rikkahub.data.datastore

import me.rerere.ai.provider.ModelType
import me.rerere.ai.provider.ProviderSetting
import me.rerere.rikkahub.data.ai.tools.local.LocalToolOption
import me.rerere.rikkahub.data.model.AssistantMemoryMode
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.data.model.DefaultAssistant
import me.rerere.rikkahub.data.model.LuzzyExtraPresets
import me.rerere.rikkahub.data.model.LuzzyPresetRules
import me.rerere.rikkahub.data.model.LuzzyRpPresets
import me.rerere.rikkahub.data.model.NarrativePerspective
import me.rerere.rikkahub.data.model.normalized
import me.rerere.rikkahub.phoneuse.PhoneUseManager
import me.rerere.search.SearchServiceOptions

/** 读盘后和每次修改后都要过一遍，保证内存里的设置始终是规整的。 */
internal fun Settings.normalized(phoneUseSupported: Boolean = PhoneUseManager.isSupported): Settings =
    withBuiltInDefaults(phoneUseSupported).withoutInvalidReferences().withValuesInRange()

// 补齐缺失的内置提供商/助手/TTS，内置提供商和推荐提供商的描述信息始终以代码里的为准
internal fun Settings.withBuiltInDefaults(phoneUseSupported: Boolean = PhoneUseManager.isSupported): Settings {
    var providers = this.providers.ifEmpty { DEFAULT_PROVIDERS }.toMutableList()
    providers.removeAll { provider ->
        provider.id in LEGACY_DEFAULT_PROVIDER_IDS &&
            provider.models.isEmpty() &&
            (provider as? ProviderSetting.ApiKey)?.apiKey.isNullOrBlank() == true
    }
    DEFAULT_PROVIDERS.forEach { defaultProvider ->
        if (providers.none { it.id == defaultProvider.id }) {
            providers.add(defaultProvider.copyProvider())
        }
    }
    providers = providers.map { provider ->
        val defaultProvider = DEFAULT_PROVIDERS.find { it.id == provider.id }
        val recommendedProvider = RECOMMENDED_PROVIDERS.find { it.id == provider.id }
        when {
            defaultProvider != null -> provider.copyProvider(
                builtIn = defaultProvider.builtIn,
                description = defaultProvider.description,
                shortDescription = defaultProvider.shortDescription,
            )

            // 描述不落盘，从推荐列表添加的提供商读盘后按 id 补回
            recommendedProvider != null -> provider.copyProvider(
                description = recommendedProvider.description,
                shortDescription = recommendedProvider.shortDescription,
            )

            else -> provider
        }
    }.toMutableList()
    val assistants = this.assistants.filterNot {
        it.id in LEGACY_DEFAULT_ASSISTANT_IDS && !it.isBuiltIn
    }
    val filteredModeInjections = this.modeInjections
        .filterNot(LuzzyPresetRules::isRemoved)
    val hasLuzzyPresets = filteredModeInjections.any {
        it.id in LuzzyRpPresets.allIds && it.id !in LuzzyPresetRules.hiddenInLists
    }
    val baseModeInjections = LuzzyPresetRules.ensurePerspectiveAwarePresets(filteredModeInjections)
    val modeInjections = if (hasLuzzyPresets) {
        LuzzyExtraPresets.merge(
            LuzzyRpPresets.applyPerspective(baseModeInjections, displaySetting.userNarrativePerspective)
        )
    } else {
        LuzzyExtraPresets.merge(
            baseModeInjections + LuzzyRpPresets.applyPerspective(
                LuzzyRpPresets.all,
                displaySetting.userNarrativePerspective,
            )
        )
    }
    val assistantsWithLuzzyPresets = (if (hasLuzzyPresets) {
        assistants.map { it.copy(useGlobalMemory = false) }
    } else {
        assistants.map { assistant ->
            assistant.copy(
                modeInjectionIds = assistant.modeInjectionIds + LuzzyRpPresets.allIds,
                useGlobalMemory = false,
            )
        }
    }).map { assistant ->
        if (assistant.rpToolsDefaultVersion < 1) {
            assistant.copy(
                localTools = (assistant.localTools + LocalToolOption.RpGrep + LocalToolOption.RpRandom).distinct(),
                rpToolsDefaultVersion = 1,
            )
        } else {
            assistant
        }
    }.map { assistant ->
        if (assistant.luzzyPresetVersion < 1) {
            assistant.copy(
                modeInjectionIds = assistant.modeInjectionIds + LuzzyExtraPresets.luzzyId,
                luzzyPresetVersion = 1,
            )
        } else {
            assistant
        }
    }
    val defaultEmbeddingModelId = providers
        .flatMap { it.models }
        .firstOrNull { it.type == ModelType.EMBEDDING }
        ?.id
    val normalizedAssistants = assistantsWithLuzzyPresets.map { assistant ->
        when {
            assistant.isBuiltIn && DefaultAssistant.assetsReady ->
                DefaultAssistant.applyFixed(
                    assistant,
                    defaultEmbeddingModelId,
                    phoneUseSupported = phoneUseSupported,
                )
            // 旧角色在建卡时没有选过类别，保持 RP 并标记为已选定（默认助手仍需先补齐资源）
            !assistant.isBuiltIn && !assistant.memoryModeChosen -> assistant.copy(
                memoryMode = AssistantMemoryMode.RP,
                memoryModeChosen = true,
            )

            !assistant.isBuiltIn && assistant.workspaceId?.toString() == DefaultAssistant.workspaceId ->
                assistant.copy(workspaceId = null)

            else -> assistant
        }
    }.map { assistant ->
        if (assistant.isBuiltIn && !phoneUseSupported) {
            assistant.copy(localTools = assistant.localTools - LocalToolOption.PhoneUse)
        } else {
            assistant
        }
    }.sortedByDescending { it.isBuiltIn }
    val replaceLegacyBingDefault = this.searchServices.size == 1 &&
        this.searchServices.single() is SearchServiceOptions.BingLocalOptions
    val searchServices = if (replaceLegacyBingDefault) {
        listOf(SearchServiceOptions.AnysearchOptions()) + this.searchServices
    } else {
        this.searchServices
    }
    val ttsProviders = this.ttsProviders.ifEmpty { DEFAULT_TTS_PROVIDERS }.toMutableList()
    DEFAULT_TTS_PROVIDERS.forEach { defaultTTSProvider ->
        if (ttsProviders.none { provider -> provider.id == defaultTTSProvider.id }) {
            ttsProviders.add(defaultTTSProvider.copyProvider())
        }
    }
    // 升级前已经填过用户信息的，补上引导完成标记，不再弹首次设置
    val normalizedDisplaySetting = displaySetting.migratedFirstSetupFlag()
    return copy(
        displaySetting = normalizedDisplaySetting,
        providers = providers,
        assistants = normalizedAssistants,
        ttsProviders = ttsProviders,
        modeInjections = modeInjections,
        searchServices = searchServices,
        searchServiceSelected = if (replaceLegacyBingDefault) 0 else searchServiceSelected,
    )
}

// 旧设置没有引导标记；填过任一项用户信息就视为已完成，升级后不再重复弹出
private fun DisplaySetting.migratedFirstSetupFlag(): DisplaySetting {
    if (userSetupShown || !hasUserProfile()) return this
    return copy(userSetupShown = true)
}

private fun DisplaySetting.hasUserProfile(): Boolean =
    userNickname.isNotBlank() ||
        userAvatar != Avatar.Dummy ||
        userPreferences.isNotBlank() ||
        userDescription.isNotBlank() ||
        userNarrativePerspective != NarrativePerspective.SECOND_PERSON

// 去重并清理无效引用
internal fun Settings.withoutInvalidReferences(): Settings {
    val settings = this
    val validMcpServerIds = settings.mcpServers.map { it.id }.toSet()
    val validModeInjectionIds = settings.modeInjections.map { it.id }.toSet()
    val validLorebookIds = settings.lorebooks.map { it.id }.toSet()
    val validQuickMessageIds = settings.quickMessages.map { it.id }.toSet()
    val validUiScriptIds = settings.uiScripts.map { it.id }.toSet()
    val validModelIds by lazy { settings.providers.flatMap { it.models }.mapTo(HashSet()) { it.id } }
    val asrProviders = settings.asrProviders.distinctBy { it.id }
    return settings.copy(
        // 选中的助手被删除后改选第一个，避免直接读 assistantId 的地方拿到失效的 ID
        assistantId = settings.assistantId
            .takeIf { id -> settings.assistants.any { it.id == id } }
            ?: settings.assistants.firstOrNull()?.id
            ?: settings.assistantId,
        providers = settings.providers.distinctBy { it.id }.map { provider ->
            provider.copyProvider(models = provider.models.distinctBy { model -> model.id })
        },
        assistants = settings.assistants.distinctBy { it.id }.map { assistant ->
            assistant.copy(
                // 过滤掉不存在的 MCP 服务器 ID
                mcpServers = assistant.mcpServers.filter { serverId ->
                    serverId in validMcpServerIds
                }.toSet(),
                // 过滤掉不存在的模式注入 ID
                modeInjectionIds = assistant.modeInjectionIds.filter { id ->
                    id in validModeInjectionIds
                }.toSet(),
                // 过滤掉不存在的 Lorebook ID
                lorebookIds = assistant.lorebookIds.filter { id ->
                    id in validLorebookIds
                }.toSet(),
                // 过滤掉不存在的快捷消息 ID
                quickMessageIds = assistant.quickMessageIds.filter { id ->
                    id in validQuickMessageIds
                }.toSet(),
                // 过滤掉不存在的 UI 脚本 ID
                uiScriptIds = assistant.uiScriptIds.filter { id ->
                    id in validUiScriptIds
                }.toSet()
            )
        },
        ttsProviders = settings.ttsProviders.distinctBy { it.id },
        asrProviders = asrProviders,
        selectedASRProviderId = settings.selectedASRProviderId
            ?.takeIf { id -> asrProviders.any { provider -> provider.id == id } }
            ?: asrProviders.firstOrNull()?.id,
        favoriteModels = settings.favoriteModels.filter { it in validModelIds }.distinct(),
        modeInjections = settings.modeInjections.distinctBy { it.id },
        lorebooks = settings.lorebooks.distinctBy { it.id },
        quickMessages = settings.quickMessages.distinctBy { it.id },
        uiScripts = settings.uiScripts.distinctBy { it.id },
        uiScriptSettings = settings.uiScriptSettings.normalized(),
    )
}

// 把取值收回合法范围，比如删掉搜索服务后选中的下标可能越界
private fun Settings.withValuesInRange(): Settings {
    val embeddingModels = providers.flatMap { it.models }.filter { it.type == ModelType.EMBEDDING }
    val embeddingModelId = rpMemory.embeddingModelId
        ?.takeIf { id -> embeddingModels.any { it.id == id } }
        ?: embeddingModels.firstOrNull()?.id
    return copy(
        searchServiceSelected = searchServiceSelected.coerceIn(0, (searchServices.size - 1).coerceAtLeast(0)),
        defaultTTSPlaybackSpeed = defaultTTSPlaybackSpeed.coerceIn(0.5f, 2.0f),
        autoCompressThreshold = autoCompressThreshold.coerceIn(AUTO_COMPRESS_THRESHOLD_RANGE),
        rpMemory = rpMemory.copy(embeddingModelId = embeddingModelId).normalized(),
    )
}

/** 自动压缩触发比例的可选范围，设置页的滑块也用它 */
val AUTO_COMPRESS_THRESHOLD_RANGE = 0.5f..0.95f
