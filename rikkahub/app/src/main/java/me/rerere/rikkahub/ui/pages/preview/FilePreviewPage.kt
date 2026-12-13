package me.rerere.rikkahub.ui.pages.preview

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import me.rerere.document.DocxParser
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Alert02
import me.rerere.hugeicons.stroke.File02
import me.rerere.hugeicons.stroke.FileView
import me.rerere.hugeicons.stroke.MoreVertical
import me.rerere.hugeicons.stroke.Share08
import me.rerere.hugeicons.stroke.FileExport
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.craft.CraftApps
import me.rerere.rikkahub.data.craft.CraftRunner
import me.rerere.rikkahub.data.craft.CraftStore
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.components.richtext.MaterialMarkdown
import me.rerere.rikkahub.ui.components.richtext.SelectableContent
import me.rerere.rikkahub.ui.components.richtext.ZoomableAsyncImage
import me.rerere.rikkahub.ui.components.ui.CardGroupIcon
import me.rerere.rikkahub.ui.pages.extensions.workspace.WorkspaceFileType
import me.rerere.rikkahub.utils.fileSizeToString
import me.rerere.rikkahub.utils.writeClipboardText
import org.koin.compose.koinInject
import java.io.File

fun interface OfficeLayoutPreview {
    suspend fun convertToPdf(source: PreviewSource, file: File): File?
}

sealed interface PreviewUiState {
    data object Loading : PreviewUiState
    data class Error(val message: String, val canOpenExternal: Boolean = true) : PreviewUiState
    data class Ready(val preview: PreviewFile) : PreviewUiState
}

