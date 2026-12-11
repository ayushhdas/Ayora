package com.example.data.library

import com.example.data.cleaner.MetadataCleaner
import com.example.data.db.ListeningSessionEntity
import com.example.data.db.TrackEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class SongSortMode(val label: String) {
    RECENTLY_ADDED("Recently Added"),
    TITLE_AZ("Title A–Z"),
    ARTIST_AZ("Artist A–Z"),
    MOST_PLAYED("Most Played"),
    DURATION("Duration")
}

enum class SongQuickFilter(val label: String) {
    ALL("All"),
    NEW_7_DAYS("New (Last 7 Days)"),
    FAVORITES("Favorites"),
    HIGH_RES("FLAC / High-Res"),
    NEEDS_CLEANUP("Needs Cleanup")
}

enum class MixPalette {
    CYAN_DEEP,
    INDIGO_MIDNIGHT,
    CORAL_ENERGY,
    EMERALD_GEMS,
    AMBER_ARTIST
}

data class SmartOfflineMix(
    val id: String,
    val title: String,
    val subtitle: String,
    val reasonTag: String,
    val palette: MixPalette,
    val tracks: List<TrackEntity>
) {
    val totalDurationMs: Long get() = tracks.sumOf { it.durationMs }
    val coverArtModels: List<Any?> get() = tracks
        .map { it.customCoverUri ?: it.coverUrl }
        .distinct()
        .take(4)
}

data class HeavyRotationAlbum(
    val albumName: String,
    val primaryArtist: String,
    val playScore: Int,
    val coverArtModel: Any?,
    val tracks: List<TrackEntity>
)

data class HomeDashboardData(
    val quickPicks: List<TrackEntity> = emptyList(),
    val recentlyAdded: List<TrackEntity> = emptyList(),
    val listenAgainTracks: List<TrackEntity> = emptyList(),
    val heavyRotationAlbums: List<HeavyRotationAlbum> = emptyList(),
    val smartMixes: List<SmartOfflineMix> = emptyList(),
    val topArtistName: String? = null,
    val totalTrackCount: Int = 0,
    val newThisWeekCount: Int = 0
)

/**
 * Pure offline curation, sorting, filtering, and fast-scroll indexing engine designed
 * to run off the main thread for libraries with 1,400+ local audio files.
 */
object HomeMixEngine {

    private val CHILL_KEYWORDS = listOf(
        "chill", "ambient", "lofi", "lo-fi", "acoustic", "jazz", "classical",
        "piano", "ballad", "sleep", "slow", "soul", "indie", "folk", "soft", "soundstage"
    )
    private val ENERGY_KEYWORDS = listOf(
        "electronic", "edm", "dance", "house", "techno", "rock", "metal", "hip",
        "rap", "trap", "pop", "funk", "punk", "drum", "bass", "synth", "club", "transient"
    )

