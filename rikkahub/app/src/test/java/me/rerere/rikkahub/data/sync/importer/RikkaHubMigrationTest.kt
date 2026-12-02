package me.rerere.rikkahub.data.sync.importer

import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.Model
import me.rerere.rikkahub.data.ai.mcp.McpCommonOptions
import me.rerere.rikkahub.data.ai.mcp.McpServerConfig
import me.rerere.rikkahub.data.ai.tools.local.LocalToolOption
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.LuzzyExtraPresets
import me.rerere.rikkahub.data.model.LuzzyRpPresets
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.PromptInjection
import me.rerere.rikkahub.data.model.Tag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class RikkaHubMigrationTest {
    @Test
    fun mergeKeepsExistingDataAndAddsImportedDataById() {
        val currentProvider = ProviderSetting.OpenAI(id = id(1), name = "existing")
        val importedProvider = ProviderSetting.OpenAI(id = id(2), name = "imported")
        val currentAssistant = Assistant(
            id = id(11),
            name = "existing",
            localTools = listOf(LocalToolOption.TimeInfo),
        )
        val importedAssistant = Assistant(
            id = id(12),
            name = "imported",
            chatModelId = id(99),
            localTools = listOf(LocalToolOption.TimeInfo),
        )
        val currentInjection = PromptInjection.ModeInjection(id = id(21), name = "existing")
        val importedInjection = PromptInjection.ModeInjection(id = id(22), name = "imported")
        val currentLorebook = Lorebook(id = id(31), name = "existing")
        val importedLorebook = Lorebook(id = id(32), name = "imported")
        val currentMcp = McpServerConfig.SseTransportServer(
            id = id(41),
            commonOptions = McpCommonOptions(name = "existing"),
            url = "https://existing.example/sse",
        )
        val importedMcp = McpServerConfig.SseTransportServer(
            id = id(42),
            commonOptions = McpCommonOptions(name = "imported"),
            url = "https://imported.example/sse",
        )
        val currentTag = Tag(id = id(51), name = "existing")
        val importedTag = Tag(id = id(52), name = "imported")

        val current = Settings(
            providers = listOf(currentProvider),
            assistants = listOf(currentAssistant),
            modeInjections = listOf(currentInjection),
            lorebooks = listOf(currentLorebook),
            mcpServers = listOf(currentMcp),
            assistantTags = listOf(currentTag),
        )
        val imported = Settings(
            providers = listOf(importedProvider),
            assistants = listOf(importedAssistant),
            modeInjections = listOf(importedInjection),
            lorebooks = listOf(importedLorebook),
            mcpServers = listOf(importedMcp),
            assistantTags = listOf(importedTag),
        )

        val (merged, result) = RikkaHubMigration.mergeSettings(current, imported)

        assertEquals(1, result.providers)
        assertEquals(1, result.assistants)
        assertEquals(1, result.modeInjections)
        assertEquals(1, result.lorebooks)
        assertEquals(1, result.mcpServers)
        assertEquals(1, result.tags)
        assertEquals("existing", merged.providers.first { it.id == currentProvider.id }.name)
        assertEquals("imported", merged.providers.first { it.id == importedProvider.id }.name)
        val existingAssistant = merged.assistants.first { it.id == currentAssistant.id }
        assertEquals("existing", existingAssistant.name)
        assertTrue(merged.assistants.any { it.id == importedAssistant.id })
        val migratedAssistant = merged.assistants.first { it.id == importedAssistant.id }
        assertNull(migratedAssistant.chatModelId)
        assertTrue(LocalToolOption.RpGrep in migratedAssistant.localTools)
        assertTrue(LocalToolOption.RpRandom in migratedAssistant.localTools)
        assertTrue(migratedAssistant.modeInjectionIds.containsAll(LuzzyRpPresets.allIds))
        assertTrue(LuzzyExtraPresets.luzzyId in migratedAssistant.modeInjectionIds)
        assertEquals(false, migratedAssistant.useGlobalMemory)
        assertTrue(merged.modeInjections.any { it.id == importedInjection.id })
        assertTrue(merged.lorebooks.any { it.id == importedLorebook.id })
        assertTrue(merged.mcpServers.any { it.id == importedMcp.id })
        assertTrue(merged.assistantTags.any { it.id == importedTag.id })
    }

    @Test
    fun conflictingLorebookIdIsRemappedAndAssistantFollowsTheCopy() {
        val sharedLorebookId = id(60)
        val current = Settings(
            lorebooks = listOf(Lorebook(id = sharedLorebookId, name = "LuzzyRP world book")),
        )
        val imported = Settings(
            lorebooks = listOf(Lorebook(id = sharedLorebookId, name = "RikkaHub world book")),
            assistants = listOf(
                Assistant(
                    id = id(61),
                    name = "RikkaHub character",
                    lorebookIds = setOf(sharedLorebookId),
                )
            ),
        )

        val plan = LuzzyConfigMigration.buildMergePlan(current, imported, LocalImportSource.RIKKAHUB)
        val importedAssistant = plan.settings.assistants.first { it.id == id(61) }
        val remapped = plan.lorebookIdMap.getValue(sharedLorebookId)

        assertEquals(2, plan.settings.lorebooks.size)
        assertEquals(setOf(remapped), importedAssistant.lorebookIds)
        assertEquals(
            "LuzzyRP world book",
            plan.settings.lorebooks.first { it.id == sharedLorebookId }.name,
        )
        assertEquals(
            "RikkaHub world book",
            plan.settings.lorebooks.first { it.id == remapped }.name,
        )
    }

    @Test
    fun identicalLorebookIsNotDuplicated() {
        val lorebook = Lorebook(id = id(70), name = "shared")
        val current = Settings(lorebooks = listOf(lorebook))
        val imported = Settings(
            lorebooks = listOf(lorebook),
            assistants = listOf(Assistant(id = id(71), lorebookIds = setOf(lorebook.id))),
        )

        val plan = LuzzyConfigMigration.buildMergePlan(current, imported, LocalImportSource.RIKKAHUB)

        assertEquals(1, plan.settings.lorebooks.size)
        assertTrue(plan.lorebookIdMap.isEmpty())
        assertEquals(
            setOf(lorebook.id),
            plan.settings.assistants.first { it.id == id(71) }.lorebookIds,
        )
    }

    @Test
    fun importedAssistantUsesRpDefaultsAndKeepsOnlyItsOwnWorldBookBinding() {
        val quickMessageId = id(91)
        val lorebook = Lorebook(id = id(92), name = "imported only")
        val imported = Settings(
            lorebooks = listOf(lorebook),
            assistants = listOf(
                Assistant(
                    id = id(90),
                    lorebookIds = setOf(lorebook.id),
                    localTools = listOf(LocalToolOption.TimeInfo),
                    quickMessageIds = setOf(quickMessageId),
                    enabledSkills = setOf("imported-skill"),
                )
            ),
        )

        val plan = LuzzyConfigMigration.buildMergePlan(
            current = Settings(),
            imported = imported,
            source = LocalImportSource.RIKKAHUB,
        )
        val assistant = plan.settings.assistants.single()

        assertEquals(setOf(lorebook.id), assistant.lorebookIds)
        assertTrue(assistant.quickMessageIds.isEmpty())
        assertTrue(assistant.enabledSkills.isEmpty())
        assertTrue(LocalToolOption.RpGrep in assistant.localTools)
        assertTrue(LocalToolOption.RpRandom in assistant.localTools)
        assertTrue(assistant.modeInjectionIds.containsAll(LuzzyRpPresets.allIds))
    }

    @Test
    fun importedModelsFillAnExistingProviderWithoutReplacingItsSettings() {
        val providerId = id(80)
        val current = Settings(
            providers = listOf(
                ProviderSetting.OpenAI(
                    id = providerId,
                    name = "Existing",
                    apiKey = "keep-key",
                    baseUrl = "https://api.example.com/v1",
                )
            ),
        )
        val imported = Settings(
            providers = listOf(
                ProviderSetting.OpenAI(
                    id = providerId,
                    name = "Imported",
                    apiKey = "other-key",
                    baseUrl = "https://api.example.com/v1/",
                    models = listOf(Model(modelId = "model-a", displayName = "Model A")),
                )
            ),
        )

        val plan = LuzzyConfigMigration.buildMergePlan(current, imported, LocalImportSource.RIKKAHUB)
        val provider = plan.settings.providers.single() as ProviderSetting.OpenAI

        assertEquals("Existing", provider.name)
        assertEquals("keep-key", provider.apiKey)
        assertEquals(listOf("model-a"), provider.models.map { it.modelId })
    }

    @Test
    fun importedProviderWithSameEndpointDoesNotCreateADuplicateEntry() {
        val current = Settings(
            providers = listOf(
                ProviderSetting.OpenAI(
                    id = id(81),
                    name = "Existing",
                    baseUrl = "https://api.example.com/v1",
                )
            ),
        )
        val imported = Settings(
            providers = listOf(
                ProviderSetting.OpenAI(
                    id = id(82),
                    name = "Existing",
                    baseUrl = "https://api.example.com/v1/",
                    models = listOf(Model(modelId = "model-b", displayName = "Model B")),
                )
            ),
        )

        val plan = LuzzyConfigMigration.buildMergePlan(current, imported, LocalImportSource.RIKKAHUB)
        val provider = plan.settings.providers.single()

        assertEquals("Existing", provider.name)
        assertEquals(listOf("model-b"), provider.models.map { it.modelId })
    }
}

private fun id(value: Int): Uuid =
    Uuid.parse("00000000-0000-4000-8000-%012d".format(value))
