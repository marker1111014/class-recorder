package com.classrecorder.app.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.ceil

object AudioChunker {

    const val DEFAULT_MAX_BYTES = 23L * 1024L * 1024L

    data class AudioChunk(
        val file: File,
        val offsetSeconds: Int
    )

    data class SplitResult(
        val chunks: List<AudioChunk>,
        val tempFiles: List<File>
    ) {
        fun cleanupTemps() {
            tempFiles.forEach { file ->
                runCatching { if (file.exists()) file.delete() }
            }
        }
    }

    /**
     * Splits an .m4a file into smaller temporal chunks if it exceeds [maxBytes] (to satisfy
     * Groq free-tier 25 MB upload limit) without re-encoding audio frames.
     */
    fun splitM4aIfNeeded(
        inputFile: File,
        workDir: File,
        maxBytes: Long = DEFAULT_MAX_BYTES
    ): SplitResult {
        if (!inputFile.exists() || inputFile.length() <= maxBytes) {
            return SplitResult(chunks = listOf(AudioChunk(inputFile, 0)), tempFiles = emptyList())
        }

        val durationMs = readDurationMs(inputFile)
        if (durationMs <= 10_000L) {
            return SplitResult(chunks = listOf(AudioChunk(inputFile, 0)), tempFiles = emptyList())
        }

        val partsCount = ceil(inputFile.length().toDouble() / maxBytes.toDouble())
            .toInt()
            .coerceIn(2, 16)
        val totalDurationUs = durationMs * 1000L
        val sliceUs = (totalDurationUs / partsCount).coerceAtLeast(1_000_000L)

        workDir.mkdirs()
        val outputChunks = mutableListOf<AudioChunk>()
        val createdTemps = mutableListOf<File>()

        return try {
            for (partIdx in 0 until partsCount) {
                val startUs = partIdx * sliceUs
                val endUs = if (partIdx == partsCount - 1) Long.MAX_VALUE else (partIdx + 1) * sliceUs
                val outFile = File(workDir, "${inputFile.nameWithoutExtension}_part${partIdx + 1}.m4a")
                if (extractAudioSlice(inputFile, outFile, startUs, endUs)) {
                    outputChunks.add(AudioChunk(outFile, (startUs / 1_000_000L).toInt()))
                    createdTemps.add(outFile)
                }
            }
            if (outputChunks.isEmpty()) {
                createdTemps.forEach { runCatching { it.delete() } }
                SplitResult(chunks = listOf(AudioChunk(inputFile, 0)), tempFiles = emptyList())
            } else {
                SplitResult(chunks = outputChunks, tempFiles = createdTemps)
            }
        } catch (_: Exception) {
            createdTemps.forEach { runCatching { it.delete() } }
            SplitResult(chunks = listOf(AudioChunk(inputFile, 0)), tempFiles = emptyList())
        }
    }

    private fun extractAudioSlice(
        inputFile: File,
        outputFile: File,
        startUs: Long,
        endUs: Long
    ): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var wroteSamples = false

        try {
            extractor.setDataSource(inputFile.absolutePath)
            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = format
                    break
                }
            }
            if (audioTrackIndex < 0 || trackFormat == null) return false

            extractor.selectTrack(audioTrackIndex)
            if (startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxTrackIdx = muxer.addTrack(trackFormat)
            muxer.start()
            muxerStarted = true

            val maxSize = if (trackFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                trackFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(65_536)
            } else {
                262_144
            }
            val buffer = ByteBuffer.allocate(maxSize)
            val info = MediaCodec.BufferInfo()
            var basePtsUs = -1L
            var lastPtsUs = -1L

            while (true) {
                buffer.clear()
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                val samplePtsUs = extractor.sampleTime
                if (samplePtsUs >= endUs) break
                if (samplePtsUs >= startUs) {
                    if (basePtsUs < 0L) basePtsUs = samplePtsUs
                    var shiftedPts = (samplePtsUs - basePtsUs).coerceAtLeast(0L)
                    if (lastPtsUs >= 0L && shiftedPts <= lastPtsUs) {
                        shiftedPts = lastPtsUs + 1L
                    }
                    lastPtsUs = shiftedPts

                    info.offset = 0
                    info.size = sampleSize
                    info.presentationTimeUs = shiftedPts
                    info.flags = extractor.sampleFlags
                    buffer.limit(sampleSize)
                    muxer.writeSampleData(muxTrackIdx, buffer, info)
                    wroteSamples = true
                }
                extractor.advance()
            }
            return wroteSamples && outputFile.exists() && outputFile.length() > 512L
        } finally {
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun readDurationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }
}
