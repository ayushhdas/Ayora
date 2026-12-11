package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dualSyncDataStore: DataStore<Preferences> by preferencesDataStore(name = "dualsync_prefs")

enum class AppThemeMode(val label: String, val subtitle: String) {
    FROSTED_GLASS("Frosted Glass", "Living album-art mesh behind translucent glass"),
    AMOLED("AMOLED Pure Black", "True #000000 canvas with crisp contrast"),
    STUDIO_LIGHT("Studio Light", "Clean editorial light surfaces"),
    WARM_VINYL("Warm Vinyl", "Espresso dark analog glow & amber warmth");

    companion object {
        fun fromStored(raw: String?): AppThemeMode = when (raw?.uppercase()) {
            "FROSTED_GLASS", "GRAPHITE", "DYNAMIC" -> FROSTED_GLASS
            "AMOLED" -> AMOLED
            "STUDIO_LIGHT", "LIGHT" -> STUDIO_LIGHT
            "WARM_VINYL" -> WARM_VINYL
            else -> FROSTED_GLASS
        }
    }
}

data class UserPrefs(
    val themeMode: AppThemeMode = AppThemeMode.FROSTED_GLASS,
    val customAccentHex: Long = 0xFF38BDF8L, // Default Electric Cyan matching Ayora wave
    val dualOutputModeEnabled: Boolean = false, // Experimental Dual-Output Mode (Default OFF)
    val edgeGlowEnabled: Boolean = true, // Optional subtle screen-edge glow pulsing with bass RMS
    val coverTapTogglesLyrics: Boolean = true, // Tap or long-press cover to toggle synced lyrics
    val coverSwipeSkipsTrack: Boolean = true, // Swipe left/right on album art to skip Next/Prev
    val minTrackDurationSec: Int = 30, // Hide clips < 30s (WhatsApp voice notes, ringtones)
    val excludedFolders: Set<String> = UserPreferencesRepository.DEFAULT_EXCLUDED_FOLDERS,
    val whitelistedFolders: Set<String> = emptySet(),
    val pinnedSafFolders: Set<String> = emptySet(),
    val sweetFadesEnabled: Boolean = true, // Outro/silence-aware crossfade, auto-gapless for Albums
    val continuousFolderPlay: Boolean = true, // Auto-continue into next subfolder/folder
    val preferOfficialSquareCovers: Boolean = true,
    val hideSingleTrackAlbums: Boolean = false,
    val lastTrackId: String = "synth_acoustic_ref",
    val lastPositionMs: Long = 0L,
    val lastQueueIds: List<String> = emptyList(),
    val smartShuffle: Boolean = false,
    val repeatModeOrdinal: Int = 0,
    val crossfadeSeconds: Int = 0,
    val gaplessEnabled: Boolean = true,
    val replayGainEnabled: Boolean = true,
    val delayMs: Int = 220,
    val speakerVolume: Float = 1.0f,
    val soundbarVolume: Float = 1.0f,
    val wledHost: String = "",
    val wledNoFlashSafe: Boolean = true,
    val incognitoHistoryOff: Boolean = false,
    val noAutoPlayOnBluetooth: Boolean = true,
    val contextAwareCrossfade: Boolean = true,
    val activeQueueId: String = "main",
    val lyricsTargetLang: String = "en",
    val showRawFilenames: Boolean = false,
    val nowPlayingSkin: String = "FULL_BLEED",
    val forceSpeakerSplitAlarmStream: Boolean = false,
    val smartAutomix12s: Boolean = false,
    val binauralCrossfeedEnabled: Boolean = false,
    val sleepFadeSeconds: Int = 45
)

class UserPreferencesRepository(private val context: Context) {

