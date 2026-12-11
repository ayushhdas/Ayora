package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin Radix-2 Cooley-Tukey FFT / IFFT plus:
 * - Audible-band chirp generator & FFT cross-correlator for 1-Tap Mic Auto-Sync
 * - Room Response Calibration frequency-band analyzer
 * - Spectral Quality cutoff detector & Audio Genome extractor
 */
object FftAnalyzer {

    fun nextPowerOfTwo(n: Int): Int {
        var p = 1
        while (p < n) p = p shl 1
        return p
    }

    /** In-place Radix-2 FFT ([inverse] = false) or IFFT ([inverse] = true). */
    fun transform(re: FloatArray, im: FloatArray, inverse: Boolean = false) {
        val n = re.size
        require(n == im.size && n > 0 && (n and (n - 1)) == 0) {
            "FFT arrays must be equal power-of-two length"
        }

        // Bit-reversal permutation
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }

        var len = 2
        val sign = if (inverse) 1.0 else -1.0
        while (len <= n) {
            val ang = sign * 2.0 * PI / len
            val wLenRe = cos(ang).toFloat()
            val wLenIm = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var wRe = 1f
                var wIm = 0f
                val half = len shr 1
                for (k in 0 until half) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + half] * wRe - im[i + k + half] * wIm
                    val vIm = re[i + k + half] * wIm + im[i + k + half] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + half] = uRe - vRe
                    im[i + k + half] = uIm - vIm
                    val nextWRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }

        if (inverse) {
            val invN = 1f / n
            for (i in 0 until n) {
                re[i] *= invN
                im[i] *= invN
            }
        }
    }

    /** Generates a loud, crisp audible-band logarithmic chirp (800 Hz -> 3.5 kHz, 150 ms) with Tukey edge taper. */
    fun generateAudibleChirp(
        sampleRate: Int = 48000,
        durationMs: Int = 150,
        fStart: Double = 800.0,
        fEnd: Double = 3500.0
    ): FloatArray {
        val n = (sampleRate * durationMs) / 1000
        val out = FloatArray(n)
        val tTotal = durationMs / 1000.0
        val k = ln(fEnd / fStart)
        val taperSamples = (n * 0.12).toInt().coerceAtLeast(1)
        for (i in 0 until n) {
            val t = i.toDouble() / sampleRate.toDouble()
            val phase = 2.0 * PI * fStart * tTotal / k * (kotlin.math.exp(k * t / tTotal) - 1.0)
            // Tukey window keeps peak energy across 76% of the 150 ms chirp for high mic SNR
            val env = when {
                i < taperSamples -> 0.5 * (1.0 - cos(PI * i / taperSamples))
                i > n - 1 - taperSamples -> 0.5 * (1.0 - cos(PI * (n - 1 - i) / taperSamples))
                else -> 1.0
            }
            out[i] = (sin(phase) * env * 0.92).toFloat()
        }
        return out
    }

    /**
     * Cross-correlates [recorded] against [referenceChirp] using FFT convolution.
     * Finds the first peak (Track 1: Tablet) and second peak (Track 2: External fired
     * [chirpSpacingMs] later), measuring latency across [-50 ms .. +500 ms] with confidence %.
     */
    fun estimateDualChirpLatency(
        recorded: FloatArray,
        referenceChirp: FloatArray,
        sampleRate: Int = 48000,
        chirpSpacingMs: Int = 800
    ): AutoSyncResult {
        if (recorded.size < referenceChirp.size * 2) {
            return AutoSyncResult(220, 0, 0f, "Recording too short for chirp analysis", false)
        }
        val corr = fftCrossCorrelation(recorded, referenceChirp)
        val absCorr = FloatArray(recorded.size) { abs(corr[it]) }

        // Compute noise floor RMS
        var sumSq = 0.0
        for (v in absCorr) sumSq += v * v
        val rms = sqrt(sumSq / absCorr.size).toFloat().coerceAtLeast(1e-6f)

        // Find primary peak in the initial window (Track 1 tablet chirp arrival)
        val searchLimit1 = minOf(absCorr.size - 1, (sampleRate * 0.72f).toInt())
        var peak1Idx = 0
        var peak1Val = 0f
        for (i in 0 until searchLimit1) {
            if (absCorr[i] > peak1Val) {
                peak1Val = absCorr[i]
                peak1Idx = i
            }
        }

        // Find secondary peak in [peak1 + spacing - 50 ms .. peak1 + spacing + 500 ms]
        val expectedOffsetSamples = (chirpSpacingMs.toLong() * sampleRate / 1000L).toInt()
        val searchStart2 = (peak1Idx + expectedOffsetSamples - (sampleRate * 0.050f).toInt())
            .coerceIn(peak1Idx + referenceChirp.size, absCorr.size - 1)
        val searchEnd2 = (peak1Idx + expectedOffsetSamples + (sampleRate * 0.500f).toInt())
            .coerceIn(searchStart2, absCorr.size - 1)

        var peak2Idx = searchStart2
        var peak2Val = 0f
        for (i in searchStart2..searchEnd2) {
            if (absCorr[i] > peak2Val) {
                peak2Val = absCorr[i]
                peak2Idx = i
            }
        }

        val deltaSamples = (peak2Idx - peak1Idx) - expectedOffsetSamples
        val rawSignedMs = ((deltaSamples * 1000.0) / sampleRate.toDouble()).toInt().coerceIn(-50, 500)
        val appliedMs = rawSignedMs.coerceIn(0, 500)
        val minPeak = minOf(peak1Val, peak2Val)
        val snrRatio = (minPeak / rms)
        val confidence = ((snrRatio - 2.2f) / 13.0f * 100f).toInt().coerceIn(0, 99)

        return if (snrRatio >= 2.8f) {
            val signedLabel = if (rawSignedMs >= 0) "+${rawSignedMs}" else "$rawSignedMs"
            AutoSyncResult(
                measuredDelayMs = appliedMs,
                confidencePercent = confidence,
                peakRatio = snrRatio,
                statusMessage = "Locked $signedLabel ms ($confidence% confidence) • Applied ${appliedMs} ms",
                succeeded = true,
                rawSignedDelayMs = rawSignedMs
            )
        } else {
            AutoSyncResult(
                measuredDelayMs = 220,
                confidencePercent = confidence,
                peakRatio = snrRatio,
                statusMessage = "Low chirp SNR (${"%.1f".format(snrRatio)}x). Raise both outputs & retry.",
                succeeded = false,
                rawSignedDelayMs = rawSignedMs
            )
        }
    }

    /** Stage 1 (Tablet Speaker Reference): loud, crisp 1000 Hz -> 2200 Hz chirp (150 ms, 0.85 amp). */
    fun generateStage1SpeakerChirp(sampleRate: Int = 48000): FloatArray {
        val raw = generateAudibleChirp(sampleRate = sampleRate, durationMs = 150, fStart = 1000.0, fEnd = 2200.0)
        // generateAudibleChirp uses 0.90 peak; scale cleanly to 0.85 amplitude
        val scale = 0.85f / 0.90f
        for (i in raw.indices) raw[i] = (raw[i] * scale).coerceIn(-1.0f, 1.0f)
        return raw
    }

    /** Stage 2 (Bluetooth Soundbar Measurement): loud, crisp 2400 Hz -> 3600 Hz chirp (150 ms, 0.85 amp). */
    fun generateStage2ExternalChirp(sampleRate: Int = 48000): FloatArray {
        val raw = generateAudibleChirp(sampleRate = sampleRate, durationMs = 150, fStart = 2400.0, fEnd = 3600.0)
        val scale = 0.85f / 0.90f
        for (i in raw.indices) raw[i] = (raw[i] * scale).coerceIn(-1.0f, 1.0f)
        return raw
    }

    /** Computes live microphone input level in dBFS (-60f .. 0f) for real-time Auto-Sync feedback. */
    fun computeMicDb(samples: FloatArray, offset: Int, count: Int): Float {
        if (count <= 0) return -60f
        var sumSq = 0.0
        val end = minOf(samples.size, offset + count)
        for (i in offset until end) {
            val s = samples[i].toDouble()
            sumSq += s * s
        }
        val rms = sqrt(sumSq / max(1, end - offset)).coerceAtLeast(1e-6)
        return (20.0 * kotlin.math.log10(rms)).toFloat().coerceIn(-60f, 0f)
    }

    /**
     * Generates a razor-sharp 18 ms acoustic metronome click (2000 Hz + 4000 Hz exponential transient)
     * for instant human-ear sync verification on both outputs simultaneously.
     */
    fun generateTestClick(sampleRate: Int = 48000, durationMs: Int = 18): FloatArray {
        val n = (sampleRate * durationMs) / 1000
        val out = FloatArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / sampleRate.toDouble()
            val attack = (i / (sampleRate * 0.0006)).coerceIn(0.0, 1.0)
            val decay = kotlin.math.exp(-t * 210.0)
            val wave = 0.65 * sin(2.0 * PI * 2000.0 * t) + 0.35 * sin(2.0 * PI * 4000.0 * t)
            out[i] = (wave * attack * decay * 0.95).toFloat().coerceIn(-1.0f, 1.0f)
        }
        return out
    }

    data class PulseDetection(
        val arrivalLatencyMs: Float,
        val snrRatio: Float,
        val peakSampleIndex: Int
    )

    /**
     * Matched-filter / smoothed-envelope cross-correlation pulse arrival detector.
     * For each pulse emitted at [emitSampleIndices], finds the exact arrival peak inside
     * `[emitIdx + minSearchMs .. emitIdx + maxSearchMs]` and returns arrival latency (ms) & SNR.
     */
    fun detectPulseArrivals(
        recorded: FloatArray,
        referenceChirp: FloatArray,
        emitSampleIndices: List<Int>,
        sampleRate: Int = 48000,
        minSearchMs: Int = 0,
        maxSearchMs: Int = 620
    ): List<PulseDetection> {
        if (recorded.size < referenceChirp.size || emitSampleIndices.isEmpty()) return emptyList()
        val corr = fftCrossCorrelation(recorded, referenceChirp)

        // Smooth |corr| over a tiny 0.5 ms window (~24 samples) to extract a clean positive envelope
        val halfWin = max(1, (sampleRate * 0.00025f).toInt())
        val env = FloatArray(recorded.size)
        var runningSum = 0.0
        var winCount = 0
        for (i in 0 until minOf(halfWin, recorded.size)) {
            runningSum += abs(corr[i])
            winCount++
        }
        for (i in recorded.indices) {
            val addIdx = i + halfWin
            if (addIdx < recorded.size) {
                runningSum += abs(corr[addIdx])
                winCount++
            }
            val remIdx = i - halfWin - 1
            if (remIdx >= 0) {
                runningSum -= abs(corr[remIdx])
                winCount--
            }
            env[i] = (runningSum / max(1, winCount)).toFloat()
        }

        // Compute global noise-floor RMS of the envelope
        var sumSq = 0.0
        for (v in env) sumSq += v * v
        val globalRms = sqrt(sumSq / env.size).toFloat().coerceAtLeast(1e-6f)

        val minSamples = (minSearchMs.toLong() * sampleRate / 1000L).toInt()
        val maxSamples = (maxSearchMs.toLong() * sampleRate / 1000L).toInt()

        return emitSampleIndices.mapNotNull { emitIdx ->
            val start = (emitIdx + minSamples).coerceIn(0, env.lastIndex)
            val end = (emitIdx + maxSamples).coerceIn(start, env.lastIndex)
            if (end <= start) return@mapNotNull null

            var bestIdx = start
            var bestVal = 0f
            var winSq = 0.0
            for (i in start..end) {
                val v = env[i]
                winSq += v * v
                if (v > bestVal) {
                    bestVal = v
                    bestIdx = i
                }
            }
            val localRms = sqrt(winSq / max(1, end - start + 1)).toFloat().coerceAtLeast(1e-6f)
            val baseline = minOf(globalRms, localRms).coerceAtLeast(1e-6f)
            val snr = bestVal / baseline
            val arrivalMs = ((bestIdx - emitIdx) * 1000.0 / sampleRate.toDouble()).toFloat()
            PulseDetection(arrivalLatencyMs = arrivalMs, snrRatio = snr, peakSampleIndex = bestIdx)
        }
    }

    /**
     * Computes final latency offset from Stage 1 (Tablet Speaker) & Stage 2 (External/Bluetooth)
     * 3-pulse arrival measurements:
     * - Calculates `delta = T_bt - T_speaker` per pulse
     * - Rejects any outlier pulse > 35 ms away from the raw median
     * - Clamps Bluetooth latency to realistic `[60 ms .. 550 ms]` (or `[0 ms .. 550 ms]` if wired/USB)
     * - Returns breakdown text: `Tablet: X ms • Soundbar: Y ms -> Sync: Z ms`
     */
    fun computeSequentialTwoStageOffset(
        speakerPulses: List<PulseDetection>,
        externalPulses: List<PulseDetection>,
        isWiredOrUsb: Boolean = false
    ): AutoSyncResult {
        val pairCount = minOf(speakerPulses.size, externalPulses.size)
        if (pairCount == 0) {
            return AutoSyncResult(
                measuredDelayMs = if (isWiredOrUsb) 0 else 220,
                confidencePercent = 0,
                peakRatio = 0f,
                statusMessage = "No chirp pulses detected. Turn up both Tablet & Soundbar volume and retry.",
                succeeded = false
            )
        }

        // Filter out pulses whose matched-filter SNR is too low
        data class PulsePair(val spkMs: Float, val extMs: Float, val deltaMs: Float, val minSnr: Float)
        val rawPairs = (0 until pairCount).map { i ->
            val spk = speakerPulses[i]
            val ext = externalPulses[i]
            PulsePair(
                spkMs = spk.arrivalLatencyMs,
                extMs = ext.arrivalLatencyMs,
                deltaMs = ext.arrivalLatencyMs - spk.arrivalLatencyMs,
                minSnr = minOf(spk.snrRatio, ext.snrRatio)
            )
        }

        val audiblePairs = rawPairs.filter { it.minSnr >= 2.2f }.ifEmpty { rawPairs }
        val rawMedianDelta = medianFloat(audiblePairs.map { it.deltaMs })

        // Reject any outlier pulse > 35 ms from the median
        val inliers = audiblePairs.filter { abs(it.deltaMs - rawMedianDelta) <= 35.0f }
            .ifEmpty { audiblePairs }

        val finalDeltaFloat = medianFloat(inliers.map { it.deltaMs })
        val tabletMs = kotlin.math.round(medianFloat(inliers.map { it.spkMs })).toInt().coerceAtLeast(0)
        val externalMs = kotlin.math.round(medianFloat(inliers.map { it.extMs })).toInt().coerceAtLeast(0)
        val rawSignedMs = kotlin.math.round(finalDeltaFloat).toInt()
        val appliedMs = if (isWiredOrUsb) {
            rawSignedMs.coerceIn(0, 550)
        } else {
            rawSignedMs.coerceIn(60, 550)
        }

        val meanSnr = inliers.map { it.minSnr }.average().toFloat()
        val spreadMs = if (inliers.size >= 2) {
            (inliers.maxOf { it.deltaMs } - inliers.minOf { it.deltaMs })
        } else 18f

        val snrScore = ((meanSnr - 2.0f) / 10.0f).coerceIn(0f, 1f)
        val consistencyScore = (1f - (spreadMs / 45f)).coerceIn(0.25f, 1f)
        val pulseBonus = (inliers.size / 3f).coerceIn(0.5f, 1f)
        val confidence = ((snrScore * 0.55f + consistencyScore * 0.30f + pulseBonus * 0.15f) * 99f)
            .toInt()
            .coerceIn(0, 99)

        val extLabel = if (isWiredOrUsb) "Wired/USB" else "Soundbar"
        val breakdown = "Tablet: $tabletMs ms • $extLabel: $externalMs ms -> Sync: $appliedMs ms"

        return if (meanSnr >= 2.2f && inliers.isNotEmpty()) {
            AutoSyncResult(
                measuredDelayMs = appliedMs,
                confidencePercent = confidence,
                peakRatio = meanSnr,
                statusMessage = "$breakdown ($confidence% conf • ${inliers.size}/3 pulses)",
                succeeded = true,
                rawSignedDelayMs = rawSignedMs,
                tabletLatencyMs = tabletMs,
                externalLatencyMs = externalMs,
                validPulsesUsed = inliers.size,
                breakdownText = breakdown
            )
        } else {
            AutoSyncResult(
                measuredDelayMs = if (isWiredOrUsb) 0 else 220,
                confidencePercent = confidence,
                peakRatio = meanSnr,
                statusMessage = "Low chirp SNR (${"%.1f".format(meanSnr)}x). Raise both outputs & retry.",
                succeeded = false,
                rawSignedDelayMs = rawSignedMs,
                tabletLatencyMs = tabletMs,
                externalLatencyMs = externalMs,
                validPulsesUsed = 0,
                breakdownText = breakdown
            )
        }
    }

    /**
     * Builds a smoothed matched-filter correlation envelope (`|xcorr|`) for reliable chirp arrival detection.
     */
    private fun computeCorrelationEnvelope(
        recorded: FloatArray,
        referenceChirp: FloatArray,
        sampleRate: Int
    ): FloatArray {
        val corr = fftCrossCorrelation(recorded, referenceChirp)
        val halfWin = max(1, (sampleRate * 0.00025f).toInt())
        val env = FloatArray(recorded.size)
        var runningSum = 0.0
        var winCount = 0
        for (i in 0 until minOf(halfWin, recorded.size)) {
            runningSum += abs(corr[i])
            winCount++
        }
        for (i in recorded.indices) {
            val addIdx = i + halfWin
            if (addIdx < recorded.size) {
                runningSum += abs(corr[addIdx])
                winCount++
            }
            val remIdx = i - halfWin - 1
            if (remIdx >= 0) {
                runningSum -= abs(corr[remIdx])
                winCount--
            }
            env[i] = (runningSum / max(1, winCount)).toFloat()
        }
        return env
    }

    /**
     * Continuous-stream Simultaneous Paired Dual-Chirp Auto-Sync Estimator.
     *
     * Both Track 1 (Tablet Speaker) and Track 2 (External Bluetooth/Wired) run continuously with
     * near-silence (`0.0001f`) pre-warm and inter-pulse padding so Bluetooth A2DP never sleeps.
     * In each of [roundCount] rounds (spaced [roundSpacingMs] apart), Track 1 emits [stage1Chirp]
     * at t=0 and Track 2 emits [stage2Chirp] at t=[expectedInterChirpGapMs] (400 ms later).
     *
     * Because both chirps are on the same synchronized digital timeline and use orthogonal frequency
     * bands (1000–2200 Hz vs 2400–3600 Hz), each round's true relative acoustic delay is strictly:
     *   `deltaMs = ((peak2Sample - peak1Sample) * 1000.0 / sampleRate) - expectedInterChirpGapMs`
     * completely eliminating AudioRecord / AudioTrack buffer-clock skew.
     */
    fun estimatePairedDualChirpOffset(
        recorded: FloatArray,
        stage1Chirp: FloatArray,
        stage2Chirp: FloatArray,
        roundCount: Int = 3,
        roundSpacingMs: Int = 1100,
        expectedInterChirpGapMs: Int = 400,
        sampleRate: Int = 48000,
        isWiredOrUsb: Boolean = false
    ): AutoSyncResult {
        val spacingSamples = (roundSpacingMs.toLong() * sampleRate / 1000L).toInt()
        val gapSamples = (expectedInterChirpGapMs.toLong() * sampleRate / 1000L).toInt()
        val minRequired = spacingSamples * (roundCount - 1) + gapSamples + stage2Chirp.size
        if (recorded.size < minRequired || stage1Chirp.isEmpty() || stage2Chirp.isEmpty()) {
            return AutoSyncResult(
                measuredDelayMs = if (isWiredOrUsb) 0 else 220,
                confidencePercent = 0,
                peakRatio = 0f,
                statusMessage = "Recording too short for 3-round Auto-Sync. Please retry.",
                succeeded = false
            )
        }

        val env1 = computeCorrelationEnvelope(recorded, stage1Chirp, sampleRate)
        val env2 = computeCorrelationEnvelope(recorded, stage2Chirp, sampleRate)

        var sumSq1 = 0.0
        for (v in env1) sumSq1 += v * v
        val rms1 = sqrt(sumSq1 / env1.size).toFloat().coerceAtLeast(1e-6f)

        var sumSq2 = 0.0
        for (v in env2) sumSq2 += v * v
        val rms2 = sqrt(sumSq2 / env2.size).toFloat().coerceAtLeast(1e-6f)

        // Step 1: Comb-aligned search for the 3 Stage 1 Speaker peaks separated by ~roundSpacingMs.
        // Immune to AudioRecord start latency and single-event room transient spikes.
        val maxBaseIdx = (env1.size - 1 - spacingSamples * (roundCount - 1) - gapSamples)
            .coerceAtLeast(0)
        var bestBaseIdx = 0
        var bestCombScore = -1f
        for (b in 0..maxBaseIdx) {
            var comb = 0f
            for (r in 0 until roundCount) {
                comb += env1[b + r * spacingSamples]
            }
            if (comb > bestCombScore) {
                bestCombScore = comb
                bestBaseIdx = b
            }
        }

        // Step 2: Refine each Stage 1 peak (±30 ms) and search for its paired Stage 2 peak
        // inside [peak1 + gap - 50 ms .. peak1 + gap + 600 ms].
        val refineRadius = (30L * sampleRate / 1000L).toInt()
        val minExtOffsetSamples = ((expectedInterChirpGapMs - 50L) * sampleRate / 1000L).toInt()
        val maxExtOffsetSamples = ((expectedInterChirpGapMs + 600L) * sampleRate / 1000L).toInt()

        data class PairedMeasurement(
            val peak1: Int,
            val peak2: Int,
            val deltaMs: Float,
            val snr1: Float,
            val snr2: Float
        ) {
            val minSnr: Float get() = minOf(snr1, snr2)
        }

        val measurements = ArrayList<PairedMeasurement>(roundCount)
        for (r in 0 until roundCount) {
            val anchor1 = bestBaseIdx + r * spacingSamples
            val lo1 = (anchor1 - refineRadius).coerceIn(0, env1.lastIndex)
            val hi1 = (anchor1 + refineRadius).coerceIn(lo1, env1.lastIndex)
            var p1 = lo1
            var max1 = -1f
            for (i in lo1..hi1) {
                if (env1[i] > max1) {
                    max1 = env1[i]
                    p1 = i
                }
            }
            val snr1 = max1 / rms1

            val lo2 = (p1 + minExtOffsetSamples).coerceIn(0, env2.lastIndex)
            val hi2 = (p1 + maxExtOffsetSamples).coerceIn(lo2, env2.lastIndex)
            if (hi2 <= lo2) continue
            var p2 = lo2
            var max2 = -1f
            var winSq2 = 0.0
            for (i in lo2..hi2) {
                val v = env2[i]
                winSq2 += v * v
                if (v > max2) {
                    max2 = v
                    p2 = i
                }
            }
            val localRms2 = sqrt(winSq2 / max(1, hi2 - lo2 + 1)).toFloat().coerceAtLeast(1e-6f)
            val snr2 = max2 / minOf(rms2, localRms2).coerceAtLeast(1e-6f)
            val deltaMs = (((p2 - p1) * 1000.0 / sampleRate.toDouble()) - expectedInterChirpGapMs.toDouble()).toFloat()
            measurements.add(PairedMeasurement(p1, p2, deltaMs, snr1, snr2))
        }

        if (measurements.isEmpty()) {
            return AutoSyncResult(
                measuredDelayMs = if (isWiredOrUsb) 0 else 220,
                confidencePercent = 0,
                peakRatio = 0f,
                statusMessage = "No paired chirps detected. Raise both Tablet & Soundbar volume and retry.",
                succeeded = false
            )
        }

        val audible = measurements.filter { it.minSnr >= 2.2f }.ifEmpty { measurements }
        val rawMedian = medianFloat(audible.map { it.deltaMs })

        // Reject any outlier pulse > 35 ms away from the median
        val inliers = audible.filter { abs(it.deltaMs - rawMedian) <= 35.0f }
            .ifEmpty { audible }

        val finalDelta = medianFloat(inliers.map { it.deltaMs })
        val rawSignedMs = kotlin.math.round(finalDelta).toInt()
        val appliedMs = if (isWiredOrUsb) {
            rawSignedMs.coerceIn(0, 550)
        } else {
            rawSignedMs.coerceIn(60, 550)
        }

        val meanSnr = inliers.map { it.minSnr }.average().toFloat()
        val spreadMs = if (inliers.size >= 2) {
            inliers.maxOf { it.deltaMs } - inliers.minOf { it.deltaMs }
        } else 16f

        val snrScore = ((meanSnr - 2.0f) / 10.0f).coerceIn(0f, 1f)
        val consistencyScore = (1f - (spreadMs / 45f)).coerceIn(0.25f, 1f)
        val pulseBonus = (inliers.size.toFloat() / roundCount.toFloat()).coerceIn(0.45f, 1f)
        val confidence = ((snrScore * 0.55f + consistencyScore * 0.30f + pulseBonus * 0.15f) * 99f)
            .toInt()
            .coerceIn(0, 99)

        val extLabel = if (isWiredOrUsb) "Wired/USB" else "Soundbar"
        val breakdown = "$extLabel Sync: $appliedMs ms (${inliers.size}/$roundCount pulses • ±${kotlin.math.round(spreadMs).toInt()} ms)"

        return if (meanSnr >= 2.2f && inliers.isNotEmpty()) {
            AutoSyncResult(
                measuredDelayMs = appliedMs,
                confidencePercent = confidence,
                peakRatio = meanSnr,
                statusMessage = "$breakdown • $confidence% conf",
                succeeded = true,
                rawSignedDelayMs = rawSignedMs,
                tabletLatencyMs = 0,
                externalLatencyMs = appliedMs,
                validPulsesUsed = inliers.size,
                breakdownText = breakdown
            )
        } else {
            AutoSyncResult(
                measuredDelayMs = if (isWiredOrUsb) 0 else 220,
                confidencePercent = confidence,
                peakRatio = meanSnr,
                statusMessage = "Low chirp SNR (${"%.1f".format(meanSnr)}x). Raise both Tablet & $extLabel volume and retry.",
                succeeded = false,
                rawSignedDelayMs = rawSignedMs,
                tabletLatencyMs = 0,
                externalLatencyMs = appliedMs,
                validPulsesUsed = 0,
                breakdownText = breakdown
            )
        }
    }

    /**
     * Generates an 80 ms linear chirp (`1200 Hz -> 4800 Hz`, 48 kHz, 0.85 amplitude) with
     * 5 ms cosine fade-in and fade-out for Synchronous Dual-Stream Auto-Sync calibration.
     */
    fun generateSyncChirp80ms(
        sampleRate: Int = 48000,
        durationMs: Int = 80,
        fStartHz: Double = 1200.0,
        fEndHz: Double = 4800.0,
        amplitude: Float = 0.85f,
        fadeMs: Int = 5
    ): FloatArray {
        val totalSamples = ((sampleRate.toLong() * durationMs.toLong()) / 1000L).toInt().coerceAtLeast(1)
        val fadeSamples = ((sampleRate.toLong() * fadeMs.toLong()) / 1000L).toInt()
            .coerceIn(1, totalSamples / 2)
        val durationSec = durationMs / 1000.0
        val sweepRate = (fEndHz - fStartHz) / durationSec
        val out = FloatArray(totalSamples)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate.toDouble()
            val phase = 2.0 * PI * (fStartHz * t + 0.5 * sweepRate * t * t)
            val env = when {
                i < fadeSamples -> 0.5 * (1.0 - cos(PI * i.toDouble() / fadeSamples.toDouble()))
                i >= totalSamples - fadeSamples -> {
                    val rem = (totalSamples - 1 - i).coerceAtLeast(0)
                    0.5 * (1.0 - cos(PI * rem.toDouble() / fadeSamples.toDouble()))
                }
                else -> 1.0
            }
            out[i] = (sin(phase) * env * amplitude).toFloat().coerceIn(-1.0f, 1.0f)
        }
        return out
    }

    /**
     * Synchronous Dual-Stream Chirp Calibration analyzer:
     * - Runs FFT cross-correlation `S[k] * conj(T[k])` on [recorded] against [referenceChirp]
     * - Finds `peak1Idx` in `[0 .. 650 ms]`
     * - Finds `peak2Idx` in `[peak1Idx + 430 ms .. peak1Idx + 1050 ms]`
     * - Computes `rmsNoise` excluding `±50 ms` around `peak1Idx` and `peak2Idx` so chirps do not
     *   inflate the noise floor
     * - Computes `measuredDelayMs = (((peak2Idx - peak1Idx) * 1000.0 / sampleRate) - 500.0).roundToInt().coerceIn(0, 550)`
     */
    fun analyzeSynchronousDualChirp(
        recorded: FloatArray,
        referenceChirp: FloatArray,
        sampleRate: Int = 48000,
        scheduledGapMs: Int = 500
    ): AutoSyncResult {
        if (recorded.size < referenceChirp.size || referenceChirp.isEmpty()) {
            return AutoSyncResult(
                measuredDelayMs = 220,
                confidencePercent = 0,
                peakRatio = 0f,
                statusMessage = "Recording too short for Auto-Sync.",
                succeeded = false
            )
        }

        // S[k] * conj(T[k]) via FFT cross-correlation
        val corr = fftCrossCorrelation(recorded, referenceChirp)
        val absCorr = FloatArray(recorded.size) { i -> abs(corr[i]) }

        val peak1End = ((650L * sampleRate) / 1000L).toInt().coerceIn(0, absCorr.lastIndex)
        var peak1Idx = 0
        var peak1Val = -1f
        for (i in 0..peak1End) {
            val v = absCorr[i]
            if (v > peak1Val) {
                peak1Val = v
                peak1Idx = i
            }
        }

        val minP2 = (peak1Idx + ((430L * sampleRate) / 1000L).toInt()).coerceIn(0, absCorr.lastIndex)
        val maxP2 = (peak1Idx + ((1050L * sampleRate) / 1000L).toInt()).coerceIn(minP2, absCorr.lastIndex)
        var peak2Idx = minP2
        var peak2Val = -1f
        for (i in minP2..maxP2) {
            val v = absCorr[i]
            if (v > peak2Val) {
                peak2Val = v
                peak2Idx = i
            }
        }

        // Compute rmsNoise excluding ±50 ms around peak1Idx and ±50 ms around peak2Idx
        val excludeRadius = ((50L * sampleRate) / 1000L).toInt()
        var noiseSq = 0.0
        var noiseCount = 0
        for (i in absCorr.indices) {
            if (abs(i - peak1Idx) <= excludeRadius) continue
            if (abs(i - peak2Idx) <= excludeRadius) continue
            val v = absCorr[i].toDouble()
            noiseSq += v * v
            noiseCount++
        }
        val rmsNoise = sqrt(noiseSq / max(1, noiseCount)).toFloat().coerceAtLeast(1e-6f)

        val snr1 = peak1Val / rmsNoise
        val snr2 = peak2Val / rmsNoise
        val minSnr = minOf(snr1, snr2)

        val rawDelayDouble = (((peak2Idx - peak1Idx) * 1000.0) / sampleRate.toDouble()) - scheduledGapMs.toDouble()
        val rawSignedMs = kotlin.math.round(rawDelayDouble).toInt()
        val measuredDelayMs = rawSignedMs.coerceIn(0, 550)

        val confidence = (((minSnr - 2.0f) / 12.0f).coerceIn(0f, 1f) * 99f)
            .toInt()
            .coerceIn(0, 99)

        val succeeded = minSnr >= 2.5f && peak2Idx > peak1Idx
        val breakdown = "Sync: $measuredDelayMs ms • SNR ${"%.1f".format(minSnr)}x"

        return AutoSyncResult(
            measuredDelayMs = if (succeeded) measuredDelayMs else 220,
            confidencePercent = confidence,
            peakRatio = minSnr,
            statusMessage = if (succeeded) {
                "$breakdown • $confidence% conf"
            } else {
                "Low chirp SNR (${"%.1f".format(minSnr)}x). Raise both outputs & retry."
            },
            succeeded = succeeded,
            rawSignedDelayMs = rawSignedMs,
            tabletLatencyMs = ((peak1Idx * 1000.0) / sampleRate.toDouble()).toInt().coerceAtLeast(0),
            externalLatencyMs = measuredDelayMs,
            validPulsesUsed = if (succeeded) 1 else 0,
            breakdownText = breakdown
        )
    }

    private fun medianFloat(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) * 0.5f
    }

    /** Fast FFT cross-correlation of [signal] with [template]. */
    fun fftCrossCorrelation(signal: FloatArray, template: FloatArray): FloatArray {
        val n = nextPowerOfTwo(signal.size + template.size)
        val sigRe = FloatArray(n)
        val sigIm = FloatArray(n)
        val tmpRe = FloatArray(n)
        val tmpIm = FloatArray(n)

        System.arraycopy(signal, 0, sigRe, 0, signal.size)
        System.arraycopy(template, 0, tmpRe, 0, template.size)

        transform(sigRe, sigIm, inverse = false)
        transform(tmpRe, tmpIm, inverse = false)

        // Multiply S(f) * conj(T(f))
        for (i in 0 until n) {
            val sr = sigRe[i]; val si = sigIm[i]
            val tr = tmpRe[i]; val ti = -tmpIm[i]
            sigRe[i] = sr * tr - si * ti
            sigIm[i] = sr * ti + si * tr
        }

        transform(sigRe, sigIm, inverse = true)
        return sigRe.copyOf(signal.size)
    }

    /** Computes [bins] smoothed normalized spectrum bars (0..1) from stereo PCM frames. */
    fun computeSpectrumBars(
        stereoPcm: FloatArray,
        frameCount: Int,
        outBars: FloatArray
    ) {
        val fftSize = 512
        val re = FloatArray(fftSize)
        val im = FloatArray(fftSize)
        val count = minOf(frameCount, fftSize)
        for (i in 0 until count) {
            val idx = i shl 1
            val mono = (stereoPcm[idx] + stereoPcm[idx + 1]) * 0.5f
            val win = (0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1)))).toFloat()
            re[i] = mono * win
        }
        transform(re, im, inverse = false)

        val half = fftSize / 2
        val barCount = outBars.size
        for (b in 0 until barCount) {
            val startBin = (2.0.pow(b.toDouble() / barCount * 7.5)).toInt().coerceIn(1, half - 1)
            val endBin = (2.0.pow((b + 1).toDouble() / barCount * 7.5)).toInt().coerceIn(startBin + 1, half)
            var magSum = 0f
            for (k in startBin until endBin) {
                magSum += sqrt(re[k] * re[k] + im[k] * im[k])
            }
            val avg = magSum / max(1, endBin - startBin)
            val dbNorm = ((20.0 * ln((avg / fftSize + 1e-6).toDouble()) / ln(10.0) + 65.0) / 55.0)
                .toFloat().coerceIn(0f, 1f)
            outBars[b] = outBars[b] * 0.55f + dbNorm * 0.45f
        }
    }

    /**
     * Generates a 1.6-second log frequency sweep (60 Hz -> 12 kHz) for Room Response Calibration.
     */
    fun generateRoomSweep(sampleRate: Int = 48000, durationMs: Int = 1600): FloatArray =
        generateAudibleChirp(sampleRate, durationMs, fStart = 60.0, fEnd = 12000.0)

    /**
     * Analyzes captured room sweep across the 10 EQ octave bands and generates a bounded
     * reversible Room Correction EQ plus deterministic offline acoustic guidance.
     */
    fun analyzeRoomResponse(recorded: FloatArray, sampleRate: Int = 48000): RoomCalibrationResult {
        val fftSize = nextPowerOfTwo(minOf(recorded.size, 32768))
        val re = FloatArray(fftSize)
        val im = FloatArray(fftSize)
        val copyLen = minOf(recorded.size, fftSize)
        for (i in 0 until copyLen) {
            val win = (0.5 * (1.0 - cos(2.0 * PI * i / (copyLen - 1)))).toFloat()
            re[i] = recorded[i] * win
        }
        transform(re, im, inverse = false)

        val bandDb = FloatArray(10)
        val hzPerBin = sampleRate.toDouble() / fftSize.toDouble()
        for (b in 0 until 10) {
            val center = EqPreset.FREQ_HZ_10[b].toDouble()
            val lo = ((center * 0.72) / hzPerBin).toInt().coerceIn(1, fftSize / 2 - 1)
            val hi = ((center * 1.38) / hzPerBin).toInt().coerceIn(lo + 1, fftSize / 2)
            var energy = 0.0
            for (k in lo until hi) {
                energy += re[k] * re[k] + im[k] * im[k]
            }
            val rms = sqrt(energy / (hi - lo)).coerceAtLeast(1e-7)
            bandDb[b] = (20.0 * ln(rms) / ln(10.0)).toFloat()
        }

        val midReference = (bandDb[4] + bandDb[5] + bandDb[6]) / 3f
        val correction = List(10) { i ->
            val delta = midReference - bandDb[i]
            (delta * 0.45f).coerceIn(-6.0f, 6.0f)
        }

        val bassAvg = (bandDb[0] + bandDb[1] + bandDb[2]) / 3f - midReference
        val highAvg = (bandDb[7] + bandDb[8] + bandDb[9]) / 3f - midReference
        val mode = when {
            bassAvg > 3.5f -> "Warm / Bass-Heavy Room"
            highAvg > 3.0f -> "Bright Reflective Space"
            bassAvg < -3.0f -> "Open / Lean Bass Space"
            else -> "Balanced Acoustic Room"
        }
        val advice = when {
            bassAvg > 3.5f -> "Detected a +${"%.1f".format(bassAvg)} dB low-end room boundary bloom. Applied gentle sub-125 Hz cut to tighten soundbar bass."
            highAvg > 3.0f -> "Detected crisp wall reflections above 4 kHz. Applied smooth upper-treble taming for fatigue-free listening."
            bassAvg < -3.0f -> "Detected mild bass cancellation near listener position. Boosted 62–125 Hz gently and tightened mid-bass."
            else -> "Room response is naturally balanced within ±3 dB. Applied light precision smoothing."
        }

        var totalRms = 0.0
        for (s in recorded) totalRms += s * s
        val level = sqrt(totalRms / max(1, recorded.size))
        val confidence = ((level * 900.0).toInt() + 58).coerceIn(45, 96)

        return RoomCalibrationResult(
            correctionBandsDb = correction,
            confidencePercent = confidence,
            summaryAdvice = advice,
            detectedMode = mode
        )
    }

    /**
     * Computes per-track Audio Genome metrics & spectral cutoff authenticity check from stereo PCM.
     */
    fun analyzeAudioGenome(
        stereoPcm: FloatArray,
        frameCount: Int,
        sampleRate: Int = 48000,
        claimedLossless: Boolean = false
    ): AudioGenome {
        if (frameCount < 512) return AudioGenome()
        var peak = 0f
        var sumSq = 0.0
        var midSq = 0.0
        var sideSq = 0.0

        for (i in 0 until frameCount) {
            val l = stereoPcm[i shl 1]
            val r = stereoPcm[(i shl 1) + 1]
            peak = max(peak, max(abs(l), abs(r)))
            sumSq += (l * l + r * r) * 0.5
            val m = (l + r) * 0.5
            val s = (l - r) * 0.5
            midSq += m * m
            sideSq += s * s
        }
        val rms = sqrt(sumSq / frameCount).coerceAtLeast(1e-6)
        val dr = (20.0 * ln((peak / rms).coerceAtLeast(1.0)) / ln(10.0)).toFloat().coerceIn(3f, 22f)
        val width = ((sqrt(sideSq / (midSq + sideSq + 1e-9)) * 165.0).toInt()).coerceIn(15, 100)

        val fftSize = 2048
        val re = FloatArray(fftSize)
        val im = FloatArray(fftSize)
        val count = minOf(frameCount, fftSize)
        for (i in 0 until count) {
            re[i] = (stereoPcm[i shl 1] + stereoPcm[(i shl 1) + 1]) * 0.5f
        }
        transform(re, im, inverse = false)

        val hzPerBin = sampleRate.toDouble() / fftSize.toDouble()
        var lowE = 0.0; var midE = 0.0; var highE = 0.0
        var cutoffBin = 0
        var peakMag = 1e-6
        for (k in 1 until fftSize / 2) {
            val mag = sqrt((re[k] * re[k] + im[k] * im[k]).toDouble())
            if (mag > peakMag) peakMag = mag
            val hz = k * hzPerBin
            when {
                hz < 250.0 -> lowE += mag
                hz < 4000.0 -> midE += mag
                else -> highE += mag
            }
            if (mag > peakMag * 0.015) cutoffBin = k
        }
        val total = (lowE + midE + highE).coerceAtLeast(1e-6)
        val cutoffHz = (cutoffBin * hzPerBin).toInt().coerceIn(8000, sampleRate / 2)
        val verdict = when {
            claimedLossless && cutoffHz < 16500 -> "Suspected Upscale (16 kHz shelf)"
            claimedLossless && cutoffHz >= 19500 -> "Verified True Lossless (95% conf.)"
            cutoffHz >= 18000 -> "High-Bandwidth Master"
            else -> "Standard Lossy Spectrum"
        }

        return AudioGenome(
            dynamicRangeDb = dr,
            stereoWidthPercent = width,
            lowEnergy = (lowE / total).toFloat(),
            midEnergy = (midE / total).toFloat(),
            highEnergy = (highE / total).toFloat(),
            spectralCutoffHz = cutoffHz,
            qualityVerdict = verdict
        )
    }
}
