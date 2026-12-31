package com.example.voicetext

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.channels.Channel

/**
 * Reads the microphone on its own thread and queues ~100 ms chunks, so slow recognition never drops audio.
 * The queue is closed after [stop]; it is closed with an error if the microphone fails.
 */
class AudioRecorder {
    val chunks = Channel<FloatArray>(Channel.UNLIMITED)

    @Volatile
    private var running = true

    @SuppressLint("MissingPermission") // The caller checks RECORD_AUDIO.
    fun start() {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        check(min > 0) { "Unsupported recording format" }
        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT,
            maxOf(min, RATE * Float.SIZE_BYTES * 2), // 2 s of headroom
        )
        try {
            check(record.state == AudioRecord.STATE_INITIALIZED) { "Microphone unavailable" }
            record.startRecording()
            check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone busy" }
        } catch (e: Exception) {
            record.release()
            throw e
        }
        Thread({
            var failure: Throwable? = null
            try {
                while (running) {
                    val chunk = FloatArray(RATE / 10)
                    val n = record.read(chunk, 0, chunk.size, AudioRecord.READ_BLOCKING)
                    check(n >= 0) { "Microphone read failed: $n" }
                    if (n > 0) chunks.trySend(if (n == chunk.size) chunk else chunk.copyOf(n))
                }
            } catch (e: Exception) {
                failure = e
            } finally {
                record.release()
                chunks.close(failure)
            }
        }, "audio-record").start()
    }

    fun stop() {
        running = false
    }

    private companion object {
        const val RATE = 16000
    }
}
