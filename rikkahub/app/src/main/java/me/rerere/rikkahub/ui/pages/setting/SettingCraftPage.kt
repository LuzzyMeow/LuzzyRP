package me.rerere.rikkahub.ui.pages.setting

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Download04
import me.rerere.hugeicons.stroke.FileEdit
import me.rerere.hugeicons.stroke.Image02
import me.rerere.hugeicons.stroke.MusicNote03
import me.rerere.hugeicons.stroke.Pdf01
import me.rerere.hugeicons.stroke.Presentation01
import me.rerere.hugeicons.stroke.Table01
import me.rerere.hugeicons.stroke.Video01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.craft.CraftApp
import me.rerere.rikkahub.data.craft.CraftInstallProgress
import me.rerere.rikkahub.data.craft.CraftProbeStatus
import me.rerere.rikkahub.data.craft.CraftStore
import me.rerere.rikkahub.data.craft.CraftUpdateChecker
import me.rerere.rikkahub.data.craft.InstalledCraft
import me.rerere.rikkahub.utils.toLocalDateTime
import java.time.Instant
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.CardGroupIcon
import me.rerere.rikkahub.ui.theme.CustomColors
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private data class CraftGroup(val titleRes: Int, val appIds: List<String>)

private val craftGroups = listOf(
    CraftGroup(R.string.craft_group_documents, listOf("wordcraft", "pdfcraft")),
    CraftGroup(R.string.craft_group_spreadsheets, listOf("gridcraft")),
    CraftGroup(R.string.craft_group_presentations, listOf("deckcraft")),
    CraftGroup(R.string.craft_group_images, listOf("photocraft")),
    CraftGroup(R.string.craft_group_video, listOf("filmcraft")),
    CraftGroup(R.string.craft_group_audio, listOf("soundcraft")),
)

private data class CraftMetadata(
    val nameRes: Int,
    val summaryRes: Int,
    val formatsRes: Int,
    val icon: ImageVector,
)

private fun metadataFor(appId: String) = when (appId) {
    "wordcraft" -> CraftMetadata(
        R.string.craft_app_wordcraft_name,
        R.string.craft_tool_wordcraft_desc,
        R.string.craft_formats_documents,
        HugeIcons.FileEdit,
    )
    "pdfcraft" -> CraftMetadata(
        R.string.craft_app_pdfcraft_name,
        R.string.craft_tool_pdfcraft_desc,
        R.string.craft_formats_pdf,
        HugeIcons.Pdf01,
    )
    "gridcraft" -> CraftMetadata(
        R.string.craft_app_gridcraft_name,
        R.string.craft_tool_gridcraft_desc,
        R.string.craft_formats_spreadsheets,
        HugeIcons.Table01,
    )
    "deckcraft" -> CraftMetadata(
        R.string.craft_app_deckcraft_name,
        R.string.craft_tool_deckcraft_desc,
        R.string.craft_formats_presentations,
        HugeIcons.Presentation01,
    )
    "photocraft" -> CraftMetadata(
        R.string.craft_app_photocraft_name,
        R.string.craft_tool_photocraft_desc,
        R.string.craft_formats_images,
        HugeIcons.Image02,
    )
    "filmcraft" -> CraftMetadata(
        R.string.craft_app_filmcraft_name,
        R.string.craft_tool_filmcraft_desc,
        R.string.craft_formats_video,
        HugeIcons.Video01,
    )
    else -> CraftMetadata(
        R.string.craft_app_soundcraft_name,
        R.string.craft_tool_soundcraft_desc,
        R.string.craft_formats_audio,
        HugeIcons.MusicNote03,
    )
}

private enum class CraftRowState { PROGRESS, INSTALLED, NOT_INSTALLED, UNSUPPORTED }

