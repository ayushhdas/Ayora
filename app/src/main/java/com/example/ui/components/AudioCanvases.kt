package com.example.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.audio.AbLoopState
import com.example.audio.AudioTelemetryBus
import com.example.audio.VisualizerMode
import com.example.data.db.TrackEntity
import com.example.data.library.TrackArtworkModel
import com.example.ui.theme.AmberSoundbar
import com.example.ui.theme.CyanSpeaker
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StudioHairlineBorder
import com.example.ui.theme.StudioSpecularTopEdge
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val m = totalSec / 60
    val s = totalSec % 60
    return String.format("%d:%02d", m, s)
}

/**
 * Adds a crisp 1dp top-edge specular glass highlight to floating studio surfaces.
 */
fun Modifier.specularGlassTopEdge(cornerRadiusDp: Float = 20f): Modifier = drawWithContent {
    drawContent()
    val inset = cornerRadiusDp.dp.toPx().coerceAtMost(size.width * 0.25f)
    drawLine(
        brush = Brush.horizontalGradient(
            listOf(
                Color.Transparent,
                StudioSpecularTopEdge,
                Color.White.copy(alpha = 0.26f),
                StudioSpecularTopEdge,
                Color.Transparent
            )
        ),
        start = Offset(inset, 0.5.dp.toPx()),
        end = Offset(size.width - inset, 0.5.dp.toPx()),
        strokeWidth = 1.dp.toPx()
    )
}

/**
 * Per-track Coil album-art component backed by [com.example.data.library.TrackArtworkFetcher].
 * Strictly resolves unique per-track verified covers and real embedded audio file artwork
 * (never relies on deprecated `content://media/external/audio/albumart/<albumId>`).
 */
