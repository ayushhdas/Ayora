package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.audio.AudioTelemetryBus
import com.example.data.db.TrackEntity
import com.example.data.network.LrcParser
import com.example.data.prefs.AppThemeMode
import com.example.ui.components.AudioReactiveEdgeGlow
import com.example.ui.components.AyoraWordmark
import com.example.ui.components.DualBeamPhaseIndicator
import com.example.ui.components.LivingAlbumColorMesh
import com.example.ui.components.MicroscopePanelCanvas
import com.example.ui.components.QuickThemeAndAccentSheet
import com.example.ui.components.TrackArtworkImage
import com.example.ui.components.VinylDeckArtworkSkin
import com.example.ui.components.specularGlassTopEdge
import com.example.ui.screens.AudioSyncScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.SettingsAndDiagnosticsSheet
import com.example.ui.screens.SonicLabScreen
import com.example.ui.screens.WrappedScreen
import com.example.ui.theme.AmberSoundbar
import com.example.ui.theme.AyoraDeepObsidian
import com.example.ui.theme.CyanSpeaker
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.DualSyncTheme
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StudioHairlineBorder
import com.example.ui.theme.VioletAccent
import com.example.ui.viewmodel.ArtworkAuraPalette
import com.example.ui.viewmodel.DualSyncViewModel
import com.example.ui.viewmodel.NavTab
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: DualSyncViewModel = viewModel()
            val prefs by vm.userPrefs.collectAsStateWithLifecycle()

            DualSyncTheme(
                themeMode = prefs.themeMode,
                customAccentHex = prefs.customAccentHex
            ) {
                DualSyncAppShell(viewModel = vm)
            }
        }
    }
}

