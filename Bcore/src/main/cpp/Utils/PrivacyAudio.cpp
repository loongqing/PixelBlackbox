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
        // libaudioclient is not necessarily loaded when the virtual app starts, so a pure
        // xdl_open(name) lookup can fail. dlopen loads it (or returns the existing handle) and
        // dlsym then finds the mangled C++ method for both 64-bit and 32-bit ABIs.
        void *client = dlopen("libaudioclient.so", RTLD_NOW);
        if (client != nullptr) {
            void *readSymbol = dlsym(client, "_ZN7android11AudioRecord4readEPvmb");
            if (readSymbol == nullptr) {
                readSymbol = dlsym(client, "_ZN7android11AudioRecord4readEPvjb");
            }
            if (readSymbol == nullptr) {
                void *xdl = xdl_open("libaudioclient.so", XDL_DEFAULT);
                if (xdl != nullptr) {
                    readSymbol = xdl_dsym(xdl, "_ZN7android11AudioRecord4readEPvmb", nullptr);
                    if (readSymbol == nullptr) {
                        readSymbol = xdl_dsym(xdl, "_ZN7android11AudioRecord4readEPvjb", nullptr);
                    }
                    xdl_close(xdl);
                }
            }
            if (readSymbol != nullptr) {
                if (DobbyHook(readSymbol, (void *) hooked_record_read,
                              (void **) &origRecordRead) == 0) {
                    installed = true;
                }
            }
            LOGD("libaudioclient read symbol=%p", readSymbol);
        }
        if (!installed) {
            void *media = dlopen("libmedia_jni.so", RTLD_NOW);
            if (media != nullptr) {
                void *direct = dlsym(media,
                                     "android_media_AudioRecord_readInDirectBuffer");
                if (direct != nullptr) {
                    if (DobbyHook(direct, (void *) hooked_read_direct,
                                  (void **) &origReadDirect) == 0) {
                        installed = true;
                    }
                }
                LOGD("libmedia_jni direct symbol=%p", direct);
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
