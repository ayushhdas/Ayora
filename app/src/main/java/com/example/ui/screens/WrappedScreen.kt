package com.example.ui.screens

import android.content.Intent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.TrackEntity
import com.example.data.wrapped.RankedItem
import com.example.data.wrapped.WrappedReport
import com.example.data.wrapped.WrappedTimeRange
import com.example.ui.components.TrackArtworkImage
import com.example.ui.theme.AmberSoundbar
import com.example.ui.theme.CoralAccent
import com.example.ui.theme.CyanSpeaker
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.GraphiteBg
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StudioHairlineBorder
import com.example.ui.theme.StudioStrongBorder
import com.example.ui.theme.VioletAccent
import com.example.ui.viewmodel.DualSyncViewModel
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

@Composable
fun WrappedScreen(
    viewModel: DualSyncViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val range by viewModel.wrappedRange.collectAsStateWithLifecycle()
    val report by viewModel.wrappedReport.collectAsStateWithLifecycle()
    val allTracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState(pageCount = { 4 })

    // Fast O(1) track artwork lookup by id / title / artist / album
    val trackById = remember(allTracks) { allTracks.associateBy { it.id } }
    val trackByAlbum = remember(allTracks) {
        allTracks.groupBy { it.album.lowercase() }.mapValues { (_, list) ->
            list.firstOrNull { !it.customCoverUri.isNullOrBlank() || !it.coverUrl.isNullOrBlank() } ?: list.first()
        }
    }
    val trackByArtist = remember(allTracks) {
        allTracks.groupBy { it.artist.lowercase() }.mapValues { (_, list) ->
            list.firstOrNull { !it.customCoverUri.isNullOrBlank() || !it.coverUrl.isNullOrBlank() } ?: list.first()
        }
    }

    fun resolveArtModel(item: RankedItem?): Any? {
        if (item == null) return null
        val byId = item.trackId?.let { trackById[it] }
        val match = byId
            ?: trackByAlbum[item.name.lowercase()]
            ?: trackByArtist[item.name.lowercase()]
            ?: trackByArtist[item.subtitle.lowercase()]
            ?: allTracks.firstOrNull { it.title.equals(item.name, ignoreCase = true) }
        return match?.customCoverUri ?: match?.coverUrl
    }

    // Build 9 distinct cover art models for the 3x3 Top Albums/Artists mosaic
    val collageModels: List<Any?> = remember(report, allTracks) {
        val picked = linkedSetOf<Any?>()
        report.topAlbums.forEach { item ->
            resolveArtModel(item)?.let { picked.add(it) }
        }
        report.topSongs.forEach { item ->
            resolveArtModel(item)?.let { picked.add(it) }
        }
        report.topArtists.forEach { item ->
            resolveArtModel(item)?.let { picked.add(it) }
        }
        // Fill remaining mosaic tiles from user library covers (preferring unique covers)
        val sortedLib = allTracks.sortedWith(
            compareByDescending<TrackEntity> { it.playCount }
                .thenByDescending { it.isFavorite }
                .thenByDescending { it.dateAddedSec }
        )
        for (t in sortedLib) {
            if (picked.size >= 9) break
            val art = t.customCoverUri ?: t.coverUrl
            if (art != null) picked.add(art)
        }
        val list = picked.toMutableList()
        if (list.isEmpty()) {
            List(9) { null }
        } else {
            while (list.size < 9) {
                list.add(list[list.size % picked.size])
            }
            list.take(9)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Export PNG CTA
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "LISTENING STORIES",
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanSpeaker
                )
                Text("Ayora Wrapped", style = MaterialTheme.typography.headlineLarge)
            }
            Button(
                onClick = {
                    viewModel.exportWrappedPngAndShare { uri ->
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share Ayora Wrapped Card"))
                    }
                },
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyanSpeaker,
                    contentColor = GraphiteBg
                ),
                modifier = Modifier.testTag("btn_share_wrapped_png")
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export PNG", fontWeight = FontWeight.Bold)
            }
        }

        // Time-range chips + Interactive Story Progress Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(WrappedTimeRange.entries, key = { it.name }) { r ->
                    FilterChip(
                        selected = range == r,
                        onClick = { viewModel.setWrappedRange(r) },
                        label = { Text(r.label) },
                        modifier = Modifier.testTag("wrapped_range_${r.name.lowercase()}")
                    )
                }
            }
        }

        // Spotify / Instagram-style Top Story Progress Indicators (clickable)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val slideLabels = listOf("Overview", "Top 5 Tracks", "Collage & Artists", "Listening DNA")
            repeat(4) { idx ->
                val isSelected = pagerState.currentPage == idx
                val isCompleted = idx < pagerState.currentPage
                val progress by animateFloatAsState(
                    targetValue = if (isSelected || isCompleted) 1f else 0f,
                    animationSpec = tween(360, easing = FastOutSlowInEasing),
                    label = "story_bar_$idx"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { scope.launch { pagerState.animateScrollToPage(idx) } }
                        .padding(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progress)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) CyanSpeaker else Color.White.copy(alpha = 0.55f)
                                )
                        )
                    }
                    Text(
                        text = slideLabels[idx],
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Full-Bleed Swipeable Story Cards with smooth depth & animated reveal transitions
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(bottom = 78.dp),
            pageSpacing = 18.dp,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).absoluteValue
            val isActivePage = pagerState.currentPage == page

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val scale = 1f - (pageOffset.coerceIn(0f, 1f) * 0.045f)
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - (pageOffset.coerceIn(0f, 1f) * 0.25f)
                    }
            ) {
                when (page) {
                    0 -> WrappedOverviewStoryCard(
                        report = report,
                        isActive = isActivePage,
                        mostReplayedArt = resolveArtModel(report.mostReplayedTrack)
                            ?: allTracks.firstOrNull()?.let { it.customCoverUri ?: it.coverUrl }
                    )
                    1 -> WrappedTopTracksStoryCard(
                        report = report,
                        fallbackTracks = allTracks,
                        isActive = isActivePage,
                        artResolver = ::resolveArtModel
                    )
                    2 -> WrappedCollageStoryCard(
                        report = report,
                        collageModels = collageModels,
                        isActive = isActivePage
                    )
                    else -> WrappedDnaStoryCard(
                        report = report,
                        isActive = isActivePage
                    )
                }
            }
        }
    }
}

