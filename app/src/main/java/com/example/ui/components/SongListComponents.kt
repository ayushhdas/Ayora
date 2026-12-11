package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.PlaylistEntity
import com.example.data.db.TrackEntity
import com.example.data.library.HomeMixEngine
import com.example.data.library.SongSortMode
import com.example.ui.theme.AmberSoundbar
import com.example.ui.theme.CoralAccent
import com.example.ui.theme.CyanSpeaker
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.MonoFontFamily

/**
 * Polished Ayora song row with 1-tap Multi-Select mode, per-track embedded/folder
 * artwork resolution, Vibe tag badges, stacked Play Next, and Tag/Cover Editor access.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CleanSongRow(
    track: TrackEntity,
    isActive: Boolean,
    onClick: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onEditInfo: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    showRawFilenames: Boolean = false,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onDeleteFromDevice: (() -> Unit)? = null,
    onBlacklistTrack: (() -> Unit)? = null,
    onBlacklistArtist: (() -> Unit)? = null,
    onTagVibe: (() -> Unit)? = null
) {
    var menuExpanded by remember(track.id) { mutableStateOf(false) }
    val displayTitle = if (showRawFilenames && !track.rawFileName.isNullOrBlank()) {
        track.rawFileName
    } else {
        track.title
    }
    val vibeList = remember(track.vibeTagsCsv) {
        track.vibeTagsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
    }

    Surface(
        color = when {
            selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
            isActive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.34f)
            else -> Color.Transparent
        },
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (selectionMode) onToggleSelect() else onClick() },
                onLongClick = { onLongClick?.invoke() }
            )
            .testTag("song_item_${track.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Icon(
                    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (selected) "Selected" else "Not selected",
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(24.dp)
                )
            }

            TrackArtworkImage(
                artModel = track.customCoverUri ?: track.coverUrl,
                contentDescription = track.title,
                thumbnailMode = true,
                cacheKey = track.id,
                track = track,
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(10.dp))
            )

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isActive) {
                        Icon(
                            Icons.Rounded.GraphicEq,
                            contentDescription = "Now playing",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (track.album.isNotBlank()) "${track.artist} • ${track.album}" else track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (vibeList.isNotEmpty()) {
                        Text(
                            text = "#${vibeList.first()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberSoundbar,
                            maxLines = 1
                        )
                    }
                }
            }

            if (track.isFavorite) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.Rounded.Favorite,
                    contentDescription = "Favorite",
                    tint = CoralAccent,
                    modifier = Modifier.size(15.dp)
                )
            }

            Spacer(Modifier.width(10.dp))

            Text(
                text = formatDurationMs(track.durationMs),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!selectionMode) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("song_more_${track.id}")
                    ) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "Track options for ${track.title}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Play Next (Stacked)") },
                            leadingIcon = { Icon(Icons.Rounded.PlaylistPlay, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onPlayNext()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Add to Queue") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onAddToQueue()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Add to Playlists") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onAddToPlaylist()
                            }
                        )
                        if (onTagVibe != null) {
                            DropdownMenuItem(
                                text = { Text("Vibe Tags (#Late Night, #Gym…)") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Label, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onTagVibe()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Edit Tags & Cover Art") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEditInfo()
                            }
                        )
                        if (onBlacklistTrack != null) {
                            DropdownMenuItem(
                                text = { Text("Blacklist Song (Hide from Mixes)") },
                                leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onBlacklistTrack()
                                }
                            )
                        }
                        if (onBlacklistArtist != null) {
                            DropdownMenuItem(
                                text = { Text("Blacklist Artist") },
                                leadingIcon = { Icon(Icons.Rounded.PersonOff, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onBlacklistArtist()
                                }
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Remove from Library") },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                        if (onDeleteFromDevice != null && !track.isBuiltIn) {
                            DropdownMenuItem(
                                text = { Text("Delete from Device", color = CoralAccent) },
                                leadingIcon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = CoralAccent) },
                                onClick = {
                                    menuExpanded = false
                                    onDeleteFromDevice()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * High-speed 144 Hz songs list with right-edge draggable fast-scroll scrubber,
 * stable item keys, contentType, multi-select support, and external listState for "Jump to Current Song".
 */
