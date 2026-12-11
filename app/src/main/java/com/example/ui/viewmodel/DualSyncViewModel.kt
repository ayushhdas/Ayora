package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.palette.graphics.Palette
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.DualSyncApp
import com.example.audio.AcousticSpaceState
import com.example.audio.AudioDiagnostics
import com.example.audio.AudioGenome
import com.example.audio.AudioTelemetryBus
import com.example.audio.AutoEqProfile
import com.example.audio.AutoEqRepository
import com.example.audio.AutoSyncResult
import com.example.audio.DualAudioConfig
import com.example.audio.EqMode
import com.example.audio.EqPreset
import com.example.audio.MoodDspMode
import com.example.audio.NowPlayingSkin
import com.example.audio.PlaybackContextType
import com.example.audio.RoomCalibrationResult
import com.example.audio.StemRoutingState
import com.example.audio.VisualizerMode
import com.example.data.cleaner.CleanedMetadata
import com.example.data.cleaner.DuplicateGroup
import com.example.data.cleaner.MetadataCleaner
import com.example.data.db.BlacklistEntity
import com.example.data.db.BluetoothProfileEntity
import com.example.data.db.CustomEqPresetEntity
import com.example.data.db.LinkedTrackPairEntity
import com.example.data.db.ListeningSessionEntity
import com.example.data.db.LyricsEntity
import com.example.data.db.PlaylistEntity
import com.example.data.db.PlaylistTrackCrossRef
import com.example.data.db.RoomPresetEntity
import com.example.data.db.SavedQueueEntity
import com.example.data.db.TrackAudioMemoryEntity
import com.example.data.db.TrackBookmarkEntity
import com.example.data.db.TrackEntity
import com.example.data.library.HomeDashboardData
import com.example.data.library.HomeMixEngine
import com.example.data.library.ScanSummary
import com.example.data.library.SongQuickFilter
import com.example.data.library.SongSortMode
import com.example.data.library.TrackArtworkFetcher
import com.example.data.library.TrackArtworkModel
import com.example.data.network.LyricCandidate
import com.example.data.prefs.AppThemeMode
import com.example.data.prefs.UserPrefs
import com.example.data.wrapped.WrappedAnalyticsEngine
import com.example.data.wrapped.WrappedReport
import com.example.data.wrapped.WrappedTimeRange
import com.example.lab.PhoneRemoteStatus
import com.example.lab.SmartLightState
import com.example.service.PlaybackUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

enum class NavTab(val label: String) {
    HOME("Home"),
    NOW_PLAYING("Playing"),
    LIBRARY("Library"),
    AUDIO_SYNC("Audio & EQ"),
    WRAPPED("Wrapped"),
    SONIC_LAB("Sonic Lab")
}

enum class LibrarySubTab(val label: String) {
    SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    FOLDERS("Folders"),
    PLAYLISTS("Playlists"),
    FAVORITES("Favorites"),
    SMART("Smart")
}

enum class AlbumSortMode(val label: String) {
    MOST_TRACKS("Most Tracks"),
    A_Z("A–Z"),
    RECENTLY_ADDED("Recently Added")
}

enum class ArtistSortMode(val label: String) {
    SONG_COUNT("Song Count"),
    A_Z("A–Z")
}

data class CleanPreviewItem(
    val track: TrackEntity,
    val cleaned: CleanedMetadata
)

data class ArtworkAuraPalette(
    val primaryArgb: Int? = null,
    val secondaryArgb: Int? = null,
    val deepArgb: Int? = null
)

data class BlindAbState(
    val active: Boolean = false,
    val presetAName: String = "Flat Reference",
    val presetBName: String = "Warm Soundbar",
    val hiddenSwap: Boolean = false,
    val listeningSlot: String = "A",
    val revealedWinner: String? = null
)

class DualSyncViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as DualSyncApp).container
    private val db = container.database
    val controller = container.controller
    val telemetry: AudioTelemetryBus = container.telemetryBus
    val phoneRemoteServer = container.phoneRemoteServer

    // Core reactive states
    val playbackState: StateFlow<PlaybackUiState> = controller.playbackState
    val audioConfig: StateFlow<DualAudioConfig> = controller.audioConfig
    val diagnostics: StateFlow<AudioDiagnostics> = controller.diagnostics
    val autoSyncLiveStatus: StateFlow<String> = controller.autoSyncLiveStatus
    val autoSyncMicDb: StateFlow<Float> = controller.autoSyncMicDb
    val currentTrackMemory: StateFlow<TrackAudioMemoryEntity?> = controller.currentTrackMemory
    val currentLyrics: StateFlow<LyricsEntity?> = controller.currentLyrics
    val lyricCandidates: StateFlow<List<LyricCandidate>> = controller.lyricCandidates
    val lyricsLoading: StateFlow<Boolean> = controller.lyricsLoading
    val translatedLines: StateFlow<List<String>> = controller.translatedLines
    val translationLoading: StateFlow<Boolean> = controller.translationLoading
    val activeTranslationLang: StateFlow<String?> = controller.activeTranslationLang
    val audioGenome: StateFlow<AudioGenome> = telemetry.audioGenome
    val phoneRemoteStatus: StateFlow<PhoneRemoteStatus> = phoneRemoteServer.status
    val smartLightState: StateFlow<SmartLightState> = container.wledController.state

    // AutoEq Headphone / IEM Preset Importer
    private val _autoEqResults = MutableStateFlow<List<AutoEqProfile>>(AutoEqRepository.CURATED_PACK)
    val autoEqResults: StateFlow<List<AutoEqProfile>> = _autoEqResults.asStateFlow()

    private val _autoEqLoading = MutableStateFlow(false)
    val autoEqLoading: StateFlow<Boolean> = _autoEqLoading.asStateFlow()

    // In-App Tag & Cover Editor online cover search
    private val _tagEditorCoverResults = MutableStateFlow<List<String>>(emptyList())
    val tagEditorCoverResults: StateFlow<List<String>> = _tagEditorCoverResults.asStateFlow()

    private val _tagEditorCoverSearching = MutableStateFlow(false)
    val tagEditorCoverSearching: StateFlow<Boolean> = _tagEditorCoverSearching.asStateFlow()

    // Custom Vibe Tags Filter
    private val _activeVibeFilter = MutableStateFlow<String?>(null)
    val activeVibeFilter: StateFlow<String?> = _activeVibeFilter.asStateFlow()

    val userPrefs: StateFlow<UserPrefs> = container.prefs.prefsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPrefs())

    val allTracks: StateFlow<List<TrackEntity>> = db.trackDao().observeAllTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteTracks: StateFlow<List<TrackEntity>> = db.trackDao().observeFavorites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<PlaylistEntity>> = db.playlistDao().observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlistCrossRefs: StateFlow<List<PlaylistTrackCrossRef>> = db.playlistDao().observeAllCrossRefs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedQueues: StateFlow<List<SavedQueueEntity>> = db.savedQueueDao().observeAllQueues()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val blacklistEntries: StateFlow<List<BlacklistEntity>> = db.blacklistDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val linkedPairs: StateFlow<List<LinkedTrackPairEntity>> = db.linkedTrackDao().observeAllPairs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bookmarks: StateFlow<List<TrackBookmarkEntity>> = db.trackBookmarkDao().observeAllBookmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedBtProfiles: StateFlow<List<BluetoothProfileEntity>> = db.bluetoothProfileDao().observeProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customEqPresets: StateFlow<List<CustomEqPresetEntity>> = db.eqPresetDao().observeCustomPresets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedRoomPresets: StateFlow<List<RoomPresetEntity>> = db.roomPresetDao().observeRoomPresets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allSessions: StateFlow<List<ListeningSessionEntity>> =
        db.listeningSessionDao().observeSessionsSince(0L)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Navigation & UI ephemeral states
    private val _selectedTab = MutableStateFlow(NavTab.HOME)
    val selectedTab: StateFlow<NavTab> = _selectedTab.asStateFlow()

    private val _librarySubTab = MutableStateFlow(LibrarySubTab.SONGS)
    val librarySubTab: StateFlow<LibrarySubTab> = _librarySubTab.asStateFlow()

    private val _songSortMode = MutableStateFlow(SongSortMode.RECENTLY_ADDED)
    val songSortMode: StateFlow<SongSortMode> = _songSortMode.asStateFlow()

    private val _songQuickFilter = MutableStateFlow(SongQuickFilter.ALL)
    val songQuickFilter: StateFlow<SongQuickFilter> = _songQuickFilter.asStateFlow()

    private val _coverRefetchProgress = MutableStateFlow<String?>(null)
    val coverRefetchProgress: StateFlow<String?> = _coverRefetchProgress.asStateFlow()

    // Computed off the main thread for 144 Hz smooth tablet rendering
    val homeDashboard: StateFlow<HomeDashboardData> = combine(
        allTracks,
        allSessions,
        blacklistEntries
    ) { tracks, sessions, blacklist ->
        val blTrackIds = blacklist
            .filter { it.type == "TRACK" }
            .map { it.entryKey.removePrefix("TRACK:") }
            .toHashSet()
        val blArtists = blacklist
            .filter { it.type == "ARTIST" }
            .map { it.entryKey.removePrefix("ARTIST:") }
            .toHashSet()
        HomeMixEngine.buildDashboard(
            tracks = tracks,
            sessions = sessions,
            blacklistedTrackIds = blTrackIds,
            blacklistedArtists = blArtists
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeDashboardData())

    val needsCleanupIds: StateFlow<Set<String>> = allTracks
        .map { tracks ->
            tracks.asSequence()
                .filter { !it.isBuiltIn }
                .filter { t ->
                    MetadataCleaner.clean(t.title, t.artist, t.album, t.year, t.rawFileName).changed
                }
                .map { it.id }
                .toHashSet()
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    private val _visualizerMode = MutableStateFlow(VisualizerMode.SPECTRUM)
    val visualizerMode: StateFlow<VisualizerMode> = _visualizerMode.asStateFlow()

    private val _showArtworkVisualizer = MutableStateFlow(false)
    val showArtworkVisualizer: StateFlow<Boolean> = _showArtworkVisualizer.asStateFlow()

    private val _ambientConsoleMode = MutableStateFlow(false)
    val ambientConsoleMode: StateFlow<Boolean> = _ambientConsoleMode.asStateFlow()

    private val _wrappedRange = MutableStateFlow(WrappedTimeRange.ALL_TIME)
    val wrappedRange: StateFlow<WrappedTimeRange> = _wrappedRange.asStateFlow()

    val wrappedReport: StateFlow<WrappedReport> = combine(allSessions, _wrappedRange) { sessions, range ->
        WrappedAnalyticsEngine.computeReport(sessions, range)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        WrappedAnalyticsEngine.computeReport(emptyList(), WrappedTimeRange.ALL_TIME)
    )

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _autoSyncRunning = MutableStateFlow(false)
    val autoSyncRunning: StateFlow<Boolean> = _autoSyncRunning.asStateFlow()

    val testClickRunning: StateFlow<Boolean> = controller.calibrationClickPlaying

    private val _lastAutoSyncResult = MutableStateFlow<AutoSyncResult?>(null)
    val lastAutoSyncResult: StateFlow<AutoSyncResult?> = _lastAutoSyncResult.asStateFlow()

    private val _roomCalRunning = MutableStateFlow(false)
    val roomCalRunning: StateFlow<Boolean> = _roomCalRunning.asStateFlow()

    private val _lastRoomCalResult = MutableStateFlow<RoomCalibrationResult?>(null)
    val lastRoomCalResult: StateFlow<RoomCalibrationResult?> = _lastRoomCalResult.asStateFlow()

    private val _blindAb = MutableStateFlow(BlindAbState())
    val blindAb: StateFlow<BlindAbState> = _blindAb.asStateFlow()

    private val _lyricsSearchTrackIds = MutableStateFlow<Set<String>>(emptySet())
    val lyricsSearchTrackIds: StateFlow<Set<String>> = _lyricsSearchTrackIds.asStateFlow()

    private val _selectedPlaylistTrackIds = MutableStateFlow<Map<Long, List<String>>>(emptyMap())
    val selectedPlaylistTrackIds: StateFlow<Map<Long, List<String>>> = _selectedPlaylistTrackIds.asStateFlow()

    private val paletteCache = LruCache<String, ArtworkAuraPalette>(64)

    private val _artworkAura = MutableStateFlow(ArtworkAuraPalette())
    val artworkAura: StateFlow<ArtworkAuraPalette> = _artworkAura.asStateFlow()

    init {
        controller.onStatusMessage = { msg -> _snackbarMessage.value = msg }

        viewModelScope.launch(Dispatchers.IO) {
            container.libraryScanner.seedBuiltInCalibrationTracks()
            val tracks = db.trackDao().getAllTracksOnce()
            controller.restoreSavedState(tracks)
            val savedPrefs = container.prefs.prefsFlow.first()
            if (savedPrefs.preferOfficialSquareCovers && tracks.any { !it.isBuiltIn }) {
                enrichMissingCoversInBackground()
            }
        }

        // Extract album-art Palette aura off Main thread whenever active track changes
        viewModelScope.launch(Dispatchers.IO) {
            playbackState.collect { st ->
                val cur = st.currentTrack
                if (cur == null) {
                    _artworkAura.value = ArtworkAuraPalette()
                    controller.setDynamicAccentColor(null)
                } else {
                    val cacheKey = "${cur.id}|${cur.customCoverUri.orEmpty()}|${cur.coverUrl.orEmpty()}"
                    val cached = paletteCache.get(cacheKey)
                    if (cached != null) {
                        _artworkAura.value = cached
                        controller.setDynamicAccentColor(cached.primaryArgb)
                    } else {
                        extractPaletteOffMain(cur, cacheKey)
                    }
                }
            }
        }
    }

    private suspend fun extractPaletteOffMain(track: TrackEntity, cacheKey: String) = withContext(Dispatchers.IO) {
        runCatching {
            val req = ImageRequest.Builder(getApplication())
                .data(TrackArtworkModel.fromTrack(track))
                .size(120, 120)
                .allowHardware(false)
                .build()
            val res = Coil.imageLoader(getApplication()).execute(req)
            val bmp = ((res as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching
            val pal = Palette.from(bmp).maximumColorCount(16).generate()
            val primary = pal.vibrantSwatch?.rgb
                ?: pal.lightVibrantSwatch?.rgb
                ?: pal.dominantSwatch?.rgb
            val secondary = pal.lightVibrantSwatch?.rgb
                ?: pal.mutedSwatch?.rgb
                ?: pal.darkVibrantSwatch?.rgb
                ?: primary
            val deep = pal.darkVibrantSwatch?.rgb
                ?: pal.darkMutedSwatch?.rgb
                ?: primary
            val aura = ArtworkAuraPalette(
                primaryArgb = primary,
                secondaryArgb = secondary,
                deepArgb = deep
            )
            paletteCache.put(cacheKey, aura)
            _artworkAura.value = aura
            controller.setDynamicAccentColor(primary)
        }
    }

    fun selectTab(tab: NavTab) {
        _selectedTab.value = tab
    }

    fun selectLibrarySubTab(subTab: LibrarySubTab) {
        _librarySubTab.value = subTab
    }

    fun setSongSortMode(mode: SongSortMode) {
        _songSortMode.value = mode
    }

    fun setSongQuickFilter(filter: SongQuickFilter) {
        _songQuickFilter.value = filter
    }

    fun openLibrarySongsSorted(
        sortMode: SongSortMode,
        filter: SongQuickFilter = SongQuickFilter.ALL
    ) {
        _librarySubTab.value = LibrarySubTab.SONGS
        _songSortMode.value = sortMode
        _songQuickFilter.value = filter
        _selectedTab.value = NavTab.LIBRARY
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun toggleArtworkVisualizer() {
        _showArtworkVisualizer.value = !_showArtworkVisualizer.value
    }

    fun setVisualizerMode(mode: VisualizerMode) {
        _visualizerMode.value = mode
    }

    fun setAmbientConsoleMode(enabled: Boolean) {
        _ambientConsoleMode.value = enabled
    }

    fun setWrappedRange(range: WrappedTimeRange) {
        _wrappedRange.value = range
    }

    // ---- Library Scanning & Enrichment ----
    fun rescanLibrary() {
        if (_isScanning.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isScanning.value = true
            val p = userPrefs.value
            val summary: ScanSummary = container.libraryScanner.scanDeviceLibrary(
                excludedFolders = p.excludedFolders,
                pinnedSafFolders = p.pinnedSafFolders,
                whitelistedFolders = p.whitelistedFolders,
                minDurationSec = p.minTrackDurationSec
            )
            _isScanning.value = false
            _snackbarMessage.value = "Ayora library synced: ${summary.totalTracks} tracks (+${summary.newlyAdded} new)"
            if (p.preferOfficialSquareCovers) {
                enrichMissingCoversInBackground()
            }
        }
    }

    fun enrichMissingCoversInBackground() {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val all = db.trackDao().getAllTracksOnce().filter { !it.isBuiltIn }
            val duplicateCoverUrls = findDuplicateGenericCovers(all)
            val candidates = all.filter {
                it.coverUrl == null ||
                    it.coverUrl.startsWith("content://media/external/audio/albumart") ||
                    it.coverUrl in duplicateCoverUrls ||
                    it.artistPhotoUrl == null
            }.take(80)

            for (track in candidates) {
                val cleaned = MetadataCleaner.clean(track.title, track.artist, track.album, track.year, track.rawFileName)
                val res = container.enrichmentService.enrichTrackArtAndArtist(
                    rawTitle = track.title,
                    rawArtist = track.artist,
                    rawFileName = track.rawFileName
                )
                val safeFallbackCover = track.coverUrl?.takeUnless {
                    it.startsWith("content://media/external/audio/albumart") || it in duplicateCoverUrls
                }
                val verifiedLocalCover = res?.coverUrl?.let { remoteUrl ->
                    val target = TrackArtworkFetcher.verifiedCoverFile(app, track.id)
                    if (container.enrichmentService.downloadVerifiedCoverToFile(remoteUrl, target)) {
                        remoteUrl
                    } else null
                }
                if (res != null || safeFallbackCover != track.coverUrl) {
                    val bestArtist = when {
                        !res?.officialArtist.isNullOrBlank() && MetadataCleaner.isGenericUploadChannel(cleaned.artist) ->
                            res!!.officialArtist!!
                        else -> cleaned.artist
                    }
                    val nextCover = verifiedLocalCover ?: safeFallbackCover
                    val nextAlbum = res?.officialAlbum ?: cleaned.album
                    db.trackDao().updateCleanEnrichment(
                        id = track.id,
                        title = cleaned.title,
                        artist = bestArtist,
                        album = nextAlbum,
                        coverUrl = nextCover,
                        artistPhotoUrl = res?.artistPhotoUrl
                    )
                    controller.syncUpdatedTrackInPlayback(
                        trackId = track.id,
                        title = cleaned.title,
                        artist = bestArtist,
                        album = nextAlbum,
                        coverUrl = nextCover,
                        artistPhotoUrl = res?.artistPhotoUrl
                    )
                }
            }
        }
    }

    fun fixAllWrongCoversAndClearCache() {
        if (_coverRefetchProgress.value != null) return
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            _coverRefetchProgress.value = "Clearing Coil & Palette cover cache…"
            runCatching {
                val loader = Coil.imageLoader(app)
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
                paletteCache.evictAll()
                TrackArtworkFetcher.clearAllCachedCovers(app)
            }

            val all = db.trackDao().getAllTracksOnce().filter { !it.isBuiltIn }
            if (all.isEmpty()) {
                _coverRefetchProgress.value = null
                _snackbarMessage.value = "Cover cache cleared (no local device tracks found)"
                return@launch
            }

            val duplicateCoverUrls = findDuplicateGenericCovers(all)
            val targets = all.filter { tr ->
                val cleaned = MetadataCleaner.clean(tr.title, tr.artist, tr.album, tr.year, tr.rawFileName)
                cleaned.changed ||
                    MetadataCleaner.isGenericUploadChannel(tr.artist) ||
                    MetadataCleaner.isGenericUploadChannel(tr.album) ||
                    tr.coverUrl == null ||
                    tr.coverUrl.startsWith("content://media/external/audio/albumart") ||
                    tr.coverUrl in duplicateCoverUrls
            }
            if (targets.isEmpty()) {
                _coverRefetchProgress.value = null
                _snackbarMessage.value = "Cover cache cleared — embedded & clean covers refreshed!"
                return@launch
            }

            targets.forEach { tr ->
                if (tr.coverUrl != null &&
                    (tr.coverUrl.startsWith("content://media/external/audio/albumart") ||
                        tr.coverUrl in duplicateCoverUrls ||
                        MetadataCleaner.isGenericUploadChannel(tr.artist) ||
                        MetadataCleaner.isGenericUploadChannel(tr.album))
                ) {
                    db.trackDao().updateCleanEnrichment(
                        id = tr.id,
                        title = tr.title,
                        artist = tr.artist,
                        album = tr.album,
                        coverUrl = null,
                        artistPhotoUrl = tr.artistPhotoUrl
                    )
                }
            }

            var updatedCount = 0
            targets.forEachIndexed { idx, track ->
                val cleaned = MetadataCleaner.clean(track.title, track.artist, track.album, track.year, track.rawFileName)
                _coverRefetchProgress.value = "Fetching ${idx + 1}/${targets.size}: ${cleaned.title.take(24)}"
                val res = container.enrichmentService.enrichTrackArtAndArtist(
                    rawTitle = track.title,
                    rawArtist = track.artist,
                    rawFileName = track.rawFileName
                )
                val verifiedUrl = res?.coverUrl?.let { remoteUrl ->
                    val dest = TrackArtworkFetcher.verifiedCoverFile(app, track.id)
                    if (container.enrichmentService.downloadVerifiedCoverToFile(remoteUrl, dest)) remoteUrl else null
                }
                val nextArtist = when {
                    !res?.officialArtist.isNullOrBlank() && MetadataCleaner.isGenericUploadChannel(cleaned.artist) ->
                        res!!.officialArtist!!
                    else -> cleaned.artist
                }
                val wasBadCover = track.coverUrl == null ||
                    track.coverUrl.startsWith("content://media/external/audio/albumart") ||
                    track.coverUrl in duplicateCoverUrls ||
                    MetadataCleaner.isGenericUploadChannel(track.artist) ||
                    MetadataCleaner.isGenericUploadChannel(track.album)
                val nextCover = verifiedUrl ?: if (wasBadCover) null else track.coverUrl
                val nextAlbum = res?.officialAlbum ?: cleaned.album
                db.trackDao().updateCleanEnrichment(
                    id = track.id,
                    title = cleaned.title,
                    artist = nextArtist,
                    album = nextAlbum,
                    coverUrl = nextCover,
                    artistPhotoUrl = res?.artistPhotoUrl
                )
                controller.syncUpdatedTrackInPlayback(
                    trackId = track.id,
                    title = cleaned.title,
                    artist = nextArtist,
                    album = nextAlbum,
                    coverUrl = nextCover,
                    artistPhotoUrl = res?.artistPhotoUrl
                )
                updatedCount++
            }
            _coverRefetchProgress.value = null
            _snackbarMessage.value = "Cleared cache & refreshed $updatedCount tracks with verified covers"
        }
    }

    fun refetchCleanCoversAndMetadata() = fixAllWrongCoversAndClearCache()

    private fun findDuplicateGenericCovers(tracks: List<TrackEntity>): Set<String> {
        return tracks
            .filter { !it.coverUrl.isNullOrBlank() }
            .groupBy { it.coverUrl!! }
            .filter { (url, group) ->
                if (url.startsWith("content://media/external/audio/albumart")) return@filter true
                val distinctTitles = group.map {
                    MetadataCleaner.clean(it.title, it.artist, it.album, it.year, it.rawFileName).title.lowercase()
                }.distinct()
                val hasGenericLabel = group.any {
                    MetadataCleaner.isGenericUploadChannel(it.artist) ||
                        MetadataCleaner.isGenericUploadChannel(it.album)
                }
                (group.size >= 2 && distinctTitles.size >= 2 && hasGenericLabel) ||
                    (group.size >= 3 && distinctTitles.size >= 2)
            }
            .keys
    }

    fun addPinnedSafFolder(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            runCatching {
                resolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }.onFailure {
                runCatching {
                    resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            container.prefs.addPinnedSafFolder(uri.toString())
            rescanLibrary()
        }
    }

    fun searchLyricsText(query: String) {
        if (query.length < 3) {
            _lyricsSearchTrackIds.value = emptySet()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val matches = db.lyricsDao().searchLyrics(query).map { it.trackId }.toSet()
            _lyricsSearchTrackIds.value = matches
        }
    }

    // ---- Sonic Adventure (Mood-Bridge Builder) ----
    fun generateSonicAdventure(
        startTrack: TrackEntity,
        endTrack: TrackEntity,
        totalTracks: Int = 10
    ): List<TrackEntity> {
        val pool = allTracks.value.filter { !it.isBuiltIn }.ifEmpty { allTracks.value }
        return HomeMixEngine.buildSonicAdventureBridge(
            library = pool,
            startTrack = startTrack,
            endTrack = endTrack,
            totalTracks = totalTracks
        )
    }

    fun playSonicAdventure(tracks: List<TrackEntity>, savePlaylistName: String? = null) {
        if (tracks.isEmpty()) return
        controller.playTrackList(tracks, 0, PlaybackContextType.MIX, bypassLock = true)
        if (!savePlaylistName.isNullOrBlank()) {
            createPlaylist(savePlaylistName, tracks.map { it.id })
        } else {
            _snackbarMessage.value = "Playing Sonic Adventure (${tracks.size} tracks)"
        }
    }

    // ---- Multiple Named Queues, Reordering & Continuous Folder Play ----
    fun switchQueue(queueId: String) {
        controller.switchQueue(queueId, allTracks.value)
    }

    fun createNamedQueue(name: String, initialTracks: List<TrackEntity> = emptyList()) {
        controller.createQueue(name, initialTracks)
    }

    fun deleteQueue(queueId: String) {
        controller.deleteQueue(queueId, allTracks.value)
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        controller.moveQueueItem(fromIndex, toIndex)
    }

    fun playFolderContinuous(folderPath: String, startTrackId: String? = null) {
        controller.playFolderContinuous(folderPath, allTracks.value, startTrackId)
    }

    // ---- Per-Track Audio Memory & Tap-to-Sync Lyrics ----
    fun saveTrackAudioMemory(memory: TrackAudioMemoryEntity) {
        controller.saveTrackAudioMemory(memory)
    }

    fun clearTrackAudioMemory(trackId: String) {
        controller.clearTrackAudioMemory(trackId)
    }

    fun saveTapSyncedLyrics(trackId: String, syncedLrc: String) {
        controller.saveTapSyncedLyrics(trackId, syncedLrc)
    }

    // ---- Clean Library & Duplicates ----
    fun computeCleanPreview(tracks: List<TrackEntity>): List<CleanPreviewItem> =
        tracks.filter { !it.isBuiltIn }.mapNotNull { t ->
            val c = MetadataCleaner.clean(t.title, t.artist, t.album, t.year, t.rawFileName)
            if (c.changed) CleanPreviewItem(t, c) else null
        }

    fun applyCleanLibrary(items: List<CleanPreviewItem>) {
        viewModelScope.launch(Dispatchers.IO) {
            items.forEach { item ->
                db.trackDao().updateTrackMetadata(
                    id = item.track.id,
                    title = item.cleaned.title,
                    artist = item.cleaned.artist,
                    album = item.cleaned.album,
                    year = item.cleaned.year,
                    customCoverUri = item.track.customCoverUri
                )
            }
            _snackbarMessage.value = "Cleaned metadata for ${items.size} tracks"
        }
    }

    fun findDuplicateGroups(tracks: List<TrackEntity>): List<DuplicateGroup> =
        MetadataCleaner.findDuplicates(tracks)

    fun removeDuplicateTrack(track: TrackEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            db.trackDao().deleteById(track.id)
            controller.removeTrackFromQueue(track.id)
            _snackbarMessage.value = "Removed duplicate entry: ${track.title}"
        }
    }

    fun playNextTrack(track: TrackEntity) {
        controller.playNext(track)
        _snackbarMessage.value = "Queued next: ${track.title}"
    }

    fun addTrackToQueue(track: TrackEntity) {
        controller.addToQueue(track)
        _snackbarMessage.value = "Added to queue: ${track.title}"
    }

    fun deleteTrackFromLibrary(track: TrackEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            db.trackDao().deleteById(track.id)
            controller.removeTrackFromQueue(track.id)
            _snackbarMessage.value = "Removed \"${track.title}\" from Ayora library"
        }
    }

    fun finalizePermanentDelete(deletedTracks: List<TrackEntity>) {
        if (deletedTracks.isEmpty()) return
        val ids = deletedTracks.map { it.id }
        val idSet = ids.toHashSet()
        viewModelScope.launch(Dispatchers.IO) {
            controller.onTracksPermanentlyDeleted(idSet)
            db.trackDao().deleteByIds(ids)
            db.playlistDao().removeTracksFromAllPlaylists(ids)
            db.lyricsDao().deleteByTrackIds(ids)
            db.lyricTranslationDao().deleteByTrackIds(ids)
            db.trackBookmarkDao().deleteByTrackIds(ids)
            ids.forEach { db.linkedTrackDao().unlinkTrack(it) }
            refreshPlaylistTrackMap()
            _snackbarMessage.value = if (deletedTracks.size == 1) {
                "Permanently deleted \"${deletedTracks.first().title}\" from device"
            } else {
                "Permanently deleted ${deletedTracks.size} songs from device"
            }
        }
    }

    // ---- In-App Tag & Cover Editor (Android 14-16 Scoped Storage Safe) ----
    fun searchCoversForTagEditor(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) {
            _tagEditorCoverResults.value = emptyList()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _tagEditorCoverSearching.value = true
            _tagEditorCoverResults.value = container.enrichmentService.searchCoverArtCandidates(clean)
            _tagEditorCoverSearching.value = false
        }
    }

    fun clearTagEditorCoverResults() {
        _tagEditorCoverResults.value = emptyList()
    }

    /**
     * Builds an Android 11-16 Scoped Storage `MediaStore.createWriteRequest()` IntentSenderRequest
     * so users can grant write access before Ayora embeds updated ID3/FLAC tags & cover art.
     */
    fun buildMediaStoreWriteRequest(track: TrackEntity): IntentSenderRequest? {
        if (track.isBuiltIn) return null
        if (!track.contentUri.startsWith("content://media/")) return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pi = MediaStore.createWriteRequest(
                    getApplication<Application>().contentResolver,
                    listOf(Uri.parse(track.contentUri))
                )
                IntentSenderRequest.Builder(pi.intentSender).build()
            } else null
        }.getOrNull()
    }

    fun updateTrackInfo(
        track: TrackEntity,
        title: String,
        artist: String,
        album: String,
        year: Int,
        customCoverUri: String?,
        producerCredits: String? = track.producerCredits,
        lyricsText: String? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val cleanTitle = title.trim().ifBlank { track.title }
            val cleanArtist = artist.trim().ifBlank { track.artist }
            val cleanAlbum = album.trim().ifBlank { track.album }

            // If user picked an online iTunes/Deezer cover URL, download & verify it into per-track cache
            val resolvedCoverUri = if (!customCoverUri.isNullOrBlank() &&
                (customCoverUri.startsWith("http://") || customCoverUri.startsWith("https://"))
            ) {
                val dest = TrackArtworkFetcher.verifiedCoverFile(app, track.id)
                if (container.enrichmentService.downloadVerifiedCoverToFile(customCoverUri, dest)) {
                    Uri.fromFile(dest).toString()
                } else {
                    customCoverUri
                }
            } else {
                customCoverUri
            }

            db.trackDao().updateTrackMetadata(
                id = track.id,
                title = cleanTitle,
                artist = cleanArtist,
                album = cleanAlbum,
                year = year,
                customCoverUri = resolvedCoverUri
            )
            if (!producerCredits.isNullOrBlank() && producerCredits != track.producerCredits) {
                db.trackDao().updateProducerCredits(track.id, producerCredits.trim())
            }
            if (!lyricsText.isNullOrBlank()) {
                val existingLyr = db.lyricsDao().getLyricsOnce(track.id)
                db.lyricsDao().upsert(
                    LyricsEntity(
                        trackId = track.id,
                        syncedLrc = if (lyricsText.contains("[0")) lyricsText else existingLyr?.syncedLrc,
                        plainText = lyricsText,
                        source = "Embedded / User Edited",
                        offsetMs = existingLyr?.offsetMs ?: 0
                    )
                )
            }
            // Evict Coil memory cache so updated artwork appears immediately
            runCatching { Coil.imageLoader(app).memoryCache?.clear() }
            controller.syncUpdatedTrackInPlayback(
                trackId = track.id,
                title = cleanTitle,
                artist = cleanArtist,
                album = cleanAlbum,
                coverUrl = resolvedCoverUri ?: track.coverUrl,
                artistPhotoUrl = track.artistPhotoUrl
            )
            val tagRes = container.audioTagWriter.writeTagsToTrackFile(
                track = track,
                title = cleanTitle,
                artist = cleanArtist,
                album = cleanAlbum,
                year = year,
                producerCredits = producerCredits,
                lyrics = lyricsText,
                customCoverUri = resolvedCoverUri
            )
            _snackbarMessage.value = tagRes.message
        }
    }

    // ---- Custom Vibe Tags ----
    fun setActiveVibeFilter(tag: String?) {
        _activeVibeFilter.value = if (_activeVibeFilter.value == tag) null else tag
    }

    fun toggleTrackVibeTag(track: TrackEntity, tag: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = track.vibeTagsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }.toMutableSet()
            if (tag in current) current.remove(tag) else current.add(tag)
            val updatedCsv = current.sorted().joinToString(",")
            db.trackDao().updateVibeTags(track.id, updatedCsv)
            _snackbarMessage.value = if (tag in current) "Tagged \"${track.title}\" as #$tag" else "Removed #$tag tag"
        }
    }

    // ---- Flagship DSP, AutoEq & Visual Customization Controls ----
    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { container.prefs.setThemeMode(mode) }
    }

    fun setCustomAccentHex(argb: Long) {
        viewModelScope.launch { container.prefs.setCustomAccentHex(argb) }
    }

    fun setDualOutputModeEnabled(enabled: Boolean) {
        viewModelScope.launch { container.prefs.setDualOutputModeEnabled(enabled) }
        controller.updateAudioConfig { it.copy(dualOutputModeEnabled = enabled) }
        _snackbarMessage.value = if (enabled) {
            "Dual-Output Mode (Experimental) enabled"
        } else {
            "Pure Single-Output Hi-Res PCM active (zero HAL conflict)"
        }
    }

    fun setEdgeGlowEnabled(enabled: Boolean) {
        viewModelScope.launch { container.prefs.setEdgeGlowEnabled(enabled) }
    }

    fun setCoverTapTogglesLyrics(enabled: Boolean) {
        viewModelScope.launch { container.prefs.setCoverTapTogglesLyrics(enabled) }
    }

    fun setCoverSwipeSkipsTrack(enabled: Boolean) {
        viewModelScope.launch { container.prefs.setCoverSwipeSkipsTrack(enabled) }
    }

    fun setSweetFadesEnabled(enabled: Boolean) {
        viewModelScope.launch { container.prefs.setSweetFadesEnabled(enabled) }
    }

    fun setContinuousFolderPlay(enabled: Boolean) {
        viewModelScope.launch { container.prefs.setContinuousFolderPlay(enabled) }
    }

    fun setMinTrackDurationSec(seconds: Int) {
        viewModelScope.launch {
            container.prefs.setMinTrackDurationSec(seconds)
            rescanLibrary()
        }
    }

    fun toggleWhitelistedFolder(folder: String) {
        viewModelScope.launch {
            container.prefs.toggleWhitelistedFolder(folder)
            rescanLibrary()
        }
    }

    fun clearWhitelistedFolders() {
        viewModelScope.launch {
            container.prefs.clearWhitelistedFolders()
            rescanLibrary()
        }
    }

    fun setNowPlayingSkin(skin: NowPlayingSkin) {
        viewModelScope.launch { container.prefs.setNowPlayingSkin(skin.name) }
    }

    fun setShowRawFilenames(enabled: Boolean) {
        viewModelScope.launch { container.prefs.setShowRawFilenames(enabled) }
    }

    fun setForceSpeakerSplitAlarmStream(enabled: Boolean) {
        controller.updateAudioConfig { it.copy(forceSpeakerSplitAlarmStream = enabled) }
        viewModelScope.launch { container.prefs.setForceSpeakerSplitAlarmStream(enabled) }
        _snackbarMessage.value = if (enabled) {
            "Speaker Split Mode ON (Track 1 Alarm Stream + Track 2 Wired/USB Media)"
        } else {
            "Standard Dual-Output Media routing restored"
        }
    }

    fun setSmartAutomix12s(enabled: Boolean) {
        controller.updateAudioConfig { it.copy(smartAutomix12s = enabled) }
        viewModelScope.launch { container.prefs.setSmartAutomix12s(enabled) }
        _snackbarMessage.value = if (enabled) "12-Second Smart Automix ON" else "12-Second Smart Automix OFF"
    }

    fun setBinauralCrossfeed(enabled: Boolean) {
        controller.updateAudioConfig { it.copy(binauralCrossfeedEnabled = enabled) }
        viewModelScope.launch { container.prefs.setBinauralCrossfeed(enabled) }
    }

    fun setSleepFadeSeconds(seconds: Int) {
        viewModelScope.launch { container.prefs.setSleepFadeSeconds(seconds.coerceIn(15, 90)) }
    }

    fun setPlaybackSpeed(speed: Float) {
        controller.updateAudioConfig { it.copy(playbackSpeed = speed.coerceIn(0.5f, 2.0f)) }
    }

    fun setPitchSemitones(semitones: Float) {
        controller.updateAudioConfig { it.copy(pitchSemitones = semitones.coerceIn(-6f, 6f)) }
    }

    fun applySlowedReverbOneTap() {
        val cur = audioConfig.value
        val alreadySlowed = cur.playbackSpeed < 0.92f && cur.pitchSemitones < -1.0f
        if (alreadySlowed) {
            controller.updateAudioConfig {
                it.copy(
                    playbackSpeed = 1.0f,
                    pitchSemitones = 0f,
                    moodDspMode = MoodDspMode.OFF
                )
            }
            _snackbarMessage.value = "Restored normal 1.0x speed & 0 st pitch"
        } else {
            controller.updateAudioConfig {
                it.copy(
                    playbackSpeed = 0.85f,
                    pitchSemitones = -2.0f,
                    moodDspMode = MoodDspMode.SLOWED_REVERB
                )
            }
            _snackbarMessage.value = "Slowed + Reverb ON (0.85x speed, -2 st)"
        }
    }

    fun searchAutoEq(query: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _autoEqLoading.value = true
            val results = container.autoEqRepository.searchProfiles(query)
            _autoEqResults.value = results
            _autoEqLoading.value = false
        }
    }

    fun applyAutoEqProfile(isSoundbarBus: Boolean, profile: AutoEqProfile) {
        viewModelScope.launch(Dispatchers.IO) {
            _autoEqLoading.value = true
            val resolved = container.autoEqRepository.resolveProfileBands(profile)
            _autoEqLoading.value = false
            controller.updateAudioConfig { cfg ->
                if (isSoundbarBus) {
                    cfg.copy(
                        eqEnabled = true,
                        soundbarEqBands = resolved.bands10Db,
                        soundbarEqPresetId = resolved.id,
                        activeAutoEqName = resolved.name
                    )
                } else {
                    cfg.copy(
                        eqEnabled = true,
                        speakerEqBands = resolved.bands10Db,
                        speakerEqPresetId = resolved.id,
                        activeAutoEqName = resolved.name
                    )
                }
            }
            val busLabel = if (isSoundbarBus) "External / IEM" else "Main Output"
            _snackbarMessage.value = "Applied AutoEq \"${resolved.name}\" to $busLabel"
        }
    }

    // ---- Playlists & Power Tools ----
    fun createPlaylist(name: String, initialTrackIds: List<String> = emptyList()) {
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val id = db.playlistDao().insertPlaylist(PlaylistEntity(name = clean))
            if (initialTrackIds.isNotEmpty()) {
                val refs = initialTrackIds.mapIndexed { idx, tid -> PlaylistTrackCrossRef(id, tid, idx) }
                db.playlistDao().addTracksToPlaylist(refs)
            }
            refreshPlaylistTrackMap()
            _snackbarMessage.value = "Playlist \"$clean\" created"
        }
    }

    fun createPlaylist(name: String, initialTrackId: String?) {
        createPlaylist(name, listOfNotNull(initialTrackId))
    }

    fun addTrackToPlaylist(playlistId: Long, trackId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = db.playlistDao().getTrackIdsForPlaylistOnce(playlistId)
            if (trackId !in existing) {
                db.playlistDao().addTrackToPlaylist(PlaylistTrackCrossRef(playlistId, trackId, existing.size))
            }
            refreshPlaylistTrackMap()
            _snackbarMessage.value = "Added to playlist"
        }
    }

    fun applyPlaylistsForTracks(
        trackIds: List<String>,
        selectedPlaylistIds: Set<Long>,
        syncRemovalsForSingleTrack: Boolean = false
    ) {
        if (trackIds.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val allPls = db.playlistDao().getPlaylistsOnce()
            allPls.forEach { pl ->
                val existing = db.playlistDao().getTrackIdsForPlaylistOnce(pl.id)
                if (pl.id in selectedPlaylistIds) {
                    var nextOrder = existing.size
                    val toInsert = trackIds.filter { it !in existing }.map { tid ->
                        PlaylistTrackCrossRef(pl.id, tid, nextOrder++)
                    }
                    if (toInsert.isNotEmpty()) {
                        db.playlistDao().addTracksToPlaylist(toInsert)
                    }
                } else if (syncRemovalsForSingleTrack && trackIds.size == 1 && trackIds.first() in existing) {
                    db.playlistDao().removeTrackFromPlaylist(pl.id, trackIds.first())
                }
            }
            refreshPlaylistTrackMap()
            _snackbarMessage.value = if (trackIds.size == 1) {
                "Updated playlist memberships"
            } else {
                "Added ${trackIds.size} tracks to ${selectedPlaylistIds.size} playlist(s)"
            }
        }
    }

    fun moveTracksInPlaylist(playlistId: Long, trackIds: Set<String>, toTop: Boolean) {
        if (trackIds.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val current = db.playlistDao().getTrackIdsForPlaylistOnce(playlistId)
            val moving = current.filter { it in trackIds }
            val remaining = current.filterNot { it in trackIds }
            val reordered = if (toTop) moving + remaining else remaining + moving
            db.playlistDao().clearPlaylistTracks(playlistId)
            db.playlistDao().addTracksToPlaylist(
                reordered.mapIndexed { idx, tid -> PlaylistTrackCrossRef(playlistId, tid, idx) }
            )
            refreshPlaylistTrackMap()
            _snackbarMessage.value = "Moved ${moving.size} track(s) to ${if (toTop) "top" else "bottom"}"
        }
    }

    fun removeTracksFromPlaylist(playlistId: Long, trackIds: Set<String>) {
        if (trackIds.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            trackIds.forEach { tid -> db.playlistDao().removeTrackFromPlaylist(playlistId, tid) }
            refreshPlaylistTrackMap()
            _snackbarMessage.value = "Removed ${trackIds.size} track(s) from playlist"
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            db.playlistDao().deletePlaylist(playlistId)
            refreshPlaylistTrackMap()
        }
    }

    fun refreshPlaylistTrackMap() {
        viewModelScope.launch(Dispatchers.IO) {
            val pls = db.playlistDao().getPlaylistsOnce()
            val map = pls.associate { it.id to db.playlistDao().getTrackIdsForPlaylistOnce(it.id) }
            _selectedPlaylistTrackIds.value = map
        }
    }

    // ---- Hard Blacklist, Linked Tracks & Guardrails ----
    fun blacklistTrack(track: TrackEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            db.blacklistDao().upsert(
                BlacklistEntity(
                    entryKey = "TRACK:${track.id}",
                    type = "TRACK",
                    label = "${track.title} — ${track.artist}"
                )
            )
            _snackbarMessage.value = "Blacklisted \"${track.title}\" from mixes & shuffle"
        }
    }

    fun blacklistArtist(artist: String) {
        val clean = artist.trim()
        if (clean.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            db.blacklistDao().upsert(
                BlacklistEntity(
                    entryKey = "ARTIST:${clean.lowercase()}",
                    type = "ARTIST",
                    label = clean
                )
            )
            _snackbarMessage.value = "Blacklisted artist \"$clean\" from mixes & shuffle"
        }
    }

    fun removeBlacklistEntry(entryKey: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.blacklistDao().delete(entryKey)
            _snackbarMessage.value = "Removed from blacklist"
        }
    }

    fun toggleLinkTracks(firstTrackId: String, secondTrackId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = db.linkedTrackDao().getAllPairsOnce()
            val alreadyLinked = existing.any { it.firstTrackId == firstTrackId && it.secondTrackId == secondTrackId }
            if (alreadyLinked) {
                db.linkedTrackDao().unlinkTrack(firstTrackId)
                _snackbarMessage.value = "Unlinked joined songs"
            } else {
                db.linkedTrackDao().upsert(LinkedTrackPairEntity(firstTrackId, secondTrackId))
                _snackbarMessage.value = "Joined songs — they will stay consecutive even on shuffle"
            }
        }
    }

    fun setIncognitoHistoryOff(enabled: Boolean) {
        viewModelScope.launch { container.prefs.setIncognitoHistoryOff(enabled) }
        _snackbarMessage.value = if (enabled) "Incognito History ON (plays won't be counted)" else "Listening History counting resumed"
    }

    fun setNoAutoPlayOnBluetooth(enabled: Boolean) {
        viewModelScope.launch { container.prefs.setNoAutoPlayOnBluetooth(enabled) }
    }

    fun setContextAwareCrossfade(enabled: Boolean) {
        viewModelScope.launch { container.prefs.setContextAwareCrossfade(enabled) }
    }

    fun selectExternalDevice(deviceId: Int?) {
        controller.selectExternalDevice(deviceId)
    }

    // ---- Audio & EQ / Experimental Dual-Output Sync ----
    fun runOneTapAutoSync() {
        if (_autoSyncRunning.value) return
        if (testClickRunning.value) controller.stopSyncTestClick()
        viewModelScope.launch {
            _autoSyncRunning.value = true
            val res = controller.runMicAutoSync()
            _lastAutoSyncResult.value = res
            _autoSyncRunning.value = false
            _snackbarMessage.value = res.statusMessage
        }
    }

    fun playSyncTestClick() {
        if (_autoSyncRunning.value) return
        controller.toggleSyncTestClick()
    }

    fun runRoomResponseCalibration() {
        if (_roomCalRunning.value) return
        viewModelScope.launch {
            _roomCalRunning.value = true
            val res = controller.runRoomCalibration()
            _lastRoomCalResult.value = res
            _roomCalRunning.value = false
            _snackbarMessage.value = "Room calibration ready (${res.confidencePercent}% confidence)"
        }
    }

    fun applyEqPreset(isSoundbarBus: Boolean, preset: EqPreset) {
        controller.updateAudioConfig { cfg ->
            if (isSoundbarBus) {
                cfg.copy(eqEnabled = true, soundbarEqBands = preset.bands10Db, soundbarEqPresetId = preset.id)
            } else {
                cfg.copy(eqEnabled = true, speakerEqBands = preset.bands10Db, speakerEqPresetId = preset.id)
            }
        }
    }

    fun updateEqBand(isSoundbarBus: Boolean, bandIndex10: Int, gainDb: Float) {
        val clamped = gainDb.coerceIn(-12f, 12f)
        controller.updateAudioConfig { cfg ->
            val current = (if (isSoundbarBus) cfg.soundbarEqBands else cfg.speakerEqBands).toMutableList()
            if (bandIndex10 in current.indices) current[bandIndex10] = clamped
            if (isSoundbarBus) cfg.copy(eqEnabled = true, soundbarEqBands = current, soundbarEqPresetId = "custom")
            else cfg.copy(eqEnabled = true, speakerEqBands = current, speakerEqPresetId = "custom")
        }
    }

    fun saveCustomEqPreset(name: String, bands: List<Float>) {
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val id = "custom_${System.currentTimeMillis()}"
            db.eqPresetDao().upsert(CustomEqPresetEntity(id, clean, bands.joinToString(",")))
            _snackbarMessage.value = "Saved EQ preset \"$clean\""
        }
    }

    fun setEqMode(mode: EqMode) {
        controller.updateAudioConfig { it.copy(eqMode = mode) }
    }

    // ---- Sonic Lab Controls ----
    fun updateAcousticSpace(transform: (AcousticSpaceState) -> AcousticSpaceState) {
        controller.updateAudioConfig { cfg ->
            cfg.copy(acousticSpace = transform(cfg.acousticSpace))
        }
    }

    fun saveRoomPreset(state: AcousticSpaceState, name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.roomPresetDao().upsert(
                RoomPresetEntity(
                    name = name.trim().ifBlank { "Custom Room" },
                    tabletX = state.tabletX,
                    tabletY = state.tabletY,
                    soundbarX = state.soundbarX,
                    soundbarY = state.soundbarY,
                    listenerX = state.listenerX,
                    listenerY = state.listenerY,
                    stereoWidth = state.stereoWidth
                )
            )
            _snackbarMessage.value = "Saved room preset \"$name\""
        }
    }

    fun updateStemRouting(transform: (StemRoutingState) -> StemRoutingState) {
        controller.updateAudioConfig { it.copy(stemRouting = transform(it.stemRouting)) }
    }

    fun swapStemRoles() {
        updateStemRouting { s ->
            s.copy(
                enabled = true,
                vocalsToSpeaker = s.vocalsToSoundbar,
                vocalsToSoundbar = s.vocalsToSpeaker,
                drumsToSpeaker = s.drumsToSoundbar,
                drumsToSoundbar = s.drumsToSpeaker,
                bassToSpeaker = s.bassToSoundbar,
                bassToSoundbar = s.bassToSpeaker,
                melodyToSpeaker = s.melodyToSoundbar,
                melodyToSoundbar = s.melodyToSpeaker
            )
        }
    }

    fun toggleKaraokeMode() {
        val nextKaraoke = !audioConfig.value.stemRouting.karaokeMode
        updateStemRouting { it.copy(enabled = true, karaokeMode = nextKaraoke) }
        if (nextKaraoke) {
            _selectedTab.value = NavTab.NOW_PLAYING
            _snackbarMessage.value = "Karaoke Mode ON — Vocals muted, synced lyrics ready"
        }
    }

    fun setMoodDsp(mode: MoodDspMode) {
        controller.updateAudioConfig { it.copy(moodDspMode = mode) }
    }

    // ---- Blind A/B Listening Lab ----
    fun startBlindAbTest(presetA: EqPreset, presetB: EqPreset) {
        val swap = Random.nextBoolean()
        _blindAb.value = BlindAbState(
            active = true,
            presetAName = presetA.name,
            presetBName = presetB.name,
            hiddenSwap = swap,
            listeningSlot = "A",
            revealedWinner = null
        )
        applyBlindSlot("A", presetA, presetB, swap)
    }

    fun switchBlindSlot(slot: String, presetA: EqPreset, presetB: EqPreset) {
        val st = _blindAb.value
        _blindAb.value = st.copy(listeningSlot = slot)
        applyBlindSlot(slot, presetA, presetB, st.hiddenSwap)
    }

    fun revealBlindWinner(preferredSlot: String) {
        val st = _blindAb.value
        val winnerName = if ((preferredSlot == "A") xor st.hiddenSwap) st.presetAName else st.presetBName
        _blindAb.value = st.copy(revealedWinner = "You preferred Slot $preferredSlot -> $winnerName!")
    }

    private fun applyBlindSlot(slot: String, presetA: EqPreset, presetB: EqPreset, swap: Boolean) {
        val chosen = if ((slot == "A") xor swap) presetA else presetB
        val mean = chosen.bands10Db.average().toFloat()
        val matched = chosen.bands10Db.map { (it - mean).coerceIn(-12f, 12f) }
        controller.updateAudioConfig {
            it.copy(eqEnabled = true, speakerEqBands = matched, soundbarEqBands = matched)
        }
    }

    // ---- Phone QR Remote ----
    fun togglePhoneRemote() {
        if (phoneRemoteServer.status.value.running) {
            phoneRemoteServer.stop()
        } else {
            phoneRemoteServer.start()
        }
    }

    // ---- Smart Light UDP Sync ----
    fun toggleSmartLightSync(hostIp: String, noFlashSafe: Boolean) {
        viewModelScope.launch { container.prefs.saveWledConfig(hostIp, noFlashSafe) }
        if (container.wledController.state.value.enabled) {
            container.wledController.stop()
        } else {
            container.wledController.configureAndStart(hostIp, noFlashSafe) {
                playbackState.value.dynamicAccentArgb ?: android.graphics.Color.parseColor("#38BDF8")
            }
        }
    }

    fun setPreferOfficialCovers(enabled: Boolean) {
        viewModelScope.launch { container.prefs.setPreferOfficialCovers(enabled) }
    }

    fun setHideSingles(enabled: Boolean) {
        viewModelScope.launch { container.prefs.setHideSingles(enabled) }
    }

    fun toggleExcludedFolder(folder: String) {
        viewModelScope.launch {
            container.prefs.toggleExcludedFolder(folder)
            rescanLibrary()
        }
    }

    // ---- 1-Tap Backup & Restore (.json) + M3U8 Playlists + Wrapped PNG Share ----
    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            val res = container.backupManager.exportBackupJson(uri)
            _snackbarMessage.value = res.getOrElse { "Backup failed: ${it.localizedMessage}" }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            val res = container.backupManager.importBackupAuto(uri)
            refreshPlaylistTrackMap()
            _snackbarMessage.value = res.getOrElse { "Restore failed: ${it.localizedMessage}" }
        }
    }

    fun exportPlaylistM3u(playlistId: Long, uri: Uri) {
        viewModelScope.launch {
            val res = container.backupManager.exportPlaylistM3u(playlistId, uri)
            _snackbarMessage.value = res.getOrElse { "M3U export failed: ${it.localizedMessage}" }
        }
    }

    fun importPlaylistM3u(uri: Uri, fallbackName: String = "Imported M3U") {
        viewModelScope.launch {
            val res = container.backupManager.importPlaylistM3u(uri, fallbackName)
            refreshPlaylistTrackMap()
            _snackbarMessage.value = res.getOrElse { "M3U import failed: ${it.localizedMessage}" }
        }
    }

    fun exportWrappedPngAndShare(onReadyUri: (Uri) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val report = wrappedReport.value
            val uri = WrappedAnalyticsEngine.exportShareablePng(getApplication(), report)
            withContext(Dispatchers.Main) {
                onReadyUri(uri)
            }
        }
    }

    override fun onCleared() {
        phoneRemoteServer.stop()
        container.wledController.stop()
        super.onCleared()
    }
}
