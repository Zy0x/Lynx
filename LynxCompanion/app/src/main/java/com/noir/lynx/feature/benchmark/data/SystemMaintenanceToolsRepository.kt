package com.noir.lynx.feature.benchmark.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.noir.lynx.core.shell.ShellEscape
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Persisted maintenance timestamps/whitelist, Android 10–15+ precision temp cleaner,
 * and per-app ART compiler manager.
 */
object SystemMaintenanceToolsRepository {

    const val PREFS_NAME = "lynx_maintenance_prefs"
    private const val KEY_LAST_RUN_PREFIX = "last_run_"
    private const val KEY_LAST_RUN_DAY_PREFIX = "last_run_day_"
    private const val KEY_WHITELIST_APPS = "temp_clean_whitelist_apps"

    val ALLOWED_ART_PROFILES = listOf(
        "speed-profile",
        "speed",
        "space-profile",
        "verify",
        "everything",
        "reset"
    )
    private val ALLOWED_ART_PROFILE_SET = ALLOWED_ART_PROFILES.toSet()

    private val FORBIDDEN_EXACT_SEGMENTS = setOf(
        "databases",
        "shared_prefs",
        "lib",
        "oat",
        "no_backup",
        "code_cache",
        "gpucache"
    )

    // Absolute safety denylist — never inspect/delete inside these paths or segments.
    private val FORBIDDEN_PATH_SUBSTRINGS = listOf(
        "/data/vendor/gpu",
        "/android/obb",
        "/app_webview/cookies",
        "/app_webview/local storage",
        "/app_webview/indexeddb",
        "/app_webview/databases",
        "/app_webview/gpucache",
        "/app_webview/default/cookies",
        "/app_webview/default/local storage",
        "/app_webview/default/indexeddb",
        "/app_webview/default/databases",
        "/app_webview/default/gpucache"
    )

    private val PREVIEWABLE_EXTENSIONS = setOf(
        "txt", "log", "old", "anr", "tombstone", "pb", "json", "xml", "cfg", "conf", "prop", "sh", "md", "csv"
    )

    private fun tr(english: Boolean, id: String, en: String): String = if (english) en else id

    // ============================================================
    //  LOCALIZED GROUPS & BADGES
    // ============================================================

    enum class TempFileGroup(val wireKey: String) {
        THUMBNAILS("thumbnails"),
        DOWNLOADED_INSTALLERS("installers"),
        CRASH_REPORTS("crash_reports"),
        HANG_REPORTS("hang_reports"),
        LYNX_LOGS("lynx_logs"),
        SYSTEM_TEMP("system_temp");

        fun label(english: Boolean): String = when (this) {
            THUMBNAILS -> if (english) "Thumbnails" else "Thumbnail"
            DOWNLOADED_INSTALLERS -> if (english) "Downloaded installers" else "Instalasi unduhan"
            CRASH_REPORTS -> if (english) "Crash reports" else "Laporan crash"
            HANG_REPORTS -> if (english) "App hang reports" else "Laporan hang"
            LYNX_LOGS -> if (english) "Lynx logs" else "Log Lynx"
            SYSTEM_TEMP -> if (english) "System temp files" else "Berkas sementara sistem"
        }

        companion object {
            fun fromWireKey(key: String): TempFileGroup? = entries.firstOrNull { it.wireKey == key }
        }
    }

    enum class TempFileBadge {
        INSTALLED,
        CAUTION;

        fun label(english: Boolean): String = when (this) {
            INSTALLED -> if (english) "Installed" else "Sudah terpasang"
            CAUTION -> if (english) "Caution" else "Hati-hati"
        }
    }

    // ============================================================
    //  PERSISTENCE (last-run timestamps & always-skip whitelist)
    // ============================================================

