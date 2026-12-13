package me.rerere.rikkahub.ui.pages.chat

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowDpSize
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.data.ai.uiscript.activeUiScriptsOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import me.rerere.ui.components.RikkaConfirmDialog
import me.rerere.ui.toast.ToastType
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Brain02
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.LeftToRightListBullet
import me.rerere.hugeicons.stroke.Menu03
import me.rerere.hugeicons.stroke.MessageAdd01
import me.rerere.hugeicons.stroke.MoreVertical
import me.rerere.hugeicons.stroke.Share04
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.datastore.getSelectedASRProvider
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.service.BackgroundShellStatus
import me.rerere.rikkahub.service.ChatError
import me.rerere.rikkahub.service.SessionActivity
import me.rerere.rikkahub.ui.components.ai.BackgroundTasksSheet
import me.rerere.rikkahub.ui.components.ai.ChatAttachmentPickerActions
import me.rerere.rikkahub.ui.components.ai.ChatInput
import me.rerere.rikkahub.ui.components.ai.ChatTopBarCapsule
import me.rerere.rikkahub.ui.components.ai.FilesPicker
import me.rerere.rikkahub.ui.components.ai.SearchMode
import me.rerere.rikkahub.ui.components.ai.completion.WorkspaceCompletionProvider
import me.rerere.rikkahub.ui.components.ai.rememberChatAttachmentPickerActions
import me.rerere.rikkahub.ui.components.richtext.LocalChatBackgroundColor
import me.rerere.rikkahub.ui.components.richtext.rememberChatBackgroundColor
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.rikkahub.ui.hooks.EditStateContent
import me.rerere.rikkahub.ui.hooks.useEditState
import me.rerere.rikkahub.utils.base64Decode
import me.rerere.rikkahub.utils.navigateToChatPage
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import me.rerere.rikkahub.data.ai.compaction.CompactionProfiles
import me.rerere.rikkahub.data.ai.rtk.RtkStatsStore
import kotlin.math.roundToInt
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf
import kotlin.uuid.Uuid

private const val INITIAL_VISIBLE_MESSAGES = 50
private const val OLDER_MESSAGE_PAGE = 30

