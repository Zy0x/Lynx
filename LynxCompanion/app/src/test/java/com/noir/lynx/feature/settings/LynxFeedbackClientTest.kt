package com.noir.lynx.feature.settings

import com.noir.lynx.feature.settings.data.FeedbackKind
import com.noir.lynx.feature.settings.data.LynxFeedbackClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LynxFeedbackClientTest {

    @Test
    fun edgeUrlValidationRejectsNonHttpsAndBlank() {
        assertFalse(LynxFeedbackClient.isValidHttpsEdgeUrl(""))
        assertFalse(LynxFeedbackClient.isValidHttpsEdgeUrl("   "))
        assertFalse(LynxFeedbackClient.isValidHttpsEdgeUrl("http://example.supabase.co/functions/v1/lynx-feedback"))
        assertFalse(LynxFeedbackClient.isValidHttpsEdgeUrl("not-a-url"))
        assertTrue(LynxFeedbackClient.isValidHttpsEdgeUrl("https://abcxyz.supabase.co/functions/v1/lynx-feedback"))
    }

    @Test
    fun redactSecretsScrubsTokensAndPasswords() {
        val fakeOauth = "ya29" + ".dummyTestTokenValue"
        val sample = "Authorization: Bearer abc.def.ghi token=123456789:ABCDEFGHIJKLMNOPQRSTUVWXYZ12345678 password=\"secret123\" pin=9999 $fakeOauth"
        val cleaned = LynxFeedbackClient.redactSecrets(sample)
        assertFalse(cleaned.contains("abc.def.ghi"))
        assertFalse(cleaned.contains("ABCDEFGHIJKLMNOPQRSTUVWXYZ"))
        assertFalse(cleaned.contains("secret123"))
        assertFalse(cleaned.contains("9999"))
        assertFalse(cleaned.contains("dummyTestTokenValue"))
        assertTrue(cleaned.contains("[REDACTED]"))
    }

    @Test
    fun validateInputChecksTitleDescAndZipSize() {
        assertEquals("title_short", LynxFeedbackClient.validateInput("ab", "Detail valid"))
        assertEquals("desc_empty", LynxFeedbackClient.validateInput("Judul valid", "   "))
        assertEquals("zip_too_large", LynxFeedbackClient.validateInput("Judul valid", "Detail", LynxFeedbackClient.MAX_ZIP_BYTES + 1L))
        assertNull(LynxFeedbackClient.validateInput("Bug thermal", "Terjadi saat bermain", 1024L))
    }

    @Test
    fun buildGitHubIssueUrlEncodesLabelsAndRedactsSecrets() {
        val url = LynxFeedbackClient.buildGitHubIssueUrl(
            kind = FeedbackKind.BUG,
            title = "Crash saat mode Extreme",
            description = "token=123456789:ABCDEFGHIJKLMNOPQRSTUVWXYZ12345678 terjadi force close",
            systemSummary = "Chipset: SD660\nAndroid: 14",
            zipFileName = "Lynx_Diag_Report_20261229.zip",
            includeSystemInfo = true
        )
        assertTrue(url.startsWith("https://github.com/Zy0x/Lynx/issues/new?labels=bug&title="))
        assertFalse(url.contains("ABCDEFGHIJKLMNOPQRSTUVWXYZ"))
        assertTrue(url.contains("REDACTED"))
        assertTrue(url.contains("Lynx_Diag_Report_20261229.zip"))
    }

    @Test
    fun formatPlainReportRespectsIncludeSystemInfoToggle() {
        val withoutSys = LynxFeedbackClient.formatPlainReport(
            kind = FeedbackKind.SUGGESTION,
            title = "Tambah jadwal Hemat",
            description = "Aktifkan otomatis malam hari",
            systemSummary = "Chipset: Helio G96",
            includeSystemInfo = false,
            categoryLabel = "Fitur baru",
            english = false
        )
        assertTrue(withoutSys.contains("[SARAN & IDE · Fitur baru]"))
        assertFalse(withoutSys.contains("Helio G96"))

        val withSys = LynxFeedbackClient.formatPlainReport(
            kind = FeedbackKind.SUGGESTION,
            title = "Add night schedule",
            description = "Auto enable powersave at night",
            systemSummary = "Chipset: Helio G96",
            includeSystemInfo = true,
            categoryLabel = "New feature",
            english = true
        )
        assertTrue(withSys.contains("[IDEA · New feature]"))
        assertTrue(withSys.contains("Helio G96"))
    }

    @Test
    fun buildDeviceSummaryObjectContainsExpectedKeysOnly() {
        val obj = LynxFeedbackClient.buildDeviceSummaryObject(
            appVersion = "3.4.246",
            moduleVersion = "7.0.0-RC648",
            socLabel = "SD660",
            androidRelease = "14",
            selinux = "Enforcing",
            rootManager = "KernelSU",
            daemonRunning = true,
            isSpoofed = false,
            activeProfile = "SEIMBANG"
        )
        assertEquals("Lynx", obj.getString("app"))
        assertEquals("3.4.246", obj.getString("app_version"))
        assertEquals("SD660", obj.getString("soc"))
        assertFalse(obj.has("imei"))
        assertFalse(obj.has("serial"))
    }

    @Test
    fun feedbackDraftStoreIsolatesBugAndIdeaDraftsWithSmartDefaults() {
        val bug = com.noir.lynx.feature.settings.data.FeedbackDraftStore.bugDraft
        val idea = com.noir.lynx.feature.settings.data.FeedbackDraftStore.suggestionDraft
        assertTrue(bug.includeSysInfo)
        assertTrue(bug.attachFullZip)
        assertFalse(idea.includeSysInfo)
        assertFalse(idea.attachFullZip)

        bug.title = "Bug HUD"
        bug.description = "Overlap di lanskap"
        bug.category = com.noir.lynx.feature.settings.data.FeedbackCategory.HUD
        idea.title = "Jadwal malam"
        assertEquals("Bug HUD", bug.title)
        assertEquals("Jadwal malam", idea.title)
        com.noir.lynx.feature.settings.data.FeedbackDraftStore.clearAfterSubmit(FeedbackKind.BUG)
        assertEquals("", bug.title)
        assertNull(bug.category)
        assertEquals("Jadwal malam", idea.title)
        com.noir.lynx.feature.settings.data.FeedbackDraftStore.clearAfterSubmit(FeedbackKind.SUGGESTION)
        assertEquals("", idea.title)
    }
}
