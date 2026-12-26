#!/system/bin/sh
# Lynx Universal — Android 12-15+ Cgroup v2 Freezer Profile Guard
# Fixes vendor /vendor/etc/task_profiles.json defining "Frozen"/"Unfrozen" with legacy
# cgroup v1 paths ("frozen/freezer.state" / JoinCgroup freezer) on kernels that expose
# cgroup v2 `cgroup.freeze` under /sys/fs/cgroup (common on MediaTek/Qualcomm A12-15 ports).
# Keeps all cached apps resident in RAM while reducing cached background CPU wakeups to 0%.

MODE="$1"
TARGET_JSON="/vendor/etc/task_profiles.json"
SYS_JSON="/system/etc/task_profiles.json"
CGROUPS_JSON="/system/etc/cgroups.json"
PATCHED_JSON="/dev/.lynx_vendor_task_profiles.json"
TMP_JSON="/dev/.lynx_vendor_task_profiles.tmp.$$"

[ -f "$TARGET_JSON" ] && [ -f "$SYS_JSON" ] && [ -f "$CGROUPS_JSON" ] || exit 0

# Precondition 1: Framework expects cgroup v2 freezer + cgroup.freeze
grep -q '"Cgroups2"' "$CGROUPS_JSON" 2>/dev/null || exit 0
grep -q '"Controller"[[:space:]]*:[[:space:]]*"freezer"' "$CGROUPS_JSON" 2>/dev/null || exit 0
grep -q '"cgroup\.freeze"' "$SYS_JSON" 2>/dev/null || exit 0

# Precondition 2: Kernel exposes cgroup v2 cgroup.freeze and NO cgroup v1 freezer is mounted
HAS_CG2_FREEZE=0
if [ -e /sys/fs/cgroup/uid_0/cgroup.freeze ] || [ -e /sys/fs/cgroup/cgroup.freeze ]; then
    HAS_CG2_FREEZE=1
elif awk '$1=="freezer" && $2==0 && $4==1 { ok=1 } END { exit(ok?0:1) }' /proc/cgroups 2>/dev/null; then
    HAS_CG2_FREEZE=1
fi
[ "$HAS_CG2_FREEZE" -eq 1 ] || exit 0
grep -q 'type cgroup .*freezer' /proc/mounts 2>/dev/null && exit 0

# Precondition 3: Vendor task_profiles.json actually contains legacy freezer definitions
if ! grep -qE '"frozen/freezer\.state"|"Controller"[[:space:]]*:[[:space:]]*"freezer"' "$TARGET_JSON" 2>/dev/null; then
    exit 0
fi

