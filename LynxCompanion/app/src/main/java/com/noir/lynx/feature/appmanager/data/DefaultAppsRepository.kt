package com.noir.lynx.feature.appmanager.data

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.webkit.MimeTypeMap
import com.noir.lynx.BuildConfig
import com.noir.lynx.core.apps.CoreAppInfo
import com.noir.lynx.core.apps.LynxAppCatalog
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.core.storage.LynxStoragePaths
import com.noir.lynx.feature.appmanager.model.AppLinkDomainEntry
import com.noir.lynx.feature.appmanager.model.AppLinkDomainState
import com.noir.lynx.feature.appmanager.model.AppLinkPackageEntry
import com.noir.lynx.feature.appmanager.model.DefaultsBackupFileSummary
import com.noir.lynx.feature.appmanager.model.DefaultsBackupPayload
import com.noir.lynx.feature.appmanager.model.DefaultsDiffStatus
import com.noir.lynx.feature.appmanager.model.DefaultsRestoreDiffItem
import com.noir.lynx.feature.appmanager.model.DefaultsRoleBackupItem
import com.noir.lynx.feature.appmanager.model.DefaultsWebLinkBackupItem
import com.noir.lynx.feature.appmanager.model.ExtensionCategory
import com.noir.lynx.feature.appmanager.model.ExtensionHandlerEntry
import com.noir.lynx.feature.appmanager.model.FreezeActionResult
import com.noir.lynx.feature.appmanager.model.HandlerCandidate
import com.noir.lynx.feature.appmanager.model.SystemRoleEntry
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * DefaultAppsRepository — Complete Android 8–16 engine for:
 * 1. Official Android system roles (`RoleManager` + Autofill + Camera fallback).
 * 2. Comprehensive daily + expert file extensions & URI schemes (plus custom lookup).
 * 3. Real per-app & per-domain Web Links / App Links with conflict detection.
 * 4. Portable JSON backup & restore (`lynx_defaults_backup_v1`).
 *
 * Security rules:
 * - Every shell argument passes strict allowlist checks (`isSafePackageName`, `isSafeDomain`,
 *   `isSafeRoleName`, `isSafeComponentClass`) + `ShellEscape.quote`.
 * - Never executes `exit 0` inside libsu's persistent root shell.
 * - Zero hardcoded domain/brand names; zero backend/CLI strings exposed to UI copy.
 */
object DefaultAppsRepository {
    private const val ROLE_BROWSER = "android.app.role.BROWSER"
    private const val ROLE_DIALER = "android.app.role.DIALER"
    private const val ROLE_SMS = "android.app.role.SMS"
    private const val ROLE_HOME = "android.app.role.HOME"
    private const val ROLE_ASSISTANT = "android.app.role.ASSISTANT"
    private const val ROLE_CALL_SCREENING = "android.app.role.CALL_SCREENING"
    private const val ROLE_NOTES = "android.app.role.NOTES"
    private const val ROLE_WALLET = "android.app.role.WALLET"

    private const val AUTOFILL_SERVICE_ACTION = "android.service.autofill.AutofillService"

    // Serializes all role / App Links / preferred-activity shell mutations so rapid taps never race.
    private val mutationMutex = Mutex()

    // Curated fallback MIME table for expert extensions that Android's MimeTypeMap often misses.
    private val EXTRA_MIME_MAP: Map<String, List<String>> = mapOf(
        "md" to listOf("text/markdown", "text/plain"),
        "markdown" to listOf("text/markdown", "text/plain"),
        "json" to listOf("application/json", "text/json", "text/plain"),
        "yaml" to listOf("application/x-yaml", "text/yaml", "text/plain"),
        "yml" to listOf("application/x-yaml", "text/yaml", "text/plain"),
        "toml" to listOf("application/toml", "text/plain"),
        "ini" to listOf("text/plain"),
        "cfg" to listOf("text/plain"),
        "conf" to listOf("text/plain"),
        "log" to listOf("text/plain"),
        "csv" to listOf("text/csv", "text/comma-separated-values", "text/plain"),
        "tsv" to listOf("text/tab-separated-values", "text/plain"),
        "sh" to listOf("application/x-sh", "text/x-sh", "text/plain"),
        "py" to listOf("text/x-python", "text/plain"),
        "kt" to listOf("text/x-kotlin", "text/plain"),
        "java" to listOf("text/x-java-source", "text/plain"),
        "js" to listOf("application/javascript", "text/javascript", "text/plain"),
        "ts" to listOf("text/typescript", "text/plain"),
        "sql" to listOf("application/sql", "text/x-sql", "text/plain"),
        "diff" to listOf("text/x-diff", "text/plain"),
        "patch" to listOf("text/x-patch", "text/plain"),
        "xml" to listOf("application/xml", "text/xml"),
        "lua" to listOf("text/x-lua", "text/plain"),
        "rs" to listOf("text/rust", "text/plain"),
        "c" to listOf("text/x-csrc", "text/plain"),
        "cpp" to listOf("text/x-c++src", "text/plain"),
        "go" to listOf("text/x-go", "text/plain"),
        "env" to listOf("text/plain"),
        "prop" to listOf("text/plain"),
        "db" to listOf("application/vnd.sqlite3", "application/x-sqlite3", "application/octet-stream"),
        "sqlite" to listOf("application/vnd.sqlite3", "application/x-sqlite3", "application/octet-stream"),
        "rar" to listOf("application/vnd.rar", "application/x-rar-compressed", "application/x-rar"),
        "7z" to listOf("application/x-7z-compressed"),
        "tar" to listOf("application/x-tar"),
        "gz" to listOf("application/gzip", "application/x-gzip"),
        "tgz" to listOf("application/gzip", "application/x-compressed-tar"),
        "bz2" to listOf("application/x-bzip2"),
        "xz" to listOf("application/x-xz"),
        "zst" to listOf("application/zstd", "application/octet-stream"),
        "iso" to listOf("application/x-iso9660-image", "application/octet-stream"),
        "img" to listOf("application/octet-stream"),
        "apk" to listOf("application/vnd.android.package-archive"),
        "apks" to listOf("application/zip", "application/octet-stream"),
        "xapk" to listOf("application/zip", "application/octet-stream"),
        "aab" to listOf("application/octet-stream"),
        "epub" to listOf("application/epub+zip"),
        "mobi" to listOf("application/x-mobipocket-ebook", "application/octet-stream"),
        "fb2" to listOf("application/x-fictionbook+xml", "text/xml"),
        "cbz" to listOf("application/vnd.comicbook+zip", "application/x-cbz", "application/zip"),
        "cbr" to listOf("application/vnd.comicbook-rar", "application/x-cbr", "application/x-rar-compressed"),
        "djvu" to listOf("image/vnd.djvu", "image/x-djvu"),
        "xps" to listOf("application/vnd.ms-xpsdocument", "application/oxps"),
        "srt" to listOf("application/x-subrip", "text/plain"),
        "ass" to listOf("text/x-ssa", "text/x-ass", "text/plain"),
        "ssa" to listOf("text/x-ssa", "text/plain"),
        "vtt" to listOf("text/vtt", "text/plain"),
        "mkv" to listOf("video/x-matroska", "video/*"),
        "webm" to listOf("video/webm", "video/*"),
        "flv" to listOf("video/x-flv", "video/*"),
        "m3u" to listOf("audio/x-mpegurl", "application/vnd.apple.mpegurl"),
        "m3u8" to listOf("application/vnd.apple.mpegurl", "audio/x-mpegurl"),
        "flac" to listOf("audio/flac", "audio/*"),
        "opus" to listOf("audio/opus", "audio/ogg", "audio/*"),
        "alac" to listOf("audio/mp4", "audio/*"),
        "heic" to listOf("image/heic", "image/heif", "image/*"),
        "heif" to listOf("image/heif", "image/heic", "image/*"),
        "webp" to listOf("image/webp", "image/*"),
        "svg" to listOf("image/svg+xml", "image/*"),
        "dng" to listOf("image/x-adobe-dng", "image/*"),
        "raw" to listOf("image/x-dcraw", "image/*"),
        "psd" to listOf("image/vnd.adobe.photoshop", "application/octet-stream"),
        "gpx" to listOf("application/gpx+xml", "text/xml"),
        "kml" to listOf("application/vnd.google-earth.kml+xml", "text/xml"),
        "vcf" to listOf("text/x-vcard", "text/vcard"),
        "ics" to listOf("text/calendar"),
        "torrent" to listOf("application/x-bittorrent"),
        "pcap" to listOf("application/vnd.tcpdump.pcap", "application/octet-stream")
    )

    private fun runRootOut(cmd: String): Pair<Boolean, List<String>> = runCatching {
        val res = Shell.cmd(cmd).exec()
        res.isSuccess to res.out
    }.getOrDefault(false to emptyList())

