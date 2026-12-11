package com.example.service

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.example.audio.AbLoopState
import com.example.audio.AudioDiagnostics
import com.example.audio.AudioTelemetryBus
import com.example.audio.AutoSyncResult
import com.example.audio.DualAudioConfig
import com.example.audio.DualOutputAudioEngine
import com.example.audio.EqPreset
import com.example.audio.MoodDspMode
import com.example.audio.PlaybackContextType
import com.example.audio.RepeatMode
import com.example.audio.RoomCalibrationResult
import com.example.audio.ShuffleMode
import com.example.audio.SleepTimerMode
import com.example.data.cleaner.MetadataCleaner
import com.example.data.db.BluetoothProfileEntity
import com.example.data.db.DualSyncDatabase
import com.example.data.db.ListeningSessionEntity
import com.example.data.db.LyricTranslationEntity
import com.example.data.db.LyricsEntity
import com.example.data.db.SavedQueueEntity
import com.example.data.db.TrackAudioMemoryEntity
import com.example.data.db.TrackBookmarkEntity
import com.example.data.db.TrackEntity
import com.example.data.network.LrcParser
import com.example.data.network.LyricCandidate
import com.example.data.network.MetadataEnrichmentService
import com.example.data.prefs.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import kotlin.math.abs

data class PendingQueueReplace(
    val tracks: List<TrackEntity>,
    val startIndex: Int,
    val contextType: PlaybackContextType
)

data class PlaybackUiState(
    val currentTrack: TrackEntity? = null,
    val queue: List<TrackEntity> = emptyList(),
    val queueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val smartShuffle: Boolean = false,
    val shuffleMode: ShuffleMode = ShuffleMode.OFF,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val repeatTargetCount: Int = 1,
    val repeatRemainingCount: Int = 0,
    val oneTrackStop: Boolean = false,
    val playbackContext: PlaybackContextType = PlaybackContextType.SONGS,
    val activeFolderPath: String? = null,
    val activeQueueId: String = DualSyncController.QUEUE_ID_MAIN,
    val activeQueueName: String = "Main",
    val queueLocked: Boolean = false,
    val pendingQueueReplace: PendingQueueReplace? = null,
    val currentTrackBookmarkMs: Long? = null,
    val abLoop: AbLoopState = AbLoopState(),
    val sleepTimerMode: SleepTimerMode = SleepTimerMode.OFF,
    val sleepTimerRemainingSec: Int = 0,
    val sleepTracksRemaining: Int = 0,
    val dynamicAccentArgb: Int? = null
)

/**
 * Pure helper functions for Play Next stacking ("Insert After Latest") and queue reordering,
 * cleanly isolated so they can be verified by fast JVM unit tests.
 */
object QueueStackingLogic {
    /**
     * Computes the insertion index and updated stacking offset when tapping "Play Next".
     * Tapping "Play Next" on Song A then Song B inserts A at currentIndex+1 and B at currentIndex+2
     * so they play in the exact order tapped: Current -> A -> B.
     */
    fun computePlayNextInsert(
        currentIndex: Int,
        stackedCount: Int,
        queueSize: Int
    ): Pair<Int, Int> {
        val base = currentIndex.coerceAtLeast(0)
        val insertIdx = (base + 1 + stackedCount.coerceAtLeast(0)).coerceIn(0, queueSize)
        return insertIdx to (stackedCount.coerceAtLeast(0) + 1)
    }

    /**
     * Reorders [queue] by moving item at [fromIndex] to [toIndex] while keeping [currentIndex]
     * pointing to the exact same actively playing track.
     */
    fun <T> reorderPreservingActive(
        queue: List<T>,
        currentIndex: Int,
        fromIndex: Int,
        toIndex: Int
    ): Pair<List<T>, Int> {
        if (fromIndex !in queue.indices || toIndex !in queue.indices || fromIndex == toIndex) {
            return queue to currentIndex
        }
        val mutable = queue.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        val nextCurrent = when {
            currentIndex == fromIndex -> toIndex
            fromIndex < currentIndex && toIndex >= currentIndex -> currentIndex - 1
            fromIndex > currentIndex && toIndex <= currentIndex -> currentIndex + 1
            else -> currentIndex
        }
        return mutable to nextCurrent
    }
}

/**
 * Single source of truth for Ayora local playback, multiple persistent named queues,
 * Play Next stacking, drag-to-reorder, Continuous Folder Play, Smart Sweet Fades,
 * Per-Track Audio Memory, Fisher-Yates shuffle, listening-session logging,
 * Sleep Timer fade-out, bookmarks, and synced lyrics + tap-to-sync editing.
 */
