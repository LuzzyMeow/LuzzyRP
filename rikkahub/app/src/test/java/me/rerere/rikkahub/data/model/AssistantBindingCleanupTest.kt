package me.rerere.rikkahub.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.uuid.Uuid

class AssistantBindingCleanupTest {
    private val sharedBook = Uuid.random()
    private val ownBook = Uuid.random()
    private val sharedScript = Uuid.random()
    private val ownScript = Uuid.random()

    @Test
    fun `only bindings exclusive to the removed assistant are orphaned`() {
        val target = Assistant(lorebookIds = setOf(sharedBook, ownBook), uiScriptIds = setOf(sharedScript, ownScript))
        val other = Assistant(lorebookIds = setOf(sharedBook), uiScriptIds = setOf(sharedScript))

        val orphaned = findOrphanedBindings(target, listOf(other))

        assertEquals(setOf(ownBook), orphaned.lorebookIds)
        assertEquals(setOf(ownScript), orphaned.uiScriptIds)
    }

    @Test
    fun `nothing is orphaned when the last other assistant still uses it`() {
        val target = Assistant(lorebookIds = setOf(sharedBook), uiScriptIds = setOf(sharedScript))

        val orphaned = findOrphanedBindings(target, listOf(Assistant(lorebookIds = setOf(sharedBook)), Assistant(uiScriptIds = setOf(sharedScript))))

        assertEquals(emptySet<Uuid>(), orphaned.lorebookIds)
        assertEquals(emptySet<Uuid>(), orphaned.uiScriptIds)
        assertEquals(true, orphaned.isEmpty)
    }

    @Test
    fun `single binding detection only counts this assistant`() {
        val target = Assistant(lorebookIds = setOf(sharedBook))
        assertEquals(true, isBoundToOnly(sharedBook, target, listOf(Assistant()), Assistant::lorebookIds))
        assertEquals(false, isBoundToOnly(sharedBook, target, listOf(Assistant(lorebookIds = setOf(sharedBook))), Assistant::lorebookIds))
        assertEquals(false, isBoundToOnly(ownBook, target, listOf(Assistant()), Assistant::lorebookIds))
    }
}
