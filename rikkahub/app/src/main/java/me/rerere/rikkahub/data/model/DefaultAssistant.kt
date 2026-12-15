package me.rerere.rikkahub.data.model

import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.provider.ToolChoiceMode
import me.rerere.rikkahub.data.ai.tools.local.LocalToolOption
import me.rerere.rikkahub.data.ai.tools.local.ALL_LOCAL_TOOL_OPTIONS
import me.rerere.rikkahub.data.ai.tools.local.CRAFT_TOOL_OPTIONS
import kotlin.uuid.Uuid

object DefaultAssistant {
    val id: Uuid = Uuid.parse("0950e2dc-9bd5-4801-afa3-aa887aa36b4e")
    @Volatile
    var workspaceId: String = "0950e2dc-9bd5-4801-afa3-aa887aa36b50"
    const val NAME = "鹿溪（默认助手）"
    const val WORKSPACE_NAME = "鹿溪的工作区"
    const val AVATAR_ASSET = "default_assistant/avatar.jpg"
    const val BACKGROUND_ASSET = "default_assistant/background.jpg"
    const val BACKGROUND_OPACITY = 0.35f

    @Volatile
    var avatarUrl: String = ""

    @Volatile
    var backgroundUrl: String = ""

    @Volatile
    var systemPrompt: String = ""

    private const val LEGACY_SYSTEM_PROMPT_SHA256 = "2CDE5C5B11E7641422FEF7E69697D92E303DDE8A812409B3AC9834E96759FBCB"

    @Volatile
    var builtinSkillNames: Set<String> = emptySet()

    @Volatile
    var assetsReady: Boolean = false


    fun defaults(): Assistant = Assistant(
        id = id,
        name = NAME,
        avatar = avatarUrl.takeIf { it.isNotBlank() }?.let { Avatar.Image(it) } ?: Avatar.Dummy,
        useAssistantAvatar = true,
        chatModelId = null,
        systemPrompt = "",
        reasoningLevel = ReasoningLevel.AUTO,
        streamOutput = true,
        temperature = null,
        topP = null,
        contextMessageLimit = 0,
        maxTokens = null,
        enableMemory = true,
        memoryMode = AssistantMemoryMode.NORMAL,
        autoConsolidateMemory = true,
        enableRecentChatsReference = true,
        enableTimeReminder = true,
        timeReminderIntervalMinutes = 1,
        enableWebSearch = true,
        toolCallStrategy = ToolChoiceMode.AUTO,
        localTools = ALL_LOCAL_TOOL_OPTIONS + CRAFT_TOOL_OPTIONS + LocalToolOption.BilibiliVideo,
        modeInjectionIds = emptySet(),
        lorebookIds = emptySet(),
        useGradientBackground = false,
        useAvatarAsBackground = false,
        workspaceId = Uuid.parse(workspaceId),
        background = backgroundUrl.takeIf { it.isNotBlank() },
        backgroundOpacity = BACKGROUND_OPACITY,
        allowConversationSystemPrompt = true,
        isBuiltIn = true,
    )

    fun applyFixed(
        assistant: Assistant,
        embeddingModelId: Uuid?,
        phoneUseSupported: Boolean = true,
    ): Assistant {
        val embedding = when {
            assistant.memoryEmbeddingModelId != null -> assistant.memoryEmbeddingModelId
            !assistant.defaultEmbeddingPicked -> embeddingModelId
            else -> null
        }
        val newSkills = builtinSkillNames - assistant.builtInSkillsSeen
        val fixedTools = if (assistant.id == id) listOf(LocalToolOption.BilibiliVideo) else emptyList()
        return assistant.copy(
            name = NAME,
            avatar = avatarUrl.takeIf { it.isNotBlank() }?.let { Avatar.Image(it) } ?: assistant.avatar,
            useAssistantAvatar = true,
            systemPrompt = assistant.systemPrompt.takeUnless { legacyPromptSha256(it) == LEGACY_SYSTEM_PROMPT_SHA256 }.orEmpty(),
            allowConversationSystemPrompt = true,
            enableMemory = true,
            memoryMode = AssistantMemoryMode.NORMAL,
            autoConsolidateMemory = true,
            enableRecentChatsReference = true,
            enableTimeReminder = true,
            enableWebSearch = true,
            timeReminderIntervalMinutes = 1,
            toolCallStrategy = ToolChoiceMode.AUTO,
            localTools = if (phoneUseSupported) {
                (ALL_LOCAL_TOOL_OPTIONS + CRAFT_TOOL_OPTIONS + assistant.localTools + fixedTools).distinct()
            } else {
                (ALL_LOCAL_TOOL_OPTIONS + CRAFT_TOOL_OPTIONS + assistant.localTools + fixedTools)
                    .filterNot { it == LocalToolOption.PhoneUse }
                    .distinct()
            },
            modeInjectionIds = emptySet(),
            lorebookIds = emptySet(),
            workspaceId = Uuid.parse(workspaceId),
            background = backgroundUrl.takeIf { it.isNotBlank() } ?: assistant.background,
            backgroundOpacity = BACKGROUND_OPACITY,
            useGradientBackground = false,
            useAvatarAsBackground = false,
            memoryEmbeddingModelId = embedding,
            defaultEmbeddingPicked = assistant.defaultEmbeddingPicked || embedding != null,
            enabledSkills = assistant.enabledSkills + newSkills,
            builtInSkillsSeen = assistant.builtInSkillsSeen + builtinSkillNames,
            isBuiltIn = true,
        )
    }
}
    private fun legacyPromptSha256(value: String): String = java.security.MessageDigest
        .getInstance("SHA-256")
        .digest(value.replace("\r\n", "\n").toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02X".format(it) }
