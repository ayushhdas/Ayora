package com.example.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

data class BuiltInTrackSpec(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val year: Int,
    val durationMs: Long,
    val bpm: Int,
    val musicalKey: String,
    val sampleRateHz: Int,
    val bitDepth: Int,
    val formatLabel: String,
    val syncedLrc: String
)

/**
 * Generates clean, musical 48 kHz 32-bit float stereo PCM streams for DualSync's
 * built-in calibration & acoustic reference tracks so dual-output playback, sync,
 * crossover, 4-stem separation, visualizers, and lyrics work immediately on first launch.
 */
object BuiltInSynthSource {

    const val URI_PREFIX = "dualsync://synth/"

    val BUILT_IN_TRACKS: List<BuiltInTrackSpec> = listOf(
        BuiltInTrackSpec(
            id = "synth_acoustic_ref",
            title = "Ayora Acoustic Reference",
            artist = "Ayora Studio Lab",
            album = "Calibration Sessions Vol. 1",
            genre = "Acoustic Electronic",
            year = 2026,
            durationMs = 192_000L,
            bpm = 120,
            musicalKey = "A Minor",
            sampleRateHz = 48000,
            bitDepth = 32,
            formatLabel = "PCM 32-bit / 48 kHz",
            syncedLrc = """
                [00:00.00]Welcome to Ayora Acoustic Reference
                [00:04.00]Phase-aligned dual output across tablet and soundbar
                [00:08.50]Listen for the crisp center click on every downbeat
                [00:13.00]Adjust delay by one millisecond until both outputs lock
                [00:18.00]Sub-bass anchors the room while mids float in front
                [00:24.00]Warm electric chords bloom across the wide stereo field
                [00:30.00]Tap the album art to explore live 144 Hz visualizers
                [00:36.50]Open Mixer below to balance internal speakers and Bluetooth
                [00:43.00]Every sample runs in 32-bit float through our true-peak limiter
                [00:50.00]Try 2.2 Linkwitz-Riley Crossover in Sonic Lab next
                [00:58.00]Deep rhythmic pulse locked at one hundred twenty BPM
                [01:06.00]Crystal harmonic shimmer gliding left to right
            """.trimIndent()
        ),
        BuiltInTrackSpec(
            id = "synth_spatial_horizon",
            title = "Spatial Horizon (Soundstage Demo)",
            artist = "Ayora Studio Lab & Aria Wave",
            album = "Calibration Sessions Vol. 1",
            genre = "Ambient Synth",
            year = 2026,
            durationMs = 216_000L,
            bpm = 112,
            musicalKey = "C Major",
            sampleRateHz = 48000,
            bitDepth = 32,
            formatLabel = "PCM 32-bit / 48 kHz",
            syncedLrc = """
                [00:00.00]Wide stereo horizon opening across your desk
                [00:05.00]Center vocal harmonics stay pinned to the tablet speakers
                [00:10.50]Ambient side channels expand into the soundbar behind
                [00:16.00]Try the 4-Stem Role Director to swap vocals and bass
                [00:22.00]Drag your position inside Acoustic Space Composer
                [00:28.50]Smooth panning glides without a single dropout
                [00:35.00]Notice the harmonic separation between drums and melody
                [00:42.00]Enable Virtual Surround for Haas room depth
            """.trimIndent()
        ),
        BuiltInTrackSpec(
            id = "synth_sub_precision",
            title = "Sub-Bass & Precision Sweep",
            artist = "Mivi Acoustic Lab",
            album = "Low-End Architecture",
            genre = "Bass Test",
            year = 2026,
            durationMs = 180_000L,
            bpm = 128,
            musicalKey = "F Minor",
            sampleRateHz = 48000,
            bitDepth = 32,
            formatLabel = "PCM 32-bit / 48 kHz",
            syncedLrc = """
                [00:00.00]Forty-five hertz foundation driving the soundbar subwoofer
                [00:05.00]High-frequency arpeggio sparkling on quad JBL speakers
                [00:11.00]Toggle 2.2 Crossover at 180 Hz to feel the split
                [00:17.50]Mono sub guard keeps low end tight and phase coherent
                [00:24.00]Boost output up to 150 percent with zero harsh clipping
                [00:31.00]Inspect the live Vectorscope and Spectrogram in Sonic Lab
            """.trimIndent()
        ),
        BuiltInTrackSpec(
            id = "synth_midnight_velvet",
            title = "Midnight Velvet (Lo-Fi Calibration)",
            artist = "Kaito Nocturne, Ayora Studio Lab",
            album = "Late Night Sessions",
            genre = "Lo-Fi Chill",
            year = 2026,
            durationMs = 204_000L,
            bpm = 88,
            musicalKey = "D Minor",
            sampleRateHz = 48000,
            bitDepth = 32,
            formatLabel = "PCM 32-bit / 48 kHz",
            syncedLrc = """
                [00:00.00]Soft twilight chords drifting through dark graphite
                [00:06.00]Gentle kick and brushed snare at eighty-eight BPM
                [00:12.50]Test Slowed plus Reverb or Vinyl Lo-Fi Mood DSP
                [00:19.00]Set a gentle Sleep Timer fade-out for late night focus
                [00:26.00]Warm mid-range presence tailored for nearfield listening
                [00:33.00]Every session logs cleanly into your Wrapped story
            """.trimIndent()
        )
    )

    fun isBuiltInUri(uri: String): Boolean = uri.startsWith(URI_PREFIX)

    fun specForUri(uri: String): BuiltInTrackSpec? {
        val id = uri.removePrefix(URI_PREFIX)
        return BUILT_IN_TRACKS.firstOrNull { it.id == id }
    }

