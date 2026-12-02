package me.rerere.rikkahub.data.sync.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LocalImportSourceTest {
    @Test
    fun luzzyRiSnapshotNamesAreNotMistakenForLuzzyRp() {
        assertEquals(
            LocalImportSource.LUZZYRI,
            sourceOfName("content://com.luzzymeow.luzzyrp.rikkahub.debug.migration/snapshot", "luzzyri_snapshot.json"),
        )
        assertEquals(
            LocalImportSource.LUZZYRP,
            sourceOfName("content://com.luzzymeow.luzzyrp.debug.migration/snapshot", "luzzyrp_snapshot.json"),
        )
        assertEquals(
            LocalImportSource.LUZZYRI,
            sourceOfName("file:///storage/emulated/0/Android/data/com.luzzymeow.luzzyrp.rikkahub.debug/files/LuzzyRi/luzzyri_snapshot.json", ""),
        )
        assertEquals(
            LocalImportSource.RIKKAHUB,
            sourceOfName("content://com.android.externalstorage.documents/document/primary%3AAndroid%2Fdata%2Fme.rerere.rikkahub%2Ffiles%2Frikka_hub.db", "rikka_hub.db"),
        )
    }

    private fun sourceOfName(uri: String, name: String): LocalImportSource =
        LocalImportScanner.sourceOfForTest(uri, name)

    @Test
    fun sqliteHeaderIsDetectedAsDatabase() {
        val file = File.createTempFile("rikka_hub", ".db")
        try {
            file.outputStream().use { output ->
                output.write("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII))
                output.write(ByteArray(256))
            }
            assertTrue(LocalImportScanner.looksLikeSqlite(file))
        } finally {
            file.delete()
        }
    }

    @Test
    fun jsonFileIsNotTreatedAsDatabase() {
        val file = File.createTempFile("rikka_hub", ".db")
        try {
            file.writeText("{\"format\":\"luzzyrp-snapshot\"}")
            assertEquals(false, LocalImportScanner.looksLikeSqlite(file))
        } finally {
            file.delete()
        }
    }
}
