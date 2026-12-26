package com.noir.lynx.feature.deviceinfo.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.noir.lynx.feature.deviceinfo.model.AppDetailPayload
import com.noir.lynx.feature.deviceinfo.model.AppEntrySummary
import kotlinx.coroutines.CancellationException
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipFile

/**
 * Fast lazy-loaded App Inspector probe for Tab 10 (Aplikasi).
 * Loads all installed packages quickly without heavy flags, and fetches deep
 * signing certificates (supporting APK v3 key rotation & multi-signer), permissions
 * (granted/denied), components, & native libs (including extractNativeLibs="false") on-tap.
 */
object AppInspectorProbe {

    fun loadAllApps(context: Context): List<AppEntrySummary> {
        val pm = context.packageManager
        val pkgs = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return emptyList()
        }
        return pkgs.mapNotNull { pkg ->
            val ai = pkg.applicationInfo ?: return@mapNotNull null
            val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isDbg = (ai.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            val label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(pkg.packageName)
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkg.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkg.versionCode.toLong()
            }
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
                val libDirName = ai.nativeLibraryDir?.let { File(it).name.lowercase(Locale.US) }.orEmpty()
                when (libDirName) {
                    "arm64", "arm64-v8a" -> "arm64-v8a"
                    "arm", "armeabi-v7a" -> "armeabi-v7a"
                    "x86_64" -> "x86_64"
                    "x86" -> "x86"
                    "riscv64" -> "riscv64"
                    else -> "No Native Lib"
                }
            }

