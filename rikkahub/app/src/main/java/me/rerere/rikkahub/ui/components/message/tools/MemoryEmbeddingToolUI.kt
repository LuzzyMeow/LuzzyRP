package me.rerere.rikkahub.ui.components.message.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Brain02
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.model.RP_MEMORY_EMBEDDING_TOOL_NAME
import me.rerere.rikkahub.data.model.stripRpMemoryCitations
import org.jsoup.Jsoup

object MemoryEmbeddingToolUI : ToolUIRenderer {
    override val toolName: String = RP_MEMORY_EMBEDDING_TOOL_NAME

    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.Brain02

    @Composable
    override fun title(context: ToolUIContext): String =
        if (context.arguments.string("mode") == "files") {
            stringResource(R.string.luzzy_memory_recall_title)
        } else {
            stringResource(R.string.luzzy_memory_embedding_title)
        }

    override fun hasSummary(context: ToolUIContext): Boolean = true

    @Composable
    override fun Summary(context: ToolUIContext) {
        val output = context.content as? JsonObject
        val error = output?.string("error")
        val count = output?.int("recalled") ?: 0
        Text(
            text = when {
                !error.isNullOrBlank() -> stringResource(R.string.luzzy_memory_embedding_failed, error)
                count > 0 -> stringResource(R.string.luzzy_memory_embedding_recalled, count)
                else -> stringResource(R.string.luzzy_memory_embedding_no_result)
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (error.isNullOrBlank()) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            },
        )
    }

    @Composable
    override fun Preview(context: ToolUIContext, onDismissRequest: () -> Unit) {
        val output = context.content as? JsonObject
        val results = output?.get("results") as? JsonArray
        val error = output?.string("error")
        val query = context.arguments.getStringContent("query").orEmpty()
        val model = context.arguments.getStringContent("model").orEmpty()
        val candidates = context.arguments.int("candidate_count")
        val duration = output?.int("duration_ms")

        Column(
            modifier = Modifier
                .fillMaxHeight(0.85f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.luzzy_memory_embedding_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            if (!error.isNullOrBlank()) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            MemoryDetailSection(
                label = stringResource(R.string.luzzy_memory_embedding_query),
                value = query,
            )
            MemoryDetailSection(
                label = stringResource(R.string.luzzy_memory_embedding_model_label),
                value = buildString {
                    append(model.ifBlank { "-" })
                    append(" · ")
                    append(
                        stringResource(
                            R.string.luzzy_memory_embedding_candidates,
                            candidates,
                        )
                    )
                    duration?.let {
                        append(" · ")
                        append("${it}ms")
                    }
                },
            )
            if (results.isNullOrEmpty()) {
                Text(
                    text = stringResource(R.string.luzzy_memory_embedding_no_result),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = stringResource(R.string.luzzy_memory_embedding_results),
                    style = MaterialTheme.typography.titleSmall,
                )
                results.forEach { element ->
                    val item = element as? JsonObject ?: return@forEach
                    val filePath = item.string("path")
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (!filePath.isNullOrBlank()) {
                                val similarity = item.double("similarity") * 100.0
                                Text(
                                    text = buildString {
                                        append(item.string("title").orEmpty().ifBlank { filePath })
                                        append(" · ")
                                        append(filePath)
                                        append(" · ")
                                        append(
                                            stringResource(
                                                R.string.luzzy_memory_embedding_similarity,
                                                String.format(java.util.Locale.US, "%.1f", similarity),
                                            )
                                        )
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = item.string("summary").orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            } else {
                                val turnStart = item.int("turn_start")
                                val turnEnd = item.int("turn_end")
                                val number = item.int("memory_no")
                                val similarity = item.double("similarity") * 100.0
                                Text(
                                    text = buildString {
                                        append("M").append(number)
                                        append(" · ")
                                        append(
                                            if (turnStart == turnEnd) {
                                                stringResource(R.string.luzzy_memory_turn_single, turnStart)
                                            } else {
                                                stringResource(R.string.luzzy_memory_turn_range, turnStart, turnEnd)
                                            }
                                        )
                                        append(" · ")
                                        append(
                                            stringResource(
                                                R.string.luzzy_memory_embedding_similarity,
                                                String.format(java.util.Locale.US, "%.1f", similarity),
                                            )
                                        )
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = item.string("summary").orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                item.string("source_user").orEmpty().takeIf { it.isNotBlank() }?.let {
                                    MemoryDetailSection(
                                        label = stringResource(R.string.luzzy_memory_source_user),
                                        value = it.toReadableSourceText(),
                                    )
                                }
                                item.string("source_assistant").orEmpty().takeIf { it.isNotBlank() }?.let {
                                    MemoryDetailSection(
                                        label = stringResource(R.string.luzzy_memory_source_assistant),
                                        value = it.toReadableSourceText(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryDetailSection(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value.ifBlank { "-" },
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private fun JsonObject.string(key: String): String? =
    (get(key) as? JsonPrimitive)?.contentOrNull

private fun JsonObject.int(key: String): Int =
    (get(key) as? JsonPrimitive)?.intOrNull ?: 0

private fun JsonObject.double(key: String): Double =
    (get(key) as? JsonPrimitive)?.doubleOrNull ?: 0.0

private fun JsonElement.int(key: String): Int =
    (this as? JsonObject)?.int(key) ?: 0

private fun JsonElement.string(key: String): String? =
    (this as? JsonObject)?.string(key)

private fun JsonElement.double(key: String): Double =
    (this as? JsonObject)?.double(key) ?: 0.0

private fun String.toReadableSourceText(): String =
    runCatching { Jsoup.parseBodyFragment(this).body().wholeText().stripRpMemoryCitations().trim() }
        .getOrDefault(this)