    fun buildDashboard(
        tracks: List<TrackEntity>,
        sessions: List<ListeningSessionEntity>,
        nowMs: Long = System.currentTimeMillis(),
        blacklistedTrackIds: Set<String> = emptySet(),
        blacklistedArtists: Set<String> = emptySet()
    ): HomeDashboardData {
        if (tracks.isEmpty()) return HomeDashboardData()

        val nowSec = nowMs / 1000L
        val sevenDaysAgoSec = nowSec - TimeUnit.DAYS.toSeconds(7)
        val thirtyDaysAgoMs = nowMs - TimeUnit.DAYS.toMillis(30)
        val blArtistsLower = blacklistedArtists.map { it.lowercase() }.toHashSet()

        // Strict Music-Only separation + Hard Blacklist filtering for Home & Made For You mixes
        val musicOnlyTracks = tracks.filter { t ->
            if (t.id in blacklistedTrackIds) return@filter false
            if (blArtistsLower.isNotEmpty() &&
                MetadataCleaner.splitCollaborators(t.artist).any { it.lowercase() in blArtistsLower }
            ) return@filter false
            if (!t.isBuiltIn && MetadataCleaner.isNonMusicAudio(t.folderPath, t.rawFileName, t.album, t.genre)) {
                return@filter false
            }
            true
        }
        if (musicOnlyTracks.isEmpty()) return HomeDashboardData(totalTrackCount = tracks.size)

        // Aggregate session counts per track, per artist, and late-night sessions
        val sessionCountByTrack = mutableMapOf<String, Int>()
        val lastPlayedByTrack = mutableMapOf<String, Long>()
        val artistSessionScore = mutableMapOf<String, Int>()
        val lateNightTrackIds = mutableSetOf<String>()
        val cal = Calendar.getInstance()

        for (s in sessions) {
            if (s.trackId in blacklistedTrackIds) continue
            sessionCountByTrack[s.trackId] = (sessionCountByTrack[s.trackId] ?: 0) + 1
            val prev = lastPlayedByTrack[s.trackId] ?: 0L
            if (s.startedAtMs > prev) lastPlayedByTrack[s.trackId] = s.startedAtMs

            val primaryArtist = MetadataCleaner.splitCollaborators(s.trackArtist).firstOrNull() ?: s.trackArtist
            if (primaryArtist.isNotBlank() &&
                !primaryArtist.equals("Unknown Artist", true) &&
                primaryArtist.lowercase() !in blArtistsLower
            ) {
                artistSessionScore[primaryArtist] = (artistSessionScore[primaryArtist] ?: 0) + 1
            }

            cal.timeInMillis = s.startedAtMs
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            if (hour >= 22 || hour <= 4) {
                lateNightTrackIds.add(s.trackId)
            }
        }

        fun effectivePlayScore(t: TrackEntity): Int {
            return maxOf(t.playCount, sessionCountByTrack[t.id] ?: 0)
        }

        // Prefer device songs over built-in acoustic calibration tracks once user has local music
        val hasLocalTracks = musicOnlyTracks.any { !it.isBuiltIn }
        val pool = if (hasLocalTracks) musicOnlyTracks.filter { !it.isBuiltIn } else musicOnlyTracks

        // 1. Recently Added (strictly newest first)
        val recentlyAdded = pool
            .sortedWith(
                compareByDescending<TrackEntity> { it.dateAddedSec }
                    .thenBy { it.title.lowercase() }
            )
            .take(24)

        val newThisWeekCount = pool.count { it.dateAddedSec >= sevenDaysAgoSec }

        // 2. Quick Picks (8 items for 2x4 grid: blends newest additions + recent favorites/most-played)
        val favAndPlayed = pool
            .sortedWith(
                compareByDescending<TrackEntity> { it.isFavorite }
                    .thenByDescending { lastPlayedByTrack[it.id] ?: 0L }
                    .thenByDescending { effectivePlayScore(it) }
                    .thenByDescending { it.dateAddedSec }
            )
        val quickPickLinked = LinkedHashMap<String, TrackEntity>(8)
        // Interleave 4 newest + 4 favorites/recent plays so Quick Picks feels fresh & relevant
        val newestHalf = recentlyAdded.take(4)
        val favHalf = favAndPlayed.filter { it.id !in newestHalf.map { n -> n.id } }.take(4)
        val maxLen = maxOf(newestHalf.size, favHalf.size)
        for (i in 0 until maxLen) {
            newestHalf.getOrNull(i)?.let { quickPickLinked[it.id] = it }
            favHalf.getOrNull(i)?.let { quickPickLinked[it.id] = it }
        }
        // Fill up to 8 if needed
        if (quickPickLinked.size < 8) {
            for (t in pool) {
                if (quickPickLinked.size >= 8) break
                quickPickLinked.putIfAbsent(t.id, t)
            }
        }
        val quickPicks = quickPickLinked.values.take(8)

        // 3. Listen Again / Heavy Rotation (tracks + albums)
        val listenAgainTracks = pool
            .sortedWith(
                compareByDescending<TrackEntity> { effectivePlayScore(it) }
                    .thenByDescending { lastPlayedByTrack[it.id] ?: 0L }
                    .thenByDescending { it.isFavorite }
                    .thenByDescending { it.dateAddedSec }
            )
            .take(18)

        val heavyRotationAlbums = pool
            .groupBy { it.album.ifBlank { "Singles" } }
            .entries
            .map { (albumName, albumTracks) ->
                val score = albumTracks.sumOf { effectivePlayScore(it) * 3 + if (it.isFavorite) 2 else 0 }
                val lead = albumTracks.first()
                HeavyRotationAlbum(
                    albumName = albumName,
                    primaryArtist = lead.artist,
                    playScore = score,
                    coverArtModel = lead.customCoverUri ?: lead.coverUrl,
                    tracks = albumTracks
                )
            }
            .sortedWith(
                compareByDescending<HeavyRotationAlbum> { it.playScore }
                    .thenByDescending { it.tracks.size }
                    .thenBy { it.albumName.lowercase() }
            )
            .take(12)

        // Determine Top Artist from listening history or library count
        val artistScores = mutableMapOf<String, Int>()
        pool.forEach { t ->
            val p = effectivePlayScore(t)
            val bonus = (p * 4) + (if (t.isFavorite) 3 else 0) + 1
            MetadataCleaner.splitCollaborators(t.artist).forEach { artist ->
                if (artist.isNotBlank() && !artist.equals("Unknown Artist", true)) {
                    artistScores[artist] = (artistScores[artist] ?: 0) + bonus + (artistSessionScore[artist] ?: 0) * 5
                }
            }
        }
        val topArtist = artistScores.maxByOrNull { it.value }?.key ?: pool.firstOrNull()?.artist ?: "Your Library"

        // 4. Smart Offline Mixes ("Made For You" — 5 personalized mixes)
        val mixes = buildSmartOfflineMixes(
            pool = pool,
            topArtist = topArtist,
            effectivePlayScore = ::effectivePlayScore,
            lastPlayedByTrack = lastPlayedByTrack,
            lateNightTrackIds = lateNightTrackIds,
            thirtyDaysAgoMs = thirtyDaysAgoMs
        )

        return HomeDashboardData(
            quickPicks = quickPicks,
            recentlyAdded = recentlyAdded,
            listenAgainTracks = listenAgainTracks,
            heavyRotationAlbums = heavyRotationAlbums,
            smartMixes = mixes,
            topArtistName = topArtist,
            totalTrackCount = tracks.size,
            newThisWeekCount = newThisWeekCount
        )
    }

