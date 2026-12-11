package com.example.data.library

import android.content.ContentUris
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import com.example.audio.BuiltInSynthSource
import com.example.data.cleaner.MetadataCleaner
import com.example.data.db.BluetoothProfileEntity
import com.example.data.db.CustomEqPresetEntity
import com.example.data.db.DualSyncDatabase
import com.example.data.db.ListeningSessionEntity
import com.example.data.db.LyricsEntity
import com.example.data.db.PlaylistEntity
import com.example.data.db.PlaylistTrackCrossRef
import com.example.data.db.RoomPresetEntity
import com.example.data.db.SavedQueueEntity
import com.example.data.db.TrackAudioMemoryEntity
import com.example.data.db.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ScanSummary(
    val totalTracks: Int,
    val newlyAdded: Int,
    val removedStale: Int
)

/**
 * Scoped-storage MediaStore + SAF library scanner for Ayora.
 * Supports Folder Blacklist, Folder Whitelist, configurable Minimum Track Duration (default 30s),
 * and seeds the built-in studio reference tracks so Ayora plays immediately out of the box.
 */
class LibraryScanner(
    private val context: Context,
    private val db: DualSyncDatabase
) {
    companion object {
        private const val TAG = "LibraryScanner"
    }

    suspend fun seedBuiltInCalibrationTracks() = withContext(Dispatchers.IO) {
        val existing = db.trackDao().getAllTracksOnce().associateBy { it.id }
        val builtInEntities = BuiltInSynthSource.BUILT_IN_TRACKS.map { spec ->
            val prev = existing[spec.id]
            TrackEntity(
                id = spec.id,
                contentUri = "${BuiltInSynthSource.URI_PREFIX}${spec.id}",
                rawFileName = "${spec.id}.pcm",
                title = prev?.title ?: spec.title,
                artist = prev?.artist ?: spec.artist,
                album = prev?.album ?: spec.album,
                year = spec.year,
                genre = spec.genre,
                durationMs = spec.durationMs,
                folderPath = "Ayora Studio Lab",
                sizeBytes = (spec.durationMs * 48 * 8),
                mimeType = "audio/pcm",
                bitrateKbps = 3072,
                sampleRateHz = spec.sampleRateHz,
                bitDepth = spec.bitDepth,
                formatBadge = spec.formatLabel,
                qualityVerdict = "Studio Reference PCM",
                isFavorite = prev?.isFavorite ?: (spec.id == "synth_acoustic_ref"),
                coverUrl = prev?.coverUrl,
                customCoverUri = prev?.customCoverUri,
                artistPhotoUrl = prev?.artistPhotoUrl,
                bpm = spec.bpm,
                musicalKey = spec.musicalKey,
                replayGainDb = 0f,
                playCount = prev?.playCount ?: 0,
                isBuiltIn = true
            )
        }
        db.trackDao().upsertAll(builtInEntities)

        for (spec in BuiltInSynthSource.BUILT_IN_TRACKS) {
            if (db.lyricsDao().getLyricsOnce(spec.id) == null) {
                db.lyricsDao().upsert(
                    LyricsEntity(
                        trackId = spec.id,
                        syncedLrc = spec.syncedLrc,
                        plainText = spec.syncedLrc.replace(Regex("\\[\\d{2}:\\d{2}\\.\\d{2}]"), ""),
                        source = "Built-In Studio Sync",
                        offsetMs = 0
                    )
                )
            }
        }
    }

    suspend fun scanDeviceLibrary(
        excludedFolders: Set<String>,
        pinnedSafFolders: Set<String>,
        whitelistedFolders: Set<String> = emptySet(),
        minDurationSec: Int = 30
    ): ScanSummary = withContext(Dispatchers.IO) {
        seedBuiltInCalibrationTracks()

        val minDurationMs = (minDurationSec.coerceIn(0, 300)) * 1000L
        val existingMap = db.trackDao().getAllTracksOnce().associateBy { it.contentUri }
        val scannedTracks = mutableListOf<TrackEntity>()
        val activeUris = mutableListOf<String>()

        // 1. Scoped MediaStore.Audio.Media scan
        val projection = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.RELATIVE_PATH
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            projection.add(MediaStore.Audio.Media.BITRATE)
            projection.add(MediaStore.Audio.Media.GENRE)
        }

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ?"
        val selectionArgs = arrayOf(minDurationMs.toString())

        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection.toTypedArray(),
                selection,
                selectionArgs,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val yearCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val relPathCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
                val bitrateCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) cursor.getColumnIndex(MediaStore.Audio.Media.BITRATE) else -1
                val genreCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) cursor.getColumnIndex(MediaStore.Audio.Media.GENRE) else -1

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        mediaId
                    ).toString()

                    val folder = cursor.getString(relPathCol)?.trimEnd('/')?.ifBlank { "Music" } ?: "Music"
                    val displayName = cursor.getString(nameCol).orEmpty()
                    val rawTitle = cursor.getString(titleCol).orEmpty()
                    val rawArtist = cursor.getString(artistCol).orEmpty()
                    val rawAlbum = cursor.getString(albumCol).orEmpty()
                    val rawYear = cursor.getInt(yearCol)
                    val durationMs = cursor.getLong(durCol)
                    val sizeBytes = cursor.getLong(sizeCol)
                    val mime = cursor.getString(mimeCol) ?: "audio/mpeg"
                    val dateAdded = cursor.getLong(addedCol)
                    val rawBitrateBps = if (bitrateCol >= 0) cursor.getInt(bitrateCol) else 0
                    val bitrateKbps = if (rawBitrateBps > 0) {
                        rawBitrateBps / 1000
                    } else if (durationMs > 0) {
                        ((sizeBytes * 8L) / durationMs).toInt().coerceIn(64, 4608)
                    } else 320
                    val genre = if (genreCol >= 0) cursor.getString(genreCol)?.takeIf { it.isNotBlank() } ?: "Music" else "Music"

                    if (durationMs < minDurationMs) continue

                    // Apply Folder Whitelist first if non-empty
                    if (whitelistedFolders.isNotEmpty()) {
                        val inWhitelist = whitelistedFolders.any { wl ->
                            wl.isNotBlank() && (
                                folder.equals(wl, ignoreCase = true) ||
                                    folder.startsWith("$wl/", ignoreCase = true) ||
                                    folder.contains(wl, ignoreCase = true)
                                )
                        }
                        if (!inWhitelist) continue
                    }

                    // Apply Folder Blacklist & non-music voice-note/ringtone filter
                    if (excludedFolders.any { ex ->
                            ex.isNotBlank() && (
                                folder.equals(ex, ignoreCase = true) ||
                                    folder.startsWith("$ex/", ignoreCase = true) ||
                                    folder.contains(ex, ignoreCase = true)
                                )
                        } || MetadataCleaner.isNonMusicAudio(folder, displayName, rawAlbum, genre)
                    ) {
                        continue
                    }

                    activeUris.add(contentUri)
                    val prev = existingMap[contentUri]

                    val cleaned = MetadataCleaner.clean(rawTitle, rawArtist, rawAlbum, rawYear, displayName)
                    val formatLabel = buildFormatBadge(mime, displayName, bitrateKbps, 44100)
                    val safePrevCover = prev?.coverUrl?.takeUnless {
                        it.startsWith("content://media/external/audio/albumart")
                    }
                    val prevHasDirtyChannel = prev != null && (
                        MetadataCleaner.isGenericUploadChannel(prev.artist) ||
                            MetadataCleaner.isGenericUploadChannel(prev.album) ||
                            MetadataCleaner.clean(prev.title, prev.artist, prev.album, prev.year, displayName).changed
                        )
                    val resolvedTitle = if (prev == null || prevHasDirtyChannel) cleaned.title else prev.title
                    val resolvedArtist = if (prev == null || MetadataCleaner.isGenericUploadChannel(prev.artist)) cleaned.artist else prev.artist
                    val resolvedAlbum = if (prev == null || MetadataCleaner.isGenericUploadChannel(prev.album)) cleaned.album else prev.album

                    scannedTracks.add(
                        TrackEntity(
                            id = prev?.id ?: "ms_$mediaId",
                            contentUri = contentUri,
                            rawFileName = displayName,
                            title = resolvedTitle,
                            artist = resolvedArtist,
                            album = resolvedAlbum,
                            year = if (prev == null || prev.year <= 0) cleaned.year else prev.year,
                            genre = prev?.genre ?: genre,
                            durationMs = durationMs,
                            folderPath = folder,
                            sizeBytes = sizeBytes,
                            mimeType = mime,
                            bitrateKbps = bitrateKbps,
                            sampleRateHz = prev?.sampleRateHz ?: 44100,
                            bitDepth = if (mime.contains("flac", true) || displayName.endsWith(".flac", true)) 24 else 16,
                            formatBadge = prev?.formatBadge ?: formatLabel,
                            qualityVerdict = prev?.qualityVerdict ?: if (bitrateKbps >= 800) "Lossless Stream" else "Verified ${bitrateKbps} kbps",
                            isFavorite = prev?.isFavorite ?: false,
                            coverUrl = safePrevCover,
                            customCoverUri = prev?.customCoverUri,
                            artistPhotoUrl = prev?.artistPhotoUrl,
                            bpm = prev?.bpm ?: 116,
                            musicalKey = prev?.musicalKey ?: "C Major",
                            replayGainDb = prev?.replayGainDb ?: 0f,
                            dateAddedSec = dateAdded,
                            playCount = prev?.playCount ?: 0,
                            isBuiltIn = false,
                            isOnline = false,
                            onlineVideoId = null,
                            producerCredits = prev?.producerCredits.orEmpty(),
                            vibeTagsCsv = prev?.vibeTagsCsv.orEmpty(),
                            isOfflineCached = false
                        )
                    )
                }
            }
        }.onFailure { Log.w(TAG, "MediaStore scan skipped or denied: ${it.message}") }

        // 2. Optional pinned SAF folders scan
        for (treeUriStr in pinnedSafFolders) {
            scanSafTree(Uri.parse(treeUriStr), existingMap, scannedTracks, activeUris, minDurationMs)
        }

        val newlyAdded = scannedTracks.count { it.contentUri !in existingMap }
        if (scannedTracks.isNotEmpty()) {
            db.trackDao().upsertAll(scannedTracks)
        }
        val staleCount = existingMap.values.count { !it.isBuiltIn && it.contentUri !in activeUris }
        if (activeUris.isNotEmpty()) {
            db.trackDao().deleteStaleDeviceTracks(activeUris)
        }

        ScanSummary(
            totalTracks = db.trackDao().getAllTracksOnce().size,
            newlyAdded = newlyAdded,
            removedStale = staleCount
        )
    }

    private fun scanSafTree(
        treeUri: Uri,
        existingMap: Map<String, TrackEntity>,
        outTracks: MutableList<TrackEntity>,
        activeUris: MutableList<String>,
        minDurationMs: Long
    ) {
        runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val cols = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
            )
            context.contentResolver.query(childrenUri, cols, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val childId = c.getString(0)
                    val name = c.getString(1).orEmpty()
                    val mime = c.getString(2).orEmpty()
                    val size = c.getLong(3)
                    if (!mime.startsWith("audio/")) continue

                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId).toString()
                    activeUris.add(docUri)
                    val prev = existingMap[docUri]
                    val probe = probeAudioHeader(Uri.parse(docUri))
                    if (probe.durationMs < minDurationMs) continue
                    val cleaned = MetadataCleaner.clean(name, "", "", 0, name)
                    outTracks.add(
                        TrackEntity(
                            id = prev?.id ?: "saf_${docUri.hashCode()}",
                            contentUri = docUri,
                            rawFileName = name,
                            title = prev?.title ?: cleaned.title,
                            artist = prev?.artist ?: cleaned.artist,
                            album = prev?.album ?: cleaned.album,
                            year = prev?.year ?: cleaned.year,
                            durationMs = probe.durationMs,
                            folderPath = "SAF Folder",
                            sizeBytes = size,
                            mimeType = mime,
                            bitrateKbps = probe.bitrateKbps,
                            sampleRateHz = probe.sampleRateHz,
                            formatBadge = buildFormatBadge(mime, name, probe.bitrateKbps, probe.sampleRateHz),
                            isFavorite = prev?.isFavorite ?: false,
                            coverUrl = prev?.coverUrl,
                            customCoverUri = prev?.customCoverUri,
                            isBuiltIn = false
                        )
                    )
                }
            }
        }.onFailure { Log.w(TAG, "SAF tree scan skipped: ${it.message}") }
    }

    private data class AudioHeaderProbe(val durationMs: Long, val sampleRateHz: Int, val bitrateKbps: Int)

    private fun probeAudioHeader(uri: Uri): AudioHeaderProbe {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    val dur = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) / 1000L else 180_000L
                    val sr = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
                    val br = if (fmt.containsKey(MediaFormat.KEY_BIT_RATE)) fmt.getInteger(MediaFormat.KEY_BIT_RATE) / 1000 else 320
                    return AudioHeaderProbe(dur, sr, br)
                }
            }
            AudioHeaderProbe(180_000L, 44100, 320)
        } catch (_: Exception) {
            AudioHeaderProbe(180_000L, 44100, 320)
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun buildFormatBadge(mime: String, fileName: String, bitrateKbps: Int, sampleRateHz: Int): String {
        val ext = fileName.substringAfterLast('.', "").uppercase()
        val srKhz = if (sampleRateHz % 1000 == 0) "${sampleRateHz / 1000}kHz" else "${"%.1f".format(sampleRateHz / 1000f)}kHz"
        return when {
            ext == "FLAC" || mime.contains("flac", true) -> "FLAC 24-bit/$srKhz"
            ext == "WAV" || mime.contains("wav", true) -> "WAV $srKhz"
            ext == "ALAC" -> "ALAC $srKhz"
            ext == "OPUS" || mime.contains("opus", true) -> "OPUS ${bitrateKbps}k"
            ext == "OGG" || mime.contains("ogg", true) -> "OGG ${bitrateKbps}k"
            ext == "M4A" || ext == "AAC" || mime.contains("mp4", true) -> "AAC ${bitrateKbps}k"
            else -> "MP3 ${bitrateKbps} kbps"
        }
    }
}

