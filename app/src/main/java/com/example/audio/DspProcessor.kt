package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Stereo Direct Form II Transposed Biquad Filter (zero allocations during processing).
 */
class StereoBiquad {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0

    private var z1L = 0.0
    private var z2L = 0.0
    private var z1R = 0.0
    private var z2R = 0.0

    fun reset() {
        z1L = 0.0; z2L = 0.0; z1R = 0.0; z2R = 0.0
    }

    fun setPeaking(sampleRate: Double, freqHz: Double, q: Double, gainDb: Double) {
        val safeGain = gainDb.coerceIn(-18.0, 18.0)
        if (!safeGain.isFinite() || abs(safeGain) < 0.01) {
            b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
            return
        }
        val a = 10.0.pow(safeGain / 40.0)
        val w0 = 2.0 * PI * freqHz.coerceIn(15.0, sampleRate * 0.45) / sampleRate
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.2))

        val nb0 = 1.0 + alpha * a
        val nb1 = -2.0 * cosW0
        val nb2 = 1.0 - alpha * a
        val na0 = (1.0 + alpha / a).coerceAtLeast(1e-6)
        val na1 = -2.0 * cosW0
        val na2 = 1.0 - alpha / a

        val cb0 = nb0 / na0
        val cb1 = nb1 / na0
        val cb2 = nb2 / na0
        val ca1 = na1 / na0
        val ca2 = na2 / na0
        if (cb0.isFinite() && cb1.isFinite() && cb2.isFinite() && ca1.isFinite() && ca2.isFinite()) {
            b0 = cb0; b1 = cb1; b2 = cb2; a1 = ca1; a2 = ca2
        } else {
            b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
            reset()
        }
    }

    fun setLowPass(sampleRate: Double, freqHz: Double, q: Double = 0.70710678) {
        val w0 = 2.0 * PI * freqHz.coerceIn(20.0, sampleRate * 0.45) / sampleRate
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.2))

        val nb0 = (1.0 - cosW0) * 0.5
        val nb1 = 1.0 - cosW0
        val nb2 = (1.0 - cosW0) * 0.5
        val na0 = (1.0 + alpha).coerceAtLeast(1e-6)
        val na1 = -2.0 * cosW0
        val na2 = 1.0 - alpha

        b0 = nb0 / na0
        b1 = nb1 / na0
        b2 = nb2 / na0
        a1 = na1 / na0
        a2 = na2 / na0
    }

    fun setHighPass(sampleRate: Double, freqHz: Double, q: Double = 0.70710678) {
        val w0 = 2.0 * PI * freqHz.coerceIn(20.0, sampleRate * 0.45) / sampleRate
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.2))

        val nb0 = (1.0 + cosW0) * 0.5
        val nb1 = -(1.0 + cosW0)
        val nb2 = (1.0 + cosW0) * 0.5
        val na0 = (1.0 + alpha).coerceAtLeast(1e-6)
        val na1 = -2.0 * cosW0
        val na2 = 1.0 - alpha

        b0 = nb0 / na0
        b1 = nb1 / na0
        b2 = nb2 / na0
        a1 = na1 / na0
        a2 = na2 / na0
    }

    fun processLeft(x: Float): Float {
        if (!x.isFinite()) return 0f
        val xd = x.toDouble().coerceIn(-8.0, 8.0)
        val y = b0 * xd + z1L
        val nz1 = b1 * xd - a1 * y + z2L
        val nz2 = b2 * xd - a2 * y
        if (!y.isFinite() || !nz1.isFinite() || !nz2.isFinite()) {
            z1L = 0.0; z2L = 0.0
            return 0f
        }
        // Clamp biquad internal states to prevent resonance blowup or sudden cracks on loud bass
        z1L = nz1.coerceIn(-8.0, 8.0)
        z2L = nz2.coerceIn(-8.0, 8.0)
        return y.coerceIn(-8.0, 8.0).toFloat()
    }

    fun processRight(x: Float): Float {
        if (!x.isFinite()) return 0f
        val xd = x.toDouble().coerceIn(-8.0, 8.0)
        val y = b0 * xd + z1R
        val nz1 = b1 * xd - a1 * y + z2R
        val nz2 = b2 * xd - a2 * y
        if (!y.isFinite() || !nz1.isFinite() || !nz2.isFinite()) {
            z1R = 0.0; z2R = 0.0
            return 0f
        }
        z1R = nz1.coerceIn(-8.0, 8.0)
        z2R = nz2.coerceIn(-8.0, 8.0)
        return y.coerceIn(-8.0, 8.0).toFloat()
    }

    fun processInterleaved(buffer: FloatArray, frameCount: Int) {
        for (i in 0 until frameCount) {
            val idx = i shl 1
            buffer[idx] = processLeft(buffer[idx])
            buffer[idx + 1] = processRight(buffer[idx + 1])
        }
    }

    /** Analytical magnitude response at [freqHz] in dB for testing and EQ curve visualization. */
    fun magnitudeDbAt(sampleRate: Double, freqHz: Double): Double {
        val w = 2.0 * PI * freqHz / sampleRate
        val cosW = cos(w)
        val sinW = sin(w)
        val cos2W = cos(2.0 * w)
        val sin2W = sin(2.0 * w)

        val numRe = b0 + b1 * cosW + b2 * cos2W
        val numIm = -b1 * sinW - b2 * sin2W
        val denRe = 1.0 + a1 * cosW + a2 * cos2W
        val denIm = -a1 * sinW - a2 * sin2W

        val mag = sqrt((numRe * numRe + numIm * numIm) / (denRe * denRe + denIm * denIm).coerceAtLeast(1e-18))
        return 20.0 * ln(mag.coerceAtLeast(1e-9)) / ln(10.0)
    }
}

