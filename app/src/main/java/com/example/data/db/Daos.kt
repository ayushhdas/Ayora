package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks WHERE isHidden = 0 ORDER BY isBuiltIn ASC, title COLLATE NOCASE ASC")
    fun observeAllTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE isHidden = 0")
    suspend fun getAllTracksOnce(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    suspend fun getTrackById(id: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE isFavorite = 1 AND isHidden = 0 ORDER BY title COLLATE NOCASE ASC")
    fun observeFavorites(): Flow<List<TrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tracks: List<TrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(track: TrackEntity)

    @Update
    suspend fun update(track: TrackEntity)

    @Query("UPDATE tracks SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("UPDATE tracks SET playCount = playCount + 1 WHERE id = :id")
    suspend fun incrementPlayCount(id: String)

    @Query("UPDATE tracks SET coverUrl = :coverUrl, artistPhotoUrl = COALESCE(:artistPhotoUrl, artistPhotoUrl), album = COALESCE(:officialAlbum, album) WHERE id = :id")
    suspend fun updateEnrichment(id: String, coverUrl: String?, artistPhotoUrl: String?, officialAlbum: String?)

    @Query("UPDATE tracks SET title = :title, artist = :artist, album = :album, coverUrl = :coverUrl, artistPhotoUrl = COALESCE(:artistPhotoUrl, artistPhotoUrl) WHERE id = :id")
    suspend fun updateCleanEnrichment(id: String, title: String, artist: String, album: String, coverUrl: String?, artistPhotoUrl: String?)

    @Query("UPDATE tracks SET title = :title, artist = :artist, album = :album, year = :year, customCoverUri = :customCoverUri WHERE id = :id")
    suspend fun updateTrackMetadata(id: String, title: String, artist: String, album: String, year: Int, customCoverUri: String?)

    @Query("UPDATE tracks SET vibeTagsCsv = :vibeTagsCsv WHERE id = :id")
    suspend fun updateVibeTags(id: String, vibeTagsCsv: String)

    @Query("UPDATE tracks SET producerCredits = :credits WHERE id = :id")
    suspend fun updateProducerCredits(id: String, credits: String)

    @Query("UPDATE tracks SET contentUri = :localUri, folderPath = :folderPath, sizeBytes = :sizeBytes, isOnline = 0, isOfflineCached = 1 WHERE id = :id")
    suspend fun markOfflineSaved(id: String, localUri: String, folderPath: String, sizeBytes: Long)

    @Query("SELECT * FROM tracks WHERE onlineVideoId = :videoId LIMIT 1")
    suspend fun findByOnlineVideoId(videoId: String): TrackEntity?

    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM tracks WHERE isBuiltIn = 0 AND isOnline = 0 AND contentUri NOT IN (:activeUris)")
    suspend fun deleteStaleDeviceTracks(activeUris: List<String>)
}

@Dao
interface LyricsDao {
    @Query("SELECT * FROM lyrics WHERE trackId = :trackId LIMIT 1")
    fun observeLyrics(trackId: String): Flow<LyricsEntity?>

    @Query("SELECT * FROM lyrics WHERE trackId = :trackId LIMIT 1")
    suspend fun getLyricsOnce(trackId: String): LyricsEntity?

    @Query("SELECT * FROM lyrics WHERE syncedLrc LIKE '%' || :query || '%' OR plainText LIKE '%' || :query || '%'")
    suspend fun searchLyrics(query: String): List<LyricsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(lyrics: LyricsEntity)

    @Query("UPDATE lyrics SET offsetMs = :offsetMs WHERE trackId = :trackId")
    suspend fun updateOffset(trackId: String, offsetMs: Int)

    @Query("SELECT * FROM lyrics")
    suspend fun getAllLyricsOnce(): List<LyricsEntity>

    @Query("DELETE FROM lyrics WHERE trackId IN (:trackIds)")
    suspend fun deleteByTrackIds(trackIds: List<String>)
}

@Dao
interface ListeningSessionDao {
    @Query("SELECT * FROM listening_sessions WHERE startedAtMs >= :sinceMs ORDER BY startedAtMs DESC")
    fun observeSessionsSince(sinceMs: Long): Flow<List<ListeningSessionEntity>>

    @Query("SELECT * FROM listening_sessions ORDER BY startedAtMs DESC")
    suspend fun getAllSessionsOnce(): List<ListeningSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: ListeningSessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(sessions: List<ListeningSessionEntity>)
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY createdAtMs DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists ORDER BY createdAtMs DESC")
    suspend fun getPlaylistsOnce(): List<PlaylistEntity>

    @Query("SELECT trackId FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY sortOrder ASC")
    fun observeTrackIdsForPlaylist(playlistId: Long): Flow<List<String>>

    @Query("SELECT trackId FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY sortOrder ASC")
    suspend fun getTrackIdsForPlaylistOnce(playlistId: Long): List<String>

    @Query("SELECT * FROM playlist_tracks ORDER BY playlistId ASC, sortOrder ASC")
    fun observeAllCrossRefs(): Flow<List<PlaylistTrackCrossRef>>

    @Query("SELECT playlistId FROM playlist_tracks WHERE trackId = :trackId")
    suspend fun getPlaylistIdsContainingTrack(trackId: String): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addTrackToPlaylist(ref: PlaylistTrackCrossRef)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addTracksToPlaylist(refs: List<PlaylistTrackCrossRef>)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: Long)

    @Query("DELETE FROM playlist_tracks WHERE trackId IN (:trackIds)")
    suspend fun removeTracksFromAllPlaylists(trackIds: List<String>)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)
}

