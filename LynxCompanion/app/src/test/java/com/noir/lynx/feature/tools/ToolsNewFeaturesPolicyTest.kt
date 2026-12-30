package com.noir.lynx.feature.tools

import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.core.storage.LynxStoragePaths
import com.noir.lynx.feature.hosts.data.HostsRepository
import com.noir.lynx.feature.hosts.model.HostsRuleEntry
import com.noir.lynx.feature.hosts.model.HostsRuleMode
import com.noir.lynx.feature.rootmodules.data.RootModulesRepository
import com.noir.lynx.feature.rootmodules.model.ModuleUpdateInfo
import com.noir.lynx.feature.rootmodules.model.RootModuleEntry
import com.noir.lynx.feature.sysprops.data.SystemPropsRepository
import com.noir.lynx.feature.sysprops.model.PropBackupItem
import com.noir.lynx.feature.sysprops.model.PropBackupPayload
import com.noir.lynx.feature.sysprops.model.PropDiffStatus
import com.noir.lynx.feature.sysprops.model.PropScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolsNewFeaturesPolicyTest {

    @Test
    fun shellEscape_validatesPropsModuleIdsPathsAndHostsDomains() {
        assertTrue(ShellEscape.isSafePropKey("debug.hwui.renderer"))
        assertTrue(ShellEscape.isSafePropKey("ro.sf.lcd_density"))
        assertFalse(ShellEscape.isSafePropKey("a;id"))
        assertFalse(ShellEscape.isSafePropKey("../bad"))

        assertTrue(ShellEscape.isSafePropValue("skiagl"))
        assertTrue(ShellEscape.isSafePropValue(""))
        assertFalse(ShellEscape.isSafePropValue("1;rm -rf /"))
        assertFalse(ShellEscape.isSafePropValue("line1\nline2"))

        assertTrue(ShellEscape.isSafeModuleId("Lynx"))
        assertTrue(ShellEscape.isSafeModuleId("play_integrity-fix.2"))
        assertFalse(ShellEscape.isSafeModuleId("../evil"))
        assertFalse(ShellEscape.isSafeModuleId("a/b"))

        assertTrue(ShellEscape.isSafeRelativeModulePath("system/etc/hosts"))
        assertFalse(ShellEscape.isSafeRelativeModulePath("../../etc/passwd"))

        assertTrue(ShellEscape.isSafeHostsDomain("ads.example-network.com"))
        assertFalse(ShellEscape.isSafeHostsDomain("https://ads.example.com"))
        assertFalse(ShellEscape.isSafeHostsDomain("*.example.com"))
        assertFalse(ShellEscape.isSafeHostsDomain("bad domain.com"))

        assertTrue(LynxStoragePaths.SUB_PROPS in LynxStoragePaths.PROTECTED_CLEANER_SUBFOLDERS)
        assertTrue(LynxStoragePaths.SUB_MODULES in LynxStoragePaths.PROTECTED_CLEANER_SUBFOLDERS)
        assertTrue(LynxStoragePaths.SUB_HOSTS in LynxStoragePaths.PROTECTED_CLEANER_SUBFOLDERS)
    }

    @Test
    fun systemProps_parsesFiltersBacksUpAndProtectsCoreKeys() {
        val sample = listOf(
            "[debug.hwui.renderer]: [skiavk]",
            "[ro.build.version.release]: [15]",
            "[persist.vendor.camera.HAL3.enabled]: [1]",
            "[bad key;id]: [x]",
            "[persist.empty.key]: []"
        )
        val parsed = SystemPropsRepository.parseGetpropOutput(
            lines = sample,
            baseline = mapOf("debug.hwui.renderer" to "skiagl")
        )
        assertEquals(4, parsed.size)
        val hwui = parsed.first { it.key == "debug.hwui.renderer" }
        assertTrue(hwui.isChanged)
        assertEquals(PropScope.LIVE, hwui.scope)
        val ro = parsed.first { it.key == "ro.build.version.release" }
        assertTrue(ro.isProtected)
        assertEquals(PropScope.BOOT_RO, ro.scope)

        val visible = SystemPropsRepository.filterAndSortProps(parsed, "", "all", "name", showRo = false, showVendor = true, hideEmpty = true)
        assertEquals(listOf("debug.hwui.renderer", "persist.vendor.camera.HAL3.enabled"), visible.map { it.key })

        val json = SystemPropsRepository.buildBackupJson(
            listOf(
                PropBackupItem("debug.hwui.renderer", "skiagl"),
                PropBackupItem("ro.build.version.release", "14"),
                PropBackupItem("bad;key", "1")
            )
        )
        val payload = SystemPropsRepository.parseBackupJson(json).getOrNull()
        assertNotNull(payload)
        assertEquals(PropBackupPayload.FORMAT_V1, payload!!.format)
        assertEquals(2, payload.items.size)

        val diff = SystemPropsRepository.buildRestoreDiff(payload, parsed)
        assertEquals(PropDiffStatus.CHANGED, diff.first { it.key == "debug.hwui.renderer" }.status)
        assertEquals(PropDiffStatus.SKIP_PROTECTED, diff.first { it.key == "ro.build.version.release" }.status)
    }

    @Test
    fun rootModules_parsesPropDetectsConflictsAndFilters() {
        val props = RootModulesRepository.parseModuleProp(
            listOf(
                "# comment",
                "id=bindhosts",
                "name=Bindhosts",
                "version=v1.9.4",
                "versionCode=194"
            )
        )
        assertEquals("bindhosts", props["id"])
        assertEquals("v1.9.4", props["version"])

        fun mod(id: String, overlays: List<String>, enabled: Boolean = true, skipMount: Boolean = false, web: Boolean = false, act: Boolean = false) =
            RootModuleEntry(
                id = id, name = id, version = "1.0", versionCode = "1", author = "a", description = "",
                updateJsonUrl = "", sizeKb = 1024, isEnabled = enabled, isSkipMount = skipMount,
                isPendingRemove = false, isPendingUpdate = false, isSelf = id == "Lynx",
                hasWebUi = web, hasAction = act, hooks = listOf("service.sh"), overlayPaths = overlays
            )

        val m1 = mod("Lynx", listOf("/system/vendor/etc/perf.xml", "/system/bin/lynxd"), web = true, act = true)
        val m2 = mod("perf_other", listOf("/system/vendor/etc/perf.xml"))
        val m3 = mod("skipped_mod", listOf("/system/vendor/etc/perf.xml"), skipMount = true)
        val conflicts = RootModulesRepository.computeOverlayConflicts(listOf(m1, m2, m3))
        assertEquals(1, conflicts.size)
        assertEquals("/system/vendor/etc/perf.xml", conflicts.first().path)
        assertEquals(listOf("Lynx", "perf_other"), conflicts.first().modules.map { it.id })

        val updates = mapOf("perf_other" to ModuleUpdateInfo("perf_other", "2.0", 2, "", "", hasUpdate = true))
        val onlyUpd = RootModulesRepository.filterAndSortModules(listOf(m1, m2, m3), "", "update", "name", emptySet(), updates)
        assertEquals(listOf("perf_other"), onlyUpd.map { it.id })
        val onlyWeb = RootModulesRepository.filterAndSortModules(listOf(m1, m2, m3), "", "webui", "name", emptySet(), updates)
        assertEquals(listOf("Lynx"), onlyWeb.map { it.id })

        assertEquals("banner.png", RootModulesRepository.sanitizeLocalBannerPath("banner.png"))
        assertEquals("webroot/banner.webp", RootModulesRepository.sanitizeLocalBannerPath("/webroot/banner.webp"))
        assertEquals("", RootModulesRepository.sanitizeLocalBannerPath("https://evil.example/b.png"))
        assertEquals("", RootModulesRepository.sanitizeLocalBannerPath("../banner.png"))
        assertEquals("", RootModulesRepository.sanitizeLocalBannerPath("banner.sh"))
    }

    @Test
    fun hostsManager_parsesBuildsWithAllowOverrideAndRoundTripsRules() {
        val raw = sequenceOf(
            "127.0.0.1 localhost",
            "0.0.0.0 ads.alpha.com # comment",
            "127.0.0.1 tracker.beta.org",
            "0.0.0.0 invalid domain",
            "::1 ip6-localhost"
        )
        val blocked = HostsRepository.parseBlockedDomains(raw)
        assertEquals(setOf("ads.alpha.com", "tracker.beta.org"), blocked)

        val rules = listOf(
            HostsRuleEntry("ads.alpha.com", HostsRuleMode.ALLOW, "needed"),
            HostsRuleEntry("custom.gamma.net", HostsRuleMode.BLOCK, "banner")
        )
        val (hostsText, count) = HostsRepository.buildHostsContent(blocked, rules, enabled = true)
        assertEquals(2, count)
        assertFalse(hostsText.contains("ads.alpha.com"))
        assertTrue(hostsText.contains("0.0.0.0 tracker.beta.org"))
        assertTrue(hostsText.contains("0.0.0.0 custom.gamma.net"))

        val (pausedText, pausedCnt) = HostsRepository.buildHostsContent(blocked, rules, enabled = false)
        assertEquals(0, pausedCnt)
        assertTrue(pausedText.contains("127.0.0.1 localhost"))

        val parsedRules = HostsRepository.parseRulesJson(HostsRepository.serializeRules(rules))
        assertEquals(2, parsedRules.size)
        assertEquals(HostsRuleMode.ALLOW, parsedRules.first { it.domain == "ads.alpha.com" }.mode)

        val metaJson = HostsRepository.serializeSourcesMeta(
            HostsRepository.DEFAULT_SOURCES.mapIndexed { idx, s ->
                if (idx == 0) s.copy(enabled = true, domainCount = 31420, updatedLabel = "30 Des 2026") else s
            }
        )
        val merged = HostsRepository.applySourcesMetaJson(HostsRepository.DEFAULT_SOURCES, metaJson)
        assertEquals(31420, merged.first().domainCount)
        assertEquals("30 Des 2026", merged.first().updatedLabel)
    }
}
