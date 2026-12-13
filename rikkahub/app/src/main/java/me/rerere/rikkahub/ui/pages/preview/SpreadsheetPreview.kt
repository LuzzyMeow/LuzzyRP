package me.rerere.rikkahub.ui.pages.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.rerere.document.XlsxParser
import me.rerere.rikkahub.utils.writeClipboardText
import androidx.compose.ui.platform.LocalContext
import java.io.File

data class PreviewSheet(val name: String, val rows: List<List<String>>, val truncated: Boolean = false)

@Composable
fun SpreadsheetPreview(file: File, modifier: Modifier = Modifier) {
    val result by produceState<Result<List<PreviewSheet>>?>(initialValue = null, file) {
        value = withIo {
            runCatching {
                val extension = file.extension.lowercase()
                if (extension == "csv" || extension == "tsv") {
                    val delimiter = if (extension == "tsv") '\t' else ','
                    val parsed = file.bufferedReader().use { CsvParser.parse(it, delimiter) }
                    listOf(PreviewSheet(file.nameWithoutExtension, parsed.rows, parsed.truncated))
                } else {
                    XlsxParser.parse(file, maxRows = 300, maxSheets = 3).map { PreviewSheet(it.name, it.rows, it.truncated) }
                }
            }
        }
    }
    if (result?.isFailure == true) {
        PreviewNotice("表格解析失败：${result?.exceptionOrNull()?.message ?: "文件格式不受支持"}", modifier)
        return
    }
    val sheets = result?.getOrNull().orEmpty()
    if (sheets.isEmpty()) {
        PreviewLoading(modifier)
        return
    }
    val context = LocalContext.current
    var sheetIndex by remember(file) { mutableStateOf(0) }
    var selectedCell by remember(file) { mutableStateOf<Pair<String, String>?>(null) }
    val sheet = sheets[sheetIndex.coerceAtMost(sheets.lastIndex)]
    val verticalState = rememberLazyListState()
    val horizontalState = rememberScrollState()
    val maxColumns: Int = sheet.rows.maxOfOrNull { it.size }?.coerceIn(1, MAX_COLUMNS) ?: 1
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            sheets.forEachIndexed { index, item ->
                TextButton(onClick = { sheetIndex = index }) { Text(item.name) }
            }
        }
        Text(
            if (sheet.truncated) "仅预览前 ${sheet.rows.size} 行；完整内容请导出后用其他应用查看。" else "共 ${sheet.rows.size} 行 · 点按单元格查看完整内容",
            modifier = Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxSize().horizontalScroll(horizontalState),
        ) {
            LazyColumn(state = verticalState, modifier = Modifier.width(ROW_HEADER_WIDTH)) {
                item { Box(Modifier.width(ROW_HEADER_WIDTH).height(36.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest)) }
                itemsIndexed(sheet.rows, key = { index, _ -> index }) { index, _ ->
                    Box(
                        Modifier.width(ROW_HEADER_WIDTH).height(44.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("${index + 1}", style = MaterialTheme.typography.labelMedium) }
                }
            }
            LazyColumn(state = verticalState, modifier = Modifier.weight(1f)) {
                item {
                    Row {
                        repeat(maxColumns) { col ->
                            Box(
                                Modifier.width(CELL_WIDTH).height(36.dp)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) { Text(columnLabel(col), style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                }
                itemsIndexed(sheet.rows, key = { index, _ -> index }) { _, row ->
                    Row {
                        repeat(maxColumns) { col ->
                            val value = row.getOrElse(col) { "" }
                            Surface(
                                onClick = { selectedCell = "${columnLabel(col)}" to value },
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(0.dp),
                                modifier = Modifier.width(CELL_WIDTH).height(44.dp),
                            ) {
                                Box(Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                                    Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    selectedCell?.let { (address, value) ->
        AlertDialog(
            onDismissRequest = { selectedCell = null },
            title = { Text("单元格 $address") },
            text = { Text(value.ifEmpty { "（空）" }) },
            confirmButton = { TextButton(onClick = { selectedCell = null }) { Text("关闭") } },
            dismissButton = {
                TextButton(onClick = { context.writeClipboardText(value); selectedCell = null }) { Text("复制") }
            },
        )
    }
}

private fun columnLabel(index: Int): String = buildString {
    var value = index + 1
    while (value > 0) {
        val remainder = (value - 1) % 26
        insert(0, ('A' + remainder))
        value = (value - 1) / 26
    }
}

private val ROW_HEADER_WIDTH = 48.dp
private val CELL_WIDTH = 180.dp
private const val MAX_COLUMNS = 100
