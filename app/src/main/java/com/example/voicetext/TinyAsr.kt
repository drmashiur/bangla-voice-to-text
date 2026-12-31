package com.example.voicetext

/** Thin binding to the tinyasr C API. Call everything from one thread: the objects are not thread-safe. */
object TinyAsr {
    init {
        System.loadLibrary("tinyasr_jni")
    }

    external fun version(): Int
    external fun load(asrPath: String, vadPath: String): Long
    external fun sessionNew(models: Long): Long
    external fun push(session: Long, pcm: FloatArray, n: Int): ByteArray?
    external fun finish(session: Long): ByteArray?
    external fun sessionFree(session: Long)
    external fun fileNew(models: Long): Long
    external fun filePush(file: Long, pcm: FloatArray, n: Int)
    external fun fileNext(file: Long): ByteArray?
    external fun fileFinish(file: Long)
    external fun filePosition(file: Long): Float
    external fun fileFree(file: Long)
    external fun free(models: Long)
}

class TinyAsrException(message: ByteArray) : RuntimeException(message.toString(Charsets.UTF_8))