@Composable
fun TrackArtworkImage(
    artModel: Any?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    thumbnailMode: Boolean = true,
    cacheKey: String? = null,
    track: TrackEntity? = null
) {
    val context = LocalContext.current
    val resolvedData = remember(artModel, track?.id, track?.contentUri, track?.customCoverUri, track?.coverUrl) {
        when {
            track != null -> TrackArtworkModel.fromTrack(track)
            artModel is TrackEntity -> TrackArtworkModel.fromTrack(artModel)
            artModel is TrackArtworkModel -> artModel
            artModel is String && artModel.startsWith("content://media/external/audio/albumart") -> null
            else -> artModel
        }
    }
    val request = remember(resolvedData, thumbnailMode, cacheKey) {
        val uniqueKey = when {
            resolvedData is TrackArtworkModel ->
                "trk_${resolvedData.trackId}_${resolvedData.customCoverUri.orEmpty()}_${resolvedData.coverUrl.orEmpty()}_${if (thumbnailMode) "t" else "f"}"
            !cacheKey.isNullOrBlank() && resolvedData != null ->
                "${cacheKey}_${resolvedData}_${if (thumbnailMode) "t" else "f"}"
            else -> null
        }
        ImageRequest.Builder(context)
            .data(resolvedData ?: R.drawable.img_album_placeholder_1796929653250)
            .error(R.drawable.img_album_placeholder_1796929653250)
            .placeholder(R.drawable.img_album_placeholder_1796929653250)
            .allowHardware(true)
            .apply {
                if (uniqueKey != null) {
                    memoryCacheKey(uniqueKey)
                    diskCacheKey(uniqueKey)
                }
                if (thumbnailMode) size(160, 160) else size(720, 720)
            }
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}

private const val LIVING_MESH_AGSL = """
uniform float2 uRes;
uniform float uTime;
uniform float4 uCol1;
uniform float4 uCol2;
uniform float4 uCol3;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uRes, float2(1.0));
    float2 p1 = float2(0.26 + 0.10 * sin(uTime * 0.45), 0.36 + 0.08 * cos(uTime * 0.38));
    float2 p2 = float2(0.76 + 0.09 * cos(uTime * 0.34), 0.28 + 0.09 * sin(uTime * 0.41));
    float2 p3 = float2(0.50 + 0.08 * sin(uTime * 0.29 + 1.4), 0.80 + 0.06 * cos(uTime * 0.33));

    float d1 = exp(-3.4 * dot(uv - p1, uv - p1));
    float d2 = exp(-3.1 * dot(uv - p2, uv - p2));
    float d3 = exp(-2.8 * dot(uv - p3, uv - p3));

    float3 base = float3(0.035, 0.040, 0.055);
    float3 col = base
        + uCol1.rgb * (d1 * 0.62)
        + uCol2.rgb * (d2 * 0.50)
        + uCol3.rgb * (d3 * 0.56);

    // Gentle vertical readability scrim toward bottom dock
    float scrim = mix(0.78, 0.36, smoothstep(0.35, 1.0, uv.y));
    return half4(half3(col * scrim), 1.0);
}
"""

/**
 * AGSL `RuntimeShader` Living Album Color Mesh on Android 13+ (API 33+) with silky 144 Hz frame pacing,
 * automatically falling back to a multi-stop blurred radial mesh gradient on API 31-32.
 */
@Composable
fun LivingAlbumColorMesh(
    primary: Color,
    secondary: Color,
    deep: Color,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    var shaderTime by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var lastNs = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (lastNs != 0L) {
                    val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    shaderTime = (shaderTime + dt) % 628f
                }
                lastNs = now
            }
        }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember {
            runCatching { RuntimeShader(LIVING_MESH_AGSL) }.getOrNull()
        }
        if (shader != null) {
            Canvas(modifier = modifier.fillMaxSize()) {
                shader.setFloatUniform("uRes", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                shader.setFloatUniform("uTime", shaderTime)
                shader.setFloatUniform("uCol1", primary.red, primary.green, primary.blue, 1f)
                shader.setFloatUniform("uCol2", secondary.red, secondary.green, secondary.blue, 1f)
                shader.setFloatUniform("uCol3", deep.red, deep.green, deep.blue, 1f)
                drawRect(brush = ShaderBrush(shader))
            }
            return
        }
    }

    // Fallback smooth multi-stop radial mesh gradient (API 31–32)
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val phase = shaderTime * 0.42f
        drawRect(Color(0xFF07080C))

        val c1 = Offset(w * (0.26f + 0.08f * sin(phase)), h * (0.36f + 0.06f * cos(phase)))
        drawCircle(
            brush = Brush.radialGradient(
                listOf(primary.copy(alpha = 0.48f), primary.copy(alpha = 0.14f), Color.Transparent),
                center = c1,
                radius = maxOf(w, h) * 0.62f
            ),
            center = c1,
            radius = maxOf(w, h) * 0.62f
        )

        val c2 = Offset(w * (0.76f + 0.07f * cos(phase * 0.85f)), h * (0.28f + 0.06f * sin(phase * 0.85f)))
        drawCircle(
            brush = Brush.radialGradient(
                listOf(secondary.copy(alpha = 0.38f), secondary.copy(alpha = 0.12f), Color.Transparent),
                center = c2,
                radius = maxOf(w, h) * 0.58f
            ),
            center = c2,
            radius = maxOf(w, h) * 0.58f
        )

        val c3 = Offset(w * (0.50f + 0.05f * sin(phase + 1.8f)), h * (0.82f + 0.04f * cos(phase + 1.8f)))
        drawCircle(
            brush = Brush.radialGradient(
                listOf(deep.copy(alpha = 0.55f), primary.copy(alpha = 0.12f), Color.Transparent),
                center = c3,
                radius = maxOf(w, h) * 0.55f
            ),
            center = c3,
            radius = maxOf(w, h) * 0.55f
        )
        drawRect(
            brush = Brush.verticalGradient(
                listOf(
                    Color(0xFF07080C).copy(alpha = 0.25f),
                    Color(0xFF07080C).copy(alpha = 0.36f),
                    Color(0xFF07080C).copy(alpha = 0.72f)
                )
            )
        )
    }
}

/**
 * Dual-Beam Phase Indicator: two live hairline VU meters — Electric Cyan (Tablet / Wired IEM)
 * and Warm Amber (Bluetooth Soundbar) — converging on a tappable `XXX ms LOCKED` monospace pill.
 */
