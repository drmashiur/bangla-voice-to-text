package com.example.voicetext

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat

/** The plain-text intent for Android's share sheet. Nothing is sent until the user does so in the chosen app. */
fun textShareIntent(text: String): Intent = Intent(Intent.ACTION_SEND)
    .setType("text/plain")
    .putExtra(Intent.EXTRA_TEXT, text)

/** The audio files another app shared with us, or null if [intent] is not a share. */
fun sharedAudio(intent: Intent): List<Uri>? {
    val streams = when (intent.action) {
        Intent.ACTION_SEND ->
            listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE ->
            IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                .filterNotNull()
        else -> return null
    }
    // Some senders only fill in the clip data.
    return streams.ifEmpty {
        val clip = intent.clipData
        List(clip?.itemCount ?: 0) { clip!!.getItemAt(it).uri }.filterNotNull()
    }
}