@Composable
fun ChatPage(id: Uuid, text: String?, files: List<Uri>, nodeId: Uuid? = null) {
    val vm: ChatVM = koinViewModel(
        parameters = {
            parametersOf(id.toString())
        }
    )
    val filesManager: FilesManager = koinInject()
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()

    val setting by vm.settings.collectAsStateWithLifecycle()
    val conversation by vm.conversation.collectAsStateWithLifecycle()
    val conversationLoaded by vm.conversationLoaded.collectAsStateWithLifecycle()
    val loadingJob by vm.conversationJob.collectAsStateWithLifecycle()
    val processingStatus by vm.processingStatus.collectAsStateWithLifecycle()
    val currentChatModel by vm.currentChatModel.collectAsStateWithLifecycle()
    val assistant by vm.assistant.collectAsStateWithLifecycle()
    val errors by vm.errors.collectAsStateWithLifecycle()
    val memoryEntries by vm.memoryEntries.collectAsStateWithLifecycle()
    var showFirstUserSetup by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(setting.init, conversationLoaded) {
        if (setting.init || !conversationLoaded) {
            return@LaunchedEffect
        }
        if (!setting.displaySetting.userSetupShown) {
            showFirstUserSetup = true
            vm.updateSettings { current ->
                current.copy(
                    displaySetting = current.displaySetting.copy(userSetupShown = true)
                )
            }
        }
    }

    // 新会话发出第一条消息前，跟随抽屉当前选中的文件夹（#2133）
    val drawerVm: ChatDrawerVM = koinViewModel(viewModelStoreOwner = LocalContext.current as ComponentActivity)
    val selectedFolderId by drawerVm.selectedFolderId.collectAsStateWithLifecycle()
    LaunchedEffect(selectedFolderId) {
        vm.updateDraftFolder(selectedFolderId)
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val softwareKeyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    // Handle back press when drawer is open
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch {
            drawerState.close()
        }
    }

    // Clear input focus so popup transitions cannot reopen the keyboard.
    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            focusManager.clearFocus(force = true)
            softwareKeyboardController?.hide()
        }
    }

    val windowAdaptiveInfo = currentWindowDpSize()
    val isBigScreen =
        windowAdaptiveInfo.width > windowAdaptiveInfo.height && windowAdaptiveInfo.width >= 1100.dp

    // 进入大屏（永久抽屉）模式时重置抽屉状态为关闭，
    // 避免从横屏旋转回竖屏后，模态抽屉残留为打开状态且无法关闭（#1304）
    LaunchedEffect(isBigScreen) {
        if (isBigScreen && drawerState.isOpen) {
            drawerState.close()
        }
    }

    val startVoiceMode = rememberVoiceModeStarter(vm, setting)

    val inputState = vm.inputState
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        vm.flushDraft()
    }

    // 初始化输入状态（处理传入的 files 和 text 参数）
    LaunchedEffect(files, text) {
        if (!vm.consumeInitialContent()) return@LaunchedEffect
        if (files.isNotEmpty()) {
            val localFiles = filesManager.createChatFilesByContents(files)
            val contentTypes = files.mapNotNull { file ->
                filesManager.getFileMimeType(file)
            }
            val parts = buildList {
                localFiles.forEachIndexed { index, file ->
                    val type = contentTypes.getOrNull(index)
                    if (type?.startsWith("image/") == true) {
                        add(UIMessagePart.Image(url = file.toString()))
                    } else if (type?.startsWith("video/") == true) {
                        add(UIMessagePart.Video(url = file.toString()))
                    } else if (type?.startsWith("audio/") == true) {
                        add(UIMessagePart.Audio(url = file.toString()))
                    }
                }
            }
            inputState.messageContent = parts
        }
        text?.base64Decode()?.let { decodedText ->
            if (decodedText.isNotEmpty()) {
                inputState.setMessageText(decodedText)
            }
        }
    }

    val chatListState = rememberLazyListState()
    var visibleMessageStart by rememberSaveable(conversation.id.toString()) {
        mutableStateOf<Int?>(null)
    }
    var pendingWindowAnchor by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    val defaultVisibleStart = remember(conversation.id, conversation.messageNodes.size, nodeId) {
        val targetIndex = nodeId?.let { target ->
            conversation.messageNodes.indexOfFirst { it.id == target }
        } ?: -1
        when {
            targetIndex >= 0 -> (targetIndex - 5).coerceAtLeast(0)
            else -> (conversation.messageNodes.size - INITIAL_VISIBLE_MESSAGES).coerceAtLeast(0)
        }
    }
    val visibleMessageStartValue = visibleMessageStart
        ?.coerceIn(0, conversation.messageNodes.size.coerceAtLeast(0))
        ?: defaultVisibleStart
    val visibleMessageNodes = remember(conversation.messageNodes, visibleMessageStartValue) {
        conversation.messageNodes.drop(visibleMessageStartValue)
    }
    val visibleConversation = remember(conversation, visibleMessageNodes) {
        conversation.copy(messageNodes = visibleMessageNodes)
    }
    val memoryMessages = remember(conversation.messageNodes) {
        conversation.messageNodes
            .flatMap { it.messages }
            .associateBy { it.id.toString() }
    }

    fun loadOlderMessages() {
        val currentStart = visibleMessageStartValue
        if (currentStart <= 0 || pendingWindowAnchor != null) return
        pendingWindowAnchor = Triple(
            currentStart,
            chatListState.firstVisibleItemIndex,
            chatListState.firstVisibleItemScrollOffset,
        )
        visibleMessageStart = (currentStart - OLDER_MESSAGE_PAGE).coerceAtLeast(0)
    }

    LaunchedEffect(visibleMessageNodes.size, pendingWindowAnchor) {
        val anchor = pendingWindowAnchor ?: return@LaunchedEffect
        val added = anchor.first - visibleMessageStartValue
        if (added > 0) {
            chatListState.scrollToItem(anchor.second + added, anchor.third)
        }
        pendingWindowAnchor = null
    }

    LaunchedEffect(conversationLoaded, conversation.messageNodes.size, nodeId) {
        if (!conversationLoaded) return@LaunchedEffect
        if (visibleMessageStart == null) {
            visibleMessageStart = defaultVisibleStart
        }
    }

    var chatListInitialized by rememberSaveable(conversation.id.toString()) { mutableStateOf(false) }
    LaunchedEffect(nodeId, conversation.id, visibleMessageNodes.size) {
        if (!chatListInitialized && visibleMessageNodes.isNotEmpty()) {
            chatListInitialized = true
            if (nodeId != null) {
                val index = visibleMessageNodes.indexOfFirst { it.id == nodeId }
                if (index >= 0) {
                    chatListState.scrollToItem(index)
                }
            } else {
                chatListState.requestScrollToItem(visibleMessageNodes.size + 10)
                if (setting.displaySetting.enableAutoScroll) {
                    repeat(10) { attempt ->
                        delay(if (attempt == 0) 150 else 350)
                        if (chatListState.isScrollInProgress) return@LaunchedEffect
                        chatListState.scrollToItem(visibleMessageNodes.size + 10)
                    }
                }
            }
        }
    }

    when {
        isBigScreen -> {
            PermanentNavigationDrawer(
                drawerContent = {
                    ChatDrawerContent(
                        navController = navController,
                        current = conversation,
                        vm = vm,
                        settings = setting
                    )
                }
            ) {
                ChatPageContent(
                    onStartVoiceMode = startVoiceMode,
                    inputState = inputState,
                    loadingJob = loadingJob,
                    conversationLoaded = conversationLoaded,
                    processingStatus = processingStatus,
                    setting = setting,
                    conversation = conversation,
                    visibleConversation = visibleConversation,
                    memoryMessages = memoryMessages,
                    hasOlderMessages = visibleMessageStartValue > 0,
                    onLoadOlderMessages = ::loadOlderMessages,
                    drawerState = drawerState,
                    navController = navController,
                    vm = vm,
                    chatListState = chatListState,
                    assistant = assistant,
                    currentChatModel = currentChatModel,
                    bigScreen = true,
                    memoryEntries = memoryEntries,
                    errors = errors,
                    onDismissError = { vm.dismissError(it) },
                    onClearAllErrors = { vm.clearAllErrors() },
                )
            }
        }

        else -> {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ChatDrawerContent(
                        navController = navController,
                        current = conversation,
                        vm = vm,
                        settings = setting
                    )
                }
            ) {
                ChatPageContent(
                    onStartVoiceMode = startVoiceMode,
                    inputState = inputState,
                    loadingJob = loadingJob,
                    conversationLoaded = conversationLoaded,
                    processingStatus = processingStatus,
                    setting = setting,
                    conversation = conversation,
                    visibleConversation = visibleConversation,
                    memoryMessages = memoryMessages,
                    hasOlderMessages = visibleMessageStartValue > 0,
                    onLoadOlderMessages = ::loadOlderMessages,
                    drawerState = drawerState,
                    navController = navController,
                    vm = vm,
                    chatListState = chatListState,
                    assistant = assistant,
                    currentChatModel = currentChatModel,
                    bigScreen = false,
                    memoryEntries = memoryEntries,
                    errors = errors,
                    onDismissError = { vm.dismissError(it) },
                    onClearAllErrors = { vm.clearAllErrors() },
                )
            }
            BackHandler(drawerState.isOpen) {
                scope.launch { drawerState.close() }
            }
        }
    }

    if (showFirstUserSetup) {
        UserSettingsDialog(
            settings = setting.displaySetting,
            firstSetup = true,
            onDismiss = { showFirstUserSetup = false },
            onSave = { displaySetting ->
                vm.updateSettings {
                    it.copy(displaySetting = displaySetting.copy(userSetupShown = true))
                }
                showFirstUserSetup = false
            },
        )
    }
}

