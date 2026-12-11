#include <jni.h>
#include <cstring>
#include <vector>
#include <atomic>
#include <mutex>

#include <android/log.h>
#include "Dobby/dobby.h"
#include "xdl.h"

#define LOG_TAG "PrivacyAudio"
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

/*
 * Microphone mute for virtual apps.
 *
 * The Java AudioRecord API copies captured PCM either into a byte[] or into a direct ByteBuffer
 * through two JNI entry points in libmedia_jni.so. Both are wrapped here: the read still succeeds
 * and reports the requested number of frames, but the destination is zero filled, so the app sees
 * a silent audio stream instead of the microphone. If an OEM ROM does not export the symbols the
 * hook is skipped and the app keeps normal audio (the privacy profile still reports the mode).
 */

static std::atomic<bool> g_muted{false};
static std::once_flag g_hookOnce;

typedef jint (*ReadDirectFn)(JNIEnv *, jobject, jobject, jint, jboolean);
typedef jint (*ReadByteArrayFn)(JNIEnv *, jobject, jbyteArray, jint, jint, jboolean);

static ReadDirectFn origReadDirect = nullptr;
static ReadByteArrayFn origReadByteArray = nullptr;

static void install_hooks();

static jint hooked_read_direct(JNIEnv *env, jobject thiz, jobject buffer, jint size,
                               jboolean blocking) {
    install_hooks();
    jint read = origReadDirect ? origReadDirect(env, thiz, buffer, size, blocking) : -1;
    if (read > 0 && g_muted.load(std::memory_order_relaxed) && buffer != nullptr) {
        void *address = env->GetDirectBufferAddress(buffer);
        if (address != nullptr) {
            memset(address, 0, (size_t) read);
        }
    }
    return read;
}

static jint hooked_read_byte_array(JNIEnv *env, jobject thiz, jbyteArray data, jint offset,
                                   jint size, jboolean blocking) {
    install_hooks();
    jint read = origReadByteArray ? origReadByteArray(env, thiz, data, offset, size, blocking) : -1;
    if (read > 0 && g_muted.load(std::memory_order_relaxed) && data != nullptr) {
        std::vector<jbyte> zeros((size_t) read, 0);
        env->SetByteArrayRegion(data, offset, read, zeros.data());
    }
    return read;
}

static void install_hooks() {
    std::call_once(g_hookOnce, []() {
        void *handle = xdl_open("libmedia_jni.so", XDL_DEFAULT);
        if (handle == nullptr) {
            LOGD("libmedia_jni.so not found, microphone mute unavailable");
            return;
        }
        void *direct = xdl_dsym(handle, "android_media_AudioRecord_readInDirectBuffer", nullptr);
        void *array = xdl_dsym(handle, "android_media_AudioRecord_readInByteArray", nullptr);
        if (direct != nullptr) {
            DobbyHook(direct, (void *) hooked_read_direct, (void **) &origReadDirect);
        }
        if (array != nullptr) {
            DobbyHook(array, (void *) hooked_read_byte_array, (void **) &origReadByteArray);
        }
        xdl_close(handle);
        LOGD("Microphone hooks installed: direct=%d array=%d", direct != nullptr,
             array != nullptr);
    });
}

extern "C" void set_mic_muted(JNIEnv *env, jclass clazz, jboolean muted) {
    g_muted.store(muted == JNI_TRUE, std::memory_order_relaxed);
    if (muted == JNI_TRUE) {
        install_hooks();
    }
    LOGD("Microphone muted=%d", (int) muted);
}
