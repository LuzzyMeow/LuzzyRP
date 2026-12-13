package me.rerere.rikkahub.ui.pages.setting

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.FileImport
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.Alert02
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.RpMemoryRepository
import me.rerere.rikkahub.data.sync.importer.LocalImportCandidate
import me.rerere.rikkahub.data.sync.importer.LocalImportScanner
import me.rerere.rikkahub.data.sync.importer.LocalImportSnapshot
import me.rerere.rikkahub.data.sync.importer.LocalImportSource
import me.rerere.rikkahub.data.sync.importer.LuzzyConfigMigration
import me.rerere.rikkahub.data.sync.importer.MigrationSummary
import me.rerere.rikkahub.data.sync.importer.RpHubSnapshotMigration
import me.rerere.rikkahub.data.sync.importer.RpHubImportSummary
import me.rerere.rikkahub.data.sync.importer.TreeImportCandidate
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.CardGroupIcon
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.utils.plus
import me.rerere.rikkahub.utils.JsonInstant
import org.koin.compose.koinInject

@Composable
fun SettingMigrationPage() {
    val context = LocalContext.current
    val settingsStore: SettingsStore = koinInject()
    val database: AppDatabase = koinInject()
    val conversationRepository: ConversationRepository = koinInject()
    val memoryRepository: RpMemoryRepository = koinInject()
    val filesManager: FilesManager = koinInject()
    val scope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var isImporting by remember { mutableStateOf(false) }
    var migrationSummary by remember { mutableStateOf<MigrationSummary?>(null) }
    var rpHubSummary by remember { mutableStateOf<RpHubImportSummary?>(null) }
    var rpHubSummarySource by remember { mutableStateOf(LocalImportSource.LUZZYRP) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var candidates by remember { mutableStateOf<List<LocalImportCandidate>>(emptyList()) }
    var treeCandidates by remember { mutableStateOf<List<TreeImportCandidate>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var hasAllFilesAccess by remember { mutableStateOf(LocalImportScanner.canScanAllFiles()) }
    var hasRpHubSnapshot by remember { mutableStateOf(false) }
    var liveSnapshots by remember { mutableStateOf<List<LocalImportSnapshot>>(emptyList()) }

    val treePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        treeUri ?: return@rememberLauncherForActivityResult
        scope.launch {
            scanning = true
            treeCandidates = withContext(Dispatchers.IO) {
                runCatching { LocalImportScanner.scanTree(context, treeUri) }
                    .getOrDefault(emptyList())
            }
            scanning = false
        }
    }

    fun importStream(source: LocalImportSource, kind: me.rerere.rikkahub.data.sync.importer.CandidateKind, openInput: () -> java.io.InputStream) {
        scope.launch {
            isImporting = true
            runCatching {
                val current = settingsStore.awaitLoaded()
                val fingerprint = openInput().use { LocalImportScanner.fingerprintOf(it) }
                if (kind == me.rerere.rikkahub.data.sync.importer.CandidateKind.RP_HUB_SNAPSHOT) {
                    val (merged, summary) = RpHubSnapshotMigration.migrate(
                        context = context,
                        json = JsonInstant,
                        openInput = openInput,
                        fingerprint = fingerprint,
                        current = current,
                        assistantId = current.assistantId,
                        conversationRepository = conversationRepository,
                        memoryRepository = memoryRepository,
                        filesManager = filesManager,
                        importDao = database.importBatchDao(),
                    )
                    settingsStore.update { merged }
                    rpHubSummary = summary
                    rpHubSummarySource = source
                } else {
                    val (merged, summary) = LuzzyConfigMigration.migrate(
                        context = context,
                        source = source,
                        openInput = openInput,
                        fingerprint = fingerprint,
                        current = current,
                        conversationRepository = conversationRepository,
                        memoryRepository = memoryRepository,
                        database = database,
                    )
                    settingsStore.update { merged }
                    migrationSummary = summary
                }
            }.onFailure {
                errorMessage = it.message ?: it.toString()
            }
            isImporting = false
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val source = LocalImportScanner.sourceOf(context, uri)
        val openInput = { context.contentResolver.openInputStream(uri) ?: error("cannot_open_import") }
        val kind = runCatching {
            openInput().use { stream ->
                val head = stream.readNBytes(4096)
                when {
                    head.size >= 15 && String(head, 0, 15, Charsets.US_ASCII) == "SQLite format 3" ->
                        me.rerere.rikkahub.data.sync.importer.CandidateKind.DATABASE
                    head.decodeToString().contains("\"luzzyrp-snapshot\"") ->
                        me.rerere.rikkahub.data.sync.importer.CandidateKind.RP_HUB_SNAPSHOT
                    else -> me.rerere.rikkahub.data.sync.importer.CandidateKind.SETTINGS_JSON
                }
            }
        }.getOrDefault(me.rerere.rikkahub.data.sync.importer.CandidateKind.SETTINGS_JSON)
        importStream(source, kind, openInput)
    }

    LaunchedEffect(Unit) {
        scanning = true
        withContext(Dispatchers.IO) {
            hasRpHubSnapshot = runCatching { LocalImportScanner.canReadRpHubSnapshot(context) }.getOrDefault(false)
            liveSnapshots = runCatching { LocalImportScanner.listLiveSnapshots(context) }.getOrDefault(emptyList())
            candidates = runCatching { LocalImportScanner.scan(context) }.getOrDefault(emptyList())
        }
        scanning = false
    }

    LifecycleResumeEffect(Unit) {
        scope.launch(Dispatchers.IO) {
            hasAllFilesAccess = LocalImportScanner.canScanAllFiles()
            hasRpHubSnapshot = runCatching { LocalImportScanner.canReadRpHubSnapshot(context) }.getOrDefault(false)
            liveSnapshots = runCatching { LocalImportScanner.listLiveSnapshots(context) }.getOrDefault(emptyList())
        }
        onPauseOrDispose { }
    }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.luzzy_migration_title)) },
                navigationIcon = { BackButton() },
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.luzzy_migration_page_desc),
                style = MaterialTheme.typography.bodyMedium,
            )

            CardGroup(
                title = { Text(stringResource(R.string.luzzy_migration_scan_title)) },
            ) {
                item(
                    onClick = if (isImporting) null else {
                        {
                            picker.launch(
                                arrayOf(
                                    "application/zip",
                                    "application/json",
                                    "application/octet-stream",
                                    "*/*",
                                )
                            )
                        }
                    },
                    leadingContent = {
                        CardGroupIcon(
                            HugeIcons.FileImport,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    },
                    headlineContent = { Text("RikkaHub") },
                    supportingContent = { Text(stringResource(R.string.luzzy_migration_rikkahub_desc)) },
                )
                val rpHubLive = liveSnapshots.firstOrNull { it.source == LocalImportSource.LUZZYRP }
                if (hasRpHubSnapshot || rpHubLive != null) {
                    item(
                        onClick = if (isImporting) null else {
                            {
                                val uri = rpHubLive?.uri
                                    ?: LocalImportScanner.findRpHubSnapshotUri(context)
                                    ?: run {
                                        errorMessage = "rphub_snapshot_unavailable"
                                        return@item
                                    }
                                importStream(LocalImportSource.LUZZYRP, me.rerere.rikkahub.data.sync.importer.CandidateKind.RP_HUB_SNAPSHOT) {
                                    context.contentResolver.openInputStream(uri)
                                        ?: error("cannot_open_import")
                                }
                            }
                        },
                        leadingContent = {
                            CardGroupIcon(
                                HugeIcons.FileImport,
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        },
                        headlineContent = { Text("LuzzyRP") },
                        supportingContent = {
                            Text(
                                rpHubLive?.let { "${it.size / 1024} KB · ${stringResource(R.string.luzzy_migration_rphub_live)}" }
                                    ?: stringResource(R.string.luzzy_migration_rphub_live)
                            )
                        },
                    )
                }
                item(
                    onClick = if (isImporting) null else {
                        { treePicker.launch(null) }
                    },
                    leadingContent = {
                        CardGroupIcon(
                            HugeIcons.Search01,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    },
                    headlineContent = { Text(stringResource(R.string.luzzy_migration_tree_action)) },
                    supportingContent = { Text(stringResource(R.string.luzzy_migration_tree_desc)) },
                )
                if (!hasAllFilesAccess && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    item(
                        onClick = { context.openAllFilesAccessSettings() },
                        leadingContent = {
                            CardGroupIcon(
                                HugeIcons.Alert02,
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        },
                        headlineContent = { Text(stringResource(R.string.luzzy_migration_grant_access)) },
                        supportingContent = { Text(stringResource(R.string.luzzy_migration_scan_permission_needed)) },
                    )
                }
                item(
                    onClick = if (isImporting) null else {
                        {
                            scope.launch {
                                scanning = true
                                withContext(Dispatchers.IO) {
                                    hasAllFilesAccess = LocalImportScanner.canScanAllFiles()
                                    liveSnapshots = runCatching { LocalImportScanner.listLiveSnapshots(context) }.getOrDefault(emptyList())
                                    candidates = runCatching { LocalImportScanner.scan(context) }.getOrDefault(emptyList())
                                }
                                scanning = false
                            }
                        }
                    },
                    leadingContent = {
                        CardGroupIcon(
                            HugeIcons.Search01,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    },
                    headlineContent = { Text(stringResource(R.string.luzzy_migration_scan_action)) },
                    supportingContent = {
                        Text(
                            if (scanning) {
                                stringResource(R.string.luzzy_migration_scanning)
                            } else {
                                stringResource(R.string.luzzy_migration_scan_found, candidates.size)
                            }
                        )
                    },
                )
                candidates.forEach { candidate ->
                    item(
                        onClick = if (isImporting) null else {
                            {
                                importStream(candidate.source, candidate.kind) {
                                    java.io.FileInputStream(candidate.file)
                                }
                            }
                        },
                        leadingContent = {
                            CardGroupIcon(
                                HugeIcons.FileImport,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        },
                        headlineContent = { Text(candidate.file.name) },
                        supportingContent = {
                            Text("${candidate.source.label} · ${candidate.file.absolutePath}")
                        },
                    )
                }
                treeCandidates.forEach { candidate ->
                    item(
                        onClick = if (isImporting) null else {
                            {
                                importStream(candidate.source, candidate.kind) {
                                    context.contentResolver.openInputStream(candidate.uri)
                                        ?: error("cannot_open_import")
                                }
                            }
                        },
                        leadingContent = {
                            CardGroupIcon(
                                HugeIcons.FileImport,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        },
                        headlineContent = { Text(candidate.name) },
                        supportingContent = {
                            Text("${candidate.source.label} · ${candidate.size / 1024} KB")
                        },
                    )
                }
            }

            CardGroup(
                title = { Text(stringResource(R.string.luzzy_migration_manual_title)) },
            ) {
                item(
                    onClick = if (isImporting) {
                        null
                    } else {
                        {
                            picker.launch(
                                arrayOf(
                                    "application/zip",
                                    "application/json",
                                    "application/octet-stream",
                                    "*/*",
                                )
                            )
                        }
                    },
                    leadingContent = {
                        CardGroupIcon(
                            HugeIcons.FileImport,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    },
                    headlineContent = {
                        Text(
                            if (isImporting) {
                                stringResource(R.string.luzzy_migration_importing)
                            } else {
                                stringResource(R.string.luzzy_migration_choose)
                            }
                        )
                    },
                    supportingContent = {
                        Text(stringResource(R.string.luzzy_migration_supported))
                    },
                )
            }
        }
    }

    migrationSummary?.let { summary ->
        AlertDialog(
            onDismissRequest = { migrationSummary = null },
            title = { Text(stringResource(R.string.luzzy_migration_success_title)) },
            text = {
                Text(
                    if (summary.skipped) {
                        stringResource(R.string.luzzy_migration_already_imported)
                    } else {
                        stringResource(
                            R.string.luzzy_migration_detail_success,
                            summary.source.label,
                            summary.providers,
                            summary.assistants,
                            summary.lorebooks,
                            summary.conversations,
                            summary.memories,
                        )
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = { migrationSummary = null }) {
                    Text(stringResource(R.string.luzzy_migration_ok))
                }
            },
        )
    }

    rpHubSummary?.let { summary ->
        AlertDialog(
            onDismissRequest = { rpHubSummary = null },
            title = { Text(stringResource(R.string.luzzy_migration_success_title)) },
            text = {
                Text(
                    if (summary.skipped) {
                        stringResource(R.string.luzzy_migration_already_imported)
                    } else {
                        "${rpHubSummarySource.label}：角色 ${summary.characters}、世界书 ${summary.lorebooks}、" +
                            "会话 ${summary.conversations}、记忆 ${summary.memories}、供应商 ${summary.providers}"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = { rpHubSummary = null }) {
                    Text(stringResource(R.string.luzzy_migration_ok))
                }
            },
        )
    }

    errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { errorMessage = null },
            title = { Text(stringResource(R.string.luzzy_migration_failed_title)) },
            text = { Text(stringResource(R.string.luzzy_migration_failed, message)) },
            confirmButton = {
                TextButton(onClick = { errorMessage = null }) {
                    Text(stringResource(R.string.luzzy_migration_ok))
                }
            },
        )
    }
}

private fun android.content.Context.openAllFilesAccessSettings() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    val appIntent = Intent(
        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
        Uri.fromParts("package", packageName, null),
    )
    try {
        startActivity(appIntent)
    } catch (_: ActivityNotFoundException) {
        runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
    }
}
