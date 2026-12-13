package me.rerere.rikkahub.ui.pages.preview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.rerere.document.DocxParser
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.craft.CraftApps
import me.rerere.rikkahub.data.craft.CraftStore
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.document.PptxParser
import me.rerere.rikkahub.ui.components.richtext.MaterialMarkdown
import me.rerere.rikkahub.ui.components.richtext.SelectableContent
import me.rerere.rikkahub.ui.pages.extensions.workspace.WorkspaceFileType
import org.koin.compose.koinInject
import java.io.File

@Composable
fun OfficeTextPreview(file: File, type: WorkspaceFileType, modifier: Modifier = Modifier) {
    val craftStore = koinInject<CraftStore>()
    val craftState by craftStore.state.collectAsStateWithLifecycle()
    val navController = LocalNavController.current
    val craftAppId = if (type == WorkspaceFileType.WORD) CraftApps.WORDCRAFT else CraftApps.DECKCRAFT
    val installed = craftState.isInstalled(craftAppId)
    val text by produceState(initialValue = "", file, type) {
        value = withIo {
            try {
                when (type) {
                    WorkspaceFileType.WORD -> DocxParser.parse(file)
                    WorkspaceFileType.PRESENTATION -> PptxParser.parse(file)
                    else -> ""
                }.also {
                    if (it.startsWith("Error") || it.startsWith("Unable")) error(it)
                }
            } catch (error: Exception) {
                "解析失败：${error.message ?: "文件格式不受支持"}"
            }
        }
    }
    if (text.isEmpty()) {
        PreviewLoading(modifier)
        return
    }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (installed) "文本预览保留段落、标题与表格，不保证原始版式。可从右上角菜单打开版式预览。"
                    else "文本预览保留段落、标题与表格，不保证原始版式。安装对应 Craft 可获得精确排版。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!installed) {
                    TextButton(onClick = { navController.navigate(Screen.SettingCraft) }) { Text("安装对应 Craft") }
                }
            }
        }
        SelectableContent { MaterialMarkdown(text) }
    }
}
