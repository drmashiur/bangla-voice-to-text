package com.example.voicetext

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharingTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val a = Uri.parse("content://example/a.mp3")
    private val b = Uri.parse("content://example/b.m4a")

    @Test
    fun appIsAShareTargetForAudio() {
        for (action in listOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) {
            for (type in listOf("audio/mpeg", "audio/mp4", "audio/x-wav", "audio/aac", "audio/ogg",
                "audio/flac", "audio/amr", "application/ogg")) {
                val found = app.packageManager.queryIntentActivities(Intent(action).setType(type), 0)
                assertTrue("$action $type", found.any { it.activityInfo.packageName == app.packageName })
            }
        }
        val video = app.packageManager.queryIntentActivities(Intent(Intent.ACTION_SEND).setType("video/mp4"), 0)
        assertTrue(video.none { it.activityInfo.packageName == app.packageName })
    }

    @Test
    fun readsSharedFiles() {
        assertNull(sharedAudio(Intent(Intent.ACTION_MAIN)))
        assertEquals(listOf(a), sharedAudio(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, a)))
        val many = Intent(Intent.ACTION_SEND_MULTIPLE)
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(a, b))
        assertEquals(listOf(a, b), sharedAudio(many))
        val clipOnly = Intent(Intent.ACTION_SEND).apply { clipData = ClipData.newRawUri("", a) }
        assertEquals(listOf(a), sharedAudio(clipOnly))
        assertEquals(emptyList<Uri>(), sharedAudio(Intent(Intent.ACTION_SEND)))
    }

    @Test
    fun textIsSharedAsPlainTextUnchanged() {
        val text = "আমি যাই।\n\nতুমি আসবে?"
        val intent = textShareIntent(text)
        assertEquals("text/plain", intent.type)
        assertEquals(text, intent.getStringExtra(Intent.EXTRA_TEXT))
    }
}
