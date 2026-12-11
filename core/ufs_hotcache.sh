#!/system/bin/sh
# Lynx Universal Dynamic Hybrid UFS Hot-Cache for MicroSD / MountX Games
# Auto-discovers any game/app bound onto MicroSD (/dev/block/mmcblk*) via MountX,
# safely keeps bounded hot shader/il2cpp/Lua/PSO folders on fast Internal UFS,
# while leaving multi-GB assets/audio/video untouched on MicroSD.
# Zero hardcoded packages, idempotent, non-blocking, and 100% rollback-safe.

MODE="boot"
case "$1" in
  --refresh) MODE="refresh" ;;
  --boot|"") MODE="boot" ;;
esac

LOG="/dev/lynx_ufs_hotcache.log"
LOCKDIR="/dev/lynx_ufs_hotcache.lock"
HOT_ROOT="/data/media/0/.lynx_ufs_hot"
MAX_DIR_KB=524288       # 512 MB cap per subdir
MAX_PKG_KB=1048576      # 1024 MB cap per package
MIN_FREE_KB=5242880     # 5 GB minimum free floor on /data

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

if [ "$MODE" = "boot" ]; then
  echo "[$(date '+%H:%M:%S')] Starting Lynx Universal Hybrid UFS Hot-Cache service..." > "$LOG" 2>/dev/null
  t=0
  while [ "$(getprop sys.boot_completed)" != "1" ] && [ $t -lt 90 ]; do
    sleep 2
    t=$((t + 2))
  done

  # Wait briefly after boot for MountX to establish MicroSD Android/data bind mounts
  t=0
  while [ $t -lt 90 ]; do
    if awk '$5 ~ /^\/mnt\/runtime\/full\/emulated\/0\/Android\/data\/[^\/]+$/ { for(i=1;i<=NF;i++) if($i=="-" && $(i+2) ~ /^\/dev\/block\/mmcblk/) { found=1; exit } } END { exit(found ? 0 : 1) }' /proc/1/mountinfo 2>/dev/null; then
      break
    fi
    sleep 2
    t=$((t + 2))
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

is_mounted_in_init() {
  target="$1"
  awk -v t="$target" '$5 == t { f=1; exit } END { exit(f ? 0 : 1) }' /proc/1/mountinfo 2>/dev/null
}

bind_mount_dir() {
  src="$1"
  dst="$2"
  label="$3"
  [ -d "$dst" ] || return 1
  if is_mounted_in_init "$dst"; then
    return 0
  fi
  su -mm -c "mount -o bind '$src' '$dst'" 2>>"$LOG" \
    || mount -o bind "$src" "$dst" 2>>"$LOG"
  if is_mounted_in_init "$dst"; then
    log_msg "MOUNTED $label: $4 -> UFS"
    return 0
  else
    log_msg "WARN: bind-mount failed for $label ($4)"
    return 1
  fi
}

check_data_free_floor() {
  need_kb="$1"
  df_line=$(df -k /data 2>/dev/null | awk 'NR==2 {print $2, $4}')
  total_kb=$(echo "$df_line" | awk '{print $1}')
  avail_kb=$(echo "$df_line" | awk '{print $2}')
  case "$total_kb" in ''|*[!0-9]*) return 1 ;; esac
  case "$avail_kb" in ''|*[!0-9]*) return 1 ;; esac
  pct8_kb=$(( total_kb * 8 / 100 ))
  floor_kb="$MIN_FREE_KB"
  [ "$pct8_kb" -gt "$floor_kb" ] && floor_kb="$pct8_kb"
  rem_kb=$(( avail_kb - need_kb ))
  [ "$rem_kb" -ge "$floor_kb" ]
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
  for exact in UnityShaderBin UnityGLESShaderCache UnityVulkanShaderCache UnityShaderCache il2cpp NativeFileCache NativeData Lua IFix ShaderCache ShaderCache2 ProgramBinaryCache; do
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
      rm -rf "${DST}.tmp" 2>/dev/null
      if cp -a "$SRC" "${DST}.tmp" 2>>"$LOG"; then
        owner=$(stat -c '%u:%g' "$SRC" 2>/dev/null)
        [ -z "$owner" ] && owner="media_rw:media_rw"
        chown -R "$owner" "${DST}.tmp" 2>/dev/null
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
    bind_mount_dir "$DST" "$FULL_BASE/$rel" "shared" "$PKG/$rel"
    bind_mount_dir "$DST" "$DEF_BASE/$rel" "default" "$PKG/$rel"
  done
  IFS="$OLD_IFS"
done

if [ -d "$HOT_ROOT" ]; then
  footprint=$(du -sh "$HOT_ROOT" 2>/dev/null | awk '{print $1}')
  [ -n "$footprint" ] && log_msg "Hybrid UFS Hot-Cache ready (total UFS footprint: $footprint)."
else
  log_msg "Hybrid UFS Hot-Cache ready."
fi
