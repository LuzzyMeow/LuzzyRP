package me.rerere.rikkahub.ui.components.message

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.model.RpMemoryEntry
import me.rerere.rikkahub.data.model.stripRpMemoryCitations
import org.jsoup.Jsoup

private data class CitationSource(
    val memoryNo: Int,
    val turnStart: Int,
    val turnEnd: Int,
    val userText: String,
    val assistantText: String,
)

@Composable
internal fun MemoryCitationDialog(
    numbers: List<Int>,
    entries: List<RpMemoryEntry>,
    messagesById: Map<String, UIMessage>,
    onDismissRequest: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val entriesByNo = remember(entries) { entries.associateBy { it.memoryNo } }
    val entriesById = remember(entries) { entries.associateBy { it.id } }
    LaunchedEffect(Unit) {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight(0.85f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.luzzy_memory_citation_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                text = stringResource(R.string.luzzy_memory_citation_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            numbers.distinct().sorted().forEach { number ->
                val entry = entriesByNo[number]
                val sources = remember(entry, entriesById, messagesById) {
                    entry?.let { resolveCitationSources(it, entriesById, messagesById) }.orEmpty()
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = buildString {
                                append("M").append(number)
                                entry?.let {
                                    append(" · ")
                                    append(
                                        if (it.turnStart == it.turnEnd) {
                                            stringResource(R.string.luzzy_memory_turn_single, it.turnStart)
                                        } else {
                                            stringResource(
                                                R.string.luzzy_memory_turn_range,
                                                it.turnStart,
                                                it.turnEnd,
                                            )
                                        }
                                    )
                                }
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (entry == null) {
                            Text(
                                text = stringResource(R.string.luzzy_memory_citation_missing),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            CitationTextSection(
                                label = stringResource(R.string.luzzy_memory_summary_label),
                                text = entry.summary,
                            )
                            if (sources.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.luzzy_memory_source),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                sources.forEach { source ->
                                    if (sources.size > 1) {
                                        Text(
                                            text = if (source.turnStart == source.turnEnd) {
                                                stringResource(R.string.luzzy_memory_turn_single, source.turnStart)
                                            } else {
                                                stringResource(
                                                    R.string.luzzy_memory_turn_range,
                                                    source.turnStart,
                                                    source.turnEnd,
                                                )
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    source.userText.takeIf { it.isNotBlank() }?.let {
                                        CitationTextSection(
                                            label = stringResource(R.string.luzzy_memory_source_user),
                                            text = it,
                                        )
                                    }
                                    source.assistantText.takeIf { it.isNotBlank() }?.let {
                                        CitationTextSection(
                                            label = stringResource(R.string.luzzy_memory_source_assistant),
                                            text = it,
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = stringResource(R.string.luzzy_memory_source_unavailable),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun resolveCitationSources(
    entry: RpMemoryEntry,
    entriesById: Map<String, RpMemoryEntry>,
    messagesById: Map<String, UIMessage>,
): List<CitationSource> {
    val seen = mutableSetOf<String>()

    fun collect(current: RpMemoryEntry): List<RpMemoryEntry> {
        if (!seen.add(current.id)) return emptyList()
        if (!current.secondaryCompressed) return listOf(current)
        val children = current.sourceMemoryIds.mapNotNull(entriesById::get).ifEmpty {
            entriesById.values.filter { candidate ->
                !candidate.secondaryCompressed &&
                    candidate.turnStart <= current.turnEnd &&
                    candidate.turnEnd >= current.turnStart
            }
        }
        return if (children.isEmpty()) listOf(current) else children.flatMap(::collect)
    }

    return collect(entry)
        .distinctBy { it.id }
        .sortedBy { it.turnStart }
        .map { source ->
            CitationSource(
                memoryNo = source.memoryNo,
                turnStart = source.turnStart,
                turnEnd = source.turnEnd,
                userText = source.sourceUserText.ifBlank {
                    source.sourceUserIds
                        .mapNotNull(messagesById::get)
                        .joinToString("\n\n") { it.toText() }
                }.toReadableSourceText(),
                assistantText = source.sourceAssistantText.ifBlank {
                    source.sourceAssistantIds
                        .mapNotNull(messagesById::get)
                        .joinToString("\n\n") { it.toText() }
                }.toReadableSourceText(),
            )
        }
}

private fun String.toReadableSourceText(): String =
    runCatching { Jsoup.parseBodyFragment(this).body().wholeText().stripRpMemoryCitations().trim() }
        .getOrDefault(this)

@Composable
private fun CitationTextSection(label: String, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
