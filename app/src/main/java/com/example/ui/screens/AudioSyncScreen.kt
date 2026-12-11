package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.EqMode
import com.example.audio.EqPreset
import com.example.ui.components.EqCurvePreviewCanvas
import com.example.ui.components.MicroTickStudioSlider
import com.example.ui.components.specularGlassTopEdge
import com.example.ui.theme.AmberSoundbar
import com.example.ui.theme.CoralAccent
import com.example.ui.theme.CyanSpeaker
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StudioHairlineBorder
import com.example.ui.viewmodel.DualSyncViewModel
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioSyncScreen(
    viewModel: DualSyncViewModel,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cfg by viewModel.audioConfig.collectAsStateWithLifecycle()
    val prefs by viewModel.userPrefs.collectAsStateWithLifecycle()
    val diag by viewModel.diagnostics.collectAsStateWithLifecycle()
    val autoSyncRunning by viewModel.autoSyncRunning.collectAsStateWithLifecycle()
    val autoSyncLiveStatus by viewModel.autoSyncLiveStatus.collectAsStateWithLifecycle()
    val autoSyncMicDb by viewModel.autoSyncMicDb.collectAsStateWithLifecycle()
    val testClickRunning by viewModel.testClickRunning.collectAsStateWithLifecycle()
    val lastAutoSync by viewModel.lastAutoSyncResult.collectAsStateWithLifecycle()
    val customPresets by viewModel.customEqPresets.collectAsStateWithLifecycle()
    val savedProfiles by viewModel.savedBtProfiles.collectAsStateWithLifecycle()
    val autoEqResults by viewModel.autoEqResults.collectAsStateWithLifecycle()
    val autoEqLoading by viewModel.autoEqLoading.collectAsStateWithLifecycle()

    val dualEnabled = prefs.dualOutputModeEnabled
    var editingSoundbarBus by remember(dualEnabled) { mutableStateOf(false) }
    var showSaveEqDialog by remember { mutableStateOf(false) }
    var showAutoEqSheet by remember { mutableStateOf(false) }
    var autoEqQuery by remember { mutableStateOf("") }
    var showMicRationale by remember { mutableStateOf(false) }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.runOneTapAutoSync()
        else viewModel.showMessage("Microphone permission is needed for 1-Tap Auto-Sync")
    }

    val allPresets = remember(customPresets) {
        EqPreset.BUILT_IN + customPresets.mapNotNull { cp ->
            val vals = cp.bandsCsv.split(",").mapNotNull { it.toFloatOrNull() }
            if (vals.size == 10) EqPreset(cp.id, cp.name, vals, isCustom = true) else null
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 152.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        // 1. Output Engine Card — Pure Single-Output Hi-Res PCM by Default, Experimental Dual-Output when enabled
        if (!dualEnabled) {
            item(key = "single_output_banner") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .specularGlassTopEdge(24f)
                        .testTag("card_pure_single_output")
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Text("Ayora Pure 32-Bit Float Engine", style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        "Active Output: ${diag.speakerRoutedName} • Zero delay, zero HAL routing conflict",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = EmeraldOk
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenSettings,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.testTag("btn_open_experimental_dual_settings")
                            ) {
                                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Dual-Output")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Preamp Gain (Soft-Limited)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                "${(cfg.speakerVolume * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        MicroTickStudioSlider(
                            value = cfg.speakerVolume,
                            onValueChange = { viewModel.controller.setSpeakerVolume(it) },
                            valueRange = 0f..1.5f,
                            accentColor = MaterialTheme.colorScheme.primary,
                            tickCount = 17,
                            hapticStep = 0.05f
                        )
                    }
                }
            }
        } else {
            // Experimental Dual-Output Mixer Cards + Bluetooth Sync
            item(key = "dual_outputs") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Dual-Output Mixer (Experimental)", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Simultaneous Tablet Speaker + External BT / USB-C / IEM routing",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilterChip(
                        selected = cfg.linkVolumes,
                        onClick = { viewModel.controller.updateAudioConfig { it.copy(linkVolumes = !it.linkVolumes) } },
                        label = { Text(if (cfg.linkVolumes) "Linked" else "Link") },
                        leadingIcon = {
                            Icon(
                                if (cfg.linkVolumes) Icons.Rounded.Link else Icons.Rounded.LinkOff,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("chip_link_volumes")
                    )
                }
                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutputChannelCard(
                        title = "Tablet Speaker",
                        subtitle = diag.speakerRoutedName,
                        volume = cfg.speakerVolume,
                        muted = cfg.speakerMuted,
                        connected = true,
                        accent = CyanSpeaker,
                        icon = Icons.Rounded.Speaker,
                        onVolumeChange = { viewModel.controller.setSpeakerVolume(it) },
                        onToggleMute = { viewModel.controller.toggleSpeakerMute() },
                        modifier = Modifier.weight(1f).testTag("card_tablet_speaker")
                    )

                    val extTitle = when {
                        !diag.externalConnected -> "External Output"
                        diag.isExternalWiredOrUsb -> diag.externalDeviceTypeLabel
                        else -> "Bluetooth Soundbar"
                    }
                    val extIcon = when {
                        diag.externalDeviceTypeLabel.contains("USB", true) -> Icons.Rounded.Usb
                        diag.isExternalWiredOrUsb -> Icons.Rounded.Headphones
                        else -> Icons.Rounded.BluetoothAudio
                    }
                    OutputChannelCard(
                        title = extTitle,
                        subtitle = if (diag.externalConnected) diag.externalRoutedName else "Waiting for BT / Wired IEM / USB-C",
                        volume = cfg.soundbarVolume,
                        muted = cfg.soundbarMuted,
                        connected = diag.externalConnected,
                        accent = AmberSoundbar,
                        icon = extIcon,
                        onVolumeChange = { viewModel.controller.setSoundbarVolume(it) },
                        onToggleMute = { viewModel.controller.toggleSoundbarMute() },
                        modifier = Modifier.weight(1f).testTag("card_bluetooth_soundbar")
                    )
                }

                if (diag.availableExternalDevices.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Track 2 Output:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(diag.availableExternalDevices, key = { it.id }) { dev ->
                                val isSelected = (cfg.selectedExternalDeviceId == dev.id) ||
                                    (cfg.selectedExternalDeviceId == null && diag.externalRoutedName == dev.name)
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { viewModel.selectExternalDevice(dev.id) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = when {
                                                dev.typeLabel.contains("USB", true) -> Icons.Rounded.Usb
                                                dev.isWiredOrUsb -> Icons.Rounded.Headphones
                                                else -> Icons.Rounded.BluetoothAudio
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = if (dev.isWiredOrUsb) "${dev.name} • 0ms" else dev.name,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier.testTag("ext_output_${dev.id}")
                                )
                            }
                        }
                    }
                }

                if (diag.sameDeviceRouteDetected && diag.sameDeviceRouteMessage.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = CoralAccent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, CoralAccent.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("banner_same_device_guard")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = CoralAccent, modifier = Modifier.size(20.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Duplicate-Route Safety Guard Active", style = MaterialTheme.typography.titleSmall, color = CoralAccent)
                                Text(diag.sameDeviceRouteMessage, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                if (diag.halBlocksWiredDualOutput && diag.halBlockBannerMessage.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = AmberSoundbar.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, AmberSoundbar.copy(alpha = 0.50f)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("banner_hal_wired_override")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = AmberSoundbar, modifier = Modifier.size(20.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Hardware Audio HAL Override", style = MaterialTheme.typography.titleSmall, color = AmberSoundbar)
                                Text(diag.halBlockBannerMessage, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, StudioHairlineBorder),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Force Speaker Split Mode (Alarm Stream)", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Routes Track 1 via USAGE_ALARM so speakers stay live alongside wired IEMs / USB-C DAC",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = cfg.forceSpeakerSplitAlarmStream,
                            onCheckedChange = { viewModel.setForceSpeakerSplitAlarmStream(it) },
                            modifier = Modifier.testTag("switch_force_speaker_split")
                        )
                    }
                }
            }

            item(key = "bt_sync") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, StudioHairlineBorder),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .specularGlassTopEdge(24f)
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Rounded.Sync, contentDescription = null, tint = CyanSpeaker)
                                Column {
                                    Text("Bluetooth Sync & Drift Control", style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        "Delays internal tablet speaker so both outputs lock in phase",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                "${cfg.delayMs} ms",
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = CyanSpeaker
                            )
                        }

                        MicroTickStudioSlider(
                            value = cfg.delayMs.toFloat(),
                            onValueChange = { viewModel.controller.setDelayMs(it.toInt()) },
                            valueRange = 0f..550f,
                            accentColor = CyanSpeaker,
                            tickCount = 29,
                            hapticStep = 5f,
                            modifier = Modifier.testTag("slider_bt_delay")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.controller.nudgeDelay(-1) },
                                modifier = Modifier.testTag("btn_delay_minus_1")
                            ) { Text("-1 ms") }
                            OutlinedButton(
                                onClick = { viewModel.controller.nudgeDelay(1) },
                                modifier = Modifier.testTag("btn_delay_plus_1")
                            ) { Text("+1 ms") }
                            Spacer(Modifier.weight(1f))
                            listOf(0, 180, 220, 260).forEach { preset ->
                                FilterChip(
                                    selected = cfg.delayMs == preset,
                                    onClick = { viewModel.controller.setDelayMs(preset) },
                                    label = { Text("${preset}ms", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, StudioHairlineBorder),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(Icons.Rounded.Mic, contentDescription = null, tint = AmberSoundbar)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("1-Tap Auto-Sync (Synchronous Dual-Stream Chirp)", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            when {
                                                autoSyncRunning && autoSyncLiveStatus.isNotBlank() -> autoSyncLiveStatus
                                                testClickRunning -> "120 BPM calibration click active • Tap ±1 ms until both outputs lock."
                                                lastAutoSync != null -> {
                                                    val res = lastAutoSync!!
                                                    if (res.succeeded) {
                                                        "${res.breakdownText.ifBlank { res.statusMessage }} • ${res.confidencePercent}% conf"
                                                    } else res.statusMessage
                                                }
                                                else -> "Synchronous 1.2–4.8 kHz dual-stream 80 ms chirp with FFT cross-correlation & multi-pass median."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = when {
                                                autoSyncRunning -> CyanSpeaker
                                                testClickRunning -> AmberSoundbar
                                                lastAutoSync?.succeeded == true -> EmeraldOk
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }

                                if (autoSyncRunning) {
                                    val meterNorm = ((autoSyncMicDb + 60f) / 60f).coerceIn(0f, 1f)
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("LIVE MIC CAPTURE", style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily), color = CyanSpeaker)
                                            Text(
                                                String.format(Locale.US, "%.1f dBFS", autoSyncMicDb),
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                color = if (meterNorm > 0.25f) EmeraldOk else AmberSoundbar
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { meterNorm },
                                            color = if (meterNorm > 0.25f) EmeraldOk else AmberSoundbar,
                                            trackColor = MaterialTheme.colorScheme.surfaceContainer,
                                            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(999.dp))
                                        )
                                    }
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        enabled = !autoSyncRunning,
                                        onClick = {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.RECORD_AUDIO
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (granted) viewModel.runOneTapAutoSync()
                                            else showMicRationale = true
                                        },
                                        modifier = Modifier.weight(1f).testTag("btn_one_tap_autosync")
                                    ) {
                                        if (autoSyncRunning) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                            Spacer(Modifier.width(8.dp))
                                            Text("Calibrating…")
                                        } else {
                                            Text("Auto-Sync (Mic)")
                                        }
                                    }
                                    FilledTonalButton(
                                        enabled = !autoSyncRunning,
                                        onClick = { viewModel.playSyncTestClick() },
                                        modifier = Modifier.weight(1f).testTag("btn_play_test_click")
                                    ) {
                                        if (testClickRunning) {
                                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp), tint = CoralAccent)
                                            Spacer(Modifier.width(6.dp))
                                            Text("Stop Click (${cfg.delayMs}ms)")
                                        } else {
                                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("120 BPM Click (${cfg.delayMs}ms)")
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Adaptive Timestamp Drift Guard", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Bounded slow trim • Auto-saved profiles: ${savedProfiles.size}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = cfg.driftCompEnabled,
                                onCheckedChange = { on -> viewModel.controller.updateAudioConfig { it.copy(driftCompEnabled = on) } }
                            )
                        }
                    }
                }
            }
        }

        // 2. 10-Band Parametric Equalizer + AutoEq Headphone/IEM Database Importer
        item(key = "equalizer") {
            val useSoundbarBus = dualEnabled && editingSoundbarBus
            val activeBands = if (useSoundbarBus) cfg.soundbarEqBands else cfg.speakerEqBands
            val activePresetId = if (useSoundbarBus) cfg.soundbarEqPresetId else cfg.speakerEqPresetId
            val eqAccent = if (useSoundbarBus) AmberSoundbar else MaterialTheme.colorScheme.primary

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, StudioHairlineBorder),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .specularGlassTopEdge(24f)
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Equalizer, contentDescription = null, tint = eqAccent)
                            Column {
                                Text("32-Bit Float Parametric EQ", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    cfg.activeAutoEqName?.let { "AutoEq Loaded: $it" }
                                        ?: "Runs natively in Ayora's 32-bit float DSP pipeline",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (cfg.activeAutoEqName != null) EmeraldOk else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = cfg.eqEnabled,
                            onCheckedChange = { on -> viewModel.controller.updateAudioConfig { it.copy(eqEnabled = on) } }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (dualEnabled) {
                            FilterChip(
                                selected = !editingSoundbarBus,
                                onClick = { editingSoundbarBus = false },
                                label = { Text("Tablet EQ") }
                            )
                            FilterChip(
                                selected = editingSoundbarBus,
                                onClick = { editingSoundbarBus = true },
                                label = { Text("External EQ") }
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.Tune, contentDescription = null, tint = eqAccent, modifier = Modifier.size(16.dp))
                                Text("Master Bus EQ", style = MaterialTheme.typography.labelMedium, color = eqAccent)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        FilterChip(
                            selected = cfg.eqMode == EqMode.FIVE_BAND,
                            onClick = { viewModel.setEqMode(EqMode.FIVE_BAND) },
                            label = { Text("5-Band") }
                        )
                        FilterChip(
                            selected = cfg.eqMode == EqMode.TEN_BAND,
                            onClick = { viewModel.setEqMode(EqMode.TEN_BAND) },
                            label = { Text("10-Band") }
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            viewModel.searchAutoEq(autoEqQuery)
                            showAutoEqSheet = true
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_open_autoeq")
                    ) {
                        Icon(Icons.Rounded.Headphones, contentDescription = null, tint = eqAccent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Import AutoEq Profile (IEMs / Headphones / Speakers)")
                    }

                    EqCurvePreviewCanvas(
                        bands10Db = activeBands,
                        roomCorrectionDb = if (cfg.roomCorrectionEnabled) cfg.roomCorrectionBands else null,
                        accentColor = eqAccent
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(allPresets, key = { it.id }) { preset ->
                            FilterChip(
                                selected = activePresetId == preset.id,
                                onClick = { viewModel.applyEqPreset(useSoundbarBus, preset) },
                                label = { Text(preset.name, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        item {
                            FilledTonalButton(
                                onClick = { showSaveEqDialog = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Save")
                            }
                        }
                    }

                    if (cfg.eqMode == EqMode.FIVE_BAND) {
                        val bandMap = listOf(1, 3, 5, 7, 9)
                        bandMap.forEachIndexed { i, idx10 ->
                            val gain = activeBands.getOrElse(idx10) { 0f }
                            EqBandSliderRow(
                                label = "${EqPreset.FREQ_LABELS_5[i]} Hz",
                                gainDb = gain,
                                accent = eqAccent,
                                onGainChange = { g ->
                                    viewModel.updateEqBand(useSoundbarBus, idx10, g)
                                    viewModel.updateEqBand(useSoundbarBus, (idx10 - 1).coerceAtLeast(0), g * 0.7f)
                                }
                            )
                        }
                    } else {
                        for (i in 0 until 10) {
                            val gain = activeBands.getOrElse(i) { 0f }
                            EqBandSliderRow(
                                label = "${EqPreset.FREQ_LABELS_10[i]} Hz",
                                gainDb = gain,
                                accent = eqAccent,
                                onGainChange = { g -> viewModel.updateEqBand(useSoundbarBus, i, g) }
                            )
                        }
                    }
                }
            }
        }

        // 3. Smart "Sweet Fades", ReplayGain & Binaural IEM Crossfeed
        item(key = "playback_modes") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, StudioHairlineBorder),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Sweet Fades, Gapless & IEM Spatial", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Smart \"Sweet Fades\"", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Outro silence-aware smooth crossfades • Auto-gapless for Albums",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.sweetFadesEnabled,
                            onCheckedChange = { viewModel.setSweetFadesEnabled(it) },
                            modifier = Modifier.testTag("switch_sweet_fades")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Gapless Playback", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = cfg.gaplessEnabled,
                            onCheckedChange = { on -> viewModel.controller.updateAudioConfig { it.copy(gaplessEnabled = on) } }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("12-Second Smart Automix", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Equal-power 12s outro blend into next queued track",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = cfg.smartAutomix12s,
                            onCheckedChange = { viewModel.setSmartAutomix12s(it) },
                            modifier = Modifier.testTag("switch_smart_automix")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Binaural IEM Crossfeed", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Natural out-of-head speaker soundstage for wired IEMs & headphones",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = cfg.binauralCrossfeedEnabled,
                            onCheckedChange = { viewModel.setBinauralCrossfeed(it) },
                            modifier = Modifier.testTag("switch_binaural_crossfeed")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ReplayGain Loudness Normalization", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = cfg.replayGainEnabled,
                            onCheckedChange = { on -> viewModel.controller.updateAudioConfig { it.copy(replayGainEnabled = on) } }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Crossfade Duration", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (cfg.crossfadeSeconds == 0) "Off" else "${cfg.crossfadeSeconds}s",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily)
                        )
                    }
                    Slider(
                        value = cfg.crossfadeSeconds.toFloat(),
                        onValueChange = { s -> viewModel.controller.updateAudioConfig { it.copy(crossfadeSeconds = s.toInt()) } },
                        valueRange = 0f..12f,
                        steps = 11,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }
        }

        // 4. Independent Speed & Pitch DSP + 1-Tap "Slowed + Reverb"
        item(key = "speed_pitch_dsp") {
            val isSlowedActive = cfg.playbackSpeed < 0.92f && cfg.pitchSemitones < -1.0f
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, StudioHairlineBorder),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Speed, contentDescription = null, tint = AmberSoundbar)
                            Text("Independent Speed & Pitch DSP", style = MaterialTheme.typography.titleMedium)
                        }
                        FilledTonalButton(
                            onClick = { viewModel.applySlowedReverbOneTap() },
                            modifier = Modifier.testTag("btn_slowed_reverb_sync")
                        ) {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isSlowedActive) "Reset 1.0x" else "Slowed + Reverb")
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Playback Tempo", style = MaterialTheme.typography.bodySmall)
                        Text(
                            String.format(Locale.US, "%.2fx", cfg.playbackSpeed),
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    MicroTickStudioSlider(
                        value = cfg.playbackSpeed,
                        onValueChange = { viewModel.setPlaybackSpeed(it) },
                        valueRange = 0.5f..2.0f,
                        accentColor = MaterialTheme.colorScheme.primary,
                        tickCount = 17,
                        hapticStep = 0.05f
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Pitch Shift (Independent)", style = MaterialTheme.typography.bodySmall)
                        Text(
                            String.format(Locale.US, "%+.1f st", cfg.pitchSemitones),
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontFeatureSettings = "tnum"),
                            color = AmberSoundbar
                        )
                    }
                    MicroTickStudioSlider(
                        value = cfg.pitchSemitones,
                        onValueChange = { viewModel.setPitchSemitones(it) },
                        valueRange = -6f..6f,
                        accentColor = AmberSoundbar,
                        tickCount = 13,
                        hapticStep = 0.5f
                    )
                }
            }
        }
    }

    // ---- AutoEq Headphone / IEM Search Sheet ----
    if (showAutoEqSheet) {
        val useSoundbarBus = dualEnabled && editingSoundbarBus
        ModalBottomSheet(
            onDismissRequest = { showAutoEqSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "AutoEq Database (${if (useSoundbarBus) "External / IEM" else "Master Output"})",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    "Curated Harman-target profiles built-in offline, plus live search across jaakkopasanen/AutoEq.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = autoEqQuery,
                        onValueChange = {
                            autoEqQuery = it
                            viewModel.searchAutoEq(it)
                        },
                        placeholder = { Text("Search Sony WH-1000XM5, Moondrop, Tangzu, Mivi…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (autoEqLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    }
                }
                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(autoEqResults, key = { it.id }) { profile ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, StudioHairlineBorder),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.applyAutoEqProfile(useSoundbarBus, profile)
                                    showAutoEqSheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(profile.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${profile.formFactor} • ${profile.source}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    "Apply",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (useSoundbarBus) AmberSoundbar else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }

    if (showMicRationale) {
        AlertDialog(
            onDismissRequest = { showMicRationale = false },
            icon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = CyanSpeaker) },
            title = { Text("1-Tap Acoustic Auto-Sync") },
            text = {
                Text("Ayora uses your microphone briefly (processed 100% locally) to hear two short dual-tone chirps from your Tablet Speaker and Bluetooth Soundbar and calculate the exact millisecond delay via FFT cross-correlation.")
            },
            confirmButton = {
                Button(onClick = {
                    showMicRationale = false
                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text("Allow & Measure") }
            },
            dismissButton = {
                TextButton(onClick = { showMicRationale = false }) { Text("Cancel") }
            }
        )
    }

    if (showSaveEqDialog) {
        val useSoundbarBus = dualEnabled && editingSoundbarBus
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveEqDialog = false },
            title = { Text("Save Custom EQ Preset") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Preset Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val bands = if (useSoundbarBus) cfg.soundbarEqBands else cfg.speakerEqBands
                    viewModel.saveCustomEqPreset(name, bands)
                    showSaveEqDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveEqDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun OutputChannelCard(
    title: String,
    subtitle: String,
    volume: Float,
    muted: Boolean,
    connected: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, if (connected) accent.copy(alpha = 0.28f) else StudioHairlineBorder),
        shape = RoundedCornerShape(22.dp),
        modifier = modifier.specularGlassTopEdge(22f)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(icon, contentDescription = null, tint = if (connected) accent else MaterialTheme.colorScheme.onSurfaceVariant)
                    Column {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (connected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                IconButton(onClick = onToggleMute) {
                    Icon(
                        if (muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                        contentDescription = "Mute $title",
                        tint = if (muted) CoralAccent else accent
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Gain (Soft-Limited)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "${(volume * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontFeatureSettings = "tnum"),
                    color = accent
                )
            }
            MicroTickStudioSlider(
                value = volume,
                onValueChange = onVolumeChange,
                valueRange = 0f..1.5f,
                accentColor = accent,
                tickCount = 17,
                hapticStep = 0.05f
            )
        }
    }
}

@Composable
private fun EqBandSliderRow(
    label: String,
    gainDb: Float,
    accent: androidx.compose.ui.graphics.Color,
    onGainChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
            modifier = Modifier.width(56.dp)
        )
        Slider(
            value = gainDb,
            onValueChange = onGainChange,
            valueRange = -12f..12f,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
            modifier = Modifier.weight(1f)
        )
        Text(
            "${if (gainDb >= 0) "+" else ""}${"%.1f".format(gainDb)} dB",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontFeatureSettings = "tnum"),
            modifier = Modifier.width(58.dp)
        )
    }
}
