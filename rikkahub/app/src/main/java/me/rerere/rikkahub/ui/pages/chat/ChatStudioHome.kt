package me.rerere.rikkahub.ui.pages.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Brain02
import me.rerere.hugeicons.stroke.FolderCode
import me.rerere.hugeicons.stroke.TransactionHistory
import me.rerere.hugeicons.stroke.UserCircle
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantMemoryMode
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.ui.components.ui.StudioDestination
import me.rerere.rikkahub.ui.components.ui.UIAvatar
import me.rerere.rikkahub.ui.context.Navigator

@Composable
internal fun ChatStudioHome(
    navController: Navigator,
    assistant: Assistant,
    workspaceRepository: WorkspaceRepository,
    needsModelSetup: Boolean,
    modifier: Modifier = Modifier,
    conversationOptions: @Composable () -> Unit = {},
) {
    val workspaces by remember(workspaceRepository) { workspaceRepository.listFlow() }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val boundWorkspace = workspaces.find { it.id == assistant.workspaceId?.toString() }
    val characterName = assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UIAvatar(
                    name = characterName,
                    value = assistant.avatar,
                    modifier = Modifier.size(56.dp),
                    shape = MaterialTheme.shapes.large,
                )
                Text(
                    text = characterName,
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            if (needsModelSetup) {
                StudioDestination(
                    icon = HugeIcons.Brain02,
                    title = stringResource(R.string.studio_model_setup),
                    description = stringResource(R.string.quick_start_page_title),
                    emphasized = true,
                    onClick = { navController.navigate(Screen.QuickStart) },
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioDestination(
                    icon = HugeIcons.TransactionHistory,
                    title = stringResource(R.string.history_page_title),
                    description = characterName,
                    onClick = { navController.navigate(Screen.History) },
                )
                StudioDestination(
                    icon = HugeIcons.UserCircle,
                    title = stringResource(R.string.studio_roles_library),
                    description = stringResource(
                        if (assistant.memoryMode == AssistantMemoryMode.RP) R.string.luzzy_memory_mode_rp
                        else R.string.luzzy_memory_mode_normal,
                    ),
                    onClick = { navController.navigate(Screen.Assistant) },
                )
                StudioDestination(
                    icon = HugeIcons.FolderCode,
                    title = stringResource(R.string.studio_work),
                    description = boundWorkspace?.name
                        ?: pluralStringResource(R.plurals.studio_workspace_count, workspaces.size, workspaces.size),
                    onClick = { navController.navigate(Screen.Workspaces) },
                )
            }
            conversationOptions()
        }
    }
}
