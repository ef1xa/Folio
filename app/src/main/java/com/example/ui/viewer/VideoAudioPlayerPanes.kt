package com.example.ui.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.example.model.FileItem
import com.example.model.formatFileSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

private val PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

private data class AudioTrackMetadata(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val bitrateKbps: Int? = null,
    val albumArt: Bitmap? = null,
)

@Composable
fun VideoPlayerPane(
    item: FileItem,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    var isPlaying by remember(item.path) { mutableStateOf(false) }
    var isBuffering by remember(item.path) { mutableStateOf(true) }
    var isEnded by remember(item.path) { mutableStateOf(false) }
    var positionMs by remember(item.path) { mutableLongStateOf(0L) }
    var durationMs by remember(item.path) { mutableLongStateOf(0L) }
    var isScrubbing by remember(item.path) { mutableStateOf(false) }
    var scrubPositionMs by remember(item.path) { mutableLongStateOf(0L) }
    var videoWidth by remember(item.path) { mutableIntStateOf(0) }
    var videoHeight by remember(item.path) { mutableIntStateOf(0) }
    var errorMessage by remember(item.path) { mutableStateOf<String?>(null) }

    var showControls by remember(item.path) { mutableStateOf(true) }
    var pinchZoomEnabled by remember(item.path) { mutableStateOf(true) }
    var fillScreenMode by remember(item.path) { mutableStateOf(false) }
    var zoomScale by remember(item.path) { mutableFloatStateOf(1f) }
    var panOffset by remember(item.path) { mutableStateOf(Offset.Zero) }
    var speedIndex by remember(item.path) { mutableIntStateOf(2) } // 1.0x
    var isLooping by remember(item.path) { mutableStateOf(false) }
    var isMuted by remember(item.path) { mutableStateOf(false) }

    val latestPinchEnabled by rememberUpdatedState(pinchZoomEnabled)

    val exoPlayer = remember(item.path) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(item.file)))
            prepare()
            playWhenReady = true
        }
    }

    var attachedTextureView by remember(item.path) { mutableStateOf<TextureView?>(null) }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                isEnded = playbackState == Player.STATE_ENDED
                if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                    val dur = exoPlayer.duration
                    if (dur > 0L) durationMs = dur
                }
                if (playbackState == Player.STATE_ENDED) {
                    showControls = true
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoWidth = videoSize.width
                    videoHeight = videoSize.height
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                errorMessage = error.localizedMessage ?: "Unable to play this video format."
                isBuffering = false
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            attachedTextureView?.let { exoPlayer.clearVideoTextureView(it) }
            exoPlayer.release()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        }
    }

    // Poll playback position smoothly
    LaunchedEffect(exoPlayer, isPlaying, isScrubbing) {
        while (isActive) {
            if (!isScrubbing) {
                val dur = exoPlayer.duration
                if (dur > 0L) durationMs = dur
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            }
            delay(if (isPlaying) 120L else 300L)
        }
    }

    // Auto-hide controls while playing
    LaunchedEffect(showControls, isPlaying, isScrubbing) {
        if (showControls && isPlaying && !isScrubbing) {
            delay(3800L)
            showControls = false
        }
    }

    fun resetZoom() {
        zoomScale = 1f
        panOffset = Offset.Zero
    }

    fun applyZoom(targetScale: Float, viewportWidthPx: Float, viewportHeightPx: Float) {
        val clamped = targetScale.coerceIn(1f, 5f)
        zoomScale = clamped
        if (clamped <= 1.02f) {
            panOffset = Offset.Zero
        } else {
            val maxX = (viewportWidthPx * (clamped - 1f) / 2f).coerceAtLeast(0f)
            val maxY = (viewportHeightPx * (clamped - 1f) / 2f).coerceAtLeast(0f)
            panOffset = Offset(
                x = panOffset.x.coerceIn(-maxX, maxX),
                y = panOffset.y.coerceIn(-maxY, maxY),
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .clipToBounds()
            .testTag("video_player_pane"),
        contentAlignment = Alignment.Center,
    ) {
        val viewportWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val viewportHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val viewportAspect = viewportWidthPx / viewportHeightPx
        val videoAspect = if (videoWidth > 0 && videoHeight > 0) {
            (videoWidth.toFloat() / videoHeight.toFloat()).coerceIn(0.25f, 4f)
        } else {
            16f / 9f
        }

        val (surfaceW, surfaceH) = if (!fillScreenMode) {
            if (viewportAspect > videoAspect) {
                (maxHeight * videoAspect) to maxHeight
            } else {
                maxWidth to (maxWidth / videoAspect)
            }
        } else {
            if (viewportAspect > videoAspect) {
                maxWidth to (maxWidth / videoAspect)
            } else {
                (maxHeight * videoAspect) to maxHeight
            }
        }

        // Video canvas with pinch-to-zoom, pan, double-tap zoom, and tap-to-toggle HUD
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(item.path, viewportWidthPx, viewportHeightPx) {
                    detectTapGestures(
                        onTap = { showControls = !showControls },
                        onDoubleTap = {
                            if (latestPinchEnabled) {
                                if (zoomScale > 1.2f) {
                                    resetZoom()
                                } else {
                                    applyZoom(2.5f, viewportWidthPx, viewportHeightPx)
                                }
                            } else {
                                showControls = !showControls
                            }
                        },
                    )
                }
                .pointerInput(item.path, viewportWidthPx, viewportHeightPx) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            if (!latestPinchEnabled) continue
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount >= 2 || zoomScale > 1.02f) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val nextScale = (zoomScale * zoomChange).coerceIn(1f, 5f)
                                zoomScale = nextScale
                                panOffset = if (nextScale > 1.02f) {
                                    val maxX = (viewportWidthPx * (nextScale - 1f) / 2f).coerceAtLeast(0f)
                                    val maxY = (viewportHeightPx * (nextScale - 1f) / 2f).coerceAtLeast(0f)
                                    Offset(
                                        x = (panOffset.x + panChange.x).coerceIn(-maxX, maxX),
                                        y = (panOffset.y + panChange.y).coerceIn(-maxY, maxY),
                                    )
                                } else {
                                    Offset.Zero
                                }
                                if (pressedCount >= 2 || nextScale > 1.02f) {
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (errorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xCC1E1E24),
                    modifier = Modifier.padding(24.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Cannot Play Video",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                        )
                        Text(
                            text = errorMessage ?: "Unsupported video codec.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.8f),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            attachedTextureView = this
                            exoPlayer.setVideoTextureView(this)
                        }
                    },
                    update = { view ->
                        if (attachedTextureView !== view) {
                            attachedTextureView = view
                            exoPlayer.setVideoTextureView(view)
                        }
                    },
                    modifier = Modifier
                        .size(width = surfaceW, height = surfaceH)
                        .graphicsLayer(
                            scaleX = zoomScale,
                            scaleY = zoomScale,
                            translationX = panOffset.x,
                            translationY = panOffset.y,
                        )
                        .testTag("video_texture_surface"),
                )
            }
        }

        if (isBuffering && errorMessage == null) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.size(44.dp),
            )
        }

        // Top HUD Strip: Resolution, Pinch-to-Zoom toggle, Fit/Fill mode, Reset Zoom
        AnimatedVisibility(
            visible = showControls && errorMessage == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xAA000000), Color.Transparent),
                        )
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (videoWidth > 0 && videoHeight > 0) {
                            HudBadgePill(text = "${videoWidth}×${videoHeight}")
                        }
                        HudBadgePill(
                            text = "${(zoomScale * 100).toInt()}%",
                            highlighted = zoomScale > 1.02f,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // Pinch-to-Zoom On/Off Option Chip
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (pinchZoomEnabled) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)
                            } else {
                                Color(0x881E222B)
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (pinchZoomEnabled) Color.White.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.25f),
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    pinchZoomEnabled = !pinchZoomEnabled
                                    if (!pinchZoomEnabled) resetZoom()
                                }
                                .testTag("video_pinch_zoom_toggle"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ZoomOutMap,
                                    contentDescription = "Toggle pinch-to-zoom",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = if (pinchZoomEnabled) "Pinch Zoom On" else "Pinch Zoom Off",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }

                        // Fit / Fill toggle
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color(0x881E222B),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    fillScreenMode = !fillScreenMode
                                    resetZoom()
                                }
                                .testTag("video_fit_fill_toggle"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = if (fillScreenMode) Icons.Rounded.FitScreen else Icons.Rounded.AspectRatio,
                                    contentDescription = "Toggle fit or fill",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = if (fillScreenMode) "Fill" else "Fit",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Center Playback Transport Controls
        AnimatedVisibility(
            visible = showControls && errorMessage == null && !isBuffering,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0x88000000),
                    modifier = Modifier.size(52.dp),
                ) {
                    IconButton(
                        onClick = {
                            val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                            exoPlayer.seekTo(target)
                            positionMs = target
                        },
                        modifier = Modifier.testTag("video_rewind_10"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Replay10,
                            contentDescription = "Rewind 10 seconds",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                    modifier = Modifier.size(68.dp),
                ) {
                    IconButton(
                        onClick = {
                            if (isEnded) {
                                exoPlayer.seekTo(0L)
                                exoPlayer.play()
                            } else if (exoPlayer.isPlaying) {
                                exoPlayer.pause()
                            } else {
                                exoPlayer.play()
                            }
                        },
                        modifier = Modifier.testTag("video_play_pause_button"),
                    ) {
                        Icon(
                            imageVector = when {
                                isEnded -> Icons.Rounded.Replay
                                isPlaying -> Icons.Rounded.Pause
                                else -> Icons.Rounded.PlayArrow
                            },
                            contentDescription = if (isPlaying) "Pause video" else "Play video",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = Color(0x88000000),
                    modifier = Modifier.size(52.dp),
                ) {
                    IconButton(
                        onClick = {
                            val maxDur = durationMs.coerceAtLeast(0L)
                            val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                            exoPlayer.seekTo(target)
                            positionMs = target
                        },
                        modifier = Modifier.testTag("video_forward_10"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Forward10,
                            contentDescription = "Forward 10 seconds",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }
        }

        // Bottom Controls Bar: Seekbar + Speed + Loop + Mute + Manual Zoom +/- & Reset
        AnimatedVisibility(
            visible = showControls && errorMessage == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xCC000000)),
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val safeDuration = durationMs.coerceAtLeast(1L)
                val displayPos = if (isScrubbing) scrubPositionMs else positionMs

                Slider(
                    value = displayPos.coerceIn(0L, safeDuration).toFloat(),
                    onValueChange = { value ->
                        isScrubbing = true
                        scrubPositionMs = value.toLong()
                    },
                    onValueChangeFinished = {
                        exoPlayer.seekTo(scrubPositionMs)
                        positionMs = scrubPositionMs
                        isScrubbing = false
                    },
                    valueRange = 0f..safeDuration.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.35f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("video_seek_slider"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${formatMediaDurationMs(displayPos)} / ${formatMediaDurationMs(durationMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        // Speed button
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0x55FFFFFF),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    speedIndex = (speedIndex + 1) % PLAYBACK_SPEEDS.size
                                    exoPlayer.playbackParameters = PlaybackParameters(PLAYBACK_SPEEDS[speedIndex])
                                }
                                .testTag("video_speed_button"),
                        ) {
                            Text(
                                text = formatSpeedLabel(PLAYBACK_SPEEDS[speedIndex]),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                isLooping = !isLooping
                                exoPlayer.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                            },
                            modifier = Modifier.testTag("video_loop_button"),
                        ) {
                            Icon(
                                imageVector = if (isLooping) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                contentDescription = if (isLooping) "Disable loop" else "Loop video",
                                tint = if (isLooping) MaterialTheme.colorScheme.primary else Color.White,
                            )
                        }

                        IconButton(
                            onClick = {
                                isMuted = !isMuted
                                exoPlayer.volume = if (isMuted) 0f else 1f
                            },
                            modifier = Modifier.testTag("video_mute_button"),
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                contentDescription = if (isMuted) "Unmute" else "Mute",
                                tint = Color.White,
                            )
                        }

                        if (pinchZoomEnabled) {
                            IconButton(
                                onClick = { applyZoom(zoomScale - 0.5f, viewportWidthPx, viewportHeightPx) },
                                enabled = zoomScale > 1.02f,
                                modifier = Modifier.testTag("video_zoom_out_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ZoomOut,
                                    contentDescription = "Zoom out video",
                                    tint = if (zoomScale > 1.02f) Color.White else Color.White.copy(alpha = 0.35f),
                                )
                            }
                            IconButton(
                                onClick = { applyZoom(zoomScale + 0.5f, viewportWidthPx, viewportHeightPx) },
                                enabled = zoomScale < 4.95f,
                                modifier = Modifier.testTag("video_zoom_in_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ZoomIn,
                                    contentDescription = "Zoom in video",
                                    tint = if (zoomScale < 4.95f) Color.White else Color.White.copy(alpha = 0.35f),
                                )
                            }
                            if (zoomScale > 1.02f) {
                                IconButton(
                                    onClick = { resetZoom() },
                                    modifier = Modifier.testTag("video_zoom_reset_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Reset video zoom",
                                        tint = Color.White,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HudBadgePill(
    text: String,
    highlighted: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.88f) else Color(0x881E222B),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun AudioPlayerPane(
    item: FileItem,
    siblingAudioFiles: List<FileItem>,
    onSwitchTrack: (FileItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val tracks = remember(item.path, siblingAudioFiles) {
        if (siblingAudioFiles.any { it.path == item.path }) siblingAudioFiles else listOf(item)
    }
    val currentIndex = remember(tracks, item.path) {
        tracks.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
    }
    val hasPrev = currentIndex > 0
    val hasNext = currentIndex < tracks.lastIndex

    var isPlaying by remember(item.path) { mutableStateOf(false) }
    var isBuffering by remember(item.path) { mutableStateOf(true) }
    var positionMs by remember(item.path) { mutableLongStateOf(0L) }
    var durationMs by remember(item.path) { mutableLongStateOf(0L) }
    var isScrubbing by remember(item.path) { mutableStateOf(false) }
    var scrubPositionMs by remember(item.path) { mutableLongStateOf(0L) }
    var speedIndex by remember { mutableIntStateOf(2) } // 1.0x preserved across tracks
    var isLooping by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var loadError by remember(item.path) { mutableStateOf<String?>(null) }
    var metadata by remember(item.path) { mutableStateOf(AudioTrackMetadata()) }

    val latestHasNext by rememberUpdatedState(hasNext)
    val latestNextTrack by rememberUpdatedState(if (hasNext) tracks[currentIndex + 1] else null)
    val latestIsLooping by rememberUpdatedState(isLooping)

    // Extract ID3 tags and embedded album artwork off main thread
    LaunchedEffect(item.path) {
        metadata = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(item.path)
                val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
                val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
                val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }
                val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()?.div(1000)
                val art = retriever.embeddedPicture?.let { bytes ->
                    runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
                }
                AudioTrackMetadata(title = title, artist = artist, album = album, bitrateKbps = bitrate, albumArt = art)
            } catch (_: Exception) {
                AudioTrackMetadata()
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    val exoPlayer = remember(item.path) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(item.file)))
            playbackParameters = PlaybackParameters(PLAYBACK_SPEEDS[speedIndex])
            repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            volume = if (isMuted) 0f else 1f
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                    val dur = exoPlayer.duration
                    if (dur > 0L) durationMs = dur
                }
                if (playbackState == Player.STATE_ENDED && !latestIsLooping && latestHasNext) {
                    latestNextTrack?.let { next -> onSwitchTrack(next) }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                loadError = error.localizedMessage ?: "Unable to play audio file."
                isBuffering = false
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        }
    }

    LaunchedEffect(exoPlayer, isPlaying, isScrubbing) {
        while (isActive) {
            if (!isScrubbing) {
                val dur = exoPlayer.duration
                if (dur > 0L) durationMs = dur
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            }
            delay(if (isPlaying) 100L else 280L)
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "eq_wave")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "eq_phase",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
            .testTag("audio_player_pane"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 2.dp,
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Album Art or GraphicEq Emblem
                val artBitmap = metadata.albumArt
                if (artBitmap != null) {
                    Image(
                        bitmap = artBitmap.asImageBitmap(),
                        contentDescription = "Album artwork",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(164.dp)
                            .clip(RoundedCornerShape(20.dp)),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(52.dp),
                        )
                    }
                }

                // Track Title, Artist / Album & Format details
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = metadata.title ?: item.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = listOfNotNull(metadata.artist, metadata.album).joinToString(" · ")
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val techInfo = buildString {
                        append(item.extension.uppercase())
                        metadata.bitrateKbps?.let { append(" · ${it} kbps") }
                        append(" · ${formatFileSize(item.sizeBytes)}")
                        if (tracks.size > 1) {
                            append(" · Track ${currentIndex + 1}/${tracks.size}")
                        }
                    }
                    Text(
                        text = techInfo,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Live animated waveform bars
                val barColor = MaterialTheme.colorScheme.primary
                val idleColor = MaterialTheme.colorScheme.outlineVariant
                val safeDuration = durationMs.coerceAtLeast(1L)
                val displayPos = if (isScrubbing) scrubPositionMs else positionMs
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp),
                ) {
                    val barCount = 30
                    val spacing = size.width / barCount
                    val barWidth = spacing * 0.54f
                    val progressRatio = (displayPos.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                    for (i in 0 until barCount) {
                        val normX = i.toFloat() / barCount
                        val baseAmp = 0.25f + 0.55f * abs(sin(i * 0.72f + if (isPlaying) wavePhase else 0.4f))
                        val barHeight = size.height * (if (isPlaying) baseAmp else baseAmp * 0.45f)
                        val left = i * spacing + (spacing - barWidth) / 2f
                        val top = (size.height - barHeight) / 2f
                        drawRoundRect(
                            color = if (normX <= progressRatio) barColor else idleColor,
                            topLeft = Offset(left, top),
                            size = Size(barWidth, barHeight),
                            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                        )
                    }
                }

                if (loadError != null) {
                    Text(
                        text = loadError!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Slider(
                            value = displayPos.coerceIn(0L, safeDuration).toFloat(),
                            onValueChange = { nextVal ->
                                isScrubbing = true
                                scrubPositionMs = nextVal.toLong()
                            },
                            onValueChangeFinished = {
                                exoPlayer.seekTo(scrubPositionMs)
                                positionMs = scrubPositionMs
                                isScrubbing = false
                            },
                            valueRange = 0f..safeDuration.toFloat(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("audio_seek_slider"),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(formatMediaDurationMs(displayPos), style = MaterialTheme.typography.labelMedium)
                            Text(formatMediaDurationMs(durationMs), style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    // Transport Controls: Prev, -10s, Play/Pause, +10s, Next
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (tracks.size > 1) {
                            IconButton(
                                onClick = { if (hasPrev) onSwitchTrack(tracks[currentIndex - 1]) },
                                enabled = hasPrev,
                                modifier = Modifier.testTag("audio_prev_track"),
                            ) {
                                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous track")
                            }
                        }

                        FilledTonalIconButton(
                            onClick = {
                                val next = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                positionMs = next
                                exoPlayer.seekTo(next)
                            },
                            modifier = Modifier.testTag("audio_rewind_10"),
                        ) {
                            Icon(Icons.Rounded.Replay10, contentDescription = "Rewind 10 seconds")
                        }

                        FilledIconButton(
                            onClick = {
                                if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                    exoPlayer.seekTo(0L)
                                    exoPlayer.play()
                                } else if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                } else {
                                    exoPlayer.play()
                                }
                            },
                            modifier = Modifier
                                .size(62.dp)
                                .testTag("audio_play_pause_button"),
                        ) {
                            if (isBuffering) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(24.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause audio" else "Play audio",
                                    modifier = Modifier.size(32.dp),
                                )
                            }
                        }

                        FilledTonalIconButton(
                            onClick = {
                                val next = (exoPlayer.currentPosition + 10_000L).coerceAtMost(safeDuration)
                                positionMs = next
                                exoPlayer.seekTo(next)
                            },
                            modifier = Modifier.testTag("audio_forward_10"),
                        ) {
                            Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds")
                        }

                        if (tracks.size > 1) {
                            IconButton(
                                onClick = { if (hasNext) onSwitchTrack(tracks[currentIndex + 1]) },
                                enabled = hasNext,
                                modifier = Modifier.testTag("audio_next_track"),
                            ) {
                                Icon(Icons.Rounded.SkipNext, contentDescription = "Next track")
                            }
                        }
                    }

                    // Secondary Controls: Speed, Loop, Mute
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    speedIndex = (speedIndex + 1) % PLAYBACK_SPEEDS.size
                                    exoPlayer.playbackParameters = PlaybackParameters(PLAYBACK_SPEEDS[speedIndex])
                                }
                                .testTag("audio_speed_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Speed,
                                    contentDescription = "Playback speed",
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = formatSpeedLabel(PLAYBACK_SPEEDS[speedIndex]),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                isLooping = !isLooping
                                exoPlayer.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                            },
                            modifier = Modifier.testTag("audio_loop_button"),
                        ) {
                            Icon(
                                imageVector = if (isLooping) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                contentDescription = if (isLooping) "Disable repeat" else "Repeat track",
                                tint = if (isLooping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        IconButton(
                            onClick = {
                                isMuted = !isMuted
                                exoPlayer.volume = if (isMuted) 0f else 1f
                            },
                            modifier = Modifier.testTag("audio_mute_button"),
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                contentDescription = if (isMuted) "Unmute audio" else "Mute audio",
                                tint = if (isMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatSpeedLabel(speed: Float): String {
    return if (speed == 1.0f || speed == 2.0f) "${speed.toInt()}x" else "${speed}x"
}

private fun formatMediaDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}
