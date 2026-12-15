package me.rerere.rikkahub.ui.pages.assistant.detail

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Code
import me.rerere.hugeicons.stroke.Download04
import me.rerere.hugeicons.stroke.FileEdit
import me.rerere.hugeicons.stroke.Image02
import me.rerere.hugeicons.stroke.MusicNote03
import me.rerere.hugeicons.stroke.Pdf01
import me.rerere.hugeicons.stroke.Presentation01
import me.rerere.hugeicons.stroke.Table01
import me.rerere.hugeicons.stroke.Tick02
import me.rerere.hugeicons.stroke.Video01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.tools.local.LocalToolOption
import me.rerere.rikkahub.data.craft.CraftApp
import me.rerere.rikkahub.data.craft.CraftInstallProgress
import me.rerere.rikkahub.data.craft.CraftProbeStatus
import me.rerere.rikkahub.data.craft.CraftState
import me.rerere.rikkahub.data.craft.InstalledCraft
import me.rerere.rikkahub.data.craft.PythonRuntimeManager
import me.rerere.rikkahub.data.craft.PythonRuntimeState
import me.rerere.rikkahub.data.craft.compareCraftVersions
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.ui.components.ui.CardGroupIcon
import me.rerere.rikkahub.utils.toLocalDateTime
import java.time.Instant

private data class CraftRow(
    val option: LocalToolOption,
    val appId: String,
    val icon: ImageVector,
    val titleRes: Int,
    val descRes: Int,
    val formatsRes: Int,
)

private val craftRows = listOf(
    CraftRow(LocalToolOption.CraftWordCraft, "wordcraft", HugeIcons.FileEdit, R.string.craft_tool_wordcraft_title, R.string.craft_tool_wordcraft_desc, R.string.craft_formats_documents),
    CraftRow(LocalToolOption.CraftGridCraft, "gridcraft", HugeIcons.Table01, R.string.craft_tool_gridcraft_title, R.string.craft_tool_gridcraft_desc, R.string.craft_formats_spreadsheets),
    CraftRow(LocalToolOption.CraftPdfCraft, "pdfcraft", HugeIcons.Pdf01, R.string.craft_tool_pdfcraft_title, R.string.craft_tool_pdfcraft_desc, R.string.craft_formats_pdf),
    CraftRow(LocalToolOption.CraftDeckCraft, "deckcraft", HugeIcons.Presentation01, R.string.craft_tool_deckcraft_title, R.string.craft_tool_deckcraft_desc, R.string.craft_formats_presentations),
    CraftRow(LocalToolOption.CraftPhotoCraft, "photocraft", HugeIcons.Image02, R.string.craft_tool_photocraft_title, R.string.craft_tool_photocraft_desc, R.string.craft_formats_images),
    CraftRow(LocalToolOption.CraftFilmCraft, "filmcraft", HugeIcons.Video01, R.string.craft_tool_filmcraft_title, R.string.craft_tool_filmcraft_desc, R.string.craft_formats_video),
    CraftRow(LocalToolOption.CraftSoundCraft, "soundcraft", HugeIcons.MusicNote03, R.string.craft_tool_soundcraft_title, R.string.craft_tool_soundcraft_desc, R.string.craft_formats_audio),
)

private enum class CraftToolState {
    MISSING,
    DOWNLOADING,
    INSTALLED,
    UPDATE_AVAILABLE,
    PROBE_PENDING,
    UNINSTALLED,
    UNSUPPORTED,
}

/** 卡片/详情共用的状态推导，保证两处显示一致。 */
private fun craftStateOf(
    app: CraftApp?,
    installed: InstalledCraft?,
    configured: Boolean,
    isBuiltIn: Boolean,
    progress: CraftInstallProgress?,
    abi: String,
): CraftToolState {
    val asset = app?.assetFor(abi)
    val updateVersion = installed?.version?.let { current ->
        app?.version?.takeIf { compareCraftVersions(it, current) > 0 }
    }
    return when {
        progress != null -> CraftToolState.DOWNLOADING
        asset == null -> CraftToolState.UNSUPPORTED
        installed == null && configured && !isBuiltIn -> CraftToolState.UNINSTALLED
        installed == null -> CraftToolState.MISSING
        updateVersion != null -> CraftToolState.UPDATE_AVAILABLE
        installed.smokeSkipped || installed.probe == CraftProbeStatus.PENDING -> CraftToolState.PROBE_PENDING
        else -> CraftToolState.INSTALLED
    }
}

