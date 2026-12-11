package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.AudioTelemetryBus
import com.example.audio.VisualizerMode
import com.example.data.db.TrackEntity
import com.example.ui.theme.AmberSoundbar
import com.example.ui.theme.CoralAccent
import com.example.ui.theme.CyanSpeaker
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.delay

/**
 * Skin 1: Full-Bleed Art — Hero cover art with colored ambient shadow, configurable swipe gestures
 * (left/right skip track), tap / long-press to toggle Synced Lyrics or Visualizer, and double-tap Heart.
 */
@Composable
fun LivingGlassArtworkSkin(
    track: TrackEntity?,
    glowPrimary: Color,
    glowSecondary: Color,
    showVisualizer: Boolean,
    isPlaying: Boolean,
    telemetry: AudioTelemetryBus,
    visualizerMode: VisualizerMode,
    coverSwipeSkipsTrack: Boolean = true,
    coverTapTogglesLyrics: Boolean = true,
    onTapToggleLyrics: () -> Unit,
    onToggleVisualizer: () -> Unit,
    onDoubleTapFav: () -> Unit,
    onSwipeNext: () -> Unit,
    onSwipePrev: () -> Unit,
    onSwipeDownCollapse: () -> Unit,
    onSwipeUpLyrics: () -> Unit,
    modifier: Modifier = Modifier
) {
    var heartPulse by remember { mutableStateOf(false) }
    val heartScale by animateFloatAsState(
        targetValue = if (heartPulse) 1.25f else 0f,
        animationSpec = spring(dampingRatio = 0.5f),
        label = "heart_pulse"
    )
    LaunchedEffect(heartPulse) {
        if (heartPulse) {
            delay(550)
            heartPulse = false
        }
    }

    val playScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.96f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 260f),
        label = "artwork_play_scale"
    )

    var dragXSum = remember { 0f }
    var dragYSum = remember { 0f }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1.24f
                    scaleY = 1.24f
                    translationY = 18.dp.toPx()
                }
        ) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glowPrimary.copy(alpha = 0.44f),
                        glowSecondary.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = size.minDimension * 0.56f
                )
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = playScale
                    scaleY = playScale
                }
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(28.dp))
                .specularGlassTopEdge(28f)
                .testTag("now_playing_artwork")
                .pointerInput(coverTapTogglesLyrics) {
                    detectTapGestures(
                        onTap = {
                            if (coverTapTogglesLyrics) onTapToggleLyrics() else onToggleVisualizer()
                        },
                        onLongPress = {
                            onTapToggleLyrics()
                        },
                        onDoubleTap = {
                            heartPulse = true
                            onDoubleTapFav()
                        }
                    )
                }
                .pointerInput(coverSwipeSkipsTrack) {
                    if (!coverSwipeSkipsTrack) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { dragXSum = 0f },
                        onHorizontalDrag = { _, dragAmount -> dragXSum += dragAmount },
                        onDragEnd = {
                            if (dragXSum < -85f) onSwipeNext()
                            else if (dragXSum > 85f) onSwipePrev()
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { dragYSum = 0f },
                        onVerticalDrag = { _, dragAmount -> dragYSum += dragAmount },
                        onDragEnd = {
                            if (dragYSum < -85f) onSwipeUpLyrics()
                            else if (dragYSum > 95f) onSwipeDownCollapse()
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = track?.id ?: "empty",
                transitionSpec = {
                    (fadeIn(tween(340)) + scaleIn(initialScale = 0.94f, animationSpec = tween(340))) togetherWith
                        (fadeOut(tween(240)) + scaleOut(targetScale = 1.04f, animationSpec = tween(240)))
                },
                label = "artwork_skip_transition"
            ) { _ ->
                TrackArtworkImage(
                    artModel = track?.customCoverUri ?: track?.coverUrl,
                    track = track,
                    contentDescription = "Album art for ${track?.title ?: "Ayora"}",
                    thumbnailMode = false,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (showVisualizer) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.56f))
                        .padding(16.dp)
                ) {
                    LiveVisualizerCanvas(
                        telemetry = telemetry,
                        mode = visualizerMode,
                        active = isPlaying && showVisualizer
                    )
                }
            }

            if (heartScale > 0.05f) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = CoralAccent,
                    modifier = Modifier
                        .size(72.dp)
                        .scale(heartScale)
                )
            }
        }
    }
}

