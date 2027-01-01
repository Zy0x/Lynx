#include <android/log.h>
#include <dlfcn.h>
#include <fcntl.h>
#include <jni.h>
#include <pthread.h>
#include <stdint.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/sysmacros.h>
#include <sys/time.h>
#include <unistd.h>

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <ctime>

#include "zygisk.hpp"

#define LOGD(...) \
    do { \
        if (g_debug_log) { \
            __android_log_print(ANDROID_LOG_INFO, "LynxUnlock", __VA_ARGS__); \
        } \
    } while (0)

namespace {

static constexpr uint32_t FLAG_JAVA_BUILD = 1u << 0;      // 1: Java android.os.Build fields
static constexpr uint32_t FLAG_DEEP_PROPS = 1u << 1;      // 2: Native SystemProperties / libcutils / JNI
static constexpr uint32_t FLAG_GPU_SPOOF = 1u << 2;       // 4: OpenGL ES GL_RENDERER / GL_VENDOR
static constexpr uint32_t FLAG_MAIN_PROC_ONLY = 1u << 3;  // 8: Skip auxiliary subprocesses (:push, :webview, etc.)

static constexpr size_t PROP_BUF_MAX = 92; // Android PROP_VALUE_MAX
static constexpr unsigned int kGlVendorEnum = 0x1F00u;
static constexpr unsigned int kGlRendererEnum = 0x1F01u;
static constexpr uint32_t kHookReportMagic = 0x4C595533u; // "LYU3"

struct UnlockRule {
    char pkg[128] = {};
    char preset[32] = {};
    char manufacturer[64] = {};
    char brand[64] = {};
    char model[64] = {};
    char device[64] = {};
    char product[64] = {};
    char board[64] = {};
    char hardware[64] = {};
    char soc_manuf[64] = {};
    char soc_model[64] = {};
    char fingerprint[192] = {};
    uint32_t flags = FLAG_JAVA_BUILD;
    char gpu_renderer[96] = {};
};

struct HookReport {
    uint32_t magic;
    int32_t pid;
    uint32_t flags;
    uint8_t dlclose_planned;
    uint8_t reserved[3];
    char pkg[128];
    char preset[32];
    char model[64];
    char gpu_renderer[96];
};

static UnlockRule g_active_rule;
static volatile bool g_deep_props_active = false;
static volatile bool g_gpu_spoof_active = false;
static bool g_debug_log = false;

static char g_gpu_vendor[64] = {};
static char g_gpu_renderer[64] = {};

using PropGetFn = int (*)(const char *, char *);
using CutilsPropGetFn = int (*)(const char *, char *, const char *);
using PropUserCbFn = void (*)(void *, const char *, const char *, uint32_t);
using PropReadCbFn = void (*)(const void *, PropUserCbFn, void *);
using SysPropNativeGetFn = jstring (*)(JNIEnv *, jclass, jstring, jstring);
using SysPropNativeGetSingleFn = jstring (*)(JNIEnv *, jclass, jstring);
using GlGetStringFn = const unsigned char *(*)(unsigned int);
using JniGlGetStringFn = jstring (*)(JNIEnv *, jclass, jint);

static PropGetFn g_orig_prop_get = nullptr;
static CutilsPropGetFn g_orig_cutils_prop_get = nullptr;
static PropReadCbFn g_orig_prop_read_cb = nullptr;
static SysPropNativeGetFn g_orig_jni_native_get = nullptr;
static SysPropNativeGetSingleFn g_orig_jni_native_get_single = nullptr;
static GlGetStringFn g_orig_gl_get_string = nullptr;
static JniGlGetStringFn g_orig_jni_gles20_get_string = nullptr;
static JniGlGetStringFn g_orig_jni_gles10_get_string = nullptr;

static pthread_mutex_t g_log_mutex = PTHREAD_MUTEX_INITIALIZER;

static bool is_space(char c) {
    return c == ' ' || c == '\t' || c == '\r' || c == '\n';
}

static char to_lower_ascii(char c) {
    if (c >= 'A' && c <= 'Z') return static_cast<char>(c + ('a' - 'A'));
    return c;
}

static bool contains_icase(const char *haystack, const char *needle) {
    if (!haystack || !needle || needle[0] == '\0') return false;
    size_t nlen = std::strlen(needle);
    for (const char *h = haystack; *h != '\0'; ++h) {
        size_t i = 0;
        while (i < nlen && h[i] != '\0' && to_lower_ascii(h[i]) == to_lower_ascii(needle[i])) {
            ++i;
        }
        if (i == nlen) return true;
    }
    return false;
}

static void copy_trimmed(const char *src, size_t len, char *dst, size_t dst_cap) {
    if (dst_cap == 0) return;
    size_t s = 0;
    while (s < len && is_space(src[s])) ++s;
    size_t e = len;
    while (e > s && is_space(src[e - 1])) --e;
    size_t n = e - s;
    if (n >= dst_cap) n = dst_cap - 1;
    if (n > 0) std::memcpy(dst, src + s, n);
    dst[n] = '\0';
}

static uint32_t parse_u32(const char *s, uint32_t fallback) {
    if (!s || s[0] == '\0') return fallback;
    char *endp = nullptr;
    unsigned long v = std::strtoul(s, &endp, 10);
    if (endp == s || *endp != '\0') return fallback;
    return static_cast<uint32_t>(v);
}

static bool parse_rule_line(const char *line, size_t len, const char *target_pkg, UnlockRule &out) {
    char clean[1024];
    copy_trimmed(line, len, clean, sizeof(clean));
    if (clean[0] == '\0' || clean[0] == '#') return false;

    std::memset(&out, 0, sizeof(out));

    char flags_buf[16] = {};
    char *fields[14] = {
        out.pkg,
        out.preset,
        out.manufacturer,
        out.brand,
        out.model,
        out.device,
        out.product,
        out.board,
        out.hardware,
        out.soc_manuf,
        out.soc_model,
        out.fingerprint,
        flags_buf,
        out.gpu_renderer
    };
    const size_t caps[14] = {
        sizeof(out.pkg),
        sizeof(out.preset),
        sizeof(out.manufacturer),
        sizeof(out.brand),
        sizeof(out.model),
        sizeof(out.device),
        sizeof(out.product),
        sizeof(out.board),
        sizeof(out.hardware),
        sizeof(out.soc_manuf),
        sizeof(out.soc_model),
        sizeof(out.fingerprint),
        sizeof(flags_buf),
        sizeof(out.gpu_renderer)
    };

    const char *p = clean;
    int col_count = 0;
    for (int i = 0; i < 14; ++i) {
        const char *sep = (i < 13) ? std::strchr(p, '|') : nullptr;
        size_t flen = sep ? static_cast<size_t>(sep - p) : std::strlen(p);
        copy_trimmed(p, flen, fields[i], caps[i]);
        ++col_count;
        if (!sep) break;
        p = sep + 1;
        if (*p == '\0' && i == 12) {
            fields[13][0] = '\0';
            ++col_count;
            break;
        }
    }

    if (col_count < 7) return false;
    if (out.pkg[0] == '\0' || std::strcmp(out.pkg, target_pkg) != 0 || out.model[0] == '\0') {
        return false;
    }

    const uint32_t default_flags = (col_count >= 12) ? (FLAG_JAVA_BUILD | FLAG_DEEP_PROPS) : FLAG_JAVA_BUILD;
    out.flags = (flags_buf[0] != '\0') ? parse_u32(flags_buf, default_flags) : default_flags;
    if ((out.flags & (FLAG_JAVA_BUILD | FLAG_DEEP_PROPS | FLAG_GPU_SPOOF)) == 0) {
        out.flags |= FLAG_JAVA_BUILD;
    }
    return true;
}

static bool load_rule_for_package(zygisk::Api *api, const char *base_pkg, UnlockRule &matched) {
    char buf[32768];
    ssize_t total = 0;

    int mod_fd = api ? api->getModuleDir() : -1;
    int cfg_fd = -1;
    if (mod_fd >= 0) {
        cfg_fd = openat(mod_fd, "game_unlocker.conf", O_RDONLY | O_CLOEXEC);
        close(mod_fd);
    }
    if (cfg_fd < 0) {
        cfg_fd = open("/data/adb/modules/Lynx/game_unlocker.conf", O_RDONLY | O_CLOEXEC);
    }
    if (cfg_fd < 0) return false;

    while (total < static_cast<ssize_t>(sizeof(buf) - 1)) {
        ssize_t n = read(cfg_fd, buf + total, sizeof(buf) - 1 - static_cast<size_t>(total));
        if (n <= 0) break;
        total += n;
    }
    close(cfg_fd);
    if (total <= 0) return false;
    buf[total] = '\0';

    const char *cur = buf;
    while (*cur != '\0') {
        const char *nl = std::strchr(cur, '\n');
        size_t len = nl ? static_cast<size_t>(nl - cur) : std::strlen(cur);
        if (parse_rule_line(cur, len, base_pkg, matched)) {
            return true;
        }
        if (!nl) break;
        cur = nl + 1;
    }
    return false;
}

static void parse_gpu_identity(const char *spec, char *vendor_out, size_t vendor_cap,
                               char *renderer_out, size_t renderer_cap) {
    if (vendor_cap > 0) vendor_out[0] = '\0';
    if (renderer_cap > 0) renderer_out[0] = '\0';
    if (!spec || spec[0] == '\0') return;

    const char *sep = std::strstr(spec, "::");
    if (sep) {
        copy_trimmed(spec, static_cast<size_t>(sep - spec), vendor_out, vendor_cap);
        copy_trimmed(sep + 2, std::strlen(sep + 2), renderer_out, renderer_cap);
    } else {
        copy_trimmed(spec, std::strlen(spec), renderer_out, renderer_cap);
        if (contains_icase(renderer_out, "mali") || contains_icase(renderer_out, "immortalis")) {
            copy_trimmed("ARM", 3, vendor_out, vendor_cap);
        } else if (contains_icase(renderer_out, "adreno")) {
            copy_trimmed("Qualcomm", 8, vendor_out, vendor_cap);
        }
    }
}

static const char *non_empty_or(const char *primary, const char *fallback) {
    if (primary && primary[0] != '\0') return primary;
    if (fallback && fallback[0] != '\0') return fallback;
    return nullptr;
}

static const char *lookup_spoofed_prop(const char *key) {
    if (!g_deep_props_active || !key || key[0] == '\0') return nullptr;

    // Fast pre-filter: all spoofed keys begin with "ro."
    if (key[0] != 'r' || key[1] != 'o' || key[2] != '.') return nullptr;

    // CRITICAL: Never spoof ro.hardware.egl — libEGL.so uses it to dlopen the physical GPU HAL.
    if (std::strcmp(key, "ro.hardware.egl") == 0) return nullptr;

    const UnlockRule &r = g_active_rule;

    // Product namespace: ro.product.[<partition>.]{model,manufacturer,brand,device,name,marketname}
    if (std::strncmp(key, "ro.product.", 11) == 0) {
        const char *sub = key + 11;
        if (std::strcmp(sub, "board") == 0) {
            return non_empty_or(r.board, r.hardware);
        }
        const char *attr = nullptr;
        static constexpr const char *kScopes[] = {
            "system.", "vendor.", "odm.", "product.", "system_ext.",
            "vendor_dlkm.", "odm_dlkm.", "bootimage.", nullptr
        };
        bool scoped = false;
        for (int i = 0; kScopes[i] != nullptr; ++i) {
            size_t slen = std::strlen(kScopes[i]);
            if (std::strncmp(sub, kScopes[i], slen) == 0) {
                attr = sub + slen;
                scoped = true;
                break;
            }
        }
        if (!scoped) attr = sub;

        if (std::strcmp(attr, "model") == 0 || std::strcmp(attr, "marketname") == 0) {
            return non_empty_or(r.model, nullptr);
        }
        if (std::strcmp(attr, "manufacturer") == 0) return non_empty_or(r.manufacturer, nullptr);
        if (std::strcmp(attr, "brand") == 0) return non_empty_or(r.brand, nullptr);
        if (std::strcmp(attr, "device") == 0) return non_empty_or(r.device, nullptr);
        if (std::strcmp(attr, "name") == 0) return non_empty_or(r.product, nullptr);
        return nullptr;
    }

    // Build device/product/model aliases read by some Unity/UE4 SDKs
    if (std::strcmp(key, "ro.build.product") == 0) {
        return non_empty_or(r.product, r.device);
    }
    if (std::strcmp(key, "ro.build.device") == 0) {
        return non_empty_or(r.device, r.product);
    }
    if (std::strcmp(key, "ro.build.model") == 0) {
        return non_empty_or(r.model, nullptr);
    }

    // Platform / Hardware / SoC identifiers
    if (std::strcmp(key, "ro.board.platform") == 0 ||
        std::strcmp(key, "ro.mediatek.platform") == 0 ||
        std::strcmp(key, "ro.soc.board") == 0) {
        return non_empty_or(r.board, r.hardware);
    }
    if (std::strcmp(key, "ro.hardware") == 0 ||
        std::strcmp(key, "ro.boot.hardware") == 0) {
        return non_empty_or(r.hardware, r.board);
    }
    if (std::strcmp(key, "ro.hardware.chipname") == 0 ||
        std::strcmp(key, "ro.chipname") == 0) {
        return non_empty_or(r.soc_model, r.board);
    }
    if (std::strcmp(key, "ro.soc.manufacturer") == 0) {
        return non_empty_or(r.soc_manuf, nullptr);
    }
    if (std::strcmp(key, "ro.soc.model") == 0) {
        return non_empty_or(r.soc_model, r.board);
    }

    // Build fingerprints
    if (std::strcmp(key, "ro.build.fingerprint") == 0 ||
        std::strcmp(key, "ro.system.build.fingerprint") == 0 ||
        std::strcmp(key, "ro.system_ext.build.fingerprint") == 0 ||
        std::strcmp(key, "ro.vendor.build.fingerprint") == 0 ||
        std::strcmp(key, "ro.odm.build.fingerprint") == 0 ||
        std::strcmp(key, "ro.product.build.fingerprint") == 0 ||
        std::strcmp(key, "ro.bootimage.build.fingerprint") == 0) {
        return non_empty_or(r.fingerprint, nullptr);
    }

    return nullptr;
}

static int hook_system_property_get(const char *name, char *value) {
    if (g_deep_props_active && name && value) {
        const char *spoof = lookup_spoofed_prop(name);
        if (spoof) {
            size_t len = std::strlen(spoof);
            if (len >= PROP_BUF_MAX) len = PROP_BUF_MAX - 1;
            std::memcpy(value, spoof, len);
            value[len] = '\0';
            return static_cast<int>(len);
        }
    }
    if (g_orig_prop_get) {
        return g_orig_prop_get(name, value);
    }
    PropGetFn fallback = reinterpret_cast<PropGetFn>(dlsym(RTLD_NEXT, "__system_property_get"));
    return fallback ? fallback(name, value) : 0;
}

static int hook_cutils_property_get(const char *key, char *value, const char *default_value) {
    if (g_deep_props_active && key && value) {
        const char *spoof = lookup_spoofed_prop(key);
        if (spoof) {
            size_t len = std::strlen(spoof);
            if (len >= PROP_BUF_MAX) len = PROP_BUF_MAX - 1;
            std::memcpy(value, spoof, len);
            value[len] = '\0';
            return static_cast<int>(len);
        }
    }
    if (g_orig_cutils_prop_get) {
        return g_orig_cutils_prop_get(key, value, default_value);
    }
    CutilsPropGetFn fallback = reinterpret_cast<CutilsPropGetFn>(dlsym(RTLD_NEXT, "property_get"));
    if (fallback) {
        return fallback(key, value, default_value);
    }
    if (value) {
        if (default_value) {
            size_t dlen = std::strlen(default_value);
            if (dlen >= PROP_BUF_MAX) dlen = PROP_BUF_MAX - 1;
            std::memcpy(value, default_value, dlen);
            value[dlen] = '\0';
            return static_cast<int>(dlen);
        }
        value[0] = '\0';
    }
    return 0;
}

struct PropCbCtx {
    PropUserCbFn orig_cb;
    void *orig_cookie;
};

static void prop_cb_thunk(void *raw_ctx, const char *name, const char *value, uint32_t serial) {
    auto *ctx = static_cast<PropCbCtx *>(raw_ctx);
    if (!ctx || !ctx->orig_cb) return;
    if (g_deep_props_active && name) {
        const char *spoof = lookup_spoofed_prop(name);
        if (spoof) {
            ctx->orig_cb(ctx->orig_cookie, name, spoof, serial);
            return;
        }
    }
    ctx->orig_cb(ctx->orig_cookie, name, value, serial);
}

static void hook_system_property_read_callback(const void *pi, PropUserCbFn callback, void *cookie) {
    if (!pi || !callback) return;
    PropReadCbFn orig = g_orig_prop_read_cb;
    if (!orig) {
        orig = reinterpret_cast<PropReadCbFn>(dlsym(RTLD_NEXT, "__system_property_read_callback"));
    }
    if (!orig) return;
    PropCbCtx ctx{callback, cookie};
    orig(pi, prop_cb_thunk, &ctx);
}

static jstring JNICALL hook_jni_native_get(JNIEnv *env, jclass clazz, jstring key_jstr, jstring def_jstr) {
    if (g_deep_props_active && env && key_jstr) {
        const char *key = env->GetStringUTFChars(key_jstr, nullptr);
        if (key) {
            const char *spoof = lookup_spoofed_prop(key);
            env->ReleaseStringUTFChars(key_jstr, key);
            if (spoof) {
                jstring jspoof = env->NewStringUTF(spoof);
                if (env->ExceptionCheck()) {
                    env->ExceptionClear();
                } else if (jspoof) {
                    return jspoof;
                }
            }
        }
    }
    if (g_orig_jni_native_get) {
        return g_orig_jni_native_get(env, clazz, key_jstr, def_jstr);
    }
    return def_jstr;
}

static jstring JNICALL hook_jni_native_get_single(JNIEnv *env, jclass clazz, jstring key_jstr) {
    if (g_deep_props_active && env && key_jstr) {
        const char *key = env->GetStringUTFChars(key_jstr, nullptr);
        if (key) {
            const char *spoof = lookup_spoofed_prop(key);
            env->ReleaseStringUTFChars(key_jstr, key);
            if (spoof) {
                jstring jspoof = env->NewStringUTF(spoof);
                if (env->ExceptionCheck()) {
                    env->ExceptionClear();
                } else if (jspoof) {
                    return jspoof;
                }
            }
        }
    }
    if (g_orig_jni_native_get_single) {
        return g_orig_jni_native_get_single(env, clazz, key_jstr);
    }
    return env ? env->NewStringUTF("") : nullptr;
}

static const unsigned char *hook_gl_get_string(unsigned int name) {
    if (g_gpu_spoof_active) {
        if (name == kGlRendererEnum && g_gpu_renderer[0] != '\0') {
            return reinterpret_cast<const unsigned char *>(g_gpu_renderer);
        }
        if (name == kGlVendorEnum && g_gpu_vendor[0] != '\0') {
            return reinterpret_cast<const unsigned char *>(g_gpu_vendor);
        }
    }
    if (g_orig_gl_get_string) {
        return g_orig_gl_get_string(name);
    }
    GlGetStringFn fallback = reinterpret_cast<GlGetStringFn>(dlsym(RTLD_NEXT, "glGetString"));
    return fallback ? fallback(name) : nullptr;
}

static jstring maybe_spoof_gl_jstring(JNIEnv *env, jint name) {
    if (!g_gpu_spoof_active || !env) return nullptr;
    const char *val = nullptr;
    if (static_cast<unsigned int>(name) == kGlRendererEnum && g_gpu_renderer[0] != '\0') {
        val = g_gpu_renderer;
    } else if (static_cast<unsigned int>(name) == kGlVendorEnum && g_gpu_vendor[0] != '\0') {
        val = g_gpu_vendor;
    }
    if (!val) return nullptr;
    jstring jval = env->NewStringUTF(val);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return nullptr;
    }
    return jval;
}

