package me.rerere.rikkahub.ui.pages.extensions.workspace

import me.rerere.workspace.WorkspaceFileEntry

/**
 * 工作区文件的粗略分类, 用于决定点击文件时的行为:
 * - TEXT / IMAGE: 应用内预览
 * - PDF / WORD / SPREADSHEET / PRESENTATION / AUDIO / VIDEO: 应用内预览页
 * - OTHER: 交给系统应用打开
 */
enum class WorkspaceFileType {
    TEXT, IMAGE, PDF, WORD, SPREADSHEET, PRESENTATION, AUDIO, VIDEO, OTHER
}

private val IMAGE_EXTENSIONS = setOf(
    "png", "jpg", "jpeg", "gif", "webp", "bmp", "svg", "heic", "heif", "avif", "ico", "tif", "tiff",
)

private val TEXT_EXTENSIONS = setOf(
    "txt", "md", "markdown", "json", "json5", "jsonl", "ndjson", "xml", "xhtml", "yaml", "yml",
    "toml", "ini", "conf", "cfg", "properties", "env", "log", "html", "htm", "css", "scss", "sass", "less",
    "js", "mjs", "cjs", "ts", "tsx", "jsx", "kt", "kts", "java", "py", "rb", "go", "rs", "c", "h",
    "cpp", "hpp", "cc", "cs", "swift", "sh", "bash", "zsh", "gradle", "sql", "gitignore",
    "dockerfile", "lua", "php", "pl", "r", "dart", "vue", "svelte", "gql", "graphql", "proto",
    "diff", "patch", "srt", "vtt", "tex", "latex", "bib", "cls", "sty",
)

private val PDF_EXTENSIONS = setOf("pdf")
private val WORD_EXTENSIONS = setOf("docx", "doc", "odt", "rtf")
private val SPREADSHEET_EXTENSIONS = setOf("xlsx", "xls", "ods", "csv", "tsv")
private val PRESENTATION_EXTENSIONS = setOf("pptx", "ppt", "odp")
private val AUDIO_EXTENSIONS = setOf("mp3", "wav", "flac", "aac", "m4a", "ogg", "opus", "aiff", "wma")
private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "mov", "webm", "avi", "m4v", "3gp", "ts")

fun WorkspaceFileEntry.detectFileType(): WorkspaceFileType {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when {
        ext.isEmpty() -> WorkspaceFileType.OTHER
        ext in IMAGE_EXTENSIONS -> WorkspaceFileType.IMAGE
        ext in PDF_EXTENSIONS -> WorkspaceFileType.PDF
        ext in WORD_EXTENSIONS -> WorkspaceFileType.WORD
        ext in SPREADSHEET_EXTENSIONS -> WorkspaceFileType.SPREADSHEET
        ext in PRESENTATION_EXTENSIONS -> WorkspaceFileType.PRESENTATION
        ext in AUDIO_EXTENSIONS -> WorkspaceFileType.AUDIO
        ext in VIDEO_EXTENSIONS -> WorkspaceFileType.VIDEO
        ext in TEXT_EXTENSIONS -> WorkspaceFileType.TEXT
        else -> WorkspaceFileType.OTHER
    }
}

fun String.previewFileType(): WorkspaceFileType {
    val ext = substringAfterLast('.', "").lowercase()
    return when {
        ext.isEmpty() -> WorkspaceFileType.OTHER
        ext in IMAGE_EXTENSIONS -> WorkspaceFileType.IMAGE
        ext in PDF_EXTENSIONS -> WorkspaceFileType.PDF
        ext in WORD_EXTENSIONS -> WorkspaceFileType.WORD
        ext in SPREADSHEET_EXTENSIONS -> WorkspaceFileType.SPREADSHEET
        ext in PRESENTATION_EXTENSIONS -> WorkspaceFileType.PRESENTATION
        ext in AUDIO_EXTENSIONS -> WorkspaceFileType.AUDIO
        ext in VIDEO_EXTENSIONS -> WorkspaceFileType.VIDEO
        ext in TEXT_EXTENSIONS -> WorkspaceFileType.TEXT
        else -> WorkspaceFileType.OTHER
    }
}
