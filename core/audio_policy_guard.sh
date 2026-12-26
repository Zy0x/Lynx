#!/system/bin/sh
# Lynx Universal — Audio Policy AIDL Channel-Mask & Dead HAL Self-Heal Guard
# Fixes vendor XMLs declaring AUDIO_CHANNEL_OUT_* on AUDIO_DEVICE_IN_* ports
# (e.g. BT SCO Headset Mic with AUDIO_CHANNEL_OUT_STEREO) which triggers
# -22 BAD_VALUE in Android 13/14+ legacy2aidl conversion and causes system-wide
# AudioPortEventHandler 100ms Binder retry storms, BT audio cutouts, and OOM.

MODE="$1"
TARGET_XML="/vendor/etc/audio_policy_configuration.xml"
PATCHED_XML="/dev/.lynx_vendor_audio_policy.xml"
TMP_XML="/dev/.lynx_vendor_audio_policy.tmp.$$"

[ -f "$TARGET_XML" ] || exit 0

has_a2dp_hal=0
for libdir in /vendor/lib/hw /vendor/lib64/hw /system/lib/hw /system/lib64/hw; do
    for candidate in "$libdir"/audio.a2dp.*.so; do
        if [ -f "$candidate" ]; then
            has_a2dp_hal=1
            break 2
        fi
    done
done

# On late pass, skip immediately if TARGET_XML already passes input channel-mask check
# and dead a2dp_in include isn't still present when no A2DP HAL .so exists.
if [ "$MODE" = "--late" ] && grep -q " $TARGET_XML " /proc/1/mountinfo 2>/dev/null; then
    if ! awk -v has_a2dp="$has_a2dp_hal" '
        /<devicePort[ \t]/ {
            if ($0 ~ /AUDIO_DEVICE_IN_/) {
                if ($0 ~ /\/>/) {
                    if ($0 ~ /channelMasks="AUDIO_CHANNEL_OUT_/) bad=1
                    in_dev = 0
                } else {
                    in_dev = 1
                }
            } else {
                in_dev = 0
            }
        }
        in_dev && /channelMasks="AUDIO_CHANNEL_OUT_/ { bad=1 }
        in_dev && /<\/devicePort>/ { in_dev=0 }
        has_a2dp == 0 && /<xi:include[ \t]+href="a2dp_in_audio_policy_configuration\.xml"[ \t]*\/>/ { bad=1 }
        END { exit(bad ? 0 : 1) }
    ' "$TARGET_XML" 2>/dev/null; then
        exit 0
    fi
fi

awk -v has_a2dp="$has_a2dp_hal" '
BEGIN { in_dev=0; changed=0 }
/<devicePort[ \t]/ {
    if ($0 ~ /AUDIO_DEVICE_IN_/) {
        if ($0 ~ /\/>/) {
            if ($0 ~ /channelMasks="AUDIO_CHANNEL_OUT_STEREO"/) {
                sub(/channelMasks="AUDIO_CHANNEL_OUT_STEREO"/, "channelMasks=\"AUDIO_CHANNEL_IN_MONO,AUDIO_CHANNEL_IN_STEREO\"")
                changed=1
            } else if ($0 ~ /channelMasks="AUDIO_CHANNEL_OUT_MONO"/) {
                sub(/channelMasks="AUDIO_CHANNEL_OUT_MONO"/, "channelMasks=\"AUDIO_CHANNEL_IN_MONO\"")
                changed=1
            }
            in_dev = 0
        } else {
            in_dev = 1
        }
    } else {
        in_dev = 0
    }
}
in_dev && /channelMasks="AUDIO_CHANNEL_OUT_STEREO"/ {
    sub(/channelMasks="AUDIO_CHANNEL_OUT_STEREO"/, "channelMasks=\"AUDIO_CHANNEL_IN_MONO,AUDIO_CHANNEL_IN_STEREO\"")
    changed=1
}
in_dev && /channelMasks="AUDIO_CHANNEL_OUT_MONO"/ {
    sub(/channelMasks="AUDIO_CHANNEL_OUT_MONO"/, "channelMasks=\"AUDIO_CHANNEL_IN_MONO\"")
    changed=1
}
in_dev && /<\/devicePort>/ { in_dev=0 }
has_a2dp == 0 && /<xi:include[ \t]+href="a2dp_in_audio_policy_configuration\.xml"[ \t]*\/>/ {
    print "        <!-- Lynx: skipped absent legacy a2dp_in HAL include -->"
    changed=1
    next
}
{ print }
END { exit(changed ? 0 : 42) }
' "$TARGET_XML" > "$TMP_XML" 2>/dev/null
rc=$?

if [ "$rc" -ne 0 ] || [ ! -s "$TMP_XML" ]; then
    rm -f "$TMP_XML" 2>/dev/null
    exit 0
fi

# Atomic replacement on tmpfs (if Lynx already bind-mounted an earlier copy, detach before swapping inode)
if grep -q "lynx_vendor_audio_policy\.xml" /proc/1/mountinfo 2>/dev/null; then
    umount -l "$TARGET_XML" 2>/dev/null || true
fi

mv -f "$TMP_XML" "$PATCHED_XML" 2>/dev/null || { rm -f "$TMP_XML" 2>/dev/null; exit 0; }
chmod 0644 "$PATCHED_XML" 2>/dev/null
chcon u:object_r:vendor_configs_file:s0 "$PATCHED_XML" 2>/dev/null

if mount -o bind "$PATCHED_XML" "$TARGET_XML" 2>/dev/null; then
    chcon -h u:object_r:vendor_configs_file:s0 "$TARGET_XML" 2>/dev/null
    chmod 0644 "$TARGET_XML" 2>/dev/null
    if [ "$MODE" = "--late" ] && [ -n "$(pidof audioserver 2>/dev/null)" ]; then
        setprop ctl.restart audioserver 2>/dev/null
    fi
fi

exit 0
