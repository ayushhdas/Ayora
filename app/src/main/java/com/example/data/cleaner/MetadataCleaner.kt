package com.example.data.cleaner

import com.example.data.db.TrackEntity
import kotlin.math.abs

data class CleanedMetadata(
    val title: String,
    val artist: String,
    val album: String,
    val year: Int,
    val changed: Boolean
)

data class DuplicateGroup(
    val normalizedKey: String,
    val displayTitle: String,
    val tracks: List<TrackEntity>
)

/**
 * Smart offline metadata cleaner, collaboration splitter, duplicate matcher,
 * and deterministic offline lyric transliteration / romanization engine.
 */
object MetadataCleaner {

    private val EXTENSION_REGEX = Regex("\\.(mp3|flac|wav|m4a|aac|ogg|opus|alac|wma)$", RegexOption.IGNORE_CASE)

    private val JUNK_PATTERNS = listOf(
        Regex("\\[[^\\]]*\\]"),
        Regex("\\([^)]*(?:official|video|audio|lyric|lyrical|full\\s+song|hd|4k|hq|kbps|live|from\\s+|feat\\.?|ft\\.?|t-series|zee\\s+music|sony\\s+music|yrf|tips|speed\\s+records|spotify)[^)]*\\)", RegexOption.IGNORE_CASE),
        Regex("\\(\\s*(?:HD|4K|HQ|320\\s*kbps|128\\s*kbps|256\\s*kbps|192\\s*kbps)\\s*\\)", RegexOption.IGNORE_CASE),
        Regex("[_\\-\\s]+(320|256|192|128)\\s*kbps\\b", RegexOption.IGNORE_CASE),
        Regex("#[a-zA-Z0-9_]+"),
        Regex("\\bwww\\.[a-zA-Z0-9.-]+\\.[a-z]{2,}\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(pagalworld|djpunjab|mr-jatt|mp3juices|y2mate|ytmp3|songspk|djmaza)\\b", RegexOption.IGNORE_CASE)
    )

    private val ALL_PARENS_REGEX = Regex("\\([^)]*\\)|\\[[^\\]]*\\]")

    private val UNPARENTHESIZED_SUFFIX_REGEX = Regex(
        "\\b(official\\s+live\\s+music\\s+video|full\\s+video\\s+song|full\\s+audio\\s+song|full\\s+hd\\s+video\\s+song|full\\s+song|video\\s+song|official\\s+music\\s+video|official\\s+video|official\\s+lyric\\s+video|official\\s+lyrical\\s+video|official\\s+audio|lyrical\\s+video|lyric\\s+video|lyrics\\s+video|full\\s+video|lyrical|4k\\s+video|hd\\s+video|4k\\s+ultra\\s+hd|ultra\\s+hd)\\b.*$",
        RegexOption.IGNORE_CASE
    )

    private val INLINE_NOISE_WORDS_REGEX = Regex(
        "\\b(official\\s+live\\s+music\\s+video|full\\s+video\\s+song|full\\s+audio\\s+song|video\\s+song|official\\s+music\\s+video|official\\s+video|official\\s+audio|lyrical\\s+video|lyric\\s+video|lyrical|full\\s+video|full\\s+song|4k|hd|hq)\\b",
        RegexOption.IGNORE_CASE
    )

    private val QUOTED_TITLE_REGEX = Regex("[\"\u201C\u201D]([^\"\u201C\u201D]{2,68})[\"\u201C\u201D]")
    private val GENERIC_UPLOAD_CHANNELS = setOf(
        "t-series", "tseries", "t series", "t-series apna punjab", "t-series bhakti sagar",
        "sony music india", "sonymusicindiavevo", "sony music south", "sony music",
        "zee music company", "zeemusiccompany", "zee music",
        "unknown artist", "unknown album", "unknown", "<unknown>", "various artists",
        "7clouds", "revel", "revel music", "tips official", "tips music", "tips films",
        "yrf", "yash raj films", "saregama", "saregama music", "speed records",
        "vevo", "aditya music", "think music india", "desi music factory",
        "white hill music", "lahari music", "junglee music", "eros now music",
        "gaana", "jiosaavn", "youtube", "trap nation", "proximity", "vibe music",
        "chilltracks", "syrebralvibes", "cloudkid", "nocopyrightsounds", "ncs",
        "audio library", "music video", "lyric video", "lyrics"
    )

