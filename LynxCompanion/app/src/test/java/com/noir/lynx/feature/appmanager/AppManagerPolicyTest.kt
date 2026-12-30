package com.noir.lynx.feature.appmanager

import com.noir.lynx.core.apps.CorePackageGuard
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.feature.appmanager.data.AppManagerRepository
import com.noir.lynx.feature.appmanager.data.DefaultAppsRepository
import com.noir.lynx.feature.appmanager.model.AppLinkDomainEntry
import com.noir.lynx.feature.appmanager.model.AppLinkDomainState
import com.noir.lynx.feature.appmanager.model.AppLinkPackageEntry
import com.noir.lynx.feature.appmanager.model.DefaultsBackupPayload
import com.noir.lynx.feature.appmanager.model.FreezeListItem
import com.noir.lynx.feature.appmanager.model.FreezeListPayload
import com.noir.lynx.feature.appmanager.model.SystemRoleEntry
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
}