@Composable
fun SettingCraftPage() {
    val vm: CraftSettingsVM = koinViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val manifest by vm.manifest.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val installedAppId by vm.installedAppId.collectAsStateWithLifecycle()
    val updateCheck by vm.updateCheck.collectAsStateWithLifecycle()
    val store: CraftStore = koinInject()
    val updateChecker: CraftUpdateChecker = koinInject()
    val abi = remember(store) { store.abi() }
    val reducedMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var appToDelete by remember { mutableStateOf<String?>(null) }
    val installedMessage = stringResource(R.string.craft_install_complete_snackbar)
    val installedAppName = installedAppId?.let { stringResourceForApp(it) }
    val installedCount = state.installed.size
    val installedBytes = state.installed.values.sumOf { it.sizeBytes }

    LaunchedEffect(vm, updateChecker) {
        vm.bindUpdateChecker { updateChecker.check() }
    }

    LaunchedEffect(installedAppId, installedAppName) {
        installedAppId?.let {
            installedAppName?.let { name ->
                scope.launch {
                    snackbarHostState.showSnackbar(installedMessage.format(name))
                }
            }
            vm.consumeInstalledEvent()
        }
    }

    error?.let { message ->
        AlertDialog(
            onDismissRequest = vm::dismissError,
            title = { Text(stringResource(R.string.craft_operation_failed)) },
            text = { Text(message.ifBlank { stringResource(R.string.craft_operation_failed) }) },
            confirmButton = {
                TextButton(onClick = vm::dismissError) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
        )
    }

    appToDelete?.let { appId ->
        AlertDialog(
            onDismissRequest = { appToDelete = null },
            title = { Text(stringResource(R.string.craft_delete_title, stringResourceForApp(appId))) },
            text = { Text(stringResource(R.string.craft_delete_message, stringResourceForApp(appId))) },
            confirmButton = {
                TextButton(onClick = {
                    vm.uninstall(appId)
                    appToDelete = null
                }) {
                    Text(stringResource(R.string.common_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { appToDelete = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.setting_page_craft)) },
                navigationIcon = { BackButton() },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding(),
                bottom = innerPadding.calculateBottomPadding() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "intro") {
                Text(
                    text = stringResource(R.string.setting_craft_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            craftGroups.forEach { group ->
                val apps = group.appIds.mapNotNull { id -> manifest.apps.firstOrNull { it.id == id } }
                if (apps.isNotEmpty()) {
                    item(key = group.titleRes) {
                        CardGroup(title = { Text(stringResource(group.titleRes)) }) {
                            apps.forEach { app ->
                                val installed = state.installed[app.id]
                                val asset = app.assetFor(abi)
                                val appProgress = progress?.takeIf { it.appId == app.id }
                                item(
                                    leadingContent = {
                                        val metadata = metadataFor(app.id)
                                        CardGroupIcon(
                                            icon = metadata.icon,
                                            containerColor = if (installed != null) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            },
                                            contentColor = if (installed != null) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    },
                                    headlineContent = { Text(stringResource(metadataFor(app.id).nameRes)) },
                                    supportingContent = {
                                        CraftRowDetails(
                                            app = app,
                                            installed = installed,
                                            progress = appProgress,
                                            downloadBytes = asset?.size ?: 0L,
                                            abiSupported = asset != null,
                                            actionsEnabled = progress == null,
                                            updateVersion = store.updateAvailable(app),
                                            updateCheck = updateCheck.takeIf { it.appId == app.id },
                                            updateChecking = updateCheck.checking,
                                            onInstall = { vm.install(app.id) },
                                            onDelete = { appToDelete = app.id },
                                            onCheckUpdate = { vm.checkForUpdates(app.id) },
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
            item(key = "footer") {
                CardGroup {
                    item(
                        headlineContent = {
                            Text(
                                text = stringResource(
                                    R.string.craft_storage_summary,
                                    installedCount,
                                    formatMegabytes(installedBytes),
                                )
                            )
                        },
                        supportingContent = { Text(stringResource(R.string.craft_recommendation)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun stringResourceForApp(appId: String): String =
    stringResource(metadataFor(appId).nameRes)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CraftRowDetails(
    app: CraftApp,
    installed: InstalledCraft?,
    progress: CraftInstallProgress?,
    downloadBytes: Long,
    abiSupported: Boolean,
    actionsEnabled: Boolean,
    updateVersion: String?,
    updateCheck: CraftUpdateCheckState?,
    updateChecking: Boolean,
    onInstall: () -> Unit,
    onDelete: () -> Unit,
    onCheckUpdate: () -> Unit,
) {
    val metadata = metadataFor(app.id)
    val reducedMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    val duration = if (reducedMotion) 0 else 180
    val floatSpec = tween<Float>(duration)
    val intOffsetSpec = tween<IntOffset>(duration)
    val contentSizeSpec = if (reducedMotion) tween(0) else MaterialTheme.motionScheme.fastSpatialSpec<IntSize>()
    val rowState = when {
        progress != null -> CraftRowState.PROGRESS
        installed != null -> CraftRowState.INSTALLED
        !abiSupported -> CraftRowState.UNSUPPORTED
        else -> CraftRowState.NOT_INSTALLED
    }
    Column(
        modifier = Modifier.animateContentSize(contentSizeSpec),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(metadata.summaryRes))
        Text(
            text = stringResource(R.string.craft_supported_formats, stringResource(metadata.formatsRes)),
            style = MaterialTheme.typography.labelSmall,
        )
        CraftCapabilityChips(app.capabilities)
        AnimatedContent(
            targetState = rowState,
            transitionSpec = {
                (fadeIn(floatSpec) + slideInVertically(intOffsetSpec) { it / 12 }) togetherWith
                    (fadeOut(floatSpec) + slideOutVertically(intOffsetSpec) { it / 12 }) using
                    SizeTransform(clip = false) { _, _ -> tween(duration) }
            },
            label = "craftSettingsRowState",
        ) { state ->
            when (state) {
                CraftRowState.PROGRESS -> progress?.let { InstallProgress(it) }
                CraftRowState.UNSUPPORTED -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.craft_abi_unsupported),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CraftAction(
                        text = stringResource(R.string.common_install),
                        onClick = onInstall,
                        enabled = false,
                        icon = HugeIcons.Download04,
                    )
                }
                CraftRowState.NOT_INSTALLED -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.craft_not_installed),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.craft_download_size, formatMegabytes(downloadBytes)),
                        style = MaterialTheme.typography.labelSmall,
                    )
                    CraftAction(
                        text = if (actionsEnabled) {
                            stringResource(R.string.craft_tool_download, formatMegabytes(downloadBytes))
                        } else {
                            stringResource(R.string.craft_wait_install)
                        },
                        onClick = onInstall,
                        enabled = actionsEnabled,
                        icon = HugeIcons.Download04,
                    )
                }
                CraftRowState.INSTALLED -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(
                            R.string.craft_tool_installed_details_with_date,
                            installed?.version.orEmpty(),
                            installed?.installedAt
                                ?.takeIf { it > 0L }
                                ?.let { Instant.ofEpochMilli(it).toLocalDateTime() }
                                .orEmpty(),
                            formatMegabytes(installed?.sizeBytes ?: 0L),
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    if (!abiSupported) {
                        Text(
                            text = stringResource(R.string.craft_abi_unsupported),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (installed?.smokeSkipped == true || installed?.probe == CraftProbeStatus.PENDING) {
                        Text(
                            text = stringResource(R.string.craft_probe_pending),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!actionsEnabled) {
                        Text(
                            text = stringResource(R.string.craft_wait_install),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    updateVersion?.let { version ->
                        Text(
                            text = stringResource(R.string.craft_update_available, version),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        updateVersion?.let { version ->
                            CraftAction(
                                text = stringResource(R.string.craft_update_to, version),
                                onClick = onInstall,
                                enabled = actionsEnabled && abiSupported,
                            )
                        }
                        CraftAction(
                            text = stringResource(R.string.craft_check_update),
                            onClick = onCheckUpdate,
                            enabled = actionsEnabled && !updateChecking,
                        )
                        CraftAction(
                            text = stringResource(R.string.craft_tool_uninstall),
                            onClick = onDelete,
                            enabled = actionsEnabled,
                            destructive = true,
                        )
                    }
                    CraftUpdateCheckStatus(updateCheck)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CraftCapabilityChips(capabilities: List<String>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        capabilities.forEach { capability ->
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Text(
                    text = capabilityLabel(capability),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun capabilityLabel(capability: String): String = stringResource(
    when (capability) {
        "document" -> R.string.craft_capability_document
        "spreadsheet" -> R.string.craft_capability_spreadsheet
        "presentation" -> R.string.craft_capability_presentation
        "pdf" -> R.string.craft_capability_pdf
        "image" -> R.string.craft_capability_image
        "video" -> R.string.craft_capability_video
        "audio" -> R.string.craft_capability_audio
        else -> R.string.craft_capability_unknown
    },
    capability,
)

@Composable
private fun CraftUpdateCheckStatus(state: CraftUpdateCheckState?) {
    state ?: return
    val message = when {
        state.checking -> R.string.craft_update_checking
        state.error == CraftUpdateCheckError.NOT_CONFIGURED -> R.string.craft_update_not_configured
        state.error == CraftUpdateCheckError.FAILED -> R.string.craft_update_failed
        state.checked -> R.string.craft_update_checked
        else -> null
    } ?: return
    Text(
        text = stringResource(message),
        style = MaterialTheme.typography.labelSmall,
        color = if (state.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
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
        label = "craftActionScale",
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
private fun InstallProgress(progress: CraftInstallProgress) {
    val reducedMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    val fraction = progress.totalBytes?.takeIf { it > 0 }?.let {
        (progress.bytesRead.toFloat() / it).coerceIn(0f, 1f)
    }
    val animated by animateFloatAsState(
        targetValue = fraction ?: 0f,
        animationSpec = if (reducedMotion) tween(0) else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "craftSettingsProgress",
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (reducedMotion) {
            LinearProgressIndicator(progress = { fraction ?: 0f }, modifier = Modifier.fillMaxWidth())
        } else if (fraction != null) {
            LinearWavyProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Text(
            text = stringResource(
                when (progress.stage) {
                    CraftInstallProgress.Stage.DOWNLOADING -> R.string.craft_tool_downloading_short
                    CraftInstallProgress.Stage.VERIFYING -> R.string.craft_tool_verifying
                    CraftInstallProgress.Stage.EXTRACTING -> R.string.craft_tool_extracting_short
                    CraftInstallProgress.Stage.SMOKE_TEST -> R.string.craft_tool_smoke
                    CraftInstallProgress.Stage.DONE -> R.string.craft_tool_done
                }
            ),
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

private fun formatMegabytes(bytes: Long): String = "%.1f".format(bytes / 1024.0 / 1024.0)
