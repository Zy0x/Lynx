package com.noir.lynx.feature.rootmodules

import com.noir.lynx.feature.rootmodules.data.RootEnvironmentProbe
import com.noir.lynx.feature.rootmodules.data.RootModulesRepository
import com.noir.lynx.feature.rootmodules.model.EcosystemCategory
import com.noir.lynx.feature.rootmodules.model.EcosystemTone
import com.noir.lynx.feature.rootmodules.model.MetaModuleStatus
import com.noir.lynx.feature.rootmodules.model.RootHostKind
import com.noir.lynx.feature.rootmodules.model.RootModuleEntry
import com.noir.lynx.feature.rootmodules.model.SusfsStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RootEnvironmentProbeTest {

    private fun module(
        id: String,
        name: String = id,
        version: String = "1.0.0",
        description: String = "",
        enabled: Boolean = true,
        pendingUpdate: Boolean = false,
        pendingRemove: Boolean = false,
        isMeta: Boolean = false,
        isSusfs: Boolean = false,
        metaBackend: String = "",
        hooks: List<String> = emptyList()
    ) = RootModuleEntry(
        id = id,
        name = name,
        version = version,
        versionCode = "100",
        author = "author",
        description = description,
        updateJsonUrl = "",
        sizeKb = 512L,
        isEnabled = enabled,
        isSkipMount = false,
        isPendingRemove = pendingRemove,
        isPendingUpdate = pendingUpdate,
        isSelf = false,
        hasWebUi = false,
        hasAction = false,
        hooks = hooks,
        overlayPaths = emptyList(),
        isMetaModule = isMeta,
        isSusfsModule = isSusfs,
        metaMountBackend = metaBackend
    )

    @Test
    fun metaAndSusfsPropDetection_isPrecise() {
        assertTrue(RootEnvironmentProbe.isMetaModuleProp(mapOf("metamodule" to "1")))
        assertTrue(RootEnvironmentProbe.isMetaModuleProp(mapOf("metamodule" to "true")))
        assertTrue(RootEnvironmentProbe.isMetaModuleProp(mapOf("metamodule" to " TRUE ")))
        assertFalse(RootEnvironmentProbe.isMetaModuleProp(mapOf("metamodule" to "0")))
        assertFalse(RootEnvironmentProbe.isMetaModuleProp(mapOf("metamodule" to "false")))
        assertFalse(RootEnvironmentProbe.isMetaModuleProp(mapOf("name" to "Some Module")))

        assertTrue(RootEnvironmentProbe.isSusfsModuleProp("susfs4ksu", mapOf("name" to "SUSFS-FOR-KERNELSU")))
        assertTrue(RootEnvironmentProbe.isSusfsModuleProp("my_hide", mapOf("name" to "SUSFS Guard")))
        assertFalse(
            RootEnvironmentProbe.isSusfsModuleProp(
                "random_mod",
                mapOf("name" to "Stealth Tweaks", "description" to "Works well with susfs")
            )
        )
    }

    @Test
    fun classifyMetaMountBackend_recognizesPopularMetamodules() {
        assertEquals("NoMount", RootEnvironmentProbe.classifyMetaMountBackend("nomount", "NoMount", "").shortLabel)
        assertEquals("VFS Path Redirection", RootEnvironmentProbe.classifyMetaMountBackend("nomount", "NoMount", "").fullLabel)
        assertEquals("ZeroMount", RootEnvironmentProbe.classifyMetaMountBackend("zeromount", "ZeroMount", "").shortLabel)
        assertEquals("HymoFS", RootEnvironmentProbe.classifyMetaMountBackend("hymomount", "HymoFS", "").shortLabel)
        assertEquals("Hybrid", RootEnvironmentProbe.classifyMetaMountBackend("meta-hybrid_mount", "Hybrid Mount", "").shortLabel)
        assertEquals("Magic", RootEnvironmentProbe.classifyMetaMountBackend("magic_mount_rs", "Magic Mount RS", "").shortLabel)
        assertEquals("Mountify", RootEnvironmentProbe.classifyMetaMountBackend("mountify", "Mountify", "").shortLabel)
        assertEquals("OverlayFS", RootEnvironmentProbe.classifyMetaMountBackend("meta-overlayfs", "Meta OverlayFS", "").shortLabel)
    }

    @Test
    fun resolveHostVariant_detectsForksAndCleanVersions() {
        val ksuNext = RootEnvironmentProbe.resolveHostVariant(
            kind = RootHostKind.KERNEL_SU,
            rawVersion = "ksud 3.5.0 (uapi: 7)",
            helpLine = "KernelSU Next userspace cli",
            suVersion = "3.5.0:KernelSU",
            hasSukiSuDir = false
        )
        assertEquals("KernelSU Next", ksuNext.name)
        assertEquals("KN", ksuNext.badge)
        assertEquals("3.5.0", ksuNext.cleanVersion)

        val sukiUltra = RootEnvironmentProbe.resolveHostVariant(
            kind = RootHostKind.KERNEL_SU,
            rawVersion = "ksud 3.2.0",
            helpLine = "SukiSU Ultra userspace cli",
            suVersion = "3.2.0:SukiSU",
            hasSukiSuDir = true
        )
        assertEquals("SukiSU Ultra", sukiUltra.name)
        assertEquals("SK", sukiUltra.badge)

        val folk = RootEnvironmentProbe.resolveHostVariant(
            kind = RootHostKind.APATCH,
            rawVersion = "FolkPatch 11120",
            helpLine = "apd",
            suVersion = "",
            hasSukiSuDir = false
        )
        assertEquals("FolkPatch", folk.name)
        assertEquals("FP", folk.badge)

        val kitsune = RootEnvironmentProbe.resolveHostVariant(
            kind = RootHostKind.MAGISK,
            rawVersion = "27.0-kitsune:MAGISK",
            helpLine = "",
            suVersion = "",
            hasSukiSuDir = false
        )
        assertEquals("Kitsune Mask", kitsune.name)
        assertEquals("KM", kitsune.badge)
        assertEquals("Built-in", RootEnvironmentProbe.formatRuntimeMode("built-in", "false"))
        assertEquals("LKM", RootEnvironmentProbe.formatRuntimeMode("lkm", "true"))
    }

    @Test
    fun resolveMetaModule_coversActiveMissingMagiskConflictAndDisabled() {
        val noMount = module(
            id = "nomount",
            name = "NoMount",
            version = "v2.4.1 (900)",
            description = "A kernel-level VFS path redirection metamodule for KernelSU and APatch.",
            isMeta = true,
            metaBackend = "VFS Path Redirection",
            hooks = listOf("metainstall.sh", "metamount.sh", "boot-completed.sh")
        )
        val active = RootEnvironmentProbe.resolveMetaModule(
            hostKind = RootHostKind.KERNEL_SU,
            modules = listOf(noMount),
            symlinkTarget = "/data/adb/modules/nomount",
            ksudMetaRaw = "Installed",
            kernelOverlayFsSupported = true,
            kernelNoMountSupported = true,
            hasZeroMountDev = false,
            hasHymoDev = false,
            nomountRulesCount = 2
        )
        assertEquals(MetaModuleStatus.ACTIVE, active.status)
        assertEquals("nomount", active.activeModuleId)
        assertEquals("NoMount", active.shortBackend)
        assertEquals(2, active.activeRulesCount)
        assertTrue(active.hasKernelConfigSupport)
        assertEquals("NoMount · VFS Path Redirection", RootEnvironmentProbe.resolveMountDisplay(RootHostKind.KERNEL_SU, active).first)

        val missing = RootEnvironmentProbe.resolveMetaModule(
            hostKind = RootHostKind.KERNEL_SU,
            modules = emptyList(),
            symlinkTarget = "",
            ksudMetaRaw = "Not installed",
            kernelOverlayFsSupported = true,
            kernelNoMountSupported = false,
            hasZeroMountDev = false,
            hasHymoDev = false,
            nomountRulesCount = null
        )
        assertEquals(MetaModuleStatus.MISSING_REQUIRED, missing.status)
        assertNull(missing.activeRulesCount)

        val magisk = RootEnvironmentProbe.resolveMetaModule(
            hostKind = RootHostKind.MAGISK,
            modules = emptyList(),
            symlinkTarget = "",
            ksudMetaRaw = "",
            kernelOverlayFsSupported = true,
            kernelNoMountSupported = false,
            hasZeroMountDev = false,
            hasHymoDev = false,
            nomountRulesCount = null
        )
        assertEquals(MetaModuleStatus.NOT_NEEDED, magisk.status)

        val conflict = RootEnvironmentProbe.resolveMetaModule(
            hostKind = RootHostKind.KERNEL_SU,
            modules = listOf(
                noMount,
                module("meta-overlayfs", "Meta OverlayFS", isMeta = true)
            ),
            symlinkTarget = "/data/adb/modules/nomount",
            ksudMetaRaw = "Installed",
            kernelOverlayFsSupported = true,
            kernelNoMountSupported = true,
            hasZeroMountDev = false,
            hasHymoDev = false,
            nomountRulesCount = 2
        )
        assertEquals(MetaModuleStatus.CONFLICT, conflict.status)
        assertEquals(listOf("nomount", "meta-overlayfs"), conflict.allMetaModuleIds)

        val disabled = RootEnvironmentProbe.resolveMetaModule(
            hostKind = RootHostKind.KERNEL_SU,
            modules = listOf(noMount.copy(isEnabled = false)),
            symlinkTarget = "/data/adb/modules/nomount",
            ksudMetaRaw = "Installed",
            kernelOverlayFsSupported = true,
            kernelNoMountSupported = true,
            hasZeroMountDev = false,
            hasHymoDev = false,
            nomountRulesCount = 0
        )
        assertEquals(MetaModuleStatus.DISABLED, disabled.status)
    }

    @Test
    fun resolveSusfs_distinguishesKernelOnlyActiveModuleOnlyAndHidesLogFlag() {
        val kernelOnly = RootEnvironmentProbe.resolveSusfs(
            modules = emptyList(),
            binaryPath = "",
            rawVersion = "",
            rawVariant = "",
            binFeatureLines = emptyList(),
            cfgFeatureLines = listOf(
                "CONFIG_KSU_SUSFS_SUS_PATH=y",
                "CONFIG_KSU_SUSFS_SUS_MOUNT=y",
                "CONFIG_KSU_SUSFS_HIDE_KSU_SUSFS_SYMBOLS=y",
                "# CONFIG_KSU_SUSFS_ENABLE_LOG is not set"
            ),
            kernelConfigPresent = true,
            sysfsPresent = false,
            kallsymsHit = false,
            dataDirPresent = false
        )
        assertEquals(SusfsStatus.KERNEL_ONLY, kernelOnly.status)
        assertTrue(kernelOnly.symbolsHidden)
        assertEquals(listOf("SUS_PATH", "SUS_MOUNT", "HIDE_KSU_SUSFS_SYMBOLS"), kernelOnly.enabledFeatures)

        val fullActive = RootEnvironmentProbe.resolveSusfs(
            modules = listOf(module("susfs4ksu", "SUSFS-FOR-KERNELSU", "v1.5.5", isSusfs = true)),
            binaryPath = "/data/adb/ksu/bin/ksu_susfs",
            rawVersion = "v1.5.5",
            rawVariant = "GKI",
            binFeatureLines = listOf("CONFIG_KSU_SUSFS_SUS_PATH", "CONFIG_KSU_SUSFS_SUS_KSTAT"),
            cfgFeatureLines = emptyList(),
            kernelConfigPresent = true,
            sysfsPresent = true,
            kallsymsHit = false,
            dataDirPresent = true
        )
        assertEquals(SusfsStatus.ACTIVE, fullActive.status)
        assertEquals("v1.5.5", fullActive.version)
        assertEquals("GKI", fullActive.variant)

        val moduleOnly = RootEnvironmentProbe.resolveSusfs(
            modules = listOf(module("susfs4ksu", "SUSFS-FOR-KERNELSU", "v1.5.5", isSusfs = true)),
            binaryPath = "/data/adb/ksu/bin/ksu_susfs",
            rawVersion = "Error: SUSFS not supported in kernel",
            rawVariant = "",
            binFeatureLines = emptyList(),
            cfgFeatureLines = emptyList(),
            kernelConfigPresent = false,
            sysfsPresent = false,
            kallsymsHit = false,
            dataDirPresent = true
        )
        assertEquals(SusfsStatus.MODULE_ONLY, moduleOnly.status)
        assertEquals("", moduleOnly.version)

        val notDetected = RootEnvironmentProbe.resolveSusfs(
            modules = emptyList(),
            binaryPath = "",
            rawVersion = "",
            rawVariant = "",
            binFeatureLines = emptyList(),
            cfgFeatureLines = emptyList(),
            kernelConfigPresent = false,
            sysfsPresent = false,
            kallsymsHit = false,
            dataDirPresent = false
        )
        assertEquals(SusfsStatus.NOT_DETECTED, notDetected.status)
    }

    @Test
    fun buildEcosystemItems_andFilterMetaChip_workEndToEnd() {
        val mods = listOf(
            module("nomount", "NoMount", "v2.4.1", isMeta = true, metaBackend = "VFS Path Redirection"),
            module("zygisksu", "Zygisk Next", "1.5.4"),
            module("zygisk_lsposed", "LSPosed", "v2.2.3"),
            module(
                "tricky_store",
                "AlwaysStrong",
                "v1.0.7",
                description = "TEE-Simulator-RS + PlayIntegrityFork bundled"
            ),
            module("zygisk_shamiko", "Shamiko", "v1.2.1"),
            module("bindhosts", "Bindhosts", "v1.9.4")
        )
        val items = RootEnvironmentProbe.buildEcosystemItems(
            modules = mods,
            zygiskRuntimeActive = true,
            zygiskNeedsReboot = false,
            zygiskVariant = "Zygisk Next",
            hasLspdDir = true,
            hasLspdMonitor = true,
            hasRiruDir = false,
            hasTrickyDir = true,
            hasKeyboxNonEmpty = true,
            trickyTargetCount = 33,
            hasPifFile = true,
            busyboxVersion = "BusyBox v1.36.1.1 topjohnwu (2024-10-06)",
            busyboxApplets = 358,
            kernelOverlayFsSupported = true,
            kernelNoMountSupported = true,
            hasZeroMountDev = false,
            hasHymoDev = false,
            overlayMountsCount = 0
        )
        assertEquals(EcosystemTone.ACTIVE, items.first { it.key == "zygisk" }.tone)
        assertEquals("LSPosed", items.first { it.key == "lsposed" }.label)
        assertEquals("Monitor aktif", items.first { it.key == "lsposed" }.detail)
        assertEquals("AlwaysStrong", items.first { it.key == "tricky_store" }.label)
        assertEquals("Keybox ada · 33 target", items.first { it.key == "tricky_store" }.detail)
        assertEquals("Terbundel", items.first { it.key == "pif" }.value)
        assertEquals(EcosystemCategory.HIDE, items.first { it.key == "shamiko" }.category)
        assertEquals("v1.36.1.1", items.first { it.key == "busybox" }.value)
        assertEquals("NoMount · OverlayFS", items.first { it.key == "kernel_fs" }.value)

        val metaFiltered = RootModulesRepository.filterAndSortModules(mods, "", "meta", "name", emptySet(), emptyMap())
        assertEquals(listOf("nomount"), metaFiltered.map { it.id })
        val searched = RootModulesRepository.filterAndSortModules(mods, "metamodule", "all", "name", emptySet(), emptyMap())
        assertEquals(listOf("nomount"), searched.map { it.id })

        val enItems = RootEnvironmentProbe.buildEcosystemItems(
            modules = mods,
            zygiskRuntimeActive = true,
            zygiskNeedsReboot = false,
            zygiskVariant = "Zygisk Next",
            hasLspdDir = true,
            hasLspdMonitor = true,
            hasRiruDir = false,
            hasTrickyDir = true,
            hasKeyboxNonEmpty = true,
            trickyTargetCount = 33,
            hasPifFile = true,
            busyboxVersion = "BusyBox v1.36.1.1 topjohnwu (2024-10-06)",
            busyboxApplets = 358,
            kernelOverlayFsSupported = true,
            kernelNoMountSupported = true,
            hasZeroMountDev = false,
            hasHymoDev = false,
            overlayMountsCount = 0,
            en = true
        )
        assertEquals("Active monitor", enItems.first { it.key == "lsposed" }.detail)
        assertEquals("Keybox present · 33 targets", enItems.first { it.key == "tricky_store" }.detail)
        assertEquals("Bundled", enItems.first { it.key == "pif" }.value)
        assertEquals("in AlwaysStrong", enItems.first { it.key == "pif" }.detail)
        assertEquals("358 applets", enItems.first { it.key == "busybox" }.detail)
        assertEquals("Kernel mount drivers", enItems.first { it.key == "kernel_fs" }.label)
        assertEquals("0 overlay mounts", enItems.first { it.key == "kernel_fs" }.detail)
    }
}