static jstring JNICALL hook_jni_gles20_get_string(JNIEnv *env, jclass clazz, jint name) {
    if (jstring spoofed = maybe_spoof_gl_jstring(env, name)) {
        return spoofed;
    }
    if (g_orig_jni_gles20_get_string) {
        return g_orig_jni_gles20_get_string(env, clazz, name);
    }
    return nullptr;
}

static jstring JNICALL hook_jni_gles10_get_string(JNIEnv *env, jclass clazz, jint name) {
    if (jstring spoofed = maybe_spoof_gl_jstring(env, name)) {
        return spoofed;
    }
    if (g_orig_jni_gles10_get_string) {
        return g_orig_jni_gles10_get_string(env, clazz, name);
    }
    return nullptr;
}

static constexpr uint32_t kSymPropGet = 1u << 0;
static constexpr uint32_t kSymPropCb  = 1u << 1;
static constexpr uint32_t kSymCutils  = 1u << 2;
static constexpr uint32_t kSymGlStr   = 1u << 3;

struct MapTarget {
    dev_t dev;
    ino_t ino;
    uint32_t sym_mask;
    char path[128];
};

static uint32_t match_target_lib_mask(const char *path_start, const char *line_end) {
    struct LibSpec {
        const char *suffix;
        uint32_t mask;
    };
    static constexpr LibSpec kSpecs[] = {
        {"/libandroid_runtime.so", kSymPropGet | kSymPropCb | kSymCutils | kSymGlStr},
        {"/libcutils.so",          kSymPropGet | kSymPropCb | kSymCutils},
        {"/libhwui.so",            kSymPropGet | kSymPropCb | kSymGlStr},
        {"/libbase.so",            kSymPropGet | kSymPropCb},
        {"/libart.so",             kSymPropGet},
        {"/libgui.so",             kSymPropCb},
        {"/libui.so",              kSymPropGet},
        {nullptr,                  0u}
    };
    size_t plen = static_cast<size_t>(line_end - path_start);
    for (int i = 0; kSpecs[i].suffix != nullptr; ++i) {
        size_t llen = std::strlen(kSpecs[i].suffix);
        if (plen >= llen && std::memcmp(line_end - llen, kSpecs[i].suffix, llen) == 0) {
            return kSpecs[i].mask;
        }
    }
    return 0u;
}

