package com.example.audio

import kotlin.math.floor

/**
 * High-precision real-time stereo PCM resampler using 4-point Catmull-Rom cubic interpolation.
 * Guarantees exact 1.0x playback speed for any source sample rate (44.1 kHz, 48 kHz, 88.2 kHz,
 * 96 kHz, 22.05 kHz, 32 kHz) and handles mono-to-stereo upmixing cleanly without clicks.
 */
class PcmResampler(
    private val outputSampleRate: Int = 48000
) {
    private var prevL2 = 0f
    private var prevR2 = 0f
    private var prevL1 = 0f
    private var prevR1 = 0f
    private var fracPos = 0.0

    fun reset() {
        prevL2 = 0f
        prevR2 = 0f
        prevL1 = 0f
        prevR1 = 0f
        fracPos = 0.0
    }

    /**
     * Converts interleaved PCM float samples ([inputSampleRate], [inputChannels]) to interleaved
     * stereo PCM float samples at [outputSampleRate].
     *
     * @param speedMultiplier 1.0f for guaranteed true speed; e.g. 0.85f for Slowed+Reverb or 1.2f for Nightcore.
     * @return number of output stereo frames written into [outputStereo].
     */
    fun resample(
        input: FloatArray,
        inputFrames: Int,
        inputSampleRate: Int,
        inputChannels: Int,
        outputStereo: FloatArray,
        speedMultiplier: Float = 1.0f
    ): Int {
        if (inputFrames <= 0 || inputSampleRate <= 0 || inputChannels <= 0) return 0

        val clampedSpeed = speedMultiplier.coerceIn(0.5f, 2.0f)
        val step = (inputSampleRate.toDouble() / outputSampleRate.toDouble()) * clampedSpeed.toDouble()
        val maxOutFrames = outputStereo.size ushr 1

        // Fast exact-copy path when rates match, speed is 1.0x, stereo input, and phase aligned
        if (inputSampleRate == outputSampleRate &&
            clampedSpeed == 1.0f &&
            inputChannels == 2 &&
            fracPos == 0.0
        ) {
            val frames = minOf(inputFrames, maxOutFrames)
            System.arraycopy(input, 0, outputStereo, 0, frames shl 1)
            if (frames >= 2) {
                prevL2 = input[(frames - 2) shl 1]
                prevR2 = input[((frames - 2) shl 1) + 1]
                prevL1 = input[(frames - 1) shl 1]
                prevR1 = input[((frames - 1) shl 1) + 1]
            } else if (frames == 1) {
                prevL2 = prevL1
                prevR2 = prevR1
                prevL1 = input[0]
                prevR1 = input[1]
            }
            return frames
        }

        var outFrame = 0
        var pos = fracPos

        while (pos < inputFrames.toDouble() && outFrame < maxOutFrames) {
            val idx = floor(pos).toInt()
            val t = (pos - idx).toFloat()

            val l0 = sampleAt(input, inputFrames, inputChannels, idx - 1, 0)
            val l1 = sampleAt(input, inputFrames, inputChannels, idx, 0)
            val l2 = sampleAt(input, inputFrames, inputChannels, idx + 1, 0)
            val l3 = sampleAt(input, inputFrames, inputChannels, idx + 2, 0)

            val r0 = sampleAt(input, inputFrames, inputChannels, idx - 1, 1)
            val r1 = sampleAt(input, inputFrames, inputChannels, idx, 1)
            val r2 = sampleAt(input, inputFrames, inputChannels, idx + 1, 1)
            val r3 = sampleAt(input, inputFrames, inputChannels, idx + 2, 1)

            val outIdx = outFrame shl 1
            outputStereo[outIdx] = cubicInterpolate(l0, l1, l2, l3, t)
            outputStereo[outIdx + 1] = cubicInterpolate(r0, r1, r2, r3, t)

            outFrame++
            pos += step
        }

        fracPos = pos - inputFrames.toDouble()
        if (fracPos < 0.0) fracPos = 0.0

        // Save history tail for continuity into next decoded buffer
        if (inputFrames >= 2) {
            prevL2 = rawChannel(input, inputChannels, inputFrames - 2, 0)
            prevR2 = rawChannel(input, inputChannels, inputFrames - 2, 1)
            prevL1 = rawChannel(input, inputChannels, inputFrames - 1, 0)
            prevR1 = rawChannel(input, inputChannels, inputFrames - 1, 1)
        } else if (inputFrames == 1) {
            prevL2 = prevL1
            prevR2 = prevR1
            prevL1 = rawChannel(input, inputChannels, 0, 0)
            prevR1 = rawChannel(input, inputChannels, 0, 1)
        }

        return outFrame
    }

    private fun sampleAt(
        input: FloatArray,
        inputFrames: Int,
        inputChannels: Int,
        frameIndex: Int,
        channel: Int
    ): Float {
        return when {
            frameIndex == -2 -> if (channel == 0) prevL2 else prevR2
            frameIndex == -1 -> if (channel == 0) prevL1 else prevR1
            frameIndex < -2 -> if (channel == 0) prevL2 else prevR2
            frameIndex >= inputFrames -> rawChannel(input, inputChannels, inputFrames - 1, channel)
            else -> rawChannel(input, inputChannels, frameIndex, channel)
        }
    }

    private fun rawChannel(input: FloatArray, channels: Int, frame: Int, targetCh: Int): Float {
        val ch = if (channels == 1) 0 else targetCh.coerceAtMost(channels - 1)
        return input[frame * channels + ch]
    }

    companion object {
        fun cubicInterpolate(y0: Float, y1: Float, y2: Float, y3: Float, t: Float): Float {
            val a0 = -0.5f * y0 + 1.5f * y1 - 1.5f * y2 + 0.5f * y3
            val a1 = y0 - 2.5f * y1 + 2.0f * y2 - 0.5f * y3
            val a2 = -0.5f * y0 + 0.5f * y2
            val a3 = y1
            return ((a0 * t + a1) * t + a2) * t + a3
        }

        fun expectedOutputFrames(
            inputFrames: Int,
            inputSampleRate: Int,
            outputSampleRate: Int,
            speedMultiplier: Float = 1.0f
        ): Int {
            if (inputFrames <= 0 || inputSampleRate <= 0 || outputSampleRate <= 0) return 0
            val ratio = (outputSampleRate.toDouble() / inputSampleRate.toDouble()) / speedMultiplier.toDouble()
            return (inputFrames * ratio).toInt()
        }
    }
}
