package me.rerere.rikkahub.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import me.rerere.rikkahub.R

private const val INTRO_DURATION_MS = 1_650
private const val REVEAL_DURATION_MS = 420

private val introEasing = CubicBezierEasing(0.22f, 0f, 0f, 1f)
private val revealEasing = CubicBezierEasing(0.3f, 0f, 0f, 1f)

@Composable
fun LuzzyLaunchExperience(
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        content()
        return
    }

    var introFinished by rememberSaveable { mutableStateOf(false) }
    var contentVisible by rememberSaveable { mutableStateOf(false) }
    var overlayVisible by rememberSaveable { mutableStateOf(true) }
    val introProgress = remember { Animatable(if (introFinished) 1f else 0f) }
    val revealProgress = remember { Animatable(if (introFinished) 1f else 0f) }

    LaunchedEffect(introProgress) {
        if (!introFinished) {
            withFrameNanos { }
            delay(60)
            introProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = INTRO_DURATION_MS,
                    easing = LinearEasing,
                ),
            )
            introFinished = true
            contentVisible = true
        }
    }

    LaunchedEffect(contentVisible) {
        if (contentVisible && overlayVisible) {
            withFrameNanos { }
            delay(60)
            revealProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = REVEAL_DURATION_MS,
                    easing = revealEasing,
                ),
            )
            overlayVisible = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (contentVisible) {
            content()
        }

        if (overlayVisible) {
            LuzzyLaunchScene(
                introProgress = introProgress.value,
                revealProgress = revealProgress.value,
            )
        }
    }
}

@Composable
private fun LuzzyLaunchScene(
    introProgress: Float,
    revealProgress: Float,
) {
    val colorScheme = MaterialTheme.colorScheme
    val arrival = phase(introProgress, start = 0f, end = 0.2f)
    val titleReveal = phase(introProgress, start = 0.24f, end = 0.52f)
    val accentReveal = phase(introProgress, start = 0.18f, end = 0.56f)
    val finalFade = 1f - phase(revealProgress, start = 0f, end = 0.82f)
    val imageScale = (0.945f + 0.055f * arrival) * (1f + 0.025f * revealProgress)
    val cardShape = RoundedCornerShape(40.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .background(colorScheme.background),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val focus = Offset(size.width * 0.5f, size.height * 0.43f)
            val primaryGlowRadius = size.minDimension * 0.76f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colorScheme.primary.copy(alpha = 0.105f * accentReveal),
                        colorScheme.primary.copy(alpha = 0.025f * accentReveal),
                        Color.Transparent,
                    ),
                    center = focus,
                    radius = primaryGlowRadius,
                ),
                radius = primaryGlowRadius,
                center = focus,
            )

            val warmGlowCenter = Offset(size.width * 0.74f, size.height * 0.6f)
            val warmGlowRadius = size.minDimension * 0.62f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colorScheme.secondary.copy(alpha = 0.055f * accentReveal),
                        Color.Transparent,
                    ),
                    center = warmGlowCenter,
                    radius = warmGlowRadius,
                ),
                radius = warmGlowRadius,
                center = warmGlowCenter,
            )

            val reveal = phase(revealProgress, start = 0f, end = 1f)
            if (reveal > 0f) {
                val revealCenter = Offset(
                    x = size.width * 0.5f,
                    y = size.height * 0.5f - size.minDimension * 0.075f,
                )
                val farthestCorner = hypot(
                    max(revealCenter.x, size.width - revealCenter.x),
                    max(revealCenter.y, size.height - revealCenter.y),
                )
                val revealRadius = farthestCorner * 1.05f * reveal
                val feather = 22.dp.toPx()

                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            0.92f to Color.Transparent,
                            0.975f to colorScheme.primary.copy(alpha = 0.11f * (1f - reveal)),
                            1f to Color.Transparent,
                        ),
                        center = revealCenter,
                        radius = revealRadius + feather,
                    ),
                    radius = revealRadius + feather,
                    center = revealCenter,
                )
                drawCircle(
                    color = Color.Transparent,
                    radius = revealRadius,
                    center = revealCenter,
                    blendMode = BlendMode.Clear,
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = (-14).dp)
                .graphicsLayer { alpha = finalFade },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier.size(238.dp),
                contentAlignment = Alignment.Center,
            ) {
                LaunchHalo(
                    introProgress = introProgress,
                    revealProgress = revealProgress,
                )

                Image(
                    painter = painterResource(R.mipmap.ic_launcher_foreground),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .offset(y = 5.dp * (1f - arrival))
                        .graphicsLayer {
                            scaleX = imageScale
                            scaleY = imageScale
                        }
                        .size(150.dp)
                        .shadow(
                            elevation = 24.dp,
                            shape = cardShape,
                            ambientColor = colorScheme.primary.copy(alpha = 0.2f),
                            spotColor = colorScheme.secondary.copy(alpha = 0.14f),
                        )
                        .clip(cardShape)
                        .background(colorScheme.surfaceContainerLow, cardShape)
                        .border(1.dp, colorScheme.outline.copy(alpha = 0.18f), cardShape),
                )
            }

            Spacer(Modifier.height(17.dp))

            Text(
                text = "LuzzyRi",
                color = colorScheme.onBackground,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Medium,
                letterSpacing = (1.1f - 0.55f * titleReveal).sp,
                modifier = Modifier
                    .offset(y = 9.dp * (1f - titleReveal))
                    .graphicsLayer { alpha = titleReveal },
            )
        }
    }
}

