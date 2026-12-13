package me.rerere.rikkahub.ui.pages.chat

import android.webkit.WebResourceResponse
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import me.rerere.rikkahub.data.ai.uiscript.CharxImporter
import me.rerere.rikkahub.data.ai.uiscript.RisuLuaChatRow
import me.rerere.rikkahub.data.ai.uiscript.UiScriptSession
import me.rerere.rikkahub.data.ai.uiscript.UiScriptSessionHost
import me.rerere.rikkahub.data.ai.uiscript.assetFile
import me.rerere.rikkahub.data.ai.uiscript.assetNameFromUrl
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.UiScript
import me.rerere.rikkahub.data.model.UiScriptSettings
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.ui.components.richtext.LocalUiAssetResolver
import me.rerere.rikkahub.ui.components.richtext.LocalUiHtmlAction
import me.rerere.rikkahub.ui.components.richtext.LocalUiScriptRevision
import me.rerere.rikkahub.ui.components.richtext.LocalUiScriptTransform
import me.rerere.rikkahub.ui.components.richtext.LocalUiScriptVariables
import me.rerere.rikkahub.ui.components.richtext.UiHtmlAction
import java.io.FileInputStream

/**
 * 把 UI 脚本运行时挂到聊天页：正文的 editdisplay、面板里的交互按钮与资源请求
 * 都从这里分发。没有活动脚本时保持原样，不产生额外开销。
 */
@Composable
fun UiScriptRuntime(
    scripts: List<UiScript>,
    settings: UiScriptSettings,
    conversation: Conversation,
    onSendText: (String) -> Unit,
    onAlert: (String) -> Unit,
    content: @Composable () -> Unit,
) {
    if (scripts.isEmpty()) {
        content()
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var revision by remember { mutableIntStateOf(0) }

    val nodes = remember(conversation.messageNodes) {
        conversation.messageNodes.map { node ->
            node.id.toString() to RisuLuaChatRow(
                role = if (node.currentMessage.role.name.lowercase() == "user") "user" else "char",
                data = node.currentMessage.parts
                    .filterIsInstance<UIMessagePart.Text>()
                    .joinToString("\n") { it.text },
            )
        }
    }
    val currentNodes by rememberUpdatedState(nodes)
    val currentAlert by rememberUpdatedState(onAlert)
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val host = remember(conversation.id) {
        object : UiScriptSessionHost {
            override fun chatRows(): List<RisuLuaChatRow> = currentNodes.map { it.second }

            override fun indexOf(messageId: String): Int? =
                currentNodes.indexOfFirst { it.first == messageId }.takeIf { it >= 0 }

            override fun reloadDisplay() {
                revision++
            }

            override fun alert(message: String) = currentAlert(message)

            override fun screenWidth(): Int = screenWidthDp
        }
    }

    val scriptIds = remember(scripts) { scripts.map { it.id } }
    val session = remember(scriptIds, conversation.id, settings.enableLuaTriggers) {
        UiScriptSession(
            context = context,
            conversationId = conversation.id,
            initialScripts = scripts,
            luaEnabled = settings.enableLuaTriggers,
            scope = scope,
            host = host,
        )
    }

    DisposableEffect(session) {
        onDispose { session.close() }
    }
    LaunchedEffect(session, scripts) {
        session.updateScripts(scripts)
        session.ensureStarted()
    }
    var scriptVars by remember(session) { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(session, revision) {
        scriptVars = session.variables()
    }

    val sendText by rememberUpdatedState(onSendText)
    val actionHandler = remember(session, settings.enableInteractiveHtml) {
        { action: UiHtmlAction ->
            if (!settings.enableInteractiveHtml) {
                Unit
            } else {
                if (action.type == "send") {
                    sendText(action.value)
                } else {
                    scope.launch { session.onButtonClick(action.value) }
                }
                Unit
            }
        }
    }
    val assetResolver = remember(scripts) {
        { url: String ->
            assetNameFromUrl(url)?.let { name ->
                scripts.firstNotNullOfOrNull { script ->
                    script.assetFile(context, name)?.let { file ->
                        WebResourceResponse(
                            script.asset(name)?.mimeType ?: CharxImporter.mimeTypeOf(name),
                            null,
                            FileInputStream(file),
                        )
                    }
                }
            }
        }
    }
    val transform: suspend (String, String) -> String = remember(session) {
        { messageId, text -> session.transformDisplay(messageId, text) }
    }

    CompositionLocalProvider(
        LocalUiHtmlAction provides actionHandler,
        LocalUiAssetResolver provides assetResolver,
        LocalUiScriptTransform provides transform,
        LocalUiScriptRevision provides revision,
        LocalUiScriptVariables provides scriptVars,
    ) {
        content()
    }
}
