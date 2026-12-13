package me.rerere.rikkahub.ui.pages.extensions

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingToolbarDefaults.ScreenOffset
import androidx.compose.material3.FloatingToolbarDefaults.floatingToolbarVerticalNestedScroll
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.ai.provider.ModelType
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.FileImport
import me.rerere.hugeicons.stroke.MagicWand01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.uiscript.assetFile
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.data.model.UiScript
import me.rerere.rikkahub.data.model.UiScriptRegexRule
import me.rerere.rikkahub.data.model.UiScriptRegexType
import me.rerere.rikkahub.data.model.UiScriptSettings
import me.rerere.rikkahub.data.model.UiScriptVariableMode
import me.rerere.rikkahub.ui.components.ai.ExtensionEmptyState
import me.rerere.rikkahub.ui.components.ai.ModelField
import me.rerere.rikkahub.ui.components.ai.ModelListSheet
import me.rerere.rikkahub.ui.components.ai.rememberModelListState
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.CardGroupIcon
import me.rerere.rikkahub.ui.components.ui.ItemAction
import me.rerere.rikkahub.ui.components.ui.ItemActionMenu
import me.rerere.rikkahub.ui.components.ui.Tag
import me.rerere.rikkahub.ui.components.ui.TagType
import me.rerere.rikkahub.ui.components.ui.UIAvatar
import me.rerere.rikkahub.ui.components.ui.cardGroupItemShape
import me.rerere.rikkahub.ui.components.ui.longPressReorder
import me.rerere.rikkahub.ui.components.ui.switchItem
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.hooks.useEditState
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.ui.components.FormItem
import java.io.File
import me.rerere.ui.components.RikkaConfirmDialog
import me.rerere.ui.components.Select
import org.koin.androidx.compose.koinViewModel
import sh.calvin.reorderable.ReorderableColumn
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

// 列表里固定占一行的全局设置卡片，拖拽排序时要减掉它
private const val HEADER_ITEMS = 1

