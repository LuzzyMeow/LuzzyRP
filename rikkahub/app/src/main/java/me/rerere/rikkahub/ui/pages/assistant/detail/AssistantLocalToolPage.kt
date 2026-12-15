package me.rerere.rikkahub.ui.pages.assistant.detail

import android.Manifest
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Calendar03
import me.rerere.hugeicons.stroke.AiMagic
import me.rerere.hugeicons.stroke.ChartLineData01
import me.rerere.hugeicons.stroke.ClipboardPaste
import me.rerere.hugeicons.stroke.Clock01
import me.rerere.hugeicons.stroke.Code
import me.rerere.hugeicons.stroke.Dice
import me.rerere.hugeicons.stroke.FileEdit
import me.rerere.hugeicons.stroke.GlobalSearch
import me.rerere.hugeicons.stroke.JavaScript
import me.rerere.hugeicons.stroke.MessageQuestion
import me.rerere.hugeicons.stroke.Puzzle
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.SmartPhone01
import me.rerere.hugeicons.stroke.Sparkles
import me.rerere.hugeicons.stroke.Tap01
import me.rerere.hugeicons.stroke.VolumeHigh
import me.rerere.hugeicons.stroke.Video01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.model.DefaultAssistant
import me.rerere.rikkahub.data.ai.tools.local.LocalToolOption
import me.rerere.rikkahub.data.bilibili.BilibiliDataSource
import me.rerere.rikkahub.data.bilibili.BilibiliLoginState
import me.rerere.rikkahub.data.craft.compareCraftVersions
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.LuzzyPresetRules
import me.rerere.rikkahub.data.skills.SkillManager
import me.rerere.rikkahub.data.skills.SkillMetadata
import me.rerere.rikkahub.phoneuse.PhoneUseManager
import me.rerere.rikkahub.phoneuse.isFloatingChatWindowOn
import me.rerere.rikkahub.phoneuse.isPhoneUseCheckedInSystem
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.CardGroupIcon
import me.rerere.rikkahub.ui.components.ui.UIAvatar
import me.rerere.rikkahub.ui.components.ui.permission.PermissionInfo
import me.rerere.rikkahub.ui.components.ui.permission.PermissionManager
import me.rerere.rikkahub.ui.components.ui.permission.rememberPermissionState
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.utils.hasUsageStatsPermission
import me.rerere.rikkahub.utils.openAccessibilitySettings
import me.rerere.rikkahub.utils.openUsageAccessSettings
import me.rerere.ui.toast.ToastType
import kotlin.math.roundToInt
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

@Composable
fun AssistantLocalToolPage(id: String) {
    val vm: AssistantDetailVM = koinViewModel(
        parameters = {
            parametersOf(id)
        }
    )
    val assistant by vm.assistant.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(stringResource(R.string.assistant_page_tool_list))
                },
                navigationIcon = {
                    BackButton()
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
    ) { innerPadding ->
        AssistantLocalToolContent(
            innerPadding = innerPadding,
            assistant = assistant,
            onUpdate = { vm.update(it) }
        )
    }
}

