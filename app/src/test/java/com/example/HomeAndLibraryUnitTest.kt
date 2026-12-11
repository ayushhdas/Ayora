package com.example

import com.example.data.db.ListeningSessionEntity
import com.example.data.db.TrackEntity
import com.example.data.library.HomeMixEngine
import com.example.data.library.SongQuickFilter
import com.example.data.library.SongSortMode
import com.example.service.ShuffleAndQueueEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class HomeAndLibraryUnitTest {

    private fun sampleTrack(
        id: String,
        title: String,
        artist: String,
        album: String = "Album",
        genre: String = "Electronic",
        durationMs: Long = 210_000L,
        dateAddedSec: Long = 1_700_000_000L,
        playCount: Int = 0,
        isFavorite: Boolean = false,
        bpm: Int = 120,
        bitrateKbps: Int = 320,
        formatBadge: String = "MP3 320kbps"
    ) = TrackEntity(
        id = id,
        contentUri = "content://media/$id",
        rawFileName = "$title.mp3",
        title = title,
        artist = artist,
        album = album,
        genre = genre,
        durationMs = durationMs,
        dateAddedSec = dateAddedSec,
        playCount = playCount,
        isFavorite = isFavorite,
        bpm = bpm,
        mimeType = if (formatBadge.contains("FLAC", true)) "audio/flac" else "audio/mpeg",
        bitDepth = if (formatBadge.contains("FLAC", true)) 24 else 16,
        bitrateKbps = bitrateKbps,
        formatBadge = formatBadge
    )

    @Test
    fun homeDashboard_curatesQuickPicksRecentlyAddedHeavyRotationAndFiveSmartMixes() {
        val nowMs = 1_760_000_000_000L
        val nowSec = nowMs / 1000L
        val tracks = listOf(
            sampleTrack("t1", "Fresh Drop", "Daft Punk", "RAM", "Electronic", 240_000L, nowSec - 100, playCount = 1, bpm = 126),
            sampleTrack("t2", "Night Breeze", "Tycho", "Dive", "Ambient", 260_000L, nowSec - 200, playCount = 0, bpm = 92),
            sampleTrack("t3", "Instant Crush", "Daft Punk", "RAM", "Electronic", 337_000L, nowSec - TimeUnit.DAYS.toSeconds(20), playCount = 14, isFavorite = true, bpm = 110),
            sampleTrack("t4", "Midnight City", "M83", "Hurry Up", "Synthwave", 243_000L, nowSec - TimeUnit.DAYS.toSeconds(45), playCount = 9, isFavorite = true, bpm = 128),
            sampleTrack("t5", "Acoustic Rain", "Bon Iver", "For Emma", "Acoustic", 215_000L, nowSec - TimeUnit.DAYS.toSeconds(60), playCount = 0, bpm = 84),
            sampleTrack("t6", "Hyperdrive", "Justice", "Cross", "Dance", 222_000L, nowSec - TimeUnit.DAYS.toSeconds(3), playCount = 4, bpm = 132),
            sampleTrack("t7", "Starlight", "Muse", "Black Holes", "Rock", 240_000L, nowSec - TimeUnit.DAYS.toSeconds(2), playCount = 6, isFavorite = true, bpm = 122),
            sampleTrack("t8", "Deep Echoes", "Boards of Canada", "Geogaddi", "Ambient", 290_000L, nowSec - TimeUnit.DAYS.toSeconds(90), playCount = 0, bpm = 88)
        )
        val sessions = listOf(
            ListeningSessionEntity(1, "t3", "Instant Crush", "Daft Punk", "RAM", "Electronic", nowMs - 3_600_000L, 300_000L, true),
            ListeningSessionEntity(2, "t3", "Instant Crush", "Daft Punk", "RAM", "Electronic", nowMs - 7_200_000L, 300_000L, true),
            ListeningSessionEntity(3, "t1", "Fresh Drop", "Daft Punk", "RAM", "Electronic", nowMs - 10_800_000L, 240_000L, true)
        )

        val dashboard = HomeMixEngine.buildDashboard(tracks, sessions, nowMs = nowMs)

        // Quick Picks fills 8 unique tracks (2x4 grid)
        assertEquals(8, dashboard.quickPicks.size)
        // Recently Added is strictly newest first
        assertEquals("t1", dashboard.recentlyAdded.first().id)
        assertEquals(4, dashboard.newThisWeekCount)
        // Listen Again puts most-played first
        assertEquals("t3", dashboard.listenAgainTracks.first().id)
        // Heavy Rotation Albums puts RAM (Daft Punk) first
        assertEquals("RAM", dashboard.heavyRotationAlbums.first().albumName)
        // All Smart Offline + Time-Capsule Mixes generated with dynamic Top Artist title
        assertTrue("Expected at least 8 smart/time-capsule mixes, got ${dashboard.smartMixes.size}", dashboard.smartMixes.size >= 8)
        assertTrue(dashboard.smartMixes.any { it.title == "Daily Mix 1" })
        assertTrue(dashboard.smartMixes.any { it.title == "Unheard Gems" })
        assertTrue(dashboard.smartMixes.any { it.title == "Heavy Rotation" })
        assertTrue(dashboard.smartMixes.any { it.title == "Added Together" })
        assertTrue(dashboard.smartMixes.any { it.title == "Chill & Late Night" })
        assertTrue(dashboard.smartMixes.any { it.title == "High-Energy Mix" })
        assertTrue(dashboard.smartMixes.any { it.title == "Forgotten Gems" })
        assertTrue(dashboard.smartMixes.any { it.title == "Because You Listen to Daft Punk" })
    }

    @Test
    fun songFilterAndSort_handlesAllFiveSortModesQuickFiltersAndFastScrollBubbles() {
        val nowMs = 1_760_000_000_000L
        val nowSec = nowMs / 1000L
        val tFlacNew = sampleTrack(
            id = "a", title = "Zeta Wave", artist = "Alpha", durationMs = 180_000L,
            dateAddedSec = nowSec - 3600L, playCount = 2, isFavorite = false,
            bitrateKbps = 1120, formatBadge = "FLAC 24-bit/48kHz"
        )
        val tOldFav = sampleTrack(
            id = "b", title = "Aurora", artist = "Zed", durationMs = 315_000L,
            dateAddedSec = nowSec - TimeUnit.DAYS.toSeconds(40), playCount = 19, isFavorite = true,
            bitrateKbps = 320, formatBadge = "MP3 320kbps"
        )
        val tracks = listOf(tFlacNew, tOldFav)

        // Sort: Recently Added (Newest First)
        val byRecent = HomeMixEngine.filterAndSortSongs(tracks, "", emptySet(), SongQuickFilter.ALL, emptySet(), SongSortMode.RECENTLY_ADDED, nowMs)
        assertEquals("a", byRecent.first().id)
        assertEquals("Today", HomeMixEngine.fastScrollBubbleLabel(byRecent.first(), SongSortMode.RECENTLY_ADDED, nowMs))

        // Sort: Title A-Z
        val byTitle = HomeMixEngine.filterAndSortSongs(tracks, "", emptySet(), SongQuickFilter.ALL, emptySet(), SongSortMode.TITLE_AZ, nowMs)
        assertEquals("b", byTitle.first().id)
        assertEquals("A", HomeMixEngine.fastScrollBubbleLabel(byTitle.first(), SongSortMode.TITLE_AZ, nowMs))

        // Sort: Artist A-Z
        val byArtist = HomeMixEngine.filterAndSortSongs(tracks, "", emptySet(), SongQuickFilter.ALL, emptySet(), SongSortMode.ARTIST_AZ, nowMs)
        assertEquals("a", byArtist.first().id)
        assertEquals("A", HomeMixEngine.fastScrollBubbleLabel(byArtist.first(), SongSortMode.ARTIST_AZ, nowMs))

        // Sort: Most Played & Duration
        val byPlayed = HomeMixEngine.filterAndSortSongs(tracks, "", emptySet(), SongQuickFilter.ALL, emptySet(), SongSortMode.MOST_PLAYED, nowMs)
        assertEquals("b", byPlayed.first().id)
        val byDur = HomeMixEngine.filterAndSortSongs(tracks, "", emptySet(), SongQuickFilter.ALL, emptySet(), SongSortMode.DURATION, nowMs)
        assertEquals("b", byDur.first().id)

        // Quick filters: New (7d), Favorites, FLAC/High-Res, Needs Cleanup
        assertEquals(listOf("a"), HomeMixEngine.filterAndSortSongs(tracks, "", emptySet(), SongQuickFilter.NEW_7_DAYS, emptySet(), SongSortMode.TITLE_AZ, nowMs).map { it.id })
        assertEquals(listOf("b"), HomeMixEngine.filterAndSortSongs(tracks, "", emptySet(), SongQuickFilter.FAVORITES, emptySet(), SongSortMode.TITLE_AZ, nowMs).map { it.id })
        assertEquals(listOf("a"), HomeMixEngine.filterAndSortSongs(tracks, "", emptySet(), SongQuickFilter.HIGH_RES, emptySet(), SongSortMode.TITLE_AZ, nowMs).map { it.id })
        assertEquals(listOf("b"), HomeMixEngine.filterAndSortSongs(tracks, "", emptySet(), SongQuickFilter.NEEDS_CLEANUP, setOf("b"), SongSortMode.TITLE_AZ, nowMs).map { it.id })
    }

    @Test
    fun shuffleEngine_fisherYatesNoRepeat_linkedTracksStayConsecutive_albumShufflePreservesOrder() {
        val queue = listOf(
            sampleTrack("s0", "Intro", "Pink Floyd", album = "Dark Side"),
            sampleTrack("s1", "Breathe", "Pink Floyd", album = "Dark Side"),
            sampleTrack("s2", "Time", "Pink Floyd", album = "Dark Side"),
            sampleTrack("s3", "Track A", "Daft Punk", album = "Discovery"),
            sampleTrack("s4", "Track B", "Daft Punk", album = "Discovery"),
            sampleTrack("s5", "Blocked Song", "Blocked Artist", album = "Misc")
        )

        // Link s0 -> s1 -> s2 (must stay strictly consecutive even during Fisher-Yates shuffle)
        val links = mapOf("s0" to "s1", "s1" to "s2")
        val order = ShuffleAndQueueEngine.buildFisherYatesShuffleOrder(
            queue = queue,
            currentIndex = 3,
            linkedPairs = links,
            blacklistedTrackIds = emptySet(),
            blacklistedArtists = setOf("Blocked Artist"),
            random = Random(42)
        )

        // No repeats and blacklisted artist excluded
        assertEquals(order.size, order.distinct().size)
        assertFalse(5 in order)
        // s0, s1, s2 appear strictly consecutively in exact order
        val pos0 = order.indexOf(0)
        assertTrue(pos0 >= 0)
        assertEquals(1, order[pos0 + 1])
        assertEquals(2, order[pos0 + 2])

        // Shuffle Full Albums preserves intra-album order [0,1,2] and [3,4]
        val albumOrder = ShuffleAndQueueEngine.buildAlbumShuffleOrder(
            queue = queue,
            currentIndex = 0,
            blacklistedTrackIds = setOf("s5"),
            random = Random(7)
        )
        assertEquals(listOf(0, 1, 2, 3, 4), albumOrder)
    }

    @Test
    fun homeDashboard_enforcesHardBlacklistAndStrictMusicOnlySeparation() {
        val nowMs = 1_760_000_000_000L
        val nowSec = nowMs / 1000L
        val music1 = sampleTrack("m1", "Starlight", "Muse", "Black Holes", dateAddedSec = nowSec - 10, playCount = 5)
        val music2 = sampleTrack("m2", "Instant Crush", "Daft Punk", "RAM", dateAddedSec = nowSec - 20, playCount = 8)
        val blacklisted = sampleTrack("m3", "Sleep Rain", "Rain Sounds", "Sleep", dateAddedSec = nowSec - 5, playCount = 50)
        val whatsappVoice = sampleTrack("w1", "AUD-2026-WA0001", "Unknown", "WhatsApp Audio", dateAddedSec = nowSec - 2, playCount = 10)
            .copy(folderPath = "WhatsApp/Media/WhatsApp Audio", rawFileName = "AUD-2026-WA0001.opus")

        val dashboard = HomeMixEngine.buildDashboard(
            tracks = listOf(music1, music2, blacklisted, whatsappVoice),
            sessions = emptyList(),
            blacklistedTrackIds = setOf("m3"),
            blacklistedArtists = emptySet(),
            nowMs = nowMs
        )

        val allHomeIds = (
            dashboard.quickPicks +
                dashboard.recentlyAdded +
                dashboard.listenAgainTracks +
                dashboard.smartMixes.flatMap { it.tracks }
            ).map { it.id }.toSet()

        assertTrue("m1" in allHomeIds)
        assertTrue("m2" in allHomeIds)
        assertFalse("Blacklisted track must never appear on Home", "m3" in allHomeIds)
        assertFalse("WhatsApp audio must never appear on Music Home", "w1" in allHomeIds)
    }

    @Test
    fun sonicAdventureBridge_interpolatesSmoothlyFromStartToDestinationWithUniqueTracks() {
        val library = listOf(
            sampleTrack("start", "Soft Piano", "Nils Frahm", genre = "Ambient", bpm = 72),
            sampleTrack("m1", "Warm Acoustic", "Bon Iver", genre = "Acoustic", bpm = 86),
            sampleTrack("m2", "Indie Groove", "Phoenix", genre = "Indie", bpm = 104),
            sampleTrack("m3", "Synth Pulse", "M83", genre = "Synthwave", bpm = 118),
            sampleTrack("m4", "Club Drive", "Daft Punk", genre = "Electronic", bpm = 128),
            sampleTrack("m5", "Peak Rave", "Justice", genre = "Dance", bpm = 138),
            sampleTrack("end", "Drum & Bass Finale", "Pendulum", genre = "Electronic", bpm = 170)
        )

        val bridge = HomeMixEngine.buildSonicAdventureBridge(
            library = library,
            startTrack = library.first(),
            endTrack = library.last(),
            totalTracks = 7
        )

        assertEquals(7, bridge.size)
        assertEquals("start", bridge.first().id)
        assertEquals("end", bridge.last().id)
        assertEquals(bridge.size, bridge.map { it.id }.distinct().size)
        // Early bridge tracks should be noticeably calmer than late bridge tracks
        assertTrue(
            "Expected smoother tempo progression from early (${bridge[1].bpm}) to late (${bridge[5].bpm})",
            bridge[1].bpm < bridge[5].bpm
        )
    }
}