static size_t collect_target_elfs(MapTarget *out, size_t max_entries) {
    int fd = open("/proc/self/maps", O_RDONLY | O_CLOEXEC);
    if (fd < 0) return 0;

    char buf[4096];
    size_t carry = 0;
    size_t count = 0;

    while (count < max_entries) {
        ssize_t n = read(fd, buf + carry, sizeof(buf) - 1 - carry);
        if (n <= 0) break;
        size_t total = carry + static_cast<size_t>(n);
        buf[total] = '\0';

        char *line = buf;
        while (count < max_entries) {
            char *nl = std::strchr(line, '\n');
            if (!nl) break;

            unsigned int maj = 0, min = 0;
            unsigned long long ino = 0;
            int path_offset = 0;
            if (std::sscanf(line, "%*x-%*x %*s %*x %x:%x %llu %n", &maj, &min, &ino, &path_offset) >= 3 &&
                path_offset > 0 && ino != 0) {
                const char *path = line + path_offset;
                while (path < nl && is_space(*path)) ++path;
                const char *end = nl;
                while (end > path && is_space(end[-1])) --end;
                uint32_t sym_mask = (end > path) ? match_target_lib_mask(path, end) : 0u;
                if (sym_mask != 0u) {
                    dev_t dev = makedev(maj, min);
                    bool seen = false;
                    for (size_t i = 0; i < count; ++i) {
                        if (out[i].dev == dev && out[i].ino == static_cast<ino_t>(ino)) {
                            seen = true;
                            break;
                        }
                    }
                    if (!seen) {
                        MapTarget mt{};
                        mt.dev = dev;
                        mt.ino = static_cast<ino_t>(ino);
                        mt.sym_mask = sym_mask;
                        size_t plen = static_cast<size_t>(end - path);
                        if (plen >= sizeof(mt.path)) plen = sizeof(mt.path) - 1;
                        std::memcpy(mt.path, path, plen);
                        mt.path[plen] = '\0';
                        out[count++] = mt;
                    }
                }
            }
            line = nl + 1;
        }

        carry = static_cast<size_t>((buf + total) - line);
        if (carry >= sizeof(buf) - 1) {
            carry = 0;
        } else if (carry > 0 && line != buf) {
            std::memmove(buf, line, carry);
        }
    }

    close(fd);
    return count;
}

