package com.example.audio

enum class RepeatMode { OFF, ALL, ONE, REPEAT_N }

enum class ShuffleMode(val label: String) {
    OFF("Off"),
    TRACKS("Shuffle"),
    ALBUMS("Shuffle Albums")
}

enum class PlaybackContextType { SONGS, ALBUM, PLAYLIST, MIX, FOLDER }

enum class EqMode { FIVE_BAND, TEN_BAND }

data class ExternalAudioOutput(
    val id: Int,
    val name: String,
    val address: String,
    val type: Int,
    val typeLabel: String,
    val isWiredOrUsb: Boolean
)

enum class VisualizerMode(val label: String) {
    SPECTRUM("Spectrum"),
    WAVEFORM("Waveform"),
    BARS("Bars"),
    CIRCULAR("Circular"),
    PARTICLE("Particle")
}

enum class MoodDspMode(val label: String, val speedRatio: Float) {
    OFF("Natural 1.0x", 1.0f),
    SLOWED_REVERB("Slowed + Reverb", 0.85f),
    NIGHTCORE("Nightcore", 1.20f),
    VINYL_LOFI("Vinyl / Lo-Fi", 1.0f),
    ORBIT_8D("8D Dual Orbit", 1.0f)
}

enum class SleepTimerMode(val label: String) {
    OFF("Off"),
    DURATION("Timer"),
    END_OF_TRACK("End of Track"),
    AFTER_N_TRACKS("Track Count")
}

data class AbLoopState(
    val enabled: Boolean = false,
    val startMs: Long = 0L,
    val endMs: Long = 0L
)