class DualSyncController(
    private val context: Context,
    private val db: DualSyncDatabase,
    private val prefs: UserPreferencesRepository,
    val audioEngine: DualOutputAudioEngine,
    private val enrichment: MetadataEnrichmentService
) {
    companion object {
        private const val TAG = "AyoraController"
        const val QUEUE_ID_MAIN = "main"
        const val QUEUE_ID_LATE_NIGHT = "late_night_iem"
        const val QUEUE_ID_PARTY = "party_mix"
        private const val LONG_TRACK_BOOKMARK_THRESHOLD_MS = 600_000L // 10 min
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val telemetry: AudioTelemetryBus get() = audioEngine.telemetry
    val diagnostics: StateFlow<AudioDiagnostics> get() = audioEngine.diagnostics
    val autoSyncLiveStatus: StateFlow<String> get() = audioEngine.autoSyncLiveStatus
    val autoSyncMicDb: StateFlow<Float> get() = audioEngine.autoSyncMicDb
    val calibrationClickPlaying: StateFlow<Boolean> get() = audioEngine.calibrationClickPlaying

    @Volatile var onStatusMessage: ((String) -> Unit)? = null

    private val _playbackState = MutableStateFlow(PlaybackUiState())
    val playbackState: StateFlow<PlaybackUiState> = _playbackState.asStateFlow()

    private val _audioConfig = MutableStateFlow(DualAudioConfig())
    val audioConfig: StateFlow<DualAudioConfig> = _audioConfig.asStateFlow()

    private val _currentTrackMemory = MutableStateFlow<TrackAudioMemoryEntity?>(null)
    val currentTrackMemory: StateFlow<TrackAudioMemoryEntity?> = _currentTrackMemory.asStateFlow()

    private val _currentLyrics = MutableStateFlow<LyricsEntity?>(null)
    val currentLyrics: StateFlow<LyricsEntity?> = _currentLyrics.asStateFlow()

    private val _lyricCandidates = MutableStateFlow<List<LyricCandidate>>(emptyList())
    val lyricCandidates: StateFlow<List<LyricCandidate>> = _lyricCandidates.asStateFlow()

    private val _lyricsLoading = MutableStateFlow(false)
    val lyricsLoading: StateFlow<Boolean> = _lyricsLoading.asStateFlow()

    private val _translatedLines = MutableStateFlow<List<String>>(emptyList())
    val translatedLines: StateFlow<List<String>> = _translatedLines.asStateFlow()

    private val _translationLoading = MutableStateFlow(false)
    val translationLoading: StateFlow<Boolean> = _translationLoading.asStateFlow()

    private val _activeTranslationLang = MutableStateFlow<String?>(null)
    val activeTranslationLang: StateFlow<String?> = _activeTranslationLang.asStateFlow()

    // Cached preferences & guardrails
    @Volatile private var incognitoHistoryOff: Boolean = false
    @Volatile private var noAutoPlayOnBluetooth: Boolean = true
    @Volatile private var contextAwareCrossfadeEnabled: Boolean = true
    @Volatile private var sweetFadesEnabled: Boolean = true
    @Volatile private var continuousFolderPlay: Boolean = true
    @Volatile private var sleepFadeSeconds: Int = 45
    @Volatile private var linkedPairsMap: Map<String, String> = emptyMap()
    @Volatile private var blacklistedTrackIds: Set<String> = emptySet()
    @Volatile private var blacklistedArtists: Set<String> = emptySet()

    // Play Next "Insert After Latest" stacking counter (reset whenever active track changes)
    @Volatile private var playNextStackedCount: Int = 0
    @Volatile private var endTrimAdvanceTriggeredForTrackId: String? = null
    @Volatile private var sweetFadeAdvanceTriggeredForTrackId: String? = null
    @Volatile private var lastAppliedMemoryTrackId: String? = null

    // No-repeat Fisher-Yates / Album shuffle deck (queue indices)
    private var shuffleDeck: List<Int> = emptyList()
    private var shuffleDeckCursor: Int = 0

    private var sessionTrackId: String? = null
    private var sessionStartWallMs: Long = 0L
    private var sessionAccumulatedMs: Long = 0L
    private var lastTickMs: Long = 0L
    private var lastBookmarkAutoSaveMs: Long = 0L
    private var sleepTimerJob: Job? = null
    private var saveProfileJob: Job? = null

    init {
        audioEngine.onTrackCompleted = {
            scope.launch { handleTrackCompleted() }
        }
        audioEngine.onPlaybackError = { errMsg ->
            onStatusMessage?.invoke(errMsg)
        }
        audioEngine.onExternalDeviceChanged = { name, addr, connected, isWiredOrUsb ->
            scope.launch(Dispatchers.IO) {
                if (connected && name.isNotBlank()) {
                    loadExternalProfileOrDefault(name, addr, isWiredOrUsb)
                }
            }
        }

        // Observe preference guardrails continuously
        scope.launch {
            prefs.prefsFlow.collect { p ->
                incognitoHistoryOff = p.incognitoHistoryOff
                noAutoPlayOnBluetooth = p.noAutoPlayOnBluetooth
                contextAwareCrossfadeEnabled = p.contextAwareCrossfade
                sweetFadesEnabled = p.sweetFadesEnabled
                continuousFolderPlay = p.continuousFolderPlay
                sleepFadeSeconds = p.sleepFadeSeconds.coerceIn(15, 90)
                if (_audioConfig.value.dualOutputModeEnabled != p.dualOutputModeEnabled) {
                    updateAudioConfig { it.copy(dualOutputModeEnabled = p.dualOutputModeEnabled) }
                }
            }
        }

        // Observe Linked Track pairs & Hard Blacklist
        scope.launch(Dispatchers.IO) {
            db.linkedTrackDao().observeAllPairs().collect { pairs ->
                linkedPairsMap = pairs.associate { it.firstTrackId to it.secondTrackId }
                val st = _playbackState.value
                if (st.shuffleMode != ShuffleMode.OFF && st.queue.isNotEmpty()) {
                    rebuildShuffleDeck(st.queue, st.queueIndex, st.shuffleMode)
                }
            }
        }
        scope.launch(Dispatchers.IO) {
            db.blacklistDao().observeAll().collect { entries ->
                blacklistedTrackIds = entries
                    .filter { it.type == "TRACK" }
                    .map { it.entryKey.removePrefix("TRACK:") }
                    .toHashSet()
                blacklistedArtists = entries
                    .filter { it.type == "ARTIST" }
                    .map { it.entryKey.removePrefix("ARTIST:").lowercase() }
                    .toHashSet()
            }
        }

        // Mirror engine playing state + run lightweight session timer
        scope.launch {
            audioEngine.isPlaying.collect { playing ->
                _playbackState.update { it.copy(isPlaying = playing) }
                if (playing) {
                    lastTickMs = System.currentTimeMillis()
                    ensureMediaServiceRunning()
                } else {
                    flushCurrentListeningSession(completed = false)
                    autoSaveBookmarkIfEligible(force = true)
                    persistPlaybackSnapshot()
                }
                updateWidgetAndNotification()
            }
        }

        // Smooth 400 ms monitor for Per-Track End Trim, Smart Sweet Fades, Bookmarks & Listening Time
        scope.launch {
            while (isActive) {
                delay(400L)
                if (_playbackState.value.isPlaying) {
                    val now = System.currentTimeMillis()
                    if (lastTickMs > 0L) {
                        sessionAccumulatedMs += (now - lastTickMs).coerceIn(0L, 5000L)
                    }
                    lastTickMs = now

                    // Periodic bookmark save every ~15s
                    if (now - lastBookmarkAutoSaveMs >= 15_000L) {
                        autoSaveBookmarkIfEligible(force = false)
                        lastBookmarkAutoSaveMs = now
                    }

                    val st = _playbackState.value
                    val cur = st.currentTrack ?: continue
                    val posMs = telemetry.positionMs.get()

                    // 1. Per-Track Audio Memory: End Trim check
                    val mem = _currentTrackMemory.value
                    if (mem != null && mem.trackId == cur.id && mem.endTrimMs > 5_000L &&
                        mem.endTrimMs < cur.durationMs - 1_500L &&
                        endTrimAdvanceTriggeredForTrackId != cur.id
                    ) {
                        val remToTrim = mem.endTrimMs - posMs
                        if (remToTrim in 1L..2500L && st.sleepTimerMode == SleepTimerMode.OFF) {
                            val t = (remToTrim / 2500f).coerceIn(0f, 1f)
                            audioEngine.setFadeGain((0.15f + 0.85f * t).coerceIn(0.15f, 1f))
                        }
                        if (posMs >= mem.endTrimMs) {
                            endTrimAdvanceTriggeredForTrackId = cur.id
                            handleTrackCompleted()
                            continue
                        }
                    }

                    // 2. Smart "Sweet Fades" (outro/silence-aware crossfade, auto-gapless for Albums)
                    val cfg = _audioConfig.value
                    val isAlbumGapless = st.playbackContext == PlaybackContextType.ALBUM &&
                        (contextAwareCrossfadeEnabled || sweetFadesEnabled)
                    val cfSec = when {
                        cfg.smartAutomix12s -> 12
                        cfg.crossfadeSeconds > 0 -> cfg.crossfadeSeconds
                        sweetFadesEnabled && !isAlbumGapless -> 6
                        else -> 0
                    }
                    val crossfadeAllowed = cfSec > 0 && (cfg.smartAutomix12s || !isAlbumGapless)

                    if (crossfadeAllowed && cur.durationMs > 25_000L && st.sleepTimerMode == SleepTimerMode.OFF) {
                        val remMs = cur.durationMs - posMs
                        val cfMs = cfSec * 1000L
                        val rms = telemetry.rmsLevel

                        // Outro/silence detector: if we are inside the last 5.5s and energy drops near silence,
                        // glide out and seamlessly start the next track without awkward dead air.
                        val quietOutroDetected = sweetFadesEnabled &&
                            remMs in 800L..5500L &&
                            rms < 0.032f &&
                            sweetFadeAdvanceTriggeredForTrackId != cur.id &&
                            st.queue.size > 1 &&
                            st.repeatMode != RepeatMode.ONE

                        if (quietOutroDetected) {
                            sweetFadeAdvanceTriggeredForTrackId = cur.id
                            audioEngine.setFadeGain(0.2f)
                            handleTrackCompleted()
                            continue
                        }

                        if (remMs in 1..cfMs) {
                            val t = (remMs.toFloat() / cfMs).coerceIn(0f, 1f)
                            val gain = (0.14f + 0.86f * kotlin.math.sin(t * (Math.PI / 2.0)).toFloat()).coerceIn(0.14f, 1f)
                            audioEngine.setFadeGain(gain)
                            if (cfg.smartAutomix12s && remMs <= 1200L && st.queue.size > 1 &&
                                sweetFadeAdvanceTriggeredForTrackId != cur.id
                            ) {
                                sweetFadeAdvanceTriggeredForTrackId = cur.id
                                handleTrackCompleted()
                            }
                        } else {
                            audioEngine.setFadeGain(1.0f)
                        }
                    } else if (st.sleepTimerMode == SleepTimerMode.OFF) {
                        audioEngine.setFadeGain(1.0f)
                    }
                }
            }
        }
    }

    fun shouldBlockBluetoothAutoPlay(): Boolean {
        if (!noAutoPlayOnBluetooth) return false
        if (_playbackState.value.isPlaying) return false
        val sinceAttach = SystemClock.elapsedRealtime() - audioEngine.lastExternalAttachElapsedMs
        return sinceAttach in 0L..4500L
    }

    fun selectExternalDevice(deviceId: Int?) {
        updateAudioConfig { it.copy(selectedExternalDeviceId = deviceId) }
        audioEngine.selectExternalDevice(deviceId)
    }

    suspend fun restoreSavedState(allTracks: List<TrackEntity>) {
        if (allTracks.isEmpty()) return
        val saved = prefs.prefsFlow.first()

        // Ensure default persistent named queues exist in Room
        ensureDefaultQueuesSeeded(allTracks, saved.lastQueueIds)

        updateAudioConfig {
            it.copy(
                dualOutputModeEnabled = saved.dualOutputModeEnabled,
                delayMs = saved.delayMs,
                speakerVolume = saved.speakerVolume,
                soundbarVolume = saved.soundbarVolume,
                crossfadeSeconds = saved.crossfadeSeconds,
                gaplessEnabled = saved.gaplessEnabled,
                replayGainEnabled = saved.replayGainEnabled,
                forceSpeakerSplitAlarmStream = saved.forceSpeakerSplitAlarmStream,
                smartAutomix12s = saved.smartAutomix12s,
                binauralCrossfeedEnabled = saved.binauralCrossfeedEnabled
            )
        }

        val diag = diagnostics.value
        if (diag.externalConnected && diag.externalRoutedName.isNotBlank()) {
            loadExternalProfileOrDefault(
                name = diag.externalRoutedName,
                address = diag.externalDeviceAddress,
                isWiredOrUsb = diag.isExternalWiredOrUsb
            )
        }

        val trackMap = allTracks.associateBy { it.id }
        val savedQueues = db.savedQueueDao().getAllQueuesOnce()
        val activeSaved = savedQueues.firstOrNull { it.id == saved.activeQueueId }
            ?: savedQueues.firstOrNull { it.id == QUEUE_ID_MAIN }
            ?: savedQueues.firstOrNull()

        val queueIdsFromSaved = activeSaved?.trackIdsCsv
            ?.split("|")
            ?.filter { it.isNotBlank() }
            .orEmpty()

        val restoredQueue = queueIdsFromSaved.mapNotNull { trackMap[it] }
            .ifEmpty { saved.lastQueueIds.mapNotNull { trackMap[it] } }
            .ifEmpty { allTracks }

        val targetTrack = trackMap[activeSaved?.currentTrackId.orEmpty()]
            ?: trackMap[saved.lastTrackId]
            ?: restoredQueue.getOrNull(activeSaved?.currentIndex ?: 0)
            ?: restoredQueue.first()
        val idx = restoredQueue.indexOfFirst { it.id == targetTrack.id }.coerceAtLeast(0)
        val shuffleMode = if (saved.smartShuffle) ShuffleMode.TRACKS else ShuffleMode.OFF
        val bookmark = db.trackBookmarkDao().getBookmark(targetTrack.id)
        val memory = db.trackAudioMemoryDao().getForTrack(targetTrack.id)
        _currentTrackMemory.value = memory

        _playbackState.update {
            it.copy(
                currentTrack = targetTrack,
                queue = restoredQueue,
                queueIndex = idx,
                smartShuffle = shuffleMode != ShuffleMode.OFF,
                shuffleMode = shuffleMode,
                repeatMode = RepeatMode.entries.getOrElse(saved.repeatModeOrdinal) { RepeatMode.OFF },
                activeQueueId = activeSaved?.id ?: QUEUE_ID_MAIN,
                activeQueueName = activeSaved?.name ?: "Main",
                queueLocked = activeSaved?.isLocked ?: false,
                currentTrackBookmarkMs = bookmark?.positionMs
            )
        }
        if (shuffleMode != ShuffleMode.OFF) {
            rebuildShuffleDeck(restoredQueue, idx, shuffleMode)
        }

        val rawPos = bookmark?.positionMs
            ?: activeSaved?.positionMs?.takeIf { it > 0L }
            ?: saved.lastPositionMs
        val startPos = rawPos.coerceIn(0L, (targetTrack.durationMs - 2000L).coerceAtLeast(0L))

        applyTrackAudioMemory(targetTrack, memory)
        loadTrackIntoAudioEngine(
            track = targetTrack,
            autoPlay = false,
            startPositionMs = startPos
        )
        loadLyricsForTrack(targetTrack)
    }

    private suspend fun loadTrackIntoAudioEngine(
        track: TrackEntity,
        autoPlay: Boolean,
        startPositionMs: Long
    ) {
        audioEngine.loadTrack(
            uri = track.contentUri,
            durationMs = track.durationMs,
            replayGainDb = track.replayGainDb,
            claimedLossless = track.formatBadge.contains("FLAC", true),
            autoPlay = autoPlay,
            startPositionMs = startPositionMs
        )
    }

    private suspend fun ensureDefaultQueuesSeeded(allTracks: List<TrackEntity>, lastIds: List<String>) {
        val existing = db.savedQueueDao().getAllQueuesOnce()
        if (existing.none { it.id == QUEUE_ID_MAIN }) {
            // Migrate legacy "music" queue if present
            val legacyMusic = existing.firstOrNull { it.id == "music" }
            val ids = legacyMusic?.trackIdsCsv?.takeIf { it.isNotBlank() }
                ?: lastIds.ifEmpty { allTracks.take(150).map { it.id } }.joinToString("|")
            db.savedQueueDao().upsert(
                SavedQueueEntity(
                    id = QUEUE_ID_MAIN,
                    name = "Main",
                    trackIdsCsv = ids,
                    currentIndex = legacyMusic?.currentIndex ?: 0,
                    positionMs = legacyMusic?.positionMs ?: 0L,
                    currentTrackId = legacyMusic?.currentTrackId ?: "",
                    isLocked = legacyMusic?.isLocked ?: false
                )
            )
            if (legacyMusic != null) db.savedQueueDao().delete("music")
        }
        if (existing.none { it.id == QUEUE_ID_LATE_NIGHT }) {
            val chillTracks = allTracks
                .filter { !it.isBuiltIn && it.bpm <= 108 }
                .ifEmpty { allTracks.take(20) }
                .take(35)
            db.savedQueueDao().upsert(
                SavedQueueEntity(
                    id = QUEUE_ID_LATE_NIGHT,
                    name = "Late Night IEM",
                    trackIdsCsv = chillTracks.map { it.id }.joinToString("|"),
                    currentIndex = 0,
                    positionMs = 0L,
                    currentTrackId = chillTracks.firstOrNull()?.id.orEmpty(),
                    isLocked = false
                )
            )
        }
        if (existing.none { it.id == QUEUE_ID_PARTY }) {
            val upbeatTracks = allTracks
                .filter { !it.isBuiltIn && it.bpm >= 116 }
                .ifEmpty { allTracks.take(20) }
                .take(35)
            db.savedQueueDao().upsert(
                SavedQueueEntity(
                    id = QUEUE_ID_PARTY,
                    name = "Party Mix",
                    trackIdsCsv = upbeatTracks.map { it.id }.joinToString("|"),
                    currentIndex = 0,
                    positionMs = 0L,
                    currentTrackId = upbeatTracks.firstOrNull()?.id.orEmpty(),
                    isLocked = false
                )
            )
        }
    }

    /**
     * Plays a specific folder and enables Continuous Folder Play so finishing the final
     * track automatically transitions into the next folder in alphabetical order.
     */
    fun playFolderContinuous(
        folderPath: String,
        allTracks: List<TrackEntity>,
        startTrackId: String? = null
    ) {
        val folderTracks = allTracks
            .filter { it.folderPath == folderPath }
            .sortedBy { it.title.lowercase() }
        if (folderTracks.isEmpty()) return
        val startIdx = startTrackId?.let { id ->
            folderTracks.indexOfFirst { it.id == id }.takeIf { it >= 0 }
        } ?: 0
        _playbackState.update { it.copy(activeFolderPath = folderPath) }
        playTrackList(folderTracks, startIdx, PlaybackContextType.FOLDER, bypassLock = true)
    }

    fun playTrackList(
        tracks: List<TrackEntity>,
        startIndex: Int = 0,
        contextType: PlaybackContextType = PlaybackContextType.SONGS,
        bypassLock: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        val currentState = _playbackState.value

        val sameQueue = currentState.queue.size == tracks.size &&
            currentState.queue.indices.all { currentState.queue[it].id == tracks[it].id }
        if (currentState.queueLocked && !bypassLock && currentState.queue.isNotEmpty() && !sameQueue) {
            _playbackState.update {
                it.copy(pendingQueueReplace = PendingQueueReplace(tracks, safeIdx, contextType))
            }
            return
        }

        val track = tracks[safeIdx]
        playNextStackedCount = 0
        endTrimAdvanceTriggeredForTrackId = null
        sweetFadeAdvanceTriggeredForTrackId = null

        scope.launch {
            flushCurrentListeningSession(completed = false)
            autoSaveBookmarkIfEligible(force = true)

            val bookmark = db.trackBookmarkDao().getBookmark(track.id)
            val memory = db.trackAudioMemoryDao().getForTrack(track.id)
            _currentTrackMemory.value = memory

            val introStart = memory?.skipIntroMs
                ?.takeIf { it in 1_000L..(track.durationMs - 4_000L).coerceAtLeast(1_000L) }
                ?: 0L
            val resumePos = bookmark?.positionMs
                ?.takeIf { it in 2000L..(track.durationMs - 3000L).coerceAtLeast(2000L) }
                ?: introStart

            val curRepeatMode = _playbackState.value.repeatMode
            val repeatTarget = _playbackState.value.repeatTargetCount
            val keepShuffle = _playbackState.value.shuffleMode

            _playbackState.update {
                it.copy(
                    currentTrack = track,
                    queue = tracks,
                    queueIndex = safeIdx,
                    playbackContext = contextType,
                    activeFolderPath = if (contextType == PlaybackContextType.FOLDER) track.folderPath else null,
                    pendingQueueReplace = null,
                    currentTrackBookmarkMs = bookmark?.positionMs,
                    repeatRemainingCount = if (curRepeatMode == RepeatMode.REPEAT_N) (repeatTarget - 1).coerceAtLeast(0) else 0,
                    abLoop = AbLoopState()
                )
            }

            if (keepShuffle != ShuffleMode.OFF) {
                if (!sameQueue || shuffleDeck.size != tracks.size) {
                    rebuildShuffleDeck(tracks, safeIdx, keepShuffle)
                } else {
                    val posInDeck = shuffleDeck.indexOf(safeIdx)
                    if (posInDeck >= 0) shuffleDeckCursor = posInDeck
                }
            }

            startNewSessionTracking(track)
            audioEngine.setFadeGain(1.0f)
            audioEngine.updateAbLoop(AbLoopState())
            applyTrackAudioMemory(track, memory)
            loadTrackIntoAudioEngine(
                track = track,
                autoPlay = true,
                startPositionMs = resumePos
            )
            persistPlaybackSnapshot()
            loadLyricsForTrack(track)
            updateWidgetAndNotification()
        }
    }

    private suspend fun applyTrackAudioMemory(track: TrackEntity, memory: TrackAudioMemoryEntity?) {
        val hadPrevMemory = lastAppliedMemoryTrackId != null
        if (memory != null) {
            lastAppliedMemoryTrackId = track.id
            val presetBands = memory.customEqPresetId?.let { pid ->
                EqPreset.BUILT_IN.firstOrNull { it.id == pid }?.bands10Db
                    ?: db.eqPresetDao().getAllOnce().firstOrNull { it.id == pid }?.bandsCsv
                        ?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 10 }
            }
            val parsedMood = memory.customMoodMode?.let { raw ->
                runCatching { MoodDspMode.valueOf(raw) }.getOrNull()
            }
            updateAudioConfig { cfg ->
                cfg.copy(
                    playbackSpeed = memory.customSpeed.coerceIn(0.5f, 2.0f),
                    pitchSemitones = memory.customPitchSemitones.coerceIn(-6f, 6f),
                    eqEnabled = if (presetBands != null) true else cfg.eqEnabled,
                    speakerEqBands = presetBands ?: cfg.speakerEqBands,
                    soundbarEqBands = presetBands ?: cfg.soundbarEqBands,
                    speakerEqPresetId = memory.customEqPresetId ?: cfg.speakerEqPresetId,
                    soundbarEqPresetId = memory.customEqPresetId ?: cfg.soundbarEqPresetId,
                    moodDspMode = parsedMood ?: cfg.moodDspMode
                )
            }
        } else if (hadPrevMemory) {
            // Reset per-track speed/pitch overrides when leaving a track with custom audio memory
            lastAppliedMemoryTrackId = null
            updateAudioConfig { cfg ->
                cfg.copy(
                    playbackSpeed = 1.0f,
                    pitchSemitones = 0f
                )
            }
        }
    }

    fun saveTrackAudioMemory(memory: TrackAudioMemoryEntity) {
        scope.launch(Dispatchers.IO) {
            val normalized = memory.copy(
                skipIntroMs = memory.skipIntroMs.coerceAtLeast(0L),
                endTrimMs = memory.endTrimMs.coerceAtLeast(0L),
                customSpeed = memory.customSpeed.coerceIn(0.5f, 2.0f),
                customPitchSemitones = memory.customPitchSemitones.coerceIn(-6f, 6f),
                updatedAtMs = System.currentTimeMillis()
            )
            db.trackAudioMemoryDao().upsert(normalized)
            val cur = _playbackState.value.currentTrack
            if (cur?.id == normalized.trackId) {
                _currentTrackMemory.value = normalized
                endTrimAdvanceTriggeredForTrackId = null
                applyTrackAudioMemory(cur, normalized)
            }
            onStatusMessage?.invoke("Saved Per-Track Audio Memory")
        }
    }

    fun clearTrackAudioMemory(trackId: String) {
        scope.launch(Dispatchers.IO) {
            db.trackAudioMemoryDao().delete(trackId)
            val cur = _playbackState.value.currentTrack
            if (cur?.id == trackId) {
                _currentTrackMemory.value = null
                applyTrackAudioMemory(cur, null)
            }
            onStatusMessage?.invoke("Cleared Per-Track Audio Memory")
        }
    }

    fun confirmPendingQueueReplace(playNextInstead: Boolean = false) {
        val pending = _playbackState.value.pendingQueueReplace ?: return
        _playbackState.update { it.copy(pendingQueueReplace = null) }
        if (playNextInstead) {
            val target = pending.tracks.getOrNull(pending.startIndex) ?: return
            playNext(target)
        } else {
            playTrackList(
                tracks = pending.tracks,
                startIndex = pending.startIndex,
                contextType = pending.contextType,
                bypassLock = true
            )
        }
    }

    fun dismissPendingQueueReplace() {
        _playbackState.update { it.copy(pendingQueueReplace = null) }
    }

    // ---- Multiple Persistent Named Queues & Queue Lock ----
    fun switchQueue(queueId: String, allTracks: List<TrackEntity>) {
        if (queueId == _playbackState.value.activeQueueId) return
        scope.launch(Dispatchers.IO) {
            // Save exact track list, active track, and timestamp of current queue before switching
            persistActiveSavedQueue()
            val target = db.savedQueueDao().getAllQueuesOnce().firstOrNull { it.id == queueId } ?: return@launch
            prefs.setActiveQueueId(target.id)
            val trackMap = allTracks.associateBy { it.id }
            val loadedTracks = target.trackIdsCsv.split("|").mapNotNull { trackMap[it] }
            val idxFromId = target.currentTrackId.takeIf { it.isNotBlank() }?.let { tid ->
                loadedTracks.indexOfFirst { it.id == tid }.takeIf { it >= 0 }
            }
            val idx = (idxFromId ?: target.currentIndex).coerceIn(0, (loadedTracks.size - 1).coerceAtLeast(0))
            val curTrack = loadedTracks.getOrNull(idx)
            val bookmark = curTrack?.let { db.trackBookmarkDao().getBookmark(it.id) }
            val memory = curTrack?.let { db.trackAudioMemoryDao().getForTrack(it.id) }
            _currentTrackMemory.value = memory
            playNextStackedCount = 0

            flushCurrentListeningSession(completed = false)
            autoSaveBookmarkIfEligible(force = true)

            _playbackState.update {
                it.copy(
                    activeQueueId = target.id,
                    activeQueueName = target.name,
                    queueLocked = target.isLocked,
                    queue = loadedTracks,
                    queueIndex = if (curTrack != null) idx else -1,
                    currentTrack = curTrack,
                    currentTrackBookmarkMs = bookmark?.positionMs,
                    pendingQueueReplace = null
                )
            }
            if (_playbackState.value.shuffleMode != ShuffleMode.OFF && loadedTracks.isNotEmpty()) {
                rebuildShuffleDeck(loadedTracks, idx, _playbackState.value.shuffleMode)
            }
            if (curTrack != null) {
                val resumePos = (target.positionMs.takeIf { it > 0L } ?: bookmark?.positionMs ?: 0L)
                    .coerceIn(0L, (curTrack.durationMs - 2000L).coerceAtLeast(0L))
                applyTrackAudioMemory(curTrack, memory)
                loadTrackIntoAudioEngine(
                    track = curTrack,
                    autoPlay = false,
                    startPositionMs = resumePos
                )
                loadLyricsForTrack(curTrack)
            } else {
                audioEngine.pause()
            }
            persistPlaybackSnapshot()
            updateWidgetAndNotification()
            onStatusMessage?.invoke("Switched to queue \"${target.name}\"")
        }
    }

    fun createQueue(name: String, initialTracks: List<TrackEntity> = emptyList()) {
        val clean = name.trim()
        if (clean.isBlank()) return
        scope.launch(Dispatchers.IO) {
            val id = "queue_${System.currentTimeMillis()}"
            db.savedQueueDao().upsert(
                SavedQueueEntity(
                    id = id,
                    name = clean,
                    trackIdsCsv = initialTracks.map { it.id }.joinToString("|"),
                    currentIndex = 0,
                    positionMs = 0L,
                    currentTrackId = initialTracks.firstOrNull()?.id.orEmpty(),
                    isLocked = false
                )
            )
            onStatusMessage?.invoke("Created queue \"$clean\"")
        }
    }

    fun deleteQueue(queueId: String, allTracks: List<TrackEntity>) {
        if (queueId == QUEUE_ID_MAIN) return
        scope.launch(Dispatchers.IO) {
            db.savedQueueDao().delete(queueId)
            if (_playbackState.value.activeQueueId == queueId) {
                switchQueue(QUEUE_ID_MAIN, allTracks)
            }
        }
    }

    fun toggleQueueLock() {
        val next = !_playbackState.value.queueLocked
        _playbackState.update { it.copy(queueLocked = next) }
        scope.launch(Dispatchers.IO) { persistActiveSavedQueue() }
    }

    fun playQueueIndex(index: Int) {
        val st = _playbackState.value
        if (index in st.queue.indices) {
            playTrackList(st.queue, index, st.playbackContext, bypassLock = true)
        }
    }

    /**
     * "Play Next" Stacking (Insert After Latest):
     * Tapping "Play Next" on Song A then Song B inserts A at currentIndex+1 and B at currentIndex+2
     * so they play in the exact order tapped: Current -> A -> B.
     */
    fun playNext(track: TrackEntity) {
        val state = _playbackState.value
        if (state.queue.isEmpty() || state.currentTrack == null) {
            playTrackList(listOf(track), 0, bypassLock = true)
            return
        }
        val (insertIdx, nextOffset) = QueueStackingLogic.computePlayNextInsert(
            currentIndex = state.queueIndex,
            stackedCount = playNextStackedCount,
            queueSize = state.queue.size
        )
        playNextStackedCount = nextOffset
        val updated = state.queue.toMutableList().apply {
            add(insertIdx, track)
        }
        _playbackState.update { it.copy(queue = updated) }
        if (state.shuffleMode != ShuffleMode.OFF) {
            rebuildShuffleDeck(updated, state.queueIndex, state.shuffleMode)
        }
        scope.launch { persistPlaybackSnapshot() }
    }

    fun addToQueue(track: TrackEntity) {
        val state = _playbackState.value
        if (state.queue.isEmpty() || state.currentTrack == null) {
            playTrackList(listOf(track), 0, bypassLock = true)
            return
        }
        val updated = state.queue + track
        _playbackState.update { it.copy(queue = updated) }
        if (state.shuffleMode != ShuffleMode.OFF) {
            rebuildShuffleDeck(updated, state.queueIndex, state.shuffleMode)
        }
        scope.launch { persistPlaybackSnapshot() }
    }

    /**
     * Drag-to-Reorder Up Next Queue: swaps/moves track from [fromIndex] to [toIndex]
     * while preserving the actively playing track and index.
     */
    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val state = _playbackState.value
        if (fromIndex !in state.queue.indices || toIndex !in state.queue.indices || fromIndex == toIndex) return
        val (reordered, nextActiveIdx) = QueueStackingLogic.reorderPreservingActive(
            queue = state.queue,
            currentIndex = state.queueIndex,
            fromIndex = fromIndex,
            toIndex = toIndex
        )
        playNextStackedCount = 0
        _playbackState.update {
            it.copy(
                queue = reordered,
                queueIndex = nextActiveIdx
            )
        }
        if (state.shuffleMode != ShuffleMode.OFF && reordered.isNotEmpty()) {
            rebuildShuffleDeck(reordered, nextActiveIdx.coerceAtLeast(0), state.shuffleMode)
        }
        scope.launch { persistPlaybackSnapshot() }
    }

    fun removeTrackFromQueue(trackId: String) {
        val state = _playbackState.value
        if (state.queue.none { it.id == trackId }) return
        val newQueue = state.queue.filterNot { it.id == trackId }
        val newIndex = if (state.currentTrack != null) {
            newQueue.indexOfFirst { it.id == state.currentTrack.id }
        } else {
            -1
        }
        playNextStackedCount = 0
        _playbackState.update {
            it.copy(
                queue = newQueue,
                queueIndex = newIndex
            )
        }
        if (state.shuffleMode != ShuffleMode.OFF && newQueue.isNotEmpty()) {
            rebuildShuffleDeck(newQueue, newIndex.coerceAtLeast(0), state.shuffleMode)
        }
        scope.launch { persistPlaybackSnapshot() }
    }

    fun onTracksPermanentlyDeleted(deletedIds: Set<String>) {
        if (deletedIds.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val state = _playbackState.value
            val currentWasDeleted = state.currentTrack?.id in deletedIds
            val newQueue = state.queue.filterNot { it.id in deletedIds }

            val savedQueues = db.savedQueueDao().getAllQueuesOnce()
            savedQueues.forEach { sq ->
                val filteredIds = sq.trackIdsCsv.split("|").filter { it.isNotBlank() && it !in deletedIds }
                db.savedQueueDao().upsert(
                    sq.copy(
                        trackIdsCsv = filteredIds.joinToString("|"),
                        currentIndex = sq.currentIndex.coerceIn(0, (filteredIds.size - 1).coerceAtLeast(0)),
                        currentTrackId = if (sq.currentTrackId in deletedIds) filteredIds.firstOrNull().orEmpty() else sq.currentTrackId,
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
            }

            if (currentWasDeleted) {
                audioEngine.pause()
                if (newQueue.isNotEmpty()) {
                    val nextIdx = state.queueIndex.coerceIn(0, newQueue.lastIndex)
                    val nextTrack = newQueue[nextIdx]
                    _playbackState.update {
                        it.copy(
                            queue = newQueue,
                            queueIndex = nextIdx,
                            currentTrack = nextTrack,
                            isPlaying = false
                        )
                    }
                    loadTrackIntoAudioEngine(
                        track = nextTrack,
                        autoPlay = state.isPlaying,
                        startPositionMs = 0L
                    )
                    loadLyricsForTrack(nextTrack)
                } else {
                    _playbackState.update {
                        it.copy(
                            queue = emptyList(),
                            queueIndex = -1,
                            currentTrack = null,
                            isPlaying = false,
                            currentTrackBookmarkMs = null
                        )
                    }
                    _currentLyrics.value = null
                    _translatedLines.value = emptyList()
                }
            } else {
                val newIdx = state.currentTrack?.let { cur -> newQueue.indexOfFirst { it.id == cur.id } } ?: -1
                _playbackState.update {
                    it.copy(queue = newQueue, queueIndex = newIdx)
                }
            }
            if (state.shuffleMode != ShuffleMode.OFF && newQueue.isNotEmpty()) {
                rebuildShuffleDeck(newQueue, _playbackState.value.queueIndex.coerceAtLeast(0), state.shuffleMode)
            }
            persistPlaybackSnapshot()
            updateWidgetAndNotification()
        }
    }

    fun pausePlayback() {
        audioEngine.pause()
    }

    fun togglePlayPause() {
        val state = _playbackState.value
        if (state.currentTrack == null) {
            scope.launch {
                val all = db.trackDao().getAllTracksOnce()
                if (all.isNotEmpty()) playTrackList(all, 0, bypassLock = true)
            }
            return
        }
        if (state.isPlaying) {
            audioEngine.pause()
        } else {
            val cur = state.currentTrack
            if (sessionTrackId != cur.id) {
                startNewSessionTracking(cur)
            }
            audioEngine.play()
        }
    }

    fun seekTo(positionMs: Long) {
        audioEngine.seekTo(positionMs)
    }

    fun seekRelativeMs(deltaMs: Long) {
        val cur = _playbackState.value.currentTrack ?: return
        val target = (telemetry.positionMs.get() + deltaMs).coerceIn(0L, cur.durationMs.coerceAtLeast(0L))
        audioEngine.seekTo(target)
    }

    fun skipNext() {
        val state = _playbackState.value
        if (state.queue.isEmpty()) return
        val nextIndex = computeNextIndex(state, manual = true)
        if (nextIndex in state.queue.indices) {
            playTrackList(state.queue, nextIndex, state.playbackContext, bypassLock = true)
        }
    }

    fun skipPrevious() {
        val state = _playbackState.value
        if (state.queue.isEmpty()) return
        if (telemetry.positionMs.get() > 3500L) {
            seekTo(0L)
            return
        }
        val prevIdx = if (state.shuffleMode != ShuffleMode.OFF && shuffleDeck.size == state.queue.size) {
            val prevCursor = if (shuffleDeckCursor > 0) shuffleDeckCursor - 1 else shuffleDeck.lastIndex
            shuffleDeckCursor = prevCursor
            shuffleDeck[prevCursor]
        } else {
            if (state.queueIndex > 0) state.queueIndex - 1 else state.queue.lastIndex
        }
        playTrackList(state.queue, prevIdx, state.playbackContext, bypassLock = true)
    }

    private suspend fun handleTrackCompleted() {
        val state = _playbackState.value
        flushCurrentListeningSession(completed = true)

        state.currentTrack?.let { tr ->
            if (state.currentTrackBookmarkMs != null) {
                db.trackBookmarkDao().delete(tr.id)
                _playbackState.update { it.copy(currentTrackBookmarkMs = null) }
            }
        }

        if (state.oneTrackStop) {
            _playbackState.update { it.copy(oneTrackStop = false) }
            audioEngine.pause()
            return
        }

        if (state.sleepTimerMode == SleepTimerMode.END_OF_TRACK) {
            cancelSleepTimer()
            audioEngine.pause()
            return
        }
        if (state.sleepTimerMode == SleepTimerMode.AFTER_N_TRACKS) {
            val left = state.sleepTracksRemaining - 1
            if (left <= 0) {
                cancelSleepTimer()
                audioEngine.pause()
                return
            } else {
                _playbackState.update { it.copy(sleepTracksRemaining = left) }
            }
        }

        if (state.repeatMode == RepeatMode.ONE && state.currentTrack != null) {
            playTrackList(state.queue, state.queueIndex.coerceAtLeast(0), state.playbackContext, bypassLock = true)
            return
        }

        if (state.repeatMode == RepeatMode.REPEAT_N && state.currentTrack != null) {
            if (state.repeatRemainingCount > 0) {
                val left = state.repeatRemainingCount - 1
                _playbackState.update { it.copy(repeatRemainingCount = left) }
                audioEngine.setFadeGain(1.0f)
                loadTrackIntoAudioEngine(
                    track = state.currentTrack,
                    autoPlay = true,
                    startPositionMs = 0L
                )
                return
            }
        }

        val nextIndex = computeNextIndex(state, manual = false)
        if (nextIndex in state.queue.indices) {
            playTrackList(state.queue, nextIndex, state.playbackContext, bypassLock = true)
        } else if (continuousFolderPlay && state.playbackContext == PlaybackContextType.FOLDER &&
            !state.activeFolderPath.isNullOrBlank()
        ) {
            // Continuous Folder Play: automatically transition to the next folder in library
            val all = db.trackDao().getAllTracksOnce().filter { !it.isBuiltIn }
            val folders = all.map { it.folderPath }.distinct().sortedBy { it.lowercase() }
            val curFolderIdx = folders.indexOf(state.activeFolderPath)
            val nextFolder = if (curFolderIdx >= 0 && curFolderIdx + 1 < folders.size) {
                folders[curFolderIdx + 1]
            } else null
            if (nextFolder != null) {
                onStatusMessage?.invoke("Continuing to folder: $nextFolder")
                playFolderContinuous(nextFolder, all)
            } else {
                audioEngine.pause()
            }
        } else {
            audioEngine.pause()
        }
    }

    private fun rebuildShuffleDeck(queue: List<TrackEntity>, currentIndex: Int, mode: ShuffleMode) {
        if (queue.isEmpty()) {
            shuffleDeck = emptyList()
            shuffleDeckCursor = 0
            return
        }
        val safeIdx = currentIndex.coerceIn(0, queue.lastIndex)
        shuffleDeck = when (mode) {
            ShuffleMode.TRACKS -> ShuffleAndQueueEngine.buildFisherYatesShuffleOrder(
                queue = queue,
                currentIndex = safeIdx,
                linkedPairs = linkedPairsMap,
                blacklistedTrackIds = blacklistedTrackIds,
                blacklistedArtists = blacklistedArtists
            )
            ShuffleMode.ALBUMS -> ShuffleAndQueueEngine.buildAlbumShuffleOrder(
                queue = queue,
                currentIndex = safeIdx,
                blacklistedTrackIds = blacklistedTrackIds,
                blacklistedArtists = blacklistedArtists
            )
            ShuffleMode.OFF -> emptyList()
        }
        shuffleDeckCursor = shuffleDeck.indexOf(safeIdx).coerceAtLeast(0)
    }

    private fun computeNextIndex(state: PlaybackUiState, manual: Boolean): Int {
        val q = state.queue
        if (q.size <= 1) return if (state.repeatMode == RepeatMode.ALL || manual) 0 else -1

        if (_audioConfig.value.autoDjBeatMatch && state.currentTrack != null) {
            val cur = state.currentTrack
            val bestIdx = q.indices
                .filter { it != state.queueIndex }
                .minByOrNull { idx ->
                    val candidate = q[idx]
                    val bpmDelta = abs(candidate.bpm - cur.bpm)
                    val keyBonus = if (candidate.musicalKey == cur.musicalKey) 0 else 12
                    bpmDelta + keyBonus
                }
            if (bestIdx != null) return bestIdx
        }

        if (state.shuffleMode != ShuffleMode.OFF) {
            if (shuffleDeck.isEmpty() || shuffleDeck.any { it !in q.indices }) {
                rebuildShuffleDeck(q, state.queueIndex, state.shuffleMode)
            }
            val nextCursor = shuffleDeckCursor + 1
            if (nextCursor in shuffleDeck.indices) {
                shuffleDeckCursor = nextCursor
                return shuffleDeck[nextCursor]
            } else if (state.repeatMode == RepeatMode.ALL || manual) {
                rebuildShuffleDeck(q, state.queueIndex, state.shuffleMode)
                val wrapped = if (shuffleDeck.size > 1) 1 else 0
                shuffleDeckCursor = wrapped
                return shuffleDeck.getOrElse(wrapped) { 0 }
            } else {
                return -1
            }
        }

        val curId = state.currentTrack?.id
        if (curId != null) {
            val linkedNextId = linkedPairsMap[curId]
            if (linkedNextId != null) {
                val linkedIdx = q.indexOfFirst { it.id == linkedNextId }
                if (linkedIdx in q.indices && linkedIdx != state.queueIndex) {
                    return linkedIdx
                }
            }
        }

        val next = state.queueIndex + 1
        return when {
            next < q.size -> next
            state.repeatMode == RepeatMode.ALL || manual -> 0
            else -> -1
        }
    }

    fun toggleSmartShuffle() {
        cycleShuffleMode()
    }

    fun cycleShuffleMode() {
        val next = when (_playbackState.value.shuffleMode) {
            ShuffleMode.OFF -> ShuffleMode.TRACKS
            ShuffleMode.TRACKS -> ShuffleMode.ALBUMS
            ShuffleMode.ALBUMS -> ShuffleMode.OFF
        }
        setShuffleMode(next)
    }

    fun setShuffleMode(mode: ShuffleMode) {
        val st = _playbackState.value
        _playbackState.update {
            it.copy(
                shuffleMode = mode,
                smartShuffle = mode != ShuffleMode.OFF
            )
        }
        if (mode != ShuffleMode.OFF && st.queue.isNotEmpty()) {
            rebuildShuffleDeck(st.queue, st.queueIndex.coerceAtLeast(0), mode)
        } else {
            shuffleDeck = emptyList()
            shuffleDeckCursor = 0
        }
        scope.launch { persistPlaybackSnapshot() }
    }

    fun cycleRepeatMode() {
        _playbackState.update {
            when (it.repeatMode) {
                RepeatMode.OFF -> it.copy(repeatMode = RepeatMode.ALL, repeatTargetCount = 1, repeatRemainingCount = 0)
                RepeatMode.ALL -> it.copy(repeatMode = RepeatMode.ONE, repeatTargetCount = 1, repeatRemainingCount = 0)
                RepeatMode.ONE -> it.copy(repeatMode = RepeatMode.REPEAT_N, repeatTargetCount = 2, repeatRemainingCount = 1)
                RepeatMode.REPEAT_N -> it.copy(repeatMode = RepeatMode.OFF, repeatTargetCount = 1, repeatRemainingCount = 0)
            }
        }
        scope.launch { persistPlaybackSnapshot() }
    }

    fun setRepeatN(times: Int) {
        val n = times.coerceIn(2, 10)
        _playbackState.update {
            it.copy(
                repeatMode = RepeatMode.REPEAT_N,
                repeatTargetCount = n,
                repeatRemainingCount = (n - 1).coerceAtLeast(0)
            )
        }
        scope.launch { persistPlaybackSnapshot() }
    }

    fun toggleOneTrackStop() {
        _playbackState.update { it.copy(oneTrackStop = !it.oneTrackStop) }
    }

    fun toggleBookmarkCurrent() {
        val cur = _playbackState.value.currentTrack ?: return
        val existing = _playbackState.value.currentTrackBookmarkMs
        scope.launch(Dispatchers.IO) {
            if (existing != null) {
                db.trackBookmarkDao().delete(cur.id)
                _playbackState.update { it.copy(currentTrackBookmarkMs = null) }
            } else {
                val pos = telemetry.positionMs.get().coerceAtLeast(0L)
                db.trackBookmarkDao().upsert(TrackBookmarkEntity(cur.id, pos))
                _playbackState.update { it.copy(currentTrackBookmarkMs = pos) }
            }
        }
    }

    private suspend fun autoSaveBookmarkIfEligible(force: Boolean) {
        val st = _playbackState.value
        val cur = st.currentTrack ?: return
        val isBookmarked = st.currentTrackBookmarkMs != null
        val isLongTrack = cur.durationMs >= LONG_TRACK_BOOKMARK_THRESHOLD_MS
        if (!isBookmarked && !isLongTrack) return
        val pos = telemetry.positionMs.get()
        if (pos > 3000L && pos < (cur.durationMs - 3000L).coerceAtLeast(3001L)) {
            db.trackBookmarkDao().upsert(TrackBookmarkEntity(cur.id, pos))
            _playbackState.update { it.copy(currentTrackBookmarkMs = pos) }
        } else if (force && isBookmarked && pos <= 3000L) {
            // Preserve existing bookmark when paused at start
        }
    }

    fun toggleFavoriteCurrent() {
        val cur = _playbackState.value.currentTrack ?: return
        val newFav = !cur.isFavorite
        scope.launch(Dispatchers.IO) {
            db.trackDao().setFavorite(cur.id, newFav)
            _playbackState.update { st ->
                st.copy(
                    currentTrack = st.currentTrack?.copy(isFavorite = newFav),
                    queue = st.queue.map { if (it.id == cur.id) it.copy(isFavorite = newFav) else it }
                )
            }
            updateWidgetAndNotification()
        }
    }

    fun setAbLoopPoint() {
        val pos = telemetry.positionMs.get()
        val cur = _playbackState.value.abLoop
        val next = when {
            !cur.enabled && cur.startMs == 0L -> AbLoopState(enabled = false, startMs = pos, endMs = 0L)
            !cur.enabled && pos > cur.startMs + 500L -> AbLoopState(enabled = true, startMs = cur.startMs, endMs = pos)
            else -> AbLoopState(enabled = false, startMs = 0L, endMs = 0L)
        }
        _playbackState.update { it.copy(abLoop = next) }
        audioEngine.updateAbLoop(next)
    }

    fun clearAbLoop() {
        val cleared = AbLoopState()
        _playbackState.update { it.copy(abLoop = cleared) }
        audioEngine.updateAbLoop(cleared)
    }

    fun setSleepTimer(mode: SleepTimerMode, minutes: Int = 15, trackCount: Int = 3) {
        sleepTimerJob?.cancel()
        audioEngine.setFadeGain(1.0f)
        if (mode == SleepTimerMode.OFF) {
            cancelSleepTimer()
            return
        }
        _playbackState.update {
            it.copy(
                sleepTimerMode = mode,
                sleepTimerRemainingSec = if (mode == SleepTimerMode.DURATION) minutes * 60 else 0,
                sleepTracksRemaining = if (mode == SleepTimerMode.AFTER_N_TRACKS) trackCount else 0
            )
        }
        if (mode == SleepTimerMode.DURATION) {
            sleepTimerJob = scope.launch {
                var secLeft = minutes * 60
                while (secLeft > 0 && isActive) {
                    delay(1000L)
                    secLeft--
                    _playbackState.update { it.copy(sleepTimerRemainingSec = secLeft) }
                    val fadeWindow = sleepFadeSeconds.coerceIn(15, 90)
                    if (secLeft <= fadeWindow) {
                        val t = (secLeft.toFloat() / fadeWindow.toFloat()).coerceIn(0f, 1f)
                        audioEngine.setFadeGain((t * t).coerceIn(0f, 1f))
                    }
                }
                audioEngine.pause()
                audioEngine.setFadeGain(1.0f)
                cancelSleepTimer()
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        audioEngine.setFadeGain(1.0f)
        _playbackState.update {
            it.copy(
                sleepTimerMode = SleepTimerMode.OFF,
                sleepTimerRemainingSec = 0,
                sleepTracksRemaining = 0
            )
        }
    }

    fun updateAudioConfig(transform: (DualAudioConfig) -> DualAudioConfig) {
        val updated = transform(_audioConfig.value)
        _audioConfig.value = updated
        audioEngine.updateConfig(updated)
        scheduleProfileSave(updated)
    }

    fun setSpeakerVolume(vol: Float) {
        val clamped = vol.coerceIn(0f, 1.5f)
        updateAudioConfig { cfg ->
            if (cfg.linkVolumes) cfg.copy(speakerVolume = clamped, soundbarVolume = clamped)
            else cfg.copy(speakerVolume = clamped)
        }
    }

    fun setSoundbarVolume(vol: Float) {
        val clamped = vol.coerceIn(0f, 1.5f)
        updateAudioConfig { cfg ->
            if (cfg.linkVolumes) cfg.copy(speakerVolume = clamped, soundbarVolume = clamped)
            else cfg.copy(soundbarVolume = clamped)
        }
    }

    fun setDelayMs(delayMs: Int) {
        updateAudioConfig { it.copy(delayMs = delayMs.coerceIn(0, 550)) }
        DualSyncTileService.requestTileUpdate(context)
    }

    fun nudgeDelay(deltaMs: Int) {
        setDelayMs(_audioConfig.value.delayMs + deltaMs)
    }

    fun toggleSpeakerMute() {
        updateAudioConfig { it.copy(speakerMuted = !it.speakerMuted) }
        updateWidgetAndNotification()
    }

    fun toggleSoundbarMute() {
        updateAudioConfig { it.copy(soundbarMuted = !it.soundbarMuted) }
        updateWidgetAndNotification()
    }

    fun setDynamicAccentColor(argb: Int?) {
        _playbackState.update { it.copy(dynamicAccentArgb = argb) }
    }

    suspend fun runMicAutoSync(): AutoSyncResult {
        val res = audioEngine.runMicAutoSync()
        if (res.succeeded) {
            setDelayMs(res.measuredDelayMs)
            persistExternalProfileNow(_audioConfig.value)
        }
        return res
    }

    fun toggleSyncTestClick(): Boolean = audioEngine.toggleCalibrationClick()

    fun stopSyncTestClick() = audioEngine.stopCalibrationClick(restoreMusic = true)

    suspend fun playSyncTestClick() {
        audioEngine.playSyncTestClick(_audioConfig.value.delayMs)
    }

    fun syncUpdatedTrackInPlayback(
        trackId: String,
        title: String,
        artist: String,
        album: String,
        coverUrl: String?,
        artistPhotoUrl: String?
    ) {
        _playbackState.update { st ->
            val cur = st.currentTrack
            val nextCur = if (cur?.id == trackId) {
                cur.copy(
                    title = title,
                    artist = artist,
                    album = album,
                    coverUrl = coverUrl,
                    artistPhotoUrl = artistPhotoUrl ?: cur.artistPhotoUrl
                )
            } else cur
            val nextQueue = st.queue.map { q ->
                if (q.id == trackId) {
                    q.copy(
                        title = title,
                        artist = artist,
                        album = album,
                        coverUrl = coverUrl,
                        artistPhotoUrl = artistPhotoUrl ?: q.artistPhotoUrl
                    )
                } else q
            }
            st.copy(currentTrack = nextCur, queue = nextQueue)
        }
        updateWidgetAndNotification()
    }

    suspend fun runRoomCalibration(): RoomCalibrationResult {
        val res = audioEngine.runRoomCalibration()
        if (res.confidencePercent > 0) {
            updateAudioConfig {
                it.copy(
                    roomCorrectionEnabled = true,
                    roomCorrectionBands = res.correctionBandsDb
                )
            }
        }
        return res
    }

    // ---- Lyrics Search, Change Lyrics, Tap-to-Sync & Real Translation ----
    fun loadLyricsForTrack(track: TrackEntity, forceRefresh: Boolean = false) {
        scope.launch(Dispatchers.IO) {
            _translatedLines.value = emptyList()
            _activeTranslationLang.value = null

            val cached = db.lyricsDao().getLyricsOnce(track.id)
            if (cached != null && !forceRefresh) {
                _currentLyrics.value = cached
                _lyricCandidates.value = LrcParser.deserializeCandidates(cached.cachedCandidatesJson)
                return@launch
            }
            if (track.isBuiltIn && cached != null) {
                _currentLyrics.value = cached
                return@launch
            }

            _lyricsLoading.value = true
            val cleanedMeta = MetadataCleaner.clean(track.title, track.artist, track.album, track.year, track.rawFileName)
            val candidates = enrichment.searchLyricsCandidates(cleanedMeta.title, cleanedMeta.artist, track.durationMs)
            _lyricCandidates.value = candidates
            val best = candidates.firstOrNull()
            if (best != null) {
                val entity = LyricsEntity(
                    trackId = track.id,
                    syncedLrc = best.syncedLyrics,
                    plainText = best.plainLyrics,
                    source = best.source,
                    offsetMs = cached?.offsetMs ?: 0,
                    cachedCandidatesJson = LrcParser.serializeCandidates(candidates)
                )
                db.lyricsDao().upsert(entity)
                _currentLyrics.value = entity
            } else {
                _currentLyrics.value = cached
            }
            _lyricsLoading.value = false
        }
    }

    fun searchLyricsByCustomQuery(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) return
        val durationMs = _playbackState.value.currentTrack?.durationMs ?: 0L
        scope.launch(Dispatchers.IO) {
            _lyricsLoading.value = true
            val candidates = enrichment.searchLyricsByQuery(clean, durationMs)
            _lyricCandidates.value = candidates
            _lyricsLoading.value = false
        }
    }

    fun selectLyricCandidate(candidate: LyricCandidate) {
        val track = _playbackState.value.currentTrack ?: return
        scope.launch(Dispatchers.IO) {
            val existing = db.lyricsDao().getLyricsOnce(track.id)
            val updated = LyricsEntity(
                trackId = track.id,
                syncedLrc = candidate.syncedLyrics,
                plainText = candidate.plainLyrics,
                source = "${candidate.source} (${candidate.trackName})",
                offsetMs = existing?.offsetMs ?: 0,
                cachedCandidatesJson = LrcParser.serializeCandidates(_lyricCandidates.value)
            )
            db.lyricsDao().upsert(updated)
            db.lyricTranslationDao().deleteByTrackIds(listOf(track.id))
            _translatedLines.value = emptyList()
            _activeTranslationLang.value = null
            _currentLyrics.value = updated
        }
    }

    /**
     * Saves user-stamped [mm:ss.xx] Tap-to-Sync lyrics locally into Room DB and updates
     * the live Now Playing synced lyrics view immediately.
     */
    fun saveTapSyncedLyrics(trackId: String, syncedLrc: String) {
        val clean = syncedLrc.trim()
        if (clean.isBlank()) return
        scope.launch(Dispatchers.IO) {
            val existing = db.lyricsDao().getLyricsOnce(trackId)
            val plain = clean.replace(Regex("\\[\\d{1,2}:\\d{2}(?:\\.\\d{1,3})?]\\s*"), "")
            val updated = LyricsEntity(
                trackId = trackId,
                syncedLrc = clean,
                plainText = plain,
                source = "Ayora Tap-to-Sync",
                offsetMs = 0,
                cachedCandidatesJson = existing?.cachedCandidatesJson ?: "[]"
            )
            db.lyricsDao().upsert(updated)
            if (_playbackState.value.currentTrack?.id == trackId) {
                _currentLyrics.value = updated
                _translatedLines.value = emptyList()
                _activeTranslationLang.value = null
            }
            onStatusMessage?.invoke("Saved synced .lrc timestamps locally")
        }
    }

    fun translateCurrentLyrics(targetLangCode: String) {
        val track = _playbackState.value.currentTrack ?: return
        val lyrics = _currentLyrics.value ?: return
        val sourceLines = run {
            val synced = LrcParser.parse(lyrics.syncedLrc)
            if (synced.isNotEmpty()) synced.map { it.text }
            else lyrics.plainText.orEmpty().lines().map { it.trim() }.filter { it.isNotBlank() }
        }
        if (sourceLines.isEmpty()) return

        scope.launch(Dispatchers.IO) {
            prefs.setLyricsTargetLang(targetLangCode)
            _activeTranslationLang.value = targetLangCode

            val cached = db.lyricTranslationDao().getTranslation(track.id, targetLangCode)
            if (cached != null) {
                val parsed = runCatching {
                    val arr = JSONArray(cached.translatedLinesJson)
                    List(arr.length()) { idx -> arr.optString(idx, "") }
                }.getOrDefault(emptyList())
                if (parsed.size == sourceLines.size) {
                    _translatedLines.value = parsed
                    return@launch
                }
            }

            _translationLoading.value = true
            val translated = enrichment.translateLyrics(sourceLines, targetLangCode)
            if (translated != null && translated.isNotEmpty()) {
                val jsonArr = JSONArray()
                translated.forEach { jsonArr.put(it) }
                db.lyricTranslationDao().upsert(
                    LyricTranslationEntity(
                        trackId = track.id,
                        targetLang = targetLangCode,
                        translatedLinesJson = jsonArr.toString()
                    )
                )
                _translatedLines.value = translated
            } else {
                _translatedLines.value = sourceLines.map { MetadataCleaner.romanizeOffline(it) }
            }
            _translationLoading.value = false
        }
    }

    fun clearTranslation() {
        _translatedLines.value = emptyList()
        _activeTranslationLang.value = null
    }

    fun adjustLyricsOffset(deltaMs: Int) {
        val cur = _currentLyrics.value ?: return
        val nextOffset = (cur.offsetMs + deltaMs).coerceIn(-10_000, 10_000)
        val updated = cur.copy(offsetMs = nextOffset)
        _currentLyrics.value = updated
        scope.launch(Dispatchers.IO) {
            db.lyricsDao().updateOffset(cur.trackId, nextOffset)
        }
    }

    private fun startNewSessionTracking(track: TrackEntity) {
        sessionTrackId = track.id
        sessionStartWallMs = System.currentTimeMillis()
        sessionAccumulatedMs = 0L
        lastTickMs = sessionStartWallMs
    }

    private suspend fun flushCurrentListeningSession(completed: Boolean) {
        val track = _playbackState.value.currentTrack ?: return
        val listened = sessionAccumulatedMs
        if (incognitoHistoryOff) {
            sessionAccumulatedMs = 0L
            return
        }
        if (sessionTrackId == track.id && (listened >= 6_000L || completed)) {
            val recordedMs = if (completed && listened < 6_000L) track.durationMs else listened
            db.listeningSessionDao().insert(
                ListeningSessionEntity(
                    trackId = track.id,
                    trackTitle = track.title,
                    trackArtist = track.artist,
                    trackAlbum = track.album,
                    trackGenre = track.genre,
                    startedAtMs = sessionStartWallMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    durationListenedMs = recordedMs,
                    completed = completed
                )
            )
            db.trackDao().incrementPlayCount(track.id)
            sessionAccumulatedMs = 0L
        }
    }

    private suspend fun persistPlaybackSnapshot() {
        val st = _playbackState.value
        val cur = st.currentTrack
        if (cur != null) {
            prefs.savePlaybackState(
                trackId = cur.id,
                positionMs = telemetry.positionMs.get(),
                queueIds = st.queue.map { it.id },
                smartShuffle = st.shuffleMode != ShuffleMode.OFF,
                repeatModeOrdinal = st.repeatMode.ordinal
            )
        }
        persistActiveSavedQueue()
    }

    private suspend fun persistActiveSavedQueue() {
        val st = _playbackState.value
        db.savedQueueDao().upsert(
            SavedQueueEntity(
                id = st.activeQueueId,
                name = st.activeQueueName,
                trackIdsCsv = st.queue.take(500).map { it.id }.joinToString("|"),
                currentIndex = st.queueIndex.coerceAtLeast(0),
                positionMs = telemetry.positionMs.get().coerceAtLeast(0L),
                currentTrackId = st.currentTrack?.id.orEmpty(),
                isLocked = st.queueLocked,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    private fun scheduleProfileSave(cfg: DualAudioConfig) {
        saveProfileJob?.cancel()
        saveProfileJob = scope.launch(Dispatchers.IO) {
            delay(450L)
            prefs.saveAudioMixBasics(
                delayMs = cfg.delayMs,
                speakerVol = cfg.speakerVolume,
                soundbarVol = cfg.soundbarVolume,
                crossfadeSec = cfg.crossfadeSeconds,
                gapless = cfg.gaplessEnabled,
                replayGain = cfg.replayGainEnabled
            )
            persistExternalProfileNow(cfg)
        }
    }

    private fun buildProfileKey(name: String, address: String, isWiredOrUsb: Boolean): String {
        val prefix = if (isWiredOrUsb) "wired" else "bt"
        val base = address.ifBlank { name }.trim().lowercase()
        return "$prefix:$base"
    }

    private suspend fun persistExternalProfileNow(cfg: DualAudioConfig) {
        val diag = diagnostics.value
        if (diag.externalConnected && diag.externalRoutedName.isNotBlank()) {
            val key = buildProfileKey(diag.externalRoutedName, diag.externalDeviceAddress, diag.isExternalWiredOrUsb)
            db.bluetoothProfileDao().upsert(
                BluetoothProfileEntity(
                    deviceKey = key,
                    deviceName = diag.externalRoutedName,
                    delayMs = cfg.delayMs,
                    speakerVolume = cfg.speakerVolume,
                    soundbarVolume = cfg.soundbarVolume,
                    linkVolumes = cfg.linkVolumes,
                    speakerEqCsv = cfg.speakerEqBands.joinToString(","),
                    soundbarEqCsv = cfg.soundbarEqBands.joinToString(","),
                    speakerPresetId = cfg.speakerEqPresetId,
                    soundbarPresetId = cfg.soundbarEqPresetId,
                    lastUsedMs = System.currentTimeMillis()
                )
            )
        }
    }

    private suspend fun loadExternalProfileOrDefault(name: String, address: String, isWiredOrUsb: Boolean) {
        val key = buildProfileKey(name, address, isWiredOrUsb)
        val legacyKey = (address.ifBlank { name }).trim().lowercase()
        val profile = db.bluetoothProfileDao().getProfile(key)
            ?: if (!isWiredOrUsb) db.bluetoothProfileDao().getProfile(legacyKey) else null
        if (profile != null) {
            val spkEq = profile.speakerEqCsv.split(",").mapNotNull { it.toFloatOrNull() }.takeIf { it.size == 10 }
                ?: List(10) { 0f }
            val barEq = profile.soundbarEqCsv.split(",").mapNotNull { it.toFloatOrNull() }.takeIf { it.size == 10 }
                ?: EqPreset.BUILT_IN[1].bands10Db
            updateAudioConfig {
                it.copy(
                    delayMs = profile.delayMs,
                    speakerVolume = profile.speakerVolume,
                    soundbarVolume = profile.soundbarVolume,
                    linkVolumes = profile.linkVolumes,
                    speakerEqBands = spkEq,
                    soundbarEqBands = barEq,
                    speakerEqPresetId = profile.speakerPresetId,
                    soundbarEqPresetId = profile.soundbarPresetId
                )
            }
        } else if (isWiredOrUsb) {
            updateAudioConfig { it.copy(delayMs = 0) }
        }
    }

    private fun ensureMediaServiceRunning() {
        runCatching {
            val intent = Intent(context, DualSyncMediaService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }.onFailure { Log.w(TAG, "Media service start deferred: ${it.message}") }
    }

    private fun updateWidgetAndNotification() {
        runCatching { DualSyncWidgetProvider.requestUpdate(context) }
        DualSyncTileService.requestTileUpdate(context)
    }
}