    private fun buildSmartOfflineMixes(
        pool: List<TrackEntity>,
        topArtist: String,
        effectivePlayScore: (TrackEntity) -> Int,
        lastPlayedByTrack: Map<String, Long>,
        lateNightTrackIds: Set<String>,
        thirtyDaysAgoMs: Long
    ): List<SmartOfflineMix> {
        if (pool.isEmpty()) return emptyList()

        // Mix 1: Daily Mix 1 (balanced top-played + favorites + recent discoveries, artist-varied)
        val dailyRanked = pool.sortedWith(
            compareByDescending<TrackEntity> { effectivePlayScore(it) * 3 + if (it.isFavorite) 5 else 0 }
                .thenByDescending { it.dateAddedSec }
        )
        val dailyMixTracks = diversifyByArtist(dailyRanked, limit = 25, maxPerArtist = 3)
        val dailyArtists = dailyMixTracks.map { MetadataCleaner.splitCollaborators(it.artist).first() }.distinct().take(3)

        // Mix 2: Chill / Late Night Mix (lower BPM <= 108, chill/acoustic/ambient tags, or late-night sessions)
        val chillScored = pool.map { t ->
            var score = 0
            if (t.bpm in 50..108) score += 5
            else if (t.bpm in 109..116) score += 2
            val hay = "${t.genre} ${t.title} ${t.album}".lowercase()
            if (CHILL_KEYWORDS.any { hay.contains(it) }) score += 6
            if (t.id in lateNightTrackIds) score += 5
            if (t.isFavorite) score += 2
            t to score
        }.sortedWith(compareByDescending<Pair<TrackEntity, Int>> { it.second }.thenBy { it.first.bpm })
        val chillTracks = chillScored.filter { it.second > 0 }.map { it.first }
            .ifEmpty { pool.sortedBy { it.bpm } }
            .take(25)

        // Mix 3: High-Energy Mix (higher BPM >= 118, energetic genres, punchy/high-bitrate tracks)
        val energyScored = pool.map { t ->
            var score = 0
            if (t.bpm >= 122) score += 6
            else if (t.bpm >= 115) score += 3
            val hay = "${t.genre} ${t.title} ${t.album}".lowercase()
            if (ENERGY_KEYWORDS.any { hay.contains(it) }) score += 6
            if (t.bitrateKbps >= 320) score += 1
            if (effectivePlayScore(t) > 0) score += 1
            t to score
        }.sortedWith(compareByDescending<Pair<TrackEntity, Int>> { it.second }.thenByDescending { it.first.bpm })
        val energyTracks = energyScored.filter { it.second > 0 }.map { it.first }
            .ifEmpty { pool.sortedByDescending { it.bpm } }
            .take(25)

        // Mix 4: Forgotten Gems (unplayed or rarely played & not heard in 30 days)
        val forgotten = pool
            .sortedWith(
                compareBy<TrackEntity> { effectivePlayScore(it) }
                    .thenBy { lastPlayedByTrack[it.id] ?: 0L }
                    .thenBy { it.dateAddedSec }
            )
            .let { sorted ->
                val stale = sorted.filter { (lastPlayedByTrack[it.id] ?: 0L) < thirtyDaysAgoMs }
                (stale.ifEmpty { sorted }).take(25)
            }

        // Mix 5: Because You Listen to [Top Artist]
        val topArtistLower = topArtist.lowercase()
        val exactArtistTracks = pool.filter { t ->
            MetadataCleaner.splitCollaborators(t.artist).any { it.equals(topArtist, ignoreCase = true) } ||
                t.artist.lowercase().contains(topArtistLower)
        }
        val refGenres = exactArtistTracks.map { it.genre.lowercase() }.filter { it != "unknown" }.toSet()
        val avgBpm = exactArtistTracks.map { it.bpm }.average().takeIf { !it.isNaN() } ?: 120.0
        val relatedTracks = pool
            .filter { it !in exactArtistTracks }
            .sortedBy { t ->
                val genrePenalty = if (t.genre.lowercase() in refGenres) 0 else 20
                genrePenalty + kotlin.math.abs(t.bpm - avgBpm).toInt()
            }
        val artistMixTracks = (exactArtistTracks.take(15) + relatedTracks.take(10)).distinctBy { it.id }.take(25)

        // Mix 6: Unheard Gems (0 plays)
        val unheardGems = pool
            .filter { effectivePlayScore(it) == 0 }
            .sortedByDescending { it.dateAddedSec }
            .take(25)

        // Mix 7: Heavy Rotation (top most-played)
        val heavyRotation = pool
            .filter { effectivePlayScore(it) > 0 }
            .sortedWith(
                compareByDescending<TrackEntity> { effectivePlayScore(it) }
                    .thenByDescending { lastPlayedByTrack[it.id] ?: 0L }
            )
            .take(25)

        // Mix 8: Added Together (cluster tracks added in the same recent week/session)
        val latestAddedSec = pool.maxOfOrNull { it.dateAddedSec } ?: 0L
        val addedTogether = pool
            .filter { kotlin.math.abs(latestAddedSec - it.dateAddedSec) <= TimeUnit.DAYS.toSeconds(14) }
            .sortedByDescending { it.dateAddedSec }
            .take(25)

        // Mix 9: Same-Era Mix (dominant decade/year cluster in user's library)
        val decadeGroups = pool.filter { it.year in 1950..2030 }.groupBy { (it.year / 10) * 10 }
        val topDecadeEntry = decadeGroups.maxByOrNull { it.value.size }
        val sameEraMix = topDecadeEntry?.let { (decade, eraTracks) ->
            SmartOfflineMix(
                id = "mix_same_era_$decade",
                title = "${decade}s Time Capsule",
                subtitle = "${eraTracks.size} tracks from the ${decade}s era",
                reasonTag = "SAME-ERA MIX",
                palette = MixPalette.INDIGO_MIDNIGHT,
                tracks = eraTracks.sortedByDescending { effectivePlayScore(it) }.take(25)
            )
        }

        val list = mutableListOf(
            SmartOfflineMix(
                id = "mix_daily_1",
                title = "Daily Mix 1",
                subtitle = dailyArtists.joinToString(", ").ifBlank { "Your personal rotation" },
                reasonTag = "MADE FOR YOU",
                palette = MixPalette.CYAN_DEEP,
                tracks = dailyMixTracks
            ),
            SmartOfflineMix(
                id = "mix_unheard_gems",
                title = "Unheard Gems",
                subtitle = "0 plays • Fresh local tracks waiting to be discovered",
                reasonTag = "0 PLAYS",
                palette = MixPalette.EMERALD_GEMS,
                tracks = unheardGems
            ),
            SmartOfflineMix(
                id = "mix_heavy_rotation",
                title = "Heavy Rotation",
                subtitle = "Your most-played anthems on repeat",
                reasonTag = "TOP ROTATION",
                palette = MixPalette.CORAL_ENERGY,
                tracks = heavyRotation
            ),
            SmartOfflineMix(
                id = "mix_added_together",
                title = "Added Together",
                subtitle = "Time-capsule batch from your latest music drop",
                reasonTag = "TIME CAPSULE",
                palette = MixPalette.AMBER_ARTIST,
                tracks = addedTogether
            ),
            SmartOfflineMix(
                id = "mix_chill_night",
                title = "Chill & Late Night",
                subtitle = "Low-BPM acoustic, ambient & late-hour favorites",
                reasonTag = "MOOD • SMOOTH",
                palette = MixPalette.INDIGO_MIDNIGHT,
                tracks = chillTracks
            ),
            SmartOfflineMix(
                id = "mix_high_energy",
                title = "High-Energy Mix",
                subtitle = "Upbeat tempo, driving bass & punchy dynamics",
                reasonTag = "HIGH BPM",
                palette = MixPalette.CORAL_ENERGY,
                tracks = energyTracks
            ),
            SmartOfflineMix(
                id = "mix_forgotten_gems",
                title = "Forgotten Gems",
                subtitle = "Deep cuts & tracks waiting for another spin",
                reasonTag = "REDISCOVER",
                palette = MixPalette.EMERALD_GEMS,
                tracks = forgotten
            ),
            SmartOfflineMix(
                id = "mix_top_artist",
                title = "Because You Listen to $topArtist",
                subtitle = "Tracks by $topArtist plus tempo-matched picks",
                reasonTag = "ARTIST FOCUS",
                palette = MixPalette.AMBER_ARTIST,
                tracks = artistMixTracks
            )
        )
        if (sameEraMix != null) list.add(4, sameEraMix)
        return list.filter { it.tracks.isNotEmpty() }
    }

