package me.rerere.rikkahub.ui.pages.preview

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.ui.components.ui.ImagePreviewDialog
import java.io.File

internal const val MAX_PREVIEW_IMAGE_SIZE = 4096

internal fun imageSampleSize(width: Int, height: Int, maxSize: Int = MAX_PREVIEW_IMAGE_SIZE): Int {
    require(width > 0 && height > 0 && maxSize > 0)
    var sample = 1
    while (width / sample > maxSize || height / sample > maxSize) sample *= 2
    return sample
}

@Composable
fun ImagePreview(file: File, modifier: Modifier = Modifier) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, file) {
        value = withIo {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                file.inputStream().use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null
                else file.inputStream().use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                        inSampleSize = imageSampleSize(bounds.outWidth, bounds.outHeight)
                    })
                }
            }.getOrNull()
        }
    }
    var expanded by remember(file) { mutableStateOf(false) }
    Box(modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = file.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().clickable { expanded = true },
            )
        } ?: PreviewLoading()
    }
    if (expanded) ImagePreviewDialog(images = listOf(file.absolutePath)) { expanded = false }
}
