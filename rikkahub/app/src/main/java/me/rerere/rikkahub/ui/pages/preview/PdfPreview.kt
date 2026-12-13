package me.rerere.rikkahub.ui.pages.preview

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private class PdfPageCache(maxSize: Int = 4) : android.util.LruCache<Int, Bitmap>(maxSize) {
    override fun entryRemoved(evicted: Boolean, key: Int, oldValue: Bitmap, newValue: Bitmap?) {
        if (evicted && !oldValue.isRecycled) oldValue.recycle()
    }
}

@Composable
fun PdfPreview(file: File, modifier: Modifier = Modifier, onOpenExternal: (() -> Unit)? = null) {
    val cache = remember { PdfPageCache() }
    val rendererState = produceState<Result<PdfRenderer>?>(initialValue = null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                runCatching { PdfRenderer(descriptor) }
                    .onFailure { descriptor.close() }
                    .getOrThrow()
            }
        }
    }
    val renderer = rendererState.value?.getOrNull()
    DisposableEffect(rendererState.value) {
        onDispose {
            renderer?.close()
            cache.evictAll()
        }
    }
    if (rendererState.value?.isFailure == true) {
        val error = rendererState.value?.exceptionOrNull()
        PreviewError(
            if (error is SecurityException) "加密 PDF 暂不支持应用内预览"
            else "PDF 无法解析，文件可能已损坏",
            onOpenExternal,
        )
        return
    }
    if (renderer == null) {
        PreviewLoading()
        return
    }
    val pagerState = rememberPagerState { renderer.pageCount }
    val bitmaps = remember { mutableStateMapOf<Int, Bitmap>() }
    val mutex = remember { Mutex() }
    var viewportWidth by remember { mutableStateOf(0) }
    var viewportHeight by remember { mutableStateOf(0) }
    LaunchedEffect(pagerState.currentPage, renderer, viewportWidth) {
        if (viewportWidth <= 0) return@LaunchedEffect
        val targets = ((pagerState.currentPage - 1)..(pagerState.currentPage + 1))
            .filter { it in 0 until renderer.pageCount }
        withContext(Dispatchers.IO) {
            mutex.withLock {
                targets.forEach { page ->
                    if (bitmaps.containsKey(page) || cache[page]?.isRecycled == false) return@forEach
                    val requestedWidth = (viewportWidth * 2).coerceAtMost(2048)
                    runCatching {
                        renderer.openPage(page).use { pdfPage ->
                            val scale = minOf(1f, 4096f / (requestedWidth.toFloat() * pdfPage.height / pdfPage.width))
                            val width = (requestedWidth * scale).toInt().coerceAtLeast(1)
                            val height = (width.toFloat() * pdfPage.height / pdfPage.width).roundToInt().coerceIn(1, 4096)
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            pdfPage.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            cache.put(page, bitmap)
                            bitmaps[page] = bitmap
                        }
                    }
                }
            }
        }
        cache.snapshot().keys.filter { it !in targets }.forEach { key ->
            bitmaps.remove(key)
            cache.remove(key)
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .onSizeChanged { viewportWidth = it.width; viewportHeight = it.height },
    ) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val scope = rememberCoroutineScope()
            val animatedScale = remember(page) { Animatable(1f) }
            var offset by remember(page) { mutableStateOf(Offset.Zero) }
            val animatedOffsetX = remember(page) { Animatable(0f) }
            val animatedOffsetY = remember(page) { Animatable(0f) }
            val viewport = IntSize(viewportWidth, viewportHeight)
            val reducedMotion = remember { !android.animation.ValueAnimator.areAnimatorsEnabled() }
            LaunchedEffect(offset, animatedScale.value, viewport) {
                val maxX = viewport.width * (animatedScale.value - 1f) / 2f
                val maxY = viewport.height * (animatedScale.value - 1f) / 2f
                val boundedX = offset.x.coerceIn(-maxX, maxX)
                val boundedY = offset.y.coerceIn(-maxY, maxY)
                if (boundedX != offset.x || boundedY != offset.y) {
                    offset = Offset(boundedX, boundedY)
                    if (reducedMotion) {
                        animatedOffsetX.snapTo(boundedX)
                        animatedOffsetY.snapTo(boundedY)
                    } else {
                        animatedOffsetX.animateTo(boundedX, spring(dampingRatio = 0.75f, stiffness = 500f))
                        animatedOffsetY.animateTo(boundedY, spring(dampingRatio = 0.75f, stiffness = 500f))
                    }
                } else if (!animatedOffsetX.isRunning && !animatedOffsetY.isRunning) {
                    animatedOffsetX.snapTo(boundedX)
                    animatedOffsetY.snapTo(boundedY)
                }
            }
            val bitmap = bitmaps[page]
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (bitmap != null && !bitmap.isRecycled) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "PDF 第 ${page + 1} 页",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                            .graphicsLayer {
                                scaleX = animatedScale.value
                                scaleY = animatedScale.value
                                translationX = animatedOffsetX.value
                                translationY = animatedOffsetY.value
                                transformOrigin = TransformOrigin.Center
                            }
                            .pointerInput(page, viewport) {
                                detectTransformGestures { _: Offset, panChange: Offset, zoomChange: Float, _: Float ->
                                    scope.launch {
                                        animatedScale.snapTo((animatedScale.value * zoomChange).coerceIn(1f, 4f))
                                    }
                                    offset += panChange
                                }
                            }
                            .pointerInput(page, reducedMotion) {
                                detectTapGestures(onDoubleTap = {
                                    val target = if (animatedScale.value > 1.5f) 1f else 2.5f
                                    scope.launch {
                                        if (target == 1f) offset = Offset.Zero
                                        if (reducedMotion) animatedScale.snapTo(target)
                                        else animatedScale.animateTo(target, spring(dampingRatio = 0.65f, stiffness = 700f))
                                    }
                                })
                            },
                    )
                } else {
                    PreviewLoading()
                }
            }
        }
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp),
        ) {
            Text(
                "${pagerState.currentPage + 1} / ${renderer.pageCount}",
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
