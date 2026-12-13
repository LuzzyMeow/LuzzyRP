package me.rerere.rikkahub.ui.pages.extensions

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.rerere.rikkahub.data.ai.uiscript.CharxAssetStore
import me.rerere.rikkahub.data.ai.uiscript.UiScriptFolders
import me.rerere.rikkahub.data.ai.uiscript.UiScriptImporter
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.files.FilesManager
import kotlin.uuid.Uuid

class UiScriptVM(
    private val settingsStore: SettingsStore,
    private val filesManager: FilesManager,
) : ViewModel() {
    val settings: StateFlow<Settings> = settingsStore.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Lazily,
            initialValue = settingsStore.settingsFlow.value.takeUnless { it.init }
                ?: Settings(init = true, providers = emptyList()),
        )

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing

    fun updateSettings(fn: (Settings) -> Settings) {
        viewModelScope.launch {
            settingsStore.update(fn)
        }
    }

    fun importCharx(context: Context, uri: Uri, onResult: (Result<Uuid>) -> Unit) {
        viewModelScope.launch {
            _importing.value = true
            val result = try {
                runCatching {
                    val imported = UiScriptImporter.importCharx(context, uri, filesManager)
                        ?: error("CharX card could not be read")
                    val script = imported.uiScript
                        ?: error("CharX card has no UI script")
                    settingsStore.update { it.copy(uiScripts = it.uiScripts + script) }
                    script.id
                }
            } finally {
                _importing.value = false
            }
            onResult(result)
        }
    }

    // 删除脚本时把解出的图片/音频与原包一起清掉，否则每张卡会永久占几百 MB
    fun deleteScript(context: Context, scriptId: Uuid) {
        viewModelScope.launch {
            settingsStore.update { settings ->
                settings.copy(
                    uiScripts = settings.uiScripts.filterNot { it.id == scriptId },
                    assistants = settings.assistants.map { assistant ->
                        if (scriptId in assistant.uiScriptIds) {
                            assistant.copy(uiScriptIds = assistant.uiScriptIds - scriptId)
                        } else {
                            assistant
                        }
                    },
                )
            }
            withContext(Dispatchers.IO) {
                CharxAssetStore.invalidate(scriptId)
                UiScriptFolders.scriptDir(context, scriptId).deleteRecursively()
            }
        }
    }
}
