package com.noir.lynx.feature.appmanager.data

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.provider.Settings
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.noir.lynx.BuildConfig
import com.noir.lynx.core.apps.CoreAppInfo
import com.noir.lynx.core.apps.CorePackageGuard
import com.noir.lynx.core.apps.LynxAppCatalog
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.core.storage.LynxStoragePaths
import com.noir.lynx.feature.appmanager.model.ApkBackupFileSummary
import com.noir.lynx.feature.appmanager.model.ApkExportProgress
import com.noir.lynx.feature.appmanager.model.ApkExportResult
import com.noir.lynx.feature.appmanager.model.AppOpKey
import com.noir.lynx.feature.appmanager.model.AppOpMode
import com.noir.lynx.feature.appmanager.model.AppOpsEntry
import com.noir.lynx.feature.appmanager.model.BackgroundAppEntry
import com.noir.lynx.feature.appmanager.model.BootReceiverEntry
import com.noir.lynx.feature.appmanager.model.BootTriggerGroup
import com.noir.lynx.feature.appmanager.model.DozeWhitelistKind
import com.noir.lynx.feature.appmanager.model.ExtensionHandlerEntry
import com.noir.lynx.feature.appmanager.model.FreezeActionResult
import com.noir.lynx.feature.appmanager.model.FreezeBackupFileSummary
import com.noir.lynx.feature.appmanager.model.FreezeDiffStatus
import com.noir.lynx.feature.appmanager.model.FreezeListItem
import com.noir.lynx.feature.appmanager.model.FreezeListPayload
import com.noir.lynx.feature.appmanager.model.FreezeRestoreDiffItem
import com.noir.lynx.feature.appmanager.model.StandbyBucket
import com.noir.lynx.feature.appmanager.model.StartupAppEntry
import com.noir.lynx.feature.appmanager.model.StartupBackupFileSummary
import com.noir.lynx.feature.appmanager.model.StartupBackupItem
import com.noir.lynx.feature.appmanager.model.StartupBackupPayload
import com.noir.lynx.feature.appmanager.model.StartupDiffStatus
import com.noir.lynx.feature.appmanager.model.StartupRestoreDiffItem
import com.noir.lynx.feature.appmanager.model.SystemRoleEntry
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * AppManagerRepository — Single backend for all 6 Manajer Aplikasi sub-pages.
 *
 * Security & stability rules:
 * - Joins every heavy lazy scan with [LynxAppCatalog] by `packageName`.
 * - Every shell argument passes [ShellEscape.isSafePackageName], [ShellEscape.isSafeComponentClass],
 *   and [ShellEscape.quote].
 * - Never executes `exit 0` inside libsu's persistent root shell.
 * - Blocks modifications on core packages (`CorePackageGuard`) and Lynx itself.
 */
object AppManagerRepository {
    private val startupMutex = Mutex()
    private val BOOT_ACTIONS = listOf(
        "android.intent.action.BOOT_COMPLETED",
        "android.intent.action.LOCKED_BOOT_COMPLETED",
        "android.intent.action.QUICKBOOT_POWERON",
        "com.htc.intent.action.QUICKBOOT_POWERON",
        "android.intent.action.MY_PACKAGE_REPLACED"
    )

    // ── Pure helpers (unit-testable) ─────────────────────────────────────────

    const val APK_EXPORT_SAFETY_BUFFER_BYTES: Long = 300L * 1024L * 1024L

    fun buildFreezeListJson(items: List<FreezeListItem>): String {
        val clean = items.filter {
            ShellEscape.isSafePackageName(it.pkg) &&
                (it.mode == "disable-user" || it.mode == "suspend")
        }.distinctBy { it.pkg }.sortedBy { it.pkg }
        val root = JSONObject()
        root.put("format", FreezeListPayload.FORMAT_V1)
        root.put("count", clean.size)
        root.put("createdAtMs", System.currentTimeMillis())
        root.put("androidRelease", Build.VERSION.RELEASE.orEmpty())
        root.put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
        root.put("appVersion", BuildConfig.VERSION_NAME)
        val arr = JSONArray()
        clean.forEach { item ->
            arr.put(JSONObject().put("pkg", item.pkg).put("mode", item.mode))
        }
        root.put("packages", arr)
        return root.toString(2)
    }