static void set_build_field(JNIEnv *env, jclass build_cls, const char *name, const char *value) {
    if (!env || !build_cls || !value || value[0] == '\0') return;
    jfieldID fid = env->GetStaticFieldID(build_cls, name, "Ljava/lang/String;");
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return;
    }
    if (!fid) return;
    jstring jval = env->NewStringUTF(value);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return;
    }
    if (jval) {
        env->SetStaticObjectField(build_cls, fid, jval);
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
        }
        env->DeleteLocalRef(jval);
    }
}

template <typename FnPtr>
static FnPtr first_non_null(void *const *slots, size_t n) {
    for (size_t i = 0; i < n; ++i) {
        if (slots[i] != nullptr) {
            return reinterpret_cast<FnPtr>(slots[i]);
        }
    }
    return nullptr;
}

static size_t count_non_null(void *const *slots, size_t n) {
    size_t c = 0;
    for (size_t i = 0; i < n; ++i) {
        if (slots[i] != nullptr) ++c;
    }
    return c;
}

static void install_hooks(zygisk::Api *api, JNIEnv *env, bool need_deep, bool need_gpu) {
    if (!api || !env || (!need_deep && !need_gpu)) return;

    struct timeval tv_start{};
    gettimeofday(&tv_start, nullptr);

    if (need_deep) {
        JNINativeMethod jni_two_args[] = {
            {
                const_cast<char *>("native_get"),
                const_cast<char *>("(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"),
                reinterpret_cast<void *>(hook_jni_native_get)
            }
        };
        api->hookJniNativeMethods(env, "android/os/SystemProperties", jni_two_args, 1);
        if (env->ExceptionCheck()) env->ExceptionClear();
        g_orig_jni_native_get = reinterpret_cast<SysPropNativeGetFn>(jni_two_args[0].fnPtr);

        JNINativeMethod jni_one_arg[] = {
            {
                const_cast<char *>("native_get"),
                const_cast<char *>("(Ljava/lang/String;)Ljava/lang/String;"),
                reinterpret_cast<void *>(hook_jni_native_get_single)
            }
        };
        api->hookJniNativeMethods(env, "android/os/SystemProperties", jni_one_arg, 1);
        if (env->ExceptionCheck()) env->ExceptionClear();
        g_orig_jni_native_get_single = reinterpret_cast<SysPropNativeGetSingleFn>(jni_one_arg[0].fnPtr);
    }

    if (need_gpu) {
        JNINativeMethod gl20_methods[] = {
            {
                const_cast<char *>("glGetString"),
                const_cast<char *>("(I)Ljava/lang/String;"),
                reinterpret_cast<void *>(hook_jni_gles20_get_string)
            }
        };
        api->hookJniNativeMethods(env, "android/opengl/GLES20", gl20_methods, 1);
        if (env->ExceptionCheck()) env->ExceptionClear();
        g_orig_jni_gles20_get_string = reinterpret_cast<JniGlGetStringFn>(gl20_methods[0].fnPtr);

        JNINativeMethod gl10_methods[] = {
            {
                const_cast<char *>("glGetString"),
                const_cast<char *>("(I)Ljava/lang/String;"),
                reinterpret_cast<void *>(hook_jni_gles10_get_string)
            }
        };
        api->hookJniNativeMethods(env, "android/opengl/GLES10", gl10_methods, 1);
        if (env->ExceptionCheck()) env->ExceptionClear();
        g_orig_jni_gles10_get_string = reinterpret_cast<JniGlGetStringFn>(gl10_methods[0].fnPtr);
    }

    static constexpr size_t kMaxTargets = 32;
    MapTarget targets[kMaxTargets];
    size_t n_targets = collect_target_elfs(targets, kMaxTargets);

    void *orig_get_slots[kMaxTargets] = {};
    void *orig_cb_slots[kMaxTargets] = {};
    void *orig_cutils_slots[kMaxTargets] = {};
    void *orig_gl_slots[kMaxTargets] = {};
    size_t n_reg = 0;

    for (size_t i = 0; i < n_targets; ++i) {
        const uint32_t m = targets[i].sym_mask;
        if (need_deep) {
            if ((m & kSymPropGet) != 0u) {
                api->pltHookRegister(targets[i].dev, targets[i].ino, "__system_property_get",
                                     reinterpret_cast<void *>(hook_system_property_get), &orig_get_slots[i]);
                ++n_reg;
            }
            if ((m & kSymPropCb) != 0u) {
                api->pltHookRegister(targets[i].dev, targets[i].ino, "__system_property_read_callback",
                                     reinterpret_cast<void *>(hook_system_property_read_callback), &orig_cb_slots[i]);
                ++n_reg;
            }
            if ((m & kSymCutils) != 0u) {
                api->pltHookRegister(targets[i].dev, targets[i].ino, "property_get",
                                     reinterpret_cast<void *>(hook_cutils_property_get), &orig_cutils_slots[i]);
                ++n_reg;
            }
        }
        if (need_gpu && (m & kSymGlStr) != 0u) {
            api->pltHookRegister(targets[i].dev, targets[i].ino, "glGetString",
                                 reinterpret_cast<void *>(hook_gl_get_string), &orig_gl_slots[i]);
            ++n_reg;
        }
    }

    // Single fast batch commit (Zygisk Next applies all matching slots even if an optional symbol is absent on a vendor lib).
    bool batch_ok = (n_reg > 0) ? api->pltHookCommit() : false;

    if (need_deep) {
        g_orig_prop_get = first_non_null<PropGetFn>(orig_get_slots, n_targets);
        g_orig_prop_read_cb = first_non_null<PropReadCbFn>(orig_cb_slots, n_targets);
        g_orig_cutils_prop_get = first_non_null<CutilsPropGetFn>(orig_cutils_slots, n_targets);
    }
    if (need_gpu) {
        g_orig_gl_get_string = first_non_null<GlGetStringFn>(orig_gl_slots, n_targets);
    }

    size_t plt_hits = count_non_null(orig_get_slots, n_targets)
                    + count_non_null(orig_cb_slots, n_targets)
                    + count_non_null(orig_cutils_slots, n_targets)
                    + count_non_null(orig_gl_slots, n_targets);

    struct timeval tv_end{};
    gettimeofday(&tv_end, nullptr);
    long long elapsed_ms = (static_cast<long long>(tv_end.tv_sec - tv_start.tv_sec) * 1000LL)
                         + (static_cast<long long>(tv_end.tv_usec - tv_start.tv_usec) / 1000LL);

    LOGD("Hooks active (pkg=%s preset=%s flags=%u elfs=%zu reg=%zu hits=%zu batch_ok=%d jni2=%d jni1=%d prop_get=%d prop_cb=%d cutils=%d gpu_plt=%d ms=%lld)",
         g_active_rule.pkg,
         g_active_rule.preset,
         g_active_rule.flags,
         n_targets,
         n_reg,
         plt_hits,
         batch_ok ? 1 : 0,
         g_orig_jni_native_get != nullptr ? 1 : 0,
         g_orig_jni_native_get_single != nullptr ? 1 : 0,
         g_orig_prop_get != nullptr ? 1 : 0,
         g_orig_prop_read_cb != nullptr ? 1 : 0,
         g_orig_cutils_prop_get != nullptr ? 1 : 0,
         g_orig_gl_get_string != nullptr ? 1 : 0,
         elapsed_ms);
}

