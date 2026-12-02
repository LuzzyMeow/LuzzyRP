package me.rerere.rikkahub.data.sync.importer

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File
import java.security.MessageDigest

enum class LocalImportSource(val label: String) {
    RIKKAHUB("RikkaHub"),
    LUZZYRP("LuzzyRP"),
    LUZZYRI("LuzzyRi"),
}

data class LocalImportCandidate(
    val source: LocalImportSource,
    val file: File,
    val kind: CandidateKind,
    val fingerprint: String,
)

data class LocalImportSnapshot(
    val source: LocalImportSource,
    val uri: Uri,
    val name: String,
    val size: Long,
    val lastModified: Long,
)

data class TreeImportCandidate(
    val source: LocalImportSource,
    val uri: Uri,
    val name: String,
    val size: Long,
    val kind: CandidateKind,
)

enum class CandidateKind {
    BACKUP_ZIP,
    SETTINGS_JSON,
    DATABASE,
    RP_HUB_BACKUP,
    RP_HUB_SNAPSHOT,
}

object LocalImportScanner {
    private const val MAX_CANDIDATES = 40
    private const val MAX_DEPTH = 5
    private const val MAX_VISITED_FILES = 6_000
    private const val MAX_FILE_BYTES = 512L * 1024 * 1024
    private const val TIME_BUDGET_MS = 8_000L
    private val archivePattern = Regex("(?i).*(backup|备份|rikka|luzzy|rphub|rp-hub).*\\.(zip|json)$")
    private val settingsNames = setOf("settings.json", "rikkahub.json", "luzzyri.json", "luzzyrp.json")
    private val databaseNames = setOf("rikka_hub.db", "rikkahub.db", "luzzyri.db")