@Composable
fun UiScriptPage(vm: UiScriptVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val importing by vm.importing.collectAsState()
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val importSuccess = stringResource(R.string.ui_script_import_success)
    val importBound = stringResource(R.string.ui_script_import_bound)
    val importFailed = stringResource(R.string.ui_script_import_failed)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val charxPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            vm.importCharx(context, it) { result ->
                result.onSuccess { scriptId ->
                    // 导入后不绑定角色会看起来没生效，绑到当前角色；没有当前角色就挂第一张带头像的卡
                    var targetName: String? = null
                    vm.updateSettings { current ->
                        val target = current.assistants.firstOrNull { assistant ->
                            assistant.id == current.assistantId
                        } ?: current.assistants.firstOrNull { assistant ->
                            assistant.avatar is Avatar.Image
                        } ?: current.assistants.firstOrNull()
                        targetName = target?.name
                        if (target == null) {
                            current
                        } else {
                            current.copy(
                                assistants = current.assistants.map { assistant ->
                                    if (assistant.id == target.id) {
                                        assistant.copy(
                                            uiScriptIds = if (scriptId in assistant.uiScriptIds) {
                                                assistant.uiScriptIds
                                            } else {
                                                assistant.uiScriptIds + scriptId
                                            },
                                        )
                                    } else {
                                        assistant
                                    }
                                },
                            )
                        }
                    }
                    val bound = targetName
                    toaster.show(
                        if (bound.isNullOrBlank()) importSuccess else importBound.format(bound)
                    )
                }.onFailure { error -> toaster.show(importFailed.format(error.message ?: "")) }
            }
        }
    }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                navigationIcon = { BackButton() },
                title = { Text(stringResource(R.string.ui_script_page_title)) },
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
        UiScriptList(
            settings = settings,
            importing = importing,
            onSettingsUpdate = { vm.updateSettings(it) },
            onDeleteScript = { script -> vm.deleteScript(context, script.id) },
            onImport = {
                charxPicker.launch(
                    arrayOf(
                        "image/jpeg",
                        "image/jpg",
                        "image/png",
                        "application/zip",
                        "application/octet-stream",
                    )
                )
            },
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
private fun UiScriptList(
    settings: Settings,
    importing: Boolean,
    onSettingsUpdate: ((Settings) -> Settings) -> Unit,
    onDeleteScript: (UiScript) -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    val lazyListState = rememberLazyListState()
    val scripts = settings.uiScripts
    val assistants = settings.assistants
    val boundCounts = remember(assistants, scripts) {
        assistants.flatMap { it.uiScriptIds }.groupingBy { it }.eachCount()
    }
    val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
        val fromIndex = from.index - HEADER_ITEMS
        val toIndex = to.index - HEADER_ITEMS
        if (fromIndex in scripts.indices && toIndex in scripts.indices) {
            val newList = scripts.toMutableList()
            newList.add(toIndex, newList.removeAt(fromIndex))
            onSettingsUpdate { it.copy(uiScripts = newList) }
        }
    }
    // 在 settingsStore 的最新值上增量修改：sheet 打开期间别处写入的脚本与绑定不会被组合期快照覆盖
    val editState = useEditState<UiScript> { edited ->
        onSettingsUpdate { current ->
            val index = current.uiScripts.indexOfFirst { it.id == edited.id }
            val newList = if (index >= 0) {
                current.uiScripts.toMutableList().apply { set(index, edited) }
            } else {
                current.uiScripts + edited
            }
            current.copy(uiScripts = newList)
        }
    }
    val onAssistantsUpdate: ((List<Assistant>) -> List<Assistant>) -> Unit = { transform ->
        onSettingsUpdate { it.copy(assistants = transform(it.assistants)) }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (scripts.isEmpty()) {
            val emptyVisible = remember {
                MutableTransitionState(false).apply { targetState = true }
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 128.dp)
                    ),
            ) {
                UiScriptSettingsCard(settings = settings, onSettingsUpdate = onSettingsUpdate)
                AnimatedVisibility(
                    visibleState = emptyVisible,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    enter = fadeIn(animationSpec = tween(durationMillis = 240)),
                    exit = fadeOut(animationSpec = tween(durationMillis = 160)),
                ) {
                    ExtensionEmptyState(
                        message = stringResource(R.string.ui_script_empty),
                        description = stringResource(R.string.ui_script_empty_hint),
                        icon = HugeIcons.MagicWand01,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .floatingToolbarVerticalNestedScroll(
                        expanded = expanded,
                        onExpand = { expanded = true },
                        onCollapse = { expanded = false },
                    ),
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 128.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                state = lazyListState,
            ) {
                item(key = "ui_script_settings") {
                    UiScriptSettingsCard(settings = settings, onSettingsUpdate = onSettingsUpdate)
                }
                items(scripts, key = { it.id }) { script ->
                    ReorderableItem(state = reorderableState, key = script.id) { isDragging ->
                        UiScriptCard(
                            script = script,
                            boundCount = boundCounts[script.id] ?: 0,
                            modifier = Modifier
                                .animateItem()
                                .then(longPressReorder(isDragging)),
                            onEdit = { editState.open(script) },
                            onDelete = { onDeleteScript(script) },
                        )
                    }
                }
            }
        }

        HorizontalFloatingToolbar(
            expanded = expanded,
            colors = CustomColors.floatingToolbarColors,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = -ScreenOffset),
            leadingContent = {
                if (importing) {
                    Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        ContainedLoadingIndicator(modifier = Modifier.size(24.dp))
                    }
                } else {
                    IconButton(onClick = onImport, enabled = !importing) {
                        Icon(HugeIcons.FileImport, null)
                    }
                }
            },
        ) {
            Button(onClick = { editState.open(UiScript()) }, enabled = !importing) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(HugeIcons.Add01, null)
                    AnimatedVisibility(expanded) {
                        Row {
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(stringResource(R.string.ui_script_add))
                        }
                    }
                }
            }
        }
    }

    if (editState.isEditing) {
        editState.currentState?.let { script ->
            UiScriptEditSheet(
                script = script,
                assistants = assistants,
                onAssistantsUpdate = onAssistantsUpdate,
                onDismiss = { editState.dismiss() },
                onConfirm = { editState.confirm() },
                onEdit = { transform ->
                    editState.currentState?.let { editState.currentState = transform(it) }
                },
            )
        }
    }
}

