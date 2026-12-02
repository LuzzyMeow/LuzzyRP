package me.rerere.rikkahub.data.sync.provider

import me.rerere.ai.provider.Modality
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.ProviderSetting
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class ProviderSyncCodecTest {
    @Test
    fun patchUpdatesProviderMatchedByBaseUrl() {
        val current = ProviderSetting.OpenAI(
            id = Uuid.random(),
            name = "Old",
            baseUrl = "https://api.example.com/v1",
            apiKey = "old-key",
        )
        val payload = """
            {"providers":[{"id":"rp-hub","name":"New","type":"openai",
            "baseUrl":"https://api.example.com/v1/","apiKey":"new-key","models":["model-a"]}]}
        """.trimIndent()

        val updated = applyProviderPatch(JsonInstant, listOf(current), payload)
            .single() as ProviderSetting.OpenAI

        assertEquals("New", updated.name)
        assertEquals("new-key", updated.apiKey)
        assertEquals(listOf("model-a"), updated.models.map { it.modelId })
    }

    @Test
    fun patchCreatesMissingProvider() {
        val payload = """
            {"providers":[{"id":"custom-provider","name":"Custom","type":"openai",
            "baseUrl":"https://custom.example.com/v1","apiKey":"key","models":["m1","m2"]}]}
        """.trimIndent()

        val created = applyProviderPatch(JsonInstant, emptyList(), payload)
            .single() as ProviderSetting.OpenAI

        assertEquals("Custom", created.name)
        assertEquals("key", created.apiKey)
        assertEquals(listOf("m1", "m2"), created.models.map { it.modelId })
    }

    @Test
    fun exportedProvidersDoNotContainAccountCredentials() {
        val exported = encodeProvidersForSync(
            JsonInstant,
            listOf(
                ProviderSetting.OpenAI(id = Uuid.random(), name = "Api", apiKey = "key"),
                ProviderSetting.ChatGPT(id = Uuid.random(), name = "Account"),
            ),
        )

        assertTrue(exported.contains("\"Api\""))
        assertTrue(!exported.contains("\"Account\""))
    }

    @Test
    fun patchDeletesProviderCreatedBySync() {
        val created = applyProviderPatch(
            JsonInstant,
            emptyList(),
            """{"providers":[{"id":"custom-provider","name":"Custom","type":"openai",
                "baseUrl":"https://custom.example.com/v1","apiKey":"key"}]}""",
        )
        val deleted = applyProviderPatch(
            JsonInstant,
            created,
            """{"providers":[],"deleted":["custom-provider"]}""",
        )

        assertTrue(deleted.isEmpty())
    }

    @Test
    fun patchClearsKeyWhenProviderKeyBecomesEmpty() {
        val current = ProviderSetting.OpenAI(
            id = Uuid.random(),
            name = "Keyed",
            baseUrl = "https://api.example.com/v1",
            apiKey = "old-key",
        )
        val updated = applyProviderPatch(
            JsonInstant,
            listOf(current),
            """{"providers":[{"id":"keyed","baseUrl":"https://api.example.com/v1","apiKey":""}]}""",
        ).single() as ProviderSetting.OpenAI

        assertEquals("", updated.apiKey)
    }

    @Test
    fun patchPreservesExistingModelMetadata() {
        val existing = Model(
            modelId = "model-a",
            displayName = "Model A",
            contextLength = 32768,
            inputModalities = listOf(Modality.TEXT, Modality.IMAGE),
            abilities = listOf(ModelAbility.TOOL),
        )
        val current = ProviderSetting.OpenAI(
            id = Uuid.random(),
            name = "Provider",
            baseUrl = "https://api.example.com/v1",
            models = listOf(existing),
        )
        val updated = applyProviderPatch(
            JsonInstant,
            listOf(current),
            """{"providers":[{"id":"provider","baseUrl":"https://api.example.com/v1","models":["model-a","model-b"]}]}""",
        ).single() as ProviderSetting.OpenAI

        val preserved = updated.models.single { it.modelId == "model-a" }
        assertEquals(32768, preserved.contextLength)
        assertEquals(listOf(Modality.TEXT, Modality.IMAGE), preserved.inputModalities)
        assertEquals(listOf(ModelAbility.TOOL), preserved.abilities)
        assertTrue(updated.models.any { it.modelId == "model-b" })
    }

    @Test
    fun patchReplacesTheModelListAndRemovesMissingModels() {
        val current = ProviderSetting.OpenAI(
            id = Uuid.random(),
            name = "Provider",
            baseUrl = "https://api.example.com/v1",
            models = listOf(
                Model(modelId = "model-a", displayName = "Model A"),
                Model(modelId = "model-b", displayName = "Model B"),
            ),
        )

        val updated = applyProviderPatch(
            JsonInstant,
            listOf(current),
            """{"providers":[{"id":"provider","baseUrl":"https://api.example.com/v1","models":["model-b"]}]}""",
        ).single() as ProviderSetting.OpenAI

        assertEquals(listOf("model-b"), updated.models.map { it.modelId })
    }

    @Test
    fun patchCanMoveAModelToItsCorrectProvider() {
        val wrong = ProviderSetting.OpenAI(
            id = Uuid.random(),
            name = "Wrong",
            baseUrl = "https://wrong.example.com/v1",
            models = listOf(Model(modelId = "model-a", displayName = "Model A")),
        )
        val target = ProviderSetting.OpenAI(
            id = Uuid.random(),
            name = "Target",
            baseUrl = "https://target.example.com/v1",
        )

        val updated = applyProviderPatch(
            JsonInstant,
            listOf(wrong, target),
            """
                {"providers":[
                  {"id":"wrong","baseUrl":"https://wrong.example.com/v1","models":[]},
                  {"id":"target","baseUrl":"https://target.example.com/v1","models":["model-a"]}
                ]}
            """.trimIndent(),
        )

        val wrongProvider = updated.first { it.name == "Wrong" }
        val targetProvider = updated.first { it.name == "Target" }
        assertTrue(wrongProvider.models.isEmpty())
        assertEquals(listOf("model-a"), targetProvider.models.map { it.modelId })
    }
}