    /**
     * Sonic Adventure (Mood-Bridge Builder):
     * Picks an 8–12 track playlist starting at [startTrack] and ending at [endTrack], smoothly
     * interpolating BPM, acoustic energy score, and genre/vibe affinity at each step.
     */
    fun buildSonicAdventureBridge(
        library: List<TrackEntity>,
        startTrack: TrackEntity,
        endTrack: TrackEntity,
        totalTracks: Int = 10
    ): List<TrackEntity> {
        if (startTrack.id == endTrack.id) return listOf(startTrack)
        val targetCount = totalTracks.coerceIn(4, 12)
        val candidates = library.filter { it.id != startTrack.id && it.id != endTrack.id }.toMutableList()
        if (candidates.isEmpty()) return listOf(startTrack, endTrack)

        fun energyScore(t: TrackEntity): Float {
            val hay = "${t.genre} ${t.vibeTagsCsv} ${t.title}".lowercase()
            var score = ((t.bpm.coerceIn(60, 180) - 60f) / 120f).coerceIn(0f, 1f)
            if (ENERGY_KEYWORDS.any { hay.contains(it) }) score = (score + 0.25f).coerceAtMost(1f)
            if (CHILL_KEYWORDS.any { hay.contains(it) }) score = (score - 0.25f).coerceAtLeast(0f)
            return score
        }

        val startBpm = startTrack.bpm.coerceIn(60, 180).toFloat()
        val endBpm = endTrack.bpm.coerceIn(60, 180).toFloat()
        val startEnergy = energyScore(startTrack)
        val endEnergy = energyScore(endTrack)

        val steps = (targetCount - 2).coerceAtMost(candidates.size)
        val bridge = ArrayList<TrackEntity>(steps + 2)
        bridge.add(startTrack)

        val usedArtists = mutableMapOf<String, Int>()
        fun primaryArtist(t: TrackEntity) = MetadataCleaner.splitCollaborators(t.artist).firstOrNull()?.lowercase() ?: t.artist.lowercase()
        usedArtists[primaryArtist(startTrack)] = 1

        for (step in 1..steps) {
            val frac = step.toFloat() / (steps + 1).toFloat()
            val desiredBpm = startBpm + (endBpm - startBpm) * frac
            val desiredEnergy = startEnergy + (endEnergy - startEnergy) * frac
            val prevTrack = bridge.last()

            val bestIdx = candidates.indices.minByOrNull { idx ->
                val c = candidates[idx]
                val bpmDiff = kotlin.math.abs(c.bpm.coerceIn(60, 180) - desiredBpm) / 120f
                val energyDiff = kotlin.math.abs(energyScore(c) - desiredEnergy)
                val genreBonus = if (
                    c.genre.equals(prevTrack.genre, true) ||
                    (frac > 0.6f && c.genre.equals(endTrack.genre, true))
                ) -0.10f else 0f
                val artistPenalty = (usedArtists[primaryArtist(c)] ?: 0) * 0.18f
                bpmDiff * 0.55f + energyDiff * 0.45f + genreBonus + artistPenalty
            } ?: break

            val chosen = candidates.removeAt(bestIdx)
            bridge.add(chosen)
            val artKey = primaryArtist(chosen)
            usedArtists[artKey] = (usedArtists[artKey] ?: 0) + 1
        }
        bridge.add(endTrack)
        return bridge
    }