private fun isReadyState(state: CraftToolState): Boolean =
    state == CraftToolState.INSTALLED ||
        state == CraftToolState.UPDATE_AVAILABLE ||
        state == CraftToolState.PROBE_PENDING

/**
 * Craft 分组内容，按"总览 + 基础运行时 + 网格卡片"重新排布：
 * 1. 顶部一张总览卡：整体就绪进度环、一键下载、八个组件就绪度小条（Python 计入其中）；
 * 2. Python 运行时作为基础依赖单独一条，明确标注"随一键下载一起安装"；
 * 3. 七款工具改为两列网格卡片，卡片上直接显示状态与启用开关，点开进入详情。
 */
@Composable
fun CraftToolRows(
    assistant: Assistant,
    apps: List<CraftApp>,
    craftState: CraftState,
    abi: String,
    installProgress: CraftInstallProgress?,
    pythonState: PythonRuntimeState,
    onPythonInstall: () -> Unit,
    onPythonUninstall: () -> Unit,
    onToggle: (LocalToolOption, Boolean) -> Unit,
    visibleAppIds: Set<String> = apps.mapTo(hashSetOf()) { it.id },
    onInstall: (String) -> Unit,
    onInstallAll: () -> Unit,
    onOpenApp: (String) -> Unit,
) {
    val visibleRows = craftRows.filter { row -> row.appId in visibleAppIds }
    val pythonReady = pythonState is PythonRuntimeState.Installed
    val pythonBusy = pythonState is PythonRuntimeState.Installing
    val busy = installProgress != null || pythonBusy

    val states = visibleRows.map { row ->
        craftStateOf(
            app = apps.firstOrNull { it.id == row.appId },
            installed = craftState.installed[row.appId],
            configured = row.option in assistant.localTools,
            isBuiltIn = assistant.isBuiltIn,
            progress = installProgress?.takeIf { it.appId == row.appId },
            abi = abi,
        )
    }
    val pendingCount = states.count { it == CraftToolState.MISSING || it == CraftToolState.UNINSTALLED || it == CraftToolState.UPDATE_AVAILABLE } +
        if (pythonReady) 0 else 1
    val pendingBytes = visibleRows.mapIndexedNotNull { index, row ->
        when (states[index]) {
            CraftToolState.MISSING,
            CraftToolState.UNINSTALLED,
            CraftToolState.UPDATE_AVAILABLE -> apps.firstOrNull { it.id == row.appId }?.assetFor(abi)?.size
            else -> null
        }
    }.sum() + if (pythonReady) 0L else PythonRuntimeManager.APPROX_DOWNLOAD_BYTES

    val totalCount = visibleRows.size + 1
    val readyCount = states.count { isReadyState(it) } + if (pythonReady) 1 else 0

    val pips = buildList {
        add(CraftPip(pythonReady, pythonBusy))
        states.forEach { add(CraftPip(isReadyState(it), it == CraftToolState.DOWNLOADING)) }
    }

    val installingLabel = when {
        installProgress != null -> overviewInstallingLabel(installProgress)
        pythonBusy -> pythonState.progress?.let {
            stringResource(R.string.craft_python_installing, (it * 100).toInt())
        } ?: stringResource(R.string.craft_python_installing_unknown)
        else -> null
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CraftOverviewCard(
            readyCount = readyCount,
            totalCount = totalCount,
            pendingCount = pendingCount,
            pendingBytes = pendingBytes,
            busy = busy,
            installingLabel = installingLabel,
            pips = pips,
            onInstallAll = onInstallAll,
        )
        PythonRuntimeStrip(
            pythonState = pythonState,
            busy = busy,
            onInstall = onPythonInstall,
            onUninstall = onPythonUninstall,
        )
        visibleRows.chunked(2).forEachIndexed { rowIndex, pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                pair.forEachIndexed { columnIndex, row ->
                    val index = rowIndex * 2 + columnIndex
                    CraftAppTile(
                        row = row,
                        state = states[index],
                        progress = installProgress?.takeIf { it.appId == row.appId },
                        installed = craftState.installed[row.appId],
                        updateVersion = craftState.installed[row.appId]?.version?.let { current ->
                            apps.firstOrNull { it.id == row.appId }?.version?.takeIf {
                                compareCraftVersions(it, current) > 0
                            }
                        },
                        checked = assistant.isBuiltIn || row.option in assistant.localTools,
                        switchEnabled = !assistant.isBuiltIn &&
                            craftState.installed[row.appId] != null &&
                            installProgress == null,
                        actionsEnabled = installProgress == null && !pythonBusy,
                        downloadBytes = apps.firstOrNull { it.id == row.appId }?.assetFor(abi)?.size ?: 0L,
                        index = index,
                        onToggle = { onToggle(row.option, it) },
                        onInstall = { onInstall(row.appId) },
                        onOpen = { onOpenApp(row.appId) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun overviewInstallingLabel(progress: CraftInstallProgress): String {
    val total = progress.totalBytes ?: 0L
    val mb = progress.bytesRead / 1024.0 / 1024.0
    return when {
        progress.stage != CraftInstallProgress.Stage.DOWNLOADING -> progressLabel(progress, total)
        total > 0 -> stringResource(
            R.string.craft_tool_downloading,
            "%.1f".format(mb),
            formatMegabytes(total),
        )
        else -> stringResource(R.string.craft_tool_downloading_short)
    }
}

private data class CraftPip(val ready: Boolean, val transferring: Boolean)

@Composable
private fun CraftOverviewCard(
    readyCount: Int,
    totalCount: Int,
    pendingCount: Int,
    pendingBytes: Long,
    busy: Boolean,
    installingLabel: String?,
    pips: List<CraftPip>,
    onInstallAll: () -> Unit,
) {
    val reducedMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    val fraction = if (totalCount <= 0) 0f else readyCount.toFloat() / totalCount
    val animated by animateFloatAsState(
        targetValue = fraction,
        animationSpec = if (reducedMotion) tween(0) else tween(420, easing = FastOutSlowInEasing),
        label = "craftOverviewRing",
    )
    val subtitle = when {
        busy -> installingLabel ?: stringResource(R.string.craft_wait_install)
        pendingCount == 0 -> stringResource(R.string.craft_install_all_ready)
        else -> stringResource(R.string.craft_install_all_desc, pendingCount, formatMegabytes(pendingBytes))
    }
    val container = MaterialTheme.colorScheme.primaryContainer
    val onContainer = MaterialTheme.colorScheme.onPrimaryContainer

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = container,
        contentColor = onContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(46.dp)) {
                    CircularProgressIndicator(
                        progress = { animated },
                        modifier = Modifier.size(46.dp),
                        color = onContainer,
                        trackColor = onContainer.copy(alpha = 0.18f),
                        strokeWidth = 4.dp,
                    )
                    Text(
                        text = stringResource(R.string.craft_ready_count, readyCount, totalCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = onContainer,
                        maxLines = 1,
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.craft_install_all_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = onContainer.copy(alpha = 0.82f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.craft_overview_includes_python),
                        style = MaterialTheme.typography.labelSmall,
                        color = onContainer.copy(alpha = 0.62f),
                        maxLines = 1,
                    )
                }
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = onContainer,
                        strokeWidth = 2.dp,
                    )
                } else {
                    FilledTonalButton(onClick = onInstallAll, enabled = pendingCount > 0) {
                        Icon(HugeIcons.Download04, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.craft_start_download), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            CraftPipRow(pips = pips, track = onContainer.copy(alpha = 0.16f), fill = onContainer)
        }
    }
}

/** 八个组件（Python + 七款工具）的就绪度小条，逐条颜色过渡，下载中显示为半亮。 */
@Composable
private fun CraftPipRow(
    pips: List<CraftPip>,
    track: Color,
    fill: Color,
) {
    val reducedMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        pips.forEachIndexed { index, pip ->
            val target = when {
                pip.ready -> fill
                pip.transferring -> fill.copy(alpha = 0.55f)
                else -> track
            }
            val color by animateColorAsState(
                targetValue = target,
                animationSpec = if (reducedMotion) tween(0) else tween(240),
                label = "craftPip" + index,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(5.dp)
                    .background(color, CircleShape),
            )
        }
    }
}

/** Python 运行时：作为基础依赖单独一条，强调它已被一键下载纳入。 */
@Composable
private fun PythonRuntimeStrip(
    pythonState: PythonRuntimeState,
    busy: Boolean,
    onInstall: () -> Unit,
    onUninstall: () -> Unit,
) {
    val installed = pythonState as? PythonRuntimeState.Installed
    val failed = pythonState as? PythonRuntimeState.Failed
    val installing = pythonState as? PythonRuntimeState.Installing
    val dotColor by animateColorAsState(
        targetValue = when {
            installed != null -> MaterialTheme.colorScheme.primary
            failed != null -> MaterialTheme.colorScheme.error
            installing != null -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.outline
        },
        animationSpec = tween(220),
        label = "craftPythonDot",
    )
    val description = when {
        installed != null -> stringResource(R.string.craft_python_installed, installed.version, formatMegabytes(installed.sizeBytes))
        installing != null -> installing.progress?.let {
            stringResource(R.string.craft_python_installing, (it * 100).toInt())
        } ?: stringResource(R.string.craft_python_installing_unknown)
        failed != null -> stringResource(R.string.craft_python_failed, failed.reason)
        else -> stringResource(R.string.craft_python_desc, formatMegabytes(PythonRuntimeManager.APPROX_DOWNLOAD_BYTES))
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(HugeIcons.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(7.dp)
                        .background(dotColor, CircleShape),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = stringResource(R.string.craft_python_base, PythonRuntimeManager.PYTHON_VERSION),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (failed != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.craft_python_bundled_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    maxLines = 1,
                )
            }
            when {
                installing != null -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
                installed != null -> TextButton(onClick = onUninstall, enabled = !busy) {
                    Text(stringResource(R.string.craft_python_uninstall))
                }
                failed != null -> TextButton(onClick = onInstall) {
                    Text(stringResource(R.string.craft_python_retry))
                }
                else -> FilledTonalButton(onClick = onInstall, enabled = !busy) {
                    Text(stringResource(R.string.craft_python_download))
                }
            }
        }
    }
}

@Composable
private fun CraftAppTile(
    row: CraftRow,
    state: CraftToolState,
    progress: CraftInstallProgress?,
    installed: InstalledCraft?,
    updateVersion: String?,
    checked: Boolean,
    switchEnabled: Boolean,
    actionsEnabled: Boolean,
    downloadBytes: Long,
    index: Int,
    onToggle: (Boolean) -> Unit,
    onInstall: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    val appear = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            delay(index * 32L)
            appear.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
        }
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = if (reducedMotion) tween(0) else tween(120),
        label = "craftTileScale",
    )
    val enabledLook = checked && installed != null
    val container by animateColorAsState(
        targetValue = if (enabledLook) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = if (reducedMotion) tween(0) else tween(200),
        label = "craftTileContainer",
    )
    val iconContainer by animateColorAsState(
        targetValue = if (enabledLook) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = if (reducedMotion) tween(0) else tween(200),
        label = "craftTileIconContainer",
    )
    val iconContent by animateColorAsState(
        targetValue = if (enabledLook) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = if (reducedMotion) tween(0) else tween(200),
        label = "craftTileIconContent",
    )
    val fullTitle = stringResource(row.titleRes)
    val appName = fullTitle.substringBefore("·").trim().ifBlank { fullTitle }
    val typeLabel = fullTitle.split("·").getOrNull(1)?.trim()

    Surface(
        onClick = onOpen,
        modifier = modifier.graphicsLayer {
            alpha = appear.value
            translationY = (1f - appear.value) * 22f
            scaleX = pressScale
            scaleY = pressScale
        },
        shape = RoundedCornerShape(16.dp),
        color = container,
        border = if (enabledLook) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        },
        interactionSource = interactionSource,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(iconContainer, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(row.icon, contentDescription = null, modifier = Modifier.size(17.dp), tint = iconContent)
                }
                Spacer(modifier = Modifier.weight(1f))
                CraftTileBadge(state = state, progress = progress)
            }
            Text(
                text = appName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (typeLabel != null) {
                Text(
                    text = typeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (state == CraftToolState.DOWNLOADING && progress != null) {
                val fraction = progress.totalBytes?.takeIf { it > 0 }?.let {
                    (progress.bytesRead.toFloat() / it).coerceIn(0f, 1f)
                }
                val animated by animateFloatAsState(
                    targetValue = fraction ?: 0f,
                    animationSpec = if (reducedMotion) tween(0) else tween(180),
                    label = "craftTileProgress",
                )
                if (reducedMotion) {
                    LinearProgressIndicator(progress = { fraction ?: 0f }, modifier = Modifier.fillMaxWidth())
                } else if (fraction != null) {
                    LinearWavyProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = tileStateLabel(state, installed, updateVersion),
                    style = MaterialTheme.typography.labelSmall,
                    color = when (state) {
                        CraftToolState.UPDATE_AVAILABLE -> MaterialTheme.colorScheme.tertiary
                        CraftToolState.UNSUPPORTED -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                when (state) {
                    CraftToolState.MISSING,
                    CraftToolState.UNINSTALLED -> TileActionChip(
                        text = stringResource(
                            if (state == CraftToolState.UNINSTALLED) R.string.craft_download_again else R.string.craft_tile_get,
                            formatMegabytes(downloadBytes),
                        ),
                        enabled = actionsEnabled,
                        onClick = onInstall,
                    )
                    CraftToolState.UPDATE_AVAILABLE -> TileActionChip(
                        text = stringResource(R.string.craft_tile_update),
                        enabled = actionsEnabled,
                        onClick = onInstall,
                    )
                    else -> Switch(
                        checked = checked,
                        enabled = switchEnabled,
                        onCheckedChange = onToggle,
                        modifier = Modifier.graphicsLayer {
                            scaleX = 0.86f
                            scaleY = 0.86f
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CraftTileBadge(state: CraftToolState, progress: CraftInstallProgress?) {
    val reducedMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    val duration = if (reducedMotion) 0 else 180
    AnimatedContent(
        targetState = state,
        transitionSpec = {
            (fadeIn(tween(duration)) + slideInVertically(tween(duration)) { it / 3 }) togetherWith
                (fadeOut(tween(duration)) + slideOutVertically(tween(duration)) { -it / 3 }) using
                SizeTransform(clip = false) { _, _ -> tween(duration) }
        },
        label = "craftTileBadge",
    ) { target ->
        when (target) {
            CraftToolState.INSTALLED -> Icon(
                imageVector = HugeIcons.Tick02,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            CraftToolState.PROBE_PENDING -> Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.outline, CircleShape),
            )
            CraftToolState.UPDATE_AVAILABLE -> Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.tertiary, CircleShape),
            )
            CraftToolState.DOWNLOADING -> {
                val fraction = progress?.totalBytes?.takeIf { it > 0 }?.let {
                    (progress.bytesRead.toFloat() / it).coerceIn(0f, 1f)
                }
                if (fraction != null) {
                    CircularProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                }
            }
            CraftToolState.UNSUPPORTED -> Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.6f), CircleShape),
            )
            else -> Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant, CircleShape),
            )
        }
    }
}

@Composable
private fun tileStateLabel(state: CraftToolState, installed: InstalledCraft?, updateVersion: String?): String =
    when (state) {
        CraftToolState.MISSING -> stringResource(R.string.craft_not_installed)
        CraftToolState.UNINSTALLED -> stringResource(R.string.craft_not_installed)
        CraftToolState.DOWNLOADING -> stringResource(R.string.craft_tool_downloading_short)
        CraftToolState.INSTALLED -> stringResource(
            R.string.craft_tool_installed_with_date,
            installed?.version.orEmpty(),
            craftInstalledDate(installed),
        )
        CraftToolState.UPDATE_AVAILABLE -> stringResource(R.string.craft_update_available, updateVersion.orEmpty())
        CraftToolState.PROBE_PENDING -> stringResource(R.string.craft_probe_pending)
        CraftToolState.UNSUPPORTED -> stringResource(R.string.craft_abi_unsupported)
    }

@Composable
private fun TileActionChip(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val reducedMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.94f else 1f,
        animationSpec = if (reducedMotion) tween(0) else tween(110),
        label = "craftTileActionScale",
    )
    Surface(
        onClick = onClick,
        modifier = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
        enabled = enabled,
        shape = RoundedCornerShape(9.dp),
        color = if (enabled) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        contentColor = if (enabled) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        interactionSource = interactionSource,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

@Composable
internal fun CraftAppSheet(
    assistant: Assistant,
    appId: String,
    apps: List<CraftApp>,
    craftState: CraftState,
    abi: String,
    installProgress: CraftInstallProgress?,
    onInstall: (String) -> Unit,
    onUninstall: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val row = craftRows.firstOrNull { it.appId == appId } ?: return
    val app = apps.firstOrNull { it.id == appId } ?: return
    val asset = app.assetFor(abi)
    val installed = craftState.installed[appId]
    val configured = row.option in assistant.localTools
    val progress = installProgress?.takeIf { it.appId == appId }
    val updateVersion = installed?.version?.let { current ->
        app.version.takeIf { compareCraftVersions(it, current) > 0 }
    }
    val state = craftStateOf(app, installed, configured, assistant.isBuiltIn, progress, abi)
    var confirmDelete by remember(appId) { mutableStateOf(false) }
    val reducedMotion = remember { !ValueAnimator.areAnimatorsEnabled() }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CardGroupIcon(row.icon)
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(row.titleRes), style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = stringResource(row.descRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = stringResource(R.string.craft_supported_formats, stringResource(row.formatsRes)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            AnimatedContent(
                targetState = state,
                transitionSpec = {
                    val duration = if (reducedMotion) 0 else 180
                    val floatSpec = tween<Float>(duration)
                    val intOffsetSpec = tween<androidx.compose.ui.unit.IntOffset>(duration)
                    (fadeIn(floatSpec) + slideInVertically(intOffsetSpec) { it / 12 }) togetherWith
                        (fadeOut(floatSpec) + slideOutVertically(intOffsetSpec) { it / 12 }) using
                        SizeTransform(clip = false) { _, _ -> tween(duration) }
                },
                label = "craftAppSheetState",
            ) { targetState ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CraftRowStateContent(
                        state = targetState,
                        progress = progress,
                        installed = installed,
                        updateVersion = updateVersion,
                        downloadBytes = asset?.size ?: 0L,
                        actionsEnabled = installProgress == null,
                        onInstall = { onInstall(appId) },
                        inSheet = true,
                    )
                    if (installed != null) {
                        CraftAction(
                            text = stringResource(R.string.craft_tool_uninstall),
                            onClick = { confirmDelete = true },
                            enabled = installProgress == null,
                            destructive = true,
                        )
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.craft_delete_title, stringResource(row.titleRes))) },
            text = { Text(stringResource(R.string.craft_delete_message, stringResource(row.titleRes))) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onUninstall(appId)
                    onDismiss()
                }) {
                    Text(stringResource(R.string.common_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun CraftRowStateContent(
    state: CraftToolState,
    progress: CraftInstallProgress?,
    installed: InstalledCraft?,
    updateVersion: String?,
    downloadBytes: Long,
    actionsEnabled: Boolean,
    onInstall: () -> Unit,
    inSheet: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (state) {
            CraftToolState.DOWNLOADING -> CraftProgress(progress ?: return, downloadBytes)
            CraftToolState.MISSING,
            CraftToolState.UNINSTALLED -> {
                if (state == CraftToolState.UNINSTALLED) {
                    Text(
                        text = stringResource(R.string.craft_uninstalled),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                CraftAction(
                    text = stringResource(
                        if (state == CraftToolState.UNINSTALLED) R.string.craft_download_again else R.string.craft_tool_download,
                        formatMegabytes(downloadBytes),
                    ).takeIf { actionsEnabled } ?: stringResource(R.string.craft_wait_install),
                    onClick = onInstall,
                    enabled = actionsEnabled,
                    icon = HugeIcons.Download04,
                )
            }
            CraftToolState.UNSUPPORTED -> Text(
                text = stringResource(R.string.craft_abi_unsupported),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CraftToolState.INSTALLED,
            CraftToolState.UPDATE_AVAILABLE,
            CraftToolState.PROBE_PENDING -> {
                Text(
                    text = if (inSheet) {
                        stringResource(
                            R.string.craft_tool_installed_details_with_date,
                            installed?.version.orEmpty(),
                            craftInstalledDate(installed),
                            formatMegabytes(installed?.sizeBytes ?: 0L),
                        )
                    } else {
                        stringResource(
                            R.string.craft_tool_installed_with_date,
                            installed?.version.orEmpty(),
                            craftInstalledDate(installed),
                        )
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state == CraftToolState.UPDATE_AVAILABLE) {
                    Text(
                        text = stringResource(R.string.craft_update_available, updateVersion.orEmpty()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    CraftAction(
                        text = stringResource(R.string.craft_update_to, updateVersion.orEmpty())
                            .takeIf { actionsEnabled } ?: stringResource(R.string.craft_wait_install),
                        onClick = onInstall,
                        enabled = actionsEnabled,
                    )
                }
                if (state == CraftToolState.PROBE_PENDING) {
                    Text(
                        text = stringResource(R.string.craft_probe_pending),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun craftInstalledDate(installed: InstalledCraft?): String =
    installed?.installedAt
        ?.takeIf { it > 0L }
        ?.let { Instant.ofEpochMilli(it).toLocalDateTime() }
        .orEmpty()

@Composable
private fun CraftProgress(progress: CraftInstallProgress, expected: Long) {
    val reducedMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    val fraction = progress.totalBytes?.takeIf { it > 0 }?.let {
        (progress.bytesRead.toFloat() / it).coerceIn(0f, 1f)
    }
    val animated by animateFloatAsState(
        targetValue = fraction ?: 0f,
        animationSpec = if (reducedMotion) tween(0) else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "craftDownloadProgress",
    )
    if (reducedMotion) {
        LinearProgressIndicator(progress = { fraction ?: 0f }, modifier = Modifier.fillMaxWidth())
    } else if (fraction != null) {
        LinearWavyProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth())
    } else {
        LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
    Text(
        text = progressLabel(progress, expected),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
}

@Composable
private fun CraftAction(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    destructive: Boolean = false,
    icon: ImageVector? = null,
) {
    val reducedMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.98f else 1f,
        animationSpec = if (reducedMotion) tween(0) else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "craftToolActionScale",
    )
    Surface(
        onClick = onClick,
        modifier = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = if (!enabled) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else if (destructive) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        contentColor = if (!enabled) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else if (destructive) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        },
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.let {
                Icon(it, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            Text(text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun progressLabel(progress: CraftInstallProgress, expected: Long): String {
    val total = progress.totalBytes ?: expected.takeIf { it > 0 } ?: 0L
    val mb = progress.bytesRead / 1024.0 / 1024.0
    return when (progress.stage) {
        CraftInstallProgress.Stage.DOWNLOADING ->
            stringResource(R.string.craft_tool_downloading, "%.1f".format(mb), formatMegabytes(total))
        CraftInstallProgress.Stage.VERIFYING -> stringResource(R.string.craft_tool_verifying)
        CraftInstallProgress.Stage.EXTRACTING ->
            stringResource(R.string.craft_tool_extracting, progress.extracted.toString())
        CraftInstallProgress.Stage.SMOKE_TEST -> stringResource(R.string.craft_tool_smoke)
        CraftInstallProgress.Stage.DONE -> stringResource(R.string.craft_tool_done)
    }
}
