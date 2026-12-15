package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.localmodels.LocalModelDownloadManager
import me.rerere.rikkahub.data.localmodels.LocalModelEntry
import me.rerere.rikkahub.data.localmodels.RemoteModelCatalog

internal data class ModelDownloadTask(
    val entry: LocalModelEntry,
    val state: LocalModelDownloadManager.DownloadState,
)

@Composable
internal fun LocalModelDownloadsSheet(
    tasks: List<ModelDownloadTask>,
    catalog: RemoteModelCatalog,
    onDismiss: () -> Unit,
    onPause: (LocalModelEntry) -> Unit,
    onResume: (LocalModelEntry) -> Unit,
    onDelete: (LocalModelEntry) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.72f)
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.model_hub_downloads),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.size(8.dp))
            if (tasks.isEmpty()) {
                Text(
                    text = stringResource(R.string.model_hub_no_downloads),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Text(
                    text = stringResource(R.string.model_hub_no_downloads_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    items(tasks, key = { it.entry.id }) { task ->
                        DownloadTaskCard(
                            task = task,
                            catalog = catalog,
                            onPause = { onPause(task.entry) },
                            onResume = { onResume(task.entry) },
                            onDelete = { onDelete(task.entry) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadTaskCard(
    task: ModelDownloadTask,
    catalog: RemoteModelCatalog,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit,
) {
    val state = task.state
    val phase = state.phase
    val progress = if (state.totalBytes <= 0L) {
        0f
    } else {
        (state.downloadedBytes.toFloat() / state.totalBytes).coerceIn(0f, 1f)
    }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ModelAvatar(
                    author = task.entry.repository.substringBefore('/'),
                    catalog = catalog,
                    size = 28.dp,
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                ) {
                    Text(
                        text = task.entry.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = downloadPhaseLabel(phase),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.totalBytes > 0L &&
                    (phase == LocalModelDownloadManager.Phase.DOWNLOADING ||
                        phase == LocalModelDownloadManager.Phase.PAUSED)
                ) {
                    Text(
                        text = "${(progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            when (phase) {
                LocalModelDownloadManager.Phase.DOWNLOADING -> {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
                LocalModelDownloadManager.Phase.VERIFYING -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                LocalModelDownloadManager.Phase.PAUSED -> {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Text(
                        text = stringResource(
                            R.string.model_hub_paused_bytes,
                            formatModelBytes(state.downloadedBytes),
                            formatModelBytes(state.totalBytes),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.supportsResume) {
                        Text(
                            text = stringResource(R.string.model_hub_resume_supported),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                LocalModelDownloadManager.Phase.FAILED -> {
                    Text(
                        text = stringResource(
                            R.string.model_hub_download_failed,
                            state.error.orEmpty(),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                else -> Unit
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (phase) {
                    LocalModelDownloadManager.Phase.DOWNLOADING -> {
                        TextButton(onClick = onPause) {
                            Text(stringResource(R.string.model_hub_pause))
                        }
                    }
                    LocalModelDownloadManager.Phase.PAUSED,
                    LocalModelDownloadManager.Phase.FAILED,
                    -> {
                        Button(onClick = onResume) {
                            Text(
                                stringResource(
                                    if (phase == LocalModelDownloadManager.Phase.PAUSED) {
                                        R.string.model_hub_resume
                                    } else {
                                        R.string.model_hub_retry
                                    }
                                )
                            )
                        }
                    }
                    else -> Unit
                }
                TextButton(onClick = onDelete) {
                    Text(
                        text = stringResource(R.string.delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun downloadPhaseLabel(phase: LocalModelDownloadManager.Phase): String =
    stringResource(
        when (phase) {
            LocalModelDownloadManager.Phase.IDLE -> R.string.model_hub_phase_idle
            LocalModelDownloadManager.Phase.DOWNLOADING -> R.string.model_hub_phase_downloading
            LocalModelDownloadManager.Phase.PAUSED -> R.string.model_hub_phase_paused
            LocalModelDownloadManager.Phase.VERIFYING -> R.string.model_hub_phase_verifying
            LocalModelDownloadManager.Phase.INSTALLED -> R.string.model_hub_phase_installed
            LocalModelDownloadManager.Phase.FAILED -> R.string.model_hub_phase_failed
        }
    )
