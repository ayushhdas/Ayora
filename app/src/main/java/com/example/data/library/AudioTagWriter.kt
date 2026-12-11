package com.example.data.library

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.data.db.TrackEntity
import com.shabinder.jaudiotagger.audio.AudioFileIO
import com.shabinder.jaudiotagger.tag.FieldKey
import com.shabinder.jaudiotagger.tag.images.ArtworkFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class TagWriteResult(
    val writtenToAudioFile: Boolean,
    val message: String
)

/**
 * Permanent metadata tagger backed by JAudioTagger-Android (MP3/FLAC/M4A/OGG) with automatic
 * graceful fallback to DualSync's Room database if Android Scoped Storage blocks direct writes.
 */
class AudioTagWriter(private val context: Context) {
    companion object {
        private const val TAG = "AudioTagWriter"
    }

    suspend fun writeTagsToTrackFile(
        track: TrackEntity,
        title: String,
        artist: String,
        album: String,
        year: Int,
        producerCredits: String? = null,
        lyrics: String? = null,
        customCoverUri: String? = null
    ): TagWriteResult = withContext(Dispatchers.IO) {
        if (track.isBuiltIn || track.contentUri.startsWith("http")) {
            return@withContext TagWriteResult(
                writtenToAudioFile = false,
                message = "Saved in Ayora library database"
            )
        }

        val uri = runCatching { Uri.parse(track.contentUri) }.getOrNull()
            ?: return@withContext TagWriteResult(false, "Saved in Ayora library database")

        val ext = guessExtension(track)
        val workDir = File(context.cacheDir, "tag_writer_tmp").apply { mkdirs() }
        val tempAudioFile = File(workDir, "edit_${System.currentTimeMillis()}.$ext")
        var tempCoverFile: File? = null

        try {
            // Step 1: Copy original audio stream into a writable temp file with matching extension
            context.contentResolver.openInputStream(uri)?.use { inp ->
                FileOutputStream(tempAudioFile).use { out -> inp.copyTo(out) }
            } ?: return@withContext TagWriteResult(false, "Saved in Ayora DB (file read-only)")

            // Step 2: Apply tags via JAudioTagger-Android
            val audioFile = AudioFileIO.read(tempAudioFile)
            val tag = audioFile.tagOrCreateAndSetDefault
            tag.setField(FieldKey.TITLE, title.trim().ifBlank { track.title })
            tag.setField(FieldKey.ARTIST, artist.trim().ifBlank { track.artist })
            tag.setField(FieldKey.ALBUM, album.trim().ifBlank { track.album })
            if (year > 0) {
                runCatching { tag.setField(FieldKey.YEAR, year.toString()) }
            }
            if (!producerCredits.isNullOrBlank()) {
                runCatching { tag.setField(FieldKey.PRODUCER, producerCredits.trim()) }
                runCatching { tag.setField(FieldKey.COMPOSER, producerCredits.trim()) }
            }
            if (!lyrics.isNullOrBlank()) {
                runCatching { tag.setField(FieldKey.LYRICS, lyrics.trim()) }
            }
            if (!customCoverUri.isNullOrBlank()) {
                val coverBytes = loadCoverBytes(customCoverUri)
                if (coverBytes != null && coverBytes.size > 4096) {
                    tempCoverFile = File(workDir, "cover_${System.currentTimeMillis()}.jpg").apply {
                        writeBytes(coverBytes)
                    }
                    runCatching {
                        val artwork = ArtworkFactory.createArtworkFromFile(tempCoverFile)
                        tag.deleteArtworkField()
                        tag.setField(artwork)
                    }
                }
            }
            audioFile.commit()

            // Step 3: Write back to MediaStore / SAF Uri (granted via MediaStore.createWriteRequest on Android 14-16)
            val wroteBack = runCatching {
                context.contentResolver.openFileDescriptor(uri, "rwt")?.use { pfd ->
                    FileInputStream(tempAudioFile).use { src ->
                        FileOutputStream(pfd.fileDescriptor).use { dst ->
                            src.copyTo(dst)
                            dst.fd.sync()
                        }
                    }
                    true
                } ?: false
            }.getOrElse { ex ->
                Log.w(TAG, "Scoped storage blocked direct tag write for ${track.title}: ${ex.message}")
                false
            }

            if (wroteBack) {
                TagWriteResult(
                    writtenToAudioFile = true,
                    message = "Tags permanently written to audio file & Ayora DB"
                )
            } else {
                TagWriteResult(
                    writtenToAudioFile = false,
                    message = "Saved in Ayora DB (grant file write permission to embed directly)"
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "JAudioTagger commit failed: ${t.message}")
            TagWriteResult(
                writtenToAudioFile = false,
                message = "Saved in Ayora DB (${t.localizedMessage ?: "format not writable"})"
            )
        } finally {
            runCatching { tempAudioFile.delete() }
            runCatching { tempCoverFile?.delete() }
        }
    }

    private fun loadCoverBytes(uriStr: String): ByteArray? {
        return runCatching {
            val f = File(uriStr)
            if (f.exists()) return@runCatching f.readBytes()
            val parsed = Uri.parse(uriStr)
            context.contentResolver.openInputStream(parsed)?.use { it.readBytes() }
        }.getOrNull()
    }

    private fun guessExtension(track: TrackEntity): String {
        val raw = track.rawFileName.lowercase()
        return when {
            raw.endsWith(".flac") || track.formatBadge.contains("FLAC", true) -> "flac"
            raw.endsWith(".m4a") || raw.endsWith(".aac") || track.formatBadge.contains("AAC", true) -> "m4a"
            raw.endsWith(".ogg") || raw.endsWith(".opus") -> "ogg"
            raw.endsWith(".wav") -> "wav"
            else -> "mp3"
        }
    }
}
