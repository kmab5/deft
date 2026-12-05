#include <android/bitmap.h>
#include <jni.h>

#include <vector>

#include "document.h"

namespace {
void throwJava(JNIEnv* env, const char* type, const char* message) {
    if (env->ExceptionCheck()) return;
    auto cls = env->FindClass(type);
    if (cls) env->ThrowNew(cls, message);
}

void throwDocumentError(JNIEnv* env, const char* name) {
    auto cls = env->FindClass(name);
    if (!cls) return;
    auto ctor = env->GetMethodID(cls, "<init>", "()V");
    if (!ctor) return;
    auto error = env->NewObject(cls, ctor);
    if (error) env->Throw(static_cast<jthrowable>(error));
}

template <typename T, typename F>
T guarded(JNIEnv* env, T fallback, F action) {
    try {
        return action();
    } catch (const PasswordRequired&) {
        throwDocumentError(env, "com/kmab/deft/format/fixed/PasswordRequiredException");
    } catch (const ProtectedDocument&) {
        throwDocumentError(env, "com/kmab/deft/format/fixed/ProtectedDocumentException");
    } catch (const std::bad_alloc&) {
        throwJava(env, "java/io/IOException", "Insufficient memory to decode the page");
    } catch (const std::exception& e) {
        throwJava(env, "java/io/IOException", e.what());
    } catch (...) {
        throwJava(env, "java/io/IOException", "Could not decode the document");
    }
    return fallback;
}

Document* document(jlong handle) { return reinterpret_cast<Document*>(handle); }
Document* pageDocument(jlong handle, jint page) {
    auto doc = document(handle);
    if (page < 0 || page >= doc->count()) throw std::out_of_range("Page outside document");
    return doc;
}

std::string bytes(JNIEnv* env, jbyteArray array) {
    std::string result(env->GetArrayLength(array), 0);
    if (!result.empty())
        env->GetByteArrayRegion(array, 0, result.size(), reinterpret_cast<jbyte*>(result.data()));
    return result;
}

// JNI NewStringUTF expects modified UTF-8. Document fields are standard UTF-8.
jstring string(JNIEnv* env, const std::string& value) {
    auto utf8 = env->NewByteArray(value.size());
    if (!utf8) return nullptr;
    env->SetByteArrayRegion(utf8, 0, value.size(), reinterpret_cast<const jbyte*>(value.data()));
    auto type = env->FindClass("java/lang/String");
    auto encoding = env->NewStringUTF("UTF-8");
    auto ctor = env->GetMethodID(type, "<init>", "([BLjava/lang/String;)V");
    auto result = static_cast<jstring>(env->NewObject(type, ctor, utf8, encoding));
    env->DeleteLocalRef(utf8);
    env->DeleteLocalRef(type);
    env->DeleteLocalRef(encoding);
    return result;
}
}  // namespace

#define JNI_FN(name) Java_com_kmab_deft_format_fixed_NativeBridge_##name
extern "C" {
JNIEXPORT jlong JNICALL JNI_FN(open)(JNIEnv* env, jobject, jbyteArray path, jboolean pdf,
                                     jbyteArray password) {
    return guarded<jlong>(env, 0, [&] {
        auto file = bytes(env, path);
        auto doc = pdf ? openPdf(file, bytes(env, password)) : openDjvu(file);
        return reinterpret_cast<jlong>(doc.release());
    });
}
JNIEXPORT void JNICALL JNI_FN(close)(JNIEnv*, jobject, jlong h) { delete document(h); }
JNIEXPORT jint JNICALL JNI_FN(count)(JNIEnv* env, jobject, jlong h) {
    return guarded<jint>(env, 0, [&] { return document(h)->count(); });
}
JNIEXPORT jintArray JNICALL JNI_FN(size)(JNIEnv* env, jobject, jlong h, jint page) {
    return guarded<jintArray>(env, nullptr, [&] {
        auto wh = pageDocument(h, page)->size(page);
        jint dims[] = {wh.first, wh.second};
        auto result = env->NewIntArray(2);
        if (result) env->SetIntArrayRegion(result, 0, 2, dims);
        return result;
    });
}
JNIEXPORT void JNICALL JNI_FN(render)(JNIEnv* env, jobject, jlong h, jint page, jobject bitmap,
                                      jfloatArray region) {
    guarded<int>(env, 0, [&] {
        auto doc = pageDocument(h, page);
        jfloat r[4];
        env->GetFloatArrayRegion(region, 0, 4, r);
        AndroidBitmapInfo info{};
        void* pixels = nullptr;
        if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
            info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
            AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS)
            throw std::runtime_error("Could not access page bitmap");
        struct Unlock {
            JNIEnv* env;
            jobject bitmap;
            ~Unlock() { AndroidBitmap_unlockPixels(env, bitmap); }
        } lock{env, bitmap};
        if (!doc->render(page, {pixels, (int)info.width, (int)info.height, (int)info.stride, r[0],
                                r[1], r[2], r[3]}))
            throw std::runtime_error("This page could not be rendered");
        return 1;
    });
}
JNIEXPORT jstring JNICALL JNI_FN(label)(JNIEnv* env, jobject, jlong h, jint page) {
    return guarded<jstring>(env, nullptr,
                            [&] { return string(env, pageDocument(h, page)->label(page)); });
}
JNIEXPORT jstring JNICALL JNI_FN(metadata)(JNIEnv* env, jobject, jlong h, jstring key) {
    return guarded<jstring>(env, nullptr, [&] {
        auto raw = env->GetStringUTFChars(key, nullptr);
        if (!raw) return (jstring) nullptr;
        std::string field(raw);
        env->ReleaseStringUTFChars(key, raw);
        return string(env, document(h)->metadata(field));
    });
}
JNIEXPORT jobjectArray JNICALL JNI_FN(outline)(JNIEnv* env, jobject, jlong h) {
    return guarded<jobjectArray>(env, nullptr, [&] {
        auto entries = document(h)->outline();
        auto cls = env->FindClass("java/lang/String");
        auto result = env->NewObjectArray(entries.size() * 3, cls, nullptr);
        if (!result) return result;
        int i = 0;
        for (const auto& entry : entries) {
            for (const auto& value :
                 {std::to_string(entry.depth), std::to_string(entry.page), entry.title}) {
                auto s = string(env, value);
                if (!s) return (jobjectArray) nullptr;
                env->SetObjectArrayElement(result, i++, s);
                env->DeleteLocalRef(s);
            }
        }
        return result;
    });
}
}