static bool has_module_flag_file(zygisk::Api *api, const char *filename, const char *fallback_path) {
    int mod_fd = api ? api->getModuleDir() : -1;
    if (mod_fd >= 0) {
        bool exists = (faccessat(mod_fd, filename, F_OK, 0) == 0);
        close(mod_fd);
        if (exists) return true;
    }
    return access(fallback_path, F_OK) == 0;
}

static bool is_unlocker_disabled(zygisk::Api *api) {
    return has_module_flag_file(api, "unlocker_disabled", "/data/adb/modules/Lynx/unlocker_disabled");
}

static bool is_debug_enabled(zygisk::Api *api) {
    return has_module_flag_file(api, "unlocker_debug", "/data/adb/modules/Lynx/unlocker_debug");
}

static bool is_protected_or_financial_pkg(const char *base_pkg) {
    if (!base_pkg || base_pkg[0] == '\0') return true;
    if (std::strncmp(base_pkg, "com.google.android.gms.", 23) == 0) return true;
    if (std::strncmp(base_pkg, "id.bmri.", 8) == 0) return true;
    if (std::strncmp(base_pkg, "id.co.bri.", 10) == 0) return true;
    if (std::strncmp(base_pkg, "id.co.seabank.", 14) == 0) return true;
    if (std::strncmp(base_pkg, "id.co.cimbniaga.", 16) == 0) return true;
    if (std::strncmp(base_pkg, "id.co.btn.", 10) == 0) return true;
    if (std::strncmp(base_pkg, "com.bca.", 8) == 0) return true;
    if (std::strncmp(base_pkg, "com.btpn.", 9) == 0) return true;
    if (std::strncmp(base_pkg, "com.gojek.", 10) == 0) return true;
    static constexpr const char *kProtected[] = {
        // Core Android, GMS, Root Managers & Lynx itself
        "com.google.android.gms",
        "com.android.vending",
        "com.android.gsf",
        "com.android.systemui",
        "android",
        "com.android.phone",
        "com.android.nfc",
        "com.android.webview",
        "com.google.android.webview",
        "com.android.chrome",
        "com.noir.lynx",
        "me.weishu.kernelsu",
        "com.rifsxd.ksunext",
        "com.topjohnwu.magisk",
        // Indonesian Banking, E-Wallet, Fintech & Anti-Root Sensitive Apps
        "id.bmri.livin",
        "id.dana",
        "com.gojek.gopay",
        "com.gojek.app",
        "com.gojek.partner",
        "id.krom.app",
        "id.co.seabank.android",
        "com.bca",
        "com.bca.mybca.omni.android",
        "com.bca.blu",
        "id.co.bri.brimo",
        "bri.delivery.brimobile",
        "com.bsm.activity2",
        "ovo.id",
        "com.shopee.id",
        "com.shopeepay.id",
        "id.co.bankraya",
        "com.btpn.dc",
        "com.btpn.wow",
        "com.jago.digitalBanking",
        "com.cimb.octomobile",
        "com.bni.wondr",
        "src.com.bni",
        "id.co.bni",
        "com.telkom.mwallet",
        "id.co.bankmega.msmile",
        "com.bankmega.msmile",
        "id.co.permata.permataMobile",
        "net.myinfosys.PermataMobileX",
        "id.co.danamon.dbankpro",
        "id.co.btn.mobilebanking.android",
        "id.co.btn.bale",
        "com.akulaku.android",
        "com.kredivo.android",
        "com.bibit.bibitid",
        "com.stockbit.android",
        "com.ajaib.co.id",
        "id.co.pluang",
        "com.pintu.pintu",
        "com.grabtaxi.passenger",
        "com.tokopedia.tkpd",
        "com.paypal.android.p2pmobile",
        "com.google.android.apps.walletnfcrel",
        nullptr
    };
    for (int i = 0; kProtected[i] != nullptr; ++i) {
        if (std::strcmp(base_pkg, kProtected[i]) == 0) return true;
    }
    return false;
}

