#!/system/bin/sh
# Lynx Universal Dynamic Hybrid UFS Hot-Cache for MicroSD / MountX Games
# Auto-discovers any game/app bound onto MicroSD (/dev/block/mmcblk*) via MountX,
# safely keeps bounded hot shader/il2cpp/Lua/PSO folders on fast Internal UFS,
# while leaving multi-GB assets/audio/video untouched on MicroSD.
# Zero hardcoded packages, idempotent, non-blocking, and 100% rollback-safe.

MODE="boot"
case "$1" in
  --refresh) MODE="refresh" ;;
  --sync-back) MODE="sync_back" ;;
  --repair-owners) MODE="repair_owners" ;;
  --boot|"") MODE="boot" ;;
esac

LOG="/dev/lynx_ufs_hotcache.log"
LOCKDIR="/dev/lynx_ufs_hotcache.lock"
HOT_ROOT="/data/media/0/.lynx_ufs_hot"
STAMP_ROOT="/data/adb/lynx/hotcache_sync_stamps"
MAX_DIR_KB=524288       # 512 MB cap per subdir
MAX_PKG_KB=1048576      # 1024 MB cap per package
MIN_FREE_KB=5242880     # 5 GB minimum free floor on /data
SD_MIN_FREE_KB=524288   # 512 MB minimum free floor on MicroSD

log_msg() {
  echo "[$(date '+%H:%M:%S')] $1" >> "$LOG" 2>/dev/null
}

# Atomic lock with stale-PID recovery so aborted runs never wedge future refreshes
if ! mkdir "$LOCKDIR" 2>/dev/null; then
  old_pid=$(cat "$LOCKDIR/pid" 2>/dev/null)
  if [ -n "$old_pid" ] && kill -0 "$old_pid" 2>/dev/null; then
    exit 0
  fi
  rm -rf "$LOCKDIR" 2>/dev/null
  mkdir "$LOCKDIR" 2>/dev/null || exit 0
fi
echo "$$" > "$LOCKDIR/pid" 2>/dev/null
trap 'rm -rf "$LOCKDIR" 2>/dev/null' EXIT INT TERM

SCRIPT_PATH="$0"

count_mountx_pkgs() {
  awk '
    $5 ~ /^\/mnt\/runtime\/full\/emulated\/0\/Android\/data\/[^\/]+$/ {
      for (i = 1; i <= NF; i++) {
        if ($i == "-") {
          if ($(i + 2) ~ /^\/dev\/block\/mmcblk/) c++;
          break;
        }
      }
    }
    END { print c + 0 }
  ' /proc/1/mountinfo 2>/dev/null
}

ensure_hot_root_guard() {
  if [ -d "$HOT_ROOT" ]; then
    chmod 0775 "$HOT_ROOT" 2>/dev/null
    [ -f "$HOT_ROOT/.nomedia" ] || touch "$HOT_ROOT/.nomedia" 2>/dev/null
    chmod 0664 "$HOT_ROOT/.nomedia" 2>/dev/null
  fi
}

resolve_pkg_owner() {
  pkg="$1"
  fallback_src="$2"
  uid=""
  for path in "/data/user/0/$pkg" "/data/data/$pkg"; do
    if [ -d "$path" ]; then
      cand=$(stat -c '%u' "$path" 2>/dev/null)
      case "$cand" in
        ''|*[!0-9]*) ;;
        *)
          if [ "$cand" -ge 10000 ]; then
            uid="$cand"
            break
          fi
          ;;
      esac
    fi
  done
  if [ -z "$uid" ] && [ -r /data/system/packages.list ]; then
    cand=$(awk -v p="$pkg" '$1 == p { print $2; exit }' /data/system/packages.list 2>/dev/null)
    case "$cand" in
      ''|*[!0-9]*) ;;
      *)
        if [ "$cand" -ge 10000 ]; then
          uid="$cand"
        fi
        ;;
    esac
  fi
  if [ -z "$uid" ] && [ -n "$fallback_src" ]; then
    cand=$(stat -c '%u' "$fallback_src" 2>/dev/null)
    case "$cand" in
      ''|*[!0-9]*) ;;
      *) uid="$cand" ;;
    esac
  fi
  [ -n "$uid" ] || uid="1023"
  echo "${uid}:1023"
}

