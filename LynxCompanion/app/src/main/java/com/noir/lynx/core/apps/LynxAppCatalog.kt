package com.noir.lynx.core.apps

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import com.noir.lynx.ui.AppIconLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * CoreAppInfo — Fast, immutable core metadata layer cached in RAM by [LynxAppCatalog].
 * Heavy on-demand layers (dexopt/ART, cache dirs, boot receivers, App Ops, standby bucket,
 * Doze exemption) are scanned lazily per feature and joined by [packageName].
 */
data class CoreAppInfo(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val isSystem: Boolean,
    val isEnabled: Boolean,
    val isSuspended: Boolean,
    val isGame: Boolean,
    val targetSdk: Int,
    val abi: String,
    val isSplit: Boolean,
    val sourceDir: String,
    val splitSourceDirs: List<String>,
    val apkSizeBytes: Long,
    val isCoreProtected: Boolean,
    val uid: Int,
    val category: Int,
    val minSdk: Int = 0,
    val isDebuggable: Boolean = false
)

/**
 * CorePackageGuard — Pure, unit-testable safety lock preventing accidental disabling,
 * freezing, or App Ops lockdown of critical Android system components or Lynx itself.
 */
object CorePackageGuard {
    private val STATIC_CORE_PACKAGES: Set<String> = setOf(
        "android",
        "com.android.systemui",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.settings",
        "com.android.providers.settings",
        "com.android.providers.telephony",
        "com.android.providers.contacts",
        "com.android.providers.media",
        "com.android.providers.media.module",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.intentresolver",
        "com.android.keychain",
        "com.android.shell",
        "com.android.externalstorage",
        "com.google.android.gms",
        "com.android.vending",
        "com.android.webview",
        "com.google.android.webview",
        "com.android.deskclock",
        "com.google.android.deskclock",
        "com.noir.lynx"
    )

    fun isCoreProtected(
        packageName: String,
        ownPackageName: String = "com.noir.lynx",
        dynamicCorePackages: Set<String> = emptySet()
    ): Boolean {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return true
        if (pkg == ownPackageName) return true
        if (pkg in STATIC_CORE_PACKAGES) return true
        if (pkg in dynamicCorePackages) return true
        return false
    }

