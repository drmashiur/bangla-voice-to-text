package com.example.voicetext

import android.content.pm.PackageManager
import android.net.Uri
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Runs the real library, models and decoder on a device with real Bengali speech (see NOTICE). */
@RunWith(AndroidJUnit4::class)
class RecognitionTest {
    companion object {
        private var models = 0L
        private val instrumentation = InstrumentationRegistry.getInstrumentation()
        private val app = instrumentation.targetContext

        private fun log(s: String) = Log.i("VoiceTextTest", s)

        private fun copy(assets: android.content.res.AssetManager, name: String) =
            File(app.cacheDir, name).also { out ->
                assets.open(name).use { i -> out.outputStream().use { i.copyTo(it) } }
            }

        @BeforeClass
        @JvmStatic
        fun load() {
            val asr = copy(app.assets, "bn.tzf")
            val vad = copy(app.assets, "silero_vad.onnx")
            val start = SystemClock.elapsedRealtime()
            models = TinyAsr.load(asr.path, vad.path)
            log("load ${SystemClock.elapsedRealtime() - start} ms")
        }

        @AfterClass
        @JvmStatic
        fun free() = TinyAsr.free(models)
    }

    private fun testFile(name: String) = copy(instrumentation.context.assets, name)

    private fun decode(file: File): FloatArray {
        var all = FloatArray(0)
        AudioDecoder(app, Uri.fromFile(file)).use { d ->
            d.decode { pcm, n -> all += pcm.copyOf(n); true }
        }
        return all
    }

    private fun transcribe(pcm: FloatArray, repeats: Int = 1): String {
        val t = Transcript()
        val file = TinyAsr.fileNew(models)
        fun drain() {
            while (true) t.appendWords((TinyAsr.fileNext(file) ?: break).toString(Charsets.UTF_8))
        }
        repeat(repeats) {
            for (from in pcm.indices step 16000) {
                val chunk = pcm.copyOfRange(from, minOf(from + 16000, pcm.size))
                TinyAsr.filePush(file, chunk, chunk.size)
                drain()
            }
        }
        TinyAsr.fileFinish(file)
        drain()
        TinyAsr.fileFree(file)
        return t.finalText
    }

    private fun stream(pcm: FloatArray): Pair<String, Int> {
        val t = Transcript()
        var partials = 0
        val session = TinyAsr.sessionNew(models)
        for (from in pcm.indices step 1600) {
            val chunk = pcm.copyOfRange(from, minOf(from + 1600, pcm.size))
            TinyAsr.push(session, chunk, chunk.size)?.let { t.applyEvents(it.toString(Charsets.UTF_8)) }
            if (t.partialText.isNotEmpty()) partials++
        }
        t.applyEvents(TinyAsr.finish(session)!!.toString(Charsets.UTF_8))
        t.clearPartial()
        TinyAsr.sessionFree(session)
        return t.finalText to partials
    }

    private fun assertBengali(label: String, text: String) {
        log("$label: $text")
        assertTrue("$label: $text", listOf("বিজ্ঞানীরা", "সংঘর্ষের", "বিস্ফোরণ").all { it in text })
    }

    @Test
    fun libraryVersionAndPermissions() {
        assertEquals(10, TinyAsr.version())
        val requested = app.packageManager
            .getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        log("permissions ${requested.toList()}")
        assertFalse(requested.any { it.endsWith("INTERNET") || it.endsWith("NETWORK_STATE") })
    }

    @Test
    fun allFormatsTranscribe() {
        for (name in listOf(
            "mono16.wav", "stereo44.wav", "mono.mp3", "stereo.mp3",
            "mono.m4a", "stereo.m4a", "mono.ogg", "stereo.ogg", "stereo.flac", "mono.aac",
        )) {
            val pcm = decode(testFile(name))
            val seconds = pcm.size / 16000.0
            val start = SystemClock.elapsedRealtime()
            val text = transcribe(pcm)
            val took = (SystemClock.elapsedRealtime() - start) / 1000.0
            assertBengali("$name (${"%.1f".format(seconds)} s, ratio ${"%.3f".format(took / seconds)})", text)
        }
    }

    @Test
    fun liveSessionShowsPartialsThenFinal() {
        val (text, partials) = stream(decode(testFile("mono16.wav")))
        assertTrue("no partial text", partials > 0)
        assertBengali("session", text)
    }

    @Test
    fun tenSessionsDoNotGrowMemory() {
        val pcm = decode(testFile("mono16.wav"))
        repeat(2) { stream(pcm) }
        val before = Debug.getNativeHeapAllocatedSize()
        repeat(10) { stream(pcm) }
        val grown = (Debug.getNativeHeapAllocatedSize() - before) / 1024
        log("native heap growth after 10 sessions: $grown KiB")
        assertTrue("grew $grown KiB", grown < 10 * 1024)
    }

    @Test
    fun thirtyMinutesOfAudio() {
        val pcm = decode(testFile("mono16.wav")) + FloatArray(4 * 16000)
        val repeats = (30 * 60 * 16000) / pcm.size + 1
        val start = SystemClock.elapsedRealtime()
        val text = transcribe(pcm, repeats)
        val info = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        log(
            "30 min: ${(SystemClock.elapsedRealtime() - start) / 1000} s, ${text.length} chars, " +
                "PSS ${info.totalPss / 1024} MiB",
        )
        val found = Regex("বিস্ফোরণ").findAll(text).count()
        assertTrue("$found of $repeats repeats", found >= repeats * 9 / 10)
    }

    @Test(expected = Exception::class)
    fun damagedFileThrows() {
        decode(testFile("damaged.mp3"))
    }
}