    fun canScanAllFiles(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    private val rpHubAuthorities = listOf(
        "com.luzzymeow.luzzyrp.debug.migration",
        "com.luzzymeow.luzzyrp.migration",
    )
    private val luzzyRiAuthorities = listOf(
        "com.luzzymeow.luzzyrp.rikkahub.debug.migration",
        "com.luzzymeow.luzzyrp.rikkahub.migration",
    )

    fun canReadRpHubSnapshot(context: Context): Boolean {
        return findRpHubSnapshotUri(context) != null
    }

    fun findRpHubSnapshotUri(context: Context): Uri? {
        return findSnapshotUri(context, rpHubAuthorities)
    }

    fun findLuzzyRiSnapshotUri(context: Context): Uri? {
        return findSnapshotUri(context, luzzyRiAuthorities)
    }

    fun listLiveSnapshots(context: Context): List<LocalImportSnapshot> = buildList {
        snapshotInfo(context, LocalImportSource.LUZZYRP, rpHubAuthorities)?.let(::add)
        snapshotInfo(context, LocalImportSource.LUZZYRI, luzzyRiAuthorities)?.let(::add)
    }

    private fun snapshotInfo(
        context: Context,
        source: LocalImportSource,
        authorities: List<String>,
    ): LocalImportSnapshot? {
        return authorities.firstNotNullOfOrNull { authority ->
            val uri = Uri.parse("content://$authority/snapshot")
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf("name", "size", "last_modified"),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use null
                    val size = cursor.getLong(1)
                    if (size <= 0L) return@use null
                    LocalImportSnapshot(
                        source = source,
                        uri = uri,
                        name = cursor.getString(0).orEmpty().ifBlank { "luzzyrp_snapshot.json" },
                        size = size,
                        lastModified = cursor.getLong(2),
                    )
                }
            }.getOrNull()
        }
    }

    private fun findSnapshotUri(context: Context, authorities: List<String>): Uri? {
        val resolver = context.contentResolver
        return authorities.firstNotNullOfOrNull { authority ->
            val uri = Uri.parse("content://$authority/snapshot")
            val readable = runCatching {
                resolver.query(uri, arrayOf("size"), null, null, null)?.use { cursor ->
                    cursor.moveToFirst() && cursor.getLong(0) > 0
                } ?: false
            }.getOrDefault(false)
            uri.takeIf { readable }
        }
    }

    fun sourceOf(context: Context, uri: Uri): LocalImportSource {
        val name = displayName(context, uri).orEmpty()
        return sourceOfForTest(uri.toString(), name)
    }

    internal fun sourceOfForTest(uri: String, displayName: String): LocalImportSource {
        val haystack = "${uri.lowercase()} ${displayName.lowercase()}"
        return when {
            "luzzyrp.rikkahub" in haystack || "luzzyri" in haystack -> LocalImportSource.LUZZYRI
            "luzzyrp" in haystack || "rp-hub" in haystack || "rphub" in haystack -> LocalImportSource.LUZZYRP
            "rikkahub" in haystack || "rikka_hub" in haystack -> LocalImportSource.RIKKAHUB
            else -> LocalImportSource.RIKKAHUB
        }
    }

    fun fingerprintOf(context: Context, uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(uri.toString().toByteArray())
        displayName(context, uri)?.let { digest.update(it.toByteArray()) }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }.take(32)
    }

    fun fingerprintOf(stream: java.io.InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }.take(32)
    }

    fun looksLikeSnapshot(file: File): Boolean {
        if (file.length() <= 0L) return false
        return runCatching {
            file.inputStream().use { input ->
                val buffer = ByteArray(4096)
                val read = input.read(buffer)
                read > 0 && String(buffer, 0, read, Charsets.UTF_8)
                    .contains("\"luzzyrp-snapshot\"")
            }
        }.getOrDefault(false)
    }

    fun scan(context: Context): List<LocalImportCandidate> {
        val roots = buildList {
            add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
            add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS))
            add(File(Environment.getExternalStorageDirectory(), "Android/media"))
            context.getExternalFilesDir(null)?.let(::add)
            externalAppFiles("com.luzzymeow.luzzyrp.debug")?.let(::add)
            externalAppFiles("com.luzzymeow.luzzyrp")?.let(::add)
            externalAppFiles("com.luzzymeow.luzzyrp.rikkahub.debug")?.let(::add)
            externalAppFiles("com.luzzymeow.luzzyrp.rikkahub")?.let(::add)
            externalAppCache("com.luzzymeow.luzzyrp.debug")?.let(::add)
            externalAppCache("com.luzzymeow.luzzyrp")?.let(::add)
            externalAppCache("com.luzzymeow.luzzyrp.rikkahub.debug")?.let(::add)
            externalAppCache("com.luzzymeow.luzzyrp.rikkahub")?.let(::add)
            externalAppFiles("me.rerere.rikkahub.debug")?.let(::add)
            externalAppFiles("me.rerere.rikkahub")?.let(::add)
            externalAppCache("me.rerere.rikkahub.debug")?.let(::add)
            externalAppCache("me.rerere.rikkahub")?.let(::add)
            add(File(context.filesDir, "rphub"))
            add(context.cacheDir)
            add(Environment.getExternalStorageDirectory())
        }.filter { it.exists() }

        val seen = HashSet<String>()
        val result = mutableListOf<LocalImportCandidate>()
        val deadline = System.currentTimeMillis() + TIME_BUDGET_MS
        var visited = 0
        for (root in roots) {
            walk(root, 0, seen, result, deadline) { visited++ }
            if (result.size >= MAX_CANDIDATES || visited >= MAX_VISITED_FILES) break
        }
        return result.sortedWith(compareByDescending<LocalImportCandidate> { it.file.lastModified() })
            .take(MAX_CANDIDATES)
    }

    private fun walk(
        dir: File,
        depth: Int,
        seen: HashSet<String>,
        out: MutableList<LocalImportCandidate>,
        deadline: Long,
        onVisit: () -> Unit,
    ) {
        if (depth > MAX_DEPTH || out.size >= MAX_CANDIDATES) return
        if (System.currentTimeMillis() > deadline) return
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (child in children) {
            if (out.size >= MAX_CANDIDATES) return
            if (System.currentTimeMillis() > deadline) return
            if (child.isDirectory) {
                if (child.name.startsWith(".")) continue
                walk(child, depth + 1, seen, out, deadline, onVisit)
                continue
            }
            onVisit()
            val lowerName = child.name.lowercase()
            val isSnapshotName = lowerName == "luzzyrp_snapshot.json" || lowerName == "luzzyri_snapshot.json"
            val isDatabaseName = lowerName in databaseNames
            if (!archivePattern.matches(lowerName) && lowerName !in settingsNames && !isSnapshotName && !isDatabaseName) continue
            if (child.length() <= 0L || child.length() > MAX_FILE_BYTES) continue
            val path = child.absolutePath
            if (!seen.add(path)) continue
            val kind = when {
                isSnapshotName -> CandidateKind.RP_HUB_SNAPSHOT
                isDatabaseName || looksLikeSqlite(child) -> CandidateKind.DATABASE
                lowerName.endsWith(".zip") -> CandidateKind.BACKUP_ZIP
                lowerName.endsWith(".json") && looksLikeSnapshot(child) -> CandidateKind.RP_HUB_SNAPSHOT
                lowerName.endsWith(".json") -> CandidateKind.SETTINGS_JSON
                else -> continue
            }
            out += LocalImportCandidate(
                source = if (kind == CandidateKind.RP_HUB_SNAPSHOT || kind == CandidateKind.DATABASE) {
                    detectSnapshotSource(child)
                } else {
                    detectSource(child)
                },
                file = child,
                kind = kind,
                fingerprint = fingerprint(child),
            )
        }
    }

    fun looksLikeSqlite(file: File): Boolean {
        if (!file.name.lowercase().endsWith(".db")) return false
        return runCatching {
            file.inputStream().use { input ->
                val header = input.readNBytes(16)
                header.size == 16 && String(header, 0, 15, Charsets.US_ASCII) == "SQLite format 3"
            }
        }.getOrDefault(false)
    }

    fun scanTree(context: Context, treeUri: Uri): List<TreeImportCandidate> {
        val root = DocumentsContract.buildChildDocumentsUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri),
        )
        val result = mutableListOf<TreeImportCandidate>()
        val deadline = System.currentTimeMillis() + TIME_BUDGET_MS
        var visited = 0
        fun walk(dir: Uri, depth: Int) {
            if (depth > MAX_DEPTH || result.size >= MAX_CANDIDATES) return
            if (System.currentTimeMillis() > deadline) return
            val columns = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
            )
            val children = runCatching {
                context.contentResolver.query(dir, columns, null, null, null)?.use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            add(
                                TreeChild(
                                    id = cursor.getString(0),
                                    name = cursor.getString(1).orEmpty(),
                                    mime = cursor.getString(2).orEmpty(),
                                    size = cursor.getLong(3),
                                )
                            )
                        }
                    }
                }.orEmpty()
            }.getOrDefault(emptyList())
            for (child in children) {
                if (result.size >= MAX_CANDIDATES || visited >= MAX_VISITED_FILES) return
                if (System.currentTimeMillis() > deadline) return
                val id = child.id
                val name = child.name
                val mime = child.mime
                val size = child.size
                val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (!name.startsWith(".")) walk(
                        DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, id),
                        depth + 1,
                    )
                    continue
                }
                visited++
                val lower = name.lowercase()
                val isSnapshot = lower == "luzzyrp_snapshot.json" || lower == "luzzyri_snapshot.json"
                val isDb = lower in databaseNames
                if (!isSnapshot && !isDb && !archivePattern.matches(lower) && lower !in settingsNames) continue
                if (size <= 0L || size > MAX_FILE_BYTES) continue
                val kind = when {
                    isSnapshot -> CandidateKind.RP_HUB_SNAPSHOT
                    isDb -> CandidateKind.DATABASE
                    lower.endsWith(".zip") -> CandidateKind.BACKUP_ZIP
                    else -> CandidateKind.SETTINGS_JSON
                }
                result += TreeImportCandidate(
                    source = sourceOfForTest(childUri.toString(), name),
                    uri = childUri,
                    name = name,
                    size = size,
                    kind = kind,
                )
            }
        }
        walk(root, 0)
        return result.sortedByDescending { it.size }.take(MAX_CANDIDATES)
    }

    private data class TreeChild(
        val id: String,
        val name: String,
        val mime: String,
        val size: Long,
    )

    private fun detectSource(file: File): LocalImportSource {
        val path = file.absolutePath.lowercase()
        return when {
            "luzzyrp.rikkahub" in path || "luzzyri" in path -> LocalImportSource.LUZZYRI
            "rikkahub" in path || "rikka_hub" in path -> LocalImportSource.RIKKAHUB
            "luzzyrp" in path || "rp-hub" in path || "rphub" in path -> LocalImportSource.LUZZYRP
            else -> LocalImportSource.RIKKAHUB
        }
    }

    private fun detectSnapshotSource(file: File): LocalImportSource {
        val path = file.absolutePath.lowercase()
        return when {
            file.name.lowercase() == "luzzyri_snapshot.json" -> LocalImportSource.LUZZYRI
            file.name.lowercase() in databaseNames -> LocalImportSource.LUZZYRI
            "luzzyrp.rikkahub" in path || "luzzyri" in path -> LocalImportSource.LUZZYRI
            "luzzyrp" in path || "rp-hub" in path -> LocalImportSource.LUZZYRP
            else -> LocalImportSource.RIKKAHUB
        }
    }

    private fun externalAppFiles(packageName: String): File? {
        val root = Environment.getExternalStorageDirectory()
        return File(File(File(root, "Android"), "data"), packageName)
            .resolve("files")
            .takeIf { it.isDirectory }
    }

    private fun externalAppCache(packageName: String): File? {
        val root = Environment.getExternalStorageDirectory()
        return File(File(File(root, "Android"), "data"), packageName)
            .resolve("cache")
            .takeIf { it.isDirectory }
    }

    private fun fingerprint(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(file.name.toByteArray())
        digest.update(file.length().toString().toByteArray())
        digest.update(file.lastModified().toString().toByteArray())
        return digest.digest().joinToString("") { "%02x".format(it) }.take(32)
    }

    private fun displayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
