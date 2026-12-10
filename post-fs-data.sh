#!/system/bin/sh
# Lynx Universal - Early Boot Stage (post-fs-data)
# Pure POSIX /system/bin/sh compliance (Android Toybox/ash)

MODPATH=${0%/*}
[ -d "$MODPATH" ] || MODPATH="/data/adb/modules/Lynx"

# Ensure executable permissions for core binaries
[ -f "$MODPATH/system/bin/busybox" ] && chmod 755 "$MODPATH/system/bin/busybox" 2>/dev/null
[ -f "$MODPATH/system/bin/Lxcore" ] && chmod 755 "$MODPATH/system/bin/Lxcore" 2>/dev/null
[ -f "$MODPATH/system/bin/lynx" ] && chmod 755 "$MODPATH/system/bin/lynx" 2>/dev/null
[ -f "$MODPATH/system/bin/lynxd" ] && chmod 755 "$MODPATH/system/bin/lynxd" 2>/dev/null

# Dynamic Zygote & USAP integrity guard before Zygote initialization
if [ -x "$MODPATH/system/bin/lynxd" ]; then
    PATH="/data/adb/ksu/bin:/data/adb/ap/bin:/data/adb/magisk:/system/bin:$PATH" \
        "$MODPATH/system/bin/lynxd" zygote-guard reconcile --early >/dev/null 2>&1
    PATH="/data/adb/ksu/bin:/data/adb/ap/bin:/data/adb/magisk:/system/bin:$PATH" \
        "$MODPATH/system/bin/lynxd" memory early-boot >/dev/null 2>&1
fi

# Note: Qualcomm thermal-engine.conf overlay is staged by customize.sh via KSU/Magisk/APatch
# native module overlay ($MODPATH/vendor/etc/) to avoid leaking raw bind-mounts in /proc/1/mountinfo.

# Early GSI / vendor Audio Policy AIDL compliance guard (before audioserver spins up)
if [ -f "$MODPATH/core/audio_policy_guard.sh" ]; then
    sh "$MODPATH/core/audio_policy_guard.sh" --early >/dev/null 2>&1 || true
fi

# Early cgroup v2 Freezer task_profiles.json guard (before system_server CachedAppOptimizer boots)
if [ -f "$MODPATH/core/freezer_profile_guard.sh" ]; then
    sh "$MODPATH/core/freezer_profile_guard.sh" --early >/dev/null 2>&1 || true
fi

exit 0