    private fun diversifyByArtist(
        sorted: List<TrackEntity>,
        limit: Int,
        maxPerArtist: Int
    ): List<TrackEntity> {
        val result = ArrayList<TrackEntity>(limit)
        val counts = mutableMapOf<String, Int>()
        for (t in sorted) {
            if (result.size >= limit) break
            val key = MetadataCleaner.splitCollaborators(t.artist).first().lowercase()
            val c = counts[key] ?: 0
            if (c < maxPerArtist) {
                result.add(t)
                counts[key] = c + 1
            }
        }
        if (result.size < limit) {
            val existingIds = result.map { it.id }.toHashSet()
            for (t in sorted) {
                if (result.size >= limit) break
                if (t.id !in existingIds) result.add(t)
            }
        }
        return result
    }

    /**
     * Applies search query, quick-filter chip, and sort mode cleanly in one pass.
     */
    fun filterAndSortSongs(
        tracks: List<TrackEntity>,
        query: String,
        lyricsMatchIds: Set<String>,
        quickFilter: SongQuickFilter,
        needsCleanupIds: Set<String>,
        sortMode: SongSortMode,
        nowMs: Long = System.currentTimeMillis()
    ): List<TrackEntity> {
        val q = query.trim().lowercase()
        val sevenDaysAgoSec = (nowMs / 1000L) - TimeUnit.DAYS.toSeconds(7)

        val filtered = tracks.filter { t ->
            val matchesQuery = q.isEmpty() ||
                t.title.lowercase().contains(q) ||
                t.artist.lowercase().contains(q) ||
                t.album.lowercase().contains(q) ||
                t.folderPath.lowercase().contains(q) ||
                t.id in lyricsMatchIds

            if (!matchesQuery) return@filter false

            when (quickFilter) {
                SongQuickFilter.ALL -> true
                SongQuickFilter.NEW_7_DAYS -> t.dateAddedSec >= sevenDaysAgoSec
                SongQuickFilter.FAVORITES -> t.isFavorite
                SongQuickFilter.HIGH_RES -> isHighResOrLossless(t)
                SongQuickFilter.NEEDS_CLEANUP -> t.id in needsCleanupIds
            }
        }

        return when (sortMode) {
            SongSortMode.RECENTLY_ADDED -> filtered.sortedWith(
                compareByDescending<TrackEntity> { it.dateAddedSec }
                    .thenBy { it.title.lowercase() }
            )
            SongSortMode.TITLE_AZ -> filtered.sortedWith(
                compareBy<TrackEntity> { it.title.trim().lowercase() }
                    .thenBy { it.artist.lowercase() }
            )
            SongSortMode.ARTIST_AZ -> filtered.sortedWith(
                compareBy<TrackEntity> { it.artist.trim().lowercase() }
                    .thenBy { it.title.lowercase() }
            )
            SongSortMode.MOST_PLAYED -> filtered.sortedWith(
                compareByDescending<TrackEntity> { it.playCount }
                    .thenBy { it.title.lowercase() }
            )
            SongSortMode.DURATION -> filtered.sortedWith(
                compareByDescending<TrackEntity> { it.durationMs }
                    .thenBy { it.title.lowercase() }
            )
        }
    }

