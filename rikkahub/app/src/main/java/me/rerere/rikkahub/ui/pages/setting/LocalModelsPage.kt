package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.ai.provider.ProviderManager
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Download04
import me.rerere.hugeicons.stroke.Refresh01
import me.rerere.hugeicons.stroke.Search01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.refreshLocalProviderModels
import me.rerere.rikkahub.data.localmodels.LocalModelCatalog
import me.rerere.rikkahub.data.localmodels.LocalModelDownloadManager
import me.rerere.rikkahub.data.localmodels.LocalModelEntry
import me.rerere.rikkahub.data.localmodels.LocalModelKind
import me.rerere.rikkahub.data.localmodels.RemoteModelCatalog
import me.rerere.rikkahub.data.localmodels.RemoteModelSummary
import me.rerere.rikkahub.data.localmodels.totalByteSize
import me.rerere.rikkahub.ui.components.nav.BackButton
import okhttp3.OkHttpClient
import org.koin.compose.koinInject

internal enum class ModelHubTab { DISCOVER, ON_DEVICE }

internal enum class ModelHubSort(val apiValue: String) {
    RECOMMENDED("downloads"),
    LATEST("lastModified"),
}

private sealed interface RemoteListState {
    data object Loading : RemoteListState
    data class Ready(val items: List<RemoteModelSummary>) : RemoteListState
}

