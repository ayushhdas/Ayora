package com.example.lab

import android.graphics.Color
import android.util.Log
import com.example.audio.AudioTelemetryBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

data class SmartLightState(
    val enabled: Boolean = false,
    val hostIp: String = "",
    val noFlashSafeMode: Boolean = true,
    val packetsSent: Long = 0L,
    val statusText: String = "Off"
)

/**
 * Local Wi-Fi UDP beat-sync controller for WLED (DRGB UDP port 21324) and Yeelight smart bulbs.
 * Includes a low-distraction / no-flash safe mode that smoothly interpolates luminance without strobing.
 */
class WledYeelightUdpController(
    private val telemetry: AudioTelemetryBus
) {
    companion object {
        private const val TAG = "WledUdpController"
        private const val WLED_UDP_PORT = 21324
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var smoothedBrightness = 0.35f

    private val _state = MutableStateFlow(SmartLightState())
    val state: StateFlow<SmartLightState> = _state.asStateFlow()

    fun configureAndStart(
        hostIp: String,
        noFlashSafeMode: Boolean,
        accentArgbProvider: () -> Int
    ) {
        stop()
        val cleanHost = hostIp.trim()
        if (cleanHost.isBlank()) {
            _state.value = SmartLightState(
                enabled = false,
                hostIp = "",
                noFlashSafeMode = noFlashSafeMode,
                statusText = "Enter a local WLED / Yeelight IP (e.g. 192.168.1.42)"
            )
            return
        }

        _state.value = SmartLightState(
            enabled = true,
            hostIp = cleanHost,
            noFlashSafeMode = noFlashSafeMode,
            statusText = "Streaming UDP sync to $cleanHost:$WLED_UDP_PORT"
        )

        job = scope.launch {
            var socket: DatagramSocket? = null
            var count = 0L
            try {
                val addr = InetAddress.getByName(cleanHost)
                socket = DatagramSocket()
                val packetBuf = ByteArray(2 + 3 * 16) // WLED DRGB header + 16 LEDs
                packetBuf[0] = 2 // DRGB protocol
                packetBuf[1] = 2 // 2-second timeout revert

                while (isActive) {
                    val pulse = telemetry.beatPulse.coerceIn(0f, 1f)
                    val rms = telemetry.rmsLevel.coerceIn(0f, 1f)
                    val target = if (noFlashSafeMode) {
                        0.28f + rms * 0.42f // gentle breathing, zero strobe flash
                    } else {
                        0.15f + (pulse * 0.85f).coerceIn(0f, 0.85f)
                    }
                    val alpha = if (noFlashSafeMode) 0.08f else 0.42f
                    smoothedBrightness = smoothedBrightness * (1f - alpha) + target * alpha

                    val color = accentArgbProvider()
                    val r = (Color.red(color) * smoothedBrightness).toInt().coerceIn(0, 255)
                    val g = (Color.green(color) * smoothedBrightness).toInt().coerceIn(0, 255)
                    val b = (Color.blue(color) * smoothedBrightness).toInt().coerceIn(0, 255)

                    for (led in 0 until 16) {
                        val off = 2 + led * 3
                        packetBuf[off] = r.toByte()
                        packetBuf[off + 1] = g.toByte()
                        packetBuf[off + 2] = b.toByte()
                    }
                    socket.send(DatagramPacket(packetBuf, packetBuf.size, addr, WLED_UDP_PORT))
                    count++
                    if (count % 15L == 0L) {
                        _state.value = _state.value.copy(packetsSent = count)
                    }
                    delay(if (noFlashSafeMode) 65L else 33L)
                }
            } catch (e: Exception) {
                Log.w(TAG, "UDP light sync stopped: ${e.message}")
                _state.value = _state.value.copy(
                    enabled = false,
                    statusText = "Stopped (${e.localizedMessage ?: "network error"})"
                )
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _state.value = _state.value.copy(enabled = false, statusText = "Off")
    }
}
