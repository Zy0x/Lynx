package com.noir.lynx.feature.rootmodules.data

import com.noir.lynx.data.LynxGraphicsEngineRepository
import com.noir.lynx.feature.rootmodules.model.EcosystemCategory
import com.noir.lynx.feature.rootmodules.model.EcosystemTone
import com.noir.lynx.feature.rootmodules.model.MetaModuleInfo
import com.noir.lynx.feature.rootmodules.model.MetaModuleStatus
import com.noir.lynx.feature.rootmodules.model.RootEcosystemItem
import com.noir.lynx.feature.rootmodules.model.RootEnvironmentReport
import com.noir.lynx.feature.rootmodules.model.RootHostInfo
import com.noir.lynx.feature.rootmodules.model.RootHostKind
import com.noir.lynx.feature.rootmodules.model.RootModuleEntry
import com.noir.lynx.feature.rootmodules.model.SusfsInfo
import com.noir.lynx.feature.rootmodules.model.SusfsStatus
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Single-round-trip detector for Root Manager variants, Meta-Modules, SUSFS
 * (kernel patch + userspace binary/module), and companion root ecosystem tools.
 *
 * Privacy guarantee: never reads secret file contents (e.g., keybox.xml, pif.prop);
 * checks only existence / non-empty flags and safe metadata line counts.
 */
object RootEnvironmentProbe {

    private val VERSION_NUMBER_REGEX = Regex("(\\d+\\.\\d+(?:\\.\\d+)?(?:[-._a-zA-Z0-9]+)?)")
    private val SUSFS_CONFIG_FEAT_REGEX = Regex("^CONFIG_KSU_SUSFS_([A-Z0-9_]+)=y$")
    private val BUSYBOX_VER_REGEX = Regex("v\\d+\\.\\d+(?:\\.\\d+)*", RegexOption.IGNORE_CASE)
    private val ERROR_TOKEN_REGEX = Regex("(?i)(not\\s+supported|invalid|error|failed|unknown|usage:|no\\s+such)")

    data class HostVariantInfo(
        val name: String,
        val badge: String,
        val cleanVersion: String
    )

    data class MountBackendClassification(
        val fullLabel: String,
        val shortLabel: String
    )

    /** Checks if `module.prop` explicitly declares a KernelSU/APatch metamodule (`1` or `true`). */
    fun isMetaModuleProp(props: Map<String, String>): Boolean {
        val raw = props["metamodule"]?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return raw == "1" || raw == "true"
    }

    /** High-precision check for dedicated SUSFS userspace modules (e.g. `susfs4ksu`). */
    fun isSusfsModuleProp(id: String, props: Map<String, String>): Boolean {
        val lowId = id.trim().lowercase(Locale.ROOT)
        val lowName = props["name"].orEmpty().trim().lowercase(Locale.ROOT)
        if (lowId.contains("susfs")) return true
        return lowName.startsWith("susfs") || lowName.contains("susfs4ksu") || lowName.contains("susfs for ")
    }

    /** Classifies the mount backend of a metamodule by ID, name, and description. */
    fun classifyMetaMountBackend(id: String, name: String, description: String): MountBackendClassification {
        val haystack = "$id $name $description".lowercase(Locale.ROOT)
        return when {
            haystack.contains("nomount") -> MountBackendClassification("VFS Path Redirection", "NoMount")
            haystack.contains("zeromount") -> MountBackendClassification("VFS + SUSFS Fallback", "ZeroMount")
            haystack.contains("hymofs") || haystack.contains("hymomount") || haystack.contains("hymo") ->
                MountBackendClassification("HymoFS Hybrid", "HymoFS")
            haystack.contains("hybrid_mount") || haystack.contains("meta-hybrid") || haystack.contains("hybrid mount") ->
                MountBackendClassification("Hybrid (OverlayFS + Magic)", "Hybrid")
            haystack.contains("magic_mount") || haystack.contains("magic-mount") || haystack.contains("mmrs") ->
                MountBackendClassification("Magic Mount (Bind)", "Magic")
            haystack.contains("mountify") -> MountBackendClassification("OverlayFS (Mountify)", "Mountify")
            haystack.contains("meta-overlayfs") || haystack.contains("overlayfs") || haystack.contains("overlay") ->
                MountBackendClassification("OverlayFS", "OverlayFS")
            haystack.contains("bind") -> MountBackendClassification("Bind Mount", "Bind")
            else -> {
                val short = name.trim().ifBlank { id }.take(12)
                MountBackendClassification("Custom Meta-Module", short)
            }
        }
    }