static bool is_ignored_subprocess(const char *raw_name) {
    if (!raw_name) return false;
    const char *colon = std::strchr(raw_name, ':');
    if (!colon || colon[1] == '\0') return false;
    const char *sub = colon + 1;

    static constexpr const char *kSkipSubprocs[] = {
        "webview",
        "push",
        "crash",
        "remote",
        "sandboxed",
        "privileged",
        "downloader",
        "channel",
        "beacon",
        "firebase",
        "bdservice",
        "xg_",
        "tinker",
        "service",
        nullptr
    };
    for (int i = 0; kSkipSubprocs[i] != nullptr; ++i) {
        if (contains_icase(sub, kSkipSubprocs[i])) {
            return true;
        }
    }
    return false;
}

static void report_hook_to_companion(zygisk::Api *api, const UnlockRule &rule, bool dlclose_planned) {
    if (!api) return;
    int fd = api->connectCompanion();
    if (fd < 0) return;

    struct timeval tv;
    tv.tv_sec = 0;
    tv.tv_usec = 100000; // 100 ms bounded IPC timeout
    setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &tv, sizeof(tv));
    setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &tv, sizeof(tv));

    HookReport rep;
    std::memset(&rep, 0, sizeof(rep));
    rep.magic = kHookReportMagic;
    rep.pid = static_cast<int32_t>(getpid());
    rep.flags = rule.flags;
    rep.dlclose_planned = dlclose_planned ? 1u : 0u;
    std::snprintf(rep.pkg, sizeof(rep.pkg), "%s", rule.pkg);
    std::snprintf(rep.preset, sizeof(rep.preset), "%s", rule.preset);
    std::snprintf(rep.model, sizeof(rep.model), "%s", rule.model);
    std::snprintf(rep.gpu_renderer, sizeof(rep.gpu_renderer), "%s", rule.gpu_renderer);

    const uint8_t *ptr = reinterpret_cast<const uint8_t *>(&rep);
    size_t left = sizeof(rep);
    while (left > 0) {
        ssize_t n = send(fd, ptr, left, MSG_NOSIGNAL);
        if (n <= 0) break;
        ptr += n;
        left -= static_cast<size_t>(n);
    }
    close(fd);
}

