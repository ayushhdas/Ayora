package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.AudioGenome
import com.example.audio.DualAudioConfig
import com.example.audio.NowPlayingSkin
import com.example.audio.RepeatMode
import com.example.audio.ShuffleMode
import com.example.audio.SleepTimerMode
import com.example.audio.VisualizerMode
import com.example.data.cleaner.MetadataCleaner
import com.example.data.db.LyricsEntity
import com.example.data.network.LrcParser
import com.example.data.network.LyricCandidate
import com.example.data.network.SupportedTranslationLanguages
import com.example.ui.components.DualBeamPhaseIndicator
import com.example.ui.components.LivingAlbumColorMesh
import com.example.ui.components.LivingGlassArtworkSkin
import com.example.ui.components.MicroTickStudioSlider
import com.example.ui.components.RealWaveformSeekbar
import com.example.ui.components.TrackArtworkImage
import com.example.ui.components.VinylDeckArtworkSkin
import com.example.ui.components.formatDurationMs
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
import com.example.ui.viewmodel.NavTab
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    viewModel: DualSyncViewModel,
    modifier: Modifier = Modifier
) {
    val pb by viewModel.playbackState.collectAsStateWithLifecycle()
    val cfg by viewModel.audioConfig.collectAsStateWithLifecycle()
    val diag by viewModel.diagnostics.collectAsStateWithLifecycle()
    val prefs by viewModel.userPrefs.collectAsStateWithLifecycle()
    val lyrics by viewModel.currentLyrics.collectAsStateWithLifecycle()
    val candidates by viewModel.lyricCandidates.collectAsStateWithLifecycle()
    val lyricsLoading by viewModel.lyricsLoading.collectAsStateWithLifecycle()
    val translatedLines by viewModel.translatedLines.collectAsStateWithLifecycle()
    val translationLoading by viewModel.translationLoading.collectAsStateWithLifecycle()
    val activeTranslationLang by viewModel.activeTranslationLang.collectAsStateWithLifecycle()
    val savedQueues by viewModel.savedQueues.collectAsStateWithLifecycle()
    val linkedPairs by viewModel.linkedPairs.collectAsStateWithLifecycle()
    val currentTrackMemory by viewModel.currentTrackMemory.collectAsStateWithLifecycle()
    val showVisualizer by viewModel.showArtworkVisualizer.collectAsStateWithLifecycle()
    val visualizerMode by viewModel.visualizerMode.collectAsStateWithLifecycle()
    val genome by viewModel.audioGenome.collectAsStateWithLifecycle()
    val aura by viewModel.artworkAura.collectAsStateWithLifecycle()

    val activeSkin = remember(prefs.nowPlayingSkin) { NowPlayingSkin.fromPref(prefs.nowPlayingSkin) }

    // Right pane toggle for 12.7" Tablet 2-Pane layout: 0 = Live Synced Lyrics, 1 = Draggable Up Next Queue
    var rightPaneTab by remember { mutableIntStateOf(0) }

    var showMixerSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showLyricsSwitcher by remember { mutableStateOf(false) }
    var showTapToSyncSheet by remember { mutableStateOf(false) }
    var showTrackMemorySheet by remember { mutableStateOf(false) }
    var showTranslateSheet by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showNewQueueDialog by remember { mutableStateOf(false) }
    var fullScreenLyrics by remember { mutableStateOf(false) }
    var showRomanized by remember { mutableStateOf(false) }

    val track = pb.currentTrack
    val userAccent = Color(prefs.customAccentHex.toInt())

    val targetPrimary = remember(aura.primaryArgb, prefs.customAccentHex) {
        aura.primaryArgb?.let { Color(it) } ?: userAccent
    }
    val targetSecondary = remember(aura.secondaryArgb) {
        aura.secondaryArgb?.let { Color(it) } ?: VioletAccent
    }
    val targetDeep = remember(aura.deepArgb) {
        aura.deepArgb?.let { Color(it) } ?: Color(0xFF0E1D2F)
    }

    val auraPrimary by animateColorAsState(targetValue = targetPrimary, animationSpec = tween(900), label = "aura_primary")
    val auraSecondary by animateColorAsState(targetValue = targetSecondary, animationSpec = tween(900), label = "aura_secondary")
    val auraDeep by animateColorAsState(targetValue = targetDeep, animationSpec = tween(900), label = "aura_deep")

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(GraphiteBg)
    ) {
        LivingAlbumColorMesh(
            primary = auraPrimary,
            secondary = auraSecondary,
            deep = auraDeep,
            isPlaying = pb.isPlaying
        )

        val isTwoPane = maxWidth >= 840.dp
        val isMinimalLyricsMode = activeSkin == NowPlayingSkin.MINIMAL_LYRICS

        if (fullScreenLyrics || isMinimalLyricsMode) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (isTwoPane) 36.dp else 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Minimal Lyrics Focus Top Header (skin switcher + track chip)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TrackArtworkImage(
                            artModel = track?.customCoverUri ?: track?.coverUrl,
                            track = track,
                            contentDescription = track?.title ?: "Track",
                            thumbnailMode = true,
                            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(10.dp))
                        )
                        Column {
                            Text(
                                track?.title ?: "Ayora",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                track?.artist ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    NowPlayingSkinSwitcherPill(
                        activeSkin = activeSkin,
                        onSelectSkin = { skin ->
                            fullScreenLyrics = false
                            if (skin == NowPlayingSkin.DESK_CLOCK) {
                                viewModel.setAmbientConsoleMode(true)
                            } else {
                                viewModel.setNowPlayingSkin(skin)
                            }
                        }
                    )
                }

                SyncedLyricsPane(
                    lyrics = lyrics,
                    isLoading = lyricsLoading,
                    isPlaying = pb.isPlaying,
                    auraAccent = auraPrimary,
                    positionProvider = { viewModel.telemetry.positionMs.get() },
                    showRomanized = showRomanized,
                    translatedLines = translatedLines,
                    translationLoading = translationLoading,
                    activeTranslationLang = activeTranslationLang,
                    fullScreen = true,
                    onOpenTranslate = { showTranslateSheet = true },
                    onToggleFullScreen = {
                        fullScreenLyrics = false
                        if (isMinimalLyricsMode) viewModel.setNowPlayingSkin(NowPlayingSkin.FULL_BLEED)
                    },
                    onOpenTapToSync = { showTapToSyncSheet = true },
                    onChangeLyrics = {
                        track?.let {
                            val (t, a) = MetadataCleaner.extractSearchQuery(it.title, it.artist)
                            val cleanedQ = listOf(t, a).filter { s -> s.isNotBlank() }.joinToString(" ")
                            viewModel.controller.searchLyricsByCustomQuery(cleanedQ)
                        }
                        showLyricsSwitcher = true
                    },
                    onAdjustOffset = { viewModel.controller.adjustLyricsOffset(it) },
                    onSeekTo = { viewModel.controller.seekTo(it) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                )

                // Compact Waveform + Play/Pause in Minimal Lyrics mode
                RealWaveformSeekbar(
                    trackSeed = track?.id ?: "ayora",
                    telemetry = viewModel.telemetry,
                    positionProvider = { viewModel.telemetry.positionMs.get() },
                    durationMs = track?.durationMs ?: 1L,
                    isPlaying = pb.isPlaying,
                    abLoop = pb.abLoop,
                    accentColor = auraPrimary,
                    onSeek = { viewModel.controller.seekTo(it) }
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (isTwoPane) 28.dp else 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Bar: 4-Style Switcher + Visualizer Cycle + Per-Track Memory
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NowPlayingSkinSwitcherPill(
                        activeSkin = activeSkin,
                        onSelectSkin = { skin ->
                            if (skin == NowPlayingSkin.DESK_CLOCK) {
                                viewModel.setAmbientConsoleMode(true)
                            } else {
                                viewModel.setNowPlayingSkin(skin)
                            }
                        }
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 144 Hz Reactive Visualizer Cycle Chip
                        Surface(
                            onClick = {
                                if (!showVisualizer) {
                                    viewModel.toggleArtworkVisualizer()
                                } else {
                                    val modes = VisualizerMode.entries
                                    val nextIdx = (modes.indexOf(visualizerMode) + 1) % modes.size
                                    if (nextIdx == 0) viewModel.toggleArtworkVisualizer()
                                    else viewModel.setVisualizerMode(modes[nextIdx])
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (showVisualizer) auraPrimary.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, if (showVisualizer) auraPrimary else StudioHairlineBorder),
                            modifier = Modifier.testTag("btn_cycle_visualizer")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.Equalizer, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                Text(
                                    if (showVisualizer) visualizerMode.label else "Visualizer",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White
                                )
                            }
                        }

                        if (track != null) {
                            Surface(
                                onClick = { showTrackMemorySheet = true },
                                shape = RoundedCornerShape(999.dp),
                                color = if (currentTrackMemory != null) EmeraldOk.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.10f),
                                border = BorderStroke(1.dp, if (currentTrackMemory != null) EmeraldOk else StudioHairlineBorder),
                                modifier = Modifier.testTag("btn_track_memory")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Rounded.Memory, contentDescription = null, tint = if (currentTrackMemory != null) EmeraldOk else Color.White, modifier = Modifier.size(14.dp))
                                    Text(
                                        if (currentTrackMemory != null) "Memory ON" else "Track Memory",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }

                if (isTwoPane) {
                    // Flagship 12.7" Landscape 2-Pane Now Playing Layout
                    // Left: Artwork + Metadata + Waveform + Controls | Right: Toggleable Live Lyrics / Draggable Queue
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left Pane
                        Column(
                            modifier = Modifier
                                .weight(1.02f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.weight(1f)
                            ) {
                                val stageMod = Modifier
                                    .widthIn(min = 240.dp, max = 320.dp)
                                    .fillMaxWidth(0.76f)
                                    .aspectRatio(1f)
                                when (activeSkin) {
                                    NowPlayingSkin.SPINNING_VINYL -> VinylDeckArtworkSkin(
                                        track = track,
                                        glowPrimary = auraPrimary,
                                        isPlaying = pb.isPlaying,
                                        coverSwipeSkipsTrack = prefs.coverSwipeSkipsTrack,
                                        onTogglePlay = { viewModel.controller.togglePlayPause() },
                                        onLongPressLyrics = { rightPaneTab = 0 },
                                        onSwipeNext = { viewModel.controller.skipNext() },
                                        onSwipePrev = { viewModel.controller.skipPrevious() },
                                        modifier = stageMod
                                    )
                                    else -> LivingGlassArtworkSkin(
                                        track = track,
                                        glowPrimary = auraPrimary,
                                        glowSecondary = auraSecondary,
                                        showVisualizer = showVisualizer,
                                        isPlaying = pb.isPlaying,
                                        telemetry = viewModel.telemetry,
                                        visualizerMode = visualizerMode,
                                        coverSwipeSkipsTrack = prefs.coverSwipeSkipsTrack,
                                        coverTapTogglesLyrics = prefs.coverTapTogglesLyrics,
                                        onTapToggleLyrics = { rightPaneTab = if (rightPaneTab == 0) 1 else 0 },
                                        onToggleVisualizer = { viewModel.toggleArtworkVisualizer() },
                                        onDoubleTapFav = { viewModel.controller.toggleFavoriteCurrent() },
                                        onSwipeNext = { viewModel.controller.skipNext() },
                                        onSwipePrev = { viewModel.controller.skipPrevious() },
                                        onSwipeDownCollapse = { viewModel.selectTab(NavTab.HOME) },
                                        onSwipeUpLyrics = { fullScreenLyrics = true },
                                        modifier = stageMod
                                    )
                                }

                                Spacer(Modifier.height(12.dp))
                                TrackMetaAndActions(
                                    trackTitle = track?.title ?: "Ready to Play",
                                    trackArtist = track?.artist ?: "Select a local track in Ayora",
                                    albumYear = buildString {
                                        append(track?.album ?: "Ayora Studio")
                                        if ((track?.year ?: 0) > 0) append(" • ${track?.year}")
                                    },
                                    formatBadge = track?.formatBadge ?: "PCM 32-bit / 48 kHz",
                                    isFavorite = track?.isFavorite == true,
                                    abLoopLabel = when {
                                        pb.abLoop.enabled -> "A-B ON"
                                        pb.abLoop.startMs > 0L -> "Set B"
                                        else -> "A-B"
                                    },
                                    sleepActive = pb.sleepTimerMode != SleepTimerMode.OFF,
                                    oneTrackStop = pb.oneTrackStop,
                                    isBookmarked = pb.currentTrackBookmarkMs != null,
                                    incognitoHistoryOff = prefs.incognitoHistoryOff,
                                    auraAccent = auraPrimary,
                                    onFavClick = { viewModel.controller.toggleFavoriteCurrent() },
                                    onQualityClick = { showQualityDialog = true },
                                    onAbLoopClick = { viewModel.controller.setAbLoopPoint() },
                                    onSleepClick = { showSleepDialog = true },
                                    onQueueClick = { rightPaneTab = 1 },
                                    onToggleOneTrackStop = { viewModel.controller.toggleOneTrackStop() },
                                    onToggleBookmark = { viewModel.controller.toggleBookmarkCurrent() },
                                    onToggleIncognito = { viewModel.setIncognitoHistoryOff(!prefs.incognitoHistoryOff) }
                                )
                            }

                            // Interactive Waveform + Transport directly under Left Pane
                            TransportControlsDeck(
                                viewModel = viewModel,
                                pb = pb,
                                cfg = cfg,
                                diag = diag,
                                auraPrimary = auraPrimary,
                                onOpenMixer = { showMixerSheet = true }
                            )
                        }

                        // Right Pane: Toggleable Live Synced Lyrics OR Draggable Up Next Queue
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = Color.Black.copy(alpha = 0.28f),
                            border = BorderStroke(1.dp, StudioHairlineBorder),
                            modifier = Modifier
                                .weight(1.02f)
                                .fillMaxHeight()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp)
                            ) {
                                // Segmented Right-Pane Switcher
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = rightPaneTab == 0,
                                        onClick = { rightPaneTab = 0 },
                                        leadingIcon = { Icon(Icons.Rounded.Lyrics, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                        label = { Text("Live Lyrics") },
                                        modifier = Modifier.testTag("tab_right_lyrics")
                                    )
                                    FilterChip(
                                        selected = rightPaneTab == 1,
                                        onClick = { rightPaneTab = 1 },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                        label = { Text("Up Next (${pb.queue.size})") },
                                        modifier = Modifier.testTag("tab_right_queue")
                                    )
                                }

                                if (rightPaneTab == 0) {
                                    SyncedLyricsPane(
                                        lyrics = lyrics,
                                        isLoading = lyricsLoading,
                                        isPlaying = pb.isPlaying,
                                        auraAccent = auraPrimary,
                                        positionProvider = { viewModel.telemetry.positionMs.get() },
                                        showRomanized = showRomanized,
                                        translatedLines = translatedLines,
                                        translationLoading = translationLoading,
                                        activeTranslationLang = activeTranslationLang,
                                        fullScreen = false,
                                        onOpenTranslate = { showTranslateSheet = true },
                                        onToggleFullScreen = { fullScreenLyrics = true },
                                        onOpenTapToSync = { showTapToSyncSheet = true },
                                        onChangeLyrics = {
                                            track?.let {
                                                val (t, a) = MetadataCleaner.extractSearchQuery(it.title, it.artist)
                                                val cleanedQ = listOf(t, a).filter { s -> s.isNotBlank() }.joinToString(" ")
                                                viewModel.controller.searchLyricsByCustomQuery(cleanedQ)
                                            }
                                            showLyricsSwitcher = true
                                        },
                                        onAdjustOffset = { viewModel.controller.adjustLyricsOffset(it) },
                                        onSeekTo = { viewModel.controller.seekTo(it) },
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                } else {
                                    DraggableUpNextQueuePane(
                                        pb = pb,
                                        savedQueues = savedQueues,
                                        linkedPairs = linkedPairs,
                                        accentColor = auraPrimary,
                                        isDarkGlassBackdrop = true,
                                        onSwitchQueue = { viewModel.switchQueue(it) },
                                        onDeleteQueue = { viewModel.deleteQueue(it) },
                                        onOpenNewQueueDialog = { showNewQueueDialog = true },
                                        onToggleQueueLock = { viewModel.controller.toggleQueueLock() },
                                        onPlayIndex = { viewModel.controller.playQueueIndex(it) },
                                        onMoveItem = { from, to -> viewModel.moveQueueItem(from, to) },
                                        onRemoveTrack = { viewModel.controller.removeTrackFromQueue(it) },
                                        onToggleLink = { a, b -> viewModel.toggleLinkTracks(a, b) },
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Compact Portrait Layout
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val compactStageMod = Modifier
                            .widthIn(max = 280.dp)
                            .fillMaxWidth(0.74f)
                            .aspectRatio(1f)
                        when (activeSkin) {
                            NowPlayingSkin.SPINNING_VINYL -> VinylDeckArtworkSkin(
                                track = track,
                                glowPrimary = auraPrimary,
                                isPlaying = pb.isPlaying,
                                coverSwipeSkipsTrack = prefs.coverSwipeSkipsTrack,
                                onTogglePlay = { viewModel.controller.togglePlayPause() },
                                onLongPressLyrics = { fullScreenLyrics = true },
                                onSwipeNext = { viewModel.controller.skipNext() },
                                onSwipePrev = { viewModel.controller.skipPrevious() },
                                modifier = compactStageMod
                            )
                            else -> LivingGlassArtworkSkin(
                                track = track,
                                glowPrimary = auraPrimary,
                                glowSecondary = auraSecondary,
                                showVisualizer = showVisualizer,
                                isPlaying = pb.isPlaying,
                                telemetry = viewModel.telemetry,
                                visualizerMode = visualizerMode,
                                coverSwipeSkipsTrack = prefs.coverSwipeSkipsTrack,
                                coverTapTogglesLyrics = prefs.coverTapTogglesLyrics,
                                onTapToggleLyrics = { fullScreenLyrics = true },
                                onToggleVisualizer = { viewModel.toggleArtworkVisualizer() },
                                onDoubleTapFav = { viewModel.controller.toggleFavoriteCurrent() },
                                onSwipeNext = { viewModel.controller.skipNext() },
                                onSwipePrev = { viewModel.controller.skipPrevious() },
                                onSwipeDownCollapse = { viewModel.selectTab(NavTab.HOME) },
                                onSwipeUpLyrics = { fullScreenLyrics = true },
                                modifier = compactStageMod
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        TrackMetaAndActions(
                            trackTitle = track?.title ?: "Ready to Play",
                            trackArtist = track?.artist ?: "Ayora Studio",
                            albumYear = track?.album ?: "",
                            formatBadge = track?.formatBadge ?: "PCM 48 kHz",
                            isFavorite = track?.isFavorite == true,
                            abLoopLabel = if (pb.abLoop.enabled) "A-B ON" else "A-B",
                            sleepActive = pb.sleepTimerMode != SleepTimerMode.OFF,
                            oneTrackStop = pb.oneTrackStop,
                            isBookmarked = pb.currentTrackBookmarkMs != null,
                            incognitoHistoryOff = prefs.incognitoHistoryOff,
                            auraAccent = auraPrimary,
                            onFavClick = { viewModel.controller.toggleFavoriteCurrent() },
                            onQualityClick = { showQualityDialog = true },
                            onAbLoopClick = { viewModel.controller.setAbLoopPoint() },
                            onSleepClick = { showSleepDialog = true },
                            onQueueClick = { showQueueSheet = true },
                            onToggleOneTrackStop = { viewModel.controller.toggleOneTrackStop() },
                            onToggleBookmark = { viewModel.controller.toggleBookmarkCurrent() },
                            onToggleIncognito = { viewModel.setIncognitoHistoryOff(!prefs.incognitoHistoryOff) }
                        )
                        Spacer(Modifier.height(8.dp))
                        SyncedLyricsPane(
                            lyrics = lyrics,
                            isLoading = lyricsLoading,
                            isPlaying = pb.isPlaying,
                            auraAccent = auraPrimary,
                            positionProvider = { viewModel.telemetry.positionMs.get() },
                            showRomanized = showRomanized,
                            translatedLines = translatedLines,
                            translationLoading = translationLoading,
                            activeTranslationLang = activeTranslationLang,
                            fullScreen = false,
                            onOpenTranslate = { showTranslateSheet = true },
                            onToggleFullScreen = { fullScreenLyrics = true },
                            onOpenTapToSync = { showTapToSyncSheet = true },
                            onChangeLyrics = {
                                track?.let {
                                    val (t, a) = MetadataCleaner.extractSearchQuery(it.title, it.artist)
                                    val cleanedQ = listOf(t, a).filter { s -> s.isNotBlank() }.joinToString(" ")
                                    viewModel.controller.searchLyricsByCustomQuery(cleanedQ)
                                }
                                showLyricsSwitcher = true
                            },
                            onAdjustOffset = { viewModel.controller.adjustLyricsOffset(it) },
                            onSeekTo = { viewModel.controller.seekTo(it) },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    TransportControlsDeck(
                        viewModel = viewModel,
                        pb = pb,
                        cfg = cfg,
                        diag = diag,
                        auraPrimary = auraPrimary,
                        onOpenMixer = { showMixerSheet = true }
                    )
                }
            }
        }
    }

    // ---- Quick Audio & Speed/Pitch Mixer Sheet ----
    if (showMixerSheet) {
        ModalBottomSheet(
            onDismissRequest = { showMixerSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            QuickMixerBottomSheetContent(
                config = cfg,
                onSpeakerVol = { viewModel.controller.setSpeakerVolume(it) },
                onSoundbarVol = { viewModel.controller.setSoundbarVolume(it) },
                onToggleSpeakerMute = { viewModel.controller.toggleSpeakerMute() },
                onToggleSoundbarMute = { viewModel.controller.toggleSoundbarMute() },
                onToggleLink = { viewModel.controller.updateAudioConfig { c -> c.copy(linkVolumes = !c.linkVolumes) } },
                onDelayChange = { viewModel.controller.setDelayMs(it) },
                onDelayNudge = { viewModel.controller.nudgeDelay(it) },
                onSpeedChange = { viewModel.setPlaybackSpeed(it) },
                onPitchChange = { viewModel.setPitchSemitones(it) },
                onSlowedReverb = { viewModel.applySlowedReverbOneTap() }
            )
        }
    }

    // ---- Compact Queue Sheet ----
    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            DraggableUpNextQueuePane(
                pb = pb,
                savedQueues = savedQueues,
                linkedPairs = linkedPairs,
                accentColor = auraPrimary,
                isDarkGlassBackdrop = false,
                onSwitchQueue = { viewModel.switchQueue(it) },
                onDeleteQueue = { viewModel.deleteQueue(it) },
                onOpenNewQueueDialog = { showNewQueueDialog = true },
                onToggleQueueLock = { viewModel.controller.toggleQueueLock() },
                onPlayIndex = {
                    viewModel.controller.playQueueIndex(it)
                    showQueueSheet = false
                },
                onMoveItem = { from, to -> viewModel.moveQueueItem(from, to) },
                onRemoveTrack = { viewModel.controller.removeTrackFromQueue(it) },
                onToggleLink = { a, b -> viewModel.toggleLinkTracks(a, b) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(480.dp)
                    .padding(horizontal = 20.dp)
            )
        }
    }

    if (showNewQueueDialog) {
        var newQName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewQueueDialog = false },
            title = { Text("Create Named Queue") },
            text = {
                OutlinedTextField(
                    value = newQName,
                    onValueChange = { newQName = it },
                    label = { Text("Queue name (e.g. Late Night IEM, Workout)") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    enabled = newQName.isNotBlank(),
                    onClick = {
                        viewModel.createNamedQueue(newQName)
                        showNewQueueDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewQueueDialog = false }) { Text("Cancel") }
            }
        )
    }

    // ---- Per-Track Audio Memory Sheet ----
    if (showTrackMemorySheet && track != null) {
        PerTrackAudioMemorySheet(
            track = track,
            existingMemory = currentTrackMemory,
            currentPositionMs = viewModel.telemetry.positionMs.get(),
            onSave = { viewModel.saveTrackAudioMemory(it) },
            onClear = { viewModel.clearTrackAudioMemory(it) },
            onDismiss = { showTrackMemorySheet = false }
        )
    }

    // ---- 1-Tap Tap-to-Sync Lyrics Editor Sheet ----
    if (showTapToSyncSheet && track != null) {
        TapToSyncLyricsSheet(
            track = track,
            initialLyricsText = lyrics?.plainText ?: lyrics?.syncedLrc.orEmpty(),
            isPlaying = pb.isPlaying,
            positionProvider = { viewModel.telemetry.positionMs.get() },
            onTogglePlay = { viewModel.controller.togglePlayPause() },
            onRewind5s = { viewModel.controller.seekRelativeMs(-5_000L) },
            onSaveSyncedLrc = { lrc -> viewModel.saveTapSyncedLyrics(track.id, lrc) },
            onDismiss = { showTapToSyncSheet = false }
        )
    }

    // ---- "Change Lyrics" Searchable LRCLIB Sheet ----
    if (showLyricsSwitcher) {
        var customQuery by remember(track?.id, showLyricsSwitcher) {
            val initial = track?.let {
                val (t, a) = MetadataCleaner.extractSearchQuery(it.title, it.artist)
                listOf(t, a).filter { s -> s.isNotBlank() }.joinToString(" ")
            }.orEmpty()
            mutableStateOf(initial)
        }
        ModalBottomSheet(
            onDismissRequest = { showLyricsSwitcher = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Change Lyrics (LRCLIB Search)", style = MaterialTheme.typography.titleLarge)
                    if (lyricsLoading) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customQuery,
                        onValueChange = { customQuery = it },
                        label = { Text("Edit song title or artist to search") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { viewModel.controller.searchLyricsByCustomQuery(customQuery) }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_change_lyrics_query")
                    )
                    Button(
                        onClick = { viewModel.controller.searchLyricsByCustomQuery(customQuery) },
                        modifier = Modifier.testTag("btn_search_lyrics_custom")
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search lyrics", modifier = Modifier.size(18.dp))
                    }
                }

                if (candidates.isEmpty() && !lyricsLoading) {
                    Text(
                        "No matches yet for \"$customQuery\". Try shortening the query or use Tap-to-Sync to stamp your own.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.height(320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(candidates, key = { i, c -> "${c.id}_$i" }) { _, cand ->
                            LyricCandidateRow(
                                candidate = cand,
                                onSelect = {
                                    viewModel.controller.selectLyricCandidate(cand)
                                    showLyricsSwitcher = false
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // ---- Target Language Translate Lyrics Sheet ----
    if (showTranslateSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTranslateSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Translate Lyrics", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = activeTranslationLang == null && !showRomanized,
                        onClick = {
                            showRomanized = false
                            viewModel.controller.clearTranslation()
                            showTranslateSheet = false
                        },
                        label = { Text("Original Only") }
                    )
                    FilterChip(
                        selected = showRomanized && activeTranslationLang == null,
                        onClick = {
                            viewModel.controller.clearTranslation()
                            showRomanized = !showRomanized
                            showTranslateSheet = false
                        },
                        label = { Text("Offline Romanize") }
                    )
                }
                HorizontalDivider()
                Text("Target Language", style = MaterialTheme.typography.titleSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SupportedTranslationLanguages.ALL, key = { it.code }) { lang ->
                        FilterChip(
                            selected = activeTranslationLang == lang.code,
                            onClick = {
                                showRomanized = false
                                viewModel.controller.translateCurrentLyrics(lang.code)
                                showTranslateSheet = false
                            },
                            label = { Text(lang.name) },
                            modifier = Modifier.testTag("translate_lang_${lang.code}")
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }

    // ---- Sleep Timer & Repeat N Times Sheet ----
    if (showSleepDialog) {
        ModalBottomSheet(
            onDismissRequest = { showSleepDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Sleep Timer & Repeat Controls", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(10, 20, 30, 60).forEach { min ->
                        FilledTonalButton(onClick = {
                            viewModel.controller.setSleepTimer(SleepTimerMode.DURATION, minutes = min)
                            showSleepDialog = false
                        }) { Text("${min}m") }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        viewModel.controller.setSleepTimer(SleepTimerMode.END_OF_TRACK)
                        showSleepDialog = false
                    }) { Text("End of Track") }
                    OutlinedButton(onClick = {
                        viewModel.controller.setSleepTimer(SleepTimerMode.AFTER_N_TRACKS, trackCount = 3)
                        showSleepDialog = false
                    }) { Text("After 3 Tracks") }
                    if (pb.sleepTimerMode != SleepTimerMode.OFF) {
                        TextButton(onClick = {
                            viewModel.controller.cancelSleepTimer()
                            showSleepDialog = false
                        }) { Text("Turn Off") }
                    }
                }

                Text(
                    "Gentle Fade-Out Window: ${prefs.sleepFadeSeconds}s",
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanSpeaker
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30, 45, 60).forEach { sec ->
                        FilterChip(
                            selected = prefs.sleepFadeSeconds == sec,
                            onClick = { viewModel.setSleepFadeSeconds(sec) },
                            label = { Text("${sec}s Fade") }
                        )
                    }
                }

                HorizontalDivider()
                Text("Repeat Current Track N Times", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 3, 5).forEach { n ->
                        FilterChip(
                            selected = pb.repeatMode == RepeatMode.REPEAT_N && pb.repeatTargetCount == n,
                            onClick = {
                                viewModel.controller.setRepeatN(n)
                                showSleepDialog = false
                            },
                            label = { Text("Repeat ${n}x") },
                            modifier = Modifier.testTag("chip_repeat_${n}x")
                        )
                    }
                    FilterChip(
                        selected = pb.oneTrackStop,
                        onClick = {
                            viewModel.controller.toggleOneTrackStop()
                            showSleepDialog = false
                        },
                        label = { Text("Stop After Track") }
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // ---- True Audio Quality & Spectral Cutoff Sheet ----
    if (showQualityDialog) {
        ModalBottomSheet(
            onDismissRequest = { showQualityDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            QualityInspectorSheet(
                formatBadge = track?.formatBadge ?: "PCM 32-bit / 48 kHz",
                bitrateKbps = track?.bitrateKbps ?: 3072,
                sampleRateHz = track?.sampleRateHz ?: 48000,
                genome = genome
            )
        }
    }
}

@Composable
private fun NowPlayingSkinSwitcherPill(
    activeSkin: NowPlayingSkin,
    onSelectSkin: (NowPlayingSkin) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color.Black.copy(alpha = 0.34f),
        border = BorderStroke(1.dp, StudioHairlineBorder)
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            NowPlayingSkin.entries.forEach { skin ->
                val selected = activeSkin == skin
                Surface(
                    onClick = { onSelectSkin(skin) },
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) Color.White.copy(alpha = 0.20f) else Color.Transparent,
                    modifier = Modifier.testTag("skin_btn_${skin.name.lowercase()}")
                ) {
                    Text(
                        text = when (skin) {
                            NowPlayingSkin.FULL_BLEED -> "Full Art"
                            NowPlayingSkin.SPINNING_VINYL -> "Vinyl"
                            NowPlayingSkin.MINIMAL_LYRICS -> "Lyrics"
                            NowPlayingSkin.DESK_CLOCK -> "Desk Clock"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) Color.White else Color.White.copy(alpha = 0.60f),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TransportControlsDeck(
    viewModel: DualSyncViewModel,
    pb: com.example.service.PlaybackUiState,
    cfg: DualAudioConfig,
    diag: com.example.audio.AudioDiagnostics,
    auraPrimary: Color,
    onOpenMixer: () -> Unit
) {
    val track = pb.currentTrack
    Column(modifier = Modifier.fillMaxWidth()) {
        if (cfg.dualOutputModeEnabled) {
            DualBeamPhaseIndicator(
                telemetry = viewModel.telemetry,
                delayMs = cfg.delayMs,
                externalConnected = diag.externalConnected,
                isPlaying = pb.isPlaying,
                onClick = onOpenMixer
            )
            Spacer(Modifier.height(6.dp))
        }
        RealWaveformSeekbar(
            trackSeed = track?.id ?: "ayora",
            telemetry = viewModel.telemetry,
            positionProvider = { viewModel.telemetry.positionMs.get() },
            durationMs = track?.durationMs ?: 1L,
            isPlaying = pb.isPlaying,
            abLoop = pb.abLoop,
            accentColor = auraPrimary,
            onSeek = { viewModel.controller.seekTo(it) }
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { viewModel.controller.cycleShuffleMode() },
                    modifier = Modifier.testTag("btn_shuffle")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle mode: ${pb.shuffleMode.label}",
                        tint = if (pb.shuffleMode != ShuffleMode.OFF) auraPrimary else Color.White.copy(alpha = 0.60f)
                    )
                }
                if (pb.shuffleMode == ShuffleMode.ALBUMS) {
                    Text("ALB", style = MaterialTheme.typography.labelSmall, color = auraPrimary, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = { viewModel.controller.seekRelativeMs(-10_000L) },
                    modifier = Modifier.testTag("btn_rewind_10s")
                ) {
                    Icon(Icons.Rounded.Replay10, contentDescription = "Rewind 10s", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(24.dp))
                }

                Surface(
                    onClick = { viewModel.controller.skipPrevious() },
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, StudioHairlineBorder),
                    modifier = Modifier.size(48.dp).testTag("btn_prev")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                }

                Button(
                    onClick = { viewModel.controller.togglePlayPause() },
                    shape = RoundedCornerShape(30.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = GraphiteBg),
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                    modifier = Modifier.height(54.dp).testTag("btn_play_pause")
                ) {
                    Icon(
                        imageVector = if (pb.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (pb.isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(30.dp)
                    )
                }

                Surface(
                    onClick = { viewModel.controller.skipNext() },
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, StudioHairlineBorder),
                    modifier = Modifier.size(48.dp).testTag("btn_next")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                }

                Surface(
                    onClick = { viewModel.controller.seekRelativeMs(15_000L) },
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, StudioHairlineBorder),
                    modifier = Modifier.testTag("btn_forward_15s")
                ) {
                    Text(
                        "+15s",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.90f),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = { viewModel.controller.cycleRepeatMode() },
                    modifier = Modifier.testTag("btn_repeat")
                ) {
                    Icon(
                        imageVector = if (pb.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = "Repeat mode",
                        tint = if (pb.repeatMode != RepeatMode.OFF) auraPrimary else Color.White.copy(alpha = 0.60f)
                    )
                }

                Surface(
                    onClick = onOpenMixer,
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, StudioStrongBorder),
                    modifier = Modifier.testTag("btn_quick_mixer")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Text(if (cfg.dualOutputModeEnabled) "Mixer" else "DSP", style = MaterialTheme.typography.labelMedium, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackMetaAndActions(
    trackTitle: String,
    trackArtist: String,
    albumYear: String,
    formatBadge: String,
    isFavorite: Boolean,
    abLoopLabel: String,
    sleepActive: Boolean,
    oneTrackStop: Boolean,
    isBookmarked: Boolean,
    incognitoHistoryOff: Boolean,
    auraAccent: Color,
    onFavClick: () -> Unit,
    onQualityClick: () -> Unit,
    onAbLoopClick: () -> Unit,
    onSleepClick: () -> Unit,
    onQueueClick: () -> Unit,
    onToggleOneTrackStop: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleIncognito: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = trackTitle,
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = trackArtist,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (albumYear.isNotBlank()) {
            Text(
                text = albumYear,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.54f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(8.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item {
                Surface(
                    onClick = onQualityClick,
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, StudioHairlineBorder),
                    modifier = Modifier.testTag("chip_audio_quality")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Rounded.HighQuality, contentDescription = null, tint = auraAccent, modifier = Modifier.size(15.dp))
                        Text(formatBadge, style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
            }
            item {
                IconButton(onClick = onFavClick, modifier = Modifier.testTag("btn_favorite")) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (isFavorite) CoralAccent else Color.White.copy(alpha = 0.75f)
                    )
                }
            }
            item {
                Surface(
                    onClick = onAbLoopClick,
                    shape = RoundedCornerShape(999.dp),
                    color = if (abLoopLabel != "A-B") auraAccent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.09f),
                    border = BorderStroke(1.dp, if (abLoopLabel != "A-B") auraAccent.copy(alpha = 0.6f) else StudioHairlineBorder),
                    modifier = Modifier.testTag("chip_ab_loop")
                ) {
                    Text(
                        abLoopLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (abLoopLabel != "A-B") Color.White else Color.White.copy(alpha = 0.80f),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
            item {
                IconButton(onClick = onToggleBookmark, modifier = Modifier.testTag("btn_bookmark_track")) {
                    Icon(
                        imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = "Bookmark position",
                        tint = if (isBookmarked) EmeraldOk else Color.White.copy(alpha = 0.72f)
                    )
                }
            }
            item {
                IconButton(onClick = onToggleOneTrackStop, modifier = Modifier.testTag("btn_one_track_stop")) {
                    Icon(
                        imageVector = Icons.Rounded.StopCircle,
                        contentDescription = "One-Track Stop",
                        tint = if (oneTrackStop) CoralAccent else Color.White.copy(alpha = 0.70f)
                    )
                }
            }
            item {
                IconButton(onClick = onToggleIncognito, modifier = Modifier.testTag("btn_incognito_toggle")) {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = "Incognito History",
                        tint = if (incognitoHistoryOff) AmberSoundbar else Color.White.copy(alpha = 0.60f)
                    )
                }
            }
            item {
                IconButton(onClick = onSleepClick, modifier = Modifier.testTag("btn_sleep_timer")) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = "Sleep Timer & Repeat N",
                        tint = if (sleepActive) AmberSoundbar else Color.White.copy(alpha = 0.72f)
                    )
                }
            }
            item {
                IconButton(onClick = onQueueClick, modifier = Modifier.testTag("btn_queue")) {
                    Icon(
                        Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = "Open Multi-Queue",
                        tint = Color.White.copy(alpha = 0.80f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncedLyricsPane(
    lyrics: LyricsEntity?,
    isLoading: Boolean,
    isPlaying: Boolean,
    auraAccent: Color,
    positionProvider: () -> Long,
    showRomanized: Boolean,
    translatedLines: List<String>,
    translationLoading: Boolean,
    activeTranslationLang: String?,
    fullScreen: Boolean,
    onOpenTranslate: () -> Unit,
    onToggleFullScreen: () -> Unit,
    onOpenTapToSync: () -> Unit,
    onChangeLyrics: () -> Unit,
    onAdjustOffset: (Int) -> Unit,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val parsedLines = remember(lyrics?.syncedLrc) { LrcParser.parse(lyrics?.syncedLrc) }
    val offsetMs = lyrics?.offsetMs ?: 0
    var activeIdx by remember(parsedLines) { mutableIntStateOf(-1) }
    val listState = rememberLazyListState()
    val hasActiveTranslation = activeTranslationLang != null && translatedLines.isNotEmpty()

    LaunchedEffect(parsedLines, offsetMs, isPlaying) {
        if (parsedLines.isEmpty()) return@LaunchedEffect
        while (isActive) {
            val nextIdx = LrcParser.activeLineIndex(parsedLines, positionProvider(), offsetMs)
            if (nextIdx != activeIdx) {
                activeIdx = nextIdx
                if (nextIdx >= 0) {
                    runCatching { listState.animateScrollToItem((nextIdx - 2).coerceAtLeast(0)) }
                }
            }
            delay(60L)
        }
    }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = lyrics?.source?.uppercase() ?: "LYRICS",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            LazyRow(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, StudioHairlineBorder)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text(
                                "-100",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.78f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onAdjustOffset(-100) }
                                    .padding(horizontal = 6.dp, vertical = 5.dp)
                            )
                            Text(
                                "${if (offsetMs >= 0) "+" else ""}${offsetMs}ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = auraAccent,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            )
                            Text(
                                "+100",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.78f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onAdjustOffset(100) }
                                    .padding(horizontal = 6.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                item {
                    // 1-Tap Tap-to-Sync Lyrics Editor button
                    Surface(
                        onClick = onOpenTapToSync,
                        shape = RoundedCornerShape(999.dp),
                        color = auraAccent.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, auraAccent.copy(alpha = 0.55f)),
                        modifier = Modifier.testTag("btn_tap_to_sync_lyrics")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = auraAccent, modifier = Modifier.size(14.dp))
                            Text("Tap-Sync", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                }
                item {
                    Surface(
                        onClick = onChangeLyrics,
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.09f),
                        border = BorderStroke(1.dp, StudioHairlineBorder),
                        modifier = Modifier.testTag("btn_change_lyrics")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(14.dp))
                            Text("Search", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                }
                item {
                    Surface(
                        onClick = onOpenTranslate,
                        shape = RoundedCornerShape(999.dp),
                        color = if (hasActiveTranslation || showRomanized) auraAccent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.09f),
                        border = BorderStroke(
                            1.dp,
                            if (hasActiveTranslation || showRomanized) auraAccent.copy(alpha = 0.6f) else StudioHairlineBorder
                        ),
                        modifier = Modifier.testTag("btn_translate_lyrics")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (translationLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp, color = auraAccent)
                            } else {
                                Icon(
                                    Icons.Rounded.Translate,
                                    contentDescription = "Translate Lyrics",
                                    tint = if (hasActiveTranslation || showRomanized) auraAccent else Color.White.copy(alpha = 0.80f),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            if (activeTranslationLang != null) {
                                Text(activeTranslationLang.uppercase(), style = MaterialTheme.typography.labelSmall, color = Color.White)
                            }
                        }
                    }
                }
                item {
                    IconButton(onClick = onToggleFullScreen, modifier = Modifier.size(32.dp).testTag("btn_fullscreen_lyrics")) {
                        Icon(
                            if (fullScreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                            contentDescription = "Fullscreen lyrics",
                            tint = Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        when {
            isLoading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = auraAccent)
                }
            }
            parsedLines.isNotEmpty() -> {
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(if (fullScreen) 24.dp else 18.dp),
                    contentPadding = PaddingValues(top = 20.dp, bottom = 64.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(parsedLines, key = { i, l -> "${l.timeMs}_$i" }) { idx, line ->
                        val isActiveLine = idx == activeIdx
                        val isPastLine = activeIdx >= 0 && idx < activeIdx
                        val textColor by animateColorAsState(
                            targetValue = when {
                                isActiveLine -> Color.White
                                isPastLine -> Color.White.copy(alpha = 0.24f)
                                else -> Color.White.copy(alpha = 0.40f)
                            },
                            animationSpec = tween(260),
                            label = "lrc_color"
                        )
                        val lineScale by animateFloatAsState(
                            targetValue = if (isActiveLine) 1.0f else 0.94f,
                            animationSpec = spring(dampingRatio = 0.78f, stiffness = 320f),
                            label = "lrc_scale"
                        )
                        val subLine = when {
                            hasActiveTranslation -> translatedLines.getOrNull(idx)
                            showRomanized -> MetadataCleaner.romanizeOffline(line.text)
                            else -> null
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = lineScale
                                    scaleY = lineScale
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSeekTo(line.timeMs) }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = line.text,
                                fontFamily = DisplayFontFamily,
                                fontWeight = if (isActiveLine) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = when {
                                    fullScreen && isActiveLine -> 32.sp
                                    fullScreen -> 24.sp
                                    isActiveLine -> 26.sp
                                    else -> 20.sp
                                },
                                lineHeight = when {
                                    fullScreen && isActiveLine -> 39.sp
                                    fullScreen -> 31.sp
                                    isActiveLine -> 33.sp
                                    else -> 27.sp
                                },
                                color = textColor
                            )
                            AnimatedVisibility(visible = !subLine.isNullOrBlank()) {
                                Text(
                                    text = subLine.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isActiveLine) auraAccent else Color.White.copy(alpha = 0.40f),
                                    modifier = Modifier.padding(top = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
            !lyrics?.plainText.isNullOrBlank() -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 14.dp)
                ) {
                    val plainLines = lyrics!!.plainText!!.lines().map { it.trim() }.filter { it.isNotBlank() }
                    itemsIndexed(plainLines) { idx, line ->
                        val subLine = when {
                            hasActiveTranslation -> translatedLines.getOrNull(idx)
                            showRomanized -> MetadataCleaner.romanizeOffline(line)
                            else -> null
                        }
                        Column {
                            Text(
                                text = line,
                                fontFamily = DisplayFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 20.sp,
                                lineHeight = 28.sp,
                                color = Color.White.copy(alpha = 0.82f)
                            )
                            if (!subLine.isNullOrBlank()) {
                                Text(subLine, style = MaterialTheme.typography.bodySmall, color = auraAccent)
                            }
                        }
                    }
                }
            }
            else -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(38.dp))
                        Text("No synced lyrics cached yet", style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.78f))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                onClick = onChangeLyrics,
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, StudioStrongBorder),
                                modifier = Modifier.testTag("btn_empty_search_lyrics")
                            ) {
                                Text("Search Lyrics", style = MaterialTheme.typography.labelLarge, color = Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                            }
                            Surface(
                                onClick = onOpenTapToSync,
                                shape = RoundedCornerShape(999.dp),
                                color = auraAccent.copy(alpha = 0.24f),
                                border = BorderStroke(1.dp, auraAccent),
                                modifier = Modifier.testTag("btn_empty_tap_sync")
                            ) {
                                Text("Tap-to-Sync", style = MaterialTheme.typography.labelLarge, color = Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickMixerBottomSheetContent(
    config: DualAudioConfig,
    onSpeakerVol: (Float) -> Unit,
    onSoundbarVol: (Float) -> Unit,
    onToggleSpeakerMute: () -> Unit,
    onToggleSoundbarMute: () -> Unit,
    onToggleLink: () -> Unit,
    onDelayChange: (Int) -> Unit,
    onDelayNudge: (Int) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onSlowedReverb: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (config.dualOutputModeEnabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Dual-Output Mixer (Experimental)", style = MaterialTheme.typography.titleLarge)
                FilterChip(
                    selected = config.linkVolumes,
                    onClick = onToggleLink,
                    label = { Text(if (config.linkVolumes) "Linked" else "Link") },
                    leadingIcon = {
                        Icon(if (config.linkVolumes) Icons.Rounded.Link else Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Speaker, contentDescription = null, tint = CyanSpeaker)
                Spacer(Modifier.width(8.dp))
                Text("Tablet Speaker", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text("${(config.speakerVolume * 100).toInt()}%", fontFamily = MonoFontFamily, color = CyanSpeaker)
                IconButton(onClick = onToggleSpeakerMute) {
                    Icon(if (config.speakerMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp, contentDescription = "Mute speaker", tint = if (config.speakerMuted) CoralAccent else CyanSpeaker)
                }
            }
            MicroTickStudioSlider(value = config.speakerVolume, onValueChange = onSpeakerVol, valueRange = 0f..1.5f, accentColor = CyanSpeaker, hapticStep = 0.05f)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.BluetoothAudio, contentDescription = null, tint = AmberSoundbar)
                Spacer(Modifier.width(8.dp))
                Text("Bluetooth / External", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text("${(config.soundbarVolume * 100).toInt()}%", fontFamily = MonoFontFamily, color = AmberSoundbar)
                IconButton(onClick = onToggleSoundbarMute) {
                    Icon(if (config.soundbarMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp, contentDescription = "Mute external", tint = if (config.soundbarMuted) CoralAccent else AmberSoundbar)
                }
            }
            MicroTickStudioSlider(value = config.soundbarVolume, onValueChange = onSoundbarVol, valueRange = 0f..1.5f, accentColor = AmberSoundbar, hapticStep = 0.05f)

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Sync Delay Calibration", style = MaterialTheme.typography.titleSmall)
                Text("${config.delayMs} ms", fontFamily = MonoFontFamily, color = CyanSpeaker)
            }
            MicroTickStudioSlider(value = config.delayMs.toFloat(), onValueChange = { onDelayChange(it.toInt()) }, valueRange = 0f..500f, accentColor = CyanSpeaker, hapticStep = 5f)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { onDelayNudge(-1) }) { Text("-1 ms") }
                OutlinedButton(onClick = { onDelayNudge(1) }) { Text("+1 ms") }
                Spacer(Modifier.weight(1f))
                listOf(0, 180, 220, 260).forEach { preset ->
                    FilterChip(selected = config.delayMs == preset, onClick = { onDelayChange(preset) }, label = { Text("$preset", style = MaterialTheme.typography.labelSmall) })
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        } else {
            Text("Ayora DSP & Playback Gain", style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Pre-Amp Output Gain", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text("${(config.speakerVolume * 100).toInt()}%", fontFamily = MonoFontFamily, color = MaterialTheme.colorScheme.primary)
            }
            MicroTickStudioSlider(value = config.speakerVolume, onValueChange = onSpeakerVol, valueRange = 0f..1.5f, accentColor = MaterialTheme.colorScheme.primary, hapticStep = 0.05f)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        // Independent Speed & Pitch Shifting + 1-Tap "Slowed + Reverb"
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Speed, contentDescription = null, tint = VioletAccent, modifier = Modifier.size(18.dp))
                Text(
                    "Speed ${String.format("%.2fx", config.playbackSpeed)} • Pitch ${if (config.pitchSemitones >= 0f) "+" else ""}${String.format("%.1f", config.pitchSemitones)} st",
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
                )
            }
            FilledTonalButton(
                onClick = onSlowedReverb,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) { Text("Slowed + Reverb", style = MaterialTheme.typography.labelSmall) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Slider(value = config.playbackSpeed, onValueChange = onSpeedChange, valueRange = 0.5f..2.0f, modifier = Modifier.weight(1f))
            Slider(value = config.pitchSemitones, onValueChange = onPitchChange, valueRange = -6f..6f, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun LyricCandidateRow(candidate: LyricCandidate, onSelect: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, StudioHairlineBorder),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${candidate.trackName} — ${candidate.artistName}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                AssistChip(
                    onClick = onSelect,
                    label = {
                        Text(
                            if (candidate.isSynced) "SYNCED • ${formatDurationMs(candidate.durationSec * 1000L)}" else "PLAIN",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        labelColor = if (candidate.isSynced) CyanSpeaker else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
            if (candidate.previewLine.isNotBlank()) {
                Text(
                    "\"${candidate.previewLine}\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QualityInspectorSheet(
    formatBadge: String,
    bitrateKbps: Int,
    sampleRateHz: Int,
    genome: AudioGenome
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Ayora Audio Quality & Spectral Check", style = MaterialTheme.typography.titleLarge)
        Text("Stream: $formatBadge • ${bitrateKbps} kbps • ${sampleRateHz} Hz", style = MaterialTheme.typography.labelMedium)
        Text("Spectral Cutoff: ~${genome.spectralCutoffHz} Hz", style = MaterialTheme.typography.labelMedium, color = CyanSpeaker)
        Text("Authenticity Verdict: ${genome.qualityVerdict}", style = MaterialTheme.typography.titleSmall, color = AmberSoundbar)
        Text(
            "Dynamic Range: ${"%.1f".format(genome.dynamicRangeDb)} dB  •  Stereo Width: ${genome.stereoWidthPercent}%",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
    }
}