@Composable
private fun StoryRadialCanvasFrame(
    primaryGlow: Color,
    secondaryGlow: Color,
    tertiaryGlow: Color,
    ringAccent: Color,
    content: @Composable (isWide: Boolean) -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(30.dp))
            .background(Color(0xFF0E1018))
            .border(1.dp, StudioStrongBorder, RoundedCornerShape(30.dp))
    ) {
        val isWide = maxWidth >= 640.dp

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Rich multi-blob radial mesh gradient
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primaryGlow.copy(alpha = 0.56f), primaryGlow.copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(w * 0.18f, h * 0.16f),
                    radius = maxOf(w, h) * 0.72f
                ),
                center = Offset(w * 0.18f, h * 0.16f),
                radius = maxOf(w, h) * 0.72f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(secondaryGlow.copy(alpha = 0.48f), secondaryGlow.copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(w * 0.88f, h * 0.84f),
                    radius = maxOf(w, h) * 0.68f
                ),
                center = Offset(w * 0.88f, h * 0.84f),
                radius = maxOf(w, h) * 0.68f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(tertiaryGlow.copy(alpha = 0.30f), Color.Transparent),
                    center = Offset(w * 0.82f, h * 0.18f),
                    radius = maxOf(w, h) * 0.45f
                ),
                center = Offset(w * 0.82f, h * 0.18f),
                radius = maxOf(w, h) * 0.45f
            )

            // Crisp studio acoustic concentric arcs in corner
            for (r in 1..4) {
                drawCircle(
                    color = ringAccent.copy(alpha = 0.08f),
                    radius = r * minOf(w, h) * 0.16f,
                    center = Offset(w * 0.92f, h * 0.12f),
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isWide) 32.dp else 22.dp)
        ) {
            content(isWide)
        }
    }
}