    /** Extracts a specific root manager variant label (KernelSU Next, SukiSU Ultra, Kitsune, etc.). */
    fun resolveHostVariant(
        kind: RootHostKind,
        rawVersion: String,
        helpLine: String,
        suVersion: String,
        hasSukiSuDir: Boolean
    ): HostVariantInfo {
        val combined = "$helpLine $rawVersion $suVersion".lowercase(Locale.ROOT)
        val cleanVer = VERSION_NUMBER_REGEX.find(rawVersion)?.groupValues?.get(1)
            ?: VERSION_NUMBER_REGEX.find(suVersion)?.groupValues?.get(1)
            ?: rawVersion.trim().ifBlank { "—" }
        return when (kind) {
            RootHostKind.KERNEL_SU -> when {
                hasSukiSuDir || combined.contains("sukisu") -> {
                    val name = if (combined.contains("ultra")) "SukiSU Ultra" else "SukiSU"
                    HostVariantInfo(name, "SK", cleanVer)
                }
                combined.contains("wildksu") || combined.contains("wild ksu") ->
                    HostVariantInfo("WildKSU", "WK", cleanVer)
                combined.contains("rksu") ->
                    HostVariantInfo("RKSU", "RK", cleanVer)
                combined.contains("kowsu") ->
                    HostVariantInfo("KowSU", "KW", cleanVer)
                combined.contains("next") || combined.contains("ksun") ->
                    HostVariantInfo("KernelSU Next", "KN", cleanVer)
                else -> HostVariantInfo("KernelSU", "KS", cleanVer)
            }
            RootHostKind.APATCH -> when {
                combined.contains("folk") -> HostVariantInfo("FolkPatch", "FP", cleanVer)
                else -> HostVariantInfo("APatch", "AP", cleanVer)
            }
            RootHostKind.MAGISK -> when {
                combined.contains("kitsune") || combined.contains("delta") ->
                    HostVariantInfo("Kitsune Mask", "KM", cleanVer)
                combined.contains("alpha") ->
                    HostVariantInfo("Magisk Alpha", "MA", cleanVer)
                combined.contains("canary") ->
                    HostVariantInfo("Magisk Canary", "MG", cleanVer)
                else -> HostVariantInfo("Magisk", "MG", cleanVer)
            }
            RootHostKind.UNKNOWN -> HostVariantInfo("Root", "RT", cleanVer)
        }
    }

    /** Formats `ksud debug info` `runtime_mode` value cleanly. */
    fun formatRuntimeMode(raw: String, isLkmFlag: String): String {
        val low = raw.trim().lowercase(Locale.ROOT)
        return when {
            low.contains("late") -> "Late-load"
            low.contains("lkm") -> "LKM"
            low.contains("built") -> "Built-in"
            isLkmFlag.equals("true", ignoreCase = true) -> "LKM"
            isLkmFlag.equals("false", ignoreCase = true) -> "Built-in"
            low.isNotEmpty() -> raw.trim()
            else -> ""
        }
    }

    /** Extracts a module ID from `/data/adb/metamodule` symlink target path. */
    fun extractMetaModuleIdFromSymlink(target: String): String {
        val clean = target.trim().trimEnd('/')
        if (clean.isEmpty()) return ""
        return clean.substringAfterLast('/').trim()
    }

    /** Pure resolver for Meta-Module status across KernelSU, APatch, and Magisk. */
    fun resolveMetaModule(
        hostKind: RootHostKind,
        modules: List<RootModuleEntry>,
        symlinkTarget: String,
        ksudMetaRaw: String,
        kernelOverlayFsSupported: Boolean,
        kernelNoMountSupported: Boolean,
        hasZeroMountDev: Boolean,
        hasHymoDev: Boolean,
        nomountRulesCount: Int?
    ): MetaModuleInfo {
        val symlinkId = extractMetaModuleIdFromSymlink(symlinkTarget)
        val symlinkExists = symlinkId.isNotEmpty()
        val ksudMetaLow = ksudMetaRaw.trim().lowercase(Locale.ROOT)
        val ksudInstalled: Boolean? = when {
            ksudMetaLow.contains("not installed") -> false
            ksudMetaLow == "installed" || ksudMetaLow.contains("installed") -> true
            else -> null
        }

        val candidates = modules.filter { it.isMetaModule || (symlinkExists && it.id == symlinkId) }
            .distinctBy { it.id }
        val primary = candidates.firstOrNull { symlinkExists && it.id == symlinkId }
            ?: candidates.singleOrNull()
            ?: candidates.firstOrNull { it.isEnabled && !it.isPendingRemove }
            ?: candidates.firstOrNull()

        val status = when {
            candidates.size > 1 -> MetaModuleStatus.CONFLICT
            primary != null && symlinkExists && primary.id == symlinkId -> when {
                !primary.isEnabled || primary.isPendingRemove -> MetaModuleStatus.DISABLED
                primary.isPendingUpdate -> MetaModuleStatus.PENDING_REBOOT
                else -> MetaModuleStatus.ACTIVE
            }
            primary != null -> when {
                !primary.isEnabled || primary.isPendingRemove -> MetaModuleStatus.DISABLED
                else -> MetaModuleStatus.PENDING_REBOOT
            }
            hostKind == RootHostKind.MAGISK -> MetaModuleStatus.NOT_NEEDED
            ksudInstalled == false -> MetaModuleStatus.MISSING_REQUIRED
            hostKind == RootHostKind.KERNEL_SU || hostKind == RootHostKind.APATCH -> {
                // Only flag MISSING_REQUIRED if host explicitly supports metamodules (ksud/apd confirmed or symlink existed).
                if (ksudInstalled != null) MetaModuleStatus.MISSING_REQUIRED else MetaModuleStatus.NOT_NEEDED
            }
            else -> MetaModuleStatus.NOT_NEEDED
        }

        val backend = if (primary != null) {
            classifyMetaMountBackend(primary.id, primary.name, primary.description)
        } else null

        val primaryLow = "${primary?.id.orEmpty()} ${primary?.name.orEmpty()}".lowercase(Locale.ROOT)
        val (kernelOk, kernelLabel) = when {
            primaryLow.contains("nomount") -> kernelNoMountSupported to "CONFIG_NOMOUNT"
            primaryLow.contains("zeromount") -> hasZeroMountDev to "/dev/zeromount"
            primaryLow.contains("hymo") -> hasHymoDev to "/dev/hymo"
            primary != null && backend?.fullLabel?.contains("OverlayFS", ignoreCase = true) == true ->
                kernelOverlayFsSupported to "CONFIG_OVERLAY_FS"
            primary != null && backend?.fullLabel?.contains("Magic", ignoreCase = true) == true ->
                true to "Bind Mount (kernel)"
            else -> kernelOverlayFsSupported to "CONFIG_OVERLAY_FS"
        }

        val rules = if (primaryLow.contains("nomount") && nomountRulesCount != null && nomountRulesCount >= 0) {
            nomountRulesCount
        } else null

        return MetaModuleInfo(
            status = status,
            activeModuleId = primary?.id.orEmpty(),
            activeModuleName = primary?.name.orEmpty(),
            activeVersion = primary?.version.orEmpty(),
            mountBackend = backend?.fullLabel.orEmpty(),
            shortBackend = backend?.shortLabel.orEmpty(),
            symlinkTarget = symlinkTarget.trim(),
            symlinkExists = symlinkExists,
            ksudReportedInstalled = ksudInstalled,
            activeRulesCount = rules,
            hooks = primary?.hooks.orEmpty(),
            allMetaModuleIds = candidates.map { it.id },
            hasKernelConfigSupport = kernelOk,
            kernelSupportLabel = kernelLabel
        )
    }

