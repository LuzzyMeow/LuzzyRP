package me.rerere.rikkahub.ui.pages.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.CheckList
import me.rerere.hugeicons.stroke.Clock01
import me.rerere.hugeicons.stroke.Tick02
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.tools.AgentPlanStep
import me.rerere.rikkahub.data.ai.tools.AgentTodo
import me.rerere.rikkahub.data.ai.tools.AgentWorkState
import androidx.compose.ui.res.stringResource

@Composable
fun AgentWorkSummaryBar(
    state: AgentWorkState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.goal == null && state.plan.isEmpty() && state.todos.isEmpty()) return
    val completedPlan = state.plan.count { it.status == "completed" }
    val pendingTodos = state.todos.count { it.status != "completed" }

    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Box(
                    modifier = Modifier.size(30.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        HugeIcons.CheckList,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.goal?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.agent_work_title),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.plan.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.agent_work_summary,
                                completedPlan,
                                state.plan.size,
                                state.todos.size,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (pendingTodos > 0) {
                        Text(
                            text = stringResource(R.string.agent_work_todo) + " " + pendingTodos,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.goal != null) {
                        if (state.goalStatus == "paused") {
                            StatusDot(MaterialTheme.colorScheme.tertiary)
                        } else if (state.goalStatus == "completed") {
                            StatusDot(MaterialTheme.colorScheme.primary)
                        } else if (state.goalStatus == "active") {
                            StatusDot(MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }
            Icon(
                HugeIcons.ArrowRight01,
                contentDescription = stringResource(R.string.agent_work_open),
                modifier = Modifier.size(17.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun AgentWorkSheet(
    state: AgentWorkState,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Box(modifier = Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                        Icon(HugeIcons.CheckList, contentDescription = null, modifier = Modifier.size(21.dp))
                    }
                }
                Text(
                    text = stringResource(R.string.agent_work_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            }

            if (state.goal != null || state.plan.isEmpty() && state.todos.isEmpty()) {
                WorkSection(title = stringResource(R.string.agent_work_goal)) {
                    if (state.goal.isNullOrBlank()) {
                        Text(
                            text = stringResource(R.string.agent_work_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = state.goal,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = goalStatusLabel(state.goalStatus),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = statusColor(state.goalStatus),
                                )
                            }
                        }
                    }
                }
            }

            if (state.plan.isNotEmpty()) {
                WorkSection(title = stringResource(R.string.agent_work_plan)) {
                    state.plan.forEachIndexed { index, step ->
                        WorkStepRow(
                            index = index,
                            text = step.text,
                            status = step.status,
                        )
                    }
                }
            }

            if (state.todos.isNotEmpty()) {
                WorkSection(title = stringResource(R.string.agent_work_todo)) {
                    state.todos.forEach { todo ->
                        WorkTodoRow(todo)
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        content()
    }
}

@Composable
private fun WorkStepRow(
    index: Int,
    text: String,
    status: String,
) {
    val color = statusColor(status)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        StatusIcon(status = status, tint = color)
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            textDecoration = if (status == "completed") TextDecoration.LineThrough else null,
            color = if (status == "completed") {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "${index + 1}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WorkTodoRow(todo: AgentTodo) {
    val color = statusColor(todo.status)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        StatusIcon(status = todo.status, tint = color)
        Text(
            text = todo.text,
            style = MaterialTheme.typography.bodyMedium,
            textDecoration = if (todo.status == "completed") TextDecoration.LineThrough else null,
            color = if (todo.status == "completed") {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatusIcon(status: String, tint: androidx.compose.ui.graphics.Color) {
    Box(
        modifier = Modifier.size(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (status) {
            "completed" -> Icon(
                HugeIcons.Tick02,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp),
            )

            "in_progress" -> Icon(
                HugeIcons.Clock01,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp),
            )

            else -> Box(
                modifier = Modifier
                    .size(9.dp)
                    .background(tint.copy(alpha = 0.55f), CircleShape),
            )
        }
    }
}

@Composable
private fun StatusDot(color: androidx.compose.ui.graphics.Color) {
    Box(
        modifier = Modifier
            .size(6.dp)
            .background(color, CircleShape),
    )
}

@Composable
private fun statusColor(status: String): androidx.compose.ui.graphics.Color = when (status) {
    "completed" -> MaterialTheme.colorScheme.primary
    "in_progress" -> MaterialTheme.colorScheme.tertiary
    "paused" -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun goalStatusLabel(status: String): String = stringResource(
    when (status) {
        "paused" -> R.string.agent_work_status_paused
        "completed" -> R.string.agent_work_status_completed
        else -> R.string.agent_work_status_active
    }
)