    fun parseFreezeListJson(raw: String): Result<FreezeListPayload> = runCatching {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= LynxStoragePaths.MAX_IMPORT_BYTES) { "Empty or oversized freeze list" }
        val obj = JSONObject(trimmed)
        val format = obj.optString("format", "")
        require(format == FreezeListPayload.FORMAT_V1) { "Unsupported freeze list format" }
        val arr = obj.optJSONArray("packages") ?: JSONArray()
        val parsed = mutableListOf<FreezeListItem>()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val pkg = row.optString("pkg", "").trim()
            val mode = row.optString("mode", "").trim()
            if (ShellEscape.isSafePackageName(pkg) && (mode == "disable-user" || mode == "suspend")) {
                parsed.add(FreezeListItem(pkg = pkg, mode = mode))
            }
        }
        val dedup = parsed.distinctBy { it.pkg }
        FreezeListPayload(
            format = FreezeListPayload.FORMAT_V1,
            count = dedup.size,
            packages = dedup,
            createdAtMs = obj.optLong("createdAtMs", 0L),
            androidRelease = obj.optString("androidRelease", "").trim(),
            deviceModel = obj.optString("deviceModel", "").trim(),
            appVersion = obj.optString("appVersion", "").trim()
        )
    }

    fun buildFreezeRestoreDiff(
        payload: FreezeListPayload,
        catalogApps: List<CoreAppInfo>,
        protectedPackages: Set<String> = emptySet()
    ): List<FreezeRestoreDiffItem> {
        val byPkg = catalogApps.associateBy { it.packageName }
        return payload.packages.map { item ->
            val app = byPkg[item.pkg]
            val label = app?.label ?: item.pkg
            val (status, dId, dEn) = when {
                app == null -> Triple(FreezeDiffStatus.SKIP_NOT_INSTALLED, "Belum terpasang di HP ini", "Not installed on this device")
                app.isCoreProtected || item.pkg in protectedPackages -> Triple(FreezeDiffStatus.SKIP_PROTECTED, "Aplikasi inti dilindungi", "Core app protected")
                item.mode == "suspend" && app.isSuspended -> Triple(FreezeDiffStatus.SAME, "Sudah ditangguhkan", "Already suspended")
                item.mode == "disable-user" && !app.isEnabled -> Triple(FreezeDiffStatus.SAME, "Sudah dibekukan", "Already frozen")
                item.mode == "suspend" -> Triple(FreezeDiffStatus.CHANGED, "Tangguhkan aplikasi", "Suspend app")
                app.isSystem -> Triple(FreezeDiffStatus.CHANGED, "Bekukan aplikasi sistem", "Freeze system app")
                else -> Triple(FreezeDiffStatus.CHANGED, "Bekukan aplikasi", "Freeze app")
            }
            FreezeRestoreDiffItem(item.pkg, label, item.mode, dId, dEn, status)
        }
    }

    fun buildApkExportFileName(app: CoreAppInfo, isDuplicateLabel: Boolean): String {
        val safeName = app.label.replace(Regex("[^a-zA-Z0-9._-]"), "_").trim('_').ifEmpty { app.packageName }
        val safeVer = app.versionName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifEmpty { "0" }
        val ext = if (app.isSplit && app.splitSourceDirs.isNotEmpty()) "apks" else "apk"
        val dupPart = if (isDuplicateLabel) "_${app.packageName}" else ""
        return "${safeName}${dupPart}_v${safeVer}.$ext"
    }

    fun buildSafeComponentTarget(pkg: String, rawClassName: String): String? {
        if (!ShellEscape.isSafePackageName(pkg)) return null
        val cls = rawClassName.trim()
        if (!ShellEscape.isSafeComponentClass(cls)) return null
        val fullCls = if (cls.startsWith(".")) pkg + cls else cls
        if (!ShellEscape.isSafeComponentClass(fullCls)) return null
        return "$pkg/$fullCls"
    }

    fun isProtected(context: Context, pkg: String): Boolean {
        val dyn = LynxAppCatalog.getDynamicCorePackages(context, force = false)
        return CorePackageGuard.isCoreProtected(pkg, context.packageName, dyn)
    }

    private fun runRootOut(cmd: String): Pair<Boolean, List<String>> = runCatching {
        val res = Shell.cmd(cmd).exec()
        res.isSuccess to res.out
    }.getOrDefault(false to emptyList())

    // ── 1. Default Apps & Extensions ─────────────────────────────────────────

    private data class RoleSpec(
        val id: String,
        val roleName: String?,
        val labelId: String,
        val labelEn: String,
        val probeIntent: Intent
    )

    private fun roleSpecs(): List<RoleSpec> = listOf(
        RoleSpec(
            "browser",
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) RoleManager.ROLE_BROWSER else null,
            "Browser", "Browser",
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        ),
        RoleSpec(
            "dialer",
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) RoleManager.ROLE_DIALER else null,
            "Telepon", "Phone",
            Intent(Intent.ACTION_DIAL)
        ),
        RoleSpec(
            "sms",
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) RoleManager.ROLE_SMS else null,
            "SMS", "SMS",
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:000"))
        ),
        RoleSpec(
            "home",
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) RoleManager.ROLE_HOME else null,
            "Beranda (Launcher)", "Home (Launcher)",
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        ),
        RoleSpec(
            "pdf", null, "Pembaca PDF", "PDF viewer",
            Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://example/file.pdf"), "application/pdf")
        ),
        RoleSpec(
            "music", null, "Pemutar musik", "Music player",
            Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://example/song.mp3"), "audio/*")
        ),
        RoleSpec(
            "video", null, "Pemutar video", "Video player",
            Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://example/clip.mp4"), "video/*")
        ),
        RoleSpec(
            "gallery", null, "Galeri", "Gallery",
            Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://example/photo.jpg"), "image/*")
        )
    )

    private fun queryCandidates(pm: PackageManager, intent: Intent): List<String> {
        val list: List<ResolveInfo> = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            }
        }.getOrDefault(emptyList())
        return list.mapNotNull { it.activityInfo?.packageName }
            .filter { it.isNotBlank() && it != "android" && it != "com.android.intentresolver" }
            .distinct()
    }

    private fun resolveCurrentHandler(pm: PackageManager, intent: Intent): String? {
        val res = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrNull()
        val pkg = res?.activityInfo?.packageName
        return pkg?.takeIf { it.isNotBlank() && it != "android" && it != "com.android.intentresolver" }
    }

    private fun readRoleHolder(roleName: String): String? {
        if (!roleName.matches(Regex("^[a-zA-Z0-9_.]+$"))) return null
        val (ok, lines) = runRootOut("cmd role get-role-holders --user 0 ${ShellEscape.quote(roleName)} 2>/dev/null")
        if (!ok) return null
        val token = lines.joinToString(" ").trim().split(Regex("\\s+")).firstOrNull()
        return token?.takeIf { ShellEscape.isSafePackageName(it) }
    }

    suspend fun loadDefaultRoles(context: Context, forceCatalogRefresh: Boolean = false): List<SystemRoleEntry> {
        val appCtx = context.applicationContext
        LynxAppCatalog.getApps(appCtx, forceRefresh = forceCatalogRefresh)
        return withContext(Dispatchers.IO) {
            val pm = appCtx.packageManager
            val rm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appCtx.getSystemService(Context.ROLE_SERVICE) as? RoleManager
            } else null

            roleSpecs().map { spec ->
                val cands = queryCandidates(pm, spec.probeIntent).sortedBy { LynxAppCatalog.getLabel(appCtx, it).lowercase(Locale.ROOT) }
                val roleHolder = if (spec.roleName != null && rm?.isRoleAvailable(spec.roleName) != false) {
                    readRoleHolder(spec.roleName)
                } else null
                val current = roleHolder ?: resolveCurrentHandler(pm, spec.probeIntent)
                SystemRoleEntry(
                    id = spec.id,
                    roleName = spec.roleName,
                    labelId = spec.labelId,
                    labelEn = spec.labelEn,
                    currentPackage = current,
                    candidatePackages = if (current != null && current !in cands) listOf(current) + cands else cands,
                    isSupported = cands.isNotEmpty() || current != null
                )
            }
        }
    }

    suspend fun loadExtensionHandlers(context: Context): List<ExtensionHandlerEntry> {
        val appCtx = context.applicationContext
        return withContext(Dispatchers.IO) {
            val pm = appCtx.packageManager
            data class ExtSpec(val id: String, val ext: String, val mime: String, val intent: Intent, val sampleScheme: String?, val sampleMime: String?, val web: Boolean = false)
            val specs = listOf(
                ExtSpec("pdf", ".pdf", "application/pdf", Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://example/file.pdf"), "application/pdf"), "content", "application/pdf"),
                ExtSpec("zip", ".zip / .rar", "application/zip", Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://example/file.zip"), "application/zip"), "content", "application/zip"),
                ExtSpec("video", ".mp4 / .mkv", "video/*", Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://example/clip.mp4"), "video/*"), "content", "video/*"),
                ExtSpec("audio", ".mp3 / .flac", "audio/*", Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://example/song.mp3"), "audio/*"), "content", "audio/*"),
                ExtSpec("image", ".jpg / .png", "image/*", Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://example/photo.jpg"), "image/*"), "content", "image/*"),
                ExtSpec("apk", ".apk", "vnd.android.package", Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://example/app.apk"), "application/vnd.android.package-archive"), "content", "application/vnd.android.package-archive"),
                ExtSpec("http", "http / https", "text/html (App Links)", Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE), "https", null, web = true),
                ExtSpec("mail", "mailto:", "URI email", Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:user@example.com")), "mailto", null)
            )
            specs.map { sp ->
                val cands = queryCandidates(pm, sp.intent).sortedBy { LynxAppCatalog.getLabel(appCtx, it).lowercase(Locale.ROOT) }
                val cur = resolveCurrentHandler(pm, sp.intent)
                ExtensionHandlerEntry(
                    id = sp.id,
                    displayExt = sp.ext,
                    mimeOrScheme = sp.mime,
                    intentAction = Intent.ACTION_VIEW,
                    sampleScheme = sp.sampleScheme,
                    sampleMime = sp.sampleMime,
                    currentPackage = cur,
                    candidatePackages = if (cur != null && cur !in cands) listOf(cur) + cands else cands,
                    isWebAppLink = sp.web
                )
            }
        }
    }

    suspend fun setDefaultRole(role: SystemRoleEntry, targetPkg: String): FreezeActionResult =
        withContext(Dispatchers.IO) {
            if (!ShellEscape.isSafePackageName(targetPkg)) {
                return@withContext FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }
            val rn = role.roleName
            if (rn != null && rn.matches(Regex("^[a-zA-Z0-9_.]+$"))) {
                val (ok, _) = runRootOut("cmd role add-role-holder --user 0 ${ShellEscape.quote(rn)} ${ShellEscape.quote(targetPkg)} 1 2>/dev/null")
                if (ok) {
                    return@withContext FreezeActionResult(true, "Peran sistem diperbarui.", "System role updated.")
                }
            }
            FreezeActionResult(
                false,
                "Buka pengaturan aplikasi default sistem untuk mengubah kategori ini.",
                "Open Android default app settings to change this category."
            )
        }

    suspend fun setBrowserOrAppLinkHandler(pkg: String, enable: Boolean): FreezeActionResult =
        withContext(Dispatchers.IO) {
            if (!ShellEscape.isSafePackageName(pkg)) {
                return@withContext FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }
            val flag = if (enable) "true" else "false"
            val (ok, _) = runRootOut("pm set-app-links-allowed --user 0 --package ${ShellEscape.quote(pkg)} $flag 2>/dev/null")
            if (ok) FreezeActionResult(true, "Pengaturan tautan diperbarui.", "Link handling updated.")
            else FreezeActionResult(false, "Perangkat menolak perubahan otomatis. Atur lewat Open by default.", "Device rejected automatic change. Adjust in Open by default.")
        }

    fun openSystemDefaultSettings(context: Context, pkg: String? = null) {
        val intent = if (!pkg.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.parse("package:$pkg"))
        } else {
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    // ── 2. Startup Apps (Boot receivers grouped per unique className + RUN_ANY_IN_BACKGROUND) ─

    /**
     * Pure helper: merges multiple broadcast actions registered on the SAME receiver className
     * into 1 switchable component, separating post-update-only receivers from boot receivers.
     */
    fun groupStartupReceivers(raw: List<BootReceiverEntry>): List<BootReceiverEntry> {
        if (raw.isEmpty()) return emptyList()
        val byClass = linkedMapOf<String, MutableList<BootReceiverEntry>>()
        raw.forEach { entry -> byClass.getOrPut(entry.className) { mutableListOf() }.add(entry) }
        return byClass.entries.map { (cls, list) ->
            val mergedActions = list.flatMap { it.actions.ifEmpty { listOf(it.action) } }
                .filter { it.isNotBlank() }
                .distinct()
                .sortedWith(compareBy<String> { it == "MY_PACKAGE_REPLACED" }.thenBy { it })
            val isBoot = mergedActions.any { it != "MY_PACKAGE_REPLACED" }
            val primary = mergedActions.firstOrNull().orEmpty()
            BootReceiverEntry(
                className = cls,
                action = primary,
                isEnabled = list.any { it.isEnabled },
                actions = mergedActions,
                isDefaultEnabled = list.all { it.isDefaultEnabled },
                group = if (isBoot) BootTriggerGroup.BOOT else BootTriggerGroup.POST_UPDATE
            )
        }.sortedWith(compareBy<BootReceiverEntry> { it.group != BootTriggerGroup.BOOT }.thenBy { it.className.lowercase(Locale.ROOT) })
    }

    /**
     * Pure filter & sort helper for Startup apps.
     * - `filter`: "all", "early" (LOCKED_BOOT_COMPLETED), "user", "sys", "lim", "act"
     * - `sortMode`: "name" (default), "active" (most active boot triggers), "early" (LOCKED_BOOT_COMPLETED first),
     *   or "limited" (most disabled rules first)
     * - `includeSystem`: when false, hides system apps (unless `filter == "sys"`).
     * - `includeCore`: when false, hides core-protected apps.
     * - `includePostUpdateOnly`: when false, hides apps that only declare `MY_PACKAGE_REPLACED`.
     */
    fun filterAndSortStartupApps(
        entries: List<StartupAppEntry>,
        query: String,
        filter: String,
        sortMode: String,
        includeSystem: Boolean = true,
        includeCore: Boolean = true,
        includePostUpdateOnly: Boolean = true
    ): List<StartupAppEntry> {
        val q = query.trim().lowercase(Locale.ROOT)
        val filtered = entries.filter { entry ->
            if (!includeSystem && filter != "sys" && entry.core.isSystem) return@filter false
            if (!includeCore && entry.core.isCoreProtected) return@filter false
            if (!includePostUpdateOnly && entry.bootReceivers.isEmpty()) return@filter false
            val matchQ = q.isEmpty() ||
                entry.core.label.lowercase(Locale.ROOT).contains(q) ||
                entry.core.packageName.lowercase(Locale.ROOT).contains(q)
            val matchF = when (filter) {
                "early" -> entry.hasEarlyBoot
                "user" -> !entry.core.isSystem
                "sys" -> entry.core.isSystem
                "lim" -> entry.isPartiallyRestricted
                "act" -> !entry.isPartiallyRestricted && !entry.core.isCoreProtected
                else -> true
            }
            matchQ && matchF
        }
        return when (sortMode) {
            "active" -> filtered.sortedWith(
                compareByDescending<StartupAppEntry> { it.enabledBootCount }
                    .thenByDescending { it.hasEnabledEarlyBoot }
                    .thenByDescending { it.enabledReceiverCount }
                    .thenBy { it.core.isSystem }
                    .thenBy { it.core.label.lowercase(Locale.ROOT) }
            )
            "early" -> filtered.sortedWith(
                compareByDescending<StartupAppEntry> { it.hasEnabledEarlyBoot }
                    .thenByDescending { it.hasEarlyBoot }
                    .thenByDescending { it.enabledBootCount }
                    .thenBy { it.core.isSystem }
                    .thenBy { it.core.label.lowercase(Locale.ROOT) }
            )
            "limited" -> filtered.sortedWith(
                compareByDescending<StartupAppEntry> { it.disabledReceiverCount + if (it.isBackgroundRestricted) 1 else 0 }
                    .thenBy { it.core.isSystem }
                    .thenBy { it.core.label.lowercase(Locale.ROOT) }
            )
            else -> filtered.sortedWith(
                compareBy<StartupAppEntry> { it.core.isSystem }
                    .thenBy { it.core.label.lowercase(Locale.ROOT) }
            )
        }
    }

    fun humanizeTriggerAction(action: String, en: Boolean): String = when (action) {
        "BOOT_COMPLETED" -> if (en) "On boot" else "Saat menyala"
        "LOCKED_BOOT_COMPLETED" -> if (en) "Early boot" else "Boot awal"
        "QUICKBOOT_POWERON" -> if (en) "Quick-boot alias" else "Cadangan boot cepat"
        "MY_PACKAGE_REPLACED" -> if (en) "After update" else "Setelah diperbarui"
        else -> action.replace('_', ' ').lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
    }

    fun humanizeReceiverLabel(className: String, en: Boolean): String {
        val simple = className.substringAfterLast('.').ifBlank { className }
        val low = simple.lowercase(Locale.ROOT)
        return when {
            low.contains("reschedulereceiver") || className.contains("androidx.work", ignoreCase = true) ->
                if (en) "Background job scheduler" else "Penjadwal tugas latar"
            low.contains("alarm") ->
                if (en) "Alarm initializer" else "Inisialisasi alarm"
            low.contains("download") ->
                if (en) "Download trigger" else "Pemicu unduhan"
            low.contains("account") ->
                if (en) "Account trigger" else "Pemicu akun"
            low.contains("location") || low.contains("geofence") ->
                if (en) "Location trigger" else "Pemicu lokasi"
            low.contains("promo") ->
                if (en) "Promo notification" else "Notifikasi promo"
            low.contains("job") && low.contains("receiver") ->
                if (en) "Scheduled job receiver" else "Penerima tugas terjadwal"
            low.contains("widget") || low.contains("appwidget") ->
                if (en) "Widget updater" else "Pembaruan widget"
            low.contains("notification") || low.contains("notif") || low.contains("push") || low.contains("fbns") ->
                if (en) "Notification receiver" else "Penerima notifikasi"
            low.contains("sync") ->
                if (en) "Sync trigger" else "Pemicu sinkronisasi"
            low.contains("package") && low.contains("replace") ->
                if (en) "Post-update trigger" else "Pemicu setelah diperbarui"
            low.contains("update") && low.contains("receiver") ->
                if (en) "Post-update scheduler" else "Penjadwal setelah diperbarui"
            low == "bootservice" || low.contains("autobootservice") ->
                if (en) "Boot service" else "Layanan saat menyala"
            low.contains("boot") && (low == "bootreceiver" || low == "bootcompletedreceiver" || low == "onbootreceiver" || low == "autoboot") ->
                if (en) "Boot trigger" else "Pemicu saat menyala"
            else -> simple
        }
    }

    suspend fun loadStartupApps(
        context: Context,
        forceRefresh: Boolean = false,
        onProgress: ((done: Int, total: Int) -> Unit)? = null
    ): List<StartupAppEntry> {
        val appCtx = context.applicationContext
        val catalog = LynxAppCatalog.getApps(appCtx, forceRefresh = forceRefresh, onProgress = onProgress)
        val byPkg = catalog.associateBy { it.packageName }

        return withContext(Dispatchers.IO) {
            val pm = appCtx.packageManager
            val rawMap = linkedMapOf<String, MutableList<BootReceiverEntry>>()

            BOOT_ACTIONS.forEach { action ->
                val shortAction = action.substringAfterLast('.')
                val intent = Intent(action)
                val resolved = runCatching {
                    val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_DIRECT_BOOT_AWARE or PackageManager.MATCH_DIRECT_BOOT_UNAWARE
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.queryBroadcastReceivers(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.queryBroadcastReceivers(intent, flags)
                    }
                }.getOrDefault(emptyList())

                resolved.forEach { ri ->
                    val ai = ri.activityInfo ?: return@forEach
                    val pkg = ai.packageName ?: return@forEach
                    val cls = ai.name ?: return@forEach
                    if (!byPkg.containsKey(pkg)) return@forEach

                    val enabledState = runCatching {
                        pm.getComponentEnabledSetting(ComponentName(pkg, cls))
                    }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                    val isEnabled = when (enabledState) {
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                        else -> ai.enabled
                    }
                    val displayCls = if (cls.startsWith("$pkg.")) cls.removePrefix(pkg) else cls
                    val list = rawMap.getOrPut(pkg) { mutableListOf() }
                    list.add(
                        BootReceiverEntry(
                            className = displayCls,
                            action = shortAction,
                            isEnabled = isEnabled,
                            actions = listOf(shortAction),
                            isDefaultEnabled = ai.enabled
                        )
                    )
                }
            }

            // Single batched App Ops lookup for RUN_ANY_IN_BACKGROUND restricted packages
            val bgRestrictedSet = queryOpsWithMode("RUN_ANY_IN_BACKGROUND", setOf("ignore", "deny"))

            rawMap.entries.mapNotNull { (pkg, rawList) ->
                val core = byPkg[pkg] ?: return@mapNotNull null
                val grouped = groupStartupReceivers(rawList)
                if (grouped.isEmpty()) return@mapNotNull null
                StartupAppEntry(
                    core = core,
                    isBackgroundRestricted = pkg in bgRestrictedSet,
                    receivers = grouped
                )
            }.sortedWith(compareBy<StartupAppEntry> { it.core.isSystem }.thenBy { it.core.label.lowercase(Locale.ROOT) })
        }
    }

    suspend fun setReceiverEnabled(
        context: Context,
        pkg: String,
        className: String,
        enabled: Boolean,
        isDefaultEnabled: Boolean = true
    ): FreezeActionResult = withContext(Dispatchers.IO) {
        if (isProtected(context, pkg)) {
            return@withContext FreezeActionResult(false, "Komponen inti dilindungi.", "Core component is protected.")
        }
        val target = buildSafeComponentTarget(pkg, className)
            ?: return@withContext FreezeActionResult(false, "Nama komponen tidak valid.", "Invalid component name.")
        startupMutex.withLock {
            // Avoid force-enabling a receiver that the app developer ships disabled by default.
            val verb = when {
                !enabled -> "disable"
                !isDefaultEnabled -> "default-state"
                else -> "enable"
            }
            val (ok, _) = runRootOut("pm $verb --user 0 ${ShellEscape.quote(target)} 2>/dev/null")
            if (ok) {
                FreezeActionResult(
                    true,
                    if (enabled) "Pemicu diaktifkan." else "Pemicu dimatikan.",
                    if (enabled) "Receiver enabled." else "Receiver disabled."
                )
            } else {
                FreezeActionResult(false, "Gagal mengubah status pemicu.", "Failed to update receiver state.")
            }
        }
    }

    // ── 2b. Startup Rules Backup & Restore (`/sdcard/Lynx/apps/`) ───────────

    fun buildStartupBackupJson(entries: List<StartupAppEntry>): String {
        val root = JSONObject()
        root.put("format", StartupBackupPayload.FORMAT_V1)
        root.put("createdAtMs", System.currentTimeMillis())
        root.put("androidRelease", Build.VERSION.RELEASE.orEmpty())
        root.put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
        root.put("appVersion", BuildConfig.VERSION_NAME)
        val arr = JSONArray()
        entries.filter { it.isPartiallyRestricted && ShellEscape.isSafePackageName(it.core.packageName) }
            .sortedBy { it.core.packageName }
            .forEach { e ->
                val disabled = e.receivers.filter { !it.isEnabled && ShellEscape.isSafeComponentClass(it.className) }.map { it.className }
                if (e.isBackgroundRestricted || disabled.isNotEmpty()) {
                    val obj = JSONObject()
                        .put("pkg", e.core.packageName)
                        .put("bgRestricted", e.isBackgroundRestricted)
                    val rArr = JSONArray()
                    disabled.forEach { rArr.put(it) }
                    obj.put("disabledReceivers", rArr)
                    arr.put(obj)
                }
            }
        root.put("items", arr)
        return root.toString(2)
    }

    fun parseStartupBackupJson(raw: String): Result<StartupBackupPayload> = runCatching {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= LynxStoragePaths.MAX_IMPORT_BYTES) { "Empty or oversized backup" }
        val obj = JSONObject(trimmed)
        require(obj.optString("format") == StartupBackupPayload.FORMAT_V1) { "Unsupported format" }
        val arr = obj.optJSONArray("items") ?: JSONArray()
        val items = mutableListOf<StartupBackupItem>()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val pkg = row.optString("pkg").trim()
            if (!ShellEscape.isSafePackageName(pkg)) continue
            val bg = row.optBoolean("bgRestricted", false)
            val rArr = row.optJSONArray("disabledReceivers") ?: JSONArray()
            val dis = mutableListOf<String>()
            for (j in 0 until rArr.length()) {
                val cls = rArr.optString(j).trim()
                if (ShellEscape.isSafeComponentClass(cls)) dis.add(cls)
            }
            if (bg || dis.isNotEmpty()) {
                items.add(StartupBackupItem(pkg, bg, dis.distinct()))
            }
        }
        StartupBackupPayload(
            format = StartupBackupPayload.FORMAT_V1,
            items = items.distinctBy { it.pkg },
            createdAtMs = obj.optLong("createdAtMs", 0L),
            androidRelease = obj.optString("androidRelease", "").trim(),
            deviceModel = obj.optString("deviceModel", "").trim(),
            appVersion = obj.optString("appVersion", "").trim()
        )
    }

    fun buildStartupRestoreDiff(
        payload: StartupBackupPayload,
        currentEntries: List<StartupAppEntry>,
        installedPackages: Set<String>,
        appLabels: Map<String, String>
    ): List<StartupRestoreDiffItem> {
        val curByPkg = currentEntries.associateBy { it.core.packageName }
        return payload.items.map { item ->
            val label = appLabels[item.pkg] ?: item.pkg
            val cur = curByPkg[item.pkg]
            val curDis = cur?.receivers?.filter { !it.isEnabled }?.map { it.className }?.toSet().orEmpty()
            val wantDis = item.disabledReceivers.toSet()
            val (status, dId, dEn) = when {
                item.pkg !in installedPackages -> Triple(
                    StartupDiffStatus.SKIP_NOT_INSTALLED,
                    "Aplikasi belum terpasang",
                    "App not installed"
                )
                cur != null && cur.isBackgroundRestricted == item.bgRestricted && wantDis.all { it in curDis } -> Triple(
                    StartupDiffStatus.SAME,
                    "Sudah sesuai dengan cadangan",
                    "Already matches backup"
                )
                else -> {
                    val partsId = buildList {
                        if (item.disabledReceivers.isNotEmpty()) add("${item.disabledReceivers.size} pemicu mati")
                        if (item.bgRestricted) add("latar dibatasi")
                    }.joinToString(" · ")
                    val partsEn = buildList {
                        if (item.disabledReceivers.isNotEmpty()) add("${item.disabledReceivers.size} triggers off")
                        if (item.bgRestricted) add("bg restricted")
                    }.joinToString(" · ")
                    Triple(StartupDiffStatus.CHANGED, partsId.ifBlank { "Perbarui aturan" }, partsEn.ifBlank { "Update rules" })
                }
            }
            StartupRestoreDiffItem(item.pkg, label, item.bgRestricted, item.disabledReceivers, dId, dEn, status)
        }
    }

    suspend fun exportStartupBackup(context: Context, entries: List<StartupAppEntry>): FreezeActionResult =
        withContext(Dispatchers.IO) {
            val json = buildStartupBackupJson(entries)
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "lynx_startup_$stamp.json"
            val saved = LynxStoragePaths.writeStream(context, LynxStoragePaths.SUB_APPS, fileName, "application/json") {
                it.write(json.toByteArray(Charsets.UTF_8))
            }
            if (saved.ok) {
                FreezeActionResult(true, "Tersimpan di ${saved.displayPath}", "Saved to ${saved.displayPath}")
            } else {
                FreezeActionResult(false, "Gagal menyimpan cadangan startup.", "Failed to save startup backup.")
            }
        }

    suspend fun listStartupBackups(): List<StartupBackupFileSummary> = withContext(Dispatchers.IO) {
        LynxStoragePaths.listFiles(LynxStoragePaths.SUB_APPS, prefix = "lynx_startup_", suffix = ".json")
            .take(20)
            .map { e ->
                val p = LynxStoragePaths.readTextBounded(e.absolutePath)?.let { parseStartupBackupJson(it).getOrNull() }
                StartupBackupFileSummary(e.name, e.absolutePath, e.sizeBytes, e.lastModifiedMs, p?.items?.size, p?.androidRelease.orEmpty())
            }
    }

    suspend fun readStartupBackupFile(summary: StartupBackupFileSummary): StartupBackupPayload? =
        withContext(Dispatchers.IO) {
            LynxStoragePaths.readTextBounded(summary.absolutePath)?.let { parseStartupBackupJson(it).getOrNull() }
        }

    suspend fun deleteStartupBackupFile(fileName: String): Boolean = withContext(Dispatchers.IO) {
        LynxStoragePaths.deleteFile(LynxStoragePaths.SUB_APPS, fileName)
    }

    fun shareStartupBackupFile(context: Context, summary: StartupBackupFileSummary, en: Boolean): Boolean =
        LynxStoragePaths.shareStoredFile(
            context = context,
            entry = LynxStoragePaths.StoredFileEntry(summary.name, summary.absolutePath, summary.sizeBytes, summary.lastModifiedMs),
            mimeType = "application/json",
            chooserTitle = if (en) "Share startup backup" else "Bagikan cadangan startup"
        )

    suspend fun applySelectedStartupRestore(
        context: Context,
        items: List<StartupRestoreDiffItem>,
        onProgress: (done: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): Triple<Int, Int, Int> = withContext(Dispatchers.IO) {
        var applied = 0
        var failed = 0
        var skipped = 0
        val total = items.size
        items.forEachIndexed { idx, item ->
            onProgress(idx, total, item.label)
            if (item.status == StartupDiffStatus.SKIP_NOT_INSTALLED || isProtected(context, item.pkg)) {
                skipped++
                return@forEachIndexed
            }
            var okAll = true
            item.disabledReceivers.forEach { cls ->
                val r = setReceiverEnabled(context, item.pkg, cls, false)
                if (!r.ok) okAll = false
            }
            if (item.bgRestricted) {
                val r = setAppOpMode(context, item.pkg, AppOpKey.BG_RUN, AppOpMode.IGNORE)
                if (!r.ok) okAll = false
            }
            if (okAll) applied++ else failed++
        }
        onProgress(total, total, "")
        Triple(applied, failed, skipped)
    }

    // ── 3. Advanced Permissions (App Ops — Android 12–15 UID-mode aware) ─────

    private fun queryOpsWithMode(opName: String, targetModes: Set<String>): Set<String> {
        if (!opName.matches(Regex("^[A-Z0-9_]+$"))) return emptySet()
        val (ok, lines) = runRootOut("cmd appops query-op --user 0 ${ShellEscape.quote(opName)} ${targetModes.joinToString(" ")} 2>/dev/null")
        if (!ok) return emptySet()
        return lines.mapNotNull { line ->
            val pkg = line.trim().substringBefore(' ').substringBefore(':')
            pkg.takeIf { ShellEscape.isSafePackageName(it) }
        }.toSet()
    }

    /**
     * Pure parser for `cmd appops get --user 0 <pkg>`:
     * - Parses `Uid mode: OP: mode` properly (never drops it or lets history `allow; time=` override!)
     * - Keeps `default` honest as [AppOpMode.DEFAULT]
     * - Extracts concise last-used / last-rejected summary into `history`
     */
    fun parseAppOpsGetOutput(lines: List<String>): Pair<Map<AppOpKey, AppOpMode>, Map<AppOpKey, String>> {
        val uidModes = HashMap<String, AppOpMode>()
        val pkgModes = HashMap<String, AppOpMode>()
        val rawHist = HashMap<String, String>()
        var inUidHeader = false

        lines.forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            val body = if (line.startsWith("Uid mode:", ignoreCase = true)) {
                inUidHeader = true
                line.substringAfter(':').trim()
            } else {
                // Indented continuation or subsequent bare OP: mode lines right after `Uid mode:`
                if (inUidHeader && !line.contains(';')) {
                    line
                } else {
                    inUidHeader = false
                    line
                }
            }
            val op = body.substringBefore(':').trim()
            if (!op.matches(Regex("^[A-Z0-9_]+$"))) return@forEach
            val rhs = body.substringAfter(':', "").trim()
            val modeToken = rhs.substringBefore(';').substringBefore(',').trim()
            if (modeToken.isEmpty()) return@forEach
            val mode = AppOpMode.fromRaw(modeToken)
            if (inUidHeader) {
                uidModes[op] = mode
            } else {
                // Only record package mode if not already seen; keep history timestamp separately.
                if (op !in pkgModes || mode != AppOpMode.DEFAULT) {
                    pkgModes[op] = mode
                }
                val used = Regex("time=\\+?([^;]+?)(?:\\s+ago)?(?:;|$)").find(rhs)?.groupValues?.getOrNull(1)?.trim()
                val rej = Regex("rejectTime=\\+?([^;]+?)(?:\\s+ago)?(?:;|$)").find(rhs)?.groupValues?.getOrNull(1)?.trim()
                val compact = buildList {
                    if (!used.isNullOrBlank()) add("used: $used")
                    if (!rej.isNullOrBlank()) add("rejected: $rej")
                }.joinToString(" · ")
                if (compact.isNotEmpty() && op !in rawHist) {
                    rawHist[op] = compact
                }
            }
        }

        val opsOut = LinkedHashMap<AppOpKey, AppOpMode>()
        val histOut = LinkedHashMap<AppOpKey, String>()
        AppOpKey.entries.forEach { key ->
            val resolved = if (key.useUidScope) {
                uidModes[key.opName] ?: key.extraOps.firstNotNullOfOrNull { uidModes[it] }
                    ?: pkgModes[key.opName] ?: key.extraOps.firstNotNullOfOrNull { pkgModes[it] }
                    ?: AppOpMode.DEFAULT
            } else {
                pkgModes[key.opName] ?: uidModes[key.opName] ?: AppOpMode.DEFAULT
            }
            opsOut[key] = resolved
            val h = rawHist[key.opName] ?: key.extraOps.firstNotNullOfOrNull { rawHist[it] }
            if (!h.isNullOrBlank()) histOut[key] = h
        }
        return opsOut to histOut
    }

    /**
     * Pure parser for filtered `dumpsys appops` summary (`Uid <uid>:`, `Package <pkg>:`, `<OP>: mode=<m>`).
     * Returns `(uidModesByUid, pkgModesByPkg)`.
     */
    fun parseDumpsysAppOpsSummary(
        lines: List<String>
    ): Pair<Map<Int, Map<String, AppOpMode>>, Map<String, Map<String, AppOpMode>>> {
        val uidModes = HashMap<Int, MutableMap<String, AppOpMode>>()
        val pkgModes = HashMap<String, MutableMap<String, AppOpMode>>()
        var curUid = -1
        var curPkg: String? = null
        val uidRe = Regex("^\\s*Uid\\s+(u0a\\d+|\\d+):")
        val pkgRe = Regex("^\\s*Package\\s+([a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+):")
        val opRe = Regex("^\\s*([A-Z0-9_]+):\\s+mode=([a-zA-Z_]+)")

        lines.forEach { line ->
            val um = uidRe.find(line)
            if (um != null) {
                val tok = um.groupValues[1]
                curUid = if (tok.startsWith("u0a")) 10_000 + (tok.removePrefix("u0a").toIntOrNull() ?: -10_000) else (tok.toIntOrNull() ?: -1)
                curPkg = null
                return@forEach
            }
            val pm = pkgRe.find(line)
            if (pm != null) {
                val p = pm.groupValues[1]
                curPkg = if (ShellEscape.isSafePackageName(p)) p else null
                return@forEach
            }
            val om = opRe.find(line)
            if (om != null) {
                val op = om.groupValues[1]
                val mode = AppOpMode.fromRaw(om.groupValues[2])
                if (curPkg != null) {
                    pkgModes.getOrPut(curPkg!!) { HashMap() }[op] = mode
                } else if (curUid >= 0) {
                    uidModes.getOrPut(curUid) { HashMap() }[op] = mode
                }
            }
        }
        return uidModes to pkgModes
    }

    /**
     * Pure filter & sort helper for `Izin lanjutan`.
     * Fixes old bug where `loc`/`cam` matched all apps defaulting to ALLOW.
     */
    fun filterAndSortAppOps(
        entries: List<AppOpsEntry>,
        query: String,
        filter: String,
        sortMode: String,
        includeSystem: Boolean = false,
        includeCore: Boolean = false
    ): List<AppOpsEntry> {
        val q = query.trim().lowercase(Locale.ROOT)
        val filtered = entries.filter { entry ->
            if (!includeSystem && entry.core.isSystem) return@filter false
            if (!includeCore && entry.core.isCoreProtected) return@filter false
            val matchQ = q.isEmpty() ||
                entry.core.label.lowercase(Locale.ROOT).contains(q) ||
                entry.core.packageName.lowercase(Locale.ROOT).contains(q)
            val matchF = when (filter) {
                "lim" -> entry.deniedCount > 0
                "loc" -> (entry.ops[AppOpKey.LOCATION] ?: AppOpMode.DEFAULT) != AppOpMode.DEFAULT || entry.history.containsKey(AppOpKey.LOCATION)
                "cam" -> (entry.ops[AppOpKey.CAMERA] ?: AppOpMode.DEFAULT) != AppOpMode.DEFAULT ||
                    (entry.ops[AppOpKey.MICROPHONE] ?: AppOpMode.DEFAULT) != AppOpMode.DEFAULT
                "ovl" -> entry.ops[AppOpKey.OVERLAY] == AppOpMode.ALLOW || entry.history.containsKey(AppOpKey.OVERLAY)
                "spc" -> entry.specialAllowCount > 0
                "bg" -> entry.ops[AppOpKey.BG_RUN] == AppOpMode.IGNORE
                else -> true
            }
            matchQ && matchF
        }
        return when (sortMode) {
            "denied" -> filtered.sortedWith(
                compareByDescending<AppOpsEntry> { it.deniedCount }
                    .thenByDescending { it.inUseCount }
                    .thenBy { it.core.isSystem }
                    .thenBy { it.core.label.lowercase(Locale.ROOT) }
            )
            "special" -> filtered.sortedWith(
                compareByDescending<AppOpsEntry> { it.specialAllowCount }
                    .thenBy { it.core.isSystem }
                    .thenBy { it.core.label.lowercase(Locale.ROOT) }
            )
            else -> filtered.sortedWith(
                compareBy<AppOpsEntry> { it.core.isSystem }
                    .thenBy { it.core.label.lowercase(Locale.ROOT) }
            )
        }
    }

    suspend fun loadAppOpsSummary(
        context: Context,
        forceRefresh: Boolean = false,
        onProgress: ((done: Int, total: Int) -> Unit)? = null
    ): List<AppOpsEntry> {
        val appCtx = context.applicationContext
        val catalog = LynxAppCatalog.getApps(appCtx, forceRefresh = forceRefresh, onProgress = onProgress)

        return withContext(Dispatchers.IO) {
            val opNames = AppOpKey.entries.flatMap { it.allOpNames }.distinct().joinToString("|")
            val (_, lines) = runRootOut(
                "dumpsys appops 2>/dev/null | grep -E '^  Uid |^    Package |^      ($opNames): mode='"
            )
            val (uidModes, pkgModes) = parseDumpsysAppOpsSummary(lines)

            catalog.map { core ->
                val uMap = uidModes[core.uid].orEmpty()
                val pMap = pkgModes[core.packageName].orEmpty()
                val ops = LinkedHashMap<AppOpKey, AppOpMode>()
                AppOpKey.entries.forEach { key ->
                    val mode = if (key.useUidScope) {
                        uMap[key.opName] ?: key.extraOps.firstNotNullOfOrNull { uMap[it] }
                            ?: pMap[key.opName] ?: key.extraOps.firstNotNullOfOrNull { pMap[it] }
                            ?: AppOpMode.DEFAULT
                    } else {
                        pMap[key.opName] ?: uMap[key.opName] ?: AppOpMode.DEFAULT
                    }
                    ops[key] = mode
                }
                AppOpsEntry(core = core, ops = ops)
            }
        }
    }

    suspend fun loadAppOpsDetail(context: Context, pkg: String): Pair<Map<AppOpKey, AppOpMode>, Map<AppOpKey, String>>? =
        withContext(Dispatchers.IO) {
            if (!ShellEscape.isSafePackageName(pkg)) return@withContext null
            val (ok, lines) = runRootOut("cmd appops get --user 0 ${ShellEscape.quote(pkg)} 2>/dev/null")
            if (!ok) return@withContext null
            parseAppOpsGetOutput(lines)
        }

    suspend fun setAppOpMode(context: Context, pkg: String, key: AppOpKey, mode: AppOpMode): FreezeActionResult =
        withContext(Dispatchers.IO) {
            if (isProtected(context, pkg)) {
                return@withContext FreezeActionResult(false, "Izin paket inti dilindungi.", "Core package permissions are protected.")
            }
            if (!ShellEscape.isSafePackageName(pkg)) {
                return@withContext FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }
            if (mode == AppOpMode.FOREGROUND && !key.supportsForeground) {
                return@withContext FreezeActionResult(false, "Izin ini tidak mendukung mode Saat aktif.", "This permission does not support In use mode.")
            }
            val cmdMode = mode.cmdValue
            val scopeFlag = if (key.useUidScope) "--uid " else ""
            var anyOk = false
            key.allOpNames.forEach { op ->
                if (op.matches(Regex("^[A-Z0-9_]+$"))) {
                    val (ok, _) = runRootOut("cmd appops set --user 0 $scopeFlag${ShellEscape.quote(pkg)} $op $cmdMode 2>/dev/null")
                    if (ok) anyOk = true
                }
            }
            if (anyOk) {
                FreezeActionResult(true, "Izin diperbarui.", "Permission updated.")
            } else {
                FreezeActionResult(false, "Gagal menerapkan perubahan izin.", "Failed to apply permission change.")
            }
        }

    suspend fun resetAppOps(context: Context, pkg: String): FreezeActionResult =
        withContext(Dispatchers.IO) {
            if (isProtected(context, pkg)) {
                return@withContext FreezeActionResult(false, "Paket inti dilindungi.", "Core package is protected.")
            }
            if (!ShellEscape.isSafePackageName(pkg)) {
                return@withContext FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }
            val (ok, _) = runRootOut("cmd appops reset --user 0 ${ShellEscape.quote(pkg)} 2>/dev/null")
            if (ok) FreezeActionResult(true, "Izin dikembalikan ke bawaan.", "Permissions reset to default.")
            else FreezeActionResult(false, "Gagal mereset izin aplikasi.", "Failed to reset app permissions.")
        }

    // ── 4. Background Activity (Standby Buckets & Doze) ──────────────────────

    /**
     * Pure parser for `am get-standby-bucket --user 0` (Android 12–15 format: `<pkg>: <int>`)
     * and fallback `dumpsys usagestats standby-buckets` lines.
     */
    fun parseStandbyBucketOutput(lines: List<String>): Map<String, StandbyBucket> {
        val out = HashMap<String, StandbyBucket>()
        val re = Regex("^\\s*([a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+)\\s*[:=]\\s*(\\d+|exempted|active|working_set|frequent|rare|restricted|never)\\s*$", RegexOption.IGNORE_CASE)
        lines.forEach { line ->
            val m = re.find(line) ?: return@forEach
            val pkg = m.groupValues[1]
            if (ShellEscape.isSafePackageName(pkg)) {
                out[pkg] = StandbyBucket.fromRaw(m.groupValues[2])
            }
        }
        return out
    }

    /**
     * Pure parser for `dumpsys deviceidle whitelist` distinguishing `system`, `user`,
     * and `system-excidle`. Priority: SYSTEM > USER > SYSTEM_EXCIDLE > NONE.
     */
    fun parseDeviceIdleWhitelist(lines: List<String>): Map<String, DozeWhitelistKind> {
        val out = HashMap<String, DozeWhitelistKind>()
        fun rank(k: DozeWhitelistKind): Int = when (k) {
            DozeWhitelistKind.SYSTEM -> 3
            DozeWhitelistKind.USER -> 2
            DozeWhitelistKind.SYSTEM_EXCIDLE -> 1
            DozeWhitelistKind.NONE -> 0
        }
        lines.forEach { line ->
            val parts = line.trim().split(',')
            if (parts.size < 2) return@forEach
            val kind = when (parts[0].trim().lowercase(Locale.ROOT)) {
                "system" -> DozeWhitelistKind.SYSTEM
                "user" -> DozeWhitelistKind.USER
                "system-excidle" -> DozeWhitelistKind.SYSTEM_EXCIDLE
                else -> return@forEach
            }
            val pkg = parts[1].trim()
            if (!ShellEscape.isSafePackageName(pkg)) return@forEach
            val prev = out[pkg] ?: DozeWhitelistKind.NONE
            if (rank(kind) > rank(prev)) out[pkg] = kind
        }
        return out
    }

    /**
     * Pure filter & sort helper for Background activity apps.
     * - `filter`: "all", "exempt", "restricted", "rare", "never"
     * - `sortMode`: "name", "saving" (Restricted/Rare first), "free" (Exempt/Active first), "exempt"
     */
    fun filterAndSortBackgroundApps(
        entries: List<BackgroundAppEntry>,
        query: String,
        filter: String,
        sortMode: String,
        includeSystem: Boolean = false,
        includeCore: Boolean = false
    ): List<BackgroundAppEntry> {
        val q = query.trim().lowercase(Locale.ROOT)
        val filtered = entries.filter { entry ->
            if (!includeSystem && entry.core.isSystem) return@filter false
            if (!includeCore && entry.core.isCoreProtected) return@filter false
            val matchQ = q.isEmpty() ||
                entry.core.label.lowercase(Locale.ROOT).contains(q) ||
                entry.core.packageName.lowercase(Locale.ROOT).contains(q)
            val matchF = when (filter) {
                "exempt" -> entry.isDozeExempt || entry.whitelistKind == DozeWhitelistKind.SYSTEM_EXCIDLE
                "restricted" -> entry.bucket == StandbyBucket.RESTRICTED
                "rare" -> entry.bucket == StandbyBucket.RARE
                "never" -> entry.bucket == StandbyBucket.NEVER
                else -> true
            }
            matchQ && matchF
        }
        return when (sortMode) {
            "saving" -> filtered.sortedWith(
                compareByDescending<BackgroundAppEntry> { it.bucket.sortRank }
                    .thenBy { it.core.isSystem }
                    .thenBy { it.core.label.lowercase(Locale.ROOT) }
            )
            "free" -> filtered.sortedWith(
                compareBy<BackgroundAppEntry> { it.bucket.sortRank }
                    .thenBy { it.core.isSystem }
                    .thenBy { it.core.label.lowercase(Locale.ROOT) }
            )
            "exempt" -> filtered.sortedWith(
                compareByDescending<BackgroundAppEntry> { it.isDozeExempt }
                    .thenByDescending { it.whitelistKind == DozeWhitelistKind.SYSTEM_EXCIDLE }
                    .thenBy { it.core.isSystem }
                    .thenBy { it.core.label.lowercase(Locale.ROOT) }
            )
            else -> filtered.sortedWith(
                compareBy<BackgroundAppEntry> { it.core.isSystem }
                    .thenBy { it.core.label.lowercase(Locale.ROOT) }
            )
        }
    }

    suspend fun loadBackgroundEntries(
        context: Context,
        forceRefresh: Boolean = false,
        onProgress: ((done: Int, total: Int) -> Unit)? = null
    ): List<BackgroundAppEntry> {
        val appCtx = context.applicationContext
        val catalog = LynxAppCatalog.getApps(appCtx, forceRefresh = forceRefresh, onProgress = onProgress)

        return withContext(Dispatchers.IO) {
            val (_, wlLines) = runRootOut("dumpsys deviceidle whitelist 2>/dev/null")
            val wlMap = parseDeviceIdleWhitelist(wlLines)

            // Prefer `am get-standby-bucket --user 0` (Android 12–15 returns all `<pkg>: <code>` in 1 fast call).
            val (_, amLines) = runRootOut("am get-standby-bucket --user 0 2>/dev/null")
            val bucketMap = parseStandbyBucketOutput(amLines).ifEmpty {
                // Fallback for older Android builds where `am get-standby-bucket` without package prints usage.
                val (_, bLines) = runRootOut("dumpsys usagestats standby-buckets 2>/dev/null")
                parseStandbyBucketOutput(bLines)
            }

            // Read-only indicator for RUN_ANY_IN_BACKGROUND=ignore/deny (no duplicate switch here).
            val bgRestrictedSet = queryOpsWithMode("RUN_ANY_IN_BACKGROUND", setOf("ignore", "deny"))

            catalog.map { core ->
                val wl = wlMap[core.packageName] ?: DozeWhitelistKind.NONE
                BackgroundAppEntry(
                    core = core,
                    bucket = bucketMap[core.packageName] ?: StandbyBucket.ACTIVE,
                    whitelistKind = wl,
                    isBgOpRestricted = core.packageName in bgRestrictedSet
                )
            }
        }
    }

    suspend fun setStandbyBucket(context: Context, pkg: String, bucket: StandbyBucket): FreezeActionResult =
        withContext(Dispatchers.IO) {
            if (isProtected(context, pkg)) {
                return@withContext FreezeActionResult(false, "Bucket paket inti dilindungi.", "Core package bucket is protected.")
            }
            if (!ShellEscape.isSafePackageName(pkg)) {
                return@withContext FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }
            val (ok, _) = runRootOut("am set-standby-bucket --user 0 ${ShellEscape.quote(pkg)} ${bucket.cmdValue} 2>/dev/null")
            if (ok) FreezeActionResult(true, "Bucket siaga diperbarui.", "Standby bucket updated.")
            else FreezeActionResult(false, "Gagal mengubah bucket siaga.", "Failed to update standby bucket.")
        }

    suspend fun setDozeExempt(context: Context, pkg: String, exempt: Boolean): FreezeActionResult =
        withContext(Dispatchers.IO) {
            if (isProtected(context, pkg)) {
                return@withContext FreezeActionResult(false, "Paket inti dilindungi.", "Core package is protected.")
            }
            if (!ShellEscape.isSafePackageName(pkg)) {
                return@withContext FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }
            val op = if (exempt) "+" else "-"
            val (ok, _) = runRootOut("dumpsys deviceidle whitelist ${op}${ShellEscape.quote(pkg)} 2>/dev/null")
            if (ok) {
                FreezeActionResult(
                    true,
                    if (exempt) "Dikecualikan dari Doze." else "Mengikuti Doze.",
                    if (exempt) "Exempted from Doze." else "Follows Doze."
                )
            } else {
                FreezeActionResult(false, "Gagal mengubah pengecualian Doze.", "Failed to update Doze exemption.")
            }
        }

    // ── 5. Freeze & Debloat ──────────────────────────────────────────────────

    suspend fun freezeApp(context: Context, pkg: String): FreezeActionResult =
        withContext(Dispatchers.IO) {
            if (isProtected(context, pkg)) {
                return@withContext FreezeActionResult(false, "Paket inti tidak boleh dibekukan.", "Core package cannot be frozen.")
            }
            if (!ShellEscape.isSafePackageName(pkg)) {
                return@withContext FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }
            val (ok, _) = runRootOut("pm disable-user --user 0 ${ShellEscape.quote(pkg)} 2>/dev/null")
            if (ok) {
                LynxAppCatalog.markPackageState(pkg, enabled = false)
                FreezeActionResult(true, "Aplikasi dibekukan.", "App frozen.")
            } else {
                FreezeActionResult(false, "Gagal membekukan aplikasi.", "Failed to freeze app.")
            }
        }

    suspend fun suspendApp(context: Context, pkg: String): FreezeActionResult =
        withContext(Dispatchers.IO) {
            if (isProtected(context, pkg)) {
                return@withContext FreezeActionResult(false, "Paket inti tidak boleh ditangguhkan.", "Core package cannot be suspended.")
            }
            if (!ShellEscape.isSafePackageName(pkg)) {
                return@withContext FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }
            val (ok, _) = runRootOut("pm suspend --user 0 ${ShellEscape.quote(pkg)} 2>/dev/null")
            if (ok) {
                LynxAppCatalog.markPackageState(pkg, suspended = true)
                FreezeActionResult(true, "Aplikasi ditangguhkan.", "App suspended.")
            } else {
                FreezeActionResult(false, "Gagal menangguhkan aplikasi.", "Failed to suspend app.")
            }
        }

    suspend fun restoreApp(context: Context, pkg: String, currentlyDisabled: Boolean = true, currentlySuspended: Boolean = true): FreezeActionResult =
        withContext(Dispatchers.IO) {
            if (!ShellEscape.isSafePackageName(pkg)) {
                return@withContext FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }
            val enableOk = if (currentlyDisabled) {
                runRootOut("pm enable --user 0 ${ShellEscape.quote(pkg)} 2>/dev/null").first
            } else true
            val unsuspendOk = if (currentlySuspended) {
                runRootOut("pm unsuspend --user 0 ${ShellEscape.quote(pkg)} 2>/dev/null").first
            } else true
            if (enableOk && unsuspendOk) {
                LynxAppCatalog.markPackageState(pkg, enabled = true, suspended = false)
                FreezeActionResult(true, "Aplikasi diaktifkan kembali.", "App restored.")
            } else if (!enableOk && currentlyDisabled) {
                FreezeActionResult(false, "Gagal mengaktifkan kembali aplikasi.", "Failed to re-enable app.")
            } else {
                LynxAppCatalog.markPackageState(pkg, enabled = true, suspended = false)
                FreezeActionResult(false, "Gagal mencabut penangguhan aplikasi.", "Failed to unsuspend app.")
            }
        }

    suspend fun exportFreezeBackup(context: Context, apps: List<CoreAppInfo>): FreezeActionResult =
        withContext(Dispatchers.IO) {
            val items = apps.filter { !it.isCoreProtected && (!it.isEnabled || it.isSuspended) }
                .map { FreezeListItem(it.packageName, if (!it.isEnabled) "disable-user" else "suspend") }
            val json = buildFreezeListJson(items)
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "lynx_freeze_list_$stamp.json"
            val bytes = json.toByteArray(Charsets.UTF_8)

            val saved = LynxStoragePaths.writeStream(context, LynxStoragePaths.SUB_APPS, fileName, "application/json") { out ->
                out.write(bytes)
            }
            if (saved.ok) {
                FreezeActionResult(true, "Tersimpan di ${saved.displayPath}", "Saved to ${saved.displayPath}")
            } else {
                FreezeActionResult(false, "Gagal menyimpan daftar bekukan.", "Failed to save freeze list.")
            }
        }

    suspend fun listFreezeBackups(): List<FreezeBackupFileSummary> = withContext(Dispatchers.IO) {
        LynxStoragePaths.listFiles(LynxStoragePaths.SUB_APPS, prefix = "lynx_freeze_list_", suffix = ".json")
            .take(20)
            .map { e ->
                val raw = LynxStoragePaths.readTextBounded(e.absolutePath)
                val parsed = raw?.let { parseFreezeListJson(it).getOrNull() }
                FreezeBackupFileSummary(
                    name = e.name,
                    absolutePath = e.absolutePath,
                    sizeBytes = e.sizeBytes,
                    lastModifiedMs = e.lastModifiedMs,
                    appCount = parsed?.count,
                    androidRelease = parsed?.androidRelease.orEmpty()
                )
            }
    }

    suspend fun readFreezeBackupFile(summary: FreezeBackupFileSummary): FreezeListPayload? = withContext(Dispatchers.IO) {
        val raw = LynxStoragePaths.readTextBounded(summary.absolutePath) ?: return@withContext null
        parseFreezeListJson(raw).getOrNull()
    }

    suspend fun deleteFreezeBackupFile(fileName: String): Boolean = withContext(Dispatchers.IO) {
        LynxStoragePaths.deleteFile(LynxStoragePaths.SUB_APPS, fileName)
    }

    fun shareFreezeBackupFile(context: Context, summary: FreezeBackupFileSummary, en: Boolean) {
        val ok = LynxStoragePaths.shareStoredFile(
            context = context,
            entry = LynxStoragePaths.StoredFileEntry(summary.name, summary.absolutePath, summary.sizeBytes, summary.lastModifiedMs),
            mimeType = "application/json",
            chooserTitle = if (en) "Share freeze backup" else "Bagikan cadangan bekukan"
        )
        if (!ok) {
            android.widget.Toast.makeText(
                context,
                if (en) "Unable to share backup file." else "Gagal membagikan berkas cadangan.",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    suspend fun applySelectedFreezeRestore(
        context: Context,
        items: List<FreezeRestoreDiffItem>,
        onProgress: (done: Int, total: Int, label: String) -> Unit
    ): Triple<Int, Int, Int> = withContext(Dispatchers.IO) {
        var okCnt = 0
        var failCnt = 0
        var skipCnt = 0
        val total = items.size
        items.forEachIndexed { idx, item ->
            onProgress(idx, total, item.label)
            if (item.status == FreezeDiffStatus.SKIP_NOT_INSTALLED || item.status == FreezeDiffStatus.SKIP_PROTECTED || isProtected(context, item.pkg)) {
                skipCnt++
                return@forEachIndexed
            }
            val res = if (item.mode == "suspend") suspendApp(context, item.pkg) else freezeApp(context, item.pkg)
            if (res.ok) okCnt++ else failCnt++
        }
        onProgress(total, total, "")
        Triple(okCnt, failCnt, skipCnt)
    }

    // ── 6. APK / Split (.apks) Backup ────────────────────────────────────────

    fun getDataFreeBytes(): Long = runCatching {
        StatFs(Environment.getDataDirectory().path).availableBytes
    }.getOrDefault(-1L)

    suspend fun listApkBackups(): List<ApkBackupFileSummary> = withContext(Dispatchers.IO) {
        LynxStoragePaths.listFiles(LynxStoragePaths.SUB_APPS_APK)
            .filter { it.name.endsWith(".apk", ignoreCase = true) || it.name.endsWith(".apks", ignoreCase = true) }
            .take(60)
            .map { e ->
                ApkBackupFileSummary(
                    name = e.name,
                    absolutePath = e.absolutePath,
                    sizeBytes = e.sizeBytes,
                    lastModifiedMs = e.lastModifiedMs,
                    isSplit = e.name.endsWith(".apks", ignoreCase = true)
                )
            }
    }

    suspend fun deleteApkBackupFile(fileName: String): Boolean = withContext(Dispatchers.IO) {
        LynxStoragePaths.deleteFile(LynxStoragePaths.SUB_APPS_APK, fileName)
    }

    fun shareApkBackupFile(context: Context, summary: ApkBackupFileSummary, en: Boolean) {
        val mime = if (summary.isSplit) "application/zip" else "application/vnd.android.package-archive"
        val ok = LynxStoragePaths.shareStoredFile(
            context = context,
            entry = LynxStoragePaths.StoredFileEntry(summary.name, summary.absolutePath, summary.sizeBytes, summary.lastModifiedMs),
            mimeType = mime,
            chooserTitle = if (en) "Share APK backup" else "Bagikan cadangan APK"
        )
        if (!ok) {
            android.widget.Toast.makeText(
                context,
                if (en) "Unable to share backup file." else "Gagal membagikan berkas cadangan.",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    suspend fun exportApkBundles(
        context: Context,
        apps: List<CoreAppInfo>,
        duplicateLabels: Set<String> = emptySet(),
        isCancelled: () -> Boolean = { false },
        onProgress: (ApkExportProgress) -> Unit
    ): ApkExportResult = withContext(Dispatchers.IO) {
        val total = apps.size
        if (total == 0) return@withContext ApkExportResult(0, 0, LynxStoragePaths.displayDir(LynxStoragePaths.SUB_APPS_APK))
        var exported = 0
        var failed = 0
        var cancelled = false
        var lastDir = LynxStoragePaths.displayDir(LynxStoragePaths.SUB_APPS_APK)
        val totalAllBytes = apps.sumOf { it.apkSizeBytes.coerceAtLeast(1L) }
        var cumulativeBytes = 0L

        fun openApkStream(path: String): Pair<java.io.InputStream?, File?> {
            val f = File(path)
            if (f.isFile && f.canRead()) return BufferedInputStream(FileInputStream(f), 32 * 1024) to null
            // Root fallback when /data/app entry is unreadable directly.
            val stageDir = File(context.cacheDir, "apk_stage").apply { mkdirs() }
            val stage = File(stageDir, f.name.ifBlank { "pkg.apk" })
            val ok = Shell.cmd("cp -f ${ShellEscape.quote(path)} ${ShellEscape.quote(stage.absolutePath)} && chmod 600 ${ShellEscape.quote(stage.absolutePath)}").exec().isSuccess
            return if (ok && stage.isFile) BufferedInputStream(FileInputStream(stage), 32 * 1024) to stage else null to stage
        }

        fun copyWithProgress(inp: java.io.InputStream, out: OutputStream, appIdx: Int, label: String): Long {
            val buf = ByteArray(64 * 1024)
            var copied = 0L
            var lastEmitMs = 0L
            while (true) {
                if (isCancelled()) throw java.util.concurrent.CancellationException("Export cancelled")
                val n = inp.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
                copied += n
                val now = System.currentTimeMillis()
                if (now - lastEmitMs >= 120L) {
                    lastEmitMs = now
                    val curTotal = (cumulativeBytes + copied).coerceAtMost(totalAllBytes)
                    onProgress(
                        ApkExportProgress(
                            doneCount = appIdx,
                            totalCount = total,
                            currentAppLabel = label,
                            fraction = (curTotal.toFloat() / totalAllBytes.toFloat()).coerceIn(0f, 1f),
                            currentBytes = curTotal,
                            totalBytes = totalAllBytes
                        )
                    )
                }
            }
            return copied
        }

        apps.forEachIndexed { idx, app ->
            if (isCancelled()) {
                cancelled = true
                return@forEachIndexed
            }
            onProgress(
                ApkExportProgress(
                    doneCount = idx,
                    totalCount = total,
                    currentAppLabel = app.label,
                    fraction = (cumulativeBytes.toFloat() / totalAllBytes.toFloat()).coerceIn(0f, 1f),
                    currentBytes = cumulativeBytes,
                    totalBytes = totalAllBytes
                )
            )
            val isDup = app.label.trim().lowercase(Locale.ROOT) in duplicateLabels
            val fileName = buildApkExportFileName(app, isDup)
            val isSplitBundle = app.isSplit && app.splitSourceDirs.isNotEmpty()
            var copiedForApp = 0L
            val res = runCatching {
                if (isSplitBundle) {
                    LynxStoragePaths.writeStream(context, LynxStoragePaths.SUB_APPS_APK, fileName, "application/zip") { out ->
                        ZipOutputStream(BufferedOutputStream(out, 64 * 1024)).use { zos ->
                            val allPaths = buildList {
                                if (app.sourceDir.isNotBlank()) add(app.sourceDir)
                                addAll(app.splitSourceDirs)
                            }
                            allPaths.forEachIndexed { pIdx, path ->
                                val (inp, stage) = openApkStream(path)
                                try {
                                    if (inp != null) {
                                        val entryName = if (pIdx == 0) "base.apk" else File(path).name.ifBlank { "split_$pIdx.apk" }
                                        zos.putNextEntry(ZipEntry(entryName))
                                        inp.use { copiedForApp += copyWithProgress(it, zos, idx, app.label) }
                                        zos.closeEntry()
                                    } else {
                                        error("Missing split: $path")
                                    }
                                } finally {
                                    stage?.delete()
                                }
                            }
                        }
                    }
                } else {
                    LynxStoragePaths.writeStream(context, LynxStoragePaths.SUB_APPS_APK, fileName, "application/vnd.android.package-archive") { out ->
                        val (inp, stage) = openApkStream(app.sourceDir)
                        try {
                            if (inp != null) {
                                BufferedOutputStream(out, 64 * 1024).use { bos ->
                                    inp.use { copiedForApp += copyWithProgress(it, bos, idx, app.label) }
                                }
                            } else {
                                error("Unreadable APK: ${app.sourceDir}")
                            }
                        } finally {
                            stage?.delete()
                        }
                    }
                }
            }.getOrElse { t ->
                runCatching { LynxStoragePaths.deleteFile(LynxStoragePaths.SUB_APPS_APK, fileName) }
                if (t is java.util.concurrent.CancellationException) {
                    cancelled = true
                }
                null
            }
            if (cancelled) return@forEachIndexed
            if (res?.ok == true) {
                exported++
                lastDir = res.displayPath.substringBeforeLast('/') + "/"
                cumulativeBytes += app.apkSizeBytes.coerceAtLeast(copiedForApp)
            } else {
                failed++
                cumulativeBytes += app.apkSizeBytes.coerceAtLeast(1L)
            }
        }
        onProgress(ApkExportProgress(exported + failed, total, "", if (cancelled) (cumulativeBytes.toFloat() / totalAllBytes.toFloat()).coerceIn(0f, 1f) else 1f, cumulativeBytes, totalAllBytes))
        ApkExportResult(exported, failed, lastDir, cancelled = cancelled)
    }
}