/**
 * 4th-order Linkwitz-Riley (24 dB/oct) crossover composed of two cascaded Butterworth biquads.
 */
class LinkwitzRileyCrossover(private val sampleRate: Double = 48000.0) {
    private val lp1 = StereoBiquad()
    private val lp2 = StereoBiquad()
    private val hp1 = StereoBiquad()
    private val hp2 = StereoBiquad()
    private var currentHz = -1.0

    fun setCutoff(freqHz: Double) {
        val clamped = freqHz.coerceIn(60.0, 500.0)
        if (abs(clamped - currentHz) < 0.5) return
        currentHz = clamped
        lp1.setLowPass(sampleRate, clamped, 0.70710678)
        lp2.setLowPass(sampleRate, clamped, 0.70710678)
        hp1.setHighPass(sampleRate, clamped, 0.70710678)
        hp2.setHighPass(sampleRate, clamped, 0.70710678)
    }

    fun splitFrame(inL: Float, inR: Float, outLow: FloatArray, outHigh: FloatArray) {
        outLow[0] = lp2.processLeft(lp1.processLeft(inL))
        outLow[1] = lp2.processRight(lp1.processRight(inR))
        outHigh[0] = hp2.processLeft(hp1.processLeft(inL))
        outHigh[1] = hp2.processRight(hp1.processRight(inR))
    }

    fun lowMagnitudeDbAt(freqHz: Double): Double =
        lp1.magnitudeDbAt(sampleRate, freqHz) + lp2.magnitudeDbAt(sampleRate, freqHz)

    fun highMagnitudeDbAt(freqHz: Double): Double =
        hp1.magnitudeDbAt(sampleRate, freqHz) + hp2.magnitudeDbAt(sampleRate, freqHz)
}

/**
 * 5-Band & 10-Band parametric biquad EQ processor running directly in our 32-bit float PCM pipeline
 * (completely bypasses broken Android system Equalizer on MediaTek / ZUI devices).
 */