data class EqPreset(
    val id: String,
    val name: String,
    val bands10Db: List<Float>, // 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz
    val isCustom: Boolean = false
) {
    companion object {
        val FREQ_LABELS_10 = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
        val FREQ_HZ_10 = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
        val FREQ_LABELS_5 = listOf("60", "230", "910", "3.6k", "14k")
        val FREQ_HZ_5 = floatArrayOf(60f, 230f, 910f, 3600f, 14000f)

        val BUILT_IN: List<EqPreset> = listOf(
            EqPreset("flat", "Flat", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
            EqPreset("warm_soundbar", "Warm Soundbar", listOf(3.5f, 3.0f, 2.0f, 0.5f, -0.5f, 0f, 1.0f, 1.5f, 1.0f, 0.5f)),
            EqPreset("clear_voice", "Clear Voice", listOf(-2.0f, -1.5f, -0.5f, 1.5f, 3.0f, 3.5f, 2.5f, 1.5f, 0f, -1.0f)),
            EqPreset("bass_boost", "Bass Boost", listOf(6.0f, 5.5f, 4.0f, 1.5f, 0f, 0f, 0.5f, 1.0f, 1.0f, 0.5f)),
            EqPreset("acoustic", "Acoustic", listOf(1.5f, 1.0f, 0.5f, 1.0f, 1.5f, 1.0f, 2.0f, 2.5f, 2.0f, 1.5f)),
            EqPreset("rock", "Rock", listOf(4.0f, 3.0f, 1.5f, -1.0f, -1.5f, 0.5f, 2.5f, 3.5f, 3.5f, 2.5f)),
            EqPreset("pop", "Pop", listOf(-1.0f, 1.5f, 3.0f, 2.5f, 1.0f, 0f, 1.5f, 2.5f, 2.0f, 1.0f))
        )
    }
}

data class StemRoutingState(
    val enabled: Boolean = false,
    val karaokeMode: Boolean = false,
    // 0f = muted, 1f = full on that bus
    val vocalsToSpeaker: Float = 1.0f,
    val vocalsToSoundbar: Float = 0.2f,
    val drumsToSpeaker: Float = 0.25f,
    val drumsToSoundbar: Float = 1.0f,
    val bassToSpeaker: Float = 0.1f,
    val bassToSoundbar: Float = 1.0f,
    val melodyToSpeaker: Float = 0.85f,
    val melodyToSoundbar: Float = 0.85f
)

data class AcousticSpaceState(
    val enabled: Boolean = false,
    val presetName: String = "Desk Studio",
    // Normalized room coordinates 0..1
    val tabletX: Float = 0.50f,
    val tabletY: Float = 0.38f,
    val soundbarX: Float = 0.50f,
    val soundbarY: Float = 0.14f,
    val listenerX: Float = 0.50f,
    val listenerY: Float = 0.72f,
    val stereoWidth: Float = 1.0f
) {
    companion object {
        val PRESETS = listOf(
            AcousticSpaceState(true, "Desk Studio", 0.50f, 0.42f, 0.50f, 0.16f, 0.50f, 0.72f, 1.05f),
            AcousticSpaceState(true, "Bedroom Cinema", 0.35f, 0.55f, 0.50f, 0.12f, 0.50f, 0.84f, 1.30f),
            AcousticSpaceState(true, "Nearfield", 0.50f, 0.48f, 0.50f, 0.32f, 0.50f, 0.68f, 0.95f),
            AcousticSpaceState(true, "Wide Soundstage", 0.24f, 0.36f, 0.76f, 0.20f, 0.50f, 0.74f, 1.45f),
            AcousticSpaceState(true, "Late Night", 0.50f, 0.52f, 0.50f, 0.15f, 0.50f, 0.74f, 0.85f)
        )
    }
}

enum class NowPlayingSkin(val label: String) {
    FULL_BLEED("Full-Bleed Art"),
    SPINNING_VINYL("Spinning Vinyl"),
    MINIMAL_LYRICS("Minimal Lyrics"),
    DESK_CLOCK("Desk Clock");

    companion object {
        fun fromPref(raw: String): NowPlayingSkin = when (raw.uppercase()) {
            "FULL_BLEED", "LIVING_GLASS" -> FULL_BLEED
            "SPINNING_VINYL", "VINYL_DECK" -> SPINNING_VINYL
            "MINIMAL_LYRICS", "CLICK_WHEEL" -> MINIMAL_LYRICS
            "DESK_CLOCK" -> DESK_CLOCK
            else -> FULL_BLEED
        }
    }
}

data class DualAudioConfig(
    val dualOutputModeEnabled: Boolean = false, // Default OFF: single-output pure 32-bit float PCM engine
    val speakerVolume: Float = 1.0f, // 0f..1.5f
    val soundbarVolume: Float = 1.0f, // 0f..1.5f
    val speakerMuted: Boolean = false,
    val soundbarMuted: Boolean = false,
    val linkVolumes: Boolean = false,
    val delayMs: Int = 220, // 0..550 ms applied to internal speaker when Dual-Output Mode is enabled
    val driftCompEnabled: Boolean = true,
    val externalRouteEnabled: Boolean = true,
    val speakerRouteEnabled: Boolean = true,
    val forceSpeakerSplitAlarmStream: Boolean = false,
    val selectedExternalDeviceId: Int? = null,
    val replayGainEnabled: Boolean = true,
    val gaplessEnabled: Boolean = true,
    val crossfadeSeconds: Int = 0, // 0..12s
    val smartAutomix12s: Boolean = false,
    val eqEnabled: Boolean = true,
    val eqMode: EqMode = EqMode.TEN_BAND,
    val speakerEqBands: List<Float> = List(10) { 0f },
    val soundbarEqBands: List<Float> = EqPreset.BUILT_IN[1].bands10Db,
    val speakerEqPresetId: String = "flat",
    val soundbarEqPresetId: String = "warm_soundbar",
    val activeAutoEqName: String? = null,
    val roomCorrectionEnabled: Boolean = false,
    val roomCorrectionBands: List<Float> = List(10) { 0f },
    // Independent Speed (0.5x..2.0x) & Pitch (-6..+6 semitones) + Binaural IEM Crossfeed
    val playbackSpeed: Float = 1.0f,
    val pitchSemitones: Float = 0f,
    val binauralCrossfeedEnabled: Boolean = false,
    // Sonic Lab modular DSP flags (all opt-in)
    val crossoverEnabled: Boolean = false,
    val crossoverHz: Float = 180f, // 120..250 Hz
    val phaseMonoGuard: Boolean = true,
    val virtualSurroundEnabled: Boolean = false,
    val haasDelayMs: Float = 18f, // 15..25 ms
    val binauralWidening: Float = 0f, // 0..1
    val moodDspMode: MoodDspMode = MoodDspMode.OFF,
    val autoDjBeatMatch: Boolean = false,
    val stemRouting: StemRoutingState = StemRoutingState(),
    val acousticSpace: AcousticSpaceState = AcousticSpaceState(),
    // Live Head-Tracking pan & crossfade modulation (-1..1 pan, 0..1 walk-away factor)
    val headPanBias: Float = 0f,
    val walkAwaySoundbarBias: Float = 0f
)

data class AudioDiagnostics(
    val speakerRoutedName: String = "Internal Speakers",
    val externalRoutedName: String = "No External Output",
    val externalDeviceAddress: String = "",
    val externalConnected: Boolean = false,
    val externalDeviceTypeLabel: String = "None",
    val isExternalWiredOrUsb: Boolean = false,
    val availableExternalDevices: List<ExternalAudioOutput> = emptyList(),
    val speakerRequestedInfo: String = "TYPE_BUILTIN_SPEAKER (Internal Speakers)",
    val speakerActualInfo: String = "Idle (press Play to verify)",
    val speakerActualType: Int = -1,
    val speakerRoutedDeviceId: Int = -1,
    val externalRequestedInfo: String = "None",
    val externalActualInfo: String = "None",
    val externalActualType: Int = -1,
    val externalRoutedDeviceId: Int = -1,
    val sameDeviceRouteDetected: Boolean = false,
    val sameDeviceRouteMessage: String = "",
    val halBlocksWiredDualOutput: Boolean = false,
    val halBlockBannerMessage: String = "",
    val sourceSampleRateHz: Int = 48000,
    val outputSampleRateHz: Int = 48000,
    val sourceChannels: Int = 2,
    val resamplerRatio: Float = 1.0f,
    val speakerUnderruns: Int = 0,
    val externalUnderruns: Int = 0,
    val measuredDriftMs: Float = 0f,
    val appliedDelayMs: Int = 220,
    val peakLimiterGainDb: Float = 0f,
    val isDualActive: Boolean = false,
    val dualOutputModeEnabled: Boolean = false,
    val activeOutputLabel: String = "System Auto-Route"
)

data class AutoSyncResult(
    val measuredDelayMs: Int,
    val confidencePercent: Int,
    val peakRatio: Float,
    val statusMessage: String,
    val succeeded: Boolean,
    val rawSignedDelayMs: Int = measuredDelayMs,
    val tabletLatencyMs: Int = 0,
    val externalLatencyMs: Int = 0,
    val validPulsesUsed: Int = 0,
    val breakdownText: String = ""
)

data class RoomCalibrationResult(
    val correctionBandsDb: List<Float>,
    val confidencePercent: Int,
    val summaryAdvice: String,
    val detectedMode: String
)

data class AudioGenome(
    val dynamicRangeDb: Float = 10.5f,
    val stereoWidthPercent: Int = 74,
    val lowEnergy: Float = 0.36f,
    val midEnergy: Float = 0.38f,
    val highEnergy: Float = 0.26f,
    val estimatedBpm: Int = 118,
    val musicalKey: String = "A Minor",
    val spectralCutoffHz: Int = 21500,
    val qualityVerdict: String = "Verified Authentic"
)