# Rewrite ONLY legacy cgroup v1 freezer attribute & Frozen/Unfrozen actions -> cgroup v2 cgroup.freeze
awk '
BEGIN {
    cur_prof = ""
    in_freezer_attr = 0
    replacing_join = 0
    changed = 0
}
{
    line = $0

    # Track FreezerState attribute block
    if (line ~ /"Name"[[:space:]]*:[[:space:]]*"FreezerState"/) {
        in_freezer_attr = 1
    }
    if (in_freezer_attr && line ~ /"File"[[:space:]]*:[[:space:]]*"frozen\/freezer\.state"/) {
        sub(/"frozen\/freezer\.state"/, "\"cgroup.freeze\"", line)
        in_freezer_attr = 0
        changed = 1
    } else if (in_freezer_attr && line ~ /\}/) {
        in_freezer_attr = 0
    }

    # Track profile name & rewrite JoinCgroup -> SetAttribute for Frozen/Unfrozen
    if (line ~ /"Name"[[:space:]]*:[[:space:]]*"Frozen"/) {
        cur_prof = "Frozen"
        replacing_join = 0
    } else if (line ~ /"Name"[[:space:]]*:[[:space:]]*"Unfrozen"/) {
        cur_prof = "Unfrozen"
        replacing_join = 0
    } else if (line ~ /"Name"[[:space:]]*:[[:space:]]*"FreezerThawed"/) {
        cur_prof = "FreezerThawed"
        replacing_join = 0
    } else if (line ~ /"Name"[[:space:]]*:[[:space:]]*"FreezerFrozen"/) {
        cur_prof = "FreezerFrozen"
        replacing_join = 0
    } else if (line ~ /"Name"[[:space:]]*:[[:space:]]*"[^"]+"/ && replacing_join == 0 && line !~ /"JoinCgroup"/) {
        # Reset cur_prof on entering any unrelated profile/action block
        if (line !~ /"SetAttribute"/ && line !~ /"FreezerState"/) {
            cur_prof = ""
        }
    } else if (line ~ /"Actions"[[:space:]]*:/) {
        # Keep cur_prof while inside its Actions array
    } else if ((cur_prof == "Frozen" || cur_prof == "Unfrozen") && line ~ /"Name"[[:space:]]*:[[:space:]]*"JoinCgroup"/) {
        sub(/"JoinCgroup"/, "\"SetAttribute\"", line)
        replacing_join = 1
        changed = 1
    } else if (replacing_join && line ~ /"Controller"[[:space:]]*:[[:space:]]*"freezer"/) {
        sub(/"Controller"[[:space:]]*:[[:space:]]*"freezer"/, "\"Name\": \"FreezerState\"", line)
        changed = 1
    } else if (replacing_join && cur_prof == "Frozen" && line ~ /"Path"[[:space:]]*:[[:space:]]*"frozen"/) {
        sub(/"Path"[[:space:]]*:[[:space:]]*"frozen"/, "\"Value\": \"1\"", line)
        replacing_join = 0
        changed = 1
    } else if (replacing_join && cur_prof == "Unfrozen" && line ~ /"Path"[[:space:]]*:[[:space:]]*""/) {
        sub(/"Path"[[:space:]]*:[[:space:]]*""/, "\"Value\": \"0\"", line)
        replacing_join = 0
        changed = 1
    } else if (cur_prof == "FreezerThawed" && line ~ /"Value"[[:space:]]*:[[:space:]]*"THAWED"/) {
        sub(/"THAWED"/, "\"0\"", line)
        changed = 1
    } else if (cur_prof == "FreezerFrozen" && line ~ /"Value"[[:space:]]*:[[:space:]]*"FROZEN"/) {
        sub(/"FROZEN"/, "\"1\"", line)
        changed = 1
    }

    # Count braces & brackets for structural sanity validation
    tmp = line
    o_curly += gsub(/\{/, "{", tmp)
    tmp = line
    c_curly += gsub(/\}/, "}", tmp)
    tmp = line
    o_sq += gsub(/\[/, "[", tmp)
    tmp = line
    c_sq += gsub(/\]/, "]", tmp)

    print line
}
END {
    if (!changed) exit 42
    if (o_curly == 0 || o_curly != c_curly || o_sq == 0 || o_sq != c_sq) exit 43
}
' "$TARGET_JSON" > "$TMP_JSON" 2>/dev/null
rc=$?

if [ "$rc" -ne 0 ] || [ ! -s "$TMP_JSON" ]; then
    rm -f "$TMP_JSON" 2>/dev/null
    exit 0
fi

# Verify patched output has cgroup.freeze and zero legacy frozen/freezer.state
if ! grep -q '"cgroup\.freeze"' "$TMP_JSON" 2>/dev/null || grep -q '"frozen/freezer\.state"' "$TMP_JSON" 2>/dev/null; then
    rm -f "$TMP_JSON" 2>/dev/null
    exit 0
fi

if [ "$MODE" = "--dry-run" ]; then
    mv -f "$TMP_JSON" /dev/.lynx_freezer_dryrun.json 2>/dev/null
    exit $?
fi

if grep -q "lynx_vendor_task_profiles\.json" /proc/1/mountinfo 2>/dev/null; then
    umount -l "$TARGET_JSON" 2>/dev/null || true
fi

mv -f "$TMP_JSON" "$PATCHED_JSON" 2>/dev/null || { rm -f "$TMP_JSON" 2>/dev/null; exit 0; }
chmod 0644 "$PATCHED_JSON" 2>/dev/null

# Preserve original vendor SELinux context (e.g. u:object_r:vendor_task_profiles_file:s0)
ORIG_CTX=$(ls -Z "$TARGET_JSON" 2>/dev/null | awk '{print $1}')
[ -n "$ORIG_CTX" ] && chcon "$ORIG_CTX" "$PATCHED_JSON" 2>/dev/null

if mount -o bind "$PATCHED_JSON" "$TARGET_JSON" 2>/dev/null; then
    [ -n "$ORIG_CTX" ] && chcon -h "$ORIG_CTX" "$TARGET_JSON" 2>/dev/null
    chmod 0644 "$TARGET_JSON" 2>/dev/null
fi

exit 0
