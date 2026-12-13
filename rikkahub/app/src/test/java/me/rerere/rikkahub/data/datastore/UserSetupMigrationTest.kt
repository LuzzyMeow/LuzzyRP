package me.rerere.rikkahub.data.datastore

import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.data.model.NarrativePerspective
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserSetupMigrationTest {
    @Test
    fun `legacy nickname marks setup as shown`() {
        val display = Settings(displaySetting = DisplaySetting(userNickname = "沐梓溪"))
            .normalized()
            .displaySetting

        assertTrue(display.userSetupShown)
    }

    @Test
    fun `legacy avatar only still counts as configured`() {
        val display = Settings(displaySetting = DisplaySetting(userAvatar = Avatar.Emoji("🐾")))
            .normalized()
            .displaySetting

        assertTrue(display.userSetupShown)
    }

    @Test
    fun `legacy preferences only still counts as configured`() {
        val display = Settings(displaySetting = DisplaySetting(userPreferences = "简洁一点"))
            .normalized()
            .displaySetting

        assertTrue(display.userSetupShown)
    }

    @Test
    fun `legacy third person still counts as configured`() {
        val display = Settings(
            displaySetting = DisplaySetting(
                userNarrativePerspective = NarrativePerspective.THIRD_PERSON,
            )
        ).normalized().displaySetting

        assertTrue(display.userSetupShown)
    }

    @Test
    fun `fresh install keeps setup pending`() {
        assertFalse(Settings().normalized().displaySetting.userSetupShown)
    }

    @Test
    fun `shown flag is preserved`() {
        assertTrue(
            Settings(displaySetting = DisplaySetting(userSetupShown = true))
                .normalized()
                .displaySetting
                .userSetupShown
        )
    }
}
