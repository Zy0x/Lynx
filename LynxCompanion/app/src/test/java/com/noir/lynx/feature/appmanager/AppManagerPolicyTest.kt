package com.noir.lynx.feature.appmanager

import com.noir.lynx.core.apps.CoreAppInfo
import com.noir.lynx.core.apps.CorePackageGuard
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.core.storage.LynxStoragePaths
import com.noir.lynx.feature.appmanager.data.AppManagerRepository
import com.noir.lynx.feature.appmanager.data.DefaultAppsRepository
import com.noir.lynx.feature.appmanager.model.AppLinkDomainEntry
import com.noir.lynx.feature.appmanager.model.AppLinkDomainState
import com.noir.lynx.feature.appmanager.model.AppLinkPackageEntry
import com.noir.lynx.feature.appmanager.model.AppOpKey
import com.noir.lynx.feature.appmanager.model.AppOpMode
import com.noir.lynx.feature.appmanager.model.AppOpsEntry
import com.noir.lynx.feature.appmanager.model.BackgroundAppEntry
import com.noir.lynx.feature.appmanager.model.BootReceiverEntry
import com.noir.lynx.feature.appmanager.model.BootTriggerGroup
import com.noir.lynx.feature.appmanager.model.DefaultsBackupPayload
import com.noir.lynx.feature.appmanager.model.DefaultsDiffStatus
import com.noir.lynx.feature.appmanager.model.DefaultsRoleBackupItem
import com.noir.lynx.feature.appmanager.model.DefaultsWebLinkBackupItem
import com.noir.lynx.feature.appmanager.model.DozeWhitelistKind
import com.noir.lynx.feature.appmanager.model.FreezeDiffStatus
import com.noir.lynx.feature.appmanager.model.FreezeListItem
import com.noir.lynx.feature.appmanager.model.FreezeListPayload
import com.noir.lynx.feature.appmanager.model.StandbyBucket
import com.noir.lynx.feature.appmanager.model.StartupAppEntry
import com.noir.lynx.feature.appmanager.model.StartupBackupItem
import com.noir.lynx.feature.appmanager.model.StartupBackupPayload
import com.noir.lynx.feature.appmanager.model.StartupDiffStatus
import com.noir.lynx.feature.appmanager.model.SystemRoleEntry
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppManagerPolicyTest {

    @Test
    fun corePackageGuard_locksCriticalAndOwnPackages() {
        assertTrue(CorePackageGuard.isCoreProtected("com.noir.lynx"))
        assertTrue(CorePackageGuard.isCoreProtected("com.android.systemui"))
        assertTrue(CorePackageGuard.isCoreProtected("android"))
        assertTrue(CorePackageGuard.isCoreProtected("com.google.android.gms"))
        assertTrue(CorePackageGuard.isCoreProtected("com.example.customlauncher", dynamicCorePackages = setOf("com.example.customlauncher")))
        assertTrue(CorePackageGuard.isCoreProtected("com.custom.lynx", ownPackageName = "com.custom.lynx"))
        assertTrue(CorePackageGuard.isCoreProtected(""))
        assertFalse(CorePackageGuard.isCoreProtected("com.example.browser"))
        assertFalse(CorePackageGuard.isCoreProtected("com.example.notes"))
    }

    @Test
    fun componentValidation_rejectsShellInjectionAndAcceptsValidClasses() {
        assertTrue(ShellEscape.isSafeComponentClass(".boot.MyReceiver"))
        assertTrue(ShellEscape.isSafeComponentClass("com.example.app.boot.MyReceiver\$Inner"))
        assertFalse(ShellEscape.isSafeComponentClass(""))
        assertFalse(ShellEscape.isSafeComponentClass("../evil"))
        assertFalse(ShellEscape.isSafeComponentClass("com.example.R;rm -rf /"))
        assertFalse(ShellEscape.isSafeComponentClass("com.example.R\$(id)"))
        assertFalse(ShellEscape.isSafeComponentClass("com.example.R with space"))

        assertEquals(
            "com.example.app/com.example.app.boot.UpdateReceiver",
            AppManagerRepository.buildSafeComponentTarget("com.example.app", ".boot.UpdateReceiver")
        )
        assertNull(AppManagerRepository.buildSafeComponentTarget("com.example.app;id", ".boot.UpdateReceiver"))
        assertNull(AppManagerRepository.buildSafeComponentTarget("com.example.app", ".boot.A|B"))
    }

    @Test
    fun freezeListJson_roundTripsAndFiltersInvalidEntries() {
        val raw = AppManagerRepository.buildFreezeListJson(
            listOf(
                FreezeListItem("com.example.notes", "disable-user"),
                FreezeListItem("com.example.shop", "suspend"),
                FreezeListItem("com.example.shop", "disable-user"), // duplicate pkg dropped
                FreezeListItem("bad pkg;id", "disable-user"),
                FreezeListItem("com.example.other", "uninstall") // invalid mode dropped
            )
        )
        val parsed = AppManagerRepository.parseFreezeListJson(raw).getOrNull()
        assertNotNull(parsed)
        assertEquals(FreezeListPayload.FORMAT_V1, parsed!!.format)
        assertEquals(2, parsed.count)
        assertEquals(listOf("com.example.notes", "com.example.shop"), parsed.packages.map { it.pkg })
    }

    @Test
    fun freezeListJson_rejectsWrongFormat() {
        val res = AppManagerRepository.parseFreezeListJson("""{"format":"unknown_v9","packages":[]}""")
        assertTrue(res.isFailure)
    }

    @Test
    fun domainRoleSchemeValidation_rejectsUnsafeInputs() {
        assertTrue(ShellEscape.isSafeDomain("example.com"))
        assertTrue(ShellEscape.isSafeDomain("*.sub.example.org"))
        assertFalse(ShellEscape.isSafeDomain(""))
        assertFalse(ShellEscape.isSafeDomain("localhost"))
        assertFalse(ShellEscape.isSafeDomain("example.com;id"))
        assertFalse(ShellEscape.isSafeDomain("-bad.example.com"))

        assertTrue(ShellEscape.isSafeRoleName("android.app.role.BROWSER"))
        assertFalse(ShellEscape.isSafeRoleName("android.app.role.browser"))
        assertFalse(ShellEscape.isSafeRoleName("com.evil.ROLE"))

        assertTrue(ShellEscape.isSafeScheme("magnet:"))
        assertTrue(ShellEscape.isSafeScheme("mailto"))
        assertFalse(ShellEscape.isSafeScheme("a"))
        assertFalse(ShellEscape.isSafeScheme("http;rm"))
    }

    @Test
    fun appLinksParser_detectsVerifiedUnsetAndConflicts() {
        val sample = listOf(
            "com.example.alpha:",
            "  ID: 11111111-2222-3333-4444-555555555555",
            "  Signatures: [AA:BB]",
            "  Domain verification state:",
            "    alpha.example.org: verified",
            "    shared.example.org: none",
            "  User selections:",
            "    shared.example.org: enabled",
            "com.example.beta:",
            "  Domain verification state:",
            "    shared.example.org: legacy_failure"
        )
        val parsed = DefaultAppsRepository.parseGetAppLinksOutput(sample, emptyMap())
        assertEquals(2, parsed.size)
        val alpha = parsed.first { it.packageName == "com.example.alpha" }
        val beta = parsed.first { it.packageName == "com.example.beta" }
        assertEquals(AppLinkDomainState.VERIFIED, alpha.domains.first { it.domain == "alpha.example.org" }.state)
        assertTrue(alpha.domains.first { it.domain == "shared.example.org" }.isUserSelected)
        assertTrue(alpha.domains.first { it.domain == "shared.example.org" }.hasConflict)
        assertEquals(listOf("com.example.beta"), alpha.domains.first { it.domain == "shared.example.org" }.conflictPackages)
        assertEquals(AppLinkDomainState.DENIED, beta.domains.first { it.domain == "shared.example.org" }.state)
        assertTrue(beta.hasAnyConflict)
    }

    @Test
    fun defaultsBackupJson_roundTripsAndFiltersUnsafeEntries() {
        val raw = DefaultAppsRepository.buildDefaultsBackupJson(
            roles = listOf(
                SystemRoleEntry(
                    id = "browser",
                    roleName = "android.app.role.BROWSER",
                    labelId = "Browser",
                    labelEn = "Browser",
                    currentPackage = "com.example.browser",
                    candidatePackages = listOf("com.example.browser")
                ),
                SystemRoleEntry(
                    id = "bad",
                    roleName = "evil;role",
                    labelId = "Bad",
                    labelEn = "Bad",
                    currentPackage = "com.example.bad",
                    candidatePackages = emptyList()
                )
            ),
            webLinks = listOf(
                AppLinkPackageEntry(
                    packageName = "com.example.alpha",
                    label = "Alpha",
                    isSystem = false,
                    isAllowed = true,
                    domains = listOf(
                        AppLinkDomainEntry("alpha.example.org", "none", AppLinkDomainState.UNSET, isUserSelected = true),
                        AppLinkDomainEntry("bad;domain.com", "none", AppLinkDomainState.UNSET, isUserSelected = true)
                    )
                )
            )
        )
        val parsed = DefaultAppsRepository.parseDefaultsBackupJson(raw).getOrNull()
        assertNotNull(parsed)
        assertEquals(DefaultsBackupPayload.FORMAT_V1, parsed!!.format)
        assertEquals(1, parsed.roles.size)
        assertEquals("com.example.browser", parsed.roles.first().pkg)
        assertEquals(1, parsed.webLinks.size)
        assertEquals(listOf("alpha.example.org"), parsed.webLinks.first().selectedDomains)
    }

    @Test
    fun appLinksParser_manySharedApps_sortsDeterministicallyAndDeduplicates() {
        val sample = listOf(
            "com.example.zeta:",
            "  Domain verification state:",
            "    shared.example.org: none",
            "com.example.alpha:",
            "  Domain verification state:",
            "    shared.example.org: verified",
            "    shared.example.org: verified",
            "com.example.gamma:",
            "  Domain verification state:",
            "    shared.example.org: none",
            "com.example.beta:",
            "  Domain verification state:",
            "    shared.example.org: legacy_failure"
        )
        val parsed = DefaultAppsRepository.parseGetAppLinksOutput(sample, emptyMap())
        assertEquals(4, parsed.size)
        assertEquals(
            listOf("com.example.alpha", "com.example.beta", "com.example.gamma", "com.example.zeta"),
            parsed.map { it.packageName }
        )
        val alphaShared = parsed.first().domains.first().conflictPackages
        assertEquals(listOf("com.example.beta", "com.example.gamma", "com.example.zeta"), alphaShared)
    }

    @Test
    fun storagePaths_validatesSafeFilenamesAndBoundedStreamReads() {
        assertTrue(LynxStoragePaths.isSafeFileName("lynx_defaults_20261230_140000.json"))
        assertFalse(LynxStoragePaths.isSafeFileName("../evil.json"))
        assertFalse(LynxStoragePaths.isSafeFileName("sub/file.json"))
        assertFalse(LynxStoragePaths.isSafeFileName(""))
        assertEquals("apps/apk", LynxStoragePaths.sanitizeSubFolder("/apps/../apk/"))
        assertEquals("/sdcard/Lynx/defaults/", LynxStoragePaths.displayDir(LynxStoragePaths.SUB_DEFAULTS))

        val okBytes = "hello".toByteArray(Charsets.UTF_8)
        assertEquals("hello", LynxStoragePaths.readStreamTextBounded(ByteArrayInputStream(okBytes), maxBytes = 10))
        val bigBytes = ByteArray(32) { 'a'.code.toByte() }
        assertNull(LynxStoragePaths.readStreamTextBounded(ByteArrayInputStream(bigBytes), maxBytes = 16))
    }

    @Test
    fun defaultsRestoreDiff_classifiesChangedSameAndMissingAccurately() {
        val payload = DefaultsBackupPayload(
            roles = listOf(
                DefaultsRoleBackupItem("android.app.role.BROWSER", "org.mozilla.firefox"),
                DefaultsRoleBackupItem("android.app.role.DIALER", "com.google.android.dialer"),
                DefaultsRoleBackupItem("android.app.role.NOTES", "com.missing.notes")
            ),
            webLinks = listOf(
                DefaultsWebLinkBackupItem("com.example.app", allowed = false, selectedDomains = emptyList())
            ),
            createdAtMs = 1_700_000_000_000L,
            androidRelease = "14"
        )
        val curRoles = listOf(
            SystemRoleEntry(
                id = "browser",
                roleName = "android.app.role.BROWSER",
                labelId = "Browser",
                labelEn = "Browser",
                currentPackage = "com.android.chrome",
                candidatePackages = listOf("com.android.chrome", "org.mozilla.firefox"),
                supportsDirectSet = true
            ),
            SystemRoleEntry(
                id = "dialer",
                roleName = "android.app.role.DIALER",
                labelId = "Telepon",
                labelEn = "Phone",
                currentPackage = "com.google.android.dialer",
                candidatePackages = listOf("com.google.android.dialer"),
                supportsDirectSet = true
            )
        )
        val curLinks = listOf(
            AppLinkPackageEntry(
                packageName = "com.example.app",
                label = "Example",
                isSystem = false,
                isAllowed = true,
                domains = listOf(
                    AppLinkDomainEntry(
                        domain = "example.com",
                        rawState = "verified",
                        state = AppLinkDomainState.VERIFIED,
                        isUserSelected = false
                    )
                )
            )
        )
        val diff = DefaultAppsRepository.buildRestoreDiff(
            payload = payload,
            currentRoles = curRoles,
            currentLinks = curLinks,
            installedPackages = setOf("org.mozilla.firefox", "com.google.android.dialer", "com.example.app"),
            appLabels = mapOf(
                "com.android.chrome" to "Chrome",
                "org.mozilla.firefox" to "Firefox",
                "com.google.android.dialer" to "Telepon",
                "com.example.app" to "Example"
            ),
            sdkInt = 34
        )
        assertEquals(DefaultsDiffStatus.CHANGED, diff.first { it.id == "role:android.app.role.BROWSER" }.status)
        assertEquals(DefaultsDiffStatus.SAME, diff.first { it.id == "role:android.app.role.DIALER" }.status)
        assertEquals(DefaultsDiffStatus.SKIP_NOT_INSTALLED, diff.first { it.id == "role:android.app.role.NOTES" }.status)
        assertEquals(DefaultsDiffStatus.CHANGED, diff.first { it.id == "link:com.example.app" }.status)
    }

    private fun testCoreApp(pkg: String, label: String, isSystem: Boolean = false) = CoreAppInfo(
        packageName = pkg,
        label = label,
        versionName = "1.0",
        versionCode = 1L,
        firstInstallTime = 0L,
        lastUpdateTime = 0L,
        isSystem = isSystem,
        isEnabled = true,
        isSuspended = false,
        isGame = false,
        targetSdk = 34,
        abi = "arm64-v8a",
        isSplit = false,
        sourceDir = "/data/app/$pkg/base.apk",
        splitSourceDirs = emptyList(),
        apkSizeBytes = 1024L,
        isCoreProtected = false,
        uid = 10100,
        category = -1
    )

    @Test
    fun startupReceivers_groupsSameClassNameAndSeparatesPostUpdate() {
        val raw = listOf(
            BootReceiverEntry(
                className = ".receivers.DownloadReceiver",
                action = "BOOT_COMPLETED",
                isEnabled = true,
                actions = listOf("BOOT_COMPLETED"),
                isDefaultEnabled = true
            ),
            BootReceiverEntry(
                className = ".receivers.DownloadReceiver",
                action = "QUICKBOOT_POWERON",
                isEnabled = false,
                actions = listOf("QUICKBOOT_POWERON"),
                isDefaultEnabled = true
            ),
            BootReceiverEntry(
                className = ".receivers.UpdateReceiver",
                action = "MY_PACKAGE_REPLACED",
                isEnabled = true,
                actions = listOf("MY_PACKAGE_REPLACED"),
                isDefaultEnabled = false
            )
        )
        val grouped = AppManagerRepository.groupStartupReceivers(raw)
        assertEquals(2, grouped.size)
        val boot = grouped.first { it.className == ".receivers.DownloadReceiver" }
        val upd = grouped.first { it.className == ".receivers.UpdateReceiver" }
        assertEquals(BootTriggerGroup.BOOT, boot.group)
        assertEquals(listOf("BOOT_COMPLETED", "QUICKBOOT_POWERON"), boot.actions)
        assertTrue(boot.isEnabled)
        assertEquals(BootTriggerGroup.POST_UPDATE, upd.group)
        assertFalse(upd.isDefaultEnabled)
    }

    @Test
    fun startupHumanizer_producesPlainLabels() {
        assertEquals(
            "Penjadwal tugas latar",
            AppManagerRepository.humanizeReceiverLabel("androidx.work.impl.background.systemalarm.RescheduleReceiver", en = false)
        )
        assertEquals(
            "Background job scheduler",
            AppManagerRepository.humanizeReceiverLabel("androidx.work.impl.background.systemalarm.RescheduleReceiver", en = true)
        )
        assertEquals("Saat menyala", AppManagerRepository.humanizeTriggerAction("BOOT_COMPLETED", en = false))
        assertEquals("On boot", AppManagerRepository.humanizeTriggerAction("BOOT_COMPLETED", en = true))
        assertEquals("Cadangan boot cepat", AppManagerRepository.humanizeTriggerAction("QUICKBOOT_POWERON", en = false))
        assertEquals("Setelah diperbarui", AppManagerRepository.humanizeTriggerAction("MY_PACKAGE_REPLACED", en = false))
        assertEquals("Pemicu unduhan", AppManagerRepository.humanizeReceiverLabel("idm.internet.download.manager.DownloadReceiver", en = false))
        assertEquals("Pemicu akun", AppManagerRepository.humanizeReceiverLabel("com.google.android.apps.authenticator2.AccountReceiver", en = false))
        assertEquals("Layanan saat menyala", AppManagerRepository.humanizeReceiverLabel("com.anydesk.anydeskandroid.BootService", en = false))
        assertEquals("Notifikasi promo", AppManagerRepository.humanizeReceiverLabel("com.example.PromoBoot", en = false))
    }

    @Test
    fun startupBackupJson_roundTripsFiltersUnsafeAndBuildsDiff() {
        val entries = listOf(
            StartupAppEntry(
                core = testCoreApp("com.example.changed", "Changed App"),
                isBackgroundRestricted = false,
                receivers = listOf(
                    BootReceiverEntry(".BootReceiver", "BOOT_COMPLETED", isEnabled = false)
                )
            ),
            StartupAppEntry(
                core = testCoreApp("com.example.same", "Same App"),
                isBackgroundRestricted = true,
                receivers = listOf(
                    BootReceiverEntry(".BootReceiver", "BOOT_COMPLETED", isEnabled = false)
                )
            ),
            StartupAppEntry(
                core = testCoreApp("com.example.clean", "Clean App"),
                isBackgroundRestricted = false,
                receivers = listOf(
                    BootReceiverEntry(".BootReceiver", "BOOT_COMPLETED", isEnabled = true)
                )
            )
        )
        val raw = AppManagerRepository.buildStartupBackupJson(entries)
        val parsed = AppManagerRepository.parseStartupBackupJson(raw).getOrNull()
        assertNotNull(parsed)
        assertEquals(StartupBackupPayload.FORMAT_V1, parsed!!.format)
        assertEquals(2, parsed.items.size)

        val unsafeMixed = """
            {"format":"lynx_startup_backup_v1","items":[
              {"pkg":"com.example.changed","bgRestricted":false,"disabledReceivers":[".BootReceiver"]},
              {"pkg":"com.example.same","bgRestricted":true,"disabledReceivers":[".BootReceiver"]},
              {"pkg":"com.example.missing","bgRestricted":false,"disabledReceivers":[".BootReceiver"]},
              {"pkg":"bad;pkg","bgRestricted":true,"disabledReceivers":[".BootReceiver"]},
              {"pkg":"com.example.changed2","bgRestricted":false,"disabledReceivers":["bad;cls"]}
            ]}
        """.trimIndent()
        val parsedMixed = AppManagerRepository.parseStartupBackupJson(unsafeMixed).getOrNull()!!
        assertEquals(3, parsedMixed.items.size)

        val cur = listOf(
            StartupAppEntry(
                core = testCoreApp("com.example.changed", "Changed App"),
                isBackgroundRestricted = false,
                receivers = listOf(BootReceiverEntry(".BootReceiver", "BOOT_COMPLETED", isEnabled = true))
            ),
            StartupAppEntry(
                core = testCoreApp("com.example.same", "Same App"),
                isBackgroundRestricted = true,
                receivers = listOf(BootReceiverEntry(".BootReceiver", "BOOT_COMPLETED", isEnabled = false))
            )
        )
        val diff = AppManagerRepository.buildStartupRestoreDiff(
            payload = parsedMixed,
            currentEntries = cur,
            installedPackages = setOf("com.example.changed", "com.example.same"),
            appLabels = mapOf("com.example.changed" to "Changed App", "com.example.same" to "Same App")
        )
        assertEquals(StartupDiffStatus.CHANGED, diff.first { it.pkg == "com.example.changed" }.status)
        assertEquals(StartupDiffStatus.SAME, diff.first { it.pkg == "com.example.same" }.status)
        assertEquals(StartupDiffStatus.SKIP_NOT_INSTALLED, diff.first { it.pkg == "com.example.missing" }.status)
    }

    @Test
    fun startupFilterAndSort_handlesEarlyBootAndMostActiveOrder() {
        val alpha = StartupAppEntry(
            core = testCoreApp("com.example.alpha", "Alpha"),
            isBackgroundRestricted = false,
            receivers = listOf(
                BootReceiverEntry(".Boot1", "BOOT_COMPLETED", isEnabled = true, actions = listOf("BOOT_COMPLETED"))
            )
        )
        val zelloEarly = StartupAppEntry(
            core = testCoreApp("com.example.zello", "Zello"),
            isBackgroundRestricted = false,
            receivers = listOf(
                BootReceiverEntry(".Early", "LOCKED_BOOT_COMPLETED", isEnabled = true, actions = listOf("LOCKED_BOOT_COMPLETED"))
            )
        )
        val heavy = StartupAppEntry(
            core = testCoreApp("com.example.maps", "Maps"),
            isBackgroundRestricted = false,
            receivers = listOf(
                BootReceiverEntry(".B1", "BOOT_COMPLETED", isEnabled = true),
                BootReceiverEntry(".B2", "BOOT_COMPLETED", isEnabled = true),
                BootReceiverEntry(".B3", "BOOT_COMPLETED", isEnabled = true)
            )
        )
        val updOnly = StartupAppEntry(
            core = testCoreApp("com.example.upd", "Updater"),
            isBackgroundRestricted = false,
            receivers = listOf(
                BootReceiverEntry(".U1", "MY_PACKAGE_REPLACED", isEnabled = true)
            )
        )
        val all = listOf(zelloEarly, updOnly, alpha, heavy)

        val earlyOnly = AppManagerRepository.filterAndSortStartupApps(all, "", "early", "name")
        assertEquals(listOf("com.example.zello"), earlyOnly.map { it.core.packageName })

        val byActive = AppManagerRepository.filterAndSortStartupApps(all, "", "all", "active")
        assertEquals(
            listOf("com.example.maps", "com.example.zello", "com.example.alpha", "com.example.upd"),
            byActive.map { it.core.packageName }
        )

        val byName = AppManagerRepository.filterAndSortStartupApps(all, "", "all", "name")
        assertEquals(
            listOf("com.example.alpha", "com.example.maps", "com.example.upd", "com.example.zello"),
            byName.map { it.core.packageName }
        )

        val sysEntry = StartupAppEntry(
            core = testCoreApp("com.android.sys", "SysApp", isSystem = true),
            isBackgroundRestricted = true,
            receivers = listOf(BootReceiverEntry(".SB1", "BOOT_COMPLETED", isEnabled = false))
        )
        val coreEntry = StartupAppEntry(
            core = testCoreApp("com.android.settings", "Setelan", isSystem = true).copy(isCoreProtected = true),
            isBackgroundRestricted = false,
            receivers = listOf(BootReceiverEntry(".CB1", "BOOT_COMPLETED", isEnabled = true))
        )
        val extended = all + sysEntry + coreEntry

        val defaultSafe = AppManagerRepository.filterAndSortStartupApps(
            extended, "", "all", "name", includeSystem = false, includeCore = false, includePostUpdateOnly = true
        )
        assertFalse(defaultSafe.any { it.core.isSystem || it.core.isCoreProtected })

        val bootOnly = AppManagerRepository.filterAndSortStartupApps(
            extended, "", "all", "name", includeSystem = false, includeCore = false, includePostUpdateOnly = false
        )
        assertFalse(bootOnly.any { it.core.packageName == "com.example.upd" })

        val earlyFirst = AppManagerRepository.filterAndSortStartupApps(extended, "", "all", "early")
        assertEquals("com.example.zello", earlyFirst.first().core.packageName)

        val mostLimited = AppManagerRepository.filterAndSortStartupApps(extended, "", "all", "limited")
        assertEquals("com.android.sys", mostLimited.first().core.packageName)
    }

    @Test
    fun standbyBucket_parsesAllSevenCodesAndWhitelistPriority() {
        assertEquals(StandbyBucket.EXEMPTED, StandbyBucket.fromRaw("5"))
        assertEquals(StandbyBucket.ACTIVE, StandbyBucket.fromRaw("10"))
        assertEquals(StandbyBucket.WORKING, StandbyBucket.fromRaw("20"))
        assertEquals(StandbyBucket.FREQUENT, StandbyBucket.fromRaw("30"))
        assertEquals(StandbyBucket.RARE, StandbyBucket.fromRaw("40"))
        assertEquals(StandbyBucket.RESTRICTED, StandbyBucket.fromRaw("45"))
        assertEquals(StandbyBucket.NEVER, StandbyBucket.fromRaw("50"))

        val parsed = AppManagerRepository.parseStandbyBucketOutput(
            listOf(
                "com.google.android.apps.maps: 45",
                "idm.internet.download.manager.plus: 5",
                "io.github.auag0.hidemocklocation: 50",
                "com.google.android.youtube: 40",
                "garbage line without bucket"
            )
        )
        assertEquals(4, parsed.size)
        assertEquals(StandbyBucket.RESTRICTED, parsed["com.google.android.apps.maps"])
        assertEquals(StandbyBucket.EXEMPTED, parsed["idm.internet.download.manager.plus"])
        assertEquals(StandbyBucket.NEVER, parsed["io.github.auag0.hidemocklocation"])
        assertEquals(StandbyBucket.RARE, parsed["com.google.android.youtube"])

        val wl = AppManagerRepository.parseDeviceIdleWhitelist(
            listOf(
                "system-excidle,com.android.providers.downloads,10385",
                "system,com.android.providers.downloads,10385",
                "system-excidle,com.google.android.flipendo,10524",
                "user,idm.internet.download.manager.plus,10589"
            )
        )
        assertEquals(DozeWhitelistKind.SYSTEM, wl["com.android.providers.downloads"])
        assertEquals(DozeWhitelistKind.SYSTEM_EXCIDLE, wl["com.google.android.flipendo"])
        assertEquals(DozeWhitelistKind.USER, wl["idm.internet.download.manager.plus"])
    }

    @Test
    fun backgroundFilterAndSort_handlesSafeDefaultAndSavingOrder() {
        val list = listOf(
            BackgroundAppEntry(testCoreApp("com.example.exempt", "Exempt"), StandbyBucket.EXEMPTED, DozeWhitelistKind.USER),
            BackgroundAppEntry(testCoreApp("com.example.maps", "Maps"), StandbyBucket.RESTRICTED, DozeWhitelistKind.NONE),
            BackgroundAppEntry(testCoreApp("com.example.unused", "Unused"), StandbyBucket.NEVER, DozeWhitelistKind.NONE),
            BackgroundAppEntry(testCoreApp("com.example.rare", "Rare"), StandbyBucket.RARE, DozeWhitelistKind.NONE),
            BackgroundAppEntry(testCoreApp("com.android.flip", "Flipendo", isSystem = true), StandbyBucket.ACTIVE, DozeWhitelistKind.SYSTEM_EXCIDLE),
            BackgroundAppEntry(testCoreApp("com.android.gms", "GMS", isSystem = true).copy(isCoreProtected = true), StandbyBucket.EXEMPTED, DozeWhitelistKind.SYSTEM)
        )

        val safeDefault = AppManagerRepository.filterAndSortBackgroundApps(list, "", "all", "name", includeSystem = false, includeCore = false)
        assertEquals(4, safeDefault.size)
        assertFalse(safeDefault.any { it.core.isSystem || it.core.isCoreProtected })

        val savingFirst = AppManagerRepository.filterAndSortBackgroundApps(list, "", "all", "saving", includeSystem = false, includeCore = false)
        assertEquals(listOf("com.example.unused", "com.example.maps", "com.example.rare", "com.example.exempt"), savingFirst.map { it.core.packageName })

        val exemptChip = AppManagerRepository.filterAndSortBackgroundApps(list, "", "exempt", "name", includeSystem = true, includeCore = false)
        assertEquals(listOf("com.example.exempt", "com.android.flip"), exemptChip.map { it.core.packageName })

        val neverChip = AppManagerRepository.filterAndSortBackgroundApps(list, "", "never", "name", includeSystem = false, includeCore = false)
        assertEquals(listOf("com.example.unused"), neverChip.map { it.core.packageName })
    }

    @Test
    fun appOps_parsesUidModeDefaultAndHistoryAccurately() {
        val sample = listOf(
            "Uid mode: COARSE_LOCATION: foreground",
            "COARSE_LOCATION: allow; time=+5m ago",
            "CAMERA: ignore; rejectTime=+12m ago",
            "SYSTEM_ALERT_WINDOW: default; rejectTime=+2h ago",
            "RUN_ANY_IN_BACKGROUND: ignore"
        )
        val (ops, hist) = AppManagerRepository.parseAppOpsGetOutput(sample)
        assertEquals(AppOpMode.FOREGROUND, ops[AppOpKey.LOCATION])
        assertEquals("used: 5m", hist[AppOpKey.LOCATION])
        assertEquals(AppOpMode.IGNORE, ops[AppOpKey.CAMERA])
        assertEquals("rejected: 12m", hist[AppOpKey.CAMERA])
        assertEquals(AppOpMode.DEFAULT, ops[AppOpKey.OVERLAY])
        assertEquals("rejected: 2h", hist[AppOpKey.OVERLAY])
        assertEquals(AppOpMode.IGNORE, ops[AppOpKey.BG_RUN])
    }

    @Test
    fun appOps_parsesDumpsysSummaryAndFiltersAccurately() {
        val sample = listOf(
            "  Uid u0a471:",
            "      COARSE_LOCATION: mode=foreground",
            "      CAMERA: mode=ignore",
            "    Package com.example.wa:",
            "      SYSTEM_ALERT_WINDOW: mode=allow",
            "      RUN_ANY_IN_BACKGROUND: mode=ignore",
            "  Uid 10472:",
            "    Package com.example.blank:",
            "      READ_CLIPBOARD: mode=default"
        )
        val (uidModes, pkgModes) = AppManagerRepository.parseDumpsysAppOpsSummary(sample)
        assertEquals(AppOpMode.FOREGROUND, uidModes[10_471]?.get("COARSE_LOCATION"))
        assertEquals(AppOpMode.IGNORE, uidModes[10_471]?.get("CAMERA"))
        assertEquals(AppOpMode.ALLOW, pkgModes["com.example.wa"]?.get("SYSTEM_ALERT_WINDOW"))
        assertEquals(AppOpMode.IGNORE, pkgModes["com.example.wa"]?.get("RUN_ANY_IN_BACKGROUND"))
        assertEquals(AppOpMode.DEFAULT, pkgModes["com.example.blank"]?.get("READ_CLIPBOARD"))

        val wa = AppOpsEntry(
            core = testCoreApp("com.example.wa", "WhatsApp"),
            ops = mapOf(
                AppOpKey.LOCATION to AppOpMode.FOREGROUND,
                AppOpKey.CAMERA to AppOpMode.IGNORE,
                AppOpKey.OVERLAY to AppOpMode.ALLOW,
                AppOpKey.BG_RUN to AppOpMode.IGNORE,
                AppOpKey.ALL_FILES to AppOpMode.ALLOW
            ),
            history = emptyMap()
        )
        val blank = AppOpsEntry(
            core = testCoreApp("com.example.blank", "Blank"),
            ops = mapOf(
                AppOpKey.LOCATION to AppOpMode.DEFAULT,
                AppOpKey.CAMERA to AppOpMode.DEFAULT,
                AppOpKey.OVERLAY to AppOpMode.DEFAULT
            ),
            history = emptyMap()
        )
        val all = listOf(wa, blank)
        assertEquals(listOf("com.example.wa"), AppManagerRepository.filterAndSortAppOps(all, "", "loc", "name").map { it.core.packageName })
        assertEquals(listOf("com.example.wa"), AppManagerRepository.filterAndSortAppOps(all, "", "cam", "name").map { it.core.packageName })
        assertEquals(listOf("com.example.wa"), AppManagerRepository.filterAndSortAppOps(all, "", "ovl", "name").map { it.core.packageName })
        assertEquals(listOf("com.example.wa"), AppManagerRepository.filterAndSortAppOps(all, "", "spc", "name").map { it.core.packageName })
        assertEquals(listOf("com.example.wa"), AppManagerRepository.filterAndSortAppOps(all, "", "bg", "name").map { it.core.packageName })
        assertEquals(listOf("com.example.wa"), AppManagerRepository.filterAndSortAppOps(all, "", "lim", "name").map { it.core.packageName })
    }

    @Test
    fun freezeBackup_buildsDiffAndSkipsProtectedAndMissing() {
        val payload = FreezeListPayload(
            count = 4,
            packages = listOf(
                FreezeListItem("com.example.active", "disable-user"),
                FreezeListItem("com.example.frozen", "disable-user"),
                FreezeListItem("com.example.missing", "disable-user"),
                FreezeListItem("com.android.gms", "disable-user")
            )
        )
        val catalog = listOf(
            testCoreApp("com.example.active", "Active").copy(isEnabled = true),
            testCoreApp("com.example.frozen", "Frozen").copy(isEnabled = false),
            testCoreApp("com.android.gms", "GMS", isSystem = true).copy(isCoreProtected = true)
        )
        val diff = AppManagerRepository.buildFreezeRestoreDiff(payload, catalog, setOf("com.android.gms"))
        assertEquals(FreezeDiffStatus.CHANGED, diff.first { it.pkg == "com.example.active" }.status)
        assertEquals(FreezeDiffStatus.SAME, diff.first { it.pkg == "com.example.frozen" }.status)
        assertEquals(FreezeDiffStatus.SKIP_NOT_INSTALLED, diff.first { it.pkg == "com.example.missing" }.status)
        assertEquals(FreezeDiffStatus.SKIP_PROTECTED, diff.first { it.pkg == "com.android.gms" }.status)
    }

    @Test
    fun apkExportFileName_disambiguatesDuplicateLabels() {
        val single = testCoreApp("com.google.android.apps.authenticator2", "Authenticator").copy(versionName = "7.0")
        val dupSplit = testCoreApp("com.azure.authenticator", "Authenticator").copy(
            versionName = "6.24",
            isSplit = true,
            splitSourceDirs = listOf("/data/app/split_config.arm64_v8a.apk")
        )
        assertEquals("Authenticator_v7.0.apk", AppManagerRepository.buildApkExportFileName(single, isDuplicateLabel = false))
        assertEquals(
            "Authenticator_com.azure.authenticator_v6.24.apks",
            AppManagerRepository.buildApkExportFileName(dupSplit, isDuplicateLabel = true)
        )
    }
}
