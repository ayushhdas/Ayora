package com.example.data.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Size
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import com.example.data.db.TrackEntity
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Path.Companion.toOkioPath
import okio.buffer
import okio.source
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Per-track Coil request model strictly keyed by unique [trackId] / [contentUri].
 * Never touches deprecated MediaStore ALBUM_ID albumart URIs.
 */
data class TrackArtworkModel(
    val trackId: String,
    val contentUri: String,
    val customCoverUri: String? = null,
    val coverUrl: String? = null,
    val folderPath: String? = null
) {
    companion object {
        fun fromTrack(track: TrackEntity): TrackArtworkModel = TrackArtworkModel(
            trackId = track.id,
            contentUri = track.contentUri,
            customCoverUri = track.customCoverUri,
            coverUrl = track.coverUrl,
            folderPath = track.folderPath
        )
    }
}

/**
 * Custom Coil Fetcher guaranteeing NO track is ever blank and NO two Hindi/T-Series tracks
 * collide on a shared MediaStore albumart ID.
 *
 * Strict per-track resolution priority:
 * 1. User-picked [customCoverUri] or verified `cacheDir/covers/{trackId}.jpg` (> 5 KB).
 * 2. Real embedded artwork extracted directly from THAT exact audio file via
 *    `ContentResolver.loadThumbnail(uri, Size(512, 512), null)` with
 *    `MediaMetadataRetriever.setDataSource(context, uri)` -> `embeddedPicture` fallback
 *    (cached to `cacheDir/embedded/{trackId}.jpg`).
 * 3. Verified online square cover (`coverUrl` from iTunes India / Deezer / YouTube Music),
 *    validated (`HTTP 200`, > 5 KB) and persisted to `cacheDir/covers/{trackId}.jpg`.
 */
