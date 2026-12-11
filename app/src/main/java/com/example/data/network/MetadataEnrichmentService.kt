package com.example.data.network

import android.util.Log
import com.example.data.cleaner.MetadataCleaner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class EnrichmentResult(
    val coverUrl: String?,
    val artistPhotoUrl: String?,
    val officialAlbum: String?,
    val officialArtist: String? = null,
    val officialTitle: String? = null
)

data class TranslationLanguage(
    val code: String,
    val name: String
)

object SupportedTranslationLanguages {
    val ALL: List<TranslationLanguage> = listOf(
        TranslationLanguage("en", "English"),
        TranslationLanguage("hi", "Hindi"),
        TranslationLanguage("bn", "Bengali"),
        TranslationLanguage("es", "Spanish"),
        TranslationLanguage("ja", "Japanese"),
        TranslationLanguage("ko", "Korean"),
        TranslationLanguage("ar", "Arabic"),
        TranslationLanguage("fr", "French"),
        TranslationLanguage("de", "German"),
        TranslationLanguage("pt", "Portuguese"),
        TranslationLanguage("ta", "Tamil"),
        TranslationLanguage("te", "Telugu"),
        TranslationLanguage("ur", "Urdu"),
        TranslationLanguage("it", "Italian"),
        TranslationLanguage("ru", "Russian")
    )

    fun labelFor(code: String): String =
        ALL.firstOrNull { it.code.equals(code, ignoreCase = true) }?.name ?: code.uppercase()
}

data class LyricCandidate(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSec: Int,
    val syncedLyrics: String?,
    val plainLyrics: String?,
    val source: String = "LRCLIB"
) {
    val isSynced: Boolean get() = !syncedLyrics.isNullOrBlank()
    val previewLine: String
        get() {
            val raw = syncedLyrics ?: plainLyrics ?: return ""
            return raw.lines()
                .map { it.replace(Regex("\\[\\d{1,2}:\\d{2}(?:\\.\\d{1,3})?]"), "").trim() }
                .firstOrNull { it.isNotBlank() }
                .orEmpty()
        }
}

data class LrcLine(
    val timeMs: Long,
    val text: String
)

object LrcParser {
    private val TIME_TAG = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")

    fun parse(lrc: String?): List<LrcLine> {
        if (lrc.isNullOrBlank()) return emptyList()
        val result = mutableListOf<LrcLine>()
        for (line in lrc.lines()) {
            val matches = TIME_TAG.findAll(line).toList()
            if (matches.isEmpty()) continue
            val text = TIME_TAG.replace(line, "").trim()
            if (text.isBlank()) continue
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: 0L
                val sec = m.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = m.groupValues[3]
                val ms = when (fracRaw.length) {
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    3 -> fracRaw.toLongOrNull() ?: 0L
                    else -> 0L
                }
                result.add(LrcLine(min * 60_000L + sec * 1000L + ms, text))
            }
        }
        return result.sortedBy { it.timeMs }
    }

    fun activeLineIndex(lines: List<LrcLine>, positionMs: Long, offsetMs: Int): Int {
        if (lines.isEmpty()) return -1
        val adjusted = positionMs + offsetMs
        var lo = 0
        var hi = lines.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= adjusted) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    fun serializeCandidates(candidates: List<LyricCandidate>): String {
        val arr = JSONArray()
        candidates.take(12).forEach { c ->
            arr.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("trackName", c.trackName)
                    put("artistName", c.artistName)
                    put("albumName", c.albumName)
                    put("durationSec", c.durationSec)
                    put("syncedLyrics", c.syncedLyrics ?: "")
                    put("plainLyrics", c.plainLyrics ?: "")
                    put("source", c.source)
                }
            )
        }
        return arr.toString()
    }

    fun deserializeCandidates(json: String?): List<LyricCandidate> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            List(arr.length()) { idx ->
                val o = arr.getJSONObject(idx)
                LyricCandidate(
                    id = o.optLong("id", idx.toLong()),
                    trackName = o.optString("trackName"),
                    artistName = o.optString("artistName"),
                    albumName = o.optString("albumName"),
                    durationSec = o.optInt("durationSec", 0),
                    syncedLyrics = o.optString("syncedLyrics").takeIf { it.isNotBlank() },
                    plainLyrics = o.optString("plainLyrics").takeIf { it.isNotBlank() },
                    source = o.optString("source", "LRCLIB")
                )
            }
        }.getOrDefault(emptyList())
    }
}

