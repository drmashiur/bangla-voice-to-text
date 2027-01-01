package com.example.voicetext

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext

enum class Mode { LOADING, FAILED, IDLE, RECORDING, STOPPING, FILE }

/** An audio file another app shared, waiting for the user to confirm. */
data class SharedAudio(val uri: Uri, val name: String)

data class UiState(
    val mode: Mode = Mode.LOADING,
    val finalText: String = "",
    val partialText: String = "",
    val fileName: String = "",
    /** 0..1, or null when the file length is unknown. */
    val progress: Float? = null,
    /** String resource to show, or 0. */
    val message: Int = 0,
    val detail: String = "",
    val pending: List<SharedAudio> = emptyList(),
)

class MainViewModel(app: Application, saved: SavedStateHandle) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(restore(saved.get<Bundle>(DRAFT)))
    val state = _state.asStateFlow()

    // Every tinyasr call happens on this one thread.
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "inference") }
    private val inference = executor.asCoroutineDispatcher()

    private var models = 0L // touched only on the inference thread
    val history = History(File(app.noBackupFilesDir, "history"))

    private fun archive(message: Int): Int = try {
        history.save(transcript.finalText)
        message
    } catch (_: java.io.IOException) {
        if (message == 0) R.string.history_error else message
    }

    private val transcript = Transcript() // likewise, except clear() while nothing runs
    private var recorder: AudioRecorder? = null
    private var fileJob: Job? = null

    init {
        // The text (with any edits) survives Android closing the app in the background.
        saved.setSavedStateProvider(DRAFT) {
            val s = _state.value
            Bundle().apply {
                putString("text", s.finalText)
                putStringArray("uris", s.pending.map { it.uri.toString() }.toTypedArray())
                putStringArray("names", s.pending.map { it.name }.toTypedArray())
            }
        }
        viewModelScope.launch(inference) {
            try {
                models = TinyAsr.load(asset("bn.tzf").path, asset("silero_vad.onnx").path)
                _state.update { it.copy(mode = Mode.IDLE) }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Model load failed", e)
                _state.update {
                    it.copy(mode = Mode.FAILED, message = R.string.error_load, detail = e.message.orEmpty())
                }
            }
        }
    }

    /** Copies an embedded asset to filesDir once per install or update. */
    private fun asset(name: String): File {
        val context = getApplication<Application>()
        val out = File(context.filesDir, name)
        val updated = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val size = context.assets.openFd(name).use { it.length }
        if (out.length() != size || out.lastModified() < updated) {
            val tmp = File(context.filesDir, "$name.tmp")
            context.assets.open(name).use { input -> tmp.outputStream().use { input.copyTo(it) } }
            check(tmp.renameTo(out)) { "Cannot rename $tmp" }
        }
        return out
    }

    private fun begin(mode: Mode, fileName: String = "") {
        transcript.clear()
        _state.update { UiState(mode = mode, fileName = fileName, pending = it.pending) }
    }

    private fun publish() {
        val final = transcript.finalText
        val partial = transcript.partialText
        _state.update { it.copy(finalText = final, partialText = partial) }
    }

    fun startRecording() {
        if (_state.value.mode != Mode.IDLE) return
        val rec = AudioRecorder()
        try {
            rec.start()
        } catch (e: Exception) {
            Log.e(TAG, "Cannot record", e)
            _state.update { it.copy(message = R.string.error_mic) }
            return
        }
        recorder = rec
        begin(Mode.RECORDING)
        viewModelScope.launch(inference) {
            var session = 0L
            var message = 0
            try {
                session = TinyAsr.sessionNew(models)
                for (chunk in rec.chunks) handle(TinyAsr.push(session, chunk, chunk.size))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Recording failed", e)
                message = if (e is TinyAsrException) R.string.error_recognize else R.string.error_mic
            } finally {
                rec.stop()
                if (session != 0L) {
                    handle(TinyAsr.finish(session))
                    TinyAsr.sessionFree(session)
                }
            }
            transcript.clearPartial()
            publish()
            message = archive(message)
            _state.update { it.copy(mode = Mode.IDLE, message = message) }
        }
    }

    private fun handle(events: ByteArray?) {
        val json = events?.toString(Charsets.UTF_8) ?: return
        if (json == "[]") return
        transcript.applyEvents(json)
        publish()
    }

    fun stopRecording() {
        if (_state.value.mode != Mode.RECORDING) return
        _state.update { it.copy(mode = Mode.STOPPING) }
        recorder?.stop()
        recorder = null
    }

    fun transcribeFile(uri: Uri) {
        if (_state.value.mode != Mode.IDLE) return
        transcribeFiles(listOf(SharedAudio(uri, displayName(uri))))
    }

    /** Checks files shared by another app and offers them; nothing is transcribed or replaced until confirmed. */
    fun receiveShared(uris: List<Uri>) {
        viewModelScope.launch(Dispatchers.IO) {
            val good = ArrayList<SharedAudio>()
            var message = 0
            val bad = ArrayList<String>()
            for (uri in uris) {
                val name = displayName(uri)
                try {
                    require(uri.scheme == ContentResolver.SCHEME_CONTENT) { "Not a content URI" }
                    AudioDecoder(getApplication(), uri).close()
                    good.add(SharedAudio(uri, name))
                } catch (e: Exception) {
                    Log.e(TAG, "Cannot import", e)
                    message = if (e is NoAudioTrackException) R.string.error_no_audio else R.string.error_shared
                    bad.add(name)
                }
            }
            if (uris.isEmpty()) message = R.string.error_shared
            _state.update {
                it.copy(
                    pending = good.ifEmpty { it.pending },
                    message = message,
                    detail = bad.joinToString("\n"),
                )
            }
        }
    }

    fun confirmShared() {
        val items = _state.value.pending
        if (_state.value.mode != Mode.IDLE || items.isEmpty()) return
        _state.update { it.copy(pending = emptyList()) }
        transcribeFiles(items)
    }

    fun dismissShared() {
        _state.update { it.copy(pending = emptyList()) }
    }

    fun editText(text: String) {
        if (_state.value.mode != Mode.IDLE) return
        _state.update { it.copy(finalText = text) }
    }

    /** Transcribes the files one after another, each as its own paragraph. */
    private fun transcribeFiles(items: List<SharedAudio>) {
        begin(Mode.FILE, items.first().name)
        fileJob = viewModelScope.launch(inference) {
            var message = 0
            val failed = ArrayList<String>()
            try {
                items.forEachIndexed { i, item ->
                    val count = if (items.size > 1) " (${i + 1}/${items.size})" else ""
                    _state.update { it.copy(fileName = item.name + count, progress = null) }
                    transcript.startParagraph()
                    try {
                        transcribe(item.uri)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "File failed", e)
                        message = when {
                            e is NoAudioTrackException -> R.string.error_no_audio
                            e is TinyAsrException -> R.string.error_recognize
                            else -> R.string.error_file
                        }
                        if (items.size > 1) failed.add(item.name)
                    }
                }
            } finally {
                // Preserve any text already shown, including on cancellation.
                message = archive(message)
                _state.update {
                    it.copy(
                        mode = Mode.IDLE, message = message, detail = failed.joinToString("\n"),
                        progress = null, fileName = "",
                    )
                }
            }
        }
    }

    private suspend fun transcribe(uri: Uri) {
        val job = coroutineContext
        AudioDecoder(getApplication(), uri).use { decoder ->
            var file = 0L
            var samples = 0L

            fun drain() {
                while (job.isActive) {
                    val words = TinyAsr.fileNext(file) ?: break
                    transcript.appendWords(words.toString(Charsets.UTF_8))
                    publish()
                    report(file, decoder.duration)
                }
            }

            try {
                file = TinyAsr.fileNew(models)
                decoder.decode { pcm, n ->
                    TinyAsr.filePush(file, pcm, n)
                    samples += n
                    drain()
                    report(file, decoder.duration)
                    job.isActive
                }
                job.ensureActive()
                check(samples > 0) { "No audio decoded" }
                TinyAsr.fileFinish(file)
                drain()
                job.ensureActive()
            } finally {
                if (file != 0L) TinyAsr.fileFree(file)
            }
        }
    }

    private fun report(file: Long, duration: Float) {
        if (duration <= 0f) return
        val progress = (TinyAsr.filePosition(file) / duration).coerceIn(0f, 1f)
        _state.update { it.copy(progress = progress) }
    }

    fun cancelFile() {
        fileJob?.cancel()
    }

    fun permissionDenied() {
        _state.update { it.copy(message = R.string.permission_needed) }
    }

    private fun displayName(uri: Uri): String = runCatching {
        getApplication<Application>().contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty()

    override fun onCleared() {
        recorder?.stop()
        fileJob?.cancel()
        // Queued behind any running work, so nothing is using the models when they are freed.
        executor.execute {
            TinyAsr.free(models)
            models = 0L
        }
        executor.shutdown()
    }

    private companion object {
        const val TAG = "VoiceText"
        const val DRAFT = "draft"

        fun restore(draft: Bundle?): UiState {
            val uris = draft?.getStringArray("uris").orEmpty()
            val names = draft?.getStringArray("names").orEmpty()
            return UiState(
                finalText = draft?.getString("text").orEmpty(),
                pending = uris.zip(names) { uri, name -> SharedAudio(Uri.parse(uri), name) },
            )
        }
    }
}
