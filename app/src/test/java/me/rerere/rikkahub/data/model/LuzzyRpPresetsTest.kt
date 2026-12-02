package me.rerere.rikkahub.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class LuzzyRpPresetsTest {
    @Test
    fun preservesRpHubSourceContent() {
        val byId = LuzzyRpPresets.all.associateBy { it.id }

        assertEquals(8, LuzzyRpPresets.all.size)
        assertEquals("4ba6ff411988", byId.getValue(LuzzyRpPresets.core0Id).content.sha256())
        assertEquals("cdf82090cf50", byId.getValue(LuzzyRpPresets.core1Id).content.sha256())
        assertEquals("a44831c558c9", byId.getValue(LuzzyRpPresets.core2Id).content.sha256())
        assertEquals("a410709de3ef", byId.getValue(LuzzyRpPresets.core3Id).content.sha256())
        assertEquals("7847115ff0bb", byId.getValue(LuzzyRpPresets.core4Id).content.sha256())
        assertEquals("26cf68239df7", byId.getValue(LuzzyRpPresets.rphubId).content.sha256())
        assertEquals("367ede173584", byId.getValue(LuzzyRpPresets.secondId).content.sha256())
        assertEquals("82370002ad80", byId.getValue(LuzzyRpPresets.thirdId).content.sha256())
    }

    @Test
    fun perspectiveIsExclusive() {
        val byId = LuzzyRpPresets.all.associateBy { it.id }

        assertTrue(byId.getValue(LuzzyRpPresets.core0Id).enabled)
        assertTrue(byId.getValue(LuzzyRpPresets.rphubId).enabled)
        assertTrue(byId.getValue(LuzzyRpPresets.secondId).enabled)
        assertFalse(byId.getValue(LuzzyRpPresets.thirdId).enabled)

        val third = LuzzyRpPresets.applyPerspective(
            LuzzyRpPresets.all,
            NarrativePerspective.THIRD_PERSON,
        ).associateBy { it.id }
        assertFalse(third.getValue(LuzzyRpPresets.secondId).enabled)
        assertTrue(third.getValue(LuzzyRpPresets.thirdId).enabled)
    }

    @Test
    fun luzzyPresetIsAdditiveAndNotAnRpHubDuplicate() {
        val luzzy = LuzzyExtraPresets.all.single().content

        assertTrue(luzzy.contains("<luzzy_gm_core>"))
        LuzzyRpPresets.all.forEach { preset ->
            assertNotEquals(preset.content, luzzy)
            assertFalse(preset.content.contains(luzzy))
        }
    }

    private fun String.sha256(): String =
        MessageDigest.getInstance("SHA-256")
            .digest(toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xFF) }
            .take(12)
}
