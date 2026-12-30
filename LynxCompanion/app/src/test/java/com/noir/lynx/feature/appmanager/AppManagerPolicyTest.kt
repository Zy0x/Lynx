package com.noir.lynx.feature.appmanager

import com.noir.lynx.core.apps.CorePackageGuard
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.feature.appmanager.data.AppManagerRepository
import com.noir.lynx.feature.appmanager.model.FreezeListItem
import com.noir.lynx.feature.appmanager.model.FreezeListPayload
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
}