    fun getLastRunMap(context: Context): Map<String, String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val result = mutableMapOf<String, String>()
        prefs.all.forEach { (k, v) ->
            if (k.startsWith(KEY_LAST_RUN_PREFIX) && v is String && v.isNotBlank()) {
                val action = k.removePrefix(KEY_LAST_RUN_PREFIX)
                val storedDay = prefs.getString(KEY_LAST_RUN_DAY_PREFIX + action, "")
                result[action] = if (storedDay == today || v.contains('/')) {
                    v
                } else {
                    if (!storedDay.isNullOrBlank() && storedDay.length == 10) {
                        "${storedDay.substring(8, 10)}/${storedDay.substring(5, 7)} $v"
                    } else v
                }
            }
        }
        return result
    }

    fun recordLastRun(context: Context, action: String): String {
        val now = Date()
        val timeText = SimpleDateFormat("HH:mm", Locale.US).format(now)
        val dayText = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_LAST_RUN_PREFIX + action, timeText)
            .putString(KEY_LAST_RUN_DAY_PREFIX + action, dayText)
            .apply()
        return timeText
    }

    fun appWhitelistKey(packageName: String, userId: Int): String = "$packageName|$userId"

    fun getWhitelistedApps(context: Context): Set<String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_WHITELIST_APPS, emptySet())?.toSet() ?: emptySet()
    }

    fun isAppWhitelisted(context: Context, packageName: String, userId: Int): Boolean =
        getWhitelistedApps(context).contains(appWhitelistKey(packageName, userId))

    fun setAppWhitelisted(context: Context, packageName: String, userId: Int, skipped: Boolean) {
        if (!ShellEscape.isSafePackageName(packageName) || userId !in 0..999) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val updated = (prefs.getStringSet(KEY_WHITELIST_APPS, emptySet()) ?: emptySet()).toMutableSet()
        val key = appWhitelistKey(packageName, userId)
        if (skipped) updated.add(key) else updated.remove(key)
        prefs.edit().putStringSet(KEY_WHITELIST_APPS, updated).apply()
    }

    // ============================================================
    //  DATA MODELS
    // ============================================================

    data class TempAppCacheEntry(
        val id: String,
        val packageName: String,
        val appName: String,
        val userId: Int,
        val internalBytes: Long,
        val externalBytes: Long,
        val webviewBytes: Long,
        val shaderBytes: Long,
        val fileCount: Int,
        val isRunning: Boolean,
        val isWhitelisted: Boolean,
        val selected: Boolean
    ) {
        val cleanableBytes: Long get() = internalBytes + externalBytes + webviewBytes
        val cleanableMb: Float get() = cleanableBytes / (1024f * 1024f)
        val shaderMb: Float get() = shaderBytes / (1024f * 1024f)
    }

    data class TempOtherFileEntry(
        val id: String,
        val name: String,
        val groupKey: TempFileGroup,
        val path: String,
        val sizeBytes: Long,
        val ageDays: Int,
        val badgeType: TempFileBadge? = null,
        val isTextPreviewable: Boolean = false,
        val selected: Boolean = false
    ) {
        val sizeMb: Float get() = sizeBytes / (1024f * 1024f)
    }

    data class TempScanProgress(
        val phase: String,
        val fraction: Float? = null
    )

    data class TempCleanProgress(
        val completedCount: Int,
        val total: Int,
        val currentLabel: String
    )

    data class TempScanResult(
        val appCaches: List<TempAppCacheEntry>,
        val otherFiles: List<TempOtherFileEntry>,
        val userIds: List<Int>,
        val scannedAtMs: Long,
        val error: String? = null
    )

    data class AppCacheDetail(
        val packageName: String,
        val userId: Int,
        val internalBytes: Long,
        val externalBytes: Long,
        val webviewBytes: Long,
        val shaderBytes: Long,
        val entries: List<Pair<String, Long>>
    )

    data class TempCleanResult(
        val freedBytesReported: Long,
        val statFsDeltaBytes: Long,
        val cleanedApps: Int,
        val cleanedFiles: Int,
        val skippedActiveApps: Int,
        val skippedWhitelistedApps: Int,
        val skippedProtected: Int,
        val errors: List<String>
    )

    data class ArtPackageEntry(
        val packageName: String,
        val appName: String,
        val isSystem: Boolean,
        val abi: String,
        val compilerFilter: String,
        val reason: String,
        val odexBytes: Long,
        val selected: Boolean = false
    ) {
        val odexMb: Float get() = odexBytes / (1024f * 1024f)
        val isUnoptimized: Boolean
            get() = compilerFilter == "verify" ||
                compilerFilter == "quicken" ||
                compilerFilter == "assume-verified" ||
                compilerFilter == "extract" ||
                compilerFilter == "run-from-apk" ||
                compilerFilter == "unknown"
    }

    data class ArtScanProgress(
        val phase: String,
        val fraction: Float? = null
    )

    data class ArtScanResult(
        val packages: List<ArtPackageEntry>,
        val batteryPct: Int,
        val dataFreeGb: Float,
        val dataTotalGb: Float,
        val error: String? = null
    )

    data class ArtCompileProgress(
        val currentIndex: Int,
        val completedCount: Int,
        val total: Int,
        val currentPackage: String,
        val currentAppName: String,
        val succeeded: Int,
        val failed: Int
    )

    data class ArtCompileSummary(
        val totalTargeted: Int,
        val succeeded: Int,
        val failed: Int,
        val cancelled: Boolean,
        val errors: List<String>,
        val profile: String
    )

    // ============================================================
    //  PATH VALIDATION & SAFETY GUARDS
    // ============================================================

    private fun containsControlOrTraversal(path: String): Boolean =
        path.isEmpty() ||
            !path.startsWith('/') ||
            path.contains('\u0000') ||
            path.contains('\n') ||
            path.contains('\r') ||
            path.split('/').any { it == ".." }

    private fun isForbiddenCacheSubpath(path: String): Boolean {
        val lower = path.lowercase(Locale.ROOT)
        if (FORBIDDEN_PATH_SUBSTRINGS.any { lower.contains(it) }) return true
        val segments = lower.split('/').filter { it.isNotEmpty() }
        if (segments.any { it in FORBIDDEN_EXACT_SEGMENTS }) return true
        if (lower.endsWith("/files") || (lower.contains("/android/data/") && segments.contains("files"))) return true
        if (lower.endsWith("/android/data") || lower.endsWith("/android/obb")) return true
        return false
    }

    private fun isAllowedOtherFilePath(path: String, userIds: Collection<Int>): Boolean {
        if (containsControlOrTraversal(path)) return false
        if (isForbiddenCacheSubpath(path)) return false
        val lower = path.lowercase(Locale.ROOT)
        if (lower.startsWith("/data/tombstones/") && path != "/data/tombstones/") return true
        if (lower.startsWith("/data/anr/") && path != "/data/anr/") return true
        if (lower.startsWith("/data/local/tmp/") && path != "/data/local/tmp/") return true
        if (lower.startsWith("/data/adb/modules/lynx/logs/") &&
            (lower.endsWith(".log") || lower.endsWith(".old") || lower.endsWith(".bak"))
        ) return true
        if (lower.startsWith("/data/adb/lynx/") &&
            !lower.endsWith(".json") &&
            (lower.endsWith(".log") || lower.endsWith(".old") || lower.endsWith(".bak") || lower.contains(".log."))
        ) return true
        if (lower.startsWith("/storage/emulated/0/debug/") &&
            (lower.startsWith("/storage/emulated/0/debug/dmesg_dump_") || lower.endsWith(".log") || lower.endsWith(".old"))
        ) return true
        if (lower.startsWith("/storage/emulated/0/lynx/")) {
            val rel = lower.removePrefix("/storage/emulated/0/lynx/")
            val topDir = rel.substringBefore('/')
            if (rel.contains('/') && topDir in setOf("backups", "defaults", "apps", "reports", "logs", "scenes")) {
                return false
            }
            if (lower.endsWith(".log") || lower.endsWith(".old") || lower.endsWith(".bak")) return true
        }
        for (uid in userIds) {
            if (uid !in 0..999) continue
            if (path.startsWith("/storage/emulated/$uid/DCIM/.thumbnails/")) return true
            if (path.startsWith("/storage/emulated/$uid/Download/") && lower.endsWith(".apk")) return true
        }
        return false
    }

    private fun isTextPreviewablePath(path: String): Boolean {
        val ext = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val lower = path.lowercase(Locale.ROOT)
        if (ext == "apk" || ext == "jpg" || ext == "jpeg" || ext == "png" || ext == "webp" || ext == "bin" || ext == "db") {
            return false
        }
        return ext in PREVIEWABLE_EXTENSIONS ||
            lower.contains("/data/anr/") ||
            lower.contains("/data/tombstones/")
    }

    private fun readAndroidUserIds(): List<Int> {
        val res = runCatching { Shell.cmd("pm list users 2>/dev/null || true").exec().out }.getOrDefault(emptyList())
        val regex = Regex("""UserInfo\{(\d+):""")
        val ids = res.mapNotNull { line ->
            regex.find(line)?.groupValues?.get(1)?.toIntOrNull()
        }.filter { it in 0..999 }.distinct().sorted()
        return if (ids.isEmpty()) listOf(0) else ids
    }

    /**
     * Detects foreground/visible/FGS/persistent active packages without locking idle cached RAM apps.
     */
    private fun detectActivePackages(selfPackage: String): Set<String> {
        val active = mutableSetOf<String>()
        if (ShellEscape.isSafePackageName(selfPackage)) active.add(selfPackage)

        val pkgTokenRegex = Regex("""([a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+)+)""")

        // 1. Foreground / top resumed activity
        val actOut = runCatching {
            Shell.cmd(
                "dumpsys activity activities 2>/dev/null | grep -E 'topResumedActivity|mResumedActivity|ResumedActivity:' | head -n 16"
            ).exec().out
        }.getOrDefault(emptyList())
        val actComponentRegex = Regex("""([a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+)+)/""")
        actOut.forEach { line ->
            actComponentRegex.find(line)?.groupValues?.get(1)?.let { pkg ->
                if (ShellEscape.isSafePackageName(pkg)) active.add(pkg)
            }
        }

        // 2. Active Foreground Services (FGS)
        val svcOut = runCatching {
            Shell.cmd(
                "dumpsys activity services 2>/dev/null | grep -E 'ServiceRecord\\{|isForeground=true'"
            ).exec().out
        }.getOrDefault(emptyList())
        var lastSvcPkg: String? = null
        for (line in svcOut) {
            if (line.contains("ServiceRecord{")) {
                lastSvcPkg = actComponentRegex.find(line)?.groupValues?.get(1)
            } else if (line.contains("isForeground=true") && lastSvcPkg != null) {
                if (ShellEscape.isSafePackageName(lastSvcPkg)) active.add(lastSvcPkg)
            }
        }

        // 3. Running processes with foreground / perceptible / FGS / persistent priority
        val procOut = runCatching {
            Shell.cmd(
                "dumpsys activity processes 2>/dev/null | grep -E 'Proc #|hasForegroundServices=true|mForegroundActivities=true|foregroundActivities=true'"
            ).exec().out
        }.getOrDefault(emptyList())
        val procStateRegex = Regex("""\b(top-activity|fg-service|bfg-service|pers|percept|TOP|FGS|BFGS|PER|IMPF)\b""")
        var prevProcPkg: String? = null
        for (line in procOut) {
            if (line.contains("Proc #")) {
                val m = pkgTokenRegex.find(line.substringAfter(':', line))
                val pkg = m?.groupValues?.get(1)?.substringBefore(':')
                prevProcPkg = pkg?.takeIf { ShellEscape.isSafePackageName(it) }
                if (prevProcPkg != null && procStateRegex.containsMatchIn(line)) {
                    active.add(prevProcPkg)
                }
            } else if (prevProcPkg != null && (
                    line.contains("hasForegroundServices=true") ||
                        line.contains("mForegroundActivities=true") ||
                        line.contains("foregroundActivities=true")
                    )
            ) {
                active.add(prevProcPkg)
            }
        }

        // 4. Fallback pidof check for foreground activity packages detected above
        if (actOut.isEmpty()) {
            val fgPkg = runCatching {
                Shell.cmd("dumpsys window 2>/dev/null | grep -m1 'mCurrentFocus'").exec().out.firstOrNull().orEmpty()
            }.getOrDefault("")
            actComponentRegex.find(fgPkg)?.groupValues?.get(1)?.let { pkg ->
                if (ShellEscape.isSafePackageName(pkg)) {
                    val pidOut = runCatching {
                        Shell.cmd("pidof ${ShellEscape.quote(pkg)} 2>/dev/null || true").exec().out.firstOrNull().orEmpty()
                    }.getOrDefault("")
                    if (pidOut.isNotBlank()) active.add(pkg)
                }
            }
        }

        return active
    }

    private fun resolveAppLabel(pm: PackageManager, pkg: String, cache: MutableMap<String, String>): String {
        cache[pkg]?.let { return it }
        val label = runCatching {
            val ai = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(ai).toString().trim()
        }.getOrDefault("").ifBlank { pkg.substringAfterLast('.').replaceFirstChar { it.uppercase(Locale.US) } }
        cache[pkg] = label
        return label
    }

    // ============================================================
    //  PRECISION TEMP CLEANER
    // ============================================================

    suspend fun scanTempTargets(
        context: Context,
        english: Boolean = false,
        onProgress: ((TempScanProgress) -> Unit)? = null
    ): TempScanResult = withContext(Dispatchers.IO) {
        try {
            val appCtx = context.applicationContext
            val pm = appCtx.packageManager
            val whitelist = getWhitelistedApps(appCtx)

            onProgress?.invoke(
                TempScanProgress(
                    tr(english, "Memeriksa profil pengguna…", "Checking user profiles…"),
                    0.12f
                )
            )
            val userIds = readAndroidUserIds()

            onProgress?.invoke(
                TempScanProgress(
                    tr(english, "Memeriksa aplikasi yang sedang aktif…", "Checking active apps…"),
                    0.28f
                )
            )
            val activePackages = detectActivePackages(appCtx.packageName)
            val labelCache = mutableMapOf<String, String>()
            val installedPkgs = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0)).map { it.packageName }.toSet()
                } else {
                    @Suppress("DEPRECATION")
                    pm.getInstalledPackages(0).map { it.packageName }.toSet()
                }
            }.getOrDefault(emptySet())

            onProgress?.invoke(
                TempScanProgress(
                    tr(english, "Menghitung ukuran cache aplikasi…", "Measuring app cache sizes…"),
                    0.50f
                )
            )
            val appBuckets = mutableMapOf<String, LongArray>() // [internal, external, webview, shader, files]
            val userIdListShell = userIds.joinToString(" ")

            val appScanScript = """
                size_bytes() {
                  [ -d "${'$'}1" ] && [ ! -L "${'$'}1" ] || { echo 0; return; }
                  local kb
                  kb=${'$'}(du -sk -- "${'$'}1" 2>/dev/null | awk 'NR==1{print ${'$'}1}')
                  case "${'$'}kb" in ''|*[!0-9]*) echo 0 ;; *) echo $((kb * 1024)) ;; esac
                }
                count_files() {
                  [ -d "${'$'}1" ] && [ ! -L "${'$'}1" ] || { echo 0; return; }
                  find -P "${'$'}1" -mindepth 1 -type f 2>/dev/null | wc -l
                }
                for u in $userIdListShell; do
                  if [ -d "/data/user/${'$'}u" ] && [ ! -L "/data/user/${'$'}u" ]; then
                    for d in /data/user/${'$'}u/*; do
                      [ -d "${'$'}d" ] || continue
                      pkg=${'$'}{d##*/}
                      case "${'$'}pkg" in *.* ) ;; *) continue ;; esac
                      ib=${'$'}(size_bytes "${'$'}d/cache")
                      ic=0; [ "${'$'}ib" -gt 0 ] && ic=${'$'}(count_files "${'$'}d/cache")
                      wb=0; wc=0
                      if [ -d "${'$'}d/app_webview/Cache" ] && [ ! -L "${'$'}d/app_webview/Cache" ]; then
                        b=${'$'}(size_bytes "${'$'}d/app_webview/Cache"); wb=$((wb + b))
                        [ "${'$'}b" -gt 0 ] && { c=${'$'}(count_files "${'$'}d/app_webview/Cache"); wc=$((wc + c)); }
                      fi
                      if [ -d "${'$'}d/app_webview/Default/Cache" ] && [ ! -L "${'$'}d/app_webview/Default/Cache" ]; then
                        b=${'$'}(size_bytes "${'$'}d/app_webview/Default/Cache"); wb=$((wb + b))
                        [ "${'$'}b" -gt 0 ] && { c=${'$'}(count_files "${'$'}d/app_webview/Default/Cache"); wc=$((wc + c)); }
                      fi
                      sb=0
                      if [ -d "${'$'}d/code_cache" ] && [ ! -L "${'$'}d/code_cache" ]; then
                        sb=${'$'}(size_bytes "${'$'}d/code_cache")
                      fi
                      if [ -d "${'$'}d/app_webview/GPUCache" ] && [ ! -L "${'$'}d/app_webview/GPUCache" ]; then
                        gb=${'$'}(size_bytes "${'$'}d/app_webview/GPUCache"); sb=$((sb + gb))
                      fi
                      if [ "${'$'}ib" -gt 0 ] || [ "${'$'}wb" -gt 0 ] || [ "${'$'}sb" -gt 0 ]; then
                        echo "APP|${'$'}u|${'$'}pkg|I|${'$'}ib|${'$'}ic|${'$'}wb|${'$'}wc|${'$'}sb"
                      fi
                    done
                  fi
                  extRoot="/storage/emulated/${'$'}u/Android/data"
                  if [ -d "${'$'}extRoot" ]; then
                    for d in "${'$'}extRoot"/*; do
                      [ -d "${'$'}d" ] || continue
                      pkg=${'$'}{d##*/}
                      case "${'$'}pkg" in *.* ) ;; *) continue ;; esac
                      eb=${'$'}(size_bytes "${'$'}d/cache")
                      if [ "${'$'}eb" -gt 0 ]; then
                        ec=${'$'}(count_files "${'$'}d/cache")
                        echo "EXT|${'$'}u|${'$'}pkg|${'$'}eb|${'$'}ec"
                      fi
                    done
                  fi
                done
            """.trimIndent()

            val appOut = Shell.cmd(appScanScript).exec().out
            for (line in appOut) {
                val parts = line.split('|')
                if (parts.firstOrNull() == "APP" && parts.size >= 9) {
                    val uid = parts[1].toIntOrNull() ?: continue
                    val pkg = parts[2]
                    if (!ShellEscape.isSafePackageName(pkg)) continue
                    val ib = parts[4].toLongOrNull() ?: 0L
                    val ic = parts[5].toLongOrNull() ?: 0L
                    val wb = parts[6].toLongOrNull() ?: 0L
                    val wc = parts[7].toLongOrNull() ?: 0L
                    val sb = parts[8].toLongOrNull() ?: 0L
                    val key = "$pkg|$uid"
                    val arr = appBuckets.getOrPut(key) { LongArray(5) }
                    arr[0] = ib
                    arr[2] = wb
                    arr[3] = sb
                    arr[4] = arr[4] + ic + wc
                } else if (parts.firstOrNull() == "EXT" && parts.size >= 5) {
                    val uid = parts[1].toIntOrNull() ?: continue
                    val pkg = parts[2]
                    if (!ShellEscape.isSafePackageName(pkg)) continue
                    val eb = parts[3].toLongOrNull() ?: 0L
                    val ec = parts[4].toLongOrNull() ?: 0L
                    val key = "$pkg|$uid"
                    val arr = appBuckets.getOrPut(key) { LongArray(5) }
                    arr[1] = eb
                    arr[4] = arr[4] + ec
                }
            }

            val appCaches = appBuckets.entries.mapNotNull { (key, arr) ->
                val pkg = key.substringBefore('|')
                val uid = key.substringAfter('|').toIntOrNull() ?: 0
                val cleanable = arr[0] + arr[1] + arr[2]
                if (cleanable <= 0L) return@mapNotNull null
                val running = pkg in activePackages
                val isWl = key in whitelist
                val isBigEnoughDefault = cleanable >= 1024L * 1024L
                TempAppCacheEntry(
                    id = key,
                    packageName = pkg,
                    appName = resolveAppLabel(pm, pkg, labelCache),
                    userId = uid,
                    internalBytes = arr[0],
                    externalBytes = arr[1],
                    webviewBytes = arr[2],
                    shaderBytes = arr[3],
                    fileCount = arr[4].toInt().coerceAtLeast(0),
                    isRunning = running,
                    isWhitelisted = isWl,
                    selected = !running && !isWl && isBigEnoughDefault
                )
            }.sortedByDescending { it.cleanableBytes }

            onProgress?.invoke(
                TempScanProgress(
                    tr(english, "Memindai berkas sisa & laporan…", "Scanning leftover files & reports…"),
                    0.78f
                )
            )

            // Scan "Berkas lain" (strictly bounded allowlisted directories)
            val nowSec = System.currentTimeMillis() / 1000L
            val otherScanScript = """
                emit_file() {
                  grp="${'$'}1"
                  p="${'$'}2"
                  [ -f "${'$'}p" ] && [ ! -L "${'$'}p" ] || return
                  sz=${'$'}(stat -c '%s' "${'$'}p" 2>/dev/null)
                  mt=${'$'}(stat -c '%Y' "${'$'}p" 2>/dev/null)
                  case "${'$'}sz" in ''|*[!0-9]*) sz=0 ;; esac
                  case "${'$'}mt" in ''|*[!0-9]*) mt=0 ;; esac
                  [ "${'$'}sz" -gt 0 ] || return
                  echo "FILE|${'$'}grp|${'$'}sz|${'$'}mt|${'$'}p"
                }
                for u in $userIdListShell; do
                  td="/storage/emulated/${'$'}u/DCIM/.thumbnails"
                  if [ -d "${'$'}td" ] && [ ! -L "${'$'}td" ]; then
                    find -P "${'$'}td" -maxdepth 2 -type f 2>/dev/null | head -n 60 | while IFS= read -r f; do
                      emit_file "thumbnails" "${'$'}f"
                    done
                  fi
                  dd="/storage/emulated/${'$'}u/Download"
                  if [ -d "${'$'}dd" ] && [ ! -L "${'$'}dd" ]; then
                    find -P "${'$'}dd" -maxdepth 2 -type f \( -name '*.apk' -o -name '*.APK' \) 2>/dev/null | head -n 40 | while IFS= read -r f; do
                      emit_file "installers" "${'$'}f"
                    done
                  fi
                done
                if [ -d "/data/tombstones" ] && [ ! -L "/data/tombstones" ]; then
                  find -P "/data/tombstones" -maxdepth 1 -type f 2>/dev/null | head -n 40 | while IFS= read -r f; do
                    emit_file "crash_reports" "${'$'}f"
                  done
                fi
                if [ -d "/data/anr" ] && [ ! -L "/data/anr" ]; then
                  find -P "/data/anr" -maxdepth 1 -type f 2>/dev/null | head -n 40 | while IFS= read -r f; do
                    emit_file "hang_reports" "${'$'}f"
                  done
                fi
                for ld in "/storage/emulated/0/Debug" "/storage/emulated/0/Lynx" "/data/adb/modules/Lynx/logs" "/data/adb/lynx"; do
                  [ -d "${'$'}ld" ] && [ ! -L "${'$'}ld" ] || continue
                  if [ "${'$'}ld" = "/data/adb/lynx" ]; then
                    find -P "${'$'}ld" -maxdepth 1 -type f \( -name '*.log.old' -o -name '*.log.bak' -o -name '*.log.[0-9]*' -o -name '*.old' \) 2>/dev/null | head -n 30 | while IFS= read -r f; do
                      emit_file "lynx_logs" "${'$'}f"
                    done
                  elif [ "${'$'}ld" = "/storage/emulated/0/Debug" ]; then
                    find -P "${'$'}ld" -maxdepth 1 -type f \( -name 'dmesg_dump_*.txt' -o -name '*.log' -o -name '*.old' \) 2>/dev/null | head -n 30 | while IFS= read -r f; do
                      emit_file "lynx_logs" "${'$'}f"
                    done
                  else
                    find -P "${'$'}ld" -maxdepth 1 -type f \( -name '*.log' -o -name '*.old' -o -name '*.bak' \) 2>/dev/null | head -n 30 | while IFS= read -r f; do
                      emit_file "lynx_logs" "${'$'}f"
                    done
                  fi
                done
                if [ -d "/data/local/tmp" ] && [ ! -L "/data/local/tmp" ]; then
                  find -P "/data/local/tmp" -maxdepth 2 -type f 2>/dev/null | head -n 40 | while IFS= read -r f; do
                    emit_file "system_temp" "${'$'}f"
                  done
                fi
            """.trimIndent()

            val otherOut = Shell.cmd(otherScanScript).exec().out
            onProgress?.invoke(
                TempScanProgress(
                    tr(english, "Menyusun hasil pemindaian…", "Organizing scan results…"),
                    0.94f
                )
            )

            val otherFiles = otherOut.mapNotNull { line ->
                val idx1 = line.indexOf('|')
                if (idx1 < 0) return@mapNotNull null
                val kind = line.substring(0, idx1)
                if (kind != "FILE") return@mapNotNull null
                val idx2 = line.indexOf('|', idx1 + 1)
                val idx3 = if (idx2 >= 0) line.indexOf('|', idx2 + 1) else -1
                val idx4 = if (idx3 >= 0) line.indexOf('|', idx3 + 1) else -1
                if (idx2 < 0 || idx3 < 0 || idx4 < 0) return@mapNotNull null
                val groupKey = TempFileGroup.fromWireKey(line.substring(idx1 + 1, idx2)) ?: return@mapNotNull null
                val sz = line.substring(idx2 + 1, idx3).toLongOrNull() ?: return@mapNotNull null
                val mt = line.substring(idx3 + 1, idx4).toLongOrNull() ?: 0L
                val path = line.substring(idx4 + 1)
                if (!isAllowedOtherFilePath(path, userIds)) return@mapNotNull null
                val ageDays = if (mt > 0L && nowSec >= mt) ((nowSec - mt) / 86400L).toInt() else 0
                val name = path.substringAfterLast('/')

                var badge: TempFileBadge? = null
                var defaultSelected = groupKey != TempFileGroup.SYSTEM_TEMP && ageDays >= 1
                when (groupKey) {
                    TempFileGroup.DOWNLOADED_INSTALLERS -> {
                        val pkgInfo = runCatching {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(0))
                            } else {
                                @Suppress("DEPRECATION")
                                pm.getPackageArchiveInfo(path, 0)
                            }
                        }.getOrNull()
                        if (pkgInfo != null && pkgInfo.packageName in installedPkgs) {
                            badge = TempFileBadge.INSTALLED
                            defaultSelected = true
                        } else {
                            defaultSelected = false
                        }
                    }
                    TempFileGroup.SYSTEM_TEMP -> {
                        badge = TempFileBadge.CAUTION
                        defaultSelected = false
                    }
                    TempFileGroup.THUMBNAILS -> {
                        defaultSelected = true
                    }
                    else -> Unit
                }

                TempOtherFileEntry(
                    id = path,
                    name = name,
                    groupKey = groupKey,
                    path = path,
                    sizeBytes = sz,
                    ageDays = ageDays,
                    badgeType = badge,
                    isTextPreviewable = isTextPreviewablePath(path),
                    selected = defaultSelected
                )
            }.sortedWith(compareBy<TempOtherFileEntry> { it.groupKey == TempFileGroup.SYSTEM_TEMP }.thenByDescending { it.sizeBytes })

            TempScanResult(
                appCaches = appCaches,
                otherFiles = otherFiles,
                userIds = userIds,
                scannedAtMs = System.currentTimeMillis()
            )
        } catch (_: Exception) {
            TempScanResult(
                appCaches = emptyList(),
                otherFiles = emptyList(),
                userIds = listOf(0),
                scannedAtMs = System.currentTimeMillis(),
                error = tr(english, "Gagal memindai berkas sementara. Coba lagi.", "Couldn't scan temporary files. Please try again.")
            )
        }
    }

    suspend fun inspectAppCache(packageName: String, userId: Int): AppCacheDetail = withContext(Dispatchers.IO) {
        if (!ShellEscape.isSafePackageName(packageName) || userId !in 0..999) {
            return@withContext AppCacheDetail(packageName, userId, 0L, 0L, 0L, 0L, emptyList())
        }
        val qPkg = ShellEscape.quote(packageName)
        val script = """
            u=$userId
            p=$qPkg
            size_bytes() {
              [ -d "${'$'}1" ] && [ ! -L "${'$'}1" ] || { echo 0; return; }
              local kb
              kb=${'$'}(du -sk -- "${'$'}1" 2>/dev/null | awk 'NR==1{print ${'$'}1}')
              case "${'$'}kb" in ''|*[!0-9]*) echo 0 ;; *) echo $((kb * 1024)) ;; esac
            }
            list_entries() {
              tag="${'$'}1"; base="${'$'}2"
              [ -d "${'$'}base" ] && [ ! -L "${'$'}base" ] || return
              for item in "${'$'}base"/*; do
                [ -e "${'$'}item" ] && [ ! -L "${'$'}item" ] || continue
                nm=${'$'}{item##*/}
                kb=${'$'}(du -sk -- "${'$'}item" 2>/dev/null | awk 'NR==1{print ${'$'}1}')
                case "${'$'}kb" in ''|*[!0-9]*) kb=0 ;; esac
                echo "ENT|${'$'}tag/${'$'}nm|$((kb * 1024))"
              done | head -n 25
            }
            intDir="/data/user/${'$'}u/${'$'}p/cache"
            extDir="/storage/emulated/${'$'}u/Android/data/${'$'}p/cache"
            wv1="/data/user/${'$'}u/${'$'}p/app_webview/Cache"
            wv2="/data/user/${'$'}u/${'$'}p/app_webview/Default/Cache"
            cc="/data/user/${'$'}u/${'$'}p/code_cache"
            gpu="/data/user/${'$'}u/${'$'}p/app_webview/GPUCache"
            wv1_b=${'$'}(size_bytes "${'$'}wv1")
            wv2_b=${'$'}(size_bytes "${'$'}wv2")
            cc_b=${'$'}(size_bytes "${'$'}cc")
            gpu_b=${'$'}(size_bytes "${'$'}gpu")
            echo "SZ|I|${'$'}(size_bytes "${'$'}intDir")"
            echo "SZ|E|${'$'}(size_bytes "${'$'}extDir")"
            echo "SZ|W|$((wv1_b + wv2_b))"
            echo "SZ|S|$((cc_b + gpu_b))"
            list_entries "internal" "${'$'}intDir"
            list_entries "external" "${'$'}extDir"
            list_entries "webview" "${'$'}wv1"
            list_entries "webview" "${'$'}wv2"
        """.trimIndent()
        val out = runCatching { Shell.cmd(script).exec().out }.getOrDefault(emptyList())
        var ib = 0L
        var eb = 0L
        var wb = 0L
        var sb = 0L
        val entries = mutableListOf<Pair<String, Long>>()
        for (line in out) {
            val parts = line.split('|')
            if (parts.firstOrNull() == "SZ" && parts.size >= 3) {
                val v = parts[2].toLongOrNull() ?: 0L
                when (parts[1]) {
                    "I" -> ib = v
                    "E" -> eb = v
                    "W" -> wb = v
                    "S" -> sb = v
                }
            } else if (parts.firstOrNull() == "ENT" && parts.size >= 3) {
                val sz = parts[2].toLongOrNull() ?: 0L
                entries.add(parts[1] to sz)
            }
        }
        AppCacheDetail(
            packageName = packageName,
            userId = userId,
            internalBytes = ib,
            externalBytes = eb,
            webviewBytes = wb,
            shaderBytes = sb,
            entries = entries.sortedByDescending { it.second }.take(30)
        )
    }

    suspend fun previewTempFile(
        path: String,
        userIds: Collection<Int>,
        maxBytes: Int = 12288,
        english: Boolean = false
    ): String = withContext(Dispatchers.IO) {
        if (!isAllowedOtherFilePath(path, userIds)) {
            return@withContext tr(
                english,
                "Lokasi berkas ini tidak diizinkan untuk pratinjau.",
                "This file location cannot be previewed."
            )
        }
        if (!isTextPreviewablePath(path)) {
            return@withContext tr(
                english,
                "Pratinjau teks tidak tersedia untuk jenis berkas ini.",
                "Text preview isn't available for this file type."
            )
        }
        val safeBytes = maxBytes.coerceIn(512, 32768)
        val qPath = ShellEscape.quote(path)
        val res = runCatching {
            Shell.cmd(
                "if [ -f $qPath ] && [ ! -L $qPath ]; then head -c $safeBytes -- $qPath 2>/dev/null; else echo 'LYNX_PREVIEW_MISSING'; fi"
            ).exec()
        }.getOrNull()
        val rawText = res?.out?.joinToString("\n")?.replace("\u0000", "").orEmpty()
        if (rawText.trim() == "LYNX_PREVIEW_MISSING") {
            return@withContext tr(
                english,
                "Berkas tidak ditemukan atau tidak aman untuk dibaca.",
                "File not found or unavailable for preview."
            )
        }
        rawText.ifBlank {
            tr(
                english,
                "Berkas kosong atau tidak dapat dibaca.",
                "File is empty or unreadable."
            )
        }
    }

    suspend fun cleanSelectedTargets(
        context: Context,
        apps: List<TempAppCacheEntry>,
        files: List<TempOtherFileEntry>,
        knownUserIds: Collection<Int> = listOf(0),
        english: Boolean = false,
        onProgress: ((TempCleanProgress) -> Unit)? = null
    ): TempCleanResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val whitelist = getWhitelistedApps(appCtx)
        val activePackages = detectActivePackages(appCtx.packageName)
        val allowedUsers = (knownUserIds + readAndroidUserIds()).filter { it in 0..999 }.distinct()

        val dataBefore = runCatching { StatFs(Environment.getDataDirectory().path).availableBytes }.getOrDefault(-1L)
        val totalItems = apps.size + files.size
        var completedCount = 0
        var cleanedApps = 0
        var cleanedFiles = 0
        var skippedActive = 0
        var skippedWl = 0
        var skippedProtected = 0
        var reportedBytes = 0L
        val errors = mutableListOf<String>()

        for (entry in apps) {
            onProgress?.invoke(TempCleanProgress(completedCount, totalItems, entry.appName))

            if (!ShellEscape.isSafePackageName(entry.packageName) || entry.userId !in 0..999) {
                skippedProtected++
                completedCount++
                onProgress?.invoke(TempCleanProgress(completedCount, totalItems, entry.appName))
                continue
            }
            val key = appWhitelistKey(entry.packageName, entry.userId)
            if (key in whitelist) {
                skippedWl++
                completedCount++
                onProgress?.invoke(TempCleanProgress(completedCount, totalItems, entry.appName))
                continue
            }
            if (entry.packageName in activePackages) {
                skippedActive++
                completedCount++
                onProgress?.invoke(TempCleanProgress(completedCount, totalItems, entry.appName))
                continue
            }

            // Clean CONTENTS ONLY inside strictly allowlisted cache directories, preserving parent uid:gid/mode/SELinux context.
            val targetDirs = listOf(
                "/data/user/${entry.userId}/${entry.packageName}/cache",
                "/storage/emulated/${entry.userId}/Android/data/${entry.packageName}/cache",
                "/data/user/${entry.userId}/${entry.packageName}/app_webview/Cache",
                "/data/user/${entry.userId}/${entry.packageName}/app_webview/Default/Cache"
            ).filter { !isForbiddenCacheSubpath(it) }

            val scriptLines = mutableListOf(
                "freed_b=0",
                "any_ok=0",
                "clean_dir() {",
                "  d=\"\$1\"",
                "  [ -d \"\$d\" ] && [ ! -L \"\$d\" ] || return 0",
                "  case \"\$d\" in */code_cache|*/code_cache/*|*/databases|*/databases/*|*/shared_prefs|*/shared_prefs/*|*/no_backup|*/no_backup/*|*/GPUCache|*/GPUCache/*|*/Cookies*|*/'Local Storage'*|*/IndexedDB*|*/files|*/files/*|*/lib|*/lib/*|*/oat|*/oat/*|*/Android/obb|*/Android/obb/*) return 0 ;; esac",
                "  b_kb=\$(du -sk -- \"\$d\" 2>/dev/null | awk 'NR==1{print \$1}')",
                "  case \"\$b_kb\" in ''|*[!0-9]*) b_kb=0 ;; esac",
                "  find -P \"\$d\" -mindepth 1 -type f -mmin +2 -delete 2>/dev/null || true",
                "  find -P \"\$d\" -mindepth 1 -type d -empty -mmin +2 -delete 2>/dev/null || true",
                "  a_kb=\$(du -sk -- \"\$d\" 2>/dev/null | awk 'NR==1{print \$1}')",
                "  case \"\$a_kb\" in ''|*[!0-9]*) a_kb=0 ;; esac",
                "  diff=\$((b_kb - a_kb))",
                "  [ \"\$diff\" -gt 0 ] && freed_b=\$((freed_b + diff * 1024))",
                "  any_ok=1",
                "}"
            )
            for (dir in targetDirs) {
                scriptLines.add("clean_dir ${ShellEscape.quote(dir)}")
            }
            scriptLines.add("echo \"RES|\$any_ok|\$freed_b\"")

            val res = runCatching { Shell.cmd(*scriptLines.toTypedArray()).exec() }.getOrNull()
            val resLine = res?.out?.lastOrNull { it.startsWith("RES|") }
            if (resLine != null) {
                val p = resLine.split('|')
                val ok = p.getOrNull(1) == "1"
                val freed = p.getOrNull(2)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                if (ok) {
                    cleanedApps++
                    reportedBytes += freed
                }
            } else {
                errors.add(tr(english, "${entry.appName}: cache gagal dibersihkan.", "${entry.appName}: cache couldn't be cleared."))
            }

            completedCount++
            onProgress?.invoke(TempCleanProgress(completedCount, totalItems, entry.appName))
        }

        for (file in files) {
            onProgress?.invoke(TempCleanProgress(completedCount, totalItems, file.name))

            if (!isAllowedOtherFilePath(file.path, allowedUsers)) {
                skippedProtected++
                completedCount++
                onProgress?.invoke(TempCleanProgress(completedCount, totalItems, file.name))
                continue
            }
            val qPath = ShellEscape.quote(file.path)
            val script = """
                p=$qPath
                if [ -f "${'$'}p" ] && [ ! -L "${'$'}p" ]; then
                  rp_ok=1
                  if command -v realpath >/dev/null 2>&1; then
                    rp=${'$'}(realpath "${'$'}p" 2>/dev/null)
                    case "${'$'}rp" in
                      /data/adb/lynx/*.json|/data/adb/lynx/*.JSON) rp_ok=0 ;;
                      /storage/emulated/0/Lynx/backups/*|/storage/emulated/0/Lynx/defaults/*|/storage/emulated/0/Lynx/apps/*|/storage/emulated/0/Lynx/reports/*|/storage/emulated/0/Lynx/logs/*|/storage/emulated/0/Lynx/scenes/*) rp_ok=0 ;;
                      /data/media/0/Lynx/backups/*|/data/media/0/Lynx/defaults/*|/data/media/0/Lynx/apps/*|/data/media/0/Lynx/reports/*|/data/media/0/Lynx/logs/*|/data/media/0/Lynx/scenes/*) rp_ok=0 ;;
                      /data/tombstones/*|/data/anr/*|/data/local/tmp/*|/data/adb/modules/Lynx/logs/*|/data/adb/lynx/*|/storage/emulated/*/DCIM/.thumbnails/*|/storage/emulated/*/Download/*|/storage/emulated/0/Debug/*|/storage/emulated/0/Lynx/*) ;;
                      /data/media/*/DCIM/.thumbnails/*|/data/media/*/Download/*|/data/media/0/Debug/*|/data/media/0/Lynx/*) ;;
                      *) rp_ok=0 ;;
                    esac
                  fi
                  if [ "${'$'}rp_ok" -eq 1 ]; then
                    sz=${'$'}(stat -c '%s' "${'$'}p" 2>/dev/null)
                    case "${'$'}sz" in ''|*[!0-9]*) sz=0 ;; esac
                    find -P "${'$'}p" -maxdepth 0 -type f -mmin +2 -delete 2>/dev/null
                    if [ ! -e "${'$'}p" ]; then
                      echo "DEL|${'$'}sz"
                    else
                      echo "SKIP|age_or_lock"
                    fi
                  else
                    echo "SKIP|outside_allowlist"
                  fi
                else
                  echo "SKIP|missing_or_link"
                fi
            """.trimIndent()
            val res = runCatching { Shell.cmd(script).exec() }.getOrNull()
            val delLine = res?.out?.lastOrNull { it.startsWith("DEL|") }
            if (delLine != null) {
                cleanedFiles++
                reportedBytes += delLine.removePrefix("DEL|").toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            } else if (res?.out?.any { it.startsWith("SKIP|") } == true) {
                skippedProtected++
            } else {
                errors.add(tr(english, "${file.name}: gagal dihapus.", "${file.name}: couldn't be deleted."))
            }

            completedCount++
            onProgress?.invoke(TempCleanProgress(completedCount, totalItems, file.name))
        }

        val dataAfter = runCatching { StatFs(Environment.getDataDirectory().path).availableBytes }.getOrDefault(-1L)
        val statDelta = if (dataBefore >= 0L && dataAfter >= 0L) (dataAfter - dataBefore).coerceAtLeast(0L) else 0L

        TempCleanResult(
            freedBytesReported = reportedBytes,
            statFsDeltaBytes = statDelta,
            cleanedApps = cleanedApps,
            cleanedFiles = cleanedFiles,
            skippedActiveApps = skippedActive,
            skippedWhitelistedApps = skippedWl,
            skippedProtected = skippedProtected,
            errors = errors
        )
    }

    // ============================================================
    //  PER-APP ART COMPILER MANAGER
    // ============================================================

    private fun readBatteryPct(context: Context): Int {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val direct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (direct in 0..100) return direct
        val sticky = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        return if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt().coerceIn(0, 100) else -1
    }

    private fun parseDexoptDump(lines: List<String>): Map<String, Triple<String, String, String>> {
        // Maps packageName -> (compilerFilter, reason, odexLocation)
        val map = mutableMapOf<String, Triple<String, String, String>>()
        val pkgHeaderRegex = Regex("""^\s*\[([a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+)+)\]\s*$""")
        val statusRegex = Regex("""\[status=([^\]]+)\]""")
        val reasonRegex = Regex("""\[reason=([^\]]+)\]""")
        val locRegex = Regex("""\[location is ([^\]]+)\]""")

        var currentPkg: String? = null
        var curFilter = "unknown"
        var curReason = "unknown"
        var curLoc = ""

        fun commit() {
            val pkg = currentPkg ?: return
            map[pkg] = Triple(curFilter, curReason, curLoc)
        }

        for (raw in lines) {
            val hm = pkgHeaderRegex.find(raw)
            if (hm != null) {
                commit()
                currentPkg = hm.groupValues[1]
                curFilter = "unknown"
                curReason = "unknown"
                curLoc = ""
                continue
            }
            if (currentPkg == null) continue
            if (curFilter == "unknown" && raw.contains("[status=")) {
                statusRegex.find(raw)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }?.let { curFilter = it }
                reasonRegex.find(raw)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }?.let { curReason = it }
            }
            if (curLoc.isEmpty() && raw.contains("[location is ")) {
                locRegex.find(raw)?.groupValues?.get(1)?.trim()?.let { curLoc = it }
            }
        }
        commit()
        return map
    }

    private fun collectOdexSizesByBaseDir(): Map<String, Long> {
        val sizes = mutableMapOf<String, Long>()
        val out = runCatching {
            Shell.cmd(
                "find -P /data/app -maxdepth 5 -type f \\( -name '*.odex' -o -name '*.vdex' -o -name '*.art' \\) -exec stat -c '%s|%n' {} + 2>/dev/null"
            ).exec().out
        }.getOrDefault(emptyList())
        for (line in out) {
            val idx = line.indexOf('|')
            if (idx <= 0) continue
            val sz = line.substring(0, idx).toLongOrNull() ?: continue
            val path = line.substring(idx + 1)
            val baseDir = path.substringBefore("/oat/", "")
            if (baseDir.isNotEmpty()) {
                sizes[baseDir] = (sizes[baseDir] ?: 0L) + sz
            }
        }
        val dcOut = runCatching {
            Shell.cmd(
                "find -P /data/dalvik-cache -maxdepth 2 -type f -exec stat -c '%s|%n' {} + 2>/dev/null"
            ).exec().out
        }.getOrDefault(emptyList())
        for (line in dcOut) {
            val idx = line.indexOf('|')
            if (idx <= 0) continue
            val sz = line.substring(0, idx).toLongOrNull() ?: continue
            val path = line.substring(idx + 1)
            sizes[path] = sz
        }
        return sizes
    }

    private fun resolvePrimaryAbi(ai: ApplicationInfo): String {
        val libAbi = ai.nativeLibraryDir?.substringAfterLast('/', "").orEmpty()
        if (libAbi in setOf("arm64", "arm", "x86_64", "x86")) return libAbi
        val reflected = runCatching {
            val field = ApplicationInfo::class.java.getDeclaredField("primaryCpuAbi")
            field.isAccessible = true
            field.get(ai) as? String
        }.getOrNull().orEmpty()
        if (reflected.isNotBlank()) return reflected
        return Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "arm64-v8a" }
    }

    suspend fun scanArtPackages(
        context: Context,
        english: Boolean = false,
        onProgress: ((ArtScanProgress) -> Unit)? = null
    ): ArtScanResult = withContext(Dispatchers.IO) {
        try {
            val appCtx = context.applicationContext
            val pm = appCtx.packageManager

            onProgress?.invoke(
                ArtScanProgress(
                    tr(english, "Membaca daftar aplikasi terpasang…", "Reading installed apps…"),
                    0.15f
                )
            )
            val installed = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getInstalledPackages(0)
                }
            }.getOrDefault(emptyList())

            onProgress?.invoke(
                ArtScanProgress(
                    tr(english, "Membaca status optimasi aplikasi…", "Reading app optimization status…"),
                    0.42f
                )
            )
            val dexoptLines = runCatching {
                Shell.cmd("dumpsys package dexopt 2>/dev/null").exec().out
            }.getOrDefault(emptyList())
            val dexoptMap = parseDexoptDump(dexoptLines)

            onProgress?.invoke(
                ArtScanProgress(
                    tr(english, "Menghitung ukuran berkas optimasi…", "Measuring optimization file sizes…"),
                    0.70f
                )
            )
            val odexSizes = collectOdexSizesByBaseDir()

            onProgress?.invoke(
                ArtScanProgress(
                    tr(english, "Menyusun daftar aplikasi…", "Building app list…"),
                    0.92f
                )
            )
            val entries = installed.mapNotNull { pi ->
                val pkg = pi.packageName ?: return@mapNotNull null
                if (!ShellEscape.isSafePackageName(pkg)) return@mapNotNull null
                val ai = pi.applicationInfo ?: return@mapNotNull null
                val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                val label = runCatching { pm.getApplicationLabel(ai).toString().trim() }
                    .getOrDefault("").ifBlank { pkg.substringAfterLast('.') }
                val abi = resolvePrimaryAbi(ai)
                val (filter, reason, loc) = dexoptMap[pkg] ?: Triple("unknown", "unknown", "")

                val baseDir = ai.sourceDir?.substringBeforeLast('/', "").orEmpty()
                var odexBytes = if (baseDir.isNotEmpty()) odexSizes[baseDir] ?: 0L else 0L
                if (odexBytes == 0L && loc.isNotBlank()) {
                    val stem = loc.substringBeforeLast('.', loc)
                    odexBytes = odexSizes[loc] ?: 0L
                    odexBytes += odexSizes["$stem.vdex"] ?: 0L
                    odexBytes += odexSizes["$stem.art"] ?: 0L
                    if (odexBytes == 0L && loc.contains("/oat/")) {
                        odexBytes = odexSizes[loc.substringBefore("/oat/")] ?: 0L
                    }
                }

                ArtPackageEntry(
                    packageName = pkg,
                    appName = label,
                    isSystem = isSys,
                    abi = abi,
                    compilerFilter = filter,
                    reason = reason,
                    odexBytes = odexBytes,
                    selected = false
                )
            }.sortedWith(
                compareByDescending<ArtPackageEntry> { it.isUnoptimized }
                    .thenBy { it.isSystem }
                    .thenBy { it.appName.lowercase(Locale.US) }
            )

            val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
            val div = 1024.0 * 1024.0 * 1024.0
            val freeGb = if (stat != null) ((stat.availableBytes / div) * 10.0).roundToInt() / 10f else -1f
            val totalGb = if (stat != null) ((stat.totalBytes / div) * 10.0).roundToInt() / 10f else -1f

            ArtScanResult(
                packages = entries,
                batteryPct = readBatteryPct(appCtx),
                dataFreeGb = freeGb,
                dataTotalGb = totalGb
            )
        } catch (_: Exception) {
            ArtScanResult(
                packages = emptyList(),
                batteryPct = readBatteryPct(context.applicationContext),
                dataFreeGb = -1f,
                dataTotalGb = -1f,
                error = tr(english, "Gagal memindai status optimasi aplikasi. Coba lagi.", "Couldn't scan app optimization status. Please try again.")
            )
        }
    }

    suspend fun readSingleArtStatus(packageName: String): Triple<String, String, Long>? = withContext(Dispatchers.IO) {
        if (!ShellEscape.isSafePackageName(packageName)) return@withContext null
        val qPkg = ShellEscape.quote(packageName)
        val out = runCatching {
            Shell.cmd("dumpsys package $qPkg 2>/dev/null | sed -n '/Dexopt state:/,/Compiler stats:/p'").exec().out
        }.getOrDefault(emptyList())
        val parsed = parseDexoptDump(out)[packageName] ?: return@withContext null
        val (filter, reason, loc) = parsed
        var bytes = 0L
        if (loc.isNotBlank() && !containsControlOrTraversal(loc)) {
            val stem = loc.substringBeforeLast('.', loc)
            val szOut = runCatching {
                Shell.cmd(
                    "total=0; for f in ${ShellEscape.quote(loc)} ${ShellEscape.quote("$stem.vdex")} ${ShellEscape.quote("$stem.art")}; do " +
                        "if [ -f \"\$f\" ] && [ ! -L \"\$f\" ]; then s=\$(stat -c '%s' \"\$f\" 2>/dev/null); case \"\$s\" in ''|*[!0-9]*) s=0 ;; esac; total=\$((total + s)); fi; " +
                        "done; echo \$total"
                ).exec().out
            }.getOrDefault(emptyList())
            bytes = szOut.lastOrNull()?.trim()?.toLongOrNull() ?: 0L
        }
        Triple(filter, reason, bytes)
    }

    suspend fun compilePackages(
        packages: List<ArtPackageEntry>,
        profile: String,
        onProgress: (ArtCompileProgress) -> Unit,
        isCancelled: () -> Boolean,
        english: Boolean = false
    ): ArtCompileSummary = withContext(Dispatchers.IO) {
        if (profile !in ALLOWED_ART_PROFILE_SET) {
            return@withContext ArtCompileSummary(
                totalTargeted = packages.size,
                succeeded = 0,
                failed = packages.size,
                cancelled = false,
                errors = listOf(tr(english, "Mode optimasi tidak valid.", "Invalid optimization mode.")),
                profile = profile
            )
        }

        var succeeded = 0
        var failed = 0
        var cancelled = false
        val errors = mutableListOf<String>()
        val total = packages.size

        for ((index, entry) in packages.withIndex()) {
            if (isCancelled()) {
                cancelled = true
                break
            }
            if (!ShellEscape.isSafePackageName(entry.packageName)) {
                failed++
                errors.add(tr(english, "${entry.appName}: paket tidak valid.", "${entry.appName}: invalid package."))
                onProgress(
                    ArtCompileProgress(
                        currentIndex = index + 1,
                        completedCount = index + 1,
                        total = total,
                        currentPackage = entry.packageName,
                        currentAppName = entry.appName,
                        succeeded = succeeded,
                        failed = failed
                    )
                )
                continue
            }

            // Emit completedCount = index BEFORE running the command so 1/1 starts indeterminate, not 100%.
            onProgress(
                ArtCompileProgress(
                    currentIndex = index + 1,
                    completedCount = index,
                    total = total,
                    currentPackage = entry.packageName,
                    currentAppName = entry.appName,
                    succeeded = succeeded,
                    failed = failed
                )
            )

            val qPkg = ShellEscape.quote(entry.packageName)
            val cmd = if (profile == "reset") {
                "cmd package compile --reset $qPkg 2>&1"
            } else {
                "cmd package compile -m ${ShellEscape.quote(profile)} -f $qPkg 2>&1"
            }

            val res = runCatching { Shell.cmd(cmd).exec() }.getOrNull()
            val outText = res?.out?.joinToString(" ")?.trim().orEmpty()
            val ok = res != null && res.isSuccess && (
                outText.contains("Success", ignoreCase = true) ||
                    (!outText.contains("Failure", ignoreCase = true) &&
                        !outText.contains("Error", ignoreCase = true) &&
                        !outText.contains("Unknown package", ignoreCase = true) &&
                        !outText.contains("Invalid", ignoreCase = true))
                )

            if (ok) {
                succeeded++
            } else {
                failed++
                errors.add(tr(english, "${entry.appName}: optimasi gagal.", "${entry.appName}: optimization failed."))
            }

            onProgress(
                ArtCompileProgress(
                    currentIndex = index + 1,
                    completedCount = index + 1,
                    total = total,
                    currentPackage = entry.packageName,
                    currentAppName = entry.appName,
                    succeeded = succeeded,
                    failed = failed
                )
            )
        }

        ArtCompileSummary(
            totalTargeted = total,
            succeeded = succeeded,
            failed = failed,
            cancelled = cancelled,
            errors = errors,
            profile = profile
        )
    }
}
