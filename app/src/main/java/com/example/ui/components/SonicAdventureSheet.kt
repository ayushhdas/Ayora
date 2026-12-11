package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.TrackEntity
import com.example.ui.theme.AyoraCyan
import com.example.ui.theme.AyoraMagenta
import com.example.ui.theme.AyoraViolet
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StudioHairlineBorder
import com.example.ui.viewmodel.DualSyncViewModel

/**
 * Sonic Adventure (Mood-Bridge Builder):
 * Pick a Start Song and an End Song from your local library and Ayora builds an 8-12 track
 * smooth offline transition journey using BPM, acoustic energy, and genre/artist similarity.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SonicAdventureSheet(
    tracks: List<TrackEntity>,
    viewModel: DualSyncViewModel,
    onPlayBridge: (List<TrackEntity>, String?) -> Unit,
    onDismiss: () -> Unit
) {
    val pool = remember(tracks) { tracks.filter { !it.isBuiltIn }.ifEmpty { tracks } }
    var startTrack by remember(pool) { mutableStateOf(pool.firstOrNull()) }
    var endTrack by remember(pool) {
        mutableStateOf(pool.lastOrNull()?.takeIf { it.id != pool.firstOrNull()?.id } ?: pool.getOrNull(1))
    }
    var bridgeSize by remember { mutableIntStateOf(10) }
    var pickingSlot by remember { mutableStateOf<String?>(null) } // "START" or "END"
    var pickerQuery by remember { mutableStateOf("") }

    val bridge = remember(startTrack, endTrack, bridgeSize, pool) {
        val s = startTrack
        val e = endTrack
        if (s != null && e != null && s.id != e.id) {
            viewModel.generateSonicAdventure(s, e, bridgeSize)
        } else {
            emptyList()
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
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
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(AyoraCyan, AyoraViolet, AyoraMagenta))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text(
                            "Sonic Adventure",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            "Offline BPM & mood bridge between any two songs",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = {
                        if (pool.size >= 2) {
                            val shuffled = pool.shuffled()
                            startTrack = shuffled[0]
                            endTrack = shuffled[1]
                        }
                    },
                    modifier = Modifier.testTag("btn_sonic_adventure_random")
                ) {
                    Icon(Icons.Rounded.Casino, contentDescription = "Pick random pair", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close Sonic Adventure")
                }
            }

            // Start & End Endpoints
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EndpointTrackCard(
                    label = "START",
                    accent = AyoraCyan,
                    track = startTrack,
                    active = pickingSlot == "START",
                    onClick = {
                        pickingSlot = if (pickingSlot == "START") null else "START"
                        pickerQuery = ""
                    },
                    modifier = Modifier.weight(1f).testTag("btn_pick_adventure_start")
                )

                IconButton(
                    onClick = {
                        val tmp = startTrack
                        startTrack = endTrack
                        endTrack = tmp
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = "Swap start and end tracks")
                }

                EndpointTrackCard(
                    label = "DESTINATION",
                    accent = AyoraMagenta,
                    track = endTrack,
                    active = pickingSlot == "END",
                    onClick = {
                        pickingSlot = if (pickingSlot == "END") null else "END"
                        pickerQuery = ""
                    },
                    modifier = Modifier.weight(1f).testTag("btn_pick_adventure_end")
                )
            }

            // Song Picker Panel (when user tapped START or DESTINATION)
            if (pickingSlot != null) {
                val filtered = remember(pool, pickerQuery) {
                    val q = pickerQuery.trim().lowercase()
                    if (q.isEmpty()) pool.take(40)
                    else pool.filter {
                        it.title.lowercase().contains(q) ||
                            it.artist.lowercase().contains(q) ||
                            it.album.lowercase().contains(q)
                    }.take(40)
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = pickerQuery,
                            onValueChange = { pickerQuery = it },
                            placeholder = {
                                Text("Search ${if (pickingSlot == "START") "start" else "destination"} track…")
                            },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        LazyColumn(
                            modifier = Modifier.height(210.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            itemsIndexed(filtered, key = { _, t -> "pick_${t.id}" }) { _, tr ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            if (pickingSlot == "START") startTrack = tr else endTrack = tr
                                            pickingSlot = null
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    TrackArtworkImage(
                                        artModel = tr.customCoverUri ?: tr.coverUrl,
                                        contentDescription = tr.title,
                                        thumbnailMode = true,
                                        cacheKey = tr.id,
                                        track = tr,
                                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(tr.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${tr.artist}${if (tr.bpm > 0) " • ${tr.bpm} BPM" else ""}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Journey length selector (8, 10, 12 tracks)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Journey Length (${bridge.size} tracks)",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(8, 10, 12).forEach { count ->
                            FilterChip(
                                selected = bridgeSize == count,
                                onClick = { bridgeSize = count },
                                label = { Text("$count", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                if (bridge.size < 2) {
                    Text(
                        "Scan at least 2 local tracks and pick distinct Start & Destination songs to generate a Sonic Adventure bridge.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(bridge, key = { idx, t -> "bridge_${idx}_${t.id}" }) { idx, tr ->
                            val stepFraction = if (bridge.size <= 1) 0f else idx.toFloat() / (bridge.size - 1)
                            val dotColor = Color(
                                red = AyoraCyan.red + (AyoraMagenta.red - AyoraCyan.red) * stepFraction,
                                green = AyoraCyan.green + (AyoraMagenta.green - AyoraCyan.green) * stepFraction,
                                blue = AyoraCyan.blue + (AyoraMagenta.blue - AyoraCyan.blue) * stepFraction
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(dotColor.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        color = dotColor
                                    )
                                }
                                TrackArtworkImage(
                                    artModel = tr.customCoverUri ?: tr.coverUrl,
                                    contentDescription = tr.title,
                                    thumbnailMode = true,
                                    cacheKey = tr.id,
                                    track = tr,
                                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tr.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${tr.artist}${if (tr.bpm > 0) " • ${tr.bpm} BPM" else ""}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = formatDurationMs(tr.durationMs),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            enabled = bridge.isNotEmpty(),
                            onClick = {
                                val sName = startTrack?.title?.take(14).orEmpty()
                                val eName = endTrack?.title?.take(14).orEmpty()
                                onPlayBridge(bridge, "Adventure: $sName → $eName")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_sonic_adventure_save_play")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save & Play")
                        }
                        Button(
                            enabled = bridge.isNotEmpty(),
                            onClick = { onPlayBridge(bridge, null) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_sonic_adventure_play")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play Bridge")
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun EndpointTrackCard(
    label: String,
    accent: Color,
    track: TrackEntity?,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (active) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, if (active) accent else StudioHairlineBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (track != null) {
                TrackArtworkImage(
                    artModel = track.customCoverUri ?: track.coverUrl,
                    contentDescription = track.title,
                    thumbnailMode = true,
                    cacheKey = track.id,
                    track = track,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = accent
                )
                Text(
                    track?.title ?: "Pick song…",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    track?.artist ?: "Tap to choose",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
