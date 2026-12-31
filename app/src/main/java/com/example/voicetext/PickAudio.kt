package com.example.voicetext

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File

/** Folders that recorder apps commonly use, most specific first. Which ones exist depends on the phone. */
private val RECORDING_FOLDERS = listOf(
    "Recordings/Voice Recorder",
    "Recordings/Sound recordings",
    "Voice Recorder",
    "MIUI/sound_recorder",
    "Music/Recordings",
    "Sounds",
    "Audio",
    "Recordings",
)

private const val PREFS = "picker"
private const val LAST = "last"

/**
 * The system file picker, opened where the last file came from, or else in a recordings folder. This is only a hint:
 * the picker may ignore it, and the user can browse anywhere.
 */
class PickAudio : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent {
        val intent = super.createIntent(context, input)
        initialLocation(context)?.let { intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) }
        return intent
    }

    private fun initialLocation(context: Context): Uri? {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(LAST, null)
            ?.let { return Uri.parse(it) }
        // Seeing whether a shared folder exists needs no storage permission.
        @Suppress("DEPRECATION")
        val root = Environment.getExternalStorageDirectory()
        val folder = RECORDING_FOLDERS.firstOrNull { File(root, it).isDirectory } ?: return null
        return DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:$folder")
    }

    companion object {
        fun remember(context: Context, picked: Uri) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(LAST, picked.toString()).apply()
        }
    }
}
