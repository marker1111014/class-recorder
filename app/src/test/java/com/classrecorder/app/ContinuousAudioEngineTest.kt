package com.classrecorder.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinuousAudioEngineTest {

    @Test
    fun buildSampleRateCandidates_prioritizesPreferredThenStandardFallbacksWithoutDuplicates() {
        assertEquals(
            listOf(32000, 44100, 16000, 48000),
            ContinuousAudioEngine.buildSampleRateCandidates(32000)
        )
        assertEquals(
            listOf(44100, 16000, 48000),
            ContinuousAudioEngine.buildSampleRateCandidates(44100)
        )
        assertEquals(
            listOf(16000, 44100, 48000),
            ContinuousAudioEngine.buildSampleRateCandidates(16000)
        )
    }

    @Test
    fun computeMonotonicPtsUs_advancesStrictlyOnSubsequentChunks() {
        val pts0 = ContinuousAudioEngine.computeMonotonicPtsUs(
            totalSamplesBefore = 0L,
            sampleRate = 32000,
            lastSubmittedPtsUs = -1L
        )
        val pts1 = ContinuousAudioEngine.computeMonotonicPtsUs(
            totalSamplesBefore = 640L,
            sampleRate = 32000,
            lastSubmittedPtsUs = pts0
        )
        val ptsRepeated = ContinuousAudioEngine.computeMonotonicPtsUs(
            totalSamplesBefore = 640L,
            sampleRate = 32000,
            lastSubmittedPtsUs = pts1
        )

        assertEquals(0L, pts0)
        assertEquals(20_000L, pts1)
        assertTrue(ptsRepeated > pts1)
    }

    @Test
    fun computePeakNormalizedAmplitude_handlesSilenceAndMaxScale() {
        assertEquals(0f, ContinuousAudioEngine.computePeakNormalizedAmplitude(ByteArray(0), 0), 0.0001f)
        assertEquals(0f, ContinuousAudioEngine.computePeakNormalizedAmplitude(ByteArray(128), 128), 0.0001f)

        // Little-endian +16384 (~0.5 of 32767)
        val half = byteArrayOf(0x00, 0x40)
        assertEquals(16384f / 32767f, ContinuousAudioEngine.computePeakNormalizedAmplitude(half, 2), 0.001f)

        // Little-endian -32768 clamped to 1.0f
        val fullNeg = byteArrayOf(0x00, 0x80.toByte())
        assertEquals(1f, ContinuousAudioEngine.computePeakNormalizedAmplitude(fullNeg, 2), 0.0001f)
    }

    @Test
    fun speechGainProcessor_keepsTrueSilenceAtZeroAndBoostsDistantSpeechWithoutClipping() {
        val processor = SpeechGainProcessor()

        // Pure zero bytes remain untouched
        val zeroFrame = ByteArray(1280)
        val zeroPeak = processor.processInPlace(zeroFrame, zeroFrame.size)
        assertEquals(0, zeroPeak)
        assertTrue(zeroFrame.all { it == 0.toByte() })

        // Quiet distant speech (~900 RMS, well above noise floor) should gradually get boosted
        val sampleCount = 640
        var lastPeak = 0
        repeat(30) {
            val frame = ByteArray(sampleCount * 2)
            for (s in 0 until sampleCount) {
                val valInt = if (s % 4 < 2) 900 else -900
                frame[s * 2] = (valInt and 0xFF).toByte()
                frame[s * 2 + 1] = ((valInt ushr 8) and 0xFF).toByte()
            }
            lastPeak = processor.processInPlace(frame, frame.size)
        }
        assertTrue("Expected distant speech to be boosted above 1800, got $lastPeak", lastPeak > 1800)

        // Sudden loud transient must stay safely below 32767 without integer wraparound
        val loudFrame = ByteArray(sampleCount * 2)
        for (s in 0 until sampleCount) {
            val valInt = if (s % 2 == 0) 29_000 else -29_000
            loudFrame[s * 2] = (valInt and 0xFF).toByte()
            loudFrame[s * 2 + 1] = ((valInt ushr 8) and 0xFF).toByte()
        }
        val loudPeak = processor.processInPlace(loudFrame, loudFrame.size)
        assertTrue("Expected soft-limited peak <= 32767, got $loudPeak", loudPeak <= 32_767)
        assertTrue("Expected loud signal to remain audible > 20000, got $loudPeak", loudPeak > 20_000)
    }
}
