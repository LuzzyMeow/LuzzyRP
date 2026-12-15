package me.rerere.rikkahub.data.ai

import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.db.dao.MemoryDAO
import me.rerere.rikkahub.data.model.AssistantMemoryMode

/**
 * 旧角色记忆模式一次性幂等迁移。
 *
 * 只处理 memoryModeChosen == false 的旧角色（已明确选择过 RP / NORMAL 的一律不动，
 * 即使数据库里还残留另一模式的 MemoryFile）。判据：已存 NORMAL 保留 NORMAL；
 * 否则该 assistantId 已有 MemoryFile -> NORMAL；否则 -> RP。完成后置 memoryModeChosen = true，
 * 再次运行无操作。绝不删除任何 MemoryFile。
 */
class MemoryModeMigration(
    private val settingsStore: SettingsStore,
    private val memoryDao: MemoryDAO,
) {
    suspend fun run() {
        val settings = settingsStore.awaitLoaded()
        val pending = settings.assistants.filter { !it.isBuiltIn && !it.memoryModeChosen }
        if (pending.isEmpty()) return
        val decisions = pending.associate { assistant ->
            assistant.id to decideLegacyMemoryMode(
                assistant.memoryMode,
                memoryDao.getFilesOfAssistant(assistant.id.toString()).isNotEmpty(),
            )
        }
        settingsStore.update { current ->
            current.copy(assistants = current.assistants.map { assistant ->
                val mode = decisions[assistant.id] ?: return@map assistant
                assistant.copy(memoryMode = mode, memoryModeChosen = true)
            })
        }
    }
}

/** 旧角色（memoryModeChosen == false）的迁移判据：已存 NORMAL 保留；有 MemoryFile 则 NORMAL；否则 RP。 */
internal fun decideLegacyMemoryMode(stored: AssistantMemoryMode, hasMemoryFiles: Boolean): AssistantMemoryMode =
    if (stored == AssistantMemoryMode.NORMAL || hasMemoryFiles) AssistantMemoryMode.NORMAL else AssistantMemoryMode.RP