/**
 * Skin 2: Spinning Vinyl — Spinning matte-black grooved vinyl platter with
 * center album label and articulated precision tonearm that swings smoothly onto the record.
 */
@Composable
fun VinylDeckArtworkSkin(
    track: TrackEntity?,
    glowPrimary: Color,
    isPlaying: Boolean,
    coverSwipeSkipsTrack: Boolean = true,
    onTogglePlay: () -> Unit,
    onLongPressLyrics: () -> Unit = {},
    onSwipeNext: () -> Unit,
    onSwipePrev: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "vinyl_spin")
    val spinAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vinyl_angle"
    )
    val tonearmAngle by animateFloatAsState(
        targetValue = if (isPlaying) 24f else -8f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 190f),
        label = "tonearm_angle"
    )
    var dragX = remember { 0f }

    Box(
        modifier = modifier
            .testTag("skin_vinyl_deck")
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTogglePlay() },
                    onLongPress = { onLongPressLyrics() }
                )
            }
            .pointerInput(coverSwipeSkipsTrack) {
                if (!coverSwipeSkipsTrack) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { dragX = 0f },
                    onHorizontalDrag = { _, d -> dragX += d },
                    onDragEnd = {
                        if (dragX < -80f) onSwipeNext()
                        else if (dragX > 80f) onSwipePrev()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = Color(0xFF0E1016).copy(alpha = 0.85f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier
                .fillMaxSize()
                .specularGlassTopEdge(30f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize(0.88f)
                        .aspectRatio(1f)
                        .graphicsLayer {
                            rotationZ = if (isPlaying) spinAngle else 0f
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = size.minDimension * 0.5f
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(Color(0xFF1F222A), Color(0xFF090A0E), Color(0xFF151820))
                            ),
                            radius = r
                        )
                        drawCircle(
                            brush = Brush.sweepGradient(
                                listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.08f),
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.06f),
                                    Color.Transparent
                                )
                            ),
                            radius = r * 0.96f
                        )
                        for (ring in 5..14) {
                            val rr = r * (0.42f + ring * 0.038f)
                            if (rr < r * 0.96f) {
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.06f),
                                    radius = rr,
                                    style = Stroke(width = 1f)
                                )
                            }
                        }
                        drawCircle(
                            color = glowPrimary.copy(alpha = 0.45f),
                            radius = r - 1.5.dp.toPx(),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }

                    TrackArtworkImage(
                        artModel = track?.customCoverUri ?: track?.coverUrl,
                        track = track,
                        contentDescription = "Vinyl label for ${track?.title ?: "Track"}",
                        thumbnailMode = false,
                        modifier = Modifier
                            .fillMaxSize(0.46f)
                            .clip(CircleShape)
                            .border(2.dp, Color.Black, CircleShape)
                    )

                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1A1D24))
                            .border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                    )
                }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val pivot = Offset(size.width * 0.88f, size.height * 0.14f)
                    drawCircle(Color(0xFF2B303C), radius = 14.dp.toPx(), center = pivot)
                    drawCircle(Color.White.copy(alpha = 0.4f), radius = 5.dp.toPx(), center = pivot)
                    rotate(degrees = tonearmAngle, pivot = pivot) {
                        val end = Offset(pivot.x - size.width * 0.08f, pivot.y + size.height * 0.50f)
                        drawLine(
                            color = Color(0xFFD6DCE8),
                            start = pivot,
                            end = end,
                            strokeWidth = 4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawCircle(
                            color = if (isPlaying) CyanSpeaker else AmberSoundbar,
                            radius = 5.dp.toPx(),
                            center = end
                        )
                    }
                }

                Text(
                    text = if (isPlaying) "33⅓ RPM • AYORA DECK" else "DECK STANDBY",
                    fontFamily = MonoFontFamily,
                    fontSize = 10.sp,
                    color = if (isPlaying) CyanSpeaker else Color.White.copy(alpha = 0.55f),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                )
            }
        }
    }
}