class TenBandEqualizer(private val sampleRate: Double = 48000.0) {
    private val filters10 = Array(10) { StereoBiquad() }
    private val lastGains10 = FloatArray(10) { Float.NaN }
    private val filters5 = Array(5) { StereoBiquad() }
    private val lastGains5 = FloatArray(5) { Float.NaN }
    @Volatile
    private var activeMode: EqMode = EqMode.TEN_BAND

    fun updateBands(
        bandsDb: List<Float>,
        roomCorrectionDb: List<Float>? = null,
        mode: EqMode = EqMode.TEN_BAND
    ) {
        activeMode = mode
        if (mode == EqMode.FIVE_BAND) {
            // Map 5-band sliders (stored at odd indices 1,3,5,7,9) directly onto true 60/230/910/3.6k/14k Hz biquads
            val mapIndices = intArrayOf(1, 3, 5, 7, 9)
            for (i in 0 until 5) {
                val idx10 = mapIndices[i]
                val base = bandsDb.getOrElse(idx10) { 0f }
                val room = if (roomCorrectionDb != null) {
                    (roomCorrectionDb.getOrElse(idx10 - 1) { 0f } + roomCorrectionDb.getOrElse(idx10) { 0f }) * 0.5f
                } else 0f
                val total = (base + room).coerceIn(-12f, 12f)
                if (lastGains5[i] != total) {
                    lastGains5[i] = total
                    filters5[i].setPeaking(
                        sampleRate = sampleRate,
                        freqHz = EqPreset.FREQ_HZ_5[i].toDouble(),
                        q = 0.95,
                        gainDb = total.toDouble()
                    )
                }
            }
        } else {
            for (i in 0 until 10) {
                val base = bandsDb.getOrElse(i) { 0f }
                val room = roomCorrectionDb?.getOrElse(i) { 0f } ?: 0f
                val total = (base + room).coerceIn(-12f, 12f)
                if (lastGains10[i] != total) {
                    lastGains10[i] = total
                    filters10[i].setPeaking(
                        sampleRate = sampleRate,
                        freqHz = EqPreset.FREQ_HZ_10[i].toDouble(),
                        q = 1.41,
                        gainDb = total.toDouble()
                    )
                }
            }
        }
    }

    fun processInterleaved(buffer: FloatArray, frameCount: Int) {
        if (activeMode == EqMode.FIVE_BAND) {
            for (band in 0 until 5) {
                if (abs(lastGains5[band]) >= 0.05f) {
                    filters5[band].processInterleaved(buffer, frameCount)
                }
            }
        } else {
            for (band in 0 until 10) {
                if (abs(lastGains10[band]) >= 0.05f) {
                    filters10[band].processInterleaved(buffer, frameCount)
                }
            }
        }
    }

    fun reset() {
        filters10.forEach { it.reset() }
        filters5.forEach { it.reset() }
    }
}

/**
 * Master true-peak soft-limiter + strict [-1.0f, 1.0f] hard safety clamp guaranteeing zero
 * digital clipping, zero NaN propagation, and zero bass overflow wrap-around cracks.
 */
class TruePeakSoftLimiter(private val ceiling: Float = 0.95f) {
    private var envelope = 1.0f
    @Volatile
    var lastGainReductionDb: Float = 0f
        private set

    fun processInterleaved(buffer: FloatArray, frameCount: Int, gain: Float) {
        val safeGain = if (gain.isFinite()) gain.coerceIn(0f, 2.0f) else 1.0f
        var maxReduction = 1.0f
        for (i in 0 until frameCount) {
            val idx = i shl 1
            val rawL = buffer[idx]
            val rawR = buffer[idx + 1]
            val l = if (rawL.isFinite()) rawL * safeGain else 0f
            val r = if (rawR.isFinite()) rawR * safeGain else 0f
            val peak = max(abs(l), abs(r))

            val targetGain = if (peak > ceiling && peak > 1e-6f) ceiling / peak else 1.0f
            // Ultra-fast attack on bass transients, smooth release
            envelope = if (targetGain < envelope) {
                envelope * 0.12f + targetGain * 0.88f
            } else {
                envelope * 0.9990f + targetGain * 0.0010f
            }
            if (!envelope.isFinite()) envelope = 1.0f
            if (envelope < maxReduction) maxReduction = envelope

            // Soft hyperbolic saturation guard + strict hard safety clamp [-1.0f, 1.0f]
            buffer[idx] = softClipAndClamp(l * envelope)
            buffer[idx + 1] = softClipAndClamp(r * envelope)
        }
        lastGainReductionDb = if (maxReduction < 0.999f) {
            (20.0 * ln(maxReduction.coerceAtLeast(1e-4f).toDouble()) / ln(10.0)).toFloat()
        } else 0f
    }

