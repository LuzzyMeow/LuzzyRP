package me.rerere.rikkahub.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class AIIconMatcherLocalTest {
    @Test
    fun localModelProviderUsesAppIcon() {
        assertEquals(LOCAL_MODEL_APP_ICON, computeAIIconByName("本地模型"))
        assertEquals(LOCAL_MODEL_APP_ICON, computeAIIconByName("Local Model"))
    }
}