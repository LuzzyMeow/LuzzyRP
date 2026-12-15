package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.rerere.rikkahub.R
import me.rerere.ai.provider.ProviderManager
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.refreshLocalProviderModels
import me.rerere.rikkahub.data.localmodels.LocalModelCatalog
import me.rerere.rikkahub.data.localmodels.LocalModelDownloadManager
import me.rerere.rikkahub.data.localmodels.LocalModelEntry
import me.rerere.rikkahub.data.localmodels.LocalModelKind
import me.rerere.rikkahub.data.localmodels.huggingFaceUrl
import me.rerere.rikkahub.data.localmodels.hfMirrorUrl
import me.rerere.rikkahub.data.localmodels.modelScopeUrl
import me.rerere.rikkahub.data.localmodels.totalByteSize
import me.rerere.rikkahub.ui.components.nav.BackButton
import org.koin.compose.koinInject
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalModelsPage() {
    val manager: LocalModelDownloadManager = koinInject()
    val settingsStore = koinInject<SettingsStore>()
    val providerManager = koinInject<ProviderManager>()
    val states by manager.states.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableStateOf(0) }
    val installed = remember(refresh) {
        LocalModelCatalog.downloadable.filter { manager.isInstalled(it) }.map { it.id }.toSet()
    }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val uriHandler = LocalUriHandler.current

    // 升级前已下载的文件没有校验指纹：后台复核一次，通过则认领并补写指纹，避免占空间却不可用。
    LaunchedEffect(refresh) {
        val legacy = LocalModelCatalog.downloadable.filter {
            manager.fileOf(it).isFile && !manager.isInstalled(it)
        }
        for (entry in legacy) {
            if (manager.verifyExistingFile(entry)) refresh += 1
        }
        settingsStore.refreshLocalProviderModels(providerManager)
    }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("本地模型") },
                navigationIcon = { BackButton() },
                scrollBehavior = scrollBehavior,
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.local_models_catalog_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(LocalModelCatalog.downloadable, key = { it.id }) { entry ->
                LocalModelCard(
                    entry = entry,
                    state = states[entry.id],
                    installed = entry.id in installed,
                    staleFile = entry.id !in installed && manager.fileOf(entry).isFile,
                    onDownload = {
                        scope.launch {
                            manager.download(entry)
                            refresh += 1
                        }
                    },
                    onDelete = {
                        manager.delete(entry)
                        refresh += 1
                    },
                    onOpenUrl = { uriHandler.openUri(it) },
                )
            }
            items(LocalModelCatalog.pending, key = { it.id }) { entry ->
                LocalModelCard(
                    entry = entry,
                    state = null,
                    installed = false,
                    onDownload = null,
                    onDelete = null,
                    onOpenUrl = { uriHandler.openUri(it) },
                )
            }
        }
    }
}

@Composable
private fun LocalModelCard(
    entry: LocalModelEntry,
    state: LocalModelDownloadManager.DownloadState?,
    installed: Boolean,
    staleFile: Boolean = false,
    onDownload: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onOpenUrl: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Image(
                painter = painterResource(R.mipmap.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
            )
            Text(entry.displayName, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(if (entry.kind == LocalModelKind.CHAT) R.string.local_models_kind_chat else R.string.local_models_kind_embedding),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(entry.description, style = MaterialTheme.typography.bodySmall)
        Text(
            "大小 ${formatLocalModelBytes(entry.totalByteSize())} · ${entry.license} · ${entry.repository}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.local_models_engine_llama_cpp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.local_models_source_order),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val mirrorUrl = entry.hfMirrorUrl()
        val hfUrl = entry.huggingFaceUrl()
        val msUrl = entry.modelScopeUrl()
        if (mirrorUrl != null || hfUrl != null || msUrl != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (mirrorUrl != null) TextButton(onClick = { onOpenUrl(mirrorUrl) }) { Text(stringResource(R.string.local_models_source_hf_mirror)) }
                if (hfUrl != null) TextButton(onClick = { onOpenUrl(hfUrl) }) { Text(stringResource(R.string.local_models_source_huggingface)) }
                if (msUrl != null) TextButton(onClick = { onOpenUrl(msUrl) }) { Text(stringResource(R.string.local_models_source_modelscope)) }
            }
        }
        if (!entry.verified) {
            Text("待核实（未提供下载）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
        when {
            installed -> {
                Text(
                    stringResource(if (entry.kind == LocalModelKind.CHAT) R.string.local_models_installed_chat_hint else R.string.local_models_installed_embedding_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("已安装", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    if (onDelete != null) TextButton(onClick = onDelete) { Text("删除") }
                }
            }
            state != null && state.downloading -> {
                val total = state.totalBytes.coerceAtLeast(1L)
                LinearProgressIndicator(progress = { state.downloadedBytes.toFloat() / total.toFloat() }, modifier = Modifier.fillMaxWidth())
                Text("下载中 ${formatLocalModelBytes(state.downloadedBytes)} / ${formatLocalModelBytes(state.totalBytes)}", style = MaterialTheme.typography.labelSmall)
            }
            else -> {
                if (onDownload != null) Button(onClick = onDownload) { Text("下载") }
                if (staleFile && onDelete != null) {
                    TextButton(onClick = onDelete) { Text("删除未验证文件") }
                }
                state?.error?.let { Text("下载失败：${it}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

private fun formatLocalModelBytes(bytes: Long): String =
    if (bytes >= 1_000_000_000L) String.format(Locale.US, "%.2f GB", bytes / 1_000_000_000.0)
    else String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
