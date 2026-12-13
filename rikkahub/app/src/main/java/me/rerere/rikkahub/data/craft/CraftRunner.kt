package me.rerere.rikkahub.data.craft

import me.rerere.rikkahub.data.repository.WorkspaceRepository
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import java.util.UUID

data class CraftCommandSpec(
    val id: String,
    val params: JsonElement = JsonNull,
)

data class CraftRunResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val durationMillis: Long,
    val outputs: List<String> = emptyList(),
    val truncated: Boolean = false,
    val outputPath: String? = null,
)

private const val MAX_STDOUT_BYTES = 24 * 1024
private const val MAX_STDERR_BYTES = 4 * 1024
private val READ_SUBCOMMANDS = setOf(
    "run", "script", "commands", "tools", "info", "text", "inspect", "cat",
    "probe", "render", "eval", "convert",
)
private val FORBIDDEN_SUBCOMMANDS = setOf("mcp", "serve", "ui", "app", "send", "bridge")

class CraftRunner(private val workspaceRepository: WorkspaceRepository) {

    suspend fun runScript(
        workspaceId: String,
        app: CraftApp,
        commands: List<CraftCommandSpec>,
        openPath: String?,
        savePath: String?,
        exportPath: String?,
        exportParams: JsonElement?,
        printRange: String?,
        timeoutSeconds: Int,
        pdfDocCommands: Set<String> = emptySet(),
    ): CraftRunResult {
        openPath?.let { validateCraftPath(app, "open", it) }
        savePath?.let { validateCraftPath(app, "save", it) }
        exportPath?.let { validateCraftPath(app, "export", it) }
        validateCraftRequestPaths(commands, openPath, savePath, exportPath, exportParams)
        val built = buildCraftScript(app, commands, openPath, savePath, exportPath, exportParams, pdfDocCommands)
        val runId = UUID.randomUUID().toString()
        val absoluteDir = "/workspace/.craft/$runId"
        val scriptPath = "$absoluteDir/${built?.fileName ?: "commands.json"}"
        val invocations = buildCraftInvocations(
            app = app,
            scriptPath = scriptPath.takeIf { built != null },
            openPath = openPath,
            savePath = savePath,
            exportPath = exportPath,
            exportParams = exportParams,
            printRange = printRange,
            commands = commands,
        )
        val started = System.currentTimeMillis()
        return try {
            if (built != null) {
                workspaceRepository.writeAbsoluteText(
                    id = workspaceId,
                    path = scriptPath,
                    text = built.script,
                    overwrite = true,
                )
            }
            val stdout = StringBuilder()
            val stderr = StringBuilder()
            var exitCode = 0
            invocations.forEach { args ->
                if (exitCode != 0) return@forEach
                val result = workspaceRepository.executeCommand(
                    id = workspaceId,
                    command = args.joinToString(" ") { it.shellQuote() },
                    timeoutMillis = timeoutSeconds.coerceIn(30, 900) * 1000L,
                )
                exitCode = result.exitCode
                if (stdout.isNotEmpty() && result.stdout.isNotEmpty()) stdout.append('\n')
                stdout.append(result.stdout)
                if (stderr.isNotEmpty() && result.stderr.isNotEmpty()) stderr.append('\n')
                stderr.append(result.stderr)
            }
            finishResult(
                workspaceId,
                exitCode,
                stdout.toString(),
                stderr.toString(),
                started,
                listOfNotNull(savePath, exportPath).distinct(),
            )
        } finally {
            if (built != null) {
                runCatching {
                    workspaceRepository.executeCommand(
                        id = workspaceId,
                        command = "rm -rf ${absoluteDir.shellQuote()}",
                        timeoutMillis = 15_000,
                    )
                }
            }
        }
    }

    suspend fun runRead(
        workspaceId: String,
        app: CraftApp,
        args: List<String>,
        timeoutSeconds: Int,
    ): CraftRunResult {
        require(args.any { it in READ_SUBCOMMANDS }) { "Craft 只读子命令不在白名单内" }
        require(args.none { it in FORBIDDEN_SUBCOMMANDS }) { "Craft 禁止执行 $FORBIDDEN_SUBCOMMANDS 子命令" }
        val started = System.currentTimeMillis()
        val result = workspaceRepository.executeCommand(
            id = workspaceId,
            command = (listOf(cliPath(app)) + args).joinToString(" ") { it.shellQuote() },
            timeoutMillis = timeoutSeconds.coerceIn(30, 900) * 1000L,
        )
        return finishResult(workspaceId, result.exitCode, result.stdout, result.stderr, started, emptyList())
    }

    suspend fun commandCatalog(workspaceId: String, app: CraftApp): String {
        val result = workspaceRepository.executeCommand(
            id = workspaceId,
            command = (listOf(cliPath(app)) + catalogArgs(app)).joinToString(" ") { it.shellQuote() },
            timeoutMillis = 120_000,
        )
        check(result.exitCode == 0) {
            "读取 ${app.name} 命令表失败: ${result.stderr.ifBlank { result.stdout }.take(300)}"
        }
        return result.stdout
    }

    suspend fun runArgv(
        workspaceId: String,
        app: CraftApp,
        args: List<String>,
        timeoutSeconds: Int,
    ): CraftRunResult = runRead(workspaceId, app, args, timeoutSeconds)

    fun cliPath(app: CraftApp): String = "/craft/${app.id}/${app.version}/${app.archiveEntry}"

    private fun catalogArgs(app: CraftApp): List<String> = when (app.adapter) {
        CraftAdapter.Pdf -> listOf("tools")
        CraftAdapter.Deck -> listOf("commands")
        else -> listOf("commands", "--json")
    }

    private suspend fun finishResult(
        workspaceId: String,
        exitCode: Int,
        stdout: String,
        stderr: String,
        started: Long,
        outputs: List<String>,
    ): CraftRunResult {
        val truncated = stdout.toByteArray().size > MAX_STDOUT_BYTES || stderr.toByteArray().size > MAX_STDERR_BYTES
        var outputPath: String? = null
        if (truncated) {
            outputPath = "/tool_outputs/craft-${UUID.randomUUID()}.txt"
            val full = buildString {
                append("stdout:\n")
                append(stdout)
                if (stdout.isNotEmpty() && stderr.isNotEmpty()) append("\n\n")
                append("stderr:\n")
                append(stderr)
            }
            workspaceRepository.writeAbsoluteText(workspaceId, outputPath, full, overwrite = true)
        }
        return CraftRunResult(
            exitCode = exitCode,
            stdout = truncateUtf8(stdout, MAX_STDOUT_BYTES),
            stderr = truncateUtf8(stderr, MAX_STDERR_BYTES),
            durationMillis = System.currentTimeMillis() - started,
            outputs = outputs,
            truncated = truncated,
            outputPath = outputPath,
        )
    }
}

internal fun truncateUtf8(text: String, maxBytes: Int): String {
    val bytes = text.toByteArray()
    if (bytes.size <= maxBytes) return text
    var end = maxBytes
    if (end < bytes.size && (bytes[end].toInt() and 0xC0) == 0x80) {
        while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) end--
    }
    return String(bytes, 0, end, Charsets.UTF_8)
}
