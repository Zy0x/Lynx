#include <android/log.h>
#include <dlfcn.h>
#include <fcntl.h>
#include <jni.h>
#include <stdint.h>
#include <cstdlib>
#include <sys/stat.h>
#include <sys/sysmacros.h>
#include <unistd.h>

#include <cstdio>
#include <cstring>

#include "zygisk.hpp"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "LynxUnlock", __VA_ARGS__)

namespace {

static constexpr uint32_t FLAG_JAVA_BUILD = 1u << 0;
static constexpr uint32_t FLAG_DEEP_PROPS = 1u << 1;
static constexpr size_t PROP_BUF_MAX = 92; // Android PROP_VALUE_MAX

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
    char gpu_renderer[64] = {};
};

static UnlockRule g_active_rule;
static volatile bool g_deep_props_active = false;

using PropGetFn = int (*)(const char *, char *);
using PropUserCbFn = void (*)(void *, const char *, const char *, uint32_t);
using PropReadCbFn = void (*)(const void *, PropUserCbFn, void *);
using SysPropNativeGetFn = jstring (*)(JNIEnv *, jclass, jstring, jstring);

static PropGetFn g_orig_prop_get = nullptr;
static PropReadCbFn g_orig_prop_read_cb = nullptr;
static SysPropNativeGetFn g_orig_jni_native_get = nullptr;