private val ACTIVE_DOWNLOAD_PHASES = setOf(
    LocalModelDownloadManager.Phase.DOWNLOADING,
    LocalModelDownloadManager.Phase.VERIFYING,
    LocalModelDownloadManager.Phase.PAUSED,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalModelsPage() {
    val manager: LocalModelDownloadManager = koinInject()
    val settingsStore = koinInject<SettingsStore>()
    val providerManager = koinInject<ProviderManager>()
    val client = koinInject<OkHttpClient>()
    val catalog = remember(client) { RemoteModelCatalog(client) }
    val states by manager.states.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable { mutableStateOf(ModelHubTab.DISCOVER) }
    var query by rememberSaveable { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(ModelHubSort.RECOMMENDED) }
    var remoteRefresh by remember { mutableIntStateOf(0) }
    var dataRevision by remember { mutableIntStateOf(0) }
    var detailRefresh by remember { mutableIntStateOf(0) }

    var remoteListState by remember { mutableStateOf<RemoteListState>(RemoteListState.Loading) }
    var detailState by remember { mutableStateOf<RemoteDetailState>(RemoteDetailState.Idle) }
    var installedEntries by remember { mutableStateOf<List<LocalModelEntry>>(emptyList()) }

    var selectedRemoteId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedLocalId by rememberSaveable { mutableStateOf<String?>(null) }
    var showRemoteSheet by remember { mutableStateOf(false) }
    var showLocalSheet by remember { mutableStateOf(false) }
    var showDownloads by remember { mutableStateOf(false) }
    var downloadedEntries by remember { mutableStateOf<Map<String, LocalModelEntry>>(emptyMap()) }

    val isWide = LocalConfiguration.current.screenWidthDp >= ModelHub.WIDE_BREAKPOINT_DP

    // 旋转到宽屏后不再需要底部详情面板，关闭以免与右侧详情重复。
    LaunchedEffect(isWide) {
        if (isWide) {
            showRemoteSheet = false
            showLocalSheet = false
        }
    }

    // 搜索输入 debounce 300ms，避免每次按键都打网络/重排列表。
    LaunchedEffect(query) {
        delay(300)
        debouncedQuery = query
    }

    // 保留旧页面的认领逻辑：升级前已下载的文件复核 SHA-256 后补写指纹；
    // 每次安装/删除后重新计算已安装列表并同步本地 Provider 模型列表。
    LaunchedEffect(dataRevision) {
        val result = withContext(Dispatchers.IO) {
            val legacy = LocalModelCatalog.downloadable.filter {
                manager.fileOf(it).isFile && !manager.isInstalled(it)
            }
            var claimed = false
            legacy.forEach { entry ->
                if (manager.verifyExistingFile(entry)) claimed = true
            }
            val installed = LocalModelCatalog.models
                .filter { it.verified && manager.isInstalled(it) }
                .sortedBy { it.displayName.lowercase() }
            claimed to installed
        }
        installedEntries = result.second
        settingsStore.refreshLocalProviderModels(providerManager)
        if (result.first) dataRevision += 1
    }

    LaunchedEffect(tab, debouncedQuery, sort, remoteRefresh) {
        if (tab != ModelHubTab.DISCOVER) return@LaunchedEffect
        remoteListState = RemoteListState.Loading
        val items = withContext(Dispatchers.IO) {
            catalog.search(debouncedQuery.trim(), sort.apiValue)
        }
        remoteListState = RemoteListState.Ready(items)
    }

    LaunchedEffect(selectedRemoteId, detailRefresh) {
        val id = selectedRemoteId
        if (id == null) {
            detailState = RemoteDetailState.Idle
            return@LaunchedEffect
        }
        detailState = RemoteDetailState.Loading
        detailState = withContext(Dispatchers.IO) {
            catalog.detail(id)?.let { RemoteDetailState.Ready(it) } ?: RemoteDetailState.Failed
        }
    }

    val detail = (detailState as? RemoteDetailState.Ready)?.detail
    var selectedFileName by remember(detail?.id) {
        mutableStateOf(detail?.ggufFiles?.firstOrNull()?.fileName)
    }
    val selectedFile = detail?.ggufFiles?.firstOrNull { it.fileName == selectedFileName }
        ?: detail?.ggufFiles?.firstOrNull()

    var modelScopeProbe by remember(detail?.id) { mutableStateOf(SourceProbe.PROBING) }
    LaunchedEffect(detail?.id) {
        val id = detail?.id ?: return@LaunchedEffect
        modelScopeProbe = SourceProbe.PROBING
        modelScopeProbe = if (withContext(Dispatchers.IO) { catalog.probeModelScope(id) }) {
            SourceProbe.AVAILABLE
        } else {
            SourceProbe.UNAVAILABLE
        }
    }

    val remoteEntry = remember(detail, selectedFile, modelScopeProbe) {
        if (detail != null && selectedFile != null) {
            buildRemoteEntry(detail, selectedFile, modelScopeProbe == SourceProbe.AVAILABLE)
        } else {
            null
        }
    }
    val remoteInstalled by produceState(false, remoteEntry, dataRevision) {
        value = withContext(Dispatchers.IO) {
            remoteEntry?.let { manager.isInstalled(it) } ?: false
        }
    }
    val remoteDownloadState = remoteEntry?.let { states[it.id] }
    val selectedLocal = remember(selectedLocalId, installedEntries) {
        installedEntries.firstOrNull { it.id == selectedLocalId }
    }

    val knownEntries = remember(downloadedEntries) {
        LocalModelCatalog.models.associateBy { it.id } + downloadedEntries
    }
    val downloadTasks = remember(states, knownEntries) {
        states.mapNotNull { (id, state) -> knownEntries[id]?.let { ModelDownloadTask(it, state) } }
            .sortedWith(compareBy({ phaseOrder(it.state.phase) }, { it.entry.displayName.lowercase() }))
    }
    val activeDownloadCount = remember(states) {
        states.values.count { it.phase in ACTIVE_DOWNLOAD_PHASES }
    }

    val downloadModel: (LocalModelEntry) -> Unit = { entry ->
        downloadedEntries = downloadedEntries + (entry.id to entry)
        scope.launch {
            manager.download(entry)
            dataRevision += 1
        }
    }
    val pauseModel: (LocalModelEntry) -> Unit = { entry -> manager.pause(entry) }
    val deleteModel: (LocalModelEntry) -> Unit = { entry ->
        manager.delete(entry)
        downloadedEntries = downloadedEntries - entry.id
        dataRevision += 1
    }
    val deleteLocal: (LocalModelEntry) -> Unit = { entry ->
        manager.delete(entry)
        if (selectedLocalId == entry.id) selectedLocalId = null
        if (showLocalSheet) showLocalSheet = false
        dataRevision += 1
    }

    val onSelectRemote: (RemoteModelSummary) -> Unit = { summary ->
        if (selectedRemoteId != summary.id) {
            selectedRemoteId = summary.id
            detailState = RemoteDetailState.Loading
            detailRefresh += 1
        }
        if (!isWide) showRemoteSheet = true
    }
    val onSelectLocal: (LocalModelEntry) -> Unit = { entry ->
        selectedLocalId = entry.id
        if (!isWide) showLocalSheet = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.model_hub_title)) },
                navigationIcon = { BackButton() },
                actions = {
                    IconButton(onClick = { showDownloads = true }) {
                        BadgedBox(
                            badge = {
                                if (activeDownloadCount > 0) {
                                    Badge {
                                        Text(activeDownloadCount.toString())
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = HugeIcons.Download04,
                                contentDescription = stringResource(R.string.model_hub_downloads),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                ModelHubTab.entries.forEachIndexed { index, item ->
                    SegmentedButton(
                        selected = tab == item,
                        onClick = { tab = item },
                        shape = SegmentedButtonDefaults.itemShape(index, ModelHubTab.entries.size),
                    ) {
                        Text(
                            stringResource(
                                if (item == ModelHubTab.DISCOVER) {
                                    R.string.model_hub_tab_discover
                                } else {
                                    R.string.model_hub_tab_on_device
                                }
                            )
                        )
                    }
                }
            }
            HubToolbar(
                tab = tab,
                query = query,
                onQueryChange = { query = it },
                sort = sort,
                onSortChange = { sort = it },
                onRefresh = {
                    remoteRefresh += 1
                    dataRevision += 1
                },
            )
            if (isWide) {
                Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    Surface(
                        modifier = Modifier
                            .weight(ModelHub.LIST_WEIGHT)
                            .fillMaxSize(),
                        color = MaterialTheme.colorScheme.surface,
                    ) {
                        if (tab == ModelHubTab.DISCOVER) {
                            DiscoverList(
                                state = remoteListState,
                                selectedId = selectedRemoteId,
                                onSelect = onSelectRemote,
                                catalog = catalog,
                            )
                        } else {
                            LocalModelList(
                                entries = installedEntries,
                                filter = debouncedQuery,
                                selectedId = selectedLocalId,
                                onSelect = onSelectLocal,
                                catalog = catalog,
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .weight(ModelHub.DETAIL_WEIGHT)
                            .fillMaxSize(),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        if (tab == ModelHubTab.DISCOVER) {
                            RemoteModelDetailPanel(
                                state = if (selectedRemoteId == null) {
                                    RemoteDetailState.Idle
                                } else {
                                    detailState
                                },
                                selectedFile = selectedFile,
                                onSelectFile = { selectedFileName = it.fileName },
                                modelScopeProbe = modelScopeProbe,
                                entry = remoteEntry,
                                downloadState = remoteDownloadState,
                                installed = remoteInstalled,
                                onDownload = downloadModel,
                                onPause = pauseModel,
                                onDelete = deleteModel,
                                onRetry = { detailRefresh += 1 },
                                catalog = catalog,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            if (selectedLocal == null) {
                                LocalDetailPlaceholder(Modifier.fillMaxSize())
                            } else {
                                val local = selectedLocal
                                LocalModelDetailPanel(
                                    entry = local,
                                    installPath = manager.fileOf(local).absolutePath,
                                    catalog = catalog,
                                    onDelete = { deleteLocal(local) },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    if (tab == ModelHubTab.DISCOVER) {
                        DiscoverList(
                            state = remoteListState,
                            selectedId = selectedRemoteId,
                            onSelect = onSelectRemote,
                            catalog = catalog,
                        )
                    } else {
                        LocalModelList(
                            entries = installedEntries,
                            filter = debouncedQuery,
                            selectedId = selectedLocalId,
                            onSelect = onSelectLocal,
                            catalog = catalog,
                        )
                    }
                }
            }
        }
    }

    if (showRemoteSheet) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(
            onDismissRequest = { showRemoteSheet = false },
            sheetState = sheetState,
        ) {
            RemoteModelDetailPanel(
                state = detailState,
                selectedFile = selectedFile,
                onSelectFile = { selectedFileName = it.fileName },
                modelScopeProbe = modelScopeProbe,
                entry = remoteEntry,
                downloadState = remoteDownloadState,
                installed = remoteInstalled,
                onDownload = downloadModel,
                onPause = pauseModel,
                onDelete = deleteModel,
                onRetry = { detailRefresh += 1 },
                catalog = catalog,
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.9f),
            )
        }
    }

    if (showLocalSheet && selectedLocal != null) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(
            onDismissRequest = { showLocalSheet = false },
            sheetState = sheetState,
        ) {
            LocalModelDetailPanel(
                entry = selectedLocal,
                installPath = manager.fileOf(selectedLocal).absolutePath,
                catalog = catalog,
                onDelete = { deleteLocal(selectedLocal) },
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.85f),
            )
        }
    }

    if (showDownloads) {
        LocalModelDownloadsSheet(
            tasks = downloadTasks,
            catalog = catalog,
            onDismiss = { showDownloads = false },
            onPause = pauseModel,
            onResume = downloadModel,
            onDelete = deleteModel,
        )
    }
}

@Composable
private fun HubToolbar(
    tab: ModelHubTab,
    query: String,
    onQueryChange: (String) -> Unit,
    sort: ModelHubSort,
    onSortChange: (ModelHubSort) -> Unit,
    onRefresh: () -> Unit,
) {
    var sortExpanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            placeholder = {
                Text(
                    text = stringResource(
                        if (tab == ModelHubTab.DISCOVER) {
                            R.string.model_hub_search_discover
                        } else {
                            R.string.model_hub_search_on_device
                        }
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(HugeIcons.Search01, contentDescription = null)
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = HugeIcons.Cancel01,
                            contentDescription = stringResource(R.string.model_hub_search_clear),
                        )
                    }
                }
            },
        )
        Box {
            AssistChip(
                onClick = { sortExpanded = true },
                label = {
                    Text(
                        stringResource(
                            if (sort == ModelHubSort.RECOMMENDED) {
                                R.string.model_hub_sort_recommended
                            } else {
                                R.string.model_hub_sort_latest
                            }
                        )
                    )
                },
                trailingIcon = {
                    Icon(HugeIcons.ArrowDown01, contentDescription = null)
                },
            )
            DropdownMenu(
                expanded = sortExpanded,
                onDismissRequest = { sortExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.model_hub_sort_recommended)) },
                    onClick = {
                        sortExpanded = false
                        onSortChange(ModelHubSort.RECOMMENDED)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.model_hub_sort_latest)) },
                    onClick = {
                        sortExpanded = false
                        onSortChange(ModelHubSort.LATEST)
                    },
                )
            }
        }
        IconButton(onClick = onRefresh) {
            Icon(
                imageVector = HugeIcons.Refresh01,
                contentDescription = stringResource(R.string.model_hub_refresh),
            )
        }
    }
}