resolve_sd_pkg_dir() {
  pkg="$1"
  awk -v p="$pkg" '
    {
      sep = 0
      for (i = 1; i <= NF; i++) {
        if ($i == "-") { sep = i; break }
      }
      if (sep == 0) next
      src = $(sep + 2)
      if (src !~ /^\/dev\/block\/mmcblk/) next
      dev = $3
      rel_root = $4
      mnt = $5
      if (rel_root == "/" && mnt !~ /^\/(mnt\/runtime|storage)/) {
        if (!(dev in root_by_dev)) root_by_dev[dev] = mnt
      }
      if (mnt == "/mnt/runtime/full/emulated/0/Android/data/" p) {
        pkg_dev = dev
        pkg_rel = rel_root
      }
    }
    END {
      if (pkg_dev != "" && (pkg_dev in root_by_dev) && pkg_rel != "") {
        base = root_by_dev[pkg_dev]
        sub(/\/+$/, "", base)
        print base pkg_rel
      }
    }
  ' /proc/1/mountinfo 2>/dev/null
}

check_sd_free_floor() {
  sd_target="$1"
  avail_kb=$(df -k "$sd_target" 2>/dev/null | awk 'NR==2 {print $4}')
  case "$avail_kb" in ''|*[!0-9]*) return 1 ;; esac
  [ "$avail_kb" -ge "$SD_MIN_FREE_KB" ]
}

