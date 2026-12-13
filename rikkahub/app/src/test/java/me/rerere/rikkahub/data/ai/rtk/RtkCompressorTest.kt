package me.rerere.rikkahub.data.ai.rtk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RtkCompressorTest {
    @Test
    fun `small outputs pass through`() {
        val (out, report) = RtkCompressor.compress("shell", "tiny")
        assertEquals("tiny", out)
        assertTrue(report.applied.isEmpty())
    }

    @Test
    fun `excluded tools are untouched`() {
        val colored = "\u001B[31m" + "error".repeat(200)
        val (out, _) = RtkCompressor.compress("search_web", colored)
        assertEquals(colored, out)
    }

    @Test
    fun `ansi is stripped`() {
        assertEquals("error: boom", RtkCompressor.stripAnsi("\u001B[31merror\u001B[0m: boom"))
    }

    @Test
    fun `progress collapses to final frame`() {
        assertEquals("100% done", RtkCompressor.collapseProgress("0%\r50%\r100% done"))
    }

    @Test
    fun `three identical lines collapse`() {
        assertEquals("a (×3)\nb", RtkCompressor.dedupLines("a\na\na\nb"))
    }

    @Test
    fun `two identical lines stay`() {
        assertEquals("a\na\nb", RtkCompressor.dedupLines("a\na\nb"))
    }

    @Test
    fun `trailing newline survives dedup`() {
        assertEquals("a\n", RtkCompressor.dedupLines("a\n"))
    }

    @Test
    fun `cap keeps head and tail`() {
        val input = (1..400).joinToString("\n") { "line$it" }
        val capped = RtkCompressor.capLines(input)
        assertTrue(capped.startsWith("line1"))
        assertTrue(capped.contains("omitted"))
        assertTrue(capped.endsWith("line400"))
    }

    @Test
    fun `utf8 boundaries survive capping`() {
        val input = "中文".repeat(2000)
        val capped = RtkCompressor.capBytes(input, 300)
        assertTrue(capped.contains("omitted"))
        assertTrue(capped.isNotEmpty())
    }

    @Test
    fun `byte cap counts utf8 not chars`() {
        val input = "中文日志".repeat(4000)
        val capped = RtkCompressor.capBytes(input, 2048)
        assertTrue(capped.toByteArray(Charsets.UTF_8).size <= 2048)
        assertTrue(capped.contains("omitted"))
    }

    @Test
    fun `base64 runs are elided`() {
        val blob = "A".repeat(600)
        val out = RtkCompressor.elideBase64("#$blob#")
        assertTrue(out.contains("[base64 600 chars]"))
    }

    @Test
    fun `compression never grows the output`() {
        val input = "\u001B[31m" + "x\n".repeat(1000)
        val (out, report) = RtkCompressor.compress("shell", input)
        assertTrue(out.length <= input.length)
        assertTrue(report.afterBytes <= report.beforeBytes)
    }

    @Test
    fun `cjk costs more tokens than ascii`() {
        assertTrue(RtkCompressor.estimateTokens("中文中文") > RtkCompressor.estimateTokens("abcdefgh"))
    }
}