static void sanitize_log_field(char *s, size_t cap) {
    if (!s || cap == 0) return;
    s[cap - 1] = '\0';
    for (size_t i = 0; i < cap && s[i] != '\0'; ++i) {
        if (s[i] == '|' || s[i] == '\n' || s[i] == '\r') {
            s[i] = '_';
        }
    }
}

static void lynx_unlock_companion(int client_fd) {
    if (client_fd < 0) return;

    struct timeval tv;
    tv.tv_sec = 1;
    tv.tv_usec = 0;
    setsockopt(client_fd, SOL_SOCKET, SO_RCVTIMEO, &tv, sizeof(tv));

    HookReport rep;
    std::memset(&rep, 0, sizeof(rep));
    uint8_t *dst = reinterpret_cast<uint8_t *>(&rep);
    size_t got = 0;
    while (got < sizeof(rep)) {
        ssize_t n = read(client_fd, dst + got, sizeof(rep) - got);
        if (n <= 0) break;
        got += static_cast<size_t>(n);
    }
    close(client_fd);

    if (got != sizeof(rep) || rep.magic != kHookReportMagic) return;

    sanitize_log_field(rep.pkg, sizeof(rep.pkg));
    sanitize_log_field(rep.preset, sizeof(rep.preset));
    sanitize_log_field(rep.model, sizeof(rep.model));
    sanitize_log_field(rep.gpu_renderer, sizeof(rep.gpu_renderer));

    static constexpr const char *kLogPath = "/data/adb/modules/Lynx/unlocker_runtime.log";
    static constexpr const char *kTmpPath = "/data/adb/modules/Lynx/.unlocker_runtime.log.tmp";

    char new_line[512];
    const long long now_sec = static_cast<long long>(std::time(nullptr));
    int line_len = std::snprintf(
        new_line,
        sizeof(new_line),
        "%lld|%d|%s|%s|%s|%u|%u|%s\n",
        now_sec,
        static_cast<int>(rep.pid),
        rep.pkg,
        rep.preset,
        rep.model,
        rep.flags,
        static_cast<unsigned int>(rep.dlclose_planned),
        rep.gpu_renderer
    );
    if (line_len <= 0) return;

    pthread_mutex_lock(&g_log_mutex);

    char existing[8192];
    ssize_t ex_total = 0;
    int rfd = open(kLogPath, O_RDONLY | O_CLOEXEC);
    if (rfd >= 0) {
        while (ex_total < static_cast<ssize_t>(sizeof(existing) - 1)) {
            ssize_t n = read(rfd, existing + ex_total, sizeof(existing) - 1 - static_cast<size_t>(ex_total));
            if (n <= 0) break;
            ex_total += n;
        }
        close(rfd);
    }
    existing[ex_total] = '\0';

    const char *line_starts[64] = {};
    size_t line_lens[64] = {};
    size_t n_lines = 0;
    const char *cur = existing;
    while (*cur != '\0' && n_lines < 64) {
        const char *nl = std::strchr(cur, '\n');
        size_t len = nl ? static_cast<size_t>(nl - cur) : std::strlen(cur);
        if (len > 0) {
            line_starts[n_lines] = cur;
            line_lens[n_lines] = len;
            ++n_lines;
        }
        if (!nl) break;
        cur = nl + 1;
    }

    int wfd = open(kTmpPath, O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0644);
    if (wfd >= 0) {
        const size_t start_idx = (n_lines > 19) ? (n_lines - 19) : 0;
        for (size_t i = start_idx; i < n_lines; ++i) {
            write(wfd, line_starts[i], line_lens[i]);
            write(wfd, "\n", 1);
        }
        write(wfd, new_line, static_cast<size_t>(line_len));
        fsync(wfd);
        close(wfd);
        chmod(kTmpPath, 0644);
        rename(kTmpPath, kLogPath);
        chmod(kLogPath, 0644);
    }

    pthread_mutex_unlock(&g_log_mutex);
}