@Composable
private fun ConversationLoadingPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.luzzy_chat_loading_conversation),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun ChatPageContent(
    onStartVoiceMode: () -> Unit,
    inputState: ChatInputState,
    loadingJob: Job?,
    conversationLoaded: Boolean,
    processingStatus: String? = null,
    setting: Settings,
    bigScreen: Boolean,
    conversation: Conversation,
    visibleConversation: Conversation,
    memoryMessages: Map<String, UIMessage>,
    hasOlderMessages: Boolean,
    onLoadOlderMessages: () -> Unit,
    drawerState: DrawerState,
    navController: Navigator,
    vm: ChatVM,
    chatListState: LazyListState,
    assistant: Assistant,
    currentChatModel: Model?,
    memoryEntries: List<me.rerere.rikkahub.data.model.RpMemoryEntry>,
    errors: List<ChatError>,
    onDismissError: (Uuid) -> Unit,
    onClearAllErrors: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val workspaceRepository: WorkspaceRepository = koinInject()
    val sessionActivity by vm.sessionActivity.collectAsStateWithLifecycle()

    var previewMode by rememberSaveable { mutableStateOf(false) }
    val selectionState = rememberChatSelectionState()
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val hazeState = rememberHazeState()
    var showFilesSheet by remember { mutableStateOf(false) }
    val attachmentPickerActions = rememberChatAttachmentPickerActions(
        inputState = inputState,
        setting = setting,
        onAttachmentAdded = { showFilesSheet = false },
    )
    val allowAudioVideoAttachments =
        currentChatModel?.findProvider(setting.providers) is ProviderSetting.Google

    val completionProviders = remember(assistant.workspaceId, conversation.workspaceCwd, workspaceRepository) {
        assistant.workspaceId?.let { workspaceId ->
            listOf(
                WorkspaceCompletionProvider(
                    workspaceId = workspaceId.toString(),
                    repository = workspaceRepository,
                    currentCwd = conversation.workspaceCwd,
                )
            )
        }.orEmpty()
    }

    // 列表滚到标题栏下面时才显示胶囊背景，空页面或在顶部时按钮直接浮在背景上
    // 概览页有自己的列表，切过去后跟着它判断
    val previewListState = rememberLazyListState()
    val chatScrollAnchor = remember { ChatScrollAnchorState() }
    val listScrolledUnderTopBar by remember(chatListState, previewListState) {
        derivedStateOf {
            if (previewMode) previewListState.canScrollBackward else chatListState.canScrollBackward
        }
    }

    TTSAutoPlay(vm = vm, setting = setting, conversation = conversation)

    BackHandler(previewMode) {
        previewMode = false
    }

    // 稳定标识只看启用集合，脚本内容变化不改变这个 key
    val activeUiScriptIds = remember(setting.uiScripts, setting.uiScriptSettings, assistant.uiScriptIds) {
        setting.activeUiScriptsOf(assistant).map { it.id }
    }
    val activeUiScripts = setting.uiScripts.filter { it.id in activeUiScriptIds }
    val chatBackgroundColor = rememberChatBackgroundColor(assistant)
    UiScriptRuntime(
        scripts = activeUiScripts,
        settings = setting.uiScriptSettings,
        conversation = conversation,
        onSendText = { text ->
            vm.handleMessageSend(listOf(UIMessagePart.Text(text)))
        },
        onAlert = { message -> toaster.show(message) },
    ) {
    CompositionLocalProvider(LocalChatBackgroundColor provides chatBackgroundColor) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize()
        ) {
        AssistantBackground(setting = setting, modifier = Modifier.hazeSource(hazeState))
        Crossfade(
            targetState = activeUiScripts,
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "uiScriptBackground",
        ) { scripts ->
            if (scripts.isEmpty()) {
                Box(Modifier.fillMaxSize())
            } else {
                UiScriptBackground(scripts = scripts, settings = setting.uiScriptSettings)
            }
        }
        Scaffold(
            topBar = {
                TopBar(
                    settings = setting,
                    chatModel = currentChatModel,
                    conversation = conversation,
                    conversationLoaded = conversationLoaded,
                    bigScreen = bigScreen,
                    drawerState = drawerState,
                    hazeState = hazeState,
                    showCapsuleBackground = listScrolledUnderTopBar,
                    memoryCount = memoryEntries.size,
                    onNewChat = {
                        navigateToChatPage(navController)
                    },
                    onOpenMemory = {
                        navController.navigate(Screen.ConversationMemory(conversation.id.toString()))
                    },
                    onShowOverview = {
                        selectionState.selecting = false
                        previewMode = true
                    },
                    onExport = {
                        // 跟消息上的分享一样进入多选，默认全选，用户可以再挑
                        previewMode = false
                        selectionState.start(conversation.messageNodes.map { it.id })
                    },
                    onDelete = {
                        showDeleteConfirm = true
                    },
                    onUpdateTitle = {
                        vm.updateTitle(it)
                    }
                )
            },
            bottomBar = {
                val rtkStatsStore: RtkStatsStore = koinInject()
                val rtkStats by rtkStatsStore.stats.collectAsStateWithLifecycle()
                val conversationSavedTokens = if (CompactionProfiles.weaveEnabled(assistant.memoryMode)) {
                    rtkStats.byConversation[conversation.id.toString()]?.savedTokens ?: 0.0
                } else {
                    0.0
                }
                val messageQueue by vm.messageQueue.collectAsStateWithLifecycle()
                val voiceState by vm.voiceSession.state.collectAsStateWithLifecycle()
                val backgroundTasks by vm.backgroundTasks.collectAsStateWithLifecycle()
                var showBackgroundTasks by remember { mutableStateOf(false) }
                if (showBackgroundTasks) {
                    BackgroundTasksSheet(
                        tasks = backgroundTasks,
                        onStop = vm::stopBackgroundTask,
                        onDismiss = { showBackgroundTasks = false },
                    )
                }
                ChatInput(
                    compressionSavedTokens = conversationSavedTokens.roundToInt(),
                    onStartVoiceMode = onStartVoiceMode,
                    voiceState = voiceState,
                    onStopVoiceMode = vm.voiceSession::stop,
                    state = inputState,
                    messageQueue = messageQueue,
                    onRemoveQueuedMessage = vm::removeQueuedMessage,
                    onBeginEditQueuedMessage = vm::beginEditQueuedMessage,
                    onFinishEditQueuedMessage = vm::finishEditQueuedMessage,
                    onResumeMessageQueue = vm::resumeMessageQueue,
                    runningBackgroundTasks = backgroundTasks.count { it.status == BackgroundShellStatus.RUNNING },
                    onShowBackgroundTasks = { showBackgroundTasks = true },
                    loading = loadingJob != null,
                    settings = setting,
                    assistant = assistant,
                    chatModel = currentChatModel,
                    hazeState = hazeState,
                    completionProviders = completionProviders,
                    onCancelClick = {
                        vm.stopGeneration()
                    },
                    onSendClick = {
                        if (currentChatModel == null) {
                            toaster.show("请先选择模型", type = ToastType.Error)
                            return@ChatInput
                        }
                        if (inputState.isEditing()) {
                            vm.handleMessageEdit(
                                parts = inputState.getContents(),
                                messageId = inputState.editingMessage!!,
                            )
                        } else {
                            chatScrollAnchor.followLatest()
                            vm.handleMessageSend(inputState.getContents())
                        }
                        inputState.clearInput()
                    },
                    onLongSendClick = {
                        if (inputState.isEditing()) {
                            vm.handleMessageEdit(
                                parts = inputState.getContents(),
                                messageId = inputState.editingMessage!!,
                            )
                        } else {
                            chatScrollAnchor.followLatest()
                            vm.handleMessageSend(content = inputState.getContents(), answer = false)
                        }
                        inputState.clearInput()
                    },
                    onUpdateChatModel = vm::setChatModel,
                    onUpdateAssistant = vm::updateAssistant,
                    onMoreClick = {
                        showFilesSheet = true
                    },
                )
            },
            containerColor = Color.Transparent,
        ) { innerPadding ->
            val showStudio = conversationLoaded && conversation.messageNodes.isEmpty() &&
                loadingJob == null && errors.isEmpty() && !previewMode
            if (showStudio) {
                ChatStudioHome(
                    navController = navController,
                    assistant = assistant,
                    workspaceRepository = workspaceRepository,
                    needsModelSetup = currentChatModel == null,
                    modifier = Modifier.padding(innerPadding),
                ) {
                    if (assistant.allowConversationSystemPrompt) {
                        ConversationSystemPromptButton(
                            customSystemPrompt = conversation.customSystemPrompt,
                            onSystemPromptChange = vm::updateConversationSystemPrompt,
                        )
                    }
                }
            } else if (conversationLoaded) {
            ChatList(
                innerPadding = innerPadding,
                conversation = visibleConversation,
                state = chatListState,
                previewListState = previewListState,
                selectionState = selectionState,
                scrollAnchor = chatScrollAnchor,
                loading = loadingJob != null,
                compressing = sessionActivity == SessionActivity.Compressing,
                processingStatus = processingStatus,
                previewMode = previewMode,
                onPreviewModeChange = { previewMode = it },
                settings = setting,
                memoryEntries = memoryEntries,
                memoryMessages = memoryMessages,
                hasOlderMessages = hasOlderMessages,
                onLoadOlderMessages = onLoadOlderMessages,
                hazeState = hazeState,
                errors = errors,
                onDismissError = onDismissError,
                onClearAllErrors = onClearAllErrors,
                onRegenerate = {
                    chatScrollAnchor.anchorTurnOf(conversation.messageNodes, it.id)
                    vm.regenerateAtMessage(it)
                },
                onEdit = {
                    inputState.editingMessage = it.id
                    inputState.setContents(it.parts)
                },
                onForkMessage = {
                    scope.launch {
                        val fork = vm.forkMessage(message = it)
                        navigateToChatPage(navController, chatId = fork.id)
                    }
                },
                onDelete = {
                    if (loadingJob != null) {
                        vm.showDeleteBlockedWhileGeneratingError()
                    } else {
                        vm.deleteMessage(it)
                    }
                },
                onUpdateMessage = { newNode ->
                    vm.selectMessageNode(newNode.id, newNode.selectIndex)
                },
                onClickSuggestion = { suggestion ->
                    inputState.editingMessage = null
                    inputState.setMessageText(suggestion)
                },
                onTranslate = { message, locale ->
                    vm.translateMessage(message, locale)
                },
                onClearTranslation = { message ->
                    vm.clearTranslationField(message.id)
                },
                onJumpToMessage = { index ->
                    previewMode = false
                    scope.launch {
                        chatListState.requestScrollToItem(index)
                    }
                },
                onToolApproval = { toolCallId, approved, reason ->
                    vm.handleToolApproval(toolCallId, approved, reason)
                },
                onToolAnswer = { toolCallId, answer ->
                    vm.handleToolAnswer(toolCallId, answer)
                },
                onToggleFavorite = { node ->
                    vm.toggleMessageFavorite(node)
                },
                onConversationSystemPromptChange = { newPrompt ->
                    vm.updateConversationSystemPrompt(newPrompt)
                },
            )
            } else {
                ConversationLoadingPlaceholder(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }
        }

        RikkaConfirmDialog(
            show = showDeleteConfirm,
            title = stringResource(R.string.confirm_delete),
            confirmText = stringResource(R.string.delete),
            dismissText = stringResource(R.string.cancel),
            onConfirm = {
                showDeleteConfirm = false
                scope.launch {
                    vm.deleteConversation(conversation).join()
                    navigateToChatPage(navController)
                }
            },
            onDismiss = { showDeleteConfirm = false },
            text = { Text(stringResource(R.string.chat_page_delete_conversation_confirm)) },
        )

        if (showFilesSheet) {
            ChatFilesPickerSheet(
                inputState = inputState,
                setting = setting,
                conversation = conversation,
                assistant = assistant,
                chatModel = currentChatModel,
                vm = vm,
                attachmentPickerActions = attachmentPickerActions,
                onStartVoiceMode = onStartVoiceMode,
                onDismiss = { showFilesSheet = false },
            )
        }

        }
    }
    }
}