    // ── Candidate & Smart Sorting Helpers ────────────────────────────────────

    private fun sortCandidates(list: List<HandlerCandidate>): List<HandlerCandidate> =
        list.sortedWith(
            compareByDescending<HandlerCandidate> { it.isCurrent }
                .thenBy { it.isSystem }
                .thenBy { it.appLabel.lowercase(Locale.ROOT) }
                .thenBy { it.activityLabel.lowercase(Locale.ROOT) }
        )

    private fun buildCandidatesFromResolveInfos(
        pm: PackageManager,
        catalogByPkg: Map<String, CoreAppInfo>,
        infos: List<ResolveInfo>,
        currentPkg: String?
    ): List<HandlerCandidate> {
        val seen = HashSet<String>()
        val result = ArrayList<HandlerCandidate>()
        for (ri in infos) {
            val ai = ri.activityInfo ?: continue
            val pkg = ai.packageName?.takeIf { it.isNotBlank() && it != "android" && it != "com.android.intentresolver" } ?: continue
            val cls = ai.name.orEmpty()
            val key = "$pkg/$cls"
            if (!seen.add(key)) continue
            val core = catalogByPkg[pkg]
            val appLabel = core?.label ?: runCatching { pm.getApplicationLabel(ai.applicationInfo).toString() }.getOrDefault(pkg)
            val actLabel = runCatching { ri.loadLabel(pm).toString().trim() }.getOrDefault("")
            result.add(
                HandlerCandidate(
                    packageName = pkg,
                    activityName = cls,
                    activityLabel = if (actLabel.equals(appLabel, ignoreCase = true)) "" else actLabel,
                    appLabel = appLabel,
                    isSystem = core?.isSystem ?: ((ai.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0),
                    versionName = core?.versionName.orEmpty(),
                    isCurrent = pkg == currentPkg
                )
            )
        }
        // Keep only duplicate activities when labels actually differ (so users see Viewer vs Editor!)
        val byPkg = result.groupBy { it.packageName }
        val compacted = byPkg.values.flatMap { group ->
            if (group.size <= 1) group
            else {
                val distinctLabels = group.distinctBy { it.activityLabel.lowercase(Locale.ROOT) }
                if (distinctLabels.size > 1) distinctLabels else listOf(group.first())
            }
        }
        return sortCandidates(compacted)
    }

    private fun queryActivities(pm: PackageManager, intent: Intent): List<ResolveInfo> =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            }
        }.getOrDefault(emptyList())

    private fun resolveDefaultPackage(pm: PackageManager, intent: Intent): String? {
        val ri = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrNull()
        val pkg = ri?.activityInfo?.packageName
        return pkg?.takeIf { it.isNotBlank() && it != "android" && it != "com.android.intentresolver" }
    }

    private fun readRoleHolder(roleName: String): String? {
        if (!ShellEscape.isSafeRoleName(roleName)) return null
        val (ok, lines) = runRootOut("cmd role get-role-holders --user 0 ${ShellEscape.quote(roleName)} 2>/dev/null")
        if (!ok) return null
        val token = lines.joinToString(" ").trim().split(Regex("\\s+")).firstOrNull()
        return token?.takeIf { ShellEscape.isSafePackageName(it) }
    }

    // ── 1. System Roles (Official Android Roles + Autofill + Camera) ─────────

    private data class RoleSpec(
        val id: String,
        val roleName: String?,
        val labelId: String,
        val labelEn: String,
        val descId: String,
        val descEn: String,
        val probeIntent: Intent,
        val minApi: Int = Build.VERSION_CODES.O,
        val isAutofill: Boolean = false
    )

    private fun roleSpecs(): List<RoleSpec> = listOf(
        RoleSpec(
            "browser", ROLE_BROWSER, "Browser", "Browser",
            "Membuka tautan situs dan alamat web", "Opens web links and websites",
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        ),
        RoleSpec(
            "dialer", ROLE_DIALER, "Telepon", "Phone",
            "Menangani panggilan masuk dan keluar", "Handles incoming and outgoing calls",
            Intent(Intent.ACTION_DIAL)
        ),
        RoleSpec(
            "sms", ROLE_SMS, "SMS & pesan", "SMS & messages",
            "Mengirim dan menerima pesan teks SMS", "Sends and receives SMS text messages",
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:000"))
        ),
        RoleSpec(
            "home", ROLE_HOME, "Beranda (Launcher)", "Home (Launcher)",
            "Layar utama dan daftar aplikasi", "Home screen and app drawer",
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        ),
        RoleSpec(
            "assistant", ROLE_ASSISTANT, "Asisten digital", "Digital assistant",
            "Perintah suara dan pintasan asisten", "Voice actions and assistant shortcut",
            Intent(Intent.ACTION_ASSIST)
        ),
        RoleSpec(
            "call_screening", ROLE_CALL_SCREENING, "Penyaring panggilan", "Call screening",
            "Deteksi spam dan pemblokiran telepon", "Spam detection and call blocking",
            Intent(Intent.ACTION_DIAL),
            minApi = Build.VERSION_CODES.Q
        ),
        RoleSpec(
            "autofill", null, "Pengisi otomatis", "Autofill service",
            "Kata sandi, email, dan formulir", "Passwords, emails, and forms",
            Intent(AUTOFILL_SERVICE_ACTION),
            minApi = Build.VERSION_CODES.O,
            isAutofill = true
        ),
        RoleSpec(
            "notes", ROLE_NOTES, "Aplikasi catatan", "Notes app",
            "Pintasan catatan cepat sistem", "Quick notes system shortcut",
            Intent("android.intent.action.CREATE_NOTE"),
            minApi = Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        ),
        RoleSpec(
            "wallet", ROLE_WALLET, "Dompet & NFC", "Wallet & NFC",
            "Pembayaran nirsentuh dan kartu", "Contactless payments and cards",
            Intent("android.nfc.cardemulation.action.ACTION_CHANGE_DEFAULT"),
            minApi = 35
        ),
        RoleSpec(
            "camera", null, "Kamera", "Camera",
            "Menangani permintaan ambil foto aplikasi", "Handles photo capture requests",
            Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        )
    )

    suspend fun loadSystemRoles(
        context: Context,
        forceCatalogRefresh: Boolean = false
    ): List<SystemRoleEntry> {
        val appCtx = context.applicationContext
        val catalog = LynxAppCatalog.getApps(appCtx, forceRefresh = forceCatalogRefresh)
        val byPkg = catalog.associateBy { it.packageName }

        return withContext(Dispatchers.IO) {
            val pm = appCtx.packageManager
            val rm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appCtx.getSystemService(Context.ROLE_SERVICE) as? RoleManager
            } else null

            // Batch role check? Only query roles that are actually available on this Android version.
            roleSpecs().mapNotNull { spec ->
                if (Build.VERSION.SDK_INT < spec.minApi) return@mapNotNull null

                if (spec.isAutofill) {
                    val currentRaw = runCatching {
                        Settings.Secure.getString(appCtx.contentResolver, "autofill_service")
                    }.getOrNull().orEmpty()
                    val currentPkg = currentRaw.substringBefore('/').takeIf { ShellEscape.isSafePackageName(it) }
                    val services = runCatching {
                        val intent = Intent(AUTOFILL_SERVICE_ACTION)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
                        } else {
                            @Suppress("DEPRECATION")
                            pm.queryIntentServices(intent, PackageManager.MATCH_ALL)
                        }
                    }.getOrDefault(emptyList())

                    val cands = sortCandidates(
                        services.mapNotNull { ri ->
                            val si = ri.serviceInfo ?: return@mapNotNull null
                            val pkg = si.packageName?.takeIf { ShellEscape.isSafePackageName(it) } ?: return@mapNotNull null
                            val core = byPkg[pkg]
                            val appLabel = core?.label ?: runCatching { pm.getApplicationLabel(si.applicationInfo).toString() }.getOrDefault(pkg)
                            HandlerCandidate(
                                packageName = pkg,
                                activityName = si.name.orEmpty(),
                                activityLabel = "",
                                appLabel = appLabel,
                                isSystem = core?.isSystem ?: ((si.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0),
                                versionName = core?.versionName.orEmpty(),
                                isCurrent = pkg == currentPkg
                            )
                        }.distinctBy { it.packageName }
                    )
                    if (cands.isEmpty() && currentPkg == null) return@mapNotNull null
                    return@mapNotNull SystemRoleEntry(
                        id = spec.id,
                        roleName = null,
                        labelId = spec.labelId,
                        labelEn = spec.labelEn,
                        descriptionId = spec.descId,
                        descriptionEn = spec.descEn,
                        currentPackage = currentPkg,
                        candidatePackages = cands.map { it.packageName },
                        candidates = cands,
                        isSupported = true,
                        supportsDirectSet = true,
                        isAutofillRole = true
                    )
                }

                val roleAvailable = spec.roleName != null &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    (runCatching { rm?.isRoleAvailable(spec.roleName) }.getOrNull() == true)

                val resolveInfos = queryActivities(pm, spec.probeIntent)
                val roleHolder = if (roleAvailable) readRoleHolder(spec.roleName) else null
                val current = roleHolder ?: resolveDefaultPackage(pm, spec.probeIntent)
                val cands = buildCandidatesFromResolveInfos(pm, byPkg, resolveInfos, current)

                // For CALL_SCREENING on Android 10+, query CallScreeningService candidates instead of dialer intents
                val finalCands = if (spec.id == "call_screening") {
                    val svcs = runCatching {
                        val i = Intent("android.telecom.CallScreeningService")
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            pm.queryIntentServices(i, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
                        } else {
                            @Suppress("DEPRECATION")
                            pm.queryIntentServices(i, PackageManager.MATCH_ALL)
                        }
                    }.getOrDefault(emptyList())
                    sortCandidates(
                        svcs.mapNotNull { ri ->
                            val si = ri.serviceInfo ?: return@mapNotNull null
                            val pkg = si.packageName?.takeIf { ShellEscape.isSafePackageName(it) } ?: return@mapNotNull null
                            val core = byPkg[pkg]
                            val appLabel = core?.label ?: runCatching { pm.getApplicationLabel(si.applicationInfo).toString() }.getOrDefault(pkg)
                            HandlerCandidate(
                                packageName = pkg,
                                activityName = si.name.orEmpty(),
                                appLabel = appLabel,
                                isSystem = core?.isSystem ?: false,
                                versionName = core?.versionName.orEmpty(),
                                isCurrent = pkg == current
                            )
                        }.distinctBy { it.packageName }
                    )
                } else cands

                if (!roleAvailable && finalCands.isEmpty() && current == null) return@mapNotNull null

                SystemRoleEntry(
                    id = spec.id,
                    roleName = if (roleAvailable) spec.roleName else null,
                    labelId = spec.labelId,
                    labelEn = spec.labelEn,
                    descriptionId = spec.descId,
                    descriptionEn = spec.descEn,
                    currentPackage = current,
                    candidatePackages = if (current != null && finalCands.none { it.packageName == current }) {
                        listOf(current) + finalCands.map { it.packageName }
                    } else finalCands.map { it.packageName }.distinct(),
                    candidates = finalCands,
                    isSupported = roleAvailable || finalCands.isNotEmpty() || current != null,
                    supportsDirectSet = roleAvailable
                )
            }
        }
    }

    suspend fun setSystemRole(role: SystemRoleEntry, candidate: HandlerCandidate): FreezeActionResult =
        withContext(Dispatchers.IO) {
            mutationMutex.withLock {
            val pkg = candidate.packageName
            if (!ShellEscape.isSafePackageName(pkg)) {
                return@withContext FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }

            if (role.isAutofillRole) {
                val cls = candidate.activityName.trim()
                if (!ShellEscape.isSafeComponentClass(cls)) {
                    return@withContext FreezeActionResult(false, "Layanan pengisi otomatis tidak valid.", "Invalid autofill service.")
                }
                val comp = "$pkg/$cls"
                val (ok, _) = runRootOut("settings put secure autofill_service ${ShellEscape.quote(comp)} 2>/dev/null")
                return@withContext if (ok) {
                    FreezeActionResult(true, "Pengisi otomatis diperbarui.", "Autofill service updated.")
                } else {
                    FreezeActionResult(false, "Ubah lewat pengaturan sistem perangkat.", "Change it in system settings.")
                }
            }

            val rn = role.roleName
            if (rn != null && ShellEscape.isSafeRoleName(rn) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val (ok, _) = runRootOut("cmd role add-role-holder --user 0 ${ShellEscape.quote(rn)} ${ShellEscape.quote(pkg)} 1 2>/dev/null")
                if (ok) {
                    return@withContext FreezeActionResult(true, "Peran sistem diperbarui.", "System role updated.")
                }
            }
            FreezeActionResult(
                false,
                "Kategori ini perlu diatur lewat halaman default sistem Android.",
                "Adjust this category in Android default app settings."
            )
            }
        }

    // ── 2. Comprehensive Daily + Expert File Extensions & URI Schemes ────────

    private data class ExtSpec(
        val id: String,
        val ext: String,
        val labelId: String,
        val labelEn: String,
        val mime: String,
        val mimeAliases: List<String> = emptyList(),
        val category: ExtensionCategory,
        val action: String = Intent.ACTION_VIEW,
        val sampleUri: String,
        val sampleScheme: String? = "content",
        val isMimeTyped: Boolean = true
    )

    private fun builtInExtensionSpecs(): List<ExtSpec> = listOf(
        // Dokumen & e-book
        ExtSpec("pdf", ".pdf", "Dokumen PDF", "PDF document", "application/pdf", listOf("application/x-pdf"), ExtensionCategory.DOCS, sampleUri = "content://example/file.pdf"),
        ExtSpec("doc", ".doc / .docx", "Dokumen Word", "Word document", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", listOf("application/msword"), ExtensionCategory.DOCS, sampleUri = "content://example/doc.docx"),
        ExtSpec("xls", ".xls / .xlsx", "Spreadsheet Excel", "Excel spreadsheet", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", listOf("application/vnd.ms-excel"), ExtensionCategory.DOCS, sampleUri = "content://example/sheet.xlsx"),
        ExtSpec("ppt", ".ppt / .pptx", "Presentasi Slide", "Slide presentation", "application/vnd.openxmlformats-officedocument.presentationml.presentation", listOf("application/vnd.ms-powerpoint"), ExtensionCategory.DOCS, sampleUri = "content://example/deck.pptx"),
        ExtSpec("odt", ".odt", "Dokumen OpenDocument", "OpenDocument text", "application/vnd.oasis.opendocument.text", emptyList(), ExtensionCategory.DOCS, sampleUri = "content://example/doc.odt"),
        ExtSpec("ods", ".ods", "Tabel OpenDocument", "OpenDocument sheet", "application/vnd.oasis.opendocument.spreadsheet", emptyList(), ExtensionCategory.DOCS, sampleUri = "content://example/sheet.ods"),
        ExtSpec("rtf", ".rtf", "Teks berformat", "Rich text document", "application/rtf", listOf("text/rtf"), ExtensionCategory.DOCS, sampleUri = "content://example/doc.rtf"),
        ExtSpec("epub", ".epub", "Buku digital EPUB", "EPUB e-book", "application/epub+zip", listOf("application/x-epub+zip"), ExtensionCategory.DOCS, sampleUri = "content://example/book.epub"),
        ExtSpec("cbz", ".cbz / .cbr", "Komik digital", "Digital comic", "application/vnd.comicbook+zip", listOf("application/x-cbz", "application/vnd.comicbook-rar", "application/x-cbr"), ExtensionCategory.DOCS, sampleUri = "content://example/comic.cbz"),
        ExtSpec("djvu", ".djvu", "Dokumen DjVu", "DjVu document", "image/vnd.djvu", listOf("image/x-djvu"), ExtensionCategory.DOCS, sampleUri = "content://example/scan.djvu"),
        ExtSpec("xps", ".xps / .oxps", "Dokumen XPS", "XPS document", "application/vnd.ms-xpsdocument", listOf("application/oxps"), ExtensionCategory.DOCS, sampleUri = "content://example/doc.xps"),

        // Teks, data & kode (ekspert)
        ExtSpec("txt", ".txt", "Teks polos", "Plain text", "text/plain", emptyList(), ExtensionCategory.TEXT_DEV, sampleUri = "content://example/note.txt"),
        ExtSpec("md", ".md", "Markdown", "Markdown", "text/markdown", listOf("text/x-markdown", "text/plain"), ExtensionCategory.TEXT_DEV, sampleUri = "content://example/readme.md"),
        ExtSpec("csv", ".csv / .tsv", "Data tabel CSV", "CSV table data", "text/csv", listOf("text/comma-separated-values", "text/tab-separated-values"), ExtensionCategory.TEXT_DEV, sampleUri = "content://example/data.csv"),
        ExtSpec("json", ".json", "Data JSON", "JSON data", "application/json", listOf("text/json"), ExtensionCategory.TEXT_DEV, sampleUri = "content://example/data.json"),
        ExtSpec("xml", ".xml", "Berkas XML", "XML file", "application/xml", listOf("text/xml"), ExtensionCategory.TEXT_DEV, sampleUri = "content://example/data.xml"),
        ExtSpec("yaml", ".yaml / .yml", "Konfigurasi YAML", "YAML config", "application/x-yaml", listOf("text/yaml", "text/x-yaml"), ExtensionCategory.TEXT_DEV, sampleUri = "content://example/config.yaml"),
        ExtSpec("log", ".log", "Berkas log", "Log file", "text/plain", listOf("text/x-log"), ExtensionCategory.TEXT_DEV, sampleUri = "content://example/app.log"),
        ExtSpec("ini", ".ini / .cfg / .conf", "Konfigurasi teks", "Text config", "text/plain", listOf("text/x-ini"), ExtensionCategory.TEXT_DEV, sampleUri = "content://example/settings.ini"),
        ExtSpec("sh", ".sh", "Skrip shell", "Shell script", "application/x-sh", listOf("text/x-sh", "text/x-shellscript"), ExtensionCategory.TEXT_DEV, sampleUri = "content://example/script.sh"),
        ExtSpec("code", ".py / .kt / .java", "Kode sumber", "Source code", "text/x-python", listOf("text/x-kotlin", "text/x-java-source"), ExtensionCategory.TEXT_DEV, sampleUri = "content://example/main.py"),
        ExtSpec("html", ".html / .htm", "Halaman web lokal", "Local HTML page", "text/html", listOf("application/xhtml+xml"), ExtensionCategory.TEXT_DEV, sampleUri = "content://example/index.html"),
        ExtSpec("webcode", ".css / .js", "Skrip & gaya web", "Web script & CSS", "text/css", listOf("text/javascript", "application/javascript"), ExtensionCategory.TEXT_DEV, sampleUri = "content://example/style.css"),
        ExtSpec("sql", ".sql / .db", "Skema & basis data", "SQL & database", "application/sql", listOf("application/vnd.sqlite3", "application/x-sqlite3"), ExtensionCategory.TEXT_DEV, sampleUri = "content://example/data.sql"),
        ExtSpec("patch", ".diff / .patch", "Patch kode", "Code patch", "text/x-diff", listOf("text/x-patch"), ExtensionCategory.TEXT_DEV, sampleUri = "content://example/fix.patch"),

        // Arsip & citra disk (terpisah akurat)
        ExtSpec("zip", ".zip", "Arsip ZIP", "ZIP archive", "application/zip", listOf("application/x-zip-compressed"), ExtensionCategory.ARCHIVE, sampleUri = "content://example/file.zip"),
        ExtSpec("rar", ".rar", "Arsip RAR", "RAR archive", "application/vnd.rar", listOf("application/x-rar-compressed", "application/x-rar"), ExtensionCategory.ARCHIVE, sampleUri = "content://example/file.rar"),
        ExtSpec("7z", ".7z", "Arsip 7-Zip", "7-Zip archive", "application/x-7z-compressed", emptyList(), ExtensionCategory.ARCHIVE, sampleUri = "content://example/file.7z"),
        ExtSpec("tar", ".tar", "Arsip TAR", "TAR archive", "application/x-tar", emptyList(), ExtensionCategory.ARCHIVE, sampleUri = "content://example/file.tar"),
        ExtSpec("gz", ".gz / .tgz", "Arsip GZIP", "GZIP archive", "application/gzip", listOf("application/x-gzip", "application/x-compressed-tar"), ExtensionCategory.ARCHIVE, sampleUri = "content://example/file.tgz"),
        ExtSpec("bz2", ".bz2 / .xz", "Arsip BZIP2 / XZ", "BZIP2 / XZ archive", "application/x-bzip2", listOf("application/x-xz"), ExtensionCategory.ARCHIVE, sampleUri = "content://example/file.xz"),
        ExtSpec("apk", ".apk", "Paket Android", "Android package", "application/vnd.android.package-archive", emptyList(), ExtensionCategory.ARCHIVE, sampleUri = "content://example/app.apk"),
        ExtSpec("apks", ".apks / .xapk", "Bundle aplikasi", "Split app bundle", "application/zip", listOf("application/octet-stream"), ExtensionCategory.ARCHIVE, sampleUri = "content://example/app.apks"),
        ExtSpec("iso", ".iso", "Citra disk ISO", "ISO disk image", "application/x-iso9660-image", listOf("application/octet-stream"), ExtensionCategory.ARCHIVE, sampleUri = "content://example/disk.iso"),
        ExtSpec("img", ".img", "Citra partisi", "Partition image", "application/octet-stream", emptyList(), ExtensionCategory.ARCHIVE, sampleUri = "content://example/boot.img"),

        // Video & subtitle
        ExtSpec("mp4", ".mp4", "Video MP4", "MP4 video", "video/mp4", listOf("video/*"), ExtensionCategory.VIDEO, sampleUri = "content://example/clip.mp4"),
        ExtSpec("mkv", ".mkv", "Video Matroska", "MKV video", "video/x-matroska", listOf("video/*"), ExtensionCategory.VIDEO, sampleUri = "content://example/movie.mkv"),
        ExtSpec("webm", ".webm", "Video WebM", "WebM video", "video/webm", listOf("video/*"), ExtensionCategory.VIDEO, sampleUri = "content://example/clip.webm"),
        ExtSpec("avi", ".avi / .mov", "Video AVI / MOV", "AVI / MOV video", "video/x-msvideo", listOf("video/quicktime", "video/*"), ExtensionCategory.VIDEO, sampleUri = "content://example/clip.avi"),
        ExtSpec("flv", ".flv / .ts", "Video FLV / TS", "FLV / TS stream", "video/x-flv", listOf("video/mp2t", "video/*"), ExtensionCategory.VIDEO, sampleUri = "content://example/clip.ts"),
        ExtSpec("3gp", ".3gp", "Video 3GP", "3GP video", "video/3gpp", listOf("video/*"), ExtensionCategory.VIDEO, sampleUri = "content://example/clip.3gp"),
        ExtSpec("m3u", ".m3u / .m3u8", "Daftar putar IPTV/stream", "Streaming playlist", "application/vnd.apple.mpegurl", listOf("audio/x-mpegurl"), ExtensionCategory.VIDEO, sampleUri = "content://example/list.m3u8"),
        ExtSpec("srt", ".srt", "Teks subtitle SRT", "SRT subtitles", "application/x-subrip", listOf("text/plain"), ExtensionCategory.VIDEO, sampleUri = "content://example/sub.srt"),
        ExtSpec("ass", ".ass / .ssa", "Teks subtitle bergaya", "ASS / SSA subtitles", "text/x-ssa", listOf("text/x-ass", "text/plain"), ExtensionCategory.VIDEO, sampleUri = "content://example/sub.ass"),
        ExtSpec("vtt", ".vtt", "Subtitle WebVTT", "WebVTT subtitles", "text/vtt", listOf("text/plain"), ExtensionCategory.VIDEO, sampleUri = "content://example/sub.vtt"),

        // Audio
        ExtSpec("mp3", ".mp3", "Audio MP3", "MP3 audio", "audio/mpeg", listOf("audio/*"), ExtensionCategory.AUDIO, sampleUri = "content://example/song.mp3"),
        ExtSpec("flac", ".flac", "Audio lossless FLAC", "FLAC lossless audio", "audio/flac", listOf("audio/*"), ExtensionCategory.AUDIO, sampleUri = "content://example/song.flac"),
        ExtSpec("m4a", ".m4a / .aac", "Audio AAC / M4A", "AAC / M4A audio", "audio/mp4", listOf("audio/aac", "audio/*"), ExtensionCategory.AUDIO, sampleUri = "content://example/song.m4a"),
        ExtSpec("ogg", ".ogg / .opus", "Audio OGG / Opus", "OGG / Opus audio", "audio/ogg", listOf("audio/opus", "audio/*"), ExtensionCategory.AUDIO, sampleUri = "content://example/song.opus"),
        ExtSpec("wav", ".wav", "Audio WAV", "WAV audio", "audio/wav", listOf("audio/x-wav", "audio/*"), ExtensionCategory.AUDIO, sampleUri = "content://example/song.wav"),
        ExtSpec("wma", ".wma / .alac", "Audio WMA / ALAC", "WMA / ALAC audio", "audio/x-ms-wma", listOf("audio/*"), ExtensionCategory.AUDIO, sampleUri = "content://example/song.wma"),
        ExtSpec("mid", ".mid / .midi", "Musik MIDI", "MIDI audio", "audio/midi", listOf("audio/x-midi"), ExtensionCategory.AUDIO, sampleUri = "content://example/song.mid"),

        // Gambar & desain
        ExtSpec("jpg", ".jpg / .jpeg", "Foto JPEG", "JPEG photo", "image/jpeg", listOf("image/*"), ExtensionCategory.IMAGE, sampleUri = "content://example/photo.jpg"),
        ExtSpec("png", ".png", "Gambar PNG", "PNG image", "image/png", listOf("image/*"), ExtensionCategory.IMAGE, sampleUri = "content://example/image.png"),
        ExtSpec("webp", ".webp", "Gambar WebP", "WebP image", "image/webp", listOf("image/*"), ExtensionCategory.IMAGE, sampleUri = "content://example/image.webp"),
        ExtSpec("heic", ".heic / .heif", "Foto efisiensi tinggi", "HEIC / HEIF photo", "image/heic", listOf("image/heif", "image/*"), ExtensionCategory.IMAGE, sampleUri = "content://example/photo.heic"),
        ExtSpec("gif", ".gif", "Animasi GIF", "GIF animation", "image/gif", listOf("image/*"), ExtensionCategory.IMAGE, sampleUri = "content://example/anim.gif"),
        ExtSpec("svg", ".svg", "Grafis vektor SVG", "SVG vector graphic", "image/svg+xml", listOf("image/*"), ExtensionCategory.IMAGE, sampleUri = "content://example/icon.svg"),
        ExtSpec("bmp", ".bmp / .tiff", "Bitmap & TIFF", "Bitmap & TIFF", "image/bmp", listOf("image/tiff", "image/*"), ExtensionCategory.IMAGE, sampleUri = "content://example/pic.bmp"),
        ExtSpec("raw", ".raw / .dng", "Foto mentah kamera", "Camera RAW / DNG", "image/x-adobe-dng", listOf("image/x-dcraw", "image/*"), ExtensionCategory.IMAGE, sampleUri = "content://example/photo.dng"),
        ExtSpec("psd", ".psd", "Berkas desain PSD", "PSD design file", "image/vnd.adobe.photoshop", listOf("application/octet-stream"), ExtensionCategory.IMAGE, sampleUri = "content://example/design.psd"),

        // Utilitas & skema URI
        ExtSpec("vcf", ".vcf", "Kontak vCard", "vCard contact", "text/x-vcard", listOf("text/vcard"), ExtensionCategory.UTILITY, sampleUri = "content://example/contact.vcf"),
        ExtSpec("ics", ".ics", "Acara kalender", "Calendar event", "text/calendar", emptyList(), ExtensionCategory.UTILITY, sampleUri = "content://example/event.ics"),
        ExtSpec("gpx", ".gpx / .kml", "Rute & peta GPS", "GPS track & map", "application/gpx+xml", listOf("application/vnd.google-earth.kml+xml"), ExtensionCategory.UTILITY, sampleUri = "content://example/route.gpx"),
        ExtSpec("torrent", ".torrent", "Berkas torrent", "Torrent file", "application/x-bittorrent", emptyList(), ExtensionCategory.UTILITY, sampleUri = "content://example/file.torrent"),
        ExtSpec("magnet", "magnet:", "Tautan magnet", "Magnet link", "Skema URI", emptyList(), ExtensionCategory.UTILITY, action = Intent.ACTION_VIEW, sampleUri = "magnet:?xt=urn:btih:0000000000000000000000000000000000000000", sampleScheme = "magnet", isMimeTyped = false),
        ExtSpec("mailto", "mailto:", "Tautan email", "Email link", "Skema URI", emptyList(), ExtensionCategory.UTILITY, action = Intent.ACTION_SENDTO, sampleUri = "mailto:user@example.com", sampleScheme = "mailto", isMimeTyped = false),
        ExtSpec("geo", "geo:", "Koordinat & peta", "Maps & coordinates", "Skema URI", emptyList(), ExtensionCategory.UTILITY, action = Intent.ACTION_VIEW, sampleUri = "geo:0,0?q=Jakarta", sampleScheme = "geo", isMimeTyped = false),
        ExtSpec("tel", "tel:", "Panggilan nomor", "Phone number link", "Skema URI", emptyList(), ExtensionCategory.UTILITY, action = Intent.ACTION_DIAL, sampleUri = "tel:0800123456", sampleScheme = "tel", isMimeTyped = false),
        ExtSpec("smsto", "smsto:", "Pesan SMS", "SMS link", "Skema URI", emptyList(), ExtensionCategory.UTILITY, action = Intent.ACTION_SENDTO, sampleUri = "smsto:0800123456", sampleScheme = "smsto", isMimeTyped = false),
        ExtSpec("ftp", "ftp / sftp:", "Server berkas jarak jauh", "Remote file server", "Skema URI", emptyList(), ExtensionCategory.UTILITY, action = Intent.ACTION_VIEW, sampleUri = "ftp://example.com/", sampleScheme = "ftp", isMimeTyped = false)
    )

    private fun resolveSpec(
        pm: PackageManager,
        byPkg: Map<String, CoreAppInfo>,
        spec: ExtSpec,
        isCustom: Boolean = false
    ): ExtensionHandlerEntry {
        val uri = Uri.parse(spec.sampleUri)
        val primaryIntent = if (spec.isMimeTyped) {
            Intent(spec.action).setDataAndType(uri, spec.mime)
        } else {
            Intent(spec.action, uri)
        }

        val allResolveInfos = ArrayList<ResolveInfo>()
        allResolveInfos.addAll(queryActivities(pm, primaryIntent))
        var current = resolveDefaultPackage(pm, primaryIntent)

        if (spec.isMimeTyped) {
            spec.mimeAliases.forEach { alias ->
                val aliasIntent = Intent(spec.action).setDataAndType(uri, alias)
                allResolveInfos.addAll(queryActivities(pm, aliasIntent))
                if (current == null && !alias.endsWith("/*")) {
                    current = resolveDefaultPackage(pm, aliasIntent)
                }
            }
        }

        val cands = buildCandidatesFromResolveInfos(pm, byPkg, allResolveInfos, current)
        return ExtensionHandlerEntry(
            id = spec.id,
            displayExt = spec.ext,
            labelId = spec.labelId,
            labelEn = spec.labelEn,
            mimeOrScheme = spec.mime,
            intentAction = spec.action,
            sampleScheme = spec.sampleScheme,
            sampleMime = if (spec.isMimeTyped) spec.mime else null,
            sampleUriString = spec.sampleUri,
            mimeAliases = spec.mimeAliases,
            category = spec.category,
            currentPackage = current,
            candidatePackages = cands.map { it.packageName }.distinct(),
            candidates = cands,
            isWebAppLink = false,
            isCustom = isCustom
        )
    }

    suspend fun loadExtensionHandlers(context: Context): List<ExtensionHandlerEntry> {
        val appCtx = context.applicationContext
        val catalog = LynxAppCatalog.getApps(appCtx, forceRefresh = false)
        val byPkg = catalog.associateBy { it.packageName }
        return withContext(Dispatchers.IO) {
            val pm = appCtx.packageManager
            builtInExtensionSpecs().map { resolveSpec(pm, byPkg, it) }
        }
    }

    /**
     * Resolves ANY user-entered file extension (e.g. `.toml`, `cbz`, `gpx`) or URI scheme (e.g. `tg:`, `otpauth:`).
     */
    suspend fun resolveCustomExtensionOrScheme(
        context: Context,
        rawInput: String
    ): ExtensionHandlerEntry? {
        val appCtx = context.applicationContext
        val cleaned = rawInput.trim().lowercase(Locale.ROOT)
        if (cleaned.isEmpty()) return null

        val isScheme = cleaned.endsWith(":") || cleaned.contains("://")
        val catalog = LynxAppCatalog.getApps(appCtx, forceRefresh = false)
        val byPkg = catalog.associateBy { it.packageName }

        return withContext(Dispatchers.IO) {
            val pm = appCtx.packageManager
            if (isScheme) {
                val scheme = cleaned.substringBefore(':').trim()
                if (!ShellEscape.isSafeScheme(scheme)) return@withContext null
                val spec = ExtSpec(
                    id = "custom_scheme_$scheme",
                    ext = "$scheme:",
                    labelId = "Skema kustom",
                    labelEn = "Custom scheme",
                    mime = "Skema URI",
                    category = ExtensionCategory.CUSTOM,
                    action = Intent.ACTION_VIEW,
                    sampleUri = "$scheme://example",
                    sampleScheme = scheme,
                    isMimeTyped = false
                )
                resolveSpec(pm, byPkg, spec, isCustom = true)
            } else {
                val ext = cleaned.removePrefix(".").replace(Regex("[^a-z0-9]"), "")
                if (ext.isEmpty() || ext.length > 12) return@withContext null
                val sysMime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                val extras = EXTRA_MIME_MAP[ext].orEmpty()
                val primaryMime = sysMime ?: extras.firstOrNull() ?: "application/octet-stream"
                val aliases = (listOfNotNull(sysMime) + extras).distinct().filter { it != primaryMime }
                val spec = ExtSpec(
                    id = "custom_ext_$ext",
                    ext = ".$ext",
                    labelId = "Ekstensi kustom",
                    labelEn = "Custom extension",
                    mime = primaryMime,
                    mimeAliases = aliases,
                    category = ExtensionCategory.CUSTOM,
                    sampleUri = "content://example/file.$ext"
                )
                resolveSpec(pm, byPkg, spec, isCustom = true)
            }
        }
    }

    fun launchTestChooser(context: Context, entry: ExtensionHandlerEntry): Boolean = runCatching {
        val uri = Uri.parse(entry.sampleUriString.ifBlank { "content://example/file" })
        val intent = if (!entry.sampleMime.isNullOrBlank()) {
            Intent(entry.intentAction).setDataAndType(uri, entry.sampleMime)
        } else {
            Intent(entry.intentAction, uri)
        }
        val chooser = Intent.createChooser(intent, entry.displayExt).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
        true
    }.getOrDefault(false)

    // ── 3. Web Links / App Links (Android 12+ batched + Android 8–11 fallback) ──

    internal fun parseGetAppLinksOutput(
        lines: List<String>,
        byPkg: Map<String, CoreAppInfo>
    ): List<AppLinkPackageEntry> {
        data class MutablePkg(
            val pkg: String,
            var allowed: Boolean = true,
            val domainStates: LinkedHashMap<String, String> = LinkedHashMap(),
            val userSelected: HashSet<String> = HashSet()
        )

        val pkgHeaderRegex = Regex("^\\s*([a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+)\\s*:\\s*$")
        val domainLineRegex = Regex("^\\s+(\\*\\.[a-zA-Z0-9.-]+|[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,})\\s*:\\s*(.+?)\\s*$")

        val parsed = LinkedHashMap<String, MutablePkg>()
        var current: MutablePkg? = null
        var section = "" // "domains" | "user"

        for (raw in lines) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue

            val hdr = pkgHeaderRegex.find(raw)
            if (hdr != null && !raw.startsWith("    ")) {
                val p = hdr.groupValues[1]
                if (ShellEscape.isSafePackageName(p)) {
                    current = parsed.getOrPut(p) { MutablePkg(p) }
                    section = ""
                }
                continue
            }
            val cur = current ?: continue
            val low = trimmed.lowercase(Locale.ROOT)
            when {
                low.startsWith("domain verification state:") -> {
                    section = "domains"
                    continue
                }
                low.startsWith("user selections:") -> {
                    section = "user"
                    continue
                }
                low.startsWith("user ") && low.contains("selection state:") -> {
                    section = "user"
                    continue
                }
                low.startsWith("link handling allowed:") || low.startsWith("allowed:") -> {
                    cur.allowed = !low.endsWith("false") && !low.endsWith("disabled")
                    continue
                }
                low.startsWith("id:") || low.startsWith("signatures:") || low.startsWith("last updated:") -> {
                    section = ""
                    continue
                }
                low == "enabled" || low == "disabled" -> {
                    // Some OEM formats emit Enabled/Disabled line under User selection state
                    if (section == "user") {
                        val stateVal = low == "enabled"
                        // noop unless domain follows
                        if (!stateVal && cur.userSelected.isEmpty()) cur.allowed = cur.allowed
                    }
                    continue
                }
            }

            if (section == "domains") {
                val dm = domainLineRegex.find(raw)
                if (dm != null) {
                    val domain = dm.groupValues[1].lowercase(Locale.ROOT)
                    val rawState = dm.groupValues[2].trim().lowercase(Locale.ROOT)
                    if (ShellEscape.isSafeDomain(domain)) {
                        cur.domainStates[domain] = rawState
                    }
                }
            } else if (section == "user") {
                val dm = domainLineRegex.find(raw)
                if (dm != null) {
                    val domain = dm.groupValues[1].lowercase(Locale.ROOT)
                    val rawVal = dm.groupValues[2].trim().lowercase(Locale.ROOT)
                    if (ShellEscape.isSafeDomain(domain) && (rawVal == "enabled" || rawVal == "true" || rawVal == "selected")) {
                        cur.userSelected.add(domain)
                    }
                } else if (ShellEscape.isSafeDomain(trimmed)) {
                    cur.userSelected.add(trimmed.lowercase(Locale.ROOT))
                }
            }
        }

        // Cross-app conflict index: domain -> list of packages claiming it
        val domainClaims = HashMap<String, MutableList<String>>()
        parsed.values.forEach { mp ->
            val allDomains = (mp.domainStates.keys + mp.userSelected).distinct()
            allDomains.forEach { d ->
                domainClaims.getOrPut(d) { mutableListOf() }.add(mp.pkg)
            }
        }

        return parsed.values
            .filter { it.domainStates.isNotEmpty() || it.userSelected.isNotEmpty() }
            .map { mp ->
                val core = byPkg[mp.pkg]
                val allDomains = (mp.domainStates.keys + mp.userSelected).distinct().sorted()
                val domainEntries = allDomains.map { domain ->
                    val rawSt = mp.domainStates[domain] ?: "none"
                    val isSel = domain in mp.userSelected
                    val st = when {
                        rawSt == "verified" -> AppLinkDomainState.VERIFIED
                        rawSt == "approved" || rawSt == "selected" || rawSt == "restored" -> AppLinkDomainState.APPROVED
                        rawSt == "denied" || rawSt == "legacy_failure" || (rawSt.toIntOrNull() ?: 0) >= 1024 -> AppLinkDomainState.DENIED
                        else -> AppLinkDomainState.UNSET
                    }
                    val conflicts = domainClaims[domain].orEmpty()
                        .filter { it != mp.pkg }
                        .distinct()
                        .sortedWith(
                            compareBy<String> { (byPkg[it]?.label ?: it).lowercase(Locale.ROOT) }
                                .thenBy { it }
                        )
                    AppLinkDomainEntry(
                        domain = domain,
                        rawState = rawSt,
                        state = st,
                        isUserSelected = isSel,
                        conflictPackages = conflicts
                    )
                }
                AppLinkPackageEntry(
                    packageName = mp.pkg,
                    label = core?.label ?: mp.pkg,
                    isSystem = core?.isSystem ?: false,
                    isAllowed = mp.allowed,
                    domains = domainEntries,
                    isLegacyMode = false
                )
            }
            .sortedWith(
                compareByDescending<AppLinkPackageEntry> { it.hasAnyConflict }
                    .thenBy { it.isSystem }
                    .thenBy { it.label.lowercase(Locale.ROOT) }
                    .thenBy { it.packageName }
            )
    }

    suspend fun loadWebAppLinks(
        context: Context,
        forceCatalogRefresh: Boolean = false
    ): List<AppLinkPackageEntry> {
        val appCtx = context.applicationContext
        val catalog = LynxAppCatalog.getApps(appCtx, forceRefresh = forceCatalogRefresh)
        val byPkg = catalog.associateBy { it.packageName }

        return withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val (ok, lines) = runRootOut("pm get-app-links --user 0 2>/dev/null")
                if (ok && lines.isNotEmpty()) {
                    val parsed = parseGetAppLinksOutput(lines, byPkg)
                    if (parsed.isNotEmpty()) return@withContext parsed
                }
            }

            // Legacy Android 8–11 fallback (or unprivileged fallback)
            val pm = appCtx.packageManager
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
            val infos = queryActivities(pm, webIntent)
            val pkgs = infos.mapNotNull { it.activityInfo?.packageName }
                .filter { ShellEscape.isSafePackageName(it) && it != "android" }
                .distinct()
            pkgs.map { pkg ->
                val core = byPkg[pkg]
                AppLinkPackageEntry(
                    packageName = pkg,
                    label = core?.label ?: pkg,
                    isSystem = core?.isSystem ?: false,
                    isAllowed = true,
                    domains = emptyList(),
                    isLegacyMode = true
                )
            }.sortedWith(compareBy<AppLinkPackageEntry> { it.isSystem }.thenBy { it.label.lowercase(Locale.ROOT) })
        }
    }

    suspend fun setAppLinksAllowed(pkg: String, allowed: Boolean): FreezeActionResult =
        withContext(Dispatchers.IO) {
            mutationMutex.withLock {
            if (!ShellEscape.isSafePackageName(pkg)) {
                return@withLock FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }
            val flag = if (allowed) "true" else "false"
            val (ok, _) = runRootOut("pm set-app-links-allowed --user 0 --package ${ShellEscape.quote(pkg)} $flag 2>/dev/null")
            if (ok) {
                FreezeActionResult(
                    true,
                    if (allowed) "Pembukaan tautan diaktifkan." else "Pembukaan tautan dimatikan.",
                    if (allowed) "Link handling enabled." else "Link handling disabled."
                )
            } else {
                FreezeActionResult(
                    false,
                    "Atur lewat halaman setelan aplikasi sistem Android.",
                    "Adjust this inside Android app settings."
                )
            }
            }
        }

    suspend fun setDomainUserSelection(pkg: String, domain: String, selected: Boolean): FreezeActionResult =
        withContext(Dispatchers.IO) {
            mutationMutex.withLock {
            if (!ShellEscape.isSafePackageName(pkg) || !ShellEscape.isSafeDomain(domain)) {
                return@withLock FreezeActionResult(false, "Paket atau domain tidak valid.", "Invalid package or domain.")
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                return@withLock FreezeActionResult(false, "Kontrol domain otomatis tersedia di Android 12+.", "Per-domain control requires Android 12+.")
            }
            val flag = if (selected) "true" else "false"
            val (ok, _) = runRootOut(
                "pm set-app-links-user-selection --user 0 --package ${ShellEscape.quote(pkg)} $flag ${ShellEscape.quote(domain)} 2>/dev/null"
            )
            if (ok) {
                FreezeActionResult(
                    true,
                    if (selected) "$domain diaktifkan." else "$domain dilepas.",
                    if (selected) "$domain enabled." else "$domain unselected."
                )
            } else {
                FreezeActionResult(false, "Gagal memperbarui pilihan domain.", "Failed to update domain selection.")
            }
            }
        }

    suspend fun reverifyAppLinks(pkg: String): FreezeActionResult =
        withContext(Dispatchers.IO) {
            mutationMutex.withLock {
            if (!ShellEscape.isSafePackageName(pkg)) {
                return@withLock FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                return@withLock FreezeActionResult(false, "Verifikasi ulang tersedia di Android 12+.", "Re-verification requires Android 12+.")
            }
            val (ok, _) = runRootOut("pm verify-app-links --re-verify ${ShellEscape.quote(pkg)} 2>/dev/null")
            if (ok) {
                FreezeActionResult(true, "Verifikasi ulang diminta.", "Re-verification requested.")
            } else {
                FreezeActionResult(false, "Gagal meminta verifikasi ulang.", "Failed to request re-verification.")
            }
            }
        }

    suspend fun resetAppLinksForPackage(pkg: String): FreezeActionResult =
        withContext(Dispatchers.IO) {
            mutationMutex.withLock {
            if (!ShellEscape.isSafePackageName(pkg)) {
                return@withLock FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                return@withLock FreezeActionResult(false, "Reset tautan otomatis tersedia di Android 12+.", "Automatic link reset requires Android 12+.")
            }
            val (ok, _) = runRootOut("pm set-app-links-user-selection --user 0 --package ${ShellEscape.quote(pkg)} false all 2>/dev/null")
            if (ok) {
                FreezeActionResult(true, "Pilihan domain direset.", "Domain selections cleared.")
            } else {
                FreezeActionResult(false, "Gagal mereset pilihan domain.", "Failed to clear domain selections.")
            }
            }
        }

    suspend fun clearAppPreferredDefaults(pkg: String): FreezeActionResult =
        withContext(Dispatchers.IO) {
            mutationMutex.withLock {
            if (!ShellEscape.isSafePackageName(pkg)) {
                return@withLock FreezeActionResult(false, "Nama paket tidak valid.", "Invalid package name.")
            }
            val (ok, _) = runRootOut("pm clear-package-preferred-activities --user 0 ${ShellEscape.quote(pkg)} 2>/dev/null")
            if (ok) {
                FreezeActionResult(true, "Pilihan bawaan aplikasi dibersihkan.", "App default choices cleared.")
            } else {
                FreezeActionResult(false, "Bersihkan lewat setelan aplikasi sistem Android.", "Clear defaults in Android app settings.")
            }
            }
        }

    fun openSystemDefaultSettings(context: Context, pkg: String? = null) {
        val intent = when {
            !pkg.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.parse("package:$pkg"))
            !pkg.isNullOrBlank() ->
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
            else ->
                Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        runCatching { context.startActivity(intent) }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    // ── 4. Portable Backup & Restore (`lynx_defaults_backup_v1` in `/sdcard/Lynx/defaults/`) ─

    fun buildDefaultsBackupJson(
        roles: List<SystemRoleEntry>,
        webLinks: List<AppLinkPackageEntry>
    ): String {
        val root = JSONObject()
        root.put("format", DefaultsBackupPayload.FORMAT_V1)
        root.put("createdAtMs", System.currentTimeMillis())
        root.put("androidRelease", Build.VERSION.RELEASE.orEmpty())
        root.put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
        root.put("appVersion", BuildConfig.VERSION_NAME)

        val rolesArr = JSONArray()
        roles.forEach { r ->
            val rn = r.roleName ?: return@forEach
            val pkg = r.currentPackage ?: return@forEach
            if (ShellEscape.isSafeRoleName(rn) && ShellEscape.isSafePackageName(pkg)) {
                rolesArr.put(JSONObject().put("role", rn).put("pkg", pkg))
            }
        }
        root.put("roles", rolesArr)

        val linksArr = JSONArray()
        webLinks.forEach { entry ->
            if (!ShellEscape.isSafePackageName(entry.packageName)) return@forEach
            val selDomains = entry.domains
                .filter { it.isUserSelected && ShellEscape.isSafeDomain(it.domain) }
                .map { it.domain }
            if (!entry.isAllowed || selDomains.isNotEmpty()) {
                val obj = JSONObject()
                    .put("pkg", entry.packageName)
                    .put("allowed", entry.isAllowed)
                val dArr = JSONArray()
                selDomains.forEach { dArr.put(it) }
                obj.put("domains", dArr)
                linksArr.put(obj)
            }
        }
        root.put("webLinks", linksArr)
        return root.toString(2)
    }

    fun parseDefaultsBackupJson(raw: String): Result<DefaultsBackupPayload> = runCatching {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= LynxStoragePaths.MAX_IMPORT_BYTES) { "Empty or oversized backup" }
        val obj = JSONObject(trimmed)
        require(obj.optString("format") == DefaultsBackupPayload.FORMAT_V1) { "Unsupported format" }

        val roles = mutableListOf<DefaultsRoleBackupItem>()
        val rArr = obj.optJSONArray("roles") ?: JSONArray()
        for (i in 0 until rArr.length()) {
            val row = rArr.optJSONObject(i) ?: continue
            val rn = row.optString("role").trim()
            val pkg = row.optString("pkg").trim()
            if (ShellEscape.isSafeRoleName(rn) && ShellEscape.isSafePackageName(pkg)) {
                roles.add(DefaultsRoleBackupItem(rn, pkg))
            }
        }

        val links = mutableListOf<DefaultsWebLinkBackupItem>()
        val lArr = obj.optJSONArray("webLinks") ?: JSONArray()
        for (i in 0 until lArr.length()) {
            val row = lArr.optJSONObject(i) ?: continue
            val pkg = row.optString("pkg").trim()
            if (!ShellEscape.isSafePackageName(pkg)) continue
            val allowed = row.optBoolean("allowed", true)
            val dList = mutableListOf<String>()
            val dArr = row.optJSONArray("domains") ?: JSONArray()
            for (j in 0 until dArr.length()) {
                val d = dArr.optString(j).trim().lowercase(Locale.ROOT)
                if (ShellEscape.isSafeDomain(d)) dList.add(d)
            }
            links.add(DefaultsWebLinkBackupItem(pkg, allowed, dList.distinct()))
        }

        DefaultsBackupPayload(
            format = DefaultsBackupPayload.FORMAT_V1,
            roles = roles.distinctBy { it.roleName },
            webLinks = links.distinctBy { it.pkg },
            createdAtMs = obj.optLong("createdAtMs", 0L),
            androidRelease = obj.optString("androidRelease", "").trim(),
            deviceModel = obj.optString("deviceModel", "").trim(),
            appVersion = obj.optString("appVersion", "").trim()
        )
    }

    /** Pure diff builder comparing a backup payload against current device roles, links & installed apps. */
    fun buildRestoreDiff(
        payload: DefaultsBackupPayload,
        currentRoles: List<SystemRoleEntry>,
        currentLinks: List<AppLinkPackageEntry>,
        installedPackages: Set<String>,
        appLabels: Map<String, String>,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): List<DefaultsRestoreDiffItem> {
        val roleMap = currentRoles.filter { it.roleName != null }.associateBy { it.roleName!! }
        val linkMap = currentLinks.associateBy { it.packageName }
        val out = mutableListOf<DefaultsRestoreDiffItem>()

        payload.roles.forEach { item ->
            val curRole = roleMap[item.roleName]
            val roleLabelId = curRole?.labelId ?: item.roleName
            val roleLabelEn = curRole?.labelEn ?: item.roleName
            val targetLabel = appLabels[item.pkg] ?: item.pkg
            val curPkg = curRole?.currentPackage
            val curLabel = curPkg?.let { appLabels[it] ?: it }

            val (status, detId, detEn) = when {
                sdkInt < Build.VERSION_CODES.Q -> Triple(
                    DefaultsDiffStatus.UNSUPPORTED_ANDROID,
                    "Tidak didukung di versi Android ini",
                    "Not supported on this Android version"
                )
                item.pkg !in installedPackages -> Triple(
                    DefaultsDiffStatus.SKIP_NOT_INSTALLED,
                    "$targetLabel belum terpasang",
                    "$targetLabel is not installed"
                )
                curPkg == item.pkg -> Triple(
                    DefaultsDiffStatus.SAME,
                    "Tetap $targetLabel",
                    "Already $targetLabel"
                )
                curLabel != null -> Triple(
                    DefaultsDiffStatus.CHANGED,
                    "$curLabel → $targetLabel",
                    "$curLabel → $targetLabel"
                )
                else -> Triple(
                    DefaultsDiffStatus.CHANGED,
                    "Belum diatur → $targetLabel",
                    "Unset → $targetLabel"
                )
            }
            out.add(
                DefaultsRestoreDiffItem(
                    id = "role:${item.roleName}",
                    isRole = true,
                    pkg = item.pkg,
                    roleName = item.roleName,
                    titleId = roleLabelId,
                    titleEn = roleLabelEn,
                    detailId = detId,
                    detailEn = detEn,
                    status = status
                )
            )
        }

        payload.webLinks.forEach { item ->
            val targetLabel = appLabels[item.pkg] ?: item.pkg
            val curLink = linkMap[item.pkg]
            val curDomains = curLink?.domains?.filter { it.isUserSelected }?.map { it.domain }?.toSet().orEmpty()
            val wantDomains = item.selectedDomains.toSet()
            val (status, detId, detEn) = when {
                sdkInt < Build.VERSION_CODES.S -> Triple(
                    DefaultsDiffStatus.UNSUPPORTED_ANDROID,
                    "Tautan web perlu Android 12+",
                    "Web links require Android 12+"
                )
                item.pkg !in installedPackages -> Triple(
                    DefaultsDiffStatus.SKIP_NOT_INSTALLED,
                    "Aplikasi belum terpasang",
                    "App is not installed"
                )
                curLink != null && curLink.isAllowed == item.allowed && curDomains == wantDomains -> Triple(
                    DefaultsDiffStatus.SAME,
                    if (!item.allowed) "Tautan tetap nonaktif" else "Tetap ${wantDomains.size} domain dipilih",
                    if (!item.allowed) "Links stay disabled" else "Keeps ${wantDomains.size} selected domains"
                )
                !item.allowed -> Triple(
                    DefaultsDiffStatus.CHANGED,
                    "Aktif → Nonaktif (tautan web)",
                    "Enabled → Off (web links)"
                )
                else -> Triple(
                    DefaultsDiffStatus.CHANGED,
                    "Pilih ${wantDomains.size} domain manual",
                    "Select ${wantDomains.size} domains manually"
                )
            }
            out.add(
                DefaultsRestoreDiffItem(
                    id = "link:${item.pkg}",
                    isRole = false,
                    pkg = item.pkg,
                    linkAllowed = item.allowed,
                    selectedDomains = item.selectedDomains,
                    titleId = targetLabel,
                    titleEn = targetLabel,
                    detailId = detId,
                    detailEn = detEn,
                    status = status
                )
            )
        }
        return out
    }

    suspend fun exportDefaultsBackupToDownloads(
        context: Context,
        roles: List<SystemRoleEntry>,
        webLinks: List<AppLinkPackageEntry>
    ): FreezeActionResult = withContext(Dispatchers.IO) {
        val json = buildDefaultsBackupJson(roles, webLinks)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "lynx_defaults_$stamp.json"
        val bytes = json.toByteArray(Charsets.UTF_8)
        val saved = LynxStoragePaths.writeStream(context, LynxStoragePaths.SUB_DEFAULTS, fileName, "application/json") {
            it.write(bytes)
        }
        if (saved.ok) {
            FreezeActionResult(true, "Tersimpan di ${saved.displayPath}", "Saved to ${saved.displayPath}")
        } else {
            FreezeActionResult(false, "Gagal menyimpan cadangan default.", "Failed to save defaults backup.")
        }
    }

    suspend fun listDefaultsBackups(): List<DefaultsBackupFileSummary> = withContext(Dispatchers.IO) {
        LynxStoragePaths.listFiles(LynxStoragePaths.SUB_DEFAULTS, prefix = "lynx_defaults_", suffix = ".json")
            .take(20)
            .map { entry ->
                val parsed = LynxStoragePaths.readTextBounded(entry.absolutePath)
                    ?.let { parseDefaultsBackupJson(it).getOrNull() }
                DefaultsBackupFileSummary(
                    name = entry.name,
                    absolutePath = entry.absolutePath,
                    sizeBytes = entry.sizeBytes,
                    lastModifiedMs = entry.lastModifiedMs,
                    roleCount = parsed?.roles?.size,
                    linkCount = parsed?.webLinks?.size,
                    androidRelease = parsed?.androidRelease.orEmpty()
                )
            }
    }

    suspend fun readDefaultsBackupFile(summary: DefaultsBackupFileSummary): DefaultsBackupPayload? =
        withContext(Dispatchers.IO) {
            LynxStoragePaths.readTextBounded(summary.absolutePath)?.let { parseDefaultsBackupJson(it).getOrNull() }
        }

    suspend fun deleteDefaultsBackupFile(fileName: String): Boolean = withContext(Dispatchers.IO) {
        LynxStoragePaths.deleteFile(LynxStoragePaths.SUB_DEFAULTS, fileName)
    }

    fun shareDefaultsBackupFile(context: Context, summary: DefaultsBackupFileSummary, en: Boolean): Boolean =
        LynxStoragePaths.shareStoredFile(
            context = context,
            entry = LynxStoragePaths.StoredFileEntry(summary.name, summary.absolutePath, summary.sizeBytes, summary.lastModifiedMs),
            mimeType = "application/json",
            chooserTitle = if (en) "Share default apps backup" else "Bagikan cadangan aplikasi default"
        )

    /** Applies selected review items under mutationMutex with honest per-item ok/fail/skip counts & live progress. */
    suspend fun applySelectedDefaultsRestore(
        items: List<DefaultsRestoreDiffItem>,
        onProgress: (done: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): Triple<Int, Int, Int> = withContext(Dispatchers.IO) {
        var applied = 0
        var failed = 0
        var skipped = 0
        val total = items.size
        mutationMutex.withLock {
            items.forEachIndexed { idx, item ->
                onProgress(idx, total, item.titleId)
                if (item.status == DefaultsDiffStatus.SKIP_NOT_INSTALLED || item.status == DefaultsDiffStatus.UNSUPPORTED_ANDROID) {
                    skipped++
                    return@forEachIndexed
                }
                if (item.isRole && !item.roleName.isNullOrBlank()) {
                    val (ok, _) = runRootOut(
                        "cmd role add-role-holder --user 0 ${ShellEscape.quote(item.roleName)} ${ShellEscape.quote(item.pkg)} 1 2>/dev/null"
                    )
                    if (ok) {
                        val readback = runRootOut("cmd role get-role-holders --user 0 ${ShellEscape.quote(item.roleName)} 2>/dev/null")
                        if (readback.second.any { it.contains(item.pkg) } || readback.first) applied++ else failed++
                    } else {
                        failed++
                    }
                } else {
                    var itemOk = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val allowedOk = runRootOut(
                            "pm set-app-links-allowed --user 0 --package ${ShellEscape.quote(item.pkg)} ${if (item.linkAllowed) "true" else "false"} 2>/dev/null"
                        ).first
                        var domainsOk = true
                        item.selectedDomains.forEach { d ->
                            if (!ShellEscape.isSafeDomain(d)) return@forEach
                            val dOk = runRootOut(
                                "pm set-app-links-user-selection --user 0 --package ${ShellEscape.quote(item.pkg)} true ${ShellEscape.quote(d)} 2>/dev/null"
                            ).first
                            if (!dOk) domainsOk = false
                        }
                        itemOk = allowedOk && domainsOk
                    }
                    if (itemOk) applied++ else failed++
                }
            }
            onProgress(total, total, "")
        }
        Triple(applied, failed, skipped)
    }

    suspend fun applyDefaultsBackup(
        context: Context,
        payload: DefaultsBackupPayload
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val installed = LynxAppCatalog.getApps(context, forceRefresh = false)
        val installedSet = installed.map { it.packageName }.toSet()
        val labels = installed.associate { it.packageName to it.label }
        val diff = buildRestoreDiff(payload, loadSystemRoles(context), loadWebAppLinks(context), installedSet, labels)
        val (ok, fail, skip) = applySelectedDefaultsRestore(diff)
        ok to (fail + skip)
    }
}