            val baseInstaller = try {
                val src = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    pm.getInstallSourceInfo(pkg.packageName).installingPackageName
                } else {
                    @Suppress("DEPRECATION")
                    pm.getInstallerPackageName(pkg.packageName)
                }
                mapInstallerLabel(src, isSys)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (isSys) "Pre-installed" else "Sideload"
            }
            val installer = if (isDbg) "$baseInstaller · DEBUGGABLE" else baseInstaller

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
        val rawFlags = (PackageManager.GET_PERMISSIONS or
            PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }).toLong()

        val pkg = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(summary.packageName, PackageManager.PackageInfoFlags.of(rawFlags))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(summary.packageName, rawFlags.toInt())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

        val ai = pkg?.applicationInfo
        val uid = ai?.uid ?: -1
        val sourceDir = ai?.sourceDir.orEmpty().ifBlank { "—" }
        val dataDir = ai?.dataDir.orEmpty().ifBlank { "—" }

        // Signing certificate(s) X.509 — handle APK v3 key rotation (lastOrNull!) & multi-signer APKs
        var sha256 = "—"
        var issuer = "—"
        var validity = "—"
        try {
            val cf = CertificateFactory.getInstance("X.509")
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val sigList: List<ByteArray>
            var rotationNote = ""

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val si = pkg?.signingInfo
                if (si?.hasMultipleSigners() == true) {
                    sigList = si.apkContentsSigners?.map { it.toByteArray() }.orEmpty()
                } else {
                    val history = si?.signingCertificateHistory.orEmpty()
                    if (history.size > 1) {
                        rotationNote = " (Rotasi v3: ${history.size} cert, aktif terbaru)"
                    }
                    // lastOrNull() is the CURRENT active signing certificate after APK v3 key rotation
                    sigList = listOfNotNull(history.lastOrNull()?.toByteArray())
                }
            } else {
                @Suppress("DEPRECATION")
                sigList = pkg?.signatures?.map { it.toByteArray() }.orEmpty()
            }

            if (sigList.isNotEmpty()) {
                val multi = sigList.size > 1
                val shaLines = mutableListOf<String>()
                val issuerLines = mutableListOf<String>()
                val validityLines = mutableListOf<String>()
                sigList.forEachIndexed { idx, sigBytes ->
                    val prefix = if (multi) "[${idx + 1}] " else ""
                    val digest = MessageDigest.getInstance("SHA-256").digest(sigBytes)
                    shaLines += prefix + digest.joinToString(":") { "%02X".format(it) }
                    val cert = cf.generateCertificate(ByteArrayInputStream(sigBytes)) as? X509Certificate
                    if (cert != null) {
                        val iss = cert.issuerX500Principal?.name.orEmpty().ifBlank { "—" }
                        val subj = cert.subjectX500Principal?.name.orEmpty().ifBlank { "—" }
                        issuerLines += prefix + if (iss == subj) iss else "$iss (Subject: $subj)"
                        validityLines += prefix + "${sdf.format(cert.notBefore)} s/d ${sdf.format(cert.notAfter)}$rotationNote"
                    }
                }
                sha256 = shaLines.joinToString("\n").ifBlank { "—" }
                issuer = issuerLines.joinToString("\n").ifBlank { "—" }
                validity = validityLines.joinToString("\n").ifBlank { "—" }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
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

        // Enumerate native libs from nativeLibraryDir, falling back to ZipFile scan of base + split APKs
        // when extractNativeLibs="false" leaves nativeLibraryDir empty.
        val nativeLibs = try {
            val dir = ai?.nativeLibraryDir?.let { File(it) }
            val extracted = if (dir != null && dir.exists() && dir.isDirectory) {
                dir.listFiles()
                    ?.filter { it.isFile && it.name.endsWith(".so", ignoreCase = true) }
                    ?.map { "${it.name} (${DeviceInfoShell.formatBytes(it.length())})" }
                    ?.sorted()
                    .orEmpty()
            } else emptyList()

            if (extracted.isNotEmpty()) {
                extracted
            } else {
                val apkPaths = buildList {
                    ai?.sourceDir?.takeIf { it.isNotBlank() }?.let { add(it) }
                    ai?.splitSourceDirs?.forEach { if (!it.isNullOrBlank()) add(it) }
                }
                val fromZip = linkedSetOf<String>()
                for (apkPath in apkPaths) {
                    val apkFile = File(apkPath)
                    if (!apkFile.isFile || !apkFile.canRead()) continue
                    try {
                        ZipFile(apkFile).use { zip ->
                            val entries = zip.entries()
                            while (entries.hasMoreElements()) {
                                val entry = entries.nextElement()
                                val name = entry.name
                                if (name.startsWith("lib/") && name.endsWith(".so", ignoreCase = true) && !entry.isDirectory) {
                                    val rel = name.removePrefix("lib/")
                                    val sizeBytes = if (entry.size >= 0L) entry.size else entry.compressedSize
                                    val sizeText = if (sizeBytes >= 0L) DeviceInfoShell.formatBytes(sizeBytes) else "ukuran ?"
                                    fromZip += "$rel ($sizeText)"
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }
                fromZip.sorted()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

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

    private fun mapInstallerLabel(pkgName: String?, isSystem: Boolean): String = when (pkgName) {
        null, "" -> if (isSystem) "Pre-installed" else "Sideload"
        "com.android.vending" -> "Google Play Store"
        "com.aurora.store" -> "Aurora Store"
        "org.fdroid.fdroid" -> "F-Droid"
        "com.looker.droidify", "com.machiav3lli.fdroid" -> "Droid-ify / Neo Store"
        "com.android.shell" -> "ADB Shell"
        "com.google.android.packageinstaller" -> "Google Package Installer"
        "com.android.packageinstaller" -> "Android Package Installer"
        "com.xiaomi.mipicks", "com.xiaomi.discover" -> "Xiaomi GetApps"
        "com.miui.packageinstaller" -> "MIUI Package Installer"
        "com.sec.android.app.samsungapps" -> "Samsung Galaxy Store"
        "com.samsung.android.packageinstaller" -> "Samsung Package Installer"
        "com.huawei.appmarket" -> "Huawei AppGallery"
        "com.heytap.market", "com.oppo.market" -> "OPPO / HeyTap Market"
        "com.bbk.appstore", "com.vivo.appstore" -> "Vivo App Store"
        "com.transsion.palm.store" -> "Palm Store (Transsion)"
        "com.apkpure.aegon" -> "APKPure"
        "com.amazon.venezia" -> "Amazon Appstore"
        "com.github.android" -> "GitHub"
        "org.telegram.messenger", "org.telegram.messenger.web" -> "Telegram"
        "dev.imranr.obtainium", "dev.imranr.obtainium.fdroid" -> "Obtainium"
        else -> pkgName
    }
}
