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
    const val SYSTEM_PROMPT_ASSET = "default_assistant/system_prompt.txt"
    const val BACKGROUND_OPACITY = 0.35f

    @Volatile
    var avatarUrl: String = ""

    @Volatile
    var backgroundUrl: String = ""

    @Volatile
    var systemPrompt: String = ""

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
        systemPrompt = systemPrompt,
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
        enableWebSearch = true,
        toolCallStrategy = ToolChoiceMode.AUTO,
        localTools = ALL_LOCAL_TOOL_OPTIONS + CRAFT_TOOL_OPTIONS,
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
        return assistant.copy(
            name = NAME,
            avatar = avatarUrl.takeIf { it.isNotBlank() }?.let { Avatar.Image(it) } ?: assistant.avatar,
            useAssistantAvatar = true,
            systemPrompt = systemPrompt.takeIf { it.isNotBlank() } ?: assistant.systemPrompt,
            allowConversationSystemPrompt = true,
            enableMemory = true,
            memoryMode = AssistantMemoryMode.NORMAL,
            autoConsolidateMemory = true,
            enableRecentChatsReference = true,
            enableTimeReminder = true,
            enableWebSearch = true,
            timeReminderIntervalMinutes = assistant.timeReminderIntervalMinutes.coerceAtLeast(1),
            toolCallStrategy = ToolChoiceMode.AUTO,
            localTools = if (phoneUseSupported) {
                (ALL_LOCAL_TOOL_OPTIONS + CRAFT_TOOL_OPTIONS + assistant.localTools).distinct()
            } else {
                (ALL_LOCAL_TOOL_OPTIONS + CRAFT_TOOL_OPTIONS + assistant.localTools)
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
