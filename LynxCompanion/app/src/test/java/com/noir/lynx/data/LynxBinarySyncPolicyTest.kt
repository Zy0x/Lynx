package com.noir.lynx.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LynxBinarySyncPolicyTest {

    @Test
    fun parseLynxdRevExtractsRevisionAndHandlesLegacyFormat() {
        assertEquals(1211, LynxRepository.parseLynxdRev("lynxd v0.5.0 (7.0.0-RC519 rev=1211)"))
        assertEquals(0, LynxRepository.parseLynxdRev("lynxd v0.5.0"))
        assertEquals(0, LynxRepository.parseLynxdRev(""))
    }

    @Test
    fun syncPolicyPreventsDowngradeAndAllowsUpgrades() {
        // Legacy pre-RC519 binary (rev=0) upgrades cleanly to RC519 (rev=1211)
        assertTrue(LynxRepository.shouldAllowBundledLynxdSync(true, 0, 0, 1211))

        // Older rev (1211) upgrades to newer APK rev (1212)
        assertTrue(LynxRepository.shouldAllowBundledLynxdSync(true, 1211, 0, 1212))

        // Missing module binary gets installed when no newer ZIP update is pending
        assertTrue(LynxRepository.shouldAllowBundledLynxdSync(false, 0, 0, 1211))

        // Newer disk binary (1212) must NEVER be downgraded by older APK (1211)
        assertFalse(LynxRepository.shouldAllowBundledLynxdSync(true, 1212, 0, 1211))

        // Equal rev (1211 == 1211) must NOT kill/clobber manual dev/hotfix binary
        assertFalse(LynxRepository.shouldAllowBundledLynxdSync(true, 1211, 0, 1211))

        // Pending modules_update ZIP newer than APK (1212 > 1211) must NEVER be overwritten pre-reboot
        assertFalse(LynxRepository.shouldAllowBundledLynxdSync(true, 1210, 1212, 1211))
        assertFalse(LynxRepository.shouldAllowBundledLynxdSync(false, 0, 1212, 1211))
    }
}