/**
 * Ayora 1-Tap Backup & Restore + M3U/M3U8 Playlist Manager.
 * Exports/imports a complete `.json` snapshot containing playlists, saved queues (with exact timestamps),
 * custom synced lyrics, per-track EQ/trim/speed/pitch memory, Wrapped sessions, and custom EQ presets,
 * plus standalone `.m3u`/`.m3u8` playlist import & export via Android SAF.
 */
class BackupRestoreManager(
    private val context: Context,
    private val db: DualSyncDatabase
) {
    private suspend fun buildFullBackupJson(): JSONObject {
        val tracks = db.trackDao().getAllTracksOnce()
        val sessions = db.listeningSessionDao().getAllSessionsOnce()
        val playlists = db.playlistDao().getPlaylistsOnce()
        val savedQueues = db.savedQueueDao().getAllQueuesOnce()
        val lyrics = db.lyricsDao().getAllLyricsOnce()
        val trackMemory = db.trackAudioMemoryDao().getAllOnce()
        val btProfiles = db.bluetoothProfileDao().getAllOnce()
        val eqPresets = db.eqPresetDao().getAllOnce()
        val roomPresets = db.roomPresetDao().getAllOnce()

        return JSONObject().apply {
            put("app", "Ayora")
            put("schemaVersion", 2)
            put("exportedAtMs", System.currentTimeMillis())

            put("playlists", JSONArray().apply {
                for (pl in playlists) {
                    val trackIds = db.playlistDao().getTrackIdsForPlaylistOnce(pl.id)
                    put(JSONObject().apply {
                        put("name", pl.name)
                        put("createdAtMs", pl.createdAtMs)
                        put("trackIds", JSONArray(trackIds))
                    })
                }
            })

            put("savedQueues", JSONArray().apply {
                savedQueues.forEach { q ->
                    put(JSONObject().apply {
                        put("id", q.id)
                        put("name", q.name)
                        put("trackIdsCsv", q.trackIdsCsv)
                        put("currentIndex", q.currentIndex)
                        put("positionMs", q.positionMs)
                        put("currentTrackId", q.currentTrackId)
                        put("isLocked", q.isLocked)
                        put("updatedAtMs", q.updatedAtMs)
                    })
                }
            })

            put("lyrics", JSONArray().apply {
                lyrics.forEach { l ->
                    put(JSONObject().apply {
                        put("trackId", l.trackId)
                        put("syncedLrc", l.syncedLrc ?: "")
                        put("plainText", l.plainText ?: "")
                        put("source", l.source)
                        put("offsetMs", l.offsetMs)
                    })
                }
            })

            put("trackAudioMemory", JSONArray().apply {
                trackMemory.forEach { m ->
                    put(JSONObject().apply {
                        put("trackId", m.trackId)
                        put("skipIntroMs", m.skipIntroMs)
                        put("endTrimMs", m.endTrimMs)
                        put("customSpeed", m.customSpeed.toDouble())
                        put("customPitchSemitones", m.customPitchSemitones.toDouble())
                        put("customEqPresetId", m.customEqPresetId ?: "")
                        put("customMoodMode", m.customMoodMode ?: "")
                        put("updatedAtMs", m.updatedAtMs)
                    })
                }
            })

            put("metadataOverrides", JSONArray().apply {
                tracks.forEach { t ->
                    put(JSONObject().apply {
                        put("id", t.id)
                        put("title", t.title)
                        put("artist", t.artist)
                        put("album", t.album)
                        put("year", t.year)
                        put("isFavorite", t.isFavorite)
                        put("coverUrl", t.coverUrl ?: "")
                    })
                }
            })

            put("listeningSessions", JSONArray().apply {
                sessions.forEach { s ->
                    put(JSONObject().apply {
                        put("trackId", s.trackId)
                        put("trackTitle", s.trackTitle)
                        put("trackArtist", s.trackArtist)
                        put("trackAlbum", s.trackAlbum)
                        put("trackGenre", s.trackGenre)
                        put("startedAtMs", s.startedAtMs)
                        put("durationListenedMs", s.durationListenedMs)
                        put("completed", s.completed)
                    })
                }
            })

            put("bluetoothProfiles", JSONArray().apply {
                btProfiles.forEach { b ->
                    put(JSONObject().apply {
                        put("deviceKey", b.deviceKey)
                        put("deviceName", b.deviceName)
                        put("delayMs", b.delayMs)
                        put("speakerVolume", b.speakerVolume.toDouble())
                        put("soundbarVolume", b.soundbarVolume.toDouble())
                        put("linkVolumes", b.linkVolumes)
                        put("speakerEqCsv", b.speakerEqCsv)
                        put("soundbarEqCsv", b.soundbarEqCsv)
                    })
                }
            })

            put("customEqPresets", JSONArray().apply {
                eqPresets.forEach { eq ->
                    put(JSONObject().apply {
                        put("id", eq.id)
                        put("name", eq.name)
                        put("bandsCsv", eq.bandsCsv)
                    })
                }
            })

            put("roomPresets", JSONArray().apply {
                roomPresets.forEach { r ->
                    put(JSONObject().apply {
                        put("name", r.name)
                        put("tabletX", r.tabletX.toDouble())
                        put("tabletY", r.tabletY.toDouble())
                        put("soundbarX", r.soundbarX.toDouble())
                        put("soundbarY", r.soundbarY.toDouble())
                        put("listenerX", r.listenerX.toDouble())
                        put("listenerY", r.listenerY.toDouble())
                        put("stereoWidth", r.stereoWidth.toDouble())
                    })
                }
            })
        }
    }

    private suspend fun restoreFromJsonObject(root: JSONObject): String {
        var restoredPlaylists = 0
        var restoredQueues = 0
        var restoredLyrics = 0
        var restoredMemory = 0
        var restoredSessions = 0

        root.optJSONArray("playlists")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val name = o.optString("name").ifBlank { "Restored Playlist" }
                val plId = db.playlistDao().insertPlaylist(
                    PlaylistEntity(name = name, createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()))
                )
                o.optJSONArray("trackIds")?.let { tids ->
                    val refs = (0 until tids.length()).map { idx ->
                        PlaylistTrackCrossRef(plId, tids.getString(idx), idx)
                    }
                    if (refs.isNotEmpty()) db.playlistDao().addTracksToPlaylist(refs)
                }
                restoredPlaylists++
            }
        }

        root.optJSONArray("savedQueues")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                db.savedQueueDao().upsert(
                    SavedQueueEntity(
                        id = o.getString("id"),
                        name = o.optString("name", "Queue"),
                        trackIdsCsv = o.optString("trackIdsCsv"),
                        currentIndex = o.optInt("currentIndex", 0),
                        positionMs = o.optLong("positionMs", 0L),
                        currentTrackId = o.optString("currentTrackId", ""),
                        isLocked = o.optBoolean("isLocked", false),
                        updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis())
                    )
                )
                restoredQueues++
            }
        }

        root.optJSONArray("lyrics")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val tid = o.optString("trackId")
                if (tid.isNotBlank()) {
                    db.lyricsDao().upsert(
                        LyricsEntity(
                            trackId = tid,
                            syncedLrc = o.optString("syncedLrc").takeIf { it.isNotBlank() },
                            plainText = o.optString("plainText").takeIf { it.isNotBlank() },
                            source = o.optString("source", "Restored Backup"),
                            offsetMs = o.optInt("offsetMs", 0)
                        )
                    )
                    restoredLyrics++
                }
            }
        }

        root.optJSONArray("trackAudioMemory")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val tid = o.optString("trackId")
                if (tid.isNotBlank()) {
                    db.trackAudioMemoryDao().upsert(
                        TrackAudioMemoryEntity(
                            trackId = tid,
                            skipIntroMs = o.optLong("skipIntroMs", 0L),
                            endTrimMs = o.optLong("endTrimMs", 0L),
                            customSpeed = o.optDouble("customSpeed", 1.0).toFloat(),
                            customPitchSemitones = o.optDouble("customPitchSemitones", 0.0).toFloat(),
                            customEqPresetId = o.optString("customEqPresetId").takeIf { it.isNotBlank() },
                            customMoodMode = o.optString("customMoodMode").takeIf { it.isNotBlank() },
                            updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis())
                        )
                    )
                    restoredMemory++
                }
            }
        }

        root.optJSONArray("listeningSessions")?.let { arr ->
            val list = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ListeningSessionEntity(
                    trackId = o.optString("trackId"),
                    trackTitle = o.optString("trackTitle"),
                    trackArtist = o.optString("trackArtist"),
                    trackAlbum = o.optString("trackAlbum"),
                    trackGenre = o.optString("trackGenre"),
                    startedAtMs = o.optLong("startedAtMs"),
                    durationListenedMs = o.optLong("durationListenedMs"),
                    completed = o.optBoolean("completed")
                )
            }
            if (list.isNotEmpty()) db.listeningSessionDao().insertAll(list)
            restoredSessions = list.size
        }

        root.optJSONArray("bluetoothProfiles")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                db.bluetoothProfileDao().upsert(
                    BluetoothProfileEntity(
                        deviceKey = o.getString("deviceKey"),
                        deviceName = o.optString("deviceName"),
                        delayMs = o.optInt("delayMs", 220),
                        speakerVolume = o.optDouble("speakerVolume", 1.0).toFloat(),
                        soundbarVolume = o.optDouble("soundbarVolume", 1.0).toFloat(),
                        linkVolumes = o.optBoolean("linkVolumes", false),
                        speakerEqCsv = o.optString("speakerEqCsv"),
                        soundbarEqCsv = o.optString("soundbarEqCsv")
                    )
                )
            }
        }

        root.optJSONArray("customEqPresets")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                db.eqPresetDao().upsert(
                    CustomEqPresetEntity(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        bandsCsv = o.getString("bandsCsv")
                    )
                )
            }
        }

        root.optJSONArray("roomPresets")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                db.roomPresetDao().upsert(
                    RoomPresetEntity(
                        name = o.getString("name"),
                        tabletX = o.optDouble("tabletX", 0.5).toFloat(),
                        tabletY = o.optDouble("tabletY", 0.4).toFloat(),
                        soundbarX = o.optDouble("soundbarX", 0.5).toFloat(),
                        soundbarY = o.optDouble("soundbarY", 0.15).toFloat(),
                        listenerX = o.optDouble("listenerX", 0.5).toFloat(),
                        listenerY = o.optDouble("listenerY", 0.72).toFloat(),
                        stereoWidth = o.optDouble("stereoWidth", 1.0).toFloat()
                    )
                )
            }
        }

        return "Restored $restoredPlaylists playlists, $restoredQueues queues, $restoredLyrics lyrics, $restoredMemory track presets & $restoredSessions Wrapped sessions."
    }

    suspend fun exportBackupJson(targetUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val rootJson = buildFullBackupJson()
            context.contentResolver.openOutputStream(targetUri)?.use { os ->
                os.write(rootJson.toString(2).toByteArray(Charsets.UTF_8))
                os.flush()
            } ?: error("Unable to open backup destination")
            val plCount = rootJson.optJSONArray("playlists")?.length() ?: 0
            val qCount = rootJson.optJSONArray("savedQueues")?.length() ?: 0
            val lCount = rootJson.optJSONArray("lyrics")?.length() ?: 0
            val mCount = rootJson.optJSONArray("trackAudioMemory")?.length() ?: 0
            "Exported Ayora backup JSON ($plCount playlists, $qCount queues, $lCount lyrics, $mCount track presets)."
        }
    }

    suspend fun importBackupAuto(sourceUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val rawBytes = context.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
                ?: error("Unable to read backup file")
            // Detect JSON vs ZIP cleanly by leading byte
            val trimmed = rawBytes.toString(Charsets.UTF_8).trimStart()
            if (trimmed.startsWith("{")) {
                return@runCatching restoreFromJsonObject(JSONObject(trimmed))
            }
            // Fallback: legacy ZIP archive
            var summary = "Restored backup archive."
            ZipInputStream(rawBytes.inputStream()).use { zis ->
                var entry = zis.nextEntry
                val tracksByUri = db.trackDao().getAllTracksOnce().associateBy { it.contentUri }
                while (entry != null) {
                    val bytes = ByteArrayOutputStream().use { bos ->
                        zis.copyTo(bos)
                        bos.toByteArray()
                    }
                    val text = bytes.toString(Charsets.UTF_8)
                    when {
                        entry.name.endsWith(".json", ignoreCase = true) -> {
                            summary = restoreFromJsonObject(JSONObject(text))
                        }
                        entry.name.endsWith(".m3u", ignoreCase = true) || entry.name.endsWith(".m3u8", ignoreCase = true) -> {
                            importM3uTextInternal(text, entry.name.substringAfterLast('/'), tracksByUri)
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            summary
        }
    }

    suspend fun exportPlaylistM3u(playlistId: Long, targetUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pl = db.playlistDao().getPlaylistsOnce().firstOrNull { it.id == playlistId }
                ?: error("Playlist not found")
            val trackMap = db.trackDao().getAllTracksOnce().associateBy { it.id }
            val ids = db.playlistDao().getTrackIdsForPlaylistOnce(playlistId)
            val m3u = buildString {
                appendLine("#EXTM3U")
                appendLine("#PLAYLIST:${pl.name}")
                ids.forEach { tid ->
                    trackMap[tid]?.let { t ->
                        appendLine("#EXTINF:${t.durationMs / 1000},${t.artist} - ${t.title}")
                        appendLine(t.contentUri)
                    }
                }
            }
            context.contentResolver.openOutputStream(targetUri)?.use { os ->
                os.write(m3u.toByteArray(Charsets.UTF_8))
                os.flush()
            } ?: error("Unable to write M3U8 file")
            "Exported '${pl.name}' (${ids.size} tracks) as .m3u8"
        }
    }

    suspend fun importPlaylistM3u(sourceUri: Uri, fallbackName: String = "Imported Playlist"): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val text = context.contentResolver.openInputStream(sourceUri)?.use {
                it.readBytes().toString(Charsets.UTF_8)
            } ?: error("Unable to open M3U file")
            val allTracks = db.trackDao().getAllTracksOnce()
            val byUri = allTracks.associateBy { it.contentUri }
            val byFile = allTracks.associateBy { it.rawFileName.lowercase() }
            val count = importM3uTextInternal(text, fallbackName, byUri, byFile)
            "Imported M3U playlist ($count matched local tracks)."
        }
    }

    private suspend fun importM3uTextInternal(
        text: String,
        fallbackName: String,
        tracksByUri: Map<String, TrackEntity>,
        tracksByFileLower: Map<String, TrackEntity> = emptyMap()
    ): Int {
        val lines = text.lines()
        val name = lines.firstOrNull { it.startsWith("#PLAYLIST:") }
            ?.removePrefix("#PLAYLIST:")?.trim()?.takeIf { it.isNotBlank() }
            ?: fallbackName.removeSuffix(".m3u8").removeSuffix(".m3u")
        val plId = db.playlistDao().insertPlaylist(PlaylistEntity(name = name))
        var order = 0
        lines.filter { it.isNotBlank() && !it.startsWith("#") }.forEach { line ->
            val trimmed = line.trim()
            val fileKey = trimmed.substringAfterLast('/').substringAfterLast('\\').lowercase()
            val match = tracksByUri[trimmed] ?: tracksByFileLower[fileKey]
            if (match != null) {
                db.playlistDao().addTrackToPlaylist(PlaylistTrackCrossRef(plId, match.id, order++))
            }
        }
        return order
    }

    suspend fun exportBackupZip(targetUri: Uri): Result<String> = exportBackupJson(targetUri)
    suspend fun importBackupZip(sourceUri: Uri): Result<String> = importBackupAuto(sourceUri)
}
