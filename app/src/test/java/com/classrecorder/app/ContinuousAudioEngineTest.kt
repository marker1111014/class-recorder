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
}