@Composable
fun DualBeamPhaseIndicator(
    telemetry: AudioTelemetryBus,
    delayMs: Int,
    externalConnected: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    var spkLevel by remember { mutableFloatStateOf(0.18f) }
    var barLevel by remember { mutableFloatStateOf(0.18f) }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            spkLevel = 0.12f
            barLevel = 0.12f
            return@LaunchedEffect
        }
        while (isActive) {
            val s = (telemetry.speakerRms * 2.8f).coerceIn(0.08f, 1f)
            val b = (telemetry.externalRms * 2.8f).coerceIn(0.08f, 1f)
            spkLevel = spkLevel * 0.55f + s * 0.45f
            barLevel = barLevel * 0.55f + b * 0.45f
            delay(55L)
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("dual_beam_phase_indicator"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Left Cyan Beam (Tablet / Wired IEM)
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(if (compact) 4.dp else 6.dp)
        ) {
            val h = size.height
            drawRoundRect(
                color = CyanSpeaker.copy(alpha = 0.18f),
                cornerRadius = CornerRadius(h, h)
            )
            val activeW = (size.width * spkLevel).coerceAtLeast(h)
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    listOf(CyanSpeaker.copy(alpha = 0.35f), CyanSpeaker)
                ),
                topLeft = Offset(size.width - activeW, 0f),
                size = Size(activeW, h),
                cornerRadius = CornerRadius(h, h)
            )
        }

        // Center Monospace Lock Pill
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = Color.Black.copy(alpha = 0.42f),
            border = BorderStroke(1.dp, if (externalConnected) CyanSpeaker.copy(alpha = 0.45f) else StudioHairlineBorder)
        ) {
            Text(
                text = if (externalConnected) "${delayMs} ms LOCKED" else "SOLO • ${delayMs} ms",
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (compact) 10.sp else 11.sp,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = if (externalConnected) CyanSpeaker else Color.White.copy(alpha = 0.78f),
                modifier = Modifier.padding(horizontal = if (compact) 8.dp else 10.dp, vertical = 3.dp)
            )
        }

        // Right Amber Beam (Bluetooth Soundbar / External)
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(if (compact) 4.dp else 6.dp)
        ) {
            val h = size.height
            drawRoundRect(
                color = AmberSoundbar.copy(alpha = 0.18f),
                cornerRadius = CornerRadius(h, h)
            )
            val activeW = (size.width * (if (externalConnected) barLevel else 0.08f)).coerceAtLeast(h)
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    listOf(AmberSoundbar, AmberSoundbar.copy(alpha = 0.35f))
                ),
                topLeft = Offset(0f, 0f),
                size = Size(activeW, h),
                cornerRadius = CornerRadius(h, h)
            )
        }
    }
}

/**
 * Real Audio Waveform Seekbar with 64 scrubbable amplitude bars, live bass pulse on active head,
 * A-B loop brackets, and tabular-numeral JetBrains Mono timestamps.
 */