@Composable
fun FilePreviewPage(
    source: PreviewSource,
    layoutPreview: OfficeLayoutPreview? = null,
) {
    val context = LocalContext.current
    val workspaceRepository = koinInject<WorkspaceRepository>()
    val repository = remember(context, workspaceRepository) { PreviewRepository(context, workspaceRepository) }
    val reducedMotion = remember { !android.animation.ValueAnimator.areAnimatorsEnabled() }
    val enterDuration = if (reducedMotion) 0 else 200
    val exitDuration = if (reducedMotion) 0 else 120
    val craftStore = koinInject<CraftStore>()
    val craftRunner = koinInject<CraftRunner>()
    val craftState by craftStore.state.collectAsStateWithLifecycle()
    val effectiveLayoutPreview = layoutPreview ?: remember(context, craftStore, craftRunner, workspaceRepository) {
        CraftOfficeLayoutPreview(context, craftStore, craftRunner, workspaceRepository)
    }
    val scope = rememberCoroutineScope()
    val navController = LocalNavController.current
    val workspaces by workspaceRepository.listFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val readyWorkspace = workspaces.any {
        it.shellStatus == me.rerere.workspace.WorkspaceShellStatus.READY.name && it.capabilities().rootfs &&
            (source !is PreviewSource.Workspace || it.id == source.id)
    }
    val state by produceState<PreviewUiState>(PreviewUiState.Loading, source) {
        value = PreviewUiState.Loading
        value = try {
            PreviewUiState.Ready(repository.materialize(source))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            PreviewUiState.Error(error.message ?: "无法打开文件")
        }
    }
    var menuExpanded by remember { mutableStateOf(false) }
    var layoutMode by remember { mutableStateOf(false) }
    var layoutError by remember { mutableStateOf<String?>(null) }
    var converting by remember { mutableStateOf(false) }
    var conversionJob by remember { mutableStateOf<Job?>(null) }
    var layoutPdf by remember { mutableStateOf<File?>(null) }
    var exportName by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val preview = (state as? PreviewUiState.Ready)?.preview
        val name = exportName
        if (uri != null && preview != null && name != null) {
            scope.launch {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        preview.file.inputStream().use { input -> input.copyBounded(output, Long.MAX_VALUE) }
                    } ?: error("无法创建导出文件")
                }.onFailure { Toast.makeText(context, "导出失败：${it.message}", Toast.LENGTH_SHORT).show() }
            }
        }
        exportName = null
    }
    val ready = state as? PreviewUiState.Ready
    val preview = ready?.preview
    val type = preview?.type
    val craftAppId = when (type) {
        WorkspaceFileType.WORD -> CraftApps.WORDCRAFT
        WorkspaceFileType.SPREADSHEET -> CraftApps.GRIDCRAFT
        WorkspaceFileType.PRESENTATION -> CraftApps.DECKCRAFT
        else -> null
    }
    val craftInstalled = craftAppId != null && craftState.isInstalled(craftAppId)
    val canLayout = craftInstalled && readyWorkspace && type in setOf(WorkspaceFileType.WORD, WorkspaceFileType.SPREADSHEET, WorkspaceFileType.PRESENTATION)
    LaunchedEffect(preview?.file) { layoutPdf = null; layoutMode = false; layoutError = null }
    val convertLayout: () -> Unit = {
        val file = preview
        if (file != null && !converting) {
            converting = true
            conversionJob = scope.launch {
                try {
                    layoutPdf = effectiveLayoutPreview.convertToPdf(source, file.file)
                    layoutMode = layoutPdf != null
                    if (layoutPdf == null) layoutError = "Craft 版式转换失败，源文件未被修改。"
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    layoutError = "Craft 版式转换失败：${error.message}"
                } finally { converting = false }
            }
        }
    }
    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CardGroupIcon(HugeIcons.File02, modifier = Modifier.size(36.dp))
                        Column {
                            Text(preview?.displayName ?: "文件预览", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                type?.let {
                                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                                        Text(it.label(), Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                Text(
                                    listOfNotNull(preview?.sizeBytes?.fileSizeToString(), if (preview?.readOnly == true) "只读" else null).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                },
                navigationIcon = { BackButton() },
                actions = {
                    if (preview != null) {
                        if (canLayout) {
                            FilterChip(
                                selected = layoutMode,
                                onClick = {
                                    if (layoutMode) {
                                        layoutMode = false
                                        layoutPdf = null
                                    } else {
                                        convertLayout()
                                    }
                                },
                                label = { Text(if (layoutMode) "原文" else "版式") },
                                enabled = !converting,
                            )
                        }
                        IconButton(onClick = { context.sharePreviewExternally(preview.file, preview.mime, preview.uri) }) {
                            Icon(HugeIcons.Share08, "分享")
                        }
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(HugeIcons.MoreVertical, "更多")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            AnimatedContent(
                targetState = state,
                transitionSpec = {
                    (fadeIn(tween(enterDuration)) + slideInVertically { if (reducedMotion) 0 else it / 24 })
                        .togetherWith(fadeOut(tween(exitDuration)))
                        .using(SizeTransform(clip = false))
                },
                label = "previewState",
            ) { current ->
                when (current) {
                    PreviewUiState.Loading -> PreviewLoading()
                    is PreviewUiState.Error -> PreviewError(current.message, onOpen = if (current.canOpenExternal) ({
                        val original = when (source) {
                            is PreviewSource.Local -> source.path.toUri()
                            is PreviewSource.Workspace -> null
                        }
                        val local = source as? PreviewSource.Local
                        val file = local?.path?.takeIf { it.startsWith('/') }?.let(::File)?.takeIf { it.isFile }
                        when {
                            file != null -> context.openPreviewExternally(file, sourceName(source).mime(), original)
                            original != null -> context.openPreviewExternally(original, sourceName(source).mime())
                            else -> Toast.makeText(context, "文件无法读取，请返回工作区重试", Toast.LENGTH_SHORT).show()
                        }
                    }) else null)
                    is PreviewUiState.Ready -> PreviewBody(
                        preview = current.preview,
                        layoutMode = layoutMode,
                        layoutPdf = layoutPdf,
                        converting = converting,
                        onConvert = convertLayout,
                        onCancel = { conversionJob?.cancel() },
                        onInstall = { navController.navigate(Screen.SettingCraft) },
                        canConvert = canLayout,
                    )
                }
            }
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            preview?.let { file ->
                DropdownMenuItem(
                    text = { Text(OPEN_WITH_OTHER_APPS) },
                    leadingIcon = { Icon(HugeIcons.FileView, null) },
                    onClick = { menuExpanded = false; context.openPreviewExternally(file.file, file.mime, file.uri) },
                )
                DropdownMenuItem(
                    text = { Text("分享文件") },
                    leadingIcon = { Icon(HugeIcons.Share08, null) },
                    onClick = { menuExpanded = false; context.sharePreviewExternally(file.file, file.mime, file.uri) },
                )
                DropdownMenuItem(
                    text = { Text("导出副本") },
                    leadingIcon = { Icon(HugeIcons.FileExport, null) },
                    onClick = { menuExpanded = false; exportName = file.displayName; exportLauncher.launch(file.displayName) },
                )
                DropdownMenuItem(
                    text = { Text("复制路径") },
                    onClick = { menuExpanded = false; context.writeClipboardText(file.file.absolutePath) },
                )
                if (canLayout) {
                    DropdownMenuItem(
                        text = { Text(if (layoutMode) "切换到文本/表格" else "版式预览（Craft）") },
                        onClick = {
                            menuExpanded = false
                            if (layoutMode) { layoutMode = false; layoutPdf = null; return@DropdownMenuItem }
                            convertLayout()
                        },
                    )
                } else if (craftAppId != null && !craftInstalled) {
                    DropdownMenuItem(
                        text = { Text("安装 Craft 后可预览原始版式") },
                        onClick = { menuExpanded = false; navController.navigate(Screen.SettingCraft) },
                    )
                }
            }
        }
    }
    if (layoutError != null) {
        LegacyPreviewDialog(
            title = "版式预览",
            message = layoutError.orEmpty(),
            onDismiss = { layoutError = null },
        )
    }
}

@Composable
private fun PreviewBody(
    preview: PreviewFile,
    layoutMode: Boolean,
    layoutPdf: File?,
    converting: Boolean,
    onConvert: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
    canConvert: Boolean,
) {
    val context = LocalContext.current
    val extension = preview.file.extension.lowercase()
    val legacy = extension in setOf("doc", "ppt", "xls")
    when {
        layoutMode && layoutPdf != null -> PdfPreview(layoutPdf)
        converting -> Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            Text("正在转换版式，可随时取消。", Modifier.padding(vertical = 16.dp))
            TextButton(onClick = onCancel, enabled = converting) { Text("取消转换") }
        }
        legacy -> LegacyOfficePreview(preview, onConvert, onInstall, canConvert)
        preview.type == WorkspaceFileType.PDF -> PdfPreview(
            preview.file,
            onOpenExternal = { context.openPreviewExternally(preview.file, preview.mime, preview.uri) },
        )
        extension == "svg" -> SvgPreview(preview.file)
        preview.type == WorkspaceFileType.IMAGE -> if (extension in setOf("png", "jpg", "jpeg", "bmp")) {
            ImagePreview(preview.file)
        } else {
            ZoomableAsyncImage(preview.file.absolutePath, preview.displayName, Modifier.fillMaxSize())
        }
        preview.type == WorkspaceFileType.WORD || preview.type == WorkspaceFileType.PRESENTATION -> {
            if (extension in setOf("docx", "pptx")) OfficeTextPreview(preview.file, preview.type)
            else LegacyOfficePreview(preview, onConvert, onInstall, canConvert)
        }
        preview.type == WorkspaceFileType.SPREADSHEET -> {
            if (extension in setOf("xlsx", "csv", "tsv")) SpreadsheetPreview(preview.file)
            else LegacyOfficePreview(preview, onConvert, onInstall, canConvert)
        }
        preview.type == WorkspaceFileType.AUDIO -> AudioPreview(preview)
        preview.type == WorkspaceFileType.VIDEO -> VideoPreview(preview, preview.file)
        extension in setOf("html", "htm") -> HtmlPreview(preview.file)
        preview.type == WorkspaceFileType.TEXT -> TextFilePreview(preview)
        else -> UnsupportedFilePreview(preview)
    }
}

@Composable
private fun TextFilePreview(preview: PreviewFile) {
    val context = LocalContext.current
    val ext = preview.file.extension.lowercase()
    val isMarkdown = ext in setOf("md", "markdown")
    var showRaw by remember(preview.file) { mutableStateOf(!isMarkdown) }
    val text by produceState(initialValue = "", preview.file) {
        value = withIo {
            runCatching {
                preview.file.bufferedReader().use { reader ->
                    val buffer = CharArray(4 * 1024 * 1024)
                    val count = reader.read(buffer)
                    if (count < 0) "" else String(buffer, 0, count)
                }
            }.getOrElse { "读取失败：${it.message}" }
        }
    }
    val lineCount = remember(text) { if (text.isEmpty()) 0 else text.count { it == '\n' } + 1 }
    Column(Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "${lineCount} 行 · ${text.length} 字符",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (isMarkdown) {
                        FilterChip(
                            selected = !showRaw,
                            onClick = { showRaw = !showRaw },
                            label = { Text(if (showRaw) "渲染预览" else "查看源码") },
                        )
                    }
                    TextButton(onClick = {
                        context.writeClipboardText(text)
                        Toast.makeText(context, "已复制全文", Toast.LENGTH_SHORT).show()
                    }) {
                        Text("复制全文")
                    }
                }
            }
        }
        if (isMarkdown && !showRaw) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
                SelectableContent { MaterialMarkdown(text) }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxSize().padding(16.dp),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(16.dp),
                ) {
                    SelectableContent {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 20.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UnsupportedFilePreview(preview: PreviewFile) {
    val context = LocalContext.current
    val ext = preview.file.extension.uppercase().ifBlank { "FILE" }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CardGroupIcon(HugeIcons.File02)
                Text("暂不支持应用内直接预览 .$ext 文件", style = MaterialTheme.typography.titleLarge)
                Text(
                    "文件大小 ${preview.sizeBytes.fileSizeToString()}。你可以使用系统其他应用打开或分享此文件。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { context.openPreviewExternally(preview.file, preview.mime, preview.uri) }) {
                        Text(OPEN_WITH_OTHER_APPS)
                    }
                    OutlinedButton(onClick = { context.sharePreviewExternally(preview.file, preview.mime, preview.uri) }) {
                        Text("分享文件")
                    }
                }
            }
        }
    }
}

