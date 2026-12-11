package com.example

import com.example.data.cleaner.MetadataCleaner
import com.example.data.db.ListeningSessionEntity
import com.example.data.db.TrackEntity
import com.example.data.wrapped.WrappedAnalyticsEngine
import com.example.data.wrapped.WrappedTimeRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.concurrent.TimeUnit

class MetadataAndWrappedUnitTest {

    @Test
    fun filenameCleaner_stripsJunkTagsBitratesAndDuplicateArtistPrefix() {
        val cleaned = MetadataCleaner.clean(
            rawTitle = "[SPOTIFY-DOWNLOADER] Daft Punk - Instant Crush (Official Music Video)_320kbps #ringtone",
            rawArtist = "Daft Punk",
            rawAlbum = "Downloads",
            rawYear = 0
        )

        assertEquals("Instant Crush", cleaned.title)
        assertEquals("Daft Punk", cleaned.artist)
        assertEquals("Instant Crush - Single", cleaned.album)
        assertTrue(cleaned.changed)
    }

    @Test
    fun collaboratorSplitter_splitsFeatFtSlashCommaAndAmpersand() {
        val artists = MetadataCleaner.splitCollaborators("The Weeknd ft. Daft Punk, Gesaffelstein / Metro Boomin")
        assertEquals(listOf("The Weeknd", "Daft Punk", "Gesaffelstein", "Metro Boomin"), artists)
    }

    @Test
    fun duplicateFinder_groupsNormalizedMatchesAndRanksHighestBitrateFirst() {
        val t1 = TrackEntity(
            id = "1", contentUri = "u1", rawFileName = "a.mp3",
            title = "Midnight City (Official Audio)", artist = "M83", album = "Hurry Up",
            durationMs = 243_000L, sizeBytes = 4_000_000L, bitrateKbps = 128
        )
        val t2 = TrackEntity(
            id = "2", contentUri = "u2", rawFileName = "a.flac",
            title = "Midnight City", artist = "M83", album = "Hurry Up",
            durationMs = 244_000L, sizeBytes = 28_000_000L, bitrateKbps = 980
        )
        val t3 = TrackEntity(
            id = "3", contentUri = "u3", rawFileName = "b.mp3",
            title = "Completely Different Track", artist = "Other", album = "Other",
            durationMs = 190_000L, sizeBytes = 5_000_000L, bitrateKbps = 320
        )

        val dupes = MetadataCleaner.findDuplicates(listOf(t1, t2, t3))
        assertEquals(1, dupes.size)
        assertEquals(2, dupes.first().tracks.size)
        // Highest bitrate copy must be ranked first (best quality to keep)
        assertEquals("2", dupes.first().tracks.first().id)
    }

