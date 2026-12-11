package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.PlaybackContextType
import com.example.data.cleaner.MetadataCleaner
import com.example.data.db.TrackEntity
import com.example.data.library.HomeMixEngine
import com.example.data.library.SongQuickFilter
import com.example.data.library.SongSortMode
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.SongsFastScrollList
import com.example.ui.components.SwipeCleanDeckSheet
import com.example.ui.components.TrackArtworkImage
import com.example.ui.components.TrackTagEditorSheet
import com.example.ui.theme.AmberSoundbar
import com.example.ui.theme.CoralAccent
import com.example.ui.theme.CyanSpeaker
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StudioHairlineBorder
import com.example.ui.viewmodel.AlbumSortMode
import com.example.ui.viewmodel.ArtistSortMode
import com.example.ui.viewmodel.DualSyncViewModel
import com.example.ui.viewmodel.LibrarySubTab
import com.example.ui.viewmodel.NavTab
import kotlinx.coroutines.launch
import java.util.Locale

private val DEFAULT_VIBE_TAGS = listOf("Late Night", "Bass Test", "Gym", "Drive")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: DualSyncViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiScope = rememberCoroutineScope()
    val tracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val favorites by viewModel.favoriteTracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val savedQueues by viewModel.savedQueues.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val playlistTrackMap by viewModel.selectedPlaylistTrackIds.collectAsStateWithLifecycle()
    val playlistCrossRefs by viewModel.playlistCrossRefs.collectAsStateWithLifecycle()
    val prefs by viewModel.userPrefs.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val lyricsMatchIds by viewModel.lyricsSearchTrackIds.collectAsStateWithLifecycle()
    val needsCleanupIds by viewModel.needsCleanupIds.collectAsStateWithLifecycle()
    val subTab by viewModel.librarySubTab.collectAsStateWithLifecycle()
    val songSort by viewModel.songSortMode.collectAsStateWithLifecycle()
    val songQuickFilter by viewModel.songQuickFilter.collectAsStateWithLifecycle()
    val activeVibeFilter by viewModel.activeVibeFilter.collectAsStateWithLifecycle()
    val coverRefetchProgress by viewModel.coverRefetchProgress.collectAsStateWithLifecycle()
    val currentTrackId = playbackState.currentTrack?.id

    val songsListState = rememberLazyListState()
    val drillDownListState = rememberLazyListState()
    val favoritesListState = rememberLazyListState()

    var query by remember { mutableStateOf("") }
    var playlistSearchQuery by remember { mutableStateOf("") }
    var albumSort by remember { mutableStateOf(AlbumSortMode.MOST_TRACKS) }
    var artistSort by remember { mutableStateOf(ArtistSortMode.SONG_COUNT) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showCleanSheet by remember { mutableStateOf(false) }
    var showSwipeCleanDeck by remember { mutableStateOf(false) }
    var editingTrack by remember { mutableStateOf<TrackEntity?>(null) }
    var vibeTagTargetTrack by remember { mutableStateOf<TrackEntity?>(null) }
    var playlistTargetTracks by remember { mutableStateOf<List<TrackEntity>?>(null) }
    var deletingLibraryTrack by remember { mutableStateOf<TrackEntity?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showNewQueueDialog by remember { mutableStateOf(false) }
    var newQueueName by remember { mutableStateOf("") }
    var exportingM3uPlaylistId by remember { mutableStateOf<Long?>(null) }

    // Drill-down state (Album / Artist / Folder / Playlist / Smart / Producer)
    var selectedFilterLabel by remember { mutableStateOf<String?>(null) }
    var selectedFilterTracks by remember { mutableStateOf<List<TrackEntity>?>(null) }
    var selectedPlaylistId by remember { mutableStateOf<Long?>(null) }
    var selectedFolderPath by remember { mutableStateOf<String?>(null) }
    var selectedIsArtistDiscography by remember { mutableStateOf(false) }
    var selectedContextType by remember { mutableStateOf(PlaybackContextType.SONGS) }

    // 1-tap Multi-Select Mode state
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Real permanent storage deletion state (MediaStore.createDeleteRequest + SAF DocumentsContract)
    var pendingMediaStoreDeleteTracks by remember { mutableStateOf<List<TrackEntity>>(emptyList()) }
    var pendingSafDeleteTracks by remember { mutableStateOf<List<TrackEntity>>(emptyList()) }
    var confirmSafOnlyDeleteTracks by remember { mutableStateOf<List<TrackEntity>?>(null) }

    val m3uImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importPlaylistM3u(uri)
    }

    val m3uExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-mpegurl")
    ) { uri ->
        val plId = exportingM3uPlaylistId
        exportingM3uPlaylistId = null
        if (uri != null && plId != null) {
            viewModel.exportPlaylistM3u(plId, uri)
        }
    }

    val deleteRequestLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val safSucceeded = pendingSafDeleteTracks.filter { tr ->
                runCatching {
                    DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(tr.contentUri))
                }.getOrDefault(false)
            }
            val deleted = pendingMediaStoreDeleteTracks + safSucceeded
            if (deleted.isNotEmpty()) {
                val deletedIdSet = deleted.map { it.id }.toHashSet()
                viewModel.finalizePermanentDelete(deleted)
                selectedFilterTracks = selectedFilterTracks?.filterNot { it.id in deletedIdSet }
                selectedIds = selectedIds - deletedIdSet
                if (selectedIds.isEmpty()) selectionMode = false
            }
        } else {
            viewModel.showMessage("Device deletion cancelled")
        }
        pendingMediaStoreDeleteTracks = emptyList()
        pendingSafDeleteTracks = emptyList()
    }

    fun requestPermanentDeleteFromDevice(targets: List<TrackEntity>) {
        val deletable = targets.filter { !it.isBuiltIn }
        if (deletable.isEmpty()) {
            viewModel.showMessage("Built-in tracks cannot be deleted from device storage")
            return
        }
        val mediaStoreTracks = deletable.filter { it.contentUri.startsWith("content://media/") }
        val safTracks = deletable.filterNot { it.contentUri.startsWith("content://media/") }

        if (mediaStoreTracks.isNotEmpty()) {
            runCatching {
                val uris = mediaStoreTracks.map { Uri.parse(it.contentUri) }
                val pendingIntent = MediaStore.createDeleteRequest(context.contentResolver, uris)
                pendingMediaStoreDeleteTracks = mediaStoreTracks
                pendingSafDeleteTracks = safTracks
                deleteRequestLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
            }.onFailure { err ->
                viewModel.showMessage("Could not open system delete prompt: ${err.localizedMessage}")
            }
        } else if (safTracks.isNotEmpty()) {
            confirmSafOnlyDeleteTracks = safTracks
        }
    }

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var hasAudioPerm by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED)
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasAudioPerm = granted
        if (granted) viewModel.rescanLibrary()
    }

    val safFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.addPinnedSafFolder(uri)
    }

    LaunchedEffect(Unit) {
        viewModel.refreshPlaylistTrackMap()
    }

    LaunchedEffect(query) {
        viewModel.searchLyricsText(query)
    }

    val trackById = remember(tracks) { tracks.associateBy { it.id } }
    val totalLibraryHours = remember(tracks) {
        val ms = tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
        ms / 3_600_000.0
    }

    val liveDrillDownTracks: List<TrackEntity>? = remember(selectedPlaylistId, selectedFilterTracks, playlistTrackMap, trackById) {
        val plId = selectedPlaylistId
        if (plId != null) {
            playlistTrackMap[plId].orEmpty().mapNotNull { trackById[it] }
        } else {
            selectedFilterTracks?.mapNotNull { trackById[it.id] ?: it }
        }
    }

    val queryFilteredTracks = remember(tracks, query, lyricsMatchIds) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) tracks
        else tracks.filter { t ->
            t.title.lowercase().contains(q) ||
                t.artist.lowercase().contains(q) ||
                t.album.lowercase().contains(q) ||
                t.folderPath.lowercase().contains(q) ||
                (t.producerCredits?.lowercase()?.contains(q) == true) ||
                t.vibeTagsCsv.lowercase().contains(q) ||
                t.id in lyricsMatchIds
        }
    }

    val sortedFilteredSongs = remember(tracks, query, lyricsMatchIds, songQuickFilter, activeVibeFilter, needsCleanupIds, songSort) {
        val base = HomeMixEngine.filterAndSortSongs(
            tracks = tracks,
            query = query,
            lyricsMatchIds = lyricsMatchIds,
            quickFilter = songQuickFilter,
            needsCleanupIds = needsCleanupIds,
            sortMode = songSort
        )
        val vibe = activeVibeFilter
        if (vibe.isNullOrBlank()) base
        else base.filter { tr ->
            tr.vibeTagsCsv.split(",").any { it.trim().equals(vibe, ignoreCase = true) }
        }
    }

    val activeSelectableTracks: List<TrackEntity> = when {
        liveDrillDownTracks != null -> liveDrillDownTracks
        subTab == LibrarySubTab.SONGS -> sortedFilteredSongs
        subTab == LibrarySubTab.FAVORITES -> favorites
        else -> emptyList()
    }

    fun enterSelectionWith(trackId: String) {
        selectionMode = true
        selectedIds = selectedIds + trackId
    }

    fun toggleSelection(trackId: String) {
        val next = if (trackId in selectedIds) selectedIds - trackId else selectedIds + trackId
        selectedIds = next
        if (next.isEmpty()) selectionMode = false
    }

    fun exitSelection() {
        selectionMode = false
        selectedIds = emptySet()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        // Library Runtime Header + Raw Filename Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = String.format(Locale.US, "%d local tracks • %.1f hours", tracks.size, totalLibraryHours),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("library_runtime_header")
            )
            FilterChip(
                selected = prefs.showRawFilenames,
                onClick = { viewModel.setShowRawFilenames(!prefs.showRawFilenames) },
                label = { Text(if (prefs.showRawFilenames) "Raw Files" else "Clean Titles", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("chip_toggle_raw_filenames")
            )
        }

        // Multiple Named Queues Switcher Strip (Main, Late Night IEM, Party Mix, + New)
        if (savedQueues.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                item(key = "queue_label") {
                    Icon(
                        Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = "Active queues",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                items(savedQueues, key = { it.id }) { q ->
                    val isCurrentQueue = playbackState.activeQueueId == q.id
                    FilterChip(
                        selected = isCurrentQueue,
                        onClick = { viewModel.switchQueue(q.id) },
                        label = {
                            Text(
                                q.name,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier.testTag("lib_queue_chip_${q.id}")
                    )
                }
                item(key = "queue_add") {
                    FilterChip(
                        selected = false,
                        onClick = {
                            newQueueName = ""
                            showNewQueueDialog = true
                        },
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        label = { Text("New Queue", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("lib_btn_new_queue")
                    )
                }
            }
        }

        // Header + Search + Select + Clean Library Action
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search songs, artists, albums, folders, producers, lyrics…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("library_search_input")
            )

            FilledTonalButton(
                onClick = {
                    if (selectionMode) exitSelection()
                    else selectionMode = true
                },
                shape = RoundedCornerShape(22.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag("btn_toggle_multiselect")
            ) {
                Icon(
                    if (selectionMode) Icons.Rounded.Close else Icons.Rounded.Checklist,
                    contentDescription = "Select multiple songs",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(if (selectionMode) "Done" else "Select")
            }

            FilledTonalButton(
                onClick = { showCleanSheet = true },
                shape = RoundedCornerShape(22.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag("btn_clean_library")
            ) {
                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (needsCleanupIds.isNotEmpty()) "Clean (${needsCleanupIds.size})" else "Clean")
            }

            IconButton(
                onClick = {
                    if (hasAudioPerm) viewModel.rescanLibrary()
                    else permLauncher.launch(audioPermission)
                },
                modifier = Modifier.testTag("btn_rescan_library")
            ) {
                if (isScanning) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Refresh, contentDescription = "Rescan library")
            }
        }

        // Scoped Audio Permission Card when not yet granted
        if (!hasAudioPerm) {
            Spacer(Modifier.height(10.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = CyanSpeaker)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Scan Local Device Music", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Grant audio access to index FLAC, WAV, Opus, M4A & MP3 files — or pin a SAF folder.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(onClick = { permLauncher.launch(audioPermission) }) { Text("Scan") }
                    OutlinedButton(onClick = { safFolderLauncher.launch(null) }) { Text("SAF") }
                }
            }
        }

        // Floating Multi-Select Batch Action Bar
        if (selectionMode) {
            Spacer(Modifier.height(8.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, CyanSpeaker.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("multiselect_action_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "${selectedIds.size} selected",
                        style = MaterialTheme.typography.titleSmall,
                        color = CyanSpeaker
                    )
                    TextButton(
                        onClick = {
                            if (selectedIds.size == activeSelectableTracks.size && activeSelectableTracks.isNotEmpty()) {
                                selectedIds = emptySet()
                            } else {
                                selectedIds = activeSelectableTracks.map { it.id }.toSet()
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (selectedIds.size == activeSelectableTracks.size && activeSelectableTracks.isNotEmpty()) "Clear" else "All"
                        )
                    }
                    Spacer(Modifier.weight(1f))

                    val openPlId = selectedPlaylistId
                    if (openPlId != null && selectedIds.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                viewModel.moveTracksInPlaylist(openPlId, selectedIds, toTop = true)
                                exitSelection()
                            },
                            modifier = Modifier.testTag("btn_playlist_move_top")
                        ) {
                            Icon(Icons.Rounded.VerticalAlignTop, contentDescription = "Move selected to top", tint = CyanSpeaker)
                        }
                        IconButton(
                            onClick = {
                                viewModel.moveTracksInPlaylist(openPlId, selectedIds, toTop = false)
                                exitSelection()
                            },
                            modifier = Modifier.testTag("btn_playlist_move_bottom")
                        ) {
                            Icon(Icons.Rounded.VerticalAlignBottom, contentDescription = "Move selected to bottom", tint = CyanSpeaker)
                        }
                    }

                    FilledTonalButton(
                        enabled = selectedIds.isNotEmpty(),
                        onClick = {
                            val chosen = selectedIds.mapNotNull { trackById[it] }
                            if (chosen.isNotEmpty()) playlistTargetTracks = chosen
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Playlists", style = MaterialTheme.typography.labelSmall)
                    }

                    Button(
                        enabled = selectedIds.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = CoralAccent),
                        onClick = {
                            val chosen = selectedIds.mapNotNull { trackById[it] }
                            requestPermanentDeleteFromDevice(chosen)
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("btn_batch_delete_device")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Delete from Device", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Library Sub-Tabs
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(LibrarySubTab.entries, key = { it.name }) { tab ->
                FilterChip(
                    selected = subTab == tab,
                    onClick = {
                        viewModel.selectLibrarySubTab(tab)
                        selectedFilterTracks = null
                        selectedFilterLabel = null
                        selectedPlaylistId = null
                        selectedFolderPath = null
                        selectedIsArtistDiscography = false
                        playlistSearchQuery = ""
                        exitSelection()
                    },
                    label = { Text(tab.label) },
                    modifier = Modifier.testTag("library_tab_${tab.name.lowercase()}")
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Drill-down Header (Album / Artist Discography / Folder / Playlist / Producer)
        if (liveDrillDownTracks != null && selectedFilterLabel != null) {
            val totalRuntimeMs = remember(liveDrillDownTracks) { liveDrillDownTracks.sumOf { it.durationMs } }
            val filteredDrillDownTracks = remember(liveDrillDownTracks, playlistSearchQuery) {
                val pq = playlistSearchQuery.trim().lowercase()
                if (pq.isEmpty()) liveDrillDownTracks
                else liveDrillDownTracks.filter {
                    it.title.lowercase().contains(pq) ||
                        it.artist.lowercase().contains(pq) ||
                        it.album.lowercase().contains(pq) ||
                        (it.producerCredits?.lowercase()?.contains(pq) == true)
                }
            }
            val discographyAlbums = remember(liveDrillDownTracks, selectedIsArtistDiscography) {
                if (!selectedIsArtistDiscography) emptyList()
                else liveDrillDownTracks
                    .groupBy { it.album.ifBlank { "Singles" } }
                    .entries
                    .sortedByDescending { (_, list) -> list.maxOfOrNull { it.year } ?: 0 }
                    .map { (alb, list) ->
                        val yr = list.maxOfOrNull { it.year }?.takeIf { it > 0 }
                        Triple(alb, yr, list)
                    }
            }
            val producerChips = remember(liveDrillDownTracks) {
                liveDrillDownTracks
                    .mapNotNull { it.producerCredits }
                    .flatMap { it.split(",", "&", "/") }
                    .map { it.trim() }
                    .filter { it.length >= 2 }
                    .distinct()
                    .take(10)
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        selectedFilterLabel!!,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        buildString {
                            append("${liveDrillDownTracks.size} tracks • ${formatTotalRuntime(totalRuntimeMs)}")
                            if (selectedFolderPath != null && prefs.continuousFolderPlay) {
                                append(" • Continuous Folder Play")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val curIdxInList = remember(filteredDrillDownTracks, currentTrackId) {
                        filteredDrillDownTracks.indexOfFirst { it.id == currentTrackId }
                    }
                    if (curIdxInList >= 0) {
                        IconButton(
                            onClick = { uiScope.launch { drillDownListState.animateScrollToItem(curIdxInList) } },
                            modifier = Modifier.testTag("btn_jump_current_drilldown")
                        ) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = "Jump to Current Song", tint = CyanSpeaker)
                        }
                    }

                    FilledTonalButton(onClick = {
                        val folder = selectedFolderPath
                        if (folder != null) {
                            viewModel.playFolderContinuous(folder, liveDrillDownTracks.firstOrNull()?.id)
                        } else {
                            viewModel.controller.playTrackList(liveDrillDownTracks, 0, selectedContextType)
                        }
                        viewModel.selectTab(NavTab.NOW_PLAYING)
                    }) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Text("Play All")
                    }
                    TextButton(onClick = {
                        selectedFilterTracks = null
                        selectedFilterLabel = null
                        selectedPlaylistId = null
                        selectedFolderPath = null
                        selectedIsArtistDiscography = false
                        playlistSearchQuery = ""
                        exitSelection()
                    }) {
                        Text("Back")
                    }
                }
            }

            if (discographyAlbums.size > 1) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    items(discographyAlbums, key = { it.first }) { (albName, yr, albList) ->
                        val lead = albList.firstOrNull { !it.customCoverUri.isNullOrBlank() || !it.coverUrl.isNullOrBlank() }
                            ?: albList.first()
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, StudioHairlineBorder),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.clickable {
                                selectedFilterLabel = albName
                                selectedFilterTracks = albList
                                selectedIsArtistDiscography = false
                                selectedFolderPath = null
                                selectedContextType = PlaybackContextType.ALBUM
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TrackArtworkImage(
                                    artModel = lead.customCoverUri ?: lead.coverUrl,
                                    contentDescription = albName,
                                    thumbnailMode = true,
                                    track = lead,
                                    modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp))
                                )
                                Column {
                                    Text(albName, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${yr ?: "Single"} • ${albList.size} tracks",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (producerChips.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    items(producerChips, key = { it }) { credit ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                val matching = tracks.filter {
                                    it.producerCredits?.contains(credit, ignoreCase = true) == true
                                }
                                if (matching.isNotEmpty()) {
                                    selectedFilterLabel = "Produced by $credit"
                                    selectedFilterTracks = matching
                                    selectedPlaylistId = null
                                    selectedFolderPath = null
                                    selectedIsArtistDiscography = false
                                    playlistSearchQuery = ""
                                }
                            },
                            label = { Text("Prod: $credit", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = playlistSearchQuery,
                onValueChange = { playlistSearchQuery = it },
                placeholder = { Text("Filter inside ${selectedFilterLabel!!} (keeps full list queued)…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = if (playlistSearchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { playlistSearchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear filter", modifier = Modifier.size(18.dp))
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .testTag("input_search_within_playlist")
            )

            SongsFastScrollList(
                tracks = filteredDrillDownTracks,
                sortMode = SongSortMode.TITLE_AZ,
                currentTrackId = currentTrackId,
                showRawFilenames = prefs.showRawFilenames,
                listState = drillDownListState,
                selectionMode = selectionMode,
                selectedIds = selectedIds,
                onToggleSelect = { toggleSelection(it) },
                onEnterSelection = { enterSelectionWith(it) },
                onPlay = { filteredIdx ->
                    val tapped = filteredDrillDownTracks.getOrNull(filteredIdx) ?: return@SongsFastScrollList
                    val folder = selectedFolderPath
                    if (folder != null) {
                        viewModel.playFolderContinuous(folder, tapped.id)
                    } else {
                        val realIdx = liveDrillDownTracks.indexOfFirst { it.id == tapped.id }.coerceAtLeast(0)
                        viewModel.controller.playTrackList(liveDrillDownTracks, realIdx, selectedContextType)
                    }
                    viewModel.selectTab(NavTab.NOW_PLAYING)
                },
                onPlayNext = { viewModel.playNextTrack(it) },
                onAddToQueue = { viewModel.addTrackToQueue(it) },
                onAddToPlaylist = { playlistTargetTracks = listOf(it) },
                onEdit = { editingTrack = it },
                onDelete = { deletingLibraryTrack = it },
                onDeleteFromDevice = { requestPermanentDeleteFromDevice(listOf(it)) },
                onBlacklistTrack = { viewModel.blacklistTrack(it) },
                onBlacklistArtist = { viewModel.blacklistArtist(it) },
                onTagVibe = { vibeTagTargetTrack = it },
                modifier = Modifier.weight(1f)
            )
        } else {
            when (subTab) {
                LibrarySubTab.SONGS -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box {
                            FilledTonalButton(
                                onClick = { showSortMenu = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("btn_song_sort_menu")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort songs", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(songSort.label, style = MaterialTheme.typography.labelMedium)
                            }

                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false }
                            ) {
                                SongSortMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(mode.label) },
                                        trailingIcon = if (songSort == mode) {
                                            { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                        } else null,
                                        onClick = {
                                            viewModel.setSongSortMode(mode)
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(SongQuickFilter.entries, key = { it.name }) { filter ->
                                val chipLabel = if (filter == SongQuickFilter.NEEDS_CLEANUP && needsCleanupIds.isNotEmpty()) {
                                    "${filter.label} (${needsCleanupIds.size})"
                                } else {
                                    filter.label
                                }
                                FilterChip(
                                    selected = songQuickFilter == filter,
                                    onClick = { viewModel.setSongQuickFilter(filter) },
                                    label = { Text(chipLabel, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                                )
                            }
                        }

                        val curSongIdx = remember(sortedFilteredSongs, currentTrackId) {
                            sortedFilteredSongs.indexOfFirst { it.id == currentTrackId }
                        }
                        if (curSongIdx >= 0) {
                            IconButton(
                                onClick = { uiScope.launch { songsListState.animateScrollToItem(curSongIdx) } },
                                modifier = Modifier.size(34.dp).testTag("btn_jump_current_songs")
                            ) {
                                Icon(Icons.Rounded.MyLocation, contentDescription = "Jump to Current Song", tint = CyanSpeaker, modifier = Modifier.size(19.dp))
                            }
                        }

                        Text(
                            text = "${sortedFilteredSongs.size}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(bottom = 6.dp)
                    ) {
                        items(DEFAULT_VIBE_TAGS, key = { it }) { tag ->
                            FilterChip(
                                selected = activeVibeFilter == tag,
                                onClick = { viewModel.setActiveVibeFilter(tag) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Label, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                label = { Text("#$tag", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("vibe_chip_${tag.lowercase().replace(" ", "_")}")
                            )
                        }
                    }

                    SongsFastScrollList(
                        tracks = sortedFilteredSongs,
                        sortMode = songSort,
                        currentTrackId = currentTrackId,
                        showRawFilenames = prefs.showRawFilenames,
                        listState = songsListState,
                        selectionMode = selectionMode,
                        selectedIds = selectedIds,
                        onToggleSelect = { toggleSelection(it) },
                        onEnterSelection = { enterSelectionWith(it) },
                        onPlay = { idx ->
                            viewModel.controller.playTrackList(sortedFilteredSongs, idx, PlaybackContextType.SONGS)
                            viewModel.selectTab(NavTab.NOW_PLAYING)
                        },
                        onPlayNext = { viewModel.playNextTrack(it) },
                        onAddToQueue = { viewModel.addTrackToQueue(it) },
                        onAddToPlaylist = { playlistTargetTracks = listOf(it) },
                        onEdit = { editingTrack = it },
                        onDelete = { deletingLibraryTrack = it },
                        onDeleteFromDevice = { requestPermanentDeleteFromDevice(listOf(it)) },
                        onBlacklistTrack = { viewModel.blacklistTrack(it) },
                        onBlacklistArtist = { viewModel.blacklistArtist(it) },
                        onTagVibe = { vibeTagTargetTrack = it },
                        modifier = Modifier.weight(1f)
                    )
                }
                LibrarySubTab.ALBUMS -> {
                    val albums = remember(queryFilteredTracks, albumSort, prefs.hideSingleTrackAlbums) {
                        queryFilteredTracks.groupBy { it.album.ifBlank { "Singles" } }
                            .entries
                            .filter { !prefs.hideSingleTrackAlbums || it.value.size > 1 }
                            .let { list ->
                                when (albumSort) {
                                    AlbumSortMode.MOST_TRACKS -> list.sortedByDescending { it.value.size }
                                    AlbumSortMode.A_Z -> list.sortedBy { it.key.lowercase() }
                                    AlbumSortMode.RECENTLY_ADDED -> list.sortedByDescending { e -> e.value.maxOf { it.dateAddedSec } }
                                }
                            }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AlbumSortMode.entries.forEach { mode ->
                            FilterChip(
                                selected = albumSort == mode,
                                onClick = { albumSort = mode },
                                label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        FilterChip(
                            selected = prefs.hideSingleTrackAlbums,
                            onClick = { viewModel.setHideSingles(!prefs.hideSingleTrackAlbums) },
                            label = { Text("Hide 1-Track", style = MaterialTheme.typography.labelSmall) }
                        )
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(164.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 148.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(albums, key = { it.key }, contentType = { "album_card" }) { (albumName, albumTracks) ->
                            val lead = albumTracks.firstOrNull { !it.customCoverUri.isNullOrBlank() || !it.coverUrl.isNullOrBlank() }
                                ?: albumTracks.first()
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                border = BorderStroke(1.dp, StudioHairlineBorder),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.clickable {
                                    selectedFilterLabel = albumName
                                    selectedFilterTracks = albumTracks
                                    selectedPlaylistId = null
                                    selectedFolderPath = null
                                    selectedIsArtistDiscography = false
                                    selectedContextType = PlaybackContextType.ALBUM
                                    playlistSearchQuery = ""
                                }
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    TrackArtworkImage(
                                        artModel = lead.customCoverUri ?: lead.coverUrl,
                                        contentDescription = albumName,
                                        thumbnailMode = true,
                                        track = lead,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(albumName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${lead.artist} • ${albumTracks.size} tracks",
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
                LibrarySubTab.ARTISTS -> {
                    val artists = remember(queryFilteredTracks, artistSort) {
                        val map = mutableMapOf<String, MutableList<TrackEntity>>()
                        queryFilteredTracks.forEach { t ->
                            MetadataCleaner.splitCollaborators(t.artist).forEach { a ->
                                map.getOrPut(a) { mutableListOf() }.add(t)
                            }
                        }
                        val entries = map.entries.toList()
                        when (artistSort) {
                            ArtistSortMode.SONG_COUNT -> entries.sortedByDescending { it.value.size }
                            ArtistSortMode.A_Z -> entries.sortedBy { it.key.lowercase() }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                        ArtistSortMode.entries.forEach { mode ->
                            FilterChip(
                                selected = artistSort == mode,
                                onClick = { artistSort = mode },
                                label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 148.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(artists, key = { it.key }, contentType = { "artist_row" }) { (artistName, artistTracks) ->
                            val photo = artistTracks.firstNotNullOfOrNull { it.artistPhotoUrl }
                            val albumCount = artistTracks.map { it.album.ifBlank { "Singles" } }.distinct().size
                            val leadTrack = artistTracks.firstOrNull()
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, StudioHairlineBorder),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedFilterLabel = artistName
                                        selectedFilterTracks = artistTracks.sortedByDescending { it.year }
                                        selectedPlaylistId = null
                                        selectedFolderPath = null
                                        selectedIsArtistDiscography = true
                                        selectedContextType = PlaybackContextType.SONGS
                                        playlistSearchQuery = ""
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (photo != null) {
                                        TrackArtworkImage(
                                            artModel = photo,
                                            contentDescription = artistName,
                                            thumbnailMode = true,
                                            modifier = Modifier.size(50.dp).clip(CircleShape)
                                        )
                                    } else if (leadTrack != null) {
                                        TrackArtworkImage(
                                            artModel = leadTrack.customCoverUri ?: leadTrack.coverUrl,
                                            contentDescription = artistName,
                                            thumbnailMode = true,
                                            track = leadTrack,
                                            modifier = Modifier.size(50.dp).clip(CircleShape)
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(50.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                artistName.take(2).uppercase(),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(artistName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${artistTracks.size} songs • $albumCount release(s)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                LibrarySubTab.FOLDERS -> {
                    val folders = remember(queryFilteredTracks) {
                        queryFilteredTracks.groupBy { it.folderPath }.entries.sortedBy { it.key.lowercase() }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = prefs.continuousFolderPlay,
                            onClick = { viewModel.setContinuousFolderPlay(!prefs.continuousFolderPlay) },
                            label = {
                                Text(
                                    if (prefs.continuousFolderPlay) "Continuous Folder Play ON" else "Continuous Folder Play OFF",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                        FilledTonalButton(onClick = { safFolderLauncher.launch(null) }) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pin SAF Folder")
                        }
                    }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 148.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(folders, key = { it.key }, contentType = { "folder_row" }) { (path, list) ->
                            val lead = list.firstOrNull()
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, StudioHairlineBorder),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    selectedFilterLabel = path
                                    selectedFilterTracks = list
                                    selectedPlaylistId = null
                                    selectedFolderPath = path
                                    selectedIsArtistDiscography = false
                                    selectedContextType = PlaybackContextType.ALBUM
                                    playlistSearchQuery = ""
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (lead != null) {
                                        TrackArtworkImage(
                                            artModel = lead.customCoverUri ?: lead.coverUrl,
                                            contentDescription = path,
                                            thumbnailMode = true,
                                            track = lead,
                                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp))
                                        )
                                    } else {
                                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = AmberSoundbar)
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(path, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${list.size} audio files • ${formatTotalRuntime(list.sumOf { it.durationMs })}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            viewModel.playFolderContinuous(path, list.firstOrNull()?.id)
                                            viewModel.selectTab(NavTab.NOW_PLAYING)
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play folder", modifier = Modifier.size(16.dp))
                                        Text("Play", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
                LibrarySubTab.PLAYLISTS -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Your Playlists (${playlists.size})", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    m3uImportLauncher.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "text/plain", "*/*"))
                                },
                                modifier = Modifier.testTag("btn_import_m3u_library")
                            ) {
                                Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Import .m3u")
                            }
                            FilledTonalButton(onClick = { showCreatePlaylistDialog = true }) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("New")
                            }
                        }
                    }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 148.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(playlists, key = { it.id }, contentType = { "playlist_row" }) { pl ->
                            val ids = playlistTrackMap[pl.id].orEmpty()
                            val plTracks = ids.mapNotNull { trackById[it] }
                            val totalMs = plTracks.sumOf { it.durationMs }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, StudioHairlineBorder),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    selectedFilterLabel = pl.name
                                    selectedFilterTracks = plTracks
                                    selectedPlaylistId = pl.id
                                    selectedFolderPath = null
                                    selectedIsArtistDiscography = false
                                    selectedContextType = PlaybackContextType.PLAYLIST
                                    playlistSearchQuery = ""
                                }
                            ) {
                                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pl.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "${plTracks.size} tracks • ${formatTotalRuntime(totalMs)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            exportingM3uPlaylistId = pl.id
                                            val safe = pl.name.replace(Regex("[^a-zA-Z0-9._-]+"), "_")
                                            m3uExportLauncher.launch("${safe.ifBlank { "ayora_playlist" }}.m3u8")
                                        }
                                    ) {
                                        Icon(Icons.Rounded.FileDownload, contentDescription = "Export .m3u8 playlist", tint = CyanSpeaker)
                                    }
                                    IconButton(onClick = { viewModel.deletePlaylist(pl.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete playlist")
                                    }
                                }
                            }
                        }
                    }
                }
                LibrarySubTab.FAVORITES -> {
                    SongsFastScrollList(
                        tracks = favorites,
                        sortMode = SongSortMode.TITLE_AZ,
                        currentTrackId = currentTrackId,
                        showRawFilenames = prefs.showRawFilenames,
                        listState = favoritesListState,
                        selectionMode = selectionMode,
                        selectedIds = selectedIds,
                        onToggleSelect = { toggleSelection(it) },
                        onEnterSelection = { enterSelectionWith(it) },
                        onPlay = { idx ->
                            viewModel.controller.playTrackList(favorites, idx, PlaybackContextType.PLAYLIST)
                            viewModel.selectTab(NavTab.NOW_PLAYING)
                        },
                        onPlayNext = { viewModel.playNextTrack(it) },
                        onAddToQueue = { viewModel.addTrackToQueue(it) },
                        onAddToPlaylist = { playlistTargetTracks = listOf(it) },
                        onEdit = { editingTrack = it },
                        onDelete = { deletingLibraryTrack = it },
                        onDeleteFromDevice = { requestPermanentDeleteFromDevice(listOf(it)) },
                        onBlacklistTrack = { viewModel.blacklistTrack(it) },
                        onBlacklistArtist = { viewModel.blacklistArtist(it) },
                        onTagVibe = { vibeTagTargetTrack = it },
                        modifier = Modifier.weight(1f)
                    )
                }
                LibrarySubTab.SMART -> {
                    val smartLists = remember(tracks) {
                        val newestAdded = tracks.maxOfOrNull { it.dateAddedSec } ?: 0L
                        val addedTogether = if (newestAdded > 0L) {
                            tracks.filter { kotlin.math.abs(it.dateAddedSec - newestAdded) <= 7L * 86_400L }
                        } else emptyList()
                        val topDecade = tracks
                            .filter { it.year in 1950..2030 }
                            .groupBy { (it.year / 10) * 10 }
                            .maxByOrNull { it.value.size }
                        buildList {
                            add("Unheard Gems (0 Plays)" to tracks.filter { it.playCount == 0 }.take(35))
                            add("Heavy Rotation" to tracks.filter { it.playCount > 0 }.sortedByDescending { it.playCount }.take(30))
                            if (addedTogether.size >= 2) {
                                add("Added Together (Latest Drop)" to addedTogether.take(30))
                            }
                            if (topDecade != null && topDecade.value.size >= 2) {
                                add("Same-Era Mix (${topDecade.key}s)" to topDecade.value.take(30))
                            }
                            add("High-Res & Studio Lossless" to tracks.filter { HomeMixEngine.isHighResOrLossless(it) })
                            add("Recently Added" to tracks.sortedByDescending { it.dateAddedSec }.take(30))
                        }
                    }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 148.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(smartLists, key = { it.first }, contentType = { "smart_row" }) { (title, list) ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, StudioHairlineBorder),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    selectedFilterLabel = title
                                    selectedFilterTracks = list
                                    selectedPlaylistId = null
                                    selectedFolderPath = null
                                    selectedIsArtistDiscography = false
                                    selectedContextType = PlaybackContextType.MIX
                                    playlistSearchQuery = ""
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(title, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "${list.size} matching tracks • ${formatTotalRuntime(list.sumOf { it.durationMs })}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    FilledTonalButton(onClick = {
                                        if (list.isNotEmpty()) {
                                            viewModel.controller.playTrackList(list, 0, PlaybackContextType.MIX)
                                            viewModel.selectTab(NavTab.NOW_PLAYING)
                                        }
                                    }) { Text("Play") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- Create Named Queue Dialog ----
    if (showNewQueueDialog) {
        AlertDialog(
            onDismissRequest = { showNewQueueDialog = false },
            title = { Text("Create Named Queue") },
            text = {
                OutlinedTextField(
                    value = newQueueName,
                    onValueChange = { newQueueName = it },
                    label = { Text("Queue name (e.g. Gym Mix, Study FLAC)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = newQueueName.isNotBlank(),
                    onClick = {
                        viewModel.createNamedQueue(newQueueName.trim())
                        showNewQueueDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewQueueDialog = false }) { Text("Cancel") }
            }
        )
    }

    // ---- Create New Playlist Dialog ----
    if (showCreatePlaylistDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = { Text("New Playlist") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        viewModel.createPlaylist(name.trim(), emptyList())
                        showCreatePlaylistDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) { Text("Cancel") }
            }
        )
    }

    // ---- Clean Library, Swipe-to-Clean Deck & Duplicate Finder Sheet ----
    if (showCleanSheet) {
        val cleanPreview = remember(tracks) { viewModel.computeCleanPreview(tracks) }
        val dupes = remember(tracks) { viewModel.findDuplicateGroups(tracks) }
        val lowerQualityCopies = remember(dupes) { dupes.flatMap { it.tracks.drop(1) }.filter { !it.isBuiltIn } }

        ModalBottomSheet(
            onDismissRequest = { showCleanSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Clean Library & Duplicate Finder", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Strips [SPOTIFY-DOWNLOADER], (Official Music Video), Full Video Song, |, _320kbps, and generic upload channels safely.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = {
                        showCleanSheet = false
                        showSwipeCleanDeck = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_open_swipe_clean_deck")
                ) {
                    Icon(Icons.Rounded.Swipe, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Swipe-to-Clean 20s Chorus Deck")
                }

                FilledTonalButton(
                    enabled = coverRefetchProgress == null,
                    onClick = { viewModel.fixAllWrongCoversAndClearCache() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_fix_all_wrong_covers")
                ) {
                    if (coverRefetchProgress != null) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(coverRefetchProgress ?: "Fixing covers…", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Fix All Wrong Covers & Clear Cover Cache")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tags to Clean: ${cleanPreview.size}", style = MaterialTheme.typography.titleSmall)
                    Button(
                        enabled = cleanPreview.isNotEmpty(),
                        onClick = {
                            viewModel.applyCleanLibrary(cleanPreview)
                            showCleanSheet = false
                        }
                    ) { Text("Apply All (${cleanPreview.size})") }
                }

                if (cleanPreview.isNotEmpty()) {
                    LazyColumn(modifier = Modifier.height(120.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(cleanPreview.take(30), key = { it.track.id }) { item ->
                            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(12.dp)) {
                                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                    Text("Before: ${item.track.title}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("After: ${item.cleaned.title} — ${item.cleaned.artist}", style = MaterialTheme.typography.titleSmall, color = CyanSpeaker)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Potential Duplicates: ${dupes.size} groups", style = MaterialTheme.typography.titleSmall)
                    if (lowerQualityCopies.isNotEmpty()) {
                        Button(
                            colors = ButtonDefaults.buttonColors(containerColor = CoralAccent),
                            onClick = { requestPermanentDeleteFromDevice(lowerQualityCopies) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("btn_delete_all_duplicate_files")
                        ) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete ${lowerQualityCopies.size} Dupes", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                if (dupes.isEmpty()) {
                    Text("No duplicate tracks detected.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    LazyColumn(modifier = Modifier.height(150.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(dupes, key = { it.normalizedKey }) { grp ->
                            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(12.dp)) {
                                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                    Text("${grp.displayTitle} (${grp.tracks.size} copies)", style = MaterialTheme.typography.titleSmall)
                                    grp.tracks.forEachIndexed { idx, copy ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "${if (idx == 0) "BEST • " else ""}${copy.formatBadge} (${copy.sizeBytes / 1024} KB)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (idx == 0) CyanSpeaker else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (idx > 0) {
                                                Row {
                                                    TextButton(onClick = { viewModel.removeDuplicateTrack(copy) }) {
                                                        Text("Hide")
                                                    }
                                                    if (!copy.isBuiltIn) {
                                                        TextButton(onClick = { requestPermanentDeleteFromDevice(listOf(copy)) }) {
                                                            Text("Delete File", color = CoralAccent)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }

    // ---- Swipe-to-Clean 20-Second Chorus Deck ----
    if (showSwipeCleanDeck) {
        SwipeCleanDeckSheet(
            tracks = tracks,
            onPreviewChorus = { tr, startMs ->
                viewModel.controller.playTrackList(listOf(tr), 0)
                viewModel.controller.seekTo(startMs)
            },
            onStopPreview = {
                if (viewModel.playbackState.value.isPlaying) {
                    viewModel.controller.togglePlayPause()
                }
            },
            onKeepFavorite = { tr ->
                if (!tr.isFavorite) {
                    viewModel.controller.playTrackList(listOf(tr), 0)
                    viewModel.controller.toggleFavoriteCurrent()
                }
            },
            onCommitBatchDelete = { targets ->
                requestPermanentDeleteFromDevice(targets)
            },
            onDismiss = { showSwipeCleanDeck = false }
        )
    }

    // ---- Custom Vibe Tag Editor Dialog ----
    vibeTagTargetTrack?.let { tr ->
        val currentTags = tr.vibeTagsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
        AlertDialog(
            onDismissRequest = { vibeTagTargetTrack = null },
            title = { Text("Vibe Tags for \"${tr.title}\"") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Tap vibes to assign or remove. Filter your Songs list by vibe any time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(DEFAULT_VIBE_TAGS, key = { it }) { tag ->
                            FilterChip(
                                selected = tag in currentTags,
                                onClick = {
                                    viewModel.toggleTrackVibeTag(tr, tag)
                                    val nextSet = if (tag in currentTags) currentTags - tag else currentTags + tag
                                    vibeTagTargetTrack = tr.copy(vibeTagsCsv = nextSet.sorted().joinToString(","))
                                },
                                label = { Text("#$tag") }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { vibeTagTargetTrack = null }) { Text("Done") }
            }
        )
    }

    // ---- Multi-Playlist Membership Dialog ----
    playlistTargetTracks?.let { targets ->
        val targetIdSet = remember(targets) { targets.map { it.id }.toSet() }
        val existingPlaylistIds = remember(targets, playlistCrossRefs) {
            if (targets.size == 1) {
                playlistCrossRefs.filter { it.trackId == targets.first().id }.map { it.playlistId }.toSet()
            } else {
                playlists.filter { pl ->
                    val inPl = playlistCrossRefs.filter { it.playlistId == pl.id }.map { it.trackId }.toSet()
                    targetIdSet.all { it in inPl }
                }.map { it.id }.toSet()
            }
        }
        AddToPlaylistDialog(
            tracks = targets,
            playlists = playlists,
            existingPlaylistIds = existingPlaylistIds,
            onApplyPlaylists = { chosenIds ->
                viewModel.applyPlaylistsForTracks(
                    trackIds = targets.map { it.id },
                    selectedPlaylistIds = chosenIds,
                    syncRemovalsForSingleTrack = targets.size == 1
                )
                if (selectionMode) exitSelection()
            },
            onCreateAndAdd = { name ->
                viewModel.createPlaylist(name, targets.map { it.id })
            },
            onDismiss = { playlistTargetTracks = null }
        )
    }

    // ---- SAF-Only Permanent Delete Confirmation Dialog ----
    confirmSafOnlyDeleteTracks?.let { safTargets ->
        AlertDialog(
            onDismissRequest = { confirmSafOnlyDeleteTracks = null },
            title = { Text("Permanently Delete from Device?") },
            text = {
                Text(
                    "This will permanently erase ${safTargets.size} file(s) from your tablet storage and remove them from Ayora queues and playlists."
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = CoralAccent),
                    onClick = {
                        val succeeded = safTargets.filter { tr ->
                            runCatching {
                                DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(tr.contentUri))
                            }.getOrDefault(false)
                        }
                        if (succeeded.isNotEmpty()) {
                            val delIds = succeeded.map { it.id }.toSet()
                            viewModel.finalizePermanentDelete(succeeded)
                            selectedFilterTracks = selectedFilterTracks?.filterNot { it.id in delIds }
                            selectedIds = selectedIds - delIds
                            if (selectedIds.isEmpty()) selectionMode = false
                        } else {
                            viewModel.showMessage("Folder permission is read-only. Re-pin the SAF folder to grant delete access.")
                        }
                        confirmSafOnlyDeleteTracks = null
                    }
                ) { Text("Delete Permanently") }
            },
            dismissButton = {
                TextButton(onClick = { confirmSafOnlyDeleteTracks = null }) { Text("Cancel") }
            }
        )
    }

    // ---- Remove Track from Library Only Dialog ----
    deletingLibraryTrack?.let { tr ->
        AlertDialog(
            onDismissRequest = { deletingLibraryTrack = null },
            title = { Text("Remove Track from Library?") },
            text = {
                Text(
                    "\"${tr.title}\" by ${tr.artist} will be removed from Ayora's library index and active queue. Your original audio file on storage stays untouched."
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = CoralAccent),
                    onClick = {
                        viewModel.deleteTrackFromLibrary(tr)
                        selectedFilterTracks = selectedFilterTracks?.filterNot { it.id == tr.id }
                        deletingLibraryTrack = null
                    }
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { deletingLibraryTrack = null }) { Text("Cancel") }
            }
        )
    }

    // ---- Scoped-Storage-Safe In-App Tag & Cover Editor Sheet ----
    editingTrack?.let { tr ->
        TrackTagEditorSheet(
            track = tr,
            viewModel = viewModel,
            onDismiss = { editingTrack = null }
        )
    }
}

private fun formatTotalRuntime(totalMs: Long): String {
    val totalMinutes = (totalMs / 60_000L).coerceAtLeast(0L)
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return if (hours > 0) "${hours}h ${mins}m" else "${mins}m"
}