    /** Resolves runtime defaults that vary by ROM: Launcher, Dialer, SMS, and active IMEs. */
    fun resolveDynamicCorePackages(context: Context): Set<String> {
        val result = HashSet<String>()
        val pm = context.packageManager

        // Default home launcher
        runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(homeIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            resolved?.activityInfo?.packageName?.takeIf { it.isNotBlank() && it != "android" }?.let(result::add)
        }

        // Default dialer
        runCatching {
            val dialIntent = Intent(Intent.ACTION_DIAL)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(dialIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(dialIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            resolved?.activityInfo?.packageName?.takeIf { it.isNotBlank() && it != "android" }?.let(result::add)
        }

        // Default SMS app
        runCatching {
            val smsPkg = android.provider.Telephony.Sms.getDefaultSmsPackage(context)
            if (!smsPkg.isNullOrBlank()) result.add(smsPkg)
        }

        // Active & enabled keyboards (IME)
        runCatching {
            val defaultIme = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            defaultIme?.substringBefore('/')?.takeIf { it.isNotBlank() }?.let(result::add)
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.forEach { info ->
                info.packageName?.takeIf { it.isNotBlank() }?.let(result::add)
            }
        }

        return result
    }
}

/**
 * LynxAppCatalog — Single Source of Truth 2-layer installed-application catalog.
 *
 * - Keeps core metadata cached in RAM and strictly up to date via dual-filter
 *   package BroadcastReceiver + `lastUpdateTime` delta check on refresh.
 * - Exposes Stale-While-Revalidate flows so UI renders frame 0 immediately while
 *   refreshing deltas on a background lane.
 * - Coordinates icon cache invalidation with [AppIconLoader].
 */
object LynxAppCatalog {
    private const val MIN_FULL_STALE_MS = 60_000L

    private val scanMutex = Mutex()
    private val cacheMap = ConcurrentHashMap<String, CoreAppInfo>()

    @Volatile private var receiverRegistered = false
    @Volatile private var dynamicCoreCache: Set<String> = emptySet()
    @Volatile private var dynamicCoreLastMs: Long = 0L

    private val _apps = MutableStateFlow<List<CoreAppInfo>>(emptyList())
    val apps: StateFlow<List<CoreAppInfo>> = _apps.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _lastScanMs = MutableStateFlow(0L)
    val lastScanMs: StateFlow<Long> = _lastScanMs.asStateFlow()

    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_PACKAGE_ADDED,
                Intent.ACTION_PACKAGE_REMOVED,
                Intent.ACTION_PACKAGE_REPLACED,
                Intent.ACTION_PACKAGE_CHANGED -> {
                    val pkg = intent.data?.schemeSpecificPart
                    if (!pkg.isNullOrBlank()) {
                        if (intent.action == Intent.ACTION_PACKAGE_REMOVED &&
                            !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                        ) {
                            cacheMap.remove(pkg)
                            publishSnapshot()
                        } else {
                            invalidate(pkg)
                        }
                        AppIconLoader.invalidate(pkg)
                    } else {
                        invalidateAll()
                    }
                    dynamicCoreLastMs = 0L
                }
                Intent.ACTION_PACKAGES_SUSPENDED,
                Intent.ACTION_PACKAGES_UNSUSPENDED -> {
                    val pkgs = intent.getStringArrayExtra(Intent.EXTRA_CHANGED_PACKAGE_LIST)
                    if (!pkgs.isNullOrEmpty()) {
                        val isSusp = intent.action == Intent.ACTION_PACKAGES_SUSPENDED
                        var changed = false
                        pkgs.forEach { pkg ->
                            val prev = cacheMap[pkg]
                            if (prev != null && prev.isSuspended != isSusp) {
                                cacheMap[pkg] = prev.copy(isSuspended = isSusp)
                                changed = true
                            }
                        }
                        if (changed) publishSnapshot() else _revision.value += 1L
                    } else {
                        invalidateAll()
                    }
                }
            }
        }
    }

    fun ensureRegistered(context: Context) {
        if (receiverRegistered) return
        synchronized(this) {
            if (receiverRegistered) return
            val appCtx = context.applicationContext
            val pkgFilter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
            val noSchemeFilter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGES_SUSPENDED)
                addAction(Intent.ACTION_PACKAGES_UNSUSPENDED)
            }
            runCatching {
                ContextCompat.registerReceiver(appCtx, packageReceiver, pkgFilter, ContextCompat.RECEIVER_EXPORTED)
                ContextCompat.registerReceiver(appCtx, packageReceiver, noSchemeFilter, ContextCompat.RECEIVER_EXPORTED)
                receiverRegistered = true
            }
        }
    }

    /** Instant RAM snapshot (0 ms) for Stale-While-Revalidate UI rendering. */
    fun getCached(includeSystem: Boolean = true): List<CoreAppInfo> {
        val current = _apps.value
        return if (includeSystem) current else current.filter { !it.isSystem }
    }

    fun getApp(packageName: String): CoreAppInfo? = cacheMap[packageName]

    fun getLabel(context: Context, packageName: String): String {
        cacheMap[packageName]?.label?.takeIf { it.isNotBlank() }?.let { return it }
        return runCatching {
            val pm = context.packageManager
            val ai = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(ai).toString().trim().takeIf { it.isNotEmpty() } ?: packageName
        }.getOrDefault(packageName)
    }

    fun invalidate(packageName: String) {
        if (packageName.isBlank()) return
        cacheMap.remove(packageName)
        AppIconLoader.invalidate(packageName)
        _revision.value += 1L
    }

    fun invalidateAll() {
        cacheMap.clear()
        dynamicCoreLastMs = 0L
        _lastScanMs.value = 0L
        _revision.value += 1L
    }

    /** Patches local enabled/suspended flag immediately after a write without waiting for broadcast. */
    fun markPackageState(packageName: String, enabled: Boolean? = null, suspended: Boolean? = null) {
        val prev = cacheMap[packageName] ?: return
        val next = prev.copy(
            isEnabled = enabled ?: prev.isEnabled,
            isSuspended = suspended ?: prev.isSuspended
        )
        if (next != prev) {
            cacheMap[packageName] = next
            publishSnapshot()
        }
    }

    fun getDynamicCorePackages(context: Context, force: Boolean = false): Set<String> {
        val now = System.currentTimeMillis()
        if (!force && dynamicCoreCache.isNotEmpty() && now - dynamicCoreLastMs < MIN_FULL_STALE_MS) {
            return dynamicCoreCache
        }
        return CorePackageGuard.resolveDynamicCorePackages(context).also {
            dynamicCoreCache = it
            dynamicCoreLastMs = now
        }
    }

    /**
     * Loads or delta-refreshes the core app catalog.
     * Unchanged packages (matching `lastUpdateTime`, `enabled`, `suspended`, `sourceDir`)
     * reuse cached label, ABI, and APK size to stay fast and avoid PackageManager IPC storms.
     */
    suspend fun getApps(
        context: Context,
        forceRefresh: Boolean = false,
        includeSystem: Boolean = true,
        onProgress: ((done: Int, total: Int) -> Unit)? = null
    ): List<CoreAppInfo> {
        val appCtx = context.applicationContext
        ensureRegistered(appCtx)

        val now = System.currentTimeMillis()
        if (!forceRefresh && cacheMap.isNotEmpty() && now - _lastScanMs.value < MIN_FULL_STALE_MS) {
            return getCached(includeSystem)
        }

        return withContext(Dispatchers.IO) {
            scanMutex.withLock {
                val nowLocked = System.currentTimeMillis()
                if (!forceRefresh && cacheMap.isNotEmpty() && nowLocked - _lastScanMs.value < MIN_FULL_STALE_MS) {
                    return@withLock getCached(includeSystem)
                }

                _isRefreshing.value = true
                try {
                    val pm = appCtx.packageManager
                    val ownPkg = appCtx.packageName
                    val dynamicCore = getDynamicCorePackages(appCtx, force = forceRefresh)
                    val pkgList = queryInstalledPackages(pm)
                    val total = pkgList.size
                    val seen = HashSet<String>(total)
                    var changed = false

                    pkgList.forEachIndexed { idx, pkgInfo ->
                        val pkgName = pkgInfo.packageName
                        val appInfo = pkgInfo.applicationInfo ?: return@forEachIndexed
                        seen.add(pkgName)

                        val enabled = appInfo.enabled
                        val suspended = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            (appInfo.flags and ApplicationInfo.FLAG_SUSPENDED) != 0
                        } else false
                        val srcDir = appInfo.sourceDir.orEmpty()
                        val protected = CorePackageGuard.isCoreProtected(pkgName, ownPkg, dynamicCore)

                        val existing = cacheMap[pkgName]
                        val upToDate = existing != null &&
                            existing.lastUpdateTime == pkgInfo.lastUpdateTime &&
                            existing.sourceDir == srcDir &&
                            existing.isEnabled == enabled &&
                            existing.isSuspended == suspended &&
                            existing.isCoreProtected == protected

                        if (!upToDate) {
                            val built = buildCoreAppInfo(pm, pkgInfo, appInfo, enabled, suspended, srcDir, protected)
                            cacheMap[pkgName] = built
                            if (existing != null && existing.lastUpdateTime != pkgInfo.lastUpdateTime) {
                                AppIconLoader.invalidate(pkgName)
                            }
                            changed = true
                        }

                        if (onProgress != null && (idx % 20 == 0 || idx == total - 1)) {
                            onProgress(idx + 1, total)
                        }
                    }

                    // Evict uninstalled packages
                    val removed = cacheMap.keys.filter { it !in seen }
                    if (removed.isNotEmpty()) {
                        removed.forEach {
                            cacheMap.remove(it)
                            AppIconLoader.invalidate(it)
                        }
                        changed = true
                    }

                    _lastScanMs.value = System.currentTimeMillis()
                    if (changed || _apps.value.isEmpty()) {
                        publishSnapshot()
                    }
                    getCached(includeSystem)
                } finally {
                    _isRefreshing.value = false
                }
            }
        }
    }

    private fun publishSnapshot() {
        val sorted = cacheMap.values.sortedWith(
            compareBy<CoreAppInfo> { it.label.lowercase(Locale.ROOT) }.thenBy { it.packageName }
        )
        _apps.value = sorted
        _revision.value += 1L
    }

    private fun queryInstalledPackages(pm: PackageManager): List<PackageInfo> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        }.getOrDefault(emptyList())
    }

    private fun buildCoreAppInfo(
        pm: PackageManager,
        pkgInfo: PackageInfo,
        appInfo: ApplicationInfo,
        enabled: Boolean,
        suspended: Boolean,
        sourceDir: String,
        isCoreProtected: Boolean
    ): CoreAppInfo {
        val pkgName = pkgInfo.packageName
        val label = runCatching {
            pm.getApplicationLabel(appInfo).toString().trim().takeIf { it.isNotEmpty() }
        }.getOrNull() ?: pkgName
        val versionName = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: "-"
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }
        val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
            (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val category = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appInfo.category
        } else {
            ApplicationInfo.CATEGORY_UNDEFINED
        }
        @Suppress("DEPRECATION")
        val isGame = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && category == ApplicationInfo.CATEGORY_GAME) ||
            ((appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0)
        val splits = appInfo.splitSourceDirs?.filter { it.isNotBlank() }.orEmpty()
        val apkSizeBytes = runCatching {
            var total = 0L
            if (sourceDir.isNotBlank()) total += File(sourceDir).length()
            splits.forEach { path -> total += File(path).length() }
            total
        }.getOrDefault(0L)
        val abi = resolvePrimaryAbi(appInfo)
        val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo.minSdkVersion else 0
        val isDebuggable = (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

        return CoreAppInfo(
            packageName = pkgName,
            label = label,
            versionName = versionName,
            versionCode = versionCode,
            firstInstallTime = pkgInfo.firstInstallTime,
            lastUpdateTime = pkgInfo.lastUpdateTime,
            isSystem = isSystem,
            isEnabled = enabled,
            isSuspended = suspended,
            isGame = isGame,
            targetSdk = appInfo.targetSdkVersion,
            abi = abi,
            isSplit = splits.isNotEmpty(),
            sourceDir = sourceDir,
            splitSourceDirs = splits,
            apkSizeBytes = apkSizeBytes,
            isCoreProtected = isCoreProtected,
            uid = appInfo.uid,
            category = category,
            minSdk = minSdk,
            isDebuggable = isDebuggable
        )
    }

    private fun resolvePrimaryAbi(appInfo: ApplicationInfo): String {
        val reflected = runCatching {
            val f = ApplicationInfo::class.java.getDeclaredField("primaryCpuAbi")
            f.isAccessible = true
            f.get(appInfo) as? String
        }.getOrNull()
        if (!reflected.isNullOrBlank()) return reflected

        val nativeDir = appInfo.nativeLibraryDir.orEmpty()
        return when {
            nativeDir.contains("arm64") -> "arm64-v8a"
            nativeDir.contains("x86_64") -> "x86_64"
            nativeDir.contains("/arm") -> "armeabi-v7a"
            nativeDir.contains("/x86") -> "x86"
            else -> Build.SUPPORTED_ABIS.firstOrNull() ?: "universal"
        }
    }
}
