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
    fun formatsConciseNonRedundantCapsuleStatusBarAndToastMessages() {
        val (capManualLabel, capManualTag) = ModeFeedbackCatalog.resolveCapsuleLabelAndTag("balance")
        assertEquals("Mode Seimbang", capManualLabel)
        assertEquals("Aktif", capManualTag)

        val (capGameLabel, capGameTag) = ModeFeedbackCatalog.resolveCapsuleLabelAndTag("performance", "Mobile Legends")
        assertEquals("Performa", capGameLabel)
        assertEquals("Mobile Legends", capGameTag)

        val (sbTitle, sbBody) = ModeFeedbackCatalog.resolveStatusBarMessage("extreme", "Genshin Impact")
        assertEquals("Mode Ekstrem Aktif", sbTitle)
        assertEquals("Genshin Impact", sbBody)

        assertEquals("Lynx • Mode Ekstrem Aktif", ModeFeedbackCatalog.formatSystemToastText("extreme"))
        assertEquals("Lynx • Performa (Mobile Legends)", ModeFeedbackCatalog.formatSystemToastText("performance", "Mobile Legends"))

        val modeToast = ModeToastData(modeId = "balance", modeLabel = "Mode Seimbang", accentColorHex = 0xFF00A3FFL, type = ToastType.MODE)
        assertEquals("Mode Seimbang Aktif", ModeFeedbackCatalog.formatHeaderMorphText(modeToast))

        val infoToast = ModeToastData(modeId = "", modeLabel = "Profil tersimpan", accentColorHex = 0xFF00E676L, type = ToastType.SUCCESS)
        assertEquals("Profil tersimpan", ModeFeedbackCatalog.formatHeaderMorphText(infoToast))
    }
}
