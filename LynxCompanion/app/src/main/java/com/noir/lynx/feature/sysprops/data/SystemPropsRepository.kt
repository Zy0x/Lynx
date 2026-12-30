package com.noir.lynx.feature.sysprops.data

import android.content.Context
import android.os.Build
import com.noir.lynx.BuildConfig
import com.noir.lynx.core.cache.SystemProbeCache
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.core.storage.LynxStoragePaths
import com.noir.lynx.feature.sysprops.model.PropActionResult
import com.noir.lynx.feature.sysprops.model.PropBackupFileSummary
import com.noir.lynx.feature.sysprops.model.PropBackupItem
import com.noir.lynx.feature.sysprops.model.PropBackupPayload
import com.noir.lynx.feature.sysprops.model.PropDiffStatus
import com.noir.lynx.feature.sysprops.model.PropRestoreDiffItem
import com.noir.lynx.feature.sysprops.model.PropRisk
import com.noir.lynx.feature.sysprops.model.PropScope
import com.noir.lynx.feature.sysprops.model.SystemPropEntry
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SystemPropsRepository {

    private data class PropMeta(
        val descId: String,
        val descEn: String,
        val presets: List<String> = emptyList(),
        val risk: PropRisk = PropRisk.LOW
    )

    private val KNOWN_META: Map<String, PropMeta> = mapOf(
        "debug.hwui.renderer" to PropMeta(
            "Mesin gambar untuk antarmuka aplikasi. Perubahan terasa pada aplikasi yang dibuka ulang.",
            "Rendering backend for app UI. Applies to newly relaunched apps.",
            listOf("skiagl", "skiavk", "opengl"),
            PropRisk.LOW
        ),
        "debug.sf.disable_backpressure" to PropMeta(
            "Menonaktifkan penundaan antrean frame kompositor layar saat beban tinggi.",
            "Disables frame queue backpressure in the display compositor under heavy load.",
            listOf("0", "1"),
            PropRisk.MEDIUM
        ),
        "debug.egl.swapinterval" to PropMeta(
            "Pengatur sinkronisasi vertikal (VSync) grafis. Nilai 0 melepas batas VSync. Dikelola juga di Video & codec.",
            "Vertical sync (VSync) interval for graphics surfaces. 0 disables pacing. Also managed in Video & codec.",
            listOf("0", "1"),
            PropRisk.MEDIUM
        ),
        "debug.stagefright.ccodec" to PropMeta(
            "Prioritas penggunaan Codec 2.0 saat memutar video dan media. Dikelola juga di Video & codec.",
            "Priority setting for Codec 2.0 during media playback. Also managed in Video & codec.",
            listOf("0", "1", "4"),
            PropRisk.MEDIUM
        ),
        "persist.sys.timezone" to PropMeta(
            "Zona waktu utama yang disimpan permanen untuk jadwal dan log sistem.",
            "Primary persisted timezone used by schedules and system logs.",
            listOf("Asia/Jakarta", "Asia/Makassar", "Asia/Jayapura"),
            PropRisk.LOW
        ),
        "persist.sys.usb.config" to PropMeta(
            "Mode sambungan USB bawaan setelah perangkat dimulai ulang.",
            "Default USB connection mode restored after reboot.",
            listOf("mtp", "mtp,adb", "ptp,adb"),
            PropRisk.MEDIUM
        ),
        "persist.vendor.camera.HAL3.enabled" to PropMeta(
            "Mengaktifkan antarmuka Camera2 API penuh untuk aplikasi kamera pihak ketiga.",
            "Enables full Camera2 API access for third-party camera apps.",
            listOf("0", "1"),
            PropRisk.MEDIUM
        ),
        "ro.sf.lcd_density" to PropMeta(
            "Kepadatan piksel (DPI) bawaan layar. Nilai ekstrem dapat membuat layar sulit dipakai.",
            "Default display density (DPI). Extreme values can hinder usability.",
            listOf("380", "400", "420", "440"),
            PropRisk.MEDIUM
        ),
        "ro.build.version.release" to PropMeta(
            "Versi Android yang dilaporkan sistem ke aplikasi. Mengubahnya berisiko memicu galat.",
            "Android version reported to apps. Changing this risks compatibility errors.",
            emptyList(),
            PropRisk.HIGH
        ),
        "ro.treble.enabled" to PropMeta(
            "Menandakan pemisahan partisi sistem dan vendor (Project Treble).",
            "Indicates separated system and vendor partitions (Project Treble).",
            emptyList(),
            PropRisk.HIGH
        ),
        "ro.hardware.vulkan" to PropMeta(
            "Driver grafis Vulkan yang dimuat perangkat saat boot awal.",
            "Vulkan graphics driver loaded during early boot.",
            emptyList(),
            PropRisk.HIGH
        )
    )

    private val PROTECTED_PREFIXES = listOf(
        "ro.build.",
        "ro.product.",
        "ro.boot.",
        "ro.bootloader",
        "ro.hardware",
        "ro.crypto.",
        "ro.treble.",
        "ro.vndk.",
        "ro.board.platform",
        "ro.soc.",
        "ro.serialno",
        "ro.secure",
        "ro.debuggable"
    )

    private val GETPROP_LINE_REGEX = Regex("^\\[([^\\]]+)]: \\[(.*)]$")

    @Volatile var cachedProps: List<SystemPropEntry>? = null
        private set
    @Volatile var cachedHasResetprop: Boolean? = null
        private set
    val cachedBaseline = LinkedHashMap<String, String>()

    fun isProtectedKey(key: String): Boolean {
        val k = key.trim().lowercase(Locale.ROOT)
        return PROTECTED_PREFIXES.any { k.startsWith(it) } ||
            k == "selinux.restorecon_recursive" ||
            k.startsWith("ctl.")
    }

    fun classifyScope(key: String): PropScope = when {
        key.startsWith("ro.") -> PropScope.BOOT_RO
        key.startsWith("persist.") -> PropScope.REBOOT
        key.startsWith("debug.") -> PropScope.LIVE
        else -> PropScope.RUNTIME
    }

    fun isVendorKey(key: String): Boolean =
        key.startsWith("vendor.") || key.startsWith("ro.vendor.") || key.startsWith("persist.vendor.")

    fun isDisplayKey(key: String): Boolean {
        val l = key.lowercase(Locale.ROOT)
        return "hwui" in l || "sf." in l || "egl" in l || "vulkan" in l ||
            "camera" in l || "stagefright" in l || "codec" in l || "display" in l || "density" in l
    }

    /** Pure parser for `getprop` output (`[key]: [value]`). */
    fun parseGetpropOutput(
        lines: List<String>,
        baseline: Map<String, String> = emptyMap()
    ): List<SystemPropEntry> {
        val out = ArrayList<SystemPropEntry>(lines.size.coerceAtMost(2048))
        val seen = HashSet<String>()
        lines.forEach { raw ->
            val m = GETPROP_LINE_REGEX.matchEntire(raw.trim()) ?: return@forEach
            val key = m.groupValues[1].trim()
            if (!ShellEscape.isSafePropKey(key) || !seen.add(key)) return@forEach
            val value = m.groupValues[2]
            val orig = baseline[key] ?: value
            val meta = KNOWN_META[key]
            val prot = isProtectedKey(key)
            val scope = classifyScope(key)
            val descId = meta?.descId ?: when (scope) {
                PropScope.BOOT_RO -> "Properti baca-saja yang dimuat saat awal menyala."
                PropScope.REBOOT -> "Properti tersimpan lintas restart perangkat."
                PropScope.LIVE -> "Properti pengaturan waktu berjalan (debug/grafis)."
                PropScope.RUNTIME -> "Properti status internal sistem Android."
            }
            val descEn = meta?.descEn ?: when (scope) {
                PropScope.BOOT_RO -> "Read-only property loaded during early boot."
                PropScope.REBOOT -> "Persistent property retained across reboots."
                PropScope.LIVE -> "Runtime debug or graphics property."
                PropScope.RUNTIME -> "Internal Android system status property."
            }
            out.add(
                SystemPropEntry(
                    key = key,
                    value = value,
                    origValue = orig,
                    scope = scope,
                    isVendor = isVendorKey(key),
                    isDisplay = isDisplayKey(key),
                    isProtected = prot,
                    risk = if (prot) PropRisk.HIGH else (meta?.risk ?: PropRisk.LOW),
                    descId = descId,
                    descEn = descEn,
                    presets = meta?.presets.orEmpty()
                )
            )
        }
        return out.sortedWith(
            compareByDescending<SystemPropEntry> { it.isChanged }
                .thenBy { it.key.lowercase(Locale.ROOT) }
        )
    }

    /** Pure filter & sort helper. */
    fun filterAndSortProps(
        entries: List<SystemPropEntry>,
        query: String,
        chip: String,
        sortMode: String,
        showRo: Boolean = true,
        showVendor: Boolean = true,
        hideEmpty: Boolean = true
    ): List<SystemPropEntry> {
        val q = query.trim().lowercase(Locale.ROOT)
        val filtered = entries.filter { p ->
            if (!showRo && p.scope == PropScope.BOOT_RO) return@filter false
            if (!showVendor && p.isVendor) return@filter false
            if (hideEmpty && p.value.isEmpty() && !p.isChanged) return@filter false
            val chipOk = when (chip) {
                "changed" -> p.isChanged
                "live" -> p.scope == PropScope.LIVE
                "reboot" -> p.scope == PropScope.REBOOT
                "ro" -> p.scope == PropScope.BOOT_RO
                "display" -> p.isDisplay
                else -> true
            }
            val qOk = q.isEmpty() ||
                p.key.lowercase(Locale.ROOT).contains(q) ||
                p.value.lowercase(Locale.ROOT).contains(q) ||
                p.descId.lowercase(Locale.ROOT).contains(q) ||
                p.descEn.lowercase(Locale.ROOT).contains(q)
            chipOk && qOk
        }
        return when (sortMode) {
            "changed" -> filtered.sortedWith(
                compareByDescending<SystemPropEntry> { it.isChanged }
                    .thenBy { it.key.lowercase(Locale.ROOT) }
            )
            "reboot" -> filtered.sortedWith(
                compareBy<SystemPropEntry> {
                    when (it.scope) {
                        PropScope.REBOOT -> 0
                        PropScope.BOOT_RO -> 1
                        PropScope.LIVE -> 2
                        PropScope.RUNTIME -> 3
                    }
                }.thenBy { it.key.lowercase(Locale.ROOT) }
            )
            else -> filtered.sortedBy { it.key.lowercase(Locale.ROOT) }
        }
    }

    fun buildBackupJson(items: List<PropBackupItem>): String {
        val clean = items.filter {
            ShellEscape.isSafePropKey(it.key) && ShellEscape.isSafePropValue(it.value)
        }.distinctBy { it.key }.sortedBy { it.key }
        val root = JSONObject()
        root.put("format", PropBackupPayload.FORMAT_V1)
        root.put("count", clean.size)
        root.put("createdAtMs", System.currentTimeMillis())
        root.put("androidRelease", Build.VERSION.RELEASE.orEmpty())
        root.put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
        root.put("appVersion", BuildConfig.VERSION_NAME)
        val arr = JSONArray()
        clean.forEach { item ->
            arr.put(JSONObject().put("key", item.key).put("value", item.value))
        }
        root.put("items", arr)
        return root.toString(2)
    }

    fun parseBackupJson(raw: String): Result<PropBackupPayload> = runCatching {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= LynxStoragePaths.MAX_IMPORT_BYTES) { "Empty or oversized backup" }
        val obj = JSONObject(trimmed)
        require(obj.optString("format", "") == PropBackupPayload.FORMAT_V1) { "Unsupported props backup format" }
        val arr = obj.optJSONArray("items") ?: JSONArray()
        val parsed = mutableListOf<PropBackupItem>()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val k = row.optString("key", "").trim()
            val v = row.optString("value", "")
            if (ShellEscape.isSafePropKey(k) && ShellEscape.isSafePropValue(v)) {
                parsed.add(PropBackupItem(k, v))
            }
        }
        PropBackupPayload(
            format = PropBackupPayload.FORMAT_V1,
            items = parsed.distinctBy { it.key },
            createdAtMs = obj.optLong("createdAtMs", 0L),
            androidRelease = obj.optString("androidRelease", "").trim(),
            deviceModel = obj.optString("deviceModel", "").trim(),
            appVersion = obj.optString("appVersion", "").trim()
        )
    }

    fun buildRestoreDiff(
        payload: PropBackupPayload,
        currentEntries: List<SystemPropEntry>
    ): List<PropRestoreDiffItem> {
        val byKey = currentEntries.associateBy { it.key }
        return payload.items.map { item ->
            val cur = byKey[item.key]?.value.orEmpty()
            val status = when {
                isProtectedKey(item.key) -> PropDiffStatus.SKIP_PROTECTED
                cur == item.value -> PropDiffStatus.SAME
                else -> PropDiffStatus.CHANGED
            }
            PropRestoreDiffItem(
                key = item.key,
                targetValue = item.value,
                currentValue = cur,
                status = status
            )
        }
    }

    suspend fun loadProps(baseline: Map<String, String> = emptyMap(), force: Boolean = false): List<SystemPropEntry> =
        withContext(Dispatchers.IO) {
            val lines = SystemProbeCache.readAllPropsLines(force = force) {
                if (Shell.isAppGrantedRoot() != false) {
                    Shell.cmd("getprop 2>/dev/null").exec().out
                } else {
                    runCatching {
                        val proc = ProcessBuilder("getprop").start()
                        proc.inputStream.bufferedReader().readLines()
                    }.getOrDefault(emptyList())
                }
            }
            parseGetpropOutput(lines, baseline).also { cachedProps = it }
        }

    suspend fun applyProperty(key: String, value: String): PropActionResult = withContext(Dispatchers.IO) {
        if (!ShellEscape.isSafePropKey(key)) {
            return@withContext PropActionResult(false, "Nama properti tidak valid.", "Invalid property key.")
        }
        if (isProtectedKey(key)) {
            return@withContext PropActionResult(false, "Properti identitas inti dilindungi.", "Core identity property is protected.")
        }
        if (!ShellEscape.isSafePropValue(value)) {
            return@withContext PropActionResult(false, "Nilai memuat karakter yang tidak diizinkan.", "Value contains disallowed characters.")
        }
        if (Shell.isAppGrantedRoot() == false) {
            return@withContext PropActionResult(false, "Akses root diperlukan untuk mengubah properti.", "Root access is required to modify properties.")
        }
        val qk = ShellEscape.quote(key)
        val qv = ShellEscape.quote(value)
        val cmd = if (value.isEmpty()) {
            "if command -v resetprop >/dev/null 2>&1; then resetprop -d $qk; else setprop $qk ''; fi"
        } else {
            "if command -v resetprop >/dev/null 2>&1; then resetprop $qk $qv; else setprop $qk $qv; fi"
        }
        val r = Shell.cmd(cmd).exec()
        if (r.isSuccess) {
            SystemProbeCache.invalidateProp(key)
            cachedProps = null
            val verify = Shell.cmd("getprop $qk").exec().out.firstOrNull()?.trim().orEmpty()
            if (verify == value) {
                PropActionResult(true, "Properti diterapkan & terverifikasi.", "Property applied & verified.")
            } else {
                PropActionResult(true, "Perintah dikirim (nilai terbaca: $verify).", "Command sent (current value: $verify).")
            }
        } else {
            PropActionResult(false, "Gagal menulis properti sistem.", "Failed to update system property.")
        }
    }

    suspend fun exportBackup(context: Context, changedItems: List<PropBackupItem>): PropActionResult =
        withContext(Dispatchers.IO) {
            if (changedItems.isEmpty()) {
                return@withContext PropActionResult(false, "Belum ada perubahan properti untuk dicadangkan.", "No modified properties to back up.")
            }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "lynx_props_$stamp.json"
            val bytes = buildBackupJson(changedItems).toByteArray(Charsets.UTF_8)
            val saved = LynxStoragePaths.writeStream(context, LynxStoragePaths.SUB_PROPS, fileName, "application/json") { out ->
                out.write(bytes)
            }
            if (saved.ok) {
                PropActionResult(true, "Tersimpan di ${saved.displayPath}", "Saved to ${saved.displayPath}")
            } else {
                PropActionResult(false, "Gagal menyimpan cadangan properti.", "Failed to save property backup.")
            }
        }

    suspend fun listBackups(): List<PropBackupFileSummary> = withContext(Dispatchers.IO) {
        LynxStoragePaths.listFiles(LynxStoragePaths.SUB_PROPS, prefix = "lynx_props_", suffix = ".json")
            .take(25)
            .map { e ->
                val raw = LynxStoragePaths.readTextBounded(e.absolutePath)
                val parsed = raw?.let { parseBackupJson(it).getOrNull() }
                PropBackupFileSummary(
                    name = e.name,
                    absolutePath = e.absolutePath,
                    sizeBytes = e.sizeBytes,
                    lastModifiedMs = e.lastModifiedMs,
                    propCount = parsed?.items?.size,
                    androidRelease = parsed?.androidRelease.orEmpty()
                )
            }
    }

    suspend fun readBackupFile(summary: PropBackupFileSummary): PropBackupPayload? = withContext(Dispatchers.IO) {
        val raw = LynxStoragePaths.readTextBounded(summary.absolutePath) ?: return@withContext null
        parseBackupJson(raw).getOrNull()
    }

    suspend fun deleteBackupFile(fileName: String): Boolean = withContext(Dispatchers.IO) {
        LynxStoragePaths.deleteFile(LynxStoragePaths.SUB_PROPS, fileName)
    }

    fun shareBackupFile(context: Context, summary: PropBackupFileSummary, en: Boolean) {
        val ok = LynxStoragePaths.shareStoredFile(
            context = context,
            entry = LynxStoragePaths.StoredFileEntry(summary.name, summary.absolutePath, summary.sizeBytes, summary.lastModifiedMs),
            mimeType = "application/json",
            chooserTitle = if (en) "Share property backup" else "Bagikan cadangan properti"
        )
        if (!ok) {
            android.widget.Toast.makeText(
                context,
                if (en) "Unable to share backup file." else "Gagal membagikan berkas cadangan.",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    suspend fun hasResetprop(): Boolean = withContext(Dispatchers.IO) {
        (Shell.isAppGrantedRoot() != false && Shell.cmd("command -v resetprop >/dev/null 2>&1").exec().isSuccess)
            .also { cachedHasResetprop = it }
    }
}
