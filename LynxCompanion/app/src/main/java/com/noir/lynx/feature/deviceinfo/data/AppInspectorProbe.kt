package com.noir.lynx.feature.deviceinfo.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.noir.lynx.feature.deviceinfo.model.AppDetailPayload
import com.noir.lynx.feature.deviceinfo.model.AppEntrySummary
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Fast lazy-loaded App Inspector probe for Tab 10 (Aplikasi).
 * Loads all installed packages quickly without heavy flags, and fetches deep
 * signing certificates, permissions (granted/denied), components, & native libs on-tap.
 */
object AppInspectorProbe {

    fun loadAllApps(context: Context): List<AppEntrySummary> {
        val pm = context.packageManager
        val pkgs = try {
            pm.getInstalledPackages(0)
        } catch (_: Throwable) {
            return emptyList()
        }
        return pkgs.mapNotNull { pkg ->
            val ai = pkg.applicationInfo ?: return@mapNotNull null
            val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isDbg = (ai.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            val label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(pkg.packageName)
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkg.longVersionCode else @Suppress("DEPRECATION") pkg.versionCode.toLong()
            val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) ai.minSdkVersion else 0

            val apkBytes = runCatching {
                val base = ai.sourceDir?.let { File(it).length() } ?: 0L
                val splits = ai.splitSourceDirs?.sumOf { File(it).length() } ?: 0L
                base + splits
            }.getOrDefault(0L)
            val splitCount = ai.splitSourceDirs?.size ?: 0

            val abi = runCatching {
                val f = ApplicationInfo::class.java.getDeclaredField("primaryCpuAbi")
                f.isAccessible = true
                (f.get(ai) as? String).orEmpty()
            }.getOrDefault("").ifBlank {
                val nDir = ai.nativeLibraryDir.orEmpty()
                when {
                    nDir.contains("arm64") -> "arm64-v8a"
                    nDir.contains("arm") -> "armeabi-v7a"
                    nDir.contains("x86_64") -> "x86_64"
                    else -> "No Native Lib"
                }
            }

            val installer = runCatching {
                val src = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    pm.getInstallSourceInfo(pkg.packageName).installingPackageName
                } else {
                    @Suppress("DEPRECATION")
                    pm.getInstallerPackageName(pkg.packageName)
                }
                when (src) {
                    "com.android.vending" -> "Play Store"
                    null, "" -> if (isSys) "Pre-installed" else "Sideload"
                    else -> src.substringAfterLast('.')
                }
            }.getOrDefault(if (isSys) "Pre-installed" else "Sideload")

            AppEntrySummary(
                packageName = pkg.packageName,
                appName = label,
                versionName = pkg.versionName.orEmpty().ifBlank { "—" },
                versionCode = vCode,
                targetSdk = ai.targetSdkVersion,
                minSdk = minSdk,
                isSystem = isSys,
                isEnabled = ai.enabled,
                isDebuggable = isDbg,
                apkSizeBytes = apkBytes,
                apkSizeReadable = if (apkBytes > 0L) DeviceInfoShell.formatBytes(apkBytes) else "—",
                splitCount = splitCount,
                primaryAbi = abi,
                installerSource = installer,
                firstInstallTime = pkg.firstInstallTime,
                lastUpdateTime = pkg.lastUpdateTime
            )
        }.sortedBy { it.appName.lowercase(Locale.US) }
    }

    fun loadAppDetail(context: Context, summary: AppEntrySummary): AppDetailPayload {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or
            PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES

        val pkg = runCatching {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(summary.packageName, flags)
        }.getOrNull()

        val ai = pkg?.applicationInfo
        val uid = ai?.uid ?: -1
        val sourceDir = ai?.sourceDir.orEmpty().ifBlank { "—" }
        val dataDir = ai?.dataDir.orEmpty().ifBlank { "—" }

        // Signing certificate X.509
        var sha256 = "—"
        var issuer = "—"
        var validity = "—"
        runCatching {
            val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val si = pkg?.signingInfo
                val sigs = if (si?.hasMultipleSigners() == true) si.apkContentsSigners else si?.signingCertificateHistory
                sigs?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                pkg?.signatures?.firstOrNull()?.toByteArray()
            }
            if (sigBytes != null) {
                val digest = MessageDigest.getInstance("SHA-256").digest(sigBytes)
                sha256 = digest.joinToString(":") { "%02X".format(it) }
                val cf = CertificateFactory.getInstance("X.509")
                val cert = cf.generateCertificate(ByteArrayInputStream(sigBytes)) as? X509Certificate
                if (cert != null) {
                    issuer = cert.subjectX500Principal?.name.orEmpty().ifBlank { "—" }
                    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                    validity = "${sdf.format(cert.notBefore)} s/d ${sdf.format(cert.notAfter)}"
                }
            }
        }

        // Permissions granted vs denied
        val granted = mutableListOf<String>()
        val denied = mutableListOf<String>()
        val reqPerms = pkg?.requestedPermissions
        val reqFlags = pkg?.requestedPermissionsFlags
        if (reqPerms != null) {
            for (i in reqPerms.indices) {
                val isGranted = reqFlags != null && i < reqFlags.size && (reqFlags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                if (isGranted) granted += reqPerms[i] else denied += reqPerms[i]
            }
        }

        val acts = pkg?.activities?.map { it.name.removePrefix(summary.packageName) }.orEmpty()
        val srvs = pkg?.services?.map { it.name.removePrefix(summary.packageName) }.orEmpty()
        val rcvs = pkg?.receivers?.map { it.name.removePrefix(summary.packageName) }.orEmpty()
        val prvs = pkg?.providers?.map { it.name.removePrefix(summary.packageName) }.orEmpty()

        val nativeLibs = runCatching {
            val dir = ai?.nativeLibraryDir?.let { File(it) }
            if (dir != null && dir.exists() && dir.isDirectory) {
                dir.listFiles()?.map { "${it.name} (${DeviceInfoShell.formatBytes(it.length())})" }?.sorted().orEmpty()
            } else emptyList()
        }.getOrDefault(emptyList())

        return AppDetailPayload(
            summary = summary,
            uid = uid,
            sourceDir = sourceDir,
            dataDir = dataDir,
            signingSha256 = sha256,
            signingIssuer = issuer,
            signingValidity = validity,
            permissionsGranted = granted.sorted(),
            permissionsDenied = denied.sorted(),
            activities = acts,
            services = srvs,
            receivers = rcvs,
            providers = prvs,
            nativeLibs = nativeLibs
        )
    }
}
