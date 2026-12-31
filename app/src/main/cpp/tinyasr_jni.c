#define _GNU_SOURCE
#include <jni.h>
#include <sched.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include "tinyasr.h"

#define FN(ret, name) JNIEXPORT ret JNICALL Java_com_example_voicetext_TinyAsr_##name
#define PTR(type, h) ((type *)(intptr_t)(h))
#define ERR_LEN 512

/* Pins the calling thread to the fastest cores; returns how many (0: unknown, nothing pinned). See tinyasr.h. */
static int pin_to_big_cores(void) {
    int cap[CPU_SETSIZE], n = 0, max = 0, big = 0;
    for (; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (f == NULL) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++)
        if (max > 0 && cap[i] * 10 >= max * 9) { CPU_SET(i, &set); big++; }
    if (big > 0) sched_setaffinity(0, sizeof set, &set);
    return big;
}

/* err is UTF-8 and may hold a path, so it goes to Java as bytes, not through NewStringUTF. */
static void throw_error(JNIEnv *env, const char *err) {
    jsize len = (jsize)strlen(err);
    jbyteArray bytes = (*env)->NewByteArray(env, len);
    if (bytes == NULL) return;
    (*env)->SetByteArrayRegion(env, bytes, 0, len, (const jbyte *)err);
    jclass cls = (*env)->FindClass(env, "com/example/voicetext/TinyAsrException");
    if (cls == NULL) return;
    jmethodID init = (*env)->GetMethodID(env, cls, "<init>", "([B)V");
    jobject ex = (*env)->NewObject(env, cls, init, bytes);
    if (ex != NULL) (*env)->Throw(env, (jthrowable)ex);
}

/* Copies a library-owned string at once: it is only valid until the next call on its object. */
static jbyteArray to_bytes(JNIEnv *env, const char *s) {
    if (s == NULL) return NULL;
    jsize len = (jsize)strlen(s);
    jbyteArray out = (*env)->NewByteArray(env, len);
    if (out != NULL) (*env)->SetByteArrayRegion(env, out, 0, len, (const jbyte *)s);
    return out;
}

FN(jint, version)(JNIEnv *env, jobject obj) { return (jint)tinyasr_version(); }

FN(jlong, load)(JNIEnv *env, jobject obj, jstring asr, jstring vad) {
    char err[ERR_LEN] = "";
    const char *a = (*env)->GetStringUTFChars(env, asr, NULL);
    const char *v = (*env)->GetStringUTFChars(env, vad, NULL);
    tinyasr_models *m = (a && v) ? tinyasr_load_file(a, v, err, sizeof err) : NULL;
    if (a) (*env)->ReleaseStringUTFChars(env, asr, a);
    if (v) (*env)->ReleaseStringUTFChars(env, vad, v);
    if (m == NULL) {
        throw_error(env, err);
        return 0;
    }
    /* This is the inference thread; the library's extra threads inherit its affinity. */
    int big = pin_to_big_cores();
    tinyasr_set_threads(m, big > 0 ? (uint32_t)big : 1);
    return (jlong)(intptr_t)m;
}

FN(jlong, sessionNew)(JNIEnv *env, jobject obj, jlong models) {
    char err[ERR_LEN] = "";
    tinyasr_session *s = tinyasr_session_new(PTR(tinyasr_models, models), "bn", NULL, 0, 0, err, sizeof err);
    if (s == NULL) throw_error(env, err);
    return (jlong)(intptr_t)s;
}

FN(jbyteArray, push)(JNIEnv *env, jobject obj, jlong session, jfloatArray pcm, jint n) {
    jfloat *p = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (p == NULL) return NULL;
    const char *json = tinyasr_session_push(PTR(tinyasr_session, session), p, (size_t)n);
    (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
    return to_bytes(env, json);
}

FN(jbyteArray, finish)(JNIEnv *env, jobject obj, jlong session) {
    return to_bytes(env, tinyasr_session_finish(PTR(tinyasr_session, session)));
}

FN(void, sessionFree)(JNIEnv *env, jobject obj, jlong session) {
    tinyasr_session_free(PTR(tinyasr_session, session));
}

FN(jlong, fileNew)(JNIEnv *env, jobject obj, jlong models) {
    char err[ERR_LEN] = "";
    /* Beam 1 (greedy), not the default 4: at this tinyasr commit the wider beam can silently drop whole stretches
     * of a long file. See README, "Known limits". */
    tinyasr_file *f = tinyasr_file_new(PTR(tinyasr_models, models), "bn", 1, err, sizeof err);
    if (f == NULL) throw_error(env, err);
    return (jlong)(intptr_t)f;
}

FN(void, filePush)(JNIEnv *env, jobject obj, jlong file, jfloatArray pcm, jint n) {
    jfloat *p = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (p == NULL) return;
    tinyasr_file_push(PTR(tinyasr_file, file), p, (size_t)n);
    (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
}

FN(jbyteArray, fileNext)(JNIEnv *env, jobject obj, jlong file) {
    return to_bytes(env, tinyasr_file_next(PTR(tinyasr_file, file)));
}

FN(void, fileFinish)(JNIEnv *env, jobject obj, jlong file) { tinyasr_file_finish(PTR(tinyasr_file, file)); }

FN(jfloat, filePosition)(JNIEnv *env, jobject obj, jlong file) {
    return tinyasr_file_position(PTR(tinyasr_file, file));
}

FN(void, fileFree)(JNIEnv *env, jobject obj, jlong file) { tinyasr_file_free(PTR(tinyasr_file, file)); }

FN(void, free)(JNIEnv *env, jobject obj, jlong models) { tinyasr_free(PTR(tinyasr_models, models)); }