@Composable
private fun LegacyOfficePreview(preview: PreviewFile, onConvert: () -> Unit, onInstall: () -> Unit, canConvert: Boolean) {
    val ext = preview.file.extension.lowercase()
    val craftAppId = when (ext) {
        "doc", "odt", "rtf" -> CraftApps.WORDCRAFT
        "ppt", "odp" -> CraftApps.DECKCRAFT
        else -> CraftApps.GRIDCRAFT
    }
    val isLegacy = ext in setOf("doc", "ppt", "xls")
    val craftStore = koinInject<CraftStore>()
    val state by craftStore.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CardGroupIcon(HugeIcons.File02)
                Text(
                    if (isLegacy) "旧版 Office 格式 (.$ext)" else "需转换预览的文档格式 (.$ext)",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    if (isLegacy) "旧版 .doc/.ppt/.xls 需要 Craft 转换或外部应用打开，不能按 DOCX/PPTX/XLSX 直接解析。"
                    else "此格式需要通过 Craft 转换为 PDF 后查看完整版式，或使用外部应用打开。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (state.isInstalled(craftAppId)) {
                        if (canConvert) {
                            FilledTonalButton(onClick = onConvert) { Text("转换并预览") }
                        }
                    } else {
                        FilledTonalButton(onClick = onInstall) { Text("安装对应 Craft") }
                    }
                    OutlinedButton(onClick = { context.openPreviewExternally(preview.file, preview.mime, preview.uri) }) {
                        Text(OPEN_WITH_OTHER_APPS)
                    }
                }
                if (state.isInstalled(craftAppId) && !canConvert) {
                    Text(
                        "对应 Craft 已安装；需要先安装并启动 READY 的本地工作区 Rootfs。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PreviewError(message: String, onOpen: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(HugeIcons.Alert02, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.error)
        Text(message, Modifier.padding(vertical = 16.dp), style = MaterialTheme.typography.bodyLarge)
        onOpen?.let { action -> TextButton(onClick = action) { Text(OPEN_WITH_OTHER_APPS) } }
    }
}

@Composable
private fun LegacyPreviewDialog(title: String, message: String, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

private fun WorkspaceFileType.label(): String = when (this) {
    WorkspaceFileType.TEXT -> "文本"
    WorkspaceFileType.IMAGE -> "图片"
    WorkspaceFileType.PDF -> "PDF"
    WorkspaceFileType.WORD -> "Word"
    WorkspaceFileType.SPREADSHEET -> "表格"
    WorkspaceFileType.PRESENTATION -> "演示文稿"
    WorkspaceFileType.AUDIO -> "音频"
    WorkspaceFileType.VIDEO -> "视频"
    WorkspaceFileType.OTHER -> "文件"
}

private fun sourceName(source: PreviewSource): String = when (source) {
    is PreviewSource.Local -> source.displayName
    is PreviewSource.Workspace -> source.path
}

private fun String.mime(): String = mimeOf(this)
