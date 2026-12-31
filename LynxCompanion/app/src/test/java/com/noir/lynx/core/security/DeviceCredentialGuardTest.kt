package com.noir.lynx.core.security

import android.os.Build
import com.noir.lynx.feature.deviceinfo.model.DeviceInfoUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCredentialGuardTest {

    @Test
    fun decideStrategy_returnsNoDeviceCredentialWhenUnsecuredAcrossAllApis() {
        assertEquals(CredentialAuthStrategy.NO_DEVICE_CREDENTIAL, DeviceCredentialGuard.decideStrategy(Build.VERSION_CODES.O, false))
        assertEquals(CredentialAuthStrategy.NO_DEVICE_CREDENTIAL, DeviceCredentialGuard.decideStrategy(Build.VERSION_CODES.Q, false))
        assertEquals(CredentialAuthStrategy.NO_DEVICE_CREDENTIAL, DeviceCredentialGuard.decideStrategy(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, false))
    }

    @Test
    fun decideStrategy_selectsLegacyKeyguardIntentBelowApi29() {
        assertEquals(CredentialAuthStrategy.KEYGUARD_INTENT_LEGACY, DeviceCredentialGuard.decideStrategy(Build.VERSION_CODES.O, true))
        assertEquals(CredentialAuthStrategy.KEYGUARD_INTENT_LEGACY, DeviceCredentialGuard.decideStrategy(Build.VERSION_CODES.P, true))
    }

    @Test
    fun decideStrategy_selectsApi29BiometricPromptOnAndroid10() {
        assertEquals(CredentialAuthStrategy.BIOMETRIC_PROMPT_API_29, DeviceCredentialGuard.decideStrategy(Build.VERSION_CODES.Q, true))
    }

    @Test
    fun decideStrategy_selectsApi30BiometricPromptOnAndroid11Plus() {
        assertEquals(CredentialAuthStrategy.BIOMETRIC_PROMPT_API_30, DeviceCredentialGuard.decideStrategy(Build.VERSION_CODES.R, true))
        assertEquals(CredentialAuthStrategy.BIOMETRIC_PROMPT_API_30, DeviceCredentialGuard.decideStrategy(35, true))
    }

    @Test
    fun isUnlockSessionFresh_enforcesTtlAndRejectsZeroOrNegativeElapsed() {
        assertFalse(DeviceCredentialGuard.isUnlockSessionFresh(unlockedAtMs = 0L, nowMs = 10_000L))
        assertFalse(DeviceCredentialGuard.isUnlockSessionFresh(unlockedAtMs = -5L, nowMs = 10_000L))
        assertTrue(DeviceCredentialGuard.isUnlockSessionFresh(unlockedAtMs = 1_000L, nowMs = 1_000L))
        assertTrue(DeviceCredentialGuard.isUnlockSessionFresh(unlockedAtMs = 1_000L, nowMs = 61_000L))
        assertFalse(DeviceCredentialGuard.isUnlockSessionFresh(unlockedAtMs = 1_000L, nowMs = 61_001L))
        assertFalse(DeviceCredentialGuard.isUnlockSessionFresh(unlockedAtMs = 10_000L, nowMs = 9_999L))
    }

    @Test
    fun deviceInfoUiState_enablesPrivacyShieldByDefault() {
        assertTrue(DeviceInfoUiState().privacyShield)
    }
}
