package me.rerere.rikkahub.ui.pages.preview

import me.rerere.rikkahub.ui.pages.extensions.workspace.WorkspaceFileType
import me.rerere.rikkahub.ui.pages.extensions.workspace.previewFileType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

class PreviewSourceTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun localAllowlistUsesCanonicalPathsAndRejectsSiblingPrefixes() {
        val root = folder.newFolder("files")
        val allowed = File(root, "nested/doc.pdf").apply { parentFile!!.mkdirs(); writeText("pdf") }
        val outside = folder.newFolder("files-evil").apply { File(this, "secret.pdf").writeText("secret") }
        val roots = listOf(root)
        assertEquals(allowed.canonicalFile, PreviewPaths.resolveLocal(allowed.path, roots))
        assertEquals(allowed.canonicalFile, PreviewPaths.resolveLocal(allowed.toURI().toString(), roots))
        assertNull(PreviewPaths.resolveLocal(File(outside, "secret.pdf").path, roots))
        assertNull(PreviewPaths.resolveLocal(File(root, "../files-evil/secret.pdf").path, roots))
        assertNull(PreviewPaths.resolveLocal("content://provider/document/1", roots))
        assertNull(PreviewPaths.resolveLocal("relative.pdf", roots))
        assertNull(PreviewPaths.resolveLocal("${root.path}\u0000.pdf", roots))
    }

    @Test
    fun cacheKeyIncludesCanonicalPathSizeAndMtime() {
        val file = File(folder.newFolder(), "a.txt").apply { writeText("one") }
        val first = PreviewPaths.key(file)
        file.setLastModified(file.lastModified() + 5000)
        assertNotEquals(first, PreviewPaths.key(file))
        val sizeKey = PreviewPaths.key(file)
        file.writeText("two")
        assertNotEquals(sizeKey, PreviewPaths.key(file))
        assertNotEquals(PreviewPaths.key("content:$file"), PreviewPaths.key("content:other"))
        assertTrue(PreviewPaths.key(file).matches(Regex("[0-9a-f]{64}")))
    }

    @Test
    fun sizeLimitsFollowDocumentCategories() {
        assertEquals(100L * 1024 * 1024, PreviewLimits.maxBytes(WorkspaceFileType.PDF))
        assertEquals(50L * 1024 * 1024, PreviewLimits.maxBytes(WorkspaceFileType.WORD))
        assertEquals(50L * 1024 * 1024, PreviewLimits.maxBytes(WorkspaceFileType.SPREADSHEET))
        assertEquals(4L * 1024 * 1024, PreviewLimits.maxBytes(WorkspaceFileType.TEXT))
        assertEquals(500L * 1024 * 1024, PreviewLimits.maxBytes(WorkspaceFileType.AUDIO))
        assertEquals(500L * 1024 * 1024, PreviewLimits.maxBytes(WorkspaceFileType.VIDEO))
    }

    @Test
    fun boundedCopyStopsAtLimitWithoutWritingOversizedChunk() {
        val output = ByteArrayOutputStream()
        try {
            ByteArrayInputStream(ByteArray(9)).copyBounded(output, 8)
            throw AssertionError("Expected IOException")
        } catch (_: IOException) {
            assertTrue(output.size() <= 8)
        }
        ByteArrayInputStream(ByteArray(8)).copyBounded(output, 8)
        assertEquals(8, output.size())
        assertFalse(PreviewPaths.safeName("../a/b.pdf").contains('/'))
        assertEquals("attachment", PreviewPaths.safeName(""))
    }

    @Test
    fun cacheCleanupDeletesOnlyExpiredDirectories() {
        val cache = folder.newFolder("cache")
        val old = File(cache, "preview/old").apply { mkdirs() }
        File(old, "a.pdf").writeText("old")
        old.setLastModified(1)
        val recent = File(cache, "office-preview/recent").apply { mkdirs() }
        File(recent, "b.pdf").writeText("recent")
        cleanupPreviewCaches(cache, now = 10L * 24 * 60 * 60 * 1000)
        assertFalse(old.exists())
        assertTrue(recent.isDirectory)
    }

    @Test
    fun contentNamesGainAnExtensionWhenProviderOmitsIt() {
        assertEquals("report.xlsx", "report".withMimeExtension("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", WorkspaceFileType.SPREADSHEET))
        assertEquals("data.tsv", "data".withMimeExtension("text/tab-separated-values", WorkspaceFileType.SPREADSHEET))
        assertEquals("named.pdf", "named.pdf".withMimeExtension("application/pdf", WorkspaceFileType.PDF))
    }

    @Test
    fun csvAndTsvRouteToSpreadsheet() {
        assertEquals(WorkspaceFileType.SPREADSHEET, "data.csv".previewFileType())
        assertEquals(WorkspaceFileType.SPREADSHEET, "DATA.TSV".previewFileType())
    }
}