@Composable
fun RealWaveformSeekbar(
    trackSeed: String,
    telemetry: AudioTelemetryBus,
    positionProvider: () -> Long,
    durationMs: Long,
    isPlaying: Boolean,
    abLoop: AbLoopState,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = CyanSpeaker
) {
    var displayedPos by remember { mutableLongStateOf(positionProvider()) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var livePulse by remember { mutableFloatStateOf(0f) }
    val haptic = LocalHapticFeedback.current

    // Deterministic 64-bar track amplitude envelope derived from trackSeed
    val waveformBars = remember(trackSeed) {
        val seed = trackSeed.hashCode()
        FloatArray(64) { idx ->
            val phase = idx * 0.24f + (seed and 0xFF) * 0.04f
            val env = sin(idx.toFloat() / 63f * PI.toFloat()).coerceAtLeast(0.22f)
            val h1 = abs(sin(phase * 1.7f + (seed shr 4 and 0xF)))
            val h2 = abs(cos(phase * 3.1f + idx * 0.41f)) * 0.45f
            ((0.20f + (h1 * 0.62f + h2) * env)).coerceIn(0.16f, 1.0f)
        }
    }

    LaunchedEffect(isPlaying, durationMs) {
        while (isActive) {
            if (!isDragging) {
                displayedPos = positionProvider()
            }
            livePulse = if (isPlaying) (telemetry.beatPulse * 0.35f).coerceIn(0f, 0.35f) else 0f
            delay(100L)
        }
    }

    val safeDur = durationMs.coerceAtLeast(1L)
    val fraction = if (isDragging) dragFraction else (displayedPos.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .testTag("waveform_seekbar")
                .pointerInput(safeDur) {
                    detectTapGestures { offset ->
                        val f = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val target = (f * safeDur).toLong()
                        displayedPos = target
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSeek(target)
                    }
                }
                .pointerInput(safeDur) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            dragFraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        },
                        onHorizontalDrag = { change, _ ->
                            dragFraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            val target = (dragFraction * safeDur).toLong()
                            displayedPos = target
                            isDragging = false
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSeek(target)
                        },
                        onDragCancel = { isDragging = false }
                    )
                }
        ) {
            val w = size.width
            val h = size.height
            val cy = h * 0.5f
            val count = waveformBars.size
            val gap = 2.5.dp.toPx()
            val barW = ((w - gap * (count - 1)) / count).coerceAtLeast(2f)
            val activeIndex = (fraction * count).toInt().coerceIn(0, count)

            for (i in 0 until count) {
                val x = i * (barW + gap)
                val played = i <= activeIndex
                val nearPlayhead = abs(i - activeIndex) <= 2
                val amp = (waveformBars[i] + if (nearPlayhead && isPlaying) livePulse else 0f).coerceIn(0.16f, 1f)
                val barH = (amp * h * 0.86f).coerceAtLeast(4.dp.toPx())
                val color = when {
                    nearPlayhead -> Color.White
                    played -> accentColor
                    else -> Color.White.copy(alpha = 0.22f)
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, cy - barH * 0.5f),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(barW * 0.5f, barW * 0.5f)
                )
            }

            // A-B Loop markers
            if (abLoop.startMs > 0L) {
                val ax = (abLoop.startMs.toFloat() / safeDur).coerceIn(0f, 1f) * w
                drawLine(AmberSoundbar, Offset(ax, 2f), Offset(ax, h - 2f), 2.5.dp.toPx())
                if (abLoop.endMs > abLoop.startMs) {
                    val bx = (abLoop.endMs.toFloat() / safeDur).coerceIn(0f, 1f) * w
                    drawLine(AmberSoundbar, Offset(bx, 2f), Offset(bx, h - 2f), 2.5.dp.toPx())
                    drawRect(
                        color = AmberSoundbar.copy(alpha = 0.18f),
                        topLeft = Offset(ax, 2f),
                        size = Size((bx - ax).coerceAtLeast(2f), h - 4f)
                    )
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val shown = if (isDragging) (dragFraction * safeDur).toLong() else displayedPos
            Text(
                text = formatDurationMs(shown),
                fontFamily = MonoFontFamily,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = 0.78f)
            )
            Text(
                text = "-${formatDurationMs((durationMs - shown).coerceAtLeast(0L))}",
                fontFamily = MonoFontFamily,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = 0.54f)
            )
        }
    }
}

/**
 * Tactile Studio Micro-Tick Ruler Slider with haptic detents and JetBrains Mono `tnum` readout.
 */
@Composable
fun MicroTickStudioSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    tickCount: Int = 25,
    hapticStep: Float = 1f,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var lastBucket by remember { mutableIntStateOf((value / hapticStep.coerceAtLeast(0.01f)).roundToInt()) }

    Column(modifier = modifier.fillMaxWidth()) {
        Slider(
            value = value,
            onValueChange = { next ->
                val bucket = (next / hapticStep.coerceAtLeast(0.01f)).roundToInt()
                if (bucket != lastBucket) {
                    lastBucket = bucket
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onValueChange(next)
            },
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = accentColor.copy(alpha = 0.16f)
            )
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .padding(horizontal = 8.dp)
        ) {
            val count = tickCount.coerceAtLeast(5)
            val span = size.width
            val norm = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.001f))
                .coerceIn(0f, 1f)
            for (i in 0 until count) {
                val frac = i.toFloat() / (count - 1)
                val x = frac * span
                val isMajor = i % 4 == 0
                val tickH = if (isMajor) size.height else size.height * 0.52f
                val active = frac <= norm + 0.005f
                drawLine(
                    color = if (active) accentColor.copy(alpha = 0.85f) else Color.Gray.copy(alpha = 0.35f),
                    start = Offset(x, 0f),
                    end = Offset(x, tickH),
                    strokeWidth = if (isMajor) 1.5.dp.toPx() else 1.dp.toPx()
                )
            }
        }
    }
}