sync_back_dir() {
  ufs_dir="$1"
  sd_dir="$2"
  rel_tag="$3"
  pkg_owner="$4"
  stamp_key="$5"

  [ -d "$ufs_dir" ] || return 0
  [ -n "$(ls -A "$ufs_dir" 2>/dev/null)" ] || return 0

  stamp="$STAMP_ROOT/$stamp_key"
  if [ -f "$stamp" ] && [ -d "$sd_dir" ] && [ -n "$(ls -A "$sd_dir" 2>/dev/null)" ]; then
    changed=$(find "$ufs_dir" -newer "$stamp" 2>/dev/null | head -n 1)
    [ -z "$changed" ] && return 0
  fi

  sd_parent=${sd_dir%/*}
  [ -d "$sd_parent" ] || mkdir -p "$sd_parent" 2>>"$LOG" || return 1
  if ! check_sd_free_floor "$sd_parent"; then
    log_msg "SKIP sync-back $rel_tag (MicroSD free floor guard)"
    return 1
  fi

  mkdir -p "$sd_dir" 2>>"$LOG" || return 1
  rc=1
  if command -v rsync >/dev/null 2>&1; then
    if command -v ionice >/dev/null 2>&1; then
      ionice -c 3 rsync -rlptD --delete "$ufs_dir/" "$sd_dir/" 2>>"$LOG"
      rc=$?
    else
      nice -n 19 rsync -rlptD --delete "$ufs_dir/" "$sd_dir/" 2>>"$LOG"
      rc=$?
    fi
  fi

  if [ "$rc" -ne 0 ]; then
    if command -v ionice >/dev/null 2>&1; then
      ionice -c 3 cp -af -u "$ufs_dir/." "$sd_dir/" 2>>"$LOG"
      rc=$?
    else
      nice -n 19 cp -af -u "$ufs_dir/." "$sd_dir/" 2>>"$LOG"
      rc=$?
    fi
  fi

  if [ "$rc" -eq 0 ]; then
    ensure_hot_dir_owner "$sd_dir" "$pkg_owner" "sd:$rel_tag" 0
    mkdir -p "$STAMP_ROOT" 2>/dev/null
    touch "$stamp" 2>/dev/null
    log_msg "SYNCED-BACK $rel_tag -> MicroSD"
    return 0
  fi

  log_msg "WARN: sync-back failed for $rel_tag (rc=$rc)"
  return 1
}

sync_back_pkg() {
  pkg="$1"
  [ -n "$pkg" ] || return 0
  if pidof "$pkg" >/dev/null 2>&1; then
    log_msg "SKIP sync-back $pkg (app active)"
    return 0
  fi

  sd_pkg_dir=$(resolve_sd_pkg_dir "$pkg")
  [ -n "$sd_pkg_dir" ] && [ -d "$sd_pkg_dir/files" ] || return 0

  ufs_dev=$(stat -c '%d' "$HOT_ROOT" 2>/dev/null)
  sd_dev=$(stat -c '%d' "$sd_pkg_dir" 2>/dev/null)
  [ -n "$ufs_dev" ] && [ -n "$sd_dev" ] && [ "$ufs_dev" != "$sd_dev" ] || {
    log_msg "SKIP sync-back $pkg (block device mismatch or same dev: $ufs_dev vs $sd_dev)"
    return 1
  }

  pkg_owner=$(resolve_pkg_owner "$pkg" "$sd_pkg_dir/files")
  ufs_base="$HOT_ROOT/$pkg/files"
  sd_base="$sd_pkg_dir/files"
  [ -d "$ufs_base" ] || return 0

  for sub in "$ufs_base"/*; do
    [ -d "$sub" ] || continue
    sub_name=${sub##*/}
    case "$sub_name" in
      UE4Game|UnrealGame) continue ;;
    esac
    s_key=$(printf '%s__%s' "$pkg" "$sub_name" | tr '/' '_')
    sync_back_dir "$sub" "$sd_base/$sub_name" "$pkg/$sub_name" "$pkg_owner" "$s_key"
  done

  for eng in UE4Game UnrealGame; do
    [ -d "$ufs_base/$eng" ] || continue
    for saved_sub in "$ufs_base/$eng"/*/*/Saved/*; do
      [ -d "$saved_sub" ] || continue
      rel=${saved_sub#"$ufs_base"/}
      s_key=$(printf '%s__%s' "$pkg" "$rel" | tr '/' '_')
      sync_back_dir "$saved_sub" "$sd_base/$rel" "$pkg/$rel" "$pkg_owner" "$s_key"
    done
  done
}

ensure_hot_dir_owner() {
  target_dir="$1"
  target_owner="$2"
  tag="$3"
  force_fix="${4:-0}"
  [ -d "$target_dir" ] || return 0
  cur_owner=$(stat -c '%u:%g' "$target_dir" 2>/dev/null)
  target_uid=${target_owner%%:*}
  bad=""
  if [ "$force_fix" != "1" ] && [ "$cur_owner" = "$target_owner" ]; then
    bad=$(find "$target_dir" \( ! -user "$target_uid" -o ! -perm -u+rw \) 2>/dev/null | head -n 1)
  fi
  if [ "$force_fix" = "1" ] || [ "$cur_owner" != "$target_owner" ] || [ -n "$bad" ]; then
    chown -R "$target_owner" "$target_dir" 2>/dev/null
    chmod -R ug+rwX "$target_dir" 2>/dev/null
    chcon -R u:object_r:media_rw_data_file:s0 "$target_dir" 2>/dev/null
    log_msg "REPAIRED owner $tag ($cur_owner -> $target_owner, nested=${bad:+yes})"
  fi
}

if [ "$MODE" = "sync_back" ]; then
  log_msg "Syncing dirty Lynx UFS Hot-Cache back to MicroSD (--sync-back)..."
  if [ -d "$HOT_ROOT" ]; then
    for pkg_dir in "$HOT_ROOT"/*; do
      [ -d "$pkg_dir" ] || continue
      PKG=${pkg_dir##*/}
      case "$PKG" in .*|"") continue ;; esac
      sync_back_pkg "$PKG"
    done
  fi
  log_msg "Sync-back pass complete."
  exit 0
fi

