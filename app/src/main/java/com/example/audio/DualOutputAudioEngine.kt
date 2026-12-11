package com.example.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.pow

/**
 * Isolated real-time telemetry store read via lambdas in leaf composables so fast-changing
 * playback position, FFT spectrum bars, waveform, vectorscope, and spectrogram buffers
 * NEVER trigger top-level Compose recompositions at 144 Hz.
 */
class AudioTelemetryBus {
    val positionMs = AtomicLong(0L)
    val durationMs = AtomicLong(0L)

    @Volatile var spectrumBars = FloatArray(32)
    @Volatile var waveformL = FloatArray(128)
    @Volatile var waveformR = FloatArray(128)
    @Volatile var rmsLevel: Float = 0f
    @Volatile var speakerRms: Float = 0f
    @Volatile var externalRms: Float = 0f
    @Volatile var beatPulse: Float = 0f
    @Volatile var spectrogramColumns = Array(48) { FloatArray(24) }
    @Volatile var spectrogramWriteCol = 0

    private val _audioGenome = MutableStateFlow(AudioGenome())
    val audioGenome: StateFlow<AudioGenome> = _audioGenome.asStateFlow()

    fun updateGenome(genome: AudioGenome) {
        _audioGenome.value = genome
    }

    fun pushSpectrogramColumn(bars32: FloatArray) {
        val colIdx = spectrogramWriteCol
        val col = spectrogramColumns[colIdx]
        for (i in col.indices) {
            val srcIdx = (i * bars32.size / col.size).coerceIn(0, bars32.lastIndex)
            col[i] = bars32[srcIdx]
        }
        spectrogramWriteCol = (colIdx + 1) % spectrogramColumns.size
    }
}

/**
 * Core Dual-Output 32-bit Float PCM Audio Engine.
 *
 * Architecture guarantees:
 * 1. Decodes MP3/FLAC/WAV/AAC/M4A/OGG/Opus/ALAC via MediaExtractor + MediaCodec OR renders built-in PCM synth.
 * 2. Reads actual decoded sampleRate & channelCount inside INFO_OUTPUT_FORMAT_CHANGED and resamples cleanly to 48 kHz (zero 48 kHz speed bug).
 * 3. Processes all gain, EQ, crossover, 4-stem matrix, surround, mood DSP, and soft-limiter in 32-bit float PCM.
 * 4. Writes Track 1 (Internal Speaker, delayed via DynamicDelayRingBuffer) and Track 2 (BT A2DP / USB / Wired)
 *    on TWO dedicated THREAD_PRIORITY_URGENT_AUDIO threads reading lock-free SPSC ring buffers (zero crackling).
 * 5. Monitors AudioDeviceCallback hot-plug events and verifies actual routing via getRoutedDevice().
 */
