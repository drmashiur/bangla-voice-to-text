package com.example.voicetext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class ResamplerTest {
    private fun resample(rate: Int, hz: Int): List<Float> {
        val input = FloatArray(rate) { (0.5 * sin(2 * PI * hz * it / rate)).toFloat() }
        val out = ArrayList<Float>()
        val r = Resampler(rate)
        input.asList().chunked(777).forEach { r.process(it.toFloatArray(), it.size) { x -> out.add(x) } }
        r.flush { out.add(it) }
        return out
    }

    private fun rms(x: List<Float>) =
        x.subList(1000, x.size - 1000).let { s -> sqrt(s.sumOf { (it * it).toDouble() } / s.size) }

    @Test
    fun keepsLengthAndSpeechBand() {
        for (rate in intArrayOf(8000, 16000, 22050, 44100, 48000)) {
            val out = resample(rate, 1000)
            assertEquals("length at $rate", 16000.0, out.size.toDouble(), 1.0)
            assertEquals("level at $rate", 0.5 / sqrt(2.0), rms(out), 0.01)
        }
    }

    @Test
    fun removesFrequenciesThatWouldAlias() {
        assertTrue(rms(resample(48000, 12000)) < 0.005)
        assertTrue(rms(resample(44100, 10000)) < 0.005)
    }
}
