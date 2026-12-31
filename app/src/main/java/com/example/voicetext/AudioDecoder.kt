package com.example.voicetext

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder

class NoAudioTrackException : Exception()

/** Streams an audio file as 16 kHz mono float chunks, never holding the whole file in memory. */
class AudioDecoder(context: Context, uri: Uri) : AutoCloseable {
    private val extractor = MediaExtractor()
    private val format: MediaFormat
    private var codec: MediaCodec? = null

    /** Seconds; 0 if the file does not say. */
    val duration: Float

    init {
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw NoAudioTrackException()
            format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            duration = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION) / 1_000_000f
            } else 0f
        } catch (e: Exception) {
            extractor.release()
            throw e
        }
    }

    private var rate = 0
    private var channels = 0
    private var encoding = AudioFormat.ENCODING_PCM_16BIT
    private var resampler: Resampler? = null
    private var mono = FloatArray(4096)
    private val chunk = FloatArray(CHUNK)
    private var filled = 0

    /** Calls [onChunk] with (samples, count); stops early if it returns false. */
    fun decode(onChunk: (FloatArray, Int) -> Boolean) {
        var go = true
        val emit = { x: Float ->
            chunk[filled++] = x
            if (filled == CHUNK) {
                if (go) go = onChunk(chunk, filled)
                filled = 0
            }
        }
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        if (mime == MediaFormat.MIMETYPE_AUDIO_RAW) readRaw(emit) { go } else readEncoded(mime, emit) { go }
        if (!go) return
        resampler?.flush(emit)
        if (go && filled > 0) onChunk(chunk, filled)
    }

    private fun readRaw(emit: (Float) -> Unit, go: () -> Boolean) {
        setOutput(format)
        val size = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
        } else 0
        val buffer = ByteBuffer.allocateDirect(maxOf(size, 1 shl 18))
        while (go()) {
            val n = extractor.readSampleData(buffer, 0)
            if (n < 0) break
            buffer.position(0).limit(n)
            convert(buffer, emit)
            buffer.clear()
            extractor.advance()
        }
    }

    private fun readEncoded(mime: String, emit: (Float) -> Unit, go: () -> Boolean) {
        val codec = MediaCodec.createDecoderByType(mime).also { this.codec = it }
        codec.configure(format, null, null, 0)
        codec.start()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var idle = 0
        while (go()) {
            if (!inputDone) {
                val i = codec.dequeueInputBuffer(TIMEOUT_US)
                if (i >= 0) {
                    val n = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                    if (n < 0) {
                        codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val o = codec.dequeueOutputBuffer(info, TIMEOUT_US)
            if (o >= 0) {
                idle = 0
                if (info.size > 0) {
                    if (rate == 0) setOutput(codec.outputFormat)
                    val buffer = codec.getOutputBuffer(o)!!
                    buffer.position(info.offset).limit(info.offset + info.size)
                    convert(buffer, emit)
                }
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            } else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                setOutput(codec.outputFormat)
            } else if (inputDone && ++idle > 500) {
                error("Decoder stalled")
            }
        }
    }

    private fun setOutput(f: MediaFormat) {
        val newRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        encoding = if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            f.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else AudioFormat.ENCODING_PCM_16BIT
        require(newRate > 0 && channels > 0)
        if (newRate != rate) {
            rate = newRate
            resampler = Resampler(rate)
        }
    }

    /** Converts interleaved PCM to mono by averaging the channels, then resamples. */
    private fun convert(buffer: ByteBuffer, emit: (Float) -> Unit) {
        val b = buffer.slice().order(ByteOrder.nativeOrder())
        val bytes = when (encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_16BIT -> 2
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 4
            else -> error("Unsupported PCM encoding $encoding")
        }
        val frames = b.remaining() / (bytes * channels)
        if (frames > mono.size) mono = FloatArray(frames)
        var p = 0
        for (i in 0 until frames) {
            var sum = 0f
            repeat(channels) {
                sum += when (encoding) {
                    AudioFormat.ENCODING_PCM_8BIT -> ((b.get(p).toInt() and 0xff) - 128) / 128f
                    AudioFormat.ENCODING_PCM_16BIT -> b.getShort(p) / 32768f
                    AudioFormat.ENCODING_PCM_24BIT_PACKED ->
                        (((b.get(p).toInt() and 0xff) shl 8) or ((b.get(p + 1).toInt() and 0xff) shl 16) or
                            (b.get(p + 2).toInt() shl 24)) / 2147483648f
                    AudioFormat.ENCODING_PCM_32BIT -> b.getInt(p) / 2147483648f
                    else -> b.getFloat(p)
                }
                p += bytes
            }
            mono[i] = (sum / channels).coerceIn(-1f, 1f)
        }
        resampler!!.process(mono, frames, emit)
    }

    override fun close() {
        codec?.release()
        codec = null
        extractor.release()
    }

    private companion object {
        const val CHUNK = 16000
        const val TIMEOUT_US = 10_000L
    }
}