class LynxUnlockModule : public zygisk::ModuleBase {
public:
    void onLoad(zygisk::Api *api, JNIEnv *env) override {
        this->api_ = api;
        this->env_ = env;
    }

    void preAppSpecialize(zygisk::AppSpecializeArgs *args) override {
        matched_ = false;
        g_debug_log = false;

        if (!args || !env_ || !args->nice_name) {
            if (api_) api_->setOption(zygisk::Option::DLCLOSE_MODULE_LIBRARY);
            return;
        }

        const char *raw_name = env_->GetStringUTFChars(args->nice_name, nullptr);
        if (!raw_name) {
            if (api_) api_->setOption(zygisk::Option::DLCLOSE_MODULE_LIBRARY);
            return;
        }

        char base_pkg[128];
        const char *colon = std::strchr(raw_name, ':');
        size_t pkg_len = colon ? static_cast<size_t>(colon - raw_name) : std::strlen(raw_name);
        if (pkg_len >= sizeof(base_pkg)) pkg_len = sizeof(base_pkg) - 1;
        std::memcpy(base_pkg, raw_name, pkg_len);
        base_pkg[pkg_len] = '\0';

        char proc_copy[160];
        std::strncpy(proc_copy, raw_name, sizeof(proc_copy) - 1);
        proc_copy[sizeof(proc_copy) - 1] = '\0';
        env_->ReleaseStringUTFChars(args->nice_name, raw_name);

        // Zero-Leak Fast Bailout: ZERO file syscalls, ZERO companion IPC, ZERO logging
        // for system/GMS/root managers and Indonesian banking/e-wallet/fintech apps.
        if (is_protected_or_financial_pkg(base_pkg)) {
            if (api_) api_->setOption(zygisk::Option::DLCLOSE_MODULE_LIBRARY);
            return;
        }

        g_debug_log = is_debug_enabled(api_);

        if (is_unlocker_disabled(api_) || !load_rule_for_package(api_, base_pkg, rule_)) {
            if (api_) api_->setOption(zygisk::Option::DLCLOSE_MODULE_LIBRARY);
            return;
        }

        if ((rule_.flags & FLAG_MAIN_PROC_ONLY) != 0 && is_ignored_subprocess(proc_copy)) {
            LOGD("Skipped helper subproc %s for %s", proc_copy, base_pkg);
            if (api_) api_->setOption(zygisk::Option::DLCLOSE_MODULE_LIBRARY);
            return;
        }

        matched_ = true;
        const bool need_deep = (rule_.flags & FLAG_DEEP_PROPS) != 0;
        const bool need_gpu = ((rule_.flags & FLAG_GPU_SPOOF) != 0) && (rule_.gpu_renderer[0] != '\0');
        const bool dlclose_planned = (!need_deep && !need_gpu);

        report_hook_to_companion(api_, rule_, dlclose_planned);

        LOGD("Matched %s (proc=%s) -> preset=%s model=%s flags=%u dlclose=%d",
             base_pkg, proc_copy, rule_.preset, rule_.model, rule_.flags, dlclose_planned ? 1 : 0);
    }

    void postAppSpecialize(const zygisk::AppSpecializeArgs * /*args*/) override {
        if (!matched_ || !env_) return;

        if ((rule_.flags & FLAG_JAVA_BUILD) != 0) {
            jclass build_cls = env_->FindClass("android/os/Build");
            if (env_->ExceptionCheck()) {
                env_->ExceptionClear();
            } else if (build_cls) {
                set_build_field(env_, build_cls, "MANUFACTURER", rule_.manufacturer);
                set_build_field(env_, build_cls, "BRAND", rule_.brand);
                set_build_field(env_, build_cls, "MODEL", rule_.model);
                set_build_field(env_, build_cls, "DEVICE", rule_.device);
                set_build_field(env_, build_cls, "PRODUCT", rule_.product);
                set_build_field(env_, build_cls, "BOARD", rule_.board);
                set_build_field(env_, build_cls, "HARDWARE", rule_.hardware);
                set_build_field(env_, build_cls, "FINGERPRINT", rule_.fingerprint);
                set_build_field(env_, build_cls, "SOC_MANUFACTURER", rule_.soc_manuf);
                set_build_field(env_, build_cls, "SOC_MODEL", rule_.soc_model);
                env_->DeleteLocalRef(build_cls);
            }
        }

        const bool need_deep = (rule_.flags & FLAG_DEEP_PROPS) != 0;
        const bool need_gpu = ((rule_.flags & FLAG_GPU_SPOOF) != 0) && (rule_.gpu_renderer[0] != '\0');

        if (!need_deep && !need_gpu) {
            // Tier 1 Ultra-Stealth: Build fields are already patched in ART memory; unload .so cleanly.
            if (api_) api_->setOption(zygisk::Option::DLCLOSE_MODULE_LIBRARY);
            return;
        }

        std::memcpy(&g_active_rule, &rule_, sizeof(g_active_rule));
        if (need_deep) {
            g_deep_props_active = true;
        }
        if (need_gpu) {
            parse_gpu_identity(rule_.gpu_renderer, g_gpu_vendor, sizeof(g_gpu_vendor),
                               g_gpu_renderer, sizeof(g_gpu_renderer));
            g_gpu_spoof_active = (g_gpu_renderer[0] != '\0');
        }
        install_hooks(api_, env_, need_deep, need_gpu && g_gpu_spoof_active);
    }

    void preServerSpecialize(zygisk::ServerSpecializeArgs * /*args*/) override {
        if (api_) api_->setOption(zygisk::Option::DLCLOSE_MODULE_LIBRARY);
    }

private:
    zygisk::Api *api_ = nullptr;
    JNIEnv *env_ = nullptr;
    bool matched_ = false;
    UnlockRule rule_;
};

} // namespace

REGISTER_ZYGISK_MODULE(LynxUnlockModule)
REGISTER_ZYGISK_COMPANION(lynx_unlock_companion)