@Composable
fun SongsFastScrollList(
    tracks: List<TrackEntity>,
    sortMode: SongSortMode,
    currentTrackId: String?,
    onPlay: (Int) -> Unit,
    onPlayNext: (TrackEntity) -> Unit,
    onAddToQueue: (TrackEntity) -> Unit,
    onAddToPlaylist: (TrackEntity) -> Unit,
    onEdit: (TrackEntity) -> Unit,
    onDelete: (TrackEntity) -> Unit,
    modifier: Modifier = Modifier,
    showRawFilenames: Boolean = false,
    listState: LazyListState = rememberLazyListState(),
    selectionMode: Boolean = false,
    selectedIds: Set<String> = emptySet(),
    onToggleSelect: (String) -> Unit = {},
    onEnterSelection: (String) -> Unit = {},
    onDeleteFromDevice: ((TrackEntity) -> Unit)? = null,
    onBlacklistTrack: ((TrackEntity) -> Unit)? = null,
    onBlacklistArtist: ((String) -> Unit)? = null,
    onTagVibe: ((TrackEntity) -> Unit)? = null
) {
    if (tracks.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                "No matching tracks",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val nowMs = remember(tracks.size, sortMode) { System.currentTimeMillis() }

    FastScrollLazyColumn(
        itemCount = tracks.size,
        sectionLabelForIndex = { idx ->
            val track = tracks.getOrNull(idx)
            if (track != null) HomeMixEngine.fastScrollBubbleLabel(track, sortMode, nowMs) else "#"
        },
        listState = listState,
        contentPadding = PaddingValues(bottom = 148.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
    ) {
        itemsIndexed(
            items = tracks,
            key = { _, item -> item.id },
            contentType = { _, _ -> "song_row" }
        ) { index, track ->
            Column {
                CleanSongRow(
                    track = track,
                    isActive = track.id == currentTrackId,
                    showRawFilenames = showRawFilenames,
                    selectionMode = selectionMode,
                    selected = track.id in selectedIds,
                    onClick = { onPlay(index) },
                    onToggleSelect = { onToggleSelect(track.id) },
                    onLongClick = { onEnterSelection(track.id) },
                    onPlayNext = { onPlayNext(track) },
                    onAddToQueue = { onAddToQueue(track) },
                    onAddToPlaylist = { onAddToPlaylist(track) },
                    onEditInfo = { onEdit(track) },
                    onDelete = { onDelete(track) },
                    onDeleteFromDevice = onDeleteFromDevice?.let { cb -> { cb(track) } },
                    onBlacklistTrack = onBlacklistTrack?.let { cb -> { cb(track) } },
                    onBlacklistArtist = onBlacklistArtist?.let { cb -> { cb(track.artist) } },
                    onTagVibe = onTagVibe?.let { cb -> { cb(track) } }
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                    modifier = Modifier.padding(start = 76.dp, end = 12.dp)
                )
            }
        }
    }
}

/**
 * Multi-playlist dialog showing which playlists already contain the track(s),
 * allowing checking multiple playlists at once or creating a new playlist.
 */
@Composable
fun AddToPlaylistDialog(
    tracks: List<TrackEntity>,
    playlists: List<PlaylistEntity>,
    existingPlaylistIds: Set<Long>,
    onApplyPlaylists: (Set<Long>) -> Unit,
    onCreateAndAdd: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedIds by remember(tracks, existingPlaylistIds) { mutableStateOf(existingPlaylistIds) }
    var newPlaylistName by remember { mutableStateOf("") }
    val singleTitle = if (tracks.size == 1) tracks.first().title else "${tracks.size} selected songs"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to Playlists") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = singleTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (playlists.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.height(190.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(playlists, key = { it.id }) { pl ->
                            val isChecked = pl.id in selectedIds
                            val alreadyIn = pl.id in existingPlaylistIds
                            Surface(
                                color = if (isChecked) CyanSpeaker.copy(alpha = 0.14f)
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedIds = if (isChecked) selectedIds - pl.id else selectedIds + pl.id
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            selectedIds = if (checked) selectedIds + pl.id else selectedIds - pl.id
                                        }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pl.name, style = MaterialTheme.typography.titleSmall)
                                        if (alreadyIn) {
                                            Text(
                                                "Already in playlist",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = EmeraldOk
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = { Text("New playlist") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = newPlaylistName.isNotBlank(),
                        onClick = {
                            onCreateAndAdd(newPlaylistName)
                            newPlaylistName = ""
                        }
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Create playlist", modifier = Modifier.size(18.dp))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onApplyPlaylists(selectedIds)
                    onDismiss()
                },
                modifier = Modifier.testTag("btn_apply_playlists")
            ) {
                Text("Save (${selectedIds.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
