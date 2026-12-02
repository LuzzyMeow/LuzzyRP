package me.rerere.rikkahub.data.sync.importer

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RpHubSnapshotReaderTest {
    private val json = Json

    @Test
    fun readsCharactersWorldBookChatsAndMemories() {
        val root = json.parseToJsonElement(SNAPSHOT)

        assertTrue(RpHubSnapshotReader.matches(root))
        val snapshot = RpHubSnapshotReader.read(root)

        assertEquals(1, snapshot.characters.size)
        val character = snapshot.characters.single()
        assertEquals("Milian", character.name)
        assertEquals("character-uuid", character.sourceId)
        assertEquals(2, character.worldInfo.size)
        assertTrue(character.worldInfo.any { it.constant && it.enabled })
        assertEquals(2, character.worldInfo.first().order)
        assertEquals(1, character.chats.size)
        val chat = character.chats.single()
        assertEquals("main", chat.branchId)
        assertEquals(2, chat.messages.size)
        assertEquals("assistant", chat.messages.first().role)
        assertEquals(1, chat.memories.size)
        assertEquals(3, chat.memories.single().turnStart)
        assertEquals(4, chat.memories.single().turnEnd)
        assertNotNull(chat.memories.single().embeddingQ)
        assertEquals(1, snapshot.providers.size)
        assertEquals("https://api.example.com/v1", snapshot.providers.single().apiUrl)
        assertEquals("rp-hub", snapshot.providers.single().apiKey)
        assertTrue(snapshot.memorySettings?.enhanced == true)
    }

    @Test
    fun rejectsUnrelatedJson() {
        val root = json.parseToJsonElement("""{"hello":"world"}""")
        assertFalse(RpHubSnapshotReader.matches(root))
    }

    @Test
    fun repeatedMergeIsIdempotentAndBindsOnlyTheOwnWorldBook() = kotlinx.coroutines.runBlocking {
        val snapshot = RpHubSnapshotReader.read(json.parseToJsonElement(SNAPSHOT))
        val existingAssistant = me.rerere.rikkahub.data.model.Assistant(
            id = kotlin.uuid.Uuid.random(),
            name = "RikkaHub character",
            lorebookIds = setOf(kotlin.uuid.Uuid.random()),
        )
        val existingLorebook = me.rerere.rikkahub.data.model.Lorebook(
            id = kotlin.uuid.Uuid.random(),
            name = "RikkaHub world book",
        )
        val current = me.rerere.rikkahub.data.datastore.Settings(
            assistants = listOf(existingAssistant),
            lorebooks = listOf(existingLorebook),
        )

        val once = RpHubSnapshotMigration.mergeInto(current, snapshot)
        val twice = RpHubSnapshotMigration.mergeInto(once, snapshot)

        assertEquals(2, once.assistants.size)
        assertEquals(2, twice.assistants.size)
        assertEquals(2, once.lorebooks.size)
        assertEquals(2, twice.lorebooks.size)

        val imported = once.assistants.first { it.id != existingAssistant.id }
        assertEquals(1, imported.lorebookIds.size)
        assertEquals(imported.lorebookIds.single(), once.lorebooks.first { it.id != existingLorebook.id }.id)
        assertTrue(once.lorebooks.first { it.id != existingLorebook.id }.enabled)
        assertTrue(me.rerere.rikkahub.data.ai.tools.local.LocalToolOption.RpGrep in imported.localTools)
        assertTrue(me.rerere.rikkahub.data.ai.tools.local.LocalToolOption.RpRandom in imported.localTools)
        assertTrue(imported.modeInjectionIds.containsAll(me.rerere.rikkahub.data.model.LuzzyRpPresets.allIds))
        assertTrue(imported.quickMessageIds.isEmpty())
        assertTrue(imported.enabledSkills.isEmpty())

        val untouched = twice.assistants.first { it.id == existingAssistant.id }
        assertEquals(existingAssistant.lorebookIds, untouched.lorebookIds)
    }

    @Test
    fun repeatedMergeRefreshesWorldBookContent() = kotlinx.coroutines.runBlocking {
        val first = RpHubSnapshotReader.read(json.parseToJsonElement(SNAPSHOT))
        val current = RpHubSnapshotMigration.mergeInto(
            me.rerere.rikkahub.data.datastore.Settings(),
            first,
        )
        val imported = current.assistants.first { it.name == "Milian" }
        val lorebookId = imported.lorebookIds.single()
        assertEquals(2, current.lorebooks.single { it.id == lorebookId }.entries.size)

        val updatedJson = SNAPSHOT.replace("\"content\": \"world\"", "\"content\": \"world v2\"")
        val second = RpHubSnapshotReader.read(json.parseToJsonElement(updatedJson))
        val merged = RpHubSnapshotMigration.mergeInto(current, second)

        assertEquals(1, merged.assistants.size)
        assertEquals(1, merged.lorebooks.size)
        val lorebook = merged.lorebooks.single()
        assertEquals(lorebookId, lorebook.id)
        assertTrue(lorebook.entries.any { it.content == "world v2" })
        assertEquals(
            setOf(lorebookId),
            merged.assistants.first { it.id == imported.id }.lorebookIds,
        )
    }

    @Test
    fun snapshotProvidersDoNotOverwriteLiveProviders() = kotlinx.coroutines.runBlocking {
        val snapshot = RpHubSnapshotReader.read(json.parseToJsonElement(SNAPSHOT))
        val existing = me.rerere.ai.provider.ProviderSetting.OpenAI(
            name = "Live provider",
            baseUrl = "https://api.anthropic.com/v1",
            apiKey = "live-key",
        )
        val current = me.rerere.rikkahub.data.datastore.Settings(providers = listOf(existing))

        val merged = RpHubSnapshotMigration.mergeInto(current, snapshot)

        assertEquals(current.providers, merged.providers)
    }

    @Test
    fun userProfileIsMigrated() = kotlinx.coroutines.runBlocking {
        val snapshot = RpHubSnapshotReader.read(json.parseToJsonElement(SNAPSHOT))
        val merged = RpHubSnapshotMigration.mergeInto(me.rerere.rikkahub.data.datastore.Settings(), snapshot)

        assertEquals("Luzzy", merged.displaySetting.userNickname)
        assertEquals("user", merged.displaySetting.userDescription)
        assertEquals("p", merged.displaySetting.userPreferences)
        assertEquals(
            me.rerere.rikkahub.data.model.NarrativePerspective.SECOND_PERSON,
            merged.displaySetting.userNarrativePerspective,
        )
    }

    private companion object {
        val SNAPSHOT = """
            {
              "format": "luzzyrp-snapshot",
              "version": 1,
              "exportedAt": 1,
              "user": {"name": "Luzzy", "description": "user", "preferences": "p", "avatar": "", "person": "second"},
              "settings": {},
              "memorySettings": {"enabled": true, "mode": "enhanced", "summaryKeepFloors": 20, "classicConcurrency": 5},
              "providers": [{"id": "custom", "name": "自定义", "apiUrl": "https://api.example.com/v1", "apiKey": "rp-hub", "icon": ""}],
              "globalWorldInfo": [],
              "characters": [{
                "uuid": "character-uuid",
                "name": "Milian",
                "description": "desc",
                "personality": "persona",
                "firstMessage": "hello",
                "creatorNotes": "notes",
                "avatar": "",
                "createdAt": 1000,
                "worldInfo": [
                  {"comment": "세계관", "content": "world", "enabled": true, "keys": ["세계"], "useRegex": false, "constant": false, "order": 2, "depth": 4, "scanDepth": 4},
                  {"comment": "어머니 필모그래피", "content": "mother", "enabled": true, "keys": [], "useRegex": false, "constant": true, "order": 1, "depth": 4, "scanDepth": null}
                ],
                "chats": [{
                  "branchId": "main",
                  "name": "主线",
                  "parentId": "",
                  "createdAt": 1000,
                  "messages": [
                    {"id": "m1", "role": "assistant", "content": "hello", "reasoning": "", "createdAt": 1000},
                    {"id": "m2", "role": "user", "content": "hi", "reasoning": "think", "createdAt": 2000}
                  ],
                  "memories": [{
                    "no": 1,
                    "turn": 4,
                    "turnStart": 3,
                    "turnEnd": 4,
                    "summary": "summary",
                    "enabled": true,
                    "secondaryCompressed": true,
                    "sourceUserIds": ["m2"],
                    "sourceAssistantIds": ["m1"],
                    "sourceMemoryIds": [],
                    "sourceUserText": "hi",
                    "sourceAssistantText": "hello",
                    "embeddingQ": "AAAA",
                    "embeddingScale": 0.5,
                    "embeddingDims": 4,
                    "createdAt": 3000,
                    "updatedAt": 3000,
                    "sourceMemories": []
                  }]
                }]
              }]
            }
        """.trimIndent()
    }
}