if [ "$MODE" = "repair_owners" ]; then
  log_msg "Repairing hot-cache UID ownership (--repair-owners)..."
  ensure_hot_root_guard
  if [ -d "$HOT_ROOT" ]; then
    for pkg_dir in "$HOT_ROOT"/*; do
      [ -d "$pkg_dir" ] || continue
      PKG=${pkg_dir##*/}
      case "$PKG" in .*|"") continue ;; esac
      PKG_OWNER=$(resolve_pkg_owner "$PKG" "")
      chown "$PKG_OWNER" "$pkg_dir" 2>/dev/null
      chmod 0775 "$pkg_dir" 2>/dev/null
      DST_BASE="$pkg_dir/files"
      [ -d "$DST_BASE" ] || continue
      chown "$PKG_OWNER" "$DST_BASE" 2>/dev/null
      chmod 0775 "$DST_BASE" 2>/dev/null
      for sub in "$DST_BASE"/*; do
        [ -d "$sub" ] || continue
        rel=${sub#"$DST_BASE"/}
        ensure_hot_dir_owner "$sub" "$PKG_OWNER" "$PKG/$rel" 1
      done
      if ! pidof "$PKG" >/dev/null 2>&1; then
        sd_pkg_dir=$(resolve_sd_pkg_dir "$PKG")
        if [ -n "$sd_pkg_dir" ] && [ -d "$sd_pkg_dir/files" ]; then
          for sub in "$DST_BASE"/*; do
            [ -d "$sub" ] || continue
            rel=${sub#"$DST_BASE"/}
            [ -d "$sd_pkg_dir/files/$rel" ] && ensure_hot_dir_owner "$sd_pkg_dir/files/$rel" "$PKG_OWNER" "sd:$PKG/$rel" 1
          done
        fi
      fi
    done
  fi
  exit 0
fi

if [ "$MODE" = "boot" ]; then
  echo "[$(date '+%H:%M:%S')] Starting Lynx Universal Hybrid UFS Hot-Cache service..." > "$LOG" 2>/dev/null
  t=0
  while [ "$(getprop sys.boot_completed)" != "1" ] && [ $t -lt 90 ]; do
    sleep 2
    t=$((t + 2))
  done

  # Wait for first MountX MicroSD Android/data mount (up to 90s)
  t=0
  while [ $t -lt 90 ]; do
    if [ "$(count_mountx_pkgs)" -gt 0 ]; then
      break
    fi
    sleep 2
    t=$((t + 2))
  done

  # Wait until MountX package count stabilizes (3 consecutive checks = 9s, max 45s)
  # so early mounts (e.g. Spotify) never cut off slower games (Genshin / Star Rail).
  prev_cnt=$(count_mountx_pkgs)
  stable=0
  waited=0
  while [ $waited -lt 45 ] && [ $stable -lt 3 ]; do
    sleep 3
    waited=$((waited + 3))
    cur_cnt=$(count_mountx_pkgs)
    if [ "$cur_cnt" -gt 0 ] && [ "$cur_cnt" = "$prev_cnt" ]; then
      stable=$((stable + 1))
    else
      stable=0
      prev_cnt="$cur_cnt"
    fi
  done
  sleep 2
else
  log_msg "Refreshing Lynx Universal Hybrid UFS Hot-Cache (--refresh)..."
fi

PKGS=$(awk '
  $5 ~ /^\/mnt\/runtime\/full\/emulated\/0\/Android\/data\/[^\/]+$/ {
    for (i = 1; i <= NF; i++) {
      if ($i == "-") {
        src = $(i + 2);
        if (src ~ /^\/dev\/block\/mmcblk/) {
          n = split($5, a, "/");
          if (n > 0 && a[n] != "") print a[n];
        }
        break;
      }
    }
  }
' /proc/1/mountinfo 2>/dev/null | sort -u)

if [ -z "$PKGS" ]; then
  log_msg "SKIP: No MicroSD/MountX Android/data bind mounts detected."
  exit 0
fi

is_mounted_in_proc() {
  pid="$1"
  target="$2"
  awk -v t="$target" '$5 == t { f=1; exit } END { exit(f ? 0 : 1) }' "/proc/$pid/mountinfo" 2>/dev/null
}

bind_mount_dir() {
  src="$1"
  dst="$2"
  label="$3"
  rel_tag="$4"
  [ -d "$dst" ] || return 1
  if is_mounted_in_proc 1 "$dst"; then
    return 0
  fi
  bb_bin=""
  for cand in /data/adb/ksu/bin/busybox /data/adb/ap/bin/busybox /data/adb/magisk/busybox; do
    if [ -x "$cand" ]; then
      bb_bin="$cand"
      break
    fi
  done
  if [ -n "$bb_bin" ]; then
    "$bb_bin" nsenter -t 1 -m -- /system/bin/mount -o bind "$src" "$dst" 2>>"$LOG" \
      || /system/bin/mount -o bind "$src" "$dst" 2>>"$LOG"
  elif command -v nsenter >/dev/null 2>&1; then
    nsenter -t 1 -m -- /system/bin/mount -o bind "$src" "$dst" 2>>"$LOG" \
      || /system/bin/mount -o bind "$src" "$dst" 2>>"$LOG"
  else
    /system/bin/mount -o bind "$src" "$dst" 2>>"$LOG"
  fi
  if is_mounted_in_proc 1 "$dst"; then
    log_msg "MOUNTED $label: $rel_tag -> UFS"
    return 0
  else
    log_msg "WARN: bind-mount failed for $label ($rel_tag)"
    return 1
  fi
}

propagate_zygote_bind() {
  src="$1"
  dst="$2"
  label="$3"
  rel_tag="$4"
  saved_ifs="$IFS"
  IFS=' 	
'
  bb_bin=""
  for cand in /data/adb/ksu/bin/busybox /data/adb/ap/bin/busybox /data/adb/magisk/busybox; do
    if [ -x "$cand" ]; then
      bb_bin="$cand"
      break
    fi
  done
  command -v nsenter >/dev/null 2>&1 || [ -n "$bb_bin" ] || { IFS="$saved_ifs"; return 0; }
  for zpid in $(pidof zygote64 zygote 2>/dev/null | tr ' ' '\n'); do
    [ -r "/proc/$zpid/mountinfo" ] || continue
    if is_mounted_in_proc "$zpid" "$dst"; then
      continue
    fi
    if [ -n "$bb_bin" ]; then
      "$bb_bin" nsenter -m -t "$zpid" /system/bin/sh -c '[ -d "$2" ] && /system/bin/mount -o bind "$1" "$2"' _ "$src" "$dst" 2>>"$LOG"
    else
      nsenter --mount="/proc/$zpid/ns/mnt" /system/bin/mount -o bind "$src" "$dst" 2>>"$LOG"
    fi
    if is_mounted_in_proc "$zpid" "$dst"; then
      log_msg "PROPAGATED zygote($zpid) $label: $rel_tag -> UFS"
    fi
  done
  IFS="$saved_ifs"
}

check_data_free_floor() {
  need_kb="$1"
  df_line=$(df -Pk /data 2>/dev/null | awk 'NR==2 {print $2, $4}')
  total_kb=$(echo "$df_line" | awk '{print $1}')
  avail_kb=$(echo "$df_line" | awk '{print $2}')
  case "$total_kb" in ''|*[!0-9]*) return 1 ;; esac
  case "$avail_kb" in ''|*[!0-9]*) return 1 ;; esac
  awk -v t="$total_kb" -v a="$avail_kb" -v n="$need_kb" -v f="$MIN_FREE_KB" '
    BEGIN {
      pct8 = (t * 0.08);
      fl = (pct8 > f) ? pct8 : f;
      exit ((a - n) >= fl ? 0 : 1);
    }
  '
}

append_unique_rel() {
  list="$1"
  rel="$2"
  [ -z "$rel" ] && echo "$list" && return
  case "
$list
" in
    *"
$rel
"*) echo "$list" ;;
    *)
      if [ -z "$list" ]; then
        echo "$rel"
      else
        printf '%s\n%s\n' "$list" "$rel"
      fi
      ;;
  esac
}

for PKG in $PKGS; do
  if pidof "$PKG" >/dev/null 2>&1; then
    log_msg "SKIP $PKG (app currently active; avoiding open-FD race)"
    continue
  fi

  FULL_BASE="/mnt/runtime/full/emulated/0/Android/data/$PKG/files"
  DEF_BASE="/mnt/runtime/default/emulated/0/Android/data/$PKG/files"
  DST_BASE="$HOT_ROOT/$PKG/files"

  if [ ! -d "$FULL_BASE" ]; then
    continue
  fi

  CANDS=""
  for exact in UnityShaderBin UnityGLESShaderCache UnityVulkanShaderCache UnityShaderCache il2cpp NativeFileCache NativeData DesignData Lua IFix ShaderCache ShaderCache2 ProgramBinaryCache Unity; do
    if [ -d "$FULL_BASE/$exact" ]; then
      CANDS=$(append_unique_rel "$CANDS" "$exact")
    fi
  done

  # Depth-1 pattern discovery for engine shader/pipeline caches
  for pat_dir in "$FULL_BASE"/*ShaderCache* "$FULL_BASE"/*ShaderBin* "$FULL_BASE"/PipelineCache*; do
    [ -d "$pat_dir" ] || continue
    rel=${pat_dir#"$FULL_BASE"/}
    CANDS=$(append_unique_rel "$CANDS" "$rel")
  done

  # Unreal Engine 4/5 Saved cache subdirs
  for eng in UE4Game UnrealGame; do
    [ -d "$FULL_BASE/$eng" ] || continue
    for saved_dir in "$FULL_BASE/$eng"/*/*/Saved; do
      [ -d "$saved_dir" ] || continue
      for ue_sub in Config PSOReport ShaderCache PipelineCaches; do
        [ -d "$saved_dir/$ue_sub" ] || continue
        rel=${saved_dir#"$FULL_BASE"/}/$ue_sub
        CANDS=$(append_unique_rel "$CANDS" "$rel")
      done
    done
  done

  [ -z "$CANDS" ] && continue

  PKG_OWNER=$(resolve_pkg_owner "$PKG" "$FULL_BASE")
  ensure_hot_root_guard
  [ -d "$HOT_ROOT/$PKG" ] && chown "$PKG_OWNER" "$HOT_ROOT/$PKG" 2>/dev/null && chmod 0775 "$HOT_ROOT/$PKG" 2>/dev/null
  [ -d "$DST_BASE" ] && chown "$PKG_OWNER" "$DST_BASE" 2>/dev/null && chmod 0775 "$DST_BASE" 2>/dev/null

  pkg_total_kb=0
  if [ -d "$DST_BASE" ]; then
    existing_kb=$(du -sk "$DST_BASE" 2>/dev/null | awk '{print $1}')
    case "$existing_kb" in ''|*[!0-9]*) existing_kb=0 ;; esac
    pkg_total_kb="$existing_kb"
  fi

  OLD_IFS="$IFS"
  IFS='