@Composable
private fun LaunchHalo(
    introProgress: Float,
    revealProgress: Float,
) {
    val colorScheme = MaterialTheme.colorScheme
    val fadeIn = phase(introProgress, start = 0.06f, end = 0.3f)
    val arcProgress = phase(introProgress, start = 0.08f, end = 0.44f)
    val exitFade = 1f - phase(revealProgress, start = 0f, end = 0.7f)

    Canvas(Modifier.fillMaxSize()) {
        val center = this.center
        val haloRadius = size.minDimension * 0.47f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    colorScheme.primary.copy(alpha = 0.095f * fadeIn),
                    colorScheme.tertiary.copy(alpha = 0.025f * fadeIn),
                    Color.Transparent,
                ),
                center = center,
                radius = haloRadius,
            ),
            radius = haloRadius,
            center = center,
        )

        val arcRadius = size.minDimension * 0.445f
        val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
        val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
        val arcStart = 208f
        val arcSweep = 150f * arcProgress
        val arcAlpha = fadeIn * exitFade
        val arcBrush = Brush.sweepGradient(
            colors = listOf(
                colorScheme.primary.copy(alpha = 0f),
                colorScheme.primary.copy(alpha = 0.7f),
                colorScheme.tertiary.copy(alpha = 0.5f),
                colorScheme.secondary.copy(alpha = 0f),
            ),
            center = center,
        )

        drawArc(
            brush = arcBrush,
            startAngle = arcStart,
            sweepAngle = arcSweep,
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            alpha = arcAlpha,
            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
        )

        if (arcSweep > 1f) {
            val headAngle = Math.toRadians((arcStart + arcSweep).toDouble())
            val headCenter = Offset(
                x = center.x + cos(headAngle).toFloat() * arcRadius,
                y = center.y + sin(headAngle).toFloat() * arcRadius,
            )
            drawCircle(
                color = colorScheme.tertiary.copy(alpha = 0.84f * arcAlpha),
                radius = 2.dp.toPx(),
                center = headCenter,
            )
        }
    }
}

private fun phase(
    progress: Float,
    start: Float,
    end: Float,
): Float = introEasing.transform(
    ((progress - start) / (end - start)).coerceIn(0f, 1f),
)
