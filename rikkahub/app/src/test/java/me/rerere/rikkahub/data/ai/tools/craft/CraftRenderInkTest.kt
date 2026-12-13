package me.rerere.rikkahub.data.ai.tools.craft

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CraftRenderInkTest {
    @Test
    fun `white and transparent pixels carry no ink`() {
        assertEquals(0.0, inkRatio(IntArray(1000) { -1 }), 1e-9)
        assertEquals(0.0, inkRatio(IntArray(1000) { 0x00FFFFFF }), 1e-9)
    }

    @Test
    fun `a page with a few visible glyphs stays above the empty threshold`() {
        val pixels = IntArray(1_000_000) { -1 }
        for (index in 0 until 2000) pixels[index] = 0xFF000000.toInt()
        assertTrue(inkRatio(pixels) > EMPTY_PAGE_INK_RATIO)
    }

    @Test
    fun `a fully blank page stays below the empty threshold`() {
        assertTrue(inkRatio(IntArray(1_000_000) { -1 }) < EMPTY_PAGE_INK_RATIO)
    }
}