    companion object {
        val DEFAULT_EXCLUDED_FOLDERS: Set<String> = setOf(
            "WhatsApp Audio",
            "WhatsApp Voice",
            "Recorder",
            "Recordings",
            "Voice Recorder",
            "Call",
            "Ringtones",
            "Notifications",
            "Alarms",
            "audiobook",
            "Audiobooks"
        )

        val CURATED_ACCENTS: List<Pair<String, Long>> = listOf(
            "Ayora Cyan" to 0xFF38BDF8L,
            "Neon Magenta" to 0xFFEC4899L,
            "Electric Violet" to 0xFF8B5CF6L,
            "Warm Amber" to 0xFFFB923CL,
            "Emerald Pulse" to 0xFF10B981L,
            "Crimson Vinyl" to 0xFFF43F5EL,
            "Solar Gold" to 0xFFFACC15L
        )
    }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val CUSTOM_ACCENT_HEX = longPreferencesKey("custom_accent_hex")
        val DUAL_OUTPUT_MODE = booleanPreferencesKey("dual_output_mode_enabled")
        val EDGE_GLOW_ENABLED = booleanPreferencesKey("edge_glow_enabled")
        val COVER_TAP_LYRICS = booleanPreferencesKey("cover_tap_toggles_lyrics")
        val COVER_SWIPE_SKIP = booleanPreferencesKey("cover_swipe_skips_track")
        val MIN_DURATION_SEC = intPreferencesKey("min_track_duration_sec")
        val WHITELISTED_FOLDERS = stringSetPreferencesKey("whitelisted_folders")
        val SWEET_FADES_ENABLED = booleanPreferencesKey("sweet_fades_enabled")
        val CONTINUOUS_FOLDER_PLAY = booleanPreferencesKey("continuous_folder_play")
        val PREFER_OFFICIAL_COVERS = booleanPreferencesKey("prefer_official_covers")
        val HIDE_SINGLES = booleanPreferencesKey("hide_singles")
        val EXCLUDED_FOLDERS = stringSetPreferencesKey("excluded_folders")
        val PINNED_SAF_FOLDERS = stringSetPreferencesKey("pinned_saf_folders")
        val LAST_TRACK_ID = stringPreferencesKey("last_track_id")
        val LAST_POSITION_MS = longPreferencesKey("last_position_ms")
        val LAST_QUEUE_CSV = stringPreferencesKey("last_queue_csv")
        val SMART_SHUFFLE = booleanPreferencesKey("smart_shuffle")
        val REPEAT_MODE = intPreferencesKey("repeat_mode")
        val CROSSFADE_SEC = intPreferencesKey("crossfade_sec")
        val GAPLESS = booleanPreferencesKey("gapless")
        val REPLAY_GAIN = booleanPreferencesKey("replay_gain")
        val DELAY_MS = intPreferencesKey("delay_ms")
        val SPEAKER_VOL = floatPreferencesKey("speaker_vol")
        val SOUNDBAR_VOL = floatPreferencesKey("soundbar_vol")
        val WLED_HOST = stringPreferencesKey("wled_host")
        val WLED_NO_FLASH = booleanPreferencesKey("wled_no_flash")
        val INCOGNITO_HISTORY_OFF = booleanPreferencesKey("incognito_history_off")
        val NO_AUTOPLAY_BT = booleanPreferencesKey("no_autoplay_bt")
        val CONTEXT_AWARE_CROSSFADE = booleanPreferencesKey("context_aware_crossfade")
        val ACTIVE_QUEUE_ID = stringPreferencesKey("active_queue_id")
        val LYRICS_TARGET_LANG = stringPreferencesKey("lyrics_target_lang")
        val SHOW_RAW_FILENAMES = booleanPreferencesKey("show_raw_filenames")
        val NOW_PLAYING_SKIN = stringPreferencesKey("now_playing_skin")
        val FORCE_SPEAKER_SPLIT = booleanPreferencesKey("force_speaker_split")
        val SMART_AUTOMIX_12S = booleanPreferencesKey("smart_automix_12s")
        val BINAURAL_CROSSFEED = booleanPreferencesKey("binaural_crossfeed")
        val SLEEP_FADE_SEC = intPreferencesKey("sleep_fade_sec")
    }

    val prefsFlow: Flow<UserPrefs> = context.dualSyncDataStore.data.map { p ->
        UserPrefs(
            themeMode = AppThemeMode.fromStored(p[Keys.THEME_MODE]),
            customAccentHex = p[Keys.CUSTOM_ACCENT_HEX] ?: 0xFF38BDF8L,
            dualOutputModeEnabled = p[Keys.DUAL_OUTPUT_MODE] ?: false,
            edgeGlowEnabled = p[Keys.EDGE_GLOW_ENABLED] ?: true,
            coverTapTogglesLyrics = p[Keys.COVER_TAP_LYRICS] ?: true,
            coverSwipeSkipsTrack = p[Keys.COVER_SWIPE_SKIP] ?: true,
            minTrackDurationSec = p[Keys.MIN_DURATION_SEC] ?: 30,
            excludedFolders = p[Keys.EXCLUDED_FOLDERS] ?: DEFAULT_EXCLUDED_FOLDERS,
            whitelistedFolders = p[Keys.WHITELISTED_FOLDERS] ?: emptySet(),
            pinnedSafFolders = p[Keys.PINNED_SAF_FOLDERS] ?: emptySet(),
            sweetFadesEnabled = p[Keys.SWEET_FADES_ENABLED] ?: true,
            continuousFolderPlay = p[Keys.CONTINUOUS_FOLDER_PLAY] ?: true,
            preferOfficialSquareCovers = p[Keys.PREFER_OFFICIAL_COVERS] ?: true,
            hideSingleTrackAlbums = p[Keys.HIDE_SINGLES] ?: false,
            lastTrackId = p[Keys.LAST_TRACK_ID] ?: "synth_acoustic_ref",
            lastPositionMs = p[Keys.LAST_POSITION_MS] ?: 0L,
            lastQueueIds = p[Keys.LAST_QUEUE_CSV]?.split("|")?.filter { it.isNotBlank() } ?: emptyList(),
            smartShuffle = p[Keys.SMART_SHUFFLE] ?: false,
            repeatModeOrdinal = p[Keys.REPEAT_MODE] ?: 0,
            crossfadeSeconds = p[Keys.CROSSFADE_SEC] ?: 0,
            gaplessEnabled = p[Keys.GAPLESS] ?: true,
            replayGainEnabled = p[Keys.REPLAY_GAIN] ?: true,
            delayMs = p[Keys.DELAY_MS] ?: 220,
            speakerVolume = p[Keys.SPEAKER_VOL] ?: 1.0f,
            soundbarVolume = p[Keys.SOUNDBAR_VOL] ?: 1.0f,
            wledHost = p[Keys.WLED_HOST] ?: "",
            wledNoFlashSafe = p[Keys.WLED_NO_FLASH] ?: true,
            incognitoHistoryOff = p[Keys.INCOGNITO_HISTORY_OFF] ?: false,
            noAutoPlayOnBluetooth = p[Keys.NO_AUTOPLAY_BT] ?: true,
            contextAwareCrossfade = p[Keys.CONTEXT_AWARE_CROSSFADE] ?: true,
            activeQueueId = p[Keys.ACTIVE_QUEUE_ID] ?: "main",
            lyricsTargetLang = p[Keys.LYRICS_TARGET_LANG] ?: "en",
            showRawFilenames = p[Keys.SHOW_RAW_FILENAMES] ?: false,
            nowPlayingSkin = p[Keys.NOW_PLAYING_SKIN] ?: "FULL_BLEED",
            forceSpeakerSplitAlarmStream = p[Keys.FORCE_SPEAKER_SPLIT] ?: false,
            smartAutomix12s = p[Keys.SMART_AUTOMIX_12S] ?: false,
            binauralCrossfeedEnabled = p[Keys.BINAURAL_CROSSFEED] ?: false,
            sleepFadeSeconds = p[Keys.SLEEP_FADE_SEC] ?: 45
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dualSyncDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setCustomAccentHex(argb: Long) {
        context.dualSyncDataStore.edit { it[Keys.CUSTOM_ACCENT_HEX] = argb }
    }

    suspend fun setDualOutputModeEnabled(enabled: Boolean) {
        context.dualSyncDataStore.edit { it[Keys.DUAL_OUTPUT_MODE] = enabled }
    }

    suspend fun setEdgeGlowEnabled(enabled: Boolean) {
        context.dualSyncDataStore.edit { it[Keys.EDGE_GLOW_ENABLED] = enabled }
    }

    suspend fun setCoverTapTogglesLyrics(enabled: Boolean) {
        context.dualSyncDataStore.edit { it[Keys.COVER_TAP_LYRICS] = enabled }
    }

    suspend fun setCoverSwipeSkipsTrack(enabled: Boolean) {
        context.dualSyncDataStore.edit { it[Keys.COVER_SWIPE_SKIP] = enabled }
    }

    suspend fun setMinTrackDurationSec(seconds: Int) {
        context.dualSyncDataStore.edit { it[Keys.MIN_DURATION_SEC] = seconds.coerceIn(0, 300) }
    }

    suspend fun setSweetFadesEnabled(enabled: Boolean) {
        context.dualSyncDataStore.edit { it[Keys.SWEET_FADES_ENABLED] = enabled }
    }

    suspend fun setContinuousFolderPlay(enabled: Boolean) {
        context.dualSyncDataStore.edit { it[Keys.CONTINUOUS_FOLDER_PLAY] = enabled }
    }

    suspend fun setPreferOfficialCovers(enabled: Boolean) {
        context.dualSyncDataStore.edit { it[Keys.PREFER_OFFICIAL_COVERS] = enabled }
    }

    suspend fun setHideSingles(enabled: Boolean) {
        context.dualSyncDataStore.edit { it[Keys.HIDE_SINGLES] = enabled }
    }

    suspend fun setIncognitoHistoryOff(enabled: Boolean) {
        context.dualSyncDataStore.edit { it[Keys.INCOGNITO_HISTORY_OFF] = enabled }
    }

    suspend fun setNoAutoPlayOnBluetooth(enabled: Boolean) {
        context.dualSyncDataStore.edit { it[Keys.NO_AUTOPLAY_BT] = enabled }
    }

    suspend fun setContextAwareCrossfade(enabled: Boolean) {
        context.dualSyncDataStore.edit { it[Keys.CONTEXT_AWARE_CROSSFADE] = enabled }
    }

    suspend fun setActiveQueueId(queueId: String) {
        context.dualSyncDataStore.edit { it[Keys.ACTIVE_QUEUE_ID] = queueId }
    }

    suspend fun setLyricsTargetLang(langCode: String) {
        context.dualSyncDataStore.edit { it[Keys.LYRICS_TARGET_LANG] = langCode }
    }

    suspend fun setShowRawFilenames(enabled: Boolean) {
        context.dualSyncDataStore.edit { it[Keys.SHOW_RAW_FILENAMES] = enabled }
    }

    suspend fun setNowPlayingSkin(skinName: String) {
        context.dualSyncDataStore.edit { it[Keys.NOW_PLAYING_SKIN] = skinName }
    }

    suspend fun setForceSpeakerSplitAlarmStream(enabled: Boolean) {
        context.dualSyncDataStore.edit { it[Keys.FORCE_SPEAKER_SPLIT] = enabled }
    }

    suspend fun setSmartAutomix12s(enabled: Boolean) {
        context.dualSyncDataStore.edit { it[Keys.SMART_AUTOMIX_12S] = enabled }
    }

    suspend fun setBinauralCrossfeed(enabled: Boolean) {
        context.dualSyncDataStore.edit { it[Keys.BINAURAL_CROSSFEED] = enabled }
    }

    suspend fun setSleepFadeSeconds(seconds: Int) {
        context.dualSyncDataStore.edit { it[Keys.SLEEP_FADE_SEC] = seconds.coerceIn(15, 90) }
    }

    suspend fun toggleExcludedFolder(folder: String) {
        context.dualSyncDataStore.edit { prefs ->
            val current = prefs[Keys.EXCLUDED_FOLDERS]?.toMutableSet() ?: DEFAULT_EXCLUDED_FOLDERS.toMutableSet()
            if (!current.add(folder)) current.remove(folder)
            prefs[Keys.EXCLUDED_FOLDERS] = current
        }
    }

    suspend fun toggleWhitelistedFolder(folder: String) {
        context.dualSyncDataStore.edit { prefs ->
            val current = prefs[Keys.WHITELISTED_FOLDERS]?.toMutableSet() ?: mutableSetOf()
            if (!current.add(folder)) current.remove(folder)
            prefs[Keys.WHITELISTED_FOLDERS] = current
        }
    }

    suspend fun clearWhitelistedFolders() {
        context.dualSyncDataStore.edit { it[Keys.WHITELISTED_FOLDERS] = emptySet() }
    }

    suspend fun addPinnedSafFolder(uriString: String) {
        context.dualSyncDataStore.edit { prefs ->
            val current = prefs[Keys.PINNED_SAF_FOLDERS]?.toMutableSet() ?: mutableSetOf()
            current.add(uriString)
            prefs[Keys.PINNED_SAF_FOLDERS] = current
        }
    }

    suspend fun savePlaybackState(
        trackId: String,
        positionMs: Long,
        queueIds: List<String>,
        smartShuffle: Boolean,
        repeatModeOrdinal: Int
    ) {
        context.dualSyncDataStore.edit { prefs ->
            prefs[Keys.LAST_TRACK_ID] = trackId
            prefs[Keys.LAST_POSITION_MS] = positionMs
            prefs[Keys.LAST_QUEUE_CSV] = queueIds.take(200).joinToString("|")
            prefs[Keys.SMART_SHUFFLE] = smartShuffle
            prefs[Keys.REPEAT_MODE] = repeatModeOrdinal
        }
    }

    suspend fun saveAudioMixBasics(
        delayMs: Int,
        speakerVol: Float,
        soundbarVol: Float,
        crossfadeSec: Int,
        gapless: Boolean,
        replayGain: Boolean
    ) {
        context.dualSyncDataStore.edit { prefs ->
            prefs[Keys.DELAY_MS] = delayMs
            prefs[Keys.SPEAKER_VOL] = speakerVol
            prefs[Keys.SOUNDBAR_VOL] = soundbarVol
            prefs[Keys.CROSSFADE_SEC] = crossfadeSec
            prefs[Keys.GAPLESS] = gapless
            prefs[Keys.REPLAY_GAIN] = replayGain
        }
    }

    suspend fun saveWledConfig(host: String, noFlashSafe: Boolean) {
        context.dualSyncDataStore.edit { prefs ->
            prefs[Keys.WLED_HOST] = host.trim()
            prefs[Keys.WLED_NO_FLASH] = noFlashSafe
        }
    }
}