@Composable
private fun UiScriptSettingsCard(
    settings: Settings,
    onSettingsUpdate: ((Settings) -> Settings) -> Unit,
) {
    val uiSettings = settings.uiScriptSettings
    val update: (UiScriptSettings) -> Unit = { next ->
        onSettingsUpdate { it.copy(uiScriptSettings = next.normalized()) }
    }
    val analysisModel = rememberModelListState(
        modelId = uiSettings.variableAnalysisModelId,
        providers = settings.providers,
        type = ModelType.CHAT,
    )

    CardGroup(title = { Text(stringResource(R.string.ui_script_conversation_variables_title)) }) {
        switchItem(
            checked = uiSettings.enabled,
            onCheckedChange = { update(uiSettings.copy(enabled = it)) },
            headlineContent = { Text(stringResource(R.string.ui_script_global_enabled)) },
            supportingContent = { Text(stringResource(R.string.ui_script_global_enabled_desc)) },
        )
        switchItem(
            checked = uiSettings.variableSystemEnabled,
            onCheckedChange = { update(uiSettings.copy(variableSystemEnabled = it)) },
            headlineContent = { Text(stringResource(R.string.ui_script_variable_enabled)) },
            supportingContent = { Text(stringResource(R.string.ui_script_variable_enabled_desc)) },
        )
        formItem(
            headlineContent = { Text(stringResource(R.string.ui_script_variable_mode)) },
            supportingContent = { Text(stringResource(R.string.ui_script_variable_mode_desc)) },
        ) {
            Select(
                options = UiScriptVariableMode.entries,
                selectedOption = uiSettings.variableMode,
                onOptionSelected = { update(uiSettings.copy(variableMode = it)) },
                modifier = Modifier.fillMaxWidth(),
                optionToString = { stringResource(variableModeLabel(it)) },
            )
        }
        if (uiSettings.variableMode == UiScriptVariableMode.ANALYSIS_MODEL) {
            formItem(
                modifier = Modifier.animateContentSize(),
                headlineContent = { Text(stringResource(R.string.ui_script_variable_model)) },
                supportingContent = { Text(stringResource(R.string.ui_script_variable_model_desc)) },
            ) {
                ModelField(
                    model = analysisModel.currentModel,
                    onClick = { analysisModel.open() },
                )
            }
        }
        switchItem(
            checked = uiSettings.autoRetryOnParseError,
            onCheckedChange = { update(uiSettings.copy(autoRetryOnParseError = it)) },
            headlineContent = { Text(stringResource(R.string.ui_script_auto_retry)) },
            supportingContent = { Text(stringResource(R.string.ui_script_auto_retry_desc)) },
        )
        formItem(
            headlineContent = { Text(stringResource(R.string.ui_script_max_retry)) },
            supportingContent = { Text(stringResource(R.string.ui_script_max_retry_desc)) },
        ) {
            Select(
                options = (0..3).toList(),
                selectedOption = uiSettings.maxAutoRetryCount,
                onOptionSelected = { update(uiSettings.copy(maxAutoRetryCount = it)) },
                modifier = Modifier.fillMaxWidth(),
                optionToString = { stringResource(R.string.ui_script_max_retry_option, it) },
            )
        }
    }

    CardGroup(title = { Text(stringResource(R.string.ui_script_rendering_title)) }) {
        switchItem(
            checked = uiSettings.enableBackgroundEmbed,
            onCheckedChange = { update(uiSettings.copy(enableBackgroundEmbed = it)) },
            headlineContent = { Text(stringResource(R.string.ui_script_background_enabled)) },
            supportingContent = { Text(stringResource(R.string.ui_script_background_enabled_desc)) },
        )
        switchItem(
            checked = uiSettings.enableAudioAssets,
            onCheckedChange = { update(uiSettings.copy(enableAudioAssets = it)) },
            headlineContent = { Text(stringResource(R.string.ui_script_audio_enabled)) },
            supportingContent = { Text(stringResource(R.string.ui_script_audio_enabled_desc)) },
        )
        switchItem(
            checked = uiSettings.enableLuaTriggers,
            onCheckedChange = { update(uiSettings.copy(enableLuaTriggers = it)) },
            headlineContent = { Text(stringResource(R.string.ui_script_lua_enabled)) },
            supportingContent = { Text(stringResource(R.string.ui_script_lua_enabled_desc)) },
        )
        switchItem(
            checked = uiSettings.enableInteractiveHtml,
            onCheckedChange = { update(uiSettings.copy(enableInteractiveHtml = it)) },
            headlineContent = { Text(stringResource(R.string.ui_script_interactive_enabled)) },
            supportingContent = { Text(stringResource(R.string.ui_script_interactive_enabled_desc)) },
        )
    }

    ModelListSheet(analysisModel) { model ->
        update(uiSettings.copy(variableAnalysisModelId = model.id))
    }
}

