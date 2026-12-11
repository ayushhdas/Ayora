package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.PlaybackContextType
import com.example.data.db.TrackEntity
import com.example.data.library.HeavyRotationAlbum
import com.example.data.library.HomeMixEngine
import com.example.data.library.MixPalette
import com.example.data.library.SmartOfflineMix
import com.example.data.library.SongQuickFilter
import com.example.data.library.SongSortMode
import com.example.ui.components.AyoraWordmark
import com.example.ui.components.SonicAdventureSheet
import com.example.ui.components.TrackArtworkImage
import com.example.ui.components.formatDurationMs
import com.example.ui.components.specularGlassTopEdge
import com.example.ui.theme.AmberSoundbar
import com.example.ui.theme.AyoraCyan
import com.example.ui.theme.AyoraMagenta
import com.example.ui.theme.AyoraViolet
import com.example.ui.theme.CoralAccent
import com.example.ui.theme.CyanSpeaker
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StudioHairlineBorder
import com.example.ui.theme.StudioStrongBorder
import com.example.ui.theme.VioletAccent
import com.example.ui.viewmodel.DualSyncViewModel
import com.example.ui.viewmodel.NavTab
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: DualSyncViewModel,
    onOpenQuickTheme: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val dashboard by viewModel.homeDashboard.collectAsStateWithLifecycle()
    val allTracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val audioConfig by viewModel.audioConfig.collectAsStateWithLifecycle()
    val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val currentTrackId = playbackState.currentTrack?.id

    var inspectingMix by remember { mutableStateOf<SmartOfflineMix?>(null) }
    var inspectingAlbum by remember { mutableStateOf<HeavyRotationAlbum?>(null) }
    var showSonicAdventure by remember { mutableStateOf(false) }

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasAudioPerm = granted
        if (granted) viewModel.rescanLibrary()
    }
    val safFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.addPinnedSafFolder(uri)
    }

    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Late night sessions"
        }
    }

    val heroTrack = playbackState.currentTrack ?: dashboard.quickPicks.firstOrNull() ?: allTracks.firstOrNull()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .testTag("home_dashboard_list"),
        contentPadding = PaddingValues(top = 16.dp, bottom = 144.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // 1. Ayora Brand Header & Quick Actions
        item(key = "home_header", contentType = "header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AyoraWordmark(iconSize = 30.dp, showSubtitle = false)
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append("${dashboard.totalTrackCount} local tracks")
                                if (dashboard.newThisWeekCount > 0) {
                                    append(" • ${dashboard.newThisWeekCount} new this week")
                                }
                                append(" • 32-Bit Float PCM")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalIconButton(
                            onClick = onOpenQuickTheme,
                            modifier = Modifier.testTag("home_btn_quick_theme")
                        ) {
                            Icon(Icons.Rounded.Palette, contentDescription = "Themes & Accent")
                        }

                        FilledTonalIconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("home_btn_settings")
                        ) {
                            Icon(Icons.Rounded.Settings, contentDescription = "Ayora Settings")
                        }

                        FilledTonalButton(
                            onClick = {
                                if (allTracks.isNotEmpty()) {
                                    viewModel.controller.playTrackList(allTracks.shuffled(), 0)
                                    viewModel.selectTab(NavTab.NOW_PLAYING)
                                }
                            },
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.testTag("home_btn_shuffle_all")
                        ) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Shuffle")
                        }

                        OutlinedButton(
                            onClick = {
                                if (hasAudioPerm) viewModel.rescanLibrary()
                                else permLauncher.launch(audioPermission)
                            },
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.testTag("home_btn_scan")
                        ) {
                            if (isScanning) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (hasAudioPerm) "Scan" else "Grant")
                        }
                    }
                }

                if (!hasAudioPerm) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, StudioHairlineBorder),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = AyoraCyan)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Index your local music library", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Scan FLAC, WAV, Opus, M4A & MP3 files or pin a SAF folder. Ayora stays 100% local-first.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(onClick = { permLauncher.launch(audioPermission) }) {
                                Text("Scan")
                            }
                            OutlinedButton(onClick = { safFolderLauncher.launch(null) }) {
                                Text("SAF")
                            }
                        }
                    }
                }
            }
        }

        // 1b. Full-Bleed Editorial "Continue Listening / Tonight's Spotlight" Hero Banner
        if (heroTrack != null) {
            item(key = "home_editorial_hero", contentType = "editorial_hero") {
                EditorialHeroBanner(
                    track = heroTrack,
                    isCurrentlyPlaying = playbackState.isPlaying && playbackState.currentTrack?.id == heroTrack.id,
                    dualOutputEnabled = audioConfig.dualOutputModeEnabled,
                    delayMs = audioConfig.delayMs,
                    dualActive = diagnostics.isDualActive,
                    onResumePlayback = {
                        if (playbackState.currentTrack?.id == heroTrack.id) {
                            if (!playbackState.isPlaying) viewModel.controller.togglePlayPause()
                        } else {
                            val list = dashboard.quickPicks.ifEmpty { allTracks }
                            val idx = list.indexOfFirst { it.id == heroTrack.id }.coerceAtLeast(0)
                            viewModel.controller.playTrackList(list, idx)
                        }
                        viewModel.selectTab(NavTab.NOW_PLAYING)
                    },
                    onOpenSonicAdventure = { showSonicAdventure = true },
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        }

        // 1c. Sonic Adventure (Offline Mood-Bridge Builder) Feature Card
        item(key = "home_sonic_adventure", contentType = "sonic_adventure") {
            Surface(
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, AyoraCyan.copy(alpha = 0.35f)),
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .specularGlassTopEdge(24f)
                    .clickable { showSonicAdventure = true }
                    .testTag("home_card_sonic_adventure")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFF0B273A),
                                    Color(0xFF1A1533),
                                    Color(0xFF33112B)
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Brush.linearGradient(listOf(AyoraCyan, AyoraViolet, AyoraMagenta))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Explore, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "SONIC ADVENTURE • MOOD-BRIDGE BUILDER",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = AyoraCyan
                            )
                            Text(
                                text = "Bridge any two songs into a smooth journey",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                            Text(
                                text = "Pick a Start + Destination track — Ayora generates an 8–12 song offline BPM & mood transition.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.76f)
                            )
                        }
                        FilledTonalButton(
                            onClick = { showSonicAdventure = true },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("btn_open_sonic_adventure")
                        ) {
                            Text("Build")
                        }
                    }
                }
            }
        }

        // 2. Quick Picks (2x4 Grid on Tablet, 4x2 Grid on Compact)
        if (dashboard.quickPicks.isNotEmpty()) {
            item(key = "home_quick_picks", contentType = "quick_picks") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SectionHeader(
                        title = "Quick Picks",
                        subtitle = "Recently added & favorites ready for 1-tap playback",
                        actionLabel = "All Songs",
                        onAction = {
                            viewModel.openLibrarySongsSorted(SongSortMode.RECENTLY_ADDED, SongQuickFilter.ALL)
                        }
                    )

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val columns = if (maxWidth >= 680.dp) 4 else 2
                        val rows = dashboard.quickPicks.chunked(columns)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            rows.forEachIndexed { rowIdx, rowTracks ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowTracks.forEachIndexed { colIdx, track ->
                                        val globalIdx = rowIdx * columns + colIdx
                                        QuickPickTile(
                                            track = track,
                                            isPlayingCurrent = track.id == currentTrackId,
                                            onClick = {
                                                viewModel.controller.playTrackList(dashboard.quickPicks, globalIdx)
                                                viewModel.selectTab(NavTab.NOW_PLAYING)
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    repeat(columns - rowTracks.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Recently Added (Newest First horizontal square-card carousel)
        if (dashboard.recentlyAdded.isNotEmpty()) {
            item(key = "home_recently_added", contentType = "carousel") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Recently Added",
                        subtitle = "Newest local files & Hi-Res tracks first",
                        actionLabel = "See all",
                        onAction = {
                            viewModel.openLibrarySongsSorted(SongSortMode.RECENTLY_ADDED, SongQuickFilter.ALL)
                        },
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(
                            items = dashboard.recentlyAdded,
                            key = { _, item -> "recent_${item.id}" },
                            contentType = { _, _ -> "recent_square_card" }
                        ) { index, track ->
                            SquareTrackCard(
                                track = track,
                                badgeText = HomeMixEngine.relativeAddedTag(track.dateAddedSec),
                                isActive = track.id == currentTrackId,
                                onClick = {
                                    viewModel.controller.playTrackList(dashboard.recentlyAdded, index)
                                    viewModel.selectTab(NavTab.NOW_PLAYING)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 4. Time-Capsule & Rule-Based Smart Mixes ("Made For You")
        if (dashboard.smartMixes.isNotEmpty()) {
            item(key = "home_made_for_you", contentType = "smart_mixes") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Time-Capsule & Smart Mixes",
                        subtitle = "Unheard Gems, Heavy Rotation, Added Together & Same-Era mixes built offline",
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(
                            items = dashboard.smartMixes,
                            key = { it.id },
                            contentType = { "smart_mix_card" }
                        ) { mix ->
                            SmartMixCard(
                                mix = mix,
                                onOpenMix = { inspectingMix = mix },
                                onPlayMix = {
                                    viewModel.controller.playTrackList(mix.tracks, 0, PlaybackContextType.MIX)
                                    viewModel.selectTab(NavTab.NOW_PLAYING)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 5. Listen Again / Heavy Rotation (Most-Played Tracks)
        if (dashboard.listenAgainTracks.isNotEmpty()) {
            item(key = "home_listen_again", contentType = "carousel") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Listen Again",
                        subtitle = "Your heavy rotation tracks from offline listening history",
                        actionLabel = "Most Played",
                        onAction = {
                            viewModel.openLibrarySongsSorted(SongSortMode.MOST_PLAYED, SongQuickFilter.ALL)
                        },
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(
                            items = dashboard.listenAgainTracks,
                            key = { _, item -> "listen_again_${item.id}" },
                            contentType = { _, _ -> "listen_again_card" }
                        ) { index, track ->
                            SquareTrackCard(
                                track = track,
                                badgeText = if (track.playCount > 0) "${track.playCount} plays" else null,
                                isActive = track.id == currentTrackId,
                                onClick = {
                                    viewModel.controller.playTrackList(dashboard.listenAgainTracks, index)
                                    viewModel.selectTab(NavTab.NOW_PLAYING)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 6. Heavy Rotation Albums (with Peeking Matte-Black Vinyl Disc)
        if (dashboard.heavyRotationAlbums.isNotEmpty()) {
            item(key = "home_heavy_albums", contentType = "carousel") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Heavy Rotation Albums",
                        subtitle = "Albums you keep coming back to — auto-gapless playback",
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        items(
                            items = dashboard.heavyRotationAlbums,
                            key = { "album_${it.albumName}" },
                            contentType = { "heavy_album_card" }
                        ) { album ->
                            val isAlbumPlaying = playbackState.isPlaying &&
                                album.tracks.any { it.id == currentTrackId }
                            HeavyAlbumCard(
                                album = album,
                                isSpinning = isAlbumPlaying,
                                onClick = { inspectingAlbum = album }
                            )
                        }
                    }
                }
            }
        }
    }

    // ---- Sonic Adventure Modal ----
    if (showSonicAdventure) {
        SonicAdventureSheet(
            tracks = allTracks,
            viewModel = viewModel,
            onPlayBridge = { bridgeTracks, saveName ->
                viewModel.playSonicAdventure(bridgeTracks, saveName)
                showSonicAdventure = false
                viewModel.selectTab(NavTab.NOW_PLAYING)
            },
            onDismiss = { showSonicAdventure = false }
        )
    }

    // ---- Smart Mix Inspector Sheet ----
    inspectingMix?.let { mix ->
        ModalBottomSheet(
            onDismissRequest = { inspectingMix = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(mix.reasonTag, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(mix.title, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "${mix.tracks.size} tracks • ${formatDurationMs(mix.totalDurationMs)} • ${mix.subtitle}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            viewModel.controller.playTrackList(mix.tracks, 0, PlaybackContextType.MIX)
                            inspectingMix = null
                            viewModel.selectTab(NavTab.NOW_PLAYING)
                        }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Play")
                        }
                        FilledTonalButton(onClick = {
                            viewModel.controller.playTrackList(mix.tracks.shuffled(), 0, PlaybackContextType.MIX)
                            inspectingMix = null
                            viewModel.selectTab(NavTab.NOW_PLAYING)
                        }) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(mix.tracks, key = { _, t -> "mix_tr_${t.id}" }) { idx, tr ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    viewModel.controller.playTrackList(mix.tracks, idx, PlaybackContextType.MIX)
                                    inspectingMix = null
                                    viewModel.selectTab(NavTab.NOW_PLAYING)
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackArtworkImage(
                                artModel = tr.customCoverUri ?: tr.coverUrl,
                                contentDescription = tr.title,
                                thumbnailMode = true,
                                cacheKey = tr.id,
                                track = tr,
                                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tr.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${tr.artist} • ${tr.album}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                formatDurationMs(tr.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // ---- Heavy Rotation Album Preview Sheet ----
    inspectingAlbum?.let { album ->
        val leadTrack = album.tracks.firstOrNull { !it.customCoverUri.isNullOrBlank() || !it.coverUrl.isNullOrBlank() }
            ?: album.tracks.firstOrNull()
        ModalBottomSheet(
            onDismissRequest = { inspectingAlbum = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        TrackArtworkImage(
                            artModel = album.coverArtModel,
                            contentDescription = album.albumName,
                            thumbnailMode = true,
                            track = leadTrack,
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(album.albumName, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${album.primaryArtist} • ${album.tracks.size} songs • Gapless",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(onClick = {
                        viewModel.controller.playTrackList(album.tracks, 0, PlaybackContextType.ALBUM)
                        inspectingAlbum = null
                        viewModel.selectTab(NavTab.NOW_PLAYING)
                    }) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Play")
                    }
                }

                LazyColumn(
                    modifier = Modifier.height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(album.tracks, key = { _, t -> "alb_tr_${t.id}" }) { idx, tr ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    viewModel.controller.playTrackList(album.tracks, idx, PlaybackContextType.ALBUM)
                                    inspectingAlbum = null
                                    viewModel.selectTab(NavTab.NOW_PLAYING)
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${idx + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(26.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tr.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(tr.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(formatDurationMs(tr.durationMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun EditorialHeroBanner(
    track: TrackEntity,
    isCurrentlyPlaying: Boolean,
    dualOutputEnabled: Boolean,
    delayMs: Int,
    dualActive: Boolean,
    onResumePlayback: () -> Unit,
    onOpenSonicAdventure: () -> Unit,
    modifier: Modifier = Modifier
) {
    val engineBadge = if (dualOutputEnabled) {
        "32-BIT FLOAT • DUAL-OUTPUT ${delayMs}ms ${if (dualActive) "LOCKED" else "READY"} • ${track.formatBadge}"
    } else {
        "32-BIT FLOAT PCM • PURE HI-RES ENGINE • ${track.formatBadge}"
    }

    Surface(
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.dp, StudioStrongBorder),
        color = Color.Transparent,
        modifier = modifier
            .fillMaxWidth()
            .specularGlassTopEdge(26f)
            .testTag("home_editorial_hero_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF0E293B),
                            Color(0xFF151926),
                            Color(0xFF281928)
                        )
                    )
                )
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrackArtworkImage(
                    artModel = track.customCoverUri ?: track.coverUrl,
                    contentDescription = track.title,
                    thumbnailMode = false,
                    cacheKey = track.id,
                    track = track,
                    modifier = Modifier
                        .size(116.dp)
                        .shadow(14.dp, RoundedCornerShape(18.dp), ambientColor = AyoraCyan, spotColor = AyoraMagenta)
                        .clip(RoundedCornerShape(18.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(18.dp))
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isCurrentlyPlaying) "NOW IN SESSION • AYORA HI-RES" else "CONTINUE LISTENING • TONIGHT'S SPOTLIGHT",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = AyoraCyan
                    )
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist}${if (track.album.isNotBlank()) " • ${track.album}" else ""}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = engineBadge,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = MonoFontFamily,
                            fontFeatureSettings = "tnum"
                        ),
                        color = AmberSoundbar
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onResumePlayback,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("btn_hero_resume_playback")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isCurrentlyPlaying) "Open Player" else "Resume Session")
                        }
                        OutlinedButton(
                            onClick = onOpenSonicAdventure,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = AyoraCyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Mood Bridge", color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun QuickPickTile(
    track: TrackEntity,
    isPlayingCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isPlayingCurrent) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            1.dp,
            if (isPlayingCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.50f) else StudioHairlineBorder
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .height(62.dp)
            .clickable(onClick = onClick)
            .testTag("quick_pick_${track.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrackArtworkImage(
                artModel = track.customCoverUri ?: track.coverUrl,
                contentDescription = track.title,
                thumbnailMode = true,
                cacheKey = track.id,
                track = track,
                modifier = Modifier
                    .size(62.dp)
                    .clip(RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp))
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (isPlayingCurrent) FontWeight.Bold else FontWeight.SemiBold
                    ),
                    color = if (isPlayingCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isPlayingCurrent) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = "Playing",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SquareTrackCard(
    track: TrackEntity,
    badgeText: String?,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(154.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("home_card_${track.id}")
    ) {
        Box(
            modifier = Modifier
                .size(154.dp)
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, StudioHairlineBorder, RoundedCornerShape(16.dp))
        ) {
            TrackArtworkImage(
                artModel = track.customCoverUri ?: track.coverUrl,
                contentDescription = track.title,
                thumbnailMode = true,
                cacheKey = track.id,
                track = track,
                modifier = Modifier.fillMaxSize()
            )
            if (!badgeText.isNullOrBlank()) {
                Surface(
                    color = Color.Black.copy(alpha = 0.68f),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            if (isActive) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = "Now playing", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artist,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HeavyAlbumCard(
    album: HeavyRotationAlbum,
    isSpinning: Boolean,
    onClick: () -> Unit
) {
    val leadTrack = remember(album.tracks) {
        album.tracks.firstOrNull { !it.customCoverUri.isNullOrBlank() || !it.coverUrl.isNullOrBlank() }
            ?: album.tracks.firstOrNull()
    }
    val spinAngle = if (isSpinning) {
        val transition = rememberInfiniteTransition(label = "album_vinyl_spin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
            label = "vinyl_rot"
        ).value
    } else 0f

    Column(
        modifier = Modifier
            .width(184.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .width(184.dp)
                .height(152.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(134.dp)
                    .graphicsLayer { rotationZ = spinAngle }
            ) {
                val r = size.minDimension * 0.5f
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                drawCircle(Color(0xFF0E0F14), radius = r, center = center)
                drawCircle(
                    color = Color.White.copy(alpha = 0.08f),
                    radius = r * 0.86f,
                    center = center,
                    style = Stroke(width = 1.dp.toPx())
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.06f),
                    radius = r * 0.70f,
                    center = center,
                    style = Stroke(width = 1.dp.toPx())
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.05f),
                    radius = r * 0.54f,
                    center = center,
                    style = Stroke(width = 1.dp.toPx())
                )
                drawCircle(AmberSoundbar.copy(alpha = 0.85f), radius = r * 0.30f, center = center)
                drawCircle(Color(0xFF0B0C10), radius = r * 0.07f, center = center)
            }

            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(150.dp)
                    .shadow(10.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, StudioHairlineBorder, RoundedCornerShape(16.dp))
            ) {
                TrackArtworkImage(
                    artModel = album.coverArtModel,
                    contentDescription = album.albumName,
                    thumbnailMode = true,
                    track = leadTrack,
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Rounded.Album, contentDescription = null, modifier = Modifier.size(12.dp))
                        Text("${album.tracks.size} tracks", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = album.albumName,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = album.primaryArtist,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SmartMixCard(
    mix: SmartOfflineMix,
    onOpenMix: () -> Unit,
    onPlayMix: () -> Unit
) {
    val gradientColors = when (mix.palette) {
        MixPalette.CYAN_DEEP -> listOf(Color(0xFF0E3A4E), Color(0xFF101624), Color(0xFF0E1018))
        MixPalette.INDIGO_MIDNIGHT -> listOf(Color(0xFF281F5A), Color(0xFF131526), Color(0xFF0E1018))
        MixPalette.CORAL_ENERGY -> listOf(Color(0xFF5A1D32), Color(0xFF1D1420), Color(0xFF0E1018))
        MixPalette.EMERALD_GEMS -> listOf(Color(0xFF114438), Color(0xFF111B1E), Color(0xFF0E1018))
        MixPalette.AMBER_ARTIST -> listOf(Color(0xFF563014), Color(0xFF1E1614), Color(0xFF0E1018))
    }
    val accent = when (mix.palette) {
        MixPalette.CYAN_DEEP -> CyanSpeaker
        MixPalette.INDIGO_MIDNIGHT -> VioletAccent
        MixPalette.CORAL_ENERGY -> CoralAccent
        MixPalette.EMERALD_GEMS -> EmeraldOk
        MixPalette.AMBER_ARTIST -> AmberSoundbar
    }

    val tr1 = mix.tracks.getOrNull(0)
    val tr2 = mix.tracks.getOrNull(1) ?: tr1
    val tr3 = mix.tracks.getOrNull(2) ?: tr2

    Card(
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, StudioStrongBorder),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        modifier = Modifier
            .width(264.dp)
            .height(228.dp)
            .specularGlassTopEdge(24f)
            .clickable(onClick = onOpenMix)
            .testTag("smart_mix_${mix.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(gradientColors))
                .padding(18.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .width(126.dp)
                            .height(82.dp)
                    ) {
                        TrackArtworkImage(
                            artModel = tr3?.customCoverUri ?: tr3?.coverUrl,
                            contentDescription = "",
                            thumbnailMode = true,
                            track = tr3,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .size(62.dp)
                                .graphicsLayer {
                                    rotationZ = 7.5f
                                    translationY = 4.dp.toPx()
                                }
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(12.dp))
                        )
                        TrackArtworkImage(
                            artModel = tr2?.customCoverUri ?: tr2?.coverUrl,
                            contentDescription = "",
                            thumbnailMode = true,
                            track = tr2,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(68.dp)
                                .graphicsLayer {
                                    rotationZ = 2.5f
                                    translationX = 4.dp.toPx()
                                    translationY = 2.dp.toPx()
                                }
                                .clip(RoundedCornerShape(13.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(13.dp))
                        )
                        TrackArtworkImage(
                            artModel = tr1?.customCoverUri ?: tr1?.coverUrl,
                            contentDescription = mix.title,
                            thumbnailMode = true,
                            track = tr1,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .size(76.dp)
                                .graphicsLayer { rotationZ = -2.5f }
                                .shadow(8.dp, RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.2.dp, Color.White.copy(alpha = 0.32f), RoundedCornerShape(14.dp))
                        )
                    }

                    Surface(
                        onClick = onPlayMix,
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.32f)),
                        modifier = Modifier.testTag("play_mix_${mix.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = "Play ${mix.title}",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Play",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(13.dp))
                        Text(
                            text = mix.reasonTag.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = accent
                        )
                    }
                    Text(
                        text = mix.title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = mix.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.76f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${mix.tracks.size} songs • ${formatDurationMs(mix.totalDurationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.56f)
                    )
                }
            }
        }
    }
}
