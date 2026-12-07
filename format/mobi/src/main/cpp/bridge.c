#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include "mobi.h"

/* Java owns the zip stream. Release each local reference before visiting the next part. */
static int parts(JNIEnv *env, jobject sink, jmethodID write, MOBIPart *part, const char *prefix) {
    for (; part != NULL; part = part->next) {
        if (part->size == 0) continue;
        if (part->size > INT32_MAX) return MOBI_DATA_CORRUPT;
        MOBIFileMeta info = mobi_get_filemeta_by_type(part->type);
        char path[96];
        if (part->type == T_OPF) snprintf(path, sizeof(path), "content.opf");
        else snprintf(path, sizeof(path), "%s%05zu.%s", prefix, part->uid, info.extension);
        jstring name = (*env)->NewStringUTF(env, path);
        if (name == NULL) return MOBI_MALLOC_FAILED;
        jbyteArray bytes = (*env)->NewByteArray(env, (jsize)part->size);
        if (bytes == NULL) return MOBI_MALLOC_FAILED;
        (*env)->SetByteArrayRegion(env, bytes, 0, (jsize)part->size, (const jbyte *)part->data);
        if (!(*env)->ExceptionCheck(env)) (*env)->CallVoidMethod(env, sink, write, name, bytes);
        (*env)->DeleteLocalRef(env, bytes);
        (*env)->DeleteLocalRef(env, name);
        if ((*env)->ExceptionCheck(env)) return MOBI_ERROR;
    }
    return MOBI_SUCCESS;
}

JNIEXPORT jint JNICALL Java_com_kmab_deft_format_mobi_MobiNative_decode
  (JNIEnv *env, jobject self, jstring path, jobject sink) {
    (void)self;
    jclass type = (*env)->GetObjectClass(env, sink);
    jmethodID write = (*env)->GetMethodID(env, type, "part", "(Ljava/lang/String;[B)V");
    if (!write) return MOBI_INIT_FAILED;
    const char *filename = (*env)->GetStringUTFChars(env, path, NULL);
    if (!filename) return MOBI_MALLOC_FAILED;
    MOBIData *m = mobi_init();
    MOBIRawml *raw = NULL;
    int result = m ? mobi_load_filename(m, filename) : MOBI_MALLOC_FAILED;
    (*env)->ReleaseStringUTFChars(env, path, filename);
    if (result != MOBI_SUCCESS) goto done;
    if (!m->rh || m->rh->encryption_type || (m->next && (!m->next->rh || m->next->rh->encryption_type))) {
        result = MOBI_FILE_ENCRYPTED;
        goto done;
    }
    raw = mobi_init_rawml(m);
    result = raw ? mobi_parse_rawml(raw, m) : MOBI_MALLOC_FAILED;
    if (result == MOBI_SUCCESS) result = parts(env, sink, write, raw->markup, "part");
    if (result == MOBI_SUCCESS && raw->flow) result = parts(env, sink, write, raw->flow->next, "flow");
    if (result == MOBI_SUCCESS) result = parts(env, sink, write, raw->resources, "resource");
done:
    if (raw) mobi_free_rawml(raw);
    if (m) mobi_free(m);
    return result;
}
JNIEXPORT jstring JNICALL Java_com_kmab_deft_format_mobi_MobiNative_language
  (JNIEnv *env, jobject self, jint code) {
    (void)self;
    const char *language = mobi_get_locale_string((uint32_t)code);
    return language ? (*env)->NewStringUTF(env, language) : NULL;
}
