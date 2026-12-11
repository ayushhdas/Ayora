package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.audio.AcousticSpaceState
import com.example.audio.EqPreset
import com.example.audio.MoodDspMode
import com.example.audio.VisualizerMode
import com.example.ui.components.LiveVisualizerCanvas
import com.example.ui.components.MicroscopePanelCanvas
import com.example.ui.theme.AmberSoundbar
import com.example.ui.theme.CoralAccent
import com.example.ui.theme.CyanSpeaker
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.StudioHairlineBorder
import com.example.ui.viewmodel.DualSyncViewModel
import kotlin.math.hypot

@Composable
fun SonicLabScreen(
    viewModel: DualSyncViewModel,
    onOpenSettingsDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val cfg by viewModel.audioConfig.collectAsStateWithLifecycle()
    val pb by viewModel.playbackState.collectAsStateWithLifecycle()
    val genome by viewModel.audioGenome.collectAsStateWithLifecycle()
    val roomCalRunning by viewModel.roomCalRunning.collectAsStateWithLifecycle()
    val roomCalResult by viewModel.lastRoomCalResult.collectAsStateWithLifecycle()
    val blindAb by viewModel.blindAb.collectAsStateWithLifecycle()
    val visualizerMode by viewModel.visualizerMode.collectAsStateWithLifecycle()
    val remoteStatus by viewModel.phoneRemoteStatus.collectAsStateWithLifecycle()
    val smartLight by viewModel.smartLightState.collectAsStateWithLifecycle()
    val prefs by viewModel.userPrefs.collectAsStateWithLifecycle()

    var microscopeTab by remember { mutableIntStateOf(0) }
    var tappedSpecHz by remember { mutableIntStateOf(0) }
    var microscopeExpanded by remember { mutableStateOf(true) }
    var wledHostInput by remember(prefs.wledHost) { mutableStateOf(prefs.wledHost) }
    var wledNoFlash by remember(prefs.wledNoFlashSafe) { mutableStateOf(prefs.wledNoFlashSafe) }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.runRoomResponseCalibration()
        else viewModel.showMessage("Microphone permission required for Room Calibration")
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 148.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxSize()
    ) {
        // Hero Banner
        item(key = "lab_hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .border(1.dp, StudioHairlineBorder, RoundedCornerShape(26.dp))
            ) {
                Image(
                    painter = painterResource(R.drawable.img_sonic_lab_banner_1796929651195),
                    contentDescription = "Ayora Sonic Lab spatial soundfield header",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.Black.copy(alpha = 0.82f), Color.Black.copy(alpha = 0.25f))
                            )
                        )
                        .padding(20.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Science, contentDescription = null, tint = CyanSpeaker)
                            Text("AYORA SONIC LAB", style = MaterialTheme.typography.labelMedium, color = CyanSpeaker)
                        }
                        Text("Acoustic & DSP Laboratory", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                        Text(
                            "7 lean, opt-in audiophile engines — thermally safe and isolated from core playback",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.82f)
                        )
                    }
                }
            }
        }

        // 1. Acoustic Space Composer (Interactive Draggable 2D Room Map)
        item(key = "lab_1_space") {
            LabModuleCard(
                title = "1. Acoustic Space Composer",
                subtitle = "Drag Tablet, External Speaker, and Listener icons to sculpt balance & width",
                icon = Icons.Rounded.SpatialAudio,
                accent = CyanSpeaker,
                enabled = cfg.acousticSpace.enabled,
                onToggle = { on -> viewModel.updateAcousticSpace { it.copy(enabled = on) } }
            ) {
                AcousticRoomMapCanvas(
                    state = cfg.acousticSpace,
                    onUpdate = { next -> viewModel.updateAcousticSpace { next.copy(enabled = true) } }
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AcousticSpaceState.PRESETS, key = { it.presetName }) { preset ->
                        FilterChip(
                            selected = cfg.acousticSpace.presetName == preset.presetName && cfg.acousticSpace.enabled,
                            onClick = { viewModel.updateAcousticSpace { preset } },
                            label = { Text(preset.presetName, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Stereo Soundstage Width", style = MaterialTheme.typography.labelSmall)
                    Text("${(cfg.acousticSpace.stereoWidth * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = CyanSpeaker)
                }
                Slider(
                    value = cfg.acousticSpace.stereoWidth,
                    onValueChange = { w -> viewModel.updateAcousticSpace { it.copy(enabled = true, stereoWidth = w) } },
                    valueRange = 0.6f..1.6f,
                    colors = SliderDefaults.colors(thumbColor = CyanSpeaker, activeTrackColor = CyanSpeaker)
                )
            }
        }

        // 2. Room Response Calibration
        item(key = "lab_2_room_cal") {
            LabModuleCard(
                title = "2. Room Response Calibration",
                subtitle = "Audible log sweep + mic capture -> reversible 10-band Room Correction EQ",
                icon = Icons.Rounded.Mic,
                accent = AmberSoundbar,
                enabled = cfg.roomCorrectionEnabled,
                onToggle = { on -> viewModel.controller.updateAudioConfig { it.copy(roomCorrectionEnabled = on) } }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        enabled = !roomCalRunning,
                        onClick = {
                            val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            if (ok) viewModel.runRoomResponseCalibration()
                            else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        modifier = Modifier.testTag("btn_run_room_cal")
                    ) {
                        if (roomCalRunning) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        else Text("Run Room Sweep")
                    }
                    if (cfg.roomCorrectionEnabled) {
                        OutlinedButton(onClick = {
                            viewModel.controller.updateAudioConfig { it.copy(roomCorrectionEnabled = false) }
                        }) { Text("Revert EQ") }
                    }
                }
                roomCalResult?.let { res ->
                    Spacer(Modifier.height(8.dp))
                    Text("${res.detectedMode} • ${res.confidencePercent}% confidence", style = MaterialTheme.typography.titleSmall, color = EmeraldOk)
                    Text(res.summaryAdvice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // 3. Speaker Crossover, Surround Matrix & Mood DSP Studio
        item(key = "lab_3_dsp_studio") {
            LabModuleCard(
                title = "3. Crossover, Surround & Mood DSP",
                subtitle = "2.2 Linkwitz-Riley split, Haas Virtual Surround, Mood DSP & Offline Auto-DJ",
                icon = Icons.Rounded.SurroundSound,
                accent = CyanSpeaker,
                enabled = cfg.crossoverEnabled || cfg.virtualSurroundEnabled || cfg.moodDspMode != MoodDspMode.OFF || cfg.autoDjBeatMatch,
                onToggle = { on ->
                    viewModel.controller.updateAudioConfig {
                        it.copy(
                            crossoverEnabled = on,
                            virtualSurroundEnabled = if (!on) false else it.virtualSurroundEnabled,
                            moodDspMode = if (!on) MoodDspMode.OFF else it.moodDspMode
                        )
                    }
                }
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("2.2 Linkwitz-Riley Crossover (${cfg.crossoverHz.toInt()} Hz)", style = MaterialTheme.typography.titleSmall)
                        Text("Highs/vocals -> Main • Sub-bass -> External (in Dual-Output Mode)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = cfg.crossoverEnabled,
                        onCheckedChange = { on -> viewModel.controller.updateAudioConfig { it.copy(crossoverEnabled = on) } }
                    )
                }
                Slider(
                    value = cfg.crossoverHz,
                    onValueChange = { hz -> viewModel.controller.updateAudioConfig { it.copy(crossoverHz = hz) } },
                    valueRange = 120f..250f,
                    colors = SliderDefaults.colors(thumbColor = CyanSpeaker, activeTrackColor = CyanSpeaker)
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Cross-Output Phase / Mono Sub Guard", style = MaterialTheme.typography.bodySmall)
                    Switch(
                        checked = cfg.phaseMonoGuard,
                        onCheckedChange = { on -> viewModel.controller.updateAudioConfig { it.copy(phaseMonoGuard = on) } }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Virtual Surround Mid-Side + Haas (${cfg.haasDelayMs.toInt()} ms)", style = MaterialTheme.typography.titleSmall)
                        Text("Crisp center vocals + airy ambient stereo widening", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = cfg.virtualSurroundEnabled,
                        onCheckedChange = { on -> viewModel.controller.updateAudioConfig { it.copy(virtualSurroundEnabled = on) } }
                    )
                }
                Slider(
                    value = cfg.haasDelayMs,
                    onValueChange = { h -> viewModel.controller.updateAudioConfig { it.copy(haasDelayMs = h) } },
                    valueRange = 15f..25f,
                    colors = SliderDefaults.colors(thumbColor = AmberSoundbar, activeTrackColor = AmberSoundbar)
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Binaural Widening", style = MaterialTheme.typography.bodySmall)
                    Text("${(cfg.binauralWidening * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = CyanSpeaker)
                }
                Slider(
                    value = cfg.binauralWidening,
                    onValueChange = { b -> viewModel.controller.updateAudioConfig { it.copy(binauralWidening = b) } },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(thumbColor = CyanSpeaker, activeTrackColor = CyanSpeaker)
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text("1-Tap Mood DSP", style = MaterialTheme.typography.titleSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(MoodDspMode.entries, key = { it.name }) { mode ->
                        FilterChip(
                            selected = cfg.moodDspMode == mode,
                            onClick = { viewModel.setMoodDsp(mode) },
                            label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("Offline Auto-DJ BPM & Key Matcher", style = MaterialTheme.typography.titleSmall)
                        Text("Picks closest BPM & key for smooth transitions", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = cfg.autoDjBeatMatch,
                        onCheckedChange = { on -> viewModel.controller.updateAudioConfig { it.copy(autoDjBeatMatch = on) } }
                    )
                }
            }
        }

        // 4. Real-Time DSP 4-Stem Splitter & Karaoke Vocal Remover
        item(key = "lab_4_stems") {
            val stems = cfg.stemRouting
            LabModuleCard(
                title = "4. 4-Stem Splitter & Karaoke Director",
                subtitle = "Real-time DSP spectral matrix: sculpt Vocals, Drums, Bass & Melody live",
                icon = Icons.Rounded.Tune,
                accent = AmberSoundbar,
                enabled = stems.enabled || stems.karaokeMode,
                onToggle = { on -> viewModel.updateStemRouting { it.copy(enabled = on, karaokeMode = if (!on) false else it.karaokeMode) } }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = { viewModel.swapStemRoles() },
                        modifier = Modifier.testTag("btn_role_swap")
                    ) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Swap Stem Roles")
                    }
                    Button(
                        onClick = { viewModel.toggleKaraokeMode() },
                        modifier = Modifier.testTag("btn_karaoke_mode")
                    ) {
                        Text(if (stems.karaokeMode) "Exit Karaoke" else "Karaoke Mode")
                    }
                }
                Spacer(Modifier.height(8.dp))
                StemDualSlider("Vocals", stems.vocalsToSpeaker, stems.vocalsToSoundbar,
                    { v -> viewModel.updateStemRouting { it.copy(enabled = true, vocalsToSpeaker = v) } },
                    { v -> viewModel.updateStemRouting { it.copy(enabled = true, vocalsToSoundbar = v) } })
                StemDualSlider("Drums", stems.drumsToSpeaker, stems.drumsToSoundbar,
                    { v -> viewModel.updateStemRouting { it.copy(enabled = true, drumsToSpeaker = v) } },
                    { v -> viewModel.updateStemRouting { it.copy(enabled = true, drumsToSoundbar = v) } })
                StemDualSlider("Bass", stems.bassToSpeaker, stems.bassToSoundbar,
                    { v -> viewModel.updateStemRouting { it.copy(enabled = true, bassToSpeaker = v) } },
                    { v -> viewModel.updateStemRouting { it.copy(enabled = true, bassToSoundbar = v) } })
                StemDualSlider("Melody", stems.melodyToSpeaker, stems.melodyToSoundbar,
                    { v -> viewModel.updateStemRouting { it.copy(enabled = true, melodyToSpeaker = v) } },
                    { v -> viewModel.updateStemRouting { it.copy(enabled = true, melodyToSoundbar = v) } })
            }
        }

        // 5. Blind A/B Listening Lab
        item(key = "lab_5_blind_ab") {
            val presetA = EqPreset.BUILT_IN[0]
            val presetB = EqPreset.BUILT_IN[1]
            LabModuleCard(
                title = "5. Blind A/B Listening Lab",
                subtitle = "Loudness-matched randomized EQ comparison — discover what your ears truly prefer",
                icon = Icons.Rounded.CompareArrows,
                accent = CyanSpeaker,
                enabled = blindAb.active,
                onToggle = { on -> if (on) viewModel.startBlindAbTest(presetA, presetB) }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { viewModel.startBlindAbTest(presetA, presetB) }) {
                        Text(if (blindAb.active) "Re-Randomize" else "Start Blind Test")
                    }
                    if (blindAb.active) {
                        FilterChip(
                            selected = blindAb.listeningSlot == "A",
                            onClick = { viewModel.switchBlindSlot("A", presetA, presetB) },
                            label = { Text("Listen A") }
                        )
                        FilterChip(
                            selected = blindAb.listeningSlot == "B",
                            onClick = { viewModel.switchBlindSlot("B", presetA, presetB) },
                            label = { Text("Listen B") }
                        )
                    }
                }
                if (blindAb.active) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { viewModel.revealBlindWinner("A") }) { Text("Vote A Wins") }
                        FilledTonalButton(onClick = { viewModel.revealBlindWinner("B") }) { Text("Vote B Wins") }
                    }
                    blindAb.revealedWinner?.let { msg ->
                        Spacer(Modifier.height(6.dp))
                        Text(msg, style = MaterialTheme.typography.titleSmall, color = EmeraldOk)
                    }
                }
            }
        }

        // 6. Live Audio Microscope, Audio Genome & 144 Hz Desk Console + WLED/Yeelight
        item(key = "lab_6_microscope") {
            LabModuleCard(
                title = "6. Live Microscope, Genome & Desk Console",
                subtitle = "5 Visualizers, Oscilloscope, Vectorscope, Spectrogram & WLED/Yeelight UDP sync",
                icon = Icons.Rounded.GraphicEq,
                accent = CyanSpeaker,
                enabled = microscopeExpanded,
                onToggle = { microscopeExpanded = it }
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(VisualizerMode.entries, key = { it.name }) { m ->
                        FilterChip(
                            selected = visualizerMode == m,
                            onClick = { viewModel.setVisualizerMode(m) },
                            label = { Text(m.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .padding(8.dp)
                ) {
                    LiveVisualizerCanvas(
                        telemetry = viewModel.telemetry,
                        mode = visualizerMode,
                        active = pb.isPlaying && microscopeExpanded
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Oscilloscope", "Vectorscope", "Spectrogram").forEachIndexed { i, label ->
                        FilterChip(
                            selected = microscopeTab == i,
                            onClick = { microscopeTab = i },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MicroscopePanelCanvas(
                        telemetry = viewModel.telemetry,
                        modeIndex = microscopeTab,
                        active = pb.isPlaying && microscopeExpanded,
                        onSpectrogramTapFreq = { hz -> tappedSpecHz = hz }
                    )
                }
                if (microscopeTab == 2 && tappedSpecHz > 0) {
                    Text("Tapped Spectrogram Band: ~$tappedSpecHz Hz", style = MaterialTheme.typography.labelSmall, color = AmberSoundbar)
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Track Audio Genome", style = MaterialTheme.typography.titleSmall, color = CyanSpeaker)
                        Text(
                            "DR ${"%.1f".format(genome.dynamicRangeDb)} dB  •  Width ${genome.stereoWidthPercent}%  •  Cutoff ${genome.spectralCutoffHz} Hz",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Text(
                            "Tonal Balance: Low ${(genome.lowEnergy * 100).toInt()}% / Mid ${(genome.midEnergy * 100).toInt()}% / High ${(genome.highEnergy * 100).toInt()}%  •  ${genome.qualityVerdict}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = { viewModel.setAmbientConsoleMode(true) },
                    modifier = Modifier.fillMaxWidth().testTag("btn_ambient_console")
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Launch 144 Hz Ayora Desk Clock")
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = AmberSoundbar)
                    Text("WLED / Yeelight Local UDP Sync", style = MaterialTheme.typography.titleSmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = wledHostInput,
                        onValueChange = { wledHostInput = it },
                        label = { Text("Device IP (e.g. 192.168.1.42)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(onClick = { viewModel.toggleSmartLightSync(wledHostInput, wledNoFlash) }) {
                        Text(if (smartLight.enabled) "Stop" else "Sync")
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Low-Distraction / No-Flash Safe Mode", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = wledNoFlash, onCheckedChange = { wledNoFlash = it })
                }
                Text(smartLight.statusText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // 7. Phone-as-a-Remote (QR Web Controller)
        item(key = "lab_7_qr_remote") {
            val qrBitmap = remember(remoteStatus.url) {
                if (remoteStatus.running) viewModel.phoneRemoteServer.generateQrBitmap(remoteStatus.url, 420) else null
            }
            LabModuleCard(
                title = "7. Phone-as-a-Remote (QR Web Controller)",
                subtitle = "Scan from any phone on local Wi-Fi for Play/Pause, Queue & Volume control",
                icon = Icons.Rounded.QrCode2,
                accent = CyanSpeaker,
                enabled = remoteStatus.running,
                onToggle = { viewModel.togglePhoneRemote() }
            ) {
                if (remoteStatus.running) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        qrBitmap?.let { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Phone remote QR code",
                                modifier = Modifier
                                    .size(136.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White)
                                    .padding(6.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Remote Server Live", style = MaterialTheme.typography.titleSmall, color = EmeraldOk)
                            Text(remoteStatus.url, style = MaterialTheme.typography.labelMedium, color = CyanSpeaker)
                            Text(
                                "Point your phone camera at the QR code or open the URL in any browser on the same Wi-Fi.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Text(
                        "Toggle ON to start the lightweight local HTTP server on port 8787.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Ayora Settings & Live Engine Diagnostics Entry
        item(key = "lab_settings_diag") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, StudioHairlineBorder),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, tint = AmberSoundbar)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Ayora Settings & Live PCM Diagnostics", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Themes, Library Hygiene, Experimental Dual-Output Mode & Backup/Restore",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(onClick = onOpenSettingsDiagnostics) { Text("Open") }
                }
            }
        }
    }
}

@Composable
private fun LabModuleCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, if (enabled) accent.copy(alpha = 0.28f) else StudioHairlineBorder),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(icon, contentDescription = null, tint = if (enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant)
                    Column {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Switch(checked = enabled, onCheckedChange = onToggle)
            }
            content()
        }
    }
}

@Composable
private fun AcousticRoomMapCanvas(
    state: AcousticSpaceState,
    onUpdate: (AcousticSpaceState) -> Unit
) {
    var draggingNode by remember { mutableIntStateOf(-1) }
    val bg = MaterialTheme.colorScheme.surfaceContainerLowest
    val grid = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(190.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state) {
                    detectDragGestures(
                        onDragStart = { pos ->
                            val nx = pos.x / size.width.coerceAtLeast(1)
                            val ny = pos.y / size.height.coerceAtLeast(1)
                            val d0 = hypot(nx - state.tabletX, ny - state.tabletY)
                            val d1 = hypot(nx - state.soundbarX, ny - state.soundbarY)
                            val d2 = hypot(nx - state.listenerX, ny - state.listenerY)
                            draggingNode = when {
                                d0 <= d1 && d0 <= d2 -> 0
                                d1 <= d2 -> 1
                                else -> 2
                            }
                        },
                        onDrag = { change, _ ->
                            val nx = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0.08f, 0.92f)
                            val ny = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0.08f, 0.92f)
                            when (draggingNode) {
                                0 -> onUpdate(state.copy(tabletX = nx, tabletY = ny, presetName = "Custom"))
                                1 -> onUpdate(state.copy(soundbarX = nx, soundbarY = ny, presetName = "Custom"))
                                2 -> onUpdate(state.copy(listenerX = nx, listenerY = ny, presetName = "Custom"))
                            }
                        },
                        onDragEnd = { draggingNode = -1 }
                    )
                }
        ) {
            val w = size.width
            val h = size.height
            for (g in 1..3) {
                drawLine(grid, Offset(w * g / 4f, 0f), Offset(w * g / 4f, h), 1f)
                drawLine(grid, Offset(0f, h * g / 4f), Offset(w, h * g / 4f), 1f)
            }

            val tabPt = Offset(state.tabletX * w, state.tabletY * h)
            val barPt = Offset(state.soundbarX * w, state.soundbarY * h)
            val lisPt = Offset(state.listenerX * w, state.listenerY * h)

            drawLine(CyanSpeaker.copy(alpha = 0.5f), tabPt, lisPt, 2.5.dp.toPx())
            drawLine(AmberSoundbar.copy(alpha = 0.5f), barPt, lisPt, 2.5.dp.toPx())

            drawCircle(CyanSpeaker.copy(alpha = 0.25f), 26.dp.toPx(), tabPt)
            drawCircle(CyanSpeaker, 11.dp.toPx(), tabPt)

            drawCircle(AmberSoundbar.copy(alpha = 0.25f), 26.dp.toPx(), barPt)
            drawCircle(AmberSoundbar, 11.dp.toPx(), barPt)

            drawCircle(CoralAccent.copy(alpha = 0.22f), 22.dp.toPx(), lisPt)
            drawCircle(Color.White, 10.dp.toPx(), lisPt)
        }

        Row(
            modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("● Main", style = MaterialTheme.typography.labelSmall, color = CyanSpeaker)
            Text("● External", style = MaterialTheme.typography.labelSmall, color = AmberSoundbar)
            Text("● Listener", style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}

@Composable
private fun StemDualSlider(
    name: String,
    spkVal: Float,
    barVal: Float,
    onSpk: (Float) -> Unit,
    onBar: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Main", style = MaterialTheme.typography.labelSmall, color = CyanSpeaker, modifier = Modifier.width(34.dp))
            Slider(
                value = spkVal,
                onValueChange = onSpk,
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(thumbColor = CyanSpeaker, activeTrackColor = CyanSpeaker),
                modifier = Modifier.weight(1f)
            )
            Text("Ext", style = MaterialTheme.typography.labelSmall, color = AmberSoundbar, modifier = Modifier.width(24.dp))
            Slider(
                value = barVal,
                onValueChange = onBar,
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(thumbColor = AmberSoundbar, activeTrackColor = AmberSoundbar),
                modifier = Modifier.weight(1f)
            )
        }
    }
}