    private fun softClipAndClamp(x: Float): Float {
        if (!x.isFinite()) return 0f
        val soft = when {
            x > 0.88f -> 0.88f + 0.10f * tanh(((x - 0.88f) / 0.10f).toDouble()).toFloat()
            x < -0.88f -> -0.88f + 0.10f * tanh(((x + 0.88f) / 0.10f).toDouble()).toFloat()
            else -> x
        }
        return if (soft.isFinite()) soft.coerceIn(-1.0f, 1.0f) else 0f
    }

    companion object {
        /**
         * Safe 32-bit float -> 16-bit PCM Short conversion with strict [-1.0f, 1.0f] hard clamp
         * so bass peaks can NEVER wrap around Short.MAX_VALUE / Short.MIN_VALUE and cause loud cracks.
         */
        fun floatToPcm16Safe(sample: Float): Short {
            if (!sample.isFinite()) return 0
            val clamped = sample.coerceIn(-1.0f, 1.0f)
            return (clamped * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        }
    }
}

/**
 * Full dual-bus 32-bit float DSP engine combining:
 * - 4-Stem real-time DSP separation & Speaker/Soundbar Role Director
 * - 2.2 Linkwitz-Riley Crossover + Cross-Output Phase/Mono Guard
 * - Virtual Surround Mid-Side + Haas delay + lightweight reverb
 * - 1-Tap Mood DSP (Slowed+Reverb, Nightcore, Vinyl/Lo-Fi, 8D Dual Orbit)
 * - Acoustic Space Composer balance/width + Head-Tracking modulation
 * - Independent Speaker vs. Soundbar 10-band EQ + Room Correction
 * - Master True-Peak Soft Limiter on each bus
 */
class DualBusDspProcessor(private val sampleRate: Int = 48000) {
    private val speakerEq = TenBandEqualizer(sampleRate.toDouble())
    private val soundbarEq = TenBandEqualizer(sampleRate.toDouble())
    private val speakerLimiter = TruePeakSoftLimiter()
    private val soundbarLimiter = TruePeakSoftLimiter()
    private val crossover = LinkwitzRileyCrossover(sampleRate.toDouble())

    // Stem separation filters (zero allocation)
    private val bassLp = StereoBiquad().apply { setLowPass(sampleRate.toDouble(), 170.0) }
    private val vocalHp = StereoBiquad().apply { setHighPass(sampleRate.toDouble(), 260.0) }
    private val vocalLp = StereoBiquad().apply { setLowPass(sampleRate.toDouble(), 3900.0) }
    private val lofiLp = StereoBiquad().apply { setLowPass(sampleRate.toDouble(), 4400.0) }
    private val lofiHp = StereoBiquad().apply { setHighPass(sampleRate.toDouble(), 110.0) }

    // Haas & simple comb-reverb delay lines (max 80ms)
    private val haasSize = (sampleRate * 0.09f).toInt()
    private val haasL = FloatArray(haasSize)
    private val haasR = FloatArray(haasSize)
    private var haasIdx = 0