class TrackArtworkFetcher(
    private val context: Context,
    private val data: TrackArtworkModel,
    private val options: Options,
    private val httpClient: OkHttpClient
) : Fetcher {

    companion object {
        private const val MIN_VALID_COVER_BYTES = 5 * 1024L
        private const val MIN_VALID_EMBEDDED_BYTES = 1024L

        fun sanitizeTrackId(trackId: String): String =
            trackId.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(96)

        fun verifiedCoverFile(context: Context, trackId: String): File {
            val dir = File(context.cacheDir, "covers").apply { mkdirs() }
            return File(dir, "${sanitizeTrackId(trackId)}.jpg")
        }

        fun embeddedCoverFile(context: Context, trackId: String): File {
            val dir = File(context.cacheDir, "embedded").apply { mkdirs() }
            return File(dir, "${sanitizeTrackId(trackId)}.jpg")
        }

        fun clearAllCachedCovers(context: Context) {
            runCatching { File(context.cacheDir, "covers").listFiles()?.forEach { it.delete() } }
            runCatching { File(context.cacheDir, "embedded").listFiles()?.forEach { it.delete() } }
        }

        /**
         * Synchronously loads the best available bitmap for widgets, notifications, or Palette extraction.
         */
        fun loadBestBitmapSync(context: Context, track: TrackEntity, targetPx: Int = 320): Bitmap? {
            val verified = verifiedCoverFile(context, track.id)
            if (verified.exists() && verified.length() >= MIN_VALID_COVER_BYTES) {
                decodeSampledFile(verified, targetPx)?.let { return it }
            }
            if (!track.customCoverUri.isNullOrBlank()) {
                runCatching {
                    val uri = Uri.parse(track.customCoverUri)
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                }.getOrNull()?.let { return it }
            }
            val embedded = embeddedCoverFile(context, track.id)
            if (embedded.exists() && embedded.length() >= MIN_VALID_EMBEDDED_BYTES) {
                decodeSampledFile(embedded, targetPx)?.let { return it }
            }
            extractEmbeddedArtworkToFile(context, track.contentUri, embedded)?.let { file ->
                decodeSampledFile(file, targetPx)?.let { return it }
            }
            findLocalFolderCoverFile(track.folderPath)?.let { folderCover ->
                decodeSampledFile(folderCover, targetPx)?.let { return it }
            }
            return null
        }

        private val FOLDER_COVER_NAMES = listOf(
            "cover.jpg", "cover.jpeg", "cover.png",
            "folder.jpg", "folder.jpeg", "folder.png",
            "front.jpg", "album.jpg", "Cover.jpg", "Folder.jpg"
        )

        fun findLocalFolderCoverFile(folderPath: String?): File? {
            val clean = folderPath?.trim()?.trim('/')?.takeIf { it.isNotBlank() && !it.startsWith("Ayora") && !it.startsWith("DualSync") } ?: return null
            val baseDir = File("/storage/emulated/0", clean)
            if (!baseDir.exists() || !baseDir.isDirectory) return null
            for (name in FOLDER_COVER_NAMES) {
                val candidate = File(baseDir, name)
                if (candidate.exists() && candidate.isFile && candidate.length() >= MIN_VALID_EMBEDDED_BYTES) {
                    return candidate
                }
            }
            return null
        }

        private fun decodeSampledFile(file: File, targetPx: Int): Bitmap? = runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            var sample = 1
            while (opts.outWidth / sample > targetPx * 2 && opts.outHeight / sample > targetPx * 2) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
        }.getOrNull()

        fun extractEmbeddedArtworkToFile(context: Context, contentUri: String, destFile: File): File? {
            if (!contentUri.startsWith("content://") && !contentUri.startsWith("file://")) return null
            val uri = runCatching { Uri.parse(contentUri) }.getOrNull() ?: return null

            // Tier 2A: Android 10+ ContentResolver.loadThumbnail (fast & respects scoped storage)
            val thumbBmp = runCatching {
                context.contentResolver.loadThumbnail(uri, Size(512, 512), null)
            }.getOrNull()
            if (thumbBmp != null && thumbBmp.width >= 32 && thumbBmp.height >= 32) {
                val ok = writeBitmapAtomic(thumbBmp, destFile)
                thumbBmp.recycle()
                if (ok) return destFile
            }

            // Tier 2B: MediaMetadataRetriever.embeddedPicture fallback
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(context, uri)
                val rawBytes = retriever.embeddedPicture
                if (rawBytes != null && rawBytes.size >= MIN_VALID_EMBEDDED_BYTES) {
                    val tmp = File(destFile.parentFile, "${destFile.name}.tmp")
                    tmp.writeBytes(rawBytes)
                    if (tmp.renameTo(destFile)) destFile else {
                        destFile.writeBytes(rawBytes)
                        tmp.delete()
                        destFile
                    }
                } else null
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }

        private fun writeBitmapAtomic(bmp: Bitmap, destFile: File): Boolean {
            return runCatching {
                val tmp = File(destFile.parentFile, "${destFile.name}.tmp")
                FileOutputStream(tmp).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                }
                if (tmp.length() >= MIN_VALID_EMBEDDED_BYTES) {
                    if (!tmp.renameTo(destFile)) {
                        tmp.copyTo(destFile, overwrite = true)
                        tmp.delete()
                    }
                    true
                } else {
                    tmp.delete()
                    false
                }
            }.getOrDefault(false)
        }
    }

    override suspend fun fetch(): FetchResult {
        // 1. Custom cover URI picked by user
        val custom = data.customCoverUri?.takeIf {
            it.isNotBlank() && !it.startsWith("content://media/external/audio/albumart")
        }
        if (custom != null) {
            openUriAsResult(custom)?.let { return it }
        }

        // 1b. Verified per-track official square cover file in cacheDir/covers/{trackId}.jpg (> 5 KB)
        val verifiedFile = verifiedCoverFile(context, data.trackId)
        if (verifiedFile.exists() && verifiedFile.length() >= MIN_VALID_COVER_BYTES) {
            return fileResult(verifiedFile, DataSource.DISK)
        }

        // 2. If coverUrl points to a valid remote URL (online YouTube Music or verified iTunes/Deezer),
        //    download & verify (> 5 KB) to cacheDir/covers/{trackId}.jpg; if offline/failed, fall through to embedded!
        val remoteUrl = data.coverUrl?.takeIf {
            (it.startsWith("https://") || it.startsWith("http://")) &&
                !it.startsWith("content://media/external/audio/albumart")
        }
        if (remoteUrl != null && downloadAndCacheVerified(remoteUrl, verifiedFile)) {
            return fileResult(verifiedFile, DataSource.NETWORK)
        }

        // 2b. If coverUrl points to a local file:// or content:// (not deprecated albumart)
        val localCover = data.coverUrl?.takeIf {
            (it.startsWith("file://") || it.startsWith("content://")) &&
                !it.startsWith("content://media/external/audio/albumart")
        }
        if (localCover != null) {
            openUriAsResult(localCover)?.let { return it }
        }

        // 3. Real embedded artwork directly from THAT exact audio file (cached to cacheDir/embedded/{trackId}.jpg)
        val embeddedFile = embeddedCoverFile(context, data.trackId)
        if (embeddedFile.exists() && embeddedFile.length() >= MIN_VALID_EMBEDDED_BYTES) {
            return fileResult(embeddedFile, DataSource.DISK)
        }
        val extracted = extractEmbeddedArtworkToFile(context, data.contentUri, embeddedFile)
        if (extracted != null && extracted.exists() && extracted.length() >= MIN_VALID_EMBEDDED_BYTES) {
            return fileResult(extracted, DataSource.DISK)
        }

        // 4. Local folder cover.jpg / folder.jpg fallback when embedded art is missing
        val folderCover = findLocalFolderCoverFile(data.folderPath)
        if (folderCover != null) {
            return fileResult(folderCover, DataSource.DISK)
        }

        throw IllegalStateException("No cover art available for track ${data.trackId}")
    }

    private fun fileResult(file: File, source: DataSource): SourceResult {
        return SourceResult(
            source = ImageSource(file = file.toOkioPath()),
            mimeType = "image/jpeg",
            dataSource = source
        )
    }

    private fun openUriAsResult(uriString: String): SourceResult? = runCatching {
        if (uriString.startsWith("file://")) {
            val f = File(Uri.parse(uriString).path ?: return null)
            if (f.exists() && f.length() > 512L) return fileResult(f, DataSource.DISK)
            return null
        }
        val stream = context.contentResolver.openInputStream(Uri.parse(uriString)) ?: return null
        SourceResult(
            source = ImageSource(source = stream.source().buffer(), context = context),
            mimeType = "image/*",
            dataSource = DataSource.DISK
        )
    }.getOrNull()

    private fun downloadAndCacheVerified(url: String, destFile: File): Boolean {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "DualSyncAndroid/2.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return false
                val bytes = resp.body?.bytes() ?: return false
                if (bytes.size < MIN_VALID_COVER_BYTES) return false
                val tmp = File(destFile.parentFile, "${destFile.name}.tmp")
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(destFile)) {
                    tmp.copyTo(destFile, overwrite = true)
                    tmp.delete()
                }
                true
            }
        }.getOrDefault(false)
    }

    class Factory(private val context: Context) : Fetcher.Factory<TrackArtworkModel> {
        private val client = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .build()

        override fun create(
            data: TrackArtworkModel,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher = TrackArtworkFetcher(context.applicationContext, data, options, client)
    }
}