@Composable
fun DualSyncAppShell(viewModel: DualSyncViewModel) {
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val pb by viewModel.playbackState.collectAsStateWithLifecycle()
    val cfg by viewModel.audioConfig.collectAsStateWithLifecycle()
    val diag by viewModel.diagnostics.collectAsStateWithLifecycle()
    val prefs by viewModel.userPrefs.collectAsStateWithLifecycle()
    val artworkAura by viewModel.artworkAura.collectAsStateWithLifecycle()
    val ambientConsole by viewModel.ambientConsoleMode.collectAsStateWithLifecycle()
    val snackbarMsg by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showSettings by remember { mutableStateOf(false) }
    var showQuickTheme by remember { mutableStateOf(false) }
    var showSplash by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        delay(620L)
        showSplash = false
    }

    LaunchedEffect(snackbarMsg) {
        if (!snackbarMsg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(snackbarMsg!!)
            viewModel.clearSnackbar()
        }
    }

    BackHandler(enabled = ambientConsole || showSettings || showQuickTheme || selectedTab != NavTab.HOME) {
        when {
            ambientConsole -> viewModel.setAmbientConsoleMode(false)
            showQuickTheme -> showQuickTheme = false
            showSettings -> showSettings = false
            selectedTab != NavTab.HOME -> viewModel.selectTab(NavTab.HOME)
        }
    }

    if (ambientConsole) {
        AmbientDeskConsoleOverlay(
            viewModel = viewModel,
            onExit = { viewModel.setAmbientConsoleMode(false) }
        )
        return
    }

    val primaryGlow = remember(artworkAura.primaryArgb, prefs.customAccentHex) {
        artworkAura.primaryArgb?.let { Color(it) } ?: Color(prefs.customAccentHex.toInt())
    }
    val secondaryGlow = remember(artworkAura.secondaryArgb) {
        artworkAura.secondaryArgb?.let { Color(it) } ?: VioletAccent
    }
    val deepGlow = remember(artworkAura.deepArgb) {
        artworkAura.deepArgb?.let { Color(it) } ?: Color(0xFF0A1424)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val useNavRail = maxWidth >= 700.dp

        // Frosted Glass subtle living album-art mesh backdrop (kept restrained behind dark veil)
        if (prefs.themeMode == AppThemeMode.FROSTED_GLASS && pb.currentTrack != null) {
            Box(modifier = Modifier.fillMaxSize()) {
                LivingAlbumColorMesh(
                    primary = primaryGlow,
                    secondary = secondaryGlow,
                    deep = deepGlow,
                    isPlaying = pb.isPlaying
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.78f))
                )
            }
        }

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    Column(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                        if (selectedTab != NavTab.NOW_PLAYING && pb.currentTrack != null) {
                            PersistentMiniPlayer(
                                track = pb.currentTrack!!,
                                aura = artworkAura,
                                telemetry = viewModel.telemetry,
                                isPlaying = pb.isPlaying,
                                dualOutputMode = prefs.dualOutputModeEnabled,
                                delayMs = cfg.delayMs,
                                externalConnected = diag.externalConnected,
                                onOpenNowPlaying = { viewModel.selectTab(NavTab.NOW_PLAYING) },
                                onOpenSync = { viewModel.selectTab(NavTab.AUDIO_SYNC) },
                                onTogglePlay = { viewModel.controller.togglePlayPause() },
                                onNext = { viewModel.controller.skipNext() }
                            )
                        }
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                            NavTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = selectedTab == tab,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(navIconFor(tab), contentDescription = tab.label) },
                                    label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        header = {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(top = 8.dp)
                            ) {
                                IconButton(
                                    onClick = { showSettings = true },
                                    modifier = Modifier.testTag("btn_settings_gear")
                                ) {
                                    Icon(Icons.Rounded.Settings, contentDescription = "Settings and Diagnostics")
                                }
                                IconButton(
                                    onClick = { showQuickTheme = true },
                                    modifier = Modifier.testTag("btn_quick_theme")
                                ) {
                                    Icon(
                                        Icons.Rounded.Palette,
                                        contentDescription = "Quick Theme & Accent",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        },
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.height(8.dp))
                        NavTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = selectedTab == tab,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { Icon(navIconFor(tab), contentDescription = tab.label) },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("rail_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            if (targetState == NavTab.NOW_PLAYING) {
                                (fadeIn(tween(220)) + scaleIn(initialScale = 0.96f, animationSpec = tween(220))) togetherWith
                                    fadeOut(tween(160))
                            } else {
                                fadeIn(tween(170)) togetherWith fadeOut(tween(140))
                            }
                        },
                        label = "tab_144hz_transition"
                    ) { tab ->
                        when (tab) {
                            NavTab.HOME -> HomeScreen(
                                viewModel = viewModel,
                                onOpenQuickTheme = { showQuickTheme = true },
                                onOpenSettings = { showSettings = true }
                            )
                            NavTab.NOW_PLAYING -> NowPlayingScreen(viewModel = viewModel)
                            NavTab.LIBRARY -> LibraryScreen(viewModel = viewModel)
                            NavTab.AUDIO_SYNC -> AudioSyncScreen(
                                viewModel = viewModel,
                                onOpenSettings = { showSettings = true }
                            )
                            NavTab.WRAPPED -> WrappedScreen(viewModel = viewModel)
                            NavTab.SONIC_LAB -> SonicLabScreen(
                                viewModel = viewModel,
                                onOpenSettingsDiagnostics = { showSettings = true }
                            )
                        }
                    }

                    if (!useNavRail) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                        ) {
                            IconButton(
                                onClick = { showQuickTheme = true },
                                modifier = Modifier.testTag("btn_quick_theme_compact")
                            ) {
                                Icon(
                                    Icons.Rounded.Palette,
                                    contentDescription = "Quick Theme",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = { showSettings = true },
                                modifier = Modifier.testTag("btn_settings_gear_compact")
                            ) {
                                Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                            }
                        }
                    }

                    // Docked Persistent Mini-Player on Landscape / Tablet when outside Now Playing
                    if (useNavRail && selectedTab != NavTab.NOW_PLAYING && pb.currentTrack != null) {
                        PersistentMiniPlayer(
                            track = pb.currentTrack!!,
                            aura = artworkAura,
                            telemetry = viewModel.telemetry,
                            isPlaying = pb.isPlaying,
                            dualOutputMode = prefs.dualOutputModeEnabled,
                            delayMs = cfg.delayMs,
                            externalConnected = diag.externalConnected,
                            onOpenNowPlaying = { viewModel.selectTab(NavTab.NOW_PLAYING) },
                            onOpenSync = { viewModel.selectTab(NavTab.AUDIO_SYNC) },
                            onTogglePlay = { viewModel.controller.togglePlayPause() },
                            onNext = { viewModel.controller.skipNext() },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 20.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }

        // Optional subtle Audio-Reactive Screen-Edge Glow pulsing with bass RMS
        AudioReactiveEdgeGlow(
            telemetry = viewModel.telemetry,
            accentColor = MaterialTheme.colorScheme.primary,
            isPlaying = pb.isPlaying,
            enabled = prefs.edgeGlowEnabled
        )

        // Flagship Ayora Launch Splash Overlay
        AnimatedVisibility(
            visible = showSplash,
            exit = fadeOut(tween(320))
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(AyoraDeepObsidian)
            ) {
                AyoraWordmark(
                    iconSize = 68.dp,
                    fontSize = 44.sp,
                    showSubtitle = true
                )
            }
        }
    }

    if (showQuickTheme) {
        QuickThemeAndAccentSheet(
            prefs = prefs,
            onSelectTheme = { viewModel.setThemeMode(it) },
            onSelectAccentHex = { viewModel.setCustomAccentHex(it) },
            onToggleEdgeGlow = { viewModel.setEdgeGlowEnabled(it) },
            onDismiss = { showQuickTheme = false }
        )
    }

    if (showSettings) {
        SettingsAndDiagnosticsSheet(
            viewModel = viewModel,
            onDismiss = { showSettings = false }
        )
    }

    pb.pendingQueueReplace?.let { pending ->
        val tappedTitle = pending.tracks.getOrNull(pending.startIndex)?.title ?: "selected song"
        AlertDialog(
            onDismissRequest = { viewModel.controller.dismissPendingQueueReplace() },
            title = { Text("Queue \"${pb.activeQueueName}\" is Locked") },
            text = {
                Text(
                    "Your active queue (${pb.queue.size} tracks) is protected by Queue Lock. " +
                        "Replace it with \"$tappedTitle\" or insert it as Play Next instead?"
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.controller.confirmPendingQueueReplace(playNextInstead = false) },
                    modifier = Modifier.testTag("btn_confirm_replace_locked_queue")
                ) {
                    Text("Replace Queue")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { viewModel.controller.confirmPendingQueueReplace(playNextInstead = true) }) {
                        Text("Play Next")
                    }
                    TextButton(onClick = { viewModel.controller.dismissPendingQueueReplace() }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}

private fun navIconFor(tab: NavTab) = when (tab) {
    NavTab.HOME -> Icons.Rounded.Home
    NavTab.NOW_PLAYING -> Icons.Rounded.MusicNote
    NavTab.LIBRARY -> Icons.Rounded.LibraryMusic
    NavTab.AUDIO_SYNC -> Icons.Rounded.Tune
    NavTab.WRAPPED -> Icons.Rounded.AutoAwesome
    NavTab.SONIC_LAB -> Icons.Rounded.Science
}

@Composable
private fun PersistentMiniPlayer(
    track: TrackEntity,
    aura: ArtworkAuraPalette,
    telemetry: AudioTelemetryBus,
    isPlaying: Boolean,
    dualOutputMode: Boolean,
    delayMs: Int,
    externalConnected: Boolean,
    onOpenNowPlaying: () -> Unit,
    onOpenSync: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val targetGlow = aura.primaryArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    val animatedGlow by animateColorAsState(
        targetValue = targetGlow,
        animationSpec = tween(600),
        label = "mini_player_glow"
    )
    val baseSurface = MaterialTheme.colorScheme.surfaceContainerHigh

    var progress by remember(track.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(track.id, isPlaying) {
        while (isActive) {
            val dur = track.durationMs.coerceAtLeast(1L)
            progress = (telemetry.positionMs.get().toFloat() / dur).coerceIn(0f, 1f)
            delay(250L)
        }
    }

    Surface(
        color = baseSurface,
        border = BorderStroke(1.dp, animatedGlow.copy(alpha = 0.28f)),
        shadowElevation = 10.dp,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .specularGlassTopEdge(20f)
            .clickable(onClick = onOpenNowPlaying)
            .testTag("mini_player_bar")
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            animatedGlow.copy(alpha = 0.18f),
                            baseSurface.copy(alpha = 0.94f),
                            baseSurface
                        )
                    )
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TrackArtworkImage(
                    artModel = track.customCoverUri ?: track.coverUrl,
                    track = track,
                    contentDescription = track.title,
                    thumbnailMode = true,
                    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(10.dp))
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${track.artist} • ${track.formatBadge}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onTogglePlay, modifier = Modifier.testTag("mini_btn_play")) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = animatedGlow
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.testTag("mini_btn_next")) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next track")
                }
            }
            Spacer(Modifier.height(6.dp))
            if (dualOutputMode) {
                DualBeamPhaseIndicator(
                    telemetry = telemetry,
                    delayMs = delayMs,
                    externalConnected = externalConnected,
                    isPlaying = isPlaying,
                    onClick = onOpenSync,
                    compact = true
                )
            } else {
                LinearProgressIndicator(
                    progress = { progress },
                    color = animatedGlow,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }
        }
    }
}

