package me.rerere.rikkahub.data.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class MemoryBindingSyncTest {
    private val presetA = Uuid.parse("10000000-0000-4000-8000-000000000001")
    private val presetB = Uuid.parse("10000000-0000-4000-8000-000000000002")

    @Test
    fun emptyBindingFollowsAssistant() {
        assertTrue(shouldInheritAssistantBinding(emptySet(), setOf(presetA)))
    }

    @Test
    fun unchangedBindingFollowsAssistant() {
        assertTrue(shouldInheritAssistantBinding(setOf(presetA, presetB), setOf(presetA, presetB)))
    }

    @Test
    fun customizedBindingStays() {
        assertFalse(shouldInheritAssistantBinding(setOf(presetA), setOf(presetA, presetB)))
    }
}
