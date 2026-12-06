package com.noir.lynx.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModeFeedbackCatalogTest {
    @Test
    fun normalizesKnownAndUnknownStylesSafely() {
        assertEquals(ModeFeedbackCatalog.STYLE_JEWEL_TOP, ModeFeedbackCatalog.normalizeStyle(null))
        assertEquals(ModeFeedbackCatalog.STYLE_JEWEL_TOP, ModeFeedbackCatalog.normalizeStyle(""))
        assertEquals(ModeFeedbackCatalog.STYLE_JEWEL_TOP, ModeFeedbackCatalog.normalizeStyle("header_morph"))
        assertEquals(ModeFeedbackCatalog.STYLE_JEWEL_BOTTOM, ModeFeedbackCatalog.normalizeStyle(" jewel_bottom "))
        assertEquals(ModeFeedbackCatalog.STYLE_SYSTEM_TOAST, ModeFeedbackCatalog.normalizeStyle("SYSTEM_TOAST"))
        assertEquals(ModeFeedbackCatalog.STYLE_STATUS_BAR, ModeFeedbackCatalog.normalizeStyle("status_bar"))
        assertEquals(ModeFeedbackCatalog.STYLE_DISABLED, ModeFeedbackCatalog.normalizeStyle("disabled"))

        assertTrue(ModeFeedbackCatalog.isOverlayStyle("jewel_top"))
        assertTrue(ModeFeedbackCatalog.isOverlayStyle("jewel_bottom"))
        assertFalse(ModeFeedbackCatalog.isOverlayStyle("status_bar"))
        assertFalse(ModeFeedbackCatalog.isOverlayStyle("disabled"))
    }

    @Test
    fun formatsStatusBarAndHeaderMorphMessagesWithoutRedundancy() {
        val (title, body) = ModeFeedbackCatalog.resolveStatusBarMessage("extreme", "Mobile Legends")
        assertEquals("Lynx Universal", title)
        assertEquals("🔥 Mode Ekstrem Aktif • Mobile Legends", body)

        val modeToast = ModeToastData(modeId = "balance", modeLabel = "Seimbang", accentColorHex = 0xFF00A3FFL, type = ToastType.MODE)
        assertEquals("Mode Seimbang Aktif", ModeFeedbackCatalog.formatHeaderMorphText(modeToast))

        val alreadyPrefixed = ModeToastData(modeId = "performance", modeLabel = "Mode Performa", accentColorHex = 0xFFFF9100L, type = ToastType.MODE)
        assertEquals("Mode Performa Aktif", ModeFeedbackCatalog.formatHeaderMorphText(alreadyPrefixed))

        val infoToast = ModeToastData(modeId = "", modeLabel = "Profil tersimpan", accentColorHex = 0xFF00E676L, type = ToastType.SUCCESS)
        assertEquals("Profil tersimpan", ModeFeedbackCatalog.formatHeaderMorphText(infoToast))
    }
}