/**
 * Fullscreen Flagship Ayora Desk Clock & Ambient Mode:
 * Left: Giant Album Cover or Spinning Matte-Black Vinyl Platter
 * Right: Toggle between Oversized Synced Lyrics OR Retro Split-Flap Flip Clock + Live Oscilloscope.
 */
@Composable
private fun AmbientDeskConsoleOverlay(
    viewModel: DualSyncViewModel,
    onExit: () -> Unit
) {
    val pb by viewModel.playbackState.collectAsStateWithLifecycle()
    val cfg by viewModel.audioConfig.collectAsStateWithLifecycle()
    val diag by viewModel.diagnostics.collectAsStateWithLifecycle()
    val lyrics by viewModel.currentLyrics.collectAsStateWithLifecycle()
    val aura by viewModel.artworkAura.collectAsStateWithLifecycle()
    val accent = MaterialTheme.colorScheme.primary

    var showVinylLeft by remember { mutableStateOf(true) }
    var rightPaneMode by remember { mutableIntStateOf(0) }
    var glowPulse by remember { mutableFloatStateOf(0.2f) }
    var currentTimeStr by remember { mutableStateOf(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())) }
    var currentSecStr by remember { mutableStateOf(SimpleDateFormat("ss", Locale.getDefault()).format(Date())) }

    val primaryGlow = remember(aura.primaryArgb) { aura.primaryArgb?.let { Color(it) } ?: accent }
    val secondaryGlow = remember(aura.secondaryArgb) { aura.secondaryArgb?.let { Color(it) } ?: VioletAccent }
    val deepGlow = remember(aura.deepArgb) { aura.deepArgb?.let { Color(it) } ?: Color(0xFF0A1424) }

    LaunchedEffect(Unit) {
        val hmFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val sFmt = SimpleDateFormat("ss", Locale.getDefault())
        while (isActive) {
            val now = Date()
            currentTimeStr = hmFmt.format(now)
            currentSecStr = sFmt.format(now)
            delay(1000L)
        }
    }

    LaunchedEffect(pb.isPlaying) {
        if (!pb.isPlaying) return@LaunchedEffect
        while (isActive) {
            withFrameNanos {
                val p = viewModel.telemetry.beatPulse.coerceIn(0f, 1f)
                glowPulse = glowPulse * 0.8f + p * 0.2f
            }
        }
    }

    val parsedLines = remember(lyrics?.syncedLrc) { LrcParser.parse(lyrics?.syncedLrc) }
    val offsetMs = lyrics?.offsetMs ?: 0
    var activeLyricIdx by remember(parsedLines) { mutableIntStateOf(-1) }
    val lyricListState = rememberLazyListState()

    LaunchedEffect(parsedLines, offsetMs, pb.isPlaying, rightPaneMode) {
        if (parsedLines.isEmpty() || rightPaneMode != 1) return@LaunchedEffect
        while (isActive) {
            val next = LrcParser.activeLineIndex(parsedLines, viewModel.telemetry.positionMs.get(), offsetMs)
            if (next != activeLyricIdx) {
                activeLyricIdx = next
                if (next >= 0) runCatching { lyricListState.animateScrollToItem((next - 1).coerceAtLeast(0)) }
            }
            delay(65L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .testTag("desk_ambient_overlay")
    ) {
        LivingAlbumColorMesh(
            primary = primaryGlow,
            secondary = secondaryGlow,
            deep = deepGlow,
            isPlaying = pb.isPlaying
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeW = (6.dp.toPx() + glowPulse * 14.dp.toPx())
            drawRect(
                brush = Brush.sweepGradient(
                    listOf(
                        accent.copy(alpha = 0.22f + glowPulse * 0.45f),
                        AmberSoundbar.copy(alpha = 0.22f + glowPulse * 0.45f),
                        accent.copy(alpha = 0.22f + glowPulse * 0.45f)
                    )
                ),
                style = Stroke(width = strokeW)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "AYORA DESK CLOCK",
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = accent
                    )
                    FilterChip(
                        selected = showVinylLeft,
                        onClick = { showVinylLeft = !showVinylLeft },
                        label = { Text(if (showVinylLeft) "Vinyl Platter" else "Giant Cover", style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = rightPaneMode == 0,
                        onClick = { rightPaneMode = 0 },
                        label = { Text("Flip Clock + Scope", style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = rightPaneMode == 1,
                        onClick = { rightPaneMode = 1 },
                        label = { Text("Giant Lyrics", style = MaterialTheme.typography.labelSmall) }
                    )
                }
                IconButton(onClick = onExit, modifier = Modifier.testTag("btn_exit_desk_mode")) {
                    Icon(Icons.Rounded.Close, contentDescription = "Exit Desk Mode", tint = Color.White)
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(0.95f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    val leftMod = Modifier
                        .widthIn(max = 360.dp)
                        .fillMaxWidth(0.88f)
                        .aspectRatio(1f)
                    if (showVinylLeft) {
                        VinylDeckArtworkSkin(
                            track = pb.currentTrack,
                            glowPrimary = primaryGlow,
                            isPlaying = pb.isPlaying,
                            onTogglePlay = { viewModel.controller.togglePlayPause() },
                            onSwipeNext = { viewModel.controller.skipNext() },
                            onSwipePrev = { viewModel.controller.skipPrevious() },
                            modifier = leftMod
                        )
                    } else {
                        TrackArtworkImage(
                            artModel = pb.currentTrack?.customCoverUri ?: pb.currentTrack?.coverUrl,
                            track = pb.currentTrack,
                            contentDescription = pb.currentTrack?.title ?: "Track",
                            thumbnailMode = false,
                            modifier = leftMod.clip(RoundedCornerShape(28.dp))
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        pb.currentTrack?.title ?: "Ayora Studio",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        pb.currentTrack?.artist ?: "",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1.15f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.Center
                ) {
                    if (rightPaneMode == 0) {
                        val digits = currentTimeStr.split(":")
                        val hh = digits.getOrElse(0) { "00" }
                        val mm = digits.getOrElse(1) { "00" }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            FlipClockCard(hh)
                            Text(":", fontFamily = MonoFontFamily, fontSize = 56.sp, color = accent, fontWeight = FontWeight.Bold)
                            FlipClockCard(mm)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.Black.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, StudioHairlineBorder)
                            ) {
                                Text(
                                    currentSecStr,
                                    fontFamily = MonoFontFamily,
                                    fontSize = 24.sp,
                                    style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                                    color = AmberSoundbar,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(22.dp))
                        if (cfg.dualOutputModeEnabled) {
                            DualBeamPhaseIndicator(
                                telemetry = viewModel.telemetry,
                                delayMs = cfg.delayMs,
                                externalConnected = diag.externalConnected,
                                isPlaying = pb.isPlaying,
                                onClick = {}
                            )
                            Spacer(Modifier.height(16.dp))
                        }
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = Color.Black.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, StudioHairlineBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    if (cfg.dualOutputModeEnabled) {
                                        "DUAL-OUTPUT LIVE OSCILLOSCOPE (EXPERIMENTAL)"
                                    } else {
                                        "AYORA 32-BIT FLOAT LIVE OSCILLOSCOPE • ${diag.activeOutputLabel.uppercase()}"
                                    },
                                    fontFamily = MonoFontFamily,
                                    fontSize = 10.sp,
                                    color = Color.White.copy(alpha = 0.65f)
                                )
                                Spacer(Modifier.height(8.dp))
                                MicroscopePanelCanvas(
                                    telemetry = viewModel.telemetry,
                                    modeIndex = 0,
                                    active = pb.isPlaying,
                                    modifier = Modifier.height(130.dp)
                                )
                            }
                        }
                    } else {
                        if (parsedLines.isNotEmpty()) {
                            LazyColumn(
                                state = lyricListState,
                                verticalArrangement = Arrangement.spacedBy(22.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                itemsIndexed(parsedLines, key = { i, l -> "${l.timeMs}_$i" }) { idx, line ->
                                    val isAct = idx == activeLyricIdx
                                    Text(
                                        text = line.text,
                                        fontFamily = DisplayFontFamily,
                                        fontWeight = if (isAct) FontWeight.Bold else FontWeight.SemiBold,
                                        fontSize = if (isAct) 36.sp else 24.sp,
                                        lineHeight = if (isAct) 44.sp else 32.sp,
                                        color = if (isAct) Color.White else Color.White.copy(alpha = 0.30f),
                                        modifier = Modifier.clickable { viewModel.controller.seekTo(line.timeMs) }
                                    )
                                }
                            }
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    "No synced lyrics for this track — switch to Flip Clock + Scope",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White.copy(alpha = 0.68f)
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.controller.skipPrevious() }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.width(16.dp))
                IconButton(onClick = { viewModel.controller.togglePlayPause() }, modifier = Modifier.size(64.dp)) {
                    Icon(
                        if (pb.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = accent,
                        modifier = Modifier.size(44.dp)
                    )
                }
                Spacer(Modifier.width(16.dp))
                IconButton(onClick = { viewModel.controller.skipNext() }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(32.dp))
                }
            }
        }
    }
}

@Composable
private fun FlipClockCard(digits: String) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFF10131A),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
        modifier = Modifier.specularGlassTopEdge(22f)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 26.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = digits,
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 68.sp,
                style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
                color = Color.White
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(Color.Black.copy(alpha = 0.65f))
            )
        }
    }
}