    /**
     * Renders [frameCount] stereo 32-bit float frames starting at [startFrame] for a built-in track.
     */
    fun renderFrames(
        trackId: String,
        startFrame: Long,
        outStereo: FloatArray,
        frameCount: Int,
        sampleRate: Int = 48000
    ) {
        val variant = when (trackId) {
            "synth_spatial_horizon" -> 1
            "synth_sub_precision" -> 2
            "synth_midnight_velvet" -> 3
            else -> 0
        }
        val bpm = when (variant) {
            1 -> 112.0
            2 -> 128.0
            3 -> 88.0
            else -> 120.0
        }
        val secPerBeat = 60.0 / bpm
        val chords = when (variant) {
            1 -> arrayOf(
                doubleArrayOf(261.63, 329.63, 392.00, 493.88), // Cmaj7
                doubleArrayOf(220.00, 261.63, 329.63, 392.00), // Am7
                doubleArrayOf(174.61, 220.00, 261.63, 329.63), // Fmaj7
                doubleArrayOf(196.00, 246.94, 293.66, 392.00)  // G6
            )
            2 -> arrayOf(
                doubleArrayOf(174.61, 207.65, 261.63, 311.13), // Fm7
                doubleArrayOf(155.56, 196.00, 233.08, 293.66), // Ebmaj7
                doubleArrayOf(138.59, 174.61, 207.65, 261.63), // Dbmaj7
                doubleArrayOf(130.81, 164.81, 196.00, 233.08)  // C7
            )
            3 -> arrayOf(
                doubleArrayOf(293.66, 349.23, 440.00, 523.25), // Dm7
                doubleArrayOf(196.00, 246.94, 293.66, 349.23), // G7
                doubleArrayOf(261.63, 329.63, 392.00, 493.88), // Cmaj7
                doubleArrayOf(220.00, 277.18, 329.63, 392.00)  // A7
            )
            else -> arrayOf(
                doubleArrayOf(220.00, 261.63, 329.63, 392.00), // Am7
                doubleArrayOf(174.61, 220.00, 261.63, 329.63), // Fmaj7
                doubleArrayOf(261.63, 329.63, 392.00, 493.88), // Cmaj7
                doubleArrayOf(196.00, 246.94, 293.66, 349.23)  // G7
            )
        }

        val invSr = 1.0 / sampleRate.toDouble()
        for (i in 0 until frameCount) {
            val t = (startFrame + i) * invSr
            val beatFloat = t / secPerBeat
            val beatIdx = beatFloat.toInt()
            val beatFrac = beatFloat - beatIdx
            val barIdx = (beatIdx / 4) % chords.size
            val chord = chords[barIdx]

            // 1. Sub-bass anchor (tight low-end for soundbar / crossover demo)
            val bassFreq = chord[0] * 0.25
            val bassEnv = exp(-beatFrac * (if (variant == 2) 2.2 else 3.2))
            val subBass = (sin(2.0 * PI * bassFreq * t) * 0.7 +
                sin(4.0 * PI * bassFreq * t) * 0.22) * bassEnv * (if (variant == 2) 0.42 else 0.30)

            // 2. Crisp kick / transient click (ideal for hearing sync lock!)
            val kickEnv = exp(-beatFrac * 26.0)
            val kickPitch = 52.0 + 140.0 * exp(-beatFrac * 42.0)
            val kick = sin(2.0 * PI * kickPitch * beatFrac * secPerBeat) * kickEnv * 0.32

            // Snare / rim transient on beats 2 & 4
            val isSnareBeat = (beatIdx % 2 == 1)
            val snareEnv = if (isSnareBeat) exp(-beatFrac * 32.0) else 0.0
            val snareClick = sin(2.0 * PI * 1850.0 * t) * snareEnv * 0.14

            // 3. Center vocal-band melodic lead (tests 4-stem vocal extraction & center image)
            val arpNote = chord[(beatIdx * 2 + (if (beatFrac > 0.5) 1 else 0)) % chord.size] * 2.0
            val arpFrac = (beatFrac * 2.0) % 1.0
            val leadEnv = exp(-arpFrac * 5.5) * (1.0 - exp(-arpFrac * 80.0))
            val lead = (sin(2.0 * PI * arpNote * t) * 0.65 +
                sin(4.0 * PI * arpNote * t) * 0.20 +
                sin(6.0 * PI * arpNote * t) * 0.08) * leadEnv * 0.20

            // 4. Wide stereo pad / Rhodes chord (L/R detuned & panned for soundstage & vectorscope)
            var padL = 0.0
            var padR = 0.0
            val padPulse = 0.65 + 0.35 * sin(2.0 * PI * (bpm / 240.0) * t)
            for (n in chord.indices) {
                val f = chord[n]
                val detune = 1.0 + (n - 1.5) * 0.0018
                val sL = sin(2.0 * PI * f * detune * t)
                val sR = sin(2.0 * PI * f / detune * t + 0.45 * (n + 1))
                val pan = (n.toDouble() / (chord.size - 1)) // 0..1
                padL += sL * (1.0 - pan * 0.55)
                padR += sR * (0.45 + pan * 0.55)
            }
            padL *= 0.075 * padPulse
            padR *= 0.075 * padPulse

            // Gentle fade-in on first 0.25s
            val startFade = (t / 0.25).coerceIn(0.0, 1.0)
            val outL = ((subBass + kick + snareClick + lead + padL) * startFade).toFloat()
            val outR = ((subBass + kick + snareClick + lead + padR) * startFade).toFloat()

            val idx = i shl 1
            outStereo[idx] = outL.coerceIn(-0.95f, 0.95f)
            outStereo[idx + 1] = outR.coerceIn(-0.95f, 0.95f)
        }
    }
}
