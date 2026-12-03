package com.classrecorder.app.audio

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure-Kotlin speech-friendly adaptive gain + soft peak limiter for 16-bit mono PCM frames.
 *
 * Boosts quiet, far-field classroom lecture speech without amplifying pure silence or
 * clipping sudden loud sounds.
 */
class SpeechGainProcessor(
    private val maxGain: Float = 3.5f,
    private val targetSpeechRms: Float = 4200f
) {
    private var currentGain: Float = 1.0f
    private var noiseFloorRms: Float = 120f

    fun reset() {
        currentGain = 1.0f
        noiseFloorRms = 120f
    }

    /**
     * Processes little-endian 16-bit mono PCM samples in place.
     *
     * @return frame peak amplitude before clipping check (0..32767)
     */
    fun processInPlace(pcmBytes: ByteArray, length: Int): Int {
        val usable = length - (length % 2)
        if (usable < 2) return 0

        val sampleCount = usable / 2
        var sumSq = 0.0
        var inputPeak = 0

        var i = 0
        while (i < usable) {
            val lo = pcmBytes[i].toInt() and 0xFF
            val hi = pcmBytes[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val mag = abs(sample)
            if (mag > inputPeak) inputPeak = mag
            sumSq += sample.toDouble() * sample.toDouble()
            i += 2
        }

        if (inputPeak == 0) {
            currentGain = currentGain + 0.15f * (1.0f - currentGain)
            return 0
        }

        val rms = sqrt(sumSq / sampleCount).toFloat()

        // Slowly adapt noise floor only during low-level ambient noise
        if (rms < noiseFloorRms) {
            noiseFloorRms = noiseFloorRms * 0.85f + rms * 0.15f
        } else if (rms < 380f) {
            noiseFloorRms = noiseFloorRms * 0.992f + rms * 0.008f
        }
        noiseFloorRms = noiseFloorRms.coerceIn(45f, 340f)

        val speechGateRms = (noiseFloorRms * 2.1f).coerceIn(190f, 680f)
        val desiredGain = if (rms >= speechGateRms) {
            (targetSpeechRms / rms.coerceAtLeast(1f)).coerceIn(1.0f, maxGain)
        } else {
            1.0f
        }

        val maxSafeGain = if (inputPeak > 0) {
            (28_500f / inputPeak.toFloat()).coerceIn(0.5f, maxGain)
        } else {
            desiredGain
        }
        val targetGain = minOf(desiredGain, maxSafeGain)

        val prevGain = currentGain
        val alpha = if (targetGain < prevGain) 0.45f else 0.08f
        currentGain = prevGain + alpha * (targetGain - prevGain)

        if (abs(currentGain - 1.0f) < 0.02f && abs(prevGain - 1.0f) < 0.02f) {
            return inputPeak
        }

        var outputPeak = 0
        val denom = (sampleCount - 1).coerceAtLeast(1).toFloat()
        var idx = 0
        var s = 0
        while (idx < usable) {
            val lo = pcmBytes[idx].toInt() and 0xFF
            val hi = pcmBytes[idx + 1].toInt()
            val sample = (hi shl 8) or lo

            val interpolatedGain = prevGain + (currentGain - prevGain) * (s / denom)
            val scaled = softLimitSample(sample * interpolatedGain)
            val mag = abs(scaled)
            if (mag > outputPeak) outputPeak = mag

            pcmBytes[idx] = (scaled and 0xFF).toByte()
            pcmBytes[idx + 1] = ((scaled ushr 8) and 0xFF).toByte()

            idx += 2
            s++
        }
        return outputPeak
    }

    private fun softLimitSample(raw: Float): Int {
        val threshold = 29_000f
        val maxVal = 32_767f
        val sign = if (raw < 0f) -1f else 1f
        val mag = abs(raw)
        if (mag <= threshold) return raw.roundToInt()

        val excess = mag - threshold
        val headroom = maxVal - threshold
        val compressed = threshold + headroom * (excess / (excess + headroom))
        return (sign * compressed).roundToInt().coerceIn(-32_767, 32_767)
    }
}
