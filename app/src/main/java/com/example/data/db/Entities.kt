package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tracks",
    indices = [Index(value = ["contentUri"], unique = true)]
)
data class TrackEntity(
    @PrimaryKey val id: String,
    val contentUri: String,
    val rawFileName: String,
    val title: String,
    val artist: String,
    val album: String,
    val year: Int = 0,
    val genre: String = "Unknown",
    val durationMs: Long,
    val folderPath: String = "Built-In Lab",
    val sizeBytes: Long = 0L,
    val mimeType: String = "audio/pcm",
    val bitrateKbps: Int = 1536,
    val sampleRateHz: Int = 48000,
    val bitDepth: Int = 24,
    val formatBadge: String = "PCM 48kHz",
    val qualityVerdict: String = "Verified Authentic",
    val isFavorite: Boolean = false,
    val coverUrl: String? = null,
    val customCoverUri: String? = null,
    val artistPhotoUrl: String? = null,
    val bpm: Int = 120,
    val musicalKey: String = "A Minor",
    val replayGainDb: Float = 0f,
    val dateAddedSec: Long = System.currentTimeMillis() / 1000L,
    val playCount: Int = 0,
    val isBuiltIn: Boolean = false,
    val isHidden: Boolean = false,
    val isOnline: Boolean = false,
    val onlineVideoId: String? = null,
    val producerCredits: String = "",
    val vibeTagsCsv: String = "",
    val isOfflineCached: Boolean = false
)

@Entity(tableName = "lyrics")
data class LyricsEntity(
    @PrimaryKey val trackId: String,
    val syncedLrc: String? = null,
    val plainText: String? = null,
    val source: String = "Local",
    val offsetMs: Int = 0,
    val cachedCandidatesJson: String = "[]"
)

@Entity(
    tableName = "listening_sessions",
    indices = [Index(value = ["startedAtMs"]), Index(value = ["trackId"])]
)
data class ListeningSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val trackId: String,
    val trackTitle: String,
    val trackArtist: String,
    val trackAlbum: String,
    val trackGenre: String,
    val startedAtMs: Long,
    val durationListenedMs: Long,
    val completed: Boolean
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"]
)
data class PlaylistTrackCrossRef(
    val playlistId: Long,
    val trackId: String,
    val sortOrder: Int = 0
)

@Entity(tableName = "bluetooth_profiles")
data class BluetoothProfileEntity(
    @PrimaryKey val deviceKey: String,
    val deviceName: String,
    val delayMs: Int = 220,
    val speakerVolume: Float = 1.0f,
    val soundbarVolume: Float = 1.0f,
    val linkVolumes: Boolean = false,
    val speakerEqCsv: String = "0,0,0,0,0,0,0,0,0,0",
    val soundbarEqCsv: String = "3.5,3,2,0.5,-0.5,0,1,1.5,1,0.5",
    val speakerPresetId: String = "flat",
    val soundbarPresetId: String = "warm_soundbar",
    val lastUsedMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_eq_presets")
data class CustomEqPresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val bandsCsv: String
)

@Entity(tableName = "room_presets")
data class RoomPresetEntity(
    @PrimaryKey val name: String,
    val tabletX: Float,
    val tabletY: Float,
    val soundbarX: Float,
    val soundbarY: Float,
    val listenerX: Float,
    val listenerY: Float,
    val stereoWidth: Float
)

@Entity(
    tableName = "lyric_translations",
    primaryKeys = ["trackId", "targetLang"]
)
data class LyricTranslationEntity(
    val trackId: String,
    val targetLang: String,
    val translatedLinesJson: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "track_bookmarks")
data class TrackBookmarkEntity(
    @PrimaryKey val trackId: String,
    val positionMs: Long,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "blacklist_entries")
data class BlacklistEntity(
    @PrimaryKey val entryKey: String, // "TRACK:<id>" or "ARTIST:<lowercase>"
    val type: String, // "TRACK" or "ARTIST"
    val label: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "linked_track_pairs")
data class LinkedTrackPairEntity(
    @PrimaryKey val firstTrackId: String,
    val secondTrackId: String
)

@Entity(tableName = "saved_queues")
data class SavedQueueEntity(
    @PrimaryKey val id: String,
    val name: String,
    val trackIdsCsv: String,
    val currentIndex: Int = 0,
    val positionMs: Long = 0L,
    val currentTrackId: String = "",
    val isLocked: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "track_audio_memory")
data class TrackAudioMemoryEntity(
    @PrimaryKey val trackId: String,
    val skipIntroMs: Long = 0L,
    val endTrimMs: Long = 0L, // 0 = play full track; otherwise finish/advance at endTrimMs
    val customSpeed: Float = 1.0f,
    val customPitchSemitones: Float = 0f,
    val customEqPresetId: String? = null,
    val customMoodMode: String? = null,
    val updatedAtMs: Long = System.currentTimeMillis()
)