    @Test
    fun wrappedAnalytics_aggregatesTotalsStreakTopSongsAndNightOwlDna() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 15)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayLate = cal.timeInMillis
        val yesterdayLate = todayLate - TimeUnit.DAYS.toMillis(1)
        val twoDaysAgoLate = todayLate - TimeUnit.DAYS.toMillis(2)

        val sessions = listOf(
            ListeningSessionEntity(1, "t1", "Starlight", "Muse", "Black Holes", "Rock", todayLate, 240_000L, true),
            ListeningSessionEntity(2, "t1", "Starlight", "Muse", "Black Holes", "Rock", yesterdayLate, 240_000L, true),
            ListeningSessionEntity(3, "t2", "Resonance", "HOME", "Odyssey", "Synthwave", twoDaysAgoLate, 300_000L, true)
        )

        val report = WrappedAnalyticsEngine.computeReport(sessions, WrappedTimeRange.THIS_WEEK, nowMs = todayLate)

        assertEquals(13, report.totalMinutes) // (240+240+300)s = 780s = 13 min
        assertEquals(3, report.totalSessions)
        assertEquals(3, report.dailyStreakDays)
        assertEquals("Starlight", report.topSongs.first().name)
        assertEquals(2, report.topSongs.first().playCount)
        assertEquals("Muse", report.topArtists.first().name)
        assertEquals("Night Owl", report.peakTimeTitle)
        assertTrue(report.listeningDnaTitle.isNotBlank())
    }

    @Test
    fun metadataCleaner_stripsGenericYouTubeChannelsExtractsQuotedSongAndRejectsVoiceNotes() {
        assertTrue(MetadataCleaner.isGenericUploadChannel("T-Series"))
        assertTrue(MetadataCleaner.isGenericUploadChannel("Sony Music India"))
        assertTrue(MetadataCleaner.isGenericUploadChannel("Zee Music Company"))
        assertTrue(MetadataCleaner.isGenericUploadChannel("7clouds"))
        assertTrue(MetadataCleaner.isGenericUploadChannel("revel"))
        assertTrue(MetadataCleaner.isGenericUploadChannel("Unknown Artist"))

        val (title1, artist1) = MetadataCleaner.extractSearchQuery(
            rawTitle = """Full Video: "Kesariya" | Brahmastra | Ranbir Kapoor, Alia Bhatt | Arijit Singh""",
            rawArtist = "Sony Music India"
        )
        assertEquals("Kesariya", title1)
        assertEquals("", artist1)

        val (title2, artist2) = MetadataCleaner.extractSearchQuery(
            rawTitle = "Tum Hi Ho Full Video Song | Aashiqui 2 | Aditya Roy Kapur",
            rawArtist = "T-Series"
        )
        assertEquals("Tum Hi Ho", title2)
        assertEquals("", artist2)

        assertTrue(MetadataCleaner.isNonMusicAudio("WhatsApp/Media/WhatsApp Audio", "AUD-20260401-WA0012.opus", "AUD-20260401-WA0012"))
        assertTrue(MetadataCleaner.isNonMusicAudio("Recordings/Voice Recorder", "Call_123.m4a", "Meeting note"))
        assertTrue(MetadataCleaner.isNonMusicAudio("Audiobooks/Dune", "Chapter 01.mp3", "Chapter 1", genre = "Audiobook"))
        assertTrue(!MetadataCleaner.isNonMusicAudio("Music/Bollywood", "Kesariya.flac", "Kesariya", genre = "Pop"))
    }

    @Test
    fun bollywoodTitleCleaner_andItunesUpscaling_produceCleanQueriesAndHighResArt() {
        val cleanedQuery = MetadataCleaner.buildArtworkSearchQuery(
            rawTitle = """"Baby Doll" Ragini MMS 2 Sunny Leone Song | Meet Bros Anjjan | T-Series""",
            rawArtist = "T-Series"
        )
        assertEquals("Baby Doll Ragini MMS 2", cleanedQuery)

        val cleanedLiveQuery = MetadataCleaner.buildArtworkSearchQuery(
            rawTitle = "Channa Mereya (Full Audio Song) [4K] Official LIVE Music Video | Ae Dil Hai Mushkil",
            rawArtist = "Sony Music India"
        )
        assertEquals("Channa Mereya", cleanedLiveQuery)

        assertTrue(MetadataCleaner.isGenericUploadChannel("YRF"))
        assertTrue(MetadataCleaner.isGenericUploadChannel("Tips Official"))
        assertTrue(MetadataCleaner.isGenericUploadChannel("Speed Records"))
        assertTrue(MetadataCleaner.isGenericUploadChannel("Unknown Album"))

        val enricher = com.example.data.network.MetadataEnrichmentService()
        val upscaled = enricher.upscaleItunesArtworkUrl(
            "https://is1-ssl.mzstatic.com/image/thumb/Music115/v4/aa/bb/cc/source/100x100bb.jpg"
        )
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music115/v4/aa/bb/cc/source/1000x1000bb.jpg",
            upscaled
        )
    }
}
