package me.rerere.rikkahub.data.ai.tools

import android.content.Context
import android.util.Log
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.BuiltInTools
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.mcp.McpManager
import me.rerere.rikkahub.data.ai.compaction.CompactionArchive
import me.rerere.rikkahub.data.ai.compaction.CompactionProfiles
import me.rerere.rikkahub.data.ai.rtk.RtkConfig
import me.rerere.rikkahub.data.ai.rtk.RtkStatsStore
import me.rerere.rikkahub.data.ai.rtk.RtkToolAdapter
import me.rerere.rikkahub.data.ai.tools.local.LocalTools
import me.rerere.rikkahub.data.ai.tools.craft.CraftTools
import me.rerere.rikkahub.data.ai.tools.local.craftAppId
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.files.FileFolders
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.effectiveLocalTools
import me.rerere.rikkahub.data.model.AssistantMemoryMode
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.data.repository.memoryId
import me.rerere.rikkahub.data.skills.SkillManager
import me.rerere.rikkahub.service.BackgroundShellManager
import me.rerere.workspace.WorkspaceShellStatus
import me.rerere.rikkahub.data.craft.CraftApp
import me.rerere.rikkahub.data.craft.CraftCatalog
import me.rerere.rikkahub.data.craft.CraftRunner
import me.rerere.rikkahub.data.craft.CraftStore
import java.io.File
import kotlin.uuid.Uuid

private const val TAG = "ChatToolFactory"
private const val MAX_TOOL_OUTPUT_CHARS = 32 * 1024
private const val TOOL_OUTPUT_PREVIEW_CHARS = 4 * 1024

internal fun availableCraftAppIds(
    options: List<me.rerere.rikkahub.data.ai.tools.local.LocalToolOption>,
    apps: List<CraftApp>,
    isInstalled: (String) -> Boolean,
): List<String> {
    val availableIds = apps.filterNot { it.experimental }.mapTo(hashSetOf()) { it.id }
    return options.mapNotNull { it.craftAppId() }
        .filter { it in availableIds && isInstalled(it) }
        .distinct()
}

// 搜索和 B站结果的列表 UI、引用与 JSON 消费都依赖完整结构，不参与文本截断
private val TOOLS_WITHOUT_OUTPUT_TRUNCATION = setOf("search_web", "bilibili_video")

internal fun shouldUseExternalWebSearch(assistant: Assistant, model: Model): Boolean {
    return assistant.enableWebSearch && BuiltInTools.Search !in model.tools
}

class InvalidMcpServerNamesException(val names: List<String>) :
    IllegalStateException("Invalid MCP server names: ${names.joinToString(", ")}")