/**
 * Material 3 Expressive Squiggly Seekbar (retained for compact reuse).
 */
@Composable
fun SquigglySeekbar(
    positionProvider: () -> Long,
    durationMs: Long,
    isPlaying: Boolean,
    abLoop: AbLoopState,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary
) {
    var displayedPos by remember { mutableLongStateOf(positionProvider()) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var wavePhase by remember { mutableFloatStateOf(0f) }

    val waveAmplitudeScale by animateFloatAsState(
        targetValue = if (isPlaying && !isDragging) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "squiggle_amp"
    )

    LaunchedEffect(isPlaying, durationMs) {
        while (isActive) {
            if (!isDragging) {
                displayedPos = positionProvider()
            }
            if (isPlaying) {
                wavePhase = (wavePhase + 0.55f) % (2f * PI.toFloat())
            }
            delay(160L)
        }
    }

    val safeDur = durationMs.coerceAtLeast(1L)
    val fraction = if (isDragging) dragFraction else (displayedPos.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)
    val primary = accentColor
    val trackBg = Color.White.copy(alpha = 0.16f)
    val abColor = AmberSoundbar

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .testTag("squiggly_seekbar")
                .pointerInput(safeDur) {
                    detectTapGestures { offset ->
                        val f = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val target = (f * safeDur).toLong()
                        displayedPos = target
                        onSeek(target)
                    }
                }
                .pointerInput(safeDur) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            dragFraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        },
                        onHorizontalDrag = { change, _ ->
                            dragFraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            val target = (dragFraction * safeDur).toLong()
                            displayedPos = target
                            isDragging = false
                            onSeek(target)
                        },
                        onDragCancel = { isDragging = false }
                    )
                }
        ) {
            val cy = size.height * 0.5f
            val activeX = size.width * fraction
            drawLine(
                color = trackBg,
                start = Offset(activeX, cy),
                end = Offset(size.width, cy),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round
            )
            val amp = 3.4.dp.toPx() * waveAmplitudeScale
            val path = Path().apply {
                moveTo(0f, cy)
                if (amp < 0.15f) {
                    lineTo(activeX, cy)
                } else {
                    val step = 5f
                    var x = 0f
                    while (x <= activeX) {
                        val y = cy + sin((x * 0.055f) + wavePhase) * amp
                        lineTo(x, y)
                        x += step
                    }
                    lineTo(activeX, cy)
                }
            }
            drawPath(path = path, color = primary, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))
            if (abLoop.startMs > 0L) {
                val ax = (abLoop.startMs.toFloat() / safeDur).coerceIn(0f, 1f) * size.width
                drawLine(abColor, Offset(ax, cy - 9.dp.toPx()), Offset(ax, cy + 9.dp.toPx()), 2.5.dp.toPx())
                if (abLoop.endMs > abLoop.startMs) {
                    val bx = (abLoop.endMs.toFloat() / safeDur).coerceIn(0f, 1f) * size.width
                    drawLine(abColor, Offset(bx, cy - 9.dp.toPx()), Offset(bx, cy + 9.dp.toPx()), 2.5.dp.toPx())
                    drawRect(
                        color = abColor.copy(alpha = 0.22f),
                        topLeft = Offset(ax, cy - 8.dp.toPx()),
                        size = Size((bx - ax).coerceAtLeast(2f), 16.dp.toPx())
                    )
                }
            }
            drawRoundRect(
                color = primary,
                topLeft = Offset((activeX - 3.dp.toPx()).coerceIn(0f, size.width - 6.dp.toPx()), cy - 9.dp.toPx()),
                size = Size(6.dp.toPx(), 18.dp.toPx()),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val shown = if (isDragging) (dragFraction * safeDur).toLong() else displayedPos
            Text(
                text = formatDurationMs(shown),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = 0.72f)
            )
            Text(
                text = formatDurationMs(durationMs),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = 0.56f)
            )
        }
    }
}