    private val NON_MUSIC_PATH_TOKENS = listOf(
        "whatsapp audio", "whatsapp voice", "whatsapp/media/whatsapp voice",
        "voice recorder", "sound recorder", "call recording", "callrecord",
        "/recorder", "recordings", "audiobook", "audiobooks", "podcast", "podcasts",
        "/alarms", "/notifications", "/ringtones"
    )

    private val NON_MUSIC_FILE_PREFIXES = listOf(
        "ptt-", "aud-20", "call_", "voice_", "recording_", "rec_"
    )

    private val YEAR_REGEX = Regex("\\b(19[5-9]\\d|20[0-2]\\d)\\b")
    private val TRACK_NUM_PREFIX = Regex("^\\s*\\d{1,3}\\s*[.\\-_)]\\s+")
    private val MULTI_SPACE = Regex("\\s{2,}")

    /** Returns true if [name] is a generic YouTube label/aggregator channel rather than the real artist. */
    fun isGenericUploadChannel(name: String): Boolean {
        val rawNorm = name.trim().lowercase()
        val norm = rawNorm
            .removeSuffix(" - topic")
            .removeSuffix(" official")
            .trim()
        if (norm.isBlank()) return true
        if (rawNorm in GENERIC_UPLOAD_CHANNELS || norm in GENERIC_UPLOAD_CHANNELS) return true
        if (norm.endsWith("vevo") || norm.contains("t-series") || norm.contains("tseries") ||
            norm.contains("sony music") || norm.contains("zee music") || norm.contains("7clouds") ||
            norm.contains("saregama") || rawNorm.contains("tips official") || norm.contains("tips music") ||
            norm.contains("speed records") || norm.contains("yash raj") || norm == "yrf"
        ) return true
        return false
    }

    /**
     * Strict Music-Only separation: identifies WhatsApp audio, voice/call recordings,
     * and audiobooks/podcasts so they never pollute Music Home or Smart Offline Mixes.
     */
    fun isNonMusicAudio(
        folderPath: String,
        fileName: String,
        album: String = "",
        genre: String = ""
    ): Boolean {
        val folderLower = folderPath.lowercase()
        val fileLower = fileName.lowercase()
        val albumLower = album.lowercase()
        val genreLower = genre.lowercase()

        if (NON_MUSIC_PATH_TOKENS.any { token -> folderLower.contains(token) || albumLower.contains(token) }) {
            return true
        }
        if (folderLower == "recorder" || folderLower == "recordings" || folderLower == "call" ||
            folderLower == "calls" || folderLower == "audiobooks" || folderLower == "audiobook"
        ) {
            return true
        }
        if (NON_MUSIC_FILE_PREFIXES.any { prefix -> fileLower.startsWith(prefix) }) {
            return true
        }
        if (genreLower.contains("audiobook") || genreLower.contains("podcast") || genreLower.contains("speech")) {
            return true
        }
        return false
    }

    /**
     * Strips download junk tags, generic YouTube upload channels, pipe clutter, bitrates, hashtags,
     * video suffixes, and duplicate "Artist - " prefixes into crisp Title, Artist, Album, and Year fields.
     */
    fun clean(
        rawTitle: String,
        rawArtist: String,
        rawAlbum: String,
        rawYear: Int = 0,
        rawFileName: String = ""
    ): CleanedMetadata {
        val seedTitle = rawTitle.ifBlank { rawFileName }
        var workTitle = EXTENSION_REGEX.replace(seedTitle, "")
            .replace('_', ' ')
            .trim()

        var detectedYear = rawYear
        if (detectedYear <= 0) {
            YEAR_REGEX.find(workTitle)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
                detectedYear = it
            }
        }

