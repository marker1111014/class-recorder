package com.classrecorder.app.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.classrecorder.app.data.prefs.AudioQualityPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Single-stream AudioRecord + per-class MediaCodec(AAC) / MediaMuxer(.m4a) engine.
 *
 * Keeping the AudioRecord stream open across breaks (with PCM discarded when no segment is
 * active) prevents Android 11-15 / ColorOS from rejecting background mic re-acquisition between
 * classes when the screen is locked.
 */
class ContinuousAudioEngine(
    private val context: Context,
    private val onStreamError: ((String) -> Unit)? = null
) {

    private val streamLock = Any()
    private val segmentLock = Any()

    @Volatile
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var captureThread: Thread? = null

    @Volatile
    private var activeSampleRate: Int = 32000

    @Volatile
    private var idleConsecutiveZeroFrames: Int = 0

    private val speechGain = SpeechGainProcessor()
    private val streamRequested = AtomicBoolean(false)
    private val pausedFlag = AtomicBoolean(false)

    @Volatile
    private var activeSegment: SegmentEncoder? = null

    @Volatile
    var normalizedAmplitude: Float = 0f
        private set

    val isMicStreamOpen: Boolean
        get() = streamRequested.get() && audioRecord != null && captureThread?.isAlive == true

    val isSegmentActive: Boolean
        get() = synchronized(segmentLock) { activeSegment != null }

    val isRecordingActive: Boolean
        get() = isSegmentActive

    fun pause(): Boolean {
        if (!isSegmentActive) return false
        setPaused(true)
        return true
    }

    fun resume(): Boolean {
        if (!isSegmentActive) return false
        setPaused(false)
        return true
    }

    fun sampleNormalizedAmplitude(): Float = normalizedAmplitude

    suspend fun ensureMicStreamOpen(quality: AudioQualityPreset): Result<Unit> =
        withContext(Dispatchers.IO) {
            ensureMicStreamOpenSync(quality)
        }

    fun ensureMicStreamOpenSync(quality: AudioQualityPreset): Result<Unit> {
        synchronized(streamLock) {
            if (isMicStreamOpen) {
                return Result.success(Unit)
            }
            closeMicStreamLocked()

            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return Result.failure(SecurityException("未授予麥克風權限"))
            }

            val candidates = buildSampleRateCandidates(quality.sampleRate)
            val sourceCandidates = listOf(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.MIC
            )
            var openedRecord: AudioRecord? = null
            var chosenRate = quality.sampleRate
            var lastError: Throwable? = null

            outer@ for (source in sourceCandidates) {
                for (rate in candidates) {
                    val minBuf = AudioRecord.getMinBufferSize(
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    )
                    if (minBuf <= 0) continue

                    val bufferBytes = (minBuf * 4).coerceAtLeast((rate / 5) * 2)
                    try {
                        @SuppressLint("MissingPermission")
                        val candidate = AudioRecord(
                            source,
                            rate,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            bufferBytes
                        )
                        if (candidate.state != AudioRecord.STATE_INITIALIZED) {
                            runCatching { candidate.release() }
                            continue
                        }
                        candidate.startRecording()
                        if (candidate.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                            runCatching { candidate.stop() }
                            runCatching { candidate.release() }
                            lastError = IllegalStateException("系統拒絕在目前狀態啟動麥克風")
                            continue
                        }
                        openedRecord = candidate
                        chosenRate = rate
                        break@outer
                    } catch (e: Exception) {
                        lastError = e
                    }
                }
            }

            if (openedRecord == null) {
                return Result.failure(
                    lastError ?: IllegalStateException("無法初始化麥克風串流")
                )
            }

            audioRecord = openedRecord
            activeSampleRate = chosenRate
            idleConsecutiveZeroFrames = 0
            streamRequested.set(true)

            val thread = Thread(
                { runCaptureLoop(openedRecord, chosenRate) },
                "ClassRecorderAudioLoop"
            ).apply {
                priority = Thread.MAX_PRIORITY
                start()
            }
            captureThread = thread
            return Result.success(Unit)
        }
    }

    suspend fun startSegment(outputFile: File, quality: AudioQualityPreset): Result<File> =
        withContext(Dispatchers.IO) {
            if (isMicStreamOpen && idleConsecutiveZeroFrames >= 50) {
                closeMicStreamSync()
            }
            val streamResult = ensureMicStreamOpenSync(quality)
            if (streamResult.isFailure) {
                return@withContext Result.failure(
                    streamResult.exceptionOrNull() ?: IllegalStateException("麥克風串流未開啟")
                )
            }

            try {
                speechGain.reset()
                idleConsecutiveZeroFrames = 0
                val newSegment = SegmentEncoder(
                    outputFile = outputFile,
                    sampleRate = activeSampleRate,
                    bitRate = quality.bitRate
                )
                val previous: SegmentEncoder?
                synchronized(segmentLock) {
                    previous = activeSegment
                    pausedFlag.set(false)
                    activeSegment = newSegment
                }
                previous?.finish()
                Result.success(outputFile)
            } catch (e: Exception) {
                if (outputFile.exists() && outputFile.length() == 0L) {
                    runCatching { outputFile.delete() }
                }
                Result.failure(e)
            }
        }

    fun setPaused(paused: Boolean) {
        pausedFlag.set(paused)
        if (paused) {
            normalizedAmplitude = 0f
        }
    }

    suspend fun stopSegment(): File? = withContext(Dispatchers.IO) {
        stopSegmentSync()
    }

    fun stopSegmentSync(): File? {
        val seg: SegmentEncoder?
        synchronized(segmentLock) {
            seg = activeSegment
            activeSegment = null
            pausedFlag.set(false)
            normalizedAmplitude = 0f
        }
        return seg?.finish()
    }

    suspend fun closeMicStream() = withContext(Dispatchers.IO) {
        closeMicStreamSync()
    }

    fun closeMicStreamSync() {
        synchronized(streamLock) {
            closeMicStreamLocked()
        }
    }

    private fun closeMicStreamLocked() {
        streamRequested.set(false)
        val rec = audioRecord
        val thread = captureThread
        audioRecord = null
        captureThread = null
        idleConsecutiveZeroFrames = 0
        normalizedAmplitude = 0f

        if (rec != null) {
            runCatching { rec.stop() }
        }
        if (thread != null && thread != Thread.currentThread()) {
            runCatching { thread.join(1500L) }
        }
        stopSegmentSync()
        if (rec != null) {
            runCatching { rec.release() }
        }
    }

    private fun runCaptureLoop(record: AudioRecord, sampleRate: Int) {
        val chunkBytes = ((sampleRate / 50) * 2).coerceAtLeast(640)
        val pcmBytes = ByteArray(chunkBytes)
        var consecutiveErrors = 0

        try {
            while (streamRequested.get()) {
                val readCount = record.read(pcmBytes, 0, pcmBytes.size)
                if (readCount > 0) {
                    consecutiveErrors = 0
                    val paused = pausedFlag.get()
                    var amp = 0f
                    synchronized(segmentLock) {
                        val seg = activeSegment
                        if (seg == null) {
                            var hasSignal = false
                            for (idx in 0 until readCount) {
                                if (pcmBytes[idx] != 0.toByte()) {
                                    hasSignal = true
                                    break
                                }
                            }
                            idleConsecutiveZeroFrames = if (hasSignal) 0 else (idleConsecutiveZeroFrames + 1)
                        } else if (!paused) {
                            idleConsecutiveZeroFrames = 0
                            val boostedPeak = speechGain.processInPlace(pcmBytes, readCount)
                            runCatching { seg.feedPcm(pcmBytes, readCount) }
                            amp = (boostedPeak / 32767f).coerceIn(0f, 1f)
                        }
                    }
                    normalizedAmplitude = amp
                } else if (readCount < 0) {
                    consecutiveErrors++
                    if (!streamRequested.get() || consecutiveErrors >= 5) {
                        if (streamRequested.get()) {
                            streamRequested.set(false)
                            onStreamError?.invoke("麥克風串流中斷 ($readCount)")
                        }
                        break
                    }
                    runCatching { Thread.sleep(20L) }
                }
            }
        } catch (e: Exception) {
            if (streamRequested.get()) {
                streamRequested.set(false)
                onStreamError?.invoke(e.localizedMessage ?: "麥克風擷取發生異常")
            }
        } finally {
            normalizedAmplitude = 0f
            if (audioRecord === record && !streamRequested.get()) {
                runCatching { record.stop() }
                runCatching { record.release() }
                audioRecord = null
            }
        }
    }

    private class SegmentEncoder(
        private val outputFile: File,
        private val sampleRate: Int,
        bitRate: Int
    ) {
        private val codec: MediaCodec
        private val muxer: MediaMuxer
        private var trackIndex: Int = -1
        private var muxerStarted: Boolean = false
        private var totalSamplesFed: Long = 0L
        private var lastSubmittedPtsUs: Long = -1L
        private var lastMuxedPtsUs: Long = 0L
        private val bufferInfo = MediaCodec.BufferInfo()

        init {
            outputFile.parentFile?.mkdirs()
            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                sampleRate,
                1
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(
                outputFile.absolutePath,
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            )
        }

        fun feedPcm(pcmBytes: ByteArray, length: Int) {
            var offset = 0
            var inputSpinCount = 0
            while (offset < length) {
                val inputIndex = codec.dequeueInputBuffer(10_000L)
                if (inputIndex >= 0) {
                    inputSpinCount = 0
                    val inputBuffer = codec.getInputBuffer(inputIndex) ?: break
                    inputBuffer.clear()
                    val writable = minOf(length - offset, inputBuffer.remaining())
                    if (writable <= 0) {
                        codec.queueInputBuffer(inputIndex, 0, 0, lastSubmittedPtsUs.coerceAtLeast(0L), 0)
                        drainOutput(endOfStream = false)
                        break
                    }
                    inputBuffer.put(pcmBytes, offset, writable)
                    val ptsUs = computeMonotonicPtsUs(
                        totalSamplesBefore = totalSamplesFed,
                        sampleRate = sampleRate,
                        lastSubmittedPtsUs = lastSubmittedPtsUs
                    )
                    lastSubmittedPtsUs = ptsUs
                    totalSamplesFed += (writable / 2)
                    codec.queueInputBuffer(inputIndex, 0, writable, ptsUs, 0)
                    offset += writable
                } else {
                    drainOutput(endOfStream = false)
                    if (++inputSpinCount >= 30) break
                }
            }
            drainOutput(endOfStream = false)
        }

        fun finish(): File? {
            runCatching {
                val eosIndex = codec.dequeueInputBuffer(50_000L)
                if (eosIndex >= 0) {
                    val ptsUs = computeMonotonicPtsUs(
                        totalSamplesBefore = totalSamplesFed,
                        sampleRate = sampleRate,
                        lastSubmittedPtsUs = lastSubmittedPtsUs
                    )
                    codec.queueInputBuffer(
                        eosIndex,
                        0,
                        0,
                        ptsUs,
                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                    )
                }
                drainOutput(endOfStream = true)
            }
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
            return outputFile
        }

        private fun drainOutput(endOfStream: Boolean) {
            var tryAgainCount = 0
            while (true) {
                val outIndex = codec.dequeueOutputBuffer(
                    bufferInfo,
                    if (endOfStream) 10_000L else 0L
                )
                when {
                    outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!endOfStream || ++tryAgainCount >= 50) return
                    }
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    @Suppress("DEPRECATION")
                    outIndex == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                    outIndex >= 0 -> {
                        val outBuffer = codec.getOutputBuffer(outIndex)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            bufferInfo.size = 0
                        }
                        if (bufferInfo.size > 0 && muxerStarted && outBuffer != null) {
                            if (bufferInfo.presentationTimeUs < lastMuxedPtsUs) {
                                bufferInfo.presentationTimeUs = lastMuxedPtsUs
                            } else {
                                lastMuxedPtsUs = bufferInfo.presentationTimeUs
                            }
                            outBuffer.position(bufferInfo.offset)
                            outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, outBuffer, bufferInfo)
                        }
                        val reachedEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        codec.releaseOutputBuffer(outIndex, false)
                        if (reachedEos) return
                    }
                    else -> return
                }
            }
        }
    }

    companion object {
        internal fun buildSampleRateCandidates(preferredSampleRate: Int): List<Int> {
            return listOf(preferredSampleRate, 44100, 16000, 48000)
                .filter { it > 0 }
                .distinct()
        }

        internal fun computeMonotonicPtsUs(
            totalSamplesBefore: Long,
            sampleRate: Int,
            lastSubmittedPtsUs: Long
        ): Long {
            val safeRate = sampleRate.coerceAtLeast(8000)
            val rawPtsUs = (totalSamplesBefore * 1_000_000L) / safeRate
            return if (lastSubmittedPtsUs >= 0L && rawPtsUs <= lastSubmittedPtsUs) {
                lastSubmittedPtsUs + 1L
            } else {
                rawPtsUs
            }
        }

        internal fun computePeakNormalizedAmplitude(pcmBytes: ByteArray, length: Int): Float {
            if (length < 2) return 0f
            var peak = 0
            val usable = length - (length % 2)
            var i = 0
            while (i < usable) {
                val lo = pcmBytes[i].toInt() and 0xFF
                val hi = pcmBytes[i + 1].toInt()
                val sample = (hi shl 8) or lo
                val mag = abs(sample)
                if (mag > peak) peak = mag
                i += 2
            }
            return (peak / 32767f).coerceIn(0f, 1f)
        }
    }
}