@Composable
private fun ChatFilesPickerSheet(
    inputState: ChatInputState,
    setting: Settings,
    conversation: Conversation,
    assistant: Assistant,
    chatModel: Model?,
    vm: ChatVM,
    attachmentPickerActions: ChatAttachmentPickerActions,
    onStartVoiceMode: () -> Unit,
    onDismiss: () -> Unit,
) {
    val voiceState by vm.voiceSession.state.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var showCompressDialog by remember { mutableStateOf(false) }

    fun dismissAll() {
        showCompressDialog = false
        onDismiss()
    }

    val filesSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(
        sheetState = filesSheetState,
        onDismissRequest = { dismissAll() },
    ) {
        FilesPicker(
            conversation = conversation,
            state = inputState,
            assistant = assistant,
            chatModel = chatModel,
            mcpManager = vm.mcpManager,
            onCompressContext = vm::handleCompressContext,
            onUpdateAssistant = vm::updateAssistant,
            onUpdateWorkspaceCwd = vm::updateWorkspaceCwd,
            onUpdateSearchMode = { mode ->
                vm.updateSearch(
                    enableWebSearch = mode == SearchMode.LOCAL,
                    builtInSearch = mode == SearchMode.BUILT_IN,
                )
            },
            onUpdateSearchService = { index ->
                vm.updateSettings { it.copy(searchServiceSelected = index) }
            },
            showCompressDialog = showCompressDialog,
            onShowCompressDialogChange = { showCompressDialog = it },
            onDismiss = { dismissAll() },
            onTakePic = attachmentPickerActions.onTakePicture,
            onPickImage = attachmentPickerActions.onPickImage,
            onPickVideo = attachmentPickerActions.onPickVideo,
            onPickAudio = attachmentPickerActions.onPickAudio,
            onPickFile = attachmentPickerActions.onPickFile,
            onSketch = attachmentPickerActions.onSketch,
            onStartVoiceMode = if (
                setting.getSelectedASRProvider()?.supportsServerVadVoiceMode == true &&
                voiceState.phase == VoicePhase.Off
            ) {
                {
                    dismissAll()
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    onStartVoiceMode()
                }
            } else null,
        )
    }
}