static bool is_space(char c) {
    return c == ' ' || c == '\t' || c == '\r' || c == '\n';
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
    char clean[768];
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
    if ((out.flags & (FLAG_JAVA_BUILD | FLAG_DEEP_PROPS)) == 0) {
        out.flags = FLAG_JAVA_BUILD;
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

static const char *non_empty_or(const char *primary, const char *fallback) {
    if (primary && primary[0] != '\0') return primary;
    if (fallback && fallback[0] != '\0') return fallback;
    return nullptr;
}

static const char *lookup_spoofed_prop(const char *key) {
    if (!g_deep_props_active || !key || key[0] == '\0') return nullptr;

    // Fast pre-filter: all spoofed keys begin with "ro."
    if (key[0] != 'r' || key[1] != 'o' || key[2] != '.') return nullptr;

    const UnlockRule &r = g_active_rule;

    // Product namespace: ro.product.[system|vendor|odm|product|system_ext].{model,manufacturer,brand,device,name}
    if (std::strncmp(key, "ro.product.", 11) == 0) {
        const char *sub = key + 11;
        if (std::strcmp(sub, "board") == 0) {
            return non_empty_or(r.board, r.hardware);
        }
        const char *attr = nullptr;
        static constexpr const char *kScopes[] = {
            "system.", "vendor.", "odm.", "product.", "system_ext.", nullptr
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

        if (std::strcmp(attr, "model") == 0) return non_empty_or(r.model, nullptr);
        if (std::strcmp(attr, "manufacturer") == 0) return non_empty_or(r.manufacturer, nullptr);
        if (std::strcmp(attr, "brand") == 0) return non_empty_or(r.brand, nullptr);
        if (std::strcmp(attr, "device") == 0) return non_empty_or(r.device, nullptr);
        if (std::strcmp(attr, "name") == 0) return non_empty_or(r.product, nullptr);
        return nullptr;
    }

    // Platform / Hardware / SoC identifiers
    if (std::strcmp(key, "ro.board.platform") == 0 ||
        std::strcmp(key, "ro.mediatek.platform") == 0) {
        return non_empty_or(r.board, r.hardware);
    }
    if (std::strcmp(key, "ro.hardware") == 0 ||
        std::strcmp(key, "ro.boot.hardware") == 0) {
        return non_empty_or(r.hardware, r.board);
    }
    if (std::strcmp(key, "ro.hardware.chipname") == 0) {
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
        std::strcmp(key, "ro.vendor.build.fingerprint") == 0 ||
        std::strcmp(key, "ro.odm.build.fingerprint") == 0 ||
        std::strcmp(key, "ro.product.build.fingerprint") == 0) {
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

struct MapTarget {
    dev_t dev;
    ino_t ino;
};

static bool line_matches_target_lib(const char *path_start, const char *line_end) {
    static constexpr const char *kLibs[] = {
        "/libandroid_runtime.so",
        "/libhwui.so",
        "/libgui.so",
        "/libui.so",
        nullptr
    };
    size_t plen = static_cast<size_t>(line_end - path_start);
    for (int i = 0; kLibs[i] != nullptr; ++i) {
        size_t llen = std::strlen(kLibs[i]);
        if (plen >= llen && std::memcmp(line_end - llen, kLibs[i], llen) == 0) {
            return true;
        }
    }
    return false;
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

            // Parse "<addr> <perms> <offset> <maj>:<min> <ino> <path>"
            unsigned int maj = 0, min = 0;
            unsigned long long ino = 0;
            int path_offset = 0;
            if (std::sscanf(line, "%*x-%*x %*s %*x %x:%x %llu %n", &maj, &min, &ino, &path_offset) >= 3 &&
                path_offset > 0 && ino != 0) {
                const char *path = line + path_offset;
                while (path < nl && is_space(*path)) ++path;
                const char *end = nl;
                while (end > path && is_space(end[-1])) --end;
                if (end > path && line_matches_target_lib(path, end)) {
                    dev_t dev = makedev(maj, min);
                    bool seen = false;
                    for (size_t i = 0; i < count; ++i) {
                        if (out[i].dev == dev && out[i].ino == static_cast<ino_t>(ino)) {
                            seen = true;
                            break;
                        }
                    }
                    if (!seen) {
                        out[count++] = MapTarget{dev, static_cast<ino_t>(ino)};
                    }
                }
            }
            line = nl + 1;
        }

        carry = static_cast<size_t>((buf + total) - line);
        if (carry >= sizeof(buf) - 1) {
            // Line longer than buffer; discard and resync at next read.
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

static void install_deep_property_hooks(zygisk::Api *api, JNIEnv *env) {
    if (!api || !env) return;

    JNINativeMethod jni_methods[] = {
        {
            const_cast<char *>("native_get"),
            const_cast<char *>("(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"),
            reinterpret_cast<void *>(hook_jni_native_get)
        }
    };
    api->hookJniNativeMethods(env, "android/os/SystemProperties", jni_methods, 1);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
    g_orig_jni_native_get = reinterpret_cast<SysPropNativeGetFn>(jni_methods[0].fnPtr);

    MapTarget targets[16];
    size_t n_targets = collect_target_elfs(targets, 16);
    for (size_t i = 0; i < n_targets; ++i) {
        api->pltHookRegister(
            targets[i].dev,
            targets[i].ino,
            "__system_property_get",
            reinterpret_cast<void *>(hook_system_property_get),
            reinterpret_cast<void **>(&g_orig_prop_get)
        );
        api->pltHookRegister(
            targets[i].dev,
            targets[i].ino,
            "__system_property_read_callback",
            reinterpret_cast<void *>(hook_system_property_read_callback),
            reinterpret_cast<void **>(&g_orig_prop_read_cb)
        );
    }

    bool committed = (n_targets > 0) ? api->pltHookCommit() : false;
    LOGI("Deep hooks active (pkg=%s preset=%s elfs=%zu plt_ok=%d jni_ok=%d)",
         g_active_rule.pkg,
         g_active_rule.preset,
         n_targets,
         committed ? 1 : 0,
         g_orig_jni_native_get != nullptr ? 1 : 0);
}

static bool is_unlocker_disabled(zygisk::Api *api) {
    int mod_fd = api ? api->getModuleDir() : -1;
    if (mod_fd >= 0) {
        bool disabled = (faccessat(mod_fd, "unlocker_disabled", F_OK, 0) == 0);
        close(mod_fd);
        if (disabled) return true;
    }
    return access("/data/adb/modules/Lynx/unlocker_disabled", F_OK) == 0;
}

static bool is_protected_system_pkg(const char *base_pkg) {
    if (!base_pkg || base_pkg[0] == '\0') return true;
    static constexpr const char *kProtected[] = {
        "com.google.android.gms",
        "com.android.vending",
        "com.google.android.gsf",
        "com.android.systemui",
        "android",
        nullptr
    };
    for (int i = 0; kProtected[i] != nullptr; ++i) {
        if (std::strcmp(base_pkg, kProtected[i]) == 0) return true;
    }
    return false;
}

class LynxUnlockModule : public zygisk::ModuleBase {
public:
    void onLoad(zygisk::Api *api, JNIEnv *env) override {
        this->api_ = api;
        this->env_ = env;
    }

    void preAppSpecialize(zygisk::AppSpecializeArgs *args) override {
        matched_ = false;
        if (is_unlocker_disabled(api_)) {
            if (api_) api_->setOption(zygisk::Option::DLCLOSE_MODULE_LIBRARY);
            return;
        }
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

        if (is_protected_system_pkg(base_pkg) || !load_rule_for_package(api_, base_pkg, rule_)) {
            if (api_) api_->setOption(zygisk::Option::DLCLOSE_MODULE_LIBRARY);
            return;
        }

        matched_ = true;
        LOGI("Matched %s (proc=%s) -> preset=%s model=%s flags=%u",
             base_pkg, proc_copy, rule_.preset, rule_.model, rule_.flags);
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

        if ((rule_.flags & FLAG_DEEP_PROPS) != 0) {
            std::memcpy(&g_active_rule, &rule_, sizeof(g_active_rule));
            g_deep_props_active = true;
            install_deep_property_hooks(api_, env_);
        }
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
