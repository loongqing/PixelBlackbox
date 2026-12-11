#include <jni.h>
#include <sys/system_properties.h>
#include <cstring>
#include <cstdlib>
#include <map>
#include <mutex>
#include <string>
#include "./xdl.h"
#include <android/log.h>
#include <dlfcn.h>
#include "Dobby/dobby.h"

#define LOG_TAG "VirtualSpoof"
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

/*
 * Per process property spoofing.
 *
 * The virtual engine runs every sandboxed app in its own process, so a property table that is
 * installed at runtime only affects the app that asked for it. The host and other virtual apps
 * keep seeing the real properties.
 */

struct SpoofedProp {
    const char *key;
    const char *value;
};

// Always-on safety values (emulator / debug detection). Identity properties are NOT hardcoded so
// that each virtual app can have its own device profile.
static SpoofedProp safety_props[] = {
        {"ro.kernel.qemu",        "0"},
        {"ro.kernel.android.qemud", ""},
        {"ro.boot.qemu",          "0"},
        {"ro.debuggable",         "0"},
        {"ro.secure",             "1"},
        {nullptr,                 nullptr}
};

static std::map<std::string, std::string> g_spoofed_props;
static std::mutex g_spoofed_mutex;

static int (*orig_system_property_get)(const char *name, char *value) = nullptr;

static bool lookup_spoofed(const char *name, std::string *out) {
    if (name == nullptr) return false;
    {
        std::lock_guard<std::mutex> lock(g_spoofed_mutex);
        auto it = g_spoofed_props.find(name);
        if (it != g_spoofed_props.end()) {
            *out = it->second;
            return true;
        }
    }
    for (int i = 0; safety_props[i].key != nullptr; ++i) {
        if (strcmp(name, safety_props[i].key) == 0) {
            *out = safety_props[i].value;
            return true;
        }
    }
    return false;
}

int my_system_property_get(const char *name, char *value) {
    std::string spoofed;
    if (lookup_spoofed(name, &spoofed)) {
        if (value != nullptr) {
            size_t len = spoofed.size();
            if (len > PROP_VALUE_MAX - 1) len = PROP_VALUE_MAX - 1;
            memcpy(value, spoofed.c_str(), len);
            value[len] = '\0';
        }
        return (int) spoofed.size();
    }
    if (orig_system_property_get) {
        return orig_system_property_get(name, value);
    }
    if (value != nullptr) value[0] = '\0';
    return 0;
}

static void install_property_get_hook() {
    static bool installed = false;
    if (installed) return;
    installed = true;
    void *handle = xdl_open("libc.so", XDL_DEFAULT);
    if (handle == nullptr) return;
    void *target = xdl_dsym(handle, "__system_property_get", nullptr);
    if (target != nullptr) {
        if (DobbyHook(target, (void *) my_system_property_get,
                      (void **) &orig_system_property_get) == 0) {
            LOGD("Property spoof installed");
        } else {
            LOGD("Property spoof hook failed");
        }
    }
    xdl_close(handle);
}

extern "C" void set_spoofed_properties(JNIEnv *env, jclass clazz, jobjectArray keys, jobjectArray values) {
    install_property_get_hook();
    if (keys == nullptr || values == nullptr) return;
    jsize keyCount = env->GetArrayLength(keys);
    jsize valueCount = env->GetArrayLength(values);
    jsize count = keyCount < valueCount ? keyCount : valueCount;
    std::lock_guard<std::mutex> lock(g_spoofed_mutex);
    g_spoofed_props.clear();
    for (jsize i = 0; i < count; i++) {
        auto key = (jstring) env->GetObjectArrayElement(keys, i);
        auto value = (jstring) env->GetObjectArrayElement(values, i);
        if (key != nullptr && value != nullptr) {
            const char *keyChars = env->GetStringUTFChars(key, nullptr);
            const char *valueChars = env->GetStringUTFChars(value, nullptr);
            if (keyChars != nullptr && valueChars != nullptr) {
                g_spoofed_props[keyChars] = valueChars;
            }
            if (keyChars != nullptr) env->ReleaseStringUTFChars(key, keyChars);
            if (valueChars != nullptr) env->ReleaseStringUTFChars(value, valueChars);
        }
        if (key != nullptr) env->DeleteLocalRef(key);
        if (value != nullptr) env->DeleteLocalRef(value);
    }
    LOGD("Installed %d spoofed properties", (int) count);
}

__attribute__((constructor)) void init_virtual_spoof() {
    install_property_get_hook();
    LOGD("VirtualSpoof loaded");
}
