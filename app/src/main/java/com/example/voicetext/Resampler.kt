package com.example.voicetext

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Streaming windowed-sinc (low-pass) resampler for mono float audio. */
class Resampler(private val inRate: Int, private val outRate: Int = 16000) {
    // Cutoff in cycles per input sample, a little under the lower Nyquist frequency.
    private val cutoff = 0.5 * min(1.0, outRate.toDouble() / inRate) * 0.92
    private val half = ceil(8 / cutoff).toInt()
    private val table = FloatArray(half * STEPS + 1) { i ->
        val d = i.toDouble() / STEPS
        val x = 2 * PI * cutoff * d
        val sinc = if (i == 0) 1.0 else sin(x) / x
        val w = PI * d / half
        (2 * cutoff * sinc * (0.42 + 0.5 * cos(w) + 0.08 * cos(2 * w))).toFloat()
    }

    private var buffer = FloatArray(8192)
    private var size = 0
    private var start = 0L // input index of buffer[0]
    private var next = 0L // next output index

    fun process(input: FloatArray, n: Int, out: (Float) -> Unit) {
        if (inRate == outRate) {
            for (i in 0 until n) out(input[i])
            return
        }
        if (size + n > buffer.size) buffer = buffer.copyOf((size + n) * 2)
        input.copyInto(buffer, size, 0, n)
        size += n
        drain(start + size - half, out)
        // Drop input that no later output can reach.
        val keepFrom = floor(next.toDouble() * inRate / outRate).toLong() - half
        val drop = (keepFrom - start).coerceIn(0L, size.toLong()).toInt()
        if (drop > 0) {
            buffer.copyInto(buffer, 0, drop, size)
            size -= drop
            start += drop
        }
    }

    /** Emits the samples that were waiting for input beyond the end. */
    fun flush(out: (Float) -> Unit) {
        if (inRate != outRate) drain(start + size, out)
    }

    private fun drain(limit: Long, out: (Float) -> Unit) {
        while (true) {
            val t = next.toDouble() * inRate / outRate
            if (t >= limit) return
            val from = maxOf(floor(t).toLong() - half + 1, start)
            val to = minOf(floor(t).toLong() + half, start + size - 1)
            var sum = 0f
            for (k in from..to) {
                val i = (kotlin.math.abs(t - k) * STEPS).roundToInt()
                if (i < table.size) sum += buffer[(k - start).toInt()] * table[i]
            }
            out(sum.coerceIn(-1f, 1f))
            next++
        }
    }

    private companion object {
        const val STEPS = 512
    }
}
