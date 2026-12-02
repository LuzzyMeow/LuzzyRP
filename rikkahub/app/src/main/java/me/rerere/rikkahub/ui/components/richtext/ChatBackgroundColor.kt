package me.rerere.rikkahub.ui.components.richtext

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Avatar
import java.io.File
import java.util.Base64

internal val LocalChatBackgroundColor = staticCompositionLocalOf<Color?> { null }

@Composable
fun rememberChatBackgroundColor(assistant: Assistant): Color {
    val context = LocalContext.current
    val base = MaterialTheme.colorScheme.background
    val background = assistant.background
        ?: (assistant.avatar as? Avatar.Image)?.url?.takeIf { assistant.useAvatarAsBackground }
    if (background == null || assistant.useGradientBackground) return base

    val sampled by produceState<Color?>(initialValue = null, background) {
        value = withContext(Dispatchers.IO) {
            sampleAverageColor(context, background)
        }
    }
    return sampled?.let {
        compositeBackground(
            base = base,
            image = it,
            imageAlpha = assistant.backgroundOpacity.coerceIn(0f, 1f),
        )
    } ?: base
}

private fun compositeBackground(
    base: Color,
    image: Color,
    imageAlpha: Float,
): Color {
    val overlayAlpha = 0.35f
    val imageWeight = imageAlpha
    val baseWeight = 1f - imageAlpha
    return Color(
        red = base.red * overlayAlpha + (image.red * imageWeight + base.red * baseWeight) * (1f - overlayAlpha),
        green = base.green * overlayAlpha + (image.green * imageWeight + base.green * baseWeight) * (1f - overlayAlpha),
        blue = base.blue * overlayAlpha + (image.blue * imageWeight + base.blue * baseWeight) * (1f - overlayAlpha),
        alpha = 1f,
    )
}

private fun sampleAverageColor(context: Context, model: String): Color? {
    val stream = openImage(context, model) ?: return null
    return stream.use { input ->
        val options = BitmapFactory.Options().apply {
            inSampleSize = 16
        }
        val bitmap = BitmapFactory.decodeStream(input, null, options) ?: return@use null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)

        var red = 0.0
        var green = 0.0
        var blue = 0.0
        var weight = 0.0
        pixels.forEach { pixel ->
            val alpha = ((pixel ushr 24) and 0xFF) / 255.0
            if (alpha < 0.05) return@forEach
            red += ((pixel shr 16) and 0xFF) * alpha
            green += ((pixel shr 8) and 0xFF) * alpha
            blue += (pixel and 0xFF) * alpha
            weight += alpha
        }
        bitmap.recycle()
        if (weight <= 0.0) {
            null
        } else {
            Color(
                red = (red / weight / 255.0).toFloat(),
                green = (green / weight / 255.0).toFloat(),
                blue = (blue / weight / 255.0).toFloat(),
            )
        }
    }
}

private fun openImage(context: Context, model: String): java.io.InputStream? {
    if (model.startsWith("data:image/", ignoreCase = true)) {
        val encoded = model.substringAfter("base64,", "")
        if (encoded.isBlank()) return null
        return runCatching {
            Base64.getDecoder().decode(encoded.filterNot { it.isWhitespace() }).inputStream()
        }.getOrNull()
    }

    val uri = runCatching { Uri.parse(model) }.getOrNull() ?: return null
    return when (uri.scheme?.lowercase()) {
        "content" -> context.contentResolver.openInputStream(uri)
        "file" -> uri.path?.let { runCatching { File(it).inputStream() }.getOrNull() }
        null -> runCatching { File(model).inputStream() }.getOrNull()
        else -> null
    }
}
