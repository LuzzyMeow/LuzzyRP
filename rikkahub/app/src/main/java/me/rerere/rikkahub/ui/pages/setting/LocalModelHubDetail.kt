package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.localmodels.LocalModelCatalog
import me.rerere.rikkahub.data.localmodels.LocalModelDownloadManager
import me.rerere.rikkahub.data.localmodels.LocalModelEntry
import me.rerere.rikkahub.data.localmodels.LocalModelKind
import me.rerere.rikkahub.data.localmodels.RemoteModelDetail
import me.rerere.rikkahub.data.localmodels.RemoteModelCatalog
import me.rerere.rikkahub.data.localmodels.RemoteModelFile
import me.rerere.rikkahub.data.localmodels.totalByteSize
import java.util.Locale

/** 详情页右侧/底部面板的三种状态；列表与详情都由页面统一持有。 */
internal sealed interface RemoteDetailState {
    data object Idle : RemoteDetailState
    data object Loading : RemoteDetailState
    data class Ready(val detail: RemoteModelDetail) : RemoteDetailState
    data object Failed : RemoteDetailState
}

/** ModelScope 仓库探测结果。hf-mirror 与 HuggingFace 与 HF 同仓库，恒可用。 */
internal enum class SourceProbe { PROBING, AVAILABLE, UNAVAILABLE }

internal object ModelHub {
    const val WIDE_BREAKPOINT_DP = 720

    /** 列表 0.45 / 详情 0.55 的左右分栏宽度比。 */
    const val LIST_WEIGHT = 0.45f
    const val DETAIL_WEIGHT = 0.55f
}

internal fun formatModelBytes(bytes: Long): String = when {
    bytes <= 0L -> "—"
    bytes >= 1_000_000_000L -> String.format(Locale.US, "%.2f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
    else -> String.format(Locale.US, "%.0f KB", bytes / 1_000.0)
}

internal fun formatModelCount(count: Long): String = when {
    count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
    count >= 1_000L -> String.format(Locale.US, "%.1fk", count / 1_000.0)
    else -> count.toString()
}

/** 远程详情日期只取日期部分，避免把 ISO 时间串原样塞进列表。 */
internal fun formatModelDate(value: String?): String? =
    value?.takeIf { it.isNotBlank() }?.take(10)

private val QUANT_PATTERNS = listOf(
    Regex("(?i)(?:^|[-_.])(UD-Q[0-9]+_[A-Z0-9]+(?:_[A-Z0-9]+)?)(?=[-_.]|$)"),
    Regex("(?i)(?:^|[-_.])(IQ[0-9]+_[A-Z0-9]+)(?=[-_.]|$)"),
    Regex("(?i)(?:^|[-_.])(Q[0-9]+_[A-Z0-9]+(?:_[A-Z0-9]+)?)(?=[-_.]|$)"),
)

/** 从 GGUF 文件名解析量化标签（Q4_K_M / Q8_0 / UD-Q4_K_M…），解析失败返回 null。 */
internal fun quantLabelOf(fileName: String): String? =
    QUANT_PATTERNS.firstNotNullOfOrNull { pattern ->
        pattern.find(fileName)?.groupValues?.getOrNull(1)?.uppercase()
    }

/**
 * 把远程详情里的一个 GGUF 文件构造成可下载/可校验的 [LocalModelEntry]。
 * 目录里已有同仓库、同文件名、同 SHA-256 的条目时优先复用目录条目，
 * 这样从“发现”安装的目录模型也会出现在“本机”列表并参与 Provider 同步。
 *
 * revision / huggingFaceRevision 是仓库分支或提交（用于拼 resolve URL），
 * sha256 是文件内容哈希（下载完成后校验用），两者不可混用；仓库 revision
 * 缺失时回退 main，文件 SHA-256 或体积缺失时返回 null，页面据此禁用下载。
 */
internal fun buildRemoteEntry(
    detail: RemoteModelDetail,
    file: RemoteModelFile,
    modelScopeAvailable: Boolean,
): LocalModelEntry? {
    val sha = file.sha256?.takeIf { it.isNotBlank() } ?: return null
    val size = file.byteSize?.takeIf { it > 0L } ?: return null
    LocalModelCatalog.models.firstOrNull {
        it.repository == detail.id && it.fileName == file.fileName && it.sha256.equals(sha, ignoreCase = true)
    }?.let { return it }

    val quant = file.quantLabel ?: quantLabelOf(file.fileName)
    val safeName = file.fileName
        .substringBeforeLast('.')
        .replace(Regex("[^A-Za-z0-9._-]"), "-")
        .lowercase()
    val id = "remote-$safeName-${sha.take(12)}"
    val displayName = if (quant.isNullOrBlank()) detail.name else "${detail.name} ($quant)"
    val repositoryRevision = detail.revision?.takeIf { it.isNotBlank() } ?: "main"
    return LocalModelEntry(
        id = id,
        displayName = displayName,
        description = "${detail.author}/${detail.name}",
        repository = detail.id,
        revision = repositoryRevision,
        fileName = file.fileName,
        sha256 = sha,
        byteSize = size,
        license = detail.license ?: "unknown",
        languages = emptyList(),
        tags = detail.tags,
        kind = LocalModelKind.CHAT,
        verified = true,
        modelScopeRepository = if (modelScopeAvailable) detail.id else null,
        modelScopeRevision = "master",
        huggingFaceRevision = repositoryRevision,
    )
}

@Composable
internal fun RemoteModelDetailPanel(
    state: RemoteDetailState,
    selectedFile: RemoteModelFile?,
    onSelectFile: (RemoteModelFile) -> Unit,
    modelScopeProbe: SourceProbe,
    entry: LocalModelEntry?,
    downloadState: LocalModelDownloadManager.DownloadState?,
    installed: Boolean,
    onDownload: (LocalModelEntry) -> Unit,
    onPause: (LocalModelEntry) -> Unit,
    onDelete: (LocalModelEntry) -> Unit,
    onRetry: () -> Unit,
    catalog: RemoteModelCatalog,
    modifier: Modifier = Modifier,
) {
    when (state) {
        RemoteDetailState.Idle -> DetailPlaceholder(modifier)
        RemoteDetailState.Loading -> Box(modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        RemoteDetailState.Failed -> Column(
            modifier = modifier.padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.model_hub_detail_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.model_hub_retry))
            }
        }
        is RemoteDetailState.Ready -> RemoteModelDetailContent(
            detail = state.detail,
            selectedFile = selectedFile,
            onSelectFile = onSelectFile,
            modelScopeProbe = modelScopeProbe,
            entry = entry,
            downloadState = downloadState,
            installed = installed,
            onDownload = onDownload,
            onPause = onPause,
            onDelete = onDelete,
            catalog = catalog,
            modifier = modifier,
        )
    }
}

