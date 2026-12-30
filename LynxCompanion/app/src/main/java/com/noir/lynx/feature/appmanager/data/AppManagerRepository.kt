package com.noir.lynx.feature.appmanager.data

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import com.noir.lynx.core.apps.CoreAppInfo
import com.noir.lynx.core.apps.CorePackageGuard
import com.noir.lynx.core.apps.LynxAppCatalog
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.core.storage.LynxStoragePaths
import com.noir.lynx.feature.appmanager.model.ApkExportProgress
import com.noir.lynx.feature.appmanager.model.ApkExportResult
import com.noir.lynx.feature.appmanager.model.AppOpKey
import com.noir.lynx.feature.appmanager.model.AppOpMode
import com.noir.lynx.feature.appmanager.model.AppOpsEntry
import com.noir.lynx.feature.appmanager.model.BackgroundAppEntry
import com.noir.lynx.feature.appmanager.model.BootReceiverEntry
import com.noir.lynx.feature.appmanager.model.ExtensionHandlerEntry
import com.noir.lynx.feature.appmanager.model.FreezeActionResult
import com.noir.lynx.feature.appmanager.model.FreezeListItem
import com.noir.lynx.feature.appmanager.model.FreezeListPayload
import com.noir.lynx.feature.appmanager.model.StandbyBucket
import com.noir.lynx.feature.appmanager.model.StartupAppEntry
import com.noir.lynx.feature.appmanager.model.SystemRoleEntry
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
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
    private val BOOT_ACTIONS = listOf(
        "android.intent.action.BOOT_COMPLETED",
        "android.intent.action.LOCKED_BOOT_COMPLETED",
        "android.intent.action.QUICKBOOT_POWERON",
        "com.htc.intent.action.QUICKBOOT_POWERON",
        "android.intent.action.MY_PACKAGE_REPLACED"
    )

    // ── Pure helpers (unit-testable) ─────────────────────────────────────────

    fun buildFreezeListJson(items: List<FreezeListItem>): String {
        val clean = items.filter {
            ShellEscape.isSafePackageName(it.pkg) &&
                (it.mode == "disable-user" || it.mode == "suspend")
        }.distinctBy { it.pkg }.sortedBy { it.pkg }
        val root = JSONObject()
        root.put("format", FreezeListPayload.FORMAT_V1)
        root.put("count", clean.size)
        val arr = JSONArray()
        clean.forEach { item ->
            arr.put(JSONObject().put("pkg", item.pkg).put("mode", item.mode))
        }
        root.put("packages", arr)
        return root.toString(2)
    }

    fun parseFreezeListJson(raw: String): Result<FreezeListPayload> = runCatching {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= 512_000) { "Empty or oversized freeze list" }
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
            packages = dedup
        )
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

    // ── 2. Startup Apps (Boot receivers + RUN_ANY_IN_BACKGROUND) ─────────────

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
            val receiverMap = linkedMapOf<String, MutableList<BootReceiverEntry>>()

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
                    val list = receiverMap.getOrPut(pkg) { mutableListOf() }
                    if (list.none { it.className == displayCls && it.action == shortAction }) {
                        list.add(BootReceiverEntry(displayCls, shortAction, isEnabled))
                    }
                }
            }

            // Single batched App Ops lookup for RUN_ANY_IN_BACKGROUND restricted packages
            val bgRestrictedSet = queryOpsWithMode("RUN_ANY_IN_BACKGROUND", setOf("ignore", "deny"))

            receiverMap.entries.mapNotNull { (pkg, rcvList) ->
                val core = byPkg[pkg] ?: return@mapNotNull null
                StartupAppEntry(
                    core = core,
                    isBackgroundRestricted = pkg in bgRestrictedSet,
                    receivers = rcvList.sortedWith(compareBy({ it.action }, { it.className }))
                )
            }.sortedWith(compareBy<StartupAppEntry> { it.core.isSystem }.thenBy { it.core.label.lowercase(Locale.ROOT) })
        }
    }

    suspend fun setReceiverEnabled(context: Context, pkg: String, className: String, enabled: Boolean): FreezeActionResult =
        withContext(Dispatchers.IO) {
            if (isProtected(context, pkg)) {
                return@withContext FreezeActionResult(false, "Komponen inti dilindungi.", "Core component is protected.")
            }
            val target = buildSafeComponentTarget(pkg, className)
                ?: return@withContext FreezeActionResult(false, "Nama komponen tidak valid.", "Invalid component name.")
            val verb = if (enabled) "enable" else "disable"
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

    // ── 3. Advanced Permissions (App Ops) ────────────────────────────────────

    private fun queryOpsWithMode(opName: String, targetModes: Set<String>): Set<String> {
        if (!opName.matches(Regex("^[A-Z0-9_]+$"))) return emptySet()
        val (ok, lines) = runRootOut("cmd appops query-op --user 0 ${ShellEscape.quote(opName)} ${targetModes.joinToString(" ")} 2>/dev/null")
        if (!ok) return emptySet()
        return lines.mapNotNull { line ->
            val pkg = line.trim().substringBefore(' ').substringBefore(':')
            pkg.takeIf { ShellEscape.isSafePackageName(it) }
        }.toSet()
    }

    suspend fun loadAppOpsSummary(
        context: Context,
        forceRefresh: Boolean = false,
        onProgress: ((done: Int, total: Int) -> Unit)? = null
    ): List<AppOpsEntry> {
        val appCtx = context.applicationContext
        val catalog = LynxAppCatalog.getApps(appCtx, forceRefresh = forceRefresh, onProgress = onProgress)

        return withContext(Dispatchers.IO) {
            // Query restricted/ignored and foreground-only sets across all 6 App Ops keys once
            val ignoreMap = HashMap<AppOpKey, Set<String>>()
            val fgMap = HashMap<AppOpKey, Set<String>>()
            AppOpKey.values().forEach { key ->
                ignoreMap[key] = queryOpsWithMode(key.opName, setOf("ignore", "deny"))
                fgMap[key] = queryOpsWithMode(key.opName, setOf("foreground"))
            }

            catalog.map { core ->
                val ops = AppOpKey.values().associateWith { key ->
                    when {
                        core.packageName in ignoreMap[key].orEmpty() -> AppOpMode.IGNORE
                        core.packageName in fgMap[key].orEmpty() -> AppOpMode.FOREGROUND
                        else -> AppOpMode.ALLOW
                    }
                }
                AppOpsEntry(core = core, ops = ops)
            }
        }
    }

    suspend fun loadAppOpsForPackage(context: Context, pkg: String): Map<AppOpKey, AppOpMode> =
        withContext(Dispatchers.IO) {
            if (!ShellEscape.isSafePackageName(pkg)) return@withContext emptyMap()
            val (ok, lines) = runRootOut("cmd appops get --user 0 ${ShellEscape.quote(pkg)} 2>/dev/null")
            if (!ok) return@withContext AppOpKey.values().associateWith { AppOpMode.ALLOW }
            val rawMap = HashMap<String, AppOpMode>()
            lines.forEach { line ->
                val op = line.substringBefore(':').trim()
                val rest = line.substringAfter(':', "").trim().substringBefore(';').substringBefore(',')
                if (op.isNotEmpty() && rest.isNotEmpty()) {
                    rawMap[op] = AppOpMode.fromRaw(rest)
                }
            }
            AppOpKey.values().associateWith { key ->
                rawMap[key.opName] ?: key.fallbackOps.firstNotNullOfOrNull { rawMap[it] } ?: AppOpMode.ALLOW
            }
        }

    suspend fun setAppOpMode(context: Context, pkg: String, key: AppOpKey, mode: AppOpMode): FreezeActionResult =
        withContext(Dispatchers.IO) {
            if (isProtected(context, pkg)) {
                return@withContext FreezeActionResult(false, "Izin paket inti dilindungi.", "Core package permissions are protected.")
            }
            if (!ShellEscape.isSafePackageName(pkg)) {
                return@withContext FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }
            val cmdMode = mode.cmdValue
            val targets = listOf(key.opName) + key.fallbackOps
            var anyOk = false
            targets.forEach { op ->
                if (op.matches(Regex("^[A-Z0-9_]+$"))) {
                    val (ok, _) = runRootOut("cmd appops set --user 0 ${ShellEscape.quote(pkg)} $op $cmdMode 2>/dev/null")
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

    suspend fun loadBackgroundEntries(
        context: Context,
        forceRefresh: Boolean = false,
        onProgress: ((done: Int, total: Int) -> Unit)? = null
    ): List<BackgroundAppEntry> {
        val appCtx = context.applicationContext
        val catalog = LynxAppCatalog.getApps(appCtx, forceRefresh = forceRefresh, onProgress = onProgress)

        return withContext(Dispatchers.IO) {
            // Read Doze whitelist once
            val (_, wlLines) = runRootOut("dumpsys deviceidle whitelist 2>/dev/null")
            val dozeExemptSet = wlLines.mapNotNull { line ->
                // Formats: "system,com.pkg,1000" or "user,com.pkg,10123"
                val parts = line.trim().split(',')
                if (parts.size >= 2 && ShellEscape.isSafePackageName(parts[1].trim())) parts[1].trim() else null
            }.toSet()

            // Read standby buckets in a single dumpsys usagestats scan for speed (no N forks!)
            val bucketMap = HashMap<String, StandbyBucket>()
            val (_, bLines) = runRootOut("dumpsys usagestats standby-buckets 2>/dev/null")
            val pkgBucketRegex = Regex("([a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+)\\s*[=:]?\\s*(\\d+|active|working_set|frequent|rare|restricted)")
            bLines.forEach { line ->
                val m = pkgBucketRegex.find(line)
                if (m != null) {
                    val pkg = m.groupValues[1]
                    val raw = m.groupValues[2]
                    bucketMap[pkg] = StandbyBucket.fromRaw(raw)
                }
            }

            catalog.map { core ->
                BackgroundAppEntry(
                    core = core,
                    bucket = bucketMap[core.packageName] ?: StandbyBucket.ACTIVE,
                    isDozeExempt = core.packageName in dozeExemptSet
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

    suspend fun restoreApp(context: Context, pkg: String): FreezeActionResult =
        withContext(Dispatchers.IO) {
            if (!ShellEscape.isSafePackageName(pkg)) {
                return@withContext FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }
            val (ok1, _) = runRootOut("pm enable --user 0 ${ShellEscape.quote(pkg)} 2>/dev/null")
            val (ok2, _) = runRootOut("pm unsuspend --user 0 ${ShellEscape.quote(pkg)} 2>/dev/null")
            if (ok1 || ok2) {
                LynxAppCatalog.markPackageState(pkg, enabled = true, suspended = false)
                FreezeActionResult(true, "Aplikasi diaktifkan kembali.", "App restored.")
            } else {
                FreezeActionResult(false, "Gagal mengaktifkan kembali aplikasi.", "Failed to restore app.")
            }
        }

    suspend fun exportFreezeListToDownloads(context: Context, apps: List<CoreAppInfo>): FreezeActionResult =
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

    suspend fun applyFreezeList(context: Context, payload: FreezeListPayload): Pair<Int, Int> =
        withContext(Dispatchers.IO) {
            val installed = LynxAppCatalog.getApps(context, forceRefresh = false).associateBy { it.packageName }
            var okCount = 0
            var skipCount = 0
            payload.packages.forEach { item ->
                val target = installed[item.pkg]
                if (target == null || target.isCoreProtected) {
                    skipCount++
                } else {
                    val res = if (item.mode == "suspend") suspendApp(context, item.pkg) else freezeApp(context, item.pkg)
                    if (res.ok) okCount++ else skipCount++
                }
            }
            okCount to skipCount
        }

    // ── 6. APK / Split (.apks) Backup ────────────────────────────────────────

    suspend fun exportApkBundles(
        context: Context,
        apps: List<CoreAppInfo>,
        onProgress: (ApkExportProgress) -> Unit
    ): ApkExportResult = withContext(Dispatchers.IO) {
        val total = apps.size
        if (total == 0) return@withContext ApkExportResult(0, 0, LynxStoragePaths.displayDir(LynxStoragePaths.SUB_APPS_APK))
        var exported = 0
        var failed = 0
        var lastDir = LynxStoragePaths.displayDir(LynxStoragePaths.SUB_APPS_APK)
        apps.forEachIndexed { idx, app ->
            onProgress(
                ApkExportProgress(
                    doneCount = idx,
                    totalCount = total,
                    currentAppLabel = app.label,
                    fraction = (idx.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                )
            )
            val safeName = app.label.replace(Regex("[^a-zA-Z0-9._-]"), "_").trim('_').ifEmpty { app.packageName }
            val safeVer = app.versionName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifEmpty { "0" }
            val res = if (app.isSplit && app.splitSourceDirs.isNotEmpty()) {
                val fileName = "${safeName}_v${safeVer}.apks"
                LynxStoragePaths.writeStream(context, LynxStoragePaths.SUB_APPS_APK, fileName, "application/zip") { out ->
                    ZipOutputStream(BufferedOutputStream(out, 32 * 1024)).use { zos ->
                        val allPaths = buildList {
                            if (app.sourceDir.isNotBlank()) add(app.sourceDir)
                            addAll(app.splitSourceDirs)
                        }
                        allPaths.forEachIndexed { pIdx, path ->
                            val f = File(path)
                            if (f.isFile && f.canRead()) {
                                val entryName = if (pIdx == 0) "base.apk" else f.name.ifBlank { "split_$pIdx.apk" }
                                zos.putNextEntry(ZipEntry(entryName))
                                BufferedInputStream(FileInputStream(f), 32 * 1024).use { it.copyTo(zos) }
                                zos.closeEntry()
                            }
                        }
                    }
                }
            } else {
                val f = File(app.sourceDir)
                val fileName = "${safeName}_v${safeVer}.apk"
                if (f.isFile && f.canRead()) {
                    LynxStoragePaths.writeStream(context, LynxStoragePaths.SUB_APPS_APK, fileName, "application/vnd.android.package-archive") { out ->
                        BufferedInputStream(FileInputStream(f), 32 * 1024).use { inp ->
                            BufferedOutputStream(out, 32 * 1024).use { bos -> inp.copyTo(bos) }
                        }
                    }
                } else null
            }
            if (res?.ok == true) {
                exported++
                lastDir = res.displayPath.substringBeforeLast('/') + "/"
            } else failed++
        }
        onProgress(ApkExportProgress(total, total, "", 1f))
        ApkExportResult(exported, failed, lastDir)
    }

    internal fun writeDownloadBytes(
        context: Context,
        subFolder: String,
        fileName: String,
        mimeType: String,
        writer: (OutputStream) -> Unit
    ): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$subFolder")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
            try {
                resolver.openOutputStream(uri)?.use { writer(it) } ?: error("null output stream")
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                true
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), subFolder)
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, fileName)
            FileOutputStream(outFile).use { writer(it) }
            true
        }
    }.getOrDefault(false)
}
