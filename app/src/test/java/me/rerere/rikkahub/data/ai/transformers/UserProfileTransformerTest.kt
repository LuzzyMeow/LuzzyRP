package me.rerere.rikkahub.data.ai.transformers

import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.model.NarrativePerspective
import org.junit.Assert.assertTrue
import org.junit.Test

class UserProfileTransformerTest {
    @Test
    fun includesEveryConfiguredUserFieldAndPerspective() {
        val block = buildUserProfileBlock(
            DisplaySetting(
                userNickname = "沐梓溪",
                userNarrativePerspective = NarrativePerspective.THIRD_PERSON,
                userPreferences = "喜欢慢热剧情",
                userDescription = "长期角色设定",
            )
        )

        assertTrue(block.contains("<user_profile>"))
        assertTrue(block.contains("Name: 沐梓溪"))
        assertTrue(block.contains("Narrative perspective: third person"))
        assertTrue(block.contains("Preferences: 喜欢慢热剧情"))
        assertTrue(block.contains("Details: 长期角色设定"))
        assertTrue(block.contains("</user_profile>"))
    }

    @Test
    fun stillSendsPerspectiveWhenOnlyPerspectiveIsConfigured() {
        val block = buildUserProfileBlock(
            DisplaySetting(userNarrativePerspective = NarrativePerspective.SECOND_PERSON)
        )

        assertTrue(block.contains("Narrative perspective: second person"))
    }
}