@Dao
interface BluetoothProfileDao {
    @Query("SELECT * FROM bluetooth_profiles ORDER BY lastUsedMs DESC")
    fun observeProfiles(): Flow<List<BluetoothProfileEntity>>

    @Query("SELECT * FROM bluetooth_profiles ORDER BY lastUsedMs DESC")
    suspend fun getAllOnce(): List<BluetoothProfileEntity>

    @Query("SELECT * FROM bluetooth_profiles WHERE deviceKey = :deviceKey LIMIT 1")
    suspend fun getProfile(deviceKey: String): BluetoothProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: BluetoothProfileEntity)
}

@Dao
interface EqPresetDao {
    @Query("SELECT * FROM custom_eq_presets ORDER BY name COLLATE NOCASE ASC")
    fun observeCustomPresets(): Flow<List<CustomEqPresetEntity>>

    @Query("SELECT * FROM custom_eq_presets")
    suspend fun getAllOnce(): List<CustomEqPresetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(preset: CustomEqPresetEntity)

    @Query("DELETE FROM custom_eq_presets WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface RoomPresetDao {
    @Query("SELECT * FROM room_presets ORDER BY name COLLATE NOCASE ASC")
    fun observeRoomPresets(): Flow<List<RoomPresetEntity>>

    @Query("SELECT * FROM room_presets")
    suspend fun getAllOnce(): List<RoomPresetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(preset: RoomPresetEntity)
}

@Dao
interface LyricTranslationDao {
    @Query("SELECT * FROM lyric_translations WHERE trackId = :trackId AND targetLang = :targetLang LIMIT 1")
    suspend fun getTranslation(trackId: String, targetLang: String): LyricTranslationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LyricTranslationEntity)

    @Query("DELETE FROM lyric_translations WHERE trackId IN (:trackIds)")
    suspend fun deleteByTrackIds(trackIds: List<String>)
}

@Dao
interface TrackBookmarkDao {
    @Query("SELECT * FROM track_bookmarks")
    fun observeAllBookmarks(): Flow<List<TrackBookmarkEntity>>

    @Query("SELECT * FROM track_bookmarks WHERE trackId = :trackId LIMIT 1")
    suspend fun getBookmark(trackId: String): TrackBookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bookmark: TrackBookmarkEntity)

    @Query("DELETE FROM track_bookmarks WHERE trackId = :trackId")
    suspend fun delete(trackId: String)

    @Query("DELETE FROM track_bookmarks WHERE trackId IN (:trackIds)")
    suspend fun deleteByTrackIds(trackIds: List<String>)
}

@Dao
interface BlacklistDao {
    @Query("SELECT * FROM blacklist_entries ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<BlacklistEntity>>

    @Query("SELECT * FROM blacklist_entries")
    suspend fun getAllOnce(): List<BlacklistEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: BlacklistEntity)

    @Query("DELETE FROM blacklist_entries WHERE entryKey = :entryKey")
    suspend fun delete(entryKey: String)
}

@Dao
interface LinkedTrackDao {
    @Query("SELECT * FROM linked_track_pairs")
    fun observeAllPairs(): Flow<List<LinkedTrackPairEntity>>

    @Query("SELECT * FROM linked_track_pairs")
    suspend fun getAllPairsOnce(): List<LinkedTrackPairEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pair: LinkedTrackPairEntity)

    @Query("DELETE FROM linked_track_pairs WHERE firstTrackId = :trackId OR secondTrackId = :trackId")
    suspend fun unlinkTrack(trackId: String)
}

@Dao
interface SavedQueueDao {
    @Query("SELECT * FROM saved_queues ORDER BY updatedAtMs DESC")
    fun observeAllQueues(): Flow<List<SavedQueueEntity>>

    @Query("SELECT * FROM saved_queues")
    suspend fun getAllQueuesOnce(): List<SavedQueueEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(queue: SavedQueueEntity)

    @Query("DELETE FROM saved_queues WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface TrackAudioMemoryDao {
    @Query("SELECT * FROM track_audio_memory")
    fun observeAll(): Flow<List<TrackAudioMemoryEntity>>

    @Query("SELECT * FROM track_audio_memory")
    suspend fun getAllOnce(): List<TrackAudioMemoryEntity>

    @Query("SELECT * FROM track_audio_memory WHERE trackId = :trackId LIMIT 1")
    suspend fun getForTrack(trackId: String): TrackAudioMemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(memory: TrackAudioMemoryEntity)

    @Query("DELETE FROM track_audio_memory WHERE trackId = :trackId")
    suspend fun delete(trackId: String)
}
