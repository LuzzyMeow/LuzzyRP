package me.rerere.rikkahub.data.ai.uiscript

import me.rerere.rikkahub.data.model.UiScriptRegexRule
import me.rerere.rikkahub.data.model.UiScriptRegexType
import org.junit.Assert.assertEquals
import org.junit.Test

class UiScriptRegexReplacementTest {
    private fun rule(pattern: String, replacement: String) = UiScriptRegexRule(
        type = UiScriptRegexType.EDIT_PROCESS,
        pattern = pattern,
        replacement = replacement,
    )

    @Test
    fun wholeMatchReferenceExpands() {
        val out = "[[VIGIL:ACTION_PICK|S=1]]".applyUiScriptRule(
            rule("\\[\\[VIGIL:[^\\]]*\\]\\]", "keep($&)"),
        )
        assertEquals("keep([[VIGIL:ACTION_PICK|S=1]])", out)
    }

    @Test
    fun twoDigitGroupReferenceBeatsSingleDigit() {
        val pattern = (1..12).joinToString("-") { "(.)" }
        val input = (1..12).joinToString("-") { it.toString(36) }
        val out = input.applyUiScriptRule(rule(pattern, "<$12>"))
        assertEquals("<c>", out)
    }

    @Test
    fun outOfRangeGroupFallsBackToLiteral() {
        assertEquals("$9", "a".applyUiScriptRule(rule("a", "$9")))
    }

    @Test
    fun dollarEscapeAndPrecedingText() {
        assertEquals("$1", "x".applyUiScriptRule(rule("x", "$$1")))
        assertEquals("pre[Y]", "pre mid".applyUiScriptRule(rule(" mid", "[Y]")))
    }

    // 卡片把宏当字面量写进 pattern（{{getvar::x}}），两个孤立花括号都要能降级成字面量
    @Test
    fun literalDoubleBracesPatternFallsBackToLiteral() {
        val out = "결과".applyUiScriptRule(
            rule(
                "(?:{{getvar::ac_session}}_{{getvar::vg_hud_rev}}){0}(?![\\s\\S])",
                "TAIL",
            ),
        )
        assertEquals("결과TAIL", out)
    }

    @Test
    fun replacementWithoutDollarKeepsLiteralText() {
        assertEquals("a-b", "a b".applyUiScriptRule(rule(" ", "-")))
    }
}
