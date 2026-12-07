#include <android/log.h>
#include <fcntl.h>
#include <jni.h>
#include <unistd.h>

#include <cstring>

#include "zygisk.hpp"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "LynxUnlock", __VA_ARGS__)

namespace {

struct UnlockRule {
    char pkg[128] = {};
    char preset[32] = {};
    char manufacturer[64] = {};
    char brand[64] = {};
    char model[64] = {};
    char device[64] = {};
    char product[64] = {};
};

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

static bool parse_rule_line(const char *line, size_t len, const char *target_pkg, UnlockRule &out) {
    char clean[512];
    copy_trimmed(line, len, clean, sizeof(clean));
    if (clean[0] == '\0' || clean[0] == '#') return false;

    const char *p = clean;
    char *fields[7] = {
        out.pkg, out.preset, out.manufacturer, out.brand, out.model, out.device, out.product
    };
    const size_t caps[7] = {
        sizeof(out.pkg), sizeof(out.preset), sizeof(out.manufacturer),
        sizeof(out.brand), sizeof(out.model), sizeof(out.device), sizeof(out.product)
    };

    for (int i = 0; i < 7; ++i) {
        const char *sep = (i < 6) ? std::strchr(p, '|') : nullptr;
        if (i < 6 && !sep) return false;
        size_t flen = sep ? static_cast<size_t>(sep - p) : std::strlen(p);
        copy_trimmed(p, flen, fields[i], caps[i]);
        if (sep) p = sep + 1;
    }

    return out.pkg[0] != '\0' && std::strcmp(out.pkg, target_pkg) == 0 && out.model[0] != '\0';
}

static bool load_rule_for_package(zygisk::Api *api, const char *base_pkg, UnlockRule &matched) {
    char buf[16384];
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

class LynxUnlockModule : public zygisk::ModuleBase {
public:
    void onLoad(zygisk::Api *api, JNIEnv *env) override {
        this->api_ = api;
        this->env_ = env;
    }

    void preAppSpecialize(zygisk::AppSpecializeArgs *args) override {
        matched_ = false;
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

        if (base_pkg[0] == '\0' || !load_rule_for_package(api_, base_pkg, rule_)) {
            if (api_) api_->setOption(zygisk::Option::DLCLOSE_MODULE_LIBRARY);
            return;
        }

        matched_ = true;
        LOGI("Matched %s (proc=%s) -> preset=%s model=%s",
             base_pkg, proc_copy, rule_.preset, rule_.model);
    }

    void postAppSpecialize(const zygisk::AppSpecializeArgs * /*args*/) override {
        if (!matched_ || !env_) return;

        jclass build_cls = env_->FindClass("android/os/Build");
        if (env_->ExceptionCheck()) {
            env_->ExceptionClear();
            return;
        }
        if (!build_cls) return;

        set_build_field(env_, build_cls, "MANUFACTURER", rule_.manufacturer);
        set_build_field(env_, build_cls, "BRAND", rule_.brand);
        set_build_field(env_, build_cls, "MODEL", rule_.model);
        set_build_field(env_, build_cls, "DEVICE", rule_.device);
        set_build_field(env_, build_cls, "PRODUCT", rule_.product);

        env_->DeleteLocalRef(build_cls);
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
