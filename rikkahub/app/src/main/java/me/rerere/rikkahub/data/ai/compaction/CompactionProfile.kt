package me.rerere.rikkahub.data.ai.compaction

import me.rerere.rikkahub.data.model.AssistantMemoryMode

enum class CompactionProfile {
    NORMAL,
    ROLEPLAY,
}

object CompactionProfiles {
    fun of(memoryMode: AssistantMemoryMode): CompactionProfile = when (memoryMode) {
        AssistantMemoryMode.RP -> CompactionProfile.ROLEPLAY
        AssistantMemoryMode.NORMAL -> CompactionProfile.NORMAL
    }

    /** RP 记忆模式完全走 RP-Hub 的逐轮摘要上下文, 不叠加 RTK/Weave 压缩 */
    fun weaveEnabled(memoryMode: AssistantMemoryMode): Boolean =
        memoryMode == AssistantMemoryMode.NORMAL
}
