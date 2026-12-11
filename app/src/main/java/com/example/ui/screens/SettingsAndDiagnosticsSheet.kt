package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.prefs.AppThemeMode
import com.example.data.prefs.UserPreferencesRepository
import com.example.ui.components.AccentColorPickerSection
import com.example.ui.components.AyoraWordmark
import com.example.ui.theme.AmberSoundbar
import com.example.ui.theme.CoralAccent
import com.example.ui.theme.CyanSpeaker
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.StudioHairlineBorder
import com.example.ui.viewmodel.DualSyncViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsAndDiagnosticsSheet(
    viewModel: DualSyncViewModel,
    onDismiss: () -> Unit
) {
    val prefs by viewModel.userPrefs.collectAsStateWithLifecycle()
    val diag by viewModel.diagnostics.collectAsStateWithLifecycle()
    val remote by viewModel.phoneRemoteStatus.collectAsStateWithLifecycle()
    val tracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val blacklistEntries by viewModel.blacklistEntries.collectAsStateWithLifecycle()
    val coverRefetchProgress by viewModel.coverRefetchProgress.collectAsStateWithLifecycle()

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.exportBackup(uri) }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importBackup(uri) }

    val importM3uLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importPlaylistM3u(uri) }

    val safFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) viewModel.addPinnedSafFolder(uri) }

    val allFolders = remember(tracks, prefs.excludedFolders, prefs.whitelistedFolders) {
        (UserPreferencesRepository.DEFAULT_EXCLUDED_FOLDERS +
            prefs.excludedFolders +
            prefs.whitelistedFolders +
            tracks.filter { !it.isBuiltIn }.map { it.folderPath })
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 0. About Ayora Brand Header
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AyoraWordmark(iconSize = 36.dp, showSubtitle = true)
                    Text(
                        "Flagship Local-First Hi-Res Audio Player • 32-Bit Float PCM",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 1. Visual Theme, Custom Accent & Screen-Edge Glow + Cover Gestures
            item {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                Text("Visual Theme & Custom Accent", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AppThemeMode.entries, key = { it.name }) { mode ->
                        FilterChip(
                            selected = prefs.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("theme_${mode.name.lowercase()}")
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                AccentColorPickerSection(
                    currentAccentHex = prefs.customAccentHex,
                    onSelectAccentHex = { viewModel.setCustomAccentHex(it) }
                )
                Spacer(Modifier.height(10.dp))
                SettingToggleRow(
                    title = "Audio-Reactive Screen-Edge Glow",
                    subtitle = "Subtle border aura pulsing in time with bass RMS",
                    checked = prefs.edgeGlowEnabled,
                    onCheckedChange = { viewModel.setEdgeGlowEnabled(it) },
                    tag = "switch_edge_glow"
                )
                Spacer(Modifier.height(6.dp))
                SettingToggleRow(
                    title = "Swipe Album Cover to Skip Track",
                    subtitle = "Swipe left/right on cover art in Now Playing for Next/Prev",
                    checked = prefs.coverSwipeSkipsTrack,
                    onCheckedChange = { viewModel.setCoverSwipeSkipsTrack(it) },
                    tag = "switch_cover_swipe"
                )
                Spacer(Modifier.height(6.dp))
                SettingToggleRow(
                    title = "Tap Album Cover to Toggle Synced Lyrics",
                    subtitle = "Quickly flip between cover art and live synced lyrics",
                    checked = prefs.coverTapTogglesLyrics,
                    onCheckedChange = { viewModel.setCoverTapTogglesLyrics(it) },
                    tag = "switch_cover_tap_lyrics"
                )
            }

            // 2. Audio Engine & Experimental Dual-Output Mode
            item {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                Text("Audio Engine & Playback", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(8.dp))

                Surface(
                    color = if (prefs.dualOutputModeEnabled) AmberSoundbar.copy(alpha = 0.12f)
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, if (prefs.dualOutputModeEnabled) AmberSoundbar.copy(alpha = 0.5f) else StudioHairlineBorder),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Dual-Output Mode (Experimental)", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Default OFF for rock-solid pure single-output 32-bit float PCM. Turn ON to unlock simultaneous Tablet Speaker + Bluetooth Soundbar delay sync.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.dualOutputModeEnabled,
                            onCheckedChange = { viewModel.setDualOutputModeEnabled(it) },
                            modifier = Modifier.testTag("switch_dual_output_experimental")
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                SettingToggleRow(
                    title = "Smart \"Sweet Fades\"",
                    subtitle = "Outro silence-aware crossfade • Automatically stays gapless during full Albums",
                    checked = prefs.sweetFadesEnabled,
                    onCheckedChange = { viewModel.setSweetFadesEnabled(it) },
                    tag = "switch_settings_sweet_fades"
                )
                Spacer(Modifier.height(6.dp))
                SettingToggleRow(
                    title = "Continuous Folder Play",
                    subtitle = "Automatically flows into the next folder alphabetically when a folder ends",
                    checked = prefs.continuousFolderPlay,
                    onCheckedChange = { viewModel.setContinuousFolderPlay(it) },
                    tag = "switch_continuous_folder_play"
                )
                Spacer(Modifier.height(6.dp))
                SettingToggleRow(
                    title = "Context-Aware Album Gapless",
                    subtitle = "Disables crossfade on full Album queues so live/gapless albums never clip",
                    checked = prefs.contextAwareCrossfade,
                    onCheckedChange = { viewModel.setContextAwareCrossfade(it) }
                )
                Spacer(Modifier.height(6.dp))
                SettingToggleRow(
                    title = "No Auto-Play on Bluetooth Connect",
                    subtitle = "Blocks unwanted automatic resume when Bluetooth audio devices reconnect",
                    checked = prefs.noAutoPlayOnBluetooth,
                    onCheckedChange = { viewModel.setNoAutoPlayOnBluetooth(it) }
                )
                Spacer(Modifier.height(6.dp))
                SettingToggleRow(
                    title = "Don't Count in Listening History",
                    subtitle = "Incognito / Sleep mode — skips Wrapped analytics & play counts",
                    checked = prefs.incognitoHistoryOff,
                    onCheckedChange = { viewModel.setIncognitoHistoryOff(it) },
                    tag = "switch_incognito_history"
                )
            }

            // 3. Library Hygiene (Min Duration Filter, Folder Whitelist & Blacklist, Cover Tools)
            item {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                Text("Library Hygiene & Folders", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(8.dp))

                Text("Minimum Track Duration Filter (hides ringtones & voice notes):", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(0, 15, 30, 60, 90), key = { it }) { sec ->
                        FilterChip(
                            selected = prefs.minTrackDurationSec == sec,
                            onClick = { viewModel.setMinTrackDurationSec(sec) },
                            label = {
                                Text(
                                    if (sec == 0) "Off (0s)" else if (sec == 30) "30s (Default)" else "${sec}s",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier.testTag("min_duration_$sec")
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                SettingToggleRow(
                    title = "Prefer Official Square Cover Art",
                    subtitle = "Upgrades low-res/16:9 covers with verified 1000×1000 square covers",
                    checked = prefs.preferOfficialSquareCovers,
                    onCheckedChange = { viewModel.setPreferOfficialCovers(it) }
                )
                Spacer(Modifier.height(6.dp))
                SettingToggleRow(
                    title = "Show Raw Filenames in Library",
                    subtitle = "Off = Smart cleaned titles • On = Original audio filenames",
                    checked = prefs.showRawFilenames,
                    onCheckedChange = { viewModel.setShowRawFilenames(it) },
                    tag = "switch_show_raw_filenames"
                )

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { viewModel.rescanLibrary() }) { Text("Rescan Library") }
                    OutlinedButton(onClick = { safFolderLauncher.launch(null) }) { Text("Pin SAF Folder") }
                }

                Spacer(Modifier.height(8.dp))
                FilledTonalButton(
                    enabled = coverRefetchProgress == null,
                    onClick = { viewModel.fixAllWrongCoversAndClearCache() },
                    modifier = Modifier.fillMaxWidth().testTag("btn_refetch_clean_covers")
                ) {
                    if (coverRefetchProgress != null) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(coverRefetchProgress ?: "Refreshing…")
                    } else {
                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Fix All Wrong Covers & Clear Cover Cache")
                    }
                }

                if (allFolders.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Folder Whitelist (${if (prefs.whitelistedFolders.isEmpty()) "All Allowed" else "${prefs.whitelistedFolders.size} only"}):",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (prefs.whitelistedFolders.isNotEmpty()) {
                            OutlinedButton(onClick = { viewModel.clearWhitelistedFolders() }) {
                                Text("Allow All", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(allFolders, key = { "wl_$it" }) { folder ->
                            val allowed = folder in prefs.whitelistedFolders
                            FilterChip(
                                selected = allowed,
                                onClick = { viewModel.toggleWhitelistedFolder(folder) },
                                label = { Text(if (allowed) "Only: $folder" else folder, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Folder Blacklist (tap to exclude WhatsApp, Recordings, Audiobooks, etc.):",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(allFolders, key = { "bl_$it" }) { folder ->
                            val excluded = folder in prefs.excludedFolders
                            FilterChip(
                                selected = excluded,
                                onClick = { viewModel.toggleExcludedFolder(folder) },
                                label = { Text(if (excluded) "Hidden: $folder" else folder, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }

            // 4. Hard Blacklist Manager
            item {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                Text("Hard Blacklist (${blacklistEntries.size})", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Blacklisted songs and artists are permanently excluded from Smart Mixes, Quick Picks & Shuffle.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (blacklistEntries.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(blacklistEntries, key = { it.entryKey }) { entry ->
                            InputChip(
                                selected = true,
                                onClick = { viewModel.removeBlacklistEntry(entry.entryKey) },
                                label = {
                                    Text(
                                        "${if (entry.type == "ARTIST") "Artist" else "Track"}: ${entry.label}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Remove from blacklist",
                                        tint = CoralAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                        }
                    }
                }
            }

            // 5. 1-Tap Backup & Restore (.json) + M3U8 Playlists
            item {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                Text("1-Tap Backup & Restore + .m3u Playlists", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Text(
                    "Exports Playlists, Named Queues, Per-Track Audio Memory, Custom EQ Presets, Wrapped History, Bookmarks & Theme Settings into one portable .json file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { exportBackupLauncher.launch("ayora_backup.json") },
                        modifier = Modifier.testTag("btn_export_backup")
                    ) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Export .json")
                    }
                    OutlinedButton(
                        onClick = { importBackupLauncher.launch(arrayOf("application/json", "application/zip", "*/*")) },
                        modifier = Modifier.testTag("btn_import_backup")
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Restore")
                    }
                    FilledTonalButton(
                        onClick = { importM3uLauncher.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "text/plain", "*/*")) },
                        modifier = Modifier.testTag("btn_import_m3u_settings")
                    ) {
                        Text("Import .m3u")
                    }
                }
            }

            // 6. Phone QR Web Remote Quick Toggle
            item {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Phone QR Web Remote", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (remote.running) "Live at ${remote.url}" else "Local Wi-Fi controller on port 8787",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (remote.running) EmeraldOk else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = remote.running, onCheckedChange = { viewModel.togglePhoneRemote() })
                }
            }

            // 7. Live PCM Audio Engine Diagnostics
            item {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                Text("Live Audio Engine Diagnostics", style = MaterialTheme.typography.titleMedium)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, StudioHairlineBorder),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Engine Mode: ${if (prefs.dualOutputModeEnabled) "Dual-Output (Experimental)" else "Pure Single-Output 32-Bit Float PCM"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (prefs.dualOutputModeEnabled) AmberSoundbar else EmeraldOk
                        )
                        Text("Primary Routed: ${diag.speakerActualInfo} (id=${diag.speakerRoutedDeviceId})", style = MaterialTheme.typography.labelSmall, color = CyanSpeaker)
                        if (prefs.dualOutputModeEnabled) {
                            Text("Secondary Routed: ${diag.externalActualInfo} (id=${diag.externalRoutedDeviceId})", style = MaterialTheme.typography.labelSmall, color = AmberSoundbar)
                            Text("Delay Ring: ${diag.appliedDelayMs} ms • Drift Trim: ${"%.2f".format(diag.measuredDriftMs)} ms", style = MaterialTheme.typography.labelSmall)
                        }
                        Text("Sample Rate: ${diag.sourceSampleRateHz} Hz -> ${diag.outputSampleRateHz} Hz (ratio ${"%.4f".format(diag.resamplerRatio)})", style = MaterialTheme.typography.labelSmall)
                        Text("Underruns: Primary=${diag.speakerUnderruns}${if (prefs.dualOutputModeEnabled) " • External=${diag.externalUnderruns}" else ""}", style = MaterialTheme.typography.labelSmall)
                        Text("Soft-Limiter Reduction: ${"%.2f".format(diag.peakLimiterGainDb)} dB", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (tag != null) Modifier.testTag(tag) else Modifier
        )
    }
}
