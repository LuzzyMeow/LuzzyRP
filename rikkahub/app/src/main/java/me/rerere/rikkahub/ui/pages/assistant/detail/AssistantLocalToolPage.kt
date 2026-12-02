package me.rerere.rikkahub.ui.pages.assistant.detail

import android.Manifest
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.ui.toast.ToastType
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Calendar03
import me.rerere.hugeicons.stroke.ChartLineData01
import me.rerere.hugeicons.stroke.ClipboardPaste
import me.rerere.hugeicons.stroke.Clock01
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.GlobalSearch
import me.rerere.hugeicons.stroke.JavaScript
import me.rerere.hugeicons.stroke.MessageQuestion
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.Dice
import me.rerere.hugeicons.stroke.SmartPhone01
import me.rerere.hugeicons.stroke.Tap01
import me.rerere.hugeicons.stroke.VolumeHigh
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.ai.tools.local.LocalToolOption
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.phoneuse.PhoneUseManager
import me.rerere.rikkahub.data.skills.SkillManager
import me.rerere.rikkahub.data.skills.SkillMetadata
import me.rerere.rikkahub.data.model.LuzzyPresetRules
import me.rerere.rikkahub.phoneuse.isPhoneUseCheckedInSystem
import me.rerere.rikkahub.phoneuse.isFloatingChatWindowOn
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.CardGroupIcon
import me.rerere.rikkahub.ui.components.ui.CardGroupScope
import me.rerere.rikkahub.ui.components.ui.permission.PermissionInfo
import me.rerere.rikkahub.ui.components.ui.permission.PermissionManager
import me.rerere.rikkahub.ui.components.ui.permission.rememberPermissionState
import me.rerere.rikkahub.ui.components.ui.switchItem
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.utils.hasUsageStatsPermission
import me.rerere.rikkahub.utils.openAccessibilitySettings
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.utils.openUsageAccessSettings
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
                colors = CustomColors.topBarColors,
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = CustomColors.topBarColors.containerColor,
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
    var codeExpanded by remember { mutableStateOf(false) }
    var rpExpanded by remember { mutableStateOf(false) }
    var rpGrepExpanded by remember { mutableStateOf(false) }
    var presetsExpanded by remember { mutableStateOf(false) }
    var lorebooksExpanded by remember { mutableStateOf(false) }
    var quickMessagesExpanded by remember { mutableStateOf(false) }
    var skillsExpanded by remember { mutableStateOf(false) }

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
    PermissionManager(permissionState = calendarPermissionState)

    fun toggleLocalTool(option: LocalToolOption, enabled: Boolean) {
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

    fun CardGroupScope.toolItem(
        option: LocalToolOption,
        icon: ImageVector,
        title: @Composable () -> Unit,
        description: @Composable () -> Unit,
    ) {
        val checked = assistant.localTools.contains(option)
        switchItem(
            checked = checked,
            onCheckedChange = { toggleLocalTool(option, it) },
            // 图标底色跟着开关状态变化
            leadingContent = {
                CardGroupIcon(
                    icon = icon,
                    containerColor = if (checked) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (checked) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            },
            supportingContent = description,
            headlineContent = title,
        )
    }

    fun CardGroupScope.toolItem(
        option: LocalToolOption,
        icon: ImageVector,
        @StringRes title: Int,
        @StringRes description: Int,
    ) = toolItem(
        option = option,
        icon = icon,
        title = { Text(stringResource(title)) },
        description = { Text(stringResource(description)) },
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(innerPadding)
            .padding(bottom = 16.dp)
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CardGroup(
            title = { Text(stringResource(R.string.assistant_page_tool_strategy_title)) },
        ) {
            formItem(
                headlineContent = { Text(stringResource(R.string.assistant_page_tool_strategy_label)) },
                supportingContent = { Text(stringResource(R.string.assistant_page_tool_strategy_desc)) },
            ) {
                val modes = me.rerere.ai.provider.ToolChoiceMode.entries
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = assistant.toolCallStrategy == mode,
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
        }

        CardGroup(
            title = { Text(stringResource(R.string.assistant_detail_web_search)) },
        ) {
            formItem(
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
                        onCheckedChange = { enabled ->
                            onUpdate(assistant.copy(enableWebSearch = enabled))
                        },
                    )
                },
                leadingContent = { CardGroupIcon(HugeIcons.GlobalSearch) },
                content = {},
            )
        }

        CardGroup(
            title = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { codeExpanded = !codeExpanded }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.assistant_page_tool_group_code),
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = if (codeExpanded) HugeIcons.ArrowUp01 else HugeIcons.ArrowDown01,
                        contentDescription = null,
                    )
                }
            },
        ) {
            if (codeExpanded) {
                toolItem(
                    option = LocalToolOption.JavascriptEngine,
                    icon = HugeIcons.JavaScript,
                    title = R.string.assistant_page_local_tools_javascript_engine_title,
                    description = R.string.assistant_page_local_tools_javascript_engine_desc,
                )
                toolItem(
                    option = LocalToolOption.TimeInfo,
                    icon = HugeIcons.Clock01,
                    title = R.string.assistant_page_local_tools_time_info_title,
                    description = R.string.assistant_page_local_tools_time_info_desc,
                )
                toolItem(
                    option = LocalToolOption.Clipboard,
                    icon = HugeIcons.ClipboardPaste,
                    title = R.string.assistant_page_local_tools_clipboard_title,
                    description = R.string.assistant_page_local_tools_clipboard_desc,
                )
                toolItem(
                    option = LocalToolOption.Tts,
                    icon = HugeIcons.VolumeHigh,
                    title = R.string.assistant_page_local_tools_tts_title,
                    description = R.string.assistant_page_local_tools_tts_desc,
                )
                toolItem(
                    option = LocalToolOption.AskUser,
                    icon = HugeIcons.MessageQuestion,
                    title = R.string.assistant_page_local_tools_ask_user_title,
                    description = R.string.assistant_page_local_tools_ask_user_desc,
                )
                toolItem(
                    option = LocalToolOption.ScreenTime,
                    icon = HugeIcons.SmartPhone01,
                    title = R.string.assistant_page_local_tools_screen_time_title,
                    description = R.string.assistant_page_local_tools_screen_time_desc,
                )
                toolItem(
                    option = LocalToolOption.Calendar,
                    icon = HugeIcons.Calendar03,
                    title = R.string.assistant_page_local_tools_calendar_title,
                    description = R.string.assistant_page_local_tools_calendar_desc,
                )
                toolItem(
                    option = LocalToolOption.ChartDisplay,
                    icon = HugeIcons.ChartLineData01,
                    title = R.string.assistant_page_local_tools_chart_display_title,
                    description = R.string.assistant_page_local_tools_chart_display_desc,
                )
                if (PhoneUseManager.isSupported) {
                    toolItem(
                        option = LocalToolOption.PhoneUse,
                        icon = HugeIcons.Tap01,
                        title = { Text(stringResource(R.string.assistant_page_local_tools_phone_use_title)) },
                        description = {
                            Column {
                                Text(stringResource(R.string.assistant_page_local_tools_phone_use_desc))
                                if (LocalToolOption.PhoneUse in assistant.localTools && !phoneUseServiceOn) {
                                    Text(
                                        text = stringResource(
                                            if (phoneUseServiceStopped) {
                                                R.string.assistant_page_local_tools_phone_use_service_stopped
                                            } else {
                                                R.string.assistant_page_local_tools_phone_use_service_off
                                            }
                                        ),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        },
                    )
                }
            }
        }

        CardGroup(
            title = {
                CollapsibleGroupTitle(
                    title = stringResource(R.string.assistant_page_tool_group_rp),
                    expanded = rpExpanded,
                    onToggle = { rpExpanded = !rpExpanded },
                )
            },
        ) {
            if (rpExpanded) {
                val grepEnabled = LocalToolOption.RpGrep in assistant.localTools
                formItem(
                    headlineContent = {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { rpGrepExpanded = !rpGrepExpanded },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(HugeIcons.Search01, null)
                            Text(
                                text = stringResource(R.string.assistant_page_tool_rp_grep_title),
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = if (rpGrepExpanded) HugeIcons.ArrowUp01 else HugeIcons.ArrowDown01,
                                contentDescription = null,
                            )
                        }
                    },
                    supportingContent = {
                        Text(stringResource(R.string.assistant_page_tool_rp_grep_desc))
                    },
                    trailingContent = {
                        Switch(
                            checked = grepEnabled,
                            onCheckedChange = { checked ->
                                onUpdate(
                                    assistant.copy(
                                        localTools = if (checked) {
                                            (assistant.localTools + LocalToolOption.RpGrep).distinct()
                                        } else {
                                            assistant.localTools - LocalToolOption.RpGrep
                                        }
                                    )
                                )
                            },
                        )
                    },
                ) {
                    if (rpGrepExpanded && grepEnabled) {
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
                                onValueChange = {
                                    onUpdate(assistant.copy(rpGrepResultCount = it.roundToInt().coerceIn(5, 10)))
                                },
                                valueRange = 5f..10f,
                                steps = 4,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                val randomEnabled = LocalToolOption.RpRandom in assistant.localTools
                formItem(
                    headlineContent = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(HugeIcons.Dice, null)
                            Text(stringResource(R.string.assistant_page_tool_rp_random_title))
                        }
                    },
                    supportingContent = {
                        Text(stringResource(R.string.assistant_page_tool_rp_random_desc))
                    },
                    trailingContent = {
                        Switch(
                            checked = randomEnabled,
                            onCheckedChange = { checked ->
                                onUpdate(
                                    assistant.copy(
                                        localTools = if (checked) {
                                            (assistant.localTools + LocalToolOption.RpRandom).distinct()
                                        } else {
                                            assistant.localTools - LocalToolOption.RpRandom
                                        }
                                    )
                                )
                            },
                        )
                    },
                    content = {},
                )
            }
        }

        CardGroup(
            title = {
                CollapsibleGroupTitle(
                    title = stringResource(R.string.assistant_detail_presets),
                    expanded = presetsExpanded,
                    onToggle = { presetsExpanded = !presetsExpanded },
                )
            },
        ) {
            if (presetsExpanded) {
                val visiblePresets = LuzzyPresetRules.visible(settings.modeInjections)
                if (visiblePresets.isEmpty()) {
                    item { Text(stringResource(R.string.assistant_extensions_page_empty_mode_injections)) }
                } else {
                    visiblePresets.forEach { preset ->
                        switchItem(
                            checked = preset.id in assistant.modeInjectionIds,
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
                            headlineContent = { Text(preset.name) },
                        )
                    }
                }
            }
        }

        CardGroup(
            title = {
                CollapsibleGroupTitle(
                    title = stringResource(R.string.assistant_detail_lorebooks),
                    expanded = lorebooksExpanded,
                    onToggle = { lorebooksExpanded = !lorebooksExpanded },
                )
            },
        ) {
            if (lorebooksExpanded) {
                if (settings.lorebooks.isEmpty()) {
                    item { Text(stringResource(R.string.assistant_extensions_page_empty_lorebooks)) }
                } else {
                    settings.lorebooks.forEach { book ->
                        switchItem(
                            checked = book.id in assistant.lorebookIds,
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
                            headlineContent = { Text(book.name) },
                            supportingContent = book.description.takeIf { it.isNotBlank() }?.let { text ->
                                { Text(text) }
                            },
                        )
                    }
                }
            }
        }

        CardGroup(
            title = {
                CollapsibleGroupTitle(
                    title = stringResource(R.string.assistant_page_quick_messages),
                    expanded = quickMessagesExpanded,
                    onToggle = { quickMessagesExpanded = !quickMessagesExpanded },
                )
            },
        ) {
            if (quickMessagesExpanded) {
                if (settings.quickMessages.isEmpty()) {
                    item { Text(stringResource(R.string.assistant_extensions_page_empty_quick_messages)) }
                } else {
                    settings.quickMessages.forEach { message ->
                        switchItem(
                            checked = message.id in assistant.quickMessageIds,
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
                            headlineContent = { Text(message.title.ifBlank { message.content.take(40) }) },
                        )
                    }
                }
            }
        }

        CardGroup(
            title = {
                CollapsibleGroupTitle(
                    title = stringResource(R.string.extensions_page_agent_skills),
                    expanded = skillsExpanded,
                    onToggle = { skillsExpanded = !skillsExpanded },
                )
            },
        ) {
            if (skillsExpanded) {
                if (skills.isEmpty()) {
                    item { Text(stringResource(R.string.assistant_extensions_page_empty_skills)) }
                } else {
                    skills.forEach { skill ->
                        switchItem(
                            checked = skill.name in assistant.enabledSkills,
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
                            headlineContent = { Text(skill.name) },
                            supportingContent = skill.description.takeIf { it.isNotBlank() }?.let { text ->
                                { Text(text) }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollapsibleGroupTitle(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = title, modifier = Modifier.weight(1f))
        Icon(
            imageVector = if (expanded) HugeIcons.ArrowUp01 else HugeIcons.ArrowDown01,
            contentDescription = null,
        )
    }
}
