package me.rerere.rikkahub.ui.pages.setting

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import me.rerere.rikkahub.data.craft.CraftInstaller
import me.rerere.rikkahub.data.craft.CraftStore
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.workspace.WorkspaceShellStatus

fun interface CraftUpdateCheckerApi {
    suspend fun checkForUpdates()
}

enum class CraftUpdateCheckError {
    NOT_CONFIGURED,
    FAILED,
}

data class CraftUpdateCheckState(
    val appId: String? = null,
    val checking: Boolean = false,
    val checked: Boolean = false,
    val error: CraftUpdateCheckError? = null,
)

class CraftSettingsVM(
    private val store: CraftStore,
    private val installer: CraftInstaller,
    private val workspaceRepository: WorkspaceRepository,
) : ViewModel() {
    val state = store.state
    val progress = installer.progress
    val manifest = store.manifest
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _installedAppId = MutableStateFlow<String?>(null)
    val installedAppId = _installedAppId.asStateFlow()
    private val _updateCheck = MutableStateFlow(CraftUpdateCheckState())
    val updateCheck = _updateCheck.asStateFlow()

    private var updateChecker: CraftUpdateCheckerApi? = null
    private var operationInFlight = false

    fun bindUpdateChecker(checker: CraftUpdateCheckerApi?) {
        updateChecker = checker
    }

    fun checkForUpdates(appId: String) {
        val checker = updateChecker
        if (checker == null) {
            _updateCheck.value = CraftUpdateCheckState(appId = appId, error = CraftUpdateCheckError.NOT_CONFIGURED)
            return
        }
        if (_updateCheck.value.checking) return
        viewModelScope.launch {
            _updateCheck.value = CraftUpdateCheckState(appId = appId, checking = true)
            try {
                checker.checkForUpdates()
                _updateCheck.value = CraftUpdateCheckState(appId = appId, checked = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _updateCheck.value = CraftUpdateCheckState(appId = appId, error = CraftUpdateCheckError.FAILED)
            }
        }
    }

    fun install(appId: String) {
        if (operationInFlight || progress.value != null) return
        operationInFlight = true
        viewModelScope.launch {
            _error.value = null
            try {
                installer.install(appId, workspaceId = firstReadyWorkspaceId())
                _installedAppId.value = appId
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _error.value = e.message.orEmpty()
            } finally {
                operationInFlight = false
            }
        }
    }

    fun uninstall(appId: String) {
        if (operationInFlight || progress.value != null) return
        operationInFlight = true
        viewModelScope.launch {
            _error.value = null
            try {
                installer.uninstall(appId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _error.value = e.message.orEmpty()
            } finally {
                operationInFlight = false
            }
        }
    }

    fun dismissError() {
        _error.value = null
    }

    fun consumeInstalledEvent() {
        _installedAppId.value = null
    }

    private suspend fun firstReadyWorkspaceId(): String? =
        workspaceRepository.listFlow().first()
            .firstOrNull {
                it.shellStatus == WorkspaceShellStatus.READY.name && it.capabilities().rootfs
            }
            ?.id
}