    fun isHighResOrLossless(track: TrackEntity): Boolean {
        val badge = track.formatBadge.uppercase()
        val mime = track.mimeType.lowercase()
        val isLossy = badge.startsWith("MP3") || badge.startsWith("AAC") || badge.startsWith("OGG") || badge.startsWith("OPUS") ||
            mime.contains("mpeg") || mime.contains("mp4") || mime.contains("ogg") || mime.contains("opus")
        if (isLossy) return false
        return badge.contains("FLAC") ||
            badge.contains("WAV") ||
            badge.contains("ALAC") ||
            badge.contains("PCM") ||
            mime.contains("flac") ||
            track.bitrateKbps >= 700 ||
            track.sampleRateHz > 48000 ||
            track.bitDepth >= 24
    }

    /**
     * Computes the floating scrubber bubble label for a track under the active [SongSortMode].
     */
    fun fastScrollBubbleLabel(track: TrackEntity, sortMode: SongSortMode, nowMs: Long = System.currentTimeMillis()): String {
        return when (sortMode) {
            SongSortMode.TITLE_AZ -> alphaBucket(track.title)
            SongSortMode.ARTIST_AZ -> alphaBucket(track.artist)
            SongSortMode.RECENTLY_ADDED -> formatMonthOrRelative(track.dateAddedSec, nowMs)
            SongSortMode.MOST_PLAYED -> "${track.playCount} plays"
            SongSortMode.DURATION -> {
                val totalSec = (track.durationMs.coerceAtLeast(0L) / 1000L).toInt()
                String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
            }
        }
    }

    fun relativeAddedTag(dateAddedSec: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diffSec = ((nowMs / 1000L) - dateAddedSec).coerceAtLeast(0L)
        val days = diffSec / 86_400L
        return when {
            days == 0L -> "Today"
            days == 1L -> "Yesterday"
            days < 7L -> "${days}d ago"
            days < 30L -> "${days / 7}w ago"
            else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(dateAddedSec * 1000L))
        }
    }

    private fun alphaBucket(text: String): String {
        val first = text.trim().firstOrNull()?.uppercaseChar() ?: return "#"
        return if (first in 'A'..'Z') first.toString() else "#"
    }

    private fun formatMonthOrRelative(dateAddedSec: Long, nowMs: Long): String {
        val diffDays = (((nowMs / 1000L) - dateAddedSec).coerceAtLeast(0L)) / 86_400L
        return when {
            diffDays == 0L -> "Today"
            diffDays < 7L -> "This Week"
            else -> SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(Date(dateAddedSec * 1000L))
        }
    }
}
