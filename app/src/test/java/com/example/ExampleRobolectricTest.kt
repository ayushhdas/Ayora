package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.DualSyncDatabase
import com.example.data.db.ListeningSessionEntity
import com.example.data.db.TrackEntity
import com.example.data.wrapped.WrappedAnalyticsEngine
import com.example.data.wrapped.WrappedTimeRange
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("DualSync", appName)
    }

    @Test
    fun `room database persists tracks and wrapped listening sessions`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DualSyncDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val track = TrackEntity(
                id = "room_test_1",
                contentUri = "content://media/external/audio/media/42",
                rawFileName = "test.flac",
                title = "Acoustic Horizon",
                artist = "DualSync Studio",
                album = "Reference Sessions",
                durationMs = 210_000L,
                bitrateKbps = 1411,
                sampleRateHz = 48000,
                formatBadge = "FLAC 24-bit/48kHz"
            )
            db.trackDao().upsert(track)
            val fetched = db.trackDao().getTrackById("room_test_1")
            assertEquals("Acoustic Horizon", fetched?.title)

            val now = System.currentTimeMillis()
            db.listeningSessionDao().insert(
                ListeningSessionEntity(
                    trackId = track.id,
                    trackTitle = track.title,
                    trackArtist = track.artist,
                    trackAlbum = track.album,
                    trackGenre = "Electronic",
                    startedAtMs = now - 60_000L,
                    durationListenedMs = 180_000L,
                    completed = true
                )
            )
            val sessions = db.listeningSessionDao().getAllSessionsOnce()
            val report = WrappedAnalyticsEngine.computeReport(sessions, WrappedTimeRange.TODAY, now)
            assertEquals(3, report.totalMinutes)
            assertEquals("Acoustic Horizon", report.topSongs.first().name)
        } finally {
            db.close()
        }
    }
}