@Composable
private fun TopBar(
    settings: Settings,
    chatModel: Model?,
    conversation: Conversation,
    conversationLoaded: Boolean,
    drawerState: DrawerState,
    bigScreen: Boolean,
    hazeState: HazeState,
    showCapsuleBackground: Boolean,
    memoryCount: Int,
    onNewChat: () -> Unit,
    onOpenMemory: () -> Unit,
    onShowOverview: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onUpdateTitle: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val titleState = useEditState<String> {
        onUpdateTitle(it)
    }

    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        navigationIcon = {
            if (!bigScreen) {
                ChatTopBarCapsule(
                    hazeState = hazeState,
                    displaySetting = settings.displaySetting,
                    showBackground = showCapsuleBackground,
                    modifier = Modifier.padding(start = 8.dp, end = 4.dp),
                ) {
                    IconButton(
                        onClick = {
                            scope.launch { drawerState.open() }
                        }
                    ) {
                        Icon(HugeIcons.Menu03, stringResource(R.string.studio_sidebar_open))
                    }
                }
            }
        },
        title = {
            val editTitleWarning = stringResource(R.string.chat_page_edit_title_warning)
            Surface(
                onClick = {
                    if (conversation.messageNodes.isNotEmpty()) {
                        titleState.open(conversation.title)
                    } else {
                        toaster.show(editTitleWarning, type = ToastType.Warning)
                    }
                },
                color = Color.Transparent,
            ) {
                Column {
                    Text(
                        text = if (conversationLoaded) {
                            conversation.title.ifBlank { stringResource(R.string.chat_page_new_chat) }
                        } else {
                            stringResource(R.string.luzzy_chat_loading_conversation)
                        },
                        maxLines = 1,
                        style = MaterialTheme.typography.titleMedium,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = chatModel?.displayName?.let { "LuzzyRi · $it" } ?: stringResource(R.string.app_name),
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        },
        actions = {
            ChatTopBarCapsule(
                hazeState = hazeState,
                displaySetting = settings.displaySetting,
                showBackground = showCapsuleBackground,
                modifier = Modifier.padding(start = 4.dp, end = 8.dp),
            ) {
                IconButton(
                    onClick = {
                        onNewChat()
                    }
                ) {
                    Icon(HugeIcons.MessageAdd01, stringResource(R.string.chat_page_new_chat))
                }
                ChatPageMenu(
                    enabled = conversation.messageNodes.isNotEmpty(),
                    memoryCount = memoryCount,
                    onShowOverview = onShowOverview,
                    onExport = onExport,
                    onDelete = onDelete,
                    onOpenMemory = onOpenMemory,
                )
            }
        },
    )
    titleState.EditStateContent { title, onUpdate ->
        AlertDialog(
            onDismissRequest = {
                titleState.dismiss()
            },
            title = {
                Text(stringResource(R.string.chat_page_edit_title))
            },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = onUpdate,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        titleState.confirm()
                    }
                ) {
                    Text(stringResource(R.string.chat_page_save))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        titleState.dismiss()
                    }
                ) {
                    Text(stringResource(R.string.chat_page_cancel))
                }
            }
        )
    }
}