'
  for rel in $CANDS; do
    SRC="$FULL_BASE/$rel"
    DST="$DST_BASE/$rel"
    [ -d "$SRC" ] || continue

    # Already migrated on UFS: remount idempotently even if near caps
    if [ ! -d "$DST" ]; then
      src_kb=$(du -sk "$SRC" 2>/dev/null | awk '{print $1}')
      case "$src_kb" in ''|*[!0-9]*) src_kb=0 ;; esac
      if [ "$src_kb" -gt "$MAX_DIR_KB" ]; then
        log_msg "SKIP $PKG/$rel (${src_kb}KB > ${MAX_DIR_KB}KB subdir cap)"
        continue
      fi
      next_pkg_kb=$(( pkg_total_kb + src_kb ))
      if [ "$next_pkg_kb" -gt "$MAX_PKG_KB" ]; then
        log_msg "SKIP $PKG/$rel (pkg cap ${next_pkg_kb}KB > ${MAX_PKG_KB}KB)"
        continue
      fi
      if ! check_data_free_floor "$src_kb"; then
        log_msg "SKIP $PKG/$rel (/data free floor guard triggered)"
        continue
      fi

      dst_parent=${DST%/*}
      mkdir -p "$dst_parent" 2>>"$LOG" || continue
      ensure_hot_root_guard
      [ -d "$HOT_ROOT/$PKG" ] && chown "$PKG_OWNER" "$HOT_ROOT/$PKG" 2>/dev/null && chmod 0775 "$HOT_ROOT/$PKG" 2>/dev/null
      [ -d "$DST_BASE" ] && chown "$PKG_OWNER" "$DST_BASE" 2>/dev/null && chmod 0775 "$DST_BASE" 2>/dev/null
      [ -d "$dst_parent" ] && chown "$PKG_OWNER" "$dst_parent" 2>/dev/null && chmod 0775 "$dst_parent" 2>/dev/null
      rm -rf "${DST}.tmp" 2>/dev/null
      if cp -a "$SRC" "${DST}.tmp" 2>>"$LOG"; then
        chown -R "$PKG_OWNER" "${DST}.tmp" 2>/dev/null
        chmod -R ug+rwX "${DST}.tmp" 2>/dev/null
        if mv "${DST}.tmp" "$DST" 2>>"$LOG"; then
          pkg_total_kb="$next_pkg_kb"
          log_msg "MIGRATED $PKG/$rel (${src_kb}KB) -> UFS (MicroSD backup kept)"
        else
          rm -rf "${DST}.tmp" 2>/dev/null
          log_msg "WARN: failed to finalize $PKG/$rel migration"
          continue
        fi
      else
        rm -rf "${DST}.tmp" 2>/dev/null
        log_msg "WARN: copy failed for $PKG/$rel"
        continue
      fi
    fi

    [ -d "$DST" ] || continue
    ensure_hot_dir_owner "$DST" "$PKG_OWNER" "$PKG/$rel"
    for view_spec in \
      "shared:/mnt/runtime/full/emulated/0" \
      "default:/mnt/runtime/default/emulated/0" \
      "read:/mnt/runtime/read/emulated/0" \
      "write:/mnt/runtime/write/emulated/0" \
      "user0:/mnt/user/0/emulated/0" \
      "storage:/storage/emulated/0" \
      "writable:/mnt/androidwritable/0/emulated/0" \
      "installer:/mnt/installer/0/emulated/0" \
      "passthrough:/mnt/pass_through/0/emulated/0"; do
      v_label=${view_spec%%:*}
      v_root=${view_spec#*:}
      v_target="$v_root/Android/data/$PKG/files/$rel"
      bind_mount_dir "$DST" "$v_target" "$v_label" "$PKG/$rel"
      propagate_zygote_bind "$DST" "$v_target" "$v_label" "$PKG/$rel"
    done
  done
  IFS="$OLD_IFS"
  if [ "$MODE" = "refresh" ]; then
    sync_back_pkg "$PKG"
  fi
done

if [ -d "$HOT_ROOT" ]; then
  footprint=$(du -sh "$HOT_ROOT" 2>/dev/null | awk '{print $1}')
  [ -n "$footprint" ] && log_msg "Hybrid UFS Hot-Cache ready (total UFS footprint: $footprint)."
else
  log_msg "Hybrid UFS Hot-Cache ready."
fi

# Delayed 45s + 120s safety passes after --boot so late MountX mounts and MediaProvider scans are covered
if [ "$MODE" = "boot" ] && [ -f "$SCRIPT_PATH" ]; then
  (
    trap - EXIT INT TERM
    sleep 45
    sh "$SCRIPT_PATH" --refresh >/dev/null 2>&1
    sleep 75
    sh "$SCRIPT_PATH" --refresh >/dev/null 2>&1
  ) &
fi