@Composable
private fun AssistantLocalToolContent(
    innerPadding: PaddingValues,
    assistant: Assistant,
    onUpdate: (Assistant) -> Unit
) {
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val navController = LocalNavController.current
    val settingsStore: SettingsStore = koinInject()
    val settings by settingsStore.settingsFlow.collectAsStateWithLifecycle()
    val skillManager: SkillManager = koinInject()
    var skills by remember { mutableStateOf<List<SkillMetadata>>(emptyList()) }
    LaunchedEffect(Unit) {
        skills = withContext(Dispatchers.IO) { skillManager.listSkills() }
    }
    val scope = rememberCoroutineScope()
    val phoneUseManager: PhoneUseManager = koinInject()
    val craftStore: me.rerere.rikkahub.data.craft.CraftStore = koinInject()
    val bilibiliRepository: BilibiliDataSource = koinInject()
    val craftInstaller: me.rerere.rikkahub.data.craft.CraftInstaller = koinInject()
    val pythonManager: me.rerere.rikkahub.data.craft.PythonRuntimeManager = koinInject()
    val craftState by craftStore.state.collectAsStateWithLifecycle()
    val craftManifest by craftStore.manifest.collectAsStateWithLifecycle()
    val craftProgress by craftInstaller.progress.collectAsStateWithLifecycle()
    val pythonState by pythonManager.state.collectAsStateWithLifecycle()
    val craftApps = craftManifest.apps.filterNot { it.experimental }
    val craftAbi = craftStore.abi()
    val phoneUseServiceOn = phoneUseManager.controller.collectAsStateWithLifecycle().value != null
    // 系统设置里勾选着但服务没连上：被系统停掉了，要关掉重开。从系统设置回来时重新读
    var phoneUseCheckedInSystem by remember { mutableStateOf(isPhoneUseCheckedInSystem(context)) }
    LifecycleResumeEffect(Unit) {
        phoneUseCheckedInSystem = isPhoneUseCheckedInSystem(context)
        onPauseOrDispose {}
    }
    val phoneUseServiceStopped = !phoneUseServiceOn && phoneUseCheckedInSystem
    val permissionRequiredText =
        stringResource(R.string.assistant_page_local_tools_screen_time_permission_required)
    val floatingWindowRequiredText =
        stringResource(R.string.assistant_page_local_tools_phone_use_floating_window_required)
    val enableServiceText = stringResource(R.string.assistant_page_local_tools_phone_use_enable_service)
    val restartServiceText = stringResource(R.string.assistant_page_local_tools_phone_use_restart_service)
    val craftInstallFailedText = stringResource(R.string.craft_install_failed)
    val craftOperationFailedText = stringResource(R.string.craft_operation_failed)
    val craftAllInstalledText = stringResource(R.string.craft_install_all_done)
    val craftAllFailedText = stringResource(R.string.craft_install_all_partial)
    var craftAppSheetId by remember { mutableStateOf<String?>(null) }
    var selectedToolGroup by remember { mutableStateOf<String?>(null) }
    var toolSearch by remember { mutableStateOf("") }
    var enableCalendarAfterPermission by remember { mutableStateOf(false) }
    var bilibiliLogin by remember { mutableStateOf<BilibiliLoginState?>(null) }
    var checkingBilibiliLogin by remember { mutableStateOf(false) }

    fun refreshBilibiliLogin() {
        scope.launch {
            checkingBilibiliLogin = true
            bilibiliLogin = bilibiliRepository.loginState()
            checkingBilibiliLogin = false
        }
    }

    LifecycleResumeEffect(Unit) {
        refreshBilibiliLogin()
        onPauseOrDispose {}
    }

    val calendarPermissionState = rememberPermissionState(
        permissions = setOf(
            PermissionInfo(
                permission = Manifest.permission.READ_CALENDAR,
                displayName = { Text(stringResource(R.string.permission_calendar_read)) },
                usage = { Text(stringResource(R.string.permission_calendar_read_desc)) },
                required = true
            ),
            PermissionInfo(
                permission = Manifest.permission.WRITE_CALENDAR,
                displayName = { Text(stringResource(R.string.permission_calendar_write)) },
                usage = { Text(stringResource(R.string.permission_calendar_write_desc)) },
                required = true
            ),
        )
    )
    LaunchedEffect(calendarPermissionState.permissionStates, enableCalendarAfterPermission) {
        if (!enableCalendarAfterPermission) return@LaunchedEffect
        when {
            calendarPermissionState.allPermissionsGranted -> {
                onUpdate(assistant.copy(localTools = (assistant.localTools + LocalToolOption.Calendar).distinct()))
                enableCalendarAfterPermission = false
            }
            calendarPermissionState.permissionStates.values.any { it.name.startsWith("Denied") } -> {
                enableCalendarAfterPermission = false
            }
        }
    }
    PermissionManager(
        permissionState = calendarPermissionState,
        onRequestCancelled = { enableCalendarAfterPermission = false },
    )

    fun toggleLocalTool(option: LocalToolOption, enabled: Boolean) {
        if (assistant.id == DefaultAssistant.id && option == LocalToolOption.BilibiliVideo && !enabled) return
        // 没有悬浮窗就看不到 AI 在做什么、也不方便随时停下，先去把它打开，这次不开启工具
        if (enabled && option == LocalToolOption.PhoneUse &&
            !isFloatingChatWindowOn(context, settingsStore.settingsFlow.value)
        ) {
            toaster.show(message = floatingWindowRequiredText, type = ToastType.Warning)
            navController.navigate(Screen.SettingPreferencesNotification)
            return
        }
        // 无障碍服务还没开时带用户去系统设置，开关照常打开，开完服务就能用
        if (enabled && option == LocalToolOption.PhoneUse && !phoneUseServiceOn) {
            toaster.show(
                message = if (phoneUseServiceStopped) restartServiceText else enableServiceText,
                type = ToastType.Warning,
            )
            context.openAccessibilitySettings()
        }
        if (enabled && option == LocalToolOption.ScreenTime && !context.hasUsageStatsPermission()) {
            toaster.show(message = permissionRequiredText, type = ToastType.Warning)
            context.openUsageAccessSettings()
        }
        if (enabled && option == LocalToolOption.Calendar && !calendarPermissionState.allPermissionsGranted) {
            enableCalendarAfterPermission = true
            calendarPermissionState.requestPermissions()
            return
        }
        val newLocalTools = if (enabled) {
            assistant.localTools + option
        } else {
            assistant.localTools - option
        }
        onUpdate(assistant.copy(localTools = newLocalTools))
    }

    fun setLocalTool(option: LocalToolOption, enabled: Boolean) {
        if (assistant.id == DefaultAssistant.id && option == LocalToolOption.BilibiliVideo && !enabled) return
        onUpdate(
            assistant.copy(
                localTools = if (enabled) {
                    (assistant.localTools + option).distinct()
                } else {
                    assistant.localTools - option
                }
            )
        )
    }

    fun installCraft(appId: String) {
        if (craftInstaller.progress.value != null) return
        scope.launch {
            runCatching {
                craftInstaller.install(appId, assistant.workspaceId?.toString())
            }.onFailure { error ->
                toaster.show(
                    message = error.message ?: craftInstallFailedText,
                    type = ToastType.Error,
                )
            }
        }
    }

    fun installPython() {
        if (pythonManager.state.value is me.rerere.rikkahub.data.craft.PythonRuntimeState.Installing) return
        scope.launch {
            runCatching { pythonManager.install() }.onFailure { error ->
                toaster.show(message = error.message ?: craftInstallFailedText, type = ToastType.Error)
            }
        }
    }

    fun installAllCraft() {
        if (craftInstaller.progress.value != null) return
        if (pythonManager.state.value is me.rerere.rikkahub.data.craft.PythonRuntimeState.Installing) return
        val targets = craftApps
            .filter { app -> !app.experimental && app.assetFor(craftAbi) != null }
            .filter { app ->
                val installed = craftState.installed[app.id]
                installed == null || compareCraftVersions(app.version, installed.version) > 0
            }
            .map { it.id }
        val pythonMissing = pythonManager.state.value !is me.rerere.rikkahub.data.craft.PythonRuntimeState.Installed
        if (targets.isEmpty() && !pythonMissing) return
        scope.launch {
            runCatching {
                var failed = 0
                var lastError: String? = null
                val pythonInstalled = if (pythonMissing) {
                    pythonManager.install().onFailure { error ->
                        failed++
                        lastError = error.message
                    }.isSuccess
                } else {
                    false
                }
                var installedCount = if (pythonInstalled) 1 else 0
                if (targets.isNotEmpty()) {
                    val result = craftInstaller.installAll(targets, assistant.workspaceId?.toString())
                    installedCount += result.installed
                    failed += result.failed
                    if (result.lastError != null) lastError = result.lastError
                }
                if (failed == 0) {
                    toaster.show(
                        message = craftAllInstalledText.format(installedCount),
                        type = ToastType.Success,
                    )
                } else {
                    toaster.show(
                        message = craftAllFailedText.format(installedCount, failed, lastError.orEmpty()),
                        type = ToastType.Error,
                    )
                }
            }.onFailure { error ->
                toaster.show(
                    message = error.message ?: craftInstallFailedText,
                    type = ToastType.Error,
                )
            }
        }
    }

    fun uninstallCraft(appId: String) {
        if (craftInstaller.progress.value != null) return
        scope.launch {
            runCatching {
                craftInstaller.uninstall(appId)
            }.onFailure { error ->
                toaster.show(
                    message = error.message ?: craftOperationFailedText,
                    type = ToastType.Error,
                )
            }
        }
    }

    val codeOptions = listOf(
        LocalToolOption.JavascriptEngine,
        LocalToolOption.TimeInfo,
        LocalToolOption.Clipboard,
        LocalToolOption.Tts,
        LocalToolOption.AskUser,
        LocalToolOption.ScreenTime,
        LocalToolOption.Calendar,
        LocalToolOption.ChartDisplay,
        LocalToolOption.PhoneUse,
    )
    val codeEnabled = codeOptions.count { it in assistant.localTools }
    val codeSearchEntries = codeOptions.map { option ->
        option to when (option) {
            LocalToolOption.JavascriptEngine -> stringResource(R.string.assistant_page_local_tools_javascript_engine_title) to stringResource(R.string.assistant_page_local_tools_javascript_engine_desc)
            LocalToolOption.TimeInfo -> stringResource(R.string.assistant_page_local_tools_time_info_title) to stringResource(R.string.assistant_page_local_tools_time_info_desc)
            LocalToolOption.Clipboard -> stringResource(R.string.assistant_page_local_tools_clipboard_title) to stringResource(R.string.assistant_page_local_tools_clipboard_desc)
            LocalToolOption.Tts -> stringResource(R.string.assistant_page_local_tools_tts_title) to stringResource(R.string.assistant_page_local_tools_tts_desc)
            LocalToolOption.AskUser -> stringResource(R.string.assistant_page_local_tools_ask_user_title) to stringResource(R.string.assistant_page_local_tools_ask_user_desc)
            LocalToolOption.ScreenTime -> stringResource(R.string.assistant_page_local_tools_screen_time_title) to stringResource(R.string.assistant_page_local_tools_screen_time_desc)
            LocalToolOption.Calendar -> stringResource(R.string.assistant_page_local_tools_calendar_title) to stringResource(R.string.assistant_page_local_tools_calendar_desc)
            LocalToolOption.ChartDisplay -> stringResource(R.string.assistant_page_local_tools_chart_display_title) to stringResource(R.string.assistant_page_local_tools_chart_display_desc)
            LocalToolOption.PhoneUse -> stringResource(R.string.assistant_page_local_tools_phone_use_title) to stringResource(R.string.assistant_page_local_tools_phone_use_desc)
            else -> error("Not a code tool")
        }
    }
    val rpOptions = listOf(LocalToolOption.RpGrep, LocalToolOption.RpRandom)
    val rpEnabled = rpOptions.count { it in assistant.localTools }
    val visiblePresetCount = LuzzyPresetRules.visible(settings.modeInjections)
        .count { it.id in assistant.modeInjectionIds }
    val pythonReady = pythonState is me.rerere.rikkahub.data.craft.PythonRuntimeState.Installed
    // 摘要把 Python 运行时也算作一个组件，和下方总览卡的 X/Y 口径保持一致
    val installedCraft = craftApps.count { app ->
        craftState.installed[app.id]?.let { installed ->
            compareCraftVersions(app.version, installed.version) <= 0
        } == true
    } + if (pythonReady) 1 else 0
    val craftComponentCount = craftApps.size + 1

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(innerPadding)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CardGroup {
            formItem(
                headlineContent = {
                    Text(assistant.name, style = MaterialTheme.typography.titleLarge)
                },
                supportingContent = {
                    Text(stringResource(R.string.assistant_tools_catalog_enabled, assistant.localTools.size))
                },
                leadingContent = {
                    UIAvatar(
                        name = assistant.name,
                        value = assistant.avatar,
                        modifier = Modifier.size(44.dp),
                        shape = MaterialTheme.shapes.medium,
                    )
                },
            ) {}
        }
        OutlinedTextField(
            value = toolSearch,
            onValueChange = { toolSearch = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text(stringResource(R.string.assistant_tools_search)) },
        )
        Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    null to stringResource(R.string.assistant_tools_all),
                    "Strategy" to stringResource(R.string.assistant_page_tool_strategy_title),
                    "Search" to stringResource(R.string.assistant_detail_web_search),
                    "Media" to stringResource(R.string.assistant_page_tool_group_media),
                    "Code" to stringResource(R.string.assistant_page_tool_group_code),
                    "Craft" to stringResource(R.string.craft_section_title),
                    "RP" to stringResource(R.string.assistant_page_tool_group_rp),
                    "Extensions" to stringResource(R.string.assistant_page_tool_group_extensions),
                ).forEach { (group, label) ->
                    FilterChip(
                        selected = selectedToolGroup == group,
                        onClick = { selectedToolGroup = group },
                        label = { Text(label) },
                    )
                }
            }
        val searchFilter = toolSearch.trim().lowercase()
        val groupAllowed: (String) -> Boolean = { key -> selectedToolGroup == null || selectedToolGroup == key }
        val matches: (String, String?) -> Boolean = { title, description ->
            searchFilter.isBlank() || title.lowercase().contains(searchFilter) ||
                description?.lowercase()?.contains(searchFilter) == true
        }
        val codeMatches = codeSearchEntries.filter { (_, text) -> matches(text.first, text.second) }.map { it.first }.toSet()
        val craftMatches = craftApps.filter { app ->
            matches(app.name, app.summary + " " + app.capabilities.joinToString(" ") + " " + app.formatsRead.joinToString(" ") + " " + app.formatsWrite.joinToString(" "))
        }
        val showPresets = groupAllowed("Extensions") && settings.modeInjections.any { it.id in assistant.modeInjectionIds && matches(it.name, null) }
        val showLorebooks = groupAllowed("Extensions") && settings.lorebooks.any { it.id in assistant.lorebookIds && matches(it.name, it.description) }
        val showQuickMessages = groupAllowed("Extensions") && settings.quickMessages.any { it.id in assistant.quickMessageIds && matches(it.title.ifBlank { it.content }, it.content) }
        val showSkills = groupAllowed("Extensions") && skills.any { it.name in assistant.enabledSkills && matches(it.name, it.description) }
        val showStrategy = groupAllowed("Strategy") && matches(stringResource(R.string.assistant_page_tool_strategy_title), stringResource(R.string.assistant_page_tool_strategy_desc))
        val showSearch = groupAllowed("Search") && matches(stringResource(R.string.assistant_detail_web_search), stringResource(R.string.assistant_detail_search_desc, settings.searchServices.getOrNull(settings.searchServiceSelected)?.displayName ?: ""))
        val showBilibili = groupAllowed("Media") && matches(
            stringResource(R.string.assistant_page_local_tools_bilibili_title),
            stringResource(R.string.assistant_page_local_tools_bilibili_desc),
        )
        val showWebSearch = showSearch
        val showCode = groupAllowed("Code") && codeMatches.isNotEmpty()
        val showCraft = groupAllowed("Craft") && craftMatches.isNotEmpty()
        val rpMatches = rpOptions.filter { option ->
            val title = when(option) {
                LocalToolOption.RpGrep -> stringResource(R.string.assistant_page_tool_rp_grep_title)
                else -> stringResource(R.string.assistant_page_tool_rp_random_title)
            }
            matches(title, null)
        }.toSet()
        val showRp = groupAllowed("RP") && rpMatches.isNotEmpty()
        val anyResults = showStrategy || showSearch || showBilibili || showCode || showCraft || showRp ||
            showPresets || showLorebooks || showQuickMessages || showSkills
        if ((searchFilter.isNotBlank() || selectedToolGroup != null) && !anyResults) {
            Text(
                text = stringResource(R.string.assistant_tools_no_results),
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        if (showStrategy || showSearch) ToolCatalogSection(
            icon = HugeIcons.AiMagic,
            title = stringResource(R.string.assistant_page_tool_strategy_title),
            summary = stringResource(R.string.assistant_page_tool_strategy_desc),
        ) {
            CardGroup {
            if (showStrategy) formItem(
                headlineContent = { Text(stringResource(R.string.assistant_page_tool_strategy_label)) },
                supportingContent = { Text(stringResource(R.string.assistant_page_tool_strategy_desc)) },
            ) {
                val modes = me.rerere.ai.provider.ToolChoiceMode.entries
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = assistant.toolCallStrategy == mode,
                            enabled = !assistant.isBuiltIn,
                            onClick = { onUpdate(assistant.copy(toolCallStrategy = mode)) },
                            shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                        ) {
                            Text(
                                stringResource(
                                    when (mode) {
                                        me.rerere.ai.provider.ToolChoiceMode.AUTO -> R.string.assistant_page_tool_strategy_auto
                                        me.rerere.ai.provider.ToolChoiceMode.REQUIRED -> R.string.assistant_page_tool_strategy_required
                                    }
                                )
                            )
                        }
                    }
                }
            }
            if (showWebSearch) item(
                headlineContent = {
                    Text(
                        text = stringResource(R.string.assistant_detail_web_search),
                        modifier = Modifier.clickable {
                            navController.navigate(Screen.SettingSearch)
                        },
                    )
                },
                supportingContent = {
                    Text(
                        text = stringResource(
                            R.string.assistant_detail_search_desc,
                            settings.searchServices
                                .getOrNull(settings.searchServiceSelected)
                                ?.displayName
                                ?: stringResource(R.string.setting_page_search_service),
                        ),
                        modifier = Modifier.clickable {
                            navController.navigate(Screen.SettingSearch)
                        },
                    )
                },
                trailingContent = {
                    Switch(
                        checked = assistant.enableWebSearch,
                        enabled = !assistant.isBuiltIn,
                        onCheckedChange = { enabled ->
                            onUpdate(assistant.copy(enableWebSearch = enabled))
                        },
                    )
                },
                leadingContent = { CardGroupIcon(HugeIcons.GlobalSearch) },
            )
            }
        }

        if (showBilibili) {
            ToolCatalogSection(
                icon = HugeIcons.Video01,
                title = stringResource(R.string.assistant_page_local_tools_bilibili_title),
                summary = stringResource(R.string.assistant_page_local_tools_bilibili_desc),
            ) {
                Column {
                    ToolSwitchRow(
                        icon = HugeIcons.Video01,
                        title = stringResource(R.string.assistant_page_local_tools_bilibili_title),
                        checked = assistant.id == DefaultAssistant.id || LocalToolOption.BilibiliVideo in assistant.localTools,
                        enabled = assistant.id != DefaultAssistant.id,
                        onCheckedChange = { toggleLocalTool(LocalToolOption.BilibiliVideo, it) },
                        dividerBefore = false,
                        description = {
                            Text(if (assistant.id == DefaultAssistant.id) {
                                stringResource(R.string.assistant_page_local_tools_bilibili_locked)
                            } else {
                                stringResource(R.string.assistant_page_local_tools_bilibili_desc)
                            })
                        },
                    )
                    BilibiliLoginRow(
                        loginState = bilibiliLogin,
                        checking = checkingBilibiliLogin,
                        onLogin = { navController.navigate(Screen.BilibiliLogin) },
                        onLogout = {
                            scope.launch {
                                bilibiliRepository.logout()
                                refreshBilibiliLogin()
                            }
                        },
                    )
                }
            }
        }

        if (showCode) ToolCatalogSection(
            icon = HugeIcons.Code,
            title = stringResource(R.string.assistant_page_tool_group_code),
            summary = stringResource(R.string.assistant_page_tool_group_code_summary, codeEnabled, codeOptions.size),
        ) {
            ToolSwitchRow(
                icon = HugeIcons.JavaScript,
                title = stringResource(R.string.assistant_page_local_tools_javascript_engine_title),
                checked = LocalToolOption.JavascriptEngine in assistant.localTools,
                enabled = !assistant.isBuiltIn,
                onCheckedChange = { toggleLocalTool(LocalToolOption.JavascriptEngine, it) },
                dividerBefore = false,
                description = { Text(stringResource(R.string.assistant_page_local_tools_javascript_engine_desc)) },
                visible = LocalToolOption.JavascriptEngine in codeMatches,
            )
            ToolSwitchRow(
                icon = HugeIcons.Clock01,
                title = stringResource(R.string.assistant_page_local_tools_time_info_title),
                checked = LocalToolOption.TimeInfo in assistant.localTools,
                enabled = !assistant.isBuiltIn,
                onCheckedChange = { toggleLocalTool(LocalToolOption.TimeInfo, it) },
                description = { Text(stringResource(R.string.assistant_page_local_tools_time_info_desc)) },
                visible = LocalToolOption.TimeInfo in codeMatches,
            )
            ToolSwitchRow(
                icon = HugeIcons.ClipboardPaste,
                title = stringResource(R.string.assistant_page_local_tools_clipboard_title),
                checked = LocalToolOption.Clipboard in assistant.localTools,
                enabled = !assistant.isBuiltIn,
                onCheckedChange = { toggleLocalTool(LocalToolOption.Clipboard, it) },
                description = { Text(stringResource(R.string.assistant_page_local_tools_clipboard_desc)) },
                visible = LocalToolOption.Clipboard in codeMatches,
            )
            ToolSwitchRow(
                icon = HugeIcons.VolumeHigh,
                title = stringResource(R.string.assistant_page_local_tools_tts_title),
                checked = LocalToolOption.Tts in assistant.localTools,
                enabled = !assistant.isBuiltIn,
                onCheckedChange = { toggleLocalTool(LocalToolOption.Tts, it) },
                description = { Text(stringResource(R.string.assistant_page_local_tools_tts_desc)) },
                visible = LocalToolOption.Tts in codeMatches,
            )
            ToolSwitchRow(
                icon = HugeIcons.MessageQuestion,
                title = stringResource(R.string.assistant_page_local_tools_ask_user_title),
                checked = LocalToolOption.AskUser in assistant.localTools,
                enabled = !assistant.isBuiltIn,
                onCheckedChange = { toggleLocalTool(LocalToolOption.AskUser, it) },
                description = { Text(stringResource(R.string.assistant_page_local_tools_ask_user_desc)) },
                visible = LocalToolOption.AskUser in codeMatches,
            )
            ToolSwitchRow(
                icon = HugeIcons.SmartPhone01,
                title = stringResource(R.string.assistant_page_local_tools_screen_time_title),
                checked = LocalToolOption.ScreenTime in assistant.localTools,
                enabled = !assistant.isBuiltIn,
                onCheckedChange = { toggleLocalTool(LocalToolOption.ScreenTime, it) },
                description = { Text(stringResource(R.string.assistant_page_local_tools_screen_time_desc)) },
                visible = LocalToolOption.ScreenTime in codeMatches,
            )
            ToolSwitchRow(
                icon = HugeIcons.Calendar03,
                title = stringResource(R.string.assistant_page_local_tools_calendar_title),
                checked = LocalToolOption.Calendar in assistant.localTools,
                enabled = !assistant.isBuiltIn,
                onCheckedChange = { toggleLocalTool(LocalToolOption.Calendar, it) },
                description = { Text(stringResource(R.string.assistant_page_local_tools_calendar_desc)) },
                visible = LocalToolOption.Calendar in codeMatches,
            )
            ToolSwitchRow(
                icon = HugeIcons.ChartLineData01,
                title = stringResource(R.string.assistant_page_local_tools_chart_display_title),
                checked = LocalToolOption.ChartDisplay in assistant.localTools,
                enabled = !assistant.isBuiltIn,
                onCheckedChange = { toggleLocalTool(LocalToolOption.ChartDisplay, it) },
                description = { Text(stringResource(R.string.assistant_page_local_tools_chart_display_desc)) },
                visible = LocalToolOption.ChartDisplay in codeMatches,
            )
            ToolSwitchRow(
                icon = HugeIcons.Tap01,
                title = stringResource(R.string.assistant_page_local_tools_phone_use_title),
                checked = LocalToolOption.PhoneUse in assistant.localTools,
                enabled = !assistant.isBuiltIn && PhoneUseManager.isSupported,
                onCheckedChange = { toggleLocalTool(LocalToolOption.PhoneUse, it) },
                visible = LocalToolOption.PhoneUse in codeMatches,
                description = {
                    Text(stringResource(R.string.assistant_page_local_tools_phone_use_desc))
                    if (!PhoneUseManager.isSupported) {
                        Column {
                            Text(
                                text = stringResource(R.string.assistant_page_local_tools_phone_use_unsupported),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (LocalToolOption.PhoneUse in assistant.localTools && !assistant.isBuiltIn) {
                                TextButton(onClick = { setLocalTool(LocalToolOption.PhoneUse, false) }) {
                                    Text(stringResource(R.string.assistant_tools_remove_unsupported))
                                }
                            }
                        }
                    } else if (LocalToolOption.PhoneUse in assistant.localTools && !phoneUseServiceOn) {
                        Text(
                            text = stringResource(
                                if (phoneUseServiceStopped) {
                                    R.string.assistant_page_local_tools_phone_use_service_stopped
                                } else {
                                    R.string.assistant_page_local_tools_phone_use_service_off
                                }
                            ),
                            modifier = Modifier.clickable {
                                context.openAccessibilitySettings()
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
            )
        }

        if (showCraft) ToolCatalogSection(
            icon = HugeIcons.FileEdit,
            title = stringResource(R.string.craft_section_title),
            summary = stringResource(
                R.string.craft_section_summary,
                installedCraft,
                craftComponentCount,
                stringResource(
                    if (pythonReady) R.string.craft_python_ready_short else R.string.craft_python_missing_short
                ),
            ),
        ) {
            CraftToolRows(
                assistant = assistant,
                apps = craftApps,
                craftState = craftState,
                abi = craftAbi,
                installProgress = craftProgress,
                pythonState = pythonState,
                onPythonInstall = { installPython() },
                onPythonUninstall = {
                    scope.launch { pythonManager.uninstall() }
                },
                onToggle = { option, enabled -> setLocalTool(option, enabled) },
                visibleAppIds = craftMatches.mapTo(hashSetOf()) { it.id },
                onInstall = { installCraft(it) },
                onInstallAll = { installAllCraft() },
                onOpenApp = { craftAppSheetId = it },
            )
        }

        if (showRp) ToolCatalogSection(
            icon = HugeIcons.Dice,
            title = stringResource(R.string.assistant_page_tool_group_rp),
            summary = stringResource(R.string.assistant_page_tool_group_rp_summary, rpEnabled, rpOptions.size),
        ) {
            val grepEnabled = LocalToolOption.RpGrep in assistant.localTools
            ToolSwitchRow(
                icon = HugeIcons.Search01,
                title = stringResource(R.string.assistant_page_tool_rp_grep_title),
                checked = grepEnabled,
                enabled = !assistant.isBuiltIn,
                onCheckedChange = { setLocalTool(LocalToolOption.RpGrep, it) },
                dividerBefore = false,
                description = { Text(stringResource(R.string.assistant_page_tool_rp_grep_desc)) },
                visible = LocalToolOption.RpGrep in rpMatches,
            )
            AnimatedVisibility(
                visible = grepEnabled,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(R.string.assistant_page_tool_rp_grep_count))
                        Text(
                            stringResource(
                                R.string.assistant_page_tool_rp_grep_count_value,
                                assistant.rpGrepResultCount.coerceIn(5, 10),
                            )
                        )
                    }
                    Slider(
                        value = assistant.rpGrepResultCount.coerceIn(5, 10).toFloat(),
                        enabled = !assistant.isBuiltIn,
                        onValueChange = {
                            onUpdate(assistant.copy(rpGrepResultCount = it.roundToInt().coerceIn(5, 10)))
                        },
                        valueRange = 5f..10f,
                        steps = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            ToolSwitchRow(
                icon = HugeIcons.Dice,
                title = stringResource(R.string.assistant_page_tool_rp_random_title),
                checked = LocalToolOption.RpRandom in assistant.localTools,
                enabled = !assistant.isBuiltIn,
                onCheckedChange = { setLocalTool(LocalToolOption.RpRandom, it) },
                description = { Text(stringResource(R.string.assistant_page_tool_rp_random_desc)) },
                visible = LocalToolOption.RpRandom in rpMatches,
            )
        }

        if (showPresets || showLorebooks || showQuickMessages || showSkills) ToolCatalogSection(
            icon = HugeIcons.Puzzle,
            title = stringResource(R.string.assistant_page_tool_group_extensions),
            summary = stringResource(
                R.string.assistant_page_tool_group_extensions_summary,
                visiblePresetCount,
                assistant.lorebookIds.size,
                assistant.enabledSkills.size,
            ),
        ) {
            ExtensionSubGroup(
                icon = HugeIcons.Sparkles,
                title = stringResource(R.string.assistant_detail_presets),
                count = visiblePresetCount,
                dividerBefore = false,
                visible = showPresets,
            ) {
                val visiblePresets = LuzzyPresetRules.visible(settings.modeInjections)
                    .filter { preset -> matches(preset.name, null) }
                if (visiblePresets.isEmpty()) {
                    Text(
                        text = stringResource(R.string.assistant_extensions_page_empty_mode_injections),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    visiblePresets.forEach { preset ->
                        ToolCheckRow(
                            title = preset.name,
                            checked = preset.id in assistant.modeInjectionIds,
                            enabled = !assistant.isBuiltIn,
                            visible = matches(preset.name, null),
                            onCheckedChange = { checked ->
                                onUpdate(
                                    assistant.copy(
                                        modeInjectionIds = if (checked) {
                                            assistant.modeInjectionIds + preset.id
                                        } else {
                                            assistant.modeInjectionIds - preset.id
                                        }
                                    )
                                )
                            },
                        )
                    }
                }
            }
            ExtensionSubGroup(
                icon = HugeIcons.FileEdit,
                title = stringResource(R.string.assistant_detail_lorebooks),
                count = assistant.lorebookIds.size,
                visible = showLorebooks,
            ) {
                if (settings.lorebooks.isEmpty()) {
                    Text(
                        text = stringResource(R.string.assistant_extensions_page_empty_lorebooks),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    settings.lorebooks.forEach { book ->
                        ToolCheckRow(
                            title = book.name,
                            checked = book.id in assistant.lorebookIds,
                            enabled = !assistant.isBuiltIn,
                            description = book.description.takeIf { it.isNotBlank() },
                            visible = matches(book.name, book.description),
                            onCheckedChange = { checked ->
                                onUpdate(
                                    assistant.copy(
                                        lorebookIds = if (checked) {
                                            assistant.lorebookIds + book.id
                                        } else {
                                            assistant.lorebookIds - book.id
                                        }
                                    )
                                )
                                if (checked && !book.enabled) {
                                    scope.launch {
                                        settingsStore.update { latest ->
                                            latest.copy(
                                                lorebooks = latest.lorebooks.map {
                                                    if (it.id == book.id) it.copy(enabled = true) else it
                                                }
                                            )
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
            ExtensionSubGroup(
                icon = HugeIcons.MessageQuestion,
                title = stringResource(R.string.assistant_page_quick_messages),
                count = assistant.quickMessageIds.size,
                visible = showQuickMessages,
            ) {
                if (settings.quickMessages.isEmpty()) {
                    Text(
                        text = stringResource(R.string.assistant_extensions_page_empty_quick_messages),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    settings.quickMessages.forEach { message ->
                        ToolCheckRow(
                            title = message.title.ifBlank { message.content.take(40) },
                            checked = message.id in assistant.quickMessageIds,
                            enabled = true,
                            visible = matches(message.title.ifBlank { message.content }, message.content),
                            onCheckedChange = { checked ->
                                onUpdate(
                                    assistant.copy(
                                        quickMessageIds = if (checked) {
                                            assistant.quickMessageIds + message.id
                                        } else {
                                            assistant.quickMessageIds - message.id
                                        }
                                    )
                                )
                            },
                        )
                    }
                }
            }
            ExtensionSubGroup(
                icon = HugeIcons.Puzzle,
                title = stringResource(R.string.extensions_page_agent_skills),
                count = assistant.enabledSkills.size,
                visible = showSkills,
            ) {
                if (skills.isEmpty()) {
                    Text(
                        text = stringResource(R.string.assistant_extensions_page_empty_skills),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    skills.forEach { skill ->
                        ToolCheckRow(
                            title = skill.name,
                            checked = skill.name in assistant.enabledSkills,
                            enabled = true,
                            description = skill.description.takeIf { it.isNotBlank() },
                            visible = matches(skill.name, skill.description),
                            onCheckedChange = { checked ->
                                onUpdate(
                                    assistant.copy(
                                        enabledSkills = if (checked) {
                                            assistant.enabledSkills + skill.name
                                        } else {
                                            assistant.enabledSkills - skill.name
                                        }
                                    )
                                )
                            },
                        )
                    }
                }
            }
        }

        craftAppSheetId?.let { appId ->
            CraftAppSheet(
                assistant = assistant,
                appId = appId,
                apps = craftApps,
                craftState = craftState,
                abi = craftAbi,
                installProgress = craftProgress,
                onInstall = { installCraft(it) },
                onUninstall = { uninstallCraft(it) },
                onDismiss = { craftAppSheetId = null },
            )
        }
    }
}

@Composable
private fun BilibiliLoginRow(
    loginState: BilibiliLoginState?,
    checking: Boolean,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
) {
    ToolRowDivider()
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CardGroupIcon(
            icon = HugeIcons.Video01,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = when {
                    checking -> stringResource(R.string.assistant_page_local_tools_bilibili_checking)
                    loginState?.loggedIn == true ->
                        stringResource(
                            R.string.assistant_page_local_tools_bilibili_logged_in,
                            loginState.userName.orEmpty(),
                        )
                    loginState?.error != null ->
                        stringResource(R.string.assistant_page_local_tools_bilibili_check_failed)
                    else -> stringResource(R.string.assistant_page_local_tools_bilibili_logged_out)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        TextButton(
            enabled = !checking,
            onClick = if (loginState?.loggedIn == true) onLogout else onLogin,
        ) {
            Text(
                stringResource(
                    if (loginState?.loggedIn == true) {
                        R.string.assistant_page_local_tools_bilibili_logout
                    } else {
                        R.string.assistant_page_local_tools_bilibili_login
                    },
                ),
            )
        }
    }
}

@Composable
private fun ExtensionSubGroup(
    icon: ImageVector,
    title: String,
    count: Int,
    dividerBefore: Boolean = true,
    visible: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!visible) return
    Column(modifier = Modifier.fillMaxWidth()) {
        if (dividerBefore) ToolRowDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CardGroupIcon(
                icon = icon,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            if (count > 0) {
                ToolStatusChip(
                    text = count.toString(),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        Column(modifier = Modifier.padding(start = 54.dp, bottom = 4.dp)) {
            content()
        }
    }
}
