package com.example.voicetext

import java.io.File
import java.io.IOException

/** One immutable UTF-8 file per result. Only load a short preview until opened. */
class History(private val folder: File) {
    data class Entry(val file: File, val preview: String)

    fun save(text: String) {
        if (text.isBlank()) return
        if (!folder.mkdirs() && !folder.isDirectory) throw IOException()
        val temp = File.createTempFile("result-", ".tmp", folder)
        try {
            temp.writeText(text)
            if (!temp.renameTo(File(folder, temp.nameWithoutExtension + ".txt"))) throw IOException()
        } finally {
            temp.delete()
        }
    }

    fun entries(): List<Entry> {
        if (!folder.exists()) return emptyList()
        return (folder.listFiles() ?: throw IOException())
            .filter { it.extension == "txt" }
            .sortedByDescending { it.lastModified() }
            .map { file ->
                val preview = file.bufferedReader().use {
                    val chars = CharArray(120)
                    String(chars, 0, it.read(chars).coerceAtLeast(0))
                }
                Entry(file, preview)
            }
    }
}
