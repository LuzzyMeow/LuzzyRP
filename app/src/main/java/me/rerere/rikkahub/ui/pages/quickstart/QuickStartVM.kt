package me.rerere.rikkahub.ui.pages.quickstart

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.rerere.ai.provider.Model
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.RpMemoryRepository
import me.rerere.rikkahub.data.sync.importer.CandidateKind
import me.rerere.rikkahub.data.sync.importer.DeepSeekImportResult
import me.rerere.rikkahub.data.sync.importer.DeepSeekMigrator
import me.rerere.rikkahub.data.sync.importer.LocalImportCandidate
import me.rerere.rikkahub.data.sync.importer.LocalImportScanner
import me.rerere.rikkahub.data.sync.importer.LocalImportSource
import me.rerere.rikkahub.data.sync.importer.LuzzyConfigMigration
import me.rerere.rikkahub.data.sync.importer.RpHubSnapshotMigration
import me.rerere.rikkahub.utils.UiState
import me.rerere.rikkahub.utils.JsonInstant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.io.InputStream

private const val TAG = "QuickStartVM"

sealed interface QuickConfigImportState {
    data object Idle : QuickConfigImportState
    data class Running(val source: String) : QuickConfigImportState
    data class Finished(val message: String) : QuickConfigImportState
    data class Failed(val message: String) : QuickConfigImportState
}