/** Creates the complete tool set for one generation run, including approval resumption. */
class ChatToolFactory(
    private val context: Context,
    private val conversationRepository: ConversationRepository,
    private val localTools: LocalTools,
    private val mcpManager: McpManager,
    private val skillManager: SkillManager,
    private val workspaceRepository: WorkspaceRepository,
    private val backgroundShellManager: BackgroundShellManager,
    private val memoryRepository: MemoryRepository,
    private val rtkStats: RtkStatsStore,
    private val craftStore: CraftStore,
    private val craftRunner: CraftRunner,
    private val craftCatalog: CraftCatalog,
    private val agentWorkStore: AgentWorkStore,
) {
    private val rtkSpillDir = File(context.filesDir, FileFolders.TOOL_OUTPUTS).apply { mkdirs() }
    private val compactionArchive = CompactionArchive(File(context.filesDir, "compaction"))

    suspend fun createTools(
        settings: Settings,
        assistant: Assistant,
        model: Model,
        conversationId: Uuid,
        workspaceCwd: String? = null,
    ): List<Tool> {
        val workspaceTools =
            createWorkspaceToolsIfReady(assistant.workspaceId?.toString(), workspaceCwd, conversationId)
        val weaveEnabled = CompactionProfiles.weaveEnabled(assistant.memoryMode)
        val tools = buildList {
            addAll(createAgentWorkTools(agentWorkStore, conversationId.toString()))
            add(createShowImageTool(workspaceRepository, assistant.workspaceId?.toString()))
            add(createPresentFileTool(workspaceRepository, assistant.workspaceId?.toString()))
            if (shouldUseExternalWebSearch(assistant, model)) {
                addAll(createSearchTools(settings))
            }
            addAll(
                localTools.getTools(
                    assistant.effectiveLocalTools,
                    userName = settings.displaySetting.userNickname,
                    characterName = assistant.name,
                    rpGrepResultCount = assistant.rpGrepResultCount,
                )
            )
            if (assistant.enableRecentChatsReference) {
                addAll(createConversationTools(conversationRepository, assistant.id))
            }
            if (assistant.memoryMode == AssistantMemoryMode.NORMAL && assistant.enableMemory) {
                addAll(buildMemoryTools(memoryRepository, assistant.memoryId))
            }
            addAll(workspaceTools)
            if (weaveEnabled) {
                addAll(createHistoryToolsIfNeeded(conversationId, conversationRepository, compactionArchive))
            }
            if (assistant.enabledSkills.isNotEmpty()) {
                addAll(
                    createSkillTools(
                        enabledSkills = assistant.enabledSkills,
                        allSkills = skillManager.listSkills(),
                    )
                )
            }
            addAll(createCraftToolsIfAvailable(assistant))

            val mcpTools = mcpManager.getAllAvailableTools(assistant)
            val invalidNames = mcpTools
                .map { it.second }
                .distinct()
                .filter { name -> name.isEmpty() || !name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' } }
            if (invalidNames.isNotEmpty()) {
                throw InvalidMcpServerNamesException(invalidNames)
            }
            mcpTools.forEach { (serverId, serverName, tool) ->
                add(
                    Tool(
                        name = "mcp__${serverName}__${tool.name}",
                        description = tool.description ?: "",
                        parameters = { tool.inputSchema },
                        needsApproval = { tool.needsApproval },
                        execute = { mcpManager.callTool(serverId, tool.name, it.jsonObject) },
                    )
                )
            }
        }
        // 过长的输出存成文件让模型用 shell 按需读取；没有 shell 时模型读不到文件，只能原样返回。
        // 文件放在本机, 只有本地 Rootfs 挂载了 /tool_outputs, 远程工作区同样读不到
        val canReadToolOutputs = workspaceTools.isNotEmpty() &&
            assistant.workspaceId?.let { workspaceRepository.getById(it.toString()) }?.capabilities()?.rootfs == true
        val spillDir = if (weaveEnabled && canReadToolOutputs) rtkSpillDir else null
        val withRtk = if (weaveEnabled) {
            tools.map { tool -> withRtkCompression(tool, conversationId.toString(), spillDir) }
        } else {
            tools
        }
        return if (weaveEnabled && canReadToolOutputs) withRtk.map(::withOutputTruncation) else withRtk
    }

    private fun withRtkCompression(tool: Tool, conversationId: String, spillDir: File?): Tool {
        val execute = tool.execute
        return tool.copy(execute = { args ->
            val output = execute(args)
            runCatching {
                val command = runCatching {
                    args.jsonObject["command"]?.jsonPrimitive?.content
                }.getOrNull()
                val result = RtkToolAdapter.compress(tool.name, output, spillDir, RtkConfig(), command)
                result.report?.let { report ->
                    rtkStats.record(
                        tool = tool.name,
                        beforeBytes = report.beforeBytes,
                        afterBytes = report.afterBytes,
                        savedTokens = result.savedTokens,
                        conversationId = conversationId,
                    )
                }
                result.parts
            }.getOrDefault(output)
        })
    }

    private fun withOutputTruncation(tool: Tool): Tool {
        if (tool.name in TOOLS_WITHOUT_OUTPUT_TRUNCATION) return tool
        val execute = tool.execute
        return tool.copy(execute = { truncateOutput(execute(it)) })
    }

    private fun truncateOutput(output: List<UIMessagePart>): List<UIMessagePart> {
        val textParts = output.filterIsInstance<UIMessagePart.Text>()
        val totalChars = textParts.sumOf { it.text.length }
        if (totalChars <= MAX_TOOL_OUTPUT_CHARS) return output

        val fileName = "${Uuid.random()}.txt"
        Log.i(TAG, "truncateOutput: saving $totalChars chars to $fileName")
        val fullText = textParts.joinToString("\n") { it.text }
        val outputDir = File(context.filesDir, FileFolders.TOOL_OUTPUTS).apply { mkdirs() }
        File(outputDir, fileName).writeText(fullText)

        return listOf(
            UIMessagePart.Text(
                buildString {
                    appendLine("[Tool output truncated: $totalChars characters total]")
                    appendLine("Full output saved to: /tool_outputs/$fileName")
                    appendLine("Use shell to read: `cat /tool_outputs/$fileName`")
                    appendLine("Use shell to search: `grep \"pattern\" /tool_outputs/$fileName`")
                    appendLine()
                    append(fullText.take(TOOL_OUTPUT_PREVIEW_CHARS))
                    appendLine()
                    appendLine(
                        "… [omitted ${totalChars - TOOL_OUTPUT_PREVIEW_CHARS * 2} characters] …"
                    )
                    append(fullText.takeLast(TOOL_OUTPUT_PREVIEW_CHARS))
                }
            )
        ) + output.filter { it !is UIMessagePart.Text }
    }

    private suspend fun createWorkspaceToolsIfReady(
        workspaceId: String?,
        cwd: String?,
        conversationId: Uuid,
    ): List<Tool> {
        if (workspaceId.isNullOrBlank()) return emptyList()
        val workspace = workspaceRepository.getById(workspaceId) ?: return emptyList()
        if (workspace.shellStatus != WorkspaceShellStatus.READY.name) {
            Log.d(
                TAG,
                "createWorkspaceToolsIfReady: skip workspace tools, workspace=$workspaceId, status=${workspace.shellStatus}"
            )
            return emptyList()
        }
        return createWorkspaceTools(workspaceId, workspaceRepository, cwd, conversationId, backgroundShellManager)
    }

    /**
     * Craft 工具在“助手启用了对应 app + 该 app 已安装”时加入。
     * 工作区在每次调用时再解析, 因此尚未安装 Rootfs 时工具仍然可见, 调用会返回可操作的错误。
     */
    private suspend fun createCraftToolsIfAvailable(assistant: Assistant): List<Tool> {
        val installed = availableCraftAppIds(
            options = assistant.localTools,
            apps = craftStore.manifest.value.apps,
            isInstalled = craftStore.state.value::isInstalled,
        )
        if (installed.isEmpty()) return emptyList()
        return CraftTools(
            store = craftStore,
            runner = craftRunner,
            catalog = craftCatalog,
            workspaceRepository = workspaceRepository,
            preferredWorkspaceId = assistant.workspaceId?.toString(),
            enabledAppIds = installed,
        ).build()
    }
}