    // Binaural IEM Crossfeed (BS2B-inspired 700 Hz head-shadow low-pass + ~260us interaural delay)
    private val crossfeedLp = StereoBiquad().apply { setLowPass(sampleRate.toDouble(), 700.0, 0.7071) }
    private val xfeedDelayFrames = max(8, (sampleRate * 0.00026f).toInt())
    private val xfeedBufL = FloatArray(xfeedDelayFrames)
    private val xfeedBufR = FloatArray(xfeedDelayFrames)
    private var xfeedIdx = 0

    // Independent real-time dual-grain overlap-add Pitch Shifter (zero allocation)
    private val pitchBufSize = 4096
    private val pitchBufL = FloatArray(pitchBufSize)
    private val pitchBufR = FloatArray(pitchBufSize)
    private var pitchWriteIdx = 0
    private var pitchPhase = 0.0

    // Transient detector for drum stem isolation
    private var fastEnv = 0f
    private var slowEnv = 0f
    private var orbitPhase = 0.0
    private var lofiRng = 0x1234567

    // Scratch arrays reused across calls
    private val lowPair = FloatArray(2)
    private val highPair = FloatArray(2)

    @Volatile var speakerBusRms: Float = 0f
        private set
    @Volatile var soundbarBusRms: Float = 0f
        private set

    val peakLimiterReductionDb: Float
        get() = kotlin.math.min(speakerLimiter.lastGainReductionDb, soundbarLimiter.lastGainReductionDb)

    fun reset() {
        speakerEq.reset()
        soundbarEq.reset()
        bassLp.reset()
        vocalHp.reset()
        vocalLp.reset()
        lofiLp.reset()
        lofiHp.reset()
        crossfeedLp.reset()
        xfeedBufL.fill(0f)
        xfeedBufR.fill(0f)
        xfeedIdx = 0
        pitchBufL.fill(0f)
        pitchBufR.fill(0f)
        pitchWriteIdx = 0
        pitchPhase = 0.0
        haasL.fill(0f)
        haasR.fill(0f)
        haasIdx = 0
        fastEnv = 0f
        slowEnv = 0f
    }