// 顶栏右侧的会话菜单；空对话没有内容可概览、导出或删除，菜单项全部置灰
@Composable
private fun ChatPageMenu(
    enabled: Boolean,
    memoryCount: Int,
    onShowOverview: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onOpenMemory: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    @Composable
    fun MenuItem(
        text: String,
        icon: ImageVector,
        index: Int,
        count: Int,
        destructive: Boolean = false,
        enabledOverride: Boolean? = null,
        onClick: () -> Unit,
    ) {
        DropdownMenuItem(
            text = { Text(text) },
            onClick = {
                expanded = false
                onClick()
            },
            shape = MenuDefaults.itemShape(index = index, count = count).shape,
            leadingIcon = { Icon(icon, contentDescription = null) },
            enabled = enabledOverride ?: enabled,
            colors = if (destructive) {
                val errorColor = MaterialTheme.colorScheme.error
                MenuDefaults.itemColors(textColor = errorColor, leadingIconColor = errorColor)
            } else {
                MenuDefaults.itemColors()
            },
        )
    }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(HugeIcons.MoreVertical, stringResource(R.string.more_options))
        }
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 3)) {
                MenuItem(
                    text = stringResource(R.string.chat_page_conversation_map),
                    icon = HugeIcons.LeftToRightListBullet,
                    index = 0,
                    count = 3,
                    onClick = onShowOverview,
                )
                MenuItem(
                    text = stringResource(R.string.export_title),
                    icon = HugeIcons.Share04,
                    index = 1,
                    count = 3,
                    onClick = onExport,
                )
                MenuItem(
                    text = stringResource(R.string.luzzy_memory_menu_count, memoryCount),
                    icon = HugeIcons.Brain02,
                    index = 2,
                    count = 3,
                    enabledOverride = true,
                    onClick = onOpenMemory,
                )
            }
            Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 1, count = 2)) {
                MenuItem(
                    text = stringResource(R.string.delete),
                    icon = HugeIcons.Delete01,
                    index = 0,
                    count = 1,
                    destructive = true,
                    onClick = onDelete,
                )
            }
        }
    }
}
