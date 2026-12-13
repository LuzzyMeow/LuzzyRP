package me.rerere.rikkahub.ui.pages.preview

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.ui.context.Navigator
import java.io.File

const val OPEN_WITH_OTHER_APPS = "用其他应用打开"

fun Context.openPreviewExternally(uri: Uri, mime: String, fallbackUri: Uri? = null): Boolean {
    val candidates = listOfNotNull(uri, fallbackUri).distinct()
    for (candidate in candidates) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(candidate, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(intent, OPEN_WITH_OTHER_APPS))
            return true
        } catch (_: ActivityNotFoundException) {
            // content URI may outlive a provider grant; retry with the copied file below.
        } catch (_: SecurityException) {
        }
    }
    Toast.makeText(this, OPEN_WITH_OTHER_APPS, Toast.LENGTH_SHORT).show()
    return false
}

fun Context.openPreviewExternally(file: File, mime: String = mimeOf(file.name), originalUri: Uri? = null): Boolean {
    val uri = runCatching { FileProvider.getUriForFile(this, "$packageName.fileprovider", file) }.getOrNull()
    return if (uri != null) openPreviewExternally(uri, mime, originalUri)
    else originalUri?.let { openPreviewExternally(it, mime) } ?: false
}

fun Context.sharePreviewExternally(file: File, mime: String, originalUri: Uri? = null): Boolean {
    val uri = runCatching { FileProvider.getUriForFile(this, "$packageName.fileprovider", file) }
        .getOrElse { originalUri }
    if (uri == null) return false
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return try {
        startActivity(Intent.createChooser(intent, "分享文件"))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

suspend fun Context.openChatPreview(
    navController: Navigator,
    repository: PreviewRepository,
    url: String,
    displayName: String,
    mime: String,
) {
    val source = PreviewSource.Local(url, displayName, mime)
    val preview = try {
        repository.materialize(source)
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
    if (preview != null && preview.type != me.rerere.rikkahub.ui.pages.extensions.workspace.WorkspaceFileType.OTHER) {
        navController.navigate(Screen.LocalFilePreview(preview.file.absolutePath, preview.displayName, preview.mime))
    } else {
        val file = if (url.startsWith('/')) File(url).takeIf { it.isFile } else null
        if (file != null) openPreviewExternally(file, mime.ifBlank { mimeOf(displayName) })
        else openPreviewExternally(Uri.parse(url), mime.ifBlank { mimeOf(displayName) })
    }
}

fun mimeOf(name: String): String = MimeTypeMap.getSingleton()
    .getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
