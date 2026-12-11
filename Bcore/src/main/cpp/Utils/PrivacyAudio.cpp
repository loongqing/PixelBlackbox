#include <jni.h>
#include <cstring>
#include <vector>
#include <atomic>
#include <mutex>
#include <cstddef>
#include <sys/types.h>

#include <android/log.h>
#include "Dobby/dobby.h"
#include "xdl.h"

#define LOG_TAG "PrivacyAudio"
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

/*
 * Microphone mute for virtual apps.
 *
 * Primary hook: android::AudioRecord::read(void*, size_t, bool) in libaudioclient.so. This is the
 * single native entry point used by AudioRecord.read(byte[]/short[]/float[]/ByteBuffer), so all
 * Java read paths return silence. The mangled symbol includes the full signature, so if a ROM
 * changes the ABI the symbol is simply not found and the hook is skipped instead of crashing.
 *
 * Fallback: the JNI entry point for direct ByteBuffer reads in libmedia_jni.so.
 */

static std::atomic<bool> g_muted{false};
static std::once_flag g_hookOnce;

typedef ssize_t (*RecordReadFn)(void *, void *, size_t, bool);
typedef jint (*ReadDirectFn)(JNIEnv *, jobject, jobject, jint, jboolean);

static RecordReadFn origRecordRead = nullptr;
static ReadDirectFn origReadDirect = nullptr;

static void install_hooks();

static ssize_t hooked_record_read(void *thiz, void *buffer, size_t size, bool blocking) {
    install_hooks();
    ssize_t read = origRecordRead ? origRecordRead(thiz, buffer, size, blocking) : -1;
    if (read > 0 && g_muted.load(std::memory_order_relaxed) && buffer != nullptr) {
        memset(buffer, 0, (size_t) read);
    }
    return read;
}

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

static void install_hooks() {
    std::call_once(g_hookOnce, []() {
        bool installed = false;
        void *client = xdl_open("libaudioclient.so", XDL_DEFAULT);
        if (client != nullptr) {
            void *readSymbol = xdl_dsym(client, "_ZN7android11AudioRecord4readEPvmb", nullptr);
            if (readSymbol == nullptr) {
                // 32-bit ABI: size_t is unsigned int, so the mangled suffix is "j" instead of "m".
                readSymbol = xdl_dsym(client, "_ZN7android11AudioRecord4readEPvjb", nullptr);
            }
            if (readSymbol != nullptr) {
                if (DobbyHook(readSymbol, (void *) hooked_record_read,
                              (void **) &origRecordRead) == 0) {
                    installed = true;
                }
            }
            xdl_close(client);
        }
        if (!installed) {
            void *media = xdl_open("libmedia_jni.so", XDL_DEFAULT);
            if (media != nullptr) {
                void *direct = xdl_dsym(media,
                                        "android_media_AudioRecord_readInDirectBuffer", nullptr);
                if (direct != nullptr) {
                    if (DobbyHook(direct, (void *) hooked_read_direct,
                                  (void **) &origReadDirect) == 0) {
                        installed = true;
                    }
                }
                xdl_close(media);
            }
        }
        LOGD("Microphone hooks installed=%d", (int) installed);
    });
}

extern "C" void set_mic_muted(JNIEnv *env, jclass clazz, jboolean muted) {
    g_muted.store(muted == JNI_TRUE, std::memory_order_relaxed);
    if (muted == JNI_TRUE) {
        install_hooks();
    }
    LOGD("Microphone muted=%d", (int) muted);
}