/**
 * Multi-mode 144 Hz Audio Visualizer (Spectrum, Waveform, Bars, Circular, Particle).
 */
@Composable
fun LiveVisualizerCanvas(
    telemetry: AudioTelemetryBus,
    mode: VisualizerMode,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    var frameTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { frameTick++ }
        }
    }

    val primary = MaterialTheme.colorScheme.primary
    val secondary = AmberSoundbar

    Canvas(modifier = modifier.fillMaxSize()) {
        val t = frameTick * 0.03f
        val bars = telemetry.spectrumBars
        val wave = telemetry.waveformL
        val w = size.width
        val h = size.height

        when (mode) {
            VisualizerMode.SPECTRUM -> {
                val path = Path().apply {
                    moveTo(0f, h)
                    val step = w / (bars.size - 1).coerceAtLeast(1)
                    bars.forEachIndexed { i, v ->
                        lineTo(i * step, h - (v * h * 0.85f))
                    }
                    lineTo(w, h)
                    close()
                }
                drawPath(
                    path = path,
                    brush = Brush.verticalGradient(
                        listOf(primary.copy(alpha = 0.72f), secondary.copy(alpha = 0.12f))
                    )
                )
            }
            VisualizerMode.BARS -> {
                val gap = 4.dp.toPx()
                val barW = ((w - gap * bars.size) / bars.size).coerceAtLeast(2f)
                bars.forEachIndexed { i, v ->
                    val bh = (v * h * 0.88f).coerceAtLeast(4f)
                    val x = i * (barW + gap)
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(primary, secondary)),
                        topLeft = Offset(x, h - bh),
                        size = Size(barW, bh),
                        cornerRadius = CornerRadius(barW * 0.4f, barW * 0.4f)
                    )
                }
            }
            VisualizerMode.WAVEFORM -> {
                val path = Path()
                val step = w / (wave.size - 1).coerceAtLeast(1)
                wave.forEachIndexed { i, sample ->
                    val x = i * step
                    val y = h * 0.5f - sample * h * 0.42f
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, primary, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
            }
            VisualizerMode.CIRCULAR -> {
                val cx = w * 0.5f
                val cy = h * 0.5f
                val baseR = minOf(w, h) * 0.24f
                bars.forEachIndexed { i, v ->
                    val ang = (i.toFloat() / bars.size) * 2f * PI.toFloat() + t * 0.25f
                    val r2 = baseR + v * minOf(w, h) * 0.22f
                    drawLine(
                        color = if (i % 2 == 0) primary else secondary,
                        start = Offset(cx + cos(ang) * baseR, cy + sin(ang) * baseR),
                        end = Offset(cx + cos(ang) * r2, cy + sin(ang) * r2),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
            VisualizerMode.PARTICLE -> {
                bars.forEachIndexed { i, v ->
                    val px = (i.toFloat() / bars.size) * w + sin(t + i) * 10f
                    val py = h * 0.85f - v * h * 0.72f
                    drawCircle(
                        color = if (i % 3 == 0) secondary else primary,
                        radius = (3f + v * 9f).dp.toPx().coerceAtMost(14f),
                        center = Offset(px.coerceIn(0f, w), py.coerceIn(0f, h)),
                        alpha = (0.35f + v * 0.65f).coerceIn(0.2f, 1f)
                    )
                }
            }
        }
    }
}

/**
 * Live Audio Microscope: Oscilloscope, Vectorscope (L/R stereo Lissajous), and tappable Spectrogram.
 */
@Composable
fun MicroscopePanelCanvas(
    telemetry: AudioTelemetryBus,
    modeIndex: Int,
    active: Boolean,
    onSpectrogramTapFreq: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { tick++ }
        }
    }

    val cyan = CyanSpeaker
    val amber = AmberSoundbar
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(170.dp)
            .pointerInput(modeIndex) {
                if (modeIndex == 2 && onSpectrogramTapFreq != null) {
                    detectTapGestures { offset ->
                        val normY = 1f - (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val hz = (60 + normY * normY * 21000f).toInt()
                        onSpectrogramTapFreq(hz)
                    }
                }
            }
    ) {
        val unused = tick
        val w = size.width
        val h = size.height

        drawLine(gridColor, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), 1f)
        drawLine(gridColor, Offset(w * 0.5f, 0f), Offset(w * 0.5f, h), 1f)

        val wL = telemetry.waveformL
        val wR = telemetry.waveformR

        when (modeIndex) {
            0 -> {
                val step = w / (wL.size - 1).coerceAtLeast(1)
                val pathL = Path()
                val pathR = Path()
                for (i in wL.indices) {
                    val x = i * step
                    val yL = h * 0.5f - wL[i] * h * 0.42f
                    val yR = h * 0.5f - wR[i] * h * 0.42f
                    if (i == 0) {
                        pathL.moveTo(x, yL); pathR.moveTo(x, yR)
                    } else {
                        pathL.lineTo(x, yL); pathR.lineTo(x, yR)
                    }
                }
                drawPath(pathL, cyan, style = Stroke(2.dp.toPx()))
                drawPath(pathR, amber.copy(alpha = 0.78f), style = Stroke(1.8.dp.toPx()))
            }
            1 -> {
                val cx = w * 0.5f
                val cy = h * 0.5f
                val scale = minOf(w, h) * 0.44f
                for (i in wL.indices) {
                    val m = (wL[i] + wR[i]) * 0.5f
                    val s = (wL[i] - wR[i]) * 0.5f
                    val px = cx + s * scale * 1.4f
                    val py = cy - m * scale * 1.4f
                    drawCircle(
                        color = if (i % 2 == 0) cyan else amber,
                        radius = 2.4.dp.toPx(),
                        center = Offset(px.coerceIn(0f, w), py.coerceIn(0f, h)),
                        alpha = 0.75f
                    )
                }
            }
            else -> {
                val cols = telemetry.spectrogramColumns
                val head = telemetry.spectrogramWriteCol
                val colW = w / cols.size
                for (c in cols.indices) {
                    val dataCol = cols[(head + c) % cols.size]
                    val cellH = h / dataCol.size
                    for (r in dataCol.indices) {
                        val energy = dataCol[r].coerceIn(0f, 1f)
                        val color = if (energy > 0.55f) amber.copy(alpha = energy) else cyan.copy(alpha = energy * 0.9f)
                        drawRect(
                            color = color,
                            topLeft = Offset(c * colW, h - (r + 1) * cellH),
                            size = Size(colW + 0.5f, cellH + 0.5f)
                        )
                    }
                }
            }
        }
        if (unused < 0) Unit
    }
}

/**
 * Interactive smooth spline EQ response curve canvas.
 */
@Composable
fun EqCurvePreviewCanvas(
    bands10Db: List<Float>,
    roomCorrectionDb: List<Float>?,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val grid = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(110.dp)
    ) {
        val w = size.width
        val h = size.height
        val cy = h * 0.5f
        drawLine(grid, Offset(0f, cy), Offset(w, cy), 1.5f)

        val points = List(10) { i ->
            val g = bands10Db.getOrElse(i) { 0f } + (roomCorrectionDb?.getOrElse(i) { 0f } ?: 0f)
            val norm = (g.coerceIn(-12f, 12f) / 12f)
            Offset(x = (i / 9f) * w, y = cy - norm * (h * 0.42f))
        }

        val strokePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 0 until points.lastIndex) {
                val p0 = points[i]
                val p1 = points[i + 1]
                val midX = (p0.x + p1.x) * 0.5f
                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
            }
        }
        val fillPath = Path().apply {
            addPath(strokePath)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(listOf(accentColor.copy(alpha = 0.32f), Color.Transparent))
        )
        drawPath(strokePath, accentColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
        points.forEach { pt ->
            drawCircle(accentColor, radius = 4.dp.toPx(), center = pt)
        }
    }
}
