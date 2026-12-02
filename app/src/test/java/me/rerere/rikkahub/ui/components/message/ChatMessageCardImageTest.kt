package me.rerere.rikkahub.ui.components.message

import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMessageCardImageTest {
    @Test
    fun splitsNamedCardAssetIntoTypedImagePart() {
        val parts = splitCardImageParts(
            text = "<img=\"AidenComprian default\">\n안녕하세요",
            imageAssets = mapOf("AidenComprian default" to "file:///cache/aiden-default.webp"),
            fallbackImage = "file:///cache/card.png",
        ).orEmpty()

        assertEquals(2, parts.size)
        assertEquals(
            "file:///cache/aiden-default.webp",
            (parts[0] as UIMessagePart.Image).url,
        )
        assertEquals("\n안녕하세요", (parts[1] as UIMessagePart.Text).text)
    }

    @Test
    fun usesCardBackgroundWhenOldCardHasNoAssetMap() {
        val parts = splitCardImageParts(
            text = "<img=\"AidenComprian default\">\n본문",
            imageAssets = emptyMap(),
            fallbackImage = "file:///cache/card.png",
        ).orEmpty()

        assertTrue(parts[0] is UIMessagePart.Image)
        assertEquals("file:///cache/card.png", (parts[0] as UIMessagePart.Image).url)
    }

    @Test
    fun keepsPlaceholderWhenNoImageCanBeResolved() {
        val parts = splitCardImageParts(
            text = "<img=\"AidenComprian default\">\n본문",
            imageAssets = emptyMap(),
            fallbackImage = null,
        ).orEmpty()

        assertEquals("<img=\"AidenComprian default\">", (parts[0] as UIMessagePart.Text).text)
    }

    @Test
    fun splitsCardImagesAroundHtmlPanels() {
        val parts = splitCardImagePartsAcrossHtml(
            text = """
                <img="AidenComprian bowing">
                正文一

                <div>HTML 面板</div>

                <img="AidenComprian default">
                正文二
            """.trimIndent(),
            imageAssets = mapOf(
                "AidenComprian bowing" to "file:///cache/bowing.webp",
                "AidenComprian default" to "file:///cache/default.webp",
            ),
            fallbackImage = null,
        ).orEmpty()

        assertEquals(5, parts.size)
        assertEquals("file:///cache/bowing.webp", (parts[0] as UIMessagePart.Image).url)
        assertTrue((parts[1] as UIMessagePart.Text).text.contains("正文一"))
        assertEquals("<div>HTML 面板</div>", (parts[2] as UIMessagePart.Text).text)
        assertEquals("file:///cache/default.webp", (parts[3] as UIMessagePart.Image).url)
        assertTrue((parts[4] as UIMessagePart.Text).text.contains("正文二"))
        assertTrue(parts.filterIsInstance<UIMessagePart.Text>().none { it.text.contains("<img=") })
    }
}
