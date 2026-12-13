package me.rerere.rikkahub.ui.pages.preview

import android.content.Intent
import android.media.audiofx.AudioEffect
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.scale
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.MusicNote03
import me.rerere.hugeicons.stroke.Pause
import me.rerere.hugeicons.stroke.Play
import me.rerere.hugeicons.stroke.ArrowTurnBackward
import me.rerere.hugeicons.stroke.Forward02
import me.rerere.hugeicons.stroke.VolumeHigh
import me.rerere.rikkahub.utils.fileSizeToString
import java.io.File

@Composable
fun AudioPreview(preview: PreviewFile, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = remember(preview.file) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(preview.uri ?: android.net.Uri.fromFile(preview.file)))
            prepare()
        }
    }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var error by remember { mutableStateOf<String?>(null) }
    val reducedMotion = remember { !android.animation.ValueAnimator.areAnimatorsEnabled() }
    val pressScale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val playInteractions = remember { MutableInteractionSource() }
    LaunchedEffect(playInteractions, reducedMotion) {
        playInteractions.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> pressScale.snapTo(0.94f)
                is PressInteraction.Release, is PressInteraction.Cancel -> scope.launch {
                    if (reducedMotion) pressScale.snapTo(1f)
                    else pressScale.animateTo(1f, spring(stiffness = 700f, dampingRatio = 0.35f))
                }
                else -> Unit
            }
        }
    }
    val waveform = remember(preview.displayName) { pseudoWaveform(preview.displayName) }
    val glow = if (playing && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "audioGlow")
        val alpha by transition.animateFloat(
            initialValue = 0.10f,
            targetValue = 0.18f,
            animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Reverse),
            label = "audioGlowAlpha",
        )
        alpha
    } else 0f
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) duration = player.duration.coerceAtLeast(0)
            }
            override fun onPlayerError(playbackError: PlaybackException) { error = playbackError.errorCodeName }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener); player.release() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
    LaunchedEffect(player, playing) {
        while (playing) {
            position = player.currentPosition.coerceAtLeast(0)
            duration = player.duration.coerceAtLeast(0)
            kotlinx.coroutines.delay(250)
        }
    }
    if (error != null) {
        Column(
            modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("无法播放：$error", style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = { context.openPreviewExternally(preview.file, preview.mime, preview.uri) }) { Text(OPEN_WITH_OTHER_APPS) }
        }
        return
    }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Color.Transparent,
            modifier = Modifier.fillMaxWidth().height(220.dp),
        ) {
            Box(
                Modifier.background(Brush.linearGradient(listOf(
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.surfaceContainerHigh,
                ))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(HugeIcons.MusicNote03, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Text(preview.displayName, style = MaterialTheme.typography.titleLarge)
        Text("${position.formatTime()} / ${duration.formatTime()}", style = MaterialTheme.typography.bodyMedium)
        val playedBars = if (duration > 0) (position * 64 / duration).toInt() else 0
        Row(
            Modifier.fillMaxWidth().height(64.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            waveform.forEachIndexed { index, height ->
                val color by animateColorAsState(
                    if (index < playedBars) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    animationSpec = tween(120), label = "waveBar",
                )
                Box(Modifier.weight(1f).height(height.dp).background(color, RoundedCornerShape(2.dp)))
            }
        }
        Slider(
            value = position.toFloat(),
            onValueChange = { position = it.toLong(); player.seekTo(position) },
            valueRange = 0f..duration.toFloat().coerceAtLeast(1f),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0)) }) {
                Icon(HugeIcons.ArrowTurnBackward, "后退 10 秒")
            }
            val toggle = { if (player.isPlaying) player.pause() else player.play() }
            Box(contentAlignment = Alignment.Center) {
                if (glow > 0f) {
                    Box(
                        Modifier.size(96.dp).background(
                            Brush.radialGradient(
                                listOf(MaterialTheme.colorScheme.primary.copy(alpha = glow), Color.Transparent),
                            ),
                            CircleShape,
                        ),
                    )
                }
                FilledIconButton(
                    onClick = { toggle() },
                    interactionSource = playInteractions,
                    modifier = Modifier.size(68.dp).scale(pressScale.value),
                ) {
                    Icon(if (playing) HugeIcons.Pause else HugeIcons.Play, if (playing) "暂停" else "播放", Modifier.size(32.dp))
                }
            }
            IconButton(onClick = { player.seekTo(player.currentPosition + 10_000) }) {
                Icon(HugeIcons.Forward02, "前进 10 秒")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.5f, 1f, 1.5f, 2f).forEach { value ->
                TextButton(onClick = { speed = value; player.setPlaybackSpeed(value) }) {
                    Text("${value}x", color = if (speed == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        TextButton(onClick = {
            val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, player.audioSessionId)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            }
            runCatching { context.startActivity(intent) }.onFailure { context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }
        }) {
            Icon(HugeIcons.VolumeHigh, null, Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text("系统均衡器")
        }
        Text(
            "${preview.sizeBytes.fileSizeToString()}${if (preview.readOnly) " · 大于 2 MB，只读预览" else ""}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

internal fun pseudoWaveform(name: String): List<Int> = List(64) { index ->
    var value = name.hashCode() + index * 0x9E3779B9
    value = (value xor (value ushr 16)) * 0x85EBCA6B.toInt()
    value = (value xor (value ushr 13)) * 0xC2B2AE35.toInt()
    12 + ((value xor (value ushr 16)).ushr(1) % 45).toInt()
}

private fun Long.formatTime(): String {
    val seconds = this / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
