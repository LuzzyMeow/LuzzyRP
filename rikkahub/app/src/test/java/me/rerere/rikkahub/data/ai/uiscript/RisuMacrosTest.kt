package me.rerere.rikkahub.data.ai.uiscript

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RisuMacrosTest {
    @Test
    fun expandsGetVar() {
        val out = RisuMacros.expand("[TIME: {{getvar::current_time}}]", mapOf("current_time" to "03:00"), 400)
        assertEquals("[TIME: 03:00]", out)
    }

    @Test
    fun keepsUnknownVarEmpty() {
        assertEquals("a b", RisuMacros.expand("a {{getvar::missing}}b", emptyMap(), 400))
    }

    @Test
    fun expandsNestedWhenBlocks() {
        val text = "{{#when::legacy::{{equal::{{getvar::Lang}}::kr}}}}KR{{/when}}" +
            "{{#when::legacy::{{equal::{{getvar::Lang}}::en}}}}EN{{/when}}"
        assertEquals("KR", RisuMacros.expand(text, mapOf("Lang" to "kr"), 400))
        assertEquals("EN", RisuMacros.expand(text, mapOf("Lang" to "en"), 400))
    }

    @Test
    fun evaluatesScreenWidthComparison() {
        val text = "{{#when::legacy::{{? {{screen_width}} > 768 }}}}wide{{/when}}narrow"
        assertEquals("narrow", RisuMacros.expand(text, emptyMap(), 400))
        assertEquals("widenarrow", RisuMacros.expand(text, emptyMap(), 1024))
    }

    @Test
    fun leavesPlainTextUntouched() {
        assertEquals("no macros here", RisuMacros.expand("no macros here", emptyMap(), 400))
    }

    @Test
    fun unbalancedMacroDoesNotCrash() {
        assertEquals("x {{getvar::a", RisuMacros.expand("x {{getvar::a", emptyMap(), 400))
    }

    @Test
    fun whenFieldComparisonUsesWholeCondition() {
        val atSix = "{{#when::chat_index::>=::5}}big{{/when}}"
        assertEquals("big", RisuMacros.expand(atSix, emptyMap(), 400, chatIndex = 6))
        assertEquals("", RisuMacros.expand(atSix, emptyMap(), 400, chatIndex = 3))

        val cases = mapOf(
            "==" to mapOf(5 to "y", 6 to ""),
            "!=" to mapOf(5 to "", 6 to "y"),
            ">" to mapOf(6 to "y", 5 to ""),
            "<" to mapOf(4 to "y", 5 to ""),
            ">=" to mapOf(5 to "y", 4 to ""),
            "<=" to mapOf(5 to "y", 6 to ""),
        )
        for ((op, expectations) in cases) {
            val text = "{{#when::chat_index::" + op + "::5}}y{{/when}}"
            for ((index, expected) in expectations) {
                assertEquals(op + " at " + index, expected, RisuMacros.expand(text, emptyMap(), 400, chatIndex = index))
            }
        }
    }

    @Test
    fun whenFieldComparisonReadsVariables() {
        val text = "{{#when::mood::==::happy}}Y{{/when}}{{#when::mood::!=::happy}}N{{/when}}"
        assertEquals("Y", RisuMacros.expand(text, mapOf("mood" to "happy"), 400))
        assertEquals("N", RisuMacros.expand(text, mapOf("mood" to "sad"), 400))
    }

    @Test
    fun whenBlockEndToleratesSpaces() {
        val spacedOpen = "{{#when::legacy::1}}A{{ /when }}B"
        assertEquals("AB", RisuMacros.expand(spacedOpen, emptyMap(), 400))
        val spacedBoth = "{{#when::legacy::1}}A{{/when }}B"
        assertEquals("AB", RisuMacros.expand(spacedBoth, emptyMap(), 400))
        val spacedNested = "{{#when::legacy::1}}A{{ #when::legacy::1 }}B{{ /when }}C{{ /when }}D"
        assertEquals("ABCD", RisuMacros.expand(spacedNested, emptyMap(), 400))
    }

    @Test
    fun deepNestingDoesNotOverflow() {
        val depth = 400
        val text = buildString {
            repeat(depth) { append("{{#when::legacy::1}}") }
            append("deep")
            repeat(depth) { append("{{/when}}") }
        }
        val out = RisuMacros.expand(text, emptyMap(), 400)
        assertTrue("expansion must stop at the depth limit", out.contains("{{#when::"))
    }

    @Test
    fun moderateNestingStillExpands() {
        val depth = 20
        val text = buildString {
            repeat(depth) { append("{{#when::legacy::1}}") }
            append("deep")
            repeat(depth) { append("{{/when}}") }
        }
        assertEquals("deep", RisuMacros.expand(text, emptyMap(), 400))
    }

    @Test
    fun setvarWritesBackToCallerMap() {
        val vars = mutableMapOf<String, String>()
        val out = RisuMacros.expand("{{setvar::x::5}}{{getvar::x}}-{{addvar::x::0}}", vars, 400)
        assertEquals("5-", out)
        assertEquals("50", vars["x"])
    }

    @Test
    fun variablesPersistAcrossExpandCalls() {
        val vars = mutableMapOf<String, String>()
        RisuMacros.expand("{{setvar::hp::10}}", vars, 400)
        assertEquals("10", RisuMacros.expand("{{getvar::hp}}", vars, 400))
        RisuMacros.expand("{{addvar::hp::5}}", vars, 400)
        assertEquals("105", RisuMacros.expand("{{getvar::hp}}", vars, 400))
    }

    @Test
    fun arithmeticWhenReturnsValueNotBoolean() {
        assertEquals("4", RisuMacros.expand("{{? {{lastmessageid}}-16}}", emptyMap(), 400, lastMessageId = 20))
    }

    @Test
    fun greaterEqualDirectiveComparesNumbers() {
        val text = "{{#when::legacy::{{greater_equal::{{chat_index}}::{{? {{lastmessageid}}-16}}}}}}old{{/when}}"
        assertEquals("old", RisuMacros.expand(text, emptyMap(), 400, chatIndex = 16, lastMessageId = 30))
        assertEquals("", RisuMacros.expand(text, emptyMap(), 400, chatIndex = 2, lastMessageId = 30))
    }

    @Test
    fun comparisonDirectivesCoverStrictOperators() {
        assertEquals("1", RisuMacros.expand("{{greater_than::5::3}}", emptyMap(), 400))
        assertEquals("", RisuMacros.expand("{{greater_than::3::5}}", emptyMap(), 400))
        assertEquals("1", RisuMacros.expand("{{less_equal::3::3}}", emptyMap(), 400))
        assertEquals("", RisuMacros.expand("{{less_than::4::3}}", emptyMap(), 400))
    }

    @Test
    fun arithmeticExpressionUsesPrecedenceAndParens() {
        assertEquals("14", RisuMacros.expand("{{? 2+3*4}}", emptyMap(), 400))
        assertEquals("20", RisuMacros.expand("{{? (2+3)*4}}", emptyMap(), 400))
        assertEquals("7", RisuMacros.expand("{{? 10-6/2}}", emptyMap(), 400))
    }

    @Test
    fun nonArithmeticQuestionFallsBackToTruthiness() {
        assertEquals("1", RisuMacros.expand("{{? {{getvar::flag}}}}", mapOf("flag" to "yes"), 400))
        assertEquals("", RisuMacros.expand("{{? {{getvar::flag}}}}", mapOf("flag" to "0"), 400))
    }
}