/**
 * Throttled background metadata enricher (max 2 concurrent Dispatchers.IO requests):
 * - Deezer Public API (1000x1000 square cover_xl + artist picture_xl)
 * - iTunes Search API (600x600bb square cover fallback)
 * - LRCLIB Public API (exact match + looser search returning all candidates)
 * Zero API keys required.
 */
class MetadataEnrichmentService {
    companion object {
        private const val TAG = "MetadataEnricher"
    }

    private val semaphore = Semaphore(2)
    private val client = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private fun getJson(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "DualSyncAndroid/1.0 (Tablet Audio Studio)")
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.onFailure { Log.w(TAG, "Lookup failed for $url: ${it.message}") }.getOrNull()
    }

    suspend fun enrichTrackArtAndArtist(
        rawTitle: String,
        rawArtist: String,
        rawFileName: String = ""
    ): EnrichmentResult? =
        withContext(Dispatchers.IO) {
            semaphore.withPermit {
                val smartQuery = MetadataCleaner.buildArtworkSearchQuery(rawTitle, rawArtist, rawFileName)
                val (cleanTitle, safeArtist) = MetadataCleaner.extractSearchQuery(rawTitle, rawArtist)
                val searchTerm = smartQuery.ifBlank {
                    if (safeArtist.isNotBlank()) "$cleanTitle $safeArtist" else cleanTitle
                }
                if (searchTerm.isBlank()) return@withPermit null
                val query = URLEncoder.encode(searchTerm.trim(), "UTF-8")

                var coverUrl: String? = null
                var artistPhotoUrl: String? = null
                var officialAlbum: String? = null
                var officialArtist: String? = null
                var officialTitle: String? = null

                // 1. iTunes Search API with country=IN FIRST (limit=5, upscaling artworkUrl100 -> 1000x1000bb.jpg)
                getJson("https://itunes.apple.com/search?term=$query&country=IN&entity=song&limit=5")?.let { body ->
                    runCatching {
                        val results = JSONObject(body).optJSONArray("results")
                        if (results != null && results.length() > 0) {
                            var bestItem = results.getJSONObject(0)
                            val targetLow = cleanTitle.lowercase()
                            for (i in 0 until results.length()) {
                                val cand = results.getJSONObject(i)
                                val candTitle = cand.optString("trackName").lowercase()
                                if (candTitle == targetLow || candTitle.contains(targetLow) || targetLow.contains(candTitle)) {
                                    bestItem = cand
                                    break
                                }
                            }
                            val art100 = bestItem.optString("artworkUrl100")
                            if (art100.isNotBlank()) {
                                coverUrl = upscaleItunesArtworkUrl(art100)
                            }
                            officialAlbum = bestItem.optString("collectionName")
                                .takeIf { it.isNotBlank() && !MetadataCleaner.isGenericUploadChannel(it) }
                            officialArtist = bestItem.optString("artistName")
                                .takeIf { it.isNotBlank() && !MetadataCleaner.isGenericUploadChannel(it) }
                            officialTitle = bestItem.optString("trackName").takeIf { it.isNotBlank() }
                        }
                    }
                }

                // 2. Fallback to Deezer Public API (1000x1000 cover_xl + artist portrait)
                if (coverUrl == null || artistPhotoUrl == null) {
                    getJson("https://api.deezer.com/search?q=$query&limit=5")?.let { body ->
                        runCatching {
                            val data = JSONObject(body).optJSONArray("data")
                            if (data != null && data.length() > 0) {
                                var bestItem = data.getJSONObject(0)
                                val targetLow = cleanTitle.lowercase()
                                for (i in 0 until data.length()) {
                                    val cand = data.getJSONObject(i)
                                    val candTitle = cand.optString("title").lowercase()
                                    if (candTitle == targetLow || candTitle.contains(targetLow) || targetLow.contains(candTitle)) {
                                        bestItem = cand
                                        break
                                    }
                                }
                                val albumObj = bestItem.optJSONObject("album")
                                val artistObj = bestItem.optJSONObject("artist")
                                if (coverUrl == null) {
                                    coverUrl = albumObj?.optString("cover_xl")?.takeIf { it.isNotBlank() }
                                        ?: albumObj?.optString("cover_big")?.takeIf { it.isNotBlank() }
                                }
                                if (officialAlbum == null) {
                                    officialAlbum = albumObj?.optString("title")
                                        ?.takeIf { it.isNotBlank() && !MetadataCleaner.isGenericUploadChannel(it) }
                                }
                                if (officialArtist == null) {
                                    officialArtist = artistObj?.optString("name")
                                        ?.takeIf { it.isNotBlank() && !MetadataCleaner.isGenericUploadChannel(it) }
                                }
                                if (officialTitle == null) {
                                    officialTitle = bestItem.optString("title").takeIf { it.isNotBlank() }
                                }
                                if (artistPhotoUrl == null) {
                                    artistPhotoUrl = artistObj?.optString("picture_xl")?.takeIf { it.isNotBlank() }
                                        ?: artistObj?.optString("picture_big")?.takeIf { it.isNotBlank() }
                                }
                            }
                        }
                    }
                }

                // 3. Dedicated Deezer artist photo lookup if still missing
                val artistForPhoto = safeArtist.ifBlank { officialArtist.orEmpty() }
                if (artistPhotoUrl == null && artistForPhoto.isNotBlank() && !MetadataCleaner.isGenericUploadChannel(artistForPhoto)) {
                    val aq = URLEncoder.encode(artistForPhoto, "UTF-8")
                    getJson("https://api.deezer.com/search/artist?q=$aq&limit=1")?.let { body ->
                        runCatching {
                            val data = JSONObject(body).optJSONArray("data")
                            if (data != null && data.length() > 0) {
                                val aObj = data.getJSONObject(0)
                                artistPhotoUrl = aObj.optString("picture_xl").takeIf { it.isNotBlank() }
                                    ?: aObj.optString("picture_big").takeIf { it.isNotBlank() }
                            }
                        }
                    }
                }

                if (coverUrl == null && artistPhotoUrl == null && officialAlbum == null && officialArtist == null) null
                else EnrichmentResult(coverUrl, artistPhotoUrl, officialAlbum, officialArtist, officialTitle)
            }
        }

    fun upscaleItunesArtworkUrl(url100: String): String {
        return when {
            url100.contains("100x100bb.jpg", ignoreCase = true) ->
                url100.replace("100x100bb.jpg", "1000x1000bb.jpg", ignoreCase = true)
            url100.contains("100x100bb", ignoreCase = true) ->
                url100.replace("100x100bb", "1000x1000bb", ignoreCase = true)
            else -> url100.replace(Regex("/\\d+x\\d+bb(\\.[a-z]+)?$"), "/1000x1000bb.jpg")
        }
    }

    /**
     * Downloads [url] to [destFile] ONLY if HTTP 200 and payload exceeds 5 KB (5,120 bytes)
     * so valid embedded covers are never overwritten by blank/placeholder images.
     */
    suspend fun downloadVerifiedCoverToFile(url: String, destFile: java.io.File): Boolean =
        withContext(Dispatchers.IO) {
            if (!url.startsWith("https://") && !url.startsWith("http://")) return@withContext false
            runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "DualSyncAndroid/2.0 (Tablet Audio Studio)")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.code != 200) return@use false
                    val bytes = resp.body?.bytes() ?: return@use false
                    if (bytes.size <= 5 * 1024) return@use false
                    destFile.parentFile?.mkdirs()
                    val tmp = java.io.File(destFile.parentFile, "${destFile.name}.tmp")
                    tmp.writeBytes(bytes)
                    if (!tmp.renameTo(destFile)) {
                        tmp.copyTo(destFile, overwrite = true)
                        tmp.delete()
                    }
                    true
                }
            }.getOrDefault(false)
        }

    /**
     * Queries LRCLIB for all synced and plain lyric candidates matching cleaned title/artist.
     */
    suspend fun searchLyricsCandidates(
        title: String,
        artist: String,
        durationMs: Long
    ): List<LyricCandidate> = withContext(Dispatchers.IO) {
        semaphore.withPermit {
            val (cleanTitle, safeArtist) = MetadataCleaner.extractSearchQuery(title, artist)
            val candidates = mutableListOf<LyricCandidate>()
            val durSec = (durationMs / 1000L).toInt().coerceAtLeast(1)

            // 1. Exact LRCLIB /api/get attempt (only when we have a real artist)
            if (safeArtist.isNotBlank()) {
                val tEnc = URLEncoder.encode(cleanTitle, "UTF-8")
                val aEnc = URLEncoder.encode(safeArtist, "UTF-8")
                getJson("https://lrclib.net/api/get?track_name=$tEnc&artist_name=$aEnc&duration=$durSec")?.let { body ->
                    runCatching {
                        parseLrcLibObject(JSONObject(body))?.let { candidates.add(it) }
                    }
                }
            }

            // 2. Looser /api/search?q=... returning all matching candidates for "Change Lyrics" switcher
            val qTerm = if (safeArtist.isNotBlank()) "$cleanTitle $safeArtist" else cleanTitle
            val qEnc = URLEncoder.encode(qTerm.trim(), "UTF-8")
            getJson("https://lrclib.net/api/search?q=$qEnc")?.let { body ->
                runCatching {
                    val arr = JSONArray(body)
                    for (i in 0 until minOf(arr.length(), 15)) {
                        parseLrcLibObject(arr.getJSONObject(i))?.let { cand ->
                            if (candidates.none { it.id == cand.id }) {
                                candidates.add(cand)
                            }
                        }
                    }
                }
            }

            // 3. Title-only fallback if artist+title returned nothing
            if (candidates.isEmpty() && safeArtist.isNotBlank()) {
                val tOnly = URLEncoder.encode(cleanTitle, "UTF-8")
                getJson("https://lrclib.net/api/search?q=$tOnly")?.let { body ->
                    runCatching {
                        val arr = JSONArray(body)
                        for (i in 0 until minOf(arr.length(), 15)) {
                            parseLrcLibObject(arr.getJSONObject(i))?.let { cand ->
                                if (candidates.none { it.id == cand.id }) {
                                    candidates.add(cand)
                                }
                            }
                        }
                    }
                }
            }

            candidates.sortedWith(
                compareByDescending<LyricCandidate> { it.isSynced }
                    .thenBy { kotlin.math.abs(it.durationSec - durSec) }
            )
        }
    }

    /**
     * Direct editable query search against LRCLIB `/api/search?q=...` for the "Change Lyrics" sheet.
     */
    suspend fun searchLyricsByQuery(
        customQuery: String,
        durationMs: Long = 0L
    ): List<LyricCandidate> = withContext(Dispatchers.IO) {
        val trimmed = customQuery.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        semaphore.withPermit {
            val durSec = (durationMs / 1000L).toInt().coerceAtLeast(0)
            val qEnc = URLEncoder.encode(trimmed, "UTF-8")
            val candidates = mutableListOf<LyricCandidate>()
            getJson("https://lrclib.net/api/search?q=$qEnc")?.let { body ->
                runCatching {
                    val arr = JSONArray(body)
                    for (i in 0 until minOf(arr.length(), 20)) {
                        parseLrcLibObject(arr.getJSONObject(i))?.let { cand ->
                            if (candidates.none { it.id == cand.id }) {
                                candidates.add(cand)
                            }
                        }
                    }
                }
            }
            candidates.sortedWith(
                compareByDescending<LyricCandidate> { it.isSynced }
                    .thenBy { if (durSec > 0) kotlin.math.abs(it.durationSec - durSec) else 0 }
            )
        }
    }

    /**
     * Translates a list of lyric lines into [targetLangCode] via Google Translate gtx endpoint:
     * `https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=<lang>&dt=t&q=...`
     * Chunks lines safely to preserve 1-to-1 line alignment for synced lyrics.
     */
    suspend fun translateLyrics(
        lines: List<String>,
        targetLangCode: String
    ): List<String>? = withContext(Dispatchers.IO) {
        if (lines.isEmpty()) return@withContext emptyList()
        semaphore.withPermit {
            val translatedAll = mutableListOf<String>()
            var idx = 0
            while (idx < lines.size) {
                val chunk = mutableListOf<String>()
                var charCount = 0
                while (idx < lines.size && chunk.size < 18 && charCount < 850) {
                    val line = lines[idx].replace("\n", " ").trim()
                    chunk.add(line)
                    charCount += line.length + 2
                    idx++
                }
                val joined = chunk.joinToString("\n")
                val encoded = URLEncoder.encode(joined, "UTF-8")
                val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetLangCode&dt=t&q=$encoded"
                val body = getJson(url) ?: return@withPermit null
                val translatedChunk = parseGoogleTranslateResponse(body, chunk.size)
                    ?: return@withPermit null
                translatedAll.addAll(translatedChunk)
            }
            translatedAll
        }
    }

    private fun parseGoogleTranslateResponse(jsonBody: String, expectedLines: Int): List<String>? {
        return runCatching {
            val root = JSONArray(jsonBody)
            val segments = root.optJSONArray(0) ?: return null
            val sb = StringBuilder()
            for (i in 0 until segments.length()) {
                val seg = segments.optJSONArray(i) ?: continue
                val piece = seg.optString(0, "")
                sb.append(piece)
            }
            val splitLines = sb.toString().split("\n")
            if (splitLines.size == expectedLines) {
                splitLines.map { it.trim() }
            } else {
                // Gracefully pad or merge so line indices stay aligned with synced LRC timestamps
                List(expectedLines) { i ->
                    splitLines.getOrNull(i)?.trim().orEmpty()
                }
            }
        }.getOrNull()
    }

    private fun parseLrcLibObject(o: JSONObject): LyricCandidate? {
        val synced = o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        val plain = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
        if (synced == null && plain == null) return null
        return LyricCandidate(
            id = o.optLong("id", System.nanoTime()),
            trackName = o.optString("trackName", "Unknown"),
            artistName = o.optString("artistName", "Unknown"),
            albumName = o.optString("albumName", ""),
            durationSec = o.optDouble("duration", 0.0).toInt(),
            syncedLyrics = synced,
            plainLyrics = plain,
            source = "LRCLIB"
        )
    }

    /**
     * Searches iTunes India and Deezer for high-resolution 1000x1000 square cover art candidates
     * used by Ayora's In-App Tag & Cover Editor.
     */
    suspend fun searchCoverArtCandidates(query: String): List<String> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val results = LinkedHashSet<String>()

        runCatching {
            val itunesBody = getJson("https://itunes.apple.com/search?term=$encoded&country=IN&entity=song&limit=6")
            if (itunesBody != null) {
                val arr = JSONObject(itunesBody).optJSONArray("results")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val art100 = arr.optJSONObject(i)?.optString("artworkUrl100").orEmpty()
                        if (art100.isNotBlank()) {
                            results.add(art100.replace("100x100bb", "1000x1000bb"))
                        }
                    }
                }
            }
        }

        if (results.size < 6) {
            runCatching {
                val deezerBody = getJson("https://api.deezer.com/search?q=$encoded&limit=6")
                if (deezerBody != null) {
                    val arr = JSONObject(deezerBody).optJSONArray("data")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val album = arr.optJSONObject(i)?.optJSONObject("album")
                            val xl = album?.optString("cover_xl").orEmpty()
                                .ifBlank { album?.optString("cover_big").orEmpty() }
                            if (xl.isNotBlank()) results.add(xl)
                        }
                    }
                }
            }
        }
        results.take(8)
    }
}