        // 1. Truncate everything after "|" (actor lists, composer credits, channel names)
        val pipeIdx = workTitle.indexOf('|')
        if (pipeIdx in 2 until workTitle.length) {
            workTitle = workTitle.substring(0, pipeIdx).trim()
        }

        // 2. If the YouTube title wraps the real song name in quotes (e.g. Full Video: "Kesariya" or "Baby Doll" Ragini MMS 2 ...), extract clean title
        val quotedMatch = QUOTED_TITLE_REGEX.find(workTitle)?.groupValues?.getOrNull(1)?.trim()
        val hasVideoClutter = rawTitle.contains('|') ||
            workTitle.contains("full video", true) ||
            workTitle.contains("full song", true) ||
            workTitle.contains("video song", true) ||
            workTitle.contains("official", true) ||
            workTitle.contains("lyrical", true) ||
            workTitle.endsWith(" song", true)

        if (!quotedMatch.isNullOrBlank() && hasVideoClutter) {
            workTitle = quotedMatch
        }

        for (pattern in JUNK_PATTERNS) {
            workTitle = pattern.replace(workTitle, " ")
        }
        workTitle = UNPARENTHESIZED_SUFFIX_REGEX.replace(workTitle, " ")
        workTitle = TRACK_NUM_PREFIX.replace(workTitle, "")
        workTitle = workTitle.replace("()", "").replace("[]", "")
        workTitle = workTitle.replace(Regex("^\\s*(full\\s+video|full\\s+song|video\\s+song|lyrical|official\\s+video)\\s*[:\\-]\\s*", RegexOption.IGNORE_CASE), "")
        workTitle = workTitle.replace(Regex("\\s+song\\s*$", RegexOption.IGNORE_CASE), "")
        workTitle = MULTI_SPACE.replace(workTitle, " ").trim(' ', '-', '|', '_', ':', '"', '\u201C', '\u201D', '\'')

        var cleanArtist = rawArtist.replace('_', ' ').trim()
        for (pattern in JUNK_PATTERNS) {
            cleanArtist = pattern.replace(cleanArtist, " ")
        }
        cleanArtist = cleanArtist.removeSuffix(" - Topic").trim()
        cleanArtist = MULTI_SPACE.replace(cleanArtist, " ").trim(' ', '-', '|', '_')

        // Strip generic YouTube upload channel names from artist
        val artistWasGenericChannel = isGenericUploadChannel(cleanArtist)
        if (artistWasGenericChannel) {
            cleanArtist = ""
        }

        // Extract "Artist - Title" if artist is missing/generic OR strip duplicate "Artist - " / channel prefix
        val dashIdx = workTitle.indexOf(" - ")
        if (dashIdx in 1..60) {
            val leftPart = workTitle.substring(0, dashIdx).trim()
            val rightPart = workTitle.substring(dashIdx + 3).trim()
            if (isGenericUploadChannel(leftPart)) {
                workTitle = rightPart
            } else if (isGenericUploadChannel(rightPart)) {
                workTitle = leftPart
            } else if (cleanArtist.isBlank()) {
                if (rightPart.isNotBlank()) {
                    cleanArtist = leftPart
                    workTitle = rightPart
                }
            } else if (leftPart.equals(cleanArtist, ignoreCase = true) ||
                cleanArtist.contains(leftPart, ignoreCase = true)
            ) {
                workTitle = rightPart
            }
        }

        // Clean trailing colon/dash/noise remnants after extraction
        workTitle = UNPARENTHESIZED_SUFFIX_REGEX.replace(workTitle, " ")
        workTitle = INLINE_NOISE_WORDS_REGEX.replace(workTitle, " ")
        workTitle = MULTI_SPACE.replace(workTitle, " ").trim(' ', '-', '|', '_', ':', '"', '\u201C', '\u201D')

