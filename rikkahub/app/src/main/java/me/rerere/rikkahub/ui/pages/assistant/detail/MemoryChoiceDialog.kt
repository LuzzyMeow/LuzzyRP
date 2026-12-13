package me.rerere.rikkahub.ui.pages.assistant.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.model.AssistantMemoryMode
import me.rerere.ui.components.RikkaConfirmDialog

/** 建卡和导卡先选记忆类别，创建后不可再改；默认助手等内置角色不经过这里。 */
@Composable
internal fun MemoryChoiceDialog(
    show: Boolean,
    selected: AssistantMemoryMode?,
    onSelect: (AssistantMemoryMode) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    RikkaConfirmDialog(
        show = show,
        title = stringResource(R.string.luzzy_memory_choose_title),
        confirmText = stringResource(R.string.luzzy_memory_choose_confirm),
        dismissText = stringResource(R.string.cancel),
        onConfirm = { if (selected != null) onConfirm() },
        onDismiss = onDismiss,
        confirmEnabled = selected != null,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.luzzy_memory_choose_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            MemoryChoiceOption(
                mode = AssistantMemoryMode.RP,
                title = stringResource(R.string.luzzy_memory_choose_rp_title),
                detail = stringResource(R.string.luzzy_memory_choose_rp_desc),
                selected = selected == AssistantMemoryMode.RP,
                onClick = { onSelect(AssistantMemoryMode.RP) },
            )
            MemoryChoiceOption(
                mode = AssistantMemoryMode.NORMAL,
                title = stringResource(R.string.luzzy_memory_choose_normal_title),
                detail = stringResource(R.string.luzzy_memory_choose_normal_desc),
                selected = selected == AssistantMemoryMode.NORMAL,
                onClick = { onSelect(AssistantMemoryMode.NORMAL) },
            )
        }
    }
}

@Composable
private fun MemoryChoiceOption(
    mode: AssistantMemoryMode,
    title: String,
    detail: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh
            )
            .border(
                width = 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
