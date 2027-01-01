package com.noir.lynx.feature.rootmodules.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.core.storage.LynxStoragePaths
import com.noir.lynx.feature.hosts.data.HostsRepository
import com.noir.lynx.feature.rootmodules.model.ModuleActionResult
import com.noir.lynx.feature.rootmodules.model.ModuleBackupFileSummary
import com.noir.lynx.feature.rootmodules.model.ModuleFileEntry
import com.noir.lynx.feature.rootmodules.model.ModuleOverlayConflict
import com.noir.lynx.feature.rootmodules.model.ModuleUpdateInfo
import com.noir.lynx.feature.rootmodules.model.RootEnvironmentReport
import com.noir.lynx.feature.rootmodules.model.RootHostInfo
import com.noir.lynx.feature.rootmodules.model.RootHostKind
import com.noir.lynx.feature.rootmodules.model.RootModuleEntry
import com.noir.lynx.feature.rootmodules.model.SusfsStatus
import com.noir.lynx.feature.rootmodules.model.ZipModuleInspection
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipFile

object RootModulesRepository {

    const val MODULES_DIR = "/data/adb/modules"
    private const val MAX_PREVIEW_BYTES = 64 * 1024
    private const val MAX_ZIP_STAGE_BYTES = 250L * 1024L * 1024L
    private const val MAX_OVERLAY_FILES_PER_MOD = 60
    private const val MAX_BANNER_BYTES = 2 * 1024 * 1024L
    private val BANNER_EXTS = listOf("png", "jpg", "jpeg", "webp")

    private val bannerCache = LruCache<String, Bitmap>(16)

    @Volatile var cachedHost: RootHostInfo? = null
        private set
    @Volatile var cachedModules: List<RootModuleEntry>? = null
        private set
    @Volatile var cachedEnvironment: RootEnvironmentReport? = null
        private set

    fun invalidateModulesCache() {
        cachedModules = null
        cachedEnvironment = null
        HostsRepository.invalidateStatusCache()
    }