@Composable
private fun WrappedOverviewStoryCard(
    report: WrappedReport,
    isActive: Boolean,
    mostReplayedArt: Any?
) {
    var revealed by remember(isActive, report.range) { mutableStateOf(false) }
    LaunchedEffect(isActive, report.range) {
        revealed = isActive
    }
    val revealProgress by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.15f,
        animationSpec = tween(620, easing = FastOutSlowInEasing),
        label = "overview_reveal"
    )

    val hours = report.totalMinutes / 60
    val remMin = report.totalMinutes % 60
    val heroNumber = if (hours > 0) "${hours}h ${remMin}m" else "${report.totalMinutes}"
    val heroUnit = if (hours > 0) "TOTAL LISTENING TIME" else "MINUTES IN SOUND"

    StoryRadialCanvasFrame(
        primaryGlow = CyanSpeaker,
        secondaryGlow = AmberSoundbar,
        tertiaryGlow = VioletAccent,
        ringAccent = CyanSpeaker
    ) { isWide ->
        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = revealProgress.coerceIn(0f, 1f)
                        translationY = (1f - revealProgress) * 26f
                    },
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left editorial display hero
                Column(
                    modifier = Modifier.weight(1.1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = Color.White.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, StudioStrongBorder),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = AmberSoundbar, modifier = Modifier.size(16.dp))
                            Text(
                                "${report.range.label.uppercase()} WRAPPED",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }

                    Text(
                        text = heroNumber,
                        fontFamily = DisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 72.sp,
                        lineHeight = 74.sp,
                        letterSpacing = (-2.2).sp,
                        color = Color.White
                    )
                    Text(
                        text = heroUnit,
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanSpeaker
                    )

                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StoryMetricTile("${report.totalSessions}", "SESSIONS", CyanSpeaker, Modifier.weight(1f))
                        StoryMetricTile("${report.dailyStreakDays}d", "STREAK", AmberSoundbar, Modifier.weight(1f))
                        StoryMetricTile(report.peakTimeTitle, report.peakHourLabel, CoralAccent, Modifier.weight(1.25f))
                    }
                }

                // Right signature highlight panel (Most Replayed Track with full album art)
                Surface(
                    color = Color.Black.copy(alpha = 0.34f),
                    border = BorderStroke(1.dp, StudioStrongBorder),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(0.9f)
                        .fillMaxHeight(0.86f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(22.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "MOST REPLAYED ANTHEM",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberSoundbar
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            TrackArtworkImage(
                                artModel = mostReplayedArt,
                                contentDescription = report.mostReplayedTrack?.name ?: "Top track artwork",
                                thumbnailMode = false,
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(20.dp))
                                    .border(1.dp, StudioStrongBorder, RoundedCornerShape(20.dp))
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = report.mostReplayedTrack?.name ?: "Ready for Your #1 Track",
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = report.mostReplayedTrack?.let { "${it.subtitle} • ${it.playCount} plays • ${it.totalMinutes} min" }
                                    ?: "Play any track to lock in your #1 anthem",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = revealProgress.coerceIn(0f, 1f)
                        translationY = (1f - revealProgress) * 24f
                    },
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${report.range.label.uppercase()} WRAPPED", style = MaterialTheme.typography.labelMedium, color = CyanSpeaker)
                    Text(
                        text = heroNumber,
                        fontFamily = DisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 60.sp,
                        lineHeight = 62.sp,
                        color = Color.White
                    )
                    Text(heroUnit, style = MaterialTheme.typography.labelMedium, color = AmberSoundbar)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    StoryMetricTile("${report.totalSessions}", "SESSIONS", CyanSpeaker, Modifier.weight(1f))
                    StoryMetricTile("${report.dailyStreakDays}d", "STREAK", AmberSoundbar, Modifier.weight(1f))
                }

                Surface(
                    color = Color.Black.copy(alpha = 0.36f),
                    border = BorderStroke(1.dp, StudioStrongBorder),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        TrackArtworkImage(
                            artModel = mostReplayedArt,
                            contentDescription = "Most replayed track",
                            thumbnailMode = true,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("MOST REPLAYED", style = MaterialTheme.typography.labelSmall, color = AmberSoundbar)
                            Text(
                                report.mostReplayedTrack?.name ?: "Start playing to crown #1",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                report.mostReplayedTrack?.let { "${it.subtitle} • ${it.playCount} plays" } ?: "Ayora Audio",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WrappedTopTracksStoryCard(
    report: WrappedReport,
    fallbackTracks: List<TrackEntity>,
    isActive: Boolean,
    artResolver: (RankedItem) -> Any?
) {
    val displayTracks = remember(report.topSongs, fallbackTracks) {
        if (report.topSongs.isNotEmpty()) {
            report.topSongs.take(5)
        } else {
            fallbackTracks.take(5).mapIndexed { idx, t ->
                RankedItem(
                    name = t.title,
                    subtitle = t.artist,
                    playCount = t.playCount.coerceAtLeast(5 - idx),
                    totalMinutes = ((t.durationMs / 60_000L).toInt()).coerceAtLeast(1),
                    trackId = t.id
                )
            }
        }
    }
    val isPreviewFallback = report.topSongs.isEmpty()
    val maxScore = (displayTracks.maxOfOrNull { it.playCount } ?: 1).coerceAtLeast(1)

    StoryRadialCanvasFrame(
        primaryGlow = CoralAccent,
        secondaryGlow = VioletAccent,
        tertiaryGlow = CyanSpeaker,
        ringAccent = CoralAccent
    ) { isWide ->
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = CoralAccent, modifier = Modifier.size(18.dp))
                        Text(
                            if (isPreviewFallback) "LIBRARY SPOTLIGHT • TOP 5" else "YOUR HEAVY ROTATION",
                            style = MaterialTheme.typography.labelMedium,
                            color = CoralAccent
                        )
                    }
                    Text(
                        "Top 5 Tracks",
                        fontFamily = DisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isWide) 46.sp else 36.sp,
                        lineHeight = if (isWide) 50.sp else 40.sp,
                        color = Color.White
                    )
                }
                Text(
                    "#1–#5",
                    fontFamily = DisplayFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isWide) 56.sp else 40.sp,
                    color = Color.White.copy(alpha = 0.16f)
                )
            }

            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                displayTracks.forEachIndexed { idx, item ->
                    val targetFraction = (item.playCount.toFloat() / maxScore.toFloat()).coerceIn(0.18f, 1f)
                    val animatedFraction by animateFloatAsState(
                        targetValue = if (isActive) targetFraction else 0.05f,
                        animationSpec = tween(durationMillis = 520 + idx * 110, easing = FastOutSlowInEasing),
                        label = "bar_song_$idx"
                    )
                    val barColor = when (idx) {
                        0 -> CoralAccent
                        1 -> AmberSoundbar
                        2 -> CyanSpeaker
                        3 -> VioletAccent
                        else -> EmeraldOk
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "0${idx + 1}",
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = barColor,
                            modifier = Modifier.width(30.dp)
                        )
                        TrackArtworkImage(
                            artModel = artResolver(item),
                            contentDescription = item.name,
                            thumbnailMode = true,
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, StudioStrongBorder, RoundedCornerShape(12.dp))
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = if (isPreviewFallback) "Ready" else "${item.playCount}x • ${item.totalMinutes}m",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = barColor
                                )
                            }
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.68f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            // Visual proportional progress bar
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.10f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(animatedFraction)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(barColor, barColor.copy(alpha = 0.55f))
                                            )
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WrappedCollageStoryCard(
    report: WrappedReport,
    collageModels: List<Any?>,
    isActive: Boolean
) {
    val topArtists = report.topArtists.take(4)
    val topAlbums = report.topAlbums.take(4)
    val maxArtistMin = (topArtists.maxOfOrNull { it.totalMinutes } ?: 1).coerceAtLeast(1)

    StoryRadialCanvasFrame(
        primaryGlow = AmberSoundbar,
        secondaryGlow = VioletAccent,
        tertiaryGlow = CoralAccent,
        ringAccent = AmberSoundbar
    ) { isWide ->
        if (isWide) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: Crisp 3x3 Top Albums/Artists Cover Collage
                Box(
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    CoverCollage3x3(
                        models = collageModels,
                        modifier = Modifier
                            .fillMaxHeight(0.92f)
                            .aspectRatio(1f)
                    )
                }

                // Right: Top Artists & Top Albums Visual Bars
                Column(
                    modifier = Modifier
                        .weight(1.05f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("SOUNDSTAGE MOSAIC", style = MaterialTheme.typography.labelMedium, color = AmberSoundbar)
                        Text(
                            "Top Artists & Albums",
                            fontFamily = DisplayFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 36.sp,
                            lineHeight = 40.sp,
                            color = Color.White
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("TOP ARTISTS", style = MaterialTheme.typography.labelSmall, color = CyanSpeaker)
                        if (topArtists.isEmpty()) {
                            Text(
                                "Play tracks across your library to rank your top artists.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.70f)
                            )
                        } else {
                            topArtists.forEachIndexed { i, artist ->
                                val frac = (artist.totalMinutes.toFloat() / maxArtistMin.toFloat()).coerceIn(0.22f, 1f)
                                val animFrac by animateFloatAsState(
                                    targetValue = if (isActive) frac else 0.05f,
                                    animationSpec = tween(500 + i * 90, easing = FastOutSlowInEasing),
                                    label = "artist_bar_$i"
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(
                                            "${i + 1}. ${artist.name}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text("${artist.totalMinutes}m • ${artist.playCount}x", style = MaterialTheme.typography.labelSmall, color = CyanSpeaker)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.10f))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .fillMaxWidth(animFrac)
                                                .clip(CircleShape)
                                                .background(Brush.horizontalGradient(listOf(CyanSpeaker, VioletAccent)))
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("TOP ALBUMS", style = MaterialTheme.typography.labelSmall, color = AmberSoundbar)
                        if (topAlbums.isEmpty()) {
                            Text(
                                "Your 3×3 mosaic automatically showcases your library's standout covers.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.68f)
                            )
                        } else {
                            topAlbums.take(3).forEachIndexed { i, alb ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${i + 1}. ${alb.name}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text("${alb.totalMinutes} min", style = MaterialTheme.typography.labelSmall, color = AmberSoundbar)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text("SOUNDSTAGE MOSAIC", style = MaterialTheme.typography.labelSmall, color = AmberSoundbar)
                    Text("Top Artists & Albums", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                }
                CoverCollage3x3(
                    models = collageModels,
                    modifier = Modifier
                        .widthIn(max = 260.dp)
                        .fillMaxWidth(0.76f)
                        .aspectRatio(1f)
                )
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (topArtists.take(3)).forEachIndexed { i, artist ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${i + 1}. ${artist.name}", style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${artist.totalMinutes}m", style = MaterialTheme.typography.labelSmall, color = CyanSpeaker)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverCollage3x3(
    models: List<Any?>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .border(1.5.dp, StudioStrongBorder, RoundedCornerShape(24.dp))
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (row in 0 until 3) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (col in 0 until 3) {
                    val idx = row * 3 + col
                    val model = models.getOrNull(idx)
                    TrackArtworkImage(
                        artModel = model,
                        contentDescription = "Top cover ${idx + 1}",
                        thumbnailMode = true,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                    )
                }
            }
        }
    }
}

@Composable
private fun WrappedDnaStoryCard(
    report: WrappedReport,
    isActive: Boolean
) {
    val genres = report.topGenres.ifEmpty {
        listOf(
            RankedItem("32-Bit Hi-Res PCM", "Ayora Audio Engine", 4, 24),
            RankedItem("Studio Reference", "Lossless Calibration", 3, 18),
            RankedItem("Acoustic Stage", "Nearfield + Soundbar", 2, 12)
        )
    }
    val maxGenreMin = (genres.maxOfOrNull { it.totalMinutes } ?: 1).coerceAtLeast(1)

    StoryRadialCanvasFrame(
        primaryGlow = EmeraldOk,
        secondaryGlow = CyanSpeaker,
        tertiaryGlow = VioletAccent,
        ringAccent = EmeraldOk
    ) { isWide ->
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    color = Color.White.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, StudioStrongBorder),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = EmeraldOk, modifier = Modifier.size(16.dp))
                        Text("YOUR LISTENING DNA", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }

                Text(
                    text = report.listeningDnaTitle,
                    fontFamily = DisplayFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isWide) 58.sp else 40.sp,
                    lineHeight = if (isWide) 62.sp else 44.sp,
                    letterSpacing = (-1.4).sp,
                    color = Color.White
                )
                Text(
                    text = report.listeningDnaDescription,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.80f),
                    modifier = Modifier.widthIn(max = 640.dp)
                )
            }

            // Middle: Top Genres Visual Bars
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("SIGNATURE GENRE SPECTRUM", style = MaterialTheme.typography.labelSmall, color = CyanSpeaker)
                genres.take(4).forEachIndexed { idx, genre ->
                    val frac = (genre.totalMinutes.toFloat() / maxGenreMin.toFloat()).coerceIn(0.24f, 1f)
                    val animFrac by animateFloatAsState(
                        targetValue = if (isActive) frac else 0.08f,
                        animationSpec = tween(520 + idx * 100, easing = FastOutSlowInEasing),
                        label = "genre_bar_$idx"
                    )
                    val gColor = when (idx) {
                        0 -> EmeraldOk
                        1 -> CyanSpeaker
                        2 -> VioletAccent
                        else -> AmberSoundbar
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            genre.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(if (isWide) 180.dp else 120.dp)
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(animFrac)
                                    .clip(CircleShape)
                                    .background(gColor)
                            )
                        }
                        Text(
                            "${genre.totalMinutes}m",
                            style = MaterialTheme.typography.labelSmall,
                            color = gColor,
                            modifier = Modifier.width(44.dp)
                        )
                    }
                }
            }

            // Bottom Peak Vibe & DualSync Hardware Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.34f),
                    border = BorderStroke(1.dp, StudioHairlineBorder),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.NightsStay, contentDescription = null, tint = AmberSoundbar)
                        Column {
                            Text("PEAK LISTENING WINDOW", style = MaterialTheme.typography.labelSmall, color = AmberSoundbar)
                            Text("${report.peakTimeTitle} • ${report.peakHourLabel}", style = MaterialTheme.typography.titleSmall, color = Color.White)
                        }
                    }
                }
                if (isWide) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.34f),
                        border = BorderStroke(1.dp, StudioHairlineBorder),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = CyanSpeaker)
                            Column {
                                Text("AYORA HI-RES AUDIO ENGINE", style = MaterialTheme.typography.labelSmall, color = CyanSpeaker)
                                Text("32-Bit Float PCM • Local-First Studio", style = MaterialTheme.typography.titleSmall, color = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StoryMetricTile(
    value: String,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.Black.copy(alpha = 0.32f),
        border = BorderStroke(1.dp, StudioHairlineBorder),
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.66f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