@Composable
private fun UiScriptCard(
    script: UiScript,
    boundCount: Int,
    modifier: Modifier = Modifier,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var showDeleteDialog by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedScale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "uiScriptCardScale",
    )
    val cardShape = MaterialTheme.shapes.large

    Card(
        modifier = modifier
            .fillMaxWidth()
            .scale(pressedScale)
            .clip(cardShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onEdit,
            ),
        shape = cardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardGroupIcon(
                icon = HugeIcons.MagicWand01,
                containerColor = if (script.enabled) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                contentColor = if (script.enabled) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = script.name.ifEmpty { stringResource(R.string.ui_script_unnamed) },
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (script.description.isNotEmpty()) {
                    Text(
                        text = script.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Tag(type = TagType.INFO) {
                        Text(stringResource(R.string.ui_script_regex_count, script.regexRules.size))
                    }
                    if (script.assets.isNotEmpty()) {
                        Tag(type = TagType.DEFAULT) {
                            Text(stringResource(R.string.ui_script_asset_count, script.assets.size))
                        }
                    }
                    Tag(type = TagType.DEFAULT) {
                        Text(stringResource(R.string.ui_script_bound_count, boundCount))
                    }
                    if (!script.enabled) {
                        Tag(type = TagType.WARNING) {
                            Text(stringResource(R.string.ui_script_disabled))
                        }
                    }
                }
            }
            ItemActionMenu(
                actions = listOf(
                    ItemAction(
                        text = stringResource(R.string.prompt_page_delete),
                        icon = HugeIcons.Delete01,
                        destructive = true,
                        onClick = { showDeleteDialog = true },
                    ),
                ),
            )
        }
    }

    RikkaConfirmDialog(
        show = showDeleteDialog,
        title = stringResource(R.string.confirm_delete),
        confirmText = stringResource(R.string.delete),
        dismissText = stringResource(R.string.cancel),
        onConfirm = {
            showDeleteDialog = false
            onDelete()
        },
        onDismiss = { showDeleteDialog = false },
    ) {
        Text(stringResource(R.string.common_delete_confirm_message, script.name))
    }
}

@StringRes
private fun variableModeLabel(mode: UiScriptVariableMode): Int = when (mode) {
    UiScriptVariableMode.MAIN_MODEL -> R.string.ui_script_variable_mode_main
    UiScriptVariableMode.ANALYSIS_MODEL -> R.string.ui_script_variable_mode_analysis
}

