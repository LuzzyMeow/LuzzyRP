package me.rerere.rikkahub.ui.pages.extensions.workspace

import me.rerere.workspace.WorkspaceFileEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkspaceFileTypeTest {
    @Test
    fun classifiesPreviewFormats() {
        val expected = mapOf(
            "notes.md" to WorkspaceFileType.TEXT,
            "photo.HeIC" to WorkspaceFileType.IMAGE,
            "report.pdf" to WorkspaceFileType.PDF,
            "letter.docx" to WorkspaceFileType.WORD,
            "legacy.doc" to WorkspaceFileType.WORD,
            "book.xlsx" to WorkspaceFileType.SPREADSHEET,
            "book.xls" to WorkspaceFileType.SPREADSHEET,
            "slides.pptx" to WorkspaceFileType.PRESENTATION,
            "slides.ppt" to WorkspaceFileType.PRESENTATION,
            "song.flac" to WorkspaceFileType.AUDIO,
            "movie.mkv" to WorkspaceFileType.VIDEO,
            "archive.zip" to WorkspaceFileType.OTHER,
            "noextension" to WorkspaceFileType.OTHER,
        )
        expected.forEach { (name, type) ->
            assertEquals(name, type, WorkspaceFileEntry(name, name, false, 0, 0).detectFileType())
            assertEquals(name, type, name.previewFileType())
        }
    }

    @Test
    fun csvAndTsvRouteToSpreadsheet() {
        assertEquals(WorkspaceFileType.SPREADSHEET, "data.csv".previewFileType())
        assertEquals(WorkspaceFileType.SPREADSHEET, "data.tsv".previewFileType())
    }
}
