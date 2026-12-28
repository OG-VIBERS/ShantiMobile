package com.shanti.mobile

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat

/**
 * Captures 16 kHz mono 32-bit float PCM audio via Android's [AudioRecord].
 *
 * Designed for on-device Whisper inference: guards `RECORD_AUDIO` permission,
 * reads PCM chunks on a background thread, emits live RMS amplitude updates,
 * and supports optional silence auto-stop via [WhisperModelManager.computeRms].
 */
class WhisperAudioRecorder(private val context: Context) {

    @Volatile
    private var recording = false

    private var audioRecord: AudioRecord? = null
    private var workerThread: Thread? = null
    private val bufferLock = Any()
    private val chunks = ArrayList<FloatArray>()
    private var totalSamples = 0

    /** Returns `true` when `RECORD_AUDIO` permission has been granted. */
    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    /** Returns `true` while audio capture is active. */
    fun isRecording(): Boolean = recording

    /** Returns the number of PCM samples captured so far without stopping recording. */
    fun sampleCount(): Int = synchronized(bufferLock) { totalSamples }

    /**
     * Copies all captured 16 kHz mono float32 PCM samples into a single [FloatArray]
     * without stopping active capture.
     */
    fun snapshotSamples(): FloatArray = synchronized(bufferLock) {
        copyChunksLocked()
    }

    /**
     * Starts capturing 16 kHz mono float32 PCM audio.
     *
     * @param onAmplitude Invoked on the capture thread with chunk RMS amplitude.
     * @param silenceAutoStopMs Continuous silence duration (ms) before triggering auto-stop (`<= 0` disables).
     * @param silenceThreshold RMS threshold below which a chunk counts as silence.
     * @param onSilenceAutoStop Invoked on the capture thread when silence auto-stop triggers.
     * @param onError Invoked when permission is missing or `AudioRecord` fails.
     * @return `true` if recording started, `false` otherwise.
     */
    @SuppressLint("MissingPermission")
    fun start(
        onAmplitude: ((Float) -> Unit)? = null,
        silenceAutoStopMs: Long = 0L,
        silenceThreshold: Float = WhisperModelManager.DEFAULT_SILENCE_THRESHOLD,
        onSilenceAutoStop: (() -> Unit)? = null,
        onError: ((Throwable) -> Unit)? = null,
    ): Boolean {
        if (recording) return false
        if (!hasPermission()) {
            onError?.invoke(SecurityException("RECORD_AUDIO permission is required"))
            return false
        }

        val minBufBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            CHANNEL_CONFIG,
            AUDIO_FORMAT,
        )
        if (minBufBytes <= 0) {
            onError?.invoke(IllegalStateException("Unsupported 16 kHz mono float AudioRecord configuration"))
            return false
        }

        val bufferSizeBytes = maxOf(minBufBytes * 2, READ_CHUNK_SAMPLES * BYTES_PER_FLOAT * 4)
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE_HZ,
                CHANNEL_CONFIG,
                AUDIO_FORMAT,
                bufferSizeBytes,
            )
        } catch (t: Throwable) {
            onError?.invoke(t)
            return false
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            onError?.invoke(IllegalStateException("AudioRecord failed to initialize"))
            return false
        }

        synchronized(bufferLock) {
            chunks.clear()
            totalSamples = 0
        }

        audioRecord = record
        recording = true

        try {
            record.startRecording()
        } catch (t: Throwable) {
            recording = false
            audioRecord = null
            record.release()
            onError?.invoke(t)
            return false
        }

        val thread = Thread({
            val readBuffer = FloatArray(READ_CHUNK_SAMPLES)
            var consecutiveSilenceMs = 0L
            var hasDetectedSpeech = false

            while (recording) {
                val readCount = record.read(
                    readBuffer,
                    0,
                    readBuffer.size,
                    AudioRecord.READ_BLOCKING,
                )
                if (readCount > 0) {
                    val chunk = readBuffer.copyOf(readCount)
                    synchronized(bufferLock) {
                        chunks.add(chunk)
                        totalSamples += readCount
                    }

                    val rms = WhisperModelManager.computeRms(chunk)
                    onAmplitude?.invoke(rms)

                    if (silenceAutoStopMs > 0L) {
                        val chunkMs = (readCount.toLong() * 1000L) / SAMPLE_RATE_HZ
                        if (!WhisperModelManager.isSilence(rms, silenceThreshold)) {
                            hasDetectedSpeech = true
                            consecutiveSilenceMs = 0L
                        } else if (hasDetectedSpeech) {
                            consecutiveSilenceMs += chunkMs
                            if (consecutiveSilenceMs >= silenceAutoStopMs) {
                                recording = false
                                onSilenceAutoStop?.invoke()
                                break
                            }
                        }
                    }
                } else if (readCount < 0) {
                    if (recording) {
                        onError?.invoke(IllegalStateException("AudioRecord.read failed with code $readCount"))
                    }
                    break
                }
            }
        }, "WhisperAudioRecorder")

        workerThread = thread
        thread.start()
        return true
    }

    /**
     * Stops active capture, releases the underlying [AudioRecord], and returns all
     * captured 16 kHz mono float32 PCM samples.
     */
    fun stop(): FloatArray {
        recording = false
        val record = audioRecord
        val thread = workerThread
        audioRecord = null
        workerThread = null

        if (record != null) {
            try {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop()
                }
            } catch (_: IllegalStateException) {
                // Already stopped.
            }
        }

        if (thread != null && thread !== Thread.currentThread()) {
            try {
                thread.join(STOP_JOIN_TIMEOUT_MS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }

        record?.release()

        synchronized(bufferLock) {
            val output = copyChunksLocked()
            chunks.clear()
            totalSamples = 0
            return output
        }
    }

    private fun copyChunksLocked(): FloatArray {
        val output = FloatArray(totalSamples)
        var offset = 0
        for (chunk in chunks) {
            System.arraycopy(chunk, 0, output, offset, chunk.size)
            offset += chunk.size
        }
        return output
    }

    /** Releases any active recorder resources cleanly. */
    fun release() {
        stop()
    }

    companion object {
        const val SAMPLE_RATE_HZ = 16_000
        const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_FLOAT
        private const val BYTES_PER_FLOAT = 4
        private const val READ_CHUNK_SAMPLES = 800 // 50 ms at 16 kHz
        private const val STOP_JOIN_TIMEOUT_MS = 500L
    }
}
