package com.example.audio

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

/**
 * Single-Producer Single-Consumer (SPSC) lock-free circular float buffer.
 * Zero allocations and zero synchronized locks inside the urgent audio loop.
 */
class LockFreeFloatRingBuffer(capacityFloats: Int) {
    private val capacity: Int = nextPowerOfTwo(capacityFloats.coerceAtLeast(1024))
    private val mask: Int = capacity - 1
    private val buffer = FloatArray(capacity)
    private val readPos = AtomicLong(0L)
    private val writePos = AtomicLong(0L)

    fun availableToRead(): Int = (writePos.get() - readPos.get()).toInt().coerceIn(0, capacity)

    fun availableToWrite(): Int = capacity - availableToRead()

    fun clear() {
        readPos.set(writePos.get())
    }

    /**
     * Writes up to [length] floats from [src] starting at [offset].
     * Returns actual number of floats written.
     */
    fun write(src: FloatArray, offset: Int, length: Int): Int {
        val w = writePos.get()
        val r = readPos.get()
        val free = capacity - (w - r).toInt()
        val toWrite = min(length, free)
        if (toWrite <= 0) return 0

        val startIdx = (w and mask.toLong()).toInt()
        val firstPart = min(toWrite, capacity - startIdx)
        System.arraycopy(src, offset, buffer, startIdx, firstPart)
        val secondPart = toWrite - firstPart
        if (secondPart > 0) {
            System.arraycopy(src, offset + firstPart, buffer, 0, secondPart)
        }
        writePos.lazySet(w + toWrite)
        return toWrite
    }

    /**
     * Reads up to [length] floats into [dst] starting at [offset].
     * Returns actual number of floats read.
     */
    fun read(dst: FloatArray, offset: Int, length: Int): Int {
        val r = readPos.get()
        val w = writePos.get()
        val avail = (w - r).toInt()
        val toRead = min(length, avail)
        if (toRead <= 0) return 0

        val startIdx = (r and mask.toLong()).toInt()
        val firstPart = min(toRead, capacity - startIdx)
        System.arraycopy(buffer, startIdx, dst, offset, firstPart)
        val secondPart = toRead - firstPart
        if (secondPart > 0) {
            System.arraycopy(buffer, 0, dst, offset + firstPart, secondPart)
        }
        readPos.lazySet(r + toRead)
        return toRead
    }

    companion object {
        private fun nextPowerOfTwo(value: Int): Int {
            var v = value - 1
            v = v or (v shr 1)
            v = v or (v shr 2)
            v = v or (v shr 4)
            v = v or (v shr 8)
            v = v or (v shr 16)
            return v + 1
        }
    }
}

/**
 * Dynamic stereo circular delay line for delaying Track 1 (Internal Speaker) by 0..550 ms
 * with a 10 ms (480 frames at 48 kHz) linear crossfade between the previous delay tap and the
 * new delay tap whenever delayMs changes, ensuring click-free, pitch-artifact-free live adjustments.
 */
class DynamicDelayRingBuffer(
    val sampleRate: Int = 48000,
    val maxDelayMs: Int = 550
) {
    val maxDelayFrames: Int = calculateDelayFrames(maxDelayMs, sampleRate) + 64
    private val capacityFrames: Int = maxDelayFrames + 1024
    val crossfadeDurationFrames: Int = ((sampleRate.toLong() * 10L) / 1000L).toInt().coerceAtLeast(1) // 480 frames @ 48 kHz
    private val ringL = FloatArray(capacityFrames)
    private val ringR = FloatArray(capacityFrames)
    private var writeFrame: Int = 0
    private var activeDelayFrames: Int = 0
    private var prevDelayFrames: Int = 0
    private var crossfadeRemaining: Int = 0
    private val targetDelayFrames = AtomicInteger(0)

    fun setDelayMs(delayMs: Int, driftTrimFrames: Int = 0) {
        val clampedMs = delayMs.coerceIn(0, maxDelayMs)
        val frames = (calculateDelayFrames(clampedMs, sampleRate) + driftTrimFrames)
            .coerceIn(0, maxDelayFrames)
        targetDelayFrames.set(frames)
    }

    fun getTargetDelayFrames(): Int = targetDelayFrames.get()

    fun isCrossfading(): Boolean = crossfadeRemaining > 0

    fun reset() {
        ringL.fill(0f)
        ringR.fill(0f)
        writeFrame = 0
        val target = targetDelayFrames.get().coerceIn(0, maxDelayFrames)
        activeDelayFrames = target
        prevDelayFrames = target
        crossfadeRemaining = 0
    }

    /**
     * Processes interleaved stereo PCM frames into [dst].
     * When target delay changes while playing, linearly crossfades over 10 ms (480 frames @ 48 kHz)
     * between the previous delay tap and the new delay tap so sliding the sync bar never clicks or pops.
     */
    fun processInterleaved(src: FloatArray, dst: FloatArray, frameCount: Int) {
        val target = targetDelayFrames.get().coerceIn(0, maxDelayFrames)
        val cap = capacityFrames
        var w = writeFrame

        if (target != activeDelayFrames) {
            prevDelayFrames = activeDelayFrames
            activeDelayFrames = target
            crossfadeRemaining = crossfadeDurationFrames
        }

        val curTap = activeDelayFrames
        val oldTap = prevDelayFrames
        val fadeTotal = crossfadeDurationFrames.toFloat()
        var fadeRem = crossfadeRemaining

        for (i in 0 until frameCount) {
            val idx = i shl 1
            ringL[w] = src[idx]
            ringR[w] = src[idx + 1]

            var newRead = w - curTap
            if (newRead < 0) newRead += cap

            if (fadeRem > 0) {
                var oldRead = w - oldTap
                if (oldRead < 0) oldRead += cap
                // Linear crossfade: alpha progresses cleanly from 0.0 -> 1.0 over 10 ms (480 frames)
                val alpha = 1.0f - (fadeRem.toFloat() / fadeTotal)
                val oneMinus = 1.0f - alpha
                dst[idx] = ringL[oldRead] * oneMinus + ringL[newRead] * alpha
                dst[idx + 1] = ringR[oldRead] * oneMinus + ringR[newRead] * alpha
                fadeRem--
            } else {
                dst[idx] = ringL[newRead]
                dst[idx + 1] = ringR[newRead]
            }

            w++
            if (w >= cap) w = 0
        }

        writeFrame = w
        crossfadeRemaining = fadeRem
    }

    companion object {
        /**
         * Exact delay frame calculation: delayFrames = (delayMs * sampleRate) / 1000
         */
        fun calculateDelayFrames(delayMs: Int, sampleRate: Int): Int {
            if (delayMs <= 0 || sampleRate <= 0) return 0
            return ((delayMs.toLong() * sampleRate.toLong()) / 1000L).toInt()
        }
    }
}