class DualOutputAudioEngine(
    private val context: Context,
    val telemetry: AudioTelemetryBus = AudioTelemetryBus()
) {
    companion object {
        private const val TAG = "DualOutputAudioEngine"
        const val OUTPUT_SAMPLE_RATE = 48000
        private const val CHUNK_FRAMES = 512
        private const val RING_CAPACITY_FLOATS = 65536 // ~680 ms stereo float headroom
        private const val HARDWARE_HAL_ALARM_BLOCK_MESSAGE =
            "Hardware HAL Limit: This tablet's MediaTek audio driver routes even Alarm streams to Wired/USB headphones. Simultaneous Wired IEM + Speaker split is blocked by the device firmware (Bluetooth A2DP + Speaker works normally)."

        /**
         * Pure decision helper for the duplicate-route safety guard.
         * Never mutes Track 2 (external) unless Track 1 (speaker) is actively initialized,
         * playing audible sound, route-enabled, unmuted, has non-zero volume, AND resolves
         * to the exact same hardware device ID as Track 2.
         */
        fun shouldMuteDuplicateExternalRoute(
            hasExternal: Boolean,
            speakerInitialized: Boolean,
            speakerPlaying: Boolean,
            engineActive: Boolean,
            speakerRouteEnabled: Boolean,
            speakerMuted: Boolean,
            speakerVolume: Float,
            speakerDeviceId: Int?,
            externalDeviceId: Int?
        ): Boolean {
            if (!hasExternal) return false
            val speakerAudible = speakerInitialized &&
                speakerPlaying &&
                engineActive &&
                speakerRouteEnabled &&
                !speakerMuted &&
                speakerVolume > 0.001f
            if (!speakerAudible) return false
            return speakerDeviceId != null && externalDeviceId != null && speakerDeviceId == externalDeviceId
        }
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val configRef = AtomicReference(DualAudioConfig())
    private val abLoopRef = AtomicReference(AbLoopState())

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _diagnostics = MutableStateFlow(AudioDiagnostics())
    val diagnostics: StateFlow<AudioDiagnostics> = _diagnostics.asStateFlow()

    private val _autoSyncLiveStatus = MutableStateFlow("")
    val autoSyncLiveStatus: StateFlow<String> = _autoSyncLiveStatus.asStateFlow()

    private val _autoSyncMicDb = MutableStateFlow(-60f)
    val autoSyncMicDb: StateFlow<Float> = _autoSyncMicDb.asStateFlow()

    private val _calibrationClickPlaying = MutableStateFlow(false)
    val calibrationClickPlaying: StateFlow<Boolean> = _calibrationClickPlaying.asStateFlow()

    @Volatile private var duplicateRouteMuted: Boolean = false
    @Volatile private var speakerUsingAlarmStream: Boolean = false
    @Volatile private var recheckRouteAfterRebuild: Boolean = false
    @Volatile private var resumeMusicAfterClick: Boolean = false

    // Lock-free SPSC ring buffers feeding the two URGENT_AUDIO writer threads
    private val speakerRing = LockFreeFloatRingBuffer(RING_CAPACITY_FLOATS)
    private val externalRing = LockFreeFloatRingBuffer(RING_CAPACITY_FLOATS)

    // Dynamic click-free circular delay line for Track 1 (Internal Speaker)
    private val delayRing = DynamicDelayRingBuffer(sampleRate = OUTPUT_SAMPLE_RATE, maxDelayMs = 550)
    private val resampler = PcmResampler(outputSampleRate = OUTPUT_SAMPLE_RATE)
    private val dsp = DualBusDspProcessor(sampleRate = OUTPUT_SAMPLE_RATE)

    // Control flags
    private val engineRunning = AtomicBoolean(false)
    private val playingFlag = AtomicBoolean(false)
    private val calibrationClickActive = AtomicBoolean(false)
    private val seekTargetMs = AtomicLong(-1L)
    private val fadeGainRef = AtomicReference(1.0f)
    private val focusDuckGainRef = AtomicReference(1.0f)
    private val replayGainLinearRef = AtomicReference(1.0f)
    @Volatile private var resumeOnFocusGain: Boolean = false
    private var duckJob: kotlinx.coroutines.Job? = null

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                animateFocusDuck(1.0f)
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    play()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                animateFocusDuck(0.25f)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (playingFlag.get()) {
                    resumeOnFocusGain = true
                    pause(abandonFocus = false)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocusGain = false
                if (playingFlag.get()) {
                    pause(abandonFocus = true)
                }
            }
        }
    }

    private val audioFocusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        .setAcceptsDelayedFocusGain(true)
        .setWillPauseWhenDucked(false)
        .setOnAudioFocusChangeListener(audioFocusListener)
        .build()

    private fun animateFocusDuck(targetGain: Float) {
        duckJob?.cancel()
        duckJob = engineScope.launch {
            val start = focusDuckGainRef.get()
            val steps = 10
            for (i in 1..steps) {
                val t = i.toFloat() / steps
                focusDuckGainRef.set((start + (targetGain - start) * t).coerceIn(0.05f, 1.0f))
                delay(18L)
            }
            focusDuckGainRef.set(targetGain.coerceIn(0.05f, 1.0f))
        }
    }

    private fun requestAudioFocus(): Boolean {
        val result = runCatching { audioManager.requestAudioFocus(audioFocusRequest) }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED || result == AudioManager.AUDIOFOCUS_REQUEST_DELAYED
    }

    private fun abandonAudioFocus() {
        runCatching { audioManager.abandonAudioFocusRequest(audioFocusRequest) }
    }

    // Current track metadata for decoder thread
    @Volatile private var currentUri: String = ""
    @Volatile private var currentDurationMs: Long = 0L
    @Volatile private var currentClaimedLossless: Boolean = false
    @Volatile private var trackVersion: Long = 0L

    // AudioTracks & writer threads
    private val speakerTrackLock = Any()
    @Volatile private var speakerTrack: AudioTrack? = null
    @Volatile private var externalTrack: AudioTrack? = null
    private var decoderThread: Thread? = null
    private var speakerWriterThread: Thread? = null
    private var externalWriterThread: Thread? = null

    // Discovered devices
    @Volatile private var internalSpeakerDevice: AudioDeviceInfo? = null
    @Volatile private var externalAudioDevice: AudioDeviceInfo? = null
    @Volatile private var preferredExternalDeviceId: Int? = null
    @Volatile var lastExternalAttachElapsedMs: Long = 0L
        private set

    // Callbacks
    var onTrackCompleted: (() -> Unit)? = null
    var onPlaybackError: ((String) -> Unit)? = null
    var onExternalDeviceChanged: ((deviceName: String, deviceAddress: String, connected: Boolean, isWiredOrUsb: Boolean) -> Unit)? = null

    fun hasLoadedTrack(): Boolean = currentUri.isNotBlank()

    // Pre-allocated decoder/DSP work buffers (zero allocations in steady state)
    private val decodedFloatScratch = FloatArray(16384)
    private val resampledStereo = FloatArray(16384)
    private val speakerBusBuf = FloatArray(16384)
    private val speakerDelayedBuf = FloatArray(16384)
    private val externalBusBuf = FloatArray(16384)
    private val fftBarsScratch = FloatArray(32)

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            val addedExt = addedDevices?.firstOrNull { isSupportedExternalType(it.type) }
            if (addedExt != null) {
                lastExternalAttachElapsedMs = SystemClock.elapsedRealtime()
            }
            // Never auto-pause when wired/USB-C earphones or Bluetooth devices connect
            refreshAudioDevices(notifyHotPlug = true)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            val prevDevice = externalAudioDevice
            val wasBluetooth = prevDevice != null && !isWiredOrUsbType(prevDevice.type)
            refreshAudioDevices(notifyHotPlug = true)
            // Only auto-pause if Bluetooth disconnected and no other external output remains
            if (wasBluetooth && externalAudioDevice == null && playingFlag.get()) {
                pause()
            }
        }
    }

    init {
        audioManager.registerAudioDeviceCallback(deviceCallback, null)
        refreshAudioDevices(notifyHotPlug = false)
        delayRing.setDelayMs(configRef.get().delayMs)
    }

    fun selectExternalDevice(deviceId: Int?) {
        preferredExternalDeviceId = deviceId
        configRef.updateAndGet { it.copy(selectedExternalDeviceId = deviceId) }
        refreshAudioDevices(notifyHotPlug = true)
    }

    fun updateConfig(config: DualAudioConfig) {
        val prev = configRef.getAndSet(config)
        val effectiveDelay = if (config.dualOutputModeEnabled) config.delayMs else 0
        if (prev.delayMs != config.delayMs || prev.dualOutputModeEnabled != config.dualOutputModeEnabled) {
            delayRing.setDelayMs(effectiveDelay)
            _diagnostics.update {
                it.copy(
                    appliedDelayMs = effectiveDelay,
                    dualOutputModeEnabled = config.dualOutputModeEnabled
                )
            }
        }
        if (prev.dualOutputModeEnabled != config.dualOutputModeEnabled) {
            if (!config.dualOutputModeEnabled) {
                duplicateRouteMuted = false
                externalRing.clear()
                runCatching { externalTrack?.pause(); externalTrack?.flush(); externalTrack?.setVolume(1.0f) }
            } else if (playingFlag.get() && externalAudioDevice != null) {
                runCatching { externalTrack?.play() }
            }
            rebindPreferredDevices()
            rebuildSpeakerTrackIfNeeded()
            refreshAudioDevices(notifyHotPlug = false)
        }
        if (prev.selectedExternalDeviceId != config.selectedExternalDeviceId) {
            preferredExternalDeviceId = config.selectedExternalDeviceId
            refreshAudioDevices(notifyHotPlug = true)
        }
        if (prev.externalRouteEnabled != config.externalRouteEnabled ||
            prev.speakerRouteEnabled != config.speakerRouteEnabled
        ) {
            rebindPreferredDevices()
        }
        if (prev.forceSpeakerSplitAlarmStream != config.forceSpeakerSplitAlarmStream) {
            rebuildSpeakerTrackIfNeeded()
        }
    }

    fun updateAbLoop(abLoop: AbLoopState) {
        abLoopRef.set(abLoop)
    }

    fun setFadeGain(gain: Float) {
        fadeGainRef.set(gain.coerceIn(0f, 1f))
    }

    fun setReplayGainDb(gainDb: Float) {
        val enabled = configRef.get().replayGainEnabled
        val linear = if (enabled) 10.0.pow(gainDb.coerceIn(-12f, 12f) / 20.0).toFloat() else 1.0f
        replayGainLinearRef.set(linear)
    }

    fun loadTrack(
        uri: String,
        durationMs: Long,
        replayGainDb: Float = 0f,
        claimedLossless: Boolean = false,
        autoPlay: Boolean = true,
        startPositionMs: Long = 0L
    ) {
        if (calibrationClickActive.get()) {
            stopCalibrationClick(restoreMusic = false)
        }
        currentUri = uri
        currentDurationMs = durationMs.coerceAtLeast(1000L)
        currentClaimedLossless = claimedLossless
        setReplayGainDb(replayGainDb)
        telemetry.durationMs.set(currentDurationMs)
        telemetry.positionMs.set(startPositionMs.coerceIn(0L, currentDurationMs))
        seekTargetMs.set(if (startPositionMs > 0L) startPositionMs else -1L)

        speakerRing.clear()
        externalRing.clear()
        delayRing.reset()
        resampler.reset()
        dsp.reset()
        trackVersion++

        ensureEngineStarted()
        if (autoPlay) play() else pause()
    }

    fun play() {
        if (calibrationClickActive.get()) {
            stopCalibrationClick(restoreMusic = false)
        }
        requestAudioFocus()
        focusDuckGainRef.set(1.0f)
        resumeOnFocusGain = false
        ensureEngineStarted()
        rebindPreferredDevices()
        playingFlag.set(true)
        _isPlaying.value = true
        synchronized(speakerTrackLock) {
            val spk = speakerTrack
            if (spk == null || spk.state != AudioTrack.STATE_INITIALIZED) {
                recoverSpeakerTrackMediaLocked(oldTrack = spk, startPlaying = true)
            } else {
                runCatching { spk.play() }
            }
        }
        if (configRef.get().dualOutputModeEnabled) {
            runCatching { externalTrack?.play() }
        } else {
            runCatching { externalTrack?.pause() }
        }
    }

    fun pause(abandonFocus: Boolean = true) {
        playingFlag.set(false)
        _isPlaying.value = false
        if (abandonFocus) {
            resumeOnFocusGain = false
            abandonAudioFocus()
        }
        if (!calibrationClickActive.get()) {
            synchronized(speakerTrackLock) {
                runCatching { speakerTrack?.pause() }
            }
            runCatching { externalTrack?.pause() }
        }
    }

    /**
     * Toggles the continuous 120 BPM Calibration Click (18 ms sharp transient every 500 ms)
     * routed through the live [delayRing] buffer so the user can fine-tune ±1 ms in real time by ear.
     */
    fun toggleCalibrationClick(): Boolean {
        return if (calibrationClickActive.get()) {
            stopCalibrationClick(restoreMusic = true)
            false
        } else {
            startCalibrationClick()
            true
        }
    }

    fun startCalibrationClick() {
        if (calibrationClickActive.get()) return
        resumeMusicAfterClick = playingFlag.get()
        if (resumeMusicAfterClick) {
            playingFlag.set(false)
            _isPlaying.value = false
        }
        ensureEngineStarted()
        rebindPreferredDevices()
        speakerRing.clear()
        externalRing.clear()
        delayRing.setDelayMs(configRef.get().delayMs)
        delayRing.reset()
        calibrationClickActive.set(true)
        _calibrationClickPlaying.value = true
        synchronized(speakerTrackLock) {
            val spk = speakerTrack
            if (spk == null || spk.state != AudioTrack.STATE_INITIALIZED) {
                recoverSpeakerTrackMediaLocked(oldTrack = spk, startPlaying = true)
            } else {
                runCatching { spk.play() }
            }
        }
        runCatching { externalTrack?.play() }
    }

    fun stopCalibrationClick(restoreMusic: Boolean = true) {
        if (!calibrationClickActive.getAndSet(false)) return
        _calibrationClickPlaying.value = false
        speakerRing.clear()
        externalRing.clear()
        if (restoreMusic && resumeMusicAfterClick) {
            resumeMusicAfterClick = false
            play()
        } else {
            resumeMusicAfterClick = false
            synchronized(speakerTrackLock) {
                runCatching { speakerTrack?.pause() }
            }
            runCatching { externalTrack?.pause() }
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceIn(0L, currentDurationMs.coerceAtLeast(1L))
        telemetry.positionMs.set(clamped)
        seekTargetMs.set(clamped)
        speakerRing.clear()
        externalRing.clear()
        delayRing.reset()
    }

    private fun isSupportedExternalType(type: Int): Boolean = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_HEARING_AID,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_LINE_ANALOG -> true
        else -> false
    }

    private fun isWiredOrUsbType(type: Int): Boolean = when (type) {
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_LINE_ANALOG -> true
        else -> false
    }

    private fun labelForExternalType(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
        AudioDeviceInfo.TYPE_BLE_HEADSET -> "BLE Audio"
        AudioDeviceInfo.TYPE_HEARING_AID -> "Hearing Aid / BT"
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> "USB-C / DAC Audio"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_LINE_ANALOG -> "Wired IEM / 3.5mm"
        else -> "None"
    }

    private fun deviceTypeConstantName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "TYPE_BUILTIN_SPEAKER"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "TYPE_BUILTIN_EARPIECE"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "TYPE_BLUETOOTH_A2DP"
        AudioDeviceInfo.TYPE_BLE_HEADSET -> "TYPE_BLE_HEADSET"
        AudioDeviceInfo.TYPE_HEARING_AID -> "TYPE_HEARING_AID"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "TYPE_USB_HEADSET"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "TYPE_USB_DEVICE"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "TYPE_WIRED_HEADSET"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "TYPE_WIRED_HEADPHONES"
        AudioDeviceInfo.TYPE_LINE_ANALOG -> "TYPE_LINE_ANALOG"
        else -> "TYPE_$type"
    }

    private fun formatDeviceDiag(dev: AudioDeviceInfo?, fallback: String = "None"): String {
        if (dev == null) return fallback
        val typeConst = deviceTypeConstantName(dev.type)
        val prod = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: labelForExternalType(dev.type)
        return "$typeConst ($prod • ID ${dev.id})"
    }

    /**
     * Duplicate-Route Safety Guard: checks routedDevice.id on both AudioTracks.
     * If Track 1 is actively playing audible sound AND Track 1 & Track 2 resolve to the exact
     * same hardware device ID, immediately mutes Track 2 so 2 overlapping audio copies NEVER
     * play out of the same speaker or IEM. Never mutes Track 2 when Track 1 is silent/dead/paused.
     */
    private fun evaluateDuplicateRouteGuard(
        ext: AudioTrack?,
        hasExternal: Boolean,
        wiredOrUsb: Boolean
    ): Pair<Boolean, String> {
        val cfg = configRef.get()
        if (!cfg.dualOutputModeEnabled || !hasExternal || ext == null) {
            if (duplicateRouteMuted) {
                duplicateRouteMuted = false
                runCatching { ext?.setVolume(1.0f) }
            }
            return false to ""
        }
        var spkInitialized = false
        var spkPlaying = false
        var spkId: Int? = null
        synchronized(speakerTrackLock) {
            val spk = speakerTrack
            if (spk != null) {
                spkInitialized = runCatching { spk.state == AudioTrack.STATE_INITIALIZED }.getOrDefault(false)
                if (spkInitialized) {
                    spkPlaying = runCatching { spk.playState == AudioTrack.PLAYSTATE_PLAYING }.getOrDefault(false)
                    spkId = runCatching { spk.routedDevice?.id }.getOrNull()
                }
            }
        }
        val extId = runCatching { ext.routedDevice?.id }.getOrNull()
        val same = shouldMuteDuplicateExternalRoute(
            hasExternal = hasExternal,
            speakerInitialized = spkInitialized,
            speakerPlaying = spkPlaying,
            engineActive = playingFlag.get() || calibrationClickActive.get(),
            speakerRouteEnabled = cfg.speakerRouteEnabled,
            speakerMuted = cfg.speakerMuted,
            speakerVolume = cfg.speakerVolume,
            speakerDeviceId = spkId,
            externalDeviceId = extId
        )
        if (same) {
            if (!duplicateRouteMuted) {
                duplicateRouteMuted = true
                runCatching { ext.setVolume(0f) }
            }
            val msg = if (cfg.forceSpeakerSplitAlarmStream && wiredOrUsb) {
                HARDWARE_HAL_ALARM_BLOCK_MESSAGE
            } else {
                "Same-device route detected (ID $spkId) — Track 2 muted to prevent echo"
            }
            return true to msg
        } else {
            if (duplicateRouteMuted) {
                duplicateRouteMuted = false
                runCatching { ext.setVolume(1.0f) }
            }
            return false to ""
        }
    }

    fun refreshAudioDevices(notifyHotPlug: Boolean = false) {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val builtIn = outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        val allExternalDevices = outputs.filter { isSupportedExternalType(it.type) }

        val selectedId = preferredExternalDeviceId
        val external = allExternalDevices.firstOrNull { it.id == selectedId }
            ?: allExternalDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
            ?: allExternalDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_HEARING_AID }
            ?: allExternalDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE }
            ?: allExternalDevices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_LINE_ANALOG
            }

        val prevId = externalAudioDevice?.id
        internalSpeakerDevice = builtIn
        externalAudioDevice = external
        rebindPreferredDevices()

        val externalModels = allExternalDevices.map { dev ->
            val typeLabel = labelForExternalType(dev.type)
            val name = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: typeLabel
            val addr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) dev.address.orEmpty() else ""
            ExternalAudioOutput(
                id = dev.id,
                name = name,
                address = addr,
                type = dev.type,
                typeLabel = typeLabel,
                isWiredOrUsb = isWiredOrUsbType(dev.type)
            )
        }

        val extType = external?.let { labelForExternalType(it.type) } ?: "None"
        val extName = external?.productName?.toString()?.takeIf { it.isNotBlank() }
            ?: if (external != null) extType else "No External Output"
        val extAddr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            external?.address.orEmpty()
        } else ""
        val wiredOrUsb = external != null && isWiredOrUsbType(external.type)

        val (actualSpkDev, spkPlaying) = synchronized(speakerTrackLock) {
            val spk = speakerTrack
            val dev = runCatching { spk?.routedDevice }.getOrNull()
            val playing = runCatching { spk?.state == AudioTrack.STATE_INITIALIZED && spk.playState == AudioTrack.PLAYSTATE_PLAYING }.getOrDefault(false)
            dev to playing
        }
        val actualExtDev = runCatching { externalTrack?.routedDevice }.getOrNull()
        val (sameDevice, sameDeviceMsg) = evaluateDuplicateRouteGuard(externalTrack, external != null, wiredOrUsb)
        val cfg = configRef.get()
        val dualEnabled = cfg.dualOutputModeEnabled
        val forceAlarm = dualEnabled && cfg.forceSpeakerSplitAlarmStream
        val halMismatch = dualEnabled && wiredOrUsb && spkPlaying && actualSpkDev != null &&
            actualSpkDev.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        val showHalBanner = halMismatch && !(sameDevice && forceAlarm)
        val halMessage = when {
            !showHalBanner -> ""
            forceAlarm -> HARDWARE_HAL_ALARM_BLOCK_MESSAGE
            else -> "Tablet Audio HAL Override Detected: Requested TYPE_BUILTIN_SPEAKER for Track 1, but Android routed it to ${formatDeviceDiag(actualSpkDev)} while $extType is plugged in. Enable 'Force Speaker Split Mode (Alarm Stream)' below to test bypassing media routing, or use Bluetooth A2DP."
        }
        val activeOutputLabel = when {
            dualEnabled && external != null -> "Dual: Speaker + $extName"
            actualSpkDev != null -> actualSpkDev.productName?.toString()?.takeIf { it.isNotBlank() }
                ?: labelForExternalType(actualSpkDev.type).takeIf { it != "None" }
                ?: "Internal Speakers"
            external != null -> extName
            else -> "Internal Speakers"
        }

        _diagnostics.update {
            it.copy(
                speakerRoutedName = actualSpkDev?.productName?.toString()
                    ?.takeIf { n -> n.isNotBlank() }
                    ?: builtIn?.productName?.toString()?.takeIf { n -> n.isNotBlank() }
                    ?: "Internal Tablet Speakers",
                externalRoutedName = extName,
                externalDeviceAddress = extAddr,
                externalConnected = external != null,
                externalDeviceTypeLabel = extType,
                isExternalWiredOrUsb = wiredOrUsb,
                availableExternalDevices = externalModels,
                speakerRequestedInfo = if (dualEnabled) formatDeviceDiag(builtIn, "TYPE_BUILTIN_SPEAKER (Unavailable)") else "System Auto-Route (Single Output)",
                speakerActualInfo = formatDeviceDiag(actualSpkDev, if (spkPlaying) "Unknown" else "Idle (press Play to verify)"),
                speakerActualType = actualSpkDev?.type ?: -1,
                speakerRoutedDeviceId = actualSpkDev?.id ?: -1,
                externalRequestedInfo = if (dualEnabled) formatDeviceDiag(external, "None") else "Single-Output Mode",
                externalActualInfo = if (dualEnabled && external != null) formatDeviceDiag(actualExtDev, "Idle (press Play to verify)") else "Idle",
                externalActualType = actualExtDev?.type ?: -1,
                externalRoutedDeviceId = actualExtDev?.id ?: -1,
                sameDeviceRouteDetected = sameDevice,
                sameDeviceRouteMessage = sameDeviceMsg,
                halBlocksWiredDualOutput = showHalBanner,
                halBlockBannerMessage = halMessage,
                isDualActive = dualEnabled && builtIn != null && external != null &&
                    !halMismatch && !sameDevice &&
                    cfg.speakerRouteEnabled && cfg.externalRouteEnabled,
                dualOutputModeEnabled = dualEnabled,
                activeOutputLabel = activeOutputLabel
            )
        }

        if (engineRunning.get()) {
            rebuildSpeakerTrackIfNeeded()
        }

        if (notifyHotPlug && external?.id != prevId) {
            onExternalDeviceChanged?.invoke(extName, extAddr, external != null, wiredOrUsb)
        }
    }

    private fun rebindPreferredDevices() {
        val dualEnabled = configRef.get().dualOutputModeEnabled
        synchronized(speakerTrackLock) {
            runCatching {
                val spk = speakerTrack
                if (spk != null && spk.state == AudioTrack.STATE_INITIALIZED) {
                    // Single-Output mode uses preferredDevice = null so Android routes seamlessly to IEM, USB DAC, BT, or Speaker
                    spk.preferredDevice = if (dualEnabled) internalSpeakerDevice else null
                }
            }
        }
        if (dualEnabled) {
            runCatching {
                val ext = externalTrack
                val extDev = externalAudioDevice
                if (ext != null && extDev != null) {
                    ext.preferredDevice = extDev
                }
            }
        }
    }

    /**
     * Must be called while holding [speakerTrackLock].
     * Releases any dead/uninitialized speaker track and creates a fresh USAGE_MEDIA + CONTENT_TYPE_MUSIC track.
     */
    private fun recoverSpeakerTrackMediaLocked(
        oldTrack: AudioTrack?,
        startPlaying: Boolean
    ): AudioTrack? {
        speakerUsingAlarmStream = false
        val prefDev = if (configRef.get().dualOutputModeEnabled) internalSpeakerDevice else null
        val next = runCatching {
            buildAudioTrack(
                preferredDevice = prefDev,
                usage = AudioAttributes.USAGE_MEDIA,
                contentType = AudioAttributes.CONTENT_TYPE_MUSIC
            )
        }.getOrNull()?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }
        speakerTrack = next
        if (oldTrack != null && oldTrack !== next) {
            runCatching { oldTrack.pause() }
            runCatching { oldTrack.flush() }
            runCatching { oldTrack.release() }
        }
        if (next != null && startPlaying) {
            runCatching { next.play() }
        }
        return next
    }

    private fun rebuildSpeakerTrackIfNeeded() {
        if (!engineRunning.get()) return
        val cfg = configRef.get()
        val extDev = externalAudioDevice
        val wiredOrUsb = extDev != null && isWiredOrUsbType(extDev.type)
        val wantAlarm = cfg.dualOutputModeEnabled && cfg.forceSpeakerSplitAlarmStream && wiredOrUsb
        val prefDev = if (cfg.dualOutputModeEnabled) internalSpeakerDevice else null
        var rebuilt = false

        synchronized(speakerTrackLock) {
            val cur = speakerTrack
            val curAlive = cur != null && runCatching { cur.state == AudioTrack.STATE_INITIALIZED }.getOrDefault(false)
            if (wantAlarm == speakerUsingAlarmStream && curAlive) {
                runCatching { cur?.preferredDevice = prefDev }
                return
            }

            val usage = if (wantAlarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_MEDIA
            val contentType = if (wantAlarm) AudioAttributes.CONTENT_TYPE_SONIFICATION else AudioAttributes.CONTENT_TYPE_MUSIC
            var next = runCatching { buildAudioTrack(prefDev, usage, contentType) }
                .getOrNull()
                ?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }
            var actualAlarm = wantAlarm

            // Auto-recover with standard USAGE_MEDIA if requested track (e.g. USAGE_ALARM) fails to initialize
            if (next == null) {
                actualAlarm = false
                next = runCatching {
                    buildAudioTrack(
                        preferredDevice = prefDev,
                        usage = AudioAttributes.USAGE_MEDIA,
                        contentType = AudioAttributes.CONTENT_TYPE_MUSIC
                    )
                }.getOrNull()?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }
            }

            speakerUsingAlarmStream = actualAlarm
            speakerTrack = next
            if (next != null && (playingFlag.get() || calibrationClickActive.get())) {
                runCatching { next.play() }
            }
            if (cur != null && cur !== next) {
                runCatching { cur.pause() }
                runCatching { cur.flush() }
                runCatching { cur.release() }
            }
            rebuilt = true
        }

        if (!rebuilt) return
        if (extDev != null) {
            runCatching { externalTrack?.preferredDevice = extDev }
        }

        // Immediately re-evaluate routedDevice & Track 2 mute state after AudioFlinger applies the new usage
        recheckRouteAfterRebuild = true
        engineScope.launch {
            delay(150L)
            refreshAudioDevices(notifyHotPlug = false)
        }
    }

    private fun buildAudioTrack(
        preferredDevice: AudioDeviceInfo?,
        usage: Int = AudioAttributes.USAGE_MEDIA,
        contentType: Int = AudioAttributes.CONTENT_TYPE_MUSIC
    ): AudioTrack {
        val minBytes = AudioTrack.getMinBufferSize(
            OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_FLOAT
        ).coerceAtLeast(8192)
        // At least 4 * minBufferSize (~150-180ms) for zero crackling
        val bufferBytes = maxOf(minBytes * 4, OUTPUT_SAMPLE_RATE * 2 * 4 * 160 / 1000)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(contentType)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(OUTPUT_SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(bufferBytes)
            .build()

        if (preferredDevice != null) {
            track.preferredDevice = preferredDevice
        }
        return track
    }

    @Synchronized
    private fun ensureEngineStarted() {
        if (engineRunning.get()) return
        engineRunning.set(true)

        val cfg = configRef.get()
        val wiredOrUsb = externalAudioDevice?.let { isWiredOrUsbType(it.type) } ?: false
        val wantAlarm = cfg.dualOutputModeEnabled && cfg.forceSpeakerSplitAlarmStream && wiredOrUsb
        val prefDev = if (cfg.dualOutputModeEnabled) internalSpeakerDevice else null
        synchronized(speakerTrackLock) {
            val spkUsage = if (wantAlarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_MEDIA
            val spkContent = if (wantAlarm) AudioAttributes.CONTENT_TYPE_SONIFICATION else AudioAttributes.CONTENT_TYPE_MUSIC
            var spk = runCatching { buildAudioTrack(prefDev, spkUsage, spkContent) }
                .getOrNull()
                ?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }
            if (spk == null) {
                speakerUsingAlarmStream = false
                spk = runCatching {
                    buildAudioTrack(
                        preferredDevice = prefDev,
                        usage = AudioAttributes.USAGE_MEDIA,
                        contentType = AudioAttributes.CONTENT_TYPE_MUSIC
                    )
                }.getOrNull()?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }
            } else {
                speakerUsingAlarmStream = wantAlarm
            }
            speakerTrack = spk
        }
        externalTrack = runCatching { buildAudioTrack(externalAudioDevice) }.getOrNull()

        // Dedicated URGENT_AUDIO writer thread 1: Internal Speaker (locked non-blocking writes + USAGE_MEDIA auto-recovery)
        speakerWriterThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val localBuf = FloatArray(CHUNK_FRAMES * 2)
            while (engineRunning.get()) {
                if (!playingFlag.get() && !calibrationClickActive.get()) {
                    try { Thread.sleep(15) } catch (_: InterruptedException) {}
                    continue
                }
                val read = speakerRing.read(localBuf, 0, localBuf.size)
                if (read > 0) {
                    // Final strict [-1.0f, 1.0f] safety clamp before AudioTrack.write()
                    for (i in 0 until read) {
                        val s = localBuf[i]
                        localBuf[i] = if (s.isFinite()) s.coerceIn(-1.0f, 1.0f) else 0f
                    }
                    var offset = 0
                    while (offset < read && engineRunning.get() && (playingFlag.get() || calibrationClickActive.get())) {
                        val written = synchronized(speakerTrackLock) {
                            var tr = speakerTrack
                            if (tr == null || tr.state != AudioTrack.STATE_INITIALIZED) {
                                tr = recoverSpeakerTrackMediaLocked(oldTrack = tr, startPlaying = true)
                            }
                            if (tr != null && tr.state == AudioTrack.STATE_INITIALIZED) {
                                if (tr.playState != AudioTrack.PLAYSTATE_PLAYING) {
                                    runCatching { tr.play() }
                                }
                                val w = runCatching {
                                    tr.write(localBuf, offset, read - offset, AudioTrack.WRITE_NON_BLOCKING)
                                }.getOrElse { AudioTrack.ERROR_DEAD_OBJECT }
                                if (w < 0) {
                                    // Track died or was invalidated — auto-recover with USAGE_MEDIA immediately
                                    val recovered = recoverSpeakerTrackMediaLocked(oldTrack = tr, startPlaying = true)
                                    if (recovered != null && recovered.state == AudioTrack.STATE_INITIALIZED) {
                                        runCatching {
                                            recovered.write(localBuf, offset, read - offset, AudioTrack.WRITE_NON_BLOCKING)
                                        }.getOrDefault(0)
                                    } else {
                                        0
                                    }
                                } else {
                                    w
                                }
                            } else {
                                0
                            }
                        }
                        if (written > 0) {
                            offset += written
                            if (recheckRouteAfterRebuild) {
                                recheckRouteAfterRebuild = false
                                engineScope.launch {
                                    delay(40L)
                                    refreshAudioDevices(notifyHotPlug = false)
                                }
                            }
                        } else {
                            try { Thread.sleep(2) } catch (_: InterruptedException) {}
                        }
                    }
                } else {
                    try { Thread.sleep(4) } catch (_: InterruptedException) {}
                }
            }
        }, "DualSync-SpeakerWriter").apply { isDaemon = true; start() }

        // Dedicated URGENT_AUDIO writer thread 2: External Bluetooth A2DP / BLE / USB / Wired (active only in Experimental Dual-Output Mode)
        externalWriterThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val localBuf = FloatArray(CHUNK_FRAMES * 2)
            while (engineRunning.get()) {
                val cfg = configRef.get()
                if (!cfg.dualOutputModeEnabled || (!playingFlag.get() && !calibrationClickActive.get())) {
                    try { Thread.sleep(20) } catch (_: InterruptedException) {}
                    continue
                }
                val read = externalRing.read(localBuf, 0, localBuf.size)
                if (read > 0) {
                    val tr = externalTrack
                    val hasExternal = externalAudioDevice != null && cfg.externalRouteEnabled
                    if (tr != null && hasExternal && tr.state == AudioTrack.STATE_INITIALIZED) {
                        // Duplicate-Route Safety Guard: never play 2 overlapping streams on the same hardware device ID
                        if (duplicateRouteMuted) {
                            localBuf.fill(0f, 0, read)
                        } else {
                            // Final strict [-1.0f, 1.0f] safety clamp before AudioTrack.write()
                            for (i in 0 until read) {
                                val s = localBuf[i]
                                localBuf[i] = if (s.isFinite()) s.coerceIn(-1.0f, 1.0f) else 0f
                            }
                        }
                        if (tr.playState != AudioTrack.PLAYSTATE_PLAYING) {
                            runCatching { tr.play() }
                        }
                        tr.write(localBuf, 0, read, AudioTrack.WRITE_BLOCKING)
                    } else {
                        // Drain quietly when no external device is connected so rings stay locked
                        try { Thread.sleep(8) } catch (_: InterruptedException) {}
                    }
                } else {
                    try { Thread.sleep(4) } catch (_: InterruptedException) {}
                }
            }
        }, "DualSync-ExternalWriter").apply { isDaemon = true; start() }

        // Dedicated Decoder & DSP Producer Thread
        decoderThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            runDecoderLoop()
        }, "DualSync-DecoderDSP").apply { isDaemon = true; start() }

        // Slow diagnostics & bounded adaptive drift monitor (never touches audio locks)
        engineScope.launch {
            val ts1 = AudioTimestamp()
            val ts2 = AudioTimestamp()
            while (isActive && engineRunning.get()) {
                delay(400L)
                val ext = externalTrack
                var driftMs = 0f
                var ok1 = false
                var actualSpkDev: AudioDeviceInfo? = null
                var spkPlaying = false
                var spkUnderruns = 0
                synchronized(speakerTrackLock) {
                    val spk = speakerTrack
                    if (spk != null && runCatching { spk.state == AudioTrack.STATE_INITIALIZED }.getOrDefault(false)) {
                        if (playingFlag.get() && configRef.get().driftCompEnabled && ext != null && externalAudioDevice != null) {
                            ok1 = runCatching { spk.getTimestamp(ts1) }.getOrDefault(false)
                        }
                        actualSpkDev = runCatching { spk.routedDevice }.getOrNull()
                        spkPlaying = runCatching { spk.playState == AudioTrack.PLAYSTATE_PLAYING }.getOrDefault(false)
                        spkUnderruns = runCatching { spk.underrunCount }.getOrDefault(0)
                    }
                }
                if (ok1 && ext != null && externalAudioDevice != null) {
                    val ok2 = runCatching { ext.getTimestamp(ts2) }.getOrDefault(false)
                    if (ok2 && ts1.nanoTime > 0 && ts2.nanoTime > 0) {
                        val deltaFrames = (ts1.framePosition - ts2.framePosition)
                        val expectedDelayFrames = DynamicDelayRingBuffer.calculateDelayFrames(
                            configRef.get().delayMs,
                            OUTPUT_SAMPLE_RATE
                        )
                        val rawDriftMs = ((deltaFrames + expectedDelayFrames) * 1000f / OUTPUT_SAMPLE_RATE)
                        driftMs = rawDriftMs.coerceIn(-12f, 12f)
                        val trimFrames = ((driftMs * 0.12f) * OUTPUT_SAMPLE_RATE / 1000f).toInt().coerceIn(-96, 96)
                        delayRing.setDelayMs(configRef.get().delayMs, trimFrames)
                    }
                }
                val actualExtDev = runCatching { ext?.routedDevice }.getOrNull()
                val cfgNow = configRef.get()
                val dualEnabled = cfgNow.dualOutputModeEnabled
                val extDev = externalAudioDevice
                val wiredOrUsb = extDev != null && isWiredOrUsbType(extDev.type)
                val (sameDevice, sameDeviceMsg) = evaluateDuplicateRouteGuard(ext, extDev != null, wiredOrUsb)
                val forceAlarm = dualEnabled && cfgNow.forceSpeakerSplitAlarmStream
                val halMismatch = dualEnabled && wiredOrUsb && spkPlaying && actualSpkDev != null &&
                    actualSpkDev!!.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                val showHalBanner = halMismatch && !(sameDevice && forceAlarm)
                val halMessage = when {
                    !showHalBanner -> ""
                    forceAlarm -> HARDWARE_HAL_ALARM_BLOCK_MESSAGE
                    else -> "Tablet Audio HAL Override Detected: Requested TYPE_BUILTIN_SPEAKER for Track 1, but Android routed it to ${formatDeviceDiag(actualSpkDev)} while ${labelForExternalType(extDev!!.type)} is plugged in. Toggle 'Force Speaker Split Mode (Alarm Stream)' below or use Bluetooth A2DP."
                }

                val routedSpk = actualSpkDev?.productName?.toString()?.takeIf { it.isNotBlank() }
                val routedExt = actualExtDev?.productName?.toString()?.takeIf { it.isNotBlank() }
                val activeLabel = when {
                    dualEnabled && extDev != null -> "Dual: Speaker + ${routedExt ?: labelForExternalType(extDev.type)}"
                    actualSpkDev != null -> routedSpk ?: labelForExternalType(actualSpkDev!!.type).takeIf { it != "None" } ?: "Internal Speakers"
                    extDev != null -> labelForExternalType(extDev.type)
                    else -> "Internal Speakers"
                }
                _diagnostics.update { cur ->
                    cur.copy(
                        speakerRoutedName = routedSpk ?: cur.speakerRoutedName,
                        externalRoutedName = if (extDev != null) (routedExt ?: cur.externalRoutedName) else "No External Output",
                        speakerRequestedInfo = if (dualEnabled) formatDeviceDiag(internalSpeakerDevice, "TYPE_BUILTIN_SPEAKER (Unavailable)") else "System Auto-Route (Single Output)",
                        speakerActualInfo = formatDeviceDiag(actualSpkDev, if (spkPlaying) "Unknown" else "Idle (press Play to verify)"),
                        speakerActualType = actualSpkDev?.type ?: -1,
                        speakerRoutedDeviceId = actualSpkDev?.id ?: -1,
                        externalRequestedInfo = if (dualEnabled) formatDeviceDiag(extDev, "None") else "Single-Output Mode",
                        externalActualInfo = if (dualEnabled && extDev != null) formatDeviceDiag(actualExtDev, if (spkPlaying) "Pending" else "Idle (press Play to verify)") else "Idle",
                        externalActualType = actualExtDev?.type ?: -1,
                        externalRoutedDeviceId = actualExtDev?.id ?: -1,
                        sameDeviceRouteDetected = sameDevice,
                        sameDeviceRouteMessage = sameDeviceMsg,
                        halBlocksWiredDualOutput = showHalBanner,
                        halBlockBannerMessage = halMessage,
                        isDualActive = dualEnabled && internalSpeakerDevice != null && extDev != null && !halMismatch && !sameDevice &&
                            cfgNow.speakerRouteEnabled && cfgNow.externalRouteEnabled,
                        dualOutputModeEnabled = dualEnabled,
                        activeOutputLabel = activeLabel,
                        speakerUnderruns = spkUnderruns,
                        externalUnderruns = runCatching { ext?.underrunCount ?: 0 }.getOrDefault(0),
                        measuredDriftMs = if (dualEnabled) driftMs else 0f,
                        peakLimiterGainDb = dsp.peakLimiterReductionDb
                    )
                }
            }
        }
    }

    private fun runDecoderLoop() {
        while (engineRunning.get()) {
            if (calibrationClickActive.get()) {
                runCalibrationClickLoop()
                continue
            }
            val uri = currentUri
            val version = trackVersion
            if (uri.isBlank()) {
                try { Thread.sleep(25) } catch (_: InterruptedException) {}
                continue
            }

            if (BuiltInSynthSource.isBuiltInUri(uri)) {
                playBuiltInSynthTrack(uri, version)
            } else {
                playMediaCodecTrack(uri, version)
            }
        }
    }

    /**
     * Generates a continuous 120 BPM metronome click (18 ms sharp transient every 500 ms)
     * routed directly through the live crossfading [delayRing] buffer so ±1 ms nudges and slider
     * drags update Speaker vs External alignment in real time without clicks or track restarts.
     */
    private fun runCalibrationClickLoop() {
        val clickMono = FftAnalyzer.generateTestClick(sampleRate = OUTPUT_SAMPLE_RATE, durationMs = 18)
        val periodFrames = (OUTPUT_SAMPLE_RATE * 500L / 1000L).toInt() // 500 ms = 120 BPM
        var phaseFrame = 0

        while (engineRunning.get() && calibrationClickActive.get()) {
            if (speakerRing.availableToWrite() < CHUNK_FRAMES * 2 ||
                (externalAudioDevice != null && externalRing.availableToWrite() < CHUNK_FRAMES * 2)
            ) {
                try { Thread.sleep(4) } catch (_: InterruptedException) {}
                continue
            }
            val cfg = configRef.get()
            val spkGain = if (cfg.speakerMuted || !cfg.speakerRouteEnabled) 0f else cfg.speakerVolume.coerceIn(0f, 1.0f)
            val extGain = if (cfg.soundbarMuted || !cfg.externalRouteEnabled) 0f else cfg.soundbarVolume.coerceIn(0f, 1.0f)

            for (f in 0 until CHUNK_FRAMES) {
                val base = if (phaseFrame < clickMono.size) clickMono[phaseFrame] else 0f
                val spkSample = (base * spkGain).coerceIn(-1.0f, 1.0f)
                val extSample = (base * extGain).coerceIn(-1.0f, 1.0f)
                val idx = f shl 1
                speakerBusBuf[idx] = spkSample
                speakerBusBuf[idx + 1] = spkSample
                externalBusBuf[idx] = extSample
                externalBusBuf[idx + 1] = extSample
                phaseFrame++
                if (phaseFrame >= periodFrames) phaseFrame = 0
            }

            // Route Track 1 through live crossfading delay buffer so ±1 ms nudges take effect smoothly in 10 ms
            delayRing.processInterleaved(speakerBusBuf, speakerDelayedBuf, CHUNK_FRAMES)

            val floats = CHUNK_FRAMES * 2
            speakerRing.write(speakerDelayedBuf, 0, floats)
            if (externalAudioDevice != null && cfg.externalRouteEnabled) {
                externalRing.write(externalBusBuf, 0, floats)
            }
        }
    }

    private fun playBuiltInSynthTrack(uri: String, version: Long) {
        val spec = BuiltInSynthSource.specForUri(uri) ?: return
        val totalFrames = (spec.durationMs * OUTPUT_SAMPLE_RATE) / 1000L
        var frameCursor = (telemetry.positionMs.get() * OUTPUT_SAMPLE_RATE) / 1000L
        var genomeComputed = false

        _diagnostics.update {
            it.copy(
                sourceSampleRateHz = OUTPUT_SAMPLE_RATE,
                outputSampleRateHz = OUTPUT_SAMPLE_RATE,
                sourceChannels = 2,
                resamplerRatio = 1.0f
            )
        }

        while (engineRunning.get() && trackVersion == version) {
            if (calibrationClickActive.get()) {
                runCalibrationClickLoop()
                continue
            }
            val seekMs = seekTargetMs.getAndSet(-1L)
            if (seekMs >= 0L) {
                frameCursor = (seekMs * OUTPUT_SAMPLE_RATE) / 1000L
            }

            if (!playingFlag.get()) {
                try { Thread.sleep(16) } catch (_: InterruptedException) {}
                continue
            }

            // Wait for ring buffer headroom without busy spinning
            val dualActive = configRef.get().dualOutputModeEnabled && externalAudioDevice != null
            if (speakerRing.availableToWrite() < CHUNK_FRAMES * 2 ||
                (dualActive && externalRing.availableToWrite() < CHUNK_FRAMES * 2)
            ) {
                try { Thread.sleep(4) } catch (_: InterruptedException) {}
                continue
            }

            val config = configRef.get()
            val moodSpeed = if (config.moodDspMode != MoodDspMode.OFF) config.moodDspMode.speedRatio else 1.0f
            val speed = (config.playbackSpeed * moodSpeed).coerceIn(0.5f, 2.0f)
            val renderCount = CHUNK_FRAMES
            BuiltInSynthSource.renderFrames(
                trackId = spec.id,
                startFrame = frameCursor,
                outStereo = decodedFloatScratch,
                frameCount = renderCount,
                sampleRate = OUTPUT_SAMPLE_RATE
            )

            val outFrames = resampler.resample(
                input = decodedFloatScratch,
                inputFrames = renderCount,
                inputSampleRate = OUTPUT_SAMPLE_RATE,
                inputChannels = 2,
                outputStereo = resampledStereo,
                speedMultiplier = speed
            )

            if (!genomeComputed && outFrames >= 512) {
                genomeComputed = true
                val g = FftAnalyzer.analyzeAudioGenome(
                    resampledStereo,
                    outFrames,
                    OUTPUT_SAMPLE_RATE,
                    claimedLossless = true
                ).copy(estimatedBpm = spec.bpm, musicalKey = spec.musicalKey)
                telemetry.updateGenome(g)
            }

            pushProcessedFrames(resampledStereo, outFrames, config)

            frameCursor += renderCount
            val rawPosMs = (frameCursor * 1000L) / OUTPUT_SAMPLE_RATE
            val bufferedMs = computeCurrentBufferedLatencyMs(config)
            val posMs = (rawPosMs - bufferedMs).coerceIn(0L, spec.durationMs)
            telemetry.positionMs.set(posMs)

            // A-B Loop check
            val ab = abLoopRef.get()
            if (ab.enabled && ab.endMs > ab.startMs + 500L && posMs >= ab.endMs) {
                frameCursor = (ab.startMs * OUTPUT_SAMPLE_RATE) / 1000L
                telemetry.positionMs.set(ab.startMs)
            } else if (frameCursor >= totalFrames) {
                onTrackCompleted?.invoke()
                break
            }
        }
    }

    private fun computeCurrentBufferedLatencyMs(config: DualAudioConfig): Long {
        val ringFrames = speakerRing.availableToRead() / 2
        val delayFrames = if (config.dualOutputModeEnabled) {
            DynamicDelayRingBuffer.calculateDelayFrames(config.delayMs, OUTPUT_SAMPLE_RATE)
        } else {
            0
        }
        val audioTrackBufferLatencyMs = 80L
        return ((ringFrames + delayFrames) * 1000L / OUTPUT_SAMPLE_RATE) + audioTrackBufferLatencyMs
    }

    private fun playMediaCodecTrack(uriString: String, version: Long) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            when {
                uriString.startsWith("file://") -> {
                    val localPath = Uri.parse(uriString).path
                    if (!localPath.isNullOrBlank()) {
                        extractor.setDataSource(localPath)
                    } else {
                        extractor.setDataSource(context, Uri.parse(uriString), null)
                    }
                }
                uriString.startsWith("http://") || uriString.startsWith("https://") -> {
                    extractor.setDataSource(
                        uriString,
                        mapOf(
                            "User-Agent" to "Mozilla/5.0 (Linux; Android 15; Tablet) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36",
                            "Accept" to "*/*"
                        )
                    )
                }
                else -> {
                    extractor.setDataSource(context, Uri.parse(uriString), null)
                }
            }
            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inputFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || inputFormat == null) {
                Log.e(TAG, "No audio track found in $uriString")
                onTrackCompleted?.invoke()
                return
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)!!
            var decodedSampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var decodedChannels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
            if (inputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                pcmEncoding = inputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
            }

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputEos = false
            var outputEos = false
            var genomeComputed = false
            val genomeSampleBuf = FloatArray(4096)
            var genomeCollectedFrames = 0
            // Cumulative decoded frames fallback so VBR MP3s with stalling PTS never freeze lyrics
            var baseSeekAnchorMs = telemetry.positionMs.get().coerceAtLeast(0L)
            var cumulativeDecodedFrames = 0L
            var lastPtsMs = -1L

            _diagnostics.update {
                it.copy(
                    sourceSampleRateHz = decodedSampleRate,
                    outputSampleRateHz = OUTPUT_SAMPLE_RATE,
                    sourceChannels = decodedChannels,
                    resamplerRatio = decodedSampleRate.toFloat() / OUTPUT_SAMPLE_RATE.toFloat()
                )
            }

            while (engineRunning.get() && trackVersion == version && !outputEos) {
                if (calibrationClickActive.get()) {
                    runCalibrationClickLoop()
                    continue
                }
                val seekMs = seekTargetMs.getAndSet(-1L)
                if (seekMs >= 0L) {
                    extractor.seekTo(seekMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    codec.flush()
                    resampler.reset()
                    baseSeekAnchorMs = seekMs
                    cumulativeDecodedFrames = 0L
                    lastPtsMs = seekMs
                    inputEos = false
                    outputEos = false
                }

                if (!playingFlag.get()) {
                    try { Thread.sleep(16) } catch (_: InterruptedException) {}
                    continue
                }

                if (speakerRing.availableToWrite() < CHUNK_FRAMES * 4) {
                    try { Thread.sleep(4) } catch (_: InterruptedException) {}
                    continue
                }

                if (!inputEos) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEos = true
                        } else {
                            val pts = extractor.sampleTime
                            codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        // CRITICAL: Read real decoded sample rate & channels here to prevent 48 kHz speed bug
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            decodedSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            decodedChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                        _diagnostics.update {
                            it.copy(
                                sourceSampleRateHz = decodedSampleRate,
                                outputSampleRateHz = OUTPUT_SAMPLE_RATE,
                                sourceChannels = decodedChannels,
                                resamplerRatio = decodedSampleRate.toFloat() / OUTPUT_SAMPLE_RATE.toFloat()
                            )
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            outBuf.order(ByteOrder.LITTLE_ENDIAN)

                            val decodedFrames = convertByteBufferToFloat(
                                outBuf,
                                bufferInfo.size,
                                pcmEncoding,
                                decodedChannels,
                                decodedFloatScratch
                            )

                            val config = configRef.get()
                            val moodSpeed = if (config.moodDspMode != MoodDspMode.OFF) config.moodDspMode.speedRatio else 1.0f
                            val speed = (config.playbackSpeed * moodSpeed).coerceIn(0.5f, 2.0f)
                            val resampledFrames = resampler.resample(
                                input = decodedFloatScratch,
                                inputFrames = decodedFrames,
                                inputSampleRate = decodedSampleRate,
                                inputChannels = decodedChannels,
                                outputStereo = resampledStereo,
                                speedMultiplier = speed
                            )

                            if (!genomeComputed && resampledFrames > 0) {
                                val toCopy = minOf(resampledFrames, 2048 - genomeCollectedFrames)
                                System.arraycopy(resampledStereo, 0, genomeSampleBuf, genomeCollectedFrames * 2, toCopy * 2)
                                genomeCollectedFrames += toCopy
                                if (genomeCollectedFrames >= 2048) {
                                    genomeComputed = true
                                    telemetry.updateGenome(
                                        FftAnalyzer.analyzeAudioGenome(
                                            genomeSampleBuf,
                                            genomeCollectedFrames,
                                            OUTPUT_SAMPLE_RATE,
                                            currentClaimedLossless
                                        )
                                    )
                                }
                            }

                            if (resampledFrames > 0) {
                                pushProcessedFrames(resampledStereo, resampledFrames, config)
                            }

                            // Monotonic decoded clock + ring/delay buffer subtraction so lyrics match AUDIBLE sound
                            cumulativeDecodedFrames += decodedFrames.toLong()
                            val monotonicMs = baseSeekAnchorMs +
                                (cumulativeDecodedFrames * 1000L) / decodedSampleRate.coerceAtLeast(8000)
                            val ptsMs = (bufferInfo.presentationTimeUs / 1000L)
                            val decodedPosMs = if (ptsMs > 0L && (lastPtsMs < 0L || (ptsMs > lastPtsMs && abs(ptsMs - monotonicMs) < 2500L))) {
                                lastPtsMs = ptsMs
                                ptsMs
                            } else {
                                monotonicMs
                            }
                            val bufferedMs = computeCurrentBufferedLatencyMs(config)
                            val audiblePosMs = (decodedPosMs - bufferedMs).coerceIn(0L, currentDurationMs)
                            telemetry.positionMs.set(audiblePosMs)

                            val ab = abLoopRef.get()
                            if (ab.enabled && ab.endMs > ab.startMs + 500L && audiblePosMs >= ab.endMs) {
                                seekTargetMs.set(ab.startMs)
                            }
                        }

                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputEos = true
                        }
                    }
                }
            }

            if (outputEos && trackVersion == version && engineRunning.get()) {
                onTrackCompleted?.invoke()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Decoder error for $uriString", e)
            if (trackVersion == version && engineRunning.get()) {
                onPlaybackError?.invoke("Audio decoder failed: ${e.localizedMessage ?: e.javaClass.simpleName}")
                pause()
            }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun convertByteBufferToFloat(
        buf: java.nio.ByteBuffer,
        sizeBytes: Int,
        pcmEncoding: Int,
        channels: Int,
        dst: FloatArray
    ): Int {
        val ch = channels.coerceAtLeast(1)
        return when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val totalFloats = minOf(sizeBytes / 4, dst.size)
                buf.asFloatBuffer().get(dst, 0, totalFloats)
                totalFloats / ch
            }
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                val totalSamples = minOf(sizeBytes / 3, dst.size)
                for (i in 0 until totalSamples) {
                    val b0 = buf.get().toInt() and 0xFF
                    val b1 = buf.get().toInt() and 0xFF
                    val b2 = buf.get().toInt()
                    val v = (b2 shl 16) or (b1 shl 8) or b0
                    dst[i] = v / 8388608f
                }
                totalSamples / ch
            }
            AudioFormat.ENCODING_PCM_32BIT -> {
                val totalSamples = minOf(sizeBytes / 4, dst.size)
                val ib = buf.asIntBuffer()
                for (i in 0 until totalSamples) {
                    dst[i] = ib.get(i) / 2147483648f
                }
                totalSamples / ch
            }
            else -> {
                // Standard 16-bit PCM
                val totalSamples = minOf(sizeBytes / 2, dst.size)
                val sb = buf.asShortBuffer()
                for (i in 0 until totalSamples) {
                    dst[i] = sb.get(i) / 32768f
                }
                totalSamples / ch
            }
        }
    }

    private fun pushProcessedFrames(stereoPcm: FloatArray, frameCount: Int, config: DualAudioConfig) {
        val combinedFade = (fadeGainRef.get() * focusDuckGainRef.get()).coerceIn(0f, 1f)
        dsp.processDualBus(
            sourceStereo = stereoPcm,
            speakerOut = speakerBusBuf,
            soundbarOut = externalBusBuf,
            frameCount = frameCount,
            config = config,
            replayGainLinear = replayGainLinearRef.get(),
            fadeGain = combinedFade
        )

        val totalFloats = frameCount shl 1
        if (config.dualOutputModeEnabled) {
            // Dual-Output Mode: delay Track 1 smoothly to match Bluetooth A2DP latency and feed Track 2
            delayRing.processInterleaved(speakerBusBuf, speakerDelayedBuf, frameCount)

            var off1 = 0
            while (off1 < totalFloats && engineRunning.get()) {
                val written = speakerRing.write(speakerDelayedBuf, off1, totalFloats - off1)
                if (written == 0) try { Thread.sleep(2) } catch (_: InterruptedException) {}
                off1 += written
            }

            if (externalAudioDevice != null && config.externalRouteEnabled) {
                var off2 = 0
                while (off2 < totalFloats && engineRunning.get()) {
                    val written = externalRing.write(externalBusBuf, off2, totalFloats - off2)
                    if (written == 0) try { Thread.sleep(2) } catch (_: InterruptedException) {}
                    off2 += written
                }
            }
        } else {
            // Standard Single-Output Mode: pure 32-bit float direct path (zero sync delay, zero HAL conflicts)
            var off1 = 0
            while (off1 < totalFloats && engineRunning.get()) {
                val written = speakerRing.write(speakerBusBuf, off1, totalFloats - off1)
                if (written == 0) try { Thread.sleep(2) } catch (_: InterruptedException) {}
                off1 += written
            }
        }

        // Update isolated leaf telemetry (spectrum, waveform, RMS, spectrogram)
        updateTelemetrySnapshot(stereoPcm, frameCount)
    }

    private var telemetryCounter = 0
    private fun updateTelemetrySnapshot(stereoPcm: FloatArray, frameCount: Int) {
        telemetryCounter++
        if (telemetryCounter % 2 != 0) return

        val waveLen = minOf(128, frameCount)
        val wL = FloatArray(128)
        val wR = FloatArray(128)
        var energySum = 0f
        for (i in 0 until waveLen) {
            val l = stereoPcm[i shl 1]
            val r = stereoPcm[(i shl 1) + 1]
            wL[i] = l
            wR[i] = r
            energySum += abs(l) + abs(r)
        }
        telemetry.waveformL = wL
        telemetry.waveformR = wR
        val rms = (energySum / (waveLen * 2f)).coerceIn(0f, 1f)
        val prevRms = telemetry.rmsLevel
        telemetry.rmsLevel = prevRms * 0.65f + rms * 0.35f
        telemetry.speakerRms = dsp.speakerBusRms
        telemetry.externalRms = if (duplicateRouteMuted) 0f else dsp.soundbarBusRms
        telemetry.beatPulse = if (rms > prevRms * 1.25f) rms.coerceIn(0f, 1f) else (telemetry.beatPulse * 0.85f)

        FftAnalyzer.computeSpectrumBars(stereoPcm, frameCount, fftBarsScratch)
        telemetry.spectrumBars = fftBarsScratch.copyOf()
        telemetry.pushSpectrogramColumn(fftBarsScratch)
    }

    private data class MicRecorderHandle(
        val recorder: AudioRecord,
        val isFloatEncoding: Boolean,
        val aec: AcousticEchoCanceler?,
        val ns: NoiseSuppressor?
    ) {
        fun releaseAll() {
            runCatching { aec?.release() }
            runCatching { ns?.release() }
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }
    }

    /**
     * Builds a reliable 48,000 Hz PCM AudioRecord on Lenovo / MediaTek hardware using
     * MIC -> VOICE_RECOGNITION -> CAMCORDER, with AcousticEchoCanceler & NoiseSuppressor
     * explicitly disabled if attached so chirps are never cancelled or smeared.
     */
    @SuppressLint("MissingPermission")
    private fun createReliableMicRecorder(sampleRate: Int): MicRecorderHandle? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.CAMCORDER
        )

        fun wrapAndDisableFx(rec: AudioRecord, isFloat: Boolean): MicRecorderHandle {
            val sessionId = rec.audioSessionId
            val aec = if (AcousticEchoCanceler.isAvailable()) {
                runCatching {
                    AcousticEchoCanceler.create(sessionId)?.apply { enabled = false }
                }.getOrNull()
            } else null
            val ns = if (NoiseSuppressor.isAvailable()) {
                runCatching {
                    NoiseSuppressor.create(sessionId)?.apply { enabled = false }
                }.getOrNull()
            } else null
            return MicRecorderHandle(rec, isFloat, aec, ns)
        }

        val minFloat = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_FLOAT
        ).coerceAtLeast(8192)
        for (src in sources) {
            val rec = runCatching {
                AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_FLOAT,
                    minFloat * 2
                )
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return wrapAndDisableFx(rec, isFloat = true)
            }
            rec?.release()
        }

        val min16 = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(8192)
        for (src in sources) {
            val rec = runCatching {
                AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    min16 * 2
                )
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return wrapAndDisableFx(rec, isFloat = false)
            }
            rec?.release()
        }
        return null
    }

    /**
     * Synchronous Dual-Stream Chirp Calibration:
     * 1. Generates one 80 ms linear chirp (`1200 Hz -> 4800 Hz`, 48 kHz, 0.85 amp, 5 ms cosine fade-in/out).
     * 2. Pre-allocates two identical-length `1650 ms` stereo PCM buffers (`t1Stream`, `t2Stream`):
     *    - `t1Stream`: chirp starts at `350 ms` (frame 16,800)
     *    - `t2Stream`: identical chirp starts at `850 ms` (frame 40,800 — exact 500 ms scheduled gap
     *      while keeping Bluetooth A2DP continuously awake)
     * 3. Records `2200 ms` mono at 48 kHz via `MIC`/`VOICE_RECOGNITION`/`CAMCORDER` (never `UNPROCESSED`),
     *    starts `t1.play()` and `t2.play()` together, and writes `t1Stream` and `t2Stream` simultaneously
     *    on two `THREAD_PRIORITY_URGENT_AUDIO` threads in 1920-sample chunks.
     * 4. Runs FFT cross-correlation (`S[k] * conj(T[k])`), finds `peak1Idx` in `[0..650 ms]` and
     *    `peak2Idx` in `[peak1Idx + 430 ms .. peak1Idx + 1050 ms]`, computes `rmsNoise` excluding ±50 ms
     *    around both peaks, and computes `measuredDelayMs = (((peak2Idx - peak1Idx)*1000.0/48000.0) - 500.0)`.
     * 5. Runs 2 passes (or 3 passes if confidence < 60%) and applies the median delay immediately.
     */
    @SuppressLint("MissingPermission")
    suspend fun runMicAutoSync(): AutoSyncResult = withContext(Dispatchers.IO) {
        val prevDelayMs = configRef.get().delayMs
        val extDevice = externalAudioDevice
        if (extDevice == null) {
            _autoSyncLiveStatus.value = "Connect Bluetooth soundbar first"
            return@withContext AutoSyncResult(
                measuredDelayMs = prevDelayMs,
                confidencePercent = 0,
                peakRatio = 0f,
                statusMessage = "Connect Bluetooth soundbar first",
                succeeded = false
            )
        }
        val hasMicPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMicPerm) {
            _autoSyncLiveStatus.value = "Microphone permission required"
            return@withContext AutoSyncResult(
                measuredDelayMs = prevDelayMs,
                confidencePercent = 0,
                peakRatio = 0f,
                statusMessage = "Grant Microphone permission (RECORD_AUDIO) to run Auto-Sync.",
                succeeded = false
            )
        }

        if (calibrationClickActive.get()) {
            stopCalibrationClick(restoreMusic = false)
        }
        val wasPlaying = playingFlag.get()
        if (wasPlaying) pause()
        delayRing.setDelayMs(0)
        delayRing.reset()
        _autoSyncLiveStatus.value = "Preparing Synchronous Dual-Stream Auto-Sync…"
        _autoSyncMicDb.value = -60f
        delay(120)

        val sr = OUTPUT_SAMPLE_RATE
        val chirp80ms = FftAnalyzer.generateSyncChirp80ms(
            sampleRate = sr,
            durationMs = 80,
            fStartHz = 1200.0,
            fEndHz = 4800.0,
            amplitude = 0.85f,
            fadeMs = 5
        )

        // Two identical-length 1650 ms stereo PCM buffers filled with zeros
        val totalPlayFrames = ((sr.toLong() * 1650L) / 1000L).toInt() // 79,200 frames
        val t1Stream = FloatArray(totalPlayFrames * 2)
        val t2Stream = FloatArray(totalPlayFrames * 2)

        val t1StartFrame = ((sr.toLong() * 350L) / 1000L).toInt() // frame 16,800
        val t2StartFrame = ((sr.toLong() * 850L) / 1000L).toInt() // frame 40,800 (+500 ms scheduled gap)

        for (i in chirp80ms.indices) {
            val s = chirp80ms[i].coerceIn(-1.0f, 1.0f)
            val f1 = t1StartFrame + i
            if (f1 < totalPlayFrames) {
                t1Stream[f1 shl 1] = s
                t1Stream[(f1 shl 1) + 1] = s
            }
            val f2 = t2StartFrame + i
            if (f2 < totalPlayFrames) {
                t2Stream[f2 shl 1] = s
                t2Stream[(f2 shl 1) + 1] = s
            }
        }

        val totalRecordSamples = ((sr.toLong() * 2200L) / 1000L).toInt() // 2200 ms mono @ 48 kHz
        val chunkFloats = 1920 // 1920-sample stereo chunks

        suspend fun runSinglePass(passIndex: Int, totalTargetPasses: Int): AutoSyncResult {
            val recorded = FloatArray(totalRecordSamples)
            val handle = createReliableMicRecorder(sr)
                ?: return AutoSyncResult(
                    measuredDelayMs = prevDelayMs,
                    confidencePercent = 0,
                    peakRatio = 0f,
                    statusMessage = "Microphone unavailable on this device.",
                    succeeded = false
                )

            val t1 = buildAudioTrack(internalSpeakerDevice)
            val t2 = buildAudioTrack(extDevice) // STRICT: never falls back to internal speaker
            val startGate = java.util.concurrent.CountDownLatch(1)

            val writer1 = Thread({
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
                try {
                    startGate.await()
                    t1.play()
                    var offset = 0
                    while (offset < t1Stream.size) {
                        val count = minOf(chunkFloats, t1Stream.size - offset)
                        val written = t1.write(t1Stream, offset, count, AudioTrack.WRITE_BLOCKING)
                        if (written <= 0) break
                        offset += written
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Auto-Sync T1 writer error", e)
                }
            }, "DualSync-CalWriterT1")

            val writer2 = Thread({
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
                try {
                    startGate.await()
                    t2.play()
                    var offset = 0
                    while (offset < t2Stream.size) {
                        val count = minOf(chunkFloats, t2Stream.size - offset)
                        val written = t2.write(t2Stream, offset, count, AudioTrack.WRITE_BLOCKING)
                        if (written <= 0) break
                        offset += written
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Auto-Sync T2 writer error", e)
                }
            }, "DualSync-CalWriterT2")

            try {
                _autoSyncLiveStatus.value = "Pass $passIndex/$totalTargetPasses: Synchronous Dual-Stream chirp (1.2–4.8 kHz)…"
                handle.recorder.startRecording()
                writer1.start()
                writer2.start()
                startGate.countDown()

                var captured = 0
                val readChunk = 512
                val shortChunk = ShortArray(readChunk)
                var dbCounter = 0
                while (captured < totalRecordSamples) {
                    val toRead = minOf(readChunk, totalRecordSamples - captured)
                    val n = if (handle.isFloatEncoding) {
                        handle.recorder.read(recorded, captured, toRead, AudioRecord.READ_BLOCKING)
                    } else {
                        val r = handle.recorder.read(shortChunk, 0, toRead, AudioRecord.READ_BLOCKING)
                        if (r > 0) {
                            for (i in 0 until r) recorded[captured + i] = shortChunk[i] / 32768f
                        }
                        r
                    }
                    if (n <= 0) break
                    if (dbCounter++ % 3 == 0) {
                        _autoSyncMicDb.value = FftAnalyzer.computeMicDb(recorded, captured, n)
                    }
                    captured += n
                }
                writer1.join(2500L)
                writer2.join(2500L)
            } catch (e: Exception) {
                Log.e(TAG, "Synchronous dual-stream pass $passIndex error", e)
            } finally {
                handle.releaseAll()
                runCatching { t1.stop(); t1.release() }
                runCatching { t2.stop(); t2.release() }
            }

            return FftAnalyzer.analyzeSynchronousDualChirp(
                recorded = recorded,
                referenceChirp = chirp80ms,
                sampleRate = sr,
                scheduledGapMs = 500
            )
        }

        val passes = mutableListOf<AutoSyncResult>()
        passes.add(runSinglePass(1, 2))
        delay(220)
        passes.add(runSinglePass(2, 2))

        val needsThirdPass = passes.any { !it.succeeded || it.confidencePercent < 60 }
        if (needsThirdPass) {
            delay(220)
            passes.add(runSinglePass(3, 3))
        }

        val validPasses = passes.filter { it.succeeded }
        val finalResult = if (validPasses.isNotEmpty()) {
            val sortedDelays = validPasses.map { it.measuredDelayMs }.sorted()
            val medianDelay = if (sortedDelays.size % 2 == 1) {
                sortedDelays[sortedDelays.size / 2]
            } else {
                (sortedDelays[sortedDelays.size / 2 - 1] + sortedDelays[sortedDelays.size / 2]) / 2
            }.coerceIn(0, 550)
            val avgConf = validPasses.map { it.confidencePercent }.average().toInt().coerceIn(0, 99)
            val avgSnr = validPasses.map { it.peakRatio }.average().toFloat()
            val extLabel = if (isWiredOrUsbType(extDevice.type)) "Wired/USB" else "Soundbar"
            val breakdown = "$extLabel Sync: $medianDelay ms (${validPasses.size}/${passes.size} passes)"
            AutoSyncResult(
                measuredDelayMs = medianDelay,
                confidencePercent = avgConf,
                peakRatio = avgSnr,
                statusMessage = "$breakdown • $avgConf% conf",
                succeeded = true,
                rawSignedDelayMs = medianDelay,
                tabletLatencyMs = validPasses.map { it.tabletLatencyMs }.average().toInt(),
                externalLatencyMs = medianDelay,
                validPulsesUsed = validPasses.size,
                breakdownText = breakdown
            )
        } else {
            val best = passes.maxByOrNull { it.peakRatio } ?: AutoSyncResult(
                measuredDelayMs = prevDelayMs,
                confidencePercent = 0,
                peakRatio = 0f,
                statusMessage = "Auto-Sync failed. Raise both Tablet & External volume and retry.",
                succeeded = false
            )
            best.copy(
                measuredDelayMs = prevDelayMs,
                succeeded = false,
                statusMessage = "Low chirp SNR (${"%.1f".format(best.peakRatio)}x). Raise both outputs & retry."
            )
        }

        _autoSyncLiveStatus.value = if (finalResult.succeeded) finalResult.breakdownText else finalResult.statusMessage
        _autoSyncMicDb.value = -60f

        delayRing.setDelayMs(if (finalResult.succeeded) finalResult.measuredDelayMs else prevDelayMs)
        if (wasPlaying) play()
        finalResult
    }

    /**
     * Toggles the live 120 BPM calibration click (18 ms sharp transient every 500 ms) routed through
     * the live crossfading [delayRing] buffer.
     */
    suspend fun playSyncTestClick(delayMs: Int = configRef.get().delayMs) = withContext(Dispatchers.IO) {
        delayRing.setDelayMs(delayMs.coerceIn(0, 550))
        toggleCalibrationClick()
    }

    /**
     * Room Response Calibration:
     * Plays a 1.5s audible log frequency sweep while recording room response via mic
     * and generates a reversible 10-band Room Correction EQ with confidence readout.
     */
    @SuppressLint("MissingPermission")
    suspend fun runRoomCalibration(): RoomCalibrationResult = withContext(Dispatchers.IO) {
        val wasPlaying = playingFlag.get()
        if (wasPlaying) pause()
        delay(120)

        val sr = OUTPUT_SAMPLE_RATE
        val sweepMono = FftAnalyzer.generateRoomSweep(sampleRate = sr, durationMs = 1500)
        val sweepStereo = FloatArray(sweepMono.size * 2)
        for (i in sweepMono.indices) {
            val s = (sweepMono[i] * 0.72f).coerceIn(-1.0f, 1.0f)
            sweepStereo[i shl 1] = s
            sweepStereo[(i shl 1) + 1] = s
        }

        val recorded = FloatArray((sr * 1.9f).toInt())
        val handle = createReliableMicRecorder(sr)
        if (handle == null) {
            if (wasPlaying) play()
            return@withContext RoomCalibrationResult(
                correctionBandsDb = List(10) { 0f },
                confidencePercent = 0,
                summaryAdvice = "Microphone unavailable — room calibration skipped.",
                detectedMode = "Unavailable"
            )
        }

        val tOut = buildAudioTrack(externalAudioDevice ?: internalSpeakerDevice)
        try {
            handle.recorder.startRecording()
            val playJob = launch(Dispatchers.IO) {
                delay(120)
                tOut.play()
                tOut.write(sweepStereo, 0, sweepStereo.size, AudioTrack.WRITE_BLOCKING)
            }
            var captured = 0
            val shortChunk = ShortArray(2048)
            while (captured < recorded.size) {
                val toRead = minOf(2048, recorded.size - captured)
                val n = if (handle.isFloatEncoding) {
                    handle.recorder.read(recorded, captured, toRead, AudioRecord.READ_BLOCKING)
                } else {
                    val r = handle.recorder.read(shortChunk, 0, toRead, AudioRecord.READ_BLOCKING)
                    if (r > 0) {
                        for (i in 0 until r) recorded[captured + i] = shortChunk[i] / 32768f
                    }
                    r
                }
                if (n <= 0) break
                captured += n
            }
            playJob.join()
        } finally {
            handle.releaseAll()
            runCatching { tOut.stop(); tOut.release() }
        }

        val result = FftAnalyzer.analyzeRoomResponse(recorded, sr)
        if (wasPlaying) play()
        result
    }

    fun release() {
        engineRunning.set(false)
        playingFlag.set(false)
        calibrationClickActive.set(false)
        abandonAudioFocus()
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
        synchronized(speakerTrackLock) {
            runCatching { speakerTrack?.stop(); speakerTrack?.release() }
            speakerTrack = null
        }
        runCatching { externalTrack?.stop(); externalTrack?.release() }
        externalTrack = null
    }
}