        if (cleanArtist.isBlank() || cleanArtist.equals("<unknown>", true)) {
            cleanArtist = "Unknown Artist"
        }

        var cleanAlbum = rawAlbum.replace('_', ' ').trim()
        for (pattern in JUNK_PATTERNS) {
            cleanAlbum = pattern.replace(cleanAlbum, " ")
        }
        cleanAlbum = MULTI_SPACE.replace(cleanAlbum, " ").trim(' ', '-', '|', '_')
        if (cleanAlbum.isBlank() ||
            cleanAlbum.equals("<unknown>", true) ||
            cleanAlbum.equals("Unknown Album", true) ||
            cleanAlbum.equals("Download", true) ||
            cleanAlbum.equals("Downloads", true) ||
            cleanAlbum.equals("Music", true) ||
            isGenericUploadChannel(cleanAlbum)
        ) {
            cleanAlbum = "$workTitle - Single"
        }

        val finalTitle = workTitle.ifBlank { rawTitle.ifBlank { "Untitled Track" } }
        val changed = finalTitle != rawTitle ||
            cleanArtist != rawArtist ||
            cleanAlbum != rawAlbum ||
            detectedYear != rawYear

        return CleanedMetadata(
            title = finalTitle,
            artist = cleanArtist,
            album = cleanAlbum,
            year = detectedYear,
            changed = changed
        )
    }

    /**
     * Dedicated Bollywood / YouTube Title Cleaner for iTunes (country=IN) & Deezer cover/lyrics lookup.
     * Examples:
     *  - `"Baby Doll" Ragini MMS 2 Sunny Leone Song | Meet Bros...` -> `Baby Doll Ragini MMS 2`
     *  - `Full Video: "Kesariya" | Brahmastra | Ranbir Kapoor` -> `Kesariya`
     *  - `Arijit Singh - Tum Hi Ho (Official Video) [4K]` -> `Tum Hi Ho Arijit Singh`
     */
    fun buildArtworkSearchQuery(
        rawTitle: String,
        rawArtist: String,
        rawFileName: String = ""
    ): String {
        val seed = rawTitle.ifBlank { rawFileName }
        var work = EXTENSION_REGEX.replace(seed, "").replace('_', ' ').trim()

        // 1. Strip everything after "|" (actor lists, composers, YouTube channels)
        val pipeIdx = work.indexOf('|')
        if (pipeIdx in 2 until work.length) {
            work = work.substring(0, pipeIdx).trim()
        }

        // 2. Strip all [...] and (...) blocks
        work = ALL_PARENS_REGEX.replace(work, " ")

        // 3. Strip video/promo labels and bitrates
        work = UNPARENTHESIZED_SUFFIX_REGEX.replace(work, " ")
        work = INLINE_NOISE_WORDS_REGEX.replace(work, " ")
        work = TRACK_NUM_PREFIX.replace(work, "")
        work = work.replace(Regex("^\\s*(full\\s+video|full\\s+song|video\\s+song|lyrical|official\\s+video|song)\\s*[:\\-]\\s*", RegexOption.IGNORE_CASE), "")
        work = work.replace(Regex("\\b(320|256|192|128)\\s*kbps\\b", RegexOption.IGNORE_CASE), " ")
        work = MULTI_SPACE.replace(work, " ").trim()

        // 4. Handle quoted Bollywood song + movie title pattern:
        //    e.g. `"Baby Doll" Ragini MMS 2 Sunny Leone Song` -> `Baby Doll Ragini MMS 2`
        val qMatch = QUOTED_TITLE_REGEX.find(work)
        val queryCore: String = if (qMatch != null) {
            val quotedSong = qMatch.groupValues[1].trim()
            val afterQuote = work.substring(qMatch.range.last + 1)
                .replace(Regex("\\bsong\\b", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("[\"\u201C\u201D']"), " ")
                .let { MULTI_SPACE.replace(it, " ").trim(' ', '-', ':', ',') }

            val afterTokens = afterQuote.split(" ")
                .map { it.trim(' ', '-', ':', ',') }
                .filter { tok ->
                    tok.isNotBlank() &&
                        !isGenericUploadChannel(tok) &&
                        !tok.equals("song", true) &&
                        !tok.equals("video", true) &&
                        !tok.equals("audio", true) &&
                        !tok.equals("full", true) &&
                        !tok.equals("official", true) &&
                        !tok.equals("live", true) &&
                        !tok.equals("hd", true) &&
                        !tok.equals("4k", true)
                }
            // Keep up to 3 movie/context words right after the quoted song (drops trailing actor names)
            val movieContext = if (afterTokens.size > 3) afterTokens.take(3).joinToString(" ") else afterTokens.joinToString(" ")
            listOf(quotedSong, movieContext).filter { it.isNotBlank() }.joinToString(" ")
        } else {
            val stripped = work
                .replace(Regex("[\"\u201C\u201D']"), "")
                .replace(Regex("\\s+song\\s*$", RegexOption.IGNORE_CASE), "")
                .let { MULTI_SPACE.replace(it, " ").trim(' ', '-', ':', ',') }

            val dashIdx = stripped.indexOf(" - ")
            if (dashIdx in 1..60) {
                val left = stripped.substring(0, dashIdx).trim()
                val right = stripped.substring(dashIdx + 3).trim()
                when {
                    isGenericUploadChannel(left) -> right
                    isGenericUploadChannel(right) -> left
                    else -> "$right $left"
                }
            } else {
                stripped
            }
        }

        // 5. Append genuine primary artist only if it's NOT a generic label/channel and not already in queryCore
        val cleanedArtist = splitCollaborators(rawArtist.removeSuffix(" - Topic").trim())
            .firstOrNull()
            .orEmpty()
            .trim()
        val safeArtist = if (isGenericUploadChannel(cleanedArtist)) "" else cleanedArtist
        val combined = if (safeArtist.isNotBlank() && !queryCore.contains(safeArtist, ignoreCase = true)) {
            "$queryCore $safeArtist"
        } else {
            queryCore
        }

        return MULTI_SPACE.replace(combined, " ").trim()
    }

    /**
     * Produces a crisp search query pair (cleanTitle, cleanArtistOrEmpty) for Deezer / iTunes / LRCLIB.
     * Generic YouTube channels and "Unknown Artist" are stripped to "" so searches match the real song.
     */
    fun extractSearchQuery(rawTitle: String, rawArtist: String): Pair<String, String> {
        val cleaned = clean(rawTitle, rawArtist, "")
        val primaryArtist = splitCollaborators(cleaned.artist).firstOrNull().orEmpty()
        val safeArtist = if (isGenericUploadChannel(primaryArtist)) "" else primaryArtist
        return cleaned.title to safeArtist
    }

    /**
     * Splits collaboration artist strings cleanly on "/", ",", "ft.", "feat.", and "&".
     */
    fun splitCollaborators(artistString: String): List<String> {
        if (artistString.isBlank()) return listOf("Unknown Artist")
        val normalized = artistString
            .replace(Regex("\\b(?:featuring|feat|ft|with)\\b\\.?", RegexOption.IGNORE_CASE), ",")
            .replace(" & ", ",")
            .replace(" / ", ",")
            .replace("/", ",")
            .replace(";", ",")
        val parts = normalized.split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
        return if (parts.isEmpty()) listOf("Unknown Artist") else parts
    }

    /**
     * Finds likely duplicate songs using normalized cleaned title + 3-second duration bucket.
     */
    fun findDuplicates(tracks: List<TrackEntity>): List<DuplicateGroup> {
        val grouped = tracks
            .filter { !it.isBuiltIn }
            .groupBy { track ->
                val cleaned = clean(track.title, track.artist, track.album, track.year, track.rawFileName)
                val normTitle = cleaned.title.lowercase().replace(Regex("[^a-z0-9]"), "")
                val durBucket = (track.durationMs / 3000L)
                "${normTitle}_$durBucket"
            }

        return grouped.entries
            .filter { (_, list) ->
                if (list.size < 2) return@filter false
                // Confirm duration proximity within 4s
                val refDur = list.first().durationMs
                list.count { abs(it.durationMs - refDur) <= 4500L } >= 2
            }
            .map { (key, list) ->
                val sorted = list.sortedWith(
                    compareByDescending<TrackEntity> { it.bitrateKbps }
                        .thenByDescending { it.sizeBytes }
                )
                DuplicateGroup(
                    normalizedKey = key,
                    displayTitle = sorted.first().title,
                    tracks = sorted
                )
            }
            .sortedByDescending { it.tracks.size }
    }

    /**
     * Deterministic offline lyric transliteration / romanization helper.
     * Supports Devanagari (Hindi/Sanskrit), Cyrillic, and Hiragana/Katakana scripts locally
     * without any cloud API calls, plus clean phonetic phrasing for Latin lyrics.
     */
    fun romanizeOffline(line: String): String {
        if (line.isBlank()) return ""
        val sb = StringBuilder(line.length + 12)
        var hasNonAscii = false
        for (ch in line) {
            if (ch.code > 127) hasNonAscii = true
            val mapped = DEVANAGARI_MAP[ch] ?: CYRILLIC_MAP[ch] ?: KANA_MAP[ch]
            if (mapped != null) {
                sb.append(mapped)
            } else {
                sb.append(ch)
            }
        }
        return if (hasNonAscii) {
            sb.toString().replace(Regex("\\s{2,}"), " ").trim()
        } else {
            // For English/Latin text, provide subtle rhythmic syllable emphasis cue
            "♪ ${line.trim()}"
        }
    }

    private val DEVANAGARI_MAP = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo",
        'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
        'क' to "ka", 'ख' to "kha", 'ग' to "ga", 'घ' to "gha", 'च' to "cha", 'छ' to "chha",
        'ज' to "ja", 'झ' to "jha", 'ट' to "ta", 'ठ' to "tha", 'ड' to "da", 'ढ' to "dha",
        'त' to "ta", 'थ' to "tha", 'द' to "da", 'ध' to "dha", 'न' to "na",
        'प' to "pa", 'फ' to "pha", 'ब' to "ba", 'भ' to "bha", 'म' to "ma",
        'य' to "ya", 'र' to "ra", 'ल' to "la", 'व' to "va", 'श' to "sha", 'ष' to "sha",
        'स' to "sa", 'ह' to "ha", 'ा' to "a", 'ि' to "i", 'ी' to "ee", 'ु' to "u",
        'ू' to "oo", 'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au", 'ं' to "n", '्' to ""
    )

    private val CYRILLIC_MAP = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "yo",
        'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m",
        'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u",
        'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "shch",
        'ы' to "y", 'э' to "e", 'ю' to "yu", 'я' to "ya"
    )

    private val KANA_MAP = mapOf(
        'あ' to "a", 'い' to "i", 'う' to "u", 'え' to "e", 'お' to "o",
        'か' to "ka", 'き' to "ki", 'く' to "ku", 'け' to "ke", 'こ' to "ko",
        'さ' to "sa", 'し' to "shi", 'す' to "su", 'せ' to "se", 'そ' to "so",
        'た' to "ta", 'ち' to "chi", 'つ' to "tsu", 'て' to "te", 'と' to "to",
        'な' to "na", 'に' to "ni", 'ぬ' to "nu", 'ね' to "ne", 'の' to "no",
        'は' to "ha", 'ひ' to "hi", 'ふ' to "fu", 'へ' to "he", 'ほ' to "ho",
        'ま' to "ma", 'み' to "mi", 'む' to "mu", 'め' to "me", 'も' to "mo",
        'ら' to "ra", 'り' to "ri", 'る' to "ru", 'れ' to "re", 'ろ' to "ro",
        'ん' to "n"
    )
}