class QuickStartVM(
    private val context: Application,
    private val settingsStore: SettingsStore,
    private val deepSeekMigrator: DeepSeekMigrator,
    private val conversationRepository: ConversationRepository,
    private val memoryRepository: RpMemoryRepository,
    private val filesManager: FilesManager,
    private val database: AppDatabase,
) : ViewModel() {
    // 和 SettingVM 一样直接取内存里的当前值，避免第一帧闪成默认设置
    val settings: StateFlow<Settings> = settingsStore.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Lazily,
            initialValue = settingsStore.settingsFlow.value.takeUnless { it.init }
                ?: Settings(init = true, providers = emptyList()),
        )

    private val _deepSeekImport = MutableStateFlow<UiState<DeepSeekImportResult>>(UiState.Idle)
    val deepSeekImport: StateFlow<UiState<DeepSeekImportResult>> = _deepSeekImport.asStateFlow()

    private val _configImport = MutableStateFlow<QuickConfigImportState>(QuickConfigImportState.Idle)
    val configImport: StateFlow<QuickConfigImportState> = _configImport.asStateFlow()

    /**
     * 设置默认聊天模型。快速模型和翻译模型还没有可用的模型时一并设成它，
     * 否则新用户的标题生成、聊天建议和翻译会因为没有模型而用不了。
     */
    fun setDefaultChatModel(model: Model) {
        viewModelScope.launch {
            settingsStore.update { latest ->
                latest.copy(
                    chatModelId = model.id,
                    fastModelId = latest.fastModelId.takeIf { latest.findModelById(it) != null } ?: model.id,
                    translateModeId = latest.translateModeId.takeIf { latest.findModelById(it) != null } ?: model.id,
                )
            }
        }
    }

    fun importDeepSeek(uri: Uri) {
        if (_deepSeekImport.value is UiState.Loading) return
        viewModelScope.launch {
            _deepSeekImport.value = UiState.Loading
            _deepSeekImport.value = runCatching { deepSeekMigrator.import(uri) }.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = {
                    if (it is CancellationException) throw it
                    Log.e(TAG, "importDeepSeek failed", it)
                    UiState.Error(it)
                },
            )
        }
    }

    fun importFromLuzzyRp(uri: Uri? = null) {
        if (_configImport.value is QuickConfigImportState.Running) return
        viewModelScope.launch {
            _configImport.value = QuickConfigImportState.Running("LuzzyRP")
            _configImport.value = runCatching {
                val input = withContext(Dispatchers.IO) {
                    resolveImportInput(uri, LocalImportSource.LUZZYRP, preferSnapshot = true)
                }
                val fingerprint = withContext(Dispatchers.IO) {
                    input.fingerprint()
                }
                val current = settingsStore.awaitLoaded()
                val (merged, summary) = RpHubSnapshotMigration.migrate(
                    context = context,
                    json = JsonInstant,
                    openInput = input::open,
                    fingerprint = fingerprint,
                    current = current,
                    assistantId = current.assistantId,
                    conversationRepository = conversationRepository,
                    memoryRepository = memoryRepository,
                    filesManager = filesManager,
                    importDao = database.importBatchDao(),
                )
                settingsStore.update { merged }
                if (summary.skipped) {
                    "LuzzyRP：这份数据已经导入过，已跳过。"
                } else {
                    "LuzzyRP：角色 ${summary.characters}、世界书 ${summary.lorebooks}、" +
                        "会话 ${summary.conversations}、记忆 ${summary.memories}"
                }
            }.fold(
                onSuccess = QuickConfigImportState::Finished,
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    Log.e(TAG, "importFromLuzzyRp failed", error)
                    QuickConfigImportState.Failed(error.message ?: error.javaClass.simpleName)
                },
            )
        }
    }

    fun importFromRikkaHub(uri: Uri? = null) {
        if (_configImport.value is QuickConfigImportState.Running) return
        viewModelScope.launch {
            _configImport.value = QuickConfigImportState.Running("RikkaHub")
            _configImport.value = runCatching {
                val input = withContext(Dispatchers.IO) {
                    resolveImportInput(uri, LocalImportSource.RIKKAHUB, preferSnapshot = false)
                }
                val fingerprint = withContext(Dispatchers.IO) {
                    input.fingerprint()
                }
                val current = settingsStore.awaitLoaded()
                val (merged, summary) = LuzzyConfigMigration.migrate(
                    context = context,
                    source = LocalImportSource.RIKKAHUB,
                    openInput = input::open,
                    fingerprint = fingerprint,
                    current = current,
                    conversationRepository = conversationRepository,
                    memoryRepository = memoryRepository,
                    database = database,
                )
                settingsStore.update { merged }
                if (summary.skipped) {
                    "RikkaHub：这份数据已经导入过，已跳过。"
                } else {
                    "RikkaHub：角色 ${summary.assistants}、世界书 ${summary.lorebooks}、" +
                        "会话 ${summary.conversations}、记忆 ${summary.memories}"
                }
            }.fold(
                onSuccess = QuickConfigImportState::Finished,
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    Log.e(TAG, "importFromRikkaHub failed", error)
                    QuickConfigImportState.Failed(error.message ?: error.javaClass.simpleName)
                },
            )
        }
    }

    fun clearConfigImportState() {
        _configImport.value = QuickConfigImportState.Idle
    }

    private suspend fun resolveImportInput(
        uri: Uri?,
        source: LocalImportSource,
        preferSnapshot: Boolean,
    ): ImportInput {
        uri?.let { return ImportInput(uri = it) }
        if (source == LocalImportSource.LUZZYRP) {
            LocalImportScanner.findRpHubSnapshotUri(context)?.let {
                return ImportInput(uri = it)
            }
        }
        val candidate = LocalImportScanner.scan(context)
            .filter { it.source == source }
            .sortedWith(
                compareByDescending<LocalImportCandidate> {
                    if (preferSnapshot) {
                        it.kind == CandidateKind.RP_HUB_SNAPSHOT
                    } else {
                        it.kind == CandidateKind.DATABASE || it.kind == CandidateKind.BACKUP_ZIP
                    }
                }.thenByDescending { it.file.lastModified() }
            )
            .firstOrNull()
            ?: error(
                if (source == LocalImportSource.LUZZYRP) {
                    "未找到 LuzzyRP 的实时交接数据或可读快照"
                } else {
                    "未在本机存储中找到 RikkaHub 数据，请手动选择 RikkaHub 备份"
                }
            )
        return ImportInput(file = candidate.file)
    }

    private inner class ImportInput(
        private val uri: Uri? = null,
        private val file: java.io.File? = null,
    ) {
        init {
            require(uri != null || file != null)
        }

        fun open(): InputStream = if (uri != null) {
            context.contentResolver.openInputStream(uri) ?: error("cannot_open_import")
        } else {
            FileInputStream(checkNotNull(file))
        }

        fun fingerprint(): String = if (uri != null) {
            LocalImportScanner.fingerprintOf(context, uri)
        } else {
            open().use(LocalImportScanner::fingerprintOf)
        }

    }
}