    /** Resolves a safe local relative banner path from `module.prop` (ignores remote URLs / traversal). */
    fun sanitizeLocalBannerPath(raw: String): String {
        val clean = raw.trim().trimStart('/')
        if (clean.isEmpty()) return ""
        if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) return ""
        if (!ShellEscape.isSafeRelativeModulePath(clean)) return ""
        val ext = clean.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return if (ext in BANNER_EXTS) clean else ""
    }

    /** Pure parser for `module.prop` key=value lines. */
    fun parseModuleProp(lines: List<String>): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        lines.forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val eq = line.indexOf('=')
            if (eq <= 0) return@forEach
            val k = line.substring(0, eq).trim()
            val v = line.substring(eq + 1).trim()
            if (k.isNotEmpty()) map[k] = v
        }
        return map
    }

    /** Pure cross-module overlay conflict detector. */
    fun computeOverlayConflicts(modules: List<RootModuleEntry>): List<ModuleOverlayConflict> {
        val byPath = LinkedHashMap<String, MutableList<RootModuleEntry>>()
        modules.filter { it.isMountEffective }.forEach { mod ->
            mod.overlayPaths.distinct().forEach { path ->
                byPath.getOrPut(path) { mutableListOf() }.add(mod)
            }
        }
        return byPath.entries
            .filter { it.value.size > 1 }
            .sortedBy { it.key }
            .map { ModuleOverlayConflict(it.key, it.value) }
    }

    /** Pure filter & sort for module list. */
    fun filterAndSortModules(
        modules: List<RootModuleEntry>,
        query: String,
        chip: String,
        sortMode: String,
        conflictPaths: Set<String>,
        updates: Map<String, ModuleUpdateInfo>
    ): List<RootModuleEntry> {
        val q = query.trim().lowercase(Locale.ROOT)
        val filtered = modules.filter { m ->
            val chipOk = when (chip) {
                "on" -> m.isEnabled
                "off" -> !m.isEnabled
                "meta" -> m.isMetaModule
                "conflict" -> m.isMountEffective && m.overlayPaths.any { it in conflictPaths }
                "webui" -> m.hasWebUi
                "action" -> m.hasAction
                "update" -> updates[m.id]?.hasUpdate == true
                else -> true
            }
            val qOk = q.isEmpty() ||
                m.name.lowercase(Locale.ROOT).contains(q) ||
                m.id.lowercase(Locale.ROOT).contains(q) ||
                m.author.lowercase(Locale.ROOT).contains(q) ||
                m.description.lowercase(Locale.ROOT).contains(q) ||
                (m.isMetaModule && ("metamodule".contains(q) || "meta-module".contains(q) || m.metaMountBackend.lowercase(Locale.ROOT).contains(q))) ||
                (m.isSusfsModule && "susfs".contains(q)) ||
                m.overlayPaths.any { it.lowercase(Locale.ROOT).contains(q) }
            chipOk && qOk
        }
        return when (sortMode) {
            "conflict" -> filtered.sortedWith(
                compareByDescending<RootModuleEntry> { it.isMountEffective && it.overlayPaths.any { p -> p in conflictPaths } }
                    .thenBy { it.name.lowercase(Locale.ROOT) }
            )
            "size" -> filtered.sortedWith(compareByDescending<RootModuleEntry> { it.sizeKb }.thenBy { it.name.lowercase(Locale.ROOT) })
            "boot" -> filtered.sortedWith(compareByDescending<RootModuleEntry> { it.hooks.size }.thenBy { it.name.lowercase(Locale.ROOT) })
            else -> filtered.sortedWith(
                compareByDescending<RootModuleEntry> { it.isSelf }
                    .thenBy { it.name.lowercase(Locale.ROOT) }
            )
        }
    }

    suspend fun detectEnvironment(modules: List<RootModuleEntry>, en: Boolean = false): RootEnvironmentReport =
        RootEnvironmentProbe.detect(modules, MODULES_DIR, en = en).also {
            cachedHost = it.host
            cachedEnvironment = it
        }

    suspend fun detectHost(): RootHostInfo = detectEnvironment(cachedModules.orEmpty()).host

    suspend fun loadModules(): List<RootModuleEntry> = withContext(Dispatchers.IO) {
        if (Shell.isAppGrantedRoot() == false) return@withContext emptyList()
        val script = """
            [ -d /data/adb/modules ] || exit 0
            META_TARGET=""
            if [ -L /data/adb/metamodule ]; then
              META_TARGET="$(readlink -f /data/adb/metamodule 2>/dev/null || readlink /data/adb/metamodule 2>/dev/null)"
            fi
            META_ID="${'$'}{META_TARGET%/}"
            META_ID="${'$'}{META_ID##*/}"
            for d in /data/adb/modules/*; do
              [ -d "${'$'}d" ] || continue
              id="${'$'}{d##*/}"
              echo "@@MOD@@${'$'}id"
              [ -n "${'$'}META_ID" ] && [ "${'$'}id" = "${'$'}META_ID" ] && echo "FLG_META_LINK=1" || echo "FLG_META_LINK=0"
              [ -f "${'$'}d/disable" ] && echo "FLG_DIS=1" || echo "FLG_DIS=0"
              [ -f "${'$'}d/skip_mount" ] && echo "FLG_SKIP=1" || echo "FLG_SKIP=0"
              [ -f "${'$'}d/remove" ] && echo "FLG_RM=1" || echo "FLG_RM=0"
              [ -f "${'$'}d/update" ] && echo "FLG_UPD=1" || echo "FLG_UPD=0"
              [ -d "${'$'}d/webroot" ] && [ -f "${'$'}d/webroot/index.html" ] && echo "FLG_WEB=1" || echo "FLG_WEB=0"
              [ -f "${'$'}d/action.sh" ] && echo "FLG_ACT=1" || echo "FLG_ACT=0"
              echo "SIZE_KB=$(du -sk "${'$'}d" 2>/dev/null | cut -f1)"
              for h in post-fs-data.sh metainstall.sh metamount.sh metauninstall.sh post-mount.sh service.sh boot-completed.sh action.sh sepolicy.rule system.prop uninstall.sh; do
                [ -f "${'$'}d/${'$'}h" ] && echo "HOOK=${'$'}h"
              done
              for bp in banner.png banner.jpg banner.jpeg banner.webp; do
                if [ -f "${'$'}d/${'$'}bp" ]; then echo "BANNER_FILE=${'$'}bp"; break; fi
              done
              [ -f "${'$'}d/module.prop" ] && { sed 's/^/PROP=/' "${'$'}d/module.prop" 2>/dev/null; echo ""; }
              if [ -d "${'$'}d/system" ]; then
                find "${'$'}d/system" -maxdepth 6 \( -type f -o -type l \) 2>/dev/null | head -n $MAX_OVERLAY_FILES_PER_MOD | while IFS= read -r f; do
                  rel="${'$'}{f#${'$'}d}"
                  echo "OVL=${'$'}rel"
                done
              fi
            done
        """.trimIndent()
        val lines = Shell.cmd(script).exec().out
        val out = mutableListOf<RootModuleEntry>()
        var curId: String? = null
        var flags = HashMap<String, String>()
        var propLines = mutableListOf<String>()
        var hooks = mutableListOf<String>()
        var overlays = mutableListOf<String>()

        fun flush() {
            val id = curId ?: return
            if (!ShellEscape.isSafeModuleId(id)) return
            val props = parseModuleProp(propLines)
            val name = props["name"].orEmpty().ifBlank { id }
            val propBanner = sanitizeLocalBannerPath(props["banner"].orEmpty())
            val fallbackBanner = sanitizeLocalBannerPath(flags["BANNER_FILE"].orEmpty())
            val isMeta = RootEnvironmentProbe.isMetaModuleProp(props) || flags["FLG_META_LINK"] == "1"
            val isSusfs = RootEnvironmentProbe.isSusfsModuleProp(id, props)
            val metaBackend = if (isMeta) {
                RootEnvironmentProbe.classifyMetaMountBackend(id, name, props["description"].orEmpty()).fullLabel
            } else ""
            out.add(
                RootModuleEntry(
                    id = id,
                    name = name,
                    version = props["version"].orEmpty().ifBlank { "—" },
                    versionCode = props["versionCode"].orEmpty().ifBlank { "0" },
                    author = props["author"].orEmpty().ifBlank { "—" },
                    description = props["description"].orEmpty(),
                    updateJsonUrl = props["updateJson"].orEmpty().trim(),
                    sizeKb = flags["SIZE_KB"]?.trim()?.toLongOrNull() ?: 0L,
                    isEnabled = flags["FLG_DIS"] != "1",
                    isSkipMount = flags["FLG_SKIP"] == "1",
                    isPendingRemove = flags["FLG_RM"] == "1",
                    isPendingUpdate = flags["FLG_UPD"] == "1",
                    isSelf = id.equals("Lynx", ignoreCase = true),
                    hasWebUi = flags["FLG_WEB"] == "1",
                    hasAction = flags["FLG_ACT"] == "1",
                    hooks = hooks.toList(),
                    overlayPaths = overlays.distinct(),
                    bannerRelPath = propBanner.ifBlank { fallbackBanner },
                    isMetaModule = isMeta,
                    isSusfsModule = isSusfs,
                    metaMountBackend = metaBackend
                )
            )
        }

        lines.forEach { raw ->
            when {
                raw.startsWith("@@MOD@@") -> {
                    flush()
                    curId = raw.removePrefix("@@MOD@@").trim()
                    flags = HashMap()
                    propLines = mutableListOf()
                    hooks = mutableListOf()
                    overlays = mutableListOf()
                }
                raw.startsWith("PROP=") -> propLines.add(raw.removePrefix("PROP="))
                raw.startsWith("HOOK=") -> hooks.add(raw.removePrefix("HOOK=").trim())
                raw.startsWith("OVL=") -> overlays.add(raw.removePrefix("OVL=").trim())
                raw.contains('=') -> {
                    val eq = raw.indexOf('=')
                    flags[raw.substring(0, eq).trim()] = raw.substring(eq + 1).trim()
                }
            }
        }
        flush()
        cachedModules = out
        out
    }

    private suspend fun toggleFlag(moduleId: String, flagName: String, present: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            if (!ShellEscape.isSafeModuleId(moduleId) || Shell.isAppGrantedRoot() == false) return@withContext false
            val flagPath = ShellEscape.quote("$MODULES_DIR/$moduleId/$flagName")
            val modDir = ShellEscape.quote("$MODULES_DIR/$moduleId")
            val cmd = if (present) {
                "[ -d $modDir ] && touch $flagPath"
            } else {
                "rm -f $flagPath && [ ! -e $flagPath ]"
            }
            Shell.cmd(cmd).exec().isSuccess
        }

    suspend fun loadModuleBanner(context: Context, module: RootModuleEntry): Bitmap? =
        withContext(Dispatchers.IO) {
            val rel = sanitizeLocalBannerPath(module.bannerRelPath)
            if (rel.isEmpty() || !ShellEscape.isSafeModuleId(module.id)) return@withContext null
            val cacheKey = "${module.id}:${module.version}:$rel"
            bannerCache.get(cacheKey)?.let { return@withContext it }
            if (Shell.isAppGrantedRoot() == false) return@withContext null

            val srcPath = "$MODULES_DIR/${module.id}/$rel"
            val qSrc = ShellEscape.quote(srcPath)
            val sz = Shell.cmd("stat -c '%s' $qSrc 2>/dev/null || echo -1").exec().out
                .firstOrNull()?.trim()?.toLongOrNull() ?: -1L
            if (sz !in 1L..MAX_BANNER_BYTES) return@withContext null

            val dir = File(context.cacheDir, "mod_banners").apply { mkdirs() }
            val ext = rel.substringAfterLast('.', "png")
            val stage = File(dir, "${module.id}.$ext")
            val qDst = ShellEscape.quote(stage.absolutePath)
            val uid = context.applicationInfo.uid
            val ok = Shell.cmd("cp -f $qSrc $qDst && chown $uid:$uid $qDst && chmod 600 $qDst").exec().isSuccess
            if (!ok || !stage.isFile) return@withContext null

            val bmp = runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(stage.absolutePath, bounds)
                var sample = 1
                while (bounds.outWidth / sample > 960) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeFile(stage.absolutePath, opts)
            }.getOrNull()
            runCatching { stage.delete() }
            if (bmp != null) bannerCache.put(cacheKey, bmp)
            bmp
        }

    suspend fun setModuleEnabled(moduleId: String, enabled: Boolean): ModuleActionResult {
        val ok = toggleFlag(moduleId, "disable", present = !enabled)
        return if (ok) {
            invalidateModulesCache()
            ModuleActionResult(
                true,
                if (enabled) "Diaktifkan · berlaku setelah mulai ulang." else "Dinonaktifkan · berlaku setelah mulai ulang.",
                if (enabled) "Enabled · takes effect after reboot." else "Disabled · takes effect after reboot."
            )
        } else {
            ModuleActionResult(false, "Gagal memperbarui status modul.", "Failed to update module flag.")
        }
    }

    suspend fun setSkipMount(moduleId: String, skip: Boolean): ModuleActionResult {
        val ok = toggleFlag(moduleId, "skip_mount", present = skip)
        return if (ok) {
            invalidateModulesCache()
            ModuleActionResult(
                true,
                if (skip) "skip_mount dipasang · aktif setelah restart." else "skip_mount dilepas · aktif setelah restart.",
                if (skip) "skip_mount enabled · reboot to apply." else "skip_mount cleared · reboot to apply."
            )
        } else {
            ModuleActionResult(false, "Gagal mengubah skip_mount.", "Failed to update skip_mount.")
        }
    }

    suspend fun setRemoveFlag(moduleId: String, remove: Boolean): ModuleActionResult {
        val ok = toggleFlag(moduleId, "remove", present = remove)
        return if (ok) {
            invalidateModulesCache()
            ModuleActionResult(
                true,
                if (remove) "Ditandai hapus saat mulai ulang." else "Penanda hapus dibatalkan.",
                if (remove) "Marked for removal on reboot." else "Removal marker cleared."
            )
        } else {
            ModuleActionResult(false, "Gagal mengubah penanda hapus.", "Failed to update remove marker.")
        }
    }

    suspend fun listModuleFiles(moduleId: String): List<ModuleFileEntry> = withContext(Dispatchers.IO) {
        if (!ShellEscape.isSafeModuleId(moduleId) || Shell.isAppGrantedRoot() == false) return@withContext emptyList()
        val qDir = ShellEscape.quote("$MODULES_DIR/$moduleId")
        val lines = Shell.cmd(
            "find $qDir -maxdepth 4 -type f 2>/dev/null | head -n 160 | while IFS= read -r f; do " +
                "rel=\"\${f#$MODULES_DIR/$moduleId/}\"; " +
                "printf '%s|%s|%s\\n' \"\$rel\" \"\$(stat -c '%s' \"\$f\" 2>/dev/null || echo 0)\" \"\$(stat -c '%a' \"\$f\" 2>/dev/null || echo 644)\"; " +
                "done"
        ).exec().out
        lines.mapNotNull { raw ->
            val p = raw.split("|")
            if (p.size < 3) return@mapNotNull null
            val rel = p[0].trim()
            if (!ShellEscape.isSafeRelativeModulePath(rel)) return@mapNotNull null
            val sz = p[1].trim().toLongOrNull() ?: 0L
            val mode = p[2].trim().padStart(4, '0')
            val low = rel.lowercase(Locale.ROOT)
            val txt = sz in 0..MAX_PREVIEW_BYTES.toLong() && (
                low.endsWith(".sh") || low.endsWith(".prop") || low.endsWith(".rule") ||
                    low.endsWith(".txt") || low.endsWith(".md") || low.endsWith(".json") ||
                    low.endsWith(".xml") || low.endsWith(".conf") || low.endsWith(".html") ||
                    low.endsWith(".css") || low.endsWith(".js")
                )
            ModuleFileEntry(rel, sz, mode, txt)
        }.sortedBy { it.relativePath.lowercase(Locale.ROOT) }
    }

    suspend fun readModuleTextFile(moduleId: String, relativePath: String): String? = withContext(Dispatchers.IO) {
        if (!ShellEscape.isSafeModuleId(moduleId) || !ShellEscape.isSafeRelativeModulePath(relativePath)) return@withContext null
        if (Shell.isAppGrantedRoot() == false) return@withContext null
        val qPath = ShellEscape.quote("$MODULES_DIR/$moduleId/$relativePath")
        val sz = Shell.cmd("stat -c '%s' $qPath 2>/dev/null || echo -1").exec().out.firstOrNull()?.trim()?.toLongOrNull() ?: -1L
        if (sz !in 0L..MAX_PREVIEW_BYTES.toLong()) return@withContext null
        val lines = Shell.cmd("cat $qPath 2>/dev/null").exec().out
        lines.joinToString("\n")
    }

    suspend fun runModuleAction(
        moduleId: String,
        onLine: (String) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        if (!ShellEscape.isSafeModuleId(moduleId) || Shell.isAppGrantedRoot() == false) {
            onLine("ERROR: Akses root atau ID modul tidak valid.")
            return@withContext 1
        }
        val scriptPath = "$MODULES_DIR/$moduleId/action.sh"
        val qScript = ShellEscape.quote(scriptPath)
        val qDir = ShellEscape.quote("$MODULES_DIR/$moduleId")
        onLine("$ sh $scriptPath")
        val out = mutableListOf<String>()
        val cbList = object : ArrayList<String>() {
            override fun add(element: String): Boolean {
                onLine(element)
                return out.add(element)
            }
        }
        val res = Shell.cmd("MODDIR=$qDir; export MODDIR; [ -f $qScript ] && sh $qScript 2>&1 || exit 127")
            .to(cbList)
            .exec()
        res.code
    }

    suspend fun checkModuleUpdate(module: RootModuleEntry): ModuleUpdateInfo? = withContext(Dispatchers.IO) {
        val urlStr = module.updateJsonUrl.trim()
        if (!urlStr.startsWith("https://")) return@withContext null
        runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "LynxCompanion")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val raw = conn.inputStream.use { LynxStoragePaths.readStreamTextBounded(it, 64 * 1024) } ?: return@runCatching null
                val obj = JSONObject(raw)
                val rVer = obj.optString("version", "").trim()
                val rCode = obj.optInt("versionCode", 0)
                val curCode = module.versionCode.toIntOrNull() ?: 0
                ModuleUpdateInfo(
                    moduleId = module.id,
                    remoteVersion = rVer,
                    remoteVersionCode = rCode,
                    zipUrl = obj.optString("zipUrl", "").trim(),
                    changelogUrl = obj.optString("changelog", "").trim(),
                    hasUpdate = rCode > curCode && rVer.isNotEmpty()
                )
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    suspend fun inspectZipUri(
        context: Context,
        uri: Uri,
        installedModules: List<RootModuleEntry>
    ): ZipModuleInspection = withContext(Dispatchers.IO) {
        val stageDir = File(context.cacheDir, "mod_install").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val staged = File(stageDir, "candidate.zip")
        val md = MessageDigest.getInstance("SHA-256")
        var total = 0L
        val copiedOk = runCatching {
            context.contentResolver.openInputStream(uri)?.use { inp ->
                BufferedInputStream(inp, 32 * 1024).use { bis ->
                    FileOutputStream(staged).use { out ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = bis.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > MAX_ZIP_STAGE_BYTES) error("Archive exceeds 250 MB safety limit")
                            md.update(buf, 0, n)
                            out.write(buf, 0, n)
                        }
                    }
                }
            } != null
        }.getOrDefault(false)

        if (!copiedOk || !staged.isFile || total <= 0L) {
            return@withContext ZipModuleInspection(
                stagedPath = "", fileName = "module.zip", sizeBytes = 0L, sha256 = "",
                id = "", name = "", version = "", versionCode = "", author = "", description = "",
                existingVersion = null, hooks = emptyList(), overlayPaths = emptyList(), conflictingModules = emptyList(),
                isValid = false, errorMessageId = "Gagal membaca arsip ZIP modul.", errorMessageEn = "Failed to read module ZIP archive."
            )
        }
        val shaHex = md.digest().joinToString("") { "%02x".format(it) }
        val shaShort = if (shaHex.length >= 20) "${shaHex.take(16)}…${shaHex.takeLast(4)}" else shaHex

        runCatching {
            ZipFile(staged).use { zf ->
                val propEntry = zf.getEntry("module.prop")
                    ?: return@withContext ZipModuleInspection(
                        staged.absolutePath, staged.name, total, shaShort,
                        "", "", "", "", "", "", null, emptyList(), emptyList(), emptyList(),
                        false, "module.prop tidak ditemukan di dalam ZIP.", "module.prop not found inside ZIP."
                    )
                val propText = zf.getInputStream(propEntry).use {
                    LynxStoragePaths.readStreamTextBounded(it, 16 * 1024)
                }.orEmpty()
                val props = parseModuleProp(propText.lines())
                val id = props["id"].orEmpty().trim()
                if (!ShellEscape.isSafeModuleId(id)) {
                    return@withContext ZipModuleInspection(
                        staged.absolutePath, staged.name, total, shaShort,
                        id, props["name"].orEmpty(), props["version"].orEmpty(), props["versionCode"].orEmpty(),
                        props["author"].orEmpty(), props["description"].orEmpty(), null,
                        emptyList(), emptyList(), emptyList(),
                        false, "ID modul di module.prop tidak valid.", "Invalid module id in module.prop."
                    )
                }
                val hookNames = listOf("customize.sh", "post-fs-data.sh", "service.sh", "action.sh", "sepolicy.rule", "system.prop", "webroot/index.html")
                val hooks = hookNames.filter { zf.getEntry(it) != null }
                val overlays = mutableListOf<String>()
                val entries = zf.entries()
                while (entries.hasMoreElements() && overlays.size < MAX_OVERLAY_FILES_PER_MOD) {
                    val ze = entries.nextElement()
                    if (!ze.isDirectory && ze.name.startsWith("system/")) {
                        overlays.add("/" + ze.name)
                    }
                }
                val existing = installedModules.firstOrNull { it.id == id }
                val conflicts = installedModules
                    .filter { it.id != id && it.isMountEffective && it.overlayPaths.any { p -> p in overlays } }
                    .map { it.name }
                    .distinct()

                ZipModuleInspection(
                    stagedPath = staged.absolutePath,
                    fileName = staged.name,
                    sizeBytes = total,
                    sha256 = shaShort,
                    id = id,
                    name = props["name"].orEmpty().ifBlank { id },
                    version = props["version"].orEmpty().ifBlank { "—" },
                    versionCode = props["versionCode"].orEmpty().ifBlank { "0" },
                    author = props["author"].orEmpty().ifBlank { "—" },
                    description = props["description"].orEmpty(),
                    existingVersion = existing?.version,
                    hooks = hooks,
                    overlayPaths = overlays,
                    conflictingModules = conflicts,
                    isValid = true
                )
            }
        }.getOrElse {
            ZipModuleInspection(
                staged.absolutePath, staged.name, total, shaShort,
                "", "", "", "", "", "", null, emptyList(), emptyList(), emptyList(),
                false, "Arsip ZIP rusak atau tidak dapat dibuka.", "Corrupted or unreadable ZIP archive."
            )
        }
    }

    suspend fun installStagedZip(
        host: RootHostKind,
        stagedPath: String,
        onLine: (String) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        val f = File(stagedPath)
        if (!f.isFile || Shell.isAppGrantedRoot() == false) {
            onLine("ERROR: Berkas arsip tidak ditemukan atau root tidak tersedia.")
            return@withContext 1
        }
        val qZip = ShellEscape.quote(f.absolutePath)
        val cmd = when (host) {
            RootHostKind.KERNEL_SU -> "if [ -x /data/adb/ksud ]; then /data/adb/ksud module install $qZip; else ksud module install $qZip; fi 2>&1"
            RootHostKind.APATCH -> "if [ -x /data/adb/apd ]; then /data/adb/apd module install $qZip; else apd module install $qZip; fi 2>&1"
            RootHostKind.MAGISK -> "magisk --install-module $qZip 2>&1"
            RootHostKind.UNKNOWN -> {
                onLine("ERROR: Host root tidak terdeteksi untuk memasang modul ZIP.")
                return@withContext 1
            }
        }
        onLine("- Host: ${host.displayName}")
        val cbList = object : ArrayList<String>() {
            override fun add(element: String): Boolean {
                onLine(element)
                return super.add(element)
            }
        }
        val res = Shell.cmd(cmd).to(cbList).exec()
        runCatching { f.delete() }
        if (res.code == 0) invalidateModulesCache()
        res.code
    }

    suspend fun exportInventory(
        context: Context,
        host: RootHostInfo,
        modules: List<RootModuleEntry>,
        environment: RootEnvironmentReport? = null
    ): ModuleActionResult = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "lynx_modules_$stamp.txt"
        val text = buildString {
            appendLine("Lynx Root Module Inventory")
            val hostLine = buildString {
                append("Host: ${host.variantName} ${host.version}")
                if (host.runtimeMode.isNotBlank()) append(" [${host.runtimeMode}]")
                append(" (${host.mountMethodLabel})")
            }
            appendLine(hostLine)
            appendLine("SELinux: ${host.selinuxMode} | Zygisk: ${host.zygiskLabel}")
            environment?.let { env ->
                val metaLabel = if (env.metaModule.activeModuleName.isNotBlank()) {
                    "${env.metaModule.activeModuleName} ${env.metaModule.activeVersion} (${env.metaModule.status.name})"
                } else env.metaModule.status.name
                appendLine("Meta-Module: $metaLabel")
                val susfsLabel = when (env.susfs.status) {
                    SusfsStatus.ACTIVE -> "ACTIVE ${env.susfs.version} (${env.susfs.enabledFeatures.size} features)"
                    SusfsStatus.KERNEL_ONLY -> "KERNEL_ONLY (${env.susfs.enabledFeatures.size} features)"
                    else -> env.susfs.status.name
                }
                appendLine("SUSFS: $susfsLabel")
                val eco = env.items.filter { it.key != "zygisk" }.joinToString(", ") { "${it.label}: ${it.value}" }
                if (eco.isNotBlank()) appendLine("Ecosystem: $eco")
            }
            appendLine("Modules: ${modules.size} (${modules.count { it.isEnabled }} active)")
            appendLine("---")
            modules.sortedBy { it.name.lowercase(Locale.ROOT) }.forEach { m ->
                val flags = buildList {
                    add(if (m.isEnabled) "active" else "disabled")
                    if (m.isMetaModule) add("metamodule")
                    if (m.isSusfsModule) add("susfs")
                    if (m.isSkipMount) add("skip_mount")
                    if (m.isPendingRemove) add("pending_remove")
                }.joinToString(",")
                appendLine("${m.name} | id=${m.id} | ver=${m.version} | author=${m.author} | $flags")
            }
        }
        val saved = LynxStoragePaths.writeStream(context, LynxStoragePaths.SUB_MODULES, fileName, "text/plain") { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
        }
        if (saved.ok) {
            ModuleActionResult(true, "Tersimpan di ${saved.displayPath}", "Saved to ${saved.displayPath}")
        } else {
            ModuleActionResult(false, "Gagal menyimpan daftar modul.", "Failed to save module list.")
        }
    }

    suspend fun listBackups(): List<ModuleBackupFileSummary> = withContext(Dispatchers.IO) {
        LynxStoragePaths.listFiles(LynxStoragePaths.SUB_MODULES, prefix = "lynx_modules_", suffix = ".txt")
            .take(20)
            .map { ModuleBackupFileSummary(it.name, it.absolutePath, it.sizeBytes, it.lastModifiedMs) }
    }

    suspend fun deleteBackup(fileName: String): Boolean = withContext(Dispatchers.IO) {
        LynxStoragePaths.deleteFile(LynxStoragePaths.SUB_MODULES, fileName)
    }

    fun shareBackup(context: Context, entry: ModuleBackupFileSummary, en: Boolean) {
        LynxStoragePaths.shareStoredFile(
            context,
            LynxStoragePaths.StoredFileEntry(entry.name, entry.absolutePath, entry.sizeBytes, entry.lastModifiedMs),
            "text/plain",
            if (en) "Share module inventory" else "Bagikan daftar modul"
        )
    }
}