    /** Cleans raw SUSFS feature tokens from either `ksu_susfs show enabled_features` or `/proc/config.gz`. */
    fun parseSusfsFeatures(lines: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        lines.forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val cfgMatch = SUSFS_CONFIG_FEAT_REGEX.matchEntire(trimmed)
            val token = when {
                cfgMatch != null -> cfgMatch.groupValues[1]
                trimmed.startsWith("CONFIG_KSU_SUSFS_") -> trimmed.removePrefix("CONFIG_KSU_SUSFS_").substringBefore('=')
                trimmed.matches(Regex("^[A-Z0-9_]{3,64}$")) -> trimmed
                else -> return@forEach
            }
            if (token == "ENABLE_LOG") return@forEach
            out.add(token)
        }
        return out.toList()
    }

    /** Pure resolver for SUSFS state distinguishing kernel patch vs userspace binary/module. */
    fun resolveSusfs(
        modules: List<RootModuleEntry>,
        binaryPath: String,
        rawVersion: String,
        rawVariant: String,
        binFeatureLines: List<String>,
        cfgFeatureLines: List<String>,
        kernelConfigPresent: Boolean,
        sysfsPresent: Boolean,
        kallsymsHit: Boolean,
        dataDirPresent: Boolean
    ): SusfsInfo {
        val susfsMod = modules.firstOrNull { it.isSusfsModule }
        val cleanVer = rawVersion.trim().takeUnless { it.isEmpty() || ERROR_TOKEN_REGEX.containsMatchIn(it) }.orEmpty()
        val cleanVar = rawVariant.trim().takeUnless { it.isEmpty() || ERROR_TOKEN_REGEX.containsMatchIn(it) }.orEmpty()
        val binFeats = parseSusfsFeatures(binFeatureLines)
        val cfgFeats = parseSusfsFeatures(cfgFeatureLines)
        val mergedFeats = (binFeats + cfgFeats).distinct()
        val symbolsHidden = mergedFeats.any { it.contains("HIDE_KSU_SUSFS_SYMBOLS") }
        val kernelDetected = kernelConfigPresent || sysfsPresent || kallsymsHit
        val binActive = binaryPath.isNotBlank() && (cleanVer.isNotEmpty() || binFeats.isNotEmpty())

        val status = when {
            binActive -> SusfsStatus.ACTIVE
            susfsMod != null && (!susfsMod.isEnabled || susfsMod.isPendingRemove) -> SusfsStatus.DISABLED
            susfsMod != null && susfsMod.isPendingUpdate -> SusfsStatus.PENDING_REBOOT
            kernelDetected -> SusfsStatus.KERNEL_ONLY
            susfsMod != null -> SusfsStatus.MODULE_ONLY
            else -> SusfsStatus.NOT_DETECTED
        }

        val source = buildList {
            if (binActive) add("ksu_susfs")
            if (sysfsPresent) add("/sys/kernel/susfs")
            if (kernelConfigPresent) add("/proc/config.gz")
            if (kallsymsHit) add("/proc/kallsyms")
            if (susfsMod != null) add("modul ${susfsMod.id}")
            if (dataDirPresent && susfsMod == null) add("/data/adb/susfs4ksu")
        }.joinToString(" · ")

        return SusfsInfo(
            status = status,
            version = cleanVer,
            variant = cleanVar,
            source = source,
            moduleId = susfsMod?.id.orEmpty(),
            moduleName = susfsMod?.name.orEmpty(),
            moduleVersion = susfsMod?.version.orEmpty(),
            enabledFeatures = mergedFeats,
            symbolsHidden = symbolsHidden,
            kernelConfigPresent = kernelConfigPresent,
            binaryPath = binaryPath.trim()
        )
    }

    /** Formats a human-readable mount method label combining root host and active metamodule. */
    fun resolveMountDisplay(hostKind: RootHostKind, meta: MetaModuleInfo, en: Boolean = false): Pair<String, String> {
        return when (meta.status) {
            MetaModuleStatus.ACTIVE -> {
                val label = if (meta.activeModuleName.isNotBlank() &&
                    !meta.mountBackend.contains(meta.activeModuleName, ignoreCase = true)
                ) {
                    "${meta.activeModuleName} · ${meta.mountBackend}"
                } else {
                    meta.mountBackend.ifBlank { hostKind.mountMethod }
                }
                label to meta.shortBackend.ifBlank { hostKind.mountMethod }
            }
            MetaModuleStatus.PENDING_REBOOT ->
                "${meta.shortBackend.ifBlank { "Meta-Module" }} (reboot)" to "Reboot"
            MetaModuleStatus.CONFLICT ->
                (if (en) "Meta-Module conflict (${meta.allMetaModuleIds.size})" else "Konflik Meta-Module (${meta.allMetaModuleIds.size})") to
                    (if (en) "Conflict" else "Konflik")
            MetaModuleStatus.DISABLED ->
                (if (en) "Meta-Module disabled" else "Meta-Module nonaktif") to
                    (if (en) "Disabled" else "Nonaktif")
            MetaModuleStatus.MISSING_REQUIRED ->
                (if (en) "No Meta-Module" else "Tanpa Meta-Module") to
                    (if (en) "Missing" else "Belum ada")
            MetaModuleStatus.NOT_NEEDED ->
                hostKind.mountMethod to hostKind.mountMethod
        }
    }

    /** Pure builder for companion root ecosystem items (Zygisk, LSPosed, Tricky Store, PIF, Hide, Hosts, BusyBox, FS). */
    fun buildEcosystemItems(
        modules: List<RootModuleEntry>,
        zygiskRuntimeActive: Boolean,
        zygiskNeedsReboot: Boolean,
        zygiskVariant: String,
        hasLspdDir: Boolean,
        hasLspdMonitor: Boolean,
        hasRiruDir: Boolean,
        hasTrickyDir: Boolean,
        hasKeyboxNonEmpty: Boolean,
        trickyTargetCount: Int,
        hasPifFile: Boolean,
        busyboxVersion: String,
        busyboxApplets: Int,
        kernelOverlayFsSupported: Boolean,
        kernelNoMountSupported: Boolean,
        hasZeroMountDev: Boolean,
        hasHymoDev: Boolean,
        overlayMountsCount: Int,
        en: Boolean = false
    ): List<RootEcosystemItem> {
        fun tr(id: String, english: String) = if (en) english else id
        val out = mutableListOf<RootEcosystemItem>()

        fun modMatch(predicate: (RootModuleEntry, String) -> Boolean): RootModuleEntry? =
            modules.firstOrNull { predicate(it, "${it.id} ${it.name} ${it.description}".lowercase(Locale.ROOT)) }

        // 1. Zygisk
        val zygMod = modMatch { m, _ ->
            val lowId = m.id.lowercase(Locale.ROOT)
            lowId == "zygisksu" || lowId == "rezygisk" || lowId == "neozygisk"
        }
        val zygTone = when {
            zygiskNeedsReboot -> EcosystemTone.WARN
            zygiskRuntimeActive -> EcosystemTone.ACTIVE
            else -> EcosystemTone.NEUTRAL
        }
        val zygVal = when {
            zygiskNeedsReboot -> "$zygiskVariant (reboot)"
            zygiskRuntimeActive -> when {
                zygiskVariant == "Magisk Zygisk" && en -> "Magisk Built-in"
                zygiskVariant.isNotBlank() -> zygiskVariant
                else -> tr("Aktif", "Active")
            }
            else -> tr("Tidak aktif", "Inactive")
        }
        out += RootEcosystemItem(
            key = "zygisk",
            category = EcosystemCategory.FRAMEWORK,
            label = "Zygisk",
            value = zygVal,
            detail = zygMod?.version.orEmpty(),
            tone = zygTone,
            moduleId = zygMod?.id.orEmpty()
        )

        // 2. Riru (legacy — only if present)
        val riruMod = modMatch { m, _ -> m.id.lowercase(Locale.ROOT).startsWith("riru") }
        if (riruMod != null || hasRiruDir) {
            out += RootEcosystemItem(
                key = "riru",
                category = EcosystemCategory.FRAMEWORK,
                label = "Riru",
                value = riruMod?.let { if (it.isEnabled) it.version else tr("Nonaktif", "Disabled") } ?: tr("Terdeteksi", "Detected"),
                detail = tr("Framework lama", "Legacy framework"),
                tone = if (riruMod?.isEnabled == true) EcosystemTone.ACTIVE else EcosystemTone.NEUTRAL,
                moduleId = riruMod?.id.orEmpty()
            )
        }

        // 3. LSPosed / Vector / Xposed
        val lsposedMod = modMatch { m, h ->
            val lid = m.id.lowercase(Locale.ROOT)
            lid.contains("lsposed") || lid.contains("lspd") || lid.contains("jingmatrix") ||
                lid == "vector" || h.contains("lsposed") || h.contains("xposed framework")
        }
        if (lsposedMod != null || hasLspdDir) {
            val active = (lsposedMod == null && hasLspdMonitor) ||
                (lsposedMod != null && lsposedMod.isEnabled && !lsposedMod.isPendingRemove)
            val detail = when {
                hasLspdMonitor -> tr("Monitor aktif", "Active monitor")
                lsposedMod != null && lsposedMod.isPendingUpdate -> tr("Perlu restart", "Reboot required")
                lsposedMod != null && !lsposedMod.isEnabled -> tr("Modul nonaktif", "Module disabled")
                hasLspdDir -> "/data/adb/lspd"
                else -> ""
            }
            out += RootEcosystemItem(
                key = "lsposed",
                category = EcosystemCategory.FRAMEWORK,
                label = lsposedMod?.name?.takeIf { it.isNotBlank() } ?: "LSPosed",
                value = lsposedMod?.version?.takeIf { it != "—" } ?: if (active) tr("Aktif", "Active") else tr("Terpasang", "Installed"),
                detail = detail,
                tone = if (active) EcosystemTone.ACTIVE else EcosystemTone.WARN,
                moduleId = lsposedMod?.id.orEmpty()
            )
        }

        // 4. Tricky Store / TEE Simulator
        val trickyMod = modMatch { m, h ->
            val lid = m.id.lowercase(Locale.ROOT)
            lid.contains("tricky") || lid.contains("alwaysstrong") || h.contains("tee-simulator") || h.contains("tricky store")
        }
        if (trickyMod != null || hasTrickyDir) {
            val detailParts = buildList {
                add(if (hasKeyboxNonEmpty) tr("Keybox ada", "Keybox present") else tr("Tanpa keybox", "No keybox"))
                if (trickyTargetCount > 0) add(tr("$trickyTargetCount target", if (trickyTargetCount == 1) "1 target" else "$trickyTargetCount targets"))
            }
            val tone = when {
                trickyMod != null && (!trickyMod.isEnabled || trickyMod.isPendingRemove) -> EcosystemTone.WARN
                hasKeyboxNonEmpty -> EcosystemTone.ACTIVE
                else -> EcosystemTone.INFO
            }
            out += RootEcosystemItem(
                key = "tricky_store",
                category = EcosystemCategory.INTEGRITY,
                label = trickyMod?.name?.takeIf { it.isNotBlank() } ?: "Tricky Store",
                value = trickyMod?.version?.takeIf { it != "—" } ?: if (hasKeyboxNonEmpty) tr("Siap", "Ready") else tr("Terpasang", "Installed"),
                detail = detailParts.joinToString(" · "),
                tone = tone,
                moduleId = trickyMod?.id.orEmpty()
            )
        }

        // 5. Play Integrity Fix (PIF)
        val pifMod = modMatch { m, _ ->
            val lid = m.id.lowercase(Locale.ROOT)
            val lname = m.name.lowercase(Locale.ROOT)
            lid.contains("pif") || lid.contains("playintegrity") || lid.contains("play_integrity") ||
                lname.contains("play integrity") || lname.contains("playintegrity")
        }
        val pifBundledIn = if (pifMod == null) {
            modMatch { _, h -> h.contains("playintegrityfork") || h.contains("playintegrityfix") }
        } else null
        if (pifMod != null || pifBundledIn != null || hasPifFile) {
            val value = when {
                pifMod != null -> pifMod.version.takeIf { it != "—" } ?: tr("Terpasang", "Installed")
                pifBundledIn != null -> tr("Terbundel", "Bundled")
                else -> tr("Config ada", "Config present")
            }
            val detail = when {
                pifMod != null && !pifMod.isEnabled -> tr("Modul nonaktif", "Module disabled")
                pifBundledIn != null -> tr("di ${pifBundledIn.name}", "in ${pifBundledIn.name}")
                hasPifFile -> "pif.prop / pif.json"
                else -> ""
            }
            val active = (pifMod?.isEnabled ?: pifBundledIn?.isEnabled ?: true)
            out += RootEcosystemItem(
                key = "pif",
                category = EcosystemCategory.INTEGRITY,
                label = "Play Integrity Fix",
                value = value,
                detail = detail,
                tone = if (active) EcosystemTone.ACTIVE else EcosystemTone.WARN,
                moduleId = (pifMod ?: pifBundledIn)?.id.orEmpty()
            )
        }

        // 6. Anti-detection / Hiding companions
        val hideSpecs = listOf(
            Triple("shamiko", "Shamiko", listOf("shamiko")),
            Triple("zygisk_assistant", "Zygisk Assistant", listOf("zygisk-assistant", "zygisk_assistant")),
            Triple("nohello", "NoHello", listOf("nohello")),
            Triple("treatwheel", "TreatWheel", listOf("treatwheel")),
            Triple("zygisk_detach", "Zygisk Detach", listOf("zygisk-detach", "zygisk_detach")),
            Triple("hma", "Hide My Applist", listOf("hidemyapplist", "hma"))
        )
        hideSpecs.forEach { (key, label, tokens) ->
            val mod = modules.firstOrNull { m ->
                val lid = m.id.lowercase(Locale.ROOT)
                val lname = m.name.lowercase(Locale.ROOT)
                tokens.any { tok -> lid.contains(tok) || lname.contains(tok) }
            }
            if (mod != null) {
                out += RootEcosystemItem(
                    key = key,
                    category = EcosystemCategory.HIDE,
                    label = label,
                    value = if (mod.isEnabled && !mod.isPendingRemove) mod.version else tr("Nonaktif", "Disabled"),
                    detail = if (mod.isPendingUpdate) tr("Perlu restart", "Reboot required") else "",
                    tone = if (mod.isEnabled && !mod.isPendingRemove) EcosystemTone.ACTIVE else EcosystemTone.WARN,
                    moduleId = mod.id
                )
            }
        }

        // 7. Hosts / Adblock module
        val hostsMod = modules.firstOrNull { m ->
            val lid = m.id.lowercase(Locale.ROOT)
            lid == "bindhosts" || lid == "hosts" || lid == "systemless-hosts" || lid.contains("bindhosts")
        }
        if (hostsMod != null) {
            out += RootEcosystemItem(
                key = "hosts_mod",
                category = EcosystemCategory.NETWORK,
                label = hostsMod.name.ifBlank { "Hosts" },
                value = if (hostsMod.isEnabled && !hostsMod.isPendingRemove) hostsMod.version else tr("Nonaktif", "Disabled"),
                detail = if (hostsMod.isSkipMount) "skip_mount" else tr("Hosts sistem", "System hosts"),
                tone = if (hostsMod.isEnabled && !hostsMod.isPendingRemove) EcosystemTone.ACTIVE else EcosystemTone.WARN,
                moduleId = hostsMod.id
            )
        }

        // 8. BusyBox
        if (busyboxVersion.isNotBlank()) {
            val shortVer = BUSYBOX_VER_REGEX.find(busyboxVersion)?.value ?: busyboxVersion.take(18)
            out += RootEcosystemItem(
                key = "busybox",
                category = EcosystemCategory.UTILITY,
                label = "BusyBox",
                value = shortVer,
                detail = if (busyboxApplets > 0) tr("$busyboxApplets applet", "$busyboxApplets applets") else "",
                tone = EcosystemTone.INFO
            )
        }

        // 9. Kernel FS capabilities
        val fsLabels = buildList {
            if (kernelNoMountSupported) add("NoMount")
            if (kernelOverlayFsSupported) add("OverlayFS")
            if (hasZeroMountDev) add("ZeroMount")
            if (hasHymoDev) add("HymoFS")
        }
        if (fsLabels.isNotEmpty() || overlayMountsCount > 0) {
            out += RootEcosystemItem(
                key = "kernel_fs",
                category = EcosystemCategory.KERNEL,
                label = tr("Driver Mount Kernel", "Kernel mount drivers"),
                value = fsLabels.joinToString(" · ").ifEmpty { tr("Standar", "Standard") },
                detail = tr("$overlayMountsCount mount overlay", "$overlayMountsCount overlay ${if (overlayMountsCount == 1) "mount" else "mounts"}"),
                tone = EcosystemTone.INFO
            )
        }

        return out
    }

    /** Executes one batched root probe for host variant, Meta-Module, SUSFS, and companion tools. */
    suspend fun detect(
        modules: List<RootModuleEntry>,
        fallbackModulesDir: String = RootModulesRepository.MODULES_DIR,
        en: Boolean = false
    ): RootEnvironmentReport = withContext(Dispatchers.IO) {
        if (Shell.isAppGrantedRoot() == false) {
            val unknownHost = RootHostInfo(
                kind = RootHostKind.UNKNOWN,
                version = "—",
                hasZygisk = false,
                zygiskLabel = "—",
                selinuxMode = "—",
                modulesDir = fallbackModulesDir,
                canInstallZip = false
            )
            return@withContext RootEnvironmentReport(
                host = unknownHost,
                metaModule = MetaModuleInfo(status = MetaModuleStatus.NOT_NEEDED),
                susfs = SusfsInfo(status = SusfsStatus.NOT_DETECTED),
                items = emptyList()
            )
        }

        val script = """
            if [ -x /data/adb/ksud ] || command -v ksud >/dev/null 2>&1; then
              KSUD_BIN="/data/adb/ksud"
              [ -x "${'$'}KSUD_BIN" ] || KSUD_BIN="$(command -v ksud)"
              echo "HOST=ksu"
              "${'$'}KSUD_BIN" -V 2>/dev/null | head -n 1 | sed 's/^/VER=/'
              "${'$'}KSUD_BIN" --help 2>/dev/null | head -n 1 | sed 's/^/HELP_LINE=/'
              "${'$'}KSUD_BIN" module metamodule 2>/dev/null | head -n 1 | sed 's/^/KSUD_META=/'
              "${'$'}KSUD_BIN" debug info 2>/dev/null | while IFS= read -r l; do
                case "${'$'}l" in
                  version:*) echo "KINFO_VER=${'$'}{l#version:}" ;;
                  uapi_version:*) echo "KINFO_UAPI=${'$'}{l#uapi_version:}" ;;
                  lkm:*) echo "KINFO_LKM=${'$'}{l#lkm:}" ;;
                  runtime_mode:*) echo "KINFO_MODE=${'$'}{l#runtime_mode:}" ;;
                esac
              done
            elif [ -x /data/adb/apd ] || command -v apd >/dev/null 2>&1; then
              APD_BIN="/data/adb/apd"
              [ -x "${'$'}APD_BIN" ] || APD_BIN="$(command -v apd)"
              echo "HOST=apatch"
              "${'$'}APD_BIN" -V 2>/dev/null | head -n 1 | sed 's/^/VER=/'
              "${'$'}APD_BIN" --help 2>/dev/null | head -n 1 | sed 's/^/HELP_LINE=/'
            elif command -v magisk >/dev/null 2>&1; then
              echo "HOST=magisk"
              magisk -v 2>/dev/null | head -n 1 | sed 's/^/VER=/'
            else
              echo "HOST=unknown"
            fi
            su -v 2>/dev/null | head -n 1 | sed 's/^/SU_VER=/'
            [ -d /data/adb/sukisu ] && echo "HAS_SUKISU=1" || echo "HAS_SUKISU=0"
            echo "SE=$(getenforce 2>/dev/null || echo unknown)"
            if [ -L /data/adb/metamodule ]; then
              echo "META_LINK=$(readlink -f /data/adb/metamodule 2>/dev/null || readlink /data/adb/metamodule 2>/dev/null)"
            fi
            if [ -x /data/adb/modules/nomount/bin/nm ]; then
              echo "NM_RULES=$(/data/adb/modules/nomount/bin/nm rule list 2>/dev/null | grep -c '^/' 2>/dev/null || echo 0)"
            elif [ -x /data/adb/ksu/bin/nm ]; then
              echo "NM_RULES=$(/data/adb/ksu/bin/nm rule list 2>/dev/null | grep -c '^/' 2>/dev/null || echo 0)"
            fi
            SUSFS_BIN=""
            for cand in /data/adb/ksu/bin/ksu_susfs /data/adb/ap/bin/ksu_susfs; do
              if [ -x "${'$'}cand" ]; then SUSFS_BIN="${'$'}cand"; break; fi
            done
            if [ -z "${'$'}SUSFS_BIN" ] && command -v ksu_susfs >/dev/null 2>&1; then
              SUSFS_BIN="$(command -v ksu_susfs)"
            fi
            echo "SUSFS_BIN=${'$'}SUSFS_BIN"
            if [ -n "${'$'}SUSFS_BIN" ]; then
              "${'$'}SUSFS_BIN" show version 2>/dev/null | head -n 1 | sed 's/^/SUSFS_VER=/'
              "${'$'}SUSFS_BIN" show variant 2>/dev/null | head -n 1 | sed 's/^/SUSFS_VARIANT=/'
              "${'$'}SUSFS_BIN" show enabled_features 2>/dev/null | head -n 64 | sed 's/^/SUSFS_BFEAT=/'
            fi
            if [ -e /sys/kernel/susfs ] || [ -e /proc/susfs ] || [ -e /dev/susfs ]; then
              echo "SUSFS_SYSFS=1"
            else
              echo "SUSFS_SYSFS=0"
            fi
            [ -d /data/adb/susfs4ksu ] && echo "SUSFS_DATADIR=1" || echo "SUSFS_DATADIR=0"
            if [ -r /proc/kallsyms ]; then
              grep -q 'susfs_' /proc/kallsyms 2>/dev/null && echo "SUSFS_KALLSYMS=1" || echo "SUSFS_KALLSYMS=0"
            fi
            if [ -r /proc/config.gz ]; then
              zcat /proc/config.gz 2>/dev/null | while IFS= read -r cl; do
                case "${'$'}cl" in
                  CONFIG_KSU_SUSFS=y) echo "SUSFS_CFG=1" ;;
                  CONFIG_KSU_SUSFS_*=y) echo "SUSFS_CFEAT=${'$'}cl" ;;
                  CONFIG_OVERLAY_FS=y) echo "KCFG_OVERLAY=1" ;;
                  CONFIG_NOMOUNT=y) echo "KCFG_NOMOUNT=1" ;;
                esac
              done
            fi
            grep -q '[[:space:]]overlay$' /proc/filesystems 2>/dev/null && echo "FS_OVERLAY=1" || echo "FS_OVERLAY=0"
            echo "OVL_MOUNTS=$(awk '${'$'}3=="overlay"{c++} END{print c+0}' /proc/mounts 2>/dev/null || echo 0)"
            if [ -c /dev/zeromount ] || [ -e /dev/zeromount ]; then echo "DEV_ZEROMOUNT=1"; else echo "DEV_ZEROMOUNT=0"; fi
            if [ -c /dev/hymo ] || [ -e /dev/hymofs ]; then echo "DEV_HYMO=1"; else echo "DEV_HYMO=0"; fi
            [ -d /data/adb/lspd ] && echo "HAS_LSPD=1" || echo "HAS_LSPD=0"
            [ -e /data/adb/lspd/monitor ] || [ -S /data/adb/lspd/zn_monitor ] && echo "HAS_LSPD_MON=1" || echo "HAS_LSPD_MON=0"
            [ -d /data/adb/riru ] && echo "HAS_RIRU=1" || echo "HAS_RIRU=0"
            [ -d /data/adb/tricky_store ] && echo "HAS_TRICKY=1" || echo "HAS_TRICKY=0"
            [ -s /data/adb/tricky_store/keybox.xml ] && echo "HAS_KEYBOX=1" || echo "HAS_KEYBOX=0"
            if [ -f /data/adb/tricky_store/target.txt ]; then
              echo "TRICKY_TARGETS=$(grep -cve '^[[:space:]]*$' /data/adb/tricky_store/target.txt 2>/dev/null || echo 0)"
            fi
            if [ -f /data/adb/pif.prop ] || [ -f /data/adb/pif.json ] || [ -f /data/adb/tricky_store/pif.prop ] || [ -f /data/adb/tricky_store/custom.pif.prop ]; then
              echo "HAS_PIF_FILE=1"
            else
              echo "HAS_PIF_FILE=0"
            fi
            BB=""
            for b in /data/adb/ksu/bin/busybox /data/adb/ap/bin/busybox /data/adb/magisk/busybox; do
              if [ -x "${'$'}b" ]; then BB="${'$'}b"; break; fi
            done
            if [ -z "${'$'}BB" ] && command -v busybox >/dev/null 2>&1; then
              BB="$(command -v busybox)"
            fi
            if [ -n "${'$'}BB" ]; then
              "${'$'}BB" 2>&1 | head -n 1 | sed 's/^/BB_VER=/'
              echo "BB_CNT=$("${'$'}BB" --list 2>/dev/null | wc -l | tr -d ' ')"
            fi
            ${LynxGraphicsEngineRepository.ZYGISK_PROBE_SHELL}
        """.trimIndent()

        val lines = Shell.cmd(script).exec().out
        val kv = HashMap<String, String>()
        val binFeats = mutableListOf<String>()
        val cfgFeats = mutableListOf<String>()
        lines.forEach { raw ->
            when {
                raw.startsWith("SUSFS_BFEAT=") -> binFeats += raw.removePrefix("SUSFS_BFEAT=")
                raw.startsWith("SUSFS_CFEAT=") -> cfgFeats += raw.removePrefix("SUSFS_CFEAT=")
                raw.contains('=') -> {
                    val eq = raw.indexOf('=')
                    kv[raw.substring(0, eq).trim()] = raw.substring(eq + 1).trim()
                }
            }
        }

        val kind = when (kv["HOST"]?.lowercase(Locale.ROOT)) {
            "ksu" -> RootHostKind.KERNEL_SU
            "apatch" -> RootHostKind.APATCH
            "magisk" -> RootHostKind.MAGISK
            else -> RootHostKind.UNKNOWN
        }
        val variant = resolveHostVariant(
            kind = kind,
            rawVersion = kv["VER"].orEmpty(),
            helpLine = kv["HELP_LINE"].orEmpty(),
            suVersion = kv["SU_VER"].orEmpty(),
            hasSukiSuDir = kv["HAS_SUKISU"] == "1"
        )
        val uapi = kv["KINFO_UAPI"].orEmpty().trim()
        val kver = kv["KINFO_VER"].orEmpty().trim()
        val runtimeMode = formatRuntimeMode(kv["KINFO_MODE"].orEmpty(), kv["KINFO_LKM"].orEmpty())

        val kOverlay = kv["KCFG_OVERLAY"] == "1" || kv["FS_OVERLAY"] == "1"
        val kNoMount = kv["KCFG_NOMOUNT"] == "1"
        val hasZeroMountDev = kv["DEV_ZEROMOUNT"] == "1"
        val hasHymoDev = kv["DEV_HYMO"] == "1"
        val overlayMounts = kv["OVL_MOUNTS"]?.toIntOrNull() ?: 0

        val meta = resolveMetaModule(
            hostKind = kind,
            modules = modules,
            symlinkTarget = kv["META_LINK"].orEmpty(),
            ksudMetaRaw = kv["KSUD_META"].orEmpty(),
            kernelOverlayFsSupported = kOverlay,
            kernelNoMountSupported = kNoMount,
            hasZeroMountDev = hasZeroMountDev,
            hasHymoDev = hasHymoDev,
            nomountRulesCount = kv["NM_RULES"]?.toIntOrNull()
        )
        val susfs = resolveSusfs(
            modules = modules,
            binaryPath = kv["SUSFS_BIN"].orEmpty(),
            rawVersion = kv["SUSFS_VER"].orEmpty(),
            rawVariant = kv["SUSFS_VARIANT"].orEmpty(),
            binFeatureLines = binFeats,
            cfgFeatureLines = cfgFeats,
            kernelConfigPresent = kv["SUSFS_CFG"] == "1",
            sysfsPresent = kv["SUSFS_SYSFS"] == "1",
            kallsymsHit = kv["SUSFS_KALLSYMS"] == "1",
            dataDirPresent = kv["SUSFS_DATADIR"] == "1"
        )
        val zygProbe = LynxGraphicsEngineRepository.resolveZygiskProbe(
            modVar = kv["MOD_VAR"].orEmpty(),
            modUpdate = kv["MOD_UPDATE"] == "1",
            procVar = kv["PROC_VAR"].orEmpty(),
            magiskZygisk = kv["MAGISK_ZYGISK"] == "1",
            zygoteMapsHit = kv["ZYG_MAPS"] == "1"
        )
        val zygLabel = when {
            zygProbe.needsReboot -> "Reboot"
            !zygProbe.runtimeActive -> if (en) "Off" else "Mati"
            zygProbe.variant == "Zygisk Next" -> "Next"
            zygProbe.variant == "Magisk Zygisk" || zygProbe.variant == "Zygisk" -> if (en) "Built-in" else "Bawaan"
            else -> zygProbe.variant
        }
        val (mountMethodLabel, mountShortLabel) = resolveMountDisplay(kind, meta, en = en)
        val host = RootHostInfo(
            kind = kind,
            version = variant.cleanVersion,
            hasZygisk = zygProbe.runtimeActive,
            zygiskLabel = zygLabel,
            selinuxMode = kv["SE"].orEmpty().ifBlank { "—" },
            modulesDir = fallbackModulesDir,
            canInstallZip = kind != RootHostKind.UNKNOWN,
            variantName = variant.name,
            variantBadge = variant.badge,
            uapiVersion = uapi,
            kernelVersionCode = kver,
            runtimeMode = runtimeMode,
            mountMethodLabel = mountMethodLabel,
            mountShortLabel = mountShortLabel
        )
        val bbVer = kv["BB_VER"].orEmpty()
        val bbCnt = kv["BB_CNT"]?.toIntOrNull() ?: 0
        val items = buildEcosystemItems(
            modules = modules,
            zygiskRuntimeActive = zygProbe.runtimeActive,
            zygiskNeedsReboot = zygProbe.needsReboot,
            zygiskVariant = zygProbe.variant,
            hasLspdDir = kv["HAS_LSPD"] == "1",
            hasLspdMonitor = kv["HAS_LSPD_MON"] == "1",
            hasRiruDir = kv["HAS_RIRU"] == "1",
            hasTrickyDir = kv["HAS_TRICKY"] == "1",
            hasKeyboxNonEmpty = kv["HAS_KEYBOX"] == "1",
            trickyTargetCount = kv["TRICKY_TARGETS"]?.toIntOrNull() ?: 0,
            hasPifFile = kv["HAS_PIF_FILE"] == "1",
            busyboxVersion = bbVer,
            busyboxApplets = bbCnt,
            kernelOverlayFsSupported = kOverlay,
            kernelNoMountSupported = kNoMount,
            hasZeroMountDev = hasZeroMountDev,
            hasHymoDev = hasHymoDev,
            overlayMountsCount = overlayMounts,
            en = en
        )
        RootEnvironmentReport(
            host = host,
            metaModule = meta,
            susfs = susfs,
            items = items,
            overlayMountsCount = overlayMounts,
            kernelOverlayFsSupported = kOverlay,
            kernelNoMountSupported = kNoMount,
            hasZeroMountDev = hasZeroMountDev,
            hasHymoDev = hasHymoDev,
            busyboxVersion = bbVer,
            busyboxApplets = bbCnt
        )
    }
}
