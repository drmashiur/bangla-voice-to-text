package com.example.voicetext

import org.json.JSONArray
import org.json.JSONObject

/** Builds the shown text from tinyasr's JSON. */
class Transcript {
    private val final = StringBuilder()
    private var partial = emptyList<Word>()
    private var newParagraph = false

    private data class Word(val text: String, val join: Boolean)

    val finalText: String get() = final.toString()

    /** Includes its leading space, so it can be appended directly to [finalText]. */
    val partialText: String
        get() = buildString {
            for (w in partial) appendWord(w, final.lastOrNull())
        }

    fun clear() {
        final.clear()
        partial = emptyList()
        newParagraph = false
    }

    /** The next words start a new paragraph. Used between several files. */
    fun startParagraph() {
        newParagraph = final.isNotEmpty()
    }

    fun clearPartial() {
        partial = emptyList()
    }

    /** A JSON array of events from session push / finish. */
    fun applyEvents(json: String) {
        val events = JSONArray(json)
        for (i in 0 until events.length()) {
            val e = events.getJSONObject(i)
            when (e.getString("type")) {
                "commit" -> {
                    append(words(e, "words"))
                    // The committed words leave the partial; a new one follows if anything is still open.
                    partial = emptyList()
                }
                "partial" -> partial = words(e, "open") + words(e, "tail")
                "replace" -> {
                    final.clear()
                    append(words(e, "words"))
                    partial = emptyList()
                }
            }
        }
    }

    /** A JSON array of words from a file transcription. */
    fun appendWords(json: String) = append(words(JSONArray(json)))

    private fun append(words: List<Word>) {
        for (w in words) {
            if (newParagraph) final.append("\n\n")
            final.appendWord(w, null)
            newParagraph = false
        }
    }

    // The recognizer can split the danda and dot across separate events.
    private val extraDot = Regex("""।(?:[ \t]*\.)+""")
    private val trailingDots = Regex("""^(?:[ \t]*\.)+""")

    private fun StringBuilder.appendWord(word: Word, prefix: Char?) {
        val previous = lastOrNull() ?: prefix
        val clean = word.text.replace(extraDot, "।")
        val text = if (previous == '।') clean.replaceFirst(trailingDots, "") else clean
        if (text.isEmpty()) return
        if (previous != null && previous != '\n' && !word.join) append(' ')
        append(text)
    }

    private fun words(event: JSONObject, key: String) =
        event.optJSONArray(key)?.let(::words) ?: emptyList()

    private fun words(array: JSONArray) = List(array.length()) {
        val w = array.getJSONObject(it)
        Word(w.getString("text"), w.optBoolean("join"))
    }
}