    /**
     * Splits [sourceStereo] into [speakerOut] and [soundbarOut] applying all enabled DSP stages.
     */
    fun processDualBus(
        sourceStereo: FloatArray,
        speakerOut: FloatArray,
        soundbarOut: FloatArray,
        frameCount: Int,
        config: DualAudioConfig,
        replayGainLinear: Float = 1.0f,
        fadeGain: Float = 1.0f
    ) {
        val baseGain = (replayGainLinear * fadeGain).coerceIn(0f, 3.0f)

        // Update filters only when parameters change
        if (config.crossoverEnabled) {
            crossover.setCutoff(config.crossoverHz.toDouble())
        }
        val roomOverlay = if (config.roomCorrectionEnabled) config.roomCorrectionBands else null
        if (config.eqEnabled || config.roomCorrectionEnabled) {
            speakerEq.updateBands(
                bandsDb = if (config.eqEnabled) config.speakerEqBands else List(10) { 0f },
                roomCorrectionDb = roomOverlay,
                mode = config.eqMode
            )
            soundbarEq.updateBands(
                bandsDb = if (config.eqEnabled) config.soundbarEqBands else List(10) { 0f },
                roomCorrectionDb = roomOverlay,
                mode = config.eqMode
            )
        }

        // Compute Acoustic Space balance & width
        var spaceSpeakerGain = 1.0f
        var spaceSoundbarGain = 1.0f
        var stereoWidth = 1.0f + config.binauralWidening * 0.45f
        if (config.acousticSpace.enabled) {
            val sp = config.acousticSpace
            val dTab = sqrt((sp.tabletX - sp.listenerX).let { it * it } + (sp.tabletY - sp.listenerY).let { it * it })
            val dBar = sqrt((sp.soundbarX - sp.listenerX).let { it * it } + (sp.soundbarY - sp.listenerY).let { it * it })
            spaceSpeakerGain = (0.45f / dTab.coerceAtLeast(0.18f)).coerceIn(0.4f, 1.35f)
            spaceSoundbarGain = (0.45f / dBar.coerceAtLeast(0.18f)).coerceIn(0.4f, 1.35f)
            stereoWidth *= sp.stereoWidth
        }

        // Apply walk-away crossfade from Camera Head-Tracking (if active)
        val walkBias = config.walkAwaySoundbarBias.coerceIn(0f, 1f)
        spaceSpeakerGain *= (1f - walkBias * 0.65f)
        spaceSoundbarGain *= (1f + walkBias * 0.30f)

        val headPan = config.headPanBias.coerceIn(-0.6f, 0.6f)
        val panLeft = (1f - headPan * 0.5f).coerceIn(0.4f, 1.4f)
        val panRight = (1f + headPan * 0.5f).coerceIn(0.4f, 1.4f)

        val haasFrames = ((config.haasDelayMs * sampleRate) / 1000f).toInt().coerceIn(64, haasSize - 1)
        val reverbTap = (haasSize * 0.72f).toInt()
        val stems = config.stemRouting
        val mood = config.moodDspMode
        val orbitInc = (2.0 * PI * 0.14) / sampleRate.toDouble()
        val pitchActive = abs(config.pitchSemitones) > 0.05f
        val pitchRatio = if (pitchActive) 2.0.pow(config.pitchSemitones.coerceIn(-6f, 6f) / 12.0) else 1.0
        val pitchWindow = 1024.0

        for (i in 0 until frameCount) {
            val idx = i shl 1
            var inL = sourceStereo[idx] * baseGain * panLeft
            var inR = sourceStereo[idx + 1] * baseGain * panRight

            // 0. Independent Pitch Shifting (dual-grain Hann-windowed overlap-add)
            if (pitchActive) {
                pitchBufL[pitchWriteIdx] = inL
                pitchBufR[pitchWriteIdx] = inR

                val delayA = pitchPhase * pitchWindow
                val delayB = ((pitchPhase + 0.5) % 1.0) * pitchWindow
                val winA = (0.5 - 0.5 * cos(2.0 * PI * pitchPhase)).toFloat()
                val winB = (0.5 - 0.5 * cos(2.0 * PI * ((pitchPhase + 0.5) % 1.0))).toFloat()

                val rA = (pitchWriteIdx - delayA + pitchBufSize) % pitchBufSize
                val rB = (pitchWriteIdx - delayB + pitchBufSize) % pitchBufSize
                val iA = rA.toInt()
                val fA = (rA - iA).toFloat()
                val iA2 = (iA + 1) % pitchBufSize
                val iB = rB.toInt()
                val fB = (rB - iB).toFloat()
                val iB2 = (iB + 1) % pitchBufSize

                val sLA = pitchBufL[iA] * (1f - fA) + pitchBufL[iA2] * fA
                val sRA = pitchBufR[iA] * (1f - fA) + pitchBufR[iA2] * fA
                val sLB = pitchBufL[iB] * (1f - fB) + pitchBufL[iB2] * fB
                val sRB = pitchBufR[iB] * (1f - fB) + pitchBufR[iB2] * fB

                inL = sLA * winA + sLB * winB
                inR = sRA * winA + sRB * winB

                pitchWriteIdx = (pitchWriteIdx + 1) % pitchBufSize
                pitchPhase = (pitchPhase + (1.0 - pitchRatio) / pitchWindow) % 1.0
                if (pitchPhase < 0.0) pitchPhase += 1.0
            }

            // 1. Optional Stereo / Binaural Width
            if (abs(stereoWidth - 1.0f) > 0.02f) {
                val mid = (inL + inR) * 0.5f
                val side = (inL - inR) * 0.5f * stereoWidth
                inL = mid + side
                inR = mid - side
            }

            // 1b. Binaural IEM Crossfeed (reduces headphone ear fatigue with natural acoustic crosstalk)
            if (config.binauralCrossfeedEnabled) {
                val lpL = crossfeedLp.processLeft(inL)
                val lpR = crossfeedLp.processRight(inR)
                val delayedCrossL = xfeedBufL[xfeedIdx]
                val delayedCrossR = xfeedBufR[xfeedIdx]
                xfeedBufL[xfeedIdx] = lpL
                xfeedBufR[xfeedIdx] = lpR
                xfeedIdx = (xfeedIdx + 1) % xfeedDelayFrames
                val outL = inL * 0.84f + delayedCrossR * 0.24f
                val outR = inR * 0.84f + delayedCrossL * 0.24f
                inL = outL
                inR = outR
            }

            // 2. Mood DSP (Vinyl / Lo-Fi)
            if (mood == MoodDspMode.VINYL_LOFI) {
                inL = lofiLp.processLeft(lofiHp.processLeft(inL))
                inR = lofiLp.processRight(lofiHp.processRight(inR))
                // Subtle warm vinyl crackle
                lofiRng = lofiRng * 1664525 + 1013904223
                val rVal = ((lofiRng ushr 8) and 0xFFFF) / 65535f
                if (rVal > 0.9994f) {
                    val pop = (rVal - 0.9994f) * 80f
                    inL += pop
                    inR -= pop * 0.6f
                }
            }

            var spkL = inL
            var spkR = inR
            var barL = inL
            var barR = inR

            // 3. Real-Time DSP 4-Stem Splitter & Role Director (when opt-in enabled)
            if (stems.enabled || stems.karaokeMode) {
                val mid = (inL + inR) * 0.5f
                val side = (inL - inR) * 0.5f
                val bassL = bassLp.processLeft(inL)
                val bassR = bassLp.processRight(inR)

                val vocMid = vocalLp.processLeft(vocalHp.processLeft(mid))
                val energy = abs(inL) + abs(inR)
                fastEnv = fastEnv * 0.85f + energy * 0.15f
                slowEnv = slowEnv * 0.995f + energy * 0.005f
                val transient = ((fastEnv - slowEnv) * 2.2f).coerceIn(0f, 1f)

                val drumL = (inL - vocMid * 0.5f) * transient
                val drumR = (inR - vocMid * 0.5f) * transient
                val melL = side + (inL - bassL - vocMid) * 0.65f
                val melR = -side + (inR - bassR - vocMid) * 0.65f

                val vocSpk = if (stems.karaokeMode) 0f else stems.vocalsToSpeaker
                val vocBar = if (stems.karaokeMode) 0f else stems.vocalsToSoundbar

                spkL = vocMid * vocSpk + drumL * stems.drumsToSpeaker + bassL * stems.bassToSpeaker + melL * stems.melodyToSpeaker
                spkR = vocMid * vocSpk + drumR * stems.drumsToSpeaker + bassR * stems.bassToSpeaker + melR * stems.melodyToSpeaker
                barL = vocMid * vocBar + drumL * stems.drumsToSoundbar + bassL * stems.bassToSoundbar + melL * stems.melodyToSoundbar
                barR = vocMid * vocBar + drumR * stems.drumsToSoundbar + bassR * stems.bassToSoundbar + melR * stems.melodyToSoundbar
            }

            // 4. 2.2 Linkwitz-Riley Crossover (Highs/Vocals -> Tablet, Sub-bass -> Soundbar)
            if (config.crossoverEnabled) {
                crossover.splitFrame(spkL, spkR, lowPair, highPair)
                spkL = highPair[0]
                spkR = highPair[1]
                barL = lowPair[0] + barL * 0.25f
                barR = lowPair[1] + barR * 0.25f
                if (config.phaseMonoGuard) {
                    val monoSub = (lowPair[0] + lowPair[1]) * 0.5f
                    barL = monoSub + (barL - lowPair[0])
                    barR = monoSub + (barR - lowPair[1])
                }
            }

            // 5. Virtual Surround Mid-Side + Haas Ambience / Slowed Reverb
            val needHaas = config.virtualSurroundEnabled || mood == MoodDspMode.SLOWED_REVERB
            if (needHaas) {
                val readHaas = (haasIdx - haasFrames + haasSize) % haasSize
                val readRev = (haasIdx - reverbTap + haasSize) % haasSize
                val delayedL = haasL[readHaas]
                val delayedR = haasR[readHaas]
                val revL = haasL[readRev]
                val revR = haasR[readRev]

                if (config.virtualSurroundEnabled) {
                    val frontMid = (spkL + spkR) * 0.55f
                    val ambSide = (barL - barR) * 0.5f
                    spkL = frontMid * 0.85f + spkL * 0.25f
                    spkR = frontMid * 0.85f + spkR * 0.25f
                    barL = delayedL * 0.7f + ambSide * 0.6f + revR * 0.22f
                    barR = delayedR * 0.7f - ambSide * 0.6f + revL * 0.22f
                } else {
                    // Slowed + Reverb lush tail
                    spkL += revR * 0.26f
                    spkR += revL * 0.26f
                    barL += revR * 0.30f
                    barR += revL * 0.30f
                }
                haasL[haasIdx] = inL + revL * 0.32f
                haasR[haasIdx] = inR + revR * 0.32f
                haasIdx = (haasIdx + 1) % haasSize
            }

            // 6. 8D Dual Orbit (smooth panning across Tablet <-> Soundbar & L <-> R)
            if (mood == MoodDspMode.ORBIT_8D) {
                orbitPhase += orbitInc
                val lr = sin(orbitPhase).toFloat()
                val fb = cos(orbitPhase).toFloat()
                val lGain = 0.65f - 0.35f * lr
                val rGain = 0.65f + 0.35f * lr
                val spkOrbit = 0.70f + 0.30f * fb
                val barOrbit = 0.70f - 0.30f * fb
                spkL *= lGain * spkOrbit
                spkR *= rGain * spkOrbit
                barL *= lGain * barOrbit
                barR *= rGain * barOrbit
            }

            speakerOut[idx] = spkL * spaceSpeakerGain
            speakerOut[idx + 1] = spkR * spaceSpeakerGain
            soundbarOut[idx] = barL * spaceSoundbarGain
            soundbarOut[idx + 1] = barR * spaceSoundbarGain
        }

        // 7. Independent Per-Bus EQ + Room Correction
        if (config.eqEnabled || config.roomCorrectionEnabled) {
            speakerEq.processInterleaved(speakerOut, frameCount)
            soundbarEq.processInterleaved(soundbarOut, frameCount)
        }

        // 8. Independent Volume (0..150%) + Mute + Master True-Peak Soft-Limiter
        val spkGain = if (config.speakerMuted || !config.speakerRouteEnabled) 0f else config.speakerVolume.coerceIn(0f, 1.5f)
        val barGain = if (config.soundbarMuted || !config.externalRouteEnabled) 0f else config.soundbarVolume.coerceIn(0f, 1.5f)
        speakerLimiter.processInterleaved(speakerOut, frameCount, spkGain)
        soundbarLimiter.processInterleaved(soundbarOut, frameCount, barGain)

        // 9. Track separate per-bus live VU RMS levels for Dual-Beam Phase Indicator & Desk Mode VU
        var spkSum = 0f
        var barSum = 0f
        val step = max(1, frameCount / 32)
        var n = 0
        var f = 0
        while (f < frameCount) {
            val idx = f shl 1
            spkSum += abs(speakerOut[idx]) + abs(speakerOut[idx + 1])
            barSum += abs(soundbarOut[idx]) + abs(soundbarOut[idx + 1])
            n += 2
            f += step
        }
        val denom = max(1, n).toFloat()
        speakerBusRms = speakerBusRms * 0.55f + (spkSum / denom).coerceIn(0f, 1f) * 0.45f
        soundbarBusRms = soundbarBusRms * 0.55f + (barSum / denom).coerceIn(0f, 1f) * 0.45f
    }
}