@Composable
private fun DiscoverList(
    state: RemoteListState,
    selectedId: String?,
    onSelect: (RemoteModelSummary) -> Unit,
    catalog: RemoteModelCatalog,
    modifier: Modifier = Modifier,
) {
    when (state) {
        RemoteListState.Loading -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is RemoteListState.Ready -> {
            if (state.items.isEmpty()) {
                EmptyListState(
                    title = stringResource(R.string.model_hub_search_empty),
                    hint = stringResource(R.string.model_hub_search_empty_hint),
                    modifier = modifier,
                )
            } else {
                LazyColumn(
                    modifier = modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.items, key = { it.id }) { summary ->
                        RemoteModelCard(
                            summary = summary,
                            selected = summary.id == selectedId,
                            onClick = { onSelect(summary) },
                            catalog = catalog,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteModelCard(
    summary: RemoteModelSummary,
    selected: Boolean,
    onClick: () -> Unit,
    catalog: RemoteModelCatalog,
) {
    val updatedDate = formatModelDate(summary.updatedAt)
    val updatedLabel = if (updatedDate != null) {
        stringResource(R.string.model_hub_updated, updatedDate)
    } else {
        null
    }
    val stats = stringResource(
        R.string.model_hub_stats,
        formatModelCount(summary.downloads),
        formatModelCount(summary.likes),
    )
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ModelAvatar(author = summary.author, catalog = catalog, size = 32.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = summary.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = summary.author,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (updatedLabel != null) "$stats · $updatedLabel" else stats,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LocalModelList(
    entries: List<LocalModelEntry>,
    filter: String,
    selectedId: String?,
    onSelect: (LocalModelEntry) -> Unit,
    catalog: RemoteModelCatalog,
    modifier: Modifier = Modifier,
) {
    val needle = filter.trim()
    val filtered = remember(entries, needle) {
        if (needle.isEmpty()) {
            entries
        } else {
            entries.filter { entry ->
                entry.displayName.contains(needle, ignoreCase = true) ||
                    entry.repository.contains(needle, ignoreCase = true) ||
                    entry.fileName.contains(needle, ignoreCase = true)
            }
        }
    }
    if (filtered.isEmpty()) {
        EmptyListState(
            title = stringResource(
                if (needle.isEmpty()) R.string.model_hub_local_empty else R.string.model_hub_search_empty
            ),
            hint = stringResource(
                if (needle.isEmpty()) R.string.model_hub_local_empty_hint else R.string.model_hub_search_empty_hint
            ),
            modifier = modifier,
        )
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(filtered, key = { it.id }) { entry ->
            InstalledModelCard(
                entry = entry,
                selected = entry.id == selectedId,
                onClick = { onSelect(entry) },
                catalog = catalog,
            )
        }
    }
}

@Composable
private fun InstalledModelCard(
    entry: LocalModelEntry,
    selected: Boolean,
    onClick: () -> Unit,
    catalog: RemoteModelCatalog,
) {
    val kindLabel = stringResource(
        if (entry.kind == LocalModelKind.CHAT) {
            R.string.local_models_kind_chat
        } else {
            R.string.local_models_kind_embedding
        }
    )
    val summary = buildString {
        append(quantLabelOf(entry.fileName) ?: entry.fileName)
        append(" · ")
        append(formatModelBytes(entry.totalByteSize()))
        append(" · ")
        append(kindLabel)
    }
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ModelAvatar(
                author = entry.repository.substringBefore('/'),
                catalog = catalog,
                size = 32.dp,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = entry.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun EmptyListState(
    title: String,
    hint: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(R.mipmap.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(
            text = hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LocalDetailPlaceholder(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(R.mipmap.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(56.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.model_hub_local_detail_empty),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.model_hub_local_detail_empty_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun phaseOrder(phase: LocalModelDownloadManager.Phase): Int = when (phase) {
    LocalModelDownloadManager.Phase.DOWNLOADING -> 0
    LocalModelDownloadManager.Phase.VERIFYING -> 1
    LocalModelDownloadManager.Phase.PAUSED -> 2
    LocalModelDownloadManager.Phase.FAILED -> 3
    LocalModelDownloadManager.Phase.INSTALLED -> 4
    LocalModelDownloadManager.Phase.IDLE -> 5
}
