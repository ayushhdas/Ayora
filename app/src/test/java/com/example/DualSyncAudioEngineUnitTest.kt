package com.example

import com.example.audio.AutoEqRepository
import com.example.audio.DualAudioConfig
import com.example.audio.DualBusDspProcessor
import com.example.audio.DynamicDelayRingBuffer
import com.example.audio.EqMode
import com.example.audio.FftAnalyzer
import com.example.audio.LinkwitzRileyCrossover
import com.example.audio.LockFreeFloatRingBuffer
import com.example.audio.PcmResampler
import com.example.audio.StereoBiquad
import com.example.audio.TenBandEqualizer
import com.example.audio.NowPlayingSkin
import com.example.audio.TruePeakSoftLimiter
import com.example.data.prefs.AppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class DualSyncAudioEngineUnitTest {

    @Test
    fun pcmResampler_44100To48000_preservesExact1xDurationAndMonoToStereo() {
        val resampler = PcmResampler(outputSampleRate = 48000)
        val inputFrames = 4410 // exactly 100 ms at 44.1 kHz
        val monoInput = FloatArray(inputFrames) { i ->
            sin(2.0 * PI * 440.0 * i / 44100.0).toFloat() * 0.6f
        }
        val outputStereo = FloatArray(6000 * 2)

        val outFrames = resampler.resample(
            input = monoInput,
            inputFrames = inputFrames,
            inputSampleRate = 44100,
            inputChannels = 1,
            outputStereo = outputStereo,
            speedMultiplier = 1.0f
        )

        // 100 ms at 48 kHz = 4800 frames (within ±2 frames rounding tolerance)
        assertTrue("Expected ~4800 frames, got $outFrames", abs(outFrames - 4800) <= 2)

        // Verify mono cleanly upmixed equally to L and R
        for (i in 10 until 200) {
            assertEquals(outputStereo[i * 2], outputStereo[i * 2 + 1], 1e-5f)
        }
    }

    @Test
    fun pcmResampler_96000To48000_halvesFrameCountForTrue1xSpeed() {
        val resampler = PcmResampler(outputSampleRate = 48000)
        val inputFrames = 4800 // 50 ms at 96 kHz
        val stereoIn = FloatArray(inputFrames * 2) { idx ->
            val frame = idx / 2
            sin(2.0 * PI * 1000.0 * frame / 96000.0).toFloat() * 0.5f
        }
        val out = FloatArray(4000 * 2)
        val outFrames = resampler.resample(stereoIn, inputFrames, 96000, 2, out, 1.0f)
        assertTrue("Expected ~2400 frames, got $outFrames", abs(outFrames - 2400) <= 2)
    }

    @Test
    fun ringBuffer_delayFramesMathAndWrapAroundIntegrity() {
        assertEquals(0, DynamicDelayRingBuffer.calculateDelayFrames(0, 48000))
        assertEquals(8640, DynamicDelayRingBuffer.calculateDelayFrames(180, 48000))
        assertEquals(10560, DynamicDelayRingBuffer.calculateDelayFrames(220, 48000))
        assertEquals(12480, DynamicDelayRingBuffer.calculateDelayFrames(260, 48000))
        assertEquals(24000, DynamicDelayRingBuffer.calculateDelayFrames(500, 48000))
        assertEquals(9702, DynamicDelayRingBuffer.calculateDelayFrames(220, 44100))

        // Verify SPSC lock-free ring buffer wrap-around preserves exact float sequence
        val ring = LockFreeFloatRingBuffer(1024)
        val chunkA = FloatArray(700) { it.toFloat() }
        val chunkB = FloatArray(600) { (it + 1000).toFloat() }
        val readBuf = FloatArray(700)

        assertEquals(700, ring.write(chunkA, 0, 700))
        assertEquals(500, ring.read(readBuf, 0, 500))
        assertEquals(0f, readBuf[0], 1e-6f)
        assertEquals(499f, readBuf[499], 1e-6f)

        // Wrap around write
        assertEquals(600, ring.write(chunkB, 0, 600))
        val rest = FloatArray(800)
        assertEquals(800, ring.read(rest, 0, 800))
        assertEquals(500f, rest[0], 1e-6f)
        assertEquals(699f, rest[199], 1e-6f)
        assertEquals(1000f, rest[200], 1e-6f)
        assertEquals(1599f, rest[799], 1e-6f)
    }

    @Test
    fun fftCrossCorrelator_recoversExactBluetoothLatencyFromDualChirp() {
        val sr = 48000
        val chirp = FftAnalyzer.generateAudibleChirp(sampleRate = sr, durationMs = 80)
        val trueBtLatencyMs = 220
        val spacingMs = 500

        val totalSamples = (sr * 1.6f).toInt()
        val recorded = FloatArray(totalSamples)

        // Place Track 1 chirp at t = 180 ms
        val t1Idx = (sr * 180L / 1000L).toInt()
        for (i in chirp.indices) {
            recorded[t1Idx + i] += chirp[i] * 0.9f
        }

        // Place Track 2 chirp at t = 180 + 500 + 220 ms (simulating 220 ms BT A2DP delay)
        val t2Idx = (sr * (180L + spacingMs + trueBtLatencyMs) / 1000L).toInt()
        for (i in chirp.indices) {
            recorded[t2Idx + i] += chirp[i] * 0.75f
        }

        val result = FftAnalyzer.estimateDualChirpLatency(
            recorded = recorded,
            referenceChirp = chirp,
            sampleRate = sr,
            chirpSpacingMs = spacingMs
        )

        assertTrue("Expected successful chirp detection: ${result.statusMessage}", result.succeeded)
        assertTrue(
            "Expected ~220 ms latency, got ${result.measuredDelayMs} ms",
            abs(result.measuredDelayMs - trueBtLatencyMs) <= 2
        )
        assertTrue("Expected high confidence, got ${result.confidencePercent}%", result.confidencePercent >= 70)
    }

    @Test
    fun biquadFilters_crossoverAndSoftLimiterBehaveAccurately() {
        // 1. Peaking EQ boost at 1000 Hz
        val eq = StereoBiquad()
        eq.setPeaking(sampleRate = 48000.0, freqHz = 1000.0, q = 1.41, gainDb = 6.0)
        assertEquals(6.0, eq.magnitudeDbAt(48000.0, 1000.0), 0.15)
        assertEquals(0.0, eq.magnitudeDbAt(48000.0, 50.0), 0.25)

        // 2. Linkwitz-Riley 4th-order crossover at 180 Hz (-6 dB at cutoff, steep roll-off)
        val xover = LinkwitzRileyCrossover(48000.0)
        xover.setCutoff(180.0)
        assertEquals(-6.0, xover.lowMagnitudeDbAt(180.0), 0.25)
        assertEquals(-6.0, xover.highMagnitudeDbAt(180.0), 0.25)
        assertTrue("Low-pass should strongly attenuate 1800 Hz", xover.lowMagnitudeDbAt(1800.0) < -40.0)
        assertTrue("High-pass should strongly attenuate 25 Hz", xover.highMagnitudeDbAt(25.0) < -30.0)

        // 3. True-Peak Soft-Limiter prevents clipping even at 150% gain on hot signal
        val limiter = TruePeakSoftLimiter()
        val hotSignal = FloatArray(1024) { if (it % 2 == 0) 0.95f else -0.95f }
        limiter.processInterleaved(hotSignal, 512, gain = 1.5f)
        for (sample in hotSignal) {
            assertTrue("Limiter must prevent digital clipping (>1.0f), saw $sample", abs(sample) <= 1.0f)
        }
    }

    @Test
    fun softLimiterAndPcm16Clamp_neverWrapAroundOnExtremeBassOrNonFiniteInputs() {
        val limiter = TruePeakSoftLimiter()
        val extreme = FloatArray(256) { i ->
            when {
                i == 10 -> Float.NaN
                i == 11 -> Float.POSITIVE_INFINITY
                i == 12 -> Float.NEGATIVE_INFINITY
                i % 2 == 0 -> 14.5f
                else -> -14.5f
            }
        }
        limiter.processInterleaved(extreme, 128, gain = 1.5f)
        for (s in extreme) {
            assertTrue("Sample must be finite, saw $s", s.isFinite())
            assertTrue("Sample must stay within [-1.0, 1.0], saw $s", s in -1.0f..1.0f)
        }
        // Verify 16-bit PCM conversion strictly clamps without integer overflow wrap-around
        assertEquals(Short.MAX_VALUE, TruePeakSoftLimiter.floatToPcm16Safe(5.0f))
        assertEquals((-32767).toShort(), TruePeakSoftLimiter.floatToPcm16Safe(-5.0f))
        assertEquals(0.toShort(), TruePeakSoftLimiter.floatToPcm16Safe(Float.NaN))
    }

    @Test
    fun parametricEq_both5BandAnd10BandApplyAudibleGainIn32BitFloatPipeline() {
        val sr = 48000.0
        val eq = TenBandEqualizer(sr)
        val frames = 1024

        // Generate 60 Hz bass sine wave (0.25 amplitude)
        fun make60Hz() = FloatArray(frames * 2) { idx ->
            val f = idx / 2
            (sin(2.0 * PI * 60.0 * f / sr) * 0.25).toFloat()
        }

        val baselineRms = rms(make60Hz())

        // 10-Band +12 dB boost on 62 Hz band (index 1)
        val boost10 = listOf(0f, 12f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        eq.updateBands(boost10, mode = EqMode.TEN_BAND)
        val buf10 = make60Hz()
        eq.processInterleaved(buf10, frames)
        val rms10 = rms(buf10)
        assertTrue("10-band +12 dB at 62 Hz must strongly boost 60 Hz (rms10=$rms10 vs base=$baselineRms)", rms10 > baselineRms * 2.5)

        // 5-Band +12 dB boost on 60 Hz band (mapped via index 1)
        eq.updateBands(boost10, mode = EqMode.FIVE_BAND)
        val buf5 = make60Hz()
        eq.processInterleaved(buf5, frames)
        val rms5 = rms(buf5)
        assertTrue("5-band +12 dB at 60 Hz must strongly boost 60 Hz (rms5=$rms5 vs base=$baselineRms)", rms5 > baselineRms * 2.5)
    }

    @Test
    fun fftCrossCorrelator_handles800HzTo3500Hz150msChirpWith800msSpacingAndNegativeOffset() {
        val sr = 48000
        val chirp = FftAnalyzer.generateAudibleChirp(sampleRate = sr, durationMs = 150)
        val spacingMs = 800
        val totalSamples = (sr * 2.2f).toInt()

        // Case A: Standard Bluetooth soundbar (+235 ms)
        val recBt = FloatArray(totalSamples)
        val t1 = (sr * 150L / 1000L).toInt()
        val t2Bt = (sr * (150L + spacingMs + 235L) / 1000L).toInt()
        for (i in chirp.indices) {
            recBt[t1 + i] += chirp[i] * 0.9f
            recBt[t2Bt + i] += chirp[i] * 0.8f
        }
        val resBt = FftAnalyzer.estimateDualChirpLatency(recBt, chirp, sr, spacingMs)
        assertTrue(resBt.succeeded)
        assertTrue("Expected ~235 ms, got ${resBt.measuredDelayMs}", abs(resBt.measuredDelayMs - 235) <= 2)

        // Case B: Slight negative offset (-20 ms on wired/USB DAC) -> rawSignedDelayMs ~ -20, appliedDelayMs = 0
        val recWired = FloatArray(totalSamples)
        val t2Wired = (sr * (150L + spacingMs - 20L) / 1000L).toInt()
        for (i in chirp.indices) {
            recWired[t1 + i] += chirp[i] * 0.9f
            recWired[t2Wired + i] += chirp[i] * 0.85f
        }
        val resWired = FftAnalyzer.estimateDualChirpLatency(recWired, chirp, sr, spacingMs)
        assertTrue(resWired.succeeded)
        assertTrue("Expected rawSignedDelayMs near -20, got ${resWired.rawSignedDelayMs}", abs(resWired.rawSignedDelayMs - (-20)) <= 2)
        assertEquals(0, resWired.measuredDelayMs)
    }

    @Test
    fun sequentialTwoStageAutoSync_recoversOffsetRejectsOutlierAndClampsCorrectly() {
        val sr = 48000
        val stage1Chirp = FftAnalyzer.generateStage1SpeakerChirp(sr)
        val stage2Chirp = FftAnalyzer.generateStage2ExternalChirp(sr)

        // Simulate 3 Stage-1 pulses (Tablet Speaker latency ~ 40 ms) spaced 450 ms apart
        val stage1Emits = listOf(
            (sr * 0.15).toInt(),
            (sr * 0.60).toInt(),
            (sr * 1.05).toInt()
        )
        // Pause 500 ms for room echo decay, then 3 Stage-2 pulses (Bluetooth Soundbar latency ~ 280 ms -> true offset = +240 ms)
        val stage2Emits = listOf(
            (sr * 1.67).toInt(),
            (sr * 2.12).toInt(),
            (sr * 2.57).toInt()
        )

        val totalSamples = (sr * 3.5).toInt()
        val recorded = FloatArray(totalSamples)

        val speakerLatenciesMs = listOf(40, 41, 39)
        stage1Emits.forEachIndexed { idx, emitIdx ->
            val arrival = emitIdx + (sr * speakerLatenciesMs[idx] / 1000)
            for (i in stage1Chirp.indices) recorded[arrival + i] += stage1Chirp[i] * 0.9f
        }

        // Inject one corrupt outlier on pulse 2 (+390 ms instead of +280 ms -> delta 350 ms, > 35 ms away from median 240 ms)
        val btLatenciesMs = listOf(280, 390, 281)
        stage2Emits.forEachIndexed { idx, emitIdx ->
            val arrival = emitIdx + (sr * btLatenciesMs[idx] / 1000)
            for (i in stage2Chirp.indices) recorded[arrival + i] += stage2Chirp[i] * 0.8f
        }

        val spkDetections = FftAnalyzer.detectPulseArrivals(
            recorded = recorded,
            referenceChirp = stage1Chirp,
            emitSampleIndices = stage1Emits,
            sampleRate = sr,
            minSearchMs = 0,
            maxSearchMs = 260
        )
        val btDetections = FftAnalyzer.detectPulseArrivals(
            recorded = recorded,
            referenceChirp = stage2Chirp,
            emitSampleIndices = stage2Emits,
            sampleRate = sr,
            minSearchMs = 0,
            maxSearchMs = 620
        )

        val result = FftAnalyzer.computeSequentialTwoStageOffset(
            speakerPulses = spkDetections,
            externalPulses = btDetections,
            isWiredOrUsb = false
        )

        assertTrue("Expected two-stage auto-sync to succeed: ${result.statusMessage}", result.succeeded)
        assertTrue("Expected measuredDelayMs near 240 ms, got ${result.measuredDelayMs}", abs(result.measuredDelayMs - 240) <= 4)
        assertEquals("Expected outlier pulse (>35 ms off median) to be rejected", 2, result.validPulsesUsed)
        assertTrue("Expected breakdown text with Tablet & Soundbar", result.breakdownText.contains("Tablet:") && result.breakdownText.contains("Soundbar:"))

        // Verify Bluetooth clamping to realistic [60..550 ms]
        val clampedLow = FftAnalyzer.computeSequentialTwoStageOffset(
            speakerPulses = listOf(FftAnalyzer.PulseDetection(40f, 10f, 1000)),
            externalPulses = listOf(FftAnalyzer.PulseDetection(55f, 10f, 2000)),
            isWiredOrUsb = false
        )
        assertEquals(60, clampedLow.measuredDelayMs)

        // Verify wired/USB allows 0 ms without clamping up to 60 ms
        val wiredZero = FftAnalyzer.computeSequentialTwoStageOffset(
            speakerPulses = listOf(FftAnalyzer.PulseDetection(40f, 10f, 1000)),
            externalPulses = listOf(FftAnalyzer.PulseDetection(42f, 10f, 2000)),
            isWiredOrUsb = true
        )
        assertEquals(2, wiredZero.measuredDelayMs)

        // Verify sharp metronome test click is non-empty and strictly bounded within [-1, 1]
        val click = FftAnalyzer.generateTestClick(sr)
        assertTrue(click.isNotEmpty())
        assertTrue(click.all { it.isFinite() && it in -1.0f..1.0f })
    }

    @Test
    fun autoEqParser_binauralCrossfeed_pitchShifter_andMicDb_workCleanly() {
        // 1. Parse FixedBandEQ.txt / ParametricEQ.txt payload into 10 DualSync bands
        val sampleAutoEq = """
            Preamp: -4.2 dB
            Filter 1: ON PK Fc 31 Hz Gain 3.5 dB Q 1.41
            Filter 2: ON PK Fc 62 Hz Gain 2.0 dB Q 1.41
            Filter 3: ON PK Fc 1000 Hz Gain -1.5 dB Q 1.41
            Filter 4: ON PK Fc 4000 Hz Gain 2.5 dB Q 1.41
            Filter 5: ON PK Fc 8000 Hz Gain -3.0 dB Q 1.41
        """.trimIndent()
        val parsed = AutoEqRepository.parseAutoEqTextTo10Bands(sampleAutoEq)
        assertTrue("AutoEq text must parse cleanly", parsed != null)
        assertEquals(-4.2f, parsed!!.first, 0.05f)
        assertEquals(10, parsed.second.size)
        assertEquals(3.5f, parsed.second[0], 0.1f)
        assertEquals(-1.5f, parsed.second[5], 0.1f)
        assertEquals(-3.0f, parsed.second[8], 0.1f)

        // 2. Live Mic dB computation stays bounded & distinguishes silence vs loud tone
        val silence = FloatArray(1024) { 0f }
        val loudTone = FloatArray(1024) { (sin(2.0 * PI * 1000.0 * it / 48000.0) * 0.5).toFloat() }
        assertTrue(FftAnalyzer.computeMicDb(silence, 0, silence.size) <= -59f)
        assertTrue(FftAnalyzer.computeMicDb(loudTone, 0, loudTone.size) > -15f)

        // 3. Binaural IEM Crossfeed + Independent Pitch Shifter stay finite & bounded [-1, 1]
        val dsp = DualBusDspProcessor(sampleRate = 48000)
        val frames = 1024
        val source = FloatArray(frames * 2) { idx ->
            val f = idx / 2
            // Hard-panned Left sine wave to verify binaural crossfeed bleeds smoothly to Right
            if (idx % 2 == 0) (sin(2.0 * PI * 440.0 * f / 48000.0) * 0.6).toFloat() else 0f
        }
        val spk = FloatArray(frames * 2)
        val ext = FloatArray(frames * 2)
        val cfg = DualAudioConfig(
            binauralCrossfeedEnabled = true,
            pitchSemitones = -2.0f
        )
        dsp.processDualBus(
            sourceStereo = source,
            speakerOut = spk,
            soundbarOut = ext,
            frameCount = frames,
            config = cfg
        )
        assertTrue("Speaker bus samples must stay finite & clamped", spk.all { it.isFinite() && it in -1.0f..1.0f })
        assertTrue("External bus samples must stay finite & clamped", ext.all { it.isFinite() && it in -1.0f..1.0f })
        // Check right channel received crossfeed bleed from left-only signal
        var rightEnergy = 0.0
        for (i in 0 until frames) rightEnergy += ext[i * 2 + 1] * ext[i * 2 + 1]
        assertTrue("Binaural crossfeed should introduce subtle natural bleed into opposite ear", rightEnergy > 1e-4)
    }

    @Test
    fun simultaneousPairedAutoSync_eliminatesMicSkewRejectsOutlierAndClampsCorrectly() {
        val sr = 48000
        val stage1Chirp = FftAnalyzer.generateStage1SpeakerChirp(sr)
        val stage2Chirp = FftAnalyzer.generateStage2ExternalChirp(sr)

        // Simulate 4.9s mic recording with arbitrary 265 ms AudioRecord startup offset (skew)
        // and 3 paired rounds spaced 1100 ms apart where Stage 2 is emitted 400 ms after Stage 1.
        val totalSamples = (sr * 4.9f).toInt()
        val recorded = FloatArray(totalSamples)
        val micStartOffsetMs = 265
        val roundSpacingMs = 1100
        val interChirpGapMs = 400
        val trueBtDeltasMs = listOf(235, 380, 237) // Round 2 has +145 ms outlier (> 35 ms from median)

        for (r in 0 until 3) {
            val spkArrivalMs = micStartOffsetMs + r * roundSpacingMs
            val spkIdx = (sr.toLong() * spkArrivalMs / 1000L).toInt()
            for (i in stage1Chirp.indices) {
                if (spkIdx + i < recorded.size) recorded[spkIdx + i] += stage1Chirp[i] * 0.9f
            }

            val extArrivalMs = spkArrivalMs + interChirpGapMs + trueBtDeltasMs[r]
            val extIdx = (sr.toLong() * extArrivalMs / 1000L).toInt()
            for (i in stage2Chirp.indices) {
                if (extIdx + i < recorded.size) recorded[extIdx + i] += stage2Chirp[i] * 0.8f
            }
        }

        val btResult = FftAnalyzer.estimatePairedDualChirpOffset(
            recorded = recorded,
            stage1Chirp = stage1Chirp,
            stage2Chirp = stage2Chirp,
            roundCount = 3,
            roundSpacingMs = roundSpacingMs,
            expectedInterChirpGapMs = interChirpGapMs,
            sampleRate = sr,
            isWiredOrUsb = false
        )

        assertTrue("Expected paired Auto-Sync to succeed: ${btResult.statusMessage}", btResult.succeeded)
        assertTrue("Expected ~236 ms BT delay, got ${btResult.measuredDelayMs}", abs(btResult.measuredDelayMs - 236) <= 3)
        assertEquals("Expected outlier pulse > 35 ms from median to be rejected", 2, btResult.validPulsesUsed)

        // Verify Bluetooth low-clamp (60 ms) vs Wired/USB (0 ms) on a 12 ms wired setup
        val wiredRec = FloatArray(totalSamples)
        for (r in 0 until 3) {
            val spkArrivalMs = 180 + r * roundSpacingMs
            val spkIdx = (sr.toLong() * spkArrivalMs / 1000L).toInt()
            val extIdx = (sr.toLong() * (spkArrivalMs + interChirpGapMs + 12) / 1000L).toInt()
            for (i in stage1Chirp.indices) wiredRec[spkIdx + i] += stage1Chirp[i] * 0.9f
            for (i in stage2Chirp.indices) wiredRec[extIdx + i] += stage2Chirp[i] * 0.85f
        }
        val btClamped = FftAnalyzer.estimatePairedDualChirpOffset(wiredRec, stage1Chirp, stage2Chirp, sampleRate = sr, isWiredOrUsb = false)
        val wiredExact = FftAnalyzer.estimatePairedDualChirpOffset(wiredRec, stage1Chirp, stage2Chirp, sampleRate = sr, isWiredOrUsb = true)
        assertTrue(btClamped.succeeded && wiredExact.succeeded)
        assertEquals(60, btClamped.measuredDelayMs)
        assertTrue("Expected wired delay ~12 ms, got ${wiredExact.measuredDelayMs}", abs(wiredExact.measuredDelayMs - 12) <= 2)
    }

    @Test
    fun synchronousDualStreamChirp80ms_recoversExactDelayAndExcludesPeaksFromNoiseFloor() {
        val sr = 48000
        val chirp = FftAnalyzer.generateSyncChirp80ms(
            sampleRate = sr,
            durationMs = 80,
            fStartHz = 1200.0,
            fEndHz = 4800.0,
            amplitude = 0.85f,
            fadeMs = 5
        )
        assertEquals(3840, chirp.size) // 80 ms @ 48 kHz
        // Verify 5 ms cosine fade-in/out starts & ends cleanly near 0 and peaks <= 0.85
        assertTrue(abs(chirp.first()) < 0.01f)
        assertTrue(abs(chirp.last()) < 0.01f)
        assertTrue(chirp.maxOf { abs(it) } in 0.80f..0.851f)

        // Simulate 2200 ms mono recording where T1 arrives at 385 ms and T2 (scheduled +500 ms later)
        // arrives with +245 ms Bluetooth latency -> 385 + 500 + 245 = 1130 ms
        val totalSamples = (sr * 2200L / 1000L).toInt()
        val recorded = FloatArray(totalSamples)
        val p1 = (sr * 385L / 1000L).toInt()
        val p2 = (sr * (385L + 500L + 245L) / 1000L).toInt()
        for (i in chirp.indices) {
            recorded[p1 + i] += chirp[i] * 0.9f
            recorded[p2 + i] += chirp[i] * 0.8f
        }

        val res = FftAnalyzer.analyzeSynchronousDualChirp(
            recorded = recorded,
            referenceChirp = chirp,
            sampleRate = sr,
            scheduledGapMs = 500
        )
        assertTrue("Expected synchronous dual-stream auto-sync to succeed: ${res.statusMessage}", res.succeeded)
        assertTrue("Expected measuredDelayMs near 245 ms, got ${res.measuredDelayMs}", abs(res.measuredDelayMs - 245) <= 2)
        assertTrue("Expected high confidence (>70%), got ${res.confidencePercent}%", res.confidencePercent >= 70)
    }

    @Test
    fun delayRingBuffer_crossfadesLinearlyOver10MsWithoutClicksOrJumps() {
        val sr = 48000
        val ring = DynamicDelayRingBuffer(sampleRate = sr, maxDelayMs = 550)
        assertEquals(480, ring.crossfadeDurationFrames)

        // Pre-fill ring with distinct values: 1000 frames of 1.0f followed by 1000 frames of -1.0f
        // Wait: use two clean constant regions so old tap = +1.0f and new tap = -1.0f
        ring.setDelayMs(20) // 960 frames
        ring.reset()

        val blockFrames = 1000
        val ones = FloatArray(blockFrames * 2) { 1.0f }
        val negOnes = FloatArray(blockFrames * 2) { -1.0f }
        val out = FloatArray(blockFrames * 2)

        // Fill history with +1.0f (at least 960 frames back)
        ring.processInterleaved(ones, out, blockFrames)
        // Now switch input to -1.0f while still at 20 ms delay (960 frames) so:
        // ring[w - 960] is +1.0f, while ring[w - 0] is -1.0f!
        ring.setDelayMs(0)
        val fadeBlock = 600
        val fadeOut = FloatArray(fadeBlock * 2)
        ring.processInterleaved(negOnes, fadeOut, fadeBlock)

        // Frame 0 starts at old tap (+1.0f), midpoint (frame 240) crosses 0.0f smoothly, frame 480 reaches new tap (-1.0f)
        assertEquals(1.0f, fadeOut[0], 0.02f)
        assertEquals(0.0f, fadeOut[240 * 2], 0.02f)
        assertEquals(-1.0f, fadeOut[480 * 2], 0.02f)

        // Verify adjacent sample step during the 480-frame crossfade never jumps (click-free!)
        var maxStep = 0f
        for (f in 1 until 480) {
            val step = abs(fadeOut[f * 2] - fadeOut[(f - 1) * 2])
            if (step > maxStep) maxStep = step
        }
        assertTrue("Expected smooth linear step (~0.0042), saw maxStep=$maxStep", maxStep < 0.01f)
    }

    @Test
    fun ayoraDefaults_pureSingleOutputDefaultAndThemeAndSkinBackwardCompatibility() {
        val defaultCfg = DualAudioConfig()
        org.junit.Assert.assertFalse(
            "Ayora must default to Pure Single-Output 32-Bit Float PCM with dual-output gated off",
            defaultCfg.dualOutputModeEnabled
        )
        assertEquals(AppThemeMode.FROSTED_GLASS, AppThemeMode.fromStored(null))
        assertEquals(AppThemeMode.FROSTED_GLASS, AppThemeMode.fromStored("GRAPHITE"))
        assertEquals(AppThemeMode.AMOLED, AppThemeMode.fromStored("AMOLED"))
        assertEquals(AppThemeMode.STUDIO_LIGHT, AppThemeMode.fromStored("LIGHT"))
        assertEquals(AppThemeMode.WARM_VINYL, AppThemeMode.fromStored("WARM_VINYL"))

        assertEquals(NowPlayingSkin.FULL_BLEED, NowPlayingSkin.fromPref("LIVING_GLASS"))
        assertEquals(NowPlayingSkin.SPINNING_VINYL, NowPlayingSkin.fromPref("VINYL_DECK"))
        assertEquals(NowPlayingSkin.MINIMAL_LYRICS, NowPlayingSkin.fromPref("CLICK_WHEEL"))
        assertEquals(NowPlayingSkin.DESK_CLOCK, NowPlayingSkin.fromPref("DESK_CLOCK"))
    }

    @Test
    fun duplicateRouteGuard_neverMutesExternalWhenSpeakerIsNotActivelyAudible() {
        // Same hardware device ID (42), speaker actively playing audible sound -> mute Track 2 to prevent echo
        assertTrue(
            com.example.audio.DualOutputAudioEngine.shouldMuteDuplicateExternalRoute(
                hasExternal = true,
                speakerInitialized = true,
                speakerPlaying = true,
                engineActive = true,
                speakerRouteEnabled = true,
                speakerMuted = false,
                speakerVolume = 0.8f,
                speakerDeviceId = 42,
                externalDeviceId = 42
            )
        )

        // Different hardware device IDs (10 vs 42) -> NEVER mute
        org.junit.Assert.assertFalse(
            com.example.audio.DualOutputAudioEngine.shouldMuteDuplicateExternalRoute(
                hasExternal = true,
                speakerInitialized = true,
                speakerPlaying = true,
                engineActive = true,
                speakerRouteEnabled = true,
                speakerMuted = false,
                speakerVolume = 0.8f,
                speakerDeviceId = 10,
                externalDeviceId = 42
            )
        )

        // Speaker uninitialized / dead -> NEVER mute externalTrack
        org.junit.Assert.assertFalse(
            com.example.audio.DualOutputAudioEngine.shouldMuteDuplicateExternalRoute(
                hasExternal = true,
                speakerInitialized = false,
                speakerPlaying = true,
                engineActive = true,
                speakerRouteEnabled = true,
                speakerMuted = false,
                speakerVolume = 0.8f,
                speakerDeviceId = 42,
                externalDeviceId = 42
            )
        )

        // Speaker paused / stopped -> NEVER mute externalTrack
        org.junit.Assert.assertFalse(
            com.example.audio.DualOutputAudioEngine.shouldMuteDuplicateExternalRoute(
                hasExternal = true,
                speakerInitialized = true,
                speakerPlaying = false,
                engineActive = true,
                speakerRouteEnabled = true,
                speakerMuted = false,
                speakerVolume = 0.8f,
                speakerDeviceId = 42,
                externalDeviceId = 42
            )
        )

        // Speaker route disabled, muted, or volume 0 -> NEVER mute externalTrack
        org.junit.Assert.assertFalse(
            com.example.audio.DualOutputAudioEngine.shouldMuteDuplicateExternalRoute(
                hasExternal = true,
                speakerInitialized = true,
                speakerPlaying = true,
                engineActive = true,
                speakerRouteEnabled = false,
                speakerMuted = false,
                speakerVolume = 0.8f,
                speakerDeviceId = 42,
                externalDeviceId = 42
            )
        )
        org.junit.Assert.assertFalse(
            com.example.audio.DualOutputAudioEngine.shouldMuteDuplicateExternalRoute(
                hasExternal = true,
                speakerInitialized = true,
                speakerPlaying = true,
                engineActive = true,
                speakerRouteEnabled = true,
                speakerMuted = true,
                speakerVolume = 0.8f,
                speakerDeviceId = 42,
                externalDeviceId = 42
            )
        )
        org.junit.Assert.assertFalse(
            com.example.audio.DualOutputAudioEngine.shouldMuteDuplicateExternalRoute(
                hasExternal = true,
                speakerInitialized = true,
                speakerPlaying = true,
                engineActive = true,
                speakerRouteEnabled = true,
                speakerMuted = false,
                speakerVolume = 0f,
                speakerDeviceId = 42,
                externalDeviceId = 42
            )
        )
    }

    private fun rms(buf: FloatArray): Double {
        var sum = 0.0
        for (v in buf) sum += v * v
        return kotlin.math.sqrt(sum / buf.size.coerceAtLeast(1))
    }
}