@StringRes
private fun regexTypeLabel(type: UiScriptRegexType): Int = when (type) {
    UiScriptRegexType.EDIT_INPUT -> R.string.ui_script_regex_type_editinput
    UiScriptRegexType.EDIT_OUTPUT -> R.string.ui_script_regex_type_editoutput
    UiScriptRegexType.EDIT_PROCESS -> R.string.ui_script_regex_type_editprocess
    UiScriptRegexType.EDIT_DISPLAY -> R.string.ui_script_regex_type_editdisplay
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun UiScriptEditSheet(
    script: UiScript,
    assistants: List<Assistant>,
    onAssistantsUpdate: ((List<Assistant>) -> List<Assistant>) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    onEdit: ((UiScript) -> UiScript) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // 绑定先落在本地，确认时才和脚本一起提交，避免半途 dismiss 留下"已绑定但脚本仍禁用"
    var boundIds by remember(script.id) {
        mutableStateOf(assistants.filter { script.id in it.uiScriptIds }.map { it.id }.toSet())
    }
    val ruleEditState = useEditState<UiScriptRegexRule> { edited ->
        onEdit { current ->
            val index = current.regexRules.indexOfFirst { it.id == edited.id }
            val rules = if (index >= 0) {
                current.regexRules.toMutableList().apply { set(index, edited) }
            } else {
                current.regexRules + edited
            }
            current.copy(regexRules = rules)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetGesturesEnabled = false,
        dragHandle = {
            IconButton(onClick = {
                scope.launch {
                    sheetState.hide()
                    onDismiss()
                }
            }) {
                Icon(HugeIcons.ArrowDown01, null)
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.95f)
                .padding(16.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.ui_script_edit_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SectionTitle(stringResource(R.string.assistant_page_tab_basic))

                OutlinedTextField(
                    value = script.name,
                    onValueChange = { name -> onEdit { it.copy(name = name) } },
                    label = { Text(stringResource(R.string.prompt_page_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = script.description,
                    onValueChange = { description -> onEdit { it.copy(description = description) } },
                    label = { Text(stringResource(R.string.prompt_page_description)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_enabled)) },
                    tail = {
                        Switch(
                            checked = script.enabled,
                            onCheckedChange = { enabled ->
                                onEdit { it.copy(enabled = enabled) }
                                if (!enabled) boundIds = emptySet()
                            },
                        )
                    },
                )

                Text(
                    text = stringResource(R.string.ui_script_bound_characters),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(R.string.ui_script_bound_characters_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val avatarAssistants = assistants.filter { it.avatar is Avatar.Image }
                if (avatarAssistants.isEmpty()) {
                    Text(
                        text = stringResource(R.string.ui_script_bound_characters_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    avatarAssistants.forEach { assistant ->
                        val selected = assistant.id in boundIds
                        val applySelection = { checked: Boolean ->
                            boundIds = if (checked) boundIds + assistant.id else boundIds - assistant.id
                            if (checked && !script.enabled) onEdit { it.copy(enabled = true) }
                        }
                        FormItem(
                            modifier = Modifier.clickable { applySelection(!selected) },
                            label = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    UIAvatar(
                                        value = assistant.avatar,
                                        name = assistant.name,
                                        modifier = Modifier.size(36.dp),
                                    )
                                    Text(assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) })
                                }
                            },
                            tail = {
                                Switch(checked = selected, onCheckedChange = applySelection)
                            },
                        )
                    }
                }

                SectionTitle(stringResource(R.string.ui_script_variable_enabled))

                OutlinedTextField(
                    value = script.variablePrompt,
                    onValueChange = { prompt -> onEdit { it.copy(variablePrompt = prompt) } },
                    label = { Text(stringResource(R.string.ui_script_variable_prompt)) },
                    supportingText = { Text(stringResource(R.string.ui_script_variable_prompt_desc)) },
                    minLines = 4,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth(),
                )

                SectionTitle(stringResource(R.string.ui_script_default_variables))
                Text(
                    text = stringResource(R.string.ui_script_default_variables_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                var variableRows by remember(script.id) {
                    mutableStateOf(script.defaultVariables.entries.map { it.key to it.value })
                }
                val commitRows: (List<Pair<String, String>>) -> Unit = { rows ->
                    variableRows = rows
                    onEdit { it.copy(defaultVariables = rows.filter { row -> row.first.isNotBlank() }.toMap()) }
                }

                variableRows.forEachIndexed { index, row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = row.first,
                            onValueChange = { text ->
                                commitRows(variableRows.toMutableList().apply { set(index, text to row.second) })
                            },
                            label = { Text(stringResource(R.string.ui_script_variable_key)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = row.second,
                            onValueChange = { text ->
                                commitRows(variableRows.toMutableList().apply { set(index, row.first to text) })
                            },
                            label = { Text(stringResource(R.string.ui_script_variable_value)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { commitRows(variableRows.filterIndexed { i, _ -> i != index }) }) {
                            Icon(HugeIcons.Delete01, null)
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { commitRows(variableRows + ("" to "")) }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.ui_script_add_variable),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Icon(
                        HugeIcons.Add01,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }

                SectionTitle(stringResource(R.string.ui_script_background_enabled))

                OutlinedTextField(
                    value = script.backgroundHtml,
                    onValueChange = { html -> onEdit { it.copy(backgroundHtml = html) } },
                    label = { Text(stringResource(R.string.ui_script_background_html)) },
                    supportingText = { Text(stringResource(R.string.ui_script_background_html_desc)) },
                    minLines = 6,
                    maxLines = 16,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.ui_script_regex_section, script.regexRules.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalIconButton(onClick = { ruleEditState.open(UiScriptRegexRule()) }) {
                        Icon(HugeIcons.Add01, stringResource(R.string.ui_script_add_regex))
                    }
                }

                if (script.regexRules.isEmpty()) {
                    Text(
                        text = stringResource(R.string.ui_script_regex_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                    )
                } else {
                    ReorderableColumn(
                        list = script.regexRules,
                        onSettle = { fromIndex, toIndex ->
                            onEdit { current ->
                                val rules = current.regexRules.toMutableList().apply {
                                    add(toIndex, removeAt(fromIndex))
                                }
                                current.copy(regexRules = rules)
                            }
                        },
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) { index, rule, isDragging ->
                        key(rule.id) {
                            ReorderableItem {
                                UiScriptRuleCard(
                                    rule = rule,
                                    shape = cardGroupItemShape(index, script.regexRules.size),
                                    modifier = longPressReorder(
                                        isDragging = isDragging,
                                        enabled = script.regexRules.size > 1,
                                    ),
                                    onEdit = { ruleEditState.open(rule) },
                                    onToggle = { enabled ->
                                        onEdit { current ->
                                            current.copy(
                                                regexRules = current.regexRules.map {
                                                    if (it.id == rule.id) it.copy(enabled = enabled) else it
                                                }
                                            )
                                        }
                                    },
                                    onDelete = {
                                        onEdit { current ->
                                            current.copy(regexRules = current.regexRules - rule)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                Text(
                    text = if (script.triggerLuaStoragePath != null || script.triggerLuaCode.isNotBlank()) {
                        stringResource(R.string.ui_script_lua_present)
                    } else {
                        stringResource(R.string.ui_script_lua_absent)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Text(
                    text = if (script.assets.isEmpty()) {
                        stringResource(R.string.ui_script_assets_absent)
                    } else {
                        stringResource(R.string.ui_script_assets_present, script.assets.size)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                val previewAssets = script.assets.take(6)
                if (previewAssets.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        previewAssets.forEach { asset ->
                            val file by produceState<File?>(initialValue = null, script.id, asset.name) {
                                value = if (asset.mimeType.startsWith("image/")) {
                                    withContext(Dispatchers.IO) { script.assetFile(context, asset.name) }
                                } else {
                                    null
                                }
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                file?.let { resolved ->
                                    AsyncImage(
                                        model = Uri.fromFile(resolved),
                                        contentDescription = asset.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(8.dp)),
                                    )
                                }
                                Text(
                                    text = asset.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (script.assets.size > previewAssets.size) {
                        Text(
                            text = stringResource(
                                R.string.ui_script_assets_more,
                                script.assets.size - previewAssets.size,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.prompt_page_cancel))
                }
                Button(
                    onClick = {
                        onAssistantsUpdate { latest ->
                            latest.map { assistant ->
                                val bound = assistant.id in boundIds
                                when {
                                    bound && script.id !in assistant.uiScriptIds ->
                                        assistant.copy(uiScriptIds = assistant.uiScriptIds + script.id)
                                    !bound && script.id in assistant.uiScriptIds ->
                                        assistant.copy(uiScriptIds = assistant.uiScriptIds - script.id)
                                    else -> assistant
                                }
                            }
                        }
                        onConfirm()
                    }
                ) {
                    Text(stringResource(R.string.prompt_page_confirm))
                }
            }
        }
    }

    if (ruleEditState.isEditing) {
        ruleEditState.currentState?.let { rule ->
            UiScriptRuleEditDialog(
                rule = rule,
                onDismiss = { ruleEditState.dismiss() },
                onConfirm = { ruleEditState.confirm() },
                onEdit = { ruleEditState.currentState = it },
            )
        }
    }
}

@Composable
private fun UiScriptRuleCard(
    rule: UiScriptRegexRule,
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    var showDeleteDialog by remember { mutableStateOf(false) }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = onEdit,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = rule.name.ifEmpty { stringResource(R.string.ui_script_rule_unnamed) },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(regexTypeLabel(rule.type)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = rule.enabled,
                onCheckedChange = onToggle,
            )
            IconButton(onClick = { showDeleteDialog = true }) {
                Icon(
                    HugeIcons.Delete01,
                    stringResource(R.string.prompt_page_delete),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    RikkaConfirmDialog(
        show = showDeleteDialog,
        title = stringResource(R.string.confirm_delete),
        confirmText = stringResource(R.string.delete),
        dismissText = stringResource(R.string.cancel),
        onConfirm = {
            showDeleteDialog = false
            onDelete()
        },
        onDismiss = { showDeleteDialog = false },
    ) {
        Text(
            stringResource(
                R.string.common_delete_confirm_message,
                rule.name.ifEmpty { stringResource(R.string.ui_script_rule_unnamed) },
            )
        )
    }
}

@Composable
private fun UiScriptRuleEditDialog(
    rule: UiScriptRegexRule,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    onEdit: (UiScriptRegexRule) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_script_rule_edit_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = rule.name,
                    onValueChange = { onEdit(rule.copy(name = it)) },
                    label = { Text(stringResource(R.string.prompt_page_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Select(
                    options = UiScriptRegexType.entries,
                    selectedOption = rule.type,
                    onOptionSelected = { onEdit(rule.copy(type = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    optionToString = { stringResource(regexTypeLabel(it)) },
                )
                OutlinedTextField(
                    value = rule.pattern,
                    onValueChange = { onEdit(rule.copy(pattern = it)) },
                    label = { Text(stringResource(R.string.ui_script_rule_pattern)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = rule.replacement,
                    onValueChange = { onEdit(rule.copy(replacement = it)) },
                    label = { Text(stringResource(R.string.ui_script_rule_replacement)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                FormItem(
                    label = { Text(stringResource(R.string.prompt_page_enabled)) },
                    tail = {
                        Switch(
                            checked = rule.enabled,
                            onCheckedChange = { onEdit(rule.copy(enabled = it)) },
                        )
                    },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.prompt_page_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.prompt_page_cancel))
            }
        },
    )
}