@Composable
private fun DetailPlaceholder(modifier: Modifier = Modifier) {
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
            text = stringResource(R.string.model_hub_detail_empty),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.model_hub_detail_empty_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RemoteModelDetailContent(
    detail: RemoteModelDetail,
    selectedFile: RemoteModelFile?,
    onSelectFile: (RemoteModelFile) -> Unit,
    modelScopeProbe: SourceProbe,
    entry: LocalModelEntry?,
    downloadState: LocalModelDownloadManager.DownloadState?,
    installed: Boolean,
    onDownload: (LocalModelEntry) -> Unit,
    onPause: (LocalModelEntry) -> Unit,
    onDelete: (LocalModelEntry) -> Unit,
    catalog: RemoteModelCatalog,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DetailHeader(detail, catalog)
            if (detail.tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    detail.tags.take(12).forEach { tag -> HubTag(tag) }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(
                        R.string.model_hub_license_value,
                        detail.license ?: stringResource(R.string.model_hub_unknown),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val updatedDate = formatModelDate(detail.lastModified)
                Text(
                    text = if (updatedDate != null) {
                        stringResource(R.string.model_hub_updated, updatedDate)
                    } else {
                        stringResource(R.string.model_hub_updated_unknown)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            GgufFileSelector(
                files = detail.ggufFiles,
                selectedFile = selectedFile,
                onSelectFile = onSelectFile,
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.model_hub_source_availability),
                    style = MaterialTheme.typography.labelLarge,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SourceChip(stringResource(R.string.model_hub_source_hf_mirror), SourceProbe.AVAILABLE)
                    SourceChip(stringResource(R.string.model_hub_source_huggingface), SourceProbe.AVAILABLE)
                    SourceChip(stringResource(R.string.model_hub_source_modelscope), modelScopeProbe)
                }
            }
            Text(
                text = stringResource(R.string.model_hub_readme),
                style = MaterialTheme.typography.labelLarge,
            )
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                SelectionContainer {
                    Text(
                        text = detail.description.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.model_hub_readme_empty),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        DetailActionBar(
            detail = detail,
            selectedFile = selectedFile,
            entry = entry,
            downloadState = downloadState,
            installed = installed,
            onDownload = onDownload,
            onPause = onPause,
            onDelete = onDelete,
        )
    }
}

@Composable
private fun DetailHeader(detail: RemoteModelDetail, catalog: RemoteModelCatalog) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ModelAvatar(author = detail.author, catalog = catalog, size = 32.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = detail.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.model_hub_by_author, detail.author),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(
                    R.string.model_hub_stats,
                    formatModelCount(detail.downloads),
                    formatModelCount(detail.likes),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GgufFileSelector(
    files: List<RemoteModelFile>,
    selectedFile: RemoteModelFile?,
    onSelectFile: (RemoteModelFile) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.model_hub_files),
            style = MaterialTheme.typography.labelLarge,
        )
        if (files.isEmpty()) {
            Text(
                text = stringResource(R.string.model_hub_no_gguf_files),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Box {
                OutlinedButton(
                    onClick = { expanded = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedFile?.let { it.quantLabel ?: it.fileName }
                                ?: stringResource(R.string.model_hub_select_file),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (selectedFile != null) {
                            val file = selectedFile
                            Text(
                                text = file.byteSize?.let { formatModelBytes(it) }
                                    ?: stringResource(R.string.model_hub_file_size_unknown),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    Icon(HugeIcons.ArrowDown01, contentDescription = null)
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                ) {
                    files.forEach { file ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = file.quantLabel ?: file.fileName,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = file.byteSize?.let { formatModelBytes(it) }
                                            ?: stringResource(R.string.model_hub_file_size_unknown),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                            onClick = {
                                expanded = false
                                onSelectFile(file)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceChip(label: String, state: SourceProbe) {
    val container = when (state) {
        SourceProbe.AVAILABLE -> MaterialTheme.colorScheme.secondaryContainer
        SourceProbe.PROBING -> MaterialTheme.colorScheme.surfaceContainerHighest
        SourceProbe.UNAVAILABLE -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val content = when (state) {
        SourceProbe.AVAILABLE -> MaterialTheme.colorScheme.onSecondaryContainer
        SourceProbe.PROBING -> MaterialTheme.colorScheme.onSurfaceVariant
        SourceProbe.UNAVAILABLE -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    }
    Surface(color = container, contentColor = content, shape = RoundedCornerShape(50)) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (state == SourceProbe.PROBING) {
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    strokeWidth = 1.dp,
                    color = content,
                )
            }
            Text(text = label, style = MaterialTheme.typography.labelSmall)
            if (state == SourceProbe.PROBING) {
                Text(
                    text = stringResource(R.string.model_hub_source_probing),
                    style = MaterialTheme.typography.labelSmall,
                )
            } else if (state == SourceProbe.UNAVAILABLE) {
                Text(
                    text = stringResource(R.string.model_hub_source_unavailable),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun HubTag(text: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DetailActionBar(
    detail: RemoteModelDetail,
    selectedFile: RemoteModelFile?,
    entry: LocalModelEntry?,
    downloadState: LocalModelDownloadManager.DownloadState?,
    installed: Boolean,
    onDownload: (LocalModelEntry) -> Unit,
    onPause: (LocalModelEntry) -> Unit,
    onDelete: (LocalModelEntry) -> Unit,
) {
    val phase = downloadState?.phase
    // 下载必须同时具备文件 SHA-256 与正数 byteSize：前者用于落盘校验，后者用于长度校验。
    val fileHash = selectedFile?.sha256?.takeIf { it.isNotBlank() }
    val fileSize = selectedFile?.byteSize?.takeIf { it > 0L }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (detail.ggufFiles.isEmpty()) {
            Text(
                text = stringResource(R.string.model_hub_no_gguf_files),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        } else if (entry == null) {
            Text(
                text = when {
                    fileHash == null -> stringResource(R.string.model_hub_missing_sha)
                    fileSize == null -> stringResource(R.string.model_hub_missing_size)
                    else -> stringResource(R.string.model_hub_missing_sha)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.model_hub_download))
            }
        } else {
            val model = entry
            when {
            installed || phase == LocalModelDownloadManager.Phase.INSTALLED -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.model_hub_installed),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { onDelete(model) }) {
                        Text(stringResource(R.string.delete))
                    }
                }
                Text(
                    text = stringResource(R.string.model_hub_chat_picker_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            phase == LocalModelDownloadManager.Phase.DOWNLOADING ||
                phase == LocalModelDownloadManager.Phase.VERIFYING -> {
                val progress = downloadState?.progress() ?: 0f
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                val downloadingLabel = stringResource(R.string.model_hub_downloading)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = buildString {
                            append(downloadingLabel)
                            append(' ')
                            append(formatModelBytes(downloadState?.downloadedBytes ?: 0L))
                            append(" / ")
                            append(formatModelBytes(downloadState?.totalBytes ?: 0L))
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    if (phase == LocalModelDownloadManager.Phase.DOWNLOADING) {
                        TextButton(onClick = { onPause(model) }) {
                            Text(stringResource(R.string.model_hub_pause))
                        }
                    }
                }
            }
            phase == LocalModelDownloadManager.Phase.PAUSED -> {
                val progress = downloadState?.progress() ?: 0f
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text(
                    text = stringResource(
                        R.string.model_hub_paused_bytes,
                        formatModelBytes(downloadState?.downloadedBytes ?: 0L),
                        formatModelBytes(downloadState?.totalBytes ?: 0L),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (downloadState?.supportsResume == true) {
                    Text(
                        text = stringResource(R.string.model_hub_resume_supported),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = { onDownload(model) }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.model_hub_resume))
                    }
                    TextButton(onClick = { onDelete(model) }) {
                        Text(stringResource(R.string.delete))
                    }
                }
            }
            else -> {
                if (phase == LocalModelDownloadManager.Phase.FAILED) {
                    Text(
                        text = stringResource(
                            R.string.model_hub_download_failed,
                            downloadState?.error.orEmpty(),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = { onDownload(model) }, modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(
                                if (phase == LocalModelDownloadManager.Phase.FAILED) {
                                    R.string.model_hub_retry
                                } else {
                                    R.string.model_hub_download
                                },
                            )
                        )
                    }
                    if (phase == LocalModelDownloadManager.Phase.FAILED ||
                        downloadState == null
                    ) {
                        TextButton(onClick = { onDelete(model) }) {
                            Text(stringResource(R.string.delete))
                        }
                    }
                }
                }
            }
        }
    }
}

private fun LocalModelDownloadManager.DownloadState.progress(): Float =
    if (totalBytes <= 0L) 0f else (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)

@Composable
internal fun LocalModelDetailPanel(
    entry: LocalModelEntry,
    installPath: String,
    catalog: RemoteModelCatalog,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.model_hub_local_detail_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ModelAvatar(
                    author = entry.repository.substringBefore('/'),
                    catalog = catalog,
                    size = 32.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = entry.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            if (entry.kind == LocalModelKind.CHAT) {
                                R.string.local_models_kind_chat
                            } else {
                                R.string.local_models_kind_embedding
                            }
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            LocalInfoLine(
                label = stringResource(R.string.model_hub_quant),
                value = quantLabelOf(entry.fileName) ?: entry.fileName,
            )
            LocalInfoLine(
                label = stringResource(R.string.model_hub_license),
                value = entry.license,
            )
            LocalInfoLine(
                label = stringResource(R.string.model_hub_size),
                value = formatModelBytes(entry.totalByteSize()),
            )
            LocalInfoLine(
                label = stringResource(R.string.model_hub_install_path),
                value = installPath,
                mono = true,
            )
            LocalInfoLine(
                label = stringResource(R.string.model_hub_sha256),
                value = entry.sha256,
                mono = true,
            )
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(
                        if (entry.kind == LocalModelKind.CHAT) {
                            R.string.local_models_installed_chat_hint
                        } else {
                            R.string.local_models_installed_embedding_hint
                        }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onDelete) {
                Text(
                    text = stringResource(R.string.delete),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun LocalInfoLine(label: String, value: String, mono: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 88.dp),
        )
        SelectionContainer(modifier = Modifier.weight(1f)) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            )
        }
    }
}

/**
 * 模型作者头像：先查作者组织/用户头像，找不到或加载失败时回退应用图标。
 * 数据层已按作者做内存缓存，因此列表滚动不会重复请求。
 */
@Composable
internal fun ModelAvatar(
    author: String,
    catalog: RemoteModelCatalog,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val avatarUrl by produceState<String?>(initialValue = null, author, catalog) {
        value = if (author.isBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) { catalog.authorAvatarUrl(author) }
        }
    }
    val fallback = painterResource(R.mipmap.ic_launcher_foreground)
    if (avatarUrl.isNullOrBlank()) {
        Image(
            painter = fallback,
            contentDescription = null,
            modifier = modifier
                .size(size)
                .clip(CircleShape),
        )
    } else {
        AsyncImage(
            model = avatarUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            placeholder = fallback,
            error = fallback,
            modifier = modifier
                .size(size)
                .clip(CircleShape),
        )
    }
}
